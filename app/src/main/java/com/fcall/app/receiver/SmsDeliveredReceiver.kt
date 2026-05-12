package com.fcall.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Receiver for SMS delivered confirmation
 */
class SmsDeliveredReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SmsDeliveredReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "SMS delivered")
        // Update SMS status in database
    }
}
