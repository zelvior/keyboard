package com.zelvior.keyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.ImageView
import android.widget.Switch
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt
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
    private var previewView: MiniPreview? = null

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
            setPadding(dp(16f), dp(16f), dp(16f), dp(28f))
            setBackgroundColor(screenBackground)
        }

        // Gradient header: logo, identity and quick facts.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(22f), dp(20f), dp(20f))
            background = primaryGradient().apply {
                cornerRadius = dp(24f).toFloat()
            }
        }
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logoView = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(58f), dp(58f))
        }
        val headerTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), 0, 0, 0)
        }
        val title = TextView(this).apply {
            text = "Zelvi Keyboard"
            textSize = 25f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        }
        val subtitle = TextView(this).apply {
            text = "Light, smooth typing for every Android"
            textSize = 14f
            setTextColor(0xDFFFFFFF.toInt())
        }
        headerTexts.addView(title)
        headerTexts.addView(subtitle)
        headerRow.addView(logoView)
        headerRow.addView(headerTexts)
        header.addView(headerRow)
        val headerMeta = TextView(this).apply {
            text = "\uD83C\uDF10 ${LanguageData.packs.size} languages" +
                "   \u00B7   \uD83D\uDE00 newest emojis" +
                "   \u00B7   \u26A1 Android 5+"
            textSize = 13f
            setTextColor(0xDFFFFFFF.toInt())
            setPadding(0, dp(14f), 0, 0)
        }
        header.addView(headerMeta)
        val versionView = TextView(this).apply {
            text = "Version ${appVersion()}"
            textSize = 12f
            setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20f).toFloat()
                setColor(0x33FFFFFF)
            }
            setPadding(dp(10f), dp(3f), dp(10f), dp(4f))
        }
        val versionParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        versionParams.topMargin = dp(10f)
        versionView.layoutParams = versionParams
        header.addView(versionView)
        root.addView(header)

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
            textSize = 15f
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            minimumHeight = dp(52f)
            background = primaryGradient().apply {
                cornerRadius = dp(14f).toFloat()
            }
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        }
        val chooseButton = Button(this).apply {
            text = "Choose as current keyboard"
            textSize = 15f
            isAllCaps = false
            setTextColor(foreground)
            minimumHeight = dp(52f)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14f).toFloat()
                setColor(if (night) 0xFF1C1E24.toInt() else 0xFFFFFFFF.toInt())
                setStroke(dp(1f), if (night) 0xFF2A2D34.toInt() else 0xFFE4E4EA.toInt())
            }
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

        // Live miniature preview: key height follows the length setting.
        val previewCard = cardBox(night)
        previewCard.addView(heading("\uD83D\uDE00  Preview", foreground))
        previewView = MiniPreview(night)
        previewCard.addView(
            previewView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        val previewCaption = TextView(this).apply {
            text = "Height follows your length setting below — in the " +
                "keyboard, tap the gear beside the suggestions to " +
                "change it live."
            textSize = 13f
            setTextColor(secondary)
            setPadding(0, dp(8f), 0, 0)
        }
        previewCard.addView(previewCaption)
        root.addView(previewCard)

        // Language
        val languageCard = cardBox(night)
        languageCard.addView(heading("\uD83C\uDF10  Language", foreground))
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
        languageCard.addView(languageGroup)
        root.addView(languageCard)

        // Appearance
        val appearanceCard = cardBox(night)
        appearanceCard.addView(heading("\uD83C\uDFA8  Appearance", foreground))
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
        appearanceCard.addView(themeGroup)
        root.addView(appearanceCard)

        // Behaviour toggles
        val typingCard = cardBox(night)
        typingCard.addView(heading("\u2328  Typing", foreground))
        typingCard.addView(toggle("Haptic feedback", settings.hapticsEnabled, foreground) {
            settings.hapticsEnabled = it
            if (it) Haptics.tick(window.decorView, strong = true)
        })
        typingCard.addView(toggle("Key press sound", settings.soundEnabled, foreground) {
            settings.soundEnabled = it
        })
        typingCard.addView(toggle("Autocorrect", settings.autocorrectEnabled, foreground) {
            settings.autocorrectEnabled = it
        })
        typingCard.addView(toggle("Swipe typing", settings.swipeEnabled, foreground) {
            settings.swipeEnabled = it
        })
        typingCard.addView(toggle("Key popup bubble", settings.popupEnabled, foreground) {
            settings.popupEnabled = it
        })
        typingCard.addView(toggle("Strong haptics", settings.strongHaptics, foreground) {
            settings.strongHaptics = it
            if (it) Haptics.tick(window.decorView, strong = true)
        })
        typingCard.addView(toggle("Number row", settings.numberRowEnabled, foreground) {
            settings.numberRowEnabled = it
        })
        root.addView(typingCard)

        // Size & placement — the keyboard adapts to the screen; these
        // options bias its size, length and position.
        val sizeCard = cardBox(night)
        sizeCard.addView(heading("\uD83D\uDCD0  Size & placement", foreground))
        sizeCard.addView(cycleRow(
            "One-handed & floating",
            { handModeLabel(settings.handMode.name) }
        ) {
            val modes = listOf("OFF", "LEFT", "RIGHT", "FLOAT")
            val next = modes[(modes.indexOf(settings.handMode.name) + 1) % modes.size]
            settings.handMode = com.zelvior.keyboard.engine.HandMode.valueOf(next)
        })
        sizeCard.addView(cycleRow(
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
        sizeCard.addView(cycleRow(
            "Keyboard length",
            { "${(settings.keyboardLengthScale * 100).roundToInt()}%" }
        ) {
            val steps = listOf(0.85f, 0.925f, 1.0f, 1.075f, 1.15f, 1.225f, 1.35f)
            val current = steps.minByOrNull {
                kotlin.math.abs(it - settings.keyboardLengthScale)
            } ?: 1.0f
            val nextIndex = (steps.indexOf(current) + 1) % steps.size
            settings.keyboardLengthScale = steps[nextIndex]
            previewView?.requestLayout()
            previewView?.invalidate()
        })
        root.addView(sizeCard)

        // Your data: shortcuts, clipboard history, learned words
        val dataCard = cardBox(night)
        dataCard.addView(heading("\uD83D\uDDC2  Your data", foreground))
        dataCard.addView(actionRow("Shortcuts") { showShortcutsDialog() })
        dataCard.addView(actionRow("Clipboard history") { showClipboardDialog() })
        dataCard.addView(actionRow("Forget learned words") {
            settings.clearLearnedWords()
            Toast.makeText(this, "Learned words cleared", Toast.LENGTH_SHORT)
                .show()
        })
        root.addView(dataCard)

        // Emoji assets
        val emojiCard = cardBox(night)
        emojiCard.addView(heading("\uD83D\uDE00  Emojis", foreground))
        emojiCard.addView(cycleRow(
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
        emojiCard.addView(emojiAssetsView)
        root.addView(emojiCard)

        val aboutCard = cardBox(night)
        aboutCard.addView(heading("\u2139  About", foreground))
        val aboutText = TextView(this).apply {
            text = "Zelvi Keyboard ${appVersion()}\n" +
                "One universal APK for armeabi-v7a and arm64-v8a, for " +
                "Android 5 and up.\n\n" +
                "No account, no tracking, no ads. Dictionaries, learned " +
                "words, shortcuts and clipboard history stay on this " +
                "device.\n\n" +
                "Emoji set: Noto Color Emoji (OFL-1.1) with Twemoji " +
                "(CC-BY 4.0) for the very newest glyphs."
            textSize = 14f
            setTextColor(secondary)
            setPadding(0, dp(2f), 0, dp(4f))
        }
        aboutCard.addView(aboutText)
        root.addView(aboutCard)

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

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
    } catch (_: Exception) {
        "1.0.0"
    }

    /** Teal-to-blue gradient used for the header and primary actions. */
    private fun primaryGradient(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColors(intArrayOf(0xFF0DB0B0.toInt(), 0xFF2563EB.toInt()))
        gradientType = GradientDrawable.LINEAR_GRADIENT
        orientation = GradientDrawable.Orientation.BL_TR
    }

    /** Rounded card section container with spacing from siblings. */
    private fun cardBox(night: Boolean): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(12f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18f).toFloat()
                setColor(if (night) 0xFF1C1E24.toInt() else 0xFFFFFFFF.toInt())
                setStroke(
                    dp(1f),
                    if (night) 0xFF2A2D34.toInt() else 0xFFE4E4EA.toInt()
                )
            }
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = dp(16f)
        box.layoutParams = params
        return box
    }

    private fun heading(
        text: String,
        foreground: Int
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = 17f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(foreground)
        val density = resources.displayMetrics.density
        setPadding(0, dp(4f), 0, dp(10f))
        gravity = Gravity.START
    }

    private fun toggle(
        label: String,
        initial: Boolean,
        foreground: Int,
        onChanged: (Boolean) -> Unit
    ): Switch = Switch(this).apply {
        text = label
        textSize = 16f
        setTextColor(foreground)
        isChecked = initial
        minimumHeight = dp(50f)
        setPadding(0, dp(4f), 0, dp(4f))
        setOnCheckedChangeListener { _, checked -> onChanged(checked) }
    }

    private fun refreshStatus() {
        previewView?.requestLayout()
        previewView?.invalidate()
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

    /**
     * Miniature live preview of the keyboard surface. Key height
     * follows the length setting, so dragging the value below visibly
     * stretches or compresses the preview.
     */
    private inner class MiniPreview(private val darkPreview: Boolean) :
        View(this@MainActivity) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()

        private fun drawKey(
            canvas: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int
        ) {
            paint.color = color
            rect.set(x, y, x + w, y + h)
            canvas.drawRoundRect(rect, dp(5f).toFloat(), dp(5f).toFloat(), paint)
        }

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val len = settings.keyboardLengthScale
            val keyH = dp(30f) * len
            val total = dp(12f) + dp(18f) + dp(8f) +
                3 * (keyH + dp(5f)) + (dp(24f) * len + dp(8f)) + dp(10f)
            val width = if (MeasureSpec.getMode(widthSpec) ==
                MeasureSpec.UNSPECIFIED
            ) {
                dp(330f).toInt()
            } else {
                MeasureSpec.getSize(widthSpec)
            }
            setMeasuredDimension(width, total.toInt())
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val len = settings.keyboardLengthScale
            val surface = if (darkPreview) 0xFF17191F.toInt() else 0xFFECECF1.toInt()
            paint.color = surface
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawRoundRect(rect, dp(16f).toFloat(), dp(16f).toFloat(), paint)

            val key = if (darkPreview) 0xFF3A3D46.toInt() else 0xFFFFFFFF.toInt()
            val special = if (darkPreview) 0xFF2A2D34.toInt() else 0xFFD9D9E0.toInt()
            val enter = 0xFF2563EB.toInt()
            val pad = dp(10f).toFloat()
            val gap = dp(5f).toFloat()
            val avail = width - 2 * pad

            // Suggestion bar strip with a gear dot at the right end.
            var y = pad + dp(2f)
            drawKey(canvas, pad, y, avail, dp(18f).toFloat(), key)
            paint.color = special
            val gearR = dp(5f).toFloat()
            canvas.drawCircle(width - pad - dp(14f), y + dp(9f), gearR, paint)
            y += dp(18f) + dp(8f)

            val keyH = dp(30f) * len
            val rows = listOf(10, 9, 7)
            rows.forEach { count ->
                val keyW = (avail - gap * (count - 1)) / count
                var x = pad
                for (i in 0 until count) {
                    drawKey(canvas, x, y, keyW, keyH, key)
                    x += keyW + gap
                }
                y += keyH + gap
            }
            y += dp(3f)
            val bottomH = dp(24f) * len
            val w1 = avail * 0.16f
            val w2 = avail * 0.58f
            val w3 = avail - w1 - w2 - 2 * gap
            drawKey(canvas, pad, y, w1, bottomH, special)
            drawKey(canvas, pad + w1 + gap, y, w2, bottomH, key)
            drawKey(canvas, pad + w1 + gap + w2 + gap, y, w3, bottomH, enter)
        }
    }
}
