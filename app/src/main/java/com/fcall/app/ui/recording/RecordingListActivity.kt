package com.fcall.app.ui.recording

import android.media.MediaPlayer
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.fcall.app.databinding.ActivityRecordingListBinding
import com.fcall.app.databinding.ItemRecordingBinding
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@AndroidEntryPoint
class RecordingListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecordingListBinding
    private val recordingAdapter = RecordingAdapter()
    private var mediaPlayer: MediaPlayer? = null
    
    // Playback state
    private var currentPlayingPosition = -1
    private var isPlaying = false
    private var progressHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var progressRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecordingListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // Setup Toolbar
        binding.toolbar.setNavigationOnClickListener { finish() }

        // Test Record Button
        binding.btnTestRecord.setOnClickListener {
            testCallRecording()
        }

        setupRecyclerView()
        loadRecordings()
    }

    private fun testCallRecording() {
        Toast.makeText(this, "Đang thử ghi âm 5s...", Toast.LENGTH_SHORT).show()
        binding.btnTestRecord.isEnabled = false
        
        // Start Service
        val intent = android.content.Intent(this, com.fcall.app.service.CallRecordingService::class.java).apply {
            action = com.fcall.app.service.CallRecordingService.ACTION_START
            putExtra(com.fcall.app.service.CallRecordingService.EXTRA_CUSTOMER_ID, "test_customer")
            putExtra(com.fcall.app.service.CallRecordingService.EXTRA_CUSTOMER_NAME, "Test Recording")
        }
        startService(intent)
        
        // Stop after 5s
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            val stopIntent = android.content.Intent(this, com.fcall.app.service.CallRecordingService::class.java).apply {
                action = com.fcall.app.service.CallRecordingService.ACTION_STOP
            }
            startService(stopIntent)
            
            Toast.makeText(this, "Đã ghi âm xong!", Toast.LENGTH_SHORT).show()
            binding.btnTestRecord.isEnabled = true
            
            // Reload list
            loadRecordings()
        }, 5000)
    }

    private fun setupRecyclerView() {
        binding.recyclerView.apply {
            layoutManager = LinearLayoutManager(this@RecordingListActivity)
            adapter = recordingAdapter
        }
    }

    private fun loadRecordings() {
        val baseDir = Environment.getExternalStorageDirectory()
        val recordDir = File(baseDir, "F-call/record")
        val files = mutableListOf<File>()
        
        if (recordDir.exists()) {
            recordDir.walkTopDown().forEach { file ->
                if (file.isFile && (file.extension == "m4a" || file.extension == "mp3" || file.extension == "wav" || file.extension == "3gp")) {
                    files.add(file)
                }
            }
        }
        files.sortByDescending { it.lastModified() }
        recordingAdapter.submitList(files)
        binding.tvEmpty.visibility = if (files.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    override fun onDestroy() {
        super.onDestroy()
        stopPlaying()
    }

    private fun stopPlaying() {
        mediaPlayer?.release()
        mediaPlayer = null
        isPlaying = false
        stopProgressUpdate()
        
        // Notify adapter to reset UI of the previous item
        if (currentPlayingPosition != -1) {
            val oldPos = currentPlayingPosition
            currentPlayingPosition = -1
            recordingAdapter.notifyItemChanged(oldPos)
        }
    }

    private fun onPlayClicked(file: File, position: Int) {
        if (position == currentPlayingPosition && isPlaying) {
            // Already playing this file -> Stop/Pause
            stopPlaying()
        } else {
            // New file or stopped
            if (currentPlayingPosition != -1) {
                stopPlaying() // Reset old one
            }
            startPlaying(file, position)
        }
    }

    private fun startPlaying(file: File, position: Int) {
        try {
            volumeControlStream = android.media.AudioManager.STREAM_MUSIC
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(file.absolutePath)
                setVolume(1.0f, 1.0f)
                
                // Audio Booster (LoudnessEnhancer)
                try {
                    val enhancer = android.media.audiofx.LoudnessEnhancer(audioSessionId)
                    enhancer.setTargetGain(1500) // Boost 15dB
                    enhancer.enabled = true
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                
                setOnPreparedListener { mp ->
                    mp.start()
                    this@RecordingListActivity.isPlaying = true
                    currentPlayingPosition = position
                    // Refresh this item to show Pause icon and Duration
                    recordingAdapter.notifyItemChanged(position)
                    startProgressUpdate()
                }
                setOnCompletionListener { 
                    stopPlaying() 
                    Toast.makeText(this@RecordingListActivity, "Đã phát xong", Toast.LENGTH_SHORT).show()
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startProgressUpdate() {
        progressRunnable = object : Runnable {
            override fun run() {
                mediaPlayer?.let { mp ->
                    try {
                        if (mp.isPlaying) {
                            // Update UI only for the currently visible playing item
                            val holder = binding.recyclerView.findViewHolderForAdapterPosition(currentPlayingPosition)
                            if (holder is RecordingAdapter.ViewHolder) {
                                holder.updateProgress(mp.currentPosition, mp.duration)
                            }
                            progressHandler.postDelayed(this, 500) // Update every 0.5s
                        }
                    } catch (e: Exception) { e.printStackTrace() }
                }
            }
        }
        progressHandler.post(progressRunnable!!)
    }

    private fun stopProgressUpdate() {
        progressRunnable?.let { progressHandler.removeCallbacks(it) }
    }

    inner class RecordingAdapter : RecyclerView.Adapter<RecordingAdapter.ViewHolder>() {
        private var list = listOf<File>()

        fun submitList(newList: List<File>) {
            list = newList
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(ItemRecordingBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(list[position], position)
        }

        override fun getItemCount() = list.size

        inner class ViewHolder(private val binding: ItemRecordingBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(file: File, position: Int) {
                binding.tvName.text = file.name
                binding.tvSize.text = "${file.length() / 1024} KB"
                binding.tvDate.text = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
                
                // State checking
                if (position == currentPlayingPosition && isPlaying) {
                    binding.btnPlay.setImageResource(android.R.drawable.ic_media_pause) // Pause icon
                    binding.tvDuration.visibility = android.view.View.VISIBLE
                    // Initial or current value
                    binding.tvDuration.text = "Đang tải..."
                } else {
                    binding.btnPlay.setImageResource(android.R.drawable.ic_media_play) // Play icon
                    binding.tvDuration.visibility = android.view.View.GONE
                }

                binding.btnPlay.setOnClickListener {
                    onPlayClicked(file, position)
                }
            }

            fun updateProgress(current: Int, total: Int) {
                val currStr = formatTime(current)
                val totalStr = formatTime(total)
                binding.tvDuration.text = "$currStr / $totalStr"
                binding.tvDuration.visibility = android.view.View.VISIBLE
            }

            private fun formatTime(millis: Int): String {
                val seconds = millis / 1000
                val m = seconds / 60
                val s = seconds % 60
                return String.format(Locale.getDefault(), "%02d:%02d", m, s)
            }
        }
    }
}
