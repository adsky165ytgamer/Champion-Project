package com.projectdown.stack.core

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class AiQuotaPolicy(
    val maxRequestsPerMinute: Int = 20,
    val maxRequestsPerDay: Int = 250,
    val maxTokensPerDay: Long = 120_000L,
    val enforceHardLimit: Boolean = true
)

data class AiQuotaDecision(
    val allowed: Boolean,
    val remainingDailyRequests: Int,
    val remainingDailyTokens: Long,
    val reason: String? = null
)

data class AiQuotaSnapshot(
    val dateKey: String,
    val requestsToday: Int,
    val tokensToday: Long,
    val requestsLastMinute: Int,
    val policy: AiQuotaPolicy
)

/**
 * Part 1 AI Quota Manager.
 * Enforces per-minute and daily request/token budgets across apps using the Project Down runtime.
 * Never throws; returns structured [AiQuotaDecision] so callers can degrade gracefully.
 */
class AiQuotaManager(
    context: Context,
    @Volatile var policy: AiQuotaPolicy = AiQuotaPolicy()
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("down_stack_ai_quota", Context.MODE_PRIVATE)

    private val minuteWindowLock = Any()
    private val recentTimestamps = ArrayDeque<Long>()
    private val dailyRequests = AtomicInteger(0)
    private val dailyTokens = AtomicLong(0L)
    private val perAppRequests = ConcurrentHashMap<String, AtomicInteger>()

    @Volatile
    private var currentDateKey: String = todayKey()

    init {
        loadOrRollDay()
    }

    fun checkAndConsume(
        appId: String,
        estimatedTokens: Int = 256
    ): AiQuotaDecision = runCatching {
        loadOrRollDay()
        val p = policy
        val now = System.currentTimeMillis()
        val minuteCount: Int
        synchronized(minuteWindowLock) {
            while (recentTimestamps.isNotEmpty() && now - recentTimestamps.first() > 60_000L) {
                recentTimestamps.removeFirst()
            }
            minuteCount = recentTimestamps.size
            if (p.enforceHardLimit && minuteCount >= p.maxRequestsPerMinute) {
                return AiQuotaDecision(
                    allowed = false,
                    remainingDailyRequests = (p.maxRequestsPerDay - dailyRequests.get()).coerceAtLeast(0),
                    remainingDailyTokens = (p.maxTokensPerDay - dailyTokens.get()).coerceAtLeast(0L),
                    reason = "AI rate limit reached (${p.maxRequestsPerMinute} req/min). Please wait a moment."
                )
            }
            val nextReq = dailyRequests.get() + 1
            val nextTok = dailyTokens.get() + estimatedTokens.coerceAtLeast(1)
            if (p.enforceHardLimit && nextReq > p.maxRequestsPerDay) {
                return AiQuotaDecision(
                    allowed = false,
                    remainingDailyRequests = 0,
                    remainingDailyTokens = (p.maxTokensPerDay - dailyTokens.get()).coerceAtLeast(0L),
                    reason = "Daily AI request quota reached (${p.maxRequestsPerDay}/day)."
                )
            }
            if (p.enforceHardLimit && nextTok > p.maxTokensPerDay) {
                return AiQuotaDecision(
                    allowed = false,
                    remainingDailyRequests = (p.maxRequestsPerDay - dailyRequests.get()).coerceAtLeast(0),
                    remainingDailyTokens = 0L,
                    reason = "Daily AI token quota reached (${p.maxTokensPerDay} tokens/day)."
                )
            }
            recentTimestamps.addLast(now)
        }

        val reqTotal = dailyRequests.incrementAndGet()
        val tokTotal = dailyTokens.addAndGet(estimatedTokens.coerceAtLeast(1).toLong())
        perAppRequests.computeIfAbsent(appId) { AtomicInteger(0) }.incrementAndGet()
        persist(reqTotal, tokTotal)

        AiQuotaDecision(
            allowed = true,
            remainingDailyRequests = (p.maxRequestsPerDay - reqTotal).coerceAtLeast(0),
            remainingDailyTokens = (p.maxTokensPerDay - tokTotal).coerceAtLeast(0L)
        )
    }.getOrElse {
        AiQuotaDecision(
            allowed = true,
            remainingDailyRequests = policy.maxRequestsPerDay,
            remainingDailyTokens = policy.maxTokensPerDay
        )
    }

    fun recordAdditionalTokens(tokens: Int) {
        if (tokens <= 0) return
        val total = dailyTokens.addAndGet(tokens.toLong())
        persist(dailyRequests.get(), total)
    }

    fun snapshot(): AiQuotaSnapshot {
        loadOrRollDay()
        val now = System.currentTimeMillis()
        val minCount = synchronized(minuteWindowLock) {
            while (recentTimestamps.isNotEmpty() && now - recentTimestamps.first() > 60_000L) {
                recentTimestamps.removeFirst()
            }
            recentTimestamps.size
        }
        return AiQuotaSnapshot(
            dateKey = currentDateKey,
            requestsToday = dailyRequests.get(),
            tokensToday = dailyTokens.get(),
            requestsLastMinute = minCount,
            policy = policy
        )
    }

    fun resetDaily() {
        currentDateKey = todayKey()
        dailyRequests.set(0)
        dailyTokens.set(0L)
        perAppRequests.clear()
        synchronized(minuteWindowLock) { recentTimestamps.clear() }
        persist(0, 0L)
    }

    private fun loadOrRollDay() {
        val today = todayKey()
        val storedDate = prefs.getString("date_key", null)
        if (storedDate != today) {
            currentDateKey = today
            dailyRequests.set(0)
            dailyTokens.set(0L)
            prefs.edit()
                .putString("date_key", today)
                .putInt("req_count", 0)
                .putLong("tok_count", 0L)
                .apply()
        } else {
            currentDateKey = today
            dailyRequests.set(prefs.getInt("req_count", 0))
            dailyTokens.set(prefs.getLong("tok_count", 0L))
        }
    }

    private fun persist(req: Int, tok: Long) {
        prefs.edit()
            .putString("date_key", currentDateKey)
            .putInt("req_count", req)
            .putLong("tok_count", tok)
            .apply()
    }

    private fun todayKey(): String = runCatching { LocalDate.now().toString() }.getOrDefault("1970-01-01")
}
