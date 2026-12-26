package com.healthindia360.app.supercore

/**
 * Exact wire contracts for the frozen external SuperCore broker (`com.supercore.app`).
 */
object SuperCoreContract {
    const val SUPERCORE_PACKAGE = "com.supercore.app"

    const val ACTION_CLIENT_HOOK = "com.supercore.app.ACTION_CLIENT_HOOK"
    const val ACTION_SIGN_IN = "com.supercore.app.ACTION_SIGN_IN"
    const val ACTION_DECLARE_APP_CHANNELS = "com.supercore.app.ACTION_DECLARE_APP_CHANNELS"
    const val ACTION_CREATE_NOTIFICATION_CHANNEL = "com.supercore.app.ACTION_CREATE_NOTIFICATION_CHANNEL"
    const val ACTION_RELAY_NOTIFICATION = "com.supercore.app.ACTION_RELAY_NOTIFICATION"
    const val ACTION_CANCEL_NOTIFICATION = "com.supercore.app.ACTION_CANCEL_NOTIFICATION"
    const val ACTION_SYNC_PERMISSION_SNAPSHOT = "com.supercore.app.ACTION_SYNC_PERMISSION_SNAPSHOT"
    const val ACTION_FCM_EVENT = "com.supercore.app.ACTION_FCM_EVENT"
    const val ACTION_RELAY_FCM_DATA = "com.supercore.app.ACTION_RELAY_FCM_DATA"

    const val EXTRA_CALLER_PACKAGE = "extra_caller_package"
    const val EXTRA_CALLER_APP_NAME = "extra_caller_app_name"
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
    const val ERROR_EMPTY_ID_TOKEN = "EMPTY_ID_TOKEN"
    const val ERROR_PROVIDER_ERROR = "PROVIDER_ERROR"
    const val ERROR_INVALID_REDIRECT_URI = "INVALID_REDIRECT_URI"
    const val ERROR_UNTRUSTED_BROKER = "UNTRUSTED_BROKER"
    const val ERROR_MISSING_BROKER_FINGERPRINT = "MISSING_BROKER_FINGERPRINT"

    const val PAYLOAD_VERSION = "1"
}

/**
 * Exact v1 notification relay, dynamic channel, FCM, and permission-snapshot extras for SuperCore.
 */
object SuperCoreFcmContract {
    const val EXTRA_PAYLOAD_VERSION = "extra_payload_version"
    const val EXTRA_TARGET_PACKAGE = "extra_target_package"
    const val EXTRA_EVENT_TYPE = "event_type"
    const val EXTRA_ROUTE_KEY = "route_key"
    const val EXTRA_ENTITY_ID = "entity_id"

    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_BODY = "extra_body"
    const val EXTRA_SHAPE = "extra_shape"
    const val EXTRA_SUBTEXT = "extra_subtext"
    const val EXTRA_ROUTE_URI = "extra_route_uri"
    const val EXTRA_DEEP_LINK = "extra_deep_link"
    const val EXTRA_TAG = "extra_tag"
    const val EXTRA_COLLAPSE_KEY = "extra_collapse_key"
    const val EXTRA_MESSAGE_ID = "extra_message_id"
    const val EXTRA_GROUP_KEY = "extra_group_key"
    const val EXTRA_PRIORITY_HINT = "extra_priority_hint"
    const val EXTRA_ONGOING = "extra_ongoing"
    const val EXTRA_ACTIONS_JSON = "extra_actions_json"
    const val EXTRA_LINES = "extra_lines"
    const val EXTRA_PROGRESS_CURRENT = "extra_progress_current"
    const val EXTRA_PROGRESS_MAX = "extra_progress_max"
    const val EXTRA_PROGRESS_INDETERMINATE = "extra_progress_indeterminate"
    const val EXTRA_CANCEL_ALL = "extra_cancel_all"

    // Dynamic per-app notification channel declaration & creation extras
    const val EXTRA_CHANNEL_ID = "extra_channel_id"
    const val EXTRA_CHANNELS_JSON = "extra_channels_json"
    const val EXTRA_CHANNEL_SLUG = "extra_channel_slug"
    const val EXTRA_CHANNEL_NAME = "extra_channel_name"
    const val EXTRA_CHANNEL_DESCRIPTION = "extra_channel_description"
    const val EXTRA_IMPORTANCE_HINT = "extra_importance_hint"

    // Permission snapshot telemetry extras
    const val EXTRA_DECLARED_PERMISSIONS = "extra_declared_permissions"
    const val EXTRA_GRANTED_PERMISSIONS = "extra_granted_permissions"
    const val EXTRA_DENIED_PERMISSIONS = "extra_denied_permissions"
    const val EXTRA_ACTIVELY_USED_KEYS = "extra_actively_used_keys"
    const val EXTRA_REPORTED_AT_MS = "extra_reported_at_ms"
    const val EXTRA_PERMISSION_SNAPSHOT_JSON = "extra_permission_snapshot_json"
}
