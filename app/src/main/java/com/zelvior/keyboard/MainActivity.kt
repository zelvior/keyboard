package com.zelvior.keyboard

import android.app.Activity
import android.app.AlertDialog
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
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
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

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density).toInt()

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
        root.addView(toggle("Strong haptics", settings.strongHaptics, foreground) {
            settings.strongHaptics = it
            if (it) Haptics.tick(window.decorView, strong = true)
        })
        root.addView(toggle("Number row", settings.numberRowEnabled, foreground) {
            settings.numberRowEnabled = it
        })

        // Size & placement — the keyboard adapts to the screen; these
        // options bias its size and position.
        root.addView(heading("Size & placement", foreground))
        root.addView(cycleRow(
            "One-handed & floating",
            { handModeLabel(settings.handMode.name) }
        ) {
            val modes = listOf("OFF", "LEFT", "RIGHT", "FLOAT")
            val next = modes[(modes.indexOf(settings.handMode.name) + 1) % modes.size]
            settings.handMode = com.zelvior.keyboard.engine.HandMode.valueOf(next)
        })
        root.addView(cycleRow(
            "Keyboard size",
            {
                when {
                    settings.keyboardScale < 0.95f -> "Small"
                    settings.keyboardScale > 1.05f -> "Large"
                    else -> "Default"
                }
            }
        ) {
            settings.keyboardScale = when {
                settings.keyboardScale < 0.95f -> 1.0f
                settings.keyboardScale < 1.05f -> 1.1f
                else -> 0.9f
            }
        })

        // Your data: shortcuts, clipboard history, learned words
        root.addView(heading("Your data", foreground))
        root.addView(actionRow("Shortcuts") { showShortcutsDialog() })
        root.addView(actionRow("Clipboard history") { showClipboardDialog() })
        root.addView(actionRow("Forget learned words") {
            settings.clearLearnedWords()
            Toast.makeText(this, "Learned words cleared", Toast.LENGTH_SHORT)
                .show()
        })

        // Emoji assets
        root.addView(heading("Emojis", foreground))
        root.addView(cycleRow(
            "Default skin tone",
            { skinToneLabel(settings.defaultSkinTone) }
        ) {
            settings.defaultSkinTone =
                if (settings.defaultSkinTone >= 4) -1
                else settings.defaultSkinTone + 1
        })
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

    private fun handModeLabel(name: String): String = when (name) {
        "LEFT" -> "Left-handed"
        "RIGHT" -> "Right-handed"
        "FLOAT" -> "Floating"
        else -> "Off"
    }

    private fun skinToneLabel(tone: Int): String = when (tone) {
        0 -> "Light"
        1 -> "Medium light"
        2 -> "Medium"
        3 -> "Medium dark"
        4 -> "Dark"
        else -> "None"
    }

    /** A settings row showing a value; tapping it cycles to the next value. */
    private fun cycleRow(
        title: String,
        value: () -> String,
        onCycle: () -> Unit
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(48f)
        val label = TextView(this).apply {
            text = title
            textSize = 16f
            setPadding(0, dp(6f), 0, dp(6f))
        }
        val valueView = TextView(this).apply {
            text = value()
            textSize = 15f
            gravity = Gravity.END
        }
        row.addView(
            label,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            valueView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        row.setOnClickListener {
            onCycle()
            valueView.text = value()
        }
        return row
    }

    private fun actionRow(title: String, onClick: () -> Unit): View {
        val row = TextView(this).apply {
            text = title
            textSize = 16f
            minimumHeight = dp(48f)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6f), 0, dp(6f))
            setOnClickListener { onClick() }
        }
        return row
    }

    private fun showShortcutsDialog() {
        val snippets = settings.snippets()
        val keys = snippets.keys.sorted()
        val actions = ArrayList<String>()
        val labels = keys.map { key -> "$key  →  ${snippets[key]}" }
            .toMutableList()
        labels.add("+ Add shortcut")
        AlertDialog.Builder(this)
            .setTitle("Shortcuts")
            .setItems(labels.toTypedArray()) { dialog, which ->
                if (which < keys.size) {
                    val key = keys[which]
                    AlertDialog.Builder(this)
                        .setTitle(key)
                        .setMessage(snippets[key])
                        .setPositiveButton("Delete") { _, _ ->
                            settings.removeSnippet(key)
                            showShortcutsDialog()
                        }
                        .setNegativeButton("Close", null)
                        .show()
                } else {
                    showAddShortcutDialog()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showAddShortcutDialog() {
        val trigger = EditText(this).apply { hint = "Type this, e.g. addr" }
        val expansion = EditText(this).apply { hint = "Replace with, e.g. my address" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), 0)
            addView(trigger)
            addView(expansion)
        }
        AlertDialog.Builder(this)
            .setTitle("Add shortcut")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val key = trigger.text.toString().trim()
                val value = expansion.text.toString()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    settings.putSnippet(key, value)
                }
                showShortcutsDialog()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showClipboardDialog() {
        val pinned = settings.pinnedClips()
        val history = settings.clipboardHistory().filter { it !in pinned }
        val all = pinned + history
        if (all.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Clipboard history")
                .setMessage("Nothing copied yet. \nCopied text is stored on this device only.")
                .setNegativeButton("Close", null)
                .show()
            return
        }
        val labels = all.mapIndexed { index, text ->
            (if (index < pinned.size) "📌 " else "") +
                text.replace("\n", " ").take(70)
        }
        AlertDialog.Builder(this)
            .setTitle("Clipboard history")
            .setItems(labels.toTypedArray()) { _, which ->
                val text = all[which]
                val isPinned = text in settings.pinnedClips()
                AlertDialog.Builder(this)
                    .setTitle(text.replace("\n", " ").take(80))
                    .setItems(
                        arrayOf(
                            if (isPinned) "Unpin" else "Pin",
                            "Remove",
                            "Clear all"
                        )
                    ) { _, option ->
                        when (option) {
                            0 -> settings.togglePinClip(text)
                            1 -> settings.removeClipboardEntry(text)
                            else -> settings.clearClipboardHistory()
                        }
                        showClipboardDialog()
                    }
                    .setNegativeButton("Close", null)
                    .show()
            }
            .setNegativeButton("Close", null)
            .show()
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
