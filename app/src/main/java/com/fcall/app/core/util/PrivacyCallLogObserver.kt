package com.fcall.app.core.util

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Observes changes to System Call Log and immediately deletes sensitive numbers
 */
class PrivacyCallLogObserver(
    private val context: Context
) : ContentObserver(Handler(Looper.getMainLooper())) {

    private var targetNumber: String? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    fun startWatching(number: String) {
        targetNumber = number
        try {
            context.contentResolver.registerContentObserver(
                CallLog.Calls.CONTENT_URI,
                true,
                this
            )
            Log.d(TAG, "Started watching call log for: $number")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register observer", e)
        }
    }

    fun stopWatching() {
        try {
            context.contentResolver.unregisterContentObserver(this)
            targetNumber = null
            Log.d(TAG, "Stopped watching call log")
        } catch (e: Exception) {
            // Ignore if not registered
        }
    }

    override fun onChange(selfChange: Boolean, uri: Uri?) {
        super.onChange(selfChange, uri)
        Log.d(TAG, "Call Log changed: $uri")
        
        targetNumber?.let { number ->
            scope.launch {
                // Aggressive cleanup triggered by DB change
                // Use SystemWiper
                com.fcall.app.core.SystemWiper.wipeCallByNumber(context, number)
            }
        }
    }

    companion object {
        private const val TAG = "PrivacyCallLogObserver"
    }
}
