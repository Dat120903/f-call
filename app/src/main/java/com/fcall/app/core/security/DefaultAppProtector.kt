package com.fcall.app.core.security

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.Telephony
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import java.io.DataOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultAppProtector @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val TAG = "DefaultAppProtector"
    private var monitoringJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun startMonitoring() {
        if (monitoringJob?.isActive == true) return

        monitoringJob = scope.launch {
            while (isActive) {
                try {
                    enforceDefaults()
                    disableCompetitors()
                } catch (e: Exception) {
                    Log.e(TAG, "Error in protection loop", e)
                }
                delay(300000) // Check every 5 minutes
            }
        }
        Log.d(TAG, "Default App Protection Started")
    }

    fun stopMonitoring() {
        monitoringJob?.cancel()
        monitoringJob = null
    }

    private suspend fun enforceDefaults() {
        val packageName = context.packageName
        
        // 1. Check Dialer
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? android.telecom.TelecomManager
        val currentDialer = telecomManager?.defaultDialerPackage
        if (currentDialer != packageName) {
            Log.d(TAG, "Enforcing Dialer role (Current: $currentDialer)")
            runRootCommand("cmd role add-role-holder android.app.role.DIALER $packageName 1")
            runRootCommand("settings put secure dialer_default_application $packageName")
        }

        // 2. Check SMS
        val currentSms = Telephony.Sms.getDefaultSmsPackage(context)
        if (currentSms != packageName) {
            Log.d(TAG, "Enforcing SMS role (Current: $currentSms)")
            runRootCommand("cmd role add-role-holder android.app.role.SMS $packageName 1")
            runRootCommand("settings put secure sms_default_application $packageName")
        }
    }

    private suspend fun disableCompetitors() {
        val pm = context.packageManager
        val myPackage = context.packageName

        // Find Dialers
        val dialIntent = Intent(Intent.ACTION_DIAL).apply { data = Uri.parse("tel:") }
        val dialers: List<ResolveInfo> = pm.queryIntentActivities(dialIntent, 0)

        for (resolveInfo in dialers) {
            val pkg = resolveInfo.activityInfo.packageName
            if (pkg != myPackage && !isSystemCore(pkg)) {
                Log.w(TAG, "Disabling competitor dialer: $pkg")
                runRootCommand("pm disable-user $pkg")
            }
        }

        // Find SMS Apps
        // Use try-catch for SMS intent as some tablets might not have telephony
        try {
            val smsIntent = Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION)
            val smsApps: List<ResolveInfo> = pm.queryBroadcastReceivers(smsIntent, 0)
            
            for (resolveInfo in smsApps) {
                val pkg = resolveInfo.activityInfo.packageName
                if (pkg != myPackage && !isSystemCore(pkg)) {
                    Log.w(TAG, "Disabling competitor SMS: $pkg")
                    runRootCommand("pm disable-user $pkg")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking SMS apps", e)
        }
    }

    private fun isSystemCore(pkg: String): Boolean {
        // Don't disable critical system components
        return pkg == "com.android.settings" || 
               pkg == "com.android.systemui" ||
               pkg.startsWith("com.google.android.gms") ||
               pkg.startsWith("com.android.vending") || // Play Store
               pkg == "com.android.phone" ||
               pkg == "com.android.providers.telephony"
    }

    private fun runRootCommand(command: String): Boolean {
        return try {
            val process = Runtime.getRuntime().exec("su")
            val os = DataOutputStream(process.outputStream)
            os.writeBytes("$command\n")
            os.writeBytes("exit\n")
            os.flush()
            process.waitFor()
            process.exitValue() == 0
        } catch (e: Exception) {
            Log.e(TAG, "Root command failed: $command", e)
            false
        }
    }
}
