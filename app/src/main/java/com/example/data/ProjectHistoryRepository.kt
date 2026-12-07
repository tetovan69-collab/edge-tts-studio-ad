package com.example.data

import com.example.data.local.FolderDao
import com.example.data.local.FolderEntity
import com.example.data.local.ProjectHistoryDao
import com.example.data.local.ProjectHistoryEntity
import com.example.engine.Mp3Validator
import com.example.model.PacingStyle
import com.example.model.SavedJobRecord
import com.example.model.TtsMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class ProjectHistoryRepository(
    private val dao: ProjectHistoryDao,
    private val folderDao: FolderDao,
    private val jobsRootDir: File
) {

    companion object {
        fun buildAutoTitle(rawText: String): String {
            val normalized = rawText
                .trim()
                .replace(Regex("""\s+"""), " ")
            if (normalized.isEmpty()) return "مشروع بدون عنوان"
            return normalized.take(40)
        }

        fun countWords(rawText: String): Int {
            if (rawText.isBlank()) return 0
            return rawText.trim().split(Regex("""\s+""")).count { it.isNotEmpty() }
        }
    }

    val allProjects: Flow<List<ProjectHistoryEntity>> = dao.observeAllProjects()
    val allFolders: Flow<List<FolderEntity>> = folderDao.observeAllFolders()

    fun searchProjects(query: String): Flow<List<ProjectHistoryEntity>> = dao.searchProjects(query)

    suspend fun createFolder(
        name: String,
        colorHex: String,
        iconName: String? = null
    ): FolderEntity? = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return@withContext null
        val folder = FolderEntity(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            colorHex = colorHex,
            iconName = iconName,
            createdAt = System.currentTimeMillis()
        )
        folderDao.upsertFolder(folder)
        folder
    }

    suspend fun renameFolder(folderId: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return@withContext false
        folderDao.renameFolder(folderId, cleanName)
        true
    }

    suspend fun updateFolder(
        folderId: String,
        newName: String,
        colorHex: String,
        iconName: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return@withContext false
        folderDao.updateFolder(folderId, cleanName, colorHex, iconName)
        true
    }

    suspend fun deleteFolderKeepingProjects(folderId: String) = withContext(Dispatchers.IO) {
        folderDao.deleteFolderPreservingProjects(folderId)
    }

    suspend fun moveProjectToFolder(projectId: String, folderId: String?) = withContext(Dispatchers.IO) {
        dao.assignProjectToFolder(projectId, folderId)
    }

    suspend fun autoSaveCompletedProject(
        id: String,
        fullText: String,
        createdAt: Long,
        tempAudioPath: String?,
        mode: TtsMode,
        pacing: PacingStyle,
        arabicVoice: String,
        englishVoice: String,
        ratePercent: Int,
        durationSeconds: Double,
        fileSizeBytes: Long,
        engineUsed: String,
        srtContent: String? = null,
        folderId: String? = null
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getProjectById(id)
        val preservedFolderId = folderId ?: existing?.folderId
        val entity = ProjectHistoryEntity(
            id = id,
            title = buildAutoTitle(fullText),
            fullText = fullText,
            createdAt = createdAt,
            wordCount = countWords(fullText),
            tempAudioPath = tempAudioPath?.takeIf { it.isNotBlank() },
            modeKey = mode.key,
            pacingKey = pacing.key,
            arabicVoice = arabicVoice,
            englishVoice = englishVoice,
            ratePercent = ratePercent,
            durationSeconds = durationSeconds,
            fileSizeBytes = fileSizeBytes,
            engineUsed = engineUsed,
            srtContent = srtContent?.takeIf { it.isNotBlank() } ?: existing?.srtContent,
            folderId = preservedFolderId
        )
        dao.upsertProject(entity)
    }

    suspend fun updateProjectAudio(
        id: String,
        tempAudioPath: String?,
        fileSizeBytes: Long,
        durationSeconds: Double,
        engineUsed: String
    ) = withContext(Dispatchers.IO) {
        dao.updateProjectAudio(
            id = id,
            tempAudioPath = tempAudioPath,
            fileSizeBytes = fileSizeBytes,
            durationSeconds = durationSeconds,
            engineUsed = engineUsed
        )
    }

    suspend fun updateProjectSrt(id: String, srtContent: String?) = withContext(Dispatchers.IO) {
        dao.updateProjectSrt(id, srtContent?.takeIf { it.isNotBlank() })
    }

    suspend fun backfillCompletedJobsIfEmpty(existingJobs: List<SavedJobRecord>) = withContext(Dispatchers.IO) {
        if (dao.countProjects() > 0) return@withContext
        existingJobs
            .filter { it.status == "completed" && it.fullText.isNotBlank() }
            .forEach { job ->
                val diskSrt = runCatching {
                    val f = File(File(jobsRootDir, job.jobId), "subtitles.srt")
                    if (f.exists()) f.readText(Charsets.UTF_8).takeIf { it.isNotBlank() } else null
                }.getOrNull()
                dao.upsertProject(
                    ProjectHistoryEntity(
                        id = job.jobId,
                        title = buildAutoTitle(job.fullText),
                        fullText = job.fullText,
                        createdAt = job.createdAt,
                        wordCount = countWords(job.fullText),
                        tempAudioPath = job.outputPath,
                        modeKey = job.mode.key,
                        pacingKey = job.pacing.key,
                        arabicVoice = job.arabicVoice,
                        englishVoice = job.englishVoice,
                        ratePercent = job.ratePercent,
                        durationSeconds = job.durationSeconds,
                        fileSizeBytes = job.fileSizeBytes,
                        engineUsed = job.engineUsed,
                        srtContent = diskSrt,
                        folderId = null
                    )
                )
            }
    }

    fun isAudioFileAvailable(tempAudioPath: String?): Boolean {
        if (tempAudioPath.isNullOrBlank()) return false
        val file = File(tempAudioPath)
        if (!file.exists()) return false
        return if (file.extension.equals("wav", ignoreCase = true)) {
            Mp3Validator.isValidWavFile(file)
        } else {
            Mp3Validator.isValidMp3File(file)
        }
    }

    suspend fun deleteProjectAndAudio(project: ProjectHistoryEntity) = withContext(Dispatchers.IO) {
        dao.deleteProjectById(project.id)
        project.tempAudioPath?.takeIf { it.isNotBlank() }?.let { path ->
            runCatching {
                val audioFile = File(path)
                if (audioFile.exists()) {
                    audioFile.delete()
                }
            }
        }
        val jobDir = File(jobsRootDir, project.id)
        if (jobDir.exists()) {
            runCatching { jobDir.deleteRecursively() }
        }
    }

    suspend fun deleteProjectById(id: String) = withContext(Dispatchers.IO) {
        val existing = dao.getProjectById(id)
        if (existing != null) {
            deleteProjectAndAudio(existing)
        } else {
            dao.deleteProjectById(id)
            val jobDir = File(jobsRootDir, id)
            if (jobDir.exists()) {
                runCatching { jobDir.deleteRecursively() }
            }
        }
    }
}
