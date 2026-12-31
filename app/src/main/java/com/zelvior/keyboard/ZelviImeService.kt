package com.zelvior.keyboard

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.zelvior.keyboard.data.EmojiData
import com.zelvior.keyboard.engine.Dictionary
import com.zelvior.keyboard.engine.HandMode
import com.zelvior.keyboard.engine.LanguageData
import com.zelvior.keyboard.engine.MathEngine
import com.zelvior.keyboard.ui.EmojiKeyboardView
import com.zelvior.keyboard.ui.KeyboardCallback
import com.zelvior.keyboard.ui.KeyboardView
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Zelvi Keyboard's input method service.
 *
 * The heavy lifting (drawing, touch, swipe, animations) lives in
 * [KeyboardView]; this class owns the editor connection: committing text,
 * autocorrect, suggestions, cursor movement, language switching, the
 * emoji page and voice typing.
 */
class ZelviImeService : InputMethodService(), KeyboardCallback {

    private lateinit var settings: KeyboardSettings

    private var rootView: FrameLayout? = null
    private var keyboardView: KeyboardView? = null
    private var emojiView: EmojiKeyboardView? = null
    private var showingEmoji = false

    private var currentEditorInfo: EditorInfo? = null
    private var fieldSuggestionsEnabled = true
    private var fieldAutocorrectEnabled = true
    private var fieldAutoShiftEnabled = true
    private var fieldTrailingSpace = true

    @Volatile
    private var activeDictionary: Dictionary? = null
    private val dictionaries = HashMap<String, Dictionary>()

    /** Math hit currently shown in the suggestion bar, if any. */
    private var pendingMath: MathEngine.Hit? = null

    private var clipboardManager: ClipboardManager? = null
    private val clipboardListener =
        ClipboardManager.OnPrimaryClipChangedListener {
            captureClipboard()
        }

    // -- lifecycle -----------------------------------------------------------

    override fun onCreate() {
        super.onCreate()
        settings = KeyboardSettings(this)
        loadDictionaryAsync(settings.languageId)
        try {
            val manager = getSystemService(CLIPBOARD_SERVICE)
                as? ClipboardManager
            clipboardManager = manager
            manager?.addPrimaryClipChangedListener(clipboardListener)
        } catch (_: Exception) {
        }
    }

