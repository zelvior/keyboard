package com.zelvior.keyboard

import android.content.Context
import android.content.res.Configuration
import android.util.Base64
import com.zelvior.keyboard.engine.HandMode

/** Lightweight settings backed by a single SharedPreferences file. */
class KeyboardSettings(context: Context) {

    enum class ThemeMode { SYSTEM, LIGHT, DARK }

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME, Context.MODE_PRIVATE
    )

    var themeMode: ThemeMode
        get() = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!)
        }.getOrDefault(ThemeMode.SYSTEM)
        set(value) {
            prefs.edit().putString(KEY_THEME, value.name).apply()
        }

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTICS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HAPTICS, value).apply()
        }

    var soundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SOUND, value).apply()
        }

    var autocorrectEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOCORRECT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTOCORRECT, value).apply()
        }

    var swipeEnabled: Boolean
        get() = prefs.getBoolean(KEY_SWIPE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SWIPE, value).apply()
        }

    var popupEnabled: Boolean
        get() = prefs.getBoolean(KEY_POPUP, true)
        set(value) {
            prefs.edit().putBoolean(KEY_POPUP, value).apply()
        }

    var languageId: String
        get() = prefs.getString(KEY_LANGUAGE, "en") ?: "en"
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, value).apply()
        }

    /** Recently used emojis, most recent first. Stored newline-separated. */
    fun emojiRecents(): List<String> {
        val raw = prefs.getString(KEY_EMOJI_RECENTS, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split("\n").filter { it.isNotEmpty() }.take(MAX_RECENTS)
    }

    fun addEmojiRecent(emoji: String) {
        val next = (listOf(emoji) + emojiRecents().filter { it != emoji })
            .take(MAX_RECENTS)
        prefs.edit().putString(KEY_EMOJI_RECENTS, next.joinToString("\n")).apply()
    }

    /** -1 = no default tone, otherwise 0 (lightest) .. 4 (darkest). */
    var defaultSkinTone: Int
        get() = prefs.getInt(KEY_SKIN_TONE, -1).coerceIn(-1, 4)
        set(value) {
            prefs.edit().putInt(KEY_SKIN_TONE, value.coerceIn(-1, 4)).apply()
        }

    var handMode: HandMode
        get() = runCatching {
            HandMode.valueOf(prefs.getString(KEY_HAND_MODE, HandMode.OFF.name)!!)
        }.getOrDefault(HandMode.OFF)
        set(value) {
            prefs.edit().putString(KEY_HAND_MODE, value.name).apply()
        }

    var numberRowEnabled: Boolean
        get() = prefs.getBoolean(KEY_NUMBER_ROW, false)
        set(value) {
            prefs.edit().putBoolean(KEY_NUMBER_ROW, value).apply()
        }

    /** 0.9 compact, 1.0 default, 1.15 large. */
    var keyboardScale: Float
        get() = prefs.getFloat(KEY_SCALE, 1f).coerceIn(0.85f, 1.25f)
        set(value) {
            prefs.edit().putFloat(KEY_SCALE, value.coerceIn(0.85f, 1.25f)).apply()
        }

    /**
     * Keyboard length (height) multiplier, 0.85..1.35. Stretches the
     * key rows vertically; editable from the gear panel beside the
     * suggestions and from the app dashboard.
     */
    var keyboardLengthScale: Float
        get() = prefs.getFloat(KEY_LENGTH_SCALE, 1f)
            .coerceIn(0.85f, 1.35f)
        set(value) {
            prefs.edit()
                .putFloat(KEY_LENGTH_SCALE, value.coerceIn(0.85f, 1.35f))
                .apply()
        }

    /** 0 = light ticks, 1 = strong ticks. */
    var hapticStrength: Int
        get() = prefs.getInt(KEY_HAPTIC_STRENGTH, 0).coerceIn(0, 1)
        set(value) {
            prefs.edit().putInt(KEY_HAPTIC_STRENGTH, value.coerceIn(0, 1)).apply()
        }

    // -- learned words (words the user typed and kept) -----------------------

    /** Boolean view of [hapticStrength] for simple toggles. */
    var strongHaptics: Boolean
        get() = hapticStrength == 1
        set(value) {
            hapticStrength = if (value) 1 else 0
        }

    fun learnedWords(): List<String> {
        val raw = prefs.getString(KEY_LEARNED_WORDS, "") ?: ""
        return raw.split("\n").filter { it.isNotEmpty() }
    }

    fun addLearnedWord(word: String) {
        val normalized = word.trim().lowercase()
        if (normalized.isEmpty() || !normalized.all { it.isLetter() }) return
        val next = (listOf(normalized) +
            learnedWords().filter { it != normalized }).take(500)
        prefs.edit().putString(KEY_LEARNED_WORDS, next.joinToString("\n")).apply()
    }

    fun clearLearnedWords() {
        prefs.edit().remove(KEY_LEARNED_WORDS).apply()
    }

    // -- text shortcuts / snippets --------------------------------------------

    fun snippets(): Map<String, String> {
        val raw = prefs.getString(KEY_SNIPPETS, "") ?: ""
        if (raw.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (line in raw.split("\n")) {
            val parts = line.split("=", limit = 2)
            if (parts.size != 2) continue
            val key = decodeText(parts[0]) ?: continue
            val value = decodeText(parts[1]) ?: continue
            out[key.lowercase()] = value
        }
        return out
    }

    fun putSnippet(key: String, value: String) {
        val normalizedKey = key.trim().lowercase()
        if (normalizedKey.isEmpty() || value.isEmpty()) return
        val all = LinkedHashMap(snippets())
        all[normalizedKey] = value
        val encoded = all.entries.joinToString("\n") { (k, v) ->
            "${encodeText(k)}=${encodeText(v)}"
        }
        prefs.edit().putString(KEY_SNIPPETS, encoded).apply()
    }

    fun removeSnippet(key: String) {
        val all = LinkedHashMap(snippets())
        all.remove(key.trim().lowercase())
        val encoded = all.entries.joinToString("\n") { (k, v) ->
            "${encodeText(k)}=${encodeText(v)}"
        }
        prefs.edit().putString(KEY_SNIPPETS, encoded).apply()
    }

    // -- clipboard history -------------------------------------------------------

    fun clipboardHistory(): List<String> = decodeList(
        prefs.getString(KEY_CLIPBOARD, "") ?: ""
    )

    fun addClipboardHistory(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val next = (listOf(clean) +
            clipboardHistory().filter { it != clean }).take(20)
        prefs.edit().putString(KEY_CLIPBOARD, encodeList(next)).apply()
    }

    fun pinnedClips(): List<String> = decodeList(
        prefs.getString(KEY_CLIPBOARD_PINS, "") ?: ""
    )

    /** Returns true when [text] is pinned after the call. */
    fun togglePinClip(text: String): Boolean {
        val pins = pinnedClips().toMutableList()
        val nowPinned = if (text in pins) {
            pins.remove(text)
            false
        } else {
            pins.add(0, text)
            true
        }
        prefs.edit().putString(KEY_CLIPBOARD_PINS, encodeList(pins)).apply()
        if (nowPinned) addClipboardHistory(text)
        return nowPinned
    }

    fun clearClipboardHistory() {
        prefs.edit()
            .remove(KEY_CLIPBOARD_PINS)
            .remove(KEY_CLIPBOARD)
            .apply()
    }

    fun removeClipboardEntry(text: String) {
        prefs.edit()
            .putString(
                KEY_CLIPBOARD,
                encodeList(clipboardHistory().filter { it != text })
            )
            .putString(
                KEY_CLIPBOARD_PINS,
                encodeList(pinnedClips().filter { it != text })
            )
            .apply()
    }

    private fun encodeText(value: String): String =
        Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun decodeText(value: String): String? = runCatching {
        String(Base64.decode(value, Base64.NO_WRAP), Charsets.UTF_8)
    }.getOrNull()

    private fun encodeList(items: List<String>): String =
        items.joinToString("\n") { encodeText(it) }

    private fun decodeList(raw: String): List<String> {
        if (raw.isEmpty()) return emptyList()
        return raw.split("\n").mapNotNull { decodeText(it) }
    }

    companion object {
        private const val PREFS_NAME = "zelvi_keyboard"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_SOUND = "sound"
        private const val KEY_AUTOCORRECT = "autocorrect"
        private const val KEY_SWIPE = "swipe"
        private const val KEY_POPUP = "popup"
        private const val KEY_LANGUAGE = "language_id"
        private const val KEY_EMOJI_RECENTS = "emoji_recents"
        private const val MAX_RECENTS = 48
        private const val KEY_SKIN_TONE = "emoji_default_skin_tone"
        private const val KEY_HAND_MODE = "hand_mode"
        private const val KEY_NUMBER_ROW = "number_row"
        private const val KEY_SCALE = "keyboard_scale"
        private const val KEY_LENGTH_SCALE = "keyboard_length_scale"
        private const val KEY_HAPTIC_STRENGTH = "haptic_strength"
        private const val KEY_LEARNED_WORDS = "learned_words"
        private const val KEY_SNIPPETS = "snippets"
        private const val KEY_CLIPBOARD = "clipboard_history"
        private const val KEY_CLIPBOARD_PINS = "clipboard_pins"
    }
}

/** Resolve the effective light/dark choice for the current configuration. */
fun KeyboardSettings.isDark(context: Context): Boolean = when (themeMode) {
    KeyboardSettings.ThemeMode.LIGHT -> false
    KeyboardSettings.ThemeMode.DARK -> true
    KeyboardSettings.ThemeMode.SYSTEM -> {
        val night = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK
        night == Configuration.UI_MODE_NIGHT_YES
    }
}
