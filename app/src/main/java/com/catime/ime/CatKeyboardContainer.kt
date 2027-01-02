package com.catime.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.catime.audio.CatSoundEngine
import com.catime.cat.CatExpression
import com.catime.cat.CatOverlayView
import com.catime.cat.CatSkin
import com.catime.cat.CatSkinStore
import com.catime.cat.CatVectorDrawer
import com.catime.cat.KeyFeedbackType
import com.catime.cat.KeyboardLayoutMode
import com.catime.clipboard.ClipboardItem
import com.catime.clipboard.ClipboardStore
import com.catime.clipboard.QuickPhraseItem
import com.catime.pinyin.Candidate

/**
 * Reusable live vector mini-preview of any CatSkin breed.
 */
class MiniCatPreviewView(
    context: Context,
    val skin: CatSkin,
    private val previewScale: Float = 0.92f
) : View(context) {
    private val drawer = CatVectorDrawer(resources.displayMetrics.density)
    var darkBackground: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawer.drawCatBodyAndFace(
            canvas = canvas,
            skin = skin,
            cx = width * 0.5f,
            cy = height * 0.50f,
            scale = previewScale,
            sitScale = 1f,
            expression = CatExpression.NORMAL,
            gazeX = 0f,
            gazeY = 0f,
            isDarkMode = darkBackground
        )
    }
}

/**
 * Mini schematic icon illustrating 9-Grid vs 26-Key vs EN-26 inside the Keyboard Layout Picker panel.
 */
private class LayoutSchematicView(
    context: Context,
    private val mode: KeyboardLayoutMode,
    private val strokeColor: Int,
    private val accentColor: Int
) : View(context) {
    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = v * d

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.3f)
        color = strokeColor
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = accentColor
        textSize = dp(10.5f)
        isFakeBoldText = true
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = dp(4f)
        rect.set(pad, pad, width - pad, height - pad)
        canvas.drawRoundRect(rect, dp(5f), dp(5f), boxPaint)

        when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> {
                // Crisp 3x3 grid dots/cells
                val cellW = (rect.width() - dp(8f)) / 3f
                val cellH = (rect.height() - dp(8f)) / 3f
                for (r in 0..2) {
                    for (c in 0..2) {
                        val l = rect.left + dp(3f) + c * (cellW + dp(1f))
                        val t = rect.top + dp(3f) + r * (cellH + dp(1f))
                        canvas.drawRoundRect(l, t, l + cellW - dp(1f), t + cellH - dp(1f), dp(1.5f), dp(1.5f), boxPaint)
                    }
                }
            }
            KeyboardLayoutMode.PINYIN_26 -> {
                val fm = textPaint.fontMetrics
                canvas.drawText("拼 QW", width * 0.5f, height * 0.5f - (fm.ascent + fm.descent) * 0.5f, textPaint)
            }
            KeyboardLayoutMode.ZHUYIN -> {
                val fm = textPaint.fontMetrics
                canvas.drawText("ㄅㄆㄇ", width * 0.5f, height * 0.5f - (fm.ascent + fm.descent) * 0.5f, textPaint)
            }
            KeyboardLayoutMode.ENGLISH_26 -> {
                val fm = textPaint.fontMetrics
                canvas.drawText("EN az", width * 0.5f, height * 0.5f - (fm.ascent + fm.descent) * 0.5f, textPaint)
            }
        }
    }
}

/**
 * Custom crisp monochrome vector icon view for the 5-icon minimalist IME toolbar.
 */
