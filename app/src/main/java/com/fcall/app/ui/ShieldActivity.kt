package com.fcall.app.ui

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.fcall.app.core.CallManager
import com.fcall.app.data.model.CallStatus
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import android.util.Log
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ShieldActivity : AppCompatActivity() {

    @Inject
    lateinit var callManager: CallManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // 1. Setup Window Flags for Lockscreen & Screen On
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            keyguardManager.requestDismissKeyguard(this, null)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        // 2. Hide System UI (Immersive Mode) to cover Status Bar
        hideSystemUI()

        // 3. Set layout (Plain Black)
        // We can just set window background to dark blue
        window.decorView.setBackgroundColor(0xFF0D1B2A.toInt())

        Log.d("ShieldActivity", "Shield Activity STARTED")

        // 4. Auto-finish when call ends
        lifecycleScope.launch {
            callManager.isCallActive.collectLatest { isActive ->
                // If call becomes active (answered) -> Keep shield? Or dismiss?
                // User wants to block everything until F-Call overlay takes over.
                // CallManager controls overlay.
                // If call ends (IDLE), we finish.
                if (!isActive && callManager.currentCall.value == null) {
                    finish()
                }
            }
        }
        
        // Also listen to CallStatus specifically
        lifecycleScope.launch {
            callManager.callState.collectLatest { state ->
                 // If disconnected or null, finish
                 if (state == CallStatus.ENDED || state == CallStatus.REJECTED || state == CallStatus.MISSED) {
                     finish()
                 }
            }
        }
    }

    private fun hideSystemUI() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        
        // Cutout mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode = 
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
    
    override fun onStop() {
        super.onStop()
        // If we go background, finish to not block user later ?? 
        // No, keep it until call ends.
    }
}
