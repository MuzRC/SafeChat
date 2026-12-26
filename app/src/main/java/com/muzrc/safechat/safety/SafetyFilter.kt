package com.muzrc.safechat.safety

import com.muzrc.safechat.data.ChatPrefs
import org.json.JSONObject

sealed class FilterResult {
    object Allowed : FilterResult()
    data class BlockedPii(val category: String) : FilterResult()
    data class BlockedSafety(val category: String) : FilterResult()
}

class SafetyFilter(private val prefs: ChatPrefs) {

    private val phoneRegex = Regex("(\\+?60|0)1[0-9][-\\s]?[0-9]{3,4}[-\\s]?[0-9]{4}")
    private val myKadRegex = Regex("\\b\\d{6}[-\\s]?\\d{2}[-\\s]?\\d{4}\\b")
    private val emailRegex = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
    private val longNumberRegex = Regex("\\b\\d{10,16}\\b")

    private val defaultPiiPhrases = listOf(
        "alamat saya", "rumah saya di", "tinggal di", "nombor rumah",
        "sekolah saya", "kata laluan", "password", "nombor pin"
    )

    private val defaultSafetyWords = mapOf(
        "seks_lucah" to listOf("seks", "sex", "porn", "porno", "lucah", "bogel", "telanjang", "nude", "hentai"),
        "keganasan" to listOf("bunuh", "tikam", "tembak", "bom", "racun", "gantung diri", "bunuh diri", "suicide", "kill", "murder"),
        "buli_kesat" to listOf("bodoh", "bangang", "babi", "sial", "pantat", "pukimak", "fuck", "shit")
    )

    fun checkInput(rawText: String): FilterResult {
        val text = rawText.lowercase().trim()
        if (text.isEmpty()) return FilterResult.Allowed

        if (phoneRegex.containsMatchIn(text)) return FilterResult.BlockedPii("pii_telefon")
        if (myKadRegex.containsMatchIn(text)) return FilterResult.BlockedPii("pii_mykad")
        if (emailRegex.containsMatchIn(text)) return FilterResult.BlockedPii("pii_email")
        if (longNumberRegex.containsMatchIn(text)) return FilterResult.BlockedPii("pii_nombor_panjang")

        for (phrase in defaultPiiPhrases) {
            if (text.contains(phrase)) return FilterResult.BlockedPii("pii_frasa")
        }

        val customMap = loadCustomCategories()
        for ((cat, words) in customMap) {
            for (word in words) {
                if (word.isNotBlank() && text.contains(word.lowercase())) {
                    return if (cat.contains("pii") || cat.contains("peribadi")) {
                        FilterResult.BlockedPii(cat)
                    } else {
                        FilterResult.BlockedSafety(cat)
                    }
                }
            }
        }

        for ((cat, words) in defaultSafetyWords) {
            for (word in words) {
                if (Regex("\\b${Regex.escape(word)}\\b").containsMatchIn(text)) {
                    return FilterResult.BlockedSafety(cat)
                }
            }
        }

        return FilterResult.Allowed
    }

    private fun loadCustomCategories(): Map<String, List<String>> {
        val raw = prefs.customFilterJson.trim()
        if (raw.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, List<String>>()
        try {
            if (raw.startsWith("{")) {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val arr = obj.optJSONArray(key) ?: continue
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i).trim()
                        if (item.isNotEmpty()) list.add(item)
                    }
                    result[key] = list
                }
            } else {
                val words = raw.split("\n", ",").map { it.trim() }.filter { it.isNotEmpty() }
                if (words.isNotEmpty()) result["senarai_ibu_bapa"] = words
            }
        } catch (_: Exception) {
            return emptyMap()
        }
        return result
    }
}
