package com.zelvior.keyboard

import android.app.AlertDialog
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
import android.widget.Toast
import com.zelvior.keyboard.data.EmojiData
import com.zelvior.keyboard.engine.Dictionary
import com.zelvior.keyboard.engine.LanguageData
import com.zelvior.keyboard.ui.EmojiKeyboardView
import com.zelvior.keyboard.ui.KeyboardCallback
import com.zelvior.keyboard.ui.KeyboardView
import kotlin.math.max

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

    // -- lifecycle -----------------------------------------------------------

    override fun onCreate() {
        super.onCreate()
        settings = KeyboardSettings(this)
        loadDictionaryAsync(settings.languageId)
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

    override fun onFinishInputView() {
        super.onFinishInputView()
        stopVoice()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyThemeAndPack()
    }

    override fun onDestroy() {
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
        emojiView?.dark = dark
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
        if (fieldAutocorrectEnabled && settings.autocorrectEnabled) {
            val typed = wordBeforeCursor(ic)
            val correction = activeDictionary?.autocorrect(typed)
            if (correction != null) {
                replaceCurrentWordWith(correction)
            }
        }
        ic.commitText(" ", 1)
        afterTextChange()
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

    override fun onGlobeKey() {
        showLanguageMenu()
    }

    override fun onMicKey() {
        toggleVoice()
    }

    override fun onSuggestionClicked(word: String) {
        val ic = currentInputConnection ?: return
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
            return
        }
        val ic = currentInputConnection ?: run {
            keyboard.suggestions = emptyList()
            return
        }
        val word = wordBeforeCursor(ic)
        val dictionary = activeDictionary
        keyboard.suggestions = if (word.isEmpty() || dictionary == null) {
            emptyList()
        } else {
            dictionary.suggestions(word, 9)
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

    private fun showLanguageMenu() {
        val packs = LanguageData.packs
        val labels = packs.map { "${it.nativeName} (${it.displayName})" }
            .toTypedArray()
        val current = packs.indexOfFirst { it.id == settings.languageId }
            .coerceAtLeast(0)
        try {
            AlertDialog.Builder(this)
                .setTitle("Choose keyboard")
                .setSingleChoiceItems(labels, current) { dialog, which ->
                    val pack = packs[which]
                    settings.languageId = pack.id
                    loadDictionaryAsync(pack.id)
                    applyThemeAndPack()
                    keyboardView?.let { Haptics.tick(it, strong = true) }
                    updateSuggestions()
                    dialog.dismiss()
                }
                .setNegativeButton("Settings") { dialog, _ ->
                    dialog.dismiss()
                    openSettings()
                }
                .setPositiveButton("Cancel", null)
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
