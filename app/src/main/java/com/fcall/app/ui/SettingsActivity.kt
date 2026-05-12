package com.fcall.app.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.fcall.app.R
import dagger.hilt.android.AndroidEntryPoint
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Settings activity - only logout
 */
@AndroidEntryPoint
class SettingsActivity : AppCompatActivity() {

    @Inject
    lateinit var apiService: com.fcall.app.data.api.FCallApiService

    @Inject
    lateinit var customerRepository: com.fcall.app.data.repository.CustomerRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        findViewById<android.view.View>(R.id.btnLogout).setOnClickListener {
            performLogout()
        }
    }

    private fun performLogout() {
        val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
        val deviceId = prefs.getString("device_id", null)
        val saleId = prefs.getString("sale_id", null)
        
        // Stop HeartbeatService
        stopService(android.content.Intent(this, com.fcall.app.service.HeartbeatService::class.java))
        
        // Send offline signal to server
        // Use IO dispatcher for network + DB operations
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (deviceId != null && saleId != null) {
                try {
                    apiService.sendLogout(deviceId)
                } catch (e: Exception) {
                    // Ignore errors
                }
            }

            // Clear local DB
            customerRepository.clearAllData()

            withContext(kotlinx.coroutines.Dispatchers.Main) {
                // Clear local data
                prefs.edit().clear().apply()

                val intent = android.content.Intent(this@SettingsActivity, com.fcall.app.ui.login.LoginActivity::class.java)
                intent.flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            }
        }
    }
}
