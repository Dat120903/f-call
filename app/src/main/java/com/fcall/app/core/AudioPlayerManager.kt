package com.fcall.app.core

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import java.io.File

/**
 * Singleton Audio Player Manager.
 * Manages playback state and UI updates across the app.
 */
object AudioPlayerManager {
    
    private const val TAG = "AudioPlayerManager"
    
    private var mediaPlayer: MediaPlayer? = null
    private var currentFilePath: String? = null
    private var isPlaying = false
    
    // UI References (weak - cleared on stop)
    private var currentPlayPauseIcon: ImageView? = null
    private var currentSeekBar: SeekBar? = null
    private var currentTimeText: TextView? = null
    
    private val handler = Handler(Looper.getMainLooper())
    private val updateRunnable = object : Runnable {
        override fun run() {
            updateProgress()
            if (isPlaying) {
                handler.postDelayed(this, 500)
            }
        }
    }
    
    /**
     * Toggle play/pause for a file.
     * If a different file is playing, stop it first.
     */
    fun togglePlayPause(
        filePath: String,
        playPauseIcon: ImageView,
        seekBar: SeekBar,
        timeText: TextView
    ) {
        if (currentFilePath == filePath && mediaPlayer != null) {
            // Same file - toggle play/pause
            if (isPlaying) {
                pause()
            } else {
                resume()
            }
        } else {
            // Different file or first play - start new
            stop()
            play(filePath, playPauseIcon, seekBar, timeText)
        }
    }
    
    private fun play(
        filePath: String,
        playPauseIcon: ImageView,
        seekBar: SeekBar,
        timeText: TextView
    ) {
        val file = File(filePath)
        if (!file.exists()) {
            Log.e(TAG, "File not found: $filePath")
            return
        }
        
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(filePath)
                setOnPreparedListener { mp ->
                    // Setup SeekBar
                    seekBar.max = mp.duration
                    seekBar.progress = 0
                    seekBar.visibility = View.VISIBLE
                    
                    // Setup time
                    timeText.text = "0:00 / ${formatTime(mp.duration)}"
                    timeText.visibility = View.VISIBLE
                    
                    // Start playing
                    mp.start()
                    this@AudioPlayerManager.isPlaying = true
                    this@AudioPlayerManager.currentFilePath = filePath
                    
                    // Update icon to pause
                    playPauseIcon.setImageResource(android.R.drawable.ic_media_pause)
                    
                    // Start progress updates
                    handler.post(updateRunnable)
                }
                setOnCompletionListener {
                    onPlaybackComplete()
                }
                prepareAsync()
            }
            
            // Store UI references
            currentPlayPauseIcon = playPauseIcon
            currentSeekBar = seekBar
            currentTimeText = timeText
            
            // Setup SeekBar listener
            seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        mediaPlayer?.seekTo(progress)
                        currentTimeText?.text = "${formatTime(progress)} / ${formatTime(mediaPlayer?.duration ?: 0)}"
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            
        } catch (e: Exception) {
            Log.e(TAG, "Error playing audio", e)
        }
    }
    
    private fun pause() {
        mediaPlayer?.pause()
        isPlaying = false
        currentPlayPauseIcon?.setImageResource(android.R.drawable.ic_media_play)
        handler.removeCallbacks(updateRunnable)
    }
    
    private fun resume() {
        mediaPlayer?.start()
        isPlaying = true
        currentPlayPauseIcon?.setImageResource(android.R.drawable.ic_media_pause)
        handler.post(updateRunnable)
    }
    
    fun stop() {
        handler.removeCallbacks(updateRunnable)
        
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
        
        // Reset UI to initial state
        currentPlayPauseIcon?.setImageResource(android.R.drawable.ic_media_play)
        currentSeekBar?.progress = 0
        currentSeekBar?.visibility = View.GONE
        currentTimeText?.visibility = View.GONE
        
        // Clear references
        currentPlayPauseIcon = null
        currentSeekBar = null
        currentTimeText = null
        currentFilePath = null
        isPlaying = false
    }
    
    private fun onPlaybackComplete() {
        isPlaying = false
        currentPlayPauseIcon?.setImageResource(android.R.drawable.ic_media_play)
        currentSeekBar?.progress = 0
        currentSeekBar?.visibility = View.GONE
        currentTimeText?.visibility = View.GONE
        handler.removeCallbacks(updateRunnable)
    }
    
    private fun updateProgress() {
        val mp = mediaPlayer ?: return
        val current = mp.currentPosition
        val total = mp.duration
        
        currentSeekBar?.progress = current
        currentTimeText?.text = "${formatTime(current)} / ${formatTime(total)}"
    }
    
    private fun formatTime(millis: Int): String {
        val totalSeconds = millis / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format("%d:%02d", minutes, seconds)
    }
    
    /**
     * Check if a specific file is currently playing.
     */
    fun isPlayingFile(filePath: String): Boolean {
        return currentFilePath == filePath && isPlaying
    }
    
    /**
     * Get current file path being played.
     */
    fun getCurrentFilePath(): String? = currentFilePath
}
