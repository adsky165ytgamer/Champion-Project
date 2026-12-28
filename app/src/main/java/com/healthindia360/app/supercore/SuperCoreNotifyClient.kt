package com.healthindia360.app.supercore

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.app.BroadcastOptions
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.healthindia360.app.MainActivity
import com.healthindia360.app.R
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.SleepRepository
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Unified v1 companion client for the SuperCore Notification Hub (`com.supercore.app`).
 *
 * Responsibilities:
 * - Dynamic per-app notification channel declaration (`ACTION_DECLARE_APP_CHANNELS`,
 *   `ACTION_CREATE_NOTIFICATION_CHANNEL`) and OS channel settings launch (`EXTRA_APP_PACKAGE = com.supercore.app`,
 *   `EXTRA_CHANNEL_ID = <package>:<sanitized_slug>`).
 * - Notification relay (`ACTION_RELAY_NOTIFICATION`) and scoped cancellation
 *   (`ACTION_CANCEL_NOTIFICATION` via `extra_tag` or `extra_cancel_all`).
 * - Permission snapshot telemetry (`ACTION_SYNC_PERMISSION_SNAPSHOT`).
 * - API 34+ broadcast identity sharing (`BroadcastOptions.setShareIdentityEnabled(true)`) +
 *   `setPackage("com.supercore.app")` + `extra_caller_package` + `extra_target_package`.
 * - Isolated local-only fallback and legacy local channel retirement when SuperCore is active.
 */
object SuperCoreNotifyClient {

    private const val TAG = "SuperCoreNotifyClient"

    const val ACTION_DECLARE_APP_CHANNELS = SuperCoreContract.ACTION_DECLARE_APP_CHANNELS
    const val ACTION_CREATE_NOTIFICATION_CHANNEL = SuperCoreContract.ACTION_CREATE_NOTIFICATION_CHANNEL
    const val ACTION_RELAY_NOTIFICATION = SuperCoreContract.ACTION_RELAY_NOTIFICATION
    const val ACTION_CANCEL_NOTIFICATION = SuperCoreContract.ACTION_CANCEL_NOTIFICATION
    const val ACTION_SYNC_PERMISSION_SNAPSHOT = SuperCoreContract.ACTION_SYNC_PERMISSION_SNAPSHOT

    const val MAX_CHANNEL_SLUG_LENGTH = 48
    const val MAX_CHANNELS_PER_APP = 24

    // HealthIndia360 dynamic channel slugs owned by SuperCore under <package>:<slug>
    const val SLUG_MED_REMINDERS = "med_reminders"
    const val SLUG_SLEEP_REMINDERS = "sleep_reminders"
    const val SLUG_APPOINTMENTS = "appointments"
    const val SLUG_LAB_REPORTS = "lab_reports"

    const val FALLBACK_LOCAL_CHANNEL_ID = "healthindia360_local_reminders"
    val LEGACY_LOCAL_CHANNEL_IDS = listOf("medicine_reminders", "sleep_reminders")

