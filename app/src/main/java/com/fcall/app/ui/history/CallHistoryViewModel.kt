package com.fcall.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fcall.app.data.model.CallLog
import com.fcall.app.data.repository.CustomerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

import kotlinx.coroutines.launch

@HiltViewModel
class CallHistoryViewModel @Inject constructor(
    private val customerRepository: CustomerRepository,
    private val callManager: com.fcall.app.core.CallManager
) : ViewModel() {

    // Expose call logs as a StateFlow
    val callLogs: StateFlow<List<CallLog>> = customerRepository.getCallLogs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    init {
        // Sync deletions from server on init
        refreshData()
    }

    fun refreshData() {
        viewModelScope.launch {
            try {
                customerRepository.syncDeletedRecords()
            } catch (e: Exception) {
                // Silent fail, logs will update via Flow anyway
            }
        }
    }

    fun callCustomer(callLog: CallLog) {
        viewModelScope.launch {
            val customer = customerRepository.getCustomerById(callLog.customerId)
            if (customer != null) {
                callManager.makeCall(customer)
            }
        }
    }
}
