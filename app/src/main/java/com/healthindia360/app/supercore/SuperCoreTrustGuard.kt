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

    // Optional single-line fallback slot: paste real comma-separated SuperCore SHA-256 digest(s)
    // here once extracted from the signed APK or Play Console (leave empty to read BuildConfig only).
    private const val DEFAULT_ALLOWED_SHA256_CSV: String = ""

    private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")

    val ALLOWED_SHA256_HEX: List<String>
        get() = configuredDigests()

    fun configuredDigests(rawOverride: String? = null): List<String> {
        val raw = rawOverride
            ?: BuildConfig.SUPERCORE_TRUSTED_SHA256.takeIf { it.isNotBlank() }
            ?: DEFAULT_ALLOWED_SHA256_CSV
        return parseSha256Digests(raw)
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
                pm.getPackageInfo(targetPackage, PackageManager.GET_SIGNING_CERTIFICATES)
                val matched = allowedBytes.any { sha256 ->
                    pm.hasSigningCertificate(
                        targetPackage,
                        sha256,
                        PackageManager.CERT_INPUT_SHA256
                    )
                }
                if (matched) {
                    SuperCoreTrustResult.Trusted
                } else {
                    SuperCoreTrustResult.UntrustedSignature(
                        "Installed $targetPackage signing certificate does not match configured SHA-256 allowlist."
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
                val matched = signatures.any { sig ->
                    val actual = digest.digest(sig.toByteArray())
                    allowedBytes.any { expected -> actual.contentEquals(expected) }
                }
                if (matched) {
                    SuperCoreTrustResult.Trusted
                } else {
                    SuperCoreTrustResult.UntrustedSignature(
                        "Installed $targetPackage signing certificate does not match configured SHA-256 allowlist."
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

    fun isTrustedSuperCoreInstalled(
        context: Context,
        rawDigestsOverride: String? = null
    ): Boolean = evaluateTrust(context, rawDigestsOverride) is SuperCoreTrustResult.Trusted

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
