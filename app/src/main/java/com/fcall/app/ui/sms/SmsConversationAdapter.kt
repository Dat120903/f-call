package com.fcall.app.ui.sms

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.fcall.app.R
import com.fcall.app.data.model.SmsMessage
import com.fcall.app.databinding.ItemSmsConversationBinding
import java.text.SimpleDateFormat
import java.util.*

class SmsConversationAdapter(
    private val onClick: (SmsMessage) -> Unit
) : ListAdapter<SmsMessage, SmsConversationAdapter.ViewHolder>(DiffCallback()) {

    private var onLongClick: ((SmsMessage) -> Boolean)? = null
    
    fun setOnLongClickListener(listener: (SmsMessage) -> Boolean) {
        onLongClick = listener
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSmsConversationBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemSmsConversationBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(msg: SmsMessage) {
            binding.tvName.text = msg.customerName ?: msg.phoneMasked
            binding.tvLastMessage.text = msg.body
            binding.tvTime.text = SimpleDateFormat("HH:mm dd/MM", Locale.getDefault()).format(Date(msg.timestamp))
            
            // Unread indicator - show dot and bold text for unread incoming messages
            val isUnread = msg.isIncoming && !msg.isRead
            binding.vUnreadDot.visibility = if (isUnread) View.VISIBLE else View.GONE
            binding.tvName.setTypeface(null, if (isUnread) Typeface.BOLD else Typeface.NORMAL)
            binding.tvLastMessage.setTypeface(null, if (isUnread) Typeface.BOLD else Typeface.NORMAL)
            
            binding.root.setOnClickListener { onClick(msg) }
            binding.root.setOnLongClickListener { 
                onLongClick?.invoke(msg) ?: false 
            }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<SmsMessage>() {
        override fun areItemsTheSame(oldItem: SmsMessage, newItem: SmsMessage) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: SmsMessage, newItem: SmsMessage) = oldItem == newItem
    }
}
