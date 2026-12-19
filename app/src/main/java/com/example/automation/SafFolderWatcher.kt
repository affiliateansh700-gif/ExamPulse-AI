package com.example.automation

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log

private const val TAG = "SafFolderWatcher"

const val TARGET_JSON_FILE_STEM = "exampulse_analysis_report"
const val TARGET_JSON_FILE_NAME = "exampulse_analysis_report.json"
const val TARGET_DIAGRAMS_JSON_FILE_STEM = "exampulse_diagrams"
const val TARGET_DIAGRAMS_JSON_FILE_NAME = "exampulse_diagrams.json"

data class WatchedAnalysisFile(
    val fileKey: String,
    val displayName: String,
    val content: String
)

private data class FileCandidate(
    val id: String,
    val displayName: String,
    val lastModifiedMs: Long,
    val sizeBytes: Long,
    val matchesTargetName: Boolean
)

object SafFolderWatcher {

    private val DUP_SUFFIX_REGEX = Regex(
        """(\s*\(\d+\)|-\d+|_\d+|\s+copy(\s*\(\d+\)|\s+\d+)?)$""",
        RegexOption.IGNORE_CASE
    )
    private val inspectedNonMatchingKeys = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 120
    }

    private fun isKnownNonMatching(key: String): Boolean = synchronized(inspectedNonMatchingKeys) {
        inspectedNonMatchingKeys.containsKey(key)
    }

    private fun markNonMatching(key: String) = synchronized(inspectedNonMatchingKeys) {
        inspectedNonMatchingKeys[key] = true
    }

    /**
     * Strips extensions and Android duplicate file suffixes such as " (1)", "(2)", "-1", " copy"
     * so repeated Gemini downloads (e.g. "exampulse_analysis_report (1).json") match reliably.
     */
    fun normalizeBaseStem(displayName: String): String {
        var stem = displayName.trim()
        val lastDot = stem.lastIndexOf('.')
        if (lastDot > 0) {
            stem = stem.substring(0, lastDot)
        }
        // Strip repeated duplicate suffixes like "exampulse_analysis_report (1) (2)"
        repeat(3) {
            stem = DUP_SUFFIX_REGEX.replace(stem.trim(), "").trim()
        }
        return stem.lowercase()
    }

    fun matchesTargetAnalysisFilename(
        displayName: String,
        expectedStem: String = TARGET_JSON_FILE_STEM
    ): Boolean {
        val lower = displayName.trim().lowercase()
        val hasSupportedExt = lower.endsWith(".json") || lower.endsWith(".txt") || lower.endsWith(".b64")
        if (!hasSupportedExt) return false

        val normalized = normalizeBaseStem(displayName)
        val expected = expectedStem.trim().lowercase()
        return normalized == expected || normalized.startsWith(expected)
    }

    /**
     * Queries the user-selected SAF directory for the newest matching `.json`, `.txt`, or `.b64` file
     * (prioritizing `exampulse_analysis_report` including duplicate `(1)`, `(2)` variants, sorted by
     * `lastModified DESC`).
     */
    fun findLatestUnprocessedAnalysisFile(
        context: Context,
        treeUri: Uri,
        alreadyProcessedKeys: Set<String>,
        expectedStem: String = TARGET_JSON_FILE_STEM
    ): WatchedAnalysisFile? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE
            )

            val candidates = mutableListOf<FileCandidate>()
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext()) {
                    val childId = if (idIdx != -1) cursor.getString(idIdx) ?: continue else continue
                    val name = if (nameIdx != -1) cursor.getString(nameIdx) ?: "" else ""
                    val lastMod = if (modIdx != -1) cursor.getLong(modIdx) else 0L
                    val size = if (sizeIdx != -1) cursor.getLong(sizeIdx) else 0L

                    val lower = name.lowercase()
                    val isSupportedExt = lower.endsWith(".json") || lower.endsWith(".txt") || lower.endsWith(".b64")
                    if (isSupportedExt && size in 50L..2_000_000L) {
                        val fileKey = "saf_${childId}_${lastMod}_$size"
                        if (!alreadyProcessedKeys.contains(fileKey) && !isKnownNonMatching(fileKey)) {
                            candidates.add(
                                FileCandidate(
                                    id = childId,
                                    displayName = name,
                                    lastModifiedMs = lastMod,
                                    sizeBytes = size,
                                    matchesTargetName = matchesTargetAnalysisFilename(name, expectedStem)
                                )
                            )
                        }
                    }
                }
            }

            // Prioritize matching filenames first, newest first, and check at most top 5 uninspected files
            val ordered = candidates.sortedWith(
                compareByDescending<FileCandidate> { it.matchesTargetName }
                    .thenByDescending { it.lastModifiedMs }
            ).take(5)

            for (candidate in ordered) {
                val fileKey = "saf_${candidate.id}_${candidate.lastModifiedMs}_${candidate.sizeBytes}"
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, candidate.id)
                val content = context.contentResolver.openInputStream(docUri)?.use { stream ->
                    stream.bufferedReader().use { it.readText() }
                }.orEmpty()

                if (GeminiAutomationBridge.containsCompleteStructuredPayload(content)) {
                    return WatchedAnalysisFile(
                        fileKey = fileKey,
                        displayName = candidate.displayName,
                        content = content
                    )
                } else {
                    markNonMatching(fileKey)
                }
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "SAF folder scan skipped: ${e.localizedMessage}")
            null
        }
    }

    /**
     * Zero-permission MediaStore.Downloads lookup for recent matching `.json`/`.txt` files
     * (Android 10+ / API 29+) sorting by newest modification time first and handling `(1)`, `(2)` duplicates.
     */
    fun findLatestDownloadInMediaStore(
        context: Context,
        sessionStartEpochMs: Long,
        alreadyProcessedKeys: Set<String>,
        expectedStem: String = TARGET_JSON_FILE_STEM
    ): WatchedAnalysisFile? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Downloads._ID,
                MediaStore.Downloads.DISPLAY_NAME,
                MediaStore.Downloads.DATE_MODIFIED,
                MediaStore.Downloads.SIZE
            )
            val minEpochSeconds = ((sessionStartEpochMs - 15_000L).coerceAtLeast(0L)) / 1000L
            val selection = "${MediaStore.Downloads.DATE_MODIFIED} >= ?"
            val selectionArgs = arrayOf(minEpochSeconds.toString())
            val sortOrder = "${MediaStore.Downloads.DATE_MODIFIED} DESC"

            val candidates = mutableListOf<FileCandidate>()
            context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Downloads._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                val modIdx = cursor.getColumnIndex(MediaStore.Downloads.DATE_MODIFIED)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Downloads.SIZE)

                while (cursor.moveToNext()) {
                    val rowId = if (idIdx != -1) cursor.getLong(idIdx) else continue
                    val name = if (nameIdx != -1) cursor.getString(nameIdx) ?: "" else ""
                    val modSec = if (modIdx != -1) cursor.getLong(modIdx) else 0L
                    val size = if (sizeIdx != -1) cursor.getLong(sizeIdx) else 0L

                    if (matchesTargetAnalysisFilename(name, expectedStem) && size in 50L..2_000_000L) {
                        val fileKey = "ms_${rowId}_${modSec}_$size"
                        if (!alreadyProcessedKeys.contains(fileKey) && !isKnownNonMatching(fileKey)) {
                            candidates.add(
                                FileCandidate(
                                    id = rowId.toString(),
                                    displayName = name,
                                    lastModifiedMs = modSec * 1000L,
                                    sizeBytes = size,
                                    matchesTargetName = true
                                )
                            )
                        }
                    }
                }
            }

            for (candidate in candidates.sortedByDescending { it.lastModifiedMs }.take(5)) {
                val fileKey = "ms_${candidate.id}_${candidate.lastModifiedMs / 1000L}_${candidate.sizeBytes}"
                val itemUri = Uri.withAppendedPath(collection, candidate.id)
                val content = context.contentResolver.openInputStream(itemUri)?.use { stream ->
                    stream.bufferedReader().use { it.readText() }
                }.orEmpty()

                if (GeminiAutomationBridge.containsCompleteStructuredPayload(content)) {
                    return WatchedAnalysisFile(
                        fileKey = fileKey,
                        displayName = candidate.displayName,
                        content = content
                    )
                } else {
                    markNonMatching(fileKey)
                }
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore.Downloads scan skipped: ${e.localizedMessage}")
            null
        }
    }
}
