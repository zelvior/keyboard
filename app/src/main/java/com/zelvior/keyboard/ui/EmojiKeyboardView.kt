package com.zelvior.keyboard.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.zelvior.keyboard.KeyboardSettings
import com.zelvior.keyboard.data.EmojiData
import com.zelvior.keyboard.data.EmojiEntry

/**
 * Emoji page shown in place of the letter keyboard: search field,
 * category label, emoji grid and the category tab bar
 * (ABC returns to letters, ⌫ deletes the previous emoji).
 */
class EmojiKeyboardView(
    context: Context,
    private val settings: KeyboardSettings?
) : LinearLayout(context) {

    var onBack: (() -> Unit)? = null
    var onDelete: (() -> Unit)? = null

    /** Opens the dedicated emoji-search activity (a real editor there). */
    var onSearchClicked: (() -> Unit)? = null
    // The picker forwards through this property (see init), so a plain
    // settable property is enough — no custom setter needed.
    var onEmojiSelected: ((String) -> Unit)? = null

    var dark: Boolean = false
        set(value) {
            field = value
            applyTheme()
        }

    /** -1 = none, otherwise 0..4. Recolours every capable emoji. */
    var defaultSkinTone: Int = -1
        set(value) {
            field = value.coerceIn(-1, 4)
            picker.defaultSkinTone = field
            refreshSkinToneButtons()
        }

    private val picker = EmojiPickerView(context)
    private val searchField = TextView(context)
    private val categoryLabel = TextView(context)
    private val tabBar = LinearLayout(context)
    private val tabViews = ArrayList<TextView>()
    private val toneRow = LinearLayout(context)
    private val toneLabel = TextView(context)
    private var noneToneButton: TextView? = null
    private val toneButtons = ArrayList<View>()

    private var currentCategory = 1

    private val density: Float get() = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    init {
        orientation = LinearLayout.VERTICAL
        picker.onEmojiSelected = { emoji -> onEmojiSelected?.invoke(emoji) }
        picker.onSkinToneChosen = { tone ->
            settings?.defaultSkinTone = tone
            defaultSkinTone = tone
        }
        defaultSkinTone = settings?.defaultSkinTone ?: -1
        buildSearchField()
        buildCategoryLabel()
        buildSkinToneRow()
        addView(
            picker,
            LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        )
        buildTabBar()
        applyTheme()
        selectCategory(1)
    }

    private fun buildSearchField() {
        // Deliberately a TextView, not an EditText: an EditText inside an
        // IME input view cannot receive soft-keyboard input reliably.
        // Tapping it opens EmojiSearchActivity, a real editor host.
        searchField.text = "🔍  Search Emoji"
        searchField.isSingleLine = true
        searchField.textSize = 16f
        searchField.gravity = Gravity.CENTER_VERTICAL
        searchField.setPadding(dp(16f).toInt(), dp(9f).toInt(), dp(12f).toInt(), dp(9f).toInt())
        searchField.setOnClickListener { onSearchClicked?.invoke() }
        val params = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        params.setMargins(dp(12f).toInt(), dp(10f).toInt(), dp(12f).toInt(), dp(6f).toInt())
        addView(searchField, params)
    }

    private fun buildCategoryLabel() {
        categoryLabel.textSize = 13f
        categoryLabel.setPadding(dp(16f).toInt(), dp(2f).toInt(), dp(16f).toInt(), dp(4f).toInt())
        addView(categoryLabel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun buildSkinToneRow() {
        toneRow.orientation = LinearLayout.HORIZONTAL
        toneRow.gravity = Gravity.CENTER_VERTICAL
        toneRow.setPadding(
            dp(16f).toInt(), dp(2f).toInt(), dp(16f).toInt(), dp(6f).toInt()
        )
        toneLabel.text = "Skin tone"
        toneLabel.textSize = 13f
        toneRow.addView(
            toneLabel,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        )

        val none = TextView(context).apply {
            text = "None"
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(10f).toInt(), dp(5f).toInt(), dp(10f).toInt(), dp(5f).toInt())
            setOnClickListener { setDefaultTone(-1) }
        }
        noneToneButton = none
        val noneParams = LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT
        )
        noneParams.leftMargin = dp(12f).toInt()
        toneRow.addView(none, noneParams)

        val tones = intArrayOf(
            0xFFFFDFC4.toInt(), 0xFFF1C27D.toInt(), 0xFFE0AC69.toInt(),
            0xFFC68642.toInt(), 0xFF8D5524.toInt()
        )
        tones.forEachIndexed { index, color ->
            val circle = View(context)
            circle.contentDescription = "Skin tone ${index + 1}"
            circle.setOnClickListener { setDefaultTone(index) }
            val params = LayoutParams(dp(28f).toInt(), dp(28f).toInt())
            params.leftMargin = dp(10f).toInt()
            circle.layoutParams = params
            circle.tag = color
            toneButtons.add(circle)
            toneRow.addView(circle)
        }

        val hint = TextView(context).apply {
            text = "applies to every 👋"
            textSize = 12f
            setPadding(dp(12f).toInt(), 0, 0, 0)
        }
        hint.tag = "tone_hint"
        toneRow.addView(
            hint,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        )
        addView(
            toneRow,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        refreshSkinToneButtons()
    }

    private fun setDefaultTone(tone: Int) {
        settings?.defaultSkinTone = tone
        defaultSkinTone = tone
    }

    private fun refreshSkinToneButtons() {
        val tones = intArrayOf(
            0xFFFFDFC4.toInt(), 0xFFF1C27D.toInt(), 0xFFE0AC69.toInt(),
            0xFFC68642.toInt(), 0xFF8D5524.toInt()
        )
        noneToneButton?.let { button ->
            button.background = if (defaultSkinTone < 0) {
                roundedBackground(if (dark) 0x33FFFFFF else 0x33000000)
            } else {
                null
            }
        }
        toneButtons.forEachIndexed { index, view ->
            val selected = index == defaultSkinTone
            val drawable = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(tones[index])
                if (selected) {
                    setStroke(
                        dp(2f).toInt(),
                        if (dark) 0xFFFFFFFF.toInt() else 0xFF111318.toInt()
                    )
                }
            }
            view.background = drawable
        }
    }

    private fun buildTabBar() {
        tabBar.orientation = LinearLayout.HORIZONTAL
        tabBar.gravity = Gravity.CENTER_VERTICAL
        val barParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(46f).toInt())
        addView(tabBar, barParams)

        val abc = makeTab("ABC", 15f)
        abc.setOnClickListener { onBack?.invoke() }
        tabBar.addView(abc, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        val icons = listOf("🕐", "😀", "🐶", "🍎", "⚽", "🚗", "💡", "🔣", "🚩", "✨")
        icons.forEachIndexed { index, icon ->
            val tab = makeTab(icon, 19f)
            tab.setOnClickListener { selectCategory(index) }
            tabViews.add(tab)
            tabBar.addView(tab, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }

        val spacer = View(context)
        tabBar.addView(spacer, LayoutParams(dp(6f).toInt(), LayoutParams.MATCH_PARENT))

        val delete = makeTab("⌫", 19f)
        delete.setOnClickListener { onDelete?.invoke() }
        tabBar.addView(delete, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
    }

    private fun makeTab(text: String, textSize: Float): TextView {
        val view = TextView(context)
        view.text = text
        view.textSize = textSize
        view.gravity = Gravity.CENTER
        view.isSingleLine = true
        return view
    }

    fun selectCategory(index: Int) {
        currentCategory = index
        categoryLabel.text = EmojiData.categoryNames[index]
        picker.entries = entriesForCategory(index)
        highlightTabs(index)
    }

    fun refreshRecents() {
        if (currentCategory == 0) {
            picker.entries = entriesForCategory(0)
        }
    }

    private fun entriesForCategory(index: Int): List<EmojiEntry> {
        if (index == 0) {
            val recents = settings?.emojiRecents().orEmpty()
            return recents.map { emoji ->
                EmojiEntry(
                    emoji,
                    skinToneCapable = EmojiData.isSkinToneCapable(emoji)
                )
            }
        }
        return EmojiData.categories[index].second
    }

    private fun highlightTabs(selected: Int) {
        tabViews.forEachIndexed { index, view ->
            view.alpha = if (index == selected) 1f else 0.55f
            view.background = if (index == selected) {
                roundedBackground(if (dark) 0x33FFFFFF else 0x33000000)
            } else {
                null
            }
        }
    }

    private fun roundedBackground(color: Int): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.shape = GradientDrawable.RECTANGLE
        drawable.cornerRadius = dp(9f)
        drawable.setColor(color)
        val params = tabBar.layoutParams
        if (params is LayoutParams) {
            // Tab backgrounds should not stretch edge-to-edge; the insets
            // are handled by drawing a slightly smaller rounded rect via
            // the default (full view) bounds here for simplicity.
        }
        return drawable
    }

    private fun applyTheme() {
        val bg = if (dark) 0xFF1B1B1F.toInt() else 0xFFD1D3D9.toInt()
        setBackgroundColor(bg)
        picker.dark = dark

        searchField.background = roundedBackground(
            if (dark) 0xFF2C2C2E.toInt() else 0xFFFFFFFF.toInt()
        ).apply { cornerRadius = dp(12f) }
        searchField.setTextColor(if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt())
        searchField.setHintTextColor(
            if (dark) 0xFF8E8E93.toInt() else 0xFF8E8E93.toInt()
        )

        categoryLabel.setTextColor(if (dark) 0xFFAEAEB2.toInt() else 0xFF6E6E73.toInt())
        toneLabel.setTextColor(if (dark) 0xFFAEAEB2.toInt() else 0xFF6E6E73.toInt())
        noneToneButton?.setTextColor(
            if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        )
        for (i in 0 until toneRow.childCount) {
            (toneRow.getChildAt(i) as? TextView)?.let { child ->
                if (child.tag == "tone_hint") {
                    child.setTextColor(
                        if (dark) 0xFFAEAEB2.toInt() else 0xFF6E6E73.toInt()
                    )
                }
            }
        }
        refreshSkinToneButtons()
        tabBar.setBackgroundColor(bg)
        val tabColor = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        tabViews.forEach { it.setTextColor(tabColor) }
        tabViews.firstOrNull()?.let { /* ABC tab is added first in buildTabBar */ }
        for (i in 0 until tabBar.childCount) {
            (tabBar.getChildAt(i) as? TextView)?.setTextColor(tabColor)
        }
        highlightTabs(currentCategory)
    }
}
