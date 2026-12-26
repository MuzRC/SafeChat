package com.muzrc.safechat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.muzrc.safechat.data.ChatPrefs
import com.muzrc.safechat.ui.PinGateDialog
import com.muzrc.safechat.updater.ApkDownloadService
import com.muzrc.safechat.updater.ApkInstaller
import com.muzrc.safechat.updater.UpdateCheckResult
import com.muzrc.safechat.updater.UpdateInfo
import com.muzrc.safechat.updater.UpdateManager
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.Executors

class ParentActivity : AppCompatActivity() {

    private lateinit var prefs: ChatPrefs
    private val executor = Executors.newSingleThreadExecutor()

    private lateinit var btnBack: Button
    private lateinit var tvUpdateStatus: TextView
    private lateinit var tvReleaseNotes: TextView
    private lateinit var pbUpdate: ProgressBar
    private lateinit var btnCheckUpdate: Button
    private lateinit var btnDownloadUpdate: Button
    private lateinit var btnInstallSavedApk: Button

    private lateinit var tvApiStatus: TextView
    private lateinit var etApiKey: EditText
    private lateinit var btnSaveApiKey: Button
    private lateinit var btnClearApiKey: Button
    private lateinit var tvFilterStatus: TextView
    private lateinit var etCustomFilter: EditText
    private lateinit var btnSaveFilter: Button
    private lateinit var btnImportFilter: Button
    private lateinit var btnExportFilter: Button
    private lateinit var btnLangMs: Button
    private lateinit var btnLangEn: Button
    private lateinit var switchDarkTheme: Switch
    private lateinit var btnChangePin: Button

