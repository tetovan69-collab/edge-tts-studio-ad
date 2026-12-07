package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.util.Log
import com.example.R
import com.example.ui.CrashRecoveryActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

data class CrashReport(
    val exceptionClass: String,
    val message: String,
    val culpritLocation: String,
    val threadName: String,
    val timestampMs: Long,
    val stackTrace: String,
    val isMainThread: Boolean
)

object AppCrashHandler {

    private const val TAG = "EdgeTtsCrashHandler"
    private const val PREFS_NAME = "edge_tts_crash_prefs"
    private const val KEY_EXCEPTION_CLASS = "crash_exception_class"
    private const val KEY_MESSAGE = "crash_message"
    private const val KEY_CULPRIT = "crash_culprit"
    private const val KEY_THREAD = "crash_thread"
    private const val KEY_TIMESTAMP = "crash_timestamp"
    private const val KEY_STACK_TRACE = "crash_stack_trace"
    private const val KEY_IS_MAIN_THREAD = "crash_is_main_thread"
    private const val KEY_LAST_FATAL_RECOVERY_MS = "last_fatal_recovery_ms"
    private const val RECOVERY_LOOP_WINDOW_MS = 2_500L

    @Volatile
    private var installed = false

    @Volatile
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    private val _activeCrashReport = MutableStateFlow<CrashReport?>(null)
    val activeCrashReport: StateFlow<CrashReport?> = _activeCrashReport.asStateFlow()

