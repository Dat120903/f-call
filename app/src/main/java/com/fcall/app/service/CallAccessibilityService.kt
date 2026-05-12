package com.fcall.app.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.util.Log
import com.fcall.app.core.CallManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*
// import com.fcall.app.service.CallOverlayService // REMOVED

/**
 * Accessibility Service to detect UI changes and keep Overlay stable.
 */
@AndroidEntryPoint
class CallAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var callManager: CallManager

    @Inject
    lateinit var defaultAppProtector: com.fcall.app.core.security.DefaultAppProtector

    companion object {
        var instance: CallAccessibilityService? = null
    }

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var currentOverlayView: android.view.View? = null
    private var updateJob: Job? = null
    private var countdownJob: Job? = null
    private var currentLayoutId: Int = -1

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d("AccessibilityService", "Connected")
        startStateMonitoring()
        defaultAppProtector.startMonitoring()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Implemented to satisfy abstract class requirement
    }

    override fun onInterrupt() {
        // Implemented to satisfy abstract class requirement
    }

    private fun startStateMonitoring() {
        // OVERLAY UI DISABLED - MOVED TO InCallActivity (Default Dialer Logic)
    }
    
    // ... Methods kept to avoid build errors if referenced elsewhere, but empty ...
    fun showIncomingUI() { }
    fun showOngoingUI() { }
    fun showPostCallUI() { }
    fun hideOverlay() { 
        // Cleanup if anything lingering
        try {
            if (currentOverlayView != null) {
                val wm = getSystemService(WINDOW_SERVICE) as android.view.WindowManager
                wm.removeView(currentOverlayView)
                currentOverlayView = null
            }
        } catch (e: Exception) {}
    }

    private fun bindCustomerData(tvName: android.widget.TextView) {
         serviceScope.launch {
             callManager.currentCustomer.collect { c ->
                 tvName.text = c?.name ?: "Khách hàng"
             }
         }
    }
    
    // Legacy Stub
    fun showPrivacyShield() { } 
    fun hidePrivacyShield() { }

    override fun onDestroy() {
        super.onDestroy()
        hideOverlay()
        defaultAppProtector.stopMonitoring()
        instance = null
        serviceScope.cancel()
    }
}
