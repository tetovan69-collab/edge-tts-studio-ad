package com.example

import android.app.Application
import android.util.Log
import com.example.util.AppCrashHandler
import com.google.firebase.FirebaseApp

class EdgeTtsApplication : Application() {

    @Volatile
    var isFirebaseReady: Boolean = false
        private set

    @Volatile
    var firebaseInitFailureReason: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        AppCrashHandler.install(this)
        initializeFirebaseSafely()
    }

    private fun initializeFirebaseSafely() {
        val ready = try {
            val app = if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            } else {
                FirebaseApp.getInstance()
            }
            if (app == null) {
                firebaseInitFailureReason = "google-services.json not configured"
                false
            } else {
                true
            }
        } catch (t: Throwable) {
            firebaseInitFailureReason = t.message ?: t::class.java.simpleName
            Log.w(TAG, "Safe Firebase init failed: ${t.message}", t)
            false
        }

        isFirebaseReady = ready
    }

    companion object {
        private const val TAG = "EdgeTtsApplication"
    }
}
