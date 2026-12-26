package com.muzrc.safechat.ui

import android.app.Dialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.animation.TranslateAnimation
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import com.muzrc.safechat.R
import com.muzrc.safechat.data.ChatPrefs
import com.muzrc.safechat.safety.PinSecurity

object PinGateDialog {

    fun show(
        context: Context,
        prefs: ChatPrefs,
        forceSetup: Boolean = false,
        onSuccess: () -> Unit
    ) {
        val isSetup = forceSetup || !prefs.hasPin()
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_pin_gate, null)
        dialog.setContentView(view)
        dialog.window?.setLayout(
            (context.resources.displayMetrics.widthPixels * 0.90).toInt(),
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )

        val tvTitle: TextView = view.findViewById(R.id.tvPinTitle)
        val tvSubtitle: TextView = view.findViewById(R.id.tvPinSubtitle)
        val etPin: EditText = view.findViewById(R.id.etPin)
        val etPinConfirm: EditText = view.findViewById(R.id.etPinConfirm)
        val tvError: TextView = view.findViewById(R.id.tvPinError)
        val btnCancel: Button = view.findViewById(R.id.btnPinCancel)
        val btnConfirm: Button = view.findViewById(R.id.btnPinConfirm)

        if (isSetup) {
            tvTitle.text = context.getString(R.string.pin_title_setup)
            tvSubtitle.text = context.getString(R.string.pin_subtitle_setup)
            etPinConfirm.visibility = View.VISIBLE
        } else {
            tvTitle.text = context.getString(R.string.pin_title_enter)
            tvSubtitle.text = context.getString(R.string.pin_subtitle_enter)
            etPinConfirm.visibility = View.GONE
        }

        btnCancel.setOnClickListener { dialog.dismiss() }

        btnConfirm.setOnClickListener {
            tvError.visibility = View.GONE
            val pin = etPin.text.toString().trim()

            if (isSetup) {
                val confirm = etPinConfirm.text.toString().trim()
                if (!PinSecurity.isValidPinFormat(pin)) {
                    showError(tvError, etPin, context.getString(R.string.pin_err_format))
                    return@setOnClickListener
                }
                if (pin != confirm) {
                    showError(tvError, etPinConfirm, context.getString(R.string.pin_err_mismatch))
                    return@setOnClickListener
                }
                PinSecurity.setPin(prefs, pin)
                dialog.dismiss()
                onSuccess()
            } else {
                val lockSecs = PinSecurity.remainingLockoutSeconds(prefs)
                if (lockSecs > 0L) {
                    showError(tvError, etPin, context.getString(R.string.pin_err_locked, lockSecs))
                    return@setOnClickListener
                }
                if (!PinSecurity.verifyPin(prefs, pin)) {
                    val remain = PinSecurity.remainingLockoutSeconds(prefs)
                    val msg = if (remain > 0L) {
                        context.getString(R.string.pin_err_locked, remain)
                    } else {
                        context.getString(R.string.pin_err_wrong)
                    }
                    showError(tvError, etPin, msg)
                    etPin.setText("")
                    return@setOnClickListener
                }
                dialog.dismiss()
                onSuccess()
            }
        }

        dialog.show()
    }

    private fun showError(tvError: TextView, target: View, message: String) {
        tvError.text = message
        tvError.visibility = View.VISIBLE
        val shake = TranslateAnimation(-12f, 12f, 0f, 0f).apply {
            duration = 60
            repeatCount = 4
            repeatMode = TranslateAnimation.REVERSE
        }
        target.startAnimation(shake)
    }
}
