package com.fcall.app.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.fcall.app.R
import com.fcall.app.data.model.Customer
import dagger.hilt.android.AndroidEntryPoint

/**
 * Customer list activity - placeholder
 */
@AndroidEntryPoint
class CustomerListActivity : AppCompatActivity() {

    @javax.inject.Inject
    lateinit var customerRepository: com.fcall.app.data.repository.CustomerRepository

    @javax.inject.Inject
    lateinit var securityManager: com.fcall.app.core.security.FCallSecurityManager

    @javax.inject.Inject
    lateinit var permissionManager: com.fcall.app.core.security.SecurityPermissionManager

    @javax.inject.Inject
    lateinit var socketManager: com.fcall.app.core.network.SocketManager

    @javax.inject.Inject
    lateinit var callManager: com.fcall.app.core.CallManager

    private lateinit var adapter: CustomerAdapter
    
    private var allCustomers: List<Customer> = emptyList()
    private var currentFilter: com.fcall.app.data.model.CustomerStatus? = null
    private var searchText: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_customer_list)

        // Back button
        findViewById<android.view.View>(R.id.btnBack).setOnClickListener {
            finish()
        }

        // Search Listener
        findViewById<android.widget.EditText>(R.id.etSearch).addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                searchText = s.toString().trim()
                applyFilter()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        setupRecyclerView()
        setupFilters()
        loadCustomers()
        
        // Setup Real-time updates
        socketManager.connect()
        socketManager.addListener("CUSTOMERS_UPDATED", onCustomersUpdated)
    }

    private val onCustomersUpdated: (org.json.JSONObject?) -> Unit = { payload ->
        // Must run on UI Thread
        runOnUiThread {
            android.util.Log.d("CustomerList", "Realtime update received, doing soft sync")
            // Soft refresh the list without showing the big loading spinner
            loadCustomers(isRefresh = false)
            
            // Show a tiny snackbar or toast only for manual imports or explicit actions
            val type = payload?.optString("type")
            if (type == "IMPORT" || type == "ASSIGNMENT_CHANGED") {
                android.widget.Toast.makeText(this@CustomerListActivity, "Danh sách vừa được làm mới tự động", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        socketManager.removeListener("CUSTOMERS_UPDATED", onCustomersUpdated)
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

    private fun setupRecyclerView() {
        val recyclerView = findViewById<RecyclerView>(R.id.rvCustomers)
        adapter = CustomerAdapter(
            onCallClick = { customer ->
                initiateCall(customer)
            },
            onSmsClick = { customer ->
                openSms(customer)
            },
            onItemClick = { customer ->
                openDetail(customer)
            }
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter
        
        // Setup SwipeRefresh
        val swipeRefresh = findViewById<androidx.swiperefreshlayout.widget.SwipeRefreshLayout>(R.id.swipeRefresh)
        swipeRefresh.setOnRefreshListener {
            loadCustomers(isRefresh = true)
        }
    }

    private fun loadCustomers(isRefresh: Boolean = false) {
        lifecycleScope.launchWhenStarted {
            val swipeRefresh = findViewById<androidx.swiperefreshlayout.widget.SwipeRefreshLayout>(R.id.swipeRefresh)
            if (isRefresh) {
               swipeRefresh.isRefreshing = true
            }

            // Sync from server
            val prefs = getSharedPreferences("fcall_auth", MODE_PRIVATE)
            val saleId = prefs.getString("sale_id", null)
            
            if (saleId != null) {
                try {
                    customerRepository.syncCustomersFromServer(saleId)
                } catch (e: Exception) {
                    android.util.Log.e("CustomerList", "Failed to sync: ${e.message}")
                    if (isRefresh) {
                        android.widget.Toast.makeText(this@CustomerListActivity, "Lỗi cập nhật: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            
            if (isRefresh) {
                 swipeRefresh.isRefreshing = false
                 android.widget.Toast.makeText(this@CustomerListActivity, "Đã cập nhật danh sách", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                 // For initial load, we observe flow below
            }
        
            // Note: Flow collection below happens once. We don't need to re-collect on refresh.
            // As long as syncCustomersFromServer updates DAO, Flow will emit new data automatically.
        }
        
        // Initial Flow Collection (Only ran once)
        if (!isRefresh) {
            lifecycleScope.launchWhenStarted {
                customerRepository.getAllCustomers().collect { customers ->
                     allCustomers = customers
                     applyFilter()
                }
            }
        }
    }

    private fun setupFilters() {
        val filters = mapOf(
            R.id.filterAll to null,
            R.id.filterNew to com.fcall.app.data.model.CustomerStatus.NEW,
            R.id.filterCallback to com.fcall.app.data.model.CustomerStatus.CALLBACK,
            R.id.filterInterested to com.fcall.app.data.model.CustomerStatus.INTERESTED,
            R.id.filterClosed to com.fcall.app.data.model.CustomerStatus.CLOSED,
            R.id.filterNoAnswer to com.fcall.app.data.model.CustomerStatus.NO_ANSWER,
            R.id.filterRejected to com.fcall.app.data.model.CustomerStatus.REJECTED,
            R.id.filterWrong to com.fcall.app.data.model.CustomerStatus.WRONG_NUMBER
        )
        
        filters.forEach { (viewId, status) ->
            findViewById<android.view.View>(viewId)?.setOnClickListener {
                currentFilter = status
                updateFilterUI(viewId)
                applyFilter()
            }
        }
    }
    
    private fun updateFilterUI(selectedId: Int) {
        val ids = listOf(
            R.id.filterAll, R.id.filterNew, R.id.filterCallback, 
            R.id.filterInterested, R.id.filterClosed, R.id.filterNoAnswer, 
            R.id.filterRejected, R.id.filterWrong
        )
        
        ids.forEach { id ->
            val view = findViewById<android.widget.TextView>(id) ?: return@forEach
            if (id == selectedId) {
                view.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#2196F3"))
                view.setTextColor(android.graphics.Color.WHITE)
            } else {
                view.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#E0E0E0"))
                view.setTextColor(android.graphics.Color.parseColor("#333333"))
            }
        }
    }
    
    private fun applyFilter() {
        var filtered = allCustomers
        
        // 1. Status Filter
        if (currentFilter != null) {
            filtered = filtered.filter { it.status == currentFilter }
        }
        
        // 2. Search Filter (Smart Search)
        if (searchText.isNotEmpty()) {
            val normalizedSearch = removeAccents(searchText).lowercase()
            val searchKeywords = normalizedSearch.split(" ").filter { it.isNotEmpty() }
            
            filtered = filtered.filter { customer ->
                val normalizedName = removeAccents(customer.name).lowercase()
                
                // Check if ALL keywords exist in Name (e.g. "doan tiep" matches "Doan Sinh Tiep")
                val nameMatch = searchKeywords.all { keyword -> normalizedName.contains(keyword) }
                
                // Simple phone check
                val phoneMatch = customer.phoneMasked.contains(searchText)
                
                nameMatch || phoneMatch
            }
        }
        
        adapter.updateData(filtered)
        findViewById<android.view.View>(R.id.tvEmpty)?.visibility = 
            if (filtered.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun removeAccents(str: String): String {
        try {
            val temp = java.text.Normalizer.normalize(str, java.text.Normalizer.Form.NFD)
            return java.util.regex.Pattern.compile("\\p{InCombiningDiacriticalMarks}+").matcher(temp).replaceAll("")
                .replace('đ', 'd').replace('Đ', 'D')
        } catch (e: Exception) {
            return str
        }
    }

    private fun generateMockCustomers() {
        android.widget.Toast.makeText(this, "Đang tải dữ liệu mẫu...", android.widget.Toast.LENGTH_SHORT).show()
        lifecycleScope.launchWhenCreated {
            val mockData = listOf(
                createMock("Nguyễn Văn An", "0987654321", "Khách hàng VIP, quan tâm BĐS", com.fcall.app.data.model.CustomerStatus.NEW),
                createMock("Trần Thị Bích", "0912345678", "Đã gọi 2 lần, chưa nghe máy", com.fcall.app.data.model.CustomerStatus.CALLBACK),
                createMock("Lê Văn Cường", "0909090909", "Không có nhu cầu, thái độ khó chịu", com.fcall.app.data.model.CustomerStatus.REJECTED),
                createMock("Phạm Thị Dung", "0933445566", "Hẹn gọi lại vào chiều mai", com.fcall.app.data.model.CustomerStatus.CALLBACK),
                createMock("Hoàng Văn Em", "0888999111", "Đang phân vân giá, cần gửi báo giá zalo", com.fcall.app.data.model.CustomerStatus.INTERESTED),
                createMock("Vũ Thị Hoa", "0977888999", "Đã chốt đơn, chờ ký hợp đồng", com.fcall.app.data.model.CustomerStatus.CLOSED),
                createMock("Đặng Văn Giang", "0966777888", "Thuê bao...", com.fcall.app.data.model.CustomerStatus.NEW),
                createMock("Bùi Thị Hạnh", "0911222333", "Sai số", com.fcall.app.data.model.CustomerStatus.REJECTED),
                createMock("Ngô Văn Ích", "0999888777", "New lead from Facebook", com.fcall.app.data.model.CustomerStatus.NEW),
                createMock("Khách hàng K", "0944555666", "New lead from Google", com.fcall.app.data.model.CustomerStatus.NEW)
            )
            
            mockData.forEach { customerRepository.saveCustomer(it) }
        }
    }

    private fun createMock(name: String, phone: String, note: String, status: com.fcall.app.data.model.CustomerStatus): Customer {
        return Customer(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            phoneEncrypted = securityManager.encryptPhone(phone),
            phoneMasked = securityManager.maskPhone(phone),
            phoneHash = securityManager.generatePhoneHash(phone),
            phoneLast2 = securityManager.getLastTwoDigits(phone),
            description = note,
            status = status,
            createdAt = System.currentTimeMillis()
        )
    }

    private fun initiateCall(customer: Customer) {
        lifecycleScope.launchWhenCreated {
            // 1. Lock Customer First (CHECK SHARED ASSIGNMENT)
            val lockResult = customerRepository.lockCustomer(customer.id)
            
            if (lockResult.isSuccess) {
                // 2. Place Call via CallManager (NOT direct placeCall!)
                // CallManager.makeCall() clears old state, sets customer data,
                // and ensures InCallActivity shows the correct customer name.
                try {
                    callManager.makeCall(customer)
                } catch (e: Exception) {
                    android.widget.Toast.makeText(this@CustomerListActivity, "Không thể thực hiện cuộc gọi: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                    e.printStackTrace()
                }
            } else {
                // Lock Failed (Already taken or changed status)
                android.widget.Toast.makeText(this@CustomerListActivity, "Lỗi: ${lockResult.exceptionOrNull()?.message}", android.widget.Toast.LENGTH_LONG).show()
                // Refresh list to update status
                loadCustomers()
            }
        }
    }

    private fun openSms(customer: Customer) {
        val intent = android.content.Intent(this, com.fcall.app.ui.sms.SmsComposeActivity::class.java)
        // Pass customer info to SMS activity
        intent.putExtra("customer_id", customer.id)
        startActivity(intent)
    }

    private fun openDetail(customer: Customer) {
        val intent = android.content.Intent(this, com.fcall.app.ui.detail.CustomerDetailActivity::class.java)
        intent.putExtra("customer_id", customer.id)
        startActivity(intent)
    }
}
