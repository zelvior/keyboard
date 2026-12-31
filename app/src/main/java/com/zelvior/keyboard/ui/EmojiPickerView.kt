package com.zelvior.keyboard.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.widget.OverScroller
import com.zelvior.keyboard.data.EmojiData
import com.zelvior.keyboard.data.EmojiEntry
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Scrollable emoji grid.
 *
 * Cells are drawn with the bundled Noto Color Emoji font
 * (tools/fetch_emoji_assets.py) whenever that font has the glyph;
 * bundled Twemoji PNGs are the fallback for anything the font lacks,
 * and only then the system font. This keeps the picker looking like
 * Google's emoji set everywhere, and makes the newest emojis visible
 * on old Android versions too.
 * The text inserted into other apps is always standard Unicode.
 */
class EmojiPickerView(context: Context) : View(context) {

    var onEmojiSelected: ((String) -> Unit)? = null

    /** Called when the user picks a tone in the long-press strip. */
    var onSkinToneChosen: ((Int) -> Unit)? = null

    /**
     * Persisted default tone (-1 = none, 0..4). When set, every
     * skin-tone-capable emoji in the grid is rendered — and inserted —
     * with this tone, so one selection recolours the whole set.
     */
    var defaultSkinTone: Int = -1
        set(value) {
            field = value.coerceIn(-1, 4)
            invalidate()
        }

    var dark: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var entries: List<EmojiEntry> = emptyList()
        set(value) {
            field = value
            scrollY = 0f
            scroller.forceFinished(true)
            missingFiles.clear()
            invalidate()
        }

    private var columns = 8
    private val density: Float = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    private var scrollY = 0f
    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null

    private var downX = 0f
    private var downY = 0f
    private var downScrollY = 0f
    private var dragging = false
    private var activePointerId = -1

    private val handler = Handler(Looper.getMainLooper())
    private var longPressRunnable: Runnable? = null

