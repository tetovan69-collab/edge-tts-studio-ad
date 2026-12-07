package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "project_history")
data class ProjectHistoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val fullText: String,
    val createdAt: Long,
    val wordCount: Int,
    val tempAudioPath: String? = null,
    val modeKey: String = "auto",
    val pacingKey: String = "lecture",
    val arabicVoice: String = "ar-EG-SalmaNeural",
    val englishVoice: String = "en-US-AriaNeural",
    val ratePercent: Int = 0,
    val durationSeconds: Double = 0.0,
    val fileSizeBytes: Long = 0L,
    val engineUsed: String = "Microsoft Edge Neural",
    val srtContent: String? = null,
    val folderId: String? = null
)
