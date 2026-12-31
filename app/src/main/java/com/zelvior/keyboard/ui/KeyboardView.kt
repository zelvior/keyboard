package com.zelvior.keyboard.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.SoundEffectConstants
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.zelvior.keyboard.Haptics
import com.zelvior.keyboard.KeyboardSettings
import com.zelvior.keyboard.engine.KeyDef
import com.zelvior.keyboard.engine.KeyKind
import com.zelvior.keyboard.engine.LanguageData
import com.zelvior.keyboard.engine.HandMode
import com.zelvior.keyboard.engine.LanguagePack
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

interface KeyboardCallback {
    fun onLetter(ch: Char)
    fun onWord(word: String)
    fun onDeleteKey()
    fun onSpaceKey()
    fun moveCursor(delta: Int)
    fun onEnterKey()
    fun onEmojiKey()
    fun onSettingsKey()
    fun onSuggestionClicked(word: String)
    fun onOneHandedModeChanged(mode: HandMode)
}

/**
 * The letter/symbol keyboard, drawn entirely on a Canvas (no layout
 * inflation, no per-key views or allocations while drawing). This is the
 * lightweight + smooth core of Zelvi Keyboard:
 *
 * - Classic 2018 proportions, colours, key shadow and pressed-state inversion
 * - a magnification bubble that springs in over the pressed key
 * - long-press accent strip with slide-to-select
 * - swipe typing with a glowing trail (QuickPath style)
 * - spacebar slide cursor control
 * - delete auto-repeat, one-shot shift / double-tap caps lock
 * - crisp haptics on press, slide steps and mode changes
 * - an integrated suggestion bar with expand and a settings gear
 *   (gear opens the control panel: language, one-handed, length, voice…)
 */
class KeyboardView(context: Context) : View(context) {

    constructor(context: Context, attrs: AttributeSet?) : this(context)

    var callback: KeyboardCallback? = null
    var settings: KeyboardSettings? = null

    /** Returns a decoded swipe word (service owns the dictionary). */
    var decodeSwipe: ((String) -> String)? = null

    var pack: LanguagePack = LanguageData.ENGLISH
        set(value) {
            field = value
            rebuildAsciiCase()
            rebuildRows()
        }

    var dark: Boolean = false
        set(value) {
            field = value
            palette = if (value) DarkPalette else LightPalette
            invalidate()
        }

    var enterLabel: String = "return"
        set(value) {
            field = value
            invalidate()
        }

    var enterIsAction: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var suggestionsEnabled: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var handMode: HandMode = HandMode.OFF
        set(value) {
            field = value
            if (width > 0) computeRects(width)
            invalidate()
        }

    var numberRowEnabled: Boolean = false
        set(value) {
            field = value
            rebuildRows()
        }

    var suggestions: List<String> = emptyList()
        set(value) {
            field = value
            expandedSuggestions = false
            invalidate()
        }

    // -- state --------------------------------------------------------------

    private enum class Mode { LETTERS, SYMBOLS1, SYMBOLS2 }
    private enum class ShiftState { OFF, ONE_SHOT, LOCKED }

    private data class KeyPos(val row: Int, val col: Int)
    private data class Palette(
        val bg: Int, val key: Int, val special: Int,
        val pressedKey: Int, val pressedSpecial: Int,
        val text: Int, val muted: Int, val shadow: Int,
        val bubble: Int, val bubbleText: Int, val divider: Int
    )

    private var mode = Mode.LETTERS
    private var shiftState = ShiftState.OFF
    private var expandedSuggestions = false

    private var rows: List<List<KeyDef>> = emptyList()
    private val rects = ArrayList<ArrayList<RectF>>()

    // touch state
    private var activePointerId = -1

    /** Second-thumb touches awaiting their own tap commit (fast typing). */
    private val pendingPointers = HashMap<Int, Pair<KeyPos, Long>>()
    private var downX = 0f
    private var downY = 0f
    private var pressed: KeyPos? = null
    private var lastPressed: KeyPos? = null
    private var cursorSliding = false
    private var slideConsumedPx = 0f
    private var swipeStarted = false
    private val swipeVisited = StringBuilder()
    private var lastTrailX = 0f
    private var lastTrailY = 0f

    // popup (magnification bubble) state
    private var popupPos: KeyPos? = null
    private var popupChar: Char = ' '
    private var bubbleProgress = 0f

    // long-press accent state
    private var accentTriggered = false
    private var accentKey: KeyPos? = null
    private var accentOptions: List<Char> = emptyList()
    private var accentSelected = 0

    private var lastShiftTapMs = 0L
    private var pressProgress = 0f

    private val handler = Handler(Looper.getMainLooper())
    private var longPressRunnable: Runnable? = null
    private var deleteRunnable: Runnable? = null

    private val density: Float = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    /**
     * Adaptive metrics based on the reference measurements:
     * portrait key 33x43, gaps 6 / 11.5, radius 5, predictive bar 44,
     * landscape keys wider and shorter. Scaled by the user's size setting.
     */
    private data class Metrics(
        val landscape: Boolean,
        val keyHeight: Float,
        val gapX: Float,
        val gapY: Float,
        val suggestionHeight: Float,
        val bottomStripHeight: Float,
        val radius: Float,
        val letterFont: Float,
        val topPad: Float
    )

    private var metrics: Metrics = computeMetrics(0)
    private var contentLeftPx = 0f
    private var contentRightPx = 0f

    private fun computeMetrics(widthPx: Int): Metrics {
        val landscape = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        val widthDp = if (widthPx > 0) widthPx / density else 393f
        val ref = if (landscape) {
            1f
        } else {
            (min(widthDp, 520f) / 393f).coerceIn(0.9f, 1.15f)
        }
        val scale = ref * (settings?.keyboardScale ?: 1f)
        val lengthScale = (settings?.keyboardLengthScale ?: 1f)
            .coerceIn(0.85f, 1.35f)
        fun scaled(value: Float): Float = dp(value) * scale
        return Metrics(
            landscape = landscape,
            keyHeight = scaled(if (landscape) 31f else 43f) * lengthScale,
            gapX = scaled(6f),
            gapY = scaled(if (landscape) 10f else 11.5f) *
                (0.55f + 0.45f * lengthScale),
            suggestionHeight = scaled(if (landscape) 41f else 44f),
            bottomStripHeight = scaled(if (landscape) 14f else 20f),
            radius = scaled(5f),
            letterFont = scaled(if (landscape) 23f else 22.5f),
            topPad = scaled(9f)
        )
    }

