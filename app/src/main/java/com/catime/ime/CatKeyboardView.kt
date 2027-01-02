package com.catime.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.catime.cat.KeyFeedbackType
import com.catime.cat.KeyboardLayoutMode
import com.catime.zhuyin.ZhuyinSymbols
import kotlin.math.min

enum class KeyCode {
    CHAR,
    T9_DIGIT,
    T9_SYLLABLE,
    T9_PUNCT,
    ZHUYIN,
    CLEAR_COMPOSING,
    SHIFT,
    BACKSPACE,
    MODE_SYMBOLS,
    COMMA,
    SPACE,
    LANG_TOGGLE,
    ACTION
}

data class KeySpec(
    val code: KeyCode,
    val label: String,
    val value: String = label,
    val subLabel: String = "",
    val weight: Float = 1f,
    val isFunction: Boolean = false,
    val isAction: Boolean = false,
    val isHighlighted: Boolean = false,
    /** Typed instead of [value] when the key is held. */
    val longPressValue: String = ""
)

/** What the round action key of the Material style shows. */
enum class ActionIcon { ENTER, SEARCH, SEND, GO, NEXT, DONE }

/**
 * High-speed custom Canvas keyboard view supporting 4 core layouts + Symbols:
 * 1. PINYIN_9   (Chinese 9-Grid T9: uppercase ABC..WXYZ, left dynamic syllable/punct column)
 * 2. PINYIN_26  (Chinese 26-Key QWERTY: uppercase Q..M display, lowercase pinyin input)
 * 3. ENGLISH_26 (English 26-Key QWERTY: lowercase q..m default, Shift toggles Q..M)
 * 4. ZHUYIN     (Traditional Chinese Dachen 4x10 grid: hold a key for the digit / letter in its corner)
 */
class CatKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface Listener {
        fun onKeyTriggered(key: KeySpec, centerX: Float, centerY: Float, feedbackType: KeyFeedbackType)

