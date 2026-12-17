package com.projectdown.stack.core.credentials

import android.net.Uri
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

data class DownOidcConfig(
    val issuerUrl: String,
    val clientId: String,
    val redirectUri: String,
    val scopes: List<String> = listOf("openid", "profile", "email")
)

data class DownOidcDiscoveryDocument(
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val userInfoEndpoint: String? = null,
    val jwksUri: String? = null
)

data class DownOidcPkceSession(
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String,
    val nonce: String,
    val authorizationUrl: String
)

data class DownOidcTokens(
    val accessToken: String,
    val idToken: String?,
    val refreshToken: String?,
    val expiresInSeconds: Long?,
    val tokenType: String
)

class DownOidcClient(
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true }
) {

    suspend fun discover(config: DownOidcConfig): DownOidcDiscoveryDocument = withContext(Dispatchers.IO) {
        val base = config.issuerUrl.trimEnd('/')
        val discoveryUrl = "$base/.well-known/openid-configuration"
        val request = Request.Builder().url(discoveryUrl).get().build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw DownAuthException(
                    source = DownAuthErrorSource.OIDC,
                    code = "OIDC_DISCOVERY_HTTP_${response.code}",
                    message = "OIDC discovery failed with HTTP ${response.code}"
                )
            }
            val body = response.body?.string().orEmpty()
            val obj = json.parseToJsonElement(body) as? JsonObject
                ?: throw DownAuthException(
                    source = DownAuthErrorSource.OIDC,
                    code = "OIDC_DISCOVERY_INVALID_JSON",
                    message = "OIDC discovery response was not a JSON object."
                )

            val authEndpoint = obj.stringOrNull("authorization_endpoint")
                ?: throw DownAuthException(
                    source = DownAuthErrorSource.OIDC,
                    code = "OIDC_MISSING_AUTH_ENDPOINT",
                    message = "OIDC discovery missing authorization_endpoint."
                )
            val tokenEndpoint = obj.stringOrNull("token_endpoint")
                ?: throw DownAuthException(
                    source = DownAuthErrorSource.OIDC,
                    code = "OIDC_MISSING_TOKEN_ENDPOINT",
                    message = "OIDC discovery missing token_endpoint."
                )

            DownOidcDiscoveryDocument(
                authorizationEndpoint = authEndpoint,
                tokenEndpoint = tokenEndpoint,
                userInfoEndpoint = obj.stringOrNull("userinfo_endpoint"),
                jwksUri = obj.stringOrNull("jwks_uri")
            )
        }
    }

    fun createPkceAuthorizationRequest(
        config: DownOidcConfig,
        discovery: DownOidcDiscoveryDocument
    ): DownOidcPkceSession {
        val codeVerifier = randomBase64Url(32)
        val codeChallenge = sha256Base64Url(codeVerifier)
        val state = randomBase64Url(16)
        val nonce = randomBase64Url(16)

        val authUri = Uri.parse(discovery.authorizationEndpoint).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", config.clientId)
            .appendQueryParameter("redirect_uri", config.redirectUri)
            .appendQueryParameter("scope", config.scopes.joinToString(" "))
            .appendQueryParameter("state", state)
            .appendQueryParameter("nonce", nonce)
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()

        return DownOidcPkceSession(
            codeVerifier = codeVerifier,
            codeChallenge = codeChallenge,
            state = state,
            nonce = nonce,
            authorizationUrl = authUri
        )
    }

    suspend fun exchangeCode(
        config: DownOidcConfig,
        discovery: DownOidcDiscoveryDocument,
        authorizationCode: String,
        codeVerifier: String
    ): DownOidcTokens = withContext(Dispatchers.IO) {
        val formBody = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("client_id", config.clientId)
            .add("redirect_uri", config.redirectUri)
            .add("code", authorizationCode)
            .add("code_verifier", codeVerifier)
            .build()

        val request = Request.Builder()
            .url(discovery.tokenEndpoint)
            .post(formBody)
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw DownAuthException(
                    source = DownAuthErrorSource.OIDC,
                    code = "OIDC_TOKEN_HTTP_${response.code}",
                    message = "OIDC token exchange failed with HTTP ${response.code}"
                )
            }

            val obj = json.parseToJsonElement(body) as? JsonObject
                ?: throw DownAuthException(
                    source = DownAuthErrorSource.OIDC,
                    code = "OIDC_TOKEN_INVALID_JSON",
                    message = "OIDC token response was not a JSON object."
                )

            val accessToken = obj.stringOrNull("access_token")
                ?: throw DownAuthException(
                    source = DownAuthErrorSource.OIDC,
                    code = "OIDC_MISSING_ACCESS_TOKEN",
                    message = "OIDC token response missing access_token."
                )

            DownOidcTokens(
                accessToken = accessToken,
                idToken = obj.stringOrNull("id_token"),
                refreshToken = obj.stringOrNull("refresh_token"),
                expiresInSeconds = obj["expires_in"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.longOrNull,
                tokenType = obj.stringOrNull("token_type") ?: "Bearer"
            )
        }
    }

    internal fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    internal fun randomBase64Url(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        return this[key]
            ?.takeUnless { it is JsonNull }
            ?.jsonPrimitive
            ?.contentOrNull
            ?.takeIf { it.isNotBlank() }
    }
}
