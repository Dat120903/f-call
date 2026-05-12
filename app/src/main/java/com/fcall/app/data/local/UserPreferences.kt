package com.fcall.app.data.local

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

class UserPreferences(
    private val context: Context
) {
    private val prefs: SharedPreferences = context.getSharedPreferences("fcall_auth", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_TOKEN = "token"
        private const val KEY_STAFF_ID = "sale_id"
        private const val KEY_STAFF_NAME = "full_name"
    }

    fun getToken(): String? {
        return prefs.getString(KEY_TOKEN, null)
    }

    fun saveToken(token: String) {
        prefs.edit().putString(KEY_TOKEN, token).apply()
    }

    fun getStaffId(): String? {
        val saleId = prefs.getString(KEY_STAFF_ID, null)
        if (!saleId.isNullOrEmpty()) return saleId
        // Fallback for older logins
        return prefs.getString("staff_id", null)
    }

    fun saveStaffId(id: String) {
        prefs.edit().putString(KEY_STAFF_ID, id).apply()
    }
    
    fun getStaffName(): String? {
        return prefs.getString(KEY_STAFF_NAME, null)
    }
    
    fun saveStaffName(name: String) {
        prefs.edit().putString(KEY_STAFF_NAME, name).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