    @JvmStatic
    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val appCtx = context.applicationContext ?: context
            val existing = Thread.getDefaultUncaughtExceptionHandler()
            if (existing !is SafeUncaughtExceptionHandler) {
                previousHandler = existing
                Thread.setDefaultUncaughtExceptionHandler(SafeUncaughtExceptionHandler(appCtx))
            }
            installed = true
        }
    }

    fun uninstallForTesting() {
        synchronized(this) {
            if (Thread.getDefaultUncaughtExceptionHandler() is SafeUncaughtExceptionHandler) {
                Thread.setDefaultUncaughtExceptionHandler(previousHandler)
            }
            installed = false
            _activeCrashReport.value = null
        }
    }

    private class SafeUncaughtExceptionHandler(
        private val appContext: Context
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            handleUncaughtException(appContext, thread, throwable)
        }
    }

    internal fun handleUncaughtException(
        context: Context,
        thread: Thread,
        throwable: Throwable,
        launchRecoveryOnMainThreadCrash: Boolean = true
    ) {
        val report = recordThrowable(
            context = context,
            throwable = throwable,
            thread = thread,
            persist = true
        )

        val isMain = isMainThread(thread)
        if (!isMain) {
            // Non-main thread error: keep app alive and surface in-app CrashReportDialog cleanly.
            return
        }

        if (!launchRecoveryOnMainThreadCrash || isRobolectricRuntime()) {
            return
        }

        val prefs = (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastRecovery = prefs.getLong(KEY_LAST_FATAL_RECOVERY_MS, 0L)
        if (now - lastRecovery < RECOVERY_LOOP_WINDOW_MS) {
            // Avoid infinite crash loop if recovery itself crashed immediately; delegate to previous handler.
            previousHandler?.uncaughtException(thread, throwable)
            return
        }

        prefs.edit().putLong(KEY_LAST_FATAL_RECOVERY_MS, now).commit()

        val launchedRecovery = runCatching {
            val recoveryIntent = CrashRecoveryActivity.createIntent(context, report)
            context.startActivity(recoveryIntent)
        }.isSuccess

        if (launchedRecovery) {
            runCatching {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
            exitProcess(0)
        } else {
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    fun recordThrowable(
        context: Context,
        throwable: Throwable,
        thread: Thread = Thread.currentThread(),
        persist: Boolean = true
    ): CrashReport {
        val stackTrace = stackTraceToString(throwable)
        val culprit = extractCulpritLocation(throwable)
        val report = CrashReport(
            exceptionClass = throwable::class.java.name,
            message = throwable.message?.takeIf { it.isNotBlank() } ?: throwable.toString(),
            culpritLocation = culprit,
            threadName = thread.name,
            timestampMs = System.currentTimeMillis(),
            stackTrace = stackTrace,
            isMainThread = isMainThread(thread)
        )

        Log.e(TAG, "Uncaught error at $culprit on thread=${thread.name}: ${report.message}\n$stackTrace")

        if (persist) {
            persistReport(context, report)
        }
        _activeCrashReport.value = report
        return report
    }

    fun dismissActiveCrash(context: Context? = null) {
        _activeCrashReport.value = null
        context?.let { clearPersistedCrash(it) }
    }

    fun consumePersistedCrash(context: Context): CrashReport? {
        val prefs = (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val exc = prefs.getString(KEY_EXCEPTION_CLASS, null) ?: return null
        val report = CrashReport(
            exceptionClass = exc,
            message = prefs.getString(KEY_MESSAGE, "").orEmpty(),
            culpritLocation = prefs.getString(KEY_CULPRIT, "Unknown").orEmpty(),
            threadName = prefs.getString(KEY_THREAD, "unknown").orEmpty(),
            timestampMs = prefs.getLong(KEY_TIMESTAMP, 0L),
            stackTrace = prefs.getString(KEY_STACK_TRACE, "").orEmpty(),
            isMainThread = prefs.getBoolean(KEY_IS_MAIN_THREAD, true)
        )
        clearPersistedCrash(context)
        return report
    }

    fun clearPersistedCrash(context: Context) {
        runCatching {
            (context.applicationContext ?: context)
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_EXCEPTION_CLASS)
                .remove(KEY_MESSAGE)
                .remove(KEY_CULPRIT)
                .remove(KEY_THREAD)
                .remove(KEY_TIMESTAMP)
                .remove(KEY_STACK_TRACE)
                .remove(KEY_IS_MAIN_THREAD)
                .commit()
        }
    }

    fun extractCulpritLocation(throwable: Throwable): String {
        var current: Throwable? = throwable
        var fallbackElement: StackTraceElement? = null
        while (current != null) {
            val frames = current.stackTrace
            if (fallbackElement == null && frames.isNotEmpty()) {
                fallbackElement = frames.first()
            }
            val appFrame = frames.firstOrNull { frame ->
                frame.className.startsWith("com.example") &&
                    !frame.className.contains("AppCrashHandler")
            }
            if (appFrame != null) {
                return formatStackFrame(appFrame)
            }
            current = current.cause
        }
        return fallbackElement?.let(::formatStackFrame) ?: "Unknown location"
    }

    private fun formatStackFrame(element: StackTraceElement): String {
        val file = element.fileName ?: element.className.substringAfterLast('.')
        val shortClass = element.className.substringAfterLast('.')
        val linePart = if (element.lineNumber >= 0) ":${element.lineNumber}" else ""
        return "$file$linePart ($shortClass.${element.methodName})"
    }

    private fun persistReport(context: Context, report: CrashReport) {
        runCatching {
            (context.applicationContext ?: context)
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_EXCEPTION_CLASS, report.exceptionClass)
                .putString(KEY_MESSAGE, report.message)
                .putString(KEY_CULPRIT, report.culpritLocation)
                .putString(KEY_THREAD, report.threadName)
                .putLong(KEY_TIMESTAMP, report.timestampMs)
                .putString(KEY_STACK_TRACE, report.stackTrace.take(12_000))
                .putBoolean(KEY_IS_MAIN_THREAD, report.isMainThread)
                .commit()
        }
    }

    fun copyReportToClipboard(context: Context, report: CrashReport) {
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(
                ClipData.newPlainText("Edge TTS Studio Crash Report", buildFormattedReport(report))
            )
        }
    }

    fun buildFormattedReport(report: CrashReport): String = buildString {
        appendLine("=== Edge TTS Studio Error Report ===")
        appendLine("Source: ${report.culpritLocation}")
        appendLine("Exception: ${report.exceptionClass}")
        appendLine("Message: ${report.message}")
        appendLine("Thread: ${report.threadName}")
        appendLine()
        appendLine(report.stackTrace)
    }

    fun stackTraceToString(throwable: Throwable): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        throwable.printStackTrace(pw)
        pw.flush()
        return sw.toString()
    }

    private fun isMainThread(thread: Thread): Boolean {
        return runCatching { thread === Looper.getMainLooper().thread }.getOrDefault(false)
    }

    private fun isRobolectricRuntime(): Boolean {
        return Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
    }
}
