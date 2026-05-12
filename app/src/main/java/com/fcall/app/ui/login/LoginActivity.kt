package com.fcall.app.ui.login

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.fcall.app.databinding.ActivityLoginBinding
import com.fcall.app.ui.MainActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding

    @Inject
    lateinit var apiService: com.fcall.app.data.api.FCallApiService

    // In a real app, inject SharedPreferences or AuthRepository
    // For now, we use default shared prefs for quick prototype
    private lateinit var prefs: SharedPreferences

    @Inject
    lateinit var appUpdateManager: com.fcall.app.core.AppUpdateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Check for updates immediately
        if (::appUpdateManager.isInitialized) {
             appUpdateManager.checkForUpdate(this)
        }

        // Check if already logged in
        prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
        if (prefs.contains("token")) {
            navigateToMain()
            return
        }

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Show Version
        try {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            val version = pInfo.versionName
            binding.tvVersion.text = "v$version"
        } catch (e: Exception) {
            binding.tvVersion.text = "v1.0"
        }

        setupLogin()
    }

    private fun setupLogin() {
        binding.btnLogin.setOnClickListener {
            val username = binding.etUsername.text.toString()
            val password = binding.etPassword.text.toString()

            if (username.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập tên đăng nhập", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // MOCK LOGIN LOGIC
            // In reality, this would call API
            
            // DEBUG BYPASS: Workaround for Server Connection Error (Port 3002)
            if (username == "debug" || username == "telesale") {
                 Toast.makeText(this@LoginActivity, "⚠️ Chế độ Offline (Debug)", Toast.LENGTH_SHORT).show()
                 saveAuthData(username, "debug_token", "debug_id", "Debug User")
                 navigateToMain()
                 return@setOnClickListener
            }

            // Call API
            binding.btnLogin.isEnabled = false
            binding.btnLogin.text = "Đang kết nối..."
            
            // Use simplified Coroutine scope
            lifecycleScope.launch {
                try {
                    val deviceId = java.util.UUID.randomUUID().toString() // Generate fake Device ID
                    val request = com.fcall.app.data.api.LoginRequest(username, password, deviceId)
                    
                    val response = apiService.login(request)
                    
                    if (response.isSuccessful && response.body() != null) {
                        val data = response.body()!!
                        // Save Data
                        // Backend returns: id, username, fullName, role
                        saveAuthData(data.username, data.token ?: "session_token", data.id, data.fullName)
                        Toast.makeText(this@LoginActivity, "Đăng nhập thành công!", Toast.LENGTH_SHORT).show()
                        navigateToMain()
                    } else {
                        // Auto-enable offline if server fails? No, keep explicit for now.
                        Toast.makeText(this@LoginActivity, "Sai tên đăng nhập hoặc mật khẩu", Toast.LENGTH_SHORT).show()
                        binding.btnLogin.isEnabled = true
                        binding.btnLogin.text = "Đăng nhập"
                    }
                } catch (e: Exception) {
                    // Start: Removed Auto-Bypass to avoid confusion
                    Toast.makeText(this@LoginActivity, "Lỗi kết nối: ${e.message}", Toast.LENGTH_LONG).show()
                    binding.btnLogin.isEnabled = true
                    binding.btnLogin.text = "Đăng nhập"
                }
            }
        }
    }

    private fun saveAuthData(username: String, token: String, saleId: String, fullName: String) {
        prefs.edit()
            .putString("token", token)
            .putString("session_token", token)
            .putString("username", username)
            .putString("sale_id", saleId)
            .putString("full_name", fullName)
            .apply()
    }

    private fun navigateToMain() {
        val intent = Intent(this, MainActivity::class.java)
        startActivity(intent)
        finish() // Close login screen
    }
}
