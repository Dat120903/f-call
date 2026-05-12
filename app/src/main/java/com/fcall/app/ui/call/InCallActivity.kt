package com.fcall.app.ui.call

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.fcall.app.R
import com.fcall.app.core.CallManager
import com.fcall.app.data.model.CallStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import android.util.Log
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive


@AndroidEntryPoint
class InCallActivity : AppCompatActivity() {

    @Inject
    lateinit var callManager: CallManager

    @Inject
    lateinit var customerRepository: com.fcall.app.data.repository.CustomerRepository

    private lateinit var container: FrameLayout
    private var currentLayoutRes: Int = -1
    private var updateJob: Job? = null
    private var countdownJob: Job? = null
    private var safetyTimeoutJob: Job? = null
    private var isOnPostCallScreen = false
    private var hasReceivedCallState = false

    override fun onCreate(savedInstanceState: Bundle?) {
        showOnLockScreen()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_in_call)
        
        container = findViewById(R.id.mainContainer)

        // IMPORTANT: Show ongoing UI immediately from the default layout
        // The activity_in_call.xml already has blue gradient + "Đang kết nối..." text
        // So user sees something right away before state flow triggers
        
        setupStateDiffing()
        startSafetyTimeout()
    }
    
    /**
     * Safety net: If no real call state arrives within 10 seconds,
     * auto-dismiss this activity. Prevents permanent black/blue screen
     * from USSD codes or other non-call triggers.
     */
    private fun startSafetyTimeout() {
        safetyTimeoutJob?.cancel()
        safetyTimeoutJob = lifecycleScope.launch {
            delay(10000) // 10 seconds
            if (!hasReceivedCallState && !isOnPostCallScreen) {
                Log.w("InCallActivity", "Safety timeout: No call state received in 10s, auto-dismissing")
                safeFinish()
            }
        }
    }

    /**
     * Called when this activity is reused (FLAG_ACTIVITY_SINGLE_TOP/CLEAR_TOP).
     * CRITICAL: Reset all state so the new call gets a fresh UI.
     * Without this, isOnPostCallScreen stays true from the previous call,
     * blocking all state updates for the new call.
     */
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        Log.d("InCallActivity", "onNewIntent: Resetting state for new call")
        
        // Reset state
        isOnPostCallScreen = false
        hasReceivedCallState = false
        currentLayoutRes = -1
        updateJob?.cancel()
        countdownJob?.cancel()
        
        // CRITICAL: Check current call state IMMEDIATELY after reset.
        // StateFlow won't re-emit the same value to existing collectors,
        // so we must manually sync hasReceivedCallState with current state.
        val currentState = callManager.callState.value
        if (currentState == CallStatus.DIALING || currentState == CallStatus.CONNECTED || currentState == CallStatus.RINGING) {
            hasReceivedCallState = true
            Log.d("InCallActivity", "onNewIntent: Call already active ($currentState), keeping hasReceivedCallState=true")
        }
        
        // Restart safety timeout only if call state is not confirmed
        if (!hasReceivedCallState) {
            startSafetyTimeout()
        } else {
            safetyTimeoutJob?.cancel()
        }
    }

    private fun showOnLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            keyguardManager.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }

    private fun setupStateDiffing() {
        lifecycleScope.launch {
            callManager.callState.collect { status ->
                Log.d("InCallActivity", "State received: $status | hasReceived=$hasReceivedCallState | onPostCall=$isOnPostCallScreen | currentLayout=$currentLayoutRes")
                // SAFETY: Don't update UI if activity is dying
                if (isFinishing || isDestroyed) {
                    Log.w("InCallActivity", "Activity is finishing/destroyed, ignoring state: $status")
                    return@collect
                }
                // If on Post-Call, LOCK the screen until user picks a tag
                if (isOnPostCallScreen) {
                    Log.d("InCallActivity", "Ignoring state change - Locked on Post-Call")
                    return@collect
                }
                when (status) {
                    CallStatus.RINGING -> {
                        hasReceivedCallState = true
                        safetyTimeoutJob?.cancel()
                        showUI(R.layout.overlay_incoming)
                    }
                    CallStatus.INITIATED -> {
                        // Show ongoing UI immediately but keep safety timeout running
                        // and don't lock back button
                        showUI(R.layout.overlay_ongoing)
                    }
                    CallStatus.DIALING -> {
                        hasReceivedCallState = true
                        safetyTimeoutJob?.cancel()
                        showUI(R.layout.overlay_ongoing)
                    }
                    CallStatus.CONNECTED -> {
                        hasReceivedCallState = true
                        safetyTimeoutJob?.cancel()
                        showUI(R.layout.overlay_ongoing)
                    }
                    CallStatus.DISCONNECTED, CallStatus.ENDED, CallStatus.MISSED, CallStatus.REJECTED -> {
                        // For OUTGOING calls, ALWAYS show post-call (so Sale can note 'Không nghe máy' etc)
                        // For INCOMING calls, ONLY show post-call if it was actually answered
                        val isOutgoing = callManager.getCurrentCallType() == com.fcall.app.data.model.CallType.OUTGOING
                        val hasPhoneNumber = !callManager.currentRawNumber.isNullOrEmpty()
                        
                        if (hasPhoneNumber && (isOutgoing || callManager.wasCallAnswered())) {
                            isOnPostCallScreen = true
                            showUI(R.layout.overlay_post_call)
                        } else {
                            Log.d("InCallActivity", "Call was INCOMING MISSED/REJECTED - skipping post-call screen")
                            safeFinish()
                        }
                    }
                    else -> {
                        Log.d("InCallActivity", "Unhandled CallStatus: $status")
                    }
                }
            }
        }
    }

    private fun showUI(layoutRes: Int) {
        if (currentLayoutRes == layoutRes) {
            Log.d("InCallActivity", "showUI: Layout $layoutRes already shown, skipping")
            return
        }
        // SAFETY: Prevent BadTokenException by checking activity state
        if (isFinishing || isDestroyed) {
            Log.w("InCallActivity", "showUI blocked - Activity is finishing/destroyed")
            return
        }
        
        // Cleanup previous jobs
        updateJob?.cancel()
        countdownJob?.cancel()
        
        try {
            Log.d("InCallActivity", "showUI: Inflating layout $layoutRes")
            container.removeAllViews()
            val view = LayoutInflater.from(this).inflate(layoutRes, container, false)
            container.addView(view)
            currentLayoutRes = layoutRes
            Log.d("InCallActivity", "showUI: Layout inflated and added successfully. Child count: ${container.childCount}")
            
            // Bind logic based on layout
            when (layoutRes) {
                R.layout.overlay_incoming -> bindIncoming(view)
                R.layout.overlay_ongoing -> bindOngoing(view)
                R.layout.overlay_post_call -> bindPostCall(view)
            }
            Log.d("InCallActivity", "showUI: Binding complete for layout $layoutRes")
        } catch (e: Exception) {
            Log.e("InCallActivity", "showUI CRASH", e)
            // Show error on screen so user can screenshot it for debugging
            try {
                container.removeAllViews()
                val errorText = android.widget.TextView(this).apply {
                    text = "LỖI GIAO DIỆN:\n${e.javaClass.simpleName}: ${e.message}\n\n${Log.getStackTraceString(e).take(800)}"
                    setTextColor(android.graphics.Color.WHITE)
                    textSize = 12f
                    setPadding(32, 100, 32, 32)
                }
                container.addView(errorText)
            } catch (e2: Exception) {
                Log.e("InCallActivity", "Even error display failed", e2)
            }
        }
    }

    // --- BINDING LOGIC (Ported from Service) ---
    private fun bindIncoming(view: View) {
         val tvName = view.findViewById<TextView>(R.id.tvCustomerName)
         val tvCountdown = view.findViewById<TextView>(R.id.tvCountdown)
         val btnAnswer = view.findViewById<View>(R.id.btnAnswer)
         val btnReject = view.findViewById<View>(R.id.btnReject)

         bindCustomerData(tvName)

         // Show static text (no auto-reject timer)
         tvCountdown.text = "Cuộc gọi đến"

         btnAnswer.setOnClickListener {
              callManager.answerCall()
         }
         btnReject.setOnClickListener {
              callManager.rejectCall()
         }
    }

    private fun bindOngoing(view: View) {
        val tvName = view.findViewById<TextView>(R.id.tvCustomerName)
        val tvDuration = view.findViewById<TextView>(R.id.tvDuration)
        val btnEnd = view.findViewById<View>(R.id.btnEndCall)
        val btnSpeaker = view.findViewById<ImageButton>(R.id.btnSpeaker)
        val btnMute = view.findViewById<ImageButton>(R.id.btnMute)

        bindCustomerData(tvName)
        
        // Timer: Show "Connecting" until CONNECTED, then start counting
        tvDuration.text = "Đang kết nối..."
        
        updateJob = lifecycleScope.launch {
            var callStartTime: Long? = null
            callManager.callState.collect { status ->
                when (status) {
                    CallStatus.CONNECTED -> {
                        if (callStartTime == null) {
                            callStartTime = System.currentTimeMillis()
                        }
                        // Start ticking
                        while (isActive && callManager.callState.value == CallStatus.CONNECTED) {
                            val elapsed = (System.currentTimeMillis() - callStartTime!!) / 1000
                            tvDuration.text = String.format("%02d:%02d", elapsed / 60, elapsed % 60)
                            delay(1000)
                        }
                    }
                    CallStatus.DIALING -> {
                        tvDuration.text = "Đang kết nối..."
                    }
                    else -> { /* State will transition UI via setupStateDiffing */ }
                }
            }
        }

        btnEnd.setOnClickListener {
            safeToast("Đang dập máy...")
            callManager.endCall()
        }
        
        btnSpeaker.setOnClickListener {
            val isOn = !it.isSelected
            it.isSelected = isOn
            callManager.setSpeaker(isOn)
            btnSpeaker.setImageResource(if (isOn) R.drawable.ic_speaker_on else R.drawable.ic_speaker_off)
        }
        
        btnMute.setOnClickListener {
            val isMute = !it.isSelected
            it.isSelected = isMute
            callManager.setMute(isMute)
            btnMute.setImageResource(if (isMute) R.drawable.ic_mic_off else R.drawable.ic_mic)
        }
    }

    private fun bindPostCall(view: View) {
        val tvName = view.findViewById<TextView>(R.id.tvCustomerNamePost)
        
        // CACHE customer and callLogId at the moment post-call screen is shown
        // This prevents null issue when CallManager clears data after 5 seconds
        val cachedCustomer = callManager.currentCustomer.value
        val cachedCallLogId = callManager.getCurrentCallLogId()
        Log.d("InCallActivity", "Post-Call Customer: ${cachedCustomer?.name ?: "NULL (Số lạ)"} | ID: ${cachedCustomer?.id} | CallLogId: $cachedCallLogId")
        tvName.text = cachedCustomer?.name ?: getString(R.string.unknown_number)

        // Map button IDs to CustomerStatus enum
        val tagMapping = mapOf(
            R.id.btnNoAnswer to com.fcall.app.data.model.CustomerStatus.NO_ANSWER,
            R.id.btnCallback to com.fcall.app.data.model.CustomerStatus.CALLBACK,
            R.id.btnClosed to com.fcall.app.data.model.CustomerStatus.CLOSED,
            R.id.btnRejected to com.fcall.app.data.model.CustomerStatus.REJECTED,
            R.id.btnWrongNumber to com.fcall.app.data.model.CustomerStatus.WRONG_NUMBER,
            R.id.btnInterested to com.fcall.app.data.model.CustomerStatus.INTERESTED
        )

        tagMapping.forEach { (btnId, status) ->
            view.findViewById<View>(btnId)?.setOnClickListener {
                val customer = cachedCustomer  // USE CACHED VALUE instead of Flow
                lifecycleScope.launch {
                    try {
                        if (cachedCallLogId != null) {
                            // updateCallResult writes BOTH CallLog.resultTag AND Customer.status
                            customerRepository.updateCallResult(cachedCallLogId, status, null)
                            Log.i("InCallActivity", "Updated CallLog $cachedCallLogId with tag: ${status.name}")
                        }
                        if (customer != null) {
                            customerRepository.updateCustomerStatus(customer.id, status)
                            Log.i("InCallActivity", "Updated Customer ${customer.id} status -> ${status.name}")
                        }
                    } catch (e: Exception) {
                        Log.e("InCallActivity", "Error updating status", e)
                    }
                    safeFinish()
                }
            }
        }
    }

    private fun bindCustomerData(tvName: TextView) {
         lifecycleScope.launch {
             callManager.currentCustomer.collect { c ->
                 tvName.text = c?.name ?: getString(R.string.unknown_number)
             }
         }
    }

    override fun onBackPressed() {
        if (!hasReceivedCallState || callManager.callState.value == CallStatus.INITIATED) {
            Log.w("InCallActivity", "Back pressed before real connection, allowing exit as safety hatch")
            super.onBackPressed()
            return
        }
        
        Log.w("InCallActivity", "Back pressed ignored - Call UI is active and locked")
        safeToast("Vui lòng chọn kết quả cuộc gọi trước khi thoát!")
    }

    override fun onDestroy() {
        // CRITICAL: Cancel all jobs to prevent BadTokenException
        updateJob?.cancel()
        countdownJob?.cancel()
        safetyTimeoutJob?.cancel()
        super.onDestroy()
    }

    /**
     * Safe Toast wrapper - prevents BadTokenException when activity is finishing
     */
    private fun safeToast(message: String) {
        try {
            if (!isFinishing && !isDestroyed) {
                Toast.makeText(this@InCallActivity, message, Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.w("InCallActivity", "Toast failed (activity dead): $message")
        }
    }

    /**
     * Safe finish wrapper - prevents crash when calling finish on dead activity
     */
    private fun safeFinish() {
        try {
            if (!isFinishing && !isDestroyed) {
                finishAndRemoveTask()
            }
        } catch (e: Exception) {
            Log.w("InCallActivity", "finishAndRemoveTask failed", e)
        }
    }
}
