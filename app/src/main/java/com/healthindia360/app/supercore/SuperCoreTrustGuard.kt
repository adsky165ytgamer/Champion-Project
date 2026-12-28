package com.healthindia360.app.supercore

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.healthindia360.app.BuildConfig
import java.security.MessageDigest
import java.util.Locale

sealed interface SuperCoreTrustResult {
    data object Trusted : SuperCoreTrustResult
    data object MissingFingerprintConfig : SuperCoreTrustResult
    data object BrokerNotInstalled : SuperCoreTrustResult
    data class UntrustedSignature(val reason: String) : SuperCoreTrustResult
}

/**
 * Verifies that `com.supercore.app` is installed and signed with a configured SHA-256 certificate.
 *
 * No placeholder fingerprints are hardcoded. Supply comma-separated SHA-256 digests (with or
 * without colons) via either:
 * - Gradle property: `-PsuperCoreTrustedSha256=<sha256>` (or in `gradle.properties`)
 * - Environment variable: `SUPERCORE_TRUSTED_SHA256=<sha256>`
 * - Or directly in [DEFAULT_ALLOWED_SHA256_CSV] once extracted from the SuperCore APK / Play Console.
 *
 * If no valid 64-hex-char SHA-256 digest is configured, verification fails closed with
 * [SuperCoreTrustResult.MissingFingerprintConfig].
 */
object SuperCoreTrustGuard {

    const val SUPERCORE_PACKAGE = SuperCoreContract.SUPERCORE_PACKAGE

    // Verified SHA-256 signing certificate fingerprint for com.supercore.app.
    // BuildConfig.SUPERCORE_TRUSTED_SHA256 overrides this when supplied via Gradle/CI.
    private const val DEFAULT_ALLOWED_SHA256_CSV: String =
        "EB:60:5A:B5:C9:C4:1F:9E:9B:D4:13:B0:25:D1:F5:9F:1E:EF:41:59:9E:4E:07:C4:A9:6C:35:08:68:AD:1B:E4"

    private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")

    val ALLOWED_SHA256_HEX: List<String>
        get() = configuredDigests()

    fun configuredDigests(rawOverride: String? = null): List<String> {
        if (rawOverride != null) {
            return parseSha256Digests(rawOverride)
        }
        val combined = buildString {
            append(DEFAULT_ALLOWED_SHA256_CSV)
            if (BuildConfig.SUPERCORE_TRUSTED_SHA256.isNotBlank()) {
                append(',')
                append(BuildConfig.SUPERCORE_TRUSTED_SHA256)
            }
        }
        return parseSha256Digests(combined)
    }

    fun hasConfiguredFingerprints(rawOverride: String? = null): Boolean =
        configuredDigests(rawOverride).isNotEmpty()

    /**
     * Parses comma/semicolon/whitespace-separated SHA-256 digests into normalized lowercase
     * 64-character hex strings with colons stripped. Invalid entries are ignored.
     */
    fun parseSha256Digests(raw: String): List<String> =
        raw.split(',', ';', '\n', '\r', ' ', '\t')
            .asSequence()
            .map { it.replace(":", "").trim().lowercase(Locale.US) }
            .filter { SHA256_HEX_REGEX.matches(it) }
            .distinct()
            .toList()

