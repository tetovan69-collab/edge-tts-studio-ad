package com.example.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.engine.Mp3Validator
import com.example.engine.SubtitleGenerator
import com.example.model.PacingStyle
import com.example.model.SavedJobRecord
import com.example.model.SubtitleCue
import com.example.model.TtsMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedAudioResult(
    val fileName: String,
    val finalPath: String
)

class JobRepository(private val context: Context) {

    companion object {
        const val DEFAULT_DOWNLOAD_FOLDER_LABEL = "Download/EdgeTTSStudio"

        fun normalizeAudioFileName(
            rawName: String?,
            fallbackBase: String,
            requiredExtWithDot: String
        ): String {
            val sanitized = (rawName ?: "")
                .trim()
                .replace(Regex("""[\\/:*?"<>|]+"""), "_")
                .trim('.', ' ')

            var base = if (sanitized.isBlank()) fallbackBase else sanitized
            // Strip any known extension (.mp3, .wav, .srt) before appending requiredExtWithDot
            for (ext in listOf(".mp3", ".wav", ".srt")) {
                if (base.endsWith(ext, ignoreCase = true)) {
                    base = base.substring(0, base.length - ext.length).trim('.', ' ')
                    break
                }
            }
            if (base.isBlank()) {
                base = fallbackBase
            }
            return "$base$requiredExtWithDot"
        }
    }

    val jobsRootDir: File by lazy {
        File(context.filesDir, "jobs").apply { mkdirs() }
    }

    val diagnosticsDir: File by lazy {
        File(context.cacheDir, "tts_diagnostics").apply { mkdirs() }
    }

    val bgmDir: File by lazy {
        File(context.filesDir, "bgm").apply { mkdirs() }
    }

    val sfxDir: File by lazy {
        File(context.filesDir, "sfx").apply { mkdirs() }
    }

    suspend fun importCustomSfx(uri: Uri): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        try {
            val displayName = resolveContentDisplayName(uri)
            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                .takeIf { it.isNotBlank() && it.length <= 6 && it.all { ch -> ch.isLetterOrDigit() } }
                ?: "audio"
            sfxDir.listFiles()?.forEach { it.delete() }
            val destFile = File(sfxDir, "custom_sfx.$ext")
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("تعذر فتح ملف المؤثر الصوتي المختار"))
            inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            if (!destFile.exists() || destFile.length() <= 64L) {
                destFile.delete()
                return@withContext Result.failure(IllegalStateException("ملف المؤثر الصوتي فارغ أو غير صالح"))
            }
            Result.success(displayName to destFile.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearCustomSfx() = withContext(Dispatchers.IO) {
        sfxDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    suspend fun importBgmTrack(uri: Uri): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        try {
            val displayName = resolveContentDisplayName(uri)
            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                .takeIf { it.isNotBlank() && it.length <= 6 && it.all { ch -> ch.isLetterOrDigit() } }
                ?: "audio"
            bgmDir.listFiles()?.forEach { it.delete() }
            val destFile = File(bgmDir, "selected_bgm.$ext")
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("تعذر فتح الملف الصوتي المختار"))
            inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            if (!destFile.exists() || destFile.length() <= 64L) {
                destFile.delete()
                return@withContext Result.failure(IllegalStateException("الملف الصوتي فارغ أو غير صالح"))
            }
            Result.success(displayName to destFile.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearBgmTrack() = withContext(Dispatchers.IO) {
        bgmDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun resolveContentDisplayName(uri: Uri): String {
        var resolved: String? = null
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        resolved = cursor.getString(idx)
                    }
                }
            }
        }
        return resolved?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "imported_document"
    }