        /** A key with a [KeySpec.longPressValue] was held; its normal tap has already been delivered. */
        fun onKeyLongPressed(key: KeySpec) {}
    }

    var listener: Listener? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private var colors: CatKeyboardColors = CatKeyboardThemes.LIGHT
    private var layoutMode: KeyboardLayoutMode = KeyboardLayoutMode.PINYIN_26
    private var isSymbolsMode: Boolean = false
    private var forceAsciiSymbols: Boolean = false
    private var isShiftOn: Boolean = false
    private var isCompactLandscape: Boolean = false
    private var isMaterialStyle: Boolean = false
    private var actionLabel: String = "Send"
    private var actionIcon: ActionIcon = ActionIcon.ENTER
    private var copy: LocalizedCopy = AppStrings.current(context)
    private var isComposingActive: Boolean = false
    private var t9Syllables: List<String> = emptyList()
    private var pinnedT9Syllable: String? = null
    var hapticEnabled: Boolean = true

    private class KeyBox(val spec: KeySpec, val rect: RectF = RectF())

    private var rows: List<List<KeyBox>> = emptyList()
    private val activePointers = HashMap<Int, KeyBox>()

    // Repeat backspace handler
    private val handler = Handler(Looper.getMainLooper())
    private var repeatingBackspaceBox: KeyBox? = null
    private val backspaceRepeater = object : Runnable {
        override fun run() {
            val box = repeatingBackspaceBox ?: return
            dispatchKey(box)
            handler.postDelayed(this, 62L)
        }
    }

    // Hold-for-alternate handler (Zhuyin digits / letters, Material English digits)
    private var longPressSpec: KeySpec? = null
    private val longPressRunnable = Runnable {
        val spec = longPressSpec ?: return@Runnable
        longPressSpec = null
        if (hapticEnabled) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        listener?.onKeyLongPressed(spec)
    }

    private val keyBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
    }
    private val keyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val smallTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(1.55f)
    }

    private val shiftPath = Path()
    private val backspacePath = Path()
    private val iconPath = Path()
    private val iconRect = RectF()
    private val textBounds = Rect()

    init {
        rebuildModel()
    }

    fun setTheme(newColors: CatKeyboardColors) {
        colors = newColors
        invalidate()
    }

    fun setLayoutMode(mode: KeyboardLayoutMode) {
        if (layoutMode != mode || isSymbolsMode) {
            layoutMode = mode
            isSymbolsMode = false
            forceAsciiSymbols = false
            if (mode.isChinese) {
                isShiftOn = false
            }
            t9Syllables = emptyList()
            pinnedT9Syllable = null
            isComposingActive = false
            rebuildAndRelayout()
        }
    }

    fun getLayoutMode(): KeyboardLayoutMode = layoutMode

    fun isChinese(): Boolean = layoutMode.isChinese

    fun setT9State(composing: Boolean, syllables: List<String>, pinned: String?) {
        if (isComposingActive != composing || t9Syllables != syllables || pinnedT9Syllable != pinned) {
            isComposingActive = composing
            t9Syllables = syllables
            pinnedT9Syllable = pinned
            if (layoutMode == KeyboardLayoutMode.PINYIN_9 && !isSymbolsMode) {
                rebuildAndRelayout()
            }
        }
    }

    fun setComposingActive(composing: Boolean) {
        if (isComposingActive != composing) {
            isComposingActive = composing
            // The Zhuyin layout looks the same while composing
            if (layoutMode.isChinese && layoutMode != KeyboardLayoutMode.ZHUYIN && !isSymbolsMode) {
                rebuildAndRelayout()
            }
        }
    }

    fun setShift(on: Boolean) {
        if (isShiftOn != on) {
            isShiftOn = on
            rebuildAndRelayout()
        }
    }

    fun isShift(): Boolean = isShiftOn

    fun setSymbolsMode(symbols: Boolean, forceAscii: Boolean = false) {
        val nextForceAscii = if (symbols) forceAscii else false
        if (isSymbolsMode != symbols || forceAsciiSymbols != nextForceAscii) {
            isSymbolsMode = symbols
            forceAsciiSymbols = nextForceAscii
            rebuildAndRelayout()
        }
    }

    fun isSymbols(): Boolean = isSymbolsMode

    fun setLocalizedCopy(newCopy: LocalizedCopy) {
        if (copy.lang != newCopy.lang) {
            copy = newCopy
            rebuildAndRelayout()
        }
    }

    fun setActionLabel(label: String) {
        if (actionLabel != label) {
            actionLabel = label
            rebuildAndRelayout()
        }
    }

    fun setActionIcon(icon: ActionIcon) {
        if (actionIcon != icon) {
            actionIcon = icon
            invalidate()
        }
    }

    /** Flat Gboard-like look: borderless keys with corner hints, a space pill and a round action key. */
    fun setMaterialStyle(material: Boolean) {
        if (isMaterialStyle != material) {
            isMaterialStyle = material
            rebuildAndRelayout()
        }
    }

    fun setCompactLandscape(compact: Boolean) {
        if (isCompactLandscape != compact) {
            isCompactLandscape = compact
            requestLayout()
        }
    }

    fun cancelAllTouches() {
        activePointers.clear()
        stopBackspaceRepeat()
        cancelLongPress()
        invalidate()
    }

    private fun rebuildAndRelayout() {
        rebuildModel()
        layoutKeys(width, height)
        invalidate()
    }

    private fun rebuildModel() {
        val modelRows: List<List<KeySpec>> = when {
            isSymbolsMode -> buildSymbolsRows()
            layoutMode == KeyboardLayoutMode.PINYIN_9 -> buildPinyin9Rows()
            layoutMode == KeyboardLayoutMode.PINYIN_26 -> buildQwertyRows(chineseUppercase = true)
            layoutMode == KeyboardLayoutMode.ZHUYIN -> buildZhuyinRows()
            else -> buildQwertyRows(chineseUppercase = false)
        }
        rows = modelRows.map { r -> r.map { KeyBox(it) } }
    }

    private fun buildQwertyRows(chineseUppercase: Boolean): List<List<KeySpec>> {
        fun makeLetterKey(ch: Char): KeySpec {
            return if (chineseUppercase) {
                // Chinese 26-Key: UPPERCASE visual label ("Q"), lowercase pinyin value ("q")
                KeySpec(KeyCode.CHAR, label = ch.uppercase(), value = ch.toString())
            } else {
                // English 26-Key: lowercase default ("q"), Shift -> uppercase ("Q")
                val s = if (isShiftOn) ch.uppercase() else ch.toString()
                KeySpec(KeyCode.CHAR, label = s, value = s)
            }
        }

        val r1 = "qwertyuiop".mapIndexed { i, ch ->
            val digit = "1234567890"[i].toString()
            if (isMaterialStyle) makeLetterKey(ch).copy(subLabel = digit, longPressValue = digit) else makeLetterKey(ch)
        }
        val r2 = "asdfghjkl".map { makeLetterKey(it) }
        val r3 = buildList {
            if (chineseUppercase) {
                add(
                    if (isComposingActive) {
                        KeySpec(KeyCode.CLEAR_COMPOSING, copy.keyClear, weight = 1.48f, isFunction = true)
                    } else {
                        KeySpec(KeyCode.CHAR, "？", "？", weight = 1.48f, isFunction = true)
                    }
                )
            } else {
                add(KeySpec(KeyCode.SHIFT, "⇧", weight = 1.48f, isFunction = true))
            }
            "zxcvbnm".forEach { add(makeLetterKey(it)) }
            add(KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.48f, isFunction = true))
        }
        if (isMaterialStyle) {
            return listOf(r1, r2, r3, buildMaterialBottomRow("?123", ",", copy.keySpace, "."))
        }
        val r4 = listOf(
            KeySpec(KeyCode.MODE_SYMBOLS, "123", weight = 1.55f, isFunction = true),
            KeySpec(KeyCode.COMMA, if (chineseUppercase) "，" else ",", weight = 1.0f),
            KeySpec(KeyCode.SPACE, if (!chineseUppercase && copy.lang == UiLanguage.EN) copy.keySpace else "", value = " ", weight = 3.85f),
            KeySpec(KeyCode.LANG_TOGGLE, "中/英", weight = 1.45f, isFunction = true),
            KeySpec(KeyCode.ACTION, actionLabel, weight = 2.15f, isAction = true)
        )
        return listOf(r1, r2, r3, r4)
    }

    private fun buildMaterialBottomRow(
        modeLabel: String,
        comma: String,
        spaceLabel: String,
        period: String
    ): List<KeySpec> = listOf(
        KeySpec(KeyCode.MODE_SYMBOLS, modeLabel, weight = 1.5f, isFunction = true),
        KeySpec(KeyCode.CHAR, comma, weight = 1f),
        KeySpec(KeyCode.LANG_TOGGLE, "中/英", weight = 1f, isFunction = true),
        KeySpec(KeyCode.SPACE, spaceLabel, value = " ", weight = 4f),
        KeySpec(KeyCode.CHAR, period, weight = 1f),
        KeySpec(KeyCode.ACTION, actionLabel, weight = 1.5f, isAction = true)
    )

    /**
     * Standard Dachen arrangement on a 4x10 grid, each key with the digit, letter or punctuation mark of the
     * same physical key in its corner. ㄦ and backspace sit in the bottom row, which keeps all columns aligned.
     */
    private fun buildZhuyinRows(): List<List<KeySpec>> {
        fun zhuyinKey(symbol: Char, hint: Char) = KeySpec(
            KeyCode.ZHUYIN, symbol.toString(), subLabel = hint.toString(), longPressValue = hint.toString()
        )
        fun row(symbols: String, hints: String) = symbols.mapIndexed { i, c -> zhuyinKey(c, hints[i]) }

        return listOf(
            row("ㄅㄉˇˋㄓˊ˙ㄚㄞㄢ", "1234567890"),
            row("ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ", "qwertyuiop"),
            row("ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ", "asdfghjkl："),
            row("ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ", "zxcvbnm…！？"),
            listOf(
                KeySpec(KeyCode.MODE_SYMBOLS, "?123", weight = 1.5f, isFunction = true),
                KeySpec(KeyCode.CHAR, "，", subLabel = "。", longPressValue = "。"),
                KeySpec(KeyCode.LANG_TOGGLE, "中/英", isFunction = true),
                KeySpec(KeyCode.SPACE, "注音", value = " ", weight = 2.9f),
                KeySpec(KeyCode.ZHUYIN, "ㄦ"),
                KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.2f, isFunction = true),
                KeySpec(KeyCode.ACTION, actionLabel, weight = 1.4f, isAction = true)
            )
        )
    }

    private fun buildPinyin9Rows(): List<List<KeySpec>> {
        // Left column: shows dynamic uppercase T9 syllables (BA / CA / A) while composing, or common punctuation at rest!
        fun leftSlot(rowIdx: Int): KeySpec {
            if (isComposingActive && t9Syllables.isNotEmpty()) {
                val syl = t9Syllables.getOrNull(rowIdx)
                if (syl != null) {
                    val isPinned = pinnedT9Syllable.equals(syl, ignoreCase = true)
                    return KeySpec(
                        code = KeyCode.T9_SYLLABLE,
                        label = syl.uppercase(),
                        value = syl.lowercase(),
                        weight = 0.95f,
                        isFunction = !isPinned,
                        isHighlighted = isPinned
                    )
                }
                return KeySpec(KeyCode.CLEAR_COMPOSING, "", value = "", weight = 0.95f, isFunction = true)
            }
            val punct = when (rowIdx) {
                0 -> "，"
                1 -> "。"
                else -> "？"
            }
            return KeySpec(KeyCode.CHAR, punct, punct, weight = 0.95f, isFunction = true)
        }

        val r1 = listOf(
            leftSlot(0),
            KeySpec(KeyCode.T9_PUNCT, "@ / .", value = "，", subLabel = "1", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "ABC", value = "2", subLabel = "2", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "DEF", value = "3", subLabel = "3", weight = 1.42f),
            KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.05f, isFunction = true)
        )
        val r2 = listOf(
            leftSlot(1),
            KeySpec(KeyCode.T9_DIGIT, "GHI", value = "4", subLabel = "4", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "JKL", value = "5", subLabel = "5", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "MNO", value = "6", subLabel = "6", weight = 1.42f),
            if (isComposingActive) {
                KeySpec(KeyCode.CLEAR_COMPOSING, copy.keyClear, weight = 1.05f, isFunction = true)
            } else {
                KeySpec(KeyCode.CHAR, "！", "！", weight = 1.05f, isFunction = true)
            }
        )
        val r3 = listOf(
            leftSlot(2),
            KeySpec(KeyCode.T9_DIGIT, "PQRS", value = "7", subLabel = "7", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "TUV", value = "8", subLabel = "8", weight = 1.42f),
            KeySpec(KeyCode.T9_DIGIT, "WXYZ", value = "9", subLabel = "9", weight = 1.42f),
            KeySpec(KeyCode.MODE_SYMBOLS, "123", weight = 1.05f, isFunction = true)
        )
        val r4 = listOf(
            KeySpec(KeyCode.MODE_SYMBOLS, copy.keySymbols, weight = 0.95f, isFunction = true),
            KeySpec(KeyCode.COMMA, "，", weight = 0.95f),
            KeySpec(KeyCode.SPACE, copy.keySpace, value = " ", weight = 2.50f),
            KeySpec(KeyCode.LANG_TOGGLE, "中/英", weight = 1.15f, isFunction = true),
            KeySpec(KeyCode.ACTION, actionLabel, weight = 1.35f, isAction = true)
        )
        return listOf(r1, r2, r3, r4)
    }

    private fun buildSymbolsRows(): List<List<KeySpec>> {
        val cnMode = layoutMode.isChinese && !forceAsciiSymbols
        val traditional = layoutMode == KeyboardLayoutMode.ZHUYIN
        val r1 = "1234567890".map { KeySpec(KeyCode.CHAR, it.toString()) }
        val r2 = if (cnMode) {
            listOf("@", "#", if (traditional) "$" else "￥", "%", "&", "*", "-", "+", "(", ")").map { KeySpec(KeyCode.CHAR, it) }
        } else {
            listOf("@", "#", "$", "%", "&", "*", "-", "+", "(", ")").map { KeySpec(KeyCode.CHAR, it) }
        }
        val r3 = buildList {
            if (cnMode) {
                add(KeySpec(KeyCode.CHAR, "。", weight = 1.2f))
                val quotes = if (traditional) listOf("「", "」") else listOf("“", "”")
                (listOf("！", "？", "：", "；") + quotes + "、").forEach { add(KeySpec(KeyCode.CHAR, it)) }
            } else {
                add(KeySpec(KeyCode.CHAR, "!", weight = 1.2f))
                listOf("?", ":", ";", "\"", "'", "/", "~").forEach { add(KeySpec(KeyCode.CHAR, it)) }
            }
            add(KeySpec(KeyCode.BACKSPACE, "⌫", weight = 1.5f, isFunction = true))
        }
        if (isMaterialStyle) {
            val returnLabel = if (traditional) "ㄅㄆㄇ" else "ABC"
            return listOf(r1, r2, r3, buildMaterialBottomRow(returnLabel, if (cnMode) "，" else ",", "", "."))
        }
        val r4 = listOf(
            KeySpec(KeyCode.MODE_SYMBOLS, copy.keyReturn, weight = 1.55f, isFunction = true),
            KeySpec(KeyCode.CHAR, ".", weight = 1.0f),
            KeySpec(KeyCode.SPACE, "", value = " ", weight = 3.85f),
            KeySpec(KeyCode.LANG_TOGGLE, "中/英", weight = 1.45f, isFunction = true),
            KeySpec(KeyCode.ACTION, actionLabel, weight = 2.15f, isAction = true)
        )
        return listOf(r1, r2, r3, r4)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val desiredH = dp(bodyHeightDp(isMaterialStyle, isCompactLandscape)).toInt()
        val h = resolveSize(desiredH, heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys(w, h)
    }

    private fun layoutKeys(w: Int, h: Int) {
        if (w <= 0 || h <= 0 || rows.isEmpty()) return
        val isNineGrid = (!isSymbolsMode && layoutMode == KeyboardLayoutMode.PINYIN_9)
        if (isMaterialStyle) {
            layoutMaterialKeys(w, h)
            return
        }
        val padX = dp(if (isNineGrid) 7f else 6f)
        val padTop = dp(5f)
        val padBottom = dp(7f)
        val hGap = dp(if (isNineGrid) 6.5f else 5.8f)
        val vGap = dp(if (isNineGrid) 7.5f else 9.0f)

        val rowCount = rows.size
        val rowHeight = (h - padTop - padBottom - vGap * (rowCount - 1)) / rowCount

        for ((rowIndex, row) in rows.withIndex()) {
            val top = padTop + rowIndex * (rowHeight + vGap)
            val bottom = top + rowHeight
            val totalWeight = row.sumOf { it.spec.weight.toDouble() }.toFloat()

            // Indent row 2 (A..L) symmetrically only on 26-key QWERTY
            val sideExtra = if (!isSymbolsMode && !isNineGrid && rowIndex == 1) {
                (w - padX * 2f) * 0.048f
            } else {
                0f
            }
            val availW = w - (padX + sideExtra) * 2f - hGap * (row.size - 1)
            var curX = padX + sideExtra

            for (box in row) {
                val kw = availW * (box.spec.weight / totalWeight)
                box.rect.set(curX, top, curX + kw, bottom)
                curX += kw + hGap
            }
        }
    }

    /** Borderless keys need no gaps: every pixel belongs to a key. Shorter letter rows are centered on the grid. */
    private fun layoutMaterialKeys(w: Int, h: Int) {
        val padX = dp(4f)
        val padTop = dp(2f)
        val rowHeight = (h - padTop - dp(4f)) / rows.size
        val unit = (w - padX * 2f) / 10f
        for ((rowIndex, row) in rows.withIndex()) {
            val top = padTop + rowIndex * rowHeight
            val totalWeight = row.sumOf { it.spec.weight.toDouble() }.toFloat()
            val isLetterRow = row.all { it.spec.weight == 1f }
            val keyUnit = if (isLetterRow) unit else unit * 10f / totalWeight
            var curX = (w - keyUnit * totalWeight) / 2f
            for (box in row) {
                val kw = keyUnit * box.spec.weight
                box.rect.set(curX, top, curX + kw, top + rowHeight)
                curX += kw
            }
        }
    }

    private fun drawMaterialKey(canvas: Canvas, box: KeyBox, isPressed: Boolean) {
        val spec = box.spec
        val r = box.rect
        val cx = r.centerX()
        val cy = r.centerY()

        when (spec.code) {
            KeyCode.ACTION -> {
                keyBgPaint.color = if (isPressed) colors.actionKeyPressedBg else colors.actionKeyBg
                canvas.drawCircle(cx, cy, min(min(r.width(), r.height()) * 0.5f - dp(2f), dp(22f)), keyBgPaint)
                drawActionIcon(canvas, cx, cy)
                return
            }
            KeyCode.SPACE -> {
                val halfH = min(r.height() * 0.5f - dp(4f), dp(16f))
                keyBgPaint.color = if (isPressed) colors.fnKeyPressedBg else colors.fnKeyBg
                canvas.drawRoundRect(
                    r.left + dp(3f), cy - halfH, r.right - dp(3f), cy + halfH, dp(6f), dp(6f), keyBgPaint
                )
                smallTextPaint.textSize = dp(13f)
                smallTextPaint.color = colors.fnKeyText
                drawCentered(canvas, spec.label, cx, cy, smallTextPaint)
                return
            }
            else -> if (isPressed) {
                keyBgPaint.color = colors.keyPressedBg
                canvas.drawRoundRect(
                    r.left + dp(1.5f), r.top + dp(1.5f), r.right - dp(1.5f), r.bottom - dp(1.5f),
                    dp(8f), dp(8f), keyBgPaint
                )
            }
        }

        when (spec.code) {
            KeyCode.SHIFT -> drawShiftIcon(canvas, cx, cy)
            KeyCode.BACKSPACE -> drawBackspaceIcon(canvas, cx, cy)
            KeyCode.LANG_TOGGLE -> drawGlobeIcon(canvas, cx, cy)
            KeyCode.MODE_SYMBOLS -> {
                smallTextPaint.textSize = dp(15f)
                smallTextPaint.color = colors.fnKeyText
                drawCentered(canvas, spec.label, cx, cy, smallTextPaint)
            }
            else -> {
                val isToneMark = spec.code == KeyCode.ZHUYIN && ZhuyinSymbols.isTone(spec.label[0])
                val labelY = if (spec.subLabel.isEmpty()) cy else cy + dp(4f)
                keyTextPaint.color = colors.keyText
                keyTextPaint.textSize = dp(
                    when {
                        isToneMark -> 28f
                        spec.code == KeyCode.ZHUYIN -> 21f
                        else -> 22f
                    }
                )
                if (isToneMark || isCjkPunctuation(spec.label)) {
                    // These glyphs fill only a corner of their box: center the ink instead
                    keyTextPaint.getTextBounds(spec.label, 0, spec.label.length, textBounds)
                    val inkX = keyTextPaint.measureText(spec.label) * 0.5f - textBounds.exactCenterX()
                    canvas.drawText(spec.label, cx + inkX, labelY - textBounds.exactCenterY(), keyTextPaint)
                } else {
                    drawCentered(canvas, spec.label, cx, labelY, keyTextPaint)
                }
                if (spec.subLabel.isNotEmpty()) {
                    subTextPaint.textSize = dp(10.5f)
                    subTextPaint.color = colors.pinyinText
                    canvas.drawText(spec.subLabel, min(cx + dp(11f), r.right - dp(5f)), r.top + dp(12f), subTextPaint)
                }
            }
        }
    }

    private fun isCjkPunctuation(s: String): Boolean = s.length == 1 && s[0] in "，。、！？：；「」"

    private fun drawCentered(canvas: Canvas, label: String, cx: Float, cy: Float, paint: Paint) {
        val fm = paint.fontMetrics
        canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) * 0.5f, paint)
    }

    private fun drawGlobeIcon(canvas: Canvas, cx: Float, cy: Float) {
        iconStrokePaint.color = colors.fnKeyText
        val r = dp(8.5f)
        canvas.drawCircle(cx, cy, r, iconStrokePaint)
        iconRect.set(cx - r * 0.45f, cy - r, cx + r * 0.45f, cy + r)
        canvas.drawOval(iconRect, iconStrokePaint)
        canvas.drawLine(cx - r * 0.9f, cy - r * 0.38f, cx + r * 0.9f, cy - r * 0.38f, iconStrokePaint)
        canvas.drawLine(cx - r * 0.9f, cy + r * 0.38f, cx + r * 0.9f, cy + r * 0.38f, iconStrokePaint)
    }

    private fun drawActionIcon(canvas: Canvas, cx: Float, cy: Float) {
        iconStrokePaint.color = colors.actionKeyText
        iconStrokePaint.strokeWidth = dp(2f)
        val u = dp(1f)
        fun line(vararg p: Float) {
            iconPath.reset()
            iconPath.moveTo(cx + p[0] * u, cy + p[1] * u)
            for (i in 2 until p.size step 2) iconPath.lineTo(cx + p[i] * u, cy + p[i + 1] * u)
            canvas.drawPath(iconPath, iconStrokePaint)
        }
        when (actionIcon) {
            ActionIcon.ENTER -> {
                line(7f, -6f, 7f, 1.5f, -7f, 1.5f)
                line(-3f, -2.5f, -7f, 1.5f, -3f, 5.5f)
            }
            ActionIcon.SEARCH -> {
                canvas.drawCircle(cx - 1.5f * u, cy - 1.5f * u, 5f * u, iconStrokePaint)
                line(2.3f, 2.3f, 7f, 7f)
            }
            ActionIcon.SEND -> {
                iconPath.reset()
                iconPath.moveTo(cx - 7f * u, cy - 7f * u)
                iconPath.lineTo(cx + 8.5f * u, cy)
                iconPath.lineTo(cx - 7f * u, cy + 7f * u)
                iconPath.lineTo(cx - 7f * u, cy + 1.6f * u)
                iconPath.lineTo(cx + 2f * u, cy)
                iconPath.lineTo(cx - 7f * u, cy - 1.6f * u)
                iconPath.close()
                keyBgPaint.color = colors.actionKeyText
                canvas.drawPath(iconPath, keyBgPaint)
            }
            ActionIcon.GO -> {
                line(-7f, 0f, 7f, 0f)
                line(1.5f, -5.5f, 7f, 0f, 1.5f, 5.5f)
            }
            ActionIcon.NEXT -> {
                line(-8f, 0f, 4f, 0f)
                line(-1f, -5f, 4f, 0f, -1f, 5f)
                line(7.5f, -5.5f, 7.5f, 5.5f)
            }
            ActionIcon.DONE -> line(-6.5f, 0.5f, -2f, 5f, 7f, -4.5f)
        }
        iconStrokePaint.strokeWidth = dp(1.55f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (isMaterialStyle) {
            for (row in rows) for (box in row) drawMaterialKey(canvas, box, isPressed(box))
            return
        }
        val corner = dp(7.5f)
        val shadowOffset = dp(1.1f)

        for (row in rows) {
            for (box in row) {
                val spec = box.spec
                val r = box.rect
                val isPressed = isPressed(box)

                // Subtle bottom key lip shadow
                keyShadowPaint.color = colors.keyShadow
                canvas.drawRoundRect(
                    r.left,
                    r.top + shadowOffset,
                    r.right,
                    r.bottom + shadowOffset,
                    corner,
                    corner,
                    keyShadowPaint
                )

                // Key surface fill
                keyBgPaint.color = when {
                    spec.isAction -> if (isPressed) colors.actionKeyPressedBg else colors.actionKeyBg
                    spec.isHighlighted -> colors.firstCandidateBg
                    spec.isFunction -> if (isPressed) colors.fnKeyPressedBg else colors.fnKeyBg
                    else -> if (isPressed) colors.keyPressedBg else colors.keyBg
                }
                canvas.drawRoundRect(r, corner, corner, keyBgPaint)

                if (spec.isHighlighted) {
                    keyStrokePaint.color = colors.actionKeyBg
                    canvas.drawRoundRect(r, corner, corner, keyStrokePaint)
                }

                val cx = r.centerX()
                val cy = r.centerY()

                when (spec.code) {
                    KeyCode.SHIFT -> drawShiftIcon(canvas, cx, cy)
                    KeyCode.BACKSPACE -> drawBackspaceIcon(canvas, cx, cy)
                    KeyCode.LANG_TOGGLE -> drawLangToggle(canvas, cx, cy)
                    KeyCode.SPACE -> {
                        if (spec.label.isNotEmpty()) {
                            smallTextPaint.textSize = dp(13.5f)
                            smallTextPaint.color = colors.pinyinText
                            smallTextPaint.alpha = 145
                            val fm = smallTextPaint.fontMetrics
                            canvas.drawText(spec.label, cx, cy - (fm.ascent + fm.descent) * 0.5f, smallTextPaint)
                            smallTextPaint.alpha = 255
                        }
                    }
                    KeyCode.COMMA -> {
                        keyTextPaint.textSize = dp(20f)
                        keyTextPaint.color = colors.keyText
                        val fm = keyTextPaint.fontMetrics
                        val baseline = cy - (fm.ascent + fm.descent) * 0.5f - dp(2.2f)
                        canvas.drawText(",", cx, baseline, keyTextPaint)
                    }
                    KeyCode.T9_DIGIT, KeyCode.T9_PUNCT -> {
                        // Crisp 9-Grid dual-label key: bold/clean UPPERCASE letters + subtle digit badge
                        keyTextPaint.textSize = dp(if (spec.code == KeyCode.T9_DIGIT) 17.5f else 15f)
                        keyTextPaint.color = colors.keyText
                        val fm = keyTextPaint.fontMetrics
                        val mainY = cy - (fm.ascent + fm.descent) * 0.5f + dp(3.0f)
                        canvas.drawText(spec.label, cx, mainY, keyTextPaint)

                        if (spec.subLabel.isNotEmpty()) {
                            subTextPaint.textSize = dp(10.5f)
                            subTextPaint.color = colors.pinyinText
                            subTextPaint.alpha = 160
                            canvas.drawText(spec.subLabel, cx, r.top + dp(12.5f), subTextPaint)
                            subTextPaint.alpha = 255
                        }
                    }
                    KeyCode.T9_SYLLABLE -> {
                        smallTextPaint.textSize = dp(14.5f)
                        smallTextPaint.color = if (spec.isHighlighted) colors.firstCandidateText else colors.fnKeyText
                        smallTextPaint.isFakeBoldText = spec.isHighlighted
                        val fm = smallTextPaint.fontMetrics
                        canvas.drawText(spec.label, cx, cy - (fm.ascent + fm.descent) * 0.5f, smallTextPaint)
                        smallTextPaint.isFakeBoldText = false
                    }
                    else -> {
                        val isSmallFn = (spec.code == KeyCode.ACTION ||
                            spec.code == KeyCode.MODE_SYMBOLS ||
                            spec.code == KeyCode.CLEAR_COMPOSING ||
                            spec.label.length >= 2)
                        val paint = if (isSmallFn) {
                            smallTextPaint.apply {
                                textSize = dp(if (spec.isAction) 15.5f else 14f)
                                color = if (spec.isAction) colors.actionKeyText else colors.fnKeyText
                            }
                        } else {
                            keyTextPaint.apply {
                                // Slightly refined size so UPPERCASE Q..M looks super sleek & balanced!
                                textSize = dp(if (layoutMode == KeyboardLayoutMode.PINYIN_26 && !isSymbolsMode) 19.5f else 21f)
                                color = if (spec.isFunction) colors.fnKeyText else colors.keyText
                            }
                        }
                        if (spec.label.isNotEmpty()) {
                            val fm = paint.fontMetrics
                            val baseline = cy - (fm.ascent + fm.descent) * 0.5f
                            // Optically center full-width CJK punctuation whose glyph sits in the bottom-left quadrant
                            val opticalDx = when (spec.label) {
                                "，", "。", "、" -> dp(3.8f)
                                "？", "！", "：", "；" -> dp(2.0f)
                                else -> 0f
                            }
                            canvas.drawText(spec.label, cx + opticalDx, baseline, paint)
                        }
                    }
                }
            }
        }
    }

    /** Compares positions, because a key press can rebuild the boxes (e.g. when composing starts). */
    private fun isPressed(box: KeyBox): Boolean = activePointers.values.any { it === box || it.rect == box.rect }

    private fun drawShiftIcon(canvas: Canvas, cx: Float, cy: Float) {
        iconStrokePaint.color = if (isShiftOn && !isChinese()) colors.actionKeyBg else colors.fnKeyText
        iconStrokePaint.style = if (isShiftOn && !isChinese()) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        shiftPath.reset()
        shiftPath.moveTo(cx, cy - dp(8.5f))
        shiftPath.lineTo(cx + dp(8.5f), cy + dp(0.5f))
        shiftPath.lineTo(cx + dp(3.8f), cy + dp(0.5f))
        shiftPath.lineTo(cx + dp(3.8f), cy + dp(7.5f))
        shiftPath.lineTo(cx - dp(3.8f), cy + dp(7.5f))
        shiftPath.lineTo(cx - dp(3.8f), cy + dp(0.5f))
        shiftPath.lineTo(cx - dp(8.5f), cy + dp(0.5f))
        shiftPath.close()
        canvas.drawPath(shiftPath, iconStrokePaint)
        iconStrokePaint.style = Paint.Style.STROKE
    }

    private fun drawBackspaceIcon(canvas: Canvas, cx: Float, cy: Float) {
        iconStrokePaint.color = colors.fnKeyText
        val w = dp(11f)
        val h = dp(7.2f)
        backspacePath.reset()
        backspacePath.moveTo(cx - w, cy)
        backspacePath.lineTo(cx - w * 0.42f, cy - h)
        backspacePath.lineTo(cx + w * 0.85f, cy - h)
        backspacePath.lineTo(cx + w * 0.85f, cy + h)
        backspacePath.lineTo(cx - w * 0.42f, cy + h)
        backspacePath.close()
        canvas.drawPath(backspacePath, iconStrokePaint)
        val xr = dp(3.2f)
        val xcx = cx + dp(1.8f)
        canvas.drawLine(xcx - xr, cy - xr, xcx + xr, cy + xr, iconStrokePaint)
        canvas.drawLine(xcx + xr, cy - xr, xcx - xr, cy + xr, iconStrokePaint)
    }

    private fun drawLangToggle(canvas: Canvas, cx: Float, cy: Float) {
        val cnActive = isChinese()
        val p = smallTextPaint
        val enUi = (copy.lang == UiLanguage.EN)
        val leftLabel = if (enUi) "EN" else "中"
        val rightLabel = if (enUi) "中" else "英"
        val leftActive = if (enUi) !cnActive else cnActive

        p.textSize = dp(if (leftActive) 13.5f else 11f)
        p.color = colors.fnKeyText
        p.alpha = if (leftActive) 255 else 135
        val fm1 = p.fontMetrics
        val base1 = cy - (fm1.ascent + fm1.descent) * 0.5f
        canvas.drawText(leftLabel, cx - dp(11f), base1, p)

        p.textSize = dp(10.5f)
        p.alpha = 110
        canvas.drawText("/", cx + dp(1.5f), base1, p)

        p.textSize = dp(if (!leftActive) 13.5f else 11f)
        p.alpha = if (!leftActive) 255 else 135
        canvas.drawText(rightLabel, cx + dp(11.5f), base1, p)
        p.alpha = 255
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val idx = event.actionIndex
        val pointerId = event.getPointerId(idx)

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(idx)
                val y = event.getY(idx)
                val hit = findKey(x, y)
                if (hit != null && (hit.spec.label.isNotEmpty() ||
                        hit.spec.code == KeyCode.SPACE ||
                        hit.spec.code == KeyCode.BACKSPACE ||
                        hit.spec.code == KeyCode.SHIFT)
                ) {
                    activePointers[pointerId] = hit
                    cancelLongPress()
                    dispatchKey(hit)
                    if (hit.spec.longPressValue.isNotEmpty()) {
                        longPressSpec = hit.spec
                        handler.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                    }
                    if (hit.spec.code == KeyCode.BACKSPACE) {
                        repeatingBackspaceBox = hit
                        handler.removeCallbacks(backspaceRepeater)
                        handler.postDelayed(backspaceRepeater, 280L)
                    }
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val bs = repeatingBackspaceBox
                if (bs != null) {
                    var stillOnBackspace = false
                    val tol = dp(12f)
                    for (i in 0 until event.pointerCount) {
                        val pid = event.getPointerId(i)
                        if (activePointers[pid] === bs) {
                            val mx = event.getX(i)
                            val my = event.getY(i)
                            if (mx >= bs.rect.left - tol && mx <= bs.rect.right + tol &&
                                my >= bs.rect.top - tol && my <= bs.rect.bottom + tol
                            ) {
                                stillOnBackspace = true
                            } else {
                                activePointers.remove(pid)
                            }
                        }
                    }
                    if (!stillOnBackspace) {
                        stopBackspaceRepeat()
                        invalidate()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val prev = activePointers.remove(pointerId)
                if (prev != null && prev.spec === longPressSpec) {
                    cancelLongPress()
                }
                if (prev != null && prev === repeatingBackspaceBox) {
                    stopBackspaceRepeat()
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelAllTouches()
                return true
            }
        }
        return true
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        longPressSpec = null
        handler.removeCallbacks(longPressRunnable)
    }

    private fun stopBackspaceRepeat() {
        repeatingBackspaceBox = null
        handler.removeCallbacks(backspaceRepeater)
    }

    private fun dispatchKey(box: KeyBox) {
        if (box.spec.code == KeyCode.CLEAR_COMPOSING && box.spec.label.isEmpty()) return
        if (hapticEnabled) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        val fbType = when (box.spec.code) {
            KeyCode.BACKSPACE, KeyCode.CLEAR_COMPOSING -> KeyFeedbackType.DELETE
            KeyCode.SPACE -> KeyFeedbackType.SPACE
            KeyCode.ACTION -> KeyFeedbackType.ACTION
            KeyCode.CHAR, KeyCode.T9_DIGIT, KeyCode.T9_PUNCT, KeyCode.T9_SYLLABLE, KeyCode.ZHUYIN, KeyCode.COMMA -> KeyFeedbackType.LETTER
            else -> KeyFeedbackType.OTHER
        }
        listener?.onKeyTriggered(box.spec, box.rect.centerX(), box.rect.centerY(), fbType)
    }

    private fun findKey(x: Float, y: Float): KeyBox? {
        for (row in rows) {
            for (box in row) {
                if (box.rect.contains(x, y)) return box
            }
        }
        var best: KeyBox? = null
        var bestDist = Float.MAX_VALUE
        for (row in rows) {
            for (box in row) {
                val dx = x - box.rect.centerX()
                val dy = y - box.rect.centerY()
                val d = dx * dx + dy * dy
                if (d < bestDist) {
                    bestDist = d
                    best = box
                }
            }
        }
        return best
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            cancelAllTouches()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAllTouches()
    }

    companion object {
        /** Height of the key area. The Zhuyin layout has five rows instead of four. */
        fun bodyHeightDp(material: Boolean, landscape: Boolean): Float = when {
            material -> if (landscape) 184f else 248f
            else -> if (landscape) 168f else 224f
        }
    }
}
