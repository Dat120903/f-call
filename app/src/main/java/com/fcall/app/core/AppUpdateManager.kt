package com.fcall.app.core

import android.content.Context
import android.os.Build
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.fcall.app.BuildConfig
import dagger.hilt.android.qualifiers.ActivityContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject

class AppUpdateManager @Inject constructor(
    @ActivityContext private val context: Context
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .writeTimeout(5, TimeUnit.MINUTES)
        .build()
    private val VERSION_URL = "http://103.98.151.188:3002/version.json"
    private val BASE_URL = "http://103.98.151.188:3002"

    fun checkForUpdate(activity: AppCompatActivity, onNoUpdate: () -> Unit = {}, isSilent: Boolean = true) {
        @Suppress("DEPRECATION")
        GlobalScope.launch(Dispatchers.IO) {
            try {
                if (!isSilent) {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "Đang kiểm tra cập nhật...", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }

                val request = Request.Builder().url("$VERSION_URL?t=${System.currentTimeMillis()}").build()
                val response = client.newCall(request).execute()
                
                if (response.isSuccessful) {
                    val jsonStr = response.body?.string()
                    if (jsonStr != null) {
                        val json = JSONObject(jsonStr)
                        val serverVersionName = json.optString("version", "") 
                        val content = json.optString("content", "Đã có bản cập nhật mới.")
                        
                        // v2.0.8+: Try to read apkUrl first for root update, fallback to downloadUrl
                        val downloadUrl = json.optString("apkUrl", json.optString("downloadUrl", ""))
                        
                        val forceUpdate = json.optBoolean("forceUpdate", false)
                        val currentVersionName = BuildConfig.VERSION_NAME

                        if (isNewerVersion(serverVersionName, currentVersionName)) {
                            withContext(Dispatchers.Main) {
                                showUpdateDialog(activity, serverVersionName, content, downloadUrl, forceUpdate)
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                if (!isSilent) android.widget.Toast.makeText(context, "Bạn đang dùng bản mới nhất ($currentVersionName)", android.widget.Toast.LENGTH_SHORT).show()
                                onNoUpdate()
                            }
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        if (!isSilent) android.widget.Toast.makeText(context, "Lỗi Server: ${response.code}", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    android.util.Log.e("AppUpdateManager", "Update Check Failed: ${e.message}")
                    if (!isSilent) android.widget.Toast.makeText(context, "Update Error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                }
                e.printStackTrace()
            }
        }
    }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        if (latest == current) return false 
        fun sanitize(v: String) = v.split("-")[0].split("+")[0]
        try {
            val latestParts = sanitize(latest).split(".").map { it.toInt() }
            val currentParts = sanitize(current).split(".").map { it.toInt() }
            for (i in 0 until maxOf(latestParts.size, currentParts.size)) {
                val l = latestParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (l > c) return true
                if (l < c) return false
            }
        } catch (e: Exception) { return false }
        return false
    }

    private fun showUpdateDialog(
        activity: AppCompatActivity, 
        versionName: String, 
        content: String, 
        downloadUrl: String, 
        force: Boolean
    ) {
        val builder = AlertDialog.Builder(activity)
            .setTitle("📦 Cập nhật v$versionName (Mới)")
            .setMessage(content)
            .setPositiveButton("Tải về & Cài đặt") { _, _ ->
                downloadAndInstallDirect(downloadUrl, versionName)
            }
            .setCancelable(!force)

        if (!force) {
            builder.setNegativeButton("Để sau", null)
        }

        builder.show()
    }

    /**
     * Download APK using OkHttp directly to app's CACHE directory.
     * This completely bypasses Scoped Storage issues on Android 10+.
     * Then uses root (su) to copy to Magisk module and reboot.
     */
    private fun downloadAndInstallDirect(url: String, versionName: String) {
        @Suppress("DEPRECATION")
        GlobalScope.launch(Dispatchers.IO) {
            try {
                val fullUrl = if (url.startsWith("http")) url else "$BASE_URL$url"
                val tag = "AppUpdateManager"
                
                android.util.Log.i(tag, "Downloading APK from: $fullUrl")
                
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "⬇️ Đang tải FCall v$versionName...", android.widget.Toast.LENGTH_LONG).show()
                }

                // Download to app's cache directory (NO storage permission needed)
                val cacheFile = File(context.cacheDir, "update_fcall.apk")
                if (cacheFile.exists()) cacheFile.delete()

                val request = Request.Builder().url(fullUrl).build()
                val response = client.newCall(request).execute()
                
                if (!response.isSuccessful) {
                    android.util.Log.e(tag, "Download failed: HTTP ${response.code}")
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "❌ Tải thất bại: HTTP ${response.code}", android.widget.Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
                
                val body = response.body ?: run {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "❌ Server trả về rỗng", android.widget.Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }

                // Write to cache file
                val totalBytes = body.contentLength()
                android.util.Log.i(tag, "APK size: $totalBytes bytes")
                
                FileOutputStream(cacheFile).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(8192)
                        var bytesRead: Int
                        var totalRead = 0L
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            totalRead += bytesRead
                        }
                        output.flush()
                        android.util.Log.i(tag, "Download complete: $totalRead bytes written to ${cacheFile.absolutePath}")
                    }
                }

                // Verify file exists, matches expected size, and is at least 2MB (valid APK)
                val actualSize = cacheFile.length()
                val minValidApkSize = 2 * 1024 * 1024L // 2MB minimum for any real APK
                
                if (!cacheFile.exists() || actualSize < minValidApkSize) {
                    android.util.Log.e(tag, "Downloaded file is missing or too small: $actualSize bytes (expected: $totalBytes)")
                    cacheFile.delete() // Remove corrupt file
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "❌ File tải về bị lỗi ($actualSize bytes, cần ít nhất ${minValidApkSize / 1024 / 1024}MB)", android.widget.Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
                
                // Also verify against Content-Length if available
                if (totalBytes > 0 && actualSize < totalBytes) {
                    android.util.Log.e(tag, "Download incomplete: got $actualSize bytes, expected $totalBytes bytes")
                    cacheFile.delete()
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "❌ Tải chưa xong ($actualSize/$totalBytes bytes). Thử lại.", android.widget.Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
                
                android.util.Log.i(tag, "APK verified: ${cacheFile.absolutePath} (${cacheFile.length()} bytes)")
                
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "✅ Tải xong! Đang cài đặt & khởi động lại...", android.widget.Toast.LENGTH_LONG).show()
                }

                // Use root to copy APK to Magisk module and reboot
                val apkPath = cacheFile.absolutePath
                val commands = listOf(
                    "mkdir -p /data/adb/modules/fcall_system_app/system/priv-app/FCall",
                    "cp \"$apkPath\" /data/adb/modules/fcall_system_app/system/priv-app/FCall/FCall.apk",
                    "chmod 644 /data/adb/modules/fcall_system_app/system/priv-app/FCall/FCall.apk",
                    "reboot"
                )

                val success = executeRootCommands(commands)
                if (!success) {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "❌ Lỗi Root. Cấp quyền Magisk cho F-Call.", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                
            } catch (e: Exception) {
                android.util.Log.e("AppUpdateManager", "Download/Install failed", e)
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "❌ Lỗi: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun executeRootCommands(commands: List<String>): Boolean {
        return try {
            val fullCommand = commands.joinToString(" && ")
            android.util.Log.i("AppUpdateManager", "Executing root: $fullCommand")
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", fullCommand))
            process.waitFor()
            val exitCode = process.exitValue()
            android.util.Log.i("AppUpdateManager", "Root command exit code: $exitCode")
            exitCode == 0
        } catch (e: Exception) {
            android.util.Log.e("AppUpdateManager", "Root command failed", e)
            e.printStackTrace()
            false
        }
    }
}
