package com.haryanvifraud.guard.recording

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.haryanvifraud.guard.models.RecordingCandidate

sealed class DiscoveryResult {
    data class Waiting(val reason: String) : DiscoveryResult()
    data class GrowingLocked(val candidate: RecordingCandidate) : DiscoveryResult()
    data class NeedsUserSelection(val candidates: List<RecordingCandidate>) : DiscoveryResult()
    data class DirectoryUnavailable(val reason: String) : DiscoveryResult()
}

/**
 * Pure JVM-testable candidate matcher that correlates SAF directory snapshots
 * against the call start time and observed byte growth.
 */
class RecordingCandidateMatcher(
    private val callStartTimeMs: Long,
    private val timestampToleranceMs: Long = 10_000L
) {
    private val previousSizes = mutableMapOf<String, Long>()
    var lockedUri: String? = null
        private set

    fun lockCandidate(uriString: String) {
        lockedUri = uriString
    }

    fun reset() {
        previousSizes.clear()
        lockedUri = null
    }

    fun evaluate(scannedFiles: List<RecordingCandidate>): DiscoveryResult {
        // 1. If a recording is already locked for this call session, stay locked to it.
        val currentLocked = lockedUri
        if (currentLocked != null) {
            val match = scannedFiles.firstOrNull { it.uriString == currentLocked }
            if (match != null) {
                val prev = previousSizes[match.uriString] ?: match.sizeBytes
                val growth = (match.sizeBytes - prev).coerceAtLeast(0L)
                previousSizes[match.uriString] = match.sizeBytes
                return DiscoveryResult.GrowingLocked(match.copy(growthBytes = growth))
            }
            // Handle potential file rename by checking newly growing files correlated with callStartTimeMs
            lockedUri = null
        }

        // 2. Filter strictly to files modified around/after call start time (never pick historical recordings)
        val eligible = scannedFiles.filter { candidate ->
            candidate.lastModifiedMs >= (callStartTimeMs - timestampToleranceMs) &&
                AudioFormatInspector.isSupportedAudioExtension(candidate.displayName)
        }

        if (eligible.isEmpty()) {
            return DiscoveryResult.Waiting("No call recording created since call started.")
        }

        // Compute growth since last poll
        val withGrowth = eligible.map { candidate ->
            val prev = previousSizes[candidate.uriString]
            val growth = if (prev != null) (candidate.sizeBytes - prev).coerceAtLeast(0L) else 0L
            previousSizes[candidate.uriString] = candidate.sizeBytes
            candidate.copy(growthBytes = growth)
        }

        val growing = withGrowth.filter { it.growthBytes > 0L && it.sizeBytes > 0L }
        if (growing.size == 1) {
            val chosen = growing.first()
            lockedUri = chosen.uriString
            return DiscoveryResult.GrowingLocked(chosen)
        }

        if (growing.size > 1) {
            return DiscoveryResult.NeedsUserSelection(growing.sortedByDescending { it.lastModifiedMs })
        }

        // Not yet observed growth between two polls; wait unless multiple newly-created non-empty files exist
        return if (withGrowth.size == 1) {
            DiscoveryResult.Waiting("Found '${withGrowth.first().displayName}'; verifying active growth...")
        } else {
            DiscoveryResult.Waiting("Found ${withGrowth.size} recent audio files; checking which file is actively growing...")
        }
    }
}

class RecordingMonitor(private val context: Context) {

    fun isTreeUriAccessible(treeUriString: String): Boolean {
        if (treeUriString.isBlank()) return false
        return try {
            val uri = Uri.parse(treeUriString)
            val hasPersistedGrant = context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission
            }
            val root = DocumentFile.fromTreeUri(context, uri)
            hasPersistedGrant && root != null && root.exists() && root.canRead()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Recursively scan the user-authorized SAF directory (up to depth 4 for OEM subfolders).
     * Never scans outside the authorized tree URI.
     */
    fun scanAudioFiles(treeUriString: String, maxDepth: Int = 4): Result<List<RecordingCandidate>> {
        if (treeUriString.isBlank()) {
            return Result.failure(IllegalStateException("Recording directory is not configured."))
        }
        return try {
            val uri = Uri.parse(treeUriString)
            val root = DocumentFile.fromTreeUri(context, uri)
                ?: return Result.failure(IllegalStateException("Cannot open authorized directory URI."))
            if (!root.exists() || !root.canRead()) {
                return Result.failure(SecurityException("Read access to recording directory was revoked or unavailable."))
            }

            val results = mutableListOf<RecordingCandidate>()
            collectAudioFilesRecursive(root, depth = 0, maxDepth = maxDepth, out = results)
            Result.success(results.sortedByDescending { it.lastModifiedMs })
        } catch (e: SecurityException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun collectAudioFilesRecursive(
        dir: DocumentFile,
        depth: Int,
        maxDepth: Int,
        out: MutableList<RecordingCandidate>
    ) {
        if (depth > maxDepth) return
        val children = try {
            dir.listFiles()
        } catch (_: Exception) {
            emptyArray()
        }

        for (child in children) {
            if (child.isDirectory) {
                collectAudioFilesRecursive(child, depth + 1, maxDepth, out)
            } else if (child.isFile) {
                val name = child.name ?: continue
                if (!AudioFormatInspector.isSupportedAudioExtension(name)) continue
                out.add(
                    RecordingCandidate(
                        uriString = child.uri.toString(),
                        displayName = name,
                        sizeBytes = child.length().coerceAtLeast(0L),
                        lastModifiedMs = child.lastModified(),
                        mimeType = child.type ?: AudioFormatInspector.mimeForExtension(name)
                    )
                )
            }
        }
    }
}
