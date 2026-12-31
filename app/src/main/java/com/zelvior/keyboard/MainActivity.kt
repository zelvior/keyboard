package com.zelvior.keyboard

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import com.zelvior.keyboard.engine.LanguageData

/**
 * Setup and settings screen for Zelvi Keyboard.
 *
 * Built programmatically with framework widgets only — no layout XML and
 * no AndroidX — keeping the APK as small as possible.
 */
class MainActivity : Activity() {

    private lateinit var settings: KeyboardSettings
    private var statusEnabledView: TextView? = null
    private var statusDefaultView: TextView? = null
    private var emojiAssetsView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = KeyboardSettings(this)

        val density = resources.displayMetrics.density
        fun dp(value: Float): Int = (value * density).toInt()

        val night = (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val screenBackground = if (night) 0xFF111318.toInt() else 0xFFF2F2F7.toInt()
        val foreground = if (night) 0xFFFFFFFF.toInt() else 0xFF111318.toInt()
        val secondary = if (night) 0xFFAEAEB2.toInt() else 0xFF6E6E73.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(24f), dp(20f), dp(24f))
            setBackgroundColor(screenBackground)
        }

        val title = TextView(this).apply {
            text = "Zelvi Keyboard"
            textSize = 30f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(foreground)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "A lightweight, smooth keyboard for Android — " +
                "Android 5 and up, phones and tablets, ARM and x86."
            textSize = 15f
            setTextColor(secondary)
            setPadding(0, dp(6f), 0, dp(18f))
        }
        root.addView(subtitle)

        // Status card
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16f).toFloat()
                setColor(if (night) 0xFF1C1E24.toInt() else 0xFFFFFFFF.toInt())
            }
        }
        statusEnabledView = TextView(this).apply {
            textSize = 16f
            setTextColor(foreground)
        }
        statusDefaultView = TextView(this).apply {
            textSize = 14f
            setTextColor(secondary)
            setPadding(0, dp(4f), 0, 0)
        }
        card.addView(statusEnabledView)
        card.addView(statusDefaultView)
        root.addView(card)

        val enableButton = Button(this).apply {
            text = "Enable in system settings"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        }
        val chooseButton = Button(this).apply {
            text = "Choose as current keyboard"
            setOnClickListener {
                val manager = getSystemService(Context.INPUT_METHOD_SERVICE)
                    as? InputMethodManager
                manager?.showInputMethodPicker()
            }
        }
        listOf(enableButton, chooseButton).forEach { button ->
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = dp(12f)
            button.layoutParams = params
            root.addView(button)
        }

        // Language
        root.addView(heading("Keyboard language", foreground))
        val languageGroup = RadioGroup(this)
        LanguageData.packs.forEach { pack ->
            val radio = RadioButton(this).apply {
                text = "${pack.nativeName} · ${pack.displayName}"
                textSize = 16f
                setTextColor(foreground)
                isChecked = settings.languageId == pack.id
                tag = pack.id
            }
            languageGroup.addView(radio)
        }
        languageGroup.setOnCheckedChangeListener { group, checkedId ->
            val selected = group.findViewById<RadioButton>(checkedId)
            val id = selected?.tag as? String ?: return@setOnCheckedChangeListener
            settings.languageId = id
        }
        root.addView(languageGroup)

        // Appearance
        root.addView(heading("Appearance", foreground))
        val themeGroup = RadioGroup(this)
        val themeOptions = listOf(
            KeyboardSettings.ThemeMode.SYSTEM to "Match system",
            KeyboardSettings.ThemeMode.LIGHT to "Light",
            KeyboardSettings.ThemeMode.DARK to "Dark"
        )
        themeOptions.forEach { (mode, label) ->
            val radio = RadioButton(this).apply {
                text = label
                textSize = 16f
                setTextColor(foreground)
                isChecked = settings.themeMode == mode
                tag = mode
            }
            themeGroup.addView(radio)
        }
        themeGroup.setOnCheckedChangeListener { group, checkedId ->
            val selected = group.findViewById<RadioButton>(checkedId)
            val mode = selected?.tag as? KeyboardSettings.ThemeMode
                ?: return@setOnCheckedChangeListener
            settings.themeMode = mode
        }
        root.addView(themeGroup)

        // Behaviour toggles
        root.addView(heading("Typing", foreground))
        root.addView(toggle("Haptic feedback", settings.hapticsEnabled, foreground) {
            settings.hapticsEnabled = it
            if (it) Haptics.tick(window.decorView, strong = true)
        })
        root.addView(toggle("Key press sound", settings.soundEnabled, foreground) {
            settings.soundEnabled = it
        })
        root.addView(toggle("Autocorrect", settings.autocorrectEnabled, foreground) {
            settings.autocorrectEnabled = it
        })
        root.addView(toggle("Swipe typing", settings.swipeEnabled, foreground) {
            settings.swipeEnabled = it
        })
        root.addView(toggle("Key popup bubble", settings.popupEnabled, foreground) {
            settings.popupEnabled = it
        })

        // Emoji assets
        root.addView(heading("Emojis", foreground))
        emojiAssetsView = TextView(this).apply {
            textSize = 14f
            setTextColor(secondary)
        }
        root.addView(emojiAssetsView)

        val footer = TextView(this).apply {
            text = "One universal APK for armeabi-v7a and arm64-v8a. " +
                "No account, no tracking, no ads. Dictionaries and emoji " +
                "images are stored on-device."
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, dp(20f), 0, 0)
        }
        root.addView(footer)

        val scrollView = ScrollView(this)
        scrollView.setBackgroundColor(screenBackground)
        scrollView.addView(root)
        setContentView(scrollView)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun heading(
        text: String,
        foreground: Int
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = 18f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(foreground)
        val density = resources.displayMetrics.density
        setPadding(
            0,
            (24f * density).toInt(),
            0,
            (4f * density).toInt()
        )
        gravity = Gravity.START
    }

    private fun toggle(
        label: String,
        initial: Boolean,
        foreground: Int,
        onChanged: (Boolean) -> Unit
    ): CheckBox = CheckBox(this).apply {
        text = label
        textSize = 16f
        setTextColor(foreground)
        isChecked = initial
        setOnCheckedChangeListener { _, checked -> onChanged(checked) }
    }

    private fun refreshStatus() {
        val component = ComponentName(
            packageName, ZelviImeService::class.java.name
        )
        val enabledMethods = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_INPUT_METHODS
        ).orEmpty()
        val enabled = enabledMethods.split(':').any { entry ->
            entry.contains(component.packageName) &&
                entry.contains(component.className)
        }
        val defaultMethod = Settings.Secure.getString(
            contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD
        ).orEmpty()
        val isDefault = defaultMethod.startsWith(component.packageName)

        statusEnabledView?.text = if (enabled) {
            "● Enabled in system settings"
        } else {
            "○ Not enabled yet — tap below"
        }
        statusDefaultView?.text = if (isDefault) {
            "● Set as current keyboard"
        } else {
            "○ Tap a text field, then choose Zelvi Keyboard"
        }

        val hasEmojiImages = assetExists("emoji/1f600.png")
        val hasEmojiFont = assetExists("fonts/NotoColorEmoji.ttf")
        emojiAssetsView?.text = when {
            hasEmojiImages && hasEmojiFont ->
                "Bundled emoji images and colour font installed — " +
                    "the newest emojis render in the picker on any Android version."
            hasEmojiImages ->
                "Bundled emoji images installed — the newest emojis render " +
                    "in the picker on any Android version."
            hasEmojiFont ->
                "Bundled colour emoji font installed."
            else ->
                "Emoji images are not bundled in this build; the picker " +
                    "falls back to your system emoji font. Run " +
                    "tools/fetch_emoji_assets.py (CI does this automatically) " +
                    "to bundle the newest emojis."
        }
    }

    private fun assetExists(path: String): Boolean = try {
        assets.open(path).close()
        true
    } catch (_: Exception) {
        false
    }
}
