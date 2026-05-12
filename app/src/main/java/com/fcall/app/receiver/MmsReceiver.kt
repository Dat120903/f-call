package com.fcall.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Receiver for MMS messages
 */
/**
 * Receiver for MMS messages
 */
class MmsReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "MmsReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "MMS received")
        // Handle MMS message
        // For now, we just log it - MMS handling is more complex
    }
}
