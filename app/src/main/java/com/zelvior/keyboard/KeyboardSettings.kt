package com.zelvior.keyboard

import android.content.Context
import android.content.res.Configuration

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
