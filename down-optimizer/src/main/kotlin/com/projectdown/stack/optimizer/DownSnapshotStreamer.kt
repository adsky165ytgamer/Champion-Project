package com.projectdown.stack.optimizer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class StreamedGzipEnvelope(
    val compressedBytes: ByteArray,
    val uncompressedSizeBytes: Int,
    val compressedSizeBytes: Int,
    val sha256Hex: String
) {
    val sizeLabel: String
        get() = DownSnapshotStreamer.formatBytes(compressedSizeBytes)
}

/**
 * Bounded GZIP snapshot streamer with zip-bomb protection, SHA-256 integrity hashing,
 * and explicit [teardown] for memory/thermal pressure relief.
 */
class DownSnapshotStreamer(
    val defaultMaxUncompressedBytes: Int = 2 * 1024 * 1024,
    val defaultMaxCompressedBytes: Int = 512 * 1024
) {
    private val activeStreams = AtomicInteger(0)
    private val lastCompressedSizeBytes = AtomicLong(0L)
    @Volatile
    private var lastChecksumHex: String? = null

    fun compress(
        rawBytes: ByteArray,
        maxUncompressedBytes: Int = defaultMaxUncompressedBytes,
        maxCompressedBytes: Int = defaultMaxCompressedBytes
    ): Result<StreamedGzipEnvelope> {
        if (rawBytes.size > maxUncompressedBytes) {
            return Result.failure(
                IllegalArgumentException(
                    "Snapshot exceeds uncompressed cap (${formatBytes(rawBytes.size)} > ${formatBytes(maxUncompressedBytes)})"
                )
            )
        }
        activeStreams.incrementAndGet()
        return try {
            val out = ByteArrayOutputStream(minOf(rawBytes.size, 8192).coerceAtLeast(64))
            GZIPOutputStream(out).use { gzip ->
                gzip.write(rawBytes)
            }
            val compressed = out.toByteArray()
            if (compressed.size > maxCompressedBytes) {
                return Result.failure(
                    IllegalStateException(
                        "Compressed snapshot exceeds cap (${formatBytes(compressed.size)} > ${formatBytes(maxCompressedBytes)})"
                    )
                )
            }
            val digest = sha256(compressed)
            lastCompressedSizeBytes.set(compressed.size.toLong())
            lastChecksumHex = digest
            Result.success(
                StreamedGzipEnvelope(
                    compressedBytes = compressed,
                    uncompressedSizeBytes = rawBytes.size,
                    compressedSizeBytes = compressed.size,
                    sha256Hex = digest
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            activeStreams.decrementAndGet()
        }
    }

    fun decompress(
        compressedBytes: ByteArray,
        maxCompressedBytes: Int = defaultMaxCompressedBytes,
        maxUncompressedBytes: Int = defaultMaxUncompressedBytes
    ): Result<ByteArray> {
        if (compressedBytes.size > maxCompressedBytes) {
            return Result.failure(
                IllegalArgumentException(
                    "Compressed stream exceeds cap (${formatBytes(compressedBytes.size)} > ${formatBytes(maxCompressedBytes)})"
                )
            )
        }
        activeStreams.incrementAndGet()
        return try {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var total = 0
            GZIPInputStream(ByteArrayInputStream(compressedBytes)).use { gzip ->
                while (true) {
                    val read = gzip.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxUncompressedBytes) {
                        return Result.failure(
                            IllegalStateException(
                                "Decompressed stream exceeded safety cap (${formatBytes(maxUncompressedBytes)})"
                            )
                        )
                    }
                    out.write(buffer, 0, read)
                }
            }
            Result.success(out.toByteArray())
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            activeStreams.decrementAndGet()
        }
    }

    fun lastSizeLabel(): String = formatBytes(lastCompressedSizeBytes.get().toInt())

    fun lastChecksum(): String? = lastChecksumHex

    /** Releases transient telemetry/checksum state when tearing down a stream or under memory pressure. */
    fun teardown() {
        lastChecksumHex = null
        lastCompressedSizeBytes.set(0L)
    }

    companion object {
        fun sha256(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append(String.format(Locale.US, "%02x", b))
            }
            return sb.toString()
        }

        fun formatBytes(byteCount: Int): String {
            val safe = byteCount.coerceAtLeast(0)
            return when {
                safe == 0 -> "0 B"
                safe < 1024 -> "$safe B"
                safe < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
                else -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            }
        }
    }
}
