package com.fcall.app.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.SmsManager
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint

/**
 * Service for sending SMS in the background
 * Required for default SMS app implementation
 */
@AndroidEntryPoint
class HeadlessSmsSendService : Service() {

    companion object {
        private const val TAG = "HeadlessSmsSendService"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "HeadlessSmsSendService started")
        
        // Handle quick reply from notification
        val action = intent?.action
        if (action == "android.intent.action.RESPOND_VIA_MESSAGE") {
            val recipients = intent.getStringArrayExtra("android.intent.extra.PHONE_NUMBER")
            val message = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            
            if (!recipients.isNullOrEmpty() && !message.isNullOrEmpty()) {
                sendSms(recipients[0], message)
            }
        }
        
        stopSelf(startId)
        return START_NOT_STICKY
    }

    private fun sendSms(recipient: String, message: String) {
        try {
            val smsManager = SmsManager.getDefault()
            smsManager.sendTextMessage(recipient, null, message, null, null)
            Log.d(TAG, "SMS sent to: ${recipient.take(6)}...")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send SMS", e)
        }
    }
}
