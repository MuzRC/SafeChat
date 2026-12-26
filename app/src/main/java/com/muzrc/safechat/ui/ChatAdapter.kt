package com.muzrc.safechat.ui

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.muzrc.safechat.R
import com.muzrc.safechat.model.ChatMessage

class ChatAdapter(
    private var isDarkTheme: Boolean
) : RecyclerView.Adapter<ChatAdapter.MessageViewHolder>() {

    private val items = mutableListOf<ChatMessage>()

    fun submitList(newItems: List<ChatMessage>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun setTheme(dark: Boolean) {
        isDarkTheme = dark
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chat_message, parent, false)
        return MessageViewHolder(view)
    }

    override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
        holder.bind(items[position], isDarkTheme)
    }

    override fun getItemCount(): Int = items.size

    class MessageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val root: LinearLayout = itemView.findViewById(R.id.messageRoot)
        private val tvMessage: TextView = itemView.findViewById(R.id.tvMessage)

        fun bind(item: ChatMessage, isDark: Boolean) {
            val ctx = itemView.context
            tvMessage.text = item.text
            if (item.role == "user") {
                root.gravity = Gravity.END
                tvMessage.setBackgroundResource(R.drawable.bg_bubble_user)
                tvMessage.setTextColor(ContextCompat.getColor(ctx, R.color.white))
            } else {
                root.gravity = Gravity.START
                tvMessage.setBackgroundResource(
                    if (isDark) R.drawable.bg_bubble_ai_dark else R.drawable.bg_bubble_ai_light
                )
                tvMessage.setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (isDark) R.color.dark_text_primary else R.color.light_text_primary
                    )
                )
            }
        }
    }
}
