package com.haryanvifraud.guard.recording

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

sealed class SnapshotResult {
    data class Ready(
        val tempFile: File,
        val inspection: AudioInspectionResult,
        val sizeBytes: Long
    ) : SnapshotResult()

    data class Skipped(val reason: String, val isFormatLimitation: Boolean = false) : SnapshotResult()
    data class Error(val reason: String) : SnapshotResult()
}

class SnapshotExtractor(private val context: Context) {

    private val snapshotDir: File
        get() = File(context.cacheDir, "snapshots").apply { mkdirs() }

    /**
     * Copy an authorized content URI read-only into an app-private temporary snapshot file
     * and verify that it is non-empty, within limits, and independently decodable.
     *
     * Never modifies, truncates, locks, renames, or deletes the original recording.
     */
    fun extractAndValidateSnapshot(
        uriString: String,
        displayName: String,
        sessionId: String,
        sequenceNumber: Int,
        maxSnapshotSizeMb: Int
    ): SnapshotResult {
        val uri = try {
            Uri.parse(uriString)
        } catch (e: Exception) {
            return SnapshotResult.Error("Invalid recording URI: ${e.message}")
        }

        val ext = displayName.substringAfterLast('.', "wav").lowercase()
        val tempFile = File(snapshotDir, "snap_${sessionId}_${sequenceNumber}.$ext")
        val maxBytes = maxSnapshotSizeMb.toLong().coerceAtLeast(1L) * 1024L * 1024L

        return try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return SnapshotResult.Error("Unable to open read stream for active recording.")

            var totalCopied = 0L
            input.use { stream ->
                FileOutputStream(tempFile).use { fos ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        totalCopied += read
                        if (totalCopied > maxBytes) {
                            cleanupSnapshot(tempFile)
                            return SnapshotResult.Skipped(
                                "Recording size (${totalCopied / (1024 * 1024)} MB) exceeded configured snapshot limit (${maxSnapshotSizeMb} MB)."
                            )
                        }
                        fos.write(buffer, 0, read)
                    }
                    fos.flush()
                }
            }

            if (totalCopied == 0L) {
                cleanupSnapshot(tempFile)
                return SnapshotResult.Skipped("Snapshot is empty (0 bytes).")
            }

            val inspection = AudioFormatInspector.inspectSnapshotFile(tempFile, displayName)
            if (!inspection.isDecodable) {
                cleanupSnapshot(tempFile)
                return SnapshotResult.Skipped(
                    reason = inspection.diagnosticMessage,
                    isFormatLimitation = inspection.detectedFormat in setOf("m4a", "mp4", "3gp")
                )
            }

            SnapshotResult.Ready(
                tempFile = tempFile,
                inspection = inspection,
                sizeBytes = totalCopied
            )
        } catch (se: SecurityException) {
            cleanupSnapshot(tempFile)
            SnapshotResult.Error("Recording access permission denied or revoked: ${se.message}")
        } catch (e: Exception) {
            cleanupSnapshot(tempFile)
            SnapshotResult.Error("Failed to copy snapshot: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun cleanupSnapshot(file: File?) {
        try {
            if (file != null && file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun cleanupAllCachedSnapshots() {
        try {
            snapshotDir.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }
}

/**
 * Development-only helper to create and grow a valid PCM WAV file inside app-private cache
 * so the full snapshot pipeline can be tested end-to-end without making phone calls.
 */
object SyntheticGrowingAudioHelper {
    private const val SAMPLE_RATE = 8000
    private const val CHANNELS = 1
    private const val BITS_PER_SAMPLE = 16

    fun createOrResetSyntheticWav(context: Context): File {
        val dir = File(context.cacheDir, "dev_test").apply { mkdirs() }
        val file = File(dir, "synthetic_growing_call.wav")
        if (file.exists()) file.delete()
        writeWavHeader(file, 0)
        return file
    }

    fun appendSilentAudioSeconds(file: File, seconds: Int = 5) {
        val bytesPerSecond = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
        val chunk = ByteArray(bytesPerSecond * seconds)
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(raf.length())
            raf.write(chunk)
            val totalDataSize = (raf.length() - 44L).coerceAtLeast(0L).toInt()
            // Update RIFF size at offset 4 and data chunk size at offset 40
            raf.seek(4)
            raf.write(intToLittleEndian(36 + totalDataSize))
            raf.seek(40)
            raf.write(intToLittleEndian(totalDataSize))
        }
    }

    private fun writeWavHeader(file: File, dataSize: Int) {
        val byteRate = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
        val blockAlign = CHANNELS * (BITS_PER_SAMPLE / 8)
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(CHANNELS.toShort())
        buf.putInt(SAMPLE_RATE)
        buf.putInt(byteRate)
        buf.putShort(blockAlign.toShort())
        buf.putShort(BITS_PER_SAMPLE.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        FileOutputStream(file).use { it.write(buf.array()) }
    }

    private fun intToLittleEndian(value: Int): ByteArray {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
    }
}
