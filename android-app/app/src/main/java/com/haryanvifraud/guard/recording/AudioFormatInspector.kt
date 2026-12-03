package com.haryanvifraud.guard.recording

import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.FileInputStream

data class AudioInspectionResult(
    val isValidContainer: Boolean,
    val isDecodable: Boolean,
    val detectedFormat: String,
    val mimeType: String,
    val durationSeconds: Double? = null,
    val diagnosticMessage: String
)

object AudioFormatInspector {

    val SUPPORTED_EXTENSIONS = setOf(
        "wav", "mp3", "amr", "aac", "m4a", "mp4", "ogg", "opus", "3gp", "flac", "webm"
    )

    fun isSupportedAudioExtension(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_EXTENSIONS
    }

    fun mimeForExtension(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "wav" -> "audio/wav"
            "mp3" -> "audio/mpeg"
            "amr" -> "audio/amr"
            "aac" -> "audio/aac"
            "m4a" -> "audio/m4a"
            "mp4" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "3gp" -> "audio/3gpp"
            "flac" -> "audio/flac"
            "webm" -> "audio/webm"
            else -> "application/octet-stream"
        }
    }

    /**
     * Pure container header validation (safe to run in JVM unit tests).
     */
    fun inspectHeaderBytes(
        sampleBytes: ByteArray,
        totalSizeBytes: Long,
        fileName: String,
        hasMoovOrMoofAtom: Boolean? = null
    ): AudioInspectionResult {
        if (totalSizeBytes <= 0L || sampleBytes.isEmpty()) {
            return AudioInspectionResult(
                isValidContainer = false,
                isDecodable = false,
                detectedFormat = "empty",
                mimeType = mimeForExtension(fileName),
                diagnosticMessage = "File is empty (0 bytes)."
            )
        }

        val ext = fileName.substringAfterLast('.', "").lowercase()
        val header = sampleBytes.take(64).toByteArray()

        // RIFF / WAVE
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'A'.code.toByte() &&
            header[10] == 'V'.code.toByte() &&
            header[11] == 'E'.code.toByte()
        ) {
            val valid = totalSizeBytes >= 44L
            return AudioInspectionResult(
                isValidContainer = valid,
                isDecodable = valid,
                detectedFormat = "wav",
                mimeType = "audio/wav",
                diagnosticMessage = if (valid) {
                    "Valid RIFF/WAVE container."
                } else {
                    "Incomplete WAV header (< 44 bytes)."
                }
            )
        }

        // AMR / AMR-WB
        val headerAscii = header.decodeToString()
        if (headerAscii.startsWith("#!AMR-WB\n") || headerAscii.startsWith("#!AMR\n")) {
            val hasFrames = totalSizeBytes > 12L
            return AudioInspectionResult(
                isValidContainer = hasFrames,
                isDecodable = hasFrames,
                detectedFormat = "amr",
                mimeType = if (headerAscii.startsWith("#!AMR-WB")) "audio/amr-wb" else "audio/amr",
                diagnosticMessage = if (hasFrames) "Valid AMR frame stream." else "AMR header only, no audio frames yet."
            )
        }

        // OGG / Opus
        if (header.size >= 4 && headerAscii.startsWith("OggS")) {
            return AudioInspectionResult(
                isValidContainer = true,
                isDecodable = true,
                detectedFormat = if (ext == "opus") "opus" else "ogg",
                mimeType = "audio/ogg",
                diagnosticMessage = "Valid Ogg container."
            )
        }

        // FLAC
        if (header.size >= 4 && headerAscii.startsWith("fLaC")) {
            return AudioInspectionResult(
                isValidContainer = true,
                isDecodable = true,
                detectedFormat = "flac",
                mimeType = "audio/flac",
                diagnosticMessage = "Valid FLAC stream."
            )
        }

        // WebM / EBML
        if (header.size >= 4 &&
            header[0] == 0x1A.toByte() &&
            header[1] == 0x45.toByte() &&
            header[2] == 0xDF.toByte() &&
            header[3] == 0xA3.toByte()
        ) {
            return AudioInspectionResult(
                isValidContainer = true,
                isDecodable = true,
                detectedFormat = "webm",
                mimeType = "audio/webm",
                diagnosticMessage = "Valid WebM/EBML container."
            )
        }

        // MP3 (ID3 or MPEG frame sync) or ADTS AAC
        val isSync = header.size >= 2 &&
            (header[0].toInt() and 0xFF) == 0xFF &&
            (header[1].toInt() and 0xE0) == 0xE0
        if (headerAscii.startsWith("ID3") || isSync) {
            val isAac = ext == "aac"
            return AudioInspectionResult(
                isValidContainer = true,
                isDecodable = true,
                detectedFormat = if (isAac) "aac" else "mp3",
                mimeType = if (isAac) "audio/aac" else "audio/mpeg",
                diagnosticMessage = if (isAac) "Valid ADTS AAC stream." else "Valid MP3 stream."
            )
        }

        // ISO Base Media (MP4 / M4A / 3GP)
        if (header.size >= 8 &&
            header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        ) {
            val fmt = when (ext) {
                "3gp" -> "3gp"
                "m4a" -> "m4a"
                else -> "mp4"
            }
            val mime = mimeForExtension(fileName.ifBlank { "call.$fmt" })
            if (hasMoovOrMoofAtom == false) {
                return AudioInspectionResult(
                    isValidContainer = false,
                    isDecodable = false,
                    detectedFormat = fmt,
                    mimeType = mime,
                    diagnosticMessage = "Unfinalized ${fmt.uppercase()} recording: missing 'moov'/'moof' metadata atom. " +
                        "Live mid-call decoding is blocked by container format; post-call analysis will run after the call ends."
                )
            }
            return AudioInspectionResult(
                isValidContainer = true,
                isDecodable = true,
                detectedFormat = fmt,
                mimeType = mime,
                diagnosticMessage = "ISO-BMFF container ($fmt) has ftyp header."
            )
        }

        // Fallback if extension is a known audio format
        if (isSupportedAudioExtension(fileName)) {
            return AudioInspectionResult(
                isValidContainer = true,
                isDecodable = true,
                detectedFormat = ext,
                mimeType = mimeForExtension(fileName),
                diagnosticMessage = "Extension .$ext detected; awaiting decoder verification."
            )
        }

        return AudioInspectionResult(
            isValidContainer = false,
            isDecodable = false,
            detectedFormat = "unknown",
            mimeType = "application/octet-stream",
            diagnosticMessage = "Unrecognized or unsupported audio format."
        )
    }

    /**
     * Full Android inspection: checks header bytes, checks moov/moof for MP4/M4A/3GP,
     * and runs MediaExtractor to confirm independent decodability and extract duration.
     */
    fun inspectSnapshotFile(file: File, originalFileName: String): AudioInspectionResult {
        if (!file.exists() || file.length() <= 0L) {
            return AudioInspectionResult(
                isValidContainer = false,
                isDecodable = false,
                detectedFormat = "empty",
                mimeType = mimeForExtension(originalFileName),
                diagnosticMessage = "Snapshot file does not exist or is empty."
            )
        }

        val size = file.length()
        val headBuffer = ByteArray(minOf(size, 64L).toInt())
        FileInputStream(file).use { fis ->
            fis.read(headBuffer)
        }

        val ext = originalFileName.substringAfterLast('.', "").lowercase()
        val hasMoovOrMoof: Boolean? = if (ext in setOf("m4a", "mp4", "3gp") ||
            (headBuffer.size >= 8 && headBuffer[4] == 'f'.code.toByte() && headBuffer[5] == 't'.code.toByte())
        ) {
            fileContainsAtom(file, "moov") || fileContainsAtom(file, "moof")
        } else {
            null
        }

        val headerResult = inspectHeaderBytes(headBuffer, size, originalFileName, hasMoovOrMoof)
        if (!headerResult.isValidContainer) {
            return headerResult
        }

        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackFound = false
            var extractedMime = headerResult.mimeType
            var durationSec: Double? = null

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackFound = true
                    extractedMime = mime
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        val durUs = format.getLong(MediaFormat.KEY_DURATION)
                        if (durUs > 0) {
                            durationSec = durUs / 1_000_000.0
                        }
                    }
                    break
                }
            }

            if (audioTrackFound) {
                AudioInspectionResult(
                    isValidContainer = true,
                    isDecodable = true,
                    detectedFormat = headerResult.detectedFormat,
                    mimeType = headerResult.mimeType,
                    durationSeconds = durationSec,
                    diagnosticMessage = "Verified decodable audio track ($extractedMime)" +
                        if (durationSec != null) " (${"%.1f".format(durationSec)}s)." else "."
                )
            } else {
                AudioInspectionResult(
                    isValidContainer = true,
                    isDecodable = false,
                    detectedFormat = headerResult.detectedFormat,
                    mimeType = headerResult.mimeType,
                    diagnosticMessage = "Container readable, but MediaExtractor found no decodable audio track yet."
                )
            }
        } catch (e: Exception) {
            val detail = if (headerResult.detectedFormat in setOf("m4a", "mp4", "3gp")) {
                "Format ${headerResult.detectedFormat.uppercase()} could not be decoded while call is ongoing (${e.message ?: "missing finalized metadata"}). Post-call fallback will analyze after recording completes."
            } else {
                "MediaExtractor failed to decode snapshot (${e.message ?: e.javaClass.simpleName})."
            }
            AudioInspectionResult(
                isValidContainer = headerResult.isValidContainer,
                isDecodable = false,
                detectedFormat = headerResult.detectedFormat,
                mimeType = headerResult.mimeType,
                diagnosticMessage = detail
            )
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun fileContainsAtom(file: File, atom: String): Boolean {
        val target = atom.toByteArray(Charsets.US_ASCII)
        val buffer = ByteArray(65536)
        var tail = ByteArray(0)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                val combined = tail + buffer.copyOf(read)
                for (i in 0..(combined.size - target.size)) {
                    var matched = true
                    for (j in target.indices) {
                        if (combined[i + j] != target[j]) {
                            matched = false
                            break
                        }
                    }
                    if (matched) return true
                }
                tail = if (combined.size >= target.size) {
                    combined.copyOfRange(combined.size - target.size + 1, combined.size)
                } else {
                    combined
                }
            }
        }
        return false
    }
}
