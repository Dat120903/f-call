package com.fcall.app.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.fcall.app.R
import com.fcall.app.data.model.SmsMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SMS list activity - shows all SMS conversations
 */
@AndroidEntryPoint
class SmsListActivity : AppCompatActivity() {

    private lateinit var binding: com.fcall.app.databinding.ActivitySmsListBinding
    private lateinit var adapter: com.fcall.app.ui.sms.SmsConversationAdapter
    
    @javax.inject.Inject
    lateinit var customerRepository: com.fcall.app.data.repository.CustomerRepository

    @javax.inject.Inject
    lateinit var permissionManager: com.fcall.app.core.security.SecurityPermissionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = com.fcall.app.databinding.ActivitySmsListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupUI()
        observeData()
    }

    override fun onResume() {
        super.onResume()
        // Security Watchdog: Check if user revoked permissions
        val status = permissionManager.checkPermissions()
        if (!status.isFullyCompliant) {
            val intent = android.content.Intent(this, SecurityLockActivity::class.java)
            intent.flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
            startActivity(intent)
            finish()
        }
    }

    private fun setupUI() {
        adapter = com.fcall.app.ui.sms.SmsConversationAdapter { msg ->
            handleMessageClick(msg)
        }
        
        // Long press to delete (only for system messages)
        adapter.setOnLongClickListener { msg ->
            handleMessageLongClick(msg)
        }
        
        binding.rvConversations.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        binding.rvConversations.adapter = adapter
        
        binding.fabNewMessage.setOnClickListener {
             // Open empty compose or contact picker
             finish() 
        }
    }
    
    private fun handleMessageClick(msg: SmsMessage) {
        // Mark as read
        lifecycleScope.launch(Dispatchers.IO) {
            customerRepository.markSmsAsRead(msg.id)
        }
        
        if (msg.customerId != null) {
            // Customer message -> Open compose for this customer
            val intent = android.content.Intent(this, com.fcall.app.ui.sms.SmsComposeActivity::class.java)
            intent.putExtra("customer_id", msg.customerId)
            startActivity(intent)
        } else {
            // System message -> Show read-only dialog with message details
            showSystemMessageDialog(msg)
        }
    }
    
    private fun handleMessageLongClick(msg: SmsMessage): Boolean {
        if (msg.customerId != null) {
            // Customer message -> Cannot delete
            Toast.makeText(this, "Không thể xóa tin nhắn khách hàng", Toast.LENGTH_SHORT).show()
            return true
        }
        
        // System message -> Allow delete
        AlertDialog.Builder(this)
            .setTitle("Xóa tin nhắn")
            .setMessage("Bạn có chắc muốn xóa tin nhắn từ ${msg.customerName ?: msg.phoneMasked}?")
            .setPositiveButton("Xóa") { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    customerRepository.deleteSms(msg.id)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@SmsListActivity, "Đã xóa", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
        return true
    }
    
    private fun showSystemMessageDialog(msg: SmsMessage) {
        AlertDialog.Builder(this)
            .setTitle(msg.customerName ?: msg.phoneMasked)
            .setMessage(msg.body)
            .setPositiveButton("Đóng", null)
            .setNegativeButton("Xóa") { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    customerRepository.deleteSms(msg.id)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@SmsListActivity, "Đã xóa", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun observeData() {
        lifecycleScope.launch {
            customerRepository.getConversations().collect { msgs ->
                if (msgs.isEmpty()) {
                    binding.tvEmpty.visibility = android.view.View.VISIBLE
                    binding.rvConversations.visibility = android.view.View.GONE
                } else {
                    binding.tvEmpty.visibility = android.view.View.GONE
                    binding.rvConversations.visibility = android.view.View.VISIBLE
                    adapter.submitList(msgs)
                }
            }
        }
    }
}
