package com.fcall.app.ui.detail

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.fcall.app.core.AudioPlayerManager
import com.fcall.app.databinding.ActivityCustomerDetailBinding
import com.fcall.app.data.model.Customer
import com.fcall.app.data.model.CustomerStatus
import dagger.hilt.android.AndroidEntryPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class CustomerDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCustomerDetailBinding
    private lateinit var headerBinding: com.fcall.app.databinding.ItemCustomerDetailHeaderBinding
    private var customerId: String? = null
    private var currentCustomer: Customer? = null

    @Inject
    lateinit var customerRepository: com.fcall.app.data.repository.CustomerRepository
    
    @Inject
    lateinit var securityManager: com.fcall.app.core.security.FCallSecurityManager

    @Inject
    lateinit var socketManager: com.fcall.app.core.network.SocketManager

    @Inject
    lateinit var callManager: com.fcall.app.core.CallManager

    private lateinit var adapter: CallLogAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCustomerDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Inflate Header for ConcatAdapter
        headerBinding = com.fcall.app.databinding.ItemCustomerDetailHeaderBinding.inflate(layoutInflater)

        customerId = intent.getStringExtra("customer_id")
        if (customerId == null) {
            Toast.makeText(this, "Không tìm thấy thông tin khách hàng", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupButtons()
        setupRecyclerView()
        loadCustomerData()

        // Setup Real-time updates
        socketManager.connect()
        socketManager.addListener("CUSTOMERS_UPDATED", onCustomersUpdated)
    }

    private val onCustomersUpdated: (org.json.JSONObject?) -> Unit = { payload ->
        runOnUiThread {
            // Check if the update is relevant to THIS customer or assignment in general
            val type = payload?.optString("type")
            val targetCustomerId = payload?.optString("customerId")
            
            // If it's an assignment change, or a status update for THIS customer, we refresh quietly
            if (type == "ASSIGNMENT_CHANGED" || targetCustomerId == customerId || type == "IMPORT") {
                android.util.Log.d("CustomerDetail", "Realtime update received for customer: $customerId")
                loadCustomerData()
            }
        }
    }

    private fun setupButtons() {
        binding.btnBack.setOnClickListener { finish() }
        
        binding.btnSave.setOnClickListener {
            saveCustomerData()
        }

        binding.btnCall.setOnClickListener {
            initiateCall()
        }

        binding.btnSms.setOnClickListener {
            currentCustomer?.let {
                val intent = android.content.Intent(this, com.fcall.app.ui.sms.SmsComposeActivity::class.java)
                intent.putExtra("customer_id", it.id)
                startActivity(intent)
            }
        }
    }

    private fun setupRecyclerView() {
        adapter = CallLogAdapter()

        // Header Adapter to make Single Scroll
        val headerAdapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): androidx.recyclerview.widget.RecyclerView.ViewHolder {
                 headerBinding.root.layoutParams = androidx.recyclerview.widget.RecyclerView.LayoutParams(
                     androidx.recyclerview.widget.RecyclerView.LayoutParams.MATCH_PARENT,
                     androidx.recyclerview.widget.RecyclerView.LayoutParams.WRAP_CONTENT
                 )
                 return object : androidx.recyclerview.widget.RecyclerView.ViewHolder(headerBinding.root) {}
            }
            override fun onBindViewHolder(holder: androidx.recyclerview.widget.RecyclerView.ViewHolder, position: Int) {}
            override fun getItemCount() = 1
        }

        val concatAdapter = androidx.recyclerview.widget.ConcatAdapter(headerAdapter, adapter)
        binding.rvContent.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        binding.rvContent.adapter = concatAdapter
    }

    private fun loadCustomerData() {
        lifecycleScope.launchWhenStarted {
            // Sync deletions from server first
            try {
                customerRepository.syncDeletedRecords()
            } catch (e: Exception) {
                // Silent fail
            }

            currentCustomer = customerRepository.getCustomerById(customerId!!)
            currentCustomer?.let { customer ->
                bindData(customer)
                
                // Load Call Logs
                customerRepository.getCallLogsForCustomer(customer.id).collect { logs ->
                    adapter.updateData(logs.sortedByDescending { it.startTime })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Auto-refresh when coming back to the screen
        loadCustomerData()
    }

    override fun onDestroy() {
        super.onDestroy()
        socketManager.removeListener("CUSTOMERS_UPDATED", onCustomersUpdated)
        AudioPlayerManager.stop()
    }


    private fun bindData(customer: Customer) {
        headerBinding.etName.setText(customer.name)
        // Enforce masking visual
        val rawOrMasked = customer.phoneMasked
        val visualParam = if (rawOrMasked.length >= 10 && !rawOrMasked.contains("*")) {
             // Likely a raw number slipped in. Mask it.
             securityManager.maskPhone(rawOrMasked)
        } else {
             rawOrMasked
        }
        headerBinding.tvPhoneMasked.text = visualParam
        headerBinding.etDescription.setText(customer.description ?: "")
        
        // Avatar Initials
        headerBinding.tvAvatarText.text = customer.name.take(1).uppercase()
        
        // Status
        headerBinding.chipStatus.text = when(customer.status) {
            CustomerStatus.NEW -> "MỚI"
            CustomerStatus.INTERESTED -> "QUAN TÂM"
            CustomerStatus.CALLBACK -> "GỌI LẠI"
            CustomerStatus.REJECTED -> "TỪ CHỐI"
            CustomerStatus.CLOSED -> "ĐÃ CHỐT"
            else -> "MỚI"
        }

        
        // Click listener for Status Chip
        headerBinding.chipStatus.setOnClickListener {
             showStatusSelectionDialog(customer)
        }
    }

    private fun showStatusSelectionDialog(customer: Customer) {
        val statuses = com.fcall.app.data.model.CustomerStatus.values()
        val options = statuses.map { 
             when(it) {
                com.fcall.app.data.model.CustomerStatus.NEW -> "MỚI"
                com.fcall.app.data.model.CustomerStatus.INTERESTED -> "QUAN TÂM"
                com.fcall.app.data.model.CustomerStatus.CALLBACK -> "GỌI LẠI"
                com.fcall.app.data.model.CustomerStatus.REJECTED -> "TỪ CHỐI"
                com.fcall.app.data.model.CustomerStatus.CLOSED -> "ĐÃ CHỐT"
                else -> it.name
             }
        }.toTypedArray()

        android.app.AlertDialog.Builder(this)
            .setTitle("Chọn trạng thái")
            .setItems(options) { _, which ->
                val selectedStatus = statuses[which]
                updateCustomerStatus(customer, selectedStatus)
            }
            .show()
    }

    private fun updateCustomerStatus(customer: Customer, status: com.fcall.app.data.model.CustomerStatus) {
        lifecycleScope.launchWhenCreated {
            val updated = customer.copy(status = status)
            customerRepository.saveCustomer(updated) // This now syncs to server!
            currentCustomer = updated
            bindData(updated)
            Toast.makeText(this@CustomerDetailActivity, "Đã cập nhật trạng thái!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveCustomerData() {
        val newName = headerBinding.etName.text.toString()
        val newDesc = headerBinding.etDescription.text.toString()
        
        if (currentCustomer == null) return

        lifecycleScope.launchWhenCreated {
            val updated = currentCustomer!!.copy(
                name = newName,
                description = newDesc
            )
            customerRepository.saveCustomer(updated) // Usually repo has update method, but insert on conflict replace works too if DAO configured
            
            // UI Feedback
            headerBinding.etName.clearFocus()
            headerBinding.etDescription.clearFocus()
            
            // Hide Keyboard
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(binding.root.windowToken, 0)
            
            Toast.makeText(this@CustomerDetailActivity, "Đã lưu thông tin!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun initiateCall() {
        currentCustomer?.let { customer ->
            lifecycleScope.launchWhenCreated {
                // 1. Lock Customer
                val lockResult = customerRepository.lockCustomer(customer.id)
                
                if (lockResult.isSuccess) {
                    // 2. Call via CallManager (NOT direct placeCall!)
                    // This ensures proper state management and prevents wrong-customer-called bug
                    try {
                        callManager.makeCall(customer)
                    } catch (e: Exception) {
                        Toast.makeText(this@CustomerDetailActivity, "Lỗi gọi: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    // Lock Failed
                    Toast.makeText(this@CustomerDetailActivity, "Không thể gọi: ${lockResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                    // Reload data to see new status/owner
                    loadCustomerData()
                }
            }
        }
    }
}
