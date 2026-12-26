package com.muzrc.safechat.safety

import android.os.SystemClock
import android.util.Base64
import com.muzrc.safechat.data.ChatPrefs
import java.security.MessageDigest
import java.security.SecureRandom

object PinSecurity {
    private const val HASH_ITERATIONS = 10_000
    private const val SALT_BYTES = 16
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 30_000L

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length in 4..6 && pin.all { it.isDigit() }
    }

    fun setPin(prefs: ChatPrefs, pin: String) {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val hash = computeHash(pin, salt)
        prefs.pinSalt = Base64.encodeToString(salt, Base64.NO_WRAP)
        prefs.pinHash = Base64.encodeToString(hash, Base64.NO_WRAP)
        prefs.pinFailedCount = 0
        prefs.pinLockUntilElapsed = 0L
    }

    fun verifyPin(prefs: ChatPrefs, pin: String): Boolean {
        if (!prefs.hasPin()) return false
        val salt = Base64.decode(prefs.pinSalt, Base64.NO_WRAP)
        val expectedHash = Base64.decode(prefs.pinHash, Base64.NO_WRAP)
        val actualHash = computeHash(pin, salt)
        val matched = MessageDigest.isEqual(expectedHash, actualHash)
        if (matched) {
            prefs.pinFailedCount = 0
            prefs.pinLockUntilElapsed = 0L
        } else {
            val failed = prefs.pinFailedCount + 1
            if (failed >= MAX_ATTEMPTS) {
                prefs.pinFailedCount = 0
                prefs.pinLockUntilElapsed = SystemClock.elapsedRealtime() + LOCKOUT_MS
            } else {
                prefs.pinFailedCount = failed
            }
        }
        return matched
    }

    fun remainingLockoutSeconds(prefs: ChatPrefs): Long {
        val now = SystemClock.elapsedRealtime()
        val until = prefs.pinLockUntilElapsed
        if (until <= now) return 0L
        return ((until - now) + 999L) / 1000L
    }

    private fun computeHash(pin: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        var result = ByteArray(salt.size + pin.toByteArray(Charsets.UTF_8).size)
        System.arraycopy(salt, 0, result, 0, salt.size)
        val pinBytes = pin.toByteArray(Charsets.UTF_8)
        System.arraycopy(pinBytes, 0, result, salt.size, pinBytes.size)
        for (i in 0 until HASH_ITERATIONS) {
            digest.reset()
            result = digest.digest(result)
        }
        return result
    }
}
