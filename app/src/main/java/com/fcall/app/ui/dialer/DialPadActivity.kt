package com.fcall.app.ui.dialer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.fcall.app.R
import com.fcall.app.data.model.Customer
import com.fcall.app.data.repository.CustomerRepository
import com.fcall.app.core.CallManager
import com.fcall.app.core.security.FCallSecurityManager
import com.fcall.app.databinding.ActivityDialPadBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class DialPadActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDialPadBinding
    private var phoneNumber = StringBuilder()
    
    @Inject
    lateinit var customerRepository: CustomerRepository
    
    @Inject
    lateinit var securityManager: FCallSecurityManager
    
    @Inject
    lateinit var callManager: CallManager
    
    private val suggestionAdapter = CustomerSuggestionAdapter { customer ->
        // Call this customer
        callCustomer(customer)
    }

    private var isCallInitiated = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDialPadBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupUI()
        setupDialPad()
        setupUSSDButtons()
        setupSuggestions()
        
        // Observe Call State to finish activity when call starts
        lifecycleScope.launch {
            callManager.callState.collect { state ->
                if (isCallInitiated && (state == com.fcall.app.data.model.CallStatus.DIALING || 
                                      state == com.fcall.app.data.model.CallStatus.CONNECTED ||
                                      state == com.fcall.app.data.model.CallStatus.RINGING)) {
                    // Call started successfully, close dial pad
                    finish()
                }
            }
        }
    }
    
    private fun setupSuggestions() {
        binding.rvCustomerSuggestions.apply {
            layoutManager = LinearLayoutManager(this@DialPadActivity)
            adapter = suggestionAdapter
        }
    }

    private fun setupUI() {
        binding.btnBack.setOnClickListener { finish() }
        
        binding.btnCall.setOnClickListener {
            if (phoneNumber.isNotEmpty()) {
                makeCall(phoneNumber.toString())
            } else {
                Toast.makeText(this, "Vui lòng nhập số điện thoại", Toast.LENGTH_SHORT).show()
            }
        }
        
        binding.btnDelete.setOnClickListener {
            if (phoneNumber.isNotEmpty()) {
                phoneNumber.deleteCharAt(phoneNumber.length - 1)
                updateDisplay()
                searchCustomers()
            }
        }
        
        // Long press to clear all
        binding.btnDelete.setOnLongClickListener {
            phoneNumber.clear()
            updateDisplay()
            hideSuggestions()
            true
        }
    }

    private fun setupDialPad() {
        val buttons = listOf(
            binding.btn0, binding.btn1, binding.btn2, binding.btn3,
            binding.btn4, binding.btn5, binding.btn6, binding.btn7,
            binding.btn8, binding.btn9, binding.btnStar, binding.btnHash
        )
        
        buttons.forEach { button ->
            button.setOnClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                val digit = (view as TextView).text.toString()
                phoneNumber.append(digit)
                updateDisplay()
                searchCustomers()
            }
        }
    }

    private fun setupUSSDButtons() {
        // Check Balance: *101#
        binding.btnCheckBalance.setOnClickListener {
            makeCall("*101#")
        }
        
        // Top Up: *100*xxxxxx#
        binding.btnTopUp.setOnClickListener {
            showTopUpDialog()
        }
    }
    
    private fun searchCustomers() {
        val query = phoneNumber.toString()
        
        // SECURITY: Only show suggestions for 3-6 digits
        // Less than 3 = too few matches
        // More than 6 = employee might be guessing digit by digit
        if (query.length < 3 || query.length > 6 || query.contains("*") || query.contains("#")) {
            hideSuggestions()
            return
        }
        
        lifecycleScope.launch {
            val customers = withContext(Dispatchers.IO) {
                customerRepository.searchByPhonePrefix(query)
            }
            
            if (customers.isNotEmpty()) {
                showSuggestions(customers.take(3)) // Max 3 suggestions
            } else {
                hideSuggestions()
            }
        }
    }
    
    private fun showSuggestions(customers: List<Customer>) {
        suggestionAdapter.submitList(customers)
        binding.rvCustomerSuggestions.visibility = View.VISIBLE
    }
    
    private fun hideSuggestions() {
        binding.rvCustomerSuggestions.visibility = View.GONE
        suggestionAdapter.submitList(emptyList())
    }
    
    private fun callCustomer(customer: Customer) {
        try {
            val phone = securityManager.decryptPhone(customer.phoneEncrypted)
            makeCall(phone)
        } catch (e: Exception) {
            Toast.makeText(this, "Lỗi giải mã số điện thoại", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showTopUpDialog() {
        val input = EditText(this).apply {
            hint = "Nhập mã thẻ (12-15 số)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setPadding(48, 32, 48, 32)
        }
        
        AlertDialog.Builder(this)
            .setTitle("💳 Nạp tiền")
            .setMessage("Nhập mã thẻ cào:")
            .setView(input)
            .setPositiveButton("Nạp") { _, _ ->
                val cardCode = input.text.toString().trim()
                if (cardCode.length >= 12) {
                    makeCall("*100*$cardCode#")
                } else {
                    Toast.makeText(this, "Mã thẻ không hợp lệ", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun updateDisplay() {
        binding.tvPhoneNumber.text = formatPhoneNumber(phoneNumber.toString())
    }

    private fun formatPhoneNumber(number: String): String {
        // Simple formatting: xxx xxxx xxxx
        return when {
            number.length <= 3 -> number
            number.length <= 7 -> "${number.substring(0, 3)} ${number.substring(3)}"
            number.length <= 11 -> "${number.substring(0, 3)} ${number.substring(3, 7)} ${number.substring(7)}"
            else -> number
        }
    }

    private fun makeCall(number: String) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) 
            != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Không có quyền gọi điện", Toast.LENGTH_SHORT).show()
            return
        }
        
        try {
            isCallInitiated = true // Mark flag to allow finish() when state changes
            
            // Pre-notify CallManager about the outgoing call
            callManager.onLegacyCallStateChanged(CallManager.LegacyCallState.DIALING, number)
            
            if (number.contains("*") || number.contains("#")) {
                // USSD codes must use ACTION_CALL (TelecomManager doesn't support USSD)
                val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(number)}"))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } else {
                // Regular calls: use TelecomManager to bypass app chooser
                val uri = Uri.parse("tel:${Uri.encode(number)}")
                val tm = getSystemService(TELECOM_SERVICE) as android.telecom.TelecomManager
                tm.placeCall(uri, android.os.Bundle())
            }
            
            // DO NOT FINISH HERE - Wait for CallState listener in onCreate
        } catch (e: Exception) {
            Toast.makeText(this, "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
            isCallInitiated = false
        }
    }
    
    // ========== ADAPTER ==========
    inner class CustomerSuggestionAdapter(
        private val onItemClick: (Customer) -> Unit
    ) : RecyclerView.Adapter<CustomerSuggestionAdapter.ViewHolder>() {
        
        private var items = listOf<Customer>()
        
        fun submitList(list: List<Customer>) {
            items = list
            notifyDataSetChanged()
        }
        
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_customer_suggestion, parent, false)
            return ViewHolder(view)
        }
        
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(items[position])
        }
        
        override fun getItemCount() = items.size
        
        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tvName: TextView = itemView.findViewById(R.id.tvCustomerName)
            private val tvPhone: TextView = itemView.findViewById(R.id.tvPhoneMasked)
            private val ivCall: ImageView = itemView.findViewById(R.id.ivCall)
            
            fun bind(customer: Customer) {
                tvName.text = customer.name
                // Show masked phone (last 4 digits hidden)
                tvPhone.text = customer.phoneMasked
                
                itemView.setOnClickListener { onItemClick(customer) }
                ivCall.setOnClickListener { onItemClick(customer) }
            }
        }
    }
}
