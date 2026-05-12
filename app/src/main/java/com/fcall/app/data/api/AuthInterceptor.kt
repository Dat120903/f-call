package com.fcall.app.data.api

import android.content.Context
import android.content.Intent
import okhttp3.Interceptor
import okhttp3.Response
import org.json.JSONObject

/**
 * Interceptor that detects 401 responses with ACCOUNT_DELETED error
 * and broadcasts a logout event to force the user to re-login
 */
class AuthInterceptor(private val context: Context) : Interceptor {
    
    companion object {
        const val ACTION_FORCE_LOGOUT = "com.fcall.app.action.FORCE_LOGOUT"
        const val EXTRA_REASON = "reason"
        const val EXTRA_MESSAGE = "message"
        
        const val REASON_ACCOUNT_DELETED = "ACCOUNT_DELETED"
        const val REASON_TOKEN_EXPIRED = "TOKEN_EXPIRED"
        const val REASON_UNAUTHORIZED = "UNAUTHORIZED"
        const val REASON_SESSION_EXPIRED = "SESSION_EXPIRED"
    }
    
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        
        // Check if response is 401 Unauthorized
        if (response.code == 401) {
            try {
                // Read response body to check error type
                val bodyString = response.peekBody(1024).string()
                val json = JSONObject(bodyString)
                
                val error = json.optString("error", "")
                val message = json.optString("message", "Phiên đăng nhập hết hạn")
                
                // Check for specific error types
                when (error) {
                    REASON_ACCOUNT_DELETED, REASON_TOKEN_EXPIRED, REASON_UNAUTHORIZED, REASON_SESSION_EXPIRED -> {
                        // Broadcast force logout event
                        val intent = Intent(ACTION_FORCE_LOGOUT).apply {
                            setPackage(context.packageName)
                            putExtra(EXTRA_REASON, error)
                            putExtra(EXTRA_MESSAGE, message)
                        }
                        context.sendBroadcast(intent)
                    }
                }
            } catch (e: Exception) {
                // Failed to parse response, broadcast generic logout
                val intent = Intent(ACTION_FORCE_LOGOUT).apply {
                    setPackage(context.packageName)
                    putExtra(EXTRA_REASON, REASON_UNAUTHORIZED)
                    putExtra(EXTRA_MESSAGE, "Phiên đăng nhập hết hạn")
                }
                context.sendBroadcast(intent)
            }
        }
        
        return response
    }
}
