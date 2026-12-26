package com.muzrc.safechat.updater

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.muzrc.safechat.R
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object UpdateManager {
    private const val VERSION_JSON_URL =
        "https://raw.githubusercontent.com/MuzRC/SafeChat/main/version.json"

    fun getCurrentVersionCode(context: Context): Int {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
        } catch (_: PackageManager.NameNotFoundException) {
            1
        }
    }

    fun getCurrentVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }

    fun getUpdatesDir(context: Context): File {
        val dir = File(context.filesDir, "updates")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getSavedApkFile(context: Context): File? {
        val dir = getUpdatesDir(context)
        val apks = dir.listFiles { f -> f.isFile && f.name.endsWith(".apk") && f.length() > 0L }
            ?: return null
        return apks.maxByOrNull { it.lastModified() }
    }

    fun clearOldApks(context: Context, keepFileName: String? = null) {
        val dir = getUpdatesDir(context)
        val files = dir.listFiles() ?: return
        for (f in files) {
            if (f.isFile && f.name.endsWith(".apk") && f.name != keepFileName) {
                f.delete()
            }
        }
    }

    fun checkForUpdate(context: Context): UpdateCheckResult {
        return try {
            val url = URL(VERSION_JSON_URL)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return UpdateCheckResult.Error(context.getString(R.string.updater_err_http, code))
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            conn.disconnect()

            val obj = JSONObject(body)
            val info = UpdateInfo(
                latestVersion = obj.optString("latestVersion", ""),
                versionCode = obj.optInt("versionCode", 0),
                releaseNotes = obj.optString("releaseNotes", ""),
                downloadUrl = obj.optString("downloadUrl", "")
            )
            val currentCode = getCurrentVersionCode(context)
            val currentName = getCurrentVersionName(context)
            if (info.versionCode > currentCode && info.downloadUrl.isNotBlank()) {
                UpdateCheckResult.UpdateAvailable(info)
            } else {
                UpdateCheckResult.UpToDate(currentName)
            }
        } catch (_: Exception) {
            UpdateCheckResult.Error(context.getString(R.string.updater_err_network))
        }
    }
}
