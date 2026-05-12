package com.fcall.app.core.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.provider.Telephony
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SecurityPermissionManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    data class PermissionStatus(
        val isSmsDefault: Boolean = false,
        val isDefaultDialer: Boolean = false,
        val isStorageGranted: Boolean = false,
        val isContactsGranted: Boolean = false,
        val isPhoneStateGranted: Boolean = false,
        val isOverlayGranted: Boolean = false,
        val isAccessibilityGranted: Boolean = false,
        val isNotificationAccessGranted: Boolean = false,
        val isRootGranted: Boolean = false
    ) {
        val isFullyCompliant: Boolean
            get() = isSmsDefault && isDefaultDialer && isStorageGranted && isContactsGranted && 
                    isPhoneStateGranted && isOverlayGranted && isAccessibilityGranted && isNotificationAccessGranted && isRootGranted
    }

    fun checkPermissions(forceCheckRoot: Boolean = false): PermissionStatus {
        return PermissionStatus(
            isSmsDefault = checkDefaultSms(),
            isDefaultDialer = checkDefaultDialer(),
            isStorageGranted = checkStorage(),
            isContactsGranted = checkPermission(Manifest.permission.READ_CONTACTS),
            isPhoneStateGranted = checkPermission(Manifest.permission.READ_PHONE_STATE),
            isOverlayGranted = Settings.canDrawOverlays(context),
            isAccessibilityGranted = isAccessibilityServiceEnabled(),
            isNotificationAccessGranted = checkNotificationListenerPermission(),
            isRootGranted = com.fcall.app.core.RootManager.isRootAvailable(forceCheck = forceCheckRoot)
        )
    }

    private fun checkDefaultSms(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return try {
                val roleManager = context.getSystemService(android.app.role.RoleManager::class.java)
                roleManager.isRoleHeld(android.app.role.RoleManager.ROLE_SMS)
            } catch (e: Exception) {
                context.packageName == Telephony.Sms.getDefaultSmsPackage(context)
            }
        }
        return context.packageName == Telephony.Sms.getDefaultSmsPackage(context)
    }

    private fun checkStorage(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            checkPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponentName = android.content.ComponentName(context, com.fcall.app.service.CallAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return enabledServices?.contains(expectedComponentName.flattenToString()) == true
    }

    private fun checkDefaultDialer(): Boolean {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as android.telecom.TelecomManager
        return context.packageName == telecomManager.defaultDialerPackage
    }

    private fun checkNotificationListenerPermission(): Boolean {
        val packageName = context.packageName
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(packageName)
    }

    private fun checkPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
