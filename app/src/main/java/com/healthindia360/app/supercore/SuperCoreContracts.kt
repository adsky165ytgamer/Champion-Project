package com.healthindia360.app.supercore

/**
 * Exact wire contracts for the frozen external SuperCore broker (`com.supercore.app`).
 */
object SuperCoreContract {
    const val SUPERCORE_PACKAGE = "com.supercore.app"

    const val ACTION_CLIENT_HOOK = "com.supercore.app.ACTION_CLIENT_HOOK"
    const val ACTION_SIGN_IN = "com.supercore.app.ACTION_SIGN_IN"
    const val ACTION_OPEN_SHARE_SHEET = "com.supercore.app.ACTION_OPEN_SHARE_SHEET"
    const val ACTION_DECLARE_APP_CHANNELS = "com.supercore.app.ACTION_DECLARE_APP_CHANNELS"
    const val ACTION_CREATE_NOTIFICATION_CHANNEL = "com.supercore.app.ACTION_CREATE_NOTIFICATION_CHANNEL"
    const val ACTION_RELAY_NOTIFICATION = "com.supercore.app.ACTION_RELAY_NOTIFICATION"
    const val ACTION_CANCEL_NOTIFICATION = "com.supercore.app.ACTION_CANCEL_NOTIFICATION"
    const val ACTION_SYNC_PERMISSION_SNAPSHOT = "com.supercore.app.ACTION_SYNC_PERMISSION_SNAPSHOT"
    const val ACTION_FCM_EVENT = "com.supercore.app.ACTION_FCM_EVENT"
    const val ACTION_RELAY_FCM_DATA = "com.supercore.app.ACTION_RELAY_FCM_DATA"

    const val ACCESS_STATUS_AUTHORITY = "com.supercore.app.access.status"
    const val ACCESS_STATUS_CONTENT_URI = "content://com.supercore.app.access.status"
    const val METHOD_GET_ACCESS_STATUS = "getAccessStatus"
    const val METHOD_LOCATION_ACCESS = "Supercore_location_access"
    const val METHOD_ACTIVITY_ACCESS = "Supercore_activity_access"

    // Legacy method aliases documented for compatibility
    const val LEGACY_METHOD_LOCATION_STATUS = "getLocationStatus"
    const val LEGACY_METHOD_LAST_LOCATION = "getLastLocation"
    const val LEGACY_METHOD_REVERSE_GEOCODE = "reverseGeocode"
    const val LEGACY_METHOD_NEARBY_PLACES = "getNearbyPlaces"
    const val LEGACY_METHOD_ACTIVITY_STATUS = "getActivityStatus"
    const val LEGACY_METHOD_PHYSICAL_ACTIVITY = "getPhysicalActivity"

    // Location & Activity mode arguments (passed via arg and extra_*_mode)
    const val LOCATION_MODE_STATUS = "status"
    const val LOCATION_MODE_LAST = "last"
    const val LOCATION_MODE_FRESH = "fresh"
    const val LOCATION_MODE_GEOCODE = "geocode"
    const val LOCATION_MODE_NEARBY = "nearby"

    const val ACTIVITY_MODE_STATUS = "status"
    const val ACTIVITY_MODE_SNAPSHOT = "snapshot"

    // Canonical SuperCore getAccessStatus capability keys
    const val CAPABILITY_SUPERCORE_ACCESS = "supercore_access"
    const val CAPABILITY_AUTH_SIGN_IN = "auth_sign_in"
    const val CAPABILITY_SHARE_SHEET = "share_sheet"
    const val CAPABILITY_PERMISSION_SYNC = "permission_sync"
    const val CAPABILITY_NOTIFICATIONS_RELAY = "notifications_relay"

    // Common & policy response bundle keys
    const val RESULT_IPC_VERSION = "result_ipc_version"
    const val RESULT_ACCESS_ALLOWED = "result_access_allowed"
    const val RESULT_GLOBAL_ENABLED = "result_global_enabled"
    const val RESULT_APP_ENABLED = "result_app_enabled"
    const val RESULT_SHARE_ADAPTIVE_ALLOWED = "result_share_adaptive_allowed"
    const val RESULT_DENIED_REASON = "result_denied_reason"

