package com.muzrc.safechat

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.muzrc.safechat.data.ChatHistoryManager
import com.muzrc.safechat.data.ChatPrefs
import com.muzrc.safechat.data.GeminiApiClient
import com.muzrc.safechat.data.GeminiResult
import com.muzrc.safechat.model.ChatMessage
import com.muzrc.safechat.safety.FilterResult
import com.muzrc.safechat.safety.SafetyFilter
import com.muzrc.safechat.ui.ChatAdapter
import com.muzrc.safechat.ui.PinGateDialog
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: ChatPrefs
    private lateinit var historyManager: ChatHistoryManager
    private lateinit var safetyFilter: SafetyFilter
    private val apiClient = GeminiApiClient()
    private val executor = Executors.newSingleThreadExecutor()

    private lateinit var rootContainer: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var inputBar: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var btnNewChat: Button
    private lateinit var rvChat: RecyclerView
    private lateinit var emptyStateLayout: LinearLayout
    private lateinit var tvEmptyGreeting: TextView
    private lateinit var chipScience: TextView
    private lateinit var chipMath: TextView
    private lateinit var chipStory: TextView
    private lateinit var tvThinking: TextView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: Button

    private lateinit var adapter: ChatAdapter
    private var currentSessionId: String = ""
    private val currentMessages = mutableListOf<ChatMessage>()

    private var titleTapCount = 0
    private var firstTapTime = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = ChatPrefs(this)
        historyManager = ChatHistoryManager(prefs)
        safetyFilter = SafetyFilter(prefs)

        bindViews()
        setupRecyclerView()
        setupListeners()
        applyTheme(prefs.isDarkTheme)

        currentSessionId = historyManager.getOrCreateCurrentSessionId()
        loadSessionMessages()
    }

    override fun onResume() {
        super.onResume()
        applyTheme(prefs.isDarkTheme)
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        topBar = findViewById(R.id.topBar)
        inputBar = findViewById(R.id.inputBar)
        tvTitle = findViewById(R.id.tvTitle)
        btnNewChat = findViewById(R.id.btnNewChat)
        rvChat = findViewById(R.id.rvChat)
        emptyStateLayout = findViewById(R.id.emptyStateLayout)
        tvEmptyGreeting = findViewById(R.id.tvEmptyGreeting)
        chipScience = findViewById(R.id.chipScience)
        chipMath = findViewById(R.id.chipMath)
        chipStory = findViewById(R.id.chipStory)
        tvThinking = findViewById(R.id.tvThinking)
        etMessage = findViewById(R.id.etMessage)
        btnSend = findViewById(R.id.btnSend)
    }

    private fun setupRecyclerView() {
        adapter = ChatAdapter(prefs.isDarkTheme)
        rvChat.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        rvChat.adapter = adapter
    }

    private fun setupListeners() {
        // Pintu rahsia Ibu Bapa: ketuk tajuk 5 kali dalam 3 saat (tanpa petunjuk teks)
        tvTitle.setOnClickListener {
            val now = SystemClock.elapsedRealtime()
            if (now - firstTapTime > 3000L) {
                titleTapCount = 1
                firstTapTime = now
            } else {
                titleTapCount++
            }
            if (titleTapCount >= 5) {
                titleTapCount = 0
                firstTapTime = 0L
                PinGateDialog.show(this, prefs) {
                    startActivity(Intent(this, ParentActivity::class.java))
                }
            }
        }

        btnNewChat.setOnClickListener {
            currentSessionId = historyManager.startNewSession()
            currentMessages.clear()
            refreshUi()
        }

        chipScience.setOnClickListener { handleSend(getString(R.string.chip_science)) }
        chipMath.setOnClickListener { handleSend(getString(R.string.chip_math)) }
        chipStory.setOnClickListener { handleSend(getString(R.string.chip_story)) }

        btnSend.setOnClickListener {
            val text = etMessage.text.toString().trim()
            if (text.isNotEmpty()) {
                etMessage.setText("")
                handleSend(text)
            }
        }

        etMessage.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                btnSend.performClick()
                true
            } else {
                false
            }
        }
    }

    private fun loadSessionMessages() {
        currentMessages.clear()
        currentMessages.addAll(historyManager.getMessagesForSession(currentSessionId))
        refreshUi()
    }

    private fun refreshUi() {
        adapter.submitList(currentMessages.toList())
        emptyStateLayout.visibility = if (currentMessages.isEmpty()) View.VISIBLE else View.GONE
        if (currentMessages.isNotEmpty()) {
            rvChat.scrollToPosition(currentMessages.size - 1)
        }
    }

    private fun handleSend(text: String) {
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            sessionId = currentSessionId,
            role = "user",
            text = text,
            timestamp = System.currentTimeMillis()
        )
        addAndSaveMessage(userMsg)

        when (val filterResult = safetyFilter.checkInput(text)) {
            is FilterResult.BlockedPii -> {
                val warn = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = currentSessionId,
                    role = "model",
                    text = getString(R.string.msg_blocked_pii),
                    timestamp = System.currentTimeMillis(),
                    blockedReason = filterResult.category
                )
                addAndSaveMessage(warn)
                return
            }
            is FilterResult.BlockedSafety -> {
                val warn = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = currentSessionId,
                    role = "model",
                    text = getString(R.string.msg_blocked_safety),
                    timestamp = System.currentTimeMillis(),
                    blockedReason = filterResult.category
                )
                addAndSaveMessage(warn)
                return
            }
            FilterResult.Allowed -> Unit
        }

        val key = prefs.apiKey
        if (key.isBlank()) {
            val noKeyMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                sessionId = currentSessionId,
                role = "model",
                text = getString(R.string.msg_no_api_key),
                timestamp = System.currentTimeMillis()
            )
            addAndSaveMessage(noKeyMsg)
            return
        }

        setLoading(true)
        val snapshot = currentMessages.toList()
        executor.execute {
            val result = apiClient.sendMessage(key, snapshot)
            runOnUiThread {
                setLoading(false)
                val replyText = when (result) {
                    is GeminiResult.Success -> result.text
                    GeminiResult.BlockedBySafety -> getString(R.string.msg_blocked_safety)
                    GeminiResult.Error -> getString(R.string.msg_network_error)
                }
                val aiMsg = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = currentSessionId,
                    role = "model",
                    text = replyText,
                    timestamp = System.currentTimeMillis(),
                    blockedReason = if (result is GeminiResult.BlockedBySafety) "api_safety" else null
                )
                addAndSaveMessage(aiMsg)
            }
        }
    }

    private fun addAndSaveMessage(msg: ChatMessage) {
        currentMessages.add(msg)
        historyManager.appendMessage(msg)
        refreshUi()
    }

    private fun setLoading(loading: Boolean) {
        tvThinking.visibility = if (loading) View.VISIBLE else View.GONE
        btnSend.isEnabled = !loading
        btnNewChat.isEnabled = !loading
    }

    private fun applyTheme(isDark: Boolean) {
        val bg = ContextCompat.getColor(this, if (isDark) R.color.dark_bg else R.color.light_bg)
        val surface = ContextCompat.getColor(this, if (isDark) R.color.dark_surface else R.color.light_surface)
        val textPrimary = ContextCompat.getColor(this, if (isDark) R.color.dark_text_primary else R.color.light_text_primary)
        val textSecondary = ContextCompat.getColor(this, if (isDark) R.color.dark_text_secondary else R.color.light_text_secondary)

        rootContainer.setBackgroundColor(bg)
        topBar.setBackgroundColor(surface)
        inputBar.setBackgroundColor(surface)
        tvTitle.setTextColor(textPrimary)
        tvEmptyGreeting.setTextColor(textSecondary)
        etMessage.setTextColor(textPrimary)
        etMessage.setHintTextColor(textSecondary)
        etMessage.setBackgroundResource(if (isDark) R.drawable.bg_input_dark else R.drawable.bg_input_light)

        val chipBg = if (isDark) R.drawable.bg_chip_dark else R.drawable.bg_chip_light
        chipScience.setBackgroundResource(chipBg)
        chipMath.setBackgroundResource(chipBg)
        chipStory.setBackgroundResource(chipBg)
        chipScience.setTextColor(textPrimary)
        chipMath.setTextColor(textPrimary)
        chipStory.setTextColor(textPrimary)

        adapter.setTheme(isDark)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
