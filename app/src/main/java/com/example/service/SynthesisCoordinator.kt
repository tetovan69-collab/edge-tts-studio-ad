package com.example.service

import com.example.model.JobProgress
import com.example.model.JobResult
import com.example.model.JobStage
import com.example.model.MasteringLevel
import com.example.model.PacingStyle
import com.example.model.TtsEnginePreference
import com.example.model.TtsMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

enum class ExportTarget {
    AUDIO,
    SRT
}

data class SynthesisJobRequest(
    val jobId: String,
    val rawText: String,
    val createdAt: Long,
    val mode: TtsMode,
    val pacing: PacingStyle,
    val enginePreference: TtsEnginePreference,
    val arabicVoice: String,
    val englishVoice: String,
    val ratePercent: Int,
    val concurrency: Int,
    val maxRetries: Int,
    val autoVoiceFallback: Boolean,
    val isResume: Boolean = false,
    val isRetryMergeOnly: Boolean = false,
    val isExportRegeneration: Boolean = false,
    val exportTarget: ExportTarget = ExportTarget.AUDIO,
    val bgmTrackPath: String? = null,
    val bgmVolumePercent: Int = 15,
    val autoSilenceRemoverEnabled: Boolean = false,
    val maxSilenceMs: Int = 300,
    val customSfxPath: String? = null,
    val studioMasteringEnabled: Boolean = true,
    val masteringLevel: MasteringLevel = MasteringLevel.STANDARD
)

data class SynthesisServiceState(
    val activeJobId: String? = null,
    val isRunning: Boolean = false,
    val isRegeneratingForExport: Boolean = false,
    val progress: JobProgress = JobProgress(),
    val liveElapsedSeconds: Double = 0.0,
    val completedResult: JobResult? = null,
    val completedForExport: Boolean = false,
    val completedExportTarget: ExportTarget = ExportTarget.AUDIO,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val eventSeq: Long = 0L
)

object SynthesisCoordinator {

    private val pendingRequests = ConcurrentHashMap<String, SynthesisJobRequest>()

    private val _state = MutableStateFlow(SynthesisServiceState())
    val state: StateFlow<SynthesisServiceState> = _state.asStateFlow()

    fun enqueueRequest(request: SynthesisJobRequest) {
        pendingRequests[request.jobId] = request
    }

    fun consumeRequest(jobId: String): SynthesisJobRequest? = pendingRequests.remove(jobId)

    fun markStarting(request: SynthesisJobRequest) {
        _state.update { current ->
            current.copy(
                activeJobId = request.jobId,
                isRunning = true,
                isRegeneratingForExport = request.isExportRegeneration,
                progress = JobProgress(
                    stage = JobStage.INITIALIZING,
                    label = when {
                        request.isRetryMergeOnly -> "إعادة دمج المقاطع المحفوظة..."
                        request.isExportRegeneration -> "إعادة توليد الصوت للمشروع المحفوظ..."
                        request.isResume -> "التحقق من المقاطع المحفوظة..."
                        else -> "جاري تحضير مسار التوليد العصبي..."
                    }
                ),
                liveElapsedSeconds = 0.0,
                completedResult = if (request.isResume || request.isRetryMergeOnly) current.completedResult else null,
                completedForExport = false,
                statusMessage = when {
                    request.isExportRegeneration -> "الملف المؤقت غير موجود — جاري إعادة توليد الصوت للتصدير..."
                    request.isResume -> "جاري استئناف التوليد من المقاطع المحفوظة..."
                    else -> null
                },
                errorMessage = null
            )
        }
    }

    fun updateProgress(progress: JobProgress) {
        _state.update { it.copy(progress = progress) }
    }

    fun updateElapsed(seconds: Double) {
        _state.update { it.copy(liveElapsedSeconds = seconds) }
    }

    fun markCompleted(
        result: JobResult,
        isExportRegeneration: Boolean,
        statusMsg: String,
        exportTarget: ExportTarget = ExportTarget.AUDIO
    ) {
        _state.update { current ->
            current.copy(
                activeJobId = result.jobId,
                isRunning = false,
                isRegeneratingForExport = false,
                completedResult = result,
                completedForExport = isExportRegeneration,
                completedExportTarget = exportTarget,
                statusMessage = statusMsg,
                errorMessage = null,
                eventSeq = current.eventSeq + 1L
            )
        }
    }

    fun markCancelled(completedChunks: Int, isExportRegeneration: Boolean) {
        _state.update { current ->
            current.copy(
                isRunning = false,
                isRegeneratingForExport = false,
                progress = current.progress.copy(
                    stage = JobStage.CANCELLED,
                    label = if (isExportRegeneration) "تم إلغاء إعادة التوليد" else "تم إلغاء التوليد",
                    canResume = completedChunks > 0 && !isExportRegeneration
                ),
                statusMessage = "تم إلغاء التوليد. تم الاحتفاظ بـ $completedChunks مقطعاً مكتملاً على الجهاز.",
                errorMessage = null,
                eventSeq = current.eventSeq + 1L
            )
        }
    }

    fun markFailed(errorMsg: String, canResume: Boolean, canRetryMerge: Boolean) {
        _state.update { current ->
            current.copy(
                isRunning = false,
                isRegeneratingForExport = false,
                progress = current.progress.copy(
                    stage = JobStage.FAILED,
                    label = "فشل التوليد",
                    errorMessage = errorMsg,
                    canResume = canResume,
                    canRetryMerge = canRetryMerge
                ),
                errorMessage = errorMsg,
                eventSeq = current.eventSeq + 1L
            )
        }
    }

    fun clearProgress() {
        _state.update {
            it.copy(
                progress = JobProgress(),
                statusMessage = null,
                errorMessage = null
            )
        }
    }
}
