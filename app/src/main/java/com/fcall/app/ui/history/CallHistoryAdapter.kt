package com.fcall.app.ui.history

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.fcall.app.R
import com.fcall.app.core.AudioPlayerManager
import com.fcall.app.data.model.CallLog
import com.fcall.app.data.model.CallType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CallHistoryAdapter(
    private val onCallClick: (CallLog) -> Unit
) : ListAdapter<CallLog, CallHistoryAdapter.CallLogViewHolder>(CallLogDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CallLogViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_call_log, parent, false)
        return CallLogViewHolder(view)
    }

    override fun onBindViewHolder(holder: CallLogViewHolder, position: Int) {
        val callLog = getItem(position)
        holder.bind(callLog)
    }

    inner class CallLogViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivType: ImageView = itemView.findViewById(R.id.ivType)
        private val tvCustomerName: TextView = itemView.findViewById(R.id.tvCustomerName)
        private val tvPhoneNumber: TextView = itemView.findViewById(R.id.tvPhoneNumber)
        private val tvTime: TextView = itemView.findViewById(R.id.tvTime)
        private val tvDuration: TextView = itemView.findViewById(R.id.tvDuration)
        private val btnCall: LinearLayout = itemView.findViewById(R.id.btnCall)
        private val sbProgress: SeekBar = itemView.findViewById(R.id.sbProgress)
        
        // New Audio Player UI
        private val audioPlayerContainer: LinearLayout = itemView.findViewById(R.id.audioPlayerContainer)
        private val btnPlayPause: ImageView = itemView.findViewById(R.id.btnPlayPause)
        private val tvAudioTime: TextView = itemView.findViewById(R.id.tvAudioTime)

        fun bind(callLog: CallLog) {
            // Setup Call Button
            btnCall.visibility = View.VISIBLE
            btnCall.setOnClickListener { onCallClick(callLog) }

            // 1. Customer Info
            tvCustomerName.text = callLog.customerName.ifEmpty { "Khách hàng mới" }
            tvPhoneNumber.text = maskPhone(callLog.phoneMasked)
            
            // 2. Time
            val dateFormat = SimpleDateFormat("HH:mm, dd/MM", Locale.getDefault())
            tvTime.text = dateFormat.format(Date(callLog.startTime))

            // 3. Status & Type (Missed vs Answered)
            val isMissed = callLog.callType == CallType.MISSED || 
                           callLog.callType == CallType.REJECTED ||
                           (callLog.callType == CallType.INCOMING && callLog.duration == 0)
            
            if (isMissed) {
                ivType.setImageResource(android.R.drawable.sym_call_missed)
                ivType.imageTintList = ColorStateList.valueOf(Color.parseColor("#F44336"))
                tvCustomerName.setTextColor(Color.parseColor("#F44336"))
                tvDuration.text = " • Không nghe máy"
            } else {
                if (callLog.callType == CallType.INCOMING) {
                    ivType.setImageResource(android.R.drawable.sym_call_incoming)
                    ivType.imageTintList = ColorStateList.valueOf(Color.parseColor("#4CAF50"))
                } else {
                    ivType.setImageResource(android.R.drawable.sym_call_outgoing)
                    ivType.imageTintList = ColorStateList.valueOf(Color.parseColor("#2196F3"))
                }
                tvCustomerName.setTextColor(Color.parseColor("#212121"))
                tvDuration.text = if (callLog.duration > 0) {
                    " • " + formatDuration(callLog.duration)
                } else {
                    " • Khách không nghe"
                }
            }

            // Audio Player Logic
            val recordingPath = callLog.recordingPath
            
            // Logic: Only show player if path exists AND call was actually connected (duration > 0)
            val isValidRecording = !recordingPath.isNullOrEmpty() && 
                                   callLog.duration > 0 && 
                                   callLog.callType != com.fcall.app.data.model.CallType.MISSED && 
                                   callLog.callType != com.fcall.app.data.model.CallType.REJECTED

            if (isValidRecording) {
                audioPlayerContainer.visibility = View.VISIBLE
                
                // Set current state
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
        }

        private fun maskPhone(phone: String?): String {
            if (phone.isNullOrEmpty()) return "Unknown"
            if (phone.contains("*")) return phone
            if (phone.length > 6) {
                return phone.substring(0, phone.length - 4) + "****"
            }
            return phone
        }

        private fun formatDuration(seconds: Int): String {
            val m = seconds / 60
            val s = seconds % 60
            return if (m > 0) "${m}p ${s}s" else "${s}s"
        }
    }

    class CallLogDiffCallback : DiffUtil.ItemCallback<CallLog>() {
        override fun areItemsTheSame(oldItem: CallLog, newItem: CallLog): Boolean {
            return oldItem.id == newItem.id
        }
        override fun areContentsTheSame(oldItem: CallLog, newItem: CallLog): Boolean {
            return oldItem == newItem
        }
    }
}

