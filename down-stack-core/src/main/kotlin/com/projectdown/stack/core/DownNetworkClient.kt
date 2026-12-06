package com.projectdown.stack.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Pre-configured OkHttp + kotlinx.serialization networking client.
 * Cache size and timeouts can be tuned by the adaptive device profile.
 */
class DownNetworkClient(
    cacheDir: File,
    cacheSizeMb: Long = 16L
) {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(cacheDir, "down_http_cache"), cacheSizeMb * 1024L * 1024L))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun getString(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "HTTP ${resp.code} from $url" }
                resp.body?.string().orEmpty()
            }
        }
    }
}