    suspend fun saveJobManifest(record: SavedJobRecord) = withContext(Dispatchers.IO) {
        val jobDir = File(jobsRootDir, record.jobId).apply { mkdirs() }
        val manifestFile = File(jobDir, "job_manifest.json")
        val json = JSONObject().apply {
            put("jobId", record.jobId)
            put("status", record.status)
            put("createdAt", record.createdAt)
            put("updatedAt", record.updatedAt)
            put("textPreview", record.textPreview)
            put("fullText", record.fullText)
            put("mode", record.mode.key)
            put("pacing", record.pacing.key)
            put("arabicVoice", record.arabicVoice)
            put("englishVoice", record.englishVoice)
            put("ratePercent", record.ratePercent)
            put("completedChunks", record.completedChunks)
            put("skippedChunks", record.skippedChunks)
            put("totalChunks", record.totalChunks)
            put("outputPath", record.outputPath ?: "")
            put("dryOutputPath", record.dryOutputPath ?: (record.outputPath ?: ""))
            put("fileSizeBytes", record.fileSizeBytes)
            put("durationSeconds", record.durationSeconds)
            put("canResume", record.canResume)
            put("canRetryMerge", record.canRetryMerge)
            put("errorMessage", record.errorMessage ?: "")
            put("engineUsed", record.engineUsed)
            put("hasBackgroundMusicMix", record.hasBackgroundMusicMix)
        }
        val tmp = File(jobDir, "job_manifest.json.tmp")
        tmp.writeText(json.toString(2))
        if (manifestFile.exists()) manifestFile.delete()
        if (!tmp.renameTo(manifestFile)) {
            tmp.copyTo(manifestFile, overwrite = true)
            tmp.delete()
        }
    }

    suspend fun loadAllJobs(): List<SavedJobRecord> = withContext(Dispatchers.IO) {
        val dirs = jobsRootDir.listFiles()?.filter { it.isDirectory }.orEmpty()
        dirs.mapNotNull { dir ->
            val manifestFile = File(dir, "job_manifest.json")
            if (!manifestFile.exists()) return@mapNotNull null
            try {
                val json = JSONObject(manifestFile.readText())
                val outPath = json.optString("outputPath").takeIf { it.isNotBlank() && File(it).exists() }
                val dryPath = json.optString("dryOutputPath").takeIf { it.isNotBlank() && File(it).exists() } ?: outPath
                val chunksDir = File(dir, "chunks")
                val diskCompletedCount = chunksDir.listFiles()
                    ?.count {
                        (it.name.endsWith(".mp3") && Mp3Validator.isValidMp3File(it)) ||
                            (it.name.endsWith(".wav") && Mp3Validator.isValidWavFile(it))
                    } ?: json.optInt("completedChunks", 0)
                SavedJobRecord(
                    jobId = json.optString("jobId", dir.name),
                    status = json.optString("status", "failed"),
                    createdAt = json.optLong("createdAt", dir.lastModified()),
                    updatedAt = json.optLong("updatedAt", dir.lastModified()),
                    textPreview = json.optString("textPreview", ""),
                    fullText = json.optString("fullText", ""),
                    mode = TtsMode.fromKey(json.optString("mode", "auto")),
                    pacing = PacingStyle.fromKey(json.optString("pacing", "lecture")),
                    arabicVoice = json.optString("arabicVoice", "ar-EG-SalmaNeural"),
                    englishVoice = json.optString("englishVoice", "en-US-AriaNeural"),
                    ratePercent = json.optInt("ratePercent", 0),
                    completedChunks = maxOf(json.optInt("completedChunks", 0), diskCompletedCount),
                    skippedChunks = json.optInt("skippedChunks", 0),
                    totalChunks = json.optInt("totalChunks", 0),
                    outputPath = outPath,
                    dryOutputPath = dryPath,
                    fileSizeBytes = json.optLong("fileSizeBytes", outPath?.let { File(it).length() } ?: 0L),
                    durationSeconds = json.optDouble("durationSeconds", 0.0),
                    canResume = json.optBoolean("canResume", diskCompletedCount > 0),
                    canRetryMerge = json.optBoolean("canRetryMerge", false),
                    errorMessage = json.optString("errorMessage").takeIf { it.isNotBlank() },
                    engineUsed = json.optString("engineUsed", "Microsoft Edge Neural"),
                    hasBackgroundMusicMix = json.optBoolean("hasBackgroundMusicMix", false)
                )
            } catch (_: Exception) {
                null
            }
        }.sortedByDescending { it.updatedAt }
    }

