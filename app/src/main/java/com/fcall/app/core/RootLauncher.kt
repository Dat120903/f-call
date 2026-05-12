package com.fcall.app.core

import android.util.Log

object RootLauncher {
    private const val TAG = "RootLauncher"

    fun launchInCallActivity(phoneNumber: String) {
        try {
            Log.w(TAG, "Attempting ROOT launch for InCallActivity...")
            val cmd = "am start -n com.fcall.app/.ui.call.InCallActivity --es PHONE_NUMBER \"$phoneNumber\" --ez IS_ROOT_LAUNCH true --activity-brought-to-front --activity-reorder-to-front"
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            process.waitFor()
            Log.i(TAG, "ROOT launch command executed.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch via ROOT", e)
        }
    }
}
