package com.fcall.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class FCallApplication : Application(), androidx.work.Configuration.Provider {

    companion object {
        const val CHANNEL_CALL = "fcall_call_channel"
        const val CHANNEL_RECORDING = "fcall_recording_channel"
        const val CHANNEL_SMS = "fcall_sms_channel"
        const val CHANNEL_SYNC = "fcall_sync_channel"
        
        lateinit var instance: FCallApplication
            private set
    }

    @Inject
    lateinit var securityManager: com.fcall.app.core.security.FCallSecurityManager

    @Inject
    lateinit var workerFactory: androidx.hilt.work.HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        
        // Setup Crash Handler
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            handleUncaughtException(throwable)
        }

        instance = this
        
        try {
            // Initialize security manager
            securityManager.initialize("FCallMasterKey2024") 
        } catch (e: Exception) {
            e.printStackTrace()
        }
        
        createNotificationChannels()
        scheduleSync()
    }

    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
            
    private fun scheduleSync() {
        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
            .build()
            
        val syncRequest = androidx.work.PeriodicWorkRequestBuilder<com.fcall.app.worker.SyncWorker>(
            15, java.util.concurrent.TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()
            
        androidx.work.WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "FCallSync",
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            syncRequest
        )
    }

    private fun handleUncaughtException(e: Throwable) {
        val stackTrace = android.util.Log.getStackTraceString(e)
        val intent = android.content.Intent(this, com.fcall.app.ui.CrashReportActivity::class.java).apply {
            putExtra("STACK_TRACE", stackTrace)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(intent)
        android.os.Process.killProcess(android.os.Process.myPid())
        System.exit(10)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(NotificationManager::class.java)

            // Call Channel - High priority
            val callChannel = NotificationChannel(
                CHANNEL_CALL,
                "Cuộc gọi",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Thông báo cuộc gọi đến/đi"
                setShowBadge(true)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500)
            }

            // Recording Channel
            val recordingChannel = NotificationChannel(
                CHANNEL_RECORDING,
                "Ghi âm cuộc gọi",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Thông báo ghi âm cuộc gọi"
                setShowBadge(false)
            }

            // SMS Channel
            val smsChannel = NotificationChannel(
                CHANNEL_SMS,
                "Tin nhắn SMS",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Thông báo tin nhắn mới"
                setShowBadge(true)
                enableVibration(true)
            }

            // Sync Channel
            val syncChannel = NotificationChannel(
                CHANNEL_SYNC,
                "Đồng bộ dữ liệu",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Đồng bộ và upload dữ liệu"
                setShowBadge(false)
            }

            notificationManager.createNotificationChannels(
                listOf(callChannel, recordingChannel, smsChannel, syncChannel)
            )
        }
    }
}
