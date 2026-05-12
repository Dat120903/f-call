package com.fcall.app.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Customer data model
 * Phone number is stored encrypted and masked for display
 */
@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey
    val id: String,
    
    // Customer info
    val name: String,
    val phoneEncrypted: String,  // AES encrypted real phone number (local memory only ideally)
    val phoneMasked: String = "",     // Display format: 094488-XXXX
    val phoneHash: String = "",       // SHA256(phone + salt) for backend identification
    val phoneLast2: String = "",      // Visible to staff if needed
    val description: String?,    // Customer notes/info from API
    
    // Status
    val status: CustomerStatus = CustomerStatus.NEW,
    val lastCallTime: Long? = null,
    val callbackTime: Long? = null,
    
    // Metadata
    val assignedSaleId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class CustomerStatus {
    NEW,            // Chưa gọi
    CONTACTED,      // Đã liên hệ
    NO_ANSWER,      // Không nghe máy
    CALLBACK,       // Hẹn gọi lại
    INTERESTED,     // Quan tâm
    CLOSED,         // Chốt đơn
    REJECTED,       // Từ chối
    WRONG_NUMBER,   // Sai số
    BAD             // Spam/Hủy
}

/**
 * Call log entry
 */
@Entity(tableName = "call_logs")
data class CallLog(
    @PrimaryKey
    val id: String,
    
    val customerId: String,
    val customerName: String,
    val phoneMasked: String,
    val phoneHash: String? = null, // Added for Backend identification
    
    val callType: CallType,
    val startTime: Long,
    val endTime: Long? = null,
    val duration: Int = 0,  // seconds
    
    val status: CallStatus = CallStatus.INITIATED,
    val recordingPath: String? = null,
    val recordingUploaded: Boolean = false,
    
    val notes: String? = null,
    val resultTag: CustomerStatus? = null,
    val staffId: String? = null, // Added for Backend Sync
    val rejectionSource: String? = null, // MANUAL_REJECT or AUTO_REJECT (10s)
    @androidx.room.Ignore
    var rawPhoneNumber: String? = null // Temporary property for API upload
) {
    constructor(
        id: String, customerId: String, customerName: String, phoneMasked: String, phoneHash: String?,
        callType: CallType, startTime: Long, endTime: Long?, duration: Int, status: CallStatus,
        recordingPath: String?, recordingUploaded: Boolean, notes: String?, resultTag: CustomerStatus?,
        staffId: String?, rejectionSource: String?
    ) : this(id, customerId, customerName, phoneMasked, phoneHash, callType, startTime, endTime, duration, status, recordingPath, recordingUploaded, notes, resultTag, staffId, rejectionSource, null)
}

enum class CallType {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED
}



/**
 * SMS message
 */
@Entity(tableName = "sms_messages")
data class SmsMessage(
    @PrimaryKey
    val id: String,
    
    val customerId: String?,
    val customerName: String?,
    val phoneMasked: String,
    val phoneEncrypted: String,
    
    val body: String,
    val timestamp: Long,
    val isIncoming: Boolean,
    val isRead: Boolean = false,
    val isSynced: Boolean = false,
    val staffId: String? = null, // Added for Backend Sync
    @androidx.room.Ignore
    var rawPhoneNumber: String? = null // Temporary property for API upload
) {
    // Zero-arg constructor needed by Room when using @Ignore
    constructor(
        id: String, customerId: String?, customerName: String?, phoneMasked: String, phoneEncrypted: String,
        body: String, timestamp: Long, isIncoming: Boolean, isRead: Boolean, isSynced: Boolean, staffId: String?
    ) : this(id, customerId, customerName, phoneMasked, phoneEncrypted, body, timestamp, isIncoming, isRead, isSynced, staffId, null)
}

/**
 * Recording file metadata
 */
@Entity(tableName = "recordings")
data class Recording(
    @PrimaryKey
    val id: String,
    
    val callLogId: String,
    val customerId: String,
    val filePath: String,
    val fileName: String,
    val fileSize: Long,
    val duration: Int,
    
    val createdAt: Long = System.currentTimeMillis(),
    val uploadedAt: Long? = null,
    val isDeleted: Boolean = false
)

data class DeletedRecord(
    val id: String,
    val entityId: String,
    val type: String,
    val deletedAt: String
)

