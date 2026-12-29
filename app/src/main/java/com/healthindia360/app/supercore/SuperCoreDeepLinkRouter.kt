package com.healthindia360.app.supercore

import android.content.Intent
import android.net.Uri
import java.util.Locale

sealed interface DeepLinkTarget {
    data object CommandCenter : DeepLinkTarget
    data object Medications : DeepLinkTarget
    data object Records : DeepLinkTarget
    data object AiInsights : DeepLinkTarget
    data class Fitness(val subTab: Int) : DeepLinkTarget
    data object OtherUtilities : DeepLinkTarget
    data object AccountSystem : DeepLinkTarget
    data class MarkReminderTaken(val reminderId: String) : DeepLinkTarget
    data class SnoozeReminder(val reminderId: String, val minutes: Int = 15) : DeepLinkTarget
}

data class ParsedSuperCoreDeepLink(
    val rawUri: String,
    val routeKey: String,
    val entityId: String?,
    val action: String?,
    val target: DeepLinkTarget
)

/**
 * Parses deep links matching `<packageName>://open/<route>/<entityId>/<action>`
 * dispatched via SuperCore notifications or direct ACTION_VIEW intents.
 */
object SuperCoreDeepLinkRouter {

    fun parseIntent(intent: Intent?, expectedPackage: String): ParsedSuperCoreDeepLink? {
        if (intent == null || intent.action != Intent.ACTION_VIEW) return null
        return parseUri(intent.data, expectedPackage)
    }

    fun parse(rawUri: String?, expectedPackage: String): ParsedSuperCoreDeepLink? {
        val candidate = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null
        return parseUri(uri, expectedPackage)
    }

    fun parseUri(uri: Uri?, expectedPackage: String): ParsedSuperCoreDeepLink? {
        if (uri == null) return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        val host = uri.host?.lowercase(Locale.US) ?: return null
        if (scheme != expectedPackage.lowercase(Locale.US) || host != "open") return null

        val segments = uri.pathSegments.orEmpty().filter { it.isNotBlank() }
        val routeKey = segments.getOrNull(0)?.lowercase(Locale.US) ?: "home"
        val entityId = segments.getOrNull(1)?.takeIf { it.isNotBlank() }
        val action = segments.getOrNull(2)?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }

        val target: DeepLinkTarget = when (routeKey) {
            "reminders", "meds", "medications" -> when {
                entityId != null && action == "taken" -> DeepLinkTarget.MarkReminderTaken(entityId)
                entityId != null && action == "snooze" -> DeepLinkTarget.SnoozeReminder(entityId, 15)
                else -> DeepLinkTarget.Medications
            }
            "appointments" -> DeepLinkTarget.CommandCenter
            "bills", "records" -> DeepLinkTarget.Records
            "insights", "ai", "ai_insights" -> DeepLinkTarget.AiInsights
            "fitness", "water" -> DeepLinkTarget.Fitness(0)
            "steps" -> DeepLinkTarget.Fitness(1)
            "exercise" -> DeepLinkTarget.Fitness(2)
            "sleep" -> DeepLinkTarget.Fitness(3)
            "utilities", "other_utilities", "bmi", "calories" -> DeepLinkTarget.OtherUtilities
            "account", "system" -> DeepLinkTarget.AccountSystem
            else -> DeepLinkTarget.CommandCenter
        }

        return ParsedSuperCoreDeepLink(
            rawUri = uri.toString(),
            routeKey = routeKey,
            entityId = entityId,
            action = action,
            target = target
        )
    }
}
