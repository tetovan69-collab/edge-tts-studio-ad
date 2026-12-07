package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.JobRepository
import com.example.data.SettingsStore
import com.example.data.local.StudioDatabase
import com.example.util.AppCrashHandler
import com.example.util.AppLanguage
import com.example.util.AppLanguageStore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class StartupDestination {
    STUDIO
}

data class StartupUiState(
    val isReady: Boolean = false,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val darkTheme: Boolean = true,
    val destination: StartupDestination = StartupDestination.STUDIO
)

class StartupViewModel(
    application: Application,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val prewarmHeavyLibraries: Boolean = true
) : AndroidViewModel(application) {

    @Suppress("unused")
    constructor(application: Application) : this(
        application = application,
        ioDispatcher = Dispatchers.IO,
        prewarmHeavyLibraries = true
    )

    private val _state = MutableStateFlow(StartupUiState())
    val state: StateFlow<StartupUiState> = _state.asStateFlow()

    init {
        initializeAsync()
    }

    private fun initializeAsync() {
        val app = getApplication<Application>()
        viewModelScope.launch(ioDispatcher) {
            try {
                val language = runCatching { AppLanguageStore(app).getLanguage() }
                    .getOrDefault(AppLanguage.ENGLISH)
                val darkTheme = runCatching { SettingsStore(app).preferencesFlow.first().darkTheme }
                    .getOrDefault(true)

                _state.value = StartupUiState(
                    isReady = true,
                    appLanguage = language,
                    darkTheme = darkTheme,
                    destination = StartupDestination.STUDIO
                )

                if (prewarmHeavyLibraries) {
                    launch(ioDispatcher) {
                        runCatching { PDFBoxResourceLoader.init(app) }
                        runCatching { StudioDatabase.getInstance(app) }
                        runCatching { JobRepository(app).jobsRootDir }
                    }
                }
            } catch (t: Throwable) {
                AppCrashHandler.recordThrowable(app, t, persist = false)
                _state.value = StartupUiState(
                    isReady = true,
                    destination = StartupDestination.STUDIO
                )
            }
        }
    }
}