    fun evaluateTrust(
        context: Context,
        rawDigestsOverride: String? = null
    ): SuperCoreTrustResult {
        val allowedBytes = configuredDigests(rawDigestsOverride)
            .mapNotNull(::hexToBytesOrNull)
        if (allowedBytes.isEmpty()) {
            return SuperCoreTrustResult.MissingFingerprintConfig
        }

        val pm = context.packageManager
            ?: return SuperCoreTrustResult.UntrustedSignature("PackageManager unavailable.")
        val targetPackage = SuperCoreContract.SUPERCORE_PACKAGE

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(targetPackage, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                val certSignatures = buildList {
                    signingInfo?.apkContentsSigners?.let { addAll(it) }
                    signingInfo?.signingCertificateHistory?.let { addAll(it) }
                    if (isEmpty()) {
                        @Suppress("DEPRECATION")
                        info.signatures?.let { addAll(it) }
                    }
                }
                val digest = MessageDigest.getInstance("SHA-256")
                val actualDigests = certSignatures
                    .map { bytesToColonHex(digest.digest(it.toByteArray())) }
                    .distinct()
                val matchedByPm = allowedBytes.any { sha256 ->
                    runCatching {
                        pm.hasSigningCertificate(
                            targetPackage,
                            sha256,
                            PackageManager.CERT_INPUT_SHA256
                        )
                    }.getOrDefault(false)
                }
                val matched = matchedByPm || certSignatures.any { sig ->
                    val actual = digest.digest(sig.toByteArray())
                    allowedBytes.any { expected -> actual.contentEquals(expected) }
                }
                if (matched) {
                    SuperCoreTrustResult.Trusted
                } else {
                    val expectedSummary = allowedBytes.joinToString { bytesToColonHex(it) }
                    val actualSummary = if (actualDigests.isEmpty()) "none" else actualDigests.joinToString()
                    SuperCoreTrustResult.UntrustedSignature(
                        "Installed $targetPackage SHA-256 [$actualSummary] does not match pinned [$expectedSummary]."
                    )
                }
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(targetPackage, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                val signatures = info.signatures
                    ?: return SuperCoreTrustResult.UntrustedSignature(
                        "Installed $targetPackage exposes no signing certificates."
                    )
                val digest = MessageDigest.getInstance("SHA-256")
                val actualDigests = signatures
                    .map { bytesToColonHex(digest.digest(it.toByteArray())) }
                    .distinct()
                val matched = signatures.any { sig ->
                    val actual = digest.digest(sig.toByteArray())
                    allowedBytes.any { expected -> actual.contentEquals(expected) }
                }
                if (matched) {
                    SuperCoreTrustResult.Trusted
                } else {
                    val expectedSummary = allowedBytes.joinToString { bytesToColonHex(it) }
                    val actualSummary = if (actualDigests.isEmpty()) "none" else actualDigests.joinToString()
                    SuperCoreTrustResult.UntrustedSignature(
                        "Installed $targetPackage SHA-256 [$actualSummary] does not match pinned [$expectedSummary]."
                    )
                }
            }
        } catch (_: PackageManager.NameNotFoundException) {
            SuperCoreTrustResult.BrokerNotInstalled
        } catch (error: SecurityException) {
            SuperCoreTrustResult.UntrustedSignature(
                error.message ?: "SecurityException verifying $targetPackage signature."
            )
        } catch (error: Throwable) {
            SuperCoreTrustResult.UntrustedSignature(
                error.message ?: "Failed verifying $targetPackage signature."
            )
        }
    }

    private fun bytesToColonHex(bytes: ByteArray): String =
        bytes.joinToString(":") { byte -> "%02X".format(Locale.US, byte) }

    fun isTrustedSuperCoreInstalled(
        context: Context,
        rawDigestsOverride: String? = null
    ): Boolean = evaluateTrust(context, rawDigestsOverride) is SuperCoreTrustResult.Trusted

    fun isSuperCoreTrusted(context: Context): Boolean =
        isTrustedSuperCoreInstalled(context)

    /**
     * Reads the currently installed HealthIndia360 APK's signing SHA-256 digest (colon-separated hex)
     * so trust/pin mismatches against SuperCore's `CallerIdentityVerifier` surface an actionable diagnostic.
     */
    fun callerSigningSha256(context: Context): String? {
        val pm = context.packageManager ?: return null
        val pkg = context.packageName
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                val sig = signingInfo?.apkContentsSigners?.firstOrNull()
                    ?: signingInfo?.signingCertificateHistory?.firstOrNull()
                    ?: @Suppress("DEPRECATION") info.signatures?.firstOrNull()
                sig?.let { bytesToColonHex(digest.digest(it.toByteArray())) }
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                val sig = info.signatures?.firstOrNull()
                sig?.let { bytesToColonHex(digest.digest(it.toByteArray())) }
            }
        }.getOrNull()
    }

    fun callerPinMismatchDiagnostic(context: Context, extraError: String? = null): String {
        val callerSha = callerSigningSha256(context)
        val reasonCode = extraError?.takeIf { it.isNotBlank() } ?: SuperCoreContract.ERROR_UNAUTHORIZED_CALLER
        return if (callerSha != null) {
            "Caller verification failed ($reasonCode) for ${context.packageName}; " +
                "installed APK SHA-256 [$callerSha] may not match SuperCore CallerIdentityVerifier pins."
        } else {
            "Caller verification failed ($reasonCode) for ${context.packageName}; " +
                "signing certificate may not match SuperCore CallerIdentityVerifier pins."
        }
    }

    internal fun hexToBytesOrNull(hex: String): ByteArray? {
        val normalized = hex.replace(":", "").trim().lowercase(Locale.US)
        if (!SHA256_HEX_REGEX.matches(normalized)) return null
        val out = ByteArray(normalized.length / 2)
        for (i in out.indices) {
            val hi = normalized[i * 2].digitToIntOrNull(16) ?: return null
            val lo = normalized[i * 2 + 1].digitToIntOrNull(16) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}
