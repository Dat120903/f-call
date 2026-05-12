package com.fcall.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.fcall.app.R
import com.fcall.app.data.model.Customer

class CustomerAdapter(
    private var customers: List<Customer> = emptyList(),
    private val onCallClick: (Customer) -> Unit,
    private val onSmsClick: (Customer) -> Unit,
    private val onItemClick: (Customer) -> Unit
) : RecyclerView.Adapter<CustomerAdapter.CustomerViewHolder>() {

    fun updateData(newCustomers: List<Customer>) {
        customers = newCustomers
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CustomerViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_customer, parent, false)
        return CustomerViewHolder(view)
    }

    override fun onBindViewHolder(holder: CustomerViewHolder, position: Int) {
        holder.bind(customers[position])
    }

    override fun getItemCount(): Int = customers.size

    inner class CustomerViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvName: TextView = itemView.findViewById(R.id.tvName)
        private val tvPhone: TextView = itemView.findViewById(R.id.tvPhone)
        private val tvStatus: TextView = itemView.findViewById(R.id.tvStatus)
        private val tvDescription: TextView = itemView.findViewById(R.id.tvDescription)
        private val btnCall: Button = itemView.findViewById(R.id.btnCall)
        private val btnSms: Button = itemView.findViewById(R.id.btnSms)

        fun bind(customer: Customer) {
            tvName.text = customer.name
            
            // MASKING: Hide valid last 4 digits
            val raw = customer.phoneMasked ?: ""
            val masked = if (raw.length > 4) {
                "${raw.dropLast(4)}****"
            } else {
                "****"
            }
            tvPhone.text = masked
            
            // Status Logic
            val (statusText, colorHex) = when (customer.status) {
                com.fcall.app.data.model.CustomerStatus.NEW -> "Mới" to "#2196F3"
                com.fcall.app.data.model.CustomerStatus.CALLBACK -> "Hẹn gọi lại" to "#FF9800"
                com.fcall.app.data.model.CustomerStatus.CLOSED -> "Chốt đơn" to "#4CAF50"
                com.fcall.app.data.model.CustomerStatus.REJECTED -> "Từ chối" to "#F44336"
                com.fcall.app.data.model.CustomerStatus.WRONG_NUMBER -> "Sai số" to "#795548"
                com.fcall.app.data.model.CustomerStatus.NO_ANSWER -> "Không nghe" to "#9E9E9E"
                com.fcall.app.data.model.CustomerStatus.INTERESTED -> "Quan tâm" to "#03A9F4"
                com.fcall.app.data.model.CustomerStatus.CONTACTED -> "Đã liên hệ" to "#3F51B5"
                com.fcall.app.data.model.CustomerStatus.BAD -> "Sai số/Spam" to "#607D8B"
            }
            
            tvStatus.text = statusText
            tvStatus.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor(colorHex))
            
            tvDescription.text = customer.description ?: "Không có ghi chú"

            btnCall.setOnClickListener { onCallClick(customer) }
            btnSms.setOnClickListener { onSmsClick(customer) }
            itemView.setOnClickListener { onItemClick(customer) }
        }
    }
}
