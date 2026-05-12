package com.fcall.app.ui

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.provider.Telephony

import android.telecom.TelecomManager
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.fcall.app.R
import com.fcall.app.databinding.ActivityMainBinding
import com.fcall.app.data.api.AuthInterceptor
import com.fcall.app.ui.login.LoginActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    
    // Receiver for force logout when account is deleted
    private val forceLogoutReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AuthInterceptor.ACTION_FORCE_LOGOUT) {
                val reason = intent.getStringExtra(AuthInterceptor.EXTRA_REASON) ?: ""
                val message = intent.getStringExtra(AuthInterceptor.EXTRA_MESSAGE) ?: "Phiên đăng nhập hết hạn"
                
                // Show message to user
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Đăng xuất")
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ ->
                        performLogout()
                    }
                    .setCancelable(false)
                    .show()
            }
        }
    }
    
    private fun performLogout() {
        // Clear local data (Database)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            customerRepository.clearAllData()
            
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                // Clear auth data
                val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
                prefs.edit().clear().apply()

                // Navigate to login screen
                val intent = Intent(this@MainActivity, LoginActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            }
        }
    }

    // Updated Permissions: Removed AUDIO, added PHONE_STATE essential
    private val requiredPermissions = arrayOf(
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.ANSWER_PHONE_CALLS, // Critical for End Call button
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.SEND_SMS,
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.READ_SMS,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    )

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.all { it.value }
        if (allGranted) {
            checkOverlayPermission()
        } else {
            showPermissionDeniedDialog()
        }
    }

    private val defaultSmsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            checkDefaultDialer() // Next -> Check Dialer
        } else {
            Toast.makeText(this, "Cần đặt F-Call làm app SMS mặc định", Toast.LENGTH_LONG).show()
        }
    }
    
    // New Default Dialer Launcher
    private val defaultDialerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            checkStoragePermission() // Next -> Check Storage
        } else {
             Toast.makeText(this, "Cần đặt F-Call làm Dialer mặc định", Toast.LENGTH_LONG).show()
             checkStoragePermission() // Proceed anyway or block? Blocking is safer for security.
             // For now proceed to Storage to avoid dead loop if user hard refuses
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        if (hasStoragePermission()) {
            onAllPermissionsGranted()
        } else {
            Toast.makeText(this, "Cần quyền truy cập bộ nhớ để đồng bộ ghi âm", Toast.LENGTH_LONG).show()
        }
    }
    
    // New Overlay Permission Launcher
    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        if (Settings.canDrawOverlays(this)) {
            checkDefaultSmsApp()
        } else {
            Toast.makeText(this, "Cần quyền hiển thị trên ứng dụng khác để ẩn số", Toast.LENGTH_LONG).show()
            checkDefaultSmsApp()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // Register force logout receiver
        val filter = IntentFilter(AuthInterceptor.ACTION_FORCE_LOGOUT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(forceLogoutReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(forceLogoutReceiver, filter)
        }
        
        // Initial setup
        setupUI()
        
        // Ensure Critical Permissions are Requested
        // Ensure Critical Permissions are Requested
        android.util.Log.d("MainActivity", "Starting Permission Check Flow...")
        checkPermissions() 
        // Note: functionality overlaps with SecurityLockActivity but this chain triggers finalizeSetup()
        
        // Set user name from SharedPreferences
        loadUserInfo()
        
        // Start HeartbeatService for Live Monitor
        startHeartbeatService()

        // Check for App Updates - Moved to onResume
    }
    
    @javax.inject.Inject
    lateinit var appUpdateManager: com.fcall.app.core.AppUpdateManager

    private fun checkForUpdates() {
        appUpdateManager.checkForUpdate(this)
    }
    
    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(forceLogoutReceiver)
        } catch (e: Exception) {
            // Receiver not registered
        }
    }

    private fun loadUserInfo() {
        val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
        val fullName = prefs.getString("full_name", "") ?: ""
        binding.tvSaleNameHeader.text = fullName
        binding.tvAppVersion.text = "v${com.fcall.app.BuildConfig.VERSION_NAME}"
    }

    private fun startHeartbeatService() {
        try {
            val intent = Intent(this, com.fcall.app.service.HeartbeatService::class.java)
            startService(intent)
            android.util.Log.d("MainActivity", "HeartbeatService started for Live Monitor")
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Failed to start HeartbeatService: ${e.message}")
        }
    }

    @javax.inject.Inject
    lateinit var permissionInfoManager: com.fcall.app.core.security.SecurityPermissionManager

    override fun onResume() {
        super.onResume()
        // Watchdog: Check if user revoked something (Use cached root check to avoid Toast spam)
        val status = permissionInfoManager.checkPermissions(forceCheckRoot = false)
        if (!status.isFullyCompliant) {
             // Redirect to Lock Screen
             val intent = Intent(this, SecurityLockActivity::class.java)
             intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
             startActivity(intent)
        }
        
        // CHECK FOR UPDATES ON EVERY RESUME
        checkForUpdates()
    }

    private fun setupUI() {
        binding.apply {
            // Customer list button
            btnCustomers.setOnClickListener {
                // Navigate to customer list
                startActivity(Intent(this@MainActivity, CustomerListActivity::class.java))
            }

            // Call history button
            btnCallHistory.setOnClickListener {
                startActivity(Intent(this@MainActivity, com.fcall.app.ui.CallHistoryActivity::class.java))
            }

            // SMS button
            btnSms.setOnClickListener {
                startActivity(Intent(this@MainActivity, SmsListActivity::class.java))
            }

            // Settings button
            btnSettings.setOnClickListener {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            }
            
            // FAB for Dial Pad
            fabDialPad.setOnClickListener {
                startActivity(Intent(this@MainActivity, com.fcall.app.ui.dialer.DialPadActivity::class.java))
            }
        }
    }

    private fun checkPermissions() {
        val missingPermissions = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            // Show explanation dialog first
            AlertDialog.Builder(this)
                .setTitle("Yêu cầu quyền truy cập")
                .setMessage("""
                    F-Call cần các quyền sau để hoạt động:
                    
                    • Thực hiện cuộc gọi
                    • Quản lý danh bạ & Nhật ký
                    • Tìm file ghi âm
                    • Gửi/nhận tin nhắn SMS
                    
                    Bấm "Tiếp tục" để cấp quyền.
                """.trimIndent())
                .setPositiveButton("Tiếp tục") { _, _ ->
                    permissionLauncher.launch(requiredPermissions)
                }
                .setNegativeButton("Hủy") { _, _ ->
                    finish()
                }
                .setCancelable(false)
                .show()
        } else {
            // Updated Flow: Check Overlay -> SMS -> Storage -> Notif
            checkOverlayPermission()
        }
    }
    
    private fun checkOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("Cần quyền hiển thị")
                .setMessage("F-Call cần quyền hiển thị trên ứng dụng khác để che số điện thoại.")
                .setPositiveButton("Cấp quyền") { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    overlayPermissionLauncher.launch(intent)
                }
                .setNegativeButton("Hủy") { _, _ ->
                     checkDefaultSmsApp() // Proceed to next check even if denied
                }
                .setCancelable(false)
                .show()
        } else {
            checkDefaultSmsApp()
        }
    }


    private fun isDefaultSmsApp(): Boolean {
        return packageName == Telephony.Sms.getDefaultSmsPackage(this)
    }



    private fun checkDefaultSmsApp() {
        if (!isDefaultSmsApp()) {
            AlertDialog.Builder(this)
                .setTitle("Đặt làm App SMS mặc định")
                .setMessage("Để F-Call có thể quản lý tin nhắn và ẩn số điện thoại, cần đặt F-Call làm ứng dụng SMS mặc định.")
                .setPositiveButton("Đồng ý") { _, _ ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val roleManager = getSystemService(RoleManager::class.java)
                        val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS)
                        defaultSmsLauncher.launch(intent)
                    } else {
                        val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                        intent.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
                        defaultSmsLauncher.launch(intent)
                    }
                }
                .setNegativeButton("Hủy") { _, _ ->
                    checkDefaultDialer() // Skip to Dialer
                }
                .setCancelable(false)
                .show()
        } else {
            checkDefaultDialer()
        }
    }

    private fun checkDefaultDialer() {
        val telecomManager = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val isDefault = packageName == telecomManager.defaultDialerPackage
        
        if (!isDefault) {
            AlertDialog.Builder(this)
                .setTitle("Đặt làm App Gọi Mặc Định")
                .setMessage("Để quản lý và che số cuộc gọi, F-Call cần được đặt làm Trình gọi điện mặc định.")
                .setPositiveButton("Đồng ý") { _, _ ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val roleManager = getSystemService(RoleManager::class.java)
                        val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
                        defaultDialerLauncher.launch(intent)
                    } else {
                       val intent = Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                       intent.putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, packageName)
                       defaultDialerLauncher.launch(intent) 
                    }
                }
                .setNegativeButton("Hủy") { _, _ ->
                    checkStoragePermission() // Skip
                }
                .setCancelable(false)
                .show()
        } else {
            checkStoragePermission()
        }
    }



    private fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun checkStoragePermission() {
        if (!hasStoragePermission()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                AlertDialog.Builder(this)
                    .setTitle("Quyền truy cập bộ nhớ")
                    .setMessage("F-Call cần quyền truy cập bộ nhớ để ĐỒNG BỘ file ghi âm từ hệ thống.")
                    .setPositiveButton("Cấp quyền") { _, _ ->
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                        intent.data = Uri.parse("package:$packageName")
                        storagePermissionLauncher.launch(intent)
                    }
                    .setNegativeButton("Hủy") { _, _ ->
                        onAllPermissionsGranted() // Continue anyway
                    }
                    .show()
            } else {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    REQUEST_STORAGE_PERMISSION
                )
            }
        } else {
            onAllPermissionsGranted()
        }
    }

    private fun showPermissionDeniedDialog() {
        AlertDialog.Builder(this)
            .setTitle("Quyền bị từ chối")
            .setMessage("F-Call không thể hoạt động nếu không được cấp đủ quyền. Vui lòng vào Cài đặt để cấp quyền thủ công.")
            .setPositiveButton("Mở Cài đặt") { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            }
            .setNegativeButton("Thoát") { _, _ ->
                finish()
            }
            .setCancelable(false)
            .show()
    }

    private fun onAllPermissionsGranted() {
        // All permissions granted, app is ready
        finalizeSetup()
    }

    @javax.inject.Inject
    lateinit var customerRepository: com.fcall.app.data.repository.CustomerRepository

    @javax.inject.Inject
    lateinit var securityManager: com.fcall.app.core.security.FCallSecurityManager

    private fun syncData() {
        lifecycleScope.launch {
            val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
            val saleId = prefs.getString("sale_id", "")
            
            if (!saleId.isNullOrEmpty()) {
                // Disabled - user requested no toast notifications
                customerRepository.syncCustomersFromServer(saleId)
                // Sync Deletions
                customerRepository.syncDeletedRecords()
            }
        }
    }

    private fun finalizeSetup() {
        // Disabled - user requested no toast notifications
        
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
            
            // 1. ONE-TIME FORCE PURGE (v4 - Clean Phantom Data)
            val hasPurged = prefs.getBoolean("has_purged_data_v4", false)
            if (!hasPurged) {
                 customerRepository.deleteAllCustomers()
                 customerRepository.deleteCustomerByName("Đoàn Sinh Tiệp")
                 prefs.edit().putBoolean("has_purged_data_v4", true).apply()
            }
            
            // 2. PURGE OLD RECORDINGS (Legacy removed)
            
            // 3. Trigger Sync (After cleanup)
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                syncData()
            }
            
            // 4. CLEANUP: Legacy BCR logic removed in favor of RootNative recorder
            try {
                // DEBUG: Confirm Start
                runOnUiThread {
                    android.widget.Toast.makeText(this@MainActivity, "🔄 F-Call: Hệ thống đã sẵn sàng.", android.widget.Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Setup Error", e)
            }
        }
    }

    companion object {
        private const val REQUEST_STORAGE_PERMISSION = 1001
        private const val PERMISSION_REQUEST_CODE_OVERLAY = 1002
    }
}
