package com.fcall.app.service

import android.telecom.Call
import android.telecom.InCallService
import android.util.Log
import com.fcall.app.core.CallManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * InCallService implementation to receive call events from the system.
 * This is required to get the Call object and pass it to CallManager.
 */
@AndroidEntryPoint
class TelecomCallService : InCallService() {

    @Inject
    lateinit var callManager: CallManager

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            super.onStateChanged(call, state)
            callManager.onCallStateChanged(call, state)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d("TelecomCallService", "onCreate called")
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        Log.d("TelecomCallService", "Call Added: ${call.details.handle}")
        
        call.registerCallback(callCallback)
        try {
            callManager.updateCall(call)
            callManager.onCallStateChanged(call, call.state)
        } catch (e: Exception) {
            Log.e("TelecomCallService", "Error updating call manager", e)
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        Log.d("TelecomCallService", "Call Removed")
        call.unregisterCallback(callCallback)
        callManager.updateCall(null)
    }
}