    override fun onCreateInputView(): View {
        rootView?.let { return it }

        val root = FrameLayout(this)
        val keyboard = KeyboardView(this).apply {
            callback = this@ZelviImeService
            settings = this@ZelviImeService.settings
            decodeSwipe = { visited ->
                activeDictionary?.swipeDecode(visited) ?: visited
            }
        }
        keyboardView = keyboard

        val emoji = EmojiKeyboardView(this, settings).apply {
            onBack = { showLetters() }
            onDelete = { deleteLastGrapheme() }
            onEmojiSelected = { emojiText -> insertEmoji(emojiText) }
            onSearchClicked = { launchEmojiSearch() }
        }
        emojiView = emoji

        root.addView(
            keyboard,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        root.addView(
            emoji,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        emoji.visibility = View.GONE
        rootView = root
        applyThemeAndPack()
        return root
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentEditorInfo = info
        applyThemeAndPack()
        configureForField(info)
        showLetters(updateWindow = false)

        keyboardView?.let { keyboard ->
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            keyboard.enterIsAction =
                action != EditorInfo.IME_ACTION_UNSPECIFIED &&
                    action != EditorInfo.IME_ACTION_NONE
            keyboard.enterLabel = when (action) {
                EditorInfo.IME_ACTION_SEARCH -> "search"
                EditorInfo.IME_ACTION_GO -> "go"
                EditorInfo.IME_ACTION_DONE -> "done"
                EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_PREVIOUS -> "next"
                else -> "return"
            }
            keyboard.suggestionsEnabled = fieldSuggestionsEnabled
            if (fieldAutoShiftEnabled && isAtSentenceStart()) {
                keyboard.requestAutoShift()
            } else {
                keyboard.clearShift()
            }
        }

        updateSuggestions()

        EmojiSearchBridge.pendingEmoji?.let { emoji ->
            EmojiSearchBridge.pendingEmoji = null
            insertEmoji(emoji)
        }
        emojiView?.refreshRecents()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        stopVoice()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyThemeAndPack()
    }

    override fun onDestroy() {
        try {
            clipboardManager?.removePrimaryClipChangedListener(
                clipboardListener
            )
        } catch (_: Exception) {
        }
        stopVoice()
        super.onDestroy()
    }

    // -- field configuration ---------------------------------------------------

    private fun configureForField(info: EditorInfo) {
        val inputType = info.inputType
        val typeClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION

        val isPassword =
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val isEmailOrUrl =
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT

        fieldSuggestionsEnabled = !isPassword &&
            typeClass != InputType.TYPE_CLASS_NUMBER &&
            typeClass != InputType.TYPE_CLASS_PHONE &&
            typeClass != InputType.TYPE_CLASS_DATETIME
        fieldAutocorrectEnabled = !isPassword && !isEmailOrUrl &&
            typeClass == InputType.TYPE_CLASS_TEXT
        fieldAutoShiftEnabled = !isPassword && !isEmailOrUrl &&
            typeClass == InputType.TYPE_CLASS_TEXT
        fieldTrailingSpace = !isPassword && !isEmailOrUrl &&
            typeClass == InputType.TYPE_CLASS_TEXT

        val keyboard = keyboardView ?: return
        if (typeClass == InputType.TYPE_CLASS_NUMBER ||
            typeClass == InputType.TYPE_CLASS_PHONE ||
            typeClass == InputType.TYPE_CLASS_DATETIME
        ) {
            keyboard.setModeSymbols()
        } else {
            keyboard.resetToLetters()
        }
    }

    private fun applyThemeAndPack() {
        val keyboard = keyboardView ?: return
        val pack = LanguageData.byId(settings.languageId)
        if (keyboard.pack.id != pack.id) {
            keyboard.pack = pack
            loadDictionaryAsync(pack.id)
        }
        val dark = settings.isDark(this)
        keyboard.dark = dark
        keyboard.handMode = settings.handMode
        keyboard.numberRowEnabled = settings.numberRowEnabled
        keyboard.refreshAdaptiveMetrics()
        emojiView?.dark = dark
        emojiView?.defaultSkinTone = settings.defaultSkinTone
    }

    // -- dictionary --------------------------------------------------------------

    private fun loadDictionaryAsync(packId: String) {
        val pack = LanguageData.byId(packId)
        val asset = pack.dictionaryAsset ?: run {
            if (settings.languageId == packId) activeDictionary = null
            return
        }
        synchronized(dictionaries) {
            dictionaries[packId]?.let { dictionary ->
                if (settings.languageId == packId) activeDictionary = dictionary
                return
            }
        }
        Thread {
            try {
                val dictionary = assets.open(asset).use { stream ->
                    Dictionary.load(stream)
                }
                settings.learnedWords().forEach { dictionary.addLearnedWord(it) }
                synchronized(dictionaries) { dictionaries[packId] = dictionary }
                if (settings.languageId == packId) activeDictionary = dictionary
                keyboardView?.post { updateSuggestions() }
            } catch (_: Exception) {
                // No dictionary for this pack yet; typing still works.
            }
        }.start()
    }

    // -- KeyboardCallback ---------------------------------------------------------

    override fun onLetter(ch: Char) {
        val ic = currentInputConnection ?: return
        if (ch in ".!?,") {
            if (!expandSnippetIfAny(ic)) {
                autocorrectCurrentWord(ic)
            }
        }
        ic.commitText(ch.toString(), 1)
        afterTextChange()
    }

    override fun onWord(word: String) {
        if (word.isEmpty()) return
        val ic = currentInputConnection ?: return
        replaceCurrentWordWith(word)
        if (fieldTrailingSpace) {
            ic.commitText(" ", 1)
        }
        afterTextChange()
    }

    override fun onDeleteKey() {
        deleteLastGrapheme()
        updateSuggestions()
    }

    override fun onSpaceKey() {
        val ic = currentInputConnection ?: return
        val typed = wordBeforeCursor(ic)
        val expanded = expandSnippetIfAny(ic)
        var corrected = false
        if (!expanded) {
            corrected = autocorrectCurrentWord(ic)
            if (!corrected) {
                learnTypedWord(typed)
            }
        }
        ic.commitText(" ", 1)
        afterTextChange()
    }

    /** Expand a user shortcut (e.g. "addr" -> address). Returns true if applied. */
    private fun expandSnippetIfAny(ic: InputConnection): Boolean {
        val typed = wordBeforeCursor(ic)
        if (typed.isEmpty()) return false
        val expansion = settings.snippets()[typed.lowercase()] ?: return false
        replaceCurrentWordWith(expansion)
        return true
    }

    /** Autocorrect the word before the cursor, preserving its casing. */
    private fun autocorrectCurrentWord(ic: InputConnection): Boolean {
        if (!fieldAutocorrectEnabled || !settings.autocorrectEnabled) {
            return false
        }
        val typed = wordBeforeCursor(ic)
        if (typed.length < 3) return false
        val correction = activeDictionary?.autocorrect(typed) ?: return false
        replaceCurrentWordWith(Dictionary.matchCase(typed, correction))
        return true
    }

    private fun learnTypedWord(word: String) {
        val dictionary = activeDictionary ?: return
        if (word.length >= 3 && word.all { it.isLetter() } &&
            !dictionary.contains(word)
        ) {
            settings.addLearnedWord(word)
            dictionary.addLearnedWord(word)
        }
    }

    override fun moveCursor(delta: Int) {
        val ic = currentInputConnection ?: return
        val extracted = extractedText(ic) ?: return
        val start = extracted.selectionStart
        val end = extracted.selectionEnd
        val textLength = extracted.text?.length ?: 0
        val target = if (start != end) {
            if (delta < 0) start else end
        } else {
            (start + delta).coerceIn(0, textLength)
        }
        ic.setSelection(target, target)
    }

    override fun onEnterKey() {
        val ic = currentInputConnection ?: return
        val info = currentEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        if (action != EditorInfo.IME_ACTION_UNSPECIFIED &&
            action != EditorInfo.IME_ACTION_NONE
        ) {
            ic.performEditorAction(action)
        } else {
            ic.commitText("\n", 1)
        }
        afterTextChange()
    }

    override fun onEmojiKey() {
        showEmoji()
    }

    override fun onSettingsKey() {
        showControlPanel()
    }

    override fun onOneHandedModeChanged(mode: HandMode) {
        settings.handMode = mode
    }

    override fun onSuggestionClicked(word: String) {
        val ic = currentInputConnection ?: return
        val math = pendingMath
        if (word.startsWith("= ") && math != null) {
            ic.commitText(" = " + math.formatted, 1)
            pendingMath = null
            afterTextChange()
            return
        }
        replaceCurrentWordWith(word)
        if (fieldTrailingSpace) {
            ic.commitText(" ", 1)
        }
        afterTextChange()
    }

    // -- text helpers --------------------------------------------------------------

    private fun extractedText(ic: InputConnection): ExtractedText? = try {
        ic.getExtractedText(ExtractedTextRequest(), 0)
    } catch (_: Exception) {
        null
    }

    private fun textBeforeCursor(ic: InputConnection): String {
        val extracted = extractedText(ic) ?: return ""
        val text = extracted.text ?: return ""
        val end = extracted.selectionStart.coerceIn(0, text.length)
        val from = max(0, end - 64)
        return text.subSequence(from, end).toString()
    }

    private fun wordBeforeCursor(ic: InputConnection): String {
        val extracted = extractedText(ic) ?: return ""
        val text = extracted.text ?: return ""
        val end = extracted.selectionStart.coerceIn(0, text.length)
        val from = max(0, end - 64)
        val before = text.subSequence(from, end)
        var index = before.length
        while (index > 0) {
            val ch = before[index - 1]
            if (ch.isLetterOrDigit() || ch == '\'' || ch == '’') {
                index--
            } else {
                break
            }
        }
        return before.subSequence(index, before.length).toString()
    }

    private fun replaceCurrentWordWith(word: String) {
        val ic = currentInputConnection ?: return
        try {
            ic.beginBatchEdit()
            val extracted = extractedText(ic)
            if (extracted != null && extracted.selectionStart != extracted.selectionEnd) {
                // Committing over an active selection replaces it.
                ic.commitText(word, 1)
                return
            }
            val length = wordBeforeCursor(ic).length
            if (length > 0) {
                ic.deleteSurroundingText(length, 0)
            }
            ic.commitText(word, 1)
        } finally {
            try {
                ic.endBatchEdit()
            } catch (_: Exception) {
            }
        }
    }

    private fun deleteLastGrapheme() {
        val ic = currentInputConnection ?: return
        val extracted = extractedText(ic)
        if (extracted != null && extracted.selectionStart != extracted.selectionEnd) {
            val length =
                kotlin.math.abs(extracted.selectionEnd - extracted.selectionStart)
            if (length > 0) ic.deleteSurroundingText(length, 0)
            updateSuggestions()
            return
        }
        val text = extracted?.text
        if (text.isNullOrEmpty()) {
            ic.sendKeyEvent(
                android.view.KeyEvent(
                    android.view.KeyEvent.ACTION_DOWN,
                    android.view.KeyEvent.KEYCODE_DEL
                )
            )
            return
        }
        val end = extracted.selectionStart.coerceIn(0, text.length)
        val from = max(0, end - 48)
        val suffix = text.subSequence(from, end).toString()
        val length = EmojiData.lastGraphemeLength(suffix)
        if (length > 0) {
            ic.deleteSurroundingText(length, 0)
        }
        updateSuggestions()
    }

    private fun isAtSentenceStart(): Boolean {
        val ic = currentInputConnection ?: return false
        val extracted = extractedText(ic) ?: return false
        val text = extracted.text ?: return true
        val end = extracted.selectionStart.coerceIn(0, text.length)
        val from = max(0, end - 16)
        val before = text.subSequence(from, end).toString().trimEnd()
        if (before.isEmpty()) return true
        val last = before.last()
        return last == '.' || last == '!' || last == '?' || last == '\n'
    }

    private fun updateAutoShift() {
        if (!fieldAutoShiftEnabled) return
        if (isAtSentenceStart()) {
            keyboardView?.requestAutoShift()
        }
    }

    private fun afterTextChange() {
        updateSuggestions()
        updateAutoShift()
    }

    private fun updateSuggestions() {
        val keyboard = keyboardView ?: return
        if (!fieldSuggestionsEnabled || showingEmoji) {
            keyboard.suggestions = emptyList()
            pendingMath = null
            return
        }
        val ic = currentInputConnection ?: run {
            keyboard.suggestions = emptyList()
            pendingMath = null
            return
        }
        pendingMath = null

        // Math first: "2+2", "200-10%", "20% of 300" -> "= 4" style hit.
        val before = textBeforeCursor(ic)
        val maybeMath = before.any { it.isDigit() } &&
            before.any { it in "+-*/×÷%^" || it == '(' }
        if (maybeMath) {
            val hit = MathEngine.detect(before)
            val alreadyShown = hit != null &&
                before.trimEnd().endsWith("= " + hit.formatted)
            if (hit != null && !alreadyShown) {
                pendingMath = hit
                val wordSuggestions = activeDictionary
                    ?.suggestions(wordBeforeCursor(ic), 2)
                    .orEmpty()
                    .filter { it != hit.formatted }
                keyboard.suggestions =
                    listOf("= " + hit.formatted) + wordSuggestions
                return
            }
        }

        val word = wordBeforeCursor(ic)
        val dictionary = activeDictionary
        keyboard.suggestions = when {
            dictionary == null -> emptyList()
            word.isNotEmpty() -> dictionary.suggestions(word, 9)
            else -> {
                // Nothing typed yet: offer frequent starter words,
                // capitalising "i" at the start of a sentence.
                val sentenceStart = isAtSentenceStart()
                dictionary.topWords(3).map { top ->
                    if (sentenceStart && top == "i") "I" else top
                }
            }
        }
    }

    // -- emoji / language pages ------------------------------------------------------

    private fun showEmoji() {
        val root = rootView ?: return
        showingEmoji = true
        keyboardView?.visibility = View.GONE
        emojiView?.visibility = View.VISIBLE
        emojiView?.refreshRecents()
        root.requestLayout()
        setInputView(root)
        updateSuggestions()
    }

    private fun showLetters(updateWindow: Boolean = true) {
        val root = rootView ?: return
        showingEmoji = false
        emojiView?.visibility = View.GONE
        keyboardView?.visibility = View.VISIBLE
        root.requestLayout()
        if (updateWindow) setInputView(root)
    }

    private fun insertEmoji(emoji: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(emoji, 1)
        settings.addEmojiRecent(emoji)
        emojiView?.refreshRecents()
    }

    private fun launchEmojiSearch() {
        try {
            val intent = Intent(this, EmojiSearchActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                this, "Could not open emoji search", Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun captureClipboard() {
        try {
            val clip = clipboardManager?.primaryClip ?: return
            if (clip.itemCount == 0) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    val extras = clip.description?.extras
                    if (extras != null &&
                        extras.getBoolean(
                            "android.content.extra.IS_SENSITIVE"
                        )
                    ) {
                        return
                    }
                } catch (_: Exception) {
                }
            }
            val text = clip.getItemAt(0).coerceToText(this)?.toString()
                ?: return
            val trimmed = text.trim()
            if (trimmed.isNotEmpty()) {
                settings.addClipboardHistory(trimmed.take(2000))
            }
        } catch (_: Exception) {
        }
    }

    private fun showClipboardHistory() {
        val pinned = settings.pinnedClips()
        val history = settings.clipboardHistory().filter { it !in pinned }
        val all = pinned + history
        if (all.isEmpty()) {
            Toast.makeText(
                this,
                "Clipboard history is empty — copy some text first",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val labels = all.mapIndexed { index, text ->
            val prefix = if (index < pinned.size) "📌 " else ""
            prefix + text.replace("\n", " ").take(70)
        }.toTypedArray()
        try {
            AlertDialog.Builder(this)
                .setTitle("Clipboard history")
                .setItems(labels) { dialog, which ->
                    dialog.dismiss()
                    showClipboardItem(all[which])
                }
                .setNegativeButton("Cancel", null)
                .show()
        } catch (_: Exception) {
        }
    }

    private fun showClipboardItem(text: String) {
        val pinned = text in settings.pinnedClips()
        val options = arrayOf(
            "Insert text",
            if (pinned) "Unpin" else "Pin",
            "Remove"
        )
        try {
            AlertDialog.Builder(this)
                .setTitle(text.replace("\n", " ").take(80))
                .setItems(options) { dialog, which ->
                    dialog.dismiss()
                    when (which) {
                        0 -> {
                            currentInputConnection?.commitText(text, 1)
                            afterTextChange()
                        }
                        1 -> {
                            val nowPinned = settings.togglePinClip(text)
                            Toast.makeText(
                                this,
                                if (nowPinned) "Pinned" else "Unpinned",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        else -> {
                            settings.removeClipboardEntry(text)
                            Toast.makeText(
                                this, "Removed", Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        } catch (_: Exception) {
        }
    }

    /**
     * The single control panel behind the gear button beside the
     * suggestions: language, placement, keyboard length (live stepper),
     * voice, clipboard, emoji search and full settings.
     */
    private fun showControlPanel() {
        val dark = settings.isDark(this)
        val textColor = if (dark) 0xFFFFFFFF.toInt() else 0xFF111318.toInt()
        val subColor = if (dark) 0xFFAEAEB2.toInt() else 0xFF6E6E73.toInt()
        val density = resources.displayMetrics.density
        fun pdp(v: Float): Int = (v * density).toInt()

        fun handLabel(): String = when (settings.handMode) {
            HandMode.OFF -> "Off"
            HandMode.LEFT -> "Left-handed"
            HandMode.RIGHT -> "Right-handed"
            HandMode.FLOAT -> "Floating"
        }

        fun sizeLabel(): String = when {
            settings.keyboardScale < 0.95f -> "Small"
            settings.keyboardScale > 1.05f -> "Large"
            else -> "Default"
        }

        fun lengthLabel(): String =
            "${(settings.keyboardLengthScale * 100).roundToInt()}%"

        var dialogRef: AlertDialog? = null
        fun tick() {
            keyboardView?.let { Haptics.tick(it, strong = true) }
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, pdp(6f), 0, pdp(6f))
        }

        // Generic "title .. value" row; tapping runs [onTap] which may
        // refresh the value label.
        fun valueRow(
            title: String,
            value: () -> String,
            onTap: (TextView) -> Unit
        ): TextView {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = pdp(52f)
                setPadding(pdp(20f), 0, pdp(20f), 0)
            }
            val titleView = TextView(this).apply {
                text = title
                textSize = 16f
                setTextColor(textColor)
            }
            val valueView = TextView(this).apply {
                text = value()
                textSize = 15f
                setTextColor(subColor)
                gravity = Gravity.END
            }
            row.addView(
                titleView,
                LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            row.addView(
                valueView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            row.setOnClickListener { onTap(valueView) }
            box.addView(row)
            return valueView
        }

        valueRow("Language", {
            val pack = LanguageData.byId(settings.languageId)
            "${pack.nativeName} ›"
        }) {
            dialogRef?.dismiss()
            showLanguageChooser()
        }

        valueRow("One-handed & floating", { handLabel() }) { valueView ->
            val order = listOf(
                HandMode.OFF, HandMode.LEFT, HandMode.RIGHT, HandMode.FLOAT
            )
            val next = order[(order.indexOf(settings.handMode) + 1) %
                order.size]
            settings.handMode = next
            applyThemeAndPack()
            valueView.text = handLabel()
            tick()
        }

        // Keyboard length stepper: edits live, persists immediately.
        run {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = pdp(52f)
                setPadding(pdp(20f), 0, pdp(12f), 0)
            }
            val titleView = TextView(this).apply {
                text = "Keyboard length"
                textSize = 16f
                setTextColor(textColor)
            }
            val valueView = TextView(this).apply {
                text = lengthLabel()
                textSize = 15f
                setTextColor(subColor)
                gravity = Gravity.CENTER
                minWidth = pdp(56f)
            }
            fun stepButton(symbol: String, delta: Float): TextView =
                TextView(this).apply {
                    text = symbol
                    textSize = 22f
                    setTextColor(textColor)
                    gravity = Gravity.CENTER
                    minWidth = pdp(48f)
                    minimumHeight = pdp(48f)
                    setOnClickListener {
                        settings.keyboardLengthScale =
                            (settings.keyboardLengthScale + delta)
                                .coerceIn(0.85f, 1.35f)
                        valueView.text = lengthLabel()
                        keyboardView?.refreshAdaptiveMetrics()
                        tick()
                    }
                }
            row.addView(
                titleView,
                LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            row.addView(stepButton("−", -0.05f))
            row.addView(valueView)
            row.addView(stepButton("+", 0.05f))
            box.addView(row)
        }

        valueRow("Keyboard size", { sizeLabel() }) { valueView ->
            settings.keyboardScale = when {
                settings.keyboardScale < 0.95f -> 1.0f
                settings.keyboardScale < 1.05f -> 1.1f
                else -> 0.9f
            }
            applyThemeAndPack()
            valueView.text = sizeLabel()
            tick()
        }

        valueRow("Number row", {
            if (settings.numberRowEnabled) "On" else "Off"
        }) { valueView ->
            settings.numberRowEnabled = !settings.numberRowEnabled
            applyThemeAndPack()
            valueView.text = if (settings.numberRowEnabled) "On" else "Off"
            tick()
        }

        valueRow("Voice typing", {
            if (voiceActive) "Listening…" else "Start ›"
        }) {
            dialogRef?.dismiss()
            toggleVoice()
        }

        valueRow("Clipboard history", { "›" }) {
            dialogRef?.dismiss()
            showClipboardHistory()
        }

        valueRow("Search emoji", { "›" }) {
            dialogRef?.dismiss()
            launchEmojiSearch()
        }

        valueRow("Full settings", { "›" }) {
            dialogRef?.dismiss()
            openSettings()
        }

        try {
            dialogRef = AlertDialog.Builder(this)
                .setTitle("Keyboard controls")
                .setView(box)
                .setNegativeButton("Close", null)
                .show()
        } catch (_: Exception) {
            openSettings()
        }
    }

    private fun showLanguageChooser() {
        val packs = LanguageData.packs
        val labels = packs.mapIndexed { index, pack ->
            val check = if (pack.id == settings.languageId) "✓ " else "   "
            "${check}${pack.nativeName} (${pack.displayName})"
        }.toTypedArray()
        val current = packs.indexOfFirst { it.id == settings.languageId }
            .coerceAtLeast(0)
        try {
            AlertDialog.Builder(this)
                .setTitle("Keyboard language")
                .setSingleChoiceItems(labels, current) { dialog, which ->
                    val pack = packs[which]
                    settings.languageId = pack.id
                    loadDictionaryAsync(pack.id)
                    applyThemeAndPack()
                    keyboardView?.let { Haptics.tick(it, strong = true) }
                    updateSuggestions()
                    dialog.dismiss()
                }
                .setNegativeButton("Back") { dialog, _ ->
                    dialog.dismiss()
                    showControlPanel()
                }
                .show()
        } catch (_: Exception) {
            openSettings()
        }
    }

    private fun openSettings() {
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    // -- voice typing ------------------------------------------------------------------

    private var recognizer: SpeechRecognizer? = null
    private var voiceActive = false

    private val recognizerListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            voiceActive = false
        }

        override fun onError(error: Int) {
            voiceActive = false
            Toast.makeText(
                this@ZelviImeService,
                "Voice typing stopped (error $error)",
                Toast.LENGTH_SHORT
            ).show()
        }

        override fun onResults(results: Bundle?) {
            voiceActive = false
            val texts = results?.getStringArrayList(
                SpeechRecognizer.RESULTS_RECOGNITION
            )
            val best = texts?.firstOrNull()?.trim().orEmpty()
            if (best.isNotEmpty()) {
                currentInputConnection?.commitText(best, 1)
                afterTextChange()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun hasAudioPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        return checkSelfPermission(
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun toggleVoice() {
        if (voiceActive) {
            stopVoice()
            return
        }
        if (!hasAudioPermission()) {
            Toast.makeText(
                this,
                "Microphone permission needed for voice typing — opening settings",
                Toast.LENGTH_LONG
            ).show()
            openSettings()
            return
        }
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                Toast.makeText(
                    this, "Voice typing is not available", Toast.LENGTH_SHORT
                ).show()
                return
            }
            val active = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this)
                .also { created ->
                    created.setRecognitionListener(recognizerListener)
                    recognizer = created
                }
            val pack = LanguageData.byId(settings.languageId)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, pack.localeTag)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }
            active.startListening(intent)
            voiceActive = true
            keyboardView?.let { Haptics.tick(it, strong = true) }
        } catch (_: Exception) {
            voiceActive = false
            Toast.makeText(
                this, "Could not start voice typing", Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun stopVoice() {
        if (!voiceActive && recognizer == null) return
        try {
            recognizer?.stopListening()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        voiceActive = false
    }
}
