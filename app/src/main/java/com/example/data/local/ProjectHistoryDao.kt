package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectHistoryDao {

    @Query("SELECT * FROM project_history ORDER BY createdAt DESC")
    fun observeAllProjects(): Flow<List<ProjectHistoryEntity>>

    @Query(
        "SELECT * FROM project_history " +
            "WHERE title LIKE '%' || :query || '%' OR fullText LIKE '%' || :query || '%' " +
            "ORDER BY createdAt DESC"
    )
    fun searchProjects(query: String): Flow<List<ProjectHistoryEntity>>

    @Query("SELECT * FROM project_history WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): ProjectHistoryEntity?

    @Query("SELECT COUNT(*) FROM project_history")
    suspend fun countProjects(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectHistoryEntity)

    @Query(
        "UPDATE project_history " +
            "SET tempAudioPath = :tempAudioPath, " +
            "fileSizeBytes = :fileSizeBytes, " +
            "durationSeconds = :durationSeconds, " +
            "engineUsed = :engineUsed " +
            "WHERE id = :id"
    )
    suspend fun updateProjectAudio(
        id: String,
        tempAudioPath: String?,
        fileSizeBytes: Long,
        durationSeconds: Double,
        engineUsed: String
    )

    @Query("UPDATE project_history SET srtContent = :srtContent WHERE id = :id")
    suspend fun updateProjectSrt(id: String, srtContent: String?)

    @Query("UPDATE project_history SET folderId = :folderId WHERE id = :projectId")
    suspend fun assignProjectToFolder(projectId: String, folderId: String?)

    @Query("SELECT * FROM project_history WHERE folderId = :folderId ORDER BY createdAt DESC")
    fun observeProjectsByFolder(folderId: String): Flow<List<ProjectHistoryEntity>>

    @Query("DELETE FROM project_history WHERE id = :id")
    suspend fun deleteProjectById(id: String)
}
