package com.fcall.app.data.local

import androidx.room.*
import com.fcall.app.data.model.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    
    @Query("SELECT * FROM customers WHERE assignedSaleId = :saleId ORDER BY createdAt DESC")
    fun getCustomersForSale(saleId: String): Flow<List<Customer>>

    @Query("SELECT * FROM customers ORDER BY createdAt DESC")
    fun getAllCustomers(): Flow<List<Customer>>
    
    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getCustomerById(id: String): Customer?
    
    @Query("SELECT * FROM customers WHERE phoneEncrypted = :encryptedPhone LIMIT 1")
    suspend fun findByEncryptedPhone(encryptedPhone: String): Customer?
    
    @Query("SELECT * FROM customers WHERE phoneMasked LIKE :prefix || '%' LIMIT 1")
    suspend fun findByPhonePrefix(prefix: String): Customer?
    
    @Query("SELECT * FROM customers WHERE status = :status AND assignedSaleId = :saleId")
    fun getCustomersByStatus(status: CustomerStatus, saleId: String): Flow<List<Customer>>
    
    @Query("SELECT * FROM customers WHERE callbackTime IS NOT NULL AND callbackTime <= :time AND assignedSaleId = :saleId")
    fun getCallbacksDue(time: Long, saleId: String): Flow<List<Customer>>
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(customer: Customer)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(customers: List<Customer>)
    
    @Update
    suspend fun update(customer: Customer)
    
    @Query("UPDATE customers SET status = :status, updatedAt = :time WHERE id = :id")
    suspend fun updateStatus(id: String, status: CustomerStatus, time: Long = System.currentTimeMillis())
    
    @Query("UPDATE customers SET lastCallTime = :time, updatedAt = :time WHERE id = :id")
    suspend fun updateLastCallTime(id: String, time: Long)
    
    @Query("UPDATE customers SET callbackTime = :time, status = :status, updatedAt = :now WHERE id = :id")
    suspend fun setCallback(id: String, time: Long, status: CustomerStatus = CustomerStatus.CALLBACK, now: Long = System.currentTimeMillis())
    
    @Delete
    suspend fun delete(customer: Customer)
    
    @Query("DELETE FROM customers WHERE name = :name")
    suspend fun deleteByName(name: String)

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun deleteById(id: String)


    @Query("DELETE FROM customers")
    suspend fun deleteAll()
}

@Dao
interface CallLogDao {
    
    @Query("SELECT * FROM call_logs ORDER BY startTime DESC")
    fun getAllCallLogs(): Flow<List<CallLog>>
    
    @Query("SELECT * FROM call_logs WHERE customerId = :customerId ORDER BY startTime DESC")
    fun getCallLogsForCustomer(customerId: String): Flow<List<CallLog>>
    
    @Query("SELECT * FROM call_logs WHERE id = :id")
    suspend fun getCallLogById(id: String): CallLog?
    
    @Query("SELECT * FROM call_logs WHERE recordingUploaded = 0 AND recordingPath IS NOT NULL")
    suspend fun getPendingUploads(): List<CallLog>
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(callLog: CallLog)
    
    @Update
    suspend fun update(callLog: CallLog)
    
    @androidx.room.Query("UPDATE call_logs SET recordingPath = :path WHERE id = :callId")
    suspend fun updateRecordingPath(callId: String, path: String)
    
    @Query("UPDATE call_logs SET recordingUploaded = 1 WHERE id = :id")
    suspend fun markAsUploaded(id: String)
    
    @androidx.room.Query("UPDATE call_logs SET resultTag = :tag, notes = :notes WHERE id = :callId")
    suspend fun updateResult(callId: String, tag: com.fcall.app.data.model.CustomerStatus, notes: String?)
    
    @Query("UPDATE call_logs SET duration = :duration WHERE id = :id")
    suspend fun updateDuration(id: String, duration: Int)
    
    @Query("DELETE FROM call_logs WHERE id = :id")
    suspend fun deleteById(id: String)
    
    @Query("DELETE FROM call_logs")
    suspend fun deleteAll()
}

@Dao
interface SmsMessageDao {
    
    @Query("SELECT * FROM sms_messages ORDER BY timestamp DESC")
    fun getAllMessages(): Flow<List<SmsMessage>>
    
    @Query("SELECT * FROM sms_messages WHERE customerId = :customerId ORDER BY timestamp DESC")
    fun getMessagesForCustomer(customerId: String): Flow<List<SmsMessage>>
    
    @Query("SELECT * FROM sms_messages WHERE phoneMasked = :maskedPhone ORDER BY timestamp DESC")
    fun getMessagesByPhone(maskedPhone: String): Flow<List<SmsMessage>>
    
    /**
     * Get latest message for each conversation
     * Groups by phoneMasked (unique contact)
     */
    @Query("SELECT * FROM sms_messages GROUP BY phoneMasked ORDER BY MAX(timestamp) DESC")
    fun getConversations(): Flow<List<SmsMessage>>

    @Query("SELECT * FROM sms_messages WHERE isSynced = 0")
    suspend fun getUnsynced(): List<SmsMessage>
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: SmsMessage)
    
    @Query("UPDATE sms_messages SET isRead = 1 WHERE id = :id")
    suspend fun markAsRead(id: String)
    
    @Query("UPDATE sms_messages SET isSynced = 1 WHERE id = :id")
    suspend fun markAsSynced(id: String)
    
    @Query("DELETE FROM sms_messages WHERE id = :id")
    suspend fun deleteById(id: String)
    
    @Query("DELETE FROM sms_messages")
    suspend fun deleteAll()
}

@Dao
interface RecordingDao {
    
    @Query("SELECT * FROM recordings WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun getAllRecordings(): Flow<List<Recording>>
    
    @Query("SELECT * FROM recordings WHERE uploadedAt IS NULL AND isDeleted = 0")
    suspend fun getPendingUploads(): List<Recording>
    
    @Query("SELECT * FROM recordings WHERE customerId = :customerId AND isDeleted = 0")
    fun getRecordingsForCustomer(customerId: String): Flow<List<Recording>>
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(recording: Recording)
    
    @Query("UPDATE recordings SET uploadedAt = :time WHERE id = :id")
    suspend fun markAsUploaded(id: String, time: Long = System.currentTimeMillis())
    
    @Query("UPDATE recordings SET isDeleted = 1 WHERE id = :id")
    suspend fun markAsDeleted(id: String)
    
    @Query("DELETE FROM recordings WHERE isDeleted = 1")
    suspend fun cleanupDeleted()
    
    @Query("DELETE FROM recordings")
    suspend fun deleteAll()
}
