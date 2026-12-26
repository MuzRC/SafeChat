package com.muzrc.safechat.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

object ApkInstaller {
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var lastAutoInstallPath: String? = null
    @Volatile
    private var lastAutoInstallTimeMs: Long = 0L

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun tryAutoInstallOnce(context: Context, apkFile: File) {
        if (!apkFile.exists() || apkFile.length() <= 0L) return
        val now = System.currentTimeMillis()
        if (lastAutoInstallPath == apkFile.absolutePath && (now - lastAutoInstallTimeMs) < 10_000L) {
            return
        }
        lastAutoInstallPath = apkFile.absolutePath
        lastAutoInstallTimeMs = now

        mainHandler.postDelayed({
            installApk(context, apkFile)
        }, 350L)
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() <= 0L) return false
        if (!canRequestPackageInstalls(context)) {
            openInstallPermissionSettings(context)
            return false
        }
        return try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
