package com.fcall.app.ui.sms

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.telephony.SmsManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.fcall.app.core.security.FCallSecurityManager
import com.fcall.app.data.model.SmsMessage
import androidx.lifecycle.lifecycleScope
import com.fcall.app.databinding.ActivitySmsComposeBinding
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.*
import javax.inject.Inject

/**
 * SMS Compose activity - required for default SMS app
 * Handles sms: and smsto: intents
 */
@AndroidEntryPoint
class SmsComposeActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySmsComposeBinding
    
    @Inject
    lateinit var customerRepository: com.fcall.app.data.repository.CustomerRepository

    @Inject
    lateinit var securityManager: FCallSecurityManager

    private var recipientNumber: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySmsComposeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        handleIntent(intent)
        setupUI()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.let { handleIntent(it) }
    }

    private fun handleIntent(intent: Intent) {
        val action = intent.action
        val data = intent.data

        // Handle internal navigation with customer_id
        val cid = intent.getStringExtra("customer_id")
        if (cid != null) {
            customerId = cid
            lifecycleScope.launch {
                val customer = customerRepository.getCustomerById(cid)
                if (customer != null) {
                    try {
                        val realPhone = securityManager.decryptPhone(customer.phoneEncrypted)
                        recipientNumber = realPhone
                        binding.tvRecipient.text = customer.phoneMasked
                        binding.tvRecipientName.text = customer.name
                        
                        loadMessages()
                        
                    } catch (e: Exception) {
                        Toast.makeText(this@SmsComposeActivity, "Lỗi giải mã số điện thoại", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        // Handle external SMS Intents
        when (action) {
            Intent.ACTION_SENDTO, Intent.ACTION_SEND -> {
                data?.let { uri ->
                    when (uri.scheme) {
                        "sms", "smsto", "mms", "mmsto" -> {
                            recipientNumber = uri.schemeSpecificPart
                            // Mask the number for display
                            recipientNumber?.let { number ->
                                binding.tvRecipient.text = securityManager.maskPhone(number)
                            }
                        }
                        else -> { /* Ignore other schemes */ }
                    }
                }
                
                // Check for message body in extras
                intent.getStringExtra("sms_body")?.let { body ->
                    binding.etMessage.setText(body)
                }
            }
            else -> { /* Ignore other actions */ }
        }
    }

    private lateinit var adapter: SmsAdapter
    private var customerId: String? = null

    private fun setupUI() {
        adapter = SmsAdapter()
        binding.rvMessages.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        binding.rvMessages.adapter = adapter

        binding.apply {
            btnSend.setOnClickListener {
                val message = etMessage.text.toString()
                
                if (recipientNumber == null) {
                     Toast.makeText(this@SmsComposeActivity, "Chưa có thông tin người nhận", Toast.LENGTH_SHORT).show()
                     return@setOnClickListener
                }
                
                if (message.isEmpty()) {
                     return@setOnClickListener
                }
                
                sendSms(recipientNumber!!, message)
            }

            btnBack.setOnClickListener {
                finish()
            }
        }
    }

    private fun loadMessages() {
        lifecycleScope.launchWhenStarted {
            val flow = if (customerId != null) {
                customerRepository.getMessagesForCustomer(customerId!!)
            } else if (recipientNumber != null) {
                // If we only have phone number but no customer_id
                // Ideally repo should support finding by masked phone or matching
                // For MVP, we might miss messages if not linked to Customer
                // But handleIntent tries to find customerId if passed
                kotlinx.coroutines.flow.flowOf(emptyList()) // Placeholder if no ability to query by phone yet
            } else {
                kotlinx.coroutines.flow.flowOf(emptyList())
            }

            flow.collect { msgs ->
                // Sort by timestamp
                adapter.updateData(msgs.sortedBy { it.timestamp })
                if (msgs.isNotEmpty()) {
                    binding.rvMessages.smoothScrollToPosition(msgs.size - 1)
                }
            }
        }
    }

    private fun sendSms(recipient: String, message: String) {
        try {
            val smsManager = SmsManager.getDefault()
            smsManager.sendTextMessage(recipient, null, message, null, null)
            
            // Save Sent Message to DB
            // Get Staff ID
            val prefs = getSharedPreferences("fcall_auth", android.content.Context.MODE_PRIVATE)
            val staffId = prefs.getString("sale_id", null)

            val sentMsg = SmsMessage(
                id = UUID.randomUUID().toString(),
                customerId = customerId,
                customerName = binding.tvRecipientName.text.toString(),
                phoneMasked = binding.tvRecipient.text.toString(),
                phoneEncrypted = "", // Not needed for display logic if we have id
                body = message,
                timestamp = System.currentTimeMillis(),
                isIncoming = false,
                isRead = true,
                isSynced = false,
                staffId = staffId
            )
            
            lifecycleScope.launch {
                customerRepository.saveSms(sentMsg)
                binding.etMessage.setText("")
            }
            
        } catch (e: Exception) {
            Toast.makeText(this, "Lỗi gửi tin nhắn: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
