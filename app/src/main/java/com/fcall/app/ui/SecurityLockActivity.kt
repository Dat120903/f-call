package com.fcall.app.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.fcall.app.R
import com.fcall.app.core.security.SecurityPermissionManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SecurityLockActivity : AppCompatActivity() {

    @Inject
    lateinit var permissionManager: SecurityPermissionManager

    @Inject
    lateinit var appUpdateManager: com.fcall.app.core.AppUpdateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_security_lock)
        
        findViewById<TextView>(R.id.tvSecurityTitle).text = "Bảo Mật Thiết Bị"
        
        findViewById<Button>(R.id.btnFixNow).setOnClickListener {
             resolveNextIssue()
        }

        // Checklist Clicks
        findViewById<TextView>(R.id.tvCheckSms).setOnClickListener { requestSmsPermission() }
        findViewById<TextView>(R.id.tvCheckStorage).setOnClickListener { requestStoragePermission() }
        findViewById<TextView>(R.id.tvCheckContacts).setOnClickListener { openAppSettings() }
        findViewById<TextView>(R.id.tvCheckPhone).setOnClickListener { openAppSettings() }
        findViewById<TextView>(R.id.tvCheckAccessibility).setOnClickListener { requestAccessibilityPermission() }
        findViewById<TextView>(R.id.tvCheckOverlay).setOnClickListener { requestOverlayPermission() }
        findViewById<TextView>(R.id.tvCheckRecording).setOnClickListener { requestRootPermission() }

        // Manual Update Check
        findViewById<TextView>(R.id.btnCheckUpdate).setOnClickListener {
             appUpdateManager.checkForUpdate(this, isSilent = false)
        }

        // Hide outdated views
        findViewById<View>(R.id.tvCheckDialer)?.visibility = View.VISIBLE 
        findViewById<View>(R.id.tvCheckOverlay)?.visibility = View.VISIBLE
        findViewById<View>(R.id.tvCheckAccessibility)?.visibility = View.VISIBLE
        findViewById<View>(R.id.tvCheckNotification)?.visibility = View.VISIBLE
        findViewById<TextView>(R.id.tvCheckNotification).setOnClickListener { requestNotificationPermission() }
        findViewById<TextView>(R.id.tvCheckDialer).setOnClickListener { requestDefaultDialer() }
    }

    override fun onResume() {
        super.onResume()
        checkStatus()
        appUpdateManager.checkForUpdate(this)
    }
    
    override fun onBackPressed() {
        // LOCK MODE
    }

    private fun checkStatus() {
        // Force check root here to ensure strict security
        val status = permissionManager.checkPermissions(forceCheckRoot = true)
        
        updateChecklist(R.id.tvCheckSms, status.isSmsDefault)
        updateChecklist(R.id.tvCheckDialer, status.isDefaultDialer)
        updateChecklist(R.id.tvCheckStorage, status.isStorageGranted)
        updateChecklist(R.id.tvCheckContacts, status.isContactsGranted)
        updateChecklist(R.id.tvCheckPhone, status.isPhoneStateGranted)
        updateChecklist(R.id.tvCheckAccessibility, status.isAccessibilityGranted)
        updateChecklist(R.id.tvCheckOverlay, status.isOverlayGranted)
        updateChecklist(R.id.tvCheckNotification, status.isNotificationAccessGranted)
        updateChecklist(R.id.tvCheckRecording, status.isRootGranted)

        if (status.isFullyCompliant) {
            finish()
        }
    }

    private fun updateChecklist(viewId: Int, isGranted: Boolean) {
        val tv = findViewById<TextView>(viewId) ?: return
        if (isGranted) {
            tv.text = tv.text.toString().replace("[ ]", "✓")
            tv.setTextColor(Color.parseColor("#4CAF50"))
        } else {
            tv.text = tv.text.toString().replace("✓", "[ ]")
            tv.setTextColor(Color.parseColor("#F44336"))
        }
    }

    private fun resolveNextIssue() {
        val status = permissionManager.checkPermissions()
        
        if (!status.isSmsDefault) return requestSmsPermission()
        if (!status.isDefaultDialer) return requestDefaultDialer()
        if (!status.isStorageGranted) return requestStoragePermission()

        if (!status.isContactsGranted || !status.isPhoneStateGranted) {
             openAppSettings()
             return
        }

        if (!status.isAccessibilityGranted) return requestAccessibilityPermission()
        if (!status.isOverlayGranted) return requestOverlayPermission()
        if (!status.isNotificationAccessGranted) return requestNotificationPermission()

        if (!status.isRootGranted) {
            requestRootPermission()
        }
    }

    private fun requestAccessibilityPermission() {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            startActivity(intent)
        } catch (e: Exception) {
            openAppSettings()
        }
    }

    private fun requestOverlayPermission() {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
        } catch (e: Exception) {
            openAppSettings()
        }
    }

    private fun requestSmsPermission() {
        openDefaultAppsSettings()
    }
    
    private fun requestDefaultDialer() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val roleManager = getSystemService(android.app.role.RoleManager::class.java)
                val intent = roleManager.createRequestRoleIntent(android.app.role.RoleManager.ROLE_DIALER)
                startActivityForResult(intent, 1003)
            } else {
                val intent = Intent(android.telecom.TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                intent.putExtra(android.telecom.TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, packageName)
                startActivityForResult(intent, 1003)
            }
        } catch (e: Exception) {
            openDefaultAppsSettings()
        }
    }

    private fun openDefaultAppsSettings() {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun requestStoragePermission() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            } else {
                openAppSettings()
            }
        } catch (e: Exception) {
            openAppSettings()
        }
    }

    private fun requestRootPermission() {
        if (com.fcall.app.core.RootManager.isRootAvailable(forceCheck = true)) {
            android.widget.Toast.makeText(this, "Quyền Siêu người dùng đã được cấp ✅", android.widget.Toast.LENGTH_SHORT).show()
            checkStatus()
        } else {
            android.app.AlertDialog.Builder(this)
                .setTitle("Cấp quyền Siêu người dùng")
                .setMessage("Để F-Call hoạt động đầy đủ, bạn cần cấp quyền Root trong Magisk.\n\nNếu thông báo cấp quyền không hiện lên, hãy mở app Magisk để bật thủ công.")
                .setPositiveButton("Kích hoạt lại thông báo") { _, _ ->
                    android.widget.Toast.makeText(this, "Đang thử kích hoạt lại thông báo Root...", android.widget.Toast.LENGTH_LONG).show()
                    Thread {
                        com.fcall.app.core.RootManager.executeRootCommand("echo test_prompt")
                        // After a delay, check again
                        Thread.sleep(2000)
                        runOnUiThread { checkStatus() }
                    }.start()
                }
                .setNeutralButton("Mở Magisk") { _, _ ->
                    openMagiskApp()
                }
                .setNegativeButton("Đóng") { dialog, _ -> dialog.dismiss() }
                .show()
        }
    }

    private fun openMagiskApp() {
        val magiskPackages = arrayOf("com.topjohnwu.magisk", "io.github.topjohnwu.magisk")
        var opened = false
        for (pkg in magiskPackages) {
            try {
                val intent = packageManager.getLaunchIntentForPackage(pkg)
                if (intent != null) {
                    startActivity(intent)
                    opened = true
                    break
                }
            } catch (e: Exception) {}
        }
        
        if (!opened) {
            android.widget.Toast.makeText(this, "Không tìm thấy app Magisk trên máy", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun requestNotificationPermission() {
        try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            startActivity(intent)
        } catch (e: Exception) {
            openAppSettings()
        }
    }

    private fun openAppSettings() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}