    // Skin-tone long-press overlay state.
    private var toneEntry: EmojiEntry? = null
    private var toneCell: RectF? = null
    private var toneSelected = 2

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
    }

    private val missingFiles = HashSet<String>()
    private val bitmapCache: LruCache<String, Bitmap> = object :
        LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            maxOf(1, value.byteCount / 1024)
    }

    private var emojiTypeface: Typeface? = null
    private var emojiTypefaceTried = false

    private val cellSize: Float get() = if (width > 0) width / columns.toFloat() else dp(44f)
    private val rowHeight: Float get() = cellSize * 0.98f
    private fun contentHeight(): Float {
        val rows = (entries.size + columns - 1) / columns
        return rows * rowHeight
    }
    private fun maxScroll(): Float = maxOf(0f, contentHeight() - height)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) {
            // Reference cells are ~46pt wide: 7 columns on small phones,
            // up to 10 on tablets/landscape.
            columns = (w / density / 46f).roundToInt().coerceIn(7, 10)
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) {
            dp(360f).toInt()
        } else {
            MeasureSpec.getSize(widthSpec)
        }
        val h = if (MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED) {
            dp(300f).toInt()
        } else {
            MeasureSpec.getSize(heightSpec)
        }
        setMeasuredDimension(w, h)
    }

    override fun computeScroll() {
        super.computeScroll()
        if (scroller.computeScrollOffset()) {
            scrollY = scroller.currY.toFloat()
            invalidate()
        }
    }

    private fun cellRect(index: Int): RectF {
        val row = index / columns
        val col = index % columns
        val left = col * cellSize
        val top = row * rowHeight - scrollY
        return RectF(left, top, left + cellSize, top + rowHeight)
    }

    private fun entryAt(x: Float, y: Float): Pair<Int, EmojiEntry>? {
        if (x < 0 || x >= width) return null
        val contentY = y + scrollY
        if (contentY < 0) return null
        val col = (x / cellSize).toInt()
        val row = (contentY / rowHeight).toInt()
        val index = row * columns + col
        if (index !in entries.indices) return null
        return index to entries[index]
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                downX = event.x
                downY = event.y
                downScrollY = scrollY
                dragging = false
                scroller.forceFinished(true)
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
                velocityTracker?.addMovement(event)
                scheduleToneLongPress(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.getPointerId(event.actionIndex) != activePointerId) return true
                velocityTracker?.addMovement(event)
                if (toneEntry != null) {
                    updateToneSelection(event.x)
                    return true
                }
                val dy = event.y - downY
                if (!dragging && abs(dy) > dp(8f)) {
                    dragging = true
                    cancelToneLongPress()
                }
                if (dragging) {
                    scrollY = (downScrollY - dy).coerceIn(0f, maxScroll())
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                velocityTracker?.addMovement(event)
                cancelToneLongPress()
                if (toneEntry != null) {
                    val entry = toneEntry!!
                    val emoji = EmojiData.withSkinTone(entry.emoji, toneSelected)
                    onSkinToneChosen?.invoke(toneSelected)
                    toneEntry = null
                    toneCell = null
                    invalidate()
                    onEmojiSelected?.invoke(emoji)
                } else if (!dragging) {
                    entryAt(event.x, event.y)?.let { (_, entry) ->
                        val emoji = if (entry.skinToneCapable &&
                            defaultSkinTone >= 0
                        ) {
                            EmojiData.withSkinTone(entry.emoji, defaultSkinTone)
                        } else {
                            entry.emoji
                        }
                        onEmojiSelected?.invoke(emoji)
                    }
                } else {
                    velocityTracker?.computeCurrentVelocity(1000)
                    val velocityY = -(velocityTracker?.yVelocity ?: 0f)
                    if (abs(velocityY) > dp(400f)) {
                        scroller.fling(
                            0, scrollY.toInt(), 0, velocityY.toInt(),
                            0, 0, 0, maxScroll().toInt()
                        )
                        invalidate()
                    }
                }
                velocityTracker?.recycle()
                velocityTracker = null
                activePointerId = -1
                dragging = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelToneLongPress()
                toneEntry = null
                toneCell = null
                velocityTracker?.recycle()
                velocityTracker = null
                activePointerId = -1
                dragging = false
                invalidate()
                return true
            }
        }
        return false
    }

    private fun scheduleToneLongPress(x: Float, y: Float) {
        cancelToneLongPress()
        val (_, entry) = entryAt(x, y) ?: return
        if (!entry.skinToneCapable) return
        val index = entries.indexOf(entry)
        val runnable = Runnable {
            if (activePointerId == -1) return@Runnable
            toneEntry = entry
            toneCell = cellRect(index)
            toneSelected = if (defaultSkinTone >= 0) defaultSkinTone else 2
            invalidate()
        }
        longPressRunnable = runnable
        handler.postDelayed(runnable, 380L)
    }

    private fun cancelToneLongPress() {
        longPressRunnable?.let { handler.removeCallbacks(it) }
        longPressRunnable = null
    }

    private fun toneStripRect(cell: RectF): RectF {
        val diameter = cellSize * 0.86f
        val w = diameter * 5f
        val cx = cell.centerX().coerceIn(
            w / 2f + dp(4f), width - w / 2f - dp(4f)
        )
        var top = cell.top - diameter - dp(18f)
        if (top < dp(6f)) top = cell.bottom + dp(18f)
        return RectF(cx - w / 2f, top, cx + w / 2f, top + diameter)
    }

    private fun updateToneSelection(x: Float) {
        val cell = toneCell ?: return
        val strip = toneStripRect(cell)
        val diameter = cellSize * 0.86f
        val index = ((x - strip.left) / diameter).toInt().coerceIn(0, 4)
        if (index != toneSelected) {
            toneSelected = index
            invalidate()
        }
    }

    // -- drawing ---------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(if (dark) 0xFF1B1B1F.toInt() else 0xFFD1D3D9.toInt())
        if (entries.isEmpty()) {
            textPaint.color = if (dark) 0xFFAEAEB2.toInt() else 0xFF6E6E73.toInt()
            textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textPaint.textSize = dp(15f)
            val metrics = textPaint.fontMetrics
            canvas.drawText(
                "No emojis found",
                width / 2f,
                height / 2f - (metrics.ascent + metrics.descent) / 2f,
                textPaint
            )
            return
        }

        val firstRow = (scrollY / rowHeight).toInt().coerceAtLeast(0)
        val lastRow = ((scrollY + height) / rowHeight).toInt() + 1
        for (row in firstRow..lastRow) {
            for (col in 0 until columns) {
                val index = row * columns + col
                if (index !in entries.indices) continue
                val rect = cellRect(index)
                drawCell(canvas, entries[index], rect)
            }
        }
        drawToneStrip(canvas)
    }

    private fun drawCell(canvas: Canvas, entry: EmojiEntry, rect: RectF) {
        val shown = if (entry.skinToneCapable && defaultSkinTone >= 0) {
            EmojiData.withSkinTone(entry.emoji, defaultSkinTone)
        } else {
            entry.emoji
        }
        val size = minOf(rect.width(), rect.height()) * 0.78f
        drawEmojiGlyph(canvas, shown, rect.centerX(), rect.centerY(), size)
    }

    /**
     * Renders one emoji centred at ([cx], [cy]) inside a [size] box:
     * bundled Noto Color Emoji font first (when it actually has the
     * glyph), then a bundled Twemoji PNG, then the system font.
     */
    private fun drawEmojiGlyph(
        canvas: Canvas, emoji: String, cx: Float, cy: Float, size: Float
    ) {
        val face = emojiTypeface()
        if (face !== Typeface.DEFAULT) {
            textPaint.typeface = face
            textPaint.textSize = emojiTextSize(size)
            if (fontHasGlyph(emoji)) {
                val metrics = textPaint.fontMetrics
                val baseline = cy - (metrics.ascent + metrics.descent) / 2f
                canvas.drawText(emoji, cx, baseline, textPaint)
                return
            }
        }
        val bitmap = emojiBitmap(emoji)
        if (bitmap != null) {
            val dst = RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
            canvas.drawBitmap(bitmap, null, dst, fillPaint)
            return
        }
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = emojiTextSize(size)
        val metrics = textPaint.fontMetrics
        val baseline = cy - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(emoji, cx, baseline, textPaint)
    }

    private fun emojiTextSize(size: Float): Float = size * 1.05f

    /**
     * True when the currently set typeface has a glyph for the emoji's
     * first code point. Checking the whole cluster is unreliable for
     * ZWJ/flag sequences (the font composes them from parts), so the
     * base character is the right gate. Always true pre-API 23, where
     * [Paint.hasGlyph] does not exist yet.
     */
    private fun fontHasGlyph(emoji: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        if (emoji.isEmpty()) return false
        val first = emoji.codePointAt(0)
        val base = emoji.substring(0, Character.charCount(first))
        return try {
            textPaint.hasGlyph(base)
        } catch (_: Exception) {
            false
        }
    }

    private fun drawToneStrip(canvas: Canvas) {
        val entry = toneEntry ?: return
        val cell = toneCell ?: return
        val strip = toneStripRect(cell)
        val diameter = cellSize * 0.86f
        val tones = intArrayOf(
            0xFFFFDFC4.toInt(), 0xFFF1C27D.toInt(), 0xFFE0AC69.toInt(),
            0xFFC68642.toInt(), 0xFF8D5524.toInt()
        )
        tones.forEachIndexed { index, color ->
            val cx = strip.left + diameter * index + diameter / 2f
            val cy = strip.centerY()
            fillPaint.color = color
            canvas.drawCircle(cx, cy, diameter * 0.36f, fillPaint)
            if (index == toneSelected) {
                ringPaint.color = if (dark) 0xFFFFFFFF.toInt() else 0xFF111318.toInt()
                canvas.drawCircle(cx, cy, diameter * 0.44f, ringPaint)
            }
            // Preview the toned emoji inside the selected circle.
            if (index == toneSelected) {
                val toned = EmojiData.withSkinTone(entry.emoji, index)
                drawEmojiGlyph(canvas, toned, cx, cy, diameter * 0.62f)
            }
        }
    }

    private fun emojiBitmap(emoji: String): Bitmap? {
        for (fileName in EmojiData.emojiFileNames(emoji)) {
            bitmapCache.get(fileName)?.let { return it }
            if (fileName in missingFiles) continue
            val bitmap = try {
                context.assets.open("emoji/$fileName").use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } catch (_: Exception) {
                null
            }
            if (bitmap == null) {
                missingFiles.add(fileName)
                continue
            }
            bitmapCache.put(fileName, bitmap)
            return bitmap
        }
        return null
    }

    private fun emojiTypeface(): Typeface {
        if (!emojiTypefaceTried) {
            emojiTypefaceTried = true
            emojiTypeface = try {
                Typeface.createFromAsset(context.assets, "fonts/NotoColorEmoji.ttf")
            } catch (_: Exception) {
                null
            }
        }
        return emojiTypeface ?: Typeface.DEFAULT
    }
}
