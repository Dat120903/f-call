package com.fcall.app.data.repository

import com.fcall.app.core.security.FCallSecurityManager
import com.fcall.app.data.local.*
import com.fcall.app.data.model.*
import com.fcall.app.data.api.FCallApiService
import com.fcall.app.data.api.LockRequest
import com.fcall.app.data.api.LockResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okhttp3.MultipartBody
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext

class CustomerRepository @javax.inject.Inject constructor(
    @ApplicationContext private val context: android.content.Context,
    private val customerDao: com.fcall.app.data.local.CustomerDao,
    private val callLogDao: com.fcall.app.data.local.CallLogDao,
    private val smsMessageDao: com.fcall.app.data.local.SmsMessageDao,
    private val recordingDao: com.fcall.app.data.local.RecordingDao,
    private val securityManager: com.fcall.app.core.security.FCallSecurityManager,
    private val apiService: com.fcall.app.data.api.FCallApiService
) {

    // ==================== CUSTOMERS ====================
    
    fun getCustomers(saleId: String): Flow<List<Customer>> {
        return customerDao.getCustomersForSale(saleId)
    }

    fun getAllCustomers(): Flow<List<Customer>> {
        return customerDao.getAllCustomers()
    }
    
    fun getCustomersByStatus(status: CustomerStatus, saleId: String): Flow<List<Customer>> {
        return customerDao.getCustomersByStatus(status, saleId)
    }
    
    fun getCallbacksDue(saleId: String): Flow<List<Customer>> {
        return customerDao.getCallbacksDue(System.currentTimeMillis(), saleId)
    }
    
    suspend fun getCustomerById(id: String): Customer? {
        return customerDao.getCustomerById(id)
    }
    
    /**
     * Find customer by real phone number
     * Used when receiving incoming calls
     */
    suspend fun findByPhone(phoneNumber: String): Customer? {
        // 1. Try Exact Normalized (e.g. 0912345678)
        val normalized = securityManager.normalizePhone(phoneNumber)
        
        // Fast Path: Encrypted Match
        val encrypted = securityManager.encryptPhone(normalized)
        var customer = customerDao.findByEncryptedPhone(encrypted)
        
        // 2. Alternate Formats (0 vs +84)
        if (customer == null) {
            val alternate = if (normalized.startsWith("0")) {
                "+84" + normalized.substring(1)
            } else if (normalized.startsWith("+84")) {
                "0" + normalized.substring(3)
            } else {
                null
            }
            
            if (alternate != null) {
                 customer = customerDao.findByEncryptedPhone(securityManager.encryptPhone(alternate))
            }
        }
        
        // 3. Raw Input Match
        if (customer == null && phoneNumber != normalized) {
             val encryptedRaw = securityManager.encryptPhone(phoneNumber)
             customer = customerDao.findByEncryptedPhone(encryptedRaw)
        }

        // 4. BRUTE FORCE FALLBACK (Nuclear Option)
        // If encryption matching fails, decrypt *everything* and compare last 7 digits.
        if (customer == null) {
             try {
                 val allCustomers = customerDao.getAllCustomers().firstOrNull() ?: emptyList()
                 val searchSuffix = if (normalized.length > 9) normalized.takeLast(9) else normalized
                 
                 for (c in allCustomers) {
                     try {
                         val decrypted = securityManager.decryptPhone(c.phoneEncrypted)
                         val decryptedNorm = securityManager.normalizePhone(decrypted)
                         // Prioritize exact match first
                         if (decryptedNorm == normalized) {
                             return c
                         }
                         // Then fallback to suffix match
                         if (decryptedNorm.endsWith(searchSuffix)) {
                             return c // Found it!
                         }
                     } catch (e: Exception) {
                         // Skip invalid numbers
                     }
                 }
             } catch (e: Exception) {
                 e.printStackTrace()
             }
        }
        
        return customer
    }
    
    /**
     * Search customers by phone prefix (for dial pad suggestions)
     * Decrypts phones and checks if they start with the typed digits
     * Returns customers with masked phones (last 4 hidden)
     */
    suspend fun searchByPhonePrefix(prefix: String): List<Customer> {
        if (prefix.length < 3) return emptyList()
        
        val normalizedPrefix = securityManager.normalizePhone(prefix)
        val results = mutableListOf<Customer>()
        
        try {
            val allCustomers = customerDao.getAllCustomers().firstOrNull() ?: emptyList()
            
            for (customer in allCustomers) {
                try {
                    val decrypted = securityManager.decryptPhone(customer.phoneEncrypted)
                    val decryptedNorm = securityManager.normalizePhone(decrypted)
                    
                    // Check if phone starts with the prefix
                    if (decryptedNorm.startsWith(normalizedPrefix) || 
                        decryptedNorm.contains(normalizedPrefix)) {
                        results.add(customer)
                        if (results.size >= 5) break // Max 5 results
                    }
                } catch (e: Exception) {
                    // Skip invalid
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        
        return results
    }
    
    suspend fun updateCustomerStatus(customerId: String, status: CustomerStatus) {
        customerDao.updateStatus(customerId, status)
        
        // Sync to server
        try {
            apiService.updateCustomerStatus(customerId, status.name)
        } catch (e: Exception) {
            // Will retry later
        }
    }
    
    suspend fun setCallback(customerId: String, callbackTime: Long) {
        customerDao.setCallback(customerId, callbackTime)
        
        // Sync to server
        try {
            apiService.setCallback(customerId, callbackTime)
        } catch (e: Exception) {
            // Will retry later
        }
    }
    
    suspend fun syncCustomersFromServer(saleId: String) {
        try {
            val response = apiService.getCustomers(saleId)
            if (response.isSuccessful) {
                response.body()?.let { customers ->
                    // Server sends RAW phone number in phoneEncrypted field.
                    // We must encrypt it locally before saving to DB.
                    val processedCustomers = customers.map { rawCustomer ->
                        val rawPhone = rawCustomer.phoneEncrypted // Currently holds raw phone from JSON
                        rawCustomer.copy(
                            phoneEncrypted = securityManager.encryptPhone(rawPhone),
                            phoneMasked = securityManager.maskPhone(rawPhone),
                            phoneHash = securityManager.generatePhoneHash(rawPhone),
                            phoneLast2 = securityManager.getLastTwoDigits(rawPhone)
                        )
                    }
                    // 2. Sync to local DB (Update/Insert)
                    customerDao.insertAll(processedCustomers)
                    
                    // 3. Cleanup: Remove local customers that are no longer assigned to this sale
                    val serverIds = processedCustomers.map { it.id }.toSet()
                    val localCustomers = customerDao.getCustomersForSale(saleId).firstOrNull() ?: emptyList()
                    
                    localCustomers.forEach { local ->
                        if (!serverIds.contains(local.id)) {
                            customerDao.deleteById(local.id)
                            android.util.Log.d("SyncDebug", "Removed unassigned customer: ${local.id}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // Handle error
        }
    }
    
    suspend fun saveCustomer(customer: Customer) {
        customerDao.insert(customer)
        try {
            val response = apiService.updateCustomer(customer)
            if (response.isSuccessful) {
                android.util.Log.d("SyncDebug", "Customer Updated on Server: ${customer.id}")
            } else {
                android.util.Log.e("SyncError", "Failed to update Customer on Server: ${response.code()}")
            }
        } catch (e: Exception) {
             android.util.Log.e("SyncError", "Failed to update Customer: ${e.message}")
        }
    }
    
    suspend fun deleteCustomerByName(name: String) {
        customerDao.deleteByName(name)
    }

    suspend fun deleteAllCustomers() {
        customerDao.deleteAll()
    }
    
    suspend fun saveSms(sms: com.fcall.app.data.model.SmsMessage) {
        smsMessageDao.insert(sms)
        
        // Sync to server
        try {
            apiService.saveSmsMessage(sms)
            smsMessageDao.markAsSynced(sms.id)
            android.util.Log.d("SyncDebug", "SMS Uploaded Successfully: ${sms.id}")
        } catch (e: Exception) {
            android.util.Log.e("SyncError", "Failed to upload SMS ${sms.id}: ${e.message}")
        }
    }
    
    suspend fun markSmsAsRead(smsId: String) {
        smsMessageDao.markAsRead(smsId)
    }
    
    suspend fun markAllSmsAsReadByPhone(phoneMasked: String) {
        // Get all messages for this phone and mark as read
        val messages = smsMessageDao.getMessagesByPhone(phoneMasked)
        messages.collect { list ->
            list.filter { it.isIncoming && !it.isRead }.forEach {
                smsMessageDao.markAsRead(it.id)
            }
        }
    }
    
    suspend fun deleteSms(smsId: String) {
        smsMessageDao.deleteById(smsId)
    }
    // ==================== CALL LOGS ====================
    
    fun getCallLogs(): Flow<List<CallLog>> {
        return callLogDao.getAllCallLogs()
    }
    
    fun getCallLogsForCustomer(customerId: String): Flow<List<CallLog>> {
        return callLogDao.getCallLogsForCustomer(customerId)
    }
    
    suspend fun saveCallLog(callLog: CallLog) {
        callLogDao.insert(callLog)
        
        // Update customer's last call time
        customerDao.updateLastCallTime(callLog.customerId, callLog.startTime)
        
        // Sync to server
        try {
            apiService.saveCallLog(callLog)
            android.util.Log.d("SyncDebug", "Call Log Uploaded Successfully: ${callLog.id}")
        } catch (e: Exception) {
            android.util.Log.e("SyncError", "Failed to upload Call Log ${callLog.id}: ${e.message}", e)
        }
    }
    
    suspend fun updateCallResult(callLogId: String, tag: CustomerStatus, notes: String?) {
        // 1. Update Local DB
        callLogDao.updateResult(callLogId, tag, notes)
        
        val callLog = callLogDao.getCallLogById(callLogId)
        callLog?.let { log ->
            customerDao.updateStatus(log.customerId, tag)
            
            // 2. Sync to Server
            try {
                // Update Call Log resultTag on server
                apiService.saveCallLog(log)
                
                // Update Customer status on server
                apiService.updateCustomerStatus(log.customerId, tag.name)
                
                android.util.Log.i("SyncDebug", "Call result synced to server for log: $callLogId")
            } catch (e: Exception) {
                android.util.Log.e("SyncError", "Failed to sync call result: ${e.message}")
            }
        }
    }

    suspend fun updateCallRecording(callId: String, path: String) {
        callLogDao.updateRecordingPath(callId, path)
    }

    suspend fun updateCallDuration(callId: String, duration: Int) {
        callLogDao.updateDuration(callId, duration)
    }
    
    // ==================== SMS ====================
    
    fun getMessages(): Flow<List<SmsMessage>> {
        return smsMessageDao.getAllMessages()
    }
    
    fun getMessagesForCustomer(customerId: String): Flow<List<SmsMessage>> {
        return smsMessageDao.getMessagesForCustomer(customerId)
    }
    
    suspend fun saveMessage(message: SmsMessage) {
        smsMessageDao.insert(message)
        
        // Sync to server
        try {
            apiService.saveSmsMessage(message)
            smsMessageDao.markAsSynced(message.id)
        } catch (e: Exception) {
            // Will retry later
        }
    }
    
    suspend fun deleteAllSms() {
        smsMessageDao.deleteAll()
    }

    fun getConversations(): Flow<List<SmsMessage>> {
        return smsMessageDao.getConversations()
    }
    
    // ==================== RECORDINGS ====================
    
    fun getRecordings(): Flow<List<Recording>> {
        return recordingDao.getAllRecordings()
    }
    
    suspend fun saveRecording(recording: Recording) {
        recordingDao.insert(recording)
    }
    
    suspend fun getPendingRecordingUploads(): List<Recording> {
        return recordingDao.getPendingUploads()
    }
    
    suspend fun markRecordingUploaded(id: String) {
        recordingDao.markAsUploaded(id)
        // We might keep the file for a bit or delete it.
        // For now, let's keep it but maybe mark it for cleanup later?
        // Or if the requirement is to save space, delete it.
        // User didn't specify delete, but existing code had markAsDeleted.
        // Let's stick to existing: markAsUploaded sets uploadedAt, markAsDeleted sets isDeleted=1.
        // Actually, if we delete immediately, user can't play it back in history?
        // Let's NOT delete immediately effectively. Just mark uploaded.
        // Wait, previous code had markAsDeleted(id) inside markRecordingUploaded. 
        // I will keep it consistent with what was there, or improve.
        // Implementation plan said "Ensure recording uploaded". 
        // Let's just update `uploadedAt` for now. Deletion is a separate cleanup policy.
        recordingDao.markAsUploaded(id)
    }

    suspend fun uploadRecording(recording: Recording): Boolean {
        val file = java.io.File(recording.filePath)
        if (!file.exists()) {
            return false
        }

        return try {
            val requestFile = okhttp3.RequestBody.create("audio/mp4".toMediaTypeOrNull(), file)
            val body = okhttp3.MultipartBody.Part.createFormData("file", file.name, requestFile)
            
            // Note: API expects call_id, customer_id as Part (String) or RequestBody?
            // Retrofit @Part with String handles text/plain automatically usually.
            // But let's check ApiService definition. It used @Part("call_id") callId: String.
            val response = apiService.uploadRecording(
                callId = recording.callLogId,
                customerId = recording.customerId,
                file = body
            )

            if (response.isSuccessful && response.body()?.success == true) {
                markRecordingUploaded(recording.id)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
    
    // ==================== SYNC DELETIONS ====================
    
    suspend fun syncDeletedRecords() {
        try {
            val response = apiService.getDeletedRecords()
            if (response.isSuccessful) {
                val records = response.body() ?: emptyList()
                for (record in records) {
                    when (record.type) {
                        "CALL" -> {
                            callLogDao.deleteById(record.entityId)
                            android.util.Log.d("SyncDelete", "Deleted CallLog locally: ${record.entityId}")
                        }
                        "SMS" -> {
                            smsMessageDao.deleteById(record.entityId)
                            android.util.Log.d("SyncDelete", "Deleted SMS locally: ${record.entityId}")
                        }
                        "CUSTOMER" -> {
                            customerDao.deleteById(record.entityId)
                            android.util.Log.d("SyncDelete", "Deleted Customer locally: ${record.entityId}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("SyncDelete", "Failed to sync deletions: ${e.message}")
        }
    }
    
    suspend fun lockCustomer(customerId: String): Result<Boolean> {
        return try {
            val prefs = context.getSharedPreferences("fcall_auth", android.content.Context.MODE_PRIVATE)
            val saleId = prefs.getString("sale_id", null)
            
            val response = apiService.lockCustomer(LockRequest(customerId, saleId))
            if (response.isSuccessful && response.body()?.success == true) {
                Result.success(true)
            } else {
                val message = response.body()?.message ?: "Khách đã được nhận bởi người khác"
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearAllData() {
        customerDao.deleteAll()
        callLogDao.deleteAll()
        smsMessageDao.deleteAll()
        recordingDao.deleteAll()
    }
}