    // Location, Geocode & Nearby Places request extras
    const val EXTRA_LOCATION_MODE = "extra_location_mode"
    const val EXTRA_MAX_AGE_MS = "extra_max_age_ms"
    const val EXTRA_LATITUDE = "extra_latitude"
    const val EXTRA_LONGITUDE = "extra_longitude"
    const val EXTRA_QUERY = "extra_query"
    const val EXTRA_MAX_RESULTS = "extra_max_results"
    const val EXTRA_RADIUS_METERS = "extra_radius_meters"
    const val EXTRA_PLACE_CATEGORY = "extra_place_category"

    // Location, Geocode & Nearby Places response keys
    const val RESULT_LOCATION_API_NAME = "result_location_api_name"
    const val RESULT_LOCATION_PERMISSION_STATE = "result_location_permission_state"
    const val RESULT_LOCATION_PROVIDER_ENABLED = "result_location_provider_enabled"
    const val RESULT_LATITUDE = "result_latitude"
    const val RESULT_LONGITUDE = "result_longitude"
    const val RESULT_ACCURACY_METERS = "result_accuracy_meters"
    const val RESULT_LOCATION_TIMESTAMP_MS = "result_location_timestamp_ms"
    const val RESULT_LOCATION_SOURCE = "result_location_source"
    const val RESULT_LOCATION_PROVIDER = "result_location_provider"
    const val RESULT_ADDRESS_LINE = "result_address_line"
    const val RESULT_LOCALITY = "result_locality"
    const val RESULT_ADMIN_AREA = "result_admin_area"
    const val RESULT_POSTAL_CODE = "result_postal_code"
    const val RESULT_COUNTRY_NAME = "result_country_name"
    const val RESULT_GEOCODE_RESULTS_JSON = "result_geocode_results_json"
    const val RESULT_NEARBY_PLACES_JSON = "result_nearby_places_json"

    // Physical Device Activity request extras & response keys
    const val EXTRA_ACTIVITY_MODE = "extra_activity_mode"
    const val RESULT_ACTIVITY_API_NAME = "result_activity_api_name"
    const val RESULT_ACTIVITY_PERMISSION_GRANTED = "result_activity_permission_granted"
    const val RESULT_ACTIVITY_SENSOR_AVAILABLE = "result_activity_sensor_available"
    const val RESULT_ACTIVITY_ACTIVE = "result_activity_active"
    const val RESULT_ACTIVITY_TYPE = "result_activity_type"
    const val RESULT_STEP_COUNT = "result_step_count"
    const val RESULT_STEP_COUNT_AVAILABLE = "result_step_count_available"
    const val RESULT_ACTIVITY_TIMESTAMP_MS = "result_activity_timestamp_ms"

    const val POLICY_MODE_INTERSECT = "INTERSECT"
    const val POLICY_MODE_STRICT_DECLARED = "STRICT_DECLARED"
    const val POLICY_MODE_ADAPTIVE_SUGGEST = "ADAPTIVE_SUGGEST"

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

    // ShareSheet / Data export-import wire extras
    const val EXTRA_OPERATION = "extra_operation"
    const val EXTRA_ACTIONS = "extra_actions"
    const val EXTRA_CAPABILITIES = "extra_capabilities"
    const val EXTRA_POLICY_MODE = "extra_policy_mode"
    const val EXTRA_MIME_TYPE = "extra_mime_type"
    const val EXTRA_SUGGESTED_FILE_NAME = "extra_suggested_file_name"
    const val EXTRA_SHA256 = "extra_sha256"
    const val EXTRA_ALLOW_MULTI = "extra_allow_multi"
    const val EXTRA_URI = "extra_uri"
    const val EXTRA_SHARE_STATUS = "extra_share_status"
    const val EXTRA_DENIED_LAYER = "extra_denied_layer"
    const val EXTRA_RESULT_MESSAGE = "extra_result_message"
    const val EXTRA_OUTPUT_URIS = "extra_output_uris"

    const val ERROR_SUPERCORE_UNAVAILABLE = "SUPERCORE_UNAVAILABLE"
    const val ERROR_MISSING_CLIENT_ID = "MISSING_CLIENT_ID"
    const val ERROR_SERVICE_DISABLED = "SERVICE_DISABLED"
    const val ERROR_APP_ACCESS_DISABLED = "APP_ACCESS_DISABLED"
    const val ERROR_UNAUTHORIZED_CALLER = "UNAUTHORIZED_CALLER"
    const val ERROR_CALLER_PACKAGE_MISMATCH = "CALLER_PACKAGE_MISMATCH"
    const val ERROR_PERMISSION_MISSING = "PERMISSION_MISSING"
    const val ERROR_PROVIDER_UNAVAILABLE = "PROVIDER_UNAVAILABLE"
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
