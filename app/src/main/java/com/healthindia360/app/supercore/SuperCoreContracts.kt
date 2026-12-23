package com.healthindia360.app.supercore

/**
 * Exact wire contracts for the frozen external SuperCore broker (`com.supercore.app`).
 */
object SuperCoreContract {
    const val SUPERCORE_PACKAGE = "com.supercore.app"

    const val ACTION_CLIENT_HOOK = "com.supercore.app.ACTION_CLIENT_HOOK"
    const val ACTION_SIGN_IN = "com.supercore.app.ACTION_SIGN_IN"
    const val ACTION_DISPATCH_NOTIFICATION = "com.supercore.app.ACTION_DISPATCH_NOTIFICATION"
    const val ACTION_FCM_EVENT = "com.supercore.app.ACTION_FCM_EVENT"

    const val EXTRA_CALLER_PACKAGE = "extra_caller_package"
    const val EXTRA_WEB_CLIENT_ID = "extra_web_client_id"
    const val EXTRA_REDIRECT_URI = "extra_redirect_uri"

    const val EXTRA_ID_TOKEN = "extra_id_token"
    const val EXTRA_EMAIL = "extra_email"
    const val EXTRA_DISPLAY_NAME = "extra_display_name"
    const val EXTRA_ERROR = "extra_error"
    const val EXTRA_ERROR_DETAIL = "extra_error_detail"
    const val EXTRA_ERROR_CODE = "extra_error_code"
    const val EXTRA_ERROR_MESSAGE = "extra_error_message"

    const val ERROR_MISSING_CLIENT_ID = "MISSING_CLIENT_ID"
    const val ERROR_UNAUTHORIZED_CALLER = "UNAUTHORIZED_CALLER"
    const val ERROR_CALLER_PACKAGE_MISMATCH = "CALLER_PACKAGE_MISMATCH"
    const val ERROR_CANCELLED = "CANCELLED"
    const val ERROR_NO_CREDENTIAL = "NO_CREDENTIAL"
    const val ERROR_PROVIDER_ERROR = "PROVIDER_ERROR"
    const val ERROR_INVALID_REDIRECT_URI = "INVALID_REDIRECT_URI"
    const val ERROR_UNTRUSTED_BROKER = "UNTRUSTED_BROKER"
    const val ERROR_MISSING_BROKER_FINGERPRINT = "MISSING_BROKER_FINGERPRINT"

    const val PAYLOAD_VERSION = "1"
    const val MAX_LARGE_ICON_BYTES = 64 * 1024
}

/**
 * Exact FCM & notification relay extras/channel constants for SuperCore.
 * Uses structured metadata (`event_type`, `route_key`, `entity_id`) without deep links.
 */
object SuperCoreFcmContract {
    const val EXTRA_PAYLOAD_VERSION = "extra_payload_version"
    const val EXTRA_TARGET_PACKAGE = "extra_target_package"
    const val EXTRA_EVENT_TYPE = "event_type"
    const val EXTRA_ROUTE_KEY = "route_key"
    const val EXTRA_ENTITY_ID = "entity_id"

    const val EXTRA_NOTIFICATION_TITLE = "extra_notification_title"
    const val EXTRA_NOTIFICATION_BODY = "extra_notification_body"
    const val EXTRA_CHANNEL_ID = "extra_channel_id"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_LARGE_ICON_BYTES = "extra_large_icon_bytes"
    const val EXTRA_PRIORITY = "extra_priority"

    const val CHANNEL_GENERAL = "supercore_general"
    const val CHANNEL_REMINDERS = "supercore_reminders"
    const val CHANNEL_ALERTS = "supercore_alerts"
    const val CHANNEL_SERVICE_STATUS = "supercore_service_status"
}
