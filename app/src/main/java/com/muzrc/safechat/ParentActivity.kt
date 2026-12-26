package com.muzrc.safechat

import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.muzrc.safechat.data.ChatHistoryManager
import com.muzrc.safechat.data.ChatPrefs
import com.muzrc.safechat.ui.PinGateDialog
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ParentActivity : AppCompatActivity() {

    private lateinit var prefs: ChatPrefs
    private lateinit var historyManager: ChatHistoryManager

    private lateinit var btnBack: Button
    private lateinit var tvApiStatus: TextView
    private lateinit var etApiKey: EditText
    private lateinit var btnSaveApiKey: Button
    private lateinit var btnClearApiKey: Button
    private lateinit var tvFilterStatus: TextView
    private lateinit var btnImportFilter: Button
    private lateinit var btnExportFilter: Button
    private lateinit var switchDarkTheme: Switch
    private lateinit var btnChangePin: Button
    private lateinit var tvHistoryCount: TextView
    private lateinit var tvHistoryLog: TextView

    private val importFilterLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            readAndSaveFilterFile(uri)
        }
    }

    private val exportFilterLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            exportFilterFile(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_parent)

        prefs = ChatPrefs(this)
        historyManager = ChatHistoryManager(prefs)

        bindViews()
        setupListeners()
        refreshStatus()
        loadHistoryLog()
    }

    private fun bindViews() {
        btnBack = findViewById(R.id.btnBack)
        tvApiStatus = findViewById(R.id.tvApiStatus)
        etApiKey = findViewById(R.id.etApiKey)
        btnSaveApiKey = findViewById(R.id.btnSaveApiKey)
        btnClearApiKey = findViewById(R.id.btnClearApiKey)
        tvFilterStatus = findViewById(R.id.tvFilterStatus)
        btnImportFilter = findViewById(R.id.btnImportFilter)
        btnExportFilter = findViewById(R.id.btnExportFilter)
        switchDarkTheme = findViewById(R.id.switchDarkTheme)
        btnChangePin = findViewById(R.id.btnChangePin)
        tvHistoryCount = findViewById(R.id.tvHistoryCount)
        tvHistoryLog = findViewById(R.id.tvHistoryLog)
    }

    private fun setupListeners() {
        btnBack.setOnClickListener { finish() }

        btnSaveApiKey.setOnClickListener {
            val key = etApiKey.text.toString().trim()
            if (key.isEmpty()) {
                Toast.makeText(this, getString(R.string.parent_api_empty_toast), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.apiKey = key
            etApiKey.setText("")
            refreshStatus()
            Toast.makeText(this, getString(R.string.parent_api_saved_toast), Toast.LENGTH_SHORT).show()
        }

        btnClearApiKey.setOnClickListener {
            prefs.apiKey = ""
            refreshStatus()
            Toast.makeText(this, getString(R.string.parent_api_cleared_toast), Toast.LENGTH_SHORT).show()
        }

        btnImportFilter.setOnClickListener {
            importFilterLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }

        btnExportFilter.setOnClickListener {
            exportFilterLauncher.launch("safechat_penapis.json")
        }

        switchDarkTheme.isChecked = prefs.isDarkTheme
        switchDarkTheme.setOnCheckedChangeListener { _, isChecked ->
            prefs.isDarkTheme = isChecked
        }

        btnChangePin.setOnClickListener {
            PinGateDialog.show(this, prefs, forceSetup = true) {
                Toast.makeText(this, getString(R.string.pin_changed_toast), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun refreshStatus() {
        val hasKey = prefs.apiKey.isNotBlank()
        tvApiStatus.text = if (hasKey) {
            getString(R.string.parent_api_status_set)
        } else {
            getString(R.string.parent_api_status_empty)
        }

        val customRaw = prefs.customFilterJson
        tvFilterStatus.text = if (customRaw.isNotBlank()) {
            getString(R.string.parent_filter_status_set, customRaw.length)
        } else {
            getString(R.string.parent_filter_status_empty)
        }
    }

    private fun readAndSaveFilterFile(uri: Uri) {
        try {
            val content = contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            }?.trim() ?: ""
            if (content.isEmpty()) {
                Toast.makeText(this, getString(R.string.parent_filter_empty_toast), Toast.LENGTH_SHORT).show()
                return
            }
            prefs.customFilterJson = content
            refreshStatus()
            Toast.makeText(this, getString(R.string.parent_filter_imported_toast), Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.parent_filter_error_toast), Toast.LENGTH_SHORT).show()
        }
    }

    private fun exportFilterFile(uri: Uri) {
        try {
            val data = prefs.customFilterJson.ifBlank {
                "{\n  \"info_peribadi\": [],\n  \"seks_lucah\": [],\n  \"keganasan\": [],\n  \"buli_kesat\": []\n}\n"
            }
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(data.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            Toast.makeText(this, getString(R.string.parent_filter_exported_toast), Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.parent_filter_error_toast), Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadHistoryLog() {
        val all = historyManager.getAllMessages()
        tvHistoryCount.text = getString(R.string.parent_history_count, all.size)
        if (all.isEmpty()) {
            tvHistoryLog.text = getString(R.string.parent_history_empty)
            return
        }
        val sdf = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        val sb = StringBuilder()
        // Papar 60 mesej terkini (terbaru di atas) supaya ringan di ZMX XT30J
        for (m in all.takeLast(60).reversed()) {
            val timeStr = sdf.format(Date(m.timestamp))
            val who = if (m.role == "user") "Anak" else "AI"
            val tag = if (!m.blockedReason.isNullOrBlank()) " [DISEKAT: ${m.blockedReason}]" else ""
            sb.append("[$timeStr] $who$tag: ${m.text}\n\n")
        }
        tvHistoryLog.text = sb.toString().trim()
    }
}