    private val ALLOWED_IMPORTANCE_HINTS = setOf("min", "low", "default", "high", "max")
    private val INVALID_SLUG_CHARS_REGEX = Regex("[^a-z0-9._-]")
    private val JWT_REGEX = Regex("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]*)?")
    private val BEARER_REGEX = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/-]+=*")

    sealed interface NotificationRelayResult {
        data object Relayed : NotificationRelayResult
        data class PolicyBlocked(val decision: AccessDecision) : NotificationRelayResult
        data class FallbackAllowed(val reason: String) : NotificationRelayResult
    }

    enum class Shape {
        STANDARD,
        EXPANDED_TEXT,
        MEDIA,
        SUMMARY_LIST,
        CONVERSATION,
        ONGOING_PROGRESS
    }

    data class ActionButton(
        val title: String,
        val routeUri: String
    )

    data class LocalFallbackAction(
        val title: String,
        val pendingIntent: PendingIntent
    )

    data class ChannelSpec(
        val slug: String,
        val name: String,
        val description: String,
        val importanceHint: String = "default"
    )

    data class PermissionSnapshot(
        val callerPackage: String,
        val reportedAtMs: Long,
        val declaredPermissions: List<String>,
        val grantedPermissions: List<String>,
        val deniedOrPendingPermissions: List<String>,
        val activelyUsedKeys: List<String>
    ) {
        fun toJsonString(): String = JSONObject().apply {
            put("caller_package", callerPackage)
            put("reported_at_ms", reportedAtMs)
            put("declared_permissions", JSONArray(declaredPermissions))
            put("granted_permissions", JSONArray(grantedPermissions))
            put("denied_or_pending_permissions", JSONArray(deniedOrPendingPermissions))
            put("actively_used_keys", JSONArray(activelyUsedKeys))
        }.toString()
    }

    val DEFAULT_CHANNELS: List<ChannelSpec> = listOf(
        ChannelSpec(
            slug = SLUG_MED_REMINDERS,
            name = "Medication reminders",
            description = "Daily dose reminders with Mark Taken and Snooze actions",
            importanceHint = "high"
        ),
        ChannelSpec(
            slug = SLUG_SLEEP_REMINDERS,
            name = "Sleep reminders",
            description = "Bedtime wind-down and morning sleep check-ins",
            importanceHint = "default"
        ),
        ChannelSpec(
            slug = SLUG_APPOINTMENTS,
            name = "Care updates & appointments",
            description = "Checkup reminders and routine care nudges",
            importanceHint = "default"
        ),
        ChannelSpec(
            slug = SLUG_LAB_REPORTS,
            name = "Reports & wellness summaries",
            description = "Weekly health insights and bill/report alerts",
            importanceHint = "default"
        )
    )

    internal var trustChecker: (Context) -> Boolean = {
        SuperCoreTrustGuard.isSuperCoreTrusted(it)
    }

    fun isHubAvailable(context: Context): Boolean {
        if (!trustChecker(context)) return false
        val probe = Intent(ACTION_RELAY_NOTIFICATION).setPackage(SuperCoreTrustGuard.SUPERCORE_PACKAGE)
        val pm = context.packageManager ?: return false
        val receivers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryBroadcastReceivers(probe, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryBroadcastReceivers(probe, 0)
        }
        return receivers.isNotEmpty()
    }

    fun sanitizeChannelSlug(rawSlug: String): String {
        val cleaned = rawSlug
            .trim()
            .lowercase(Locale.US)
            .replace(INVALID_SLUG_CHARS_REGEX, "_")
            .trim('_')
            .take(MAX_CHANNEL_SLUG_LENGTH)
        return cleaned.ifBlank { "general" }
    }

    fun qualifiedChannelId(appPackageName: String, rawSlug: String): String =
        "$appPackageName:${sanitizeChannelSlug(rawSlug)}"

    private fun normalizeImportanceHint(rawHint: String): String {
        val normalized = rawHint.trim().lowercase(Locale.US)
        return if (normalized in ALLOWED_IMPORTANCE_HINTS) normalized else "default"
    }

    fun buildChannelsJson(channels: List<ChannelSpec>): String {
        val seenSlugs = LinkedHashSet<String>()
        val array = JSONArray()
        for (channel in channels) {
            if (array.length() >= MAX_CHANNELS_PER_APP) break
            val sanitizedSlug = sanitizeChannelSlug(channel.slug)
            if (!seenSlugs.add(sanitizedSlug)) continue
            val cleanName = redactSensitiveTokens(channel.name).trim()
                .ifBlank { sanitizedSlug }
            val cleanDesc = redactSensitiveTokens(channel.description).trim()
            array.put(
                JSONObject().apply {
                    put("slug", sanitizedSlug)
                    put("name", cleanName)
                    put("description", cleanDesc)
                    put("importance_hint", normalizeImportanceHint(channel.importanceHint))
                }
            )
        }
        return array.toString()
    }

    fun declareAppChannels(
        context: Context,
        channels: List<ChannelSpec> = DEFAULT_CHANNELS
    ): Boolean {
        if (channels.isEmpty() || !isHubAvailable(context)) return false
        val json = buildChannelsJson(channels)
        val intent = Intent(ACTION_DECLARE_APP_CHANNELS).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_CHANNELS_JSON, json)
        }
        return sendProtectedBroadcast(context, intent)
    }

    fun createNotificationChannel(
        context: Context,
        channel: ChannelSpec
    ): Boolean {
        if (!isHubAvailable(context)) return false
        val sanitizedSlug = sanitizeChannelSlug(channel.slug)
        val intent = Intent(ACTION_CREATE_NOTIFICATION_CHANNEL).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_CHANNEL_SLUG, sanitizedSlug)
            putExtra(
                SuperCoreFcmContract.EXTRA_CHANNEL_NAME,
                redactSensitiveTokens(channel.name).trim().ifBlank { sanitizedSlug }
            )
            putExtra(
                SuperCoreFcmContract.EXTRA_CHANNEL_DESCRIPTION,
                redactSensitiveTokens(channel.description).trim()
            )
            putExtra(
                SuperCoreFcmContract.EXTRA_IMPORTANCE_HINT,
                normalizeImportanceHint(channel.importanceHint)
            )
        }
        return sendProtectedBroadcast(context, intent)
    }

    fun buildChannelSettingsIntent(context: Context, channelSlug: String): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isHubAvailable(context)) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, SuperCoreTrustGuard.SUPERCORE_PACKAGE)
                putExtra(
                    Settings.EXTRA_CHANNEL_ID,
                    qualifiedChannelId(context.packageName, channelSlug)
                )
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }
    }

    fun openChannelSettings(context: Context, channelSlug: String = SLUG_MED_REMINDERS): Boolean {
        val primary = buildChannelSettingsIntent(context, channelSlug).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(primary)
            true
        } catch (_: ActivityNotFoundException) {
            val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        } catch (error: Throwable) {
            Log.w(TAG, "Unable to open notification channel settings.", error)
            false
        }
    }

    fun post(
        context: Context,
        title: String,
        body: String,
        channelSlug: String = SLUG_APPOINTMENTS,
        shape: Shape = Shape.STANDARD,
        subtext: String? = null,
        routeUri: String? = null,
        tag: String? = null,
        collapseKey: String? = null,
        messageId: String? = null,
        groupKey: String? = null,
        priority: String = "default",
        ongoing: Boolean = false,
        actions: List<ActionButton> = emptyList(),
        lines: List<String> = emptyList(),
        progressCurrent: Int = -1,
        progressMax: Int = 100,
        progressIndeterminate: Boolean = false
    ): Boolean = postWithOutcome(
        context = context,
        title = title,
        body = body,
        channelSlug = channelSlug,
        shape = shape,
        subtext = subtext,
        routeUri = routeUri,
        tag = tag,
        collapseKey = collapseKey,
        messageId = messageId,
        groupKey = groupKey,
        priority = priority,
        ongoing = ongoing,
        actions = actions,
        lines = lines,
        progressCurrent = progressCurrent,
        progressMax = progressMax,
        progressIndeterminate = progressIndeterminate
    ) is NotificationRelayResult.Relayed

    fun postWithOutcome(
        context: Context,
        title: String,
        body: String,
        channelSlug: String = SLUG_APPOINTMENTS,
        shape: Shape = Shape.STANDARD,
        subtext: String? = null,
        routeUri: String? = null,
        tag: String? = null,
        collapseKey: String? = null,
        messageId: String? = null,
        groupKey: String? = null,
        priority: String = "default",
        ongoing: Boolean = false,
        actions: List<ActionButton> = emptyList(),
        lines: List<String> = emptyList(),
        progressCurrent: Int = -1,
        progressMax: Int = 100,
        progressIndeterminate: Boolean = false
    ): NotificationRelayResult {
        if (!isHubAvailable(context)) {
            Log.d(TAG, "SuperCore Notification Hub unavailable or untrusted; caller may fall back locally.")
            return NotificationRelayResult.FallbackAllowed("SuperCore Notification Hub unavailable.")
        }

        if (SuperCoreDataBridge.isAccessProviderPresent(context)) {
            val access = SuperCoreDataBridge.checkAccess(
                context = context,
                capability = AccessCapability.NOTIFICATION_RELAY,
                trustEvaluator = { ctx ->
                    if (trustChecker(ctx)) SuperCoreTrustResult.Trusted else SuperCoreTrustGuard.evaluateTrust(ctx)
                }
            )
            if (access.status.isHardStop) {
                Log.w(
                    TAG,
                    "Notification relay blocked by access status=${access.status.name} " +
                        "layer=${access.deniedLayer ?: "none"}."
                )
                return NotificationRelayResult.PolicyBlocked(access)
            }
            if (!access.status.isAllowed) {
                return NotificationRelayResult.FallbackAllowed(
                    access.message ?: "SuperCore notification access unavailable."
                )
            }
        }

        val sanitizedSlug = sanitizeChannelSlug(channelSlug)
        val qualifiedChannel = qualifiedChannelId(context.packageName, sanitizedSlug)
        val safeTitle = redactSensitiveTokens(title)
        val safeBody = redactSensitiveTokens(body)
        val safeSubtext = subtext?.let(::redactSensitiveTokens)?.takeIf { it.isNotBlank() }
        val safeRouteUri = sanitizeRouteUri(routeUri, context.packageName)
        val resolvedMessageId = messageId?.takeIf { it.isNotBlank() }
            ?: "${sanitizedSlug}_${UUID.randomUUID()}"
        val safeLines = lines
            .map(::redactSensitiveTokens)
            .filter { it.isNotBlank() }
            .take(8)
        val safeActions = actions.take(3).mapNotNull { action ->
            val cleanTitle = redactSensitiveTokens(action.title).trim()
            val cleanUri = sanitizeRouteUri(action.routeUri, context.packageName)
            if (cleanTitle.isNotEmpty() && cleanUri != null) {
                ActionButton(cleanTitle, cleanUri)
            } else {
                null
            }
        }

        val intent = Intent(ACTION_RELAY_NOTIFICATION).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_TITLE, safeTitle)
            putExtra(SuperCoreFcmContract.EXTRA_BODY, safeBody)
            putExtra(SuperCoreFcmContract.EXTRA_CHANNEL_SLUG, sanitizedSlug)
            putExtra(SuperCoreFcmContract.EXTRA_CHANNEL_ID, qualifiedChannel)
            putExtra(SuperCoreFcmContract.EXTRA_SHAPE, shape.name)
            putExtra(SuperCoreFcmContract.EXTRA_PRIORITY_HINT, priority)
            putExtra(SuperCoreFcmContract.EXTRA_ONGOING, ongoing)
            putExtra(SuperCoreFcmContract.EXTRA_MESSAGE_ID, resolvedMessageId)
            safeSubtext?.let { putExtra(SuperCoreFcmContract.EXTRA_SUBTEXT, it) }
            safeRouteUri?.let {
                putExtra(SuperCoreFcmContract.EXTRA_ROUTE_URI, it)
                putExtra(SuperCoreFcmContract.EXTRA_DEEP_LINK, it)
            }
            tag?.takeIf { it.isNotBlank() }?.let { putExtra(SuperCoreFcmContract.EXTRA_TAG, it) }
            collapseKey?.takeIf { it.isNotBlank() }?.let {
                putExtra(SuperCoreFcmContract.EXTRA_COLLAPSE_KEY, it)
            }
            groupKey?.takeIf { it.isNotBlank() }?.let {
                putExtra(SuperCoreFcmContract.EXTRA_GROUP_KEY, it)
            }
            if (safeActions.isNotEmpty()) {
                val arr = JSONArray()
                safeActions.forEach { a ->
                    arr.put(
                        JSONObject().apply {
                            put("title", a.title)
                            put("route_uri", a.routeUri)
                        }
                    )
                }
                putExtra(SuperCoreFcmContract.EXTRA_ACTIONS_JSON, arr.toString())
            }
            if (safeLines.isNotEmpty()) {
                putStringArrayListExtra(SuperCoreFcmContract.EXTRA_LINES, ArrayList(safeLines))
            }
            if (progressCurrent >= 0 || progressIndeterminate) {
                putExtra(SuperCoreFcmContract.EXTRA_PROGRESS_CURRENT, progressCurrent.coerceAtLeast(0))
                putExtra(SuperCoreFcmContract.EXTRA_PROGRESS_MAX, progressMax.coerceAtLeast(1))
                putExtra(SuperCoreFcmContract.EXTRA_PROGRESS_INDETERMINATE, progressIndeterminate)
            }
        }

        return if (sendProtectedBroadcast(context, intent)) {
            NotificationRelayResult.Relayed
        } else {
            NotificationRelayResult.FallbackAllowed("Failed to dispatch protected notification broadcast.")
        }
    }

    fun cancelByTag(context: Context, tag: String): Boolean {
        if (tag.isBlank() || !trustChecker(context)) return false
        val intent = Intent(ACTION_CANCEL_NOTIFICATION).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_TAG, tag)
        }
        return sendProtectedBroadcast(context, intent)
    }

    fun cancelAllForApp(context: Context): Boolean {
        if (!trustChecker(context)) return false
        val intent = Intent(ACTION_CANCEL_NOTIFICATION).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_CANCEL_ALL, true)
        }
        return sendProtectedBroadcast(context, intent)
    }

    fun collectPermissionSnapshot(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): PermissionSnapshot {
        val app = context.applicationContext
        val pm = app.packageManager
        val pkgInfo = if (pm != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(
                        app.packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                }
            }.getOrNull()
        } else {
            null
        }

        val declared = pkgInfo?.requestedPermissions
            ?.asSequence()
            ?.filter { it.isNotBlank() }
            ?.distinct()
            ?.sorted()
            ?.toList()
            ?: emptyList()

        val granted = mutableListOf<String>()
        val deniedOrPending = mutableListOf<String>()
        val notificationsEnabled = runCatching {
            NotificationManagerCompat.from(app).areNotificationsEnabled()
        }.getOrDefault(false)

        for (perm in declared) {
            val isGranted = when (perm) {
                Manifest.permission.POST_NOTIFICATIONS -> {
                    notificationsEnabled && (
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(app, perm) ==
                            PackageManager.PERMISSION_GRANTED
                        )
                }
                Manifest.permission.SYSTEM_ALERT_WINDOW -> {
                    Settings.canDrawOverlays(app)
                }
                Manifest.permission.SCHEDULE_EXACT_ALARM -> {
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                        (app.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true)
                }
                else -> {
                    ContextCompat.checkSelfPermission(app, perm) == PackageManager.PERMISSION_GRANTED
                }
            }
            if (isGranted) {
                granted += perm
            } else {
                deniedOrPending += perm
            }
        }

        val medRemindersActive = runCatching {
            MedicineRepository(app).getReminders().any { it.enabled }
        }.getOrDefault(false)
        val sleepRemindersActive = runCatching {
            SleepRepository(app).isRemindersEnabled()
        }.getOrDefault(false)

        val activelyUsedKeys = buildList {
            if (notificationsEnabled || medRemindersActive || sleepRemindersActive) {
                add("notifications")
            }
            if (medRemindersActive) add(SLUG_MED_REMINDERS)
            if (sleepRemindersActive) add(SLUG_SLEEP_REMINDERS)
            if (Manifest.permission.RECORD_AUDIO in granted) {
                add("voice_prompt")
            }
            if (Manifest.permission.INTERNET in granted) {
                add("cloud_sync")
            }
        }.distinct()

        return PermissionSnapshot(
            callerPackage = app.packageName,
            reportedAtMs = nowMs,
            declaredPermissions = declared,
            grantedPermissions = granted,
            deniedOrPendingPermissions = deniedOrPending,
            activelyUsedKeys = activelyUsedKeys
        )
    }

    fun syncPermissionSnapshot(context: Context): Boolean {
        if (!isHubAvailable(context)) return false
        if (SuperCoreDataBridge.isAccessProviderPresent(context)) {
            val access = SuperCoreDataBridge.checkAccess(
                context = context,
                capability = AccessCapability.PERMISSION_SYNC,
                trustEvaluator = { ctx ->
                    if (trustChecker(ctx)) SuperCoreTrustResult.Trusted else SuperCoreTrustGuard.evaluateTrust(ctx)
                }
            )
            if (!access.status.isAllowed) {
                Log.w(
                    TAG,
                    "Permission snapshot sync skipped due to access status=${access.status.name} " +
                        "layer=${access.deniedLayer ?: "none"}."
                )
                return false
            }
        }
        val snapshot = collectPermissionSnapshot(context)
        val intent = Intent(ACTION_SYNC_PERMISSION_SNAPSHOT).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putStringArrayListExtra(
                SuperCoreFcmContract.EXTRA_DECLARED_PERMISSIONS,
                ArrayList(snapshot.declaredPermissions)
            )
            putStringArrayListExtra(
                SuperCoreFcmContract.EXTRA_GRANTED_PERMISSIONS,
                ArrayList(snapshot.grantedPermissions)
            )
            putStringArrayListExtra(
                SuperCoreFcmContract.EXTRA_DENIED_PERMISSIONS,
                ArrayList(snapshot.deniedOrPendingPermissions)
            )
            putStringArrayListExtra(
                SuperCoreFcmContract.EXTRA_ACTIVELY_USED_KEYS,
                ArrayList(snapshot.activelyUsedKeys)
            )
            putExtra(SuperCoreFcmContract.EXTRA_REPORTED_AT_MS, snapshot.reportedAtMs)
            putExtra(
                SuperCoreFcmContract.EXTRA_PERMISSION_SNAPSHOT_JSON,
                snapshot.toJsonString()
            )
        }
        return sendProtectedBroadcast(context, intent)
    }

    /**
     * Retires legacy local OS notification channels once the SuperCore Notification Hub owns delivery,
     * keeping Android Notification Settings free of duplicate or stale client channels.
     */
    fun retireLegacyLocalChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !isHubAvailable(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        LEGACY_LOCAL_CHANNEL_IDS.forEach { legacyId ->
            runCatching { manager.deleteNotificationChannel(legacyId) }
        }
        runCatching { manager.deleteNotificationChannel(FALLBACK_LOCAL_CHANNEL_ID) }
    }

    /**
     * Isolated local fallback used ONLY when the SuperCore Notification Hub is unavailable/untrusted.
     */
    @SuppressLint("MissingPermission")
    internal fun postLocalFallback(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        routeUri: String,
        highPriority: Boolean = false,
        actions: List<LocalFallbackAction> = emptyList()
    ) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = app.getSystemService(NotificationManager::class.java)
            if (manager != null && manager.getNotificationChannel(FALLBACK_LOCAL_CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        FALLBACK_LOCAL_CHANNEL_ID,
                        "Local reminders",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Fallback reminders when SuperCore Hub is unavailable"
                    }
                )
            }
        }
        val safeRoute = sanitizeRouteUri(routeUri, app.packageName) ?: "${app.packageName}://open/home"
        val openPendingIntent = PendingIntent.getActivity(
            app,
            notificationId,
            Intent(Intent.ACTION_VIEW, Uri.parse(safeRoute), app, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(app, FALLBACK_LOCAL_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(redactSensitiveTokens(title))
            .setContentText(redactSensitiveTokens(body))
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .setPriority(
                if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT
            )
        actions.take(3).forEach { action ->
            builder.addAction(0, redactSensitiveTokens(action.title), action.pendingIntent)
        }
        NotificationManagerCompat.from(app).notify(notificationId, builder.build())
    }

    internal fun cancelLocalFallback(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context.applicationContext).cancel(notificationId)
    }

    internal fun redactSensitiveTokens(text: String): String =
        text
            .replace(JWT_REGEX, "[REDACTED]")
            .replace(BEARER_REGEX, "Bearer [REDACTED]")

    internal fun sanitizeRouteUri(rawUri: String?, appPackageName: String): String? {
        val candidate = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parsed = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return null
        val host = parsed.host?.lowercase(Locale.US) ?: return null
        return when {
            scheme == appPackageName.lowercase(Locale.US) && host == "open" -> candidate
            scheme == "https" && host.isNotBlank() -> candidate
            else -> null
        }
    }

    private fun sendProtectedBroadcast(context: Context, intent: Intent): Boolean {
        intent.setPackage(SuperCoreTrustGuard.SUPERCORE_PACKAGE)
        intent.putExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE, context.packageName)
        intent.putExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE, context.packageName)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = BroadcastOptions.makeBasic()
                    .setShareIdentityEnabled(true)
                    .toBundle()
                context.sendBroadcast(intent, null, options)
            } else {
                context.sendBroadcast(intent)
            }
            true
        } catch (error: SecurityException) {
            Log.w(TAG, "Failed to relay broadcast to SuperCore.", error)
            false
        } catch (error: Throwable) {
            Log.w(TAG, "Unexpected error relaying broadcast to SuperCore.", error)
            false
        }
    }
}
