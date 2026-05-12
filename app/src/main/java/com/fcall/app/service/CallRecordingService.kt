package com.fcall.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.fcall.app.FCallApplication
import com.fcall.app.R
import com.fcall.app.ui.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.SupervisorJob
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MultipartBody

/**
 * Service for SYNCING system call recordings (File Hunter Mode)
 * Monitors /sdcard/Call for new files instead of recording manually.
 */
@AndroidEntryPoint
class CallRecordingService : Service() {

    companion object {
        private const val TAG = "CallRecordingService"
        private const val NOTIFICATION_ID = 1001
        
        const val ACTION_START = "com.fcall.app.action.START_RECORDING"
        const val ACTION_STOP = "com.fcall.app.action.STOP_RECORDING"
        
        const val EXTRA_CUSTOMER_ID = "customer_id"
        const val EXTRA_CUSTOMER_NAME = "customer_name"
        const val EXTRA_CALL_ID = "call_id"
        
        // App's privare storage
        private const val APP_RECORDING_DIR = "F-call/record"
    }

    private lateinit var systemRecorder: com.fcall.app.core.SystemCallRecorder
    private val serviceScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob())
    private var phoneNumber: String? = null
    private var customerId: String? = null
    private var callId: String? = null
    private var callStartTime: Long = 0

    override fun onCreate() {
        super.onCreate()
        systemRecorder = com.fcall.app.core.SystemCallRecorder(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                customerId = intent.getStringExtra(EXTRA_CUSTOMER_ID)
                callId = intent.getStringExtra(EXTRA_CALL_ID)
                phoneNumber = intent.getStringExtra("phone_number") ?: "Unknown"
                val customerName = intent.getStringExtra(EXTRA_CUSTOMER_NAME) ?: "Khách hàng"
                
                callStartTime = System.currentTimeMillis()
                
                // Persist callId
                if (callId != null) {
                    getSharedPreferences("call_recorder_prefs", android.content.Context.MODE_PRIVATE)
                        .edit().putString("last_call_id", callId).apply()
                }
                
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, createNotification(customerName), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                } else {
                    startForeground(NOTIFICATION_ID, createNotification(customerName))
                }
                
                Log.i(TAG, "Starting System Recording for $phoneNumber")
                if (systemRecorder.start(phoneNumber!!, customerId)) {
                    showToast("🔴 [v2.0.1] Đang ghi âm cuộc gọi...")
                } else {
                    showToast("❌ Lỗi: Không thể khởi động bộ ghi âm!")
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            ACTION_STOP -> {
                Log.d(TAG, "Stopping service. Finalizing Recording...")

                val savedPath = systemRecorder.stop()
                
                if (savedPath != null) {
                    Log.i(TAG, "Native recording saved: $savedPath")
                    notifyRecordingComplete(savedPath)
                } else {
                    Log.e(TAG, "Recording failed (No file produced)")
                    // showToast("❌ Lỗi: Ghi âm không thành công!") // Muted by user request
                }
                
                // Small delay to ensure DB/Upload finish initialization
                serviceScope.launch {
                    delay(2000) 
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun createNotification(customerName: String): Notification {
        val channelId = FCallApplication.CHANNEL_RECORDING
        
        // CRITICAL FIX: Ensure Channel Exists before building notification
        // This prevents "Bad notification for startForeground" crash
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(NotificationManager::class.java)
            if (notificationManager?.getNotificationChannel(channelId) == null) {
                val loggingChannel = android.app.NotificationChannel(
                    channelId,
                    "Ghi âm cuộc gọi",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Thông báo ghi âm cuộc gọi"
                    setShowBadge(false)
                }
                notificationManager?.createNotificationChannel(loggingChannel)
            }
        }

        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
             this, 0, intent,
             PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("F-Call Recording")
            .setContentText("Đang ghi âm: $customerName")
            .setSmallIcon(R.drawable.ic_recording)
            .setPriority(NotificationCompat.PRIORITY_LOW) // Match channel importance
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }


    private fun createRecordingFile(extension: String): String {
        val baseDir = Environment.getExternalStorageDirectory()
        val recordDir = File(baseDir, "$APP_RECORDING_DIR/${customerId ?: "unknown"}")
        if (!recordDir.exists()) recordDir.mkdirs()

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val cleanPhone = phoneNumber?.replace("+", "")?.replace(" ", "") ?: "unknown"
        val fileName = "sys_rec_${cleanPhone}_$timestamp.$extension"
        
        return File(recordDir, fileName).absolutePath
    }

    @javax.inject.Inject
    lateinit var customerRepository: com.fcall.app.data.repository.CustomerRepository

    @javax.inject.Inject
    lateinit var apiService: com.fcall.app.data.api.FCallApiService

    private fun notifyRecordingComplete(filePath: String) {
        // DEBUGGING: Always keep file and show stats to User
        val file = java.io.File(filePath)
        val fileSizeKb = if (file.exists()) file.length() / 1024 else 0
        
        var durationMs = 0L
        try {
            val mmr = android.media.MediaMetadataRetriever()
            mmr.setDataSource(filePath)
            val durationStr = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationMs = durationStr?.toLongOrNull() ?: 0L
            mmr.release()
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to read duration", e)
        }

        val durationSec = durationMs / 1000
        
        // Show Debug Toast
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            android.widget.Toast.makeText(
                applicationContext, 
                "Rec: ${fileSizeKb}KB | Dur: ${durationSec}s", 
                android.widget.Toast.LENGTH_LONG
            ).show()
        }

        // REMOVED LEGACY DELETION LOGIC
        // We now keep EVERYTHING for debugging.
        // if (durationMs < 2000 && fileSizeKb < 50) { ... }

        // Restore callId from prefs if null (Service restart case)
        val prefs = getSharedPreferences("call_recorder_prefs", android.content.Context.MODE_PRIVATE)
        
        var currentCallId = callId
        if (currentCallId == null) {
            currentCallId = prefs.getString("last_call_id", null)
            if (currentCallId != null) {
                android.util.Log.w(TAG, "Restored callId from prefs: $currentCallId")
            }
        }

        if (currentCallId != null) {
            val finalCallId = currentCallId
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                try {
                    // Safety Delay: Wait 1s to ensure CallManager has inserted the CallLog
                    // This prevents the UPDATE from running before the INSERT
                    kotlinx.coroutines.delay(1000)
                    
                    customerRepository.updateCallRecording(finalCallId, filePath)
                    android.util.Log.i(TAG, "Recording path saved to DB: $finalCallId -> $filePath")
                    
                    // Cleanup prefs
                    prefs.edit().remove("last_call_id").apply()
                } catch (e: Exception) {
                    android.util.Log.e(TAG, "Failed to save recording path to DB", e)
                }
            }
        } else {
             android.util.Log.e(TAG, "Critical: callId is null even after restore. Cannot update DB.")
             // Debug Toast
             kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                 android.widget.Toast.makeText(applicationContext, "❌ Lỗi: Không tìm thấy ID cuộc gọi", android.widget.Toast.LENGTH_LONG).show()
             }
        }
        
        // Trigger Upload Service
        try {
            val uploadIntent = Intent(this, com.fcall.app.service.UploadService::class.java).apply {
                putExtra("file_path", filePath)
                putExtra("call_id", currentCallId) // Use restored ID
                putExtra("customer_id", customerId)
            }
            androidx.core.content.ContextCompat.startForegroundService(this, uploadIntent)
            android.util.Log.i(TAG, "UploadService triggered for: $filePath")
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to start UploadService", e)
        }
    }




    private fun showToast(message: String) {
        // ENABLED for Testing/Debugging
        try {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                android.widget.Toast.makeText(applicationContext, message, android.widget.Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Toast error", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel() // Cancel co-routines
        Log.d(TAG, "Service Destroyed")
    }
}
