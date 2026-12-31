package com.zelvior.keyboard

import android.app.Activity
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.zelvior.keyboard.data.EmojiData
import com.zelvior.keyboard.ui.EmojiPickerView

/**
 * Hand-off slot between [EmojiSearchActivity] and the IME service.
 * The activity stores the chosen emoji here and finishes; the service
 * commits it on the next onStartInput, when the target editor has focus
 * again. Same process, so no IPC is needed.
 */
object EmojiSearchBridge {
    @Volatile
    var pendingEmoji: String? = null
}

/**
 * Dedicated emoji search screen. A real Activity is used (instead of an
 * EditText inside the IME window) so the search field is a genuine editor
 * that any keyboard — including Zelvi itself — can type into.
 */
class EmojiSearchActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val night = (resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bg = if (night) 0xFF1B1B1F.toInt() else 0xFFF2F2F7.toInt()
        val density = resources.displayMetrics.density
        fun dp(value: Float): Int = (value * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val field = EditText(this).apply {
            hint = "Search Emoji"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            textSize = 17f
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            setTextColor(if (night) 0xFFFFFFFF.toInt() else 0xFF000000.toInt())
            setHintTextColor(0xFF8E8E93.toInt())
            val drawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12f).toFloat()
                setColor(if (night) 0xFF2C2C2E.toInt() else 0xFFFFFFFF.toInt())
            }
            background = drawable
        }
        val fieldParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        fieldParams.setMargins(dp(14f), dp(14f), dp(14f), dp(10f))
        root.addView(field, fieldParams)

        val activitySettings = KeyboardSettings(this)
        val picker = EmojiPickerView(this).apply {
            dark = night
            defaultSkinTone = activitySettings.defaultSkinTone
            onSkinToneChosen = { tone ->
                activitySettings.defaultSkinTone = tone
                defaultSkinTone = tone
            }
            entries = emptyList()
            onEmojiSelected = { emoji ->
                EmojiSearchBridge.pendingEmoji = emoji
                finish()
            }
        }
        root.addView(
            picker,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        val hint = TextView(this).apply {
            text = "Tap an emoji to insert it"
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(10f), dp(12f), dp(12f))
            setTextColor(if (night) 0xFFAEAEB2.toInt() else 0xFF6E6E73.toInt())
        }
        root.addView(
            hint,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(editable: Editable?) {
                val query = editable?.toString().orEmpty()
                picker.entries = if (query.isBlank()) {
                    EmojiData.categories[9].second
                } else {
                    EmojiData.search(query)
                }
            }
        })
        picker.entries = EmojiData.categories[9].second

        setContentView(root)
        field.requestFocus()
    }
}
