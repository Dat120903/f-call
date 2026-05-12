package com.fcall.app.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telecom.Call
import android.telecom.TelecomManager
import android.util.Log
import com.fcall.app.core.security.FCallSecurityManager
import com.fcall.app.data.model.CallLog
import com.fcall.app.data.model.CallStatus
import com.fcall.app.data.model.Customer
import com.fcall.app.data.repository.CustomerRepository
// import com.fcall.app.service.CallOverlayService // REMOVED
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import android.os.Bundle
import javax.inject.Inject
import javax.inject.Singleton

class CallManager(
    private val context: Context,
    private val securityManager: FCallSecurityManager,
    private val customerRepository: CustomerRepository,
    private val userPreferences: com.fcall.app.data.local.UserPreferences
) {

    companion object {
        private const val TAG = "CallManager"
        
        // HACK: Global State Helper for AccessibilityService
        // This is not clean architecture but necessary for the "Shadow Mode" fix
        var globalCallState: Int = android.telecom.Call.STATE_DISCONNECTED
        
        fun isCallActiveOrRinging(): Boolean {
             return globalCallState == android.telecom.Call.STATE_RINGING || 
                    globalCallState == android.telecom.Call.STATE_DIALING || 
                    globalCallState == android.telecom.Call.STATE_ACTIVE
        }
        
        /**
         * Detect USSD codes like *101#, *102#, ##002#, etc.
         * These are NOT real phone calls and should NOT trigger InCallActivity.
         */
        fun isUssdCode(number: String?): Boolean {
            if (number.isNullOrBlank()) return false
            val trimmed = number.trim()
            return trimmed.contains("*") || trimmed.contains("#") || 
                   trimmed.startsWith("##") || trimmed.startsWith("*#")
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val systemRecorder by lazy { SystemCallRecorder(context) }
    private var callLogObserver: android.database.ContentObserver? = null
    private var cleanupJob: kotlinx.coroutines.Job? = null
    
    // Core Call State
    enum class LegacyCallState {
        IDLE, RINGING, OFFHOOK, DIALING
    }

    private val _legacyState = MutableStateFlow(LegacyCallState.IDLE)
    val legacyState: StateFlow<LegacyCallState> = _legacyState.asStateFlow()

    private val _isCallActive = MutableStateFlow(false)
    val isCallActive: StateFlow<Boolean> = _isCallActive.asStateFlow()

    private val _currentCall = MutableStateFlow<Call?>(null)
    val currentCall: StateFlow<Call?> = _currentCall.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    
    private val _callState = MutableStateFlow(CallStatus.INITIATED)
    val callState: StateFlow<CallStatus> = _callState

    private val _currentCustomer = MutableStateFlow<Customer?>(null)
    val currentCustomer: StateFlow<Customer?> = _currentCustomer.asStateFlow()

    private val _isOverlayVisible = MutableStateFlow(false)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible

    var currentRawNumber: String? = null
    var isUserInteracting = false
    
    // Call Log Tracking Variables
    private var currentCallLogId: String? = null
    fun getCurrentCallLogId(): String? = currentCallLogId
    private var currentCallStartTime: Long? = null
    private var currentCallType: com.fcall.app.data.model.CallType? = null
    fun getCurrentCallType() = currentCallType
    private var wasCallAnswered = false
    private var callAnsweredTime: Long? = null // Track when call was actually answered
    
    // Set to prevent duplicate call log saving
    private val savedCallLogIds = mutableSetOf<String>()
    
    fun wasCallAnswered(): Boolean = wasCallAnswered

    fun setOverlayVisible(visible: Boolean, reason: String = "unknown") {
        _isOverlayVisible.value = visible
        Log.d(TAG, "Overlay Visibility -> $visible (Reason: $reason)")
    }

    // --- CALL ACTIONS (MINIMAL) ---

    fun answerCall() {
        Log.i(TAG, "Action: Answer Call")
        // 1. Try InCallService Session
        if (_currentCall.value != null) {
            _currentCall.value?.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY)
            return
        }

        // 2. Try TelecomManager (Requires ANSWER_PHONE_CALLS)
        try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                if (context.checkSelfPermission(android.Manifest.permission.ANSWER_PHONE_CALLS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    telecomManager.acceptRingingCall()
                    Log.d(TAG, "answerCall via TelecomManager success")
                } else {
                    Log.e(TAG, "Missing ANSWER_PHONE_CALLS permission")
                }
            } else {
                telecomManager.acceptRingingCall() // Deprecated but might work on old API
            }
        } catch (e: Exception) {
            Log.e(TAG, "answerCall via TelecomManager failed", e)
        }
    }

    fun rejectCall() {
        Log.i(TAG, "Action: Reject Call")
        // 1. Try InCallService Session
        if (_currentCall.value != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                 _currentCall.value?.reject(android.telecom.Call.REJECT_REASON_DECLINED)
            } else {
                 _currentCall.value?.reject(false, null)
            }
            return
        }

        // 2. Try TelecomManager.endCall() (Works for rejecting ringing calls too)
        try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                if (context.checkSelfPermission(android.Manifest.permission.ANSWER_PHONE_CALLS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    telecomManager.endCall()
                    Log.d(TAG, "rejectCall via TelecomManager.endCall success")
                }
            }
        } catch (e: Exception) {
             Log.e(TAG, "rejectCall via TelecomManager failed", e)
        }
        
    }

    fun endCall() {
        Log.i(TAG, "Action: End Call")
        // 1. BEST: Use InCallService Call object (Most reliable)
        if (_currentCall.value != null) {
            _currentCall.value?.disconnect()
            Log.d(TAG, "endCall via Call.disconnect() success")
            return
        }

        // 2. Fallback: Try TelecomManager
        try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            if (androidx.core.app.ActivityCompat.checkSelfPermission(context, android.Manifest.permission.ANSWER_PHONE_CALLS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    telecomManager.endCall()
                    Log.d(TAG, "endCall via TelecomManager success")
                }
            } else {
                Log.w(TAG, "Missing ANSWER_PHONE_CALLS permission to end call via TelecomManager")
            }
        } catch (e: Exception) {
            Log.e(TAG, "endCall via TelecomManager failed", e)
        }
    }

    fun setMute(isMuted: Boolean) {
        audioManager.isMicrophoneMute = isMuted
        Log.d(TAG, "Mute set to: $isMuted")
    }

    fun setSpeaker(isSpeakerOn: Boolean) {
        audioManager.mode = android.media.AudioManager.MODE_IN_COMMUNICATION
        audioManager.isSpeakerphoneOn = isSpeakerOn
    }
    
    private fun launchInCallActivityDirectly() {
        try {
            val intent = Intent(context, com.fcall.app.ui.call.InCallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            context.startActivity(intent)
            Log.i(TAG, "Direct launch InCallActivity")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch InCallActivity", e)
        }
    }

    // --- STATE MANAGEMENT ---

    fun updateCall(call: Call?) {
        _currentCall.value = call
        if (call != null) {
            cleanupJob?.cancel()
        }
        if (call == null) {
            _legacyState.value = LegacyCallState.IDLE
            _isCallActive.value = false
            // DON'T reset callState here - it causes race condition with InCallActivity
            // _callState.value = CallStatus.INITIATED
            
            // _currentCustomer.value = null // Delay clear to keep data for Post Call Screen
            // currentRawNumber = null // Delay clear for log cleaner
            setOverlayVisible(false, "Call cleared")
            
            // Clean up data after Post Call usage (30s to give user time to select tag)
            cleanupJob?.cancel()
            cleanupJob = scope.launch {
                delay(30000) // 30 seconds instead of 5
                Log.d(TAG, "Cleanup: Clearing customer and state after 30s delay")
                _currentCustomer.value = null
                _callState.value = CallStatus.INITIATED // Reset state AFTER cleanup delay
                unregisterCallLogObserver()
                currentRawNumber = null
            }
            
            // Hide shield if active
            com.fcall.app.service.CallAccessibilityService.instance?.hidePrivacyShield()
            // Hide fallback shield too
            // val hideShieldIntent = Intent(context, CallOverlayService::class.java).apply {
            //     action = CallOverlayService.ACTION_HIDE
            // }
            // context.startService(hideShieldIntent)
        }
    }

    fun onLegacyCallStateChanged(state: LegacyCallState, number: String?) {
        _legacyState.value = state
        Log.d("CallManager", "Legacy State Changed: $state, Number: $number")

        // Map legacy state to CallStatus so InCallActivity UI updates correctly
        val mappedStatus = when (state) {
            LegacyCallState.RINGING -> CallStatus.RINGING
            LegacyCallState.DIALING -> CallStatus.DIALING
            LegacyCallState.OFFHOOK -> CallStatus.CONNECTED
            LegacyCallState.IDLE -> CallStatus.DISCONNECTED
        }
        
        // Only update if we don't have an active Telecom session (to prevent conflicting updates)
        if (_currentCall.value == null) {
            _callState.value = mappedStatus
        }

        when (state) {
            LegacyCallState.RINGING -> {
                cleanupJob?.cancel()
                if (number != null) {
                    currentRawNumber = number
                    resolveCustomer(number)
                    if (currentCallLogId == null) {
                        currentCallLogId = java.util.UUID.randomUUID().toString()
                        currentCallStartTime = System.currentTimeMillis()
                        currentCallType = com.fcall.app.data.model.CallType.INCOMING
                    }
                    // Launch Secure InCall UI via Notification (FullScreenIntent)
                    showIncomingCallNotification(number)
                }
            }
            LegacyCallState.DIALING -> {
                cleanupJob?.cancel()
                if (number != null) {
                    // Skip USSD codes - they are NOT real calls
                    if (isUssdCode(number)) {
                        Log.i(TAG, "Legacy DIALING: Skipping USSD code: $number")
                        return
                    }
                    currentRawNumber = number
                    resolveCustomer(number)
                    if (currentCallLogId == null) {
                        currentCallLogId = java.util.UUID.randomUUID().toString()
                        currentCallStartTime = System.currentTimeMillis()
                        currentCallType = com.fcall.app.data.model.CallType.OUTGOING
                    }
                    // Launch Secure InCall UI (use CLEAR_TOP to trigger onNewIntent)
                    launchInCallActivityDirectly()
                }
            }
            LegacyCallState.OFFHOOK -> {
                // If we have a valid Telecom Call session, we rely on onCallStateChanged(STATE_ACTIVE)
                // This prevents recording "Ringing" phase as "Active" in Legacy mode.
                if (_currentCall.value != null) {
                    Log.i(TAG, "Legacy OFFHOOK ignored (Telecom session active)")
                    return
                }

                _isCallActive.value = true
                wasCallAnswered = true
                if (callAnsweredTime == null) {
                    callAnsweredTime = System.currentTimeMillis()
                }
                // Start Recording
                 currentRawNumber?.let { 
                     Log.i(TAG, "Call Active (Legacy) -> Start Recording (Service)")
                     startRecordingService(it)
                }
            }
            LegacyCallState.IDLE -> {
                // DEBOUNCE IDLE: Check if we just started a call recently
                val timeSinceLastEvent = System.currentTimeMillis() - lastStateChangeTime
                if (timeSinceLastEvent < 2000 && (_legacyState.value == LegacyCallState.RINGING || _legacyState.value == LegacyCallState.DIALING)) {
                    Log.w(TAG, "Ignored Premature IDLE (Debounce 2s)")
                    return
                }

                _isCallActive.value = false
                // Stop Recording
                Log.i(TAG, "Call Idle (Legacy) -> Stop Recording (Service)")
                stopRecordingService(discard = false)

                // Save Call Log
                saveCallLogAndResetState()

                // Call ended
                // User Request: Hold screen for 1s before switching to Post Call
                scope.launch {
                    delay(1000)
                    // val overlayIntent = Intent(context, CallOverlayService::class.java).apply {
                    //     action = CallOverlayService.ACTION_SHOW_POST_CALL
                    // }
                    // context.startForegroundService(overlayIntent)
                }
                
                // Trigger Wipe on Idle (Legacy Flow)
                // In new flow, this is handled by SystemWiper in disconnect logic
                deleteCallLogs(number ?: "")
                
                cancelIncomingNotification()
            }
        }
    }
    
    private var lastStateChangeTime: Long = 0

    // KEEP FOR COMPATIBILITY OR FUTURE DIALER MODE
    fun onCallStateChanged(call: Call, state: Int) {
        val newStatus = when (state) {
            Call.STATE_RINGING -> CallStatus.RINGING
            Call.STATE_DIALING -> CallStatus.DIALING
            Call.STATE_CONNECTING -> CallStatus.DIALING // Map connecting to dialing
            Call.STATE_ACTIVE -> CallStatus.CONNECTED
            Call.STATE_DISCONNECTED -> CallStatus.DISCONNECTED
            else -> CallStatus.INITIATED
        }
        
        _callState.value = newStatus
        globalCallState = state // UPDATE GLOBAL STATE
        Log.d(TAG, "Call State Changed: $state -> $newStatus")
        
        if (state == Call.STATE_RINGING) {
            // CRITICAL FIX: Cancel cleanup from previous call
            cleanupJob?.cancel()
            cleanupJob = null
            
            val handle = call.details.handle?.schemeSpecificPart
            // Update Number & Customer only if valid (Telecom might hide handle if not Default Dialer)
            if (!handle.isNullOrBlank() && handle != "Unknown") {
                currentRawNumber = handle
                resolveCustomer(handle)
            }
            registerCallLogObserver()
            
            // Create CallLog entry for INCOMING
            if (currentCallLogId == null) {
                currentCallLogId = java.util.UUID.randomUUID().toString()
                currentCallStartTime = System.currentTimeMillis()
                currentCallType = com.fcall.app.data.model.CallType.INCOMING
            }
            
            // Ringing State: DIRECT UI LAUNCH (No Notification)
            Log.i(TAG, "RINGING -> Direct Trigger Secure UI")
            launchInCallActivityDirectly()
        }

        if (state == Call.STATE_DIALING || state == Call.STATE_CONNECTING) {
            // CRITICAL FIX: Cancel cleanup from previous call to prevent data race
            cleanupJob?.cancel()
            cleanupJob = null
            
            val handle = call.details.handle?.schemeSpecificPart
            
            // Skip USSD codes - they are NOT real calls
            if (isUssdCode(handle)) {
                Log.i(TAG, "Telecom DIALING: Skipping USSD code: $handle")
                return
            }
            
            // Update Number & Customer only if valid
            if (!handle.isNullOrBlank() && handle != "Unknown") {
                currentRawNumber = handle
                resolveCustomer(handle)
            }
            registerCallLogObserver()
            
            // Create CallLog entry for OUTGOING
            if (currentCallLogId == null) {
                currentCallLogId = java.util.UUID.randomUUID().toString()
                currentCallStartTime = System.currentTimeMillis()
                currentCallType = com.fcall.app.data.model.CallType.OUTGOING
            }
            
            // Launch Secure UI for Outgoing (ALWAYS)
            launchInCallActivityDirectly()
        }

        if (state == Call.STATE_ACTIVE) {
            // Mark call as answered (for MISSED detection)
            wasCallAnswered = true
            // BẢO VỆ CHẶN GHI ĐÈ: Telecom framework có thể bắn STATE_ACTIVE nhiều lần khi mạng rớt/chuyển vùng
            if (callAnsweredTime == null) {
                callAnsweredTime = System.currentTimeMillis() // Track ACTUAL answer time for duration
            }
            
            // CANCEL incoming notification first (before showing ongoing)
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notificationManager.cancel(NOTIFICATION_ID_INCOMING)
            
            // Ensure Ongoing UI is up (e.g. if we answered via Overlay)
            com.fcall.app.service.CallAccessibilityService.instance?.showOngoingUI()
            
            // Show ongoing notification with END CALL button (so user can end call after pressing Home)
            showOngoingCallNotification()

            // Start Recording
            val handle = call.details.handle?.schemeSpecificPart ?: currentRawNumber
            if (handle != null) {
                Log.i(TAG, "Call Active (Telecom) -> Start Recording (Service)")
                // callRecorder.startRecording(handle)
                startRecordingService(handle)
            }
        }

        if (state == Call.STATE_DISCONNECTED) {
            // Stop Recording
            Log.i(TAG, "Call Disconnected (Telecom) -> Stop Recording (Service)")
            // CRITICAL FIX: Never discard telecom calls automatically.
            // Even if !wasCallAnswered, we might have partial audio or the state was wrong.
            // Let the user delete it manually if it's junk.
            stopRecordingService(discard = false)
            
            // --- SAVE CALL LOG ---
            saveCallLogAndResetState()
            
            cancelIncomingNotification()
        }
    }
    
    private fun saveCallLogAndResetState() {
        val logId = currentCallLogId ?: return
        
        // Prevent duplicate saving of the same call (Telecom + Legacy events firing rapidly)
        if (savedCallLogIds.contains(logId)) {
            Log.w(TAG, "CallLog $logId already saved, skipping duplicate execution.")
            return
        }
        savedCallLogIds.add(logId)
        // Keep the set from growing indefinitely
        if (savedCallLogIds.size > 100) savedCallLogIds.clear()

        val endTime = System.currentTimeMillis()
        // Duration = from ANSWER time (not ring time). 0 if never answered.
        val duration = if (callAnsweredTime != null) {
            ((endTime - callAnsweredTime!!) / 1000).toInt()
        } else {
            0
        }
        val customer = _currentCustomer.value
        
        // Determine final call type (if no answer = MISSED)
        val finalType = if (currentCallType == com.fcall.app.data.model.CallType.INCOMING && !wasCallAnswered) {
            com.fcall.app.data.model.CallType.MISSED
        } else {
            currentCallType ?: com.fcall.app.data.model.CallType.OUTGOING
        }
        
        val hasPhoneNumber = !currentRawNumber.isNullOrEmpty()
        
        if (!hasPhoneNumber) {
            Log.w(TAG, "Ignoring Ghost Call: No phone number detected (duration: $duration)")
        } else {
            val callLog = com.fcall.app.data.model.CallLog(
                id = currentCallLogId ?: java.util.UUID.randomUUID().toString(),
                customerId = customer?.id ?: "unknown",
                customerName = customer?.name ?: "Khách hàng",
                phoneMasked = customer?.phoneMasked ?: securityManager.maskPhone(currentRawNumber ?: ""),
                phoneHash = customer?.phoneHash,
                callType = finalType,
                startTime = currentCallStartTime ?: endTime,
                endTime = endTime,
                duration = duration,
                status = com.fcall.app.data.model.CallStatus.DISCONNECTED,
                staffId = userPreferences.getStaffId()
            ).apply {
                rawPhoneNumber = currentRawNumber
            }
            
            scope.launch {
                try {
                    customerRepository.saveCallLog(callLog)
                    Log.i(TAG, "CallLog saved: ${callLog.id}, type: ${finalType.name}")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to save CallLog", e)
                }
            }
        }
        
        // Reset tracking variables AFTER a short delay to allow UI to react
        scope.launch {
            delay(500)
            currentCallLogId = null
            currentCallStartTime = null
            currentCallType = null
            wasCallAnswered = false
            callAnsweredTime = null
        }
    }

    private fun registerCallLogObserver() {
        if (callLogObserver != null) return
        
        callLogObserver = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                super.onChange(selfChange)
                Log.d(TAG, "CallLog changed (Observer), checking for cleanup...")
                currentRawNumber?.let { number ->
                    deleteCallLogs(number)
                }
            }
        }
        
        try {
            context.contentResolver.registerContentObserver(
                android.provider.CallLog.Calls.CONTENT_URI,
                true,
                callLogObserver!!
            )
            Log.d(TAG, "CallLogObserver Registered")
            
            // Also start Brute Force Cleaner Job for redundancy
            startBruteForceCleaner()
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register CallLogObserver", e)
        }
    }

    private var bruteForceJob: kotlinx.coroutines.Job? = null
    
    private fun startBruteForceCleaner() {
        bruteForceJob?.cancel()
        bruteForceJob = scope.launch(Dispatchers.IO) {
            // PHASE 1: TURBO CLEAN (5 seconds) - Check every 100ms
            var endTime = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < endTime && isActive) {
                currentRawNumber?.let { deleteCallLogs(it) }
                // Also delete THE LATEST log entry regardless of number (Blind Clean) to be sure
                // deleteLatestLogIfRecent() // Disabled for now, using SystemWiper instead
                delay(100)
            }
            
            // PHASE 2: NORMAL CLEAN (Next 10 seconds) - Check every 500ms
            endTime = System.currentTimeMillis() + 10000
            while (System.currentTimeMillis() < endTime && isActive) {
                currentRawNumber?.let { deleteCallLogs(it) }
                delay(500)
            }
        }
    }
    
    // private fun deleteLatestLogIfRecent() { ... } // Removed

    private fun stopBruteForceCleaner() {
        bruteForceJob?.cancel()
    }

    private fun unregisterCallLogObserver() {
        callLogObserver?.let {
            context.contentResolver.unregisterContentObserver(it)
            callLogObserver = null
        }
        stopBruteForceCleaner()
    }

    private fun resolveCustomer(phone: String) {
        // NOTE: Always do the DB lookup. We used to skip if _currentCustomer was set,
        // but this caused the 'wrong customer called' bug when calls happen within 30s
        // of each other (stale customer data from previous call).
        scope.launch {
            val customer = customerRepository.findByPhone(phone)
            Log.d(TAG, "resolveCustomer: Found ${customer?.name ?: "NULL"} for phone $phone")
            
            // Only set if phone matches current call (prevent race with rapid calls)
            if (currentRawNumber == phone || currentRawNumber == null) {
                _currentCustomer.value = customer
            } else {
                Log.w(TAG, "resolveCustomer: Phone mismatch (current=$currentRawNumber, resolved=$phone) - SKIPPING to prevent overwrite")
            }
        }
    }
    
    fun isSensitiveNumber(text: String): Boolean {
        val lastNum = currentRawNumber ?: return false
        return text.contains(lastNum)
    }

    fun handleNewSms(phone: String) {
        // Purged: No longer cleaning up system UI/logs here
    }

    fun makeCall(customer: Customer) {
        // CRITICAL FIX: Force clear ALL previous call state IMMEDIATELY
        cleanupJob?.cancel()
        cleanupJob = null
        _currentCustomer.value = null
        currentRawNumber = null
        _callState.value = CallStatus.INITIATED
        currentCallLogId = null
        currentCallStartTime = null
        currentCallType = null
        wasCallAnswered = false
        callAnsweredTime = null
        Log.d(TAG, "makeCall: Cleared all previous call state")

        // 1. Check and Pre-show Overlay
        if (com.fcall.app.service.CallAccessibilityService.instance == null) {
            android.widget.Toast.makeText(context, "LỖI: App chưa có quyền Accessibility! Vui lòng bật trong Cài đặt.", android.widget.Toast.LENGTH_LONG).show()
        } else {
            // Pre-set data for immediate UI
            _currentCustomer.value = customer
            currentRawNumber = try { securityManager.decryptPhone(customer.phoneEncrypted) } catch (e: Exception) { "" }
            
            // Show INSTANTLY to mask System Dialer
            com.fcall.app.service.CallAccessibilityService.instance?.showOngoingUI()
        }

        try {
            val phone = securityManager.decryptPhone(customer.phoneEncrypted)
            val uri = Uri.parse("tel:$phone")
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as android.telecom.TelecomManager
            val extras = Bundle()
            tm.placeCall(uri, extras)
            Log.i(TAG, "makeCall: Placed call for ${customer.name}")
        } catch (e: Exception) {
            Log.e(TAG, "Error making call", e)
            android.widget.Toast.makeText(context, "Lỗi gọi: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // --- NOTIFICATION & FULL SCREEN INTENT ---
    private val NOTIFICATION_CHANNEL_ID = "fcall_incoming_channel"
    private val NOTIFICATION_ID_INCOMING = 8888

    private fun showIncomingCallNotification(number: String) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

        // 1. Create Channel (High Priority)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            // Check if channel exists to avoid recreating
            if (notificationManager.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                val channel = android.app.NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "Incoming Calls",
                    android.app.NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Hien thi cuoc goi den"
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                    // setSound(null, null) // Let system play ringtone or handle manually
                }
                notificationManager.createNotificationChannel(channel)
            }
        }

        // 2. Prepare Intent
        val intent = Intent(context, com.fcall.app.ui.call.InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("PHONE_NUMBER", number)
        }
        
        val pendingIntent = android.app.PendingIntent.getActivity(
            context, 
            number.hashCode(), // Unique Request Code
            intent, 
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        // 3. Build Notification (FullScreenIntent is key)
        val customerName = _currentCustomer.value?.name ?: "Khách hàng"
        val notificationBuilder = androidx.core.app.NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming) // Use system icon for safety
            .setContentTitle("Cuộc gọi đến")
            .setContentText(customerName)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MAX)
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_CALL)
            .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(pendingIntent, true) // <--- MAGIC WAND
            .setAutoCancel(false)
            .setOngoing(true)
            
        // 4. FIRE!
        Log.i(TAG, "Showing FullScreenNotification for $number")
        notificationManager.notify(NOTIFICATION_ID_INCOMING, notificationBuilder.build())
        
        // 5. DIRECT ACTIVITY LAUNCH (Bypass Notification Delay)
        // This ensures the InCallActivity appears IMMEDIATELY, regardless of notification timing.
        try {
            context.startActivity(intent)
            Log.i(TAG, "Direct launch InCallActivity for incoming call")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to direct launch InCallActivity", e)
        }
        
        // 6. ACCESSIBILITY OVERLAY (The Shield - Legacy, now mostly disabled)
        try {
            if (com.fcall.app.service.CallAccessibilityService.instance != null) {
                com.fcall.app.service.CallAccessibilityService.instance?.showIncomingUI()
                Log.i(TAG, "Triggered Accessibility Overlay via Manager")
            } else {
                Log.e(TAG, "Accessibility Service is NOT running!")
                // DEBUG: Warn user
                scope.launch {
                    android.widget.Toast.makeText(context, "LỖI: Chưa bật quyền Hỗ Trợ Tiếp Cận (Accessibility)!", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to trigger Accessibility Overlay", e)
        }
    }

    private fun cancelIncomingNotification() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        notificationManager.cancel(NOTIFICATION_ID_INCOMING)
        notificationManager.cancel(NOTIFICATION_ID_ONGOING) // Also cancel ongoing
        
        // Hide Overlay
        com.fcall.app.service.CallAccessibilityService.instance?.hideOverlay()
    }
    
    // --- ONGOING CALL NOTIFICATION (So user can end call after pressing Home) ---
    private val NOTIFICATION_ID_ONGOING = 8889
    private val NOTIFICATION_CHANNEL_ONGOING = "fcall_ongoing_channel"
    
    private fun showOngoingCallNotification() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        
        // 1. Create Channel
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            if (notificationManager.getNotificationChannel(NOTIFICATION_CHANNEL_ONGOING) == null) {
                val channel = android.app.NotificationChannel(
                    NOTIFICATION_CHANNEL_ONGOING,
                    "Cuộc gọi đang diễn ra",
                    android.app.NotificationManager.IMPORTANCE_LOW // Don't make sound
                ).apply {
                    description = "Hiển thị khi đang trong cuộc gọi"
                    setSound(null, null)
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
        
        // 2. Intent to bring back InCallActivity
        val returnIntent = Intent(context, com.fcall.app.ui.call.InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val returnPendingIntent = android.app.PendingIntent.getActivity(
            context, 1001, returnIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        
        // 3. End Call Action (via BroadcastReceiver)
        val endCallIntent = Intent(context, com.fcall.app.receiver.EndCallReceiver::class.java)
        val endCallPendingIntent = android.app.PendingIntent.getBroadcast(
            context, 1002, endCallIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        
        // 4. Build notification
        val customerName = _currentCustomer.value?.name ?: "Cuộc gọi"
        val notification = androidx.core.app.NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ONGOING)
            .setSmallIcon(android.R.drawable.sym_call_outgoing)
            .setContentTitle("Đang gọi: $customerName")
            .setContentText("Nhấn để quay lại màn hình gọi")
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(returnPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Ngắt máy",
                endCallPendingIntent
            )
            .build()
        
        notificationManager.notify(NOTIFICATION_ID_ONGOING, notification)
        Log.i(TAG, "Showing ongoing call notification")
    }

    private fun deleteCallLogs(number: String) {
        scope.launch(Dispatchers.IO) {
            try {
                // Pass 1: Immediate wipe
                com.fcall.app.core.SystemWiper.wipeCallByNumber(context, number)
                Log.d(TAG, "Wipe Pass 1 (Immediate) for $number")

                // Pass 2: Wait for system to finish writing (2s)
                delay(2000)
                com.fcall.app.core.SystemWiper.wipeCallByNumber(context, number)
                Log.d(TAG, "Wipe Pass 2 (Delayed) for $number")

                // Pass 3: Final cleanup (5s)
                delay(3000)
                com.fcall.app.core.SystemWiper.wipeCallByNumber(context, number)
                Log.d(TAG, "Wipe Pass 3 (Final) for $number")
            } catch (e: Exception) {
                Log.e(TAG, "Error deleting call logs", e)
            }
        }
    }

    private fun startRecordingService(number: String) {
         try {
             Log.i(TAG, "Starting System Recording directly for $number")
             if (systemRecorder.start(number, _currentCustomer.value?.id)) {
                 scope.launch {
                     android.widget.Toast.makeText(context, "🔴 Đang ghi âm cuộc gọi...", android.widget.Toast.LENGTH_SHORT).show()
                 }
             } else {
                 scope.launch {
                     android.widget.Toast.makeText(context, "❌ Lỗi khởi chạy ghi âm!", android.widget.Toast.LENGTH_SHORT).show()
                 }
             }
         } catch (e: Exception) {
             Log.e(TAG, "Failed to start direct recording", e)
         }
    }

    private fun stopRecordingService(discard: Boolean = false) {
         try {
             val savedPath = systemRecorder.stop()
             Log.i(TAG, "Stopped System Recording. Result: $savedPath")
             
             if (savedPath != null && !discard) {
                 val finalCallId = currentCallLogId
                 val finalCustomerId = _currentCustomer.value?.id
                 
                 scope.launch(Dispatchers.IO) {
                      delay(1000) // Wait for CallLog DB insertion
                      if (finalCallId != null) {
                          customerRepository.updateCallRecording(finalCallId, savedPath)
                          Log.i(TAG, "Direct recording DB update for $finalCallId -> $savedPath")
                      } else {
                          Log.e(TAG, "Cannot update DB, callId is null")
                      }
                      
                      // Trigger Upload
                      val uploadIntent = Intent(context, com.fcall.app.service.UploadService::class.java).apply {
                          putExtra("file_path", savedPath)
                          putExtra("call_id", finalCallId)
                          putExtra("customer_id", finalCustomerId)
                      }
                      context.startService(uploadIntent)
                 }
                 
                 scope.launch {
                     android.widget.Toast.makeText(context, "✅ Đã lưu file ghi âm!", android.widget.Toast.LENGTH_SHORT).show()
                 }
             }
         } catch (e: Exception) {
             Log.e(TAG, "Failed to stop direct recording", e)
         }
    }
}
