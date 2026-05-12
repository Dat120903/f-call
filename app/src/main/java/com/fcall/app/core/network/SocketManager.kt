package com.fcall.app.core.network

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.socket.client.IO
import io.socket.client.Socket
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SocketManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var socket: Socket? = null
    private val TAG = "SocketManager"
    
    // Listeners Map: Event Name -> List of Callbacks
    private val listeners = mutableMapOf<String, MutableList<(JSONObject?) -> Unit>>()

    fun connect() {
        if (socket?.connected() == true) return

        try {
            // F-Call VPS URL (You can fetch this from an API config if needed)
            val serverUrl = "http://103.98.151.188:3002"
            
            val options = IO.Options()
            options.reconnection = true
            options.reconnectionAttempts = Int.MAX_VALUE
            options.reconnectionDelay = 1000
            options.timeout = 10000

            socket = IO.socket(serverUrl, options)

            socket?.on(Socket.EVENT_CONNECT) {
                Log.d(TAG, "Connected to Socket.IO Server")
                
                // Register with Staff ID if available
                val prefs = context.getSharedPreferences("fcall_auth", Context.MODE_PRIVATE)
                val staffId = prefs.getString("sale_id", null)
                if (staffId != null) {
                    val data = JSONObject().apply {
                        put("staffId", staffId)
                    }
                    socket?.emit("register", data)
                }
            }

            socket?.on(Socket.EVENT_DISCONNECT) {
                Log.d(TAG, "Disconnected from Socket.IO Server")
            }

            // Listen to Customers Updated
            socket?.on("CUSTOMERS_UPDATED") { args ->
                Log.d(TAG, "Received CUSTOMERS_UPDATED event")
                val data = if (args.isNotEmpty()) args[0] as? JSONObject else null
                notifyListeners("CUSTOMERS_UPDATED", data)
            }

            socket?.connect()
        } catch (e: Exception) {
            Log.e(TAG, "Exception initializing Socket.IO: ${e.message}")
        }
    }

    fun disconnect() {
        socket?.disconnect()
        socket = null
    }

    fun addListener(event: String, callback: (JSONObject?) -> Unit) {
        if (!listeners.containsKey(event)) {
            listeners[event] = mutableListOf()
        }
        listeners[event]?.add(callback)
    }

    fun removeListener(event: String, callback: (JSONObject?) -> Unit) {
        listeners[event]?.remove(callback)
    }

    private fun notifyListeners(event: String, data: JSONObject?) {
        listeners[event]?.forEach { it.invoke(data) }
    }
}
