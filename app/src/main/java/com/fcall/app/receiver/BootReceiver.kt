package com.fcall.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.fcall.app.service.HeartbeatService

/**
 * Receiver for device boot completed
 * Starts background services
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON") {
            
            Log.d(TAG, "Device booted, starting services")
            
            // Start heartbeat service
            val serviceIntent = Intent(context, HeartbeatService::class.java)
            context.startForegroundService(serviceIntent)
        }
    }
}