    private var availableUpdate: UpdateInfo? = null

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ApkDownloadService.ACTION_PROGRESS) return
            val status = intent.getStringExtra(ApkDownloadService.EXTRA_STATUS) ?: return
            val progress = intent.getIntExtra(ApkDownloadService.EXTRA_PROGRESS, 0)
            val msg = intent.getStringExtra(ApkDownloadService.EXTRA_MESSAGE) ?: ""

            when (status) {
                ApkDownloadService.STATUS_PROGRESS -> {
                    pbUpdate.visibility = View.VISIBLE
                    pbUpdate.progress = progress
                    tvUpdateStatus.text = msg
                    btnDownloadUpdate.visibility = View.VISIBLE
                    btnDownloadUpdate.text = getString(R.string.btn_cancel_download)
                }
                ApkDownloadService.STATUS_DONE -> {
                    pbUpdate.visibility = View.GONE
                    tvUpdateStatus.text = msg
                    btnDownloadUpdate.visibility = View.GONE
                    refreshSavedApkButton()
                }
                ApkDownloadService.STATUS_ERROR, ApkDownloadService.STATUS_CANCELLED -> {
                    pbUpdate.visibility = View.GONE
                    tvUpdateStatus.text = msg
                    btnDownloadUpdate.text = getString(R.string.btn_download_update)
                    btnDownloadUpdate.visibility = if (availableUpdate != null) View.VISIBLE else View.GONE
                }
            }
        }
    }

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

        bindViews()
        setupListeners()
        refreshStatus()
        refreshSavedApkButton()
        updateLanguageButtons()
        etCustomFilter.setText(prefs.customFilterJson)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(ApkDownloadService.ACTION_PROGRESS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(downloadReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(downloadReceiver)
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    private fun bindViews() {
        btnBack = findViewById(R.id.btnBack)
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus)
        tvReleaseNotes = findViewById(R.id.tvReleaseNotes)
        pbUpdate = findViewById(R.id.pbUpdate)
        btnCheckUpdate = findViewById(R.id.btnCheckUpdate)
        btnDownloadUpdate = findViewById(R.id.btnDownloadUpdate)
        btnInstallSavedApk = findViewById(R.id.btnInstallSavedApk)

        tvApiStatus = findViewById(R.id.tvApiStatus)
        etApiKey = findViewById(R.id.etApiKey)
        btnSaveApiKey = findViewById(R.id.btnSaveApiKey)
        btnClearApiKey = findViewById(R.id.btnClearApiKey)
        tvFilterStatus = findViewById(R.id.tvFilterStatus)
        etCustomFilter = findViewById(R.id.etCustomFilter)
        btnSaveFilter = findViewById(R.id.btnSaveFilter)
        btnImportFilter = findViewById(R.id.btnImportFilter)
        btnExportFilter = findViewById(R.id.btnExportFilter)
        btnLangMs = findViewById(R.id.btnLangMs)
        btnLangEn = findViewById(R.id.btnLangEn)
        switchDarkTheme = findViewById(R.id.switchDarkTheme)
        btnChangePin = findViewById(R.id.btnChangePin)
    }

    private fun setupListeners() {
        btnBack.setOnClickListener { finish() }

        btnCheckUpdate.setOnClickListener {
            tvUpdateStatus.text = getString(R.string.updater_checking)
            btnCheckUpdate.isEnabled = false
            executor.execute {
                val result = UpdateManager.checkForUpdate(this)
                runOnUiThread {
                    btnCheckUpdate.isEnabled = true
                    when (result) {
                        is UpdateCheckResult.UpdateAvailable -> {
                            availableUpdate = result.info
                            tvUpdateStatus.text = getString(R.string.updater_available, result.info.latestVersion)
                            tvReleaseNotes.text = result.info.releaseNotes
                            tvReleaseNotes.visibility = if (result.info.releaseNotes.isNotBlank()) View.VISIBLE else View.GONE
                            btnDownloadUpdate.text = getString(R.string.btn_download_update)
                            btnDownloadUpdate.visibility = View.VISIBLE
                        }
                        is UpdateCheckResult.UpToDate -> {
                            availableUpdate = null
                            tvUpdateStatus.text = getString(R.string.updater_uptodate, result.currentVersion)
                            tvReleaseNotes.visibility = View.GONE
                            btnDownloadUpdate.visibility = View.GONE
                        }
                        is UpdateCheckResult.Error -> {
                            tvUpdateStatus.text = result.message
                        }
                    }
                }
            }
        }

        btnDownloadUpdate.setOnClickListener {
            if (ApkDownloadService.isDownloading) {
                val cancelIntent = Intent(this, ApkDownloadService::class.java).apply {
                    action = ApkDownloadService.ACTION_CANCEL
                }
                startService(cancelIntent)
                return@setOnClickListener
            }

            val info = availableUpdate ?: return@setOnClickListener
            val startIntent = Intent(this, ApkDownloadService::class.java).apply {
                action = ApkDownloadService.ACTION_START
                putExtra(ApkDownloadService.EXTRA_URL, info.downloadUrl)
                putExtra(ApkDownloadService.EXTRA_VERSION, info.latestVersion)
            }
            ContextCompat.startForegroundService(this, startIntent)
            pbUpdate.visibility = View.VISIBLE
            pbUpdate.progress = 0
            btnDownloadUpdate.text = getString(R.string.btn_cancel_download)
        }

        btnInstallSavedApk.setOnClickListener {
            val saved: File? = UpdateManager.getSavedApkFile(this)
            if (saved != null) {
                ApkInstaller.installApk(this, saved)
            } else {
                refreshSavedApkButton()
            }
        }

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

        btnSaveFilter.setOnClickListener {
            val raw = etCustomFilter.text.toString().trim()
            prefs.customFilterJson = raw
            refreshStatus()
            Toast.makeText(
                this,
                if (raw.isEmpty()) getString(R.string.parent_filter_cleared_toast)
                else getString(R.string.parent_filter_saved_toast),
                Toast.LENGTH_SHORT
            ).show()
        }

        btnImportFilter.setOnClickListener {
            importFilterLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }

        btnExportFilter.setOnClickListener {
            exportFilterLauncher.launch("safechat_penapis.json")
        }

        btnLangMs.setOnClickListener { switchAppLanguage("ms") }
        btnLangEn.setOnClickListener { switchAppLanguage("en") }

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

    private fun switchAppLanguage(langTag: String) {
        val current = getActiveLanguageTag()
        if (current == langTag) return
        prefs.appLanguage = langTag
        val langName = if (langTag == "en") {
            getString(R.string.btn_lang_en)
        } else {
            getString(R.string.btn_lang_ms)
        }
        Toast.makeText(this, getString(R.string.lang_changed_toast, langName), Toast.LENGTH_SHORT).show()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(langTag))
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

    private fun updateLanguageButtons() {
        val activeLang = getActiveLanguageTag()
        val activeColor = ContextCompat.getColor(this, R.color.white)
        val inactiveColor = ContextCompat.getColor(this, R.color.dark_text_primary)

        if (activeLang == "en") {
            btnLangEn.setBackgroundResource(R.drawable.bg_button_accent)
            btnLangEn.setTextColor(activeColor)
            btnLangMs.setBackgroundResource(R.drawable.bg_chip_dark)
            btnLangMs.setTextColor(inactiveColor)
        } else {
            btnLangMs.setBackgroundResource(R.drawable.bg_button_accent)
            btnLangMs.setTextColor(activeColor)
            btnLangEn.setBackgroundResource(R.drawable.bg_chip_dark)
            btnLangEn.setTextColor(inactiveColor)
        }
    }

    private fun refreshSavedApkButton() {
        val saved = UpdateManager.getSavedApkFile(this)
        if (saved != null) {
            btnInstallSavedApk.visibility = View.VISIBLE
            btnInstallSavedApk.text = getString(R.string.btn_install_saved_name, saved.name)
        } else {
            btnInstallSavedApk.visibility = View.GONE
        }
    }

    private fun refreshStatus() {
        val verName = UpdateManager.getCurrentVersionName(this)
        val verCode = UpdateManager.getCurrentVersionCode(this)
        tvUpdateStatus.text = getString(R.string.updater_current_ver, verName, verCode)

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
            etCustomFilter.setText(content)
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
}