internal class ToolbarIconView(
    context: Context,
    private val iconType: Type
) : View(context) {

    enum class Type {
        SETTINGS, KEYBOARD, CAT_SKIN, CLIPBOARD, SMILE, SOUND, HIDE_KB, BACK, BATCH_LIST
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    var iconColor: Int = Color.parseColor("#2C2F36")
        set(value) {
            field = value
            invalidate()
        }
    var pillColor: Int = Color.TRANSPARENT
        set(value) {
            field = value
            invalidate()
        }
    var isMuted: Boolean = false
        set(value) {
            field = value
            invalidate()
        }
    var isNineGridBadge: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(1.4f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val tempRect = RectF()
    private val tempPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width * 0.5f
        val cy = height * 0.5f

        // Plump rounded pill active highlight following whichever panel is currently open!
        if (pillColor != Color.TRANSPARENT) {
            fillPaint.color = pillColor
            val halfW = dp(17.5f)
            val halfH = dp(13.5f)
            tempRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            canvas.drawRoundRect(tempRect, halfH, halfH, fillPaint)
        }

        strokePaint.color = iconColor
        fillPaint.color = iconColor

        when (iconType) {
            Type.SETTINGS -> {
                val teeth = 6
                val outerR = dp(7.8f)
                val innerR = dp(5.5f)
                val step = (2.0 * Math.PI) / (teeth * 4)
                tempPath.reset()
                for (i in 0 until teeth * 4) {
                    val phase = i % 4
                    val r = if (phase == 0 || phase == 1) outerR else innerR
                    val angle = i * step - Math.PI / 2.0
                    val x = cx + (Math.cos(angle) * r).toFloat()
                    val y = cy + (Math.sin(angle) * r).toFloat()
                    if (i == 0) tempPath.moveTo(x, y) else tempPath.lineTo(x, y)
                }
                tempPath.close()
                canvas.drawPath(tempPath, strokePaint)
                canvas.drawCircle(cx, cy, dp(2.4f), strokePaint)
            }
            Type.KEYBOARD -> {
                if (isNineGridBadge) {
                    // Draw a sleek 3x3 9-grid icon when user is in Pinyin 9-Grid mode!
                    tempRect.set(cx - dp(7.2f), cy - dp(6.4f), cx + dp(7.2f), cy + dp(6.4f))
                    canvas.drawRoundRect(tempRect, dp(2.2f), dp(2.2f), strokePaint)
                    for (r in -1..1) {
                        for (c in -1..1) {
                            canvas.drawCircle(cx + c * dp(3.4f), cy + r * dp(3.1f), dp(0.95f), fillPaint)
                        }
                    }
                } else {
                    // Standard 26-key keyboard line icon
                    tempRect.set(cx - dp(8.5f), cy - dp(5.5f), cx + dp(8.5f), cy + dp(5.5f))
                    canvas.drawRoundRect(tempRect, dp(2f), dp(2f), strokePaint)
                    for (i in -2..2) {
                        canvas.drawCircle(cx + i * dp(2.7f), cy - dp(1.8f), dp(0.75f), fillPaint)
                    }
                    canvas.drawLine(cx - dp(4.5f), cy + dp(2.3f), cx + dp(4.5f), cy + dp(2.3f), strokePaint)
                }
            }
            Type.CAT_SKIN -> {
                tempPath.reset()
                tempPath.moveTo(cx - dp(6.8f), cy - dp(1.5f))
                tempPath.lineTo(cx - dp(5.8f), cy - dp(7.6f))
                tempPath.lineTo(cx - dp(1.8f), cy - dp(4.5f))
                tempPath.lineTo(cx + dp(1.8f), cy - dp(4.5f))
                tempPath.lineTo(cx + dp(5.8f), cy - dp(7.6f))
                tempPath.lineTo(cx + dp(6.8f), cy - dp(1.5f))
                tempPath.quadTo(cx + dp(7.6f), cy + dp(6.5f), cx, cy + dp(6.6f))
                tempPath.quadTo(cx - dp(7.6f), cy + dp(6.5f), cx - dp(6.8f), cy - dp(1.5f))
                tempPath.close()
                canvas.drawPath(tempPath, strokePaint)
                canvas.drawCircle(cx - dp(2.4f), cy + dp(0.5f), dp(1.0f), fillPaint)
                canvas.drawCircle(cx + dp(2.4f), cy + dp(0.5f), dp(1.0f), fillPaint)
            }
            Type.CLIPBOARD -> {
                // Crisp minimalist clipboard board + top clasp + 2 text lines
                tempRect.set(cx - dp(6.2f), cy - dp(5.8f), cx + dp(6.2f), cy + dp(7.6f))
                canvas.drawRoundRect(tempRect, dp(2.2f), dp(2.2f), strokePaint)
                tempRect.set(cx - dp(3.0f), cy - dp(7.8f), cx + dp(3.0f), cy - dp(4.2f))
                canvas.drawRoundRect(tempRect, dp(1.4f), dp(1.4f), strokePaint)
                canvas.drawLine(cx - dp(3.2f), cy - dp(0.2f), cx + dp(3.2f), cy - dp(0.2f), strokePaint)
                canvas.drawLine(cx - dp(3.2f), cy + dp(3.4f), cx + dp(1.8f), cy + dp(3.4f), strokePaint)
            }
            Type.SMILE -> {
                canvas.drawCircle(cx, cy, dp(7.6f), strokePaint)
                canvas.drawCircle(cx - dp(2.6f), cy - dp(1.6f), dp(1.0f), fillPaint)
                canvas.drawCircle(cx + dp(2.6f), cy - dp(1.6f), dp(1.0f), fillPaint)
                tempRect.set(cx - dp(3.8f), cy - dp(1.5f), cx + dp(3.8f), cy + dp(3.8f))
                canvas.drawArc(tempRect, 20f, 140f, false, strokePaint)
            }
            Type.SOUND -> {
                tempPath.reset()
                tempPath.moveTo(cx - dp(6.5f), cy - dp(2.4f))
                tempPath.lineTo(cx - dp(3.2f), cy - dp(2.4f))
                tempPath.lineTo(cx + dp(0.8f), cy - dp(6.0f))
                tempPath.lineTo(cx + dp(0.8f), cy + dp(6.0f))
                tempPath.lineTo(cx - dp(3.2f), cy + dp(2.4f))
                tempPath.lineTo(cx - dp(6.5f), cy + dp(2.4f))
                tempPath.close()
                canvas.drawPath(tempPath, strokePaint)
                if (isMuted) {
                    canvas.drawLine(cx + dp(3.2f), cy - dp(2.6f), cx + dp(7.6f), cy + dp(2.6f), strokePaint)
                    canvas.drawLine(cx + dp(7.6f), cy - dp(2.6f), cx + dp(3.2f), cy + dp(2.6f), strokePaint)
                } else {
                    tempRect.set(cx - dp(1f), cy - dp(4.2f), cx + dp(5.2f), cy + dp(4.2f))
                    canvas.drawArc(tempRect, -45f, 90f, false, strokePaint)
                    tempRect.set(cx - dp(1.5f), cy - dp(6.8f), cx + dp(7.8f), cy + dp(6.8f))
                    canvas.drawArc(tempRect, -45f, 90f, false, strokePaint)
                }
            }
            Type.HIDE_KB -> {
                tempRect.set(cx - dp(7.5f), cy - dp(6.5f), cx + dp(7.5f), cy + dp(2.2f))
                canvas.drawRoundRect(tempRect, dp(1.8f), dp(1.8f), strokePaint)
                canvas.drawLine(cx - dp(3.8f), cy - dp(2.2f), cx + dp(3.8f), cy - dp(2.2f), strokePaint)
                canvas.drawLine(cx - dp(3.2f), cy + dp(5.0f), cx, cy + dp(7.8f), strokePaint)
                canvas.drawLine(cx, cy + dp(7.8f), cx + dp(3.2f), cy + dp(5.0f), strokePaint)
            }
            Type.BACK -> {
                // Crisp minimalist left-arrow back icon in exact same position as Settings gear
                canvas.drawLine(cx + dp(6.5f), cy, cx - dp(6.5f), cy, strokePaint)
                canvas.drawLine(cx - dp(1.0f), cy - dp(5.6f), cx - dp(6.8f), cy, strokePaint)
                canvas.drawLine(cx - dp(6.8f), cy, cx - dp(1.0f), cy + dp(5.6f), strokePaint)
            }
            Type.BATCH_LIST -> {
                // Crisp checklist / batch-manage icon matching Sogou clipboard manager
                canvas.drawCircle(cx - dp(5.5f), cy - dp(4.0f), dp(1.05f), fillPaint)
                canvas.drawLine(cx - dp(2.0f), cy - dp(4.0f), cx + dp(6.2f), cy - dp(4.0f), strokePaint)
                canvas.drawCircle(cx - dp(5.5f), cy, dp(1.05f), fillPaint)
                canvas.drawLine(cx - dp(2.0f), cy, cx + dp(6.2f), cy, strokePaint)
                canvas.drawCircle(cx - dp(5.5f), cy + dp(4.0f), dp(1.05f), fillPaint)
                canvas.drawLine(cx - dp(2.0f), cy + dp(4.0f), cx + dp(3.8f), cy + dp(4.0f), strokePaint)
            }
        }
    }
}

/**
 * Complete self-contained Cat IME keyboard root view.
 * Top toolbar features a clean 5-icon minimalist UX with dynamic pink capsule focus tracking.
 */
class CatKeyboardContainer(
    context: Context,
    private val soundEngine: CatSoundEngine,
    private val clipboardStore: ClipboardStore
) : FrameLayout(context) {

    interface HostCallbacks {
        fun onKeyPressed(key: KeySpec)
        fun onKeyLongPressed(key: KeySpec)
        fun onCandidateSelected(candidate: Candidate)
        fun onCandidateLongPressed(candidate: Candidate): Boolean
        fun onUndoSelectedStepRequested()
        fun onDirectTextInsert(text: String)
        fun onLayoutModeChanged(mode: KeyboardLayoutMode)
        fun onSwitchImeRequested()
        fun onHideKeyboardRequested()
        fun onOpenSettingsRequested()
        fun onOpenAddPhraseRequested()
        fun onSyncClipboardRequested()
        fun onRecentCopyDismissed()
        fun onThemeChanged(isDark: Boolean, backgroundColor: Int)
    }

    var callbacks: HostCallbacks? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).toInt()
    private fun dpF(v: Float): Float = v * density

    private var isDarkMode = CatSkinStore.isDarkMode(context)
    private var isMaterialStyle = usesMaterialStyle(CatSkinStore.getLayoutMode(context))
    private var themeColors = CatKeyboardThemes.of(isMaterialStyle, isDarkMode)
    private var copy: LocalizedCopy = AppStrings.current(context)
    private var savedModeBeforeAutoEnglish: KeyboardLayoutMode? = null

    private val rootColumn: LinearLayout
    private val headerFrame: FrameLayout
    private val toolbarRow: LinearLayout
    private val recentCopyBar: LinearLayout
    private val recentCopyPillText: TextView
    private val recentCopyDismissBtn: TextView
    private var recentCopyTextValue: String? = null
    private val panelHeaderRow: LinearLayout
    private lateinit var panelBackBtn: ToolbarIconView
    private lateinit var panelTitleText: TextView
    private lateinit var clipSegmentCapsule: LinearLayout
    private lateinit var clipTabClipboardBtn: TextView
    private lateinit var clipTabPhrasesBtn: TextView
    private lateinit var panelHideBtn: ToolbarIconView

    // Clipboard panel state
    private var clipboardActiveTab: Int = 0 // 0 = Clipboard, 1 = Quick Phrases
    private var clipboardBatchMode: Boolean = false
    private var clipboardSettingsOpen: Boolean = false
    private val clipboardExpandedIds = HashSet<Long>()
    private val clipboardSelectedIds = HashSet<Long>()
    private val candidateColumn: LinearLayout
    private val selectedPrefixChip: TextView
    private val pinyinPreviewText: TextView
    private val candidateRecycler: RecyclerView
    private val candidateAdapter: CandidateAdapter
    private val expandCandidatesBtn: TextView

    private val bodyStack: FrameLayout
    val keyboardView: CatKeyboardView
    private val expandedCandidatePanel: LinearLayout
    private val expandedCandidateRecycler: RecyclerView
    private val expandedCandidateAdapter: CandidateAdapter
    private val expandedRailBackspaceBtn: TextView
    private val expandedRailClearBtn: TextView
    private val expandedRailCloseBtn: TextView
    private var isCandidatesExpanded: Boolean = false
    private val panelScroll: ScrollView
    private val panelContainer: LinearLayout
    private var activePanel: String? = null // null | "layouts" | "settings" | "cats" | "emoji" | "clipboard"

    val catOverlay: CatOverlayView

    private val toolbarIcons = ArrayList<ToolbarIconView>()
    private lateinit var settingsTabBtn: ToolbarIconView
    private lateinit var kbTabBtn: ToolbarIconView
    private lateinit var catTabBtn: ToolbarIconView
    private lateinit var clipTabBtn: ToolbarIconView
    private lateinit var emojiTabBtn: ToolbarIconView

    private val emojis = listOf(
        "😂", "🤣", "😊", "🥰", "😍", "😘", "😎", "🥳",
        "🐱", "🐈‍⬛", "🐾", "🐶", "🐰", "🐻", "🐼", "🦊",
        "😭", "😤", "😠", "🥺", "😳", "🤔", "😴", "🤯",
        "👍", "👏", "🙏", "💪", "👌", "❤️", "🔥", "✨",
        "🎉", "🌸", "🌙", "☀️", "☕", "🧋", "🍔", "🎂"
    )

    init {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        clipChildren = false
        clipToPadding = false

        rootColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val headerDp = if (isLandscape) 46f else 56f
        val bodyDp = CatKeyboardView.bodyHeightDp(isMaterialStyle, isLandscape)
        val headerH = dp(headerDp)
        headerFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, headerH)
            setPadding(dp(8f), dp(4f), dp(8f), dp(2f))
        }

        toolbarRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        // 60-second recent-copy 1-tap quick paste bar (occupies left 70% of header, never crowds Cat Stage!)
        recentCopyBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(4f), dp(6f), dp(4f), dp(6f))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        val recentPill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), dp(5f), dp(6f), dp(5f))
            layoutParams = LinearLayout.LayoutParams(0, dp(34f), 7.10f)
        }
        recentCopyPillText = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val txt = recentCopyTextValue ?: return@setOnClickListener
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                callbacks?.onDirectTextInsert(txt)
                callbacks?.onRecentCopyDismissed()
                dismissRecentCopySuggestion()
            }
        }
        recentCopyDismissBtn = TextView(context).apply {
            text = "×"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            layoutParams = LinearLayout.LayoutParams(dp(26f), dp(26f))
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.DELETE)
                callbacks?.onRecentCopyDismissed()
                dismissRecentCopySuggestion()
            }
        }
        recentPill.addView(recentCopyPillText)
        recentPill.addView(recentCopyDismissBtn)
        val recentCatSpacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(34f), 1.95f)
            isClickable = false
        }
        val recentHideBtn = ToolbarIconView(context, ToolbarIconView.Type.HIDE_KB).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36f), 0.95f)
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                callbacks?.onHideKeyboardRequested()
            }
        }
        toolbarIcons.add(recentHideBtn)
        recentCopyBar.addView(recentPill)
        recentCopyBar.addView(recentCatSpacer)
        recentCopyBar.addView(recentHideBtn)

        // Dedicated sub-panel header: [← Back] [Panel Title] [Cat Stage] [Hide KB]
        panelHeaderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        buildPanelHeader()

        candidateColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        val previewRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6f), 0, dp(88f), 0)
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(19f))
        }
        selectedPrefixChip = TextView(context).apply {
            visibility = View.GONE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            paint.isFakeBoldText = true
            setPadding(dp(5f), 0, dp(5f), 0)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.MATCH_PARENT
            ).apply { marginEnd = dp(4f) }
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.DELETE)
                callbacks?.onUndoSelectedStepRequested()
            }
        }
        pinyinPreviewText = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.MATCH_PARENT
            )
        }
        previewRow.addView(selectedPrefixChip)
        previewRow.addView(pinyinPreviewText)
        candidateColumn.addView(previewRow)

        val candRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(31f))
        }
        candidateAdapter = CandidateAdapter(
            isGridMode = false,
            onCandidateClick = { cand ->
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                callbacks?.onCandidateSelected(cand)
            },
            onCandidateLongClick = { cand ->
                callbacks?.onCandidateLongPressed(cand) ?: false
            }
        )
        candidateRecycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            adapter = candidateAdapter
            clipToPadding = false
            setPadding(dp(4f), 0, dp(64f), 0)
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        expandCandidatesBtn = TextView(context).apply {
            text = "⌄"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            layoutParams = LinearLayout.LayoutParams(dp(38f), LayoutParams.MATCH_PARENT)
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                setCandidatesExpanded(!isCandidatesExpanded)
            }
        }
        candRow.addView(candidateRecycler)
        candRow.addView(expandCandidatesBtn)
        candidateColumn.addView(candRow)

        bodyStack = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(bodyDp))
        }

        catOverlay = CatOverlayView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            setHeaderHeight(dpF(headerDp))
            setCatScale(if (isLandscape) 0.84f else 1f)
            setSkin(CatSkinStore.getSkin(context))
        }

        val initialLayout = CatSkinStore.getLayoutMode(context)
        keyboardView = CatKeyboardView(context).apply {
            hapticEnabled = CatSkinStore.isHapticEnabled(context)
            setCompactLandscape(isLandscape)
            setMaterialStyle(isMaterialStyle)
            setLayoutMode(initialLayout)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            listener = object : CatKeyboardView.Listener {
                override fun onKeyTriggered(
                    key: KeySpec,
                    centerX: Float,
                    centerY: Float,
                    feedbackType: KeyFeedbackType
                ) {
                    soundEngine.playKeySound(feedbackType)
                    val overlayX = centerX + bodyStack.left
                    val overlayY = centerY + bodyStack.top
                    catOverlay.onKeyStrike(overlayX, overlayY, feedbackType)
                    callbacks?.onKeyPressed(key)
                }

                override fun onKeyLongPressed(key: KeySpec) {
                    callbacks?.onKeyLongPressed(key)
                }
            }
        }

        buildToolbar()
        headerFrame.addView(toolbarRow)
        headerFrame.addView(recentCopyBar)
        headerFrame.addView(panelHeaderRow)
        headerFrame.addView(candidateColumn)
        rootColumn.addView(headerFrame)

        bodyStack.addView(keyboardView)

        // Expanded 2D multi-column candidate grid panel (opened by tapping '⌄' in candidate bar)
        expandedCandidatePanel = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(dp(6f), dp(4f), dp(6f), dp(6f))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        expandedCandidateAdapter = CandidateAdapter(
            isGridMode = true,
            onCandidateClick = { cand ->
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                callbacks?.onCandidateSelected(cand)
            },
            onCandidateLongClick = { cand ->
                callbacks?.onCandidateLongPressed(cand) ?: false
            }
        )
        expandedCandidateRecycler = RecyclerView(context).apply {
            layoutManager = GridLayoutManager(context, 4)
            adapter = expandedCandidateAdapter
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        val expandedRail = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6f), dp(3f), 0, dp(3f))
            layoutParams = LinearLayout.LayoutParams(dp(56f), LayoutParams.MATCH_PARENT)
        }
        fun makeRailBtn(label: String, textSp: Float, onClick: () -> Unit): TextView = TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
                setMargins(0, dp(3f), 0, dp(3f))
            }
            setOnClickListener { onClick() }
        }
        expandedRailBackspaceBtn = makeRailBtn("⌫", 18f) {
            soundEngine.playKeySound(KeyFeedbackType.DELETE)
            callbacks?.onKeyPressed(KeySpec(KeyCode.BACKSPACE, "⌫"))
        }
        expandedRailClearBtn = makeRailBtn(copy.keyClear, 13.5f) {
            soundEngine.playKeySound(KeyFeedbackType.DELETE)
            callbacks?.onKeyPressed(KeySpec(KeyCode.CLEAR_COMPOSING, copy.keyClear))
        }
        expandedRailCloseBtn = makeRailBtn("⌃", 20f) {
            soundEngine.playKeySound(KeyFeedbackType.ACTION)
            setCandidatesExpanded(false)
        }
        expandedRail.addView(expandedRailBackspaceBtn)
        expandedRail.addView(expandedRailClearBtn)
        expandedRail.addView(expandedRailCloseBtn)
        expandedCandidatePanel.addView(expandedCandidateRecycler)
        expandedCandidatePanel.addView(expandedRail)
        bodyStack.addView(expandedCandidatePanel)

        panelScroll = ScrollView(context).apply {
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            setPadding(dp(8f), dp(4f), dp(8f), dp(6f))
        }
        panelContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        panelScroll.addView(panelContainer)
        bodyStack.addView(panelScroll)

        rootColumn.addView(bodyStack)
        addView(rootColumn)
        addView(catOverlay)

        syncKeyboardIconBadge()
        applyTheme()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val childWSpec = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val hSize = MeasureSpec.getSize(heightMeasureSpec)
        val childHSpec = if (hMode == MeasureSpec.UNSPECIFIED || hSize == 0) {
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        } else {
            MeasureSpec.makeMeasureSpec(hSize, MeasureSpec.AT_MOST)
        }
        rootColumn.measure(childWSpec, childHSpec)
        val exactH = rootColumn.measuredHeight
        catOverlay.measure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(exactH, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(w, exactH)
    }

    /**
     * 5-Icon Minimalist Golden Toolbar:
     * [Settings (1.425)] [Keyboard/Layouts (1.425)] [Cat Skin (1.425)] [Emoji (1.425)] [Sound (1.425)]
     * + [Cat Stage (1.95 -> center at 81.0%!)] + [Hide Keyboard (0.925)] = 10.0 total weight!
     */
    private fun buildToolbar() {
        fun addIcon(type: ToolbarIconView.Type, weight: Float = 1.425f, onClick: () -> Unit): ToolbarIconView {
            val view = ToolbarIconView(context, type).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(36f), weight)
                setOnClickListener {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    onClick()
                }
            }
            toolbarIcons.add(view)
            toolbarRow.addView(view)
            return view
        }

        settingsTabBtn = addIcon(ToolbarIconView.Type.SETTINGS) { togglePanel("settings") }

        // Smart Keyboard button UX:
        // - If another drawer (settings/cats/emoji) is open -> 1 tap immediately returns to typing keyboard!
        // - If already on typing keyboard -> 1 tap opens the 3-card Keyboard Layout Switcher (9宫格 / 26键 / 英文26键)!
        kbTabBtn = addIcon(ToolbarIconView.Type.KEYBOARD) {
            when (activePanel) {
                null -> showPanel("layouts")
                "layouts" -> showPanel(null)
                else -> showPanel(null)
            }
        }

        catTabBtn = addIcon(ToolbarIconView.Type.CAT_SKIN) { togglePanel("cats") }
        clipTabBtn = addIcon(ToolbarIconView.Type.CLIPBOARD) {
            if (activePanel == "clipboard") {
                showPanel(null)
            } else {
                callbacks?.onSyncClipboardRequested()
                clipboardBatchMode = false
                clipboardSettingsOpen = false
                clipboardSelectedIds.clear()
                showPanel("clipboard")
            }
        }
        emojiTabBtn = addIcon(ToolbarIconView.Type.SMILE) { togglePanel("emoji") }

        // Spacious Cat Stage centered around x = 81.2% (zero icon crowding!)
        val catSlot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36f), 1.95f)
            isClickable = false
        }
        toolbarRow.addView(catSlot)

        addIcon(ToolbarIconView.Type.HIDE_KB, weight = 0.925f) { callbacks?.onHideKeyboardRequested() }
    }

    private fun buildPanelHeader() {
        // Exact same 1.425 weight as leftmost Settings gear so ⚙ morphs in-place into ← !
        panelBackBtn = ToolbarIconView(context, ToolbarIconView.Type.BACK).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36f), 1.425f)
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                if (activePanel == "clipboard" && (clipboardBatchMode || clipboardSettingsOpen)) {
                    clipboardBatchMode = false
                    clipboardSettingsOpen = false
                    clipboardSelectedIds.clear()
                    showPanel("clipboard")
                } else {
                    showPanel(null)
                }
            }
        }
        val centerSlot = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36f), 5.70f)
        }
        panelTitleText = TextView(context).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            paint.isFakeBoldText = true
            setPadding(dp(4f), 0, 0, 0)
            layoutParams = FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        // Sogou-style segmented capsule [ 剪贴板 | 常用语 ] centered safely left of the Cat Stage!
        clipSegmentCapsule = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(3f), dp(3f), dp(3f), dp(3f))
            layoutParams = FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                dp(32f),
                Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL
            )
        }
        clipTabClipboardBtn = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            paint.isFakeBoldText = true
            setPadding(dp(16f), 0, dp(16f), 0)
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
            setOnClickListener {
                if (clipboardActiveTab != 0) {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    clipboardActiveTab = 0
                    clipboardBatchMode = false
                    clipboardSettingsOpen = false
                    clipboardSelectedIds.clear()
                    showPanel("clipboard")
                }
            }
        }
        clipTabPhrasesBtn = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            paint.isFakeBoldText = true
            setPadding(dp(16f), 0, dp(16f), 0)
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
            setOnClickListener {
                if (clipboardActiveTab != 1) {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    clipboardActiveTab = 1
                    clipboardBatchMode = false
                    clipboardSettingsOpen = false
                    clipboardSelectedIds.clear()
                    showPanel("clipboard")
                }
            }
        }
        clipSegmentCapsule.addView(clipTabClipboardBtn)
        clipSegmentCapsule.addView(clipTabPhrasesBtn)
        centerSlot.addView(panelTitleText)
        centerSlot.addView(clipSegmentCapsule)

        val catSlot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36f), 1.95f)
            isClickable = false
        }
        panelHideBtn = ToolbarIconView(context, ToolbarIconView.Type.HIDE_KB).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36f), 0.925f)
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                callbacks?.onHideKeyboardRequested()
            }
        }
        panelHeaderRow.addView(panelBackBtn)
        panelHeaderRow.addView(centerSlot)
        panelHeaderRow.addView(catSlot)
        panelHeaderRow.addView(panelHideBtn)
    }

    fun showRecentCopySuggestion(text: String) {
        recentCopyTextValue = text
        val singleLine = text.replace("\n", " ").trim()
        recentCopyPillText.text = "📋 ${copy.clipRecentPrefix}$singleLine"
        if (activePanel == null && candidateColumn.visibility != View.VISIBLE) {
            toolbarRow.visibility = View.GONE
            recentCopyBar.visibility = View.VISIBLE
        }
    }

    fun dismissRecentCopySuggestion() {
        recentCopyTextValue = null
        recentCopyBar.visibility = View.GONE
        if (activePanel == null && candidateColumn.visibility != View.VISIBLE) {
            toolbarRow.visibility = View.VISIBLE
        }
    }

    fun onClipboardUpdated(newText: String) {
        post {
            if (activePanel == "clipboard" && clipboardActiveTab == 0) {
                showPanel("clipboard")
            } else {
                showRecentCopySuggestion(newText)
            }
        }
    }

    fun handleBackPressed(): Boolean {
        if (isCandidatesExpanded) {
            setCandidatesExpanded(false)
            return true
        }
        if (activePanel != null) {
            showPanel(null)
            return true
        }
        return false
    }

    private fun setCandidatesExpanded(expanded: Boolean) {
        if (isCandidatesExpanded == expanded) return
        isCandidatesExpanded = expanded
        expandCandidatesBtn.text = if (expanded) "⌃" else "⌄"
        if (expanded) {
            activePanel = null
            panelScroll.visibility = View.GONE
            keyboardView.visibility = View.GONE
            expandedCandidatePanel.visibility = View.VISIBLE
            expandedCandidateRecycler.scrollToPosition(0)
        } else {
            expandedCandidatePanel.visibility = View.GONE
            if (activePanel == null) {
                keyboardView.visibility = View.VISIBLE
            }
        }
    }

    private fun togglePanel(name: String) {
        if (activePanel == name) showPanel(null) else showPanel(name)
    }

    private fun syncKeyboardIconBadge() {
        kbTabBtn.isNineGridBadge = (keyboardView.getLayoutMode() == KeyboardLayoutMode.PINYIN_9)
    }

    fun applyLayoutMode(mode: KeyboardLayoutMode, persist: Boolean = true) {
        keyboardView.setLayoutMode(mode)
        if (persist) {
            savedModeBeforeAutoEnglish = null
            CatSkinStore.setLayoutMode(context, mode)
        }
        syncKeyboardStyle(mode)
        syncKeyboardIconBadge()
        if (activePanel == "layouts") {
            showPanel("layouts")
        }
    }

    /**
     * Zhuyin uses the flat Material look. English keeps it for people who type Zhuyin, so that
     * switching back and forth changes neither the colors nor the keyboard height.
     */
    private fun usesMaterialStyle(mode: KeyboardLayoutMode): Boolean = when (mode) {
        KeyboardLayoutMode.ZHUYIN -> true
        KeyboardLayoutMode.ENGLISH_26 ->
            CatSkinStore.getPreferredChineseLayout(context) == KeyboardLayoutMode.ZHUYIN
        else -> false
    }

    private fun syncKeyboardStyle(mode: KeyboardLayoutMode) {
        val material = usesMaterialStyle(mode)
        if (material == isMaterialStyle) return
        isMaterialStyle = material
        keyboardView.setMaterialStyle(material)
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        bodyStack.layoutParams.height = dp(CatKeyboardView.bodyHeightDp(material, isLandscape))
        bodyStack.requestLayout()
        applyTheme()
    }

    fun refreshLocalization() {
        copy = AppStrings.current(context)
        keyboardView.setLocalizedCopy(copy)
        expandedRailClearBtn.text = copy.keyClear
        activePanel?.let { showPanel(it) }
    }

    fun showPanel(name: String?) {
        if (name != null && isCandidatesExpanded) {
            setCandidatesExpanded(false)
        }
        activePanel = name
        if (name == null) {
            panelScroll.visibility = View.GONE
            keyboardView.visibility = View.VISIBLE
            panelHeaderRow.visibility = View.GONE
            if (candidateColumn.visibility != View.VISIBLE) {
                if (recentCopyTextValue != null) {
                    toolbarRow.visibility = View.GONE
                    recentCopyBar.visibility = View.VISIBLE
                } else {
                    toolbarRow.visibility = View.VISIBLE
                    recentCopyBar.visibility = View.GONE
                }
            }
            updateToolbarFocusPill()
            return
        }
        keyboardView.visibility = View.GONE
        panelScroll.visibility = View.VISIBLE
        toolbarRow.visibility = View.GONE
        recentCopyBar.visibility = View.GONE
        panelHeaderRow.visibility = View.VISIBLE
        if (name == "clipboard") {
            panelTitleText.visibility = View.GONE
            clipSegmentCapsule.visibility = View.VISIBLE
            updateClipboardSegmentTheme()
        } else {
            panelTitleText.visibility = View.VISIBLE
            clipSegmentCapsule.visibility = View.GONE
            panelTitleText.text = when (name) {
                "layouts" -> copy.panelLayouts
                "settings" -> copy.panelSettings
                "cats" -> copy.panelCats
                "emoji" -> copy.panelEmoji
                else -> ""
            }
        }
        updateToolbarFocusPill()

        panelContainer.removeAllViews()
        panelScroll.scrollTo(0, 0)
        when (name) {
            "layouts" -> {
                val cur = keyboardView.getLayoutMode()
                // Show English 26-Key first for English UI, Pinyin 9-Grid first for Chinese UI
                val orderedModes = when (copy.lang) {
                    UiLanguage.EN -> listOf(
                        KeyboardLayoutMode.ENGLISH_26, KeyboardLayoutMode.PINYIN_26,
                        KeyboardLayoutMode.PINYIN_9, KeyboardLayoutMode.ZHUYIN
                    )
                    UiLanguage.ZH_TW -> listOf(
                        KeyboardLayoutMode.ZHUYIN, KeyboardLayoutMode.ENGLISH_26,
                        KeyboardLayoutMode.PINYIN_26, KeyboardLayoutMode.PINYIN_9
                    )
                    else -> listOf(
                        KeyboardLayoutMode.PINYIN_9, KeyboardLayoutMode.PINYIN_26,
                        KeyboardLayoutMode.ENGLISH_26, KeyboardLayoutMode.ZHUYIN
                    )
                }
                orderedModes.forEach { mode ->
                    panelContainer.addView(buildLayoutModeCard(mode, selected = (mode == cur && !keyboardView.isSymbols())))
                }
            }
            "settings" -> {
                val uiPref = CatSkinStore.getUiLanguage(context)
                val tiles = listOf(
                    buildSettingTile(
                        title = copy.setSound,
                        status = if (soundEngine.soundEnabled) copy.stateOn else copy.stateMuted,
                        active = soundEngine.soundEnabled
                    ) {
                        soundEngine.soundEnabled = !soundEngine.soundEnabled
                        CatSkinStore.setSoundEnabled(context, soundEngine.soundEnabled)
                        showPanel("settings")
                    },
                    buildSettingTile(
                        title = copy.setHaptic,
                        status = if (keyboardView.hapticEnabled) copy.stateOn else copy.stateOff,
                        active = keyboardView.hapticEnabled
                    ) {
                        keyboardView.hapticEnabled = !keyboardView.hapticEnabled
                        CatSkinStore.setHapticEnabled(context, keyboardView.hapticEnabled)
                        showPanel("settings")
                    },
                    buildSettingTile(
                        title = copy.setBtMute,
                        status = if (soundEngine.muteOnBluetooth) copy.stateOn else copy.stateOff,
                        active = soundEngine.muteOnBluetooth
                    ) {
                        soundEngine.muteOnBluetooth = !soundEngine.muteOnBluetooth
                        CatSkinStore.setMuteOnBluetooth(context, soundEngine.muteOnBluetooth)
                        showPanel("settings")
                    },
                    buildSettingTile(
                        title = copy.setTheme,
                        status = if (isDarkMode) copy.stateDark else copy.stateLight,
                        active = isDarkMode
                    ) {
                        isDarkMode = !isDarkMode
                        CatSkinStore.setDarkMode(context, isDarkMode)
                        applyTheme()
                    },
                    buildSettingTile(
                        title = copy.setUiLang,
                        status = AppStrings.uiLangLabel(uiPref, copy.lang),
                        active = uiPref != UiLanguage.AUTO
                    ) {
                        val nextLang = uiPref.next()
                        CatSkinStore.setUiLanguage(context, nextLang)
                        refreshLocalization()
                    },
                    run {
                        val fMask = CatSkinStore.getFuzzyPinyinMask(context)
                        val fCount = Integer.bitCount(fMask)
                        val fStatus = when {
                            fCount == 0 -> copy.stateOff
                            fCount == 4 -> copy.stateOn
                            else -> copy.pick("已开 ${fCount} 项", "已開 ${fCount} 項", "$fCount/4 On")
                        }
                        buildSettingTile(
                            title = copy.setFuzzyPinyin,
                            status = fStatus,
                            active = fCount > 0
                        ) {
                            // 1-tap toggle between OFF and default (Flat/Retroflex + Nasal) or ALL
                            val nextMask = if (fCount > 0) 0 else (CatSkinStore.FUZZY_FLAT_RETROFLEX or CatSkinStore.FUZZY_NASAL)
                            CatSkinStore.setFuzzyPinyinMask(context, nextMask)
                            showPanel("settings")
                        }
                    },
                    buildSettingTile(
                        title = copy.setLexicon,
                        status = copy.setLexiconSub,
                        active = false
                    ) {
                        showPanel(null)
                        callbacks?.onOpenSettingsRequested()
                    },
                    buildSettingTile(
                        title = copy.setSwitchIme,
                        status = copy.setSwitchImeSub,
                        active = false
                    ) {
                        callbacks?.onSwitchImeRequested()
                    }
                )
                addChunkedRows(tiles, columns = 2)
                val credit = TextView(context).apply {
                    text = "CatIME · X: @maobao_ai"
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(themeColors.pinyinText)
                    alpha = 0.72f
                    setPadding(0, dp(4f), 0, dp(2f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                panelContainer.addView(credit)
            }
            "cats" -> {
                val currentSkin = catOverlay.getSkin()
                val cards = CatSkin.values().map { skin ->
                    buildCatSkinCard(skin, selected = (skin == currentSkin))
                }
                addChunkedRows(cards, columns = 2)
                val credit = TextView(context).apply {
                    text = "CatIME · X: @maobao_ai"
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(themeColors.pinyinText)
                    alpha = 0.72f
                    setPadding(0, dp(6f), 0, dp(2f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                panelContainer.addView(credit)
            }
            "clipboard" -> {
                renderClipboardPanel()
            }
            "emoji" -> {
                val emojiViews = emojis.map { e ->
                    buildPanelCell(e, 22f) {
                        soundEngine.playKeySound(KeyFeedbackType.LETTER)
                        callbacks?.onDirectTextInsert(e)
                    }
                }
                addChunkedRows(emojiViews, columns = 8)
            }
        }
    }

    private fun updateClipboardSegmentTheme() {
        clipTabClipboardBtn.text = copy.tabClipboard
        clipTabPhrasesBtn.text = copy.tabPhrases
        clipSegmentCapsule.background = GradientDrawable().apply {
            setColor(if (isDarkMode) Color.parseColor("#2A2E38") else Color.parseColor("#DCE0E8"))
            cornerRadius = dpF(16f)
        }
        val activeBg = GradientDrawable().apply {
            setColor(themeColors.actionKeyBg)
            cornerRadius = dpF(14f)
        }
        if (clipboardActiveTab == 0) {
            clipTabClipboardBtn.background = activeBg
            clipTabClipboardBtn.setTextColor(Color.WHITE)
            clipTabPhrasesBtn.background = null
            clipTabPhrasesBtn.setTextColor(themeColors.keyText)
        } else {
            clipTabClipboardBtn.background = null
            clipTabClipboardBtn.setTextColor(themeColors.keyText)
            clipTabPhrasesBtn.background = activeBg
            clipTabPhrasesBtn.setTextColor(Color.WHITE)
        }
    }

    private fun renderClipboardPanel() {
        val isClipTab = (clipboardActiveTab == 0)
        val clipEnabled = CatSkinStore.isClipboardEnabled(context)

        // Sub-header status + quick actions row with top clearance below Cat bean-feet!
        val statusBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6f), dp(9f), dp(4f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val countLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(themeColors.pinyinText)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        fun makeMiniChip(text: String, accent: Boolean = false, onClick: () -> Unit): TextView = TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            paint.isFakeBoldText = accent
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            setTextColor(if (accent) Color.WHITE else themeColors.keyText)
            background = GradientDrawable().apply {
                setColor(if (accent) themeColors.actionKeyBg else themeColors.keyBg)
                cornerRadius = dpF(12f)
                if (!accent) setStroke(dp(1f), themeColors.keyShadow)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(6f) }
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                onClick()
            }
        }

        fun makeMiniIconBtn(type: ToolbarIconView.Type, accent: Boolean = false, onClick: () -> Unit): ToolbarIconView =
            ToolbarIconView(context, type).apply {
                iconColor = if (accent) Color.WHITE else themeColors.toolbarIcon
                background = GradientDrawable().apply {
                    setColor(if (accent) themeColors.actionKeyBg else themeColors.keyBg)
                    cornerRadius = dpF(15f)
                    if (!accent) setStroke(dp(1f), themeColors.keyShadow)
                }
                layoutParams = LinearLayout.LayoutParams(dp(30f), dp(28f)).apply { marginStart = dp(6f) }
                setOnClickListener {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    onClick()
                }
            }

        if (isClipTab) {
            val total = clipboardStore.getClipCount()
            countLabel.text = String.format(copy.clipCountFmt, total, ClipboardStore.MAX_CLIPBOARD_ITEMS) +
                " · " + copy.clipLocalHint
            statusBar.addView(countLabel)

            if (clipboardBatchMode) {
                if (clipboardSelectedIds.isNotEmpty()) {
                    statusBar.addView(
                        makeMiniChip(String.format(copy.clipBatchDelete, clipboardSelectedIds.size), accent = true) {
                            clipboardStore.deleteClips(clipboardSelectedIds)
                            clipboardSelectedIds.clear()
                            clipboardBatchMode = false
                            showPanel("clipboard")
                        }
                    )
                }
                statusBar.addView(
                    makeMiniChip(copy.clipBatchDone) {
                        clipboardBatchMode = false
                        clipboardSelectedIds.clear()
                        showPanel("clipboard")
                    }
                )
            } else {
                statusBar.addView(
                    makeMiniIconBtn(ToolbarIconView.Type.BATCH_LIST) {
                        clipboardBatchMode = true
                        clipboardSettingsOpen = false
                        clipboardSelectedIds.clear()
                        showPanel("clipboard")
                    }
                )
                statusBar.addView(
                    makeMiniIconBtn(ToolbarIconView.Type.SETTINGS, accent = clipboardSettingsOpen) {
                        clipboardSettingsOpen = !clipboardSettingsOpen
                        showPanel("clipboard")
                    }
                )
            }
        } else {
            val phrases = clipboardStore.getQuickPhrases()
            countLabel.text = "${copy.tabPhrases} (${phrases.size})"
            statusBar.addView(countLabel)
            if (clipboardBatchMode) {
                if (clipboardSelectedIds.isNotEmpty()) {
                    statusBar.addView(
                        makeMiniChip(String.format(copy.clipBatchDelete, clipboardSelectedIds.size), accent = true) {
                            clipboardStore.deleteQuickPhrases(clipboardSelectedIds)
                            clipboardSelectedIds.clear()
                            clipboardBatchMode = false
                            showPanel("clipboard")
                        }
                    )
                }
                statusBar.addView(
                    makeMiniChip(copy.clipBatchDone) {
                        clipboardBatchMode = false
                        clipboardSelectedIds.clear()
                        showPanel("clipboard")
                    }
                )
            } else {
                statusBar.addView(
                    makeMiniChip(copy.clipAddPhrase, accent = true) {
                        showPanel(null)
                        callbacks?.onOpenAddPhraseRequested()
                    }
                )
                statusBar.addView(
                    makeMiniIconBtn(ToolbarIconView.Type.BATCH_LIST) {
                        clipboardBatchMode = true
                        clipboardSelectedIds.clear()
                        showPanel("clipboard")
                    }
                )
            }
        }
        panelContainer.addView(statusBar)

        // Optional inline Clipboard Settings strip when gear is toggled
        if (isClipTab && clipboardSettingsOpen) {
            val settingsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
                background = GradientDrawable().apply {
                    setColor(themeColors.keyBg)
                    cornerRadius = dpF(11f)
                    setStroke(dp(1f), themeColors.actionKeyBg)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(4f), dp(2f), dp(4f), dp(8f)) }
            }
            settingsRow.addView(
                makeMiniChip(
                    "${copy.clipRecordToggle}: ${if (clipEnabled) copy.stateOn else copy.stateOff}",
                    accent = clipEnabled
                ) {
                    CatSkinStore.setClipboardEnabled(context, !clipEnabled)
                    showPanel("clipboard")
                }
            )
            settingsRow.addView(
                makeMiniChip(copy.clipClearUnpinned) {
                    clipboardStore.clearUnpinnedClips()
                    clipboardExpandedIds.clear()
                    showPanel("clipboard")
                }
            )
            panelContainer.addView(settingsRow)
        }

        if (isClipTab) {
            val items = clipboardStore.getClipItems(limit = 120)
            if (!clipEnabled && items.isEmpty()) {
                addEmptyHint(copy.clipDisabled)
                return
            }
            if (items.isEmpty()) {
                addEmptyHint(copy.clipEmpty)
                return
            }
            for (item in items) {
                panelContainer.addView(buildClipboardCard(item))
            }
        } else {
            val phrases = clipboardStore.getQuickPhrases()
            if (phrases.isEmpty()) {
                addEmptyHint(copy.phraseEmpty)
                return
            }
            for (phrase in phrases) {
                panelContainer.addView(buildQuickPhraseCard(phrase))
            }
        }
    }

    private fun addEmptyHint(msg: String) {
        panelContainer.addView(TextView(context).apply {
            text = msg
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(themeColors.pinyinText)
            setPadding(dp(16f), dp(46f), dp(16f), dp(46f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
    }

    private fun buildClipboardCard(item: ClipboardItem): View {
        val isExpanded = clipboardExpandedIds.contains(item.id)
        val isSelected = clipboardSelectedIds.contains(item.id)

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(9f), dp(8f), dp(9f))
            background = GradientDrawable().apply {
                setColor(themeColors.keyBg)
                cornerRadius = dpF(11f)
                if (isSelected || item.pinned) {
                    setStroke(dp(1.3f), if (isSelected) themeColors.actionKeyBg else themeColors.keyShadow)
                } else {
                    setStroke(dp(0.8f), themeColors.keyShadow)
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(4f), dp(3f), dp(4f), dp(4f)) }
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        if (clipboardBatchMode) {
            val check = TextView(context).apply {
                text = if (isSelected) "☑" else "☐"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(if (isSelected) themeColors.actionKeyBg else themeColors.pinyinText)
                setPadding(0, 0, dp(8f), 0)
            }
            topRow.addView(check)
        }

        val contentTv = TextView(context).apply {
            val prefix = if (item.pinned) "📌 " else ""
            text = prefix + item.content
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(themeColors.keyText)
            maxLines = if (isExpanded) 12 else 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (clipboardBatchMode) {
                    soundEngine.playKeySound(KeyFeedbackType.LETTER)
                    if (!clipboardSelectedIds.add(item.id)) clipboardSelectedIds.remove(item.id)
                    showPanel("clipboard")
                } else {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    callbacks?.onDirectTextInsert(item.content)
                    dismissRecentCopySuggestion()
                }
            }
        }
        topRow.addView(contentTv)

        if (!clipboardBatchMode) {
            val expandBtn = TextView(context).apply {
                text = if (isExpanded) "⌃" else "⌄"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(themeColors.pinyinText)
                layoutParams = LinearLayout.LayoutParams(dp(34f), dp(30f))
                setOnClickListener {
                    soundEngine.playKeySound(KeyFeedbackType.LETTER)
                    if (!clipboardExpandedIds.add(item.id)) {
                        clipboardExpandedIds.remove(item.id)
                    }
                    showPanel("clipboard")
                }
            }
            topRow.addView(expandBtn)
        }

        card.addView(topRow)

        // Expanded action strip: Pin | Save to Phrases | Delete
        if (isExpanded && !clipboardBatchMode) {
            val actRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(8f), dp(4f), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            fun makeActBtn(label: String, danger: Boolean = false, onClick: () -> Unit): TextView = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                setTextColor(if (danger) themeColors.actionKeyBg else themeColors.keyText)
                background = GradientDrawable().apply {
                    setColor(themeColors.background)
                    cornerRadius = dpF(8f)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(6f) }
                setOnClickListener {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    onClick()
                }
            }
            actRow.addView(
                makeActBtn(if (item.pinned) copy.clipUnpin else copy.clipPin) {
                    clipboardStore.togglePin(item.id, item.pinned)
                    clipboardExpandedIds.remove(item.id)
                    showPanel("clipboard")
                }
            )
            actRow.addView(
                makeActBtn(copy.clipSavePhrase) {
                    clipboardStore.addQuickPhrase(item.content)
                    clipboardExpandedIds.remove(item.id)
                    Toast.makeText(context, copy.clipSavePhrase + " ✓", Toast.LENGTH_SHORT).show()
                    showPanel("clipboard")
                }
            )
            actRow.addView(
                makeActBtn(copy.clipDelete, danger = true) {
                    clipboardStore.deleteClip(item.id)
                    clipboardExpandedIds.remove(item.id)
                    showPanel("clipboard")
                }
            )
            card.addView(actRow)
        }
        return card
    }

    private fun buildQuickPhraseCard(phrase: QuickPhraseItem): View {
        val isExpanded = clipboardExpandedIds.contains(-phrase.id)
        val isSelected = clipboardSelectedIds.contains(phrase.id)

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(10f), dp(8f), dp(10f))
            background = GradientDrawable().apply {
                setColor(themeColors.keyBg)
                cornerRadius = dpF(11f)
                setStroke(dp(if (isSelected) 1.4f else 0.8f), if (isSelected) themeColors.actionKeyBg else themeColors.keyShadow)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(4f), dp(3f), dp(4f), dp(4f)) }
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        if (clipboardBatchMode) {
            row.addView(TextView(context).apply {
                text = if (isSelected) "☑" else "☐"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(if (isSelected) themeColors.actionKeyBg else themeColors.pinyinText)
                setPadding(0, 0, dp(8f), 0)
            })
        }

        val tv = TextView(context).apply {
            text = phrase.content
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(themeColors.keyText)
            maxLines = if (isExpanded) 10 else 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (clipboardBatchMode) {
                    soundEngine.playKeySound(KeyFeedbackType.LETTER)
                    if (!clipboardSelectedIds.add(phrase.id)) clipboardSelectedIds.remove(phrase.id)
                    showPanel("clipboard")
                } else {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    callbacks?.onDirectTextInsert(phrase.content)
                }
            }
        }
        row.addView(tv)

        if (!clipboardBatchMode) {
            row.addView(TextView(context).apply {
                text = if (isExpanded) "⌃" else "⌄"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(themeColors.pinyinText)
                layoutParams = LinearLayout.LayoutParams(dp(34f), dp(30f))
                setOnClickListener {
                    soundEngine.playKeySound(KeyFeedbackType.LETTER)
                    val key = -phrase.id
                    if (!clipboardExpandedIds.add(key)) clipboardExpandedIds.remove(key)
                    showPanel("clipboard")
                }
            })
        }
        card.addView(row)

        if (isExpanded && !clipboardBatchMode) {
            val actRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(8f), dp(4f), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            fun makeActBtn(label: String, danger: Boolean = false, onClick: () -> Unit): TextView = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                setTextColor(if (danger) themeColors.actionKeyBg else themeColors.keyText)
                background = GradientDrawable().apply {
                    setColor(themeColors.background)
                    cornerRadius = dpF(8f)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(6f) }
                setOnClickListener {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    onClick()
                }
            }
            actRow.addView(
                makeActBtn(copy.clipPin) {
                    clipboardStore.movePhraseToTop(phrase.id)
                    clipboardExpandedIds.remove(-phrase.id)
                    showPanel("clipboard")
                }
            )
            actRow.addView(
                makeActBtn(copy.clipDelete, danger = true) {
                    clipboardStore.deleteQuickPhrase(phrase.id)
                    clipboardExpandedIds.remove(-phrase.id)
                    showPanel("clipboard")
                }
            )
            card.addView(actRow)
        }
        return card
    }

    private fun addChunkedRows(views: List<View>, columns: Int) {
        views.chunked(columns).forEach { chunk ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            for (v in chunk) {
                row.addView(v)
            }
            // Pad incomplete final row with invisible weighted spacers so columns stay uniform
            repeat(columns - chunk.size) {
                row.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
            panelContainer.addView(row)
        }
    }

    private fun buildLayoutModeCard(mode: KeyboardLayoutMode, selected: Boolean): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            background = GradientDrawable().apply {
                setColor(themeColors.keyBg)
                cornerRadius = dpF(12f)
                if (selected) {
                    setStroke(dp(2f), themeColors.actionKeyBg)
                } else {
                    setStroke(dp(1f), themeColors.keyShadow)
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(62f)
            ).apply {
                setMargins(dp(4f), dp(4f), dp(4f), dp(4f))
            }
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                applyLayoutMode(mode, persist = true)
                callbacks?.onLayoutModeChanged(mode)
                showPanel(null)
            }
        }

        val schematic = LayoutSchematicView(
            context = context,
            mode = mode,
            strokeColor = if (selected) themeColors.actionKeyBg else themeColors.toolbarIcon,
            accentColor = if (selected) themeColors.actionKeyBg else themeColors.keyText
        ).apply {
            layoutParams = LinearLayout.LayoutParams(dp(46f), dp(36f)).apply {
                marginEnd = dp(12f)
            }
        }

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(TextView(context).apply {
            text = AppStrings.layoutTitle(mode, copy.lang)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(if (selected) themeColors.actionKeyBg else themeColors.keyText)
            paint.isFakeBoldText = true
        })
        col.addView(TextView(context).apply {
            text = AppStrings.layoutSubtitle(mode, copy.lang)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(themeColors.pinyinText)
            setPadding(0, dp(2f), 0, 0)
        })

        val badge = TextView(context).apply {
            text = if (selected) copy.badgeCurrent else copy.badgeSwitch
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            paint.isFakeBoldText = true
            setPadding(dp(11f), dp(5f), dp(11f), dp(5f))
            setTextColor(if (selected) Color.WHITE else themeColors.keyText)
            background = GradientDrawable().apply {
                setColor(if (selected) themeColors.actionKeyBg else themeColors.background)
                cornerRadius = dpF(14f)
            }
        }

        row.addView(schematic)
        row.addView(col)
        row.addView(badge)
        return row
    }

    private fun buildSettingTile(
        title: String,
        status: String,
        active: Boolean,
        clickable: Boolean = true,
        onClick: () -> Unit
    ): View {
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = GradientDrawable().apply {
                setColor(themeColors.keyBg)
                cornerRadius = dpF(11f)
                if (active) {
                    setStroke(dp(1.6f), themeColors.actionKeyBg)
                } else {
                    setStroke(dp(1f), themeColors.keyShadow)
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(47f), 1f).apply {
                setMargins(dp(4f), dp(3f), dp(4f), dp(3f))
            }
            if (clickable) {
                setOnClickListener {
                    soundEngine.playKeySound(KeyFeedbackType.ACTION)
                    onClick()
                }
            }
        }
        tile.addView(TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(themeColors.keyText)
            paint.isFakeBoldText = true
        })
        tile.addView(TextView(context).apply {
            text = status
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(if (active) themeColors.actionKeyBg else themeColors.pinyinText)
            setPadding(0, dp(1f), 0, 0)
        })
        return tile
    }

    private fun buildCatSkinCard(skin: CatSkin, selected: Boolean): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), dp(8f), dp(12f), dp(8f))
            background = GradientDrawable().apply {
                setColor(themeColors.keyBg)
                cornerRadius = dpF(12f)
                if (selected) {
                    setStroke(dp(2f), themeColors.actionKeyBg)
                } else {
                    setStroke(dp(1f), themeColors.keyShadow)
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(84f), 1f).apply {
                setMargins(dp(5f), dp(5f), dp(5f), dp(5f))
            }
            setOnClickListener {
                soundEngine.playKeySound(KeyFeedbackType.ACTION)
                setCatSkin(skin)
                CatSkinStore.setSkin(context, skin)
                showPanel(null)
            }
        }

        val preview = MiniCatPreviewView(context, skin, previewScale = 0.85f).apply {
            darkBackground = isDarkMode
            layoutParams = LinearLayout.LayoutParams(dp(52f), dp(56f)).apply {
                marginEnd = dp(8f)
            }
        }

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        val nameText = AppStrings.catName(skin, copy.lang)
        col.addView(TextView(context).apply {
            text = if (selected) "$nameText ✓" else nameText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(if (selected) themeColors.actionKeyBg else themeColors.keyText)
            paint.isFakeBoldText = true
        })
        col.addView(TextView(context).apply {
            text = AppStrings.catTag(skin, copy.lang)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(themeColors.pinyinText)
            setPadding(0, dp(2f), 0, 0)
        })

        card.addView(preview)
        card.addView(col)
        return card
    }

    fun setCatSkin(skin: CatSkin) {
        catOverlay.setSkin(skin)
        if (activePanel == "cats") {
            showPanel("cats")
        }
    }

    private fun buildPanelCell(text: String, textSp: Float, onClick: () -> Unit): View {
        return TextView(context).apply {
            this.text = text
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            setTextColor(themeColors.keyText)
            setPadding(dp(4f), dp(10f), dp(4f), dp(10f))
            background = GradientDrawable().apply {
                setColor(themeColors.keyBg)
                cornerRadius = dpF(8f)
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3f), dp(3f), dp(3f), dp(3f))
            }
            setOnClickListener { onClick() }
        }
    }

    /**
     * Clean minimalist toolbar styling: uniform line icons with no permanent background pill.
     */
    private fun updateToolbarFocusPill() {
        for (icon in toolbarIcons) {
            icon.pillColor = Color.TRANSPARENT
            icon.iconColor = themeColors.toolbarIcon
        }
    }

    fun updateCandidates(
        selectedPrefix: String,
        composingPinyin: String,
        candidates: List<Candidate>
    ) {
        if (selectedPrefix.isEmpty() && composingPinyin.isEmpty()) {
            if (isCandidatesExpanded) {
                setCandidatesExpanded(false)
            }
            candidateColumn.visibility = View.GONE
            selectedPrefixChip.visibility = View.GONE
            if (activePanel == null) {
                if (recentCopyTextValue != null) {
                    toolbarRow.visibility = View.GONE
                    recentCopyBar.visibility = View.VISIBLE
                } else {
                    toolbarRow.visibility = View.VISIBLE
                    recentCopyBar.visibility = View.GONE
                }
                panelHeaderRow.visibility = View.GONE
            } else {
                toolbarRow.visibility = View.GONE
                recentCopyBar.visibility = View.GONE
                panelHeaderRow.visibility = View.VISIBLE
            }
            candidateAdapter.submitList(emptyList())
            expandedCandidateAdapter.submitList(emptyList())
        } else {
            toolbarRow.visibility = View.GONE
            recentCopyBar.visibility = View.GONE
            panelHeaderRow.visibility = View.GONE
            candidateColumn.visibility = View.VISIBLE
            if (selectedPrefix.isNotEmpty()) {
                selectedPrefixChip.text = "$selectedPrefix ×"
                selectedPrefixChip.visibility = View.VISIBLE
            } else {
                selectedPrefixChip.visibility = View.GONE
            }
            pinyinPreviewText.text = composingPinyin
            candidateAdapter.submitList(candidates)
            expandedCandidateAdapter.submitList(candidates)
            candidateRecycler.scrollToPosition(0)
            if (isCandidatesExpanded) {
                expandedCandidateRecycler.scrollToPosition(0)
            }
        }
    }

    fun setFieldContext(isPassword: Boolean, preferAsciiEnglish: Boolean) {
        catOverlay.setPasswordMode(isPassword)
        if (isPassword || preferAsciiEnglish) {
            if (isPassword) showPanel(null)
            if (savedModeBeforeAutoEnglish == null) {
                savedModeBeforeAutoEnglish = CatSkinStore.getLayoutMode(context)
            }
            applyLayoutMode(KeyboardLayoutMode.ENGLISH_26, persist = false)
        } else {
            savedModeBeforeAutoEnglish?.let { prevMode ->
                applyLayoutMode(prevMode, persist = false)
                savedModeBeforeAutoEnglish = null
            } ?: run {
                applyLayoutMode(CatSkinStore.getLayoutMode(context), persist = false)
            }
        }
    }

    fun onHideCleanup() {
        keyboardView.cancelAllTouches()
        if (isCandidatesExpanded) {
            setCandidatesExpanded(false)
        }
        if (activePanel != null) {
            showPanel(null)
        }
    }

    fun applyConfiguration(newConfig: Configuration) {
        val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        val headerDp = if (isLandscape) 46f else 56f
        val bodyDp = CatKeyboardView.bodyHeightDp(isMaterialStyle, isLandscape)
        val targetHeaderH = dp(headerDp)
        val targetBodyH = dp(bodyDp)
        var changed = false
        if (headerFrame.layoutParams.height != targetHeaderH) {
            headerFrame.layoutParams.height = targetHeaderH
            changed = true
        }
        if (bodyStack.layoutParams.height != targetBodyH) {
            bodyStack.layoutParams.height = targetBodyH
            changed = true
        }
        catOverlay.setHeaderHeight(dpF(headerDp))
        catOverlay.setCatScale(if (isLandscape) 0.84f else 1f)
        keyboardView.setCompactLandscape(isLandscape)
        refreshLocalization()
        if (changed) {
            headerFrame.requestLayout()
            bodyStack.requestLayout()
            requestLayout()
        }
    }

    fun getCurrentThemeBackground(): Int = themeColors.background
    fun isDarkTheme(): Boolean = isDarkMode

    fun setBottomSystemInset(bottomPx: Int) {
        rootColumn.setPadding(0, 0, 0, bottomPx)
        requestLayout()
    }

    private fun applyTheme() {
        themeColors = CatKeyboardThemes.of(isMaterialStyle, isDarkMode)
        background = GradientDrawable().apply {
            setColor(themeColors.background)
            cornerRadii = floatArrayOf(
                dpF(18f), dpF(18f),
                dpF(18f), dpF(18f),
                0f, 0f, 0f, 0f
            )
        }
        keyboardView.setTheme(themeColors)
        candidateAdapter.setTheme(themeColors)
        expandedCandidateAdapter.setTheme(themeColors)
        catOverlay.setDarkMode(isDarkMode)
        pinyinPreviewText.setTextColor(themeColors.pinyinText)
        selectedPrefixChip.setTextColor(themeColors.firstCandidateText)
        selectedPrefixChip.background = GradientDrawable().apply {
            setColor(themeColors.firstCandidateBg)
            cornerRadius = dpF(6f)
        }
        expandCandidatesBtn.setTextColor(themeColors.toolbarIcon)
        listOf(expandedRailBackspaceBtn, expandedRailClearBtn, expandedRailCloseBtn).forEach { btn ->
            btn.setTextColor(themeColors.fnKeyText)
            btn.background = GradientDrawable().apply {
                setColor(themeColors.fnKeyBg)
                cornerRadius = dpF(8f)
            }
        }
        panelBackBtn.iconColor = themeColors.toolbarIcon
        panelHideBtn.iconColor = themeColors.toolbarIcon
        panelTitleText.setTextColor(themeColors.keyText)
        (recentCopyPillText.parent as? View)?.background = GradientDrawable().apply {
            setColor(themeColors.keyBg)
            cornerRadius = dpF(17f)
            setStroke(dp(1f), themeColors.actionKeyBg)
        }
        recentCopyPillText.setTextColor(themeColors.keyText)
        recentCopyDismissBtn.setTextColor(themeColors.pinyinText)
        updateClipboardSegmentTheme()
        updateToolbarFocusPill()
        activePanel?.let { showPanel(it) }
        callbacks?.onThemeChanged(isDarkMode, themeColors.background)
    }
}
