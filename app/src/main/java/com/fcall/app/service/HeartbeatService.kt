package com.fcall.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.fcall.app.FCallApplication
import com.fcall.app.R
import com.fcall.app.data.api.FCallApiService
import com.fcall.app.data.api.HeartbeatRequest
import com.fcall.app.ui.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import javax.inject.Inject

/**
 * Background service for sending periodic heartbeats to server
 * Reports device status, location, and battery level
 */
@AndroidEntryPoint
class HeartbeatService : Service() {

    companion object {
        private const val TAG = "HeartbeatService"
        private const val NOTIFICATION_ID = 2001
        private const val HEARTBEAT_INTERVAL_MS = 5 * 60 * 1000L // 5 minutes
    }

    @Inject
    lateinit var apiService: FCallApiService

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var heartbeatJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "HeartbeatService created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, createNotification())
        startHeartbeat()
        return START_STICKY
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                sendHeartbeat()
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    @Inject
    lateinit var securityManager: com.fcall.app.core.security.SecurityPermissionManager

    private suspend fun sendHeartbeat() {
        try {
            val secStatus = securityManager.checkPermissions()
            val secTag = if (secStatus.isFullyCompliant) "SECURE" else "COMPROMISED"
            
            // Log security status for Admin monitoring (simulated)
            Log.w(TAG, "Heartbeat Report: Device Status = $secTag")
            if (!secStatus.isFullyCompliant) {
                Log.e(TAG, "SECURITY ALERT: Device is missing permissions!")
                // Logic to trigger server alert would go here
            }

            val request = HeartbeatRequest(
                deviceId = getDeviceIdentifier(),
                saleId = getSaleId(),
                battery = getBatteryLevel(),
                latitude = null, // TODO: Get from LocationManager
                longitude = null,
                timestamp = System.currentTimeMillis(),
                sessionToken = getSessionToken()
            )

            val response = apiService.sendHeartbeat(request)
            if (response.isSuccessful) {
                Log.d(TAG, "Heartbeat sent successfully")
                
                // Check for remote commands
                response.body()?.commands?.forEach { command ->
                    handleRemoteCommand(command)
                }
            } else {
                Log.w(TAG, "Heartbeat failed: ${response.code()}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Heartbeat error", e)
        }
    }

    private fun handleRemoteCommand(command: String) {
        Log.d(TAG, "Received remote command: $command")
        // TODO: Handle commands like WIPE_DATA, LOCK_APP, etc.
    }

    private fun getDeviceIdentifier(): String {
        val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
        var deviceId = prefs.getString("device_id", null)
        
        // Generate device ID if not exists
        if (deviceId == null) {
            deviceId = java.util.UUID.randomUUID().toString()
            prefs.edit().putString("device_id", deviceId).apply()
        }
        
        return deviceId
    }

    private fun getSaleId(): String {
        val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
        return prefs.getString("sale_id", "") ?: ""
    }

    private fun getSessionToken(): String? {
        val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
        return prefs.getString("session_token", null)
    }

    private fun getBatteryLevel(): Int {
        return try {
            val batteryManager = getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager
            batteryManager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        } catch (e: Exception) {
            -1
        }
    }

    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, FCallApplication.CHANNEL_SYNC)
            .setContentTitle("F-Call đang chạy")
            .setContentText("Kết nối với server")
            .setSmallIcon(R.drawable.ic_call)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        heartbeatJob?.cancel()
        scope.cancel()
        Log.d(TAG, "HeartbeatService destroyed")
    }
}
