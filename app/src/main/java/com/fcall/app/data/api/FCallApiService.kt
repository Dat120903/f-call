package com.fcall.app.data.api

import com.fcall.app.data.model.*
import retrofit2.Response
import retrofit2.http.*

/**
 * API service for communicating with F-Call backend
 */
interface FCallApiService {

    // ==================== AUTH ====================
    
    @POST("auth/login")
    suspend fun login(
        @Body request: LoginRequest
    ): Response<LoginResponse>
    
    @POST("auth/device-register")
    suspend fun registerDevice(
        @Body request: DeviceRegisterRequest
    ): Response<DeviceRegisterResponse>
    
    @GET("auth/verify")
    suspend fun verifyAccount(
        @Query("user_id") userId: String
    ): Response<VerifyResponse>
    
    // ==================== CUSTOMERS ====================
    
    @GET("customers/by-staff")
    suspend fun getCustomers(
        @Query("sale_id") saleId: String
    ): Response<List<Customer>>
    
    @GET("customers/next")
    suspend fun getNextCustomer(
        @Query("sale_id") saleId: String
    ): Response<Customer>
    
    @PUT("customers")
    suspend fun updateCustomer(
        @Body customer: Customer
    ): Response<Customer>

    @POST("customers/lock")
    suspend fun lockCustomer(@Body request: LockRequest): Response<LockResponse>

    @POST("customers/{id}/status")
    suspend fun updateCustomerStatus(
        @Path("id") customerId: String,
        @Body status: String
    ): Response<Unit>
    
    @POST("customers/{id}/callback")
    suspend fun setCallback(
        @Path("id") customerId: String,
        @Body callbackTime: Long
    ): Response<Unit>
    
    // ==================== CALLS ====================
    
    @POST("calls/start")
    suspend fun startCall(
        @Body request: StartCallRequest
    ): Response<Unit>
    
    @POST("calls/end")
    suspend fun endCall(
        @Body request: EndCallRequest
    ): Response<Unit>
    
    @POST("calls/log")
    suspend fun saveCallLog(
        @Body callLog: CallLog
    ): Response<Unit>
    
    @Multipart
    @POST("upload-call")
    suspend fun uploadCallLog(
        @Part file: okhttp3.MultipartBody.Part,
        @Part("customerId") customerId: okhttp3.RequestBody,
        @Part("staffId") staffId: okhttp3.RequestBody,
        @Part("type") type: okhttp3.RequestBody,
        @Part("duration") duration: okhttp3.RequestBody
    ): Response<UploadResponse>
    
    @Multipart
    @POST("calls/recording/upload")
    suspend fun uploadRecording(
        @Part("call_id") callId: String,
        @Part("customer_id") customerId: String,
        @Part file: okhttp3.MultipartBody.Part
    ): Response<UploadResponse>
    
    // ==================== SMS ====================
    
    @POST("sms/send")
    suspend fun sendSms(
        @Body request: SendSmsRequest
    ): Response<Unit>
    
    @POST("sms/log")
    suspend fun saveSmsMessage(
        @Body message: SmsMessage
    ): Response<Unit>
    
    @GET("sms/inbox")
    suspend fun getSmsInbox(
        @Query("sale_id") saleId: String
    ): Response<List<SmsMessage>>
    
    @GET("sync/deleted")
    suspend fun getDeletedRecords(): Response<List<DeletedRecord>>
    
    @POST("device/heartbeat")
    suspend fun sendHeartbeat(
        @Body request: HeartbeatRequest
    ): Response<HeartbeatResponse>
    
    @POST("device/logout")
    suspend fun sendLogout(
        @Query("device_id") deviceId: String
    ): Response<Unit>
    
    @POST("device/alert")
    suspend fun sendAlert(
        @Body request: AlertRequest
    ): Response<Unit>
    
    @GET("device/geofence")
    suspend fun getGeofence(
        @Query("sale_id") saleId: String
    ): Response<GeofenceConfig>
}



// ==================== REQUEST/RESPONSE MODELS ====================

data class LoginRequest(
    val username: String,
    val password: String,
    val deviceId: String
)

data class LoginResponse(
    val id: String,
    val username: String,
    val fullName: String,
    val role: String,
    val token: String? // Optional/Null for now
)

data class DeviceRegisterRequest(
    val deviceId: String,
    val imei: String,
    val iccid: String,  // SIM card ID
    val model: String,
    val osVersion: String
)

data class DeviceRegisterResponse(
    val approved: Boolean,
    val message: String?
)

data class StartCallRequest(
    val callId: String,
    val customerId: String,
    val saleId: String,
    val timestamp: Long
)

data class EndCallRequest(
    val callId: String,
    val duration: Int,
    val status: String,
    val resultTag: String?,
    val notes: String?
)

data class SendSmsRequest(
    val customerId: String,
    val body: String
)

data class HeartbeatRequest(
    val deviceId: String,
    val saleId: String,
    val battery: Int,
    val latitude: Double?,
    val longitude: Double?,
    val timestamp: Long,
    val sessionToken: String? = null
)

data class HeartbeatResponse(
    val status: String,
    val commands: List<String>?  // Remote commands if any
)

data class AlertRequest(
    val deviceId: String,
    val saleId: String,
    val alertType: String,  // SIM_CHANGE, GEOFENCE_BREACH, etc.
    val message: String,
    val timestamp: Long
)

data class GeofenceConfig(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float,
    val enabled: Boolean
)

data class UploadResponse(
    val success: Boolean,
    val fileUrl: String?
)

data class VerifyResponse(
    val valid: Boolean,
    val error: String?,      // ACCOUNT_DELETED, TOKEN_EXPIRED, etc.
    val message: String?
)

data class LockRequest(
    val customerId: String,
    val saleId: String? = null
)

data class LockResponse(
    val success: Boolean,
    val message: String?,
    val currentStatus: String?,
    val assignedTo: String?
)
