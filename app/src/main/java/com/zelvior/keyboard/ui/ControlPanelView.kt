package com.zelvior.keyboard.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.zelvior.keyboard.KeyboardSettings
import com.zelvior.keyboard.engine.HandMode
import com.zelvior.keyboard.engine.LanguageData
import kotlin.math.roundToInt

/**
 * Control panel that lives INSIDE the keyboard window (swapped in place
 * of the keys), instead of an external dialog/app screen. Pages:
 * main controls, language chooser, clipboard history.
 *
 * State is read live from [KeyboardSettings]; mutations go through the
 * callbacks into the IME service, which applies them to the keyboard.
 */
class ControlPanelView(context: Context) : LinearLayout(context) {

    var onClose: (() -> Unit)? = null
    var onLanguagePicked: ((String) -> Unit)? = null
    var onHandModeCycled: (() -> Unit)? = null
    var onLengthDelta: ((Float) -> Unit)? = null
    var onSizeCycled: (() -> Unit)? = null
    var onNumberRowToggled: (() -> Unit)? = null
    var onVoiceToggle: (() -> Unit)? = null
    var onClipboardPicked: ((String) -> Unit)? = null
    var onEmojiSearch: (() -> Unit)? = null
    var onOpenSettings: (() -> Unit)? = null
    var voiceActiveProvider: (() -> Boolean)? = null

    var dark: Boolean = false
        set(value) {
            field = value
            refresh()
        }

    private enum class Page { MAIN, LANGUAGE, CLIPBOARD }

    private var page = Page.MAIN
    private val prefs = KeyboardSettings(context)
    private val density = resources.displayMetrics.density
    private val content = LinearLayout(context)
    private val titleView = TextView(context)

    private fun dp(value: Float): Int = (value * density).toInt()

    private val bgColor: Int get() =
        if (dark) 0xFF111318.toInt() else 0xFFD9DBE0.toInt()
    private val textColor: Int get() =
        if (dark) 0xFFFFFFFF.toInt() else 0xFF111318.toInt()
    private val subColor: Int get() =
        if (dark) 0xFFAEAEB2.toInt() else 0xFF6E6E73.toInt()
    private val dividerColor: Int get() =
        if (dark) 0xFF2A2D34.toInt() else 0xFFC3C5CD.toInt()

