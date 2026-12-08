package com.princeyy.ghosttracker.forensics

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * 30-Day Deleted & Trashed Files Scanner (Non-Media Files Only: PDF, APK, ZIP, Docs, etc.)
 * Excludes Photos, Videos, and Audio.
 *
 * Fixes:
 *   - Strict canonical-path + metadata deduplication so overlapping MediaStore and folder
 *     scans never produce duplicate entries
 *   - Reliable file recovery using direct FileInputStream fallback (via DATA column) when
 *     MediaStore restricts trashed URI streams, plus filename sanitization & direct file write fallback
 *
 * Developed by Princeyy
 */
object DeletedFilesScanner {

    data class RecoverableFile(
        val displayName: String,
        val sourceType: String,
        val sizeBytes: Long,
        val timestampMs: Long,
        val expiresAtMs: Long,
        val mimeType: String,
        val contentUri: Uri? = null,
        val filePath: String? = null
    )

    data class ScanSummary(
        val hasFilePermission: Boolean,
        val files: List<RecoverableFile>,
        val scannedLocations: List<String>
    )

    private val MEDIA_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "raw", "dng", "svg",
        "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "m4v", "ts",
        "mp3", "wav", "aac", "m4a", "ogg", "opus", "flac", "wma", "amr", "mid"
    )

    private val TRASHED_PREFIX_REGEX = Regex("^\\.trashed-\\d+-")

    fun hasRequiredFilePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun isMediaFile(name: String, mimeType: String?): Boolean {
        val lowerMime = mimeType?.lowercase() ?: ""
        if (lowerMime.startsWith("image/") ||
            lowerMime.startsWith("video/") ||
            lowerMime.startsWith("audio/")
        ) {
            return true
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in MEDIA_EXTENSIONS
    }

    private fun classifyFileBadge(name: String, baseSource: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        val icon = when (ext) {
            "apk", "xapk", "apks" -> "📦"
            "pdf", "doc", "docx", "txt", "csv", "xlsx", "pptx" -> "📄"
            "zip", "rar", "7z", "tar", "gz" -> "🗜️"
            else -> "📁"
        }
        return "$icon $baseSource"
    }

    private fun canonicalizePath(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return try {
            File(path).canonicalPath
        } catch (e: Throwable) {
            path
        }
    }

    suspend fun scanLast30Days(context: Context): ScanSummary = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val thirtyDaysAgoMs = now - TimeUnit.DAYS.toMillis(30)
        val hasPerm = hasRequiredFilePermission(context)
        val results = mutableListOf<RecoverableFile>()
        val locations = mutableListOf<String>()
        val seenPaths = mutableSetOf<String>()
        val seenNameSizeKeys = mutableSetOf<String>()

        if (!hasPerm) {
            return@withContext ScanSummary(false, emptyList(), listOf("All Files Access permission required"))
        }

        fun tryAddCandidate(
            rawName: String,
            cleanName: String,
            sourceType: String,
            sizeBytes: Long,
            timestampMs: Long,
            expiresAtMs: Long,
            mimeType: String,
            contentUri: Uri?,
            filePath: String?
        ) {
            val canon = canonicalizePath(filePath)
            if (canon != null && !seenPaths.add(canon)) return

            // Fallback name+size key prevents overlap between MediaStore URI and raw file if DATA was null
            val fallbackKey = "${cleanName.lowercase()}|$sizeBytes"
            if (!seenNameSizeKeys.add(fallbackKey)) return

            results.add(
                RecoverableFile(
                    displayName = cleanName,
                    sourceType = sourceType,
                    sizeBytes = sizeBytes,
                    timestampMs = timestampMs,
                    expiresAtMs = expiresAtMs,
                    mimeType = mimeType,
                    contentUri = contentUri,
                    filePath = canon ?: filePath
                )
            )
        }

        // 1. Scan Android 11+ MediaStore.Files Trash (excluding all photo/video/audio)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            locations.add("MediaStore Trash")
            try {
                val filesUri = MediaStore.Files.getContentUri("external")
                val queryArgs = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                }
                @Suppress("DEPRECATION")
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.DATE_EXPIRES,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.DATA,
                    MediaStore.Files.FileColumns.MEDIA_TYPE
                )

                context.contentResolver.query(filesUri, projection, queryArgs, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val modCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val expCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)
                    val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    @Suppress("DEPRECATION")
                    val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val typeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val rawName = if (nameCol >= 0) cursor.getString(nameCol) ?: "trashed_$id" else "trashed_$id"
                        val rawPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                        val cleanName = rawName.replace(TRASHED_PREFIX_REGEX, "")
                        val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: guessMime(cleanName) else guessMime(cleanName)
                        val mediaType = if (typeCol >= 0) cursor.getInt(typeCol) else MediaStore.Files.FileColumns.MEDIA_TYPE_NONE

                        // Strictly skip photos, videos, and audio!
                        if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE ||
                            mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO ||
                            mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO ||
                            isMediaFile(cleanName, mime)
                        ) {
                            continue
                        }

                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                        val actualFileSize = if (size <= 0L && !rawPath.isNullOrBlank()) {
                            try { File(rawPath).length() } catch (_: Throwable) { 0L }
                        } else size
                        if (actualFileSize <= 0L) continue

                        val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
                        val expSec = if (expCol >= 0) cursor.getLong(expCol) else 0L
                        val modMs = if (modSec > 0) modSec * 1000L else now
                        val expMs = if (expSec > 0) expSec * 1000L else 0L

                        if (modMs >= thirtyDaysAgoMs || expMs >= now) {
                            tryAddCandidate(
                                rawName = rawName,
                                cleanName = cleanName,
                                sourceType = classifyFileBadge(cleanName, "MediaStore Trash"),
                                sizeBytes = actualFileSize,
                                timestampMs = modMs,
                                expiresAtMs = expMs,
                                mimeType = mime,
                                contentUri = ContentUris.withAppendedId(filesUri, id),
                                filePath = rawPath
                            )
                        }
                    }
                }
            } catch (e: Throwable) { }
        }

        // 2. Scan distinct Trash folders & `.trashed-*` files without overlapping directory visits
        val extRoot = try {
            Environment.getExternalStorageDirectory()
        } catch (e: Throwable) {
            null
        }

        if (extRoot != null && extRoot.exists()) {
            val scannedDirs = mutableSetOf<String>()

            val trashDirs = listOf(
                ".Trash" to ".Trash Folder",
                ".trash" to ".trash Folder",
                ".RecycleBin" to "Recycle Bin",
                ".recently_deleted" to "Recently Deleted",
                "Download/.Trash" to "Downloads Trash",
                "Documents/.Trash" to "Documents Trash"
            )

            for ((relPath, sourceLabel) in trashDirs) {
                val dir = File(extRoot, relPath)
                val canonDir = canonicalizePath(dir.absolutePath) ?: continue
                if (!scannedDirs.add(canonDir)) continue
                if (dir.exists() && dir.isDirectory && dir.canRead()) {
                    locations.add("/$relPath")
                    collectFilesRecursive(
                        dir = dir,
                        sourceLabel = sourceLabel,
                        minModifiedMs = thirtyDaysAgoMs,
                        maxDepth = 3,
                        visitedDirs = scannedDirs,
                        onCandidate = { f ->
                            val cleanName = f.name.replace(TRASHED_PREFIX_REGEX, "")
                            val mime = guessMime(cleanName)
                            if (!isMediaFile(cleanName, mime)) {
                                tryAddCandidate(
                                    rawName = f.name,
                                    cleanName = cleanName,
                                    sourceType = classifyFileBadge(cleanName, sourceLabel),
                                    sizeBytes = f.length(),
                                    timestampMs = f.lastModified(),
                                    expiresAtMs = 0L,
                                    mimeType = mime,
                                    contentUri = null,
                                    filePath = f.absolutePath
                                )
                            }
                        }
                    )
                }
            }

            // Scan in-place `.trashed-*` hidden files inside non-trash folders
            val inPlaceDirs = listOf(
                "" to "Storage .trashed File",
                "Download" to "Downloads .trashed File",
                "Documents" to "Documents .trashed File",
                "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents" to "WhatsApp Trashed Doc"
            )

            for ((relPath, sourceLabel) in inPlaceDirs) {
                val dir = if (relPath.isEmpty()) extRoot else File(extRoot, relPath)
                val canonDir = canonicalizePath(dir.absolutePath) ?: continue
                if (!scannedDirs.add(canonDir)) continue
                if (dir.exists() && dir.isDirectory && dir.canRead()) {
                    locations.add(if (relPath.isEmpty()) "/ (.trashed-*)" else "/$relPath (.trashed-*)")
                    val files = dir.listFiles() ?: continue
                    for (f in files) {
                        if (!f.isFile || !f.name.startsWith(".trashed-")) continue
                        if (f.length() <= 0 || f.lastModified() < thirtyDaysAgoMs) continue
                        val cleanName = f.name.replace(TRASHED_PREFIX_REGEX, "")
                        val mime = guessMime(cleanName)
                        if (isMediaFile(cleanName, mime)) continue
                        tryAddCandidate(
                            rawName = f.name,
                            cleanName = cleanName,
                            sourceType = classifyFileBadge(cleanName, sourceLabel),
                            sizeBytes = f.length(),
                            timestampMs = f.lastModified(),
                            expiresAtMs = 0L,
                            mimeType = mime,
                            contentUri = null,
                            filePath = f.absolutePath
                        )
                    }
                }
            }
        }

        val sorted = results.sortedByDescending { it.timestampMs }
        ScanSummary(true, sorted, locations.distinct())
    }

    private fun collectFilesRecursive(
        dir: File,
        sourceLabel: String,
        minModifiedMs: Long,
        maxDepth: Int,
        visitedDirs: MutableSet<String>,
        onCandidate: (File) -> Unit
    ) {
        if (maxDepth < 0) return
        val entries = dir.listFiles() ?: return
        for (f in entries) {
            if (f.isDirectory) {
                val canon = canonicalizePath(f.absolutePath) ?: continue
                if (visitedDirs.add(canon)) {
                    collectFilesRecursive(f, sourceLabel, minModifiedMs, maxDepth - 1, visitedDirs, onCandidate)
                }
            } else if (f.isFile && !f.name.startsWith(".nomedia")) {
                if (f.lastModified() >= minModifiedMs && f.length() > 0L) {
                    onCandidate(f)
                }
            }
        }
    }

    /**
     * Reliably recovers a trashed file to Download/GhostTrack_Recovered/.
     * Tries direct FileInputStream first (using MANAGE_EXTERNAL_STORAGE when filePath is known),
     * falls back to ContentResolver.openInputStream(contentUri), and falls back to direct file copy
     * if MediaStore.Downloads rejects the MIME type.
     */
    suspend fun recoverCopyToDownloads(context: Context, item: RecoverableFile): String? = withContext(Dispatchers.IO) {
<<<<<<< HEAD
        val safeName = "recovered_${System.currentTimeMillis()}_${item.displayName}"
        try {
            val inputStream = when {
                item.contentUri != null -> {
                    // Trashed MediaStore rows can be hidden unless explicitly included, so try
                    // the plain URI first and fall back to one that asks for trashed items.
                    try {
                        context.contentResolver.openInputStream(item.contentUri)
                    } catch (e: Exception) {
                        val trashedUri = item.contentUri.buildUpon()
                            .appendQueryParameter("includeTrashed", "1")
                            .build()
                        context.contentResolver.openInputStream(trashedUri)
                    }
                }
                item.filePath != null -> FileInputStream(File(item.filePath))
                else -> null
            } ?: return@withContext null
=======
        val cleanDisplay = item.displayName.replace(Regex("[^a-zA-Z0-9._\\- ()]"), "_").ifBlank { "file" }
        val safeName = "recovered_${System.currentTimeMillis()}_$cleanDisplay"
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)

        val inputStream = run {
            val fileStream = item.filePath?.let { path ->
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    try { FileInputStream(f) } catch (_: Throwable) { null }
                } else null
            }
            fileStream ?: item.contentUri?.let { uri ->
                try { context.contentResolver.openInputStream(uri) } catch (_: Throwable) { null }
            }
        } ?: return@withContext null

        try {
            inputStream.use { input ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                            put(MediaStore.Downloads.MIME_TYPE, item.mimeType.ifBlank { "application/octet-stream" })
                            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/GhostTrack_Recovered")
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                        val destUri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        if (destUri != null) {
                            context.contentResolver.openOutputStream(destUri)?.use { out ->
                                input.copyTo(out)
                            }
                            values.clear()
                            values.put(MediaStore.Downloads.IS_PENDING, 0)
                            context.contentResolver.update(destUri, values, null, null)
                            return@withContext "Downloads/GhostTrack_Recovered/$safeName"
                        }
                    } catch (_: Throwable) {
                        // Fall through to direct Downloads directory write if MANAGE_EXTERNAL_STORAGE allows it
                    }
<<<<<<< HEAD
                    val destUri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext null
                    val copied = try {
                        context.contentResolver.openOutputStream(destUri)?.use { out ->
                            input.copyTo(out)
                            true
                        } ?: false
                    } catch (e: Throwable) {
                        false
                    }
                    if (!copied) {
                        // Don't leave an empty/partial file behind in Downloads
                        try { context.contentResolver.delete(destUri, null, null) } catch (e: Throwable) { }
                        return@withContext null
                    }
                    return@withContext "Downloads/GhostTrack_Recovered/$safeName"
                } else {
                    @Suppress("DEPRECATION")
                    val outDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "GhostTrack_Recovered"
                    )
                    if (!outDir.exists()) outDir.mkdirs()
                    val outFile = File(outDir, safeName)
                    FileOutputStream(outFile).use { out ->
                        input.copyTo(out)
                    }
                    return@withContext outFile.absolutePath
=======
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                }

                @Suppress("DEPRECATION")
                val outDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "GhostTrack_Recovered"
                )
                if (!outDir.exists()) outDir.mkdirs()
                val outFile = File(outDir, safeName)
                FileOutputStream(outFile).use { out ->
                    input.copyTo(out)
                }
                return@withContext outFile.absolutePath
            }
        } catch (e: Throwable) {
            null
        }
    }

    private fun guessMime(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".apk") -> "application/vnd.android.package-archive"
            lower.endsWith(".zip") -> "application/zip"
            lower.endsWith(".txt") || lower.endsWith(".log") -> "text/plain"
            lower.endsWith(".csv") -> "text/csv"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".doc") || lower.endsWith(".docx") -> "application/msword"
            lower.endsWith(".xls") || lower.endsWith(".xlsx") -> "application/vnd.ms-excel"
            else -> "application/octet-stream"
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format("%.2f MB", mb)
    }
}
