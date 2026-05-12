package com.fcall.app.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony
import android.util.Log
import androidx.core.app.NotificationCompat
import com.fcall.app.R
import com.fcall.app.core.CallManager
import com.fcall.app.core.security.FCallSecurityManager
import com.fcall.app.data.model.Customer
import com.fcall.app.data.repository.CustomerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Receiver for incoming SMS messages
 * Processes and logs incoming SMS (DI handled via Application)
 */
@dagger.hilt.android.AndroidEntryPoint
class SmsReceiver : BroadcastReceiver() {

    private val TAG = "SmsReceiver"
    private val NOTIFICATION_CHANNEL_SMS = "sms_notifications"
    private val NOTIFICATION_ID_SMS = 3001

    @Inject
    lateinit var customerRepository: CustomerRepository

    @Inject
    lateinit var securityManager: FCallSecurityManager

    @Inject
    lateinit var callManager: CallManager

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        val pendingResult = goAsync()
        
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                // Group messages by sender to handle multipart SMS
                val messagesBySender = messages.groupBy { it.displayOriginatingAddress }
                
                for ((rawSender, parts) in messagesBySender) {
                    if (rawSender == null) continue
                    
                    // Concatenate parts to form full body
                    val fullBody = parts.joinToString(separator = "") { it.messageBody ?: "" }
                    if (fullBody.isEmpty()) continue
                    
                    val timestamp = parts[0].timestampMillis
                    
                    // Normalize sender (+84 -> 0) to match DB format
                    val sender = securityManager.normalizePhone(rawSender)
                    
                    Log.d(TAG, "SMS received from: $sender (length: ${fullBody.length})")
                    
                    try {
                        // Find customer to link
                        val customer = customerRepository.findByPhone(sender)
                        
                        // Get Staff ID
                        val prefs = context.getSharedPreferences("fcall_auth", Context.MODE_PRIVATE)
                        val staffId = prefs.getString("sale_id", null)

                        val smsEntity = com.fcall.app.data.model.SmsMessage(
                            id = java.util.UUID.randomUUID().toString(),
                            customerId = customer?.id,
                            customerName = customer?.name,
                            phoneMasked = if (customer != null) customer.phoneMasked else securityManager.maskPhone(sender),
                            phoneEncrypted = if (customer != null) customer.phoneEncrypted else securityManager.encryptPhone(sender),
                            body = fullBody,
                            timestamp = timestamp,
                            isIncoming = true,
                            isRead = false,
                            isSynced = false,
                            staffId = staffId
                        ).apply {
                            rawPhoneNumber = sender
                        }
                        
                        customerRepository.saveSms(smsEntity)
                        Log.i(TAG, "Saved concatenated SMS from $sender")

                        // Show notification ONLY for customers in the system
                        if (customer != null) {
                            showSmsNotification(context, customer, fullBody)
                        }
                        
                        // Send broadcast to app to handle the message (UI update)
                        val processIntent = Intent("com.fcall.app.SMS_RECEIVED").apply {
                            putExtra("sender", sender)
                            putExtra("body", fullBody)
                            putExtra("timestamp", timestamp)
                            setPackage(context.packageName)
                        }
                        context.sendBroadcast(processIntent)
                        
                        // Trigger Privacy Cleanup
                        callManager.handleNewSms(sender)
                        
                    } catch (e: Exception) {
                        Log.e(TAG, "Error saving SMS", e)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
    
    private fun showSmsNotification(context: Context, customer: Customer, messageBody: String) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        // Create channel (Android O+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (notificationManager.getNotificationChannel(NOTIFICATION_CHANNEL_SMS) == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_SMS,
                    "Tin nhắn SMS",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Thông báo khi có tin nhắn từ khách hàng"
                    enableVibration(true)
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
        
        // Intent to open SMS list
        val openIntent = Intent(context, com.fcall.app.ui.SmsListActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 
            NOTIFICATION_ID_SMS, 
            openIntent, 
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        // Build notification
        val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_SMS)
            .setSmallIcon(R.drawable.ic_call) // Using existing icon
            .setContentTitle("📩 ${customer.name}")
            .setContentText(messageBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(messageBody))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVibrate(longArrayOf(0, 300, 100, 300))
            .build()
        
        notificationManager.notify(NOTIFICATION_ID_SMS + customer.id.hashCode(), notification)
        Log.i(TAG, "Showing SMS notification for ${customer.name}")
    }
}
