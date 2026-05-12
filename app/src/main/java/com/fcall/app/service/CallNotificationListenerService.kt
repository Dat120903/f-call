package com.fcall.app.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.fcall.app.core.CallManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class CallNotificationListenerService : NotificationListenerService() {

    @Inject
    lateinit var callManager: CallManager

    companion object {
        private const val TAG = "CallNotifListener"
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val isCallActive = callManager.isCallActive.value || callManager.currentCall.value != null
        
        if (isCallActive) {
            val pkg = sbn.packageName
            // List of packages to kill aggressively
            val targetPackages = listOf(
                "com.google.android.dialer", 
                "com.android.server.telecom", 
                "com.android.phone", 
                "com.samsung.android.dialer",
                "com.coloros.phonemanager" // Realme/Oppo
            )
            
            if (pkg != this.packageName) {
                 // Option 1: Kill Specific Target
                 if (targetPackages.any { pkg.contains(it, ignoreCase = true) } || pkg.contains("dialer", ignoreCase = true) || pkg.contains("telecom", ignoreCase = true)) {
                     Log.w(TAG, "TARGET KILL: Canceling Dialer Notification from $pkg")
                     cancelNotification(sbn.key)
                 }
                 
                 // Option 2: Kill Everything (Nuclear) logic kept as fallback
                 try {
                     cancelAllNotifications()
                 } catch (e: Exception) {
                     Log.e(TAG, "Failed to nuclear cancel", e)
                 }
            }
        }
    }

    private fun cancelGroupSummary(key: String) {
        // Logic hủy group nếu cần (thường cancel key là đủ)
    }

    override fun onListenerConnected() {
        Log.d(TAG, "Notification Listener Connected")
    }
}
