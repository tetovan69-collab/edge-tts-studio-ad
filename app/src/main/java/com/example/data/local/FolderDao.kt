package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {

    @Query("SELECT * FROM folders ORDER BY createdAt ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getFolderById(id: String): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: FolderEntity)

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun renameFolder(id: String, name: String)

    @Query("UPDATE folders SET name = :name, colorHex = :colorHex, iconName = :iconName WHERE id = :id")
    suspend fun updateFolder(id: String, name: String, colorHex: String, iconName: String?)

    @Query("UPDATE project_history SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolderFromProjects(folderId: String)

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteFolderById(folderId: String)

    @Transaction
    suspend fun deleteFolderPreservingProjects(folderId: String) {
        clearFolderFromProjects(folderId)
        deleteFolderById(folderId)
    }
}
