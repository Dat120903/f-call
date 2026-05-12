package com.fcall.app.ui.detail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.fcall.app.R
import com.fcall.app.core.AudioPlayerManager
import com.fcall.app.data.model.CallLog
import com.fcall.app.data.model.CallType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CallLogAdapter(
    private var logs: List<CallLog> = emptyList()
) : RecyclerView.Adapter<CallLogAdapter.CallLogViewHolder>() {

    fun updateData(newLogs: List<CallLog>) {
        logs = newLogs
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CallLogViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_call_log, parent, false)
        return CallLogViewHolder(view)
    }

    override fun onBindViewHolder(holder: CallLogViewHolder, position: Int) {
        holder.bind(logs[position])
    }

    override fun getItemCount(): Int = logs.size

    inner class CallLogViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivType: ImageView = itemView.findViewById(R.id.ivType)
        private val tvTime: TextView = itemView.findViewById(R.id.tvTime)
        private val tvDuration: TextView = itemView.findViewById(R.id.tvDuration)
        private val sbProgress: SeekBar = itemView.findViewById(R.id.sbProgress)
        
        // New Audio Player UI
        private val audioPlayerContainer: LinearLayout = itemView.findViewById(R.id.audioPlayerContainer)
        private val btnPlayPause: ImageView = itemView.findViewById(R.id.btnPlayPause)
        private val tvAudioTime: TextView = itemView.findViewById(R.id.tvAudioTime)

        fun bind(log: CallLog) {
            // Time
            val sdf = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
            tvTime.text = sdf.format(Date(log.startTime))

            // Duration
            val minutes = log.duration / 60
            val seconds = log.duration % 60
            tvDuration.text = if (log.duration > 0) "${minutes}p ${seconds}s" else "Chưa nghe máy"

            // Icon
            when (log.callType) {
                CallType.INCOMING -> {
                     if (log.status == com.fcall.app.data.model.CallStatus.MISSED || log.status == com.fcall.app.data.model.CallStatus.REJECTED || log.duration == 0) {
                        ivType.setImageResource(android.R.drawable.sym_call_missed)
                        ivType.setColorFilter(android.graphics.Color.parseColor("#F44336"))
                    } else {
                        ivType.setImageResource(android.R.drawable.sym_call_incoming)
                        ivType.setColorFilter(android.graphics.Color.parseColor("#2196F3"))
                    }
                }
                CallType.OUTGOING -> {
                    ivType.setImageResource(android.R.drawable.sym_call_outgoing)
                    ivType.setColorFilter(android.graphics.Color.parseColor("#4CAF50"))
                }
                CallType.MISSED, CallType.REJECTED -> {
                    ivType.setImageResource(android.R.drawable.sym_call_missed)
                    ivType.setColorFilter(android.graphics.Color.parseColor("#F44336"))
                }
            }

            // Audio Player Logic
            val recordingPath = log.recordingPath
            
            // Logic: Only show player if path exists AND call was actually connected (duration > 0)
            // Also explicitly exclude MISSED/REJECTED types just in case
            val isValidRecording = !recordingPath.isNullOrEmpty() && 
                                   log.duration > 0 && 
                                   log.callType != CallType.MISSED && 
                                   log.callType != CallType.REJECTED

            if (isValidRecording) {
                audioPlayerContainer.visibility = View.VISIBLE
                
                // Set current state based on if this file is playing
                if (AudioPlayerManager.isPlayingFile(recordingPath!!)) {
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
                    tvAudioTime.visibility = View.VISIBLE
                    sbProgress.visibility = View.VISIBLE
                } else {
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
                    tvAudioTime.visibility = View.GONE
                    sbProgress.visibility = View.GONE
                }
                
                btnPlayPause.setOnClickListener {
                    val file = java.io.File(recordingPath)
                    if (!file.exists()) {
                         android.widget.Toast.makeText(itemView.context, "❌ File không tồn tại: $recordingPath", android.widget.Toast.LENGTH_LONG).show()
                         return@setOnClickListener
                    }
                    AudioPlayerManager.togglePlayPause(recordingPath, btnPlayPause, sbProgress, tvAudioTime)
                }
            } else {
                audioPlayerContainer.visibility = View.GONE
            }
            
            // Disable Call Button in Detail View
            itemView.findViewById<View>(R.id.btnCall)?.visibility = View.GONE
        }
    }
}
