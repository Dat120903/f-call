package com.fcall.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.fcall.app.data.repository.CustomerRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class RecordingReceiver : BroadcastReceiver() {

    @Inject
    lateinit var customerRepository: CustomerRepository

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "com.fcall.app.RECORDING_COMPLETE") {
            val callId = intent.getStringExtra("call_id")
            val filePath = intent.getStringExtra("file_path")

            Log.d("RecordingReceiver", "Received recording: $callId -> $filePath")

            if (callId != null && filePath != null) {
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        customerRepository.updateCallRecording(callId, filePath)
                        Log.d("RecordingReceiver", "Database updated for call $callId")
                    } catch (e: Exception) {
                        Log.e("RecordingReceiver", "Error updating DB", e)
                    }
                }

                // Trigger Upload Service
                val uploadIntent = Intent(context, com.fcall.app.service.UploadService::class.java).apply {
                    putExtra("file_path", filePath)
                    putExtra("call_id", callId)
                    putExtra("customer_id", intent.getStringExtra("customer_id"))
                }
                androidx.core.content.ContextCompat.startForegroundService(context, uploadIntent)
            }
        }
    }
}
