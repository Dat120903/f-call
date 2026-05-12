package com.fcall.app.core

import android.content.Context
import android.provider.CallLog
import android.provider.Telephony
import android.util.Log

object SystemWiper {
    private const val TAG = "SystemWiper"

    /**
     * Wipes the System Call Log.
     * - ROOT mode: Physically deletes the calllog.db files and restarts the telephony provider. (Deep Clean)
     * - NORMAL mode: Uses ContentResolver to delete all entries. (Soft Clean)
     */
    /**
     * Wipes specific entries for a phone number.
     * Uses Standard API (ContentResolver). Safe for frequent usage.
     */
    fun wipeCallByNumber(context: Context, number: String) {
        try {
            val selection = "${CallLog.Calls.NUMBER} LIKE ?"
            val args = arrayOf("%$number%")
            
            // 1. Standard API Delete
            if (context.checkSelfPermission(android.Manifest.permission.WRITE_CALL_LOG) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                val deleted = context.contentResolver.delete(CallLog.Calls.CONTENT_URI, selection, args)
                Log.i(TAG, "Wiped $deleted logs for $number (Standard API)")
            }
            
            // 2. TODO: If Root is available, we could try 'sqlite3' command if strictly needed, 
            // but API is usually sufficient for masking.
            
        } catch (e: Exception) {
            Log.e(TAG, "Error wiping by number", e)
        }
    }

    /**
     * Wipes COMPLETELY the System Call Log.
     * - ROOT mode: Physically deletes the calllog.db files and restarts the telephony provider. (Deep Clean)
     * - NORMAL mode: Uses ContentResolver to delete all entries. (Soft Clean)
     */
    fun wipeAllCallLogs(context: Context) {
        if (RootManager.isRootAvailable()) {
            Log.w(TAG, "ROOT MODE: Performing Deep Call Log Wipe (Kill Switch)")
            Thread {
                // 1. Delete the database files directly
                RootManager.executeRootCommand("rm -rf /data/data/com.android.providers.contacts/databases/calllog.db*")
                RootManager.executeRootCommand("rm -rf /data/user_de/0/com.android.providers.contacts/databases/calllog.db*")
                
                // 2. Kill the provider process to force it to recreate empty DB or clear cache
                RootManager.executeRootCommand("pkill com.android.providers.contacts")
            }.start()
        } else {
            Log.i(TAG, "NORMAL MODE: Performing Global Wipe")
            try {
                // Requires READ_CALL_LOG / WRITE_CALL_LOG permissions
                context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to wipe call log (Normal Mode)", e)
            }
        }
    }

    /**
     * Wipes System SMS.
     * - ROOT mode: Physically deletes mmssms.db.
     * - NORMAL mode: Uses ContentResolver to delete all SMS. App MUST be Default SMS Handler for this to work reliable on modern Android.
     */
    fun wipeSms(context: Context) {
        if (RootManager.isRootAvailable()) {
            Log.w(TAG, "ROOT MODE: Performing Deep SMS Wipe (Kill Switch)")
            Thread {
                // 1. Delete the database files directly
                RootManager.executeRootCommand("rm -rf /data/data/com.android.providers.telephony/databases/mmssms.db*")
                RootManager.executeRootCommand("rm -rf /data/user_de/0/com.android.providers.telephony/databases/mmssms.db*")
                
                // 2. Kill the provider process
                RootManager.executeRootCommand("pkill com.android.providers.telephony")
            }.start()
        } else {
            Log.i(TAG, "NORMAL MODE: Performing Standard SMS Wipe")
            // Check if we are default SMS app
            val defaultSmsPackage = Telephony.Sms.getDefaultSmsPackage(context)
            if (defaultSmsPackage == context.packageName) {
                try {
                    context.contentResolver.delete(Telephony.Sms.CONTENT_URI, null, null)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to wipe SMS (Normal Mode)", e)
                }
            } else {
                Log.e(TAG, "Cannot wipe SMS: F-Call is not the Default SMS App.")
            }
        }
    }
}
