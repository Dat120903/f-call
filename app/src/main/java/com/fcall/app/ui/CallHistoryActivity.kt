package com.fcall.app.ui

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.fcall.app.R
import com.fcall.app.core.AudioPlayerManager
import com.fcall.app.ui.history.CallHistoryAdapter
import com.fcall.app.ui.history.CallHistoryViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import android.widget.TextView

@AndroidEntryPoint
class CallHistoryActivity : AppCompatActivity() {

    private val viewModel: CallHistoryViewModel by viewModels()
    private lateinit var adapter: CallHistoryAdapter

    @javax.inject.Inject
    lateinit var permissionManager: com.fcall.app.core.security.SecurityPermissionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_call_history)

        setupToolbar()
        setupRecyclerView()
        setupObservers()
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
    
    private fun setupToolbar() {
        findViewById<android.view.View>(R.id.btnBack)?.setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvTitle)?.text = "Lịch sử gọi"
    }

    private fun setupRecyclerView() {
        val recyclerView = findViewById<RecyclerView>(R.id.rvCallHistory)
        if (recyclerView == null) return
        
        recyclerView.layoutManager = LinearLayoutManager(this)
        
        adapter = CallHistoryAdapter(
            onCallClick = { callLog ->
                viewModel.callCustomer(callLog)
            }
        )
        recyclerView.adapter = adapter
    }

    private fun setupObservers() {
        lifecycleScope.launchWhenStarted {
            viewModel.callLogs.collectLatest { logs ->
                adapter.submitList(logs)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        AudioPlayerManager.stop()
    }
}

