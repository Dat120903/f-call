package com.fcall.app.core

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * Native Call Recorder using MediaRecorder.
 * v2.0.1: Restored internal recording engine (PROPER setup).
 */
class SystemCallRecorder(private val context: Context) {

    companion object {
        private const val TAG = "SystemCallRecorder"
        private const val APP_RECORDING_DIR = "F-call/record"
    }

    private var mediaRecorder: MediaRecorder? = null
    private var isRecording = false
    private var currentFilePath: String? = null
    private var customerId: String? = null

    fun start(phoneNumber: String, customerId: String? = null): Boolean {
        if (isRecording) {
            Log.w(TAG, "Recording already in progress")
            return true
        }

        this.customerId = customerId
        val fileName = createFileName(phoneNumber)
        val file = File(getFileDir(customerId), fileName)
        currentFilePath = file.absolutePath

        // Ensure directory exists
        file.parentFile?.mkdirs()

        // Try sources in order of success probability on Samsung/Rooted
        val sources = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            listOf(
                MediaRecorder.AudioSource.VOICE_CALL,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.MIC
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.VOICE_CALL,
                MediaRecorder.AudioSource.MIC
            )
        }

        for (source in sources) {
            if (tryStartWithSource(source, currentFilePath!!)) {
                Log.i(TAG, "Started recording with source: $source")
                isRecording = true
                return true
            }
        }

        Log.e(TAG, "Failed to start recorder with any source")
        return false
    }

    private fun tryStartWithSource(source: Int, path: String): Boolean {
        var recorder: MediaRecorder? = null
        try {
            // Boost mic/call volume via AudioManager before recording
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            val maxVol = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_VOICE_CALL)
            audioManager.setStreamVolume(android.media.AudioManager.STREAM_VOICE_CALL, maxVol, 0)
            // Also set mode to IN_COMMUNICATION to improve near-end mic pickup
            audioManager.mode = android.media.AudioManager.MODE_IN_COMMUNICATION

            recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                MediaRecorder()
            }

            recorder.apply {
                setAudioSource(source)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                // Higher sample rate & bitrate = both ends captured more evenly
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setAudioChannels(2) // Stereo: left=far-end, right=near-end on some chips
                setOutputFile(path)
                prepare()
                start()
            }

            this.mediaRecorder = recorder
            Log.i(TAG, "Recording started: source=$source, 44100Hz, 128kbps, stereo")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Source $source failed: ${e.message}")
            recorder?.release()
            return false
        }
    }

    fun stop(): String? {
        if (!isRecording || mediaRecorder == null) {
            Log.w(TAG, "Stop called but not recording")
            return null
        }

        val resultPath = currentFilePath
        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping recorder", e)
        } finally {
            mediaRecorder = null
            isRecording = false
            currentFilePath = null
            customerId = null
        }

        Log.i(TAG, "Recording stopped: $resultPath")
        return resultPath
    }

    private fun getFileDir(customerId: String?): File {
        val baseDir = Environment.getExternalStorageDirectory()
        return File(baseDir, "$APP_RECORDING_DIR/${customerId ?: "unknown"}")
    }

    private fun createFileName(phoneNumber: String): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val cleanPhone = phoneNumber.replace("+", "").replace(" ", "")
        return "sys_rec_${cleanPhone}_$timestamp.m4a"
    }

    fun isRecording(): Boolean = isRecording
}
