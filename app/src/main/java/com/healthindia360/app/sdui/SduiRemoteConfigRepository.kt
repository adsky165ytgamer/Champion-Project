package com.healthindia360.app.sdui

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import com.healthindia360.app.BuildConfig
import com.healthindia360.app.ai.ensureAppCheckConfigured
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class SduiSource(val label: String) {
    LOCAL_COMPILED_DEFAULT("Local Default"),
    REMOTE_CONFIG("Remote Config"),
    FALLBACK_AFTER_INVALID("Fallback (Invalid RC)")
}

data class SduiDiagnostics(
    val source: SduiSource = SduiSource.LOCAL_COMPILED_DEFAULT,
    val schemaVersion: Int = SduiPayload.CURRENT_SCHEMA_VERSION,
    val layoutPreset: String = SduiDefaults.compiledFallback.layoutPreset,
    val componentCount: Int = SduiDefaults.compiledFallback.components.size,
    val lastFetchStatus: String = "Offline default loaded",
    val fallbackReason: String? = null,
    val lastFetchEpochMs: Long = 0L,
    val featureFlags: Map<String, String> = mapOf(
        "sdui_enabled" to "true",
        "pull_sync_parked" to "true",
        "maps_zero_billing_fallback" to "true"
    )
)

data class SduiState(
    val payload: SduiPayload = SduiDefaults.compiledFallback,
    val diagnostics: SduiDiagnostics = SduiDiagnostics(),
    val isFetching: Boolean = false
)

/**
 * Fallback-first Firebase Remote Config repository (Spark plan: up to 100k fetches/day).
 *
 * Always emits in-app compiled defaults synchronously on cold start so offline launches
 * render immediately with zero network wait. Lazy Firebase init prevents crashes in unit tests.
 */
