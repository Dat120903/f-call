package com.fcall.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.fcall.app.core.CallManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class EndCallReceiver : BroadcastReceiver() {
    
    @Inject
    lateinit var callManager: CallManager
    
    override fun onReceive(context: Context, intent: Intent) {
        Log.i("EndCallReceiver", "End call action received from notification")
        callManager.endCall()
    }
}
