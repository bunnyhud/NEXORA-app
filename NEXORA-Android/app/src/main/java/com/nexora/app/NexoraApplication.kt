package com.nexora.app

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging

class NexoraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val appId = BuildConfig.NEXORA_FIREBASE_APP_ID
        val apiKey = BuildConfig.NEXORA_FIREBASE_API_KEY
        val projectId = BuildConfig.NEXORA_FIREBASE_PROJECT_ID
        val senderId = BuildConfig.NEXORA_FIREBASE_SENDER_ID
        if (appId.isBlank() || apiKey.isBlank() || projectId.isBlank() || senderId.isBlank()) {
            Log.i("NEXORA-PUSH", "Firebase is not configured for this build yet")
            return
        }
        runCatching {
            val options = FirebaseOptions.Builder()
                .setApplicationId(appId)
                .setApiKey(apiKey)
                .setProjectId(projectId)
                .setGcmSenderId(senderId)
                .build()
            val firebase = FirebaseApp.initializeApp(this, options)
                ?: FirebaseApp.getInstance()
            FirebaseMessaging.getInstance(firebase).token.addOnSuccessListener { token ->
                getSharedPreferences("nexora_local", MODE_PRIVATE).edit()
                    .putString("fcm_push_token", token).apply()
            }
        }.onFailure { Log.e("NEXORA-PUSH", "Firebase initialization failed", it) }
    }
}
