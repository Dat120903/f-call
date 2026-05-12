package com.fcall.app.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.fcall.app.FCallApplication
import com.fcall.app.R
import com.fcall.app.data.api.FCallApiService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * Service for uploading recordings to server
 * Must be a Foreground Service to avoid ANR/Crash on Android 8+
 */
@AndroidEntryPoint
class UploadService : Service(), CoroutineScope {

    @Inject
    lateinit var apiService: FCallApiService

    private val job = Job()
    override val coroutineContext: CoroutineContext
        get() = Dispatchers.IO + job

    companion object {
        private const val NOTIFICATION_ID = 1001
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Critical: Must call startForeground immediately for foreground services
        startForeground(NOTIFICATION_ID, createNotification())
                
        if (intent == null) return START_NOT_STICKY

        val filePath = intent.getStringExtra("file_path")
        val callId = intent.getStringExtra("call_id")
        val customerId = intent.getStringExtra("customer_id")
        
        if (filePath == null || callId == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        launch {
            uploadRecording(filePath, callId, customerId ?: "unknown")
            stopSelf(startId)
        }

        return START_NOT_STICKY
    }

    private fun createNotification(): android.app.Notification {
        return NotificationCompat.Builder(this, FCallApplication.CHANNEL_SYNC)
            .setContentTitle("F-Call Upload")
            .setContentText("Đang tải lên bản ghi âm...")
            .setSmallIcon(R.drawable.ic_backup) // Use existing icon or fallback
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private suspend fun uploadRecording(filePath: String, callId: String, customerId: String) {
        val file = File(filePath)
        if (!file.exists()) return

        try {
            // 1. Prepare Multipart
            val mimeType = when(file.extension.lowercase()) {
                "wav" -> "audio/wav"
                "m4a" -> "audio/mp4"
                "mp3" -> "audio/mpeg"
                else -> "application/octet-stream"
            }
            val requestFile = okhttp3.RequestBody.create(mimeType.toMediaTypeOrNull(), file)
            val body = MultipartBody.Part.createFormData("file", file.name, requestFile)

            // 2. Upload using the dedicated recording endpoint
            val response = apiService.uploadRecording(callId, customerId, body)
            
            if (response.isSuccessful) {
                android.util.Log.i("UploadService", "Recording uploaded successfully: $callId")
                
                // NEW: Instead of deleting immediately, run a cleanup for OLD files
                cleanupOldRecordings()
                
            } else {
                android.util.Log.e("UploadService", "Upload failed: ${response.code()} ${response.errorBody()?.string()}")
            }
        } catch (e: Exception) {
            android.util.Log.e("UploadService", "Error during upload", e)
        }
    }

    /**
     * Delete recordings older than 7 days to save space while keeping recent ones for playback.
     */
    private fun cleanupOldRecordings() {
        try {
            val baseDir = android.os.Environment.getExternalStorageDirectory()
            val recordDir = File(baseDir, "F-call/record")
            if (!recordDir.exists()) return

            val now = System.currentTimeMillis()
            val sevenDaysMillis = 7L * 24 * 60 * 60 * 1000
            val oneHourMillis = 60L * 60 * 1000 // Safety buffer

            android.util.Log.i("UploadService", "Starting Cleanup. Now: $now, Threshold: ${now - sevenDaysMillis}")

            recordDir.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val lastModified = file.lastModified()
                    // CRITICAL FIX: storage/emulated often returns 0 for fresh files not yet indexed.
                    // If lastModified is 0, we treat it as "Unknown" and DO NOT DELETE.
                    if (lastModified > 0) {
                        val age = now - lastModified
                        if (age > sevenDaysMillis) {
                             // CRITICAL SAFETY v1.0.8: DISABLE ALL DELETION.
                             // We suspect files are being reported as ancient (1970s) erroneously.
                             // Until we can trust timestamps 100%, we do NOT delete anything.
                             // if (file.delete()) {
                             android.util.Log.w("UploadService", "WOULD DELETE (Safety Override): ${file.name} (Age: ${age}ms)")
                             // } else {
                             //    android.util.Log.w("UploadService", "Failed to delete: ${file.name}")
                             // }
                        }
                    } else {
                        android.util.Log.w("UploadService", "Skipping file with invalid timestamp (0): ${file.name}")
                    }
                }
            }
            
            // Optional: Clean up empty directories
            recordDir.walkBottomUp().forEach { dir ->
                if (dir.isDirectory && dir != recordDir && dir.list()?.isEmpty() == true) {
                    dir.delete()
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("UploadService", "Error during cleanup", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        job.cancel()
    }
}

