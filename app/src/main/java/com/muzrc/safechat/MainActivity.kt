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
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.muzrc.safechat.data.ChatHistoryManager
import com.muzrc.safechat.data.ChatPrefs
import com.muzrc.safechat.data.GeminiApiClient
import com.muzrc.safechat.data.GeminiResult
import com.muzrc.safechat.model.ChatMessage
import com.muzrc.safechat.safety.FilterResult
import com.muzrc.safechat.safety.KidPromptConfig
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
    private lateinit var sidebarContainer: LinearLayout
    private lateinit var sidebarDivider: View
    private lateinit var tvSidebarHeader: TextView
    private lateinit var btnPersonaCikgu: TextView
    private lateinit var btnPersonaCerita: TextView
    private lateinit var btnPersonaEnglish: TextView
    private lateinit var btnPersonaAdab: TextView
    private lateinit var tvActivePersonaInfo: TextView

    private lateinit var topBar: LinearLayout
    private lateinit var btnToggleSidebar: TextView
    private lateinit var inputBar: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitleMode: TextView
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
    private var isSidebarOpen: Boolean = true

    private var titleTapCount = 0
    private var firstTapTime = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = ChatPrefs(this)
        val currentLocales = AppCompatDelegate.getApplicationLocales()
        if (currentLocales.isEmpty) {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(prefs.appLanguage)
            )
        }

        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        historyManager = ChatHistoryManager(prefs)
        safetyFilter = SafetyFilter(prefs)

        // Lalai: terbuka di tablet (sw600dp), tertutup di telefon kecil
        val isTablet = resources.configuration.smallestScreenWidthDp >= 600
        isSidebarOpen = isTablet

        bindViews()
        setupRecyclerView()
        setupListeners()
        updateSidebarVisibility()
        applyTheme(prefs.isDarkTheme)
        updatePersonaUi()

        currentSessionId = historyManager.getOrCreateCurrentSessionId()
        loadSessionMessages()
    }

    override fun onResume() {
        super.onResume()
        applyTheme(prefs.isDarkTheme)
        updatePersonaUi()
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        sidebarContainer = findViewById(R.id.sidebarContainer)
        sidebarDivider = findViewById(R.id.sidebarDivider)
        tvSidebarHeader = findViewById(R.id.tvSidebarHeader)
        btnPersonaCikgu = findViewById(R.id.btnPersonaCikgu)
        btnPersonaCerita = findViewById(R.id.btnPersonaCerita)
        btnPersonaEnglish = findViewById(R.id.btnPersonaEnglish)
        btnPersonaAdab = findViewById(R.id.btnPersonaAdab)
        tvActivePersonaInfo = findViewById(R.id.tvActivePersonaInfo)

        topBar = findViewById(R.id.topBar)
        btnToggleSidebar = findViewById(R.id.btnToggleSidebar)
        inputBar = findViewById(R.id.inputBar)
        tvTitle = findViewById(R.id.tvTitle)
        tvSubtitleMode = findViewById(R.id.tvSubtitleMode)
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
        btnToggleSidebar.setOnClickListener {
            isSidebarOpen = !isSidebarOpen
            updateSidebarVisibility()
        }

        btnPersonaCikgu.setOnClickListener { selectPersona("cikgu") }
        btnPersonaCerita.setOnClickListener { selectPersona("cerita") }
        btnPersonaEnglish.setOnClickListener { selectPersona("english") }
        btnPersonaAdab.setOnClickListener { selectPersona("adab") }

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

    private fun selectPersona(personaId: String) {
        prefs.selectedPersonaId = personaId
        updatePersonaUi()
        val persona = KidPromptConfig.getPersonaById(personaId)
        val personaTitle = getString(persona.titleRes)
        Toast.makeText(
            this,
            getString(R.string.persona_changed_toast, personaTitle),
            Toast.LENGTH_SHORT
        ).show()

        // Di telefon kecil, tutup sidebar automatik supaya ruang chat luas
        if (resources.configuration.smallestScreenWidthDp < 600) {
            isSidebarOpen = false
            updateSidebarVisibility()
        }
    }

    private fun updateSidebarVisibility() {
        val vis = if (isSidebarOpen) View.VISIBLE else View.GONE
        sidebarContainer.visibility = vis
        sidebarDivider.visibility = vis
    }

    private fun updatePersonaUi() {
        val selectedId = prefs.selectedPersonaId
        val persona = KidPromptConfig.getPersonaById(selectedId)
        val personaTitle = getString(persona.titleRes)
        val personaSub = getString(persona.subtitleRes)
        tvSubtitleMode.text = getString(R.string.mode_active_label, personaTitle)
        tvActivePersonaInfo.text = getString(R.string.persona_info_footer, personaSub)

        val isDark = prefs.isDarkTheme
        val inactiveBg = if (isDark) R.drawable.bg_chip_dark else R.drawable.bg_chip_light
        val inactiveText = ContextCompat.getColor(
            this,
            if (isDark) R.color.dark_text_primary else R.color.light_text_primary
        )
        val activeText = ContextCompat.getColor(this, R.color.white)

        val pairs = listOf(
            "cikgu" to btnPersonaCikgu,
            "cerita" to btnPersonaCerita,
            "english" to btnPersonaEnglish,
            "adab" to btnPersonaAdab
        )
        for ((id, view) in pairs) {
            if (id == selectedId) {
                view.setBackgroundResource(R.drawable.bg_button_accent)
                view.setTextColor(activeText)
            } else {
                view.setBackgroundResource(inactiveBg)
                view.setTextColor(inactiveText)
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
        val personaId = prefs.selectedPersonaId
        val activeLang = getActiveLanguageTag()
        executor.execute {
            val result = apiClient.sendMessage(key, snapshot, personaId, activeLang)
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

    private fun getActiveLanguageTag(): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (!locales.isEmpty) {
            val tag = locales.toLanguageTags()
            if (tag.startsWith("en")) return "en"
            if (tag.startsWith("ms")) return "ms"
        }
        return prefs.appLanguage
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
        sidebarContainer.setBackgroundColor(surface)
        tvSidebarHeader.setTextColor(textPrimary)
        tvActivePersonaInfo.setTextColor(textSecondary)
        topBar.setBackgroundColor(surface)
        btnToggleSidebar.setTextColor(textPrimary)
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

        updatePersonaUi()
        adapter.setTheme(isDark)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