    suspend fun deleteJob(jobId: String): Boolean = withContext(Dispatchers.IO) {
        val jobDir = File(jobsRootDir, jobId)
        if (jobDir.exists()) jobDir.deleteRecursively() else false
    }

    fun suggestDefaultFileName(jobId: String, sourcePath: String): String {
        val isWav = File(sourcePath).extension.equals("wav", ignoreCase = true)
        val ext = if (isWav) ".wav" else ".mp3"
        val dateTag = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "EdgeTTS_${dateTag}_${jobId.take(6)}$ext"
    }

    fun suggestDefaultSrtFileName(jobId: String): String {
        val dateTag = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "EdgeTTS_${dateTag}_${jobId.take(6)}.srt"
    }

    suspend fun saveJobSubtitles(jobId: String, cues: List<SubtitleCue>) = withContext(Dispatchers.IO) {
        if (cues.isEmpty()) return@withContext
        val jobDir = File(jobsRootDir, jobId).apply { mkdirs() }
        val jsonFile = File(jobDir, "subtitles.json")
        val srtFile = File(jobDir, "subtitles.srt")
        jsonFile.writeText(SubtitleGenerator.serializeCuesToJson(cues), Charsets.UTF_8)
        srtFile.writeText(SubtitleGenerator.toSrtContent(cues), Charsets.UTF_8)
    }

    suspend fun loadJobSrtContent(jobId: String): String? = withContext(Dispatchers.IO) {
        val jobDir = File(jobsRootDir, jobId)
        val srtFile = File(jobDir, "subtitles.srt")
        if (srtFile.exists()) {
            val txt = runCatching { srtFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!txt.isNullOrBlank()) return@withContext txt
        }
        val jsonFile = File(jobDir, "subtitles.json")
        if (jsonFile.exists()) {
            val cues = runCatching {
                SubtitleGenerator.parseCuesFromJson(jsonFile.readText(Charsets.UTF_8))
            }.getOrDefault(emptyList())
            if (cues.isNotEmpty()) {
                return@withContext SubtitleGenerator.toSrtContent(cues)
            }
        }
        null
    }

