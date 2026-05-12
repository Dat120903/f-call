package com.fcall.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import com.fcall.app.core.CallManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Receiver to detect call state changes without being the default dialer.
 */
@AndroidEntryPoint
class CallBroadcastReceiver : BroadcastReceiver() {

    @Inject
    lateinit var callManager: CallManager

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            
            Log.d("CallBroadcastReceiver", "State: $state, Number: $number")
            
            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    if (number != null) {
                        callManager.onLegacyCallStateChanged(CallManager.LegacyCallState.RINGING, number)
                    }
                }
                TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    callManager.onLegacyCallStateChanged(CallManager.LegacyCallState.OFFHOOK, null)
                }
                TelephonyManager.EXTRA_STATE_IDLE -> {
                    callManager.onLegacyCallStateChanged(CallManager.LegacyCallState.IDLE, null)
                }
            }
        } else if (action == Intent.ACTION_NEW_OUTGOING_CALL) {
            val number = intent.getStringExtra(Intent.EXTRA_PHONE_NUMBER)
            Log.d("CallBroadcastReceiver", "Outgoing Call to: $number")
            if (number != null) {
                callManager.onLegacyCallStateChanged(CallManager.LegacyCallState.DIALING, number)
            }
        }
    }
}