class SduiRemoteConfigRepository(
    private val appContext: Context? = null,
    private val remoteConfigProvider: (() -> FirebaseRemoteConfig?) = {
        runCatching {
            val ctx = appContext?.applicationContext
            if (ctx != null) {
                if (FirebaseApp.getApps(ctx).isEmpty()) {
                    FirebaseApp.initializeApp(ctx)
                }
                ensureAppCheckConfigured(ctx)
            }
            FirebaseRemoteConfig.getInstance()
        }.getOrNull()
    }
) {
    private val _state = MutableStateFlow(SduiState())
    val state: StateFlow<SduiState> = _state.asStateFlow()

    private val serializer = Json { encodeDefaults = true }
    private val defaultPayloadJson: String by lazy {
        serializer.encodeToString(SduiDefaults.compiledFallback)
    }

    @Volatile
    private var defaultsConfigured = false

    private suspend fun ensureConfigured(): FirebaseRemoteConfig? {
        val rc = remoteConfigProvider() ?: return null
        if (!defaultsConfigured) {
            val minInterval = if (BuildConfig.DEBUG) DEBUG_MIN_FETCH_INTERVAL_SECONDS else DEFAULT_MIN_FETCH_INTERVAL_SECONDS
            val settings = FirebaseRemoteConfigSettings.Builder()
                .setMinimumFetchIntervalInSeconds(minInterval)
                .setFetchTimeoutInSeconds(FETCH_TIMEOUT_SECONDS)
                .build()
            rc.setConfigSettingsAsync(settings).await()
            rc.setDefaultsAsync(
                mapOf(
                    SduiDefaults.REMOTE_CONFIG_KEY to defaultPayloadJson,
                    KEY_PULL_SYNC_PARKED to true,
                    KEY_SDUI_ENABLED to true,
                    KEY_MAPS_ZERO_BILLING_FALLBACK to true
                )
            ).await()
            defaultsConfigured = true
        }
        return rc
    }

    suspend fun fetchAndActivate(forceRefresh: Boolean = false): SduiState {
        _state.value = _state.value.copy(isFetching = true)
        return try {
            val rc = ensureConfigured()
            if (rc == null) {
                val next = SduiState(
                    payload = SduiDefaults.compiledFallback,
                    diagnostics = _state.value.diagnostics.copy(
                        source = SduiSource.LOCAL_COMPILED_DEFAULT,
                        lastFetchStatus = "Remote Config unavailable (using local defaults)",
                        lastFetchEpochMs = System.currentTimeMillis()
                    ),
                    isFetching = false
                )
                _state.value = next
                return next
            }

            if (forceRefresh) {
                rc.fetch(0L).await()
                rc.activate().await()
            } else {
                rc.fetchAndActivate().await()
            }

            val sduiEnabled = runCatching { rc.getBoolean(KEY_SDUI_ENABLED) }.getOrDefault(true)
            val pullSyncParked = runCatching { rc.getBoolean(KEY_PULL_SYNC_PARKED) }.getOrDefault(true)
            val zeroBillingMaps = runCatching { rc.getBoolean(KEY_MAPS_ZERO_BILLING_FALLBACK) }.getOrDefault(true)

            val flags = mapOf(
                "sdui_enabled" to sduiEnabled.toString(),
                "pull_sync_parked" to pullSyncParked.toString(),
                "maps_zero_billing_fallback" to zeroBillingMaps.toString()
            )

            if (!sduiEnabled) {
                val next = SduiState(
                    payload = SduiDefaults.compiledFallback,
                    diagnostics = SduiDiagnostics(
                        source = SduiSource.LOCAL_COMPILED_DEFAULT,
                        schemaVersion = SduiDefaults.compiledFallback.schemaVersion,
                        layoutPreset = SduiDefaults.compiledFallback.layoutPreset,
                        componentCount = SduiDefaults.compiledFallback.components.size,
                        lastFetchStatus = "SDUI disabled by Remote Config flag",
                        fallbackReason = "sdui_enabled=false",
                        lastFetchEpochMs = System.currentTimeMillis(),
                        featureFlags = flags
                    ),
                    isFetching = false
                )
                _state.value = next
                return next
            }

            val configValue = rc.getValue(SduiDefaults.REMOTE_CONFIG_KEY)
            val isFromRemote = configValue.source == FirebaseRemoteConfig.VALUE_SOURCE_REMOTE
            val rawJson = configValue.asString()
            val validation = SduiValidator.parseAndValidate(rawJson)
            val next = when (validation) {
                is SduiValidationResult.Valid -> {
                    val resolvedSource = if (isFromRemote) SduiSource.REMOTE_CONFIG else SduiSource.LOCAL_COMPILED_DEFAULT
                    val statusMsg = if (isFromRemote) {
                        "Activated (${validation.payload.components.size} components)"
                    } else {
                        "Local default (publish ${SduiDefaults.REMOTE_CONFIG_KEY} in Console)"
                    }
                    SduiState(
                        payload = validation.payload,
                        diagnostics = SduiDiagnostics(
                            source = resolvedSource,
                            schemaVersion = validation.payload.schemaVersion,
                            layoutPreset = validation.payload.layoutPreset,
                            componentCount = validation.payload.components.size,
                            lastFetchStatus = statusMsg,
                            fallbackReason = null,
                            lastFetchEpochMs = System.currentTimeMillis(),
                            featureFlags = flags
                        ),
                        isFetching = false
                    )
                }
                is SduiValidationResult.Fallback -> {
                    Log.w(TAG, "SDUI fallback activated: ${validation.reason}")
                    SduiState(
                        payload = validation.payload,
                        diagnostics = SduiDiagnostics(
                            source = SduiSource.FALLBACK_AFTER_INVALID,
                            schemaVersion = validation.payload.schemaVersion,
                            layoutPreset = validation.payload.layoutPreset,
                            componentCount = validation.payload.components.size,
                            lastFetchStatus = "Fallback active",
                            fallbackReason = validation.reason,
                            lastFetchEpochMs = System.currentTimeMillis(),
                            featureFlags = flags
                        ),
                        isFetching = false
                    )
                }
            }
            _state.value = next
            next
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Remote Config fetch skipped/offline: ${e.message}")
            val next = _state.value.copy(
                diagnostics = _state.value.diagnostics.copy(
                    lastFetchStatus = "Offline / cached fallback (${e.message?.take(48) ?: "network"})",
                    lastFetchEpochMs = System.currentTimeMillis()
                ),
                isFetching = false
            )
            _state.value = next
            next
        }
    }

    /** Test/diagnostic hook to verify fallback handling deterministically without network. */
    fun applyRawPayloadForVerification(rawJson: String?): SduiValidationResult {
        val result = SduiValidator.parseAndValidate(rawJson)
        _state.value = when (result) {
            is SduiValidationResult.Valid -> SduiState(
                payload = result.payload,
                diagnostics = SduiDiagnostics(
                    source = SduiSource.REMOTE_CONFIG,
                    schemaVersion = result.payload.schemaVersion,
                    layoutPreset = result.payload.layoutPreset,
                    componentCount = result.payload.components.size,
                    lastFetchStatus = "Verified payload",
                    lastFetchEpochMs = System.currentTimeMillis()
                )
            )
            is SduiValidationResult.Fallback -> SduiState(
                payload = result.payload,
                diagnostics = SduiDiagnostics(
                    source = SduiSource.FALLBACK_AFTER_INVALID,
                    schemaVersion = result.payload.schemaVersion,
                    layoutPreset = result.payload.layoutPreset,
                    componentCount = result.payload.components.size,
                    lastFetchStatus = "Fallback active",
                    fallbackReason = result.reason,
                    lastFetchEpochMs = System.currentTimeMillis()
                )
            )
        }
        return result
    }

    companion object {
        private const val TAG = "SduiRemoteConfig"
        private const val DEBUG_MIN_FETCH_INTERVAL_SECONDS = 60L
        private const val DEFAULT_MIN_FETCH_INTERVAL_SECONDS = 43_200L // 12h (Spark plan friendly)
        private const val FETCH_TIMEOUT_SECONDS = 8L
        private const val KEY_SDUI_ENABLED = "hi360_sdui_enabled"
        private const val KEY_PULL_SYNC_PARKED = "hi360_pull_sync_parked"
        private const val KEY_MAPS_ZERO_BILLING_FALLBACK = "hi360_maps_zero_billing_fallback"
    }
}