    private val suggestionHeight: Float get() = metrics.suggestionHeight
    private val bottomStripHeight: Float get() = metrics.bottomStripHeight
    private val keyHeight: Float get() = metrics.keyHeight
    private val gapX: Float get() = metrics.gapX
    private val gapNormY: Float get() = metrics.gapY
    private val rowsTop: Float get() = metrics.suggestionHeight + metrics.topPad
    private val bottomStripTop: Float
        get() = rowsTop + rows.size * keyHeight +
            max(0, rows.size - 1) * gapNormY + dp(6f)
    private val desiredHeight: Float get() = bottomStripTop + bottomStripHeight

    private var palette: Palette = LightPalette

    // -- paints (preallocated, reused every frame) ---------------------------

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(1.8f)
    }
    private val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(5f)
    }

    private val bubblePath = Path()
    private val gearPath = Path()
    private val iconPath = Path()
    private val trailPath = Path()
    private val tmpRect = RectF()
    private val bubbleRect = RectF()
    private val accentRect = RectF()

    private val pressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 80
        interpolator = DecelerateInterpolator(2f)
        addUpdateListener {
            pressProgress = it.animatedValue as Float
            invalidate()
        }
    }
    private val releaseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 70
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            pressProgress = 1f - (it.animatedValue as Float)
            if (pressProgress <= 0f) lastPressed = null
            invalidate()
        }
    }
    private val bubbleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 150
        interpolator = OvershootInterpolator(1.5f)
        addUpdateListener {
            bubbleProgress = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        rebuildAsciiCase()
        rebuildRows()
    }

    private fun rebuildAsciiCase() {
        // (Placeholder for future per-pack casing tweaks; letters always
        // render lowercase unless shift/caps is active.)
    }

    // -- public helpers used by the IME service ------------------------------

    fun setModeSymbols() {
        if (mode != Mode.SYMBOLS1) {
            mode = Mode.SYMBOLS1
            rebuildRows()
        }
    }

    fun resetToLetters() {
        mode = Mode.LETTERS
        rebuildRows()
    }

    fun requestAutoShift() {
        if (shiftState == ShiftState.OFF) {
            shiftState = ShiftState.ONE_SHOT
            invalidate()
        }
    }

    fun clearShift() {
        shiftState = ShiftState.OFF
        invalidate()
    }

    fun lettersUppercase(): Boolean = shiftState != ShiftState.OFF

    /** Recompute adaptive metrics (call after settings/orientation changes). */
    fun refreshAdaptiveMetrics() {
        if (width > 0) computeRects(width)
        requestLayout()
        invalidate()
    }

    // -- measurement and layout ----------------------------------------------

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        metrics = computeMetrics(
            if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) {
                dp(360f).toInt()
            } else {
                width
            }
        )
        val desiredH = desiredHeight.toInt()
        val heightMode = MeasureSpec.getMode(heightSpec)
        val height = when (heightMode) {
            MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightSpec)
            MeasureSpec.AT_MOST -> min(desiredH, MeasureSpec.getSize(heightSpec))
            else -> desiredH
        }
        setMeasuredDimension(
            if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) {
                dp(360f).toInt()
            } else {
                width
            },
            height
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeRects(w)
    }

    private fun computeRects(width: Int) {
        rects.clear()
        if (width <= 0) return
        metrics = computeMetrics(width)
        val baseMax = if (metrics.landscape) dp(760f) else dp(520f)
        val handFactor = when (handMode) {
            HandMode.OFF -> 1f
            HandMode.LEFT, HandMode.RIGHT -> 0.76f
            HandMode.FLOAT -> 0.82f
        }
        val contentWidth = min(width.toFloat(), baseMax) * handFactor
        val startX = when (handMode) {
            HandMode.LEFT -> dp(2f)
            HandMode.RIGHT -> width - contentWidth - dp(2f)
            else -> (width - contentWidth) / 2f
        } + dp(3f)
        val totalWidth = contentWidth - dp(6f)
        contentLeftPx = startX
        contentRightPx = startX + totalWidth

        rows.forEachIndexed { rowIndex, row ->
            val rowRects = ArrayList<RectF>(row.size)
            val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat()
            val avail = totalWidth - gapX * (row.size - 1)
            var x = startX
            val y = rowsTop + rowIndex * (keyHeight + gapNormY)
            for (def in row) {
                val w = avail * (def.weight / totalWeight)
                rowRects.add(RectF(x, y, x + w, y + keyHeight))
                x += w + gapX
            }
            rects.add(rowRects)
        }
    }

    private fun rebuildRows() {
        rows = buildRows()
        if (width > 0) computeRects(width)
        // Row count can change (number row, symbol pages): the IME window
        // must re-measure or the keyboard keeps the old height.
        requestLayout()
        invalidate()
    }

    private fun bottomRow(firstKind: KeyKind, firstLabel: String): List<KeyDef> =
        listOf(
            KeyDef("mode", firstLabel, firstKind, 42f),
            KeyDef("emoji", "", KeyKind.EMOJI_KEY, 42f),
            KeyDef("space", pack.spaceLabel, KeyKind.SPACE, 136f),
            KeyDef("enter", "", KeyKind.ENTER, 100f)
        )

    private fun buildRows(): List<List<KeyDef>> {
        val out = ArrayList<List<KeyDef>>()
        when (mode) {
            Mode.LETTERS -> {
                if (numberRowEnabled) {
                    out.add(LanguageData.digitRow.toList().map {
                        KeyDef(it.toString(), it.toString(), KeyKind.LETTER, 32f)
                    })
                }
                pack.letterRows.forEachIndexed { index, rowString ->
                    val chars = rowString.toList()
                    val row = ArrayList<KeyDef>()
                    if (index == pack.letterRows.size - 1) {
                        row.add(KeyDef("shift", "", KeyKind.SHIFT, 44f))
                        val w = (320f - 88f) / chars.size
                        for (ch in chars) {
                            row.add(KeyDef(ch.toString(), ch.toString(), KeyKind.LETTER, w))
                        }
                        row.add(KeyDef("delete", "", KeyKind.DELETE, 44f))
                    } else {
                        val w = 320f / chars.size
                        for (ch in chars) {
                            row.add(KeyDef(ch.toString(), ch.toString(), KeyKind.LETTER, w))
                        }
                    }
                    out.add(row)
                }
                out.add(bottomRow(KeyKind.MODE_NUMBERS, "123"))
            }
            Mode.SYMBOLS1, Mode.SYMBOLS2 -> {
                val symbolsMode = mode
                val row1 = if (symbolsMode == Mode.SYMBOLS1) {
                    LanguageData.digitRow
                } else {
                    LanguageData.symbolRowB1
                }
                val row2 = if (symbolsMode == Mode.SYMBOLS1) {
                    LanguageData.symbolRowA
                } else {
                    LanguageData.symbolRowB2
                }
                out.add(row1.toList().map {
                    KeyDef(it.toString(), it.toString(), KeyKind.LETTER, 32f)
                })
                out.add(row2.toList().map {
                    KeyDef(it.toString(), it.toString(), KeyKind.LETTER, 32f)
                })
                val row3 = ArrayList<KeyDef>()
                if (symbolsMode == Mode.SYMBOLS1) {
                    row3.add(KeyDef("mode2", "#+=", KeyKind.MODE_SYMBOLS_2, 42f))
                } else {
                    row3.add(KeyDef("mode1", "123", KeyKind.MODE_NUMBERS, 42f))
                }
                val punctWeight = (320f - 42f - 44f) / LanguageData.symbolRowC.length
                for (ch in LanguageData.symbolRowC.toList()) {
                    row3.add(KeyDef(ch.toString(), ch.toString(), KeyKind.LETTER, punctWeight))
                }
                row3.add(KeyDef("delete", "", KeyKind.DELETE, 44f))
                out.add(row3)
                out.add(bottomRow(KeyKind.MODE_LETTERS, "ABC"))
            }
        }
        return out
    }

    // -- touch handling --------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return handleDown(event)
            MotionEvent.ACTION_POINTER_DOWN -> {
                handleSecondaryDown(event)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.getPointerId(event.actionIndex) == activePointerId ||
                    activePointerId == -1
                ) {
                    handleMove(event)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val id = event.getPointerId(event.actionIndex)
                if (pendingPointers.containsKey(id)) {
                    handleSecondaryUp(event)
                } else if (id == activePointerId) {
                    handleUp(event, commit = true)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (activePointerId == -1 ||
                    event.getPointerId(event.actionIndex) == activePointerId
                ) {
                    handleUp(event, commit = true)
                }
                pendingPointers.clear()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pendingPointers.clear()
                if (activePointerId == -1 ||
                    event.getPointerId(event.actionIndex) == activePointerId
                ) {
                    handleUp(event, commit = false)
                }
                return true
            }
        }
        return false
    }

    /**
     * A second thumb landing while the first is still down. Fast typers
     * alternate thumbs without fully lifting; ignoring these touches is
     * what made keys feel sticky and drop characters.
     */
    private fun handleSecondaryDown(event: MotionEvent) {
        if (accentTriggered || swipeStarted) return
        val index = event.actionIndex
        val x = event.getX(index)
        val y = event.getY(index)
        if (y < suggestionHeight) return
        val pos = hitKey(x, y) ?: return
        val def = rows[pos.row][pos.col]
        // Spacebar cursor-sliding is primary-thumb only.
        if (def.kind == KeyKind.SPACE) return
        pendingPointers[event.getPointerId(index)] =
            pos to System.currentTimeMillis()
        haptic()
        playKeySound()
    }

    private fun handleSecondaryUp(event: MotionEvent) {
        val id = event.getPointerId(event.actionIndex)
        val (pos, downAt) = pendingPointers.remove(id) ?: return
        if (System.currentTimeMillis() - downAt > 400L) return
        val x = event.getX(event.actionIndex)
        val y = event.getY(event.actionIndex)
        if (withinExpanded(pos, x, y, dp(10f))) {
            activate(pos)
        }
        invalidate()
    }

    /** True when (x, y) lies within the key rect grown by [slop]. */
    private fun withinExpanded(
        pos: KeyPos, x: Float, y: Float, slop: Float
    ): Boolean {
        val row = rects.getOrNull(pos.row) ?: return false
        val rect = row.getOrNull(pos.col) ?: return false
        return x >= rect.left - slop && x <= rect.right + slop &&
            y >= rect.top - slop && y <= rect.bottom + slop
    }

    private fun handleDown(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        // Suggestion bar. The gear button at the right end is always
        // live (even in password fields) and opens the control panel.
        if (y < suggestionHeight) {
            activePointerId = event.getPointerId(0)
            val gearW = dp(46f)
            val boundsLeft = if (contentRightPx > contentLeftPx) {
                contentLeftPx
            } else {
                0f
            }
            val boundsRight = if (contentRightPx > contentLeftPx) {
                contentRightPx
            } else {
                width.toFloat()
            }
            if (x >= boundsRight - gearW && x <= boundsRight) {
                callback?.onSettingsKey()
                haptic(strong = true)
                return true
            }
            if (suggestionsEnabled && suggestions.isNotEmpty()) {
                val expandW = dp(46f)
                if (x >= boundsRight - gearW - expandW &&
                    x < boundsRight - gearW
                ) {
                    expandedSuggestions = !expandedSuggestions
                    haptic(strong = true)
                    invalidate()
                    return true
                }
                // Same cell maths as the drawing code, so hit columns
                // always line up with the visible suggestions.
                val cellW = (boundsRight - boundsLeft - expandW - gearW) / 3f
                if (cellW > 0f && x >= boundsLeft &&
                    x < boundsLeft + cellW * 3f
                ) {
                    val column = ((x - boundsLeft) / cellW).toInt()
                    val shown = suggestions.take(3)
                    if (column in shown.indices) {
                        callback?.onSuggestionClicked(shown[column])
                    }
                }
            }
            return true
        }

        // Expanded suggestions panel covers the rows.
        if (expandedSuggestions && suggestionsEnabled) {
            val itemHeight = dp(48f)
            val index = ((y - rowsTop) / itemHeight).toInt()
            if (index in suggestions.indices && y >= rowsTop) {
                callback?.onSuggestionClicked(suggestions[index])
                haptic()
                expandedSuggestions = false
                invalidate()
                return true
            }
            if (y >= rowsTop) {
                expandedSuggestions = false
                invalidate()
                return true
            }
        }

        val pos = hitKey(x, y) ?: return true
        val def = rows[pos.row][pos.col]
        activePointerId = event.getPointerId(0)
        downX = x
        downY = y
        lastTrailX = x
        lastTrailY = y
        pressed = pos
        lastPressed = pos
        cursorSliding = false
        slideConsumedPx = 0f
        swipeStarted = false
        swipeVisited.clear()
        accentTriggered = false
        accentKey = null
        trailPath.reset()

        if (def.kind == KeyKind.LETTER) {
            swipeVisited.append(def.label.lowercase())
            if ((settings?.popupEnabled ?: true) && def.label.length == 1 &&
                def.label[0].isLetterOrDigit()
            ) {
                popupPos = pos
                popupChar = casedChar(def.label[0])
                startBubble()
            }
            scheduleLongPress(pos)
        }
        if (def.kind == KeyKind.SPACE) {
            // Long-press spacebar opens punctuation strip; sliding it
            // moves the cursor (handled in handleMove).
            scheduleLongPress(pos)
        }
        if (def.kind == KeyKind.DELETE) {
            scheduleDeleteRepeat(pos)
        }

        pressAnimator.cancel()
        releaseAnimator.cancel()
        pressProgress = 0f
        pressAnimator.start()
        haptic(strong = def.kind != KeyKind.LETTER)
        playKeySound()
        invalidate()
        return true
    }

    private fun handleMove(event: MotionEvent) {
        val x = event.x
        val y = event.y
        if (activePointerId == -1) return

        if (accentTriggered) {
            val key = accentKey ?: return
            val rect = rects[key.row][key.col]
            computeAccentRect(rect, accentOptions.size)
            val cellW = accentRect.width() / max(1, accentOptions.size)
            val index = ((x - accentRect.left) / cellW)
                .toInt().coerceIn(0, accentOptions.size - 1)
            if (index != accentSelected) {
                accentSelected = index
                haptic()
                invalidate()
            }
            return
        }

        val pos = pressed ?: return
        val def = rows[pos.row][pos.col]

        if (def.kind == KeyKind.SPACE) {
            val totalDx = x - downX
            val step = dp(24f)
            var remaining = totalDx - slideConsumedPx
            while (abs(remaining) >= step) {
                cancelLongPressTimer()
                val direction = if (remaining > 0) 1 else -1
                callback?.moveCursor(direction)
                slideConsumedPx += direction * step
                remaining = totalDx - slideConsumedPx
                cursorSliding = true
                haptic()
            }
            return
        }

        if (def.kind == KeyKind.LETTER && mode == Mode.LETTERS &&
            pack.englishLike && (settings?.swipeEnabled ?: true)
        ) {
            val travelled = max(abs(x - downX), abs(y - downY))
            if (travelled > dp(14f)) {
                if (!swipeStarted) {
                    swipeStarted = true
                    cancelLongPressTimer()
                    bubbleAnimator.cancel()
                    bubbleProgress = 0f
                    popupPos = null
                    trailPath.reset()
                    trailPath.moveTo(downX, downY)
                    lastTrailX = downX
                    lastTrailY = downY
                }
                if (abs(x - lastTrailX) > dp(3f) || abs(y - lastTrailY) > dp(3f)) {
                    trailPath.lineTo(x, y)
                    lastTrailX = x
                    lastTrailY = y
                }
                val nearest = hitKey(x, y)
                if (nearest != null) {
                    val nearDef = rows[nearest.row][nearest.col]
                    if (nearDef.kind == KeyKind.LETTER && nearDef.label.isNotEmpty()) {
                        val ch = nearDef.label.lowercase()[0]
                        if (swipeVisited.isEmpty() || swipeVisited.last() != ch) {
                            swipeVisited.append(ch)
                        }
                    }
                }
                invalidate()
            }
        }
    }

    private fun handleUp(event: MotionEvent, commit: Boolean) {
        cancelLongPressTimer()
        cancelDeleteRepeat()
        if (accentTriggered && commit) {
            val ch = accentOptions.getOrNull(accentSelected)
            if (ch != null) {
                val accentDef = accentKey?.let { rows[it.row][it.col] }
                if (ch == ' ' && accentDef?.kind == KeyKind.SPACE) {
                    callback?.onSpaceKey()
                } else {
                    callback?.onLetter(ch)
                }
                if (ch.isLetter()) consumeShift()
            }
        } else if (cursorSliding) {
            // Sliding the spacebar only moves the cursor; nothing to commit.
        } else if (swipeStarted && commit) {
            val visited = swipeVisited.toString()
            if (visited.length >= 2) {
                val decoded = decodeSwipe?.invoke(visited) ?: visited
                callback?.onWord(applyCaseToWord(decoded))
                consumeShift()
            }
        } else if (commit && pressed != null) {
            val upHit = hitKey(event.x, event.y)
            // Fast typers regularly lift a few px off the target key;
            // commit the pressed key when the lift lands on or near it.
            if (upHit == pressed ||
                withinExpanded(pressed!!, event.x, event.y, dp(10f))
            ) {
                activate(pressed!!)
            }
        }

        accentTriggered = false
        accentKey = null
        accentOptions = emptyList()
        pressed = null
        activePointerId = -1
        cursorSliding = false
        swipeStarted = false
        swipeVisited.clear()
        trailPath.reset()
        if (bubbleProgress > 0f) {
            val reverse = ValueAnimator.ofFloat(bubbleProgress, 0f)
            reverse.duration = 70
            reverse.addUpdateListener {
                bubbleProgress = it.animatedValue as Float
                invalidate()
            }
            reverse.start()
        }
        releaseAnimator.cancel()
        releaseAnimator.start()
        invalidate()
    }

    private fun activate(pos: KeyPos) {
        val def = rows[pos.row][pos.col]
        when (def.kind) {
            KeyKind.LETTER -> {
                val ch = def.label.firstOrNull() ?: return
                callback?.onLetter(if (ch.isLetter()) casedChar(ch) else ch)
                if (ch.isLetter()) consumeShift()
            }
            KeyKind.SHIFT -> handleShiftTap()
            KeyKind.DELETE -> callback?.onDeleteKey()
            KeyKind.SPACE -> callback?.onSpaceKey()
            KeyKind.ENTER -> callback?.onEnterKey()
            KeyKind.MODE_NUMBERS -> {
                mode = Mode.SYMBOLS1
                rebuildRows()
            }
            KeyKind.MODE_LETTERS -> {
                mode = Mode.LETTERS
                rebuildRows()
            }
            KeyKind.MODE_SYMBOLS_2 -> {
                mode = Mode.SYMBOLS2
                rebuildRows()
            }
            KeyKind.EMOJI_KEY -> callback?.onEmojiKey()
            KeyKind.SETTINGS_KEY -> callback?.onSettingsKey()
        }
        invalidate()
    }

    private fun handleShiftTap() {
        val now = System.currentTimeMillis()
        val isDoubleTap = now - lastShiftTapMs < 320L
        when {
            shiftState == ShiftState.LOCKED -> shiftState = ShiftState.OFF
            isDoubleTap -> {
                shiftState = ShiftState.LOCKED
                Haptics.doubleClick(this, settings?.hapticsEnabled ?: true)
            }
            else -> shiftState = ShiftState.ONE_SHOT
        }
        lastShiftTapMs = now
        invalidate()
    }

    private fun casedChar(ch: Char): Char =
        if (shiftState == ShiftState.OFF) ch.lowercaseChar() else ch.uppercaseChar()

    private fun consumeShift() {
        if (shiftState == ShiftState.ONE_SHOT) {
            shiftState = ShiftState.OFF
        }
    }

    private fun applyCaseToWord(word: String): String = when (shiftState) {
        ShiftState.LOCKED -> word.uppercase()
        ShiftState.ONE_SHOT -> word.replaceFirstChar {
            if (it.isLetter()) it.uppercaseChar() else it
        }
        ShiftState.OFF -> word
    }

    // -- long press / auto-repeat ---------------------------------------------

    private fun scheduleLongPress(pos: KeyPos) {
        cancelLongPressTimer()
        val runnable = Runnable {
            if (pressed != pos || activePointerId == -1) return@Runnable
            val def = rows[pos.row][pos.col]
            val options: List<Char>
            if (def.kind == KeyKind.SPACE) {
                options = listOf(' ') + LanguageData.alternativesFor(' ')
            } else {
                val base = def.label.firstOrNull() ?: return@Runnable
                val extras = LanguageData.alternativesFor(base)
                if (extras.isEmpty()) return@Runnable
                val baseCased = if (base.isLetter()) casedChar(base) else base
                options = listOf(baseCased) + extras
            }
            accentOptions = options
            accentSelected = 0
            accentKey = pos
            accentTriggered = true
            bubbleAnimator.cancel()
            bubbleProgress = 0f
            popupPos = null
            haptic(strong = true)
            invalidate()
        }
        longPressRunnable = runnable
        handler.postDelayed(runnable, 340L)
    }

    private fun cancelLongPressTimer() {
        longPressRunnable?.let { handler.removeCallbacks(it) }
        longPressRunnable = null
    }

    private fun scheduleDeleteRepeat(pos: KeyPos) {
        cancelDeleteRepeat()
        val runnable = object : Runnable {
            override fun run() {
                if (pressed != pos || activePointerId == -1) return
                callback?.onDeleteKey()
                handler.postDelayed(this, 65L)
            }
        }
        deleteRunnable = runnable
        handler.postDelayed(runnable, 420L)
    }

    private fun cancelDeleteRepeat() {
        deleteRunnable?.let { handler.removeCallbacks(it) }
        deleteRunnable = null
    }

    private fun startBubble() {
        bubbleAnimator.cancel()
        bubbleProgress = 0f
        bubbleAnimator.start()
    }

    private fun haptic(strong: Boolean = false) {
        val effectiveStrong = strong || settings?.hapticStrength == 1
        Haptics.tick(this, effectiveStrong, settings?.hapticsEnabled ?: true)
    }

    private fun playKeySound() {
        if (settings?.soundEnabled == true) {
            try {
                playSoundEffect(SoundEffectConstants.CLICK)
            } catch (_: Exception) {
            }
        }
    }

    // -- hit testing ------------------------------------------------------------

    private fun hitKey(x: Float, y: Float): KeyPos? {
        for ((rowIndex, rowRects) in rects.withIndex()) {
            for ((colIndex, rect) in rowRects.withIndex()) {
                val expandX = gapX / 2f
                val expandY = gapNormY / 2f
                if (x >= rect.left - expandX && x <= rect.right + expandX &&
                    y >= rect.top - expandY && y <= rect.bottom + expandY
                ) {
                    return KeyPos(rowIndex, colIndex)
                }
            }
        }
        return null
    }

    // -- drawing ------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        bgPaint.color = palette.bg
        if (handMode == HandMode.FLOAT && contentRightPx > contentLeftPx) {
            tmpRect.set(
                contentLeftPx - dp(3f), 0f,
                contentRightPx + dp(3f), height.toFloat()
            )
            canvas.drawRoundRect(tmpRect, dp(18f), dp(18f), bgPaint)
        } else {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        }

        drawSuggestions(canvas)

        if (expandedSuggestions && suggestionsEnabled && suggestions.isNotEmpty()) {
            drawExpandedSuggestions(canvas)
        } else {
            drawKeys(canvas)
        }

        drawTrail(canvas)
        drawBottomStrip(canvas)
        drawAccentStrip(canvas)
        drawBubble(canvas)
    }

    private fun drawGearIcon(canvas: Canvas, cx: Float, cy: Float) {
        // Filled cog: eight trapezoid teeth around a punched hub.
        val r = dp(12f)
        val rootR = r * 0.82f
        val tipR = r * 1.10f
        val halfTooth = 0.34f
        val halfTip = 0.16f
        gearPath.reset()
        for (i in 0 until 8) {
            val c = (i * (Math.PI * 2.0 / 8.0) - Math.PI / 2.0).toFloat()
            val angles = floatArrayOf(
                c - halfTooth, c - halfTip, c + halfTip, c + halfTooth
            )
            val radii = floatArrayOf(rootR, tipR, tipR, rootR)
            for (j in 0 until 4) {
                val px = cx + radii[j] * Math.cos(angles[j].toDouble()).toFloat()
                val py = cy + radii[j] * Math.sin(angles[j].toDouble()).toFloat()
                if (i == 0 && j == 0) {
                    gearPath.moveTo(px, py)
                } else {
                    gearPath.lineTo(px, py)
                }
            }
        }
        gearPath.close()
        fillPaint.color = palette.muted
        canvas.drawPath(gearPath, fillPaint)
        fillPaint.color = palette.bg
        canvas.drawCircle(cx, cy, r * 0.44f, fillPaint)
        fillPaint.color = palette.muted
        canvas.drawCircle(cx, cy, r * 0.19f, fillPaint)
        fillPaint.color = palette.text
    }

    private fun drawSuggestions(canvas: Canvas) {
        val expandW = dp(46f)
        val gearW = dp(46f)
        val boundsLeft = if (contentRightPx > contentLeftPx) {
            contentLeftPx
        } else {
            0f
        }
        val boundsRight = if (contentRightPx > contentLeftPx) {
            contentRightPx
        } else {
            width.toFloat()
        }
        val gearCx = boundsRight - gearW / 2f
        if (!suggestionsEnabled) {
            drawGearIcon(canvas, gearCx, suggestionHeight / 2f)
            return
        }
        val availW = boundsRight - boundsLeft - expandW - gearW
        val shown = suggestions.take(3)
        if (shown.isEmpty()) {
            drawGearIcon(canvas, gearCx, suggestionHeight / 2f)
            return
        }
        val cellW = availW / 3f
        dividerPaint.color = palette.divider
        dividerPaint.strokeWidth = dp(1f)
        for (i in 1 until 3) {
            val x = boundsLeft + cellW * i
            canvas.drawLine(x, dp(13f), x, suggestionHeight - dp(13f), dividerPaint)
        }
        textPaint.textSize = suggestionHeight * 0.38f
        shown.forEachIndexed { index, word ->
            textPaint.color = palette.text
            textPaint.typeface = if (index == 1) {
                Typeface.create("sans-serif-medium", Typeface.NORMAL)
            } else {
                Typeface.create("sans-serif", Typeface.NORMAL)
            }
            val cx = boundsLeft + cellW * index + cellW / 2f
            drawCenteredText(canvas, word, cx, suggestionHeight / 2f, textPaint)
        }
        drawChevron(
            canvas, boundsRight - gearW - expandW / 2f,
            suggestionHeight / 2f, dp(9f)
        )
        drawGearIcon(canvas, gearCx, suggestionHeight / 2f)
    }

    private fun drawExpandedSuggestions(canvas: Canvas) {
        val itemHeight = dp(48f)
        textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        suggestions.forEachIndexed { index, word ->
            val top = rowsTop + index * itemHeight
            if (top + itemHeight > bottomStripTop) return@forEachIndexed
            textPaint.color = palette.text
            textPaint.textSize = dp(18f)
            textPaint.textAlign = Paint.Align.LEFT
            val baseline = top + itemHeight / 2f -
                (textPaint.fontMetrics.ascent + textPaint.fontMetrics.descent) / 2f
            val leftInset = if (contentRightPx > contentLeftPx) {
                contentLeftPx + dp(18f)
            } else {
                dp(18f)
            }
            canvas.drawText(word, leftInset, baseline, textPaint)
            textPaint.textAlign = Paint.Align.CENTER
            dividerPaint.color = palette.divider
            val rightInset = if (contentRightPx > contentLeftPx) {
                contentRightPx - dp(18f)
            } else {
                width.toFloat() - dp(18f)
            }
            canvas.drawLine(
                leftInset, top + itemHeight,
                rightInset, top + itemHeight, dividerPaint
            )
        }
    }

    private fun drawChevron(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        iconPaint.color = palette.muted
        iconPaint.style = Paint.Style.STROKE
        iconPath.reset()
        if (expandedSuggestions) {
            iconPath.moveTo(cx - radius, cy + radius * 0.4f)
            iconPath.lineTo(cx, cy - radius * 0.6f)
            iconPath.lineTo(cx + radius, cy + radius * 0.4f)
        } else {
            iconPath.moveTo(cx - radius, cy - radius * 0.4f)
            iconPath.lineTo(cx, cy + radius * 0.6f)
            iconPath.lineTo(cx + radius, cy - radius * 0.4f)
        }
        canvas.drawPath(iconPath, iconPaint)
    }

    private fun drawKeys(canvas: Canvas) {
        val radius = metrics.radius
        rows.forEachIndexed { rowIndex, row ->
            row.forEachIndexed { colIndex, def ->
                val rect = rects[rowIndex][colIndex]
                val pos = KeyPos(rowIndex, colIndex)
                val fill = keyFill(def, pos)

                shadowPaint.color = palette.shadow
                tmpRect.set(rect)
                tmpRect.offset(0f, dp(1.2f))
                canvas.drawRoundRect(tmpRect, radius, radius, shadowPaint)

                fillPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, fillPaint)

                drawKeyContent(canvas, def, rect)
            }
        }
    }

    private fun isSpecial(def: KeyDef): Boolean = when (def.kind) {
        KeyKind.SHIFT, KeyKind.DELETE, KeyKind.MODE_NUMBERS,
        KeyKind.MODE_LETTERS, KeyKind.MODE_SYMBOLS_2,
        KeyKind.EMOJI_KEY, KeyKind.SETTINGS_KEY -> true
        KeyKind.ENTER -> !enterIsAction
        else -> false
    }

    private fun keyFill(def: KeyDef, pos: KeyPos): Int {
        if (def.kind == KeyKind.ENTER && enterIsAction) return EnterBlue
        if (def.kind == KeyKind.SHIFT && shiftState != ShiftState.OFF) {
            return Color.WHITE
        }
        val base = if (isSpecial(def)) palette.special else palette.key
        val isPressed = pos == pressed || pos == lastPressed
        if (!isPressed || pressProgress <= 0f) return base
        val pressedColor = if (isSpecial(def)) {
            palette.pressedSpecial
        } else {
            palette.pressedKey
        }
        return blend(base, pressedColor, pressProgress)
    }

    private fun drawKeyContent(canvas: Canvas, def: KeyDef, rect: RectF) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        when (def.kind) {
            KeyKind.SHIFT -> drawShiftIcon(canvas, cx, cy, dp(21f))
            KeyKind.DELETE -> drawDeleteIcon(canvas, cx, cy, dp(23f))
            KeyKind.EMOJI_KEY -> drawSmileyIcon(canvas, cx, cy, dp(11f))
            KeyKind.SETTINGS_KEY -> drawGearIcon(canvas, cx, cy)
            KeyKind.SPACE -> {
                if (def.label.isNotEmpty()) {
                    textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                    textPaint.color = palette.muted
                    textPaint.textSize = dp(15f)
                    drawCenteredText(canvas, def.label, cx, cy, textPaint)
                }
            }
            KeyKind.ENTER -> {
                textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                textPaint.color = if (enterIsAction) Color.WHITE else palette.text
                textPaint.textSize = dp(15f)
                drawCenteredText(canvas, enterLabel, cx, cy, textPaint)
            }
            KeyKind.MODE_NUMBERS, KeyKind.MODE_LETTERS, KeyKind.MODE_SYMBOLS_2 -> {
                textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                textPaint.color = palette.text
                textPaint.textSize = dp(15f)
                drawCenteredText(canvas, def.label, cx, cy, textPaint)
            }
            KeyKind.LETTER -> {
                val ch = def.label.firstOrNull() ?: return
                val shown = if (ch.isLetter() && mode == Mode.LETTERS) {
                    casedChar(ch).toString()
                } else {
                    def.label
                }
                textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                textPaint.color = palette.text
                val upperFactor = if (shown.any { it.isUpperCase() }) 0.92f else 1f
                textPaint.textSize = min(
                    metrics.letterFont * upperFactor,
                    rect.width() * 0.72f
                )
                drawCenteredText(canvas, shown, cx, cy, textPaint)
            }
        }
    }

    private fun drawCenteredText(
        canvas: Canvas, text: String, cx: Float, cy: Float, paint: Paint
    ) {
        val metrics = paint.fontMetrics
        val baseline = cy - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(text, cx, baseline, paint)
    }

    private fun drawShiftIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val active = shiftState != ShiftState.OFF
        val u = size / 2f
        iconPath.reset()
        iconPath.moveTo(cx, cy - u)
        iconPath.lineTo(cx + u, cy - u * 0.05f)
        iconPath.lineTo(cx + u * 0.36f, cy - u * 0.05f)
        iconPath.lineTo(cx + u * 0.36f, cy + u)
        iconPath.lineTo(cx - u * 0.36f, cy + u)
        iconPath.lineTo(cx - u * 0.36f, cy - u * 0.05f)
        iconPath.lineTo(cx - u, cy - u * 0.05f)
        iconPath.close()
        if (active) {
            iconFillPaint.color = Color.BLACK
            canvas.drawPath(iconPath, iconFillPaint)
        } else {
            iconPaint.color = palette.text
            iconPaint.style = Paint.Style.STROKE
            canvas.drawPath(iconPath, iconPaint)
        }
        if (shiftState == ShiftState.LOCKED) {
            iconPaint.color = Color.BLACK
            canvas.drawLine(cx - u * 0.5f, cy + u + dp(3f), cx + u * 0.5f, cy + u + dp(3f), iconPaint)
        }
    }

    private fun drawDeleteIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size
        val h = size * 0.68f
        iconPath.reset()
        iconPath.moveTo(cx - w * 0.28f, cy - h / 2f)
        iconPath.lineTo(cx + w * 0.5f, cy - h / 2f)
        iconPath.lineTo(cx + w * 0.5f, cy + h / 2f)
        iconPath.lineTo(cx - w * 0.28f, cy + h / 2f)
        iconPath.lineTo(cx - w * 0.5f, cy)
        iconPath.close()
        iconPaint.color = palette.text
        iconPaint.style = Paint.Style.STROKE
        canvas.drawPath(iconPath, iconPaint)
        val xOff = w * 0.22f
        val yOff = h * 0.22f
        canvas.drawLine(cx - xOff, cy - yOff, cx + xOff, cy + yOff, iconPaint)
        canvas.drawLine(cx - xOff, cy + yOff, cx + xOff, cy - yOff, iconPaint)
    }

    private fun drawSmileyIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        iconPaint.color = palette.text
        iconPaint.style = Paint.Style.STROKE
        canvas.drawCircle(cx, cy, radius, iconPaint)
        iconFillPaint.color = palette.text
        val eyeR = radius * 0.14f
        canvas.drawCircle(cx - radius * 0.36f, cy - radius * 0.18f, eyeR, iconFillPaint)
        canvas.drawCircle(cx + radius * 0.36f, cy - radius * 0.18f, eyeR, iconFillPaint)
        tmpRect.set(
            cx - radius * 0.52f, cy - radius * 0.34f,
            cx + radius * 0.52f, cy + radius * 0.62f
        )
        canvas.drawArc(tmpRect, 15f, 150f, false, iconPaint)
    }

    private fun drawBottomStrip(canvas: Canvas) {
        val cy = bottomStripTop + bottomStripHeight / 2f
        val boundsLeft = if (contentRightPx > contentLeftPx) {
            contentLeftPx
        } else {
            0f
        }
        val boundsRight = if (contentRightPx > contentLeftPx) {
            contentRightPx
        } else {
            width.toFloat()
        }
        // Slim gesture pill, centred within the keyboard content. The
        // globe/microphone buttons are gone — language, voice and every
        // other control live behind the gear in the suggestion bar.
        val pillCx = (boundsLeft + boundsRight) / 2f
        fillPaint.color = palette.muted
        fillPaint.alpha = 140
        tmpRect.set(
            pillCx - dp(17f), cy - dp(2f),
            pillCx + dp(17f), cy + dp(2f)
        )
        canvas.drawRoundRect(tmpRect, dp(2f), dp(2f), fillPaint)
        fillPaint.alpha = 255
    }

    private fun drawTrail(canvas: Canvas) {
        if (!swipeStarted) return
        trailPaint.color = Color.WHITE
        trailPaint.alpha = 170
        canvas.drawPath(trailPath, trailPaint)
        trailPaint.alpha = 255
    }

    private fun computeAccentRect(keyRect: RectF, count: Int): RectF {
        val cellW = dp(38f)
        val w = cellW * count
        val h = dp(44f)
        val boundsLeft = if (contentRightPx > contentLeftPx) {
            contentLeftPx
        } else {
            0f
        }
        val boundsRight = if (contentRightPx > contentLeftPx) {
            contentRightPx
        } else {
            width.toFloat()
        }
        val cx = (keyRect.centerX()).coerceIn(
            boundsLeft + w / 2f + dp(4f),
            boundsRight - w / 2f - dp(4f)
        )
        val bottom = keyRect.top - dp(10f)
        accentRect.set(cx - w / 2f, bottom - h, cx + w / 2f, bottom)
        return accentRect
    }

    private fun drawAccentStrip(canvas: Canvas) {
        if (!accentTriggered) return
        val key = accentKey ?: return
        val keyRect = rects[key.row][key.col]
        val strip = computeAccentRect(keyRect, accentOptions.size)
        val radius = dp(9f)

        shadowPaint.color = palette.shadow
        tmpRect.set(strip)
        tmpRect.offset(0f, dp(1.5f))
        canvas.drawRoundRect(tmpRect, radius, radius, shadowPaint)

        fillPaint.color = palette.bubble
        canvas.drawRoundRect(strip, radius, radius, fillPaint)

        val cellW = strip.width() / accentOptions.size
        accentOptions.forEachIndexed { index, ch ->
            val left = strip.left + index * cellW
            if (index == accentSelected) {
                fillPaint.color = palette.pressedKey
                tmpRect.set(left + dp(3f), strip.top + dp(3f), left + cellW - dp(3f), strip.bottom - dp(3f))
                canvas.drawRoundRect(tmpRect, dp(7f), dp(7f), fillPaint)
            }
            textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textPaint.color = palette.bubbleText
            textPaint.textSize = dp(19f)
            drawCenteredText(canvas, ch.toString(), left + cellW / 2f, strip.centerY(), textPaint)
        }
    }

    private fun drawBubble(canvas: Canvas) {
        val pos = popupPos ?: return
        if (bubbleProgress <= 0f || accentTriggered || swipeStarted) return
        if (pos.row >= rects.size || pos.col >= rects[pos.row].size) return
        val keyRect = rects[pos.row][pos.col]

        val bw = min(keyRect.width() * 1.45f, dp(76f))
        val bh = keyRect.height() * 1.32f
        val boundsLeft = if (contentRightPx > contentLeftPx) {
            contentLeftPx
        } else {
            0f
        }
        val boundsRight = if (contentRightPx > contentLeftPx) {
            contentRightPx
        } else {
            width.toFloat()
        }
        val cx = keyRect.centerX().coerceIn(
            boundsLeft + bw / 2f + dp(4f),
            boundsRight - bw / 2f - dp(4f)
        )
        val bottom = keyRect.top - dp(7f)
        val top = max(2f, bottom - bh)
        bubbleRect.set(cx - bw / 2f, top, cx + bw / 2f, bottom)

        val scale = bubbleProgress
        canvas.save()
        canvas.translate(keyRect.centerX(), keyRect.top)
        canvas.scale(scale, scale)
        canvas.translate(-keyRect.centerX(), -keyRect.top)

        bubblePath.reset()
        bubblePath.addRoundRect(bubbleRect, dp(8f), dp(8f), Path.Direction.CW)
        bubblePath.moveTo(bubbleRect.left + bw * 0.32f, bottom - dp(2f))
        bubblePath.lineTo(keyRect.centerX(), keyRect.top + dp(1f))
        bubblePath.lineTo(bubbleRect.left + bw * 0.68f, bottom - dp(2f))
        bubblePath.close()

        shadowPaint.color = palette.shadow
        canvas.save()
        canvas.translate(0f, dp(1.5f))
        canvas.drawPath(bubblePath, shadowPaint)
        canvas.restore()

        fillPaint.color = palette.bubble
        canvas.drawPath(bubblePath, fillPaint)

        textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textPaint.color = palette.bubbleText
        textPaint.textSize = min(bw * 0.62f, dp(34f))
        drawCenteredText(
            canvas, popupChar.toString(),
            bubbleRect.centerX(), bubbleRect.centerY() - dp(2f), textPaint
        )
        canvas.restore()
    }

    companion object {
        private val LightPalette = Palette(
            bg = 0xFFD1D3D9.toInt(),
            key = 0xFFFFFFFF.toInt(),
            special = 0xFFB9BCC3.toInt(),
            pressedKey = 0xFFC6C8CF.toInt(),
            pressedSpecial = 0xFF9FA3AD.toInt(),
            text = 0xFF000000.toInt(),
            muted = 0xFF6E6E73.toInt(),
            shadow = 0x4D000000,
            bubble = 0xFFFFFFFF.toInt(),
            bubbleText = 0xFF000000.toInt(),
            divider = 0x33000000
        )
        private val DarkPalette = Palette(
            bg = 0xFF1B1B1F.toInt(),
            key = 0xFF5F5F66.toInt(),
            special = 0xFF3E3E44.toInt(),
            pressedKey = 0xFF8E8E96.toInt(),
            pressedSpecial = 0xFF63636A.toInt(),
            text = 0xFFFFFFFF.toInt(),
            muted = 0xFFAEAEB2.toInt(),
            shadow = 0x66000000,
            bubble = 0xFF8E8E96.toInt(),
            bubbleText = 0xFFFFFFFF.toInt(),
            divider = 0x33FFFFFF
        )
        private const val EnterBlue = 0xFF0A84FF.toInt()

        private fun blend(from: Int, to: Int, fraction: Float): Int {
            val t = fraction.coerceIn(0f, 1f)
            val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * t).toInt()
            val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * t).toInt()
            val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).toInt()
            return Color.rgb(r, g, b)
        }
    }
}