    suspend fun exportSrtToDownloads(
        jobId: String,
        srtContent: String,
        customFileName: String? = null,
        targetTreeUri: Uri? = null,
        displayFolderName: String? = null
    ): Result<SavedAudioResult> = withContext(Dispatchers.IO) {
        try {
            if (srtContent.isBlank()) {
                return@withContext Result.failure(IllegalStateException("لا توجد ترجمة متاحة للتصدير"))
            }
            val dateTag = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fallbackBase = "EdgeTTS_${dateTag}_${jobId.take(6)}"
            val finalFileName = normalizeAudioFileName(customFileName, fallbackBase, ".srt")
            val utf8Bytes = srtContent.toByteArray(Charsets.UTF_8)

            // Temp staging file inside cache so existing SAF / MediaStore writers work cleanly
            val stagingFile = File(diagnosticsDir, "export_${System.currentTimeMillis()}_$finalFileName")
            stagingFile.writeBytes(utf8Bytes)
            try {
                // 0. Custom SAF directory selected by user
                if (targetTreeUri != null) {
                    val safResult = saveBytesViaDocumentTree(
                        bytes = utf8Bytes,
                        treeUri = targetTreeUri,
                        finalFileName = finalFileName,
                        displayFolderName = displayFolderName ?: resolveTreeDisplayPath(targetTreeUri)
                    )
                    if (safResult != null) {
                        return@withContext Result.success(safResult)
                    }
                }

                // 1. Android 10 (API 29+): MediaStore.Downloads in Download/EdgeTTSStudio
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val savedPath = saveViaMediaStoreDownloads(stagingFile, finalFileName, "application/x-subrip")
                        ?: saveViaMediaStoreDownloads(stagingFile, finalFileName, "application/octet-stream")
                    if (savedPath != null) {
                        return@withContext Result.success(
                            SavedAudioResult(fileName = finalFileName, finalPath = savedPath)
                        )
                    }
                } else {
                    // 2. Android 9 and older with storage permission
                    val hasWritePerm = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasWritePerm) {
                        val legacyPath = saveToLegacyPublicDownloads(stagingFile, finalFileName, "application/x-subrip")
                        if (legacyPath != null) {
                            return@withContext Result.success(
                                SavedAudioResult(fileName = finalFileName, finalPath = legacyPath)
                            )
                        }
                    }
                }

                // 3. App-private external Documents/EdgeTTSStudio fallback
                val fallbackPath = saveToAppExternalDocumentsDir(utf8Bytes, finalFileName)
                Result.success(SavedAudioResult(fileName = finalFileName, finalPath = fallbackPath))
            } finally {
                runCatching { stagingFile.delete() }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun saveBytesViaDocumentTree(
        bytes: ByteArray,
        treeUri: Uri,
        finalFileName: String,
        displayFolderName: String
    ): SavedAudioResult? {
        return try {
            val treeDir = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            if (!treeDir.canWrite()) return null

            treeDir.findFile(finalFileName)?.let { existing ->
                runCatching { existing.delete() }
            }

            val created = treeDir.createFile("application/x-subrip", finalFileName)
                ?: treeDir.createFile("application/octet-stream", finalFileName)
                ?: return null
            val outStream = context.contentResolver.openOutputStream(created.uri) ?: run {
                runCatching { created.delete() }
                return null
            }
            outStream.use { out ->
                out.write(bytes)
                out.flush()
            }
            val actualName = created.name ?: finalFileName
            val cleanFolder = displayFolderName.trimEnd('/')
            SavedAudioResult(
                fileName = actualName,
                finalPath = if (cleanFolder.isNotBlank()) "$cleanFolder/$actualName" else actualName
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun saveToAppExternalDocumentsDir(bytes: ByteArray, fileName: String): String {
        val docsRoot = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            ?: File(context.filesDir, "Subtitles")
        val targetDir = File(docsRoot, "EdgeTTSStudio")
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val target = File(targetDir, fileName)
        FileOutputStream(target).use { out ->
            out.write(bytes)
            out.flush()
        }
        return target.absolutePath
    }

    fun resolveTreeDisplayPath(treeUri: Uri): String {
        val docName = runCatching { DocumentFile.fromTreeUri(context, treeUri)?.name }.getOrNull()
        val lastSeg = runCatching { Uri.decode(treeUri.lastPathSegment.orEmpty()) }.getOrDefault("")
        val parsed = when {
            lastSeg.startsWith("primary:", ignoreCase = true) -> lastSeg.removePrefix("primary:").trim('/')
            lastSeg.contains(':') -> lastSeg.substringAfter(':').trim('/')
            else -> ""
        }
        return when {
            parsed.isNotBlank() -> parsed
            !docName.isNullOrBlank() -> docName
            else -> "المجلد المختار"
        }
    }

    suspend fun exportAudioToDownloads(
        jobId: String,
        sourcePath: String,
        customFileName: String? = null,
        targetTreeUri: Uri? = null,
        displayFolderName: String? = null
    ): Result<SavedAudioResult> = withContext(Dispatchers.IO) {
        try {
            val src = File(sourcePath)
            val isWav = src.extension.equals("wav", ignoreCase = true)
            val valid = if (isWav) Mp3Validator.isValidWavFile(src) else Mp3Validator.isValidMp3File(src)
            if (!src.exists() || !valid) {
                return@withContext Result.failure(IllegalStateException("Output audio file is missing or invalid"))
            }
            val dateTag = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val extWithDot = if (isWav) ".wav" else ".mp3"
            val mime = if (isWav) "audio/wav" else "audio/mpeg"
            val fallbackBase = "EdgeTTS_${dateTag}_${jobId.take(6)}"
            val finalFileName = normalizeAudioFileName(customFileName, fallbackBase, extWithDot)

            // 0. If user explicitly selected a custom directory via ACTION_OPEN_DOCUMENT_TREE
            if (targetTreeUri != null) {
                val safResult = saveViaDocumentTree(
                    src = src,
                    treeUri = targetTreeUri,
                    finalFileName = finalFileName,
                    mime = mime,
                    displayFolderName = displayFolderName ?: resolveTreeDisplayPath(targetTreeUri)
                )
                if (safResult != null) {
                    return@withContext Result.success(safResult)
                }
            }

            // 1. Android 10 (API 29) and newer: MediaStore.Downloads with Scoped Storage RELATIVE_PATH
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val mediaStoreSaved = saveViaMediaStoreDownloads(src, finalFileName, mime)
                if (mediaStoreSaved != null) {
                    return@withContext Result.success(
                        SavedAudioResult(fileName = finalFileName, finalPath = mediaStoreSaved)
                    )
                }
            } else {
                // 2. Android 9 (API 28) and older: check WRITE_EXTERNAL_STORAGE + mkdirs() first
                val hasWritePerm = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                if (hasWritePerm) {
                    val legacySaved = saveToLegacyPublicDownloads(src, finalFileName, mime)
                    if (legacySaved != null) {
                        return@withContext Result.success(
                            SavedAudioResult(fileName = finalFileName, finalPath = legacySaved)
                        )
                    }
                }
            }

            // 3. Automatic safe fallback: app-private external Music directory (requires no permission)
            val fallbackPath = saveToAppExternalMusicDir(src, finalFileName)
            Result.success(SavedAudioResult(fileName = finalFileName, finalPath = fallbackPath))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun saveViaDocumentTree(
        src: File,
        treeUri: Uri,
        finalFileName: String,
        mime: String,
        displayFolderName: String
    ): SavedAudioResult? {
        return try {
            val treeDir = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            if (!treeDir.canWrite()) return null

            // Replace any existing file with identical name to keep folder tidy
            treeDir.findFile(finalFileName)?.let { existing ->
                runCatching { existing.delete() }
            }

            val created = treeDir.createFile(mime, finalFileName) ?: return null
            val outStream = context.contentResolver.openOutputStream(created.uri) ?: run {
                runCatching { created.delete() }
                return null
            }
            outStream.use { out ->
                FileInputStream(src).use { input ->
                    input.copyTo(out)
                }
                out.flush()
            }
            val actualName = created.name ?: finalFileName
            val cleanFolder = displayFolderName.trimEnd('/')
            SavedAudioResult(
                fileName = actualName,
                finalPath = if (cleanFolder.isNotBlank()) "$cleanFolder/$actualName" else actualName
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun saveViaMediaStoreDownloads(src: File, fileName: String, mime: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        var insertedUri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/EdgeTTSStudio"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            insertedUri = uri
            val outStream = resolver.openOutputStream(uri) ?: run {
                runCatching { resolver.delete(uri, null, null) }
                return null
            }
            outStream.use { out ->
                FileInputStream(src).use { input ->
                    input.copyTo(out)
                }
                out.flush()
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Download/EdgeTTSStudio/$fileName"
        } catch (_: Exception) {
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
            null
        }
    }

    private fun saveToLegacyPublicDownloads(src: File, fileName: String, mime: String): String? {
        return try {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                ?: return null
            if (!downloadsDir.exists()) {
                downloadsDir.mkdirs()
            }
            val targetDir = File(downloadsDir, "EdgeTTSStudio")
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }
            if (!targetDir.exists() || !targetDir.isDirectory) {
                return null
            }
            val target = File(targetDir, fileName)
            FileInputStream(src).use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            if (!target.exists() || target.length() <= 0L) return null
            MediaScannerConnection.scanFile(
                context,
                arrayOf(target.absolutePath),
                arrayOf(mime),
                null
            )
            target.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun saveToAppExternalMusicDir(src: File, fileName: String): String {
        val musicRoot = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
            ?: File(context.filesDir, "Music")
        val targetDir = File(musicRoot, "EdgeTTSStudio")
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val target = File(targetDir, fileName)
        FileInputStream(src).use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
        return target.absolutePath
    }

    fun buildShareIntent(sourcePath: String): Intent? {
        val file = File(sourcePath)
        if (!file.exists()) return null
        val mime = if (file.extension.equals("wav", ignoreCase = true)) "audio/wav" else "audio/mpeg"
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Edge TTS Studio Audio")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