    init {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(bgColor)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52f)
            setPadding(dp(10f), 0, dp(6f), 0)
        }
        val back = TextView(context).apply {
            text = "‹"
            textSize = 26f
            gravity = Gravity.CENTER
            minWidth = dp(44f)
            minimumHeight = dp(48f)
            setOnClickListener {
                if (page != Page.MAIN) {
                    page = Page.MAIN
                    refresh()
                } else {
                    onClose?.invoke()
                }
            }
        }
        titleView.textSize = 17f
        setTypeface(titleView, android.graphics.Typeface.BOLD)
        val close = TextView(context).apply {
            text = "✕"
            textSize = 17f
            gravity = Gravity.CENTER
            minWidth = dp(48f)
            minimumHeight = dp(48f)
            setOnClickListener { onClose?.invoke() }
        }
        header.addView(back)
        header.addView(
            titleView,
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(close)
        addView(header)

        val divider = View(context).apply { setBackgroundColor(dividerColor) }
        addView(divider, LayoutParams(LayoutParams.MATCH_PARENT, dp(1f)))

        content.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(content)
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        refresh()
    }

    private fun setTypeface(view: TextView, typeface: android.graphics.Typeface) {
        view.setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    /** Rebuilds the rows for the current theme/page. Call on show. */
    fun refresh() {
        setBackgroundColor(bgColor)
        titleView.setTextColor(textColor)
        titleView.text = when (page) {
            Page.MAIN -> "Keyboard controls"
            Page.LANGUAGE -> "Keyboard language"
            Page.CLIPBOARD -> "Clipboard history"
        }
        content.removeAllViews()
        when (page) {
            Page.MAIN -> buildMain()
            Page.LANGUAGE -> buildLanguages()
            Page.CLIPBOARD -> buildClipboard()
        }
    }

    // -- row builders ---------------------------------------------------------

    private fun divider() {
        val line = View(context).apply {
            setBackgroundColor(dividerColor)
        }
        val params = LayoutParams(LayoutParams.MATCH_PARENT, dp(1f))
        params.leftMargin = dp(20f)
        content.addView(line, params)
    }

    private fun valueRow(
        title: String, value: String, onClick: () -> Unit
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(54f)
            setPadding(dp(20f), 0, dp(20f), 0)
            setOnClickListener { onClick() }
        }
        val titleView = TextView(context).apply {
            text = title
            textSize = 16f
            setTextColor(textColor)
        }
        val valueView = TextView(context).apply {
            text = value
            textSize = 15f
            setTextColor(subColor)
            gravity = Gravity.END
        }
        row.addView(
            titleView,
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(valueView)
        content.addView(row)
        divider()
    }

    private fun textRow(text: String, sub: String? = null, onClick: () -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(54f)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(8f))
            setOnClickListener { onClick() }
        }
        val main = TextView(context).apply {
            this.text = text
            textSize = 15f
            maxLines = 2
            setTextColor(textColor)
        }
        row.addView(main)
        if (sub != null) {
            val subView = TextView(context).apply {
                this.text = sub
                textSize = 12f
                setTextColor(subColor)
            }
            row.addView(subView)
        }
        content.addView(row)
        divider()
    }

    private fun handLabel(): String = when (prefs.handMode) {
        HandMode.OFF -> "Off"
        HandMode.LEFT -> "Left-handed"
        HandMode.RIGHT -> "Right-handed"
        HandMode.FLOAT -> "Floating"
    }

    private fun sizeLabel(): String = when {
        prefs.keyboardScale < 0.95f -> "Small"
        prefs.keyboardScale > 1.05f -> "Large"
        else -> "Default"
    }

    private fun lengthLabel(): String =
        "${(prefs.keyboardLengthScale * 100).roundToInt()}%"

    // -- pages ------------------------------------------------------------------

    private fun buildMain() {
        val pack = LanguageData.byId(prefs.languageId)
        valueRow("Language", "${pack.nativeName} (${pack.displayName}) ›") {
            page = Page.LANGUAGE
            refresh()
        }
        valueRow("One-handed & floating", handLabel()) {
            onHandModeCycled?.invoke()
            refresh()
        }

        // Keyboard length stepper (live).
        val lenRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(54f)
            setPadding(dp(20f), 0, dp(12f), 0)
        }
        val lenTitle = TextView(context).apply {
            text = "Keyboard length"
            textSize = 16f
            setTextColor(textColor)
        }
        fun stepButton(symbol: String, delta: Float): TextView =
            TextView(context).apply {
                text = symbol
                textSize = 24f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                minWidth = dp(48f)
                minimumHeight = dp(48f)
                setOnClickListener {
                    onLengthDelta?.invoke(delta)
                    refresh()
                }
            }
        val lenValue = TextView(context).apply {
            text = lengthLabel()
            textSize = 15f
            setTextColor(subColor)
            gravity = Gravity.CENTER
            minWidth = dp(56f)
        }
        lenRow.addView(
            lenTitle,
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        )
        lenRow.addView(stepButton("−", -0.05f))
        lenRow.addView(lenValue)
        lenRow.addView(stepButton("+", 0.05f))
        content.addView(lenRow)
        divider()

        valueRow("Keyboard size", sizeLabel()) {
            onSizeCycled?.invoke()
            refresh()
        }
        valueRow("Number row", if (prefs.numberRowEnabled) "On" else "Off") {
            onNumberRowToggled?.invoke()
            refresh()
        }
        val listening = voiceActiveProvider?.invoke() == true
        valueRow("Voice typing", if (listening) "Listening…" else "Start ›") {
            onVoiceToggle?.invoke()
        }
        valueRow("Clipboard history", "›") {
            page = Page.CLIPBOARD
            refresh()
        }
        valueRow("Search emoji", "›") {
            onEmojiSearch?.invoke()
        }
        valueRow("Full settings", "›") {
            onOpenSettings?.invoke()
        }
    }

    private fun buildLanguages() {
        LanguageData.packs.forEach { pack ->
            val check = if (pack.id == prefs.languageId) "✓  " else "     "
            textRow("$check${pack.nativeName}  ·  ${pack.displayName}") {
                onLanguagePicked?.invoke(pack.id)
                refresh()
            }
        }
    }

    private fun buildClipboard() {
        val pinned = prefs.pinnedClips()
        val history = prefs.clipboardHistory().filter { it !in pinned }
        val all = pinned + history
        if (all.isEmpty()) {
            textRow("Nothing copied yet", "Text you copy will appear here.") {}
            return
        }
        all.forEachIndexed { index, text ->
            val isPinned = index < pinned.size
            textRow(
                text.replace("\n", " "),
                if (isPinned) "Pinned — tap to insert" else "Tap to insert"
            ) {
                onClipboardPicked?.invoke(text)
            }
        }
    }
}
