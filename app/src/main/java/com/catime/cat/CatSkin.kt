package com.catime.cat

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

enum class CatSkin(
    val id: String,
    val displayName: String,
    val tag: String,
    val bodyColor: Int,
    val outlineColor: Int,
    val needsLightOutline: Boolean,
    val leftPawColor: Int,
    val rightPawColor: Int,
    val pawPrintColorPrimary: Int,
    val pawPrintColorSecondary: Int,
    val eyeWhiteColor: Int,
    val pupilColor: Int,
    val whiskerColor: Int,
    val blinkLidColor: Int
) {
    BLACK(
        id = "black",
        displayName = "小黑猫",
        tag = "经典原版",
        bodyColor = Color.parseColor("#141518"),
        outlineColor = Color.parseColor("#3D424F"),
        needsLightOutline = false,
        leftPawColor = Color.parseColor("#141518"),
        rightPawColor = Color.parseColor("#141518"),
        pawPrintColorPrimary = Color.parseColor("#191A1F"),
        pawPrintColorSecondary = Color.parseColor("#191A1F"),
        eyeWhiteColor = Color.WHITE,
        pupilColor = Color.parseColor("#141518"),
        whiskerColor = Color.parseColor("#B5B9C2"),
        blinkLidColor = Color.parseColor("#D8DCE3")
    ),
    ORANGE(
        id = "orange",
        displayName = "大橘猫",
        tag = "虎斑胖橘",
        bodyColor = Color.parseColor("#F59D45"),
        outlineColor = Color.parseColor("#C26A1B"),
        needsLightOutline = true,
        leftPawColor = Color.parseColor("#F59D45"),
        rightPawColor = Color.parseColor("#F59D45"),
        pawPrintColorPrimary = Color.parseColor("#E37D22"),
        pawPrintColorSecondary = Color.parseColor("#F59D45"),
        eyeWhiteColor = Color.WHITE,
        pupilColor = Color.parseColor("#2A1A0E"),
        whiskerColor = Color.parseColor("#8A4E1A"),
        blinkLidColor = Color.parseColor("#7A4212")
    ),
    CALICO(
        id = "calico",
        displayName = "三花猫",
        tag = "异色双爪",
        bodyColor = Color.parseColor("#FFFDF9"),
        outlineColor = Color.parseColor("#2A2D34"),
        needsLightOutline = true,
        leftPawColor = Color.parseColor("#F08C3A"),    // Orange left paw!
        rightPawColor = Color.parseColor("#23252B"),   // Charcoal right paw!
        pawPrintColorPrimary = Color.parseColor("#EC8232"),
        pawPrintColorSecondary = Color.parseColor("#2A2D34"),
        eyeWhiteColor = Color.WHITE,
        pupilColor = Color.parseColor("#1E2026"),
        whiskerColor = Color.parseColor("#656B78"),
        blinkLidColor = Color.parseColor("#383C46")
    ),
    SIAMESE(
        id = "siamese",
        displayName = "暹罗猫",
        tag = "挖煤蓝瞳",
        bodyColor = Color.parseColor("#EFE3D2"),
        outlineColor = Color.parseColor("#543A2C"),
        needsLightOutline = true,
        leftPawColor = Color.parseColor("#473025"),    // Iconic dark chocolate paws!
        rightPawColor = Color.parseColor("#473025"),
        pawPrintColorPrimary = Color.parseColor("#543A2C"),
        pawPrintColorSecondary = Color.parseColor("#7A5946"),
        eyeWhiteColor = Color.parseColor("#E6F6FF"),   // Soft icy blue sclera tint
        pupilColor = Color.parseColor("#1E6EC7"),      // Sapphire blue Siamese pupils!
        whiskerColor = Color.parseColor("#B59E88"),
        blinkLidColor = Color.parseColor("#D8C7B4")
    );

    companion object {
        fun fromId(id: String?): CatSkin = values().firstOrNull { it.id == id } ?: BLACK
    }
}

enum class KeyboardLayoutMode(val id: String, val title: String, val subtitle: String) {
    PINYIN_9("pinyin_9", "拼音 9 宫格", "单手大键 · 左侧音节筛选"),
    PINYIN_26("pinyin_26", "拼音 26 键", "标准全键 · 大写字母显示"),
    ENGLISH_26("english_26", "英文 26 键", "英文直输 · 支持大小写切换"),
    ZHUYIN("zhuyin", "注音（大千）", "繁體中文 · 聲調可省略");

    val isChinese: Boolean get() = this != ENGLISH_26

    companion object {
        fun fromId(id: String?): KeyboardLayoutMode =
            values().firstOrNull { it.id == id } ?: PINYIN_26
    }
}

object CatSkinStore {
    private const val PREF_NAME = "catime_prefs"
    private const val KEY_SKIN = "cat_skin"
    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_SOUND_ENABLED = "sound_enabled"
    private const val KEY_HAPTIC_ENABLED = "haptic_enabled"
    private const val KEY_MUTE_BT = "mute_on_bluetooth"
    private const val KEY_LAYOUT_MODE = "keyboard_layout_mode"
    private const val KEY_PREFERRED_CN_LAYOUT = "preferred_cn_layout"
    private const val KEY_UI_LANGUAGE = "ui_language"
    private const val KEY_FUZZY_PINYIN = "fuzzy_pinyin"
    private const val KEY_FUZZY_PINYIN_MASK = "fuzzy_pinyin_mask"
    private const val KEY_CLIPBOARD_ENABLED = "clipboard_enabled"
    private const val KEY_LEXICON_VERSION = "lexicon_reload_seq"

    const val FUZZY_FLAT_RETROFLEX = 1 shl 0 // z/zh, c/ch, s/sh
    const val FUZZY_NASAL = 1 shl 1          // an/ang, en/eng, in/ing, ian/iang, uan/uang
    const val FUZZY_N_L = 1 shl 2            // n/l
    const val FUZZY_F_H = 1 shl 3            // f/h
    const val FUZZY_ALL = FUZZY_FLAT_RETROFLEX or FUZZY_NASAL or FUZZY_N_L or FUZZY_F_H

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getSkin(context: Context): CatSkin =
        CatSkin.fromId(prefs(context).getString(KEY_SKIN, CatSkin.BLACK.id))

    fun setSkin(context: Context, skin: CatSkin) {
        prefs(context).edit().putString(KEY_SKIN, skin.id).apply()
    }

    fun getUiLanguage(context: Context): com.catime.ime.UiLanguage =
        com.catime.ime.UiLanguage.fromId(prefs(context).getString(KEY_UI_LANGUAGE, com.catime.ime.UiLanguage.AUTO.id))

    fun setUiLanguage(context: Context, lang: com.catime.ime.UiLanguage) {
        prefs(context).edit().putString(KEY_UI_LANGUAGE, lang.id).apply()
    }

    fun getLayoutMode(context: Context): KeyboardLayoutMode {
        val p = prefs(context)
        val saved = p.getString(KEY_LAYOUT_MODE, null)
        if (saved != null) return KeyboardLayoutMode.fromId(saved)
        // Smart first-launch default: Taiwan devices start in Zhuyin, other Chinese devices in Pinyin 26-Key,
        // English/Global devices start in English 26-Key!
        return if (com.catime.ime.UiLanguage.isSystemChinese()) {
            defaultChineseLayout()
        } else {
            KeyboardLayoutMode.ENGLISH_26
        }
    }

    fun setLayoutMode(context: Context, mode: KeyboardLayoutMode) {
        val editor = prefs(context).edit().putString(KEY_LAYOUT_MODE, mode.id)
        if (mode.isChinese) {
            editor.putString(KEY_PREFERRED_CN_LAYOUT, mode.id)
        }
        editor.apply()
    }

    private fun defaultChineseLayout(): KeyboardLayoutMode =
        if (com.catime.ime.UiLanguage.isSystemTaiwan()) KeyboardLayoutMode.ZHUYIN else KeyboardLayoutMode.PINYIN_26

    fun getPreferredChineseLayout(context: Context): KeyboardLayoutMode {
        val saved = KeyboardLayoutMode.fromId(
            prefs(context).getString(KEY_PREFERRED_CN_LAYOUT, defaultChineseLayout().id)
        )
        return if (saved.isChinese) saved else KeyboardLayoutMode.PINYIN_26
    }

    fun isDarkMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DARK_MODE, false)

    fun setDarkMode(context: Context, dark: Boolean) {
        prefs(context).edit().putBoolean(KEY_DARK_MODE, dark).apply()
    }

    fun isSoundEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SOUND_ENABLED, true)

    fun setSoundEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply()
    }

    fun isHapticEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HAPTIC_ENABLED, true)

    fun setHapticEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HAPTIC_ENABLED, enabled).apply()
    }

    fun isMuteOnBluetooth(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MUTE_BT, true)

    fun setMuteOnBluetooth(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_MUTE_BT, enabled).apply()
    }

    fun getFuzzyPinyinMask(context: Context): Int {
        val p = prefs(context)
        if (p.contains(KEY_FUZZY_PINYIN_MASK)) {
            return p.getInt(KEY_FUZZY_PINYIN_MASK, 0)
        }
        return if (p.getBoolean(KEY_FUZZY_PINYIN, false)) FUZZY_ALL else 0
    }

    fun setFuzzyPinyinMask(context: Context, mask: Int) {
        val clean = mask and FUZZY_ALL
        prefs(context).edit()
            .putInt(KEY_FUZZY_PINYIN_MASK, clean)
            .putBoolean(KEY_FUZZY_PINYIN, clean != 0)
            .apply()
    }

    fun isFuzzyPinyinEnabled(context: Context): Boolean = getFuzzyPinyinMask(context) != 0

    fun setFuzzyPinyinEnabled(context: Context, enabled: Boolean) {
        setFuzzyPinyinMask(context, if (enabled) FUZZY_ALL else 0)
    }

    fun isClipboardEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CLIPBOARD_ENABLED, true)

    fun setClipboardEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CLIPBOARD_ENABLED, enabled).apply()
    }

    fun notifyLexiconChanged(context: Context) {
        val next = prefs(context).getInt(KEY_LEXICON_VERSION, 0) + 1
        prefs(context).edit().putInt(KEY_LEXICON_VERSION, next).apply()
    }

    fun registerListener(
        context: Context,
        onSkinChanged: (CatSkin) -> Unit,
        onLanguageChanged: (() -> Unit)? = null,
        onFuzzyChanged: ((Int) -> Unit)? = null,
        onLexiconChanged: (() -> Unit)? = null
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                KEY_SKIN -> onSkinChanged(getSkin(context))
                KEY_UI_LANGUAGE -> onLanguageChanged?.invoke()
                KEY_FUZZY_PINYIN, KEY_FUZZY_PINYIN_MASK -> onFuzzyChanged?.invoke(getFuzzyPinyinMask(context))
                KEY_LEXICON_VERSION -> onLexiconChanged?.invoke()
            }
        }
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }
}

/**
 * Shared vector renderer for all 4 CatSkin breeds so CatOverlayView, HeroCatView,
 * and mini skin-picker cards look 100% identical down to every whisker and marking.
 */
class CatVectorDrawer(private val density: Float) {

    private fun dp(v: Float): Float = v * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val eyeWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eyeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(0.95f)
    }
    private val whiskerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val lidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val blushPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F68DA7")
        style = Paint.Style.FILL
    }
    private val pawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val bodyPath = Path()
    private val tempPath = Path()
    private val tempRect = RectF()

    /**
     * Draws the full cat head/cape body, breed markings, idle bean-feet, eyes, whiskers,
     * and optional password-shy paws or happy squint.
     */
    fun drawCatBodyAndFace(
        canvas: Canvas,
        skin: CatSkin,
        cx: Float,
        cy: Float,
        scale: Float,
        sitScale: Float, // 1 = sitting with bean-feet, 0 = active hanging
        expression: CatExpression,
        gazeX: Float,
        gazeY: Float,
        isDarkMode: Boolean,
        isHappyTap: Boolean = false
    ) {
        val s = scale
        val bottomY = cy + dp((12.2f + 4.0f * sitScale) * s)
        val flareX = dp((15.2f + 2.4f * sitScale) * s)

        // 1. Build unified seamless bell-shaped cape silhouette
        bodyPath.reset()
        bodyPath.moveTo(cx, cy - dp(12.8f * s))
        bodyPath.quadTo(cx + dp(5.2f * s), cy - dp(13.2f * s), cx + dp(11.6f * s), cy - dp(21.6f * s))
        bodyPath.quadTo(cx + dp(13.2f * s), cy - dp(23.0f * s), cx + dp(14.0f * s), cy - dp(20.8f * s))
        bodyPath.cubicTo(
            cx + dp(15.2f * s), cy - dp(14.0f * s),
            cx + dp(18.6f * s), cy - dp(5.5f * s),
            cx + dp(18.2f * s), cy + dp(2.8f * s)
        )
        bodyPath.quadTo(cx + dp(17.8f * s), cy + dp(8.8f * s), cx + dp(14.6f * s), cy + dp(11.4f * s))
        bodyPath.lineTo(cx + flareX, bottomY)
        bodyPath.lineTo(cx - flareX, bottomY)
        bodyPath.lineTo(cx - dp(14.6f * s), cy + dp(11.4f * s))
        bodyPath.quadTo(cx - dp(17.8f * s), cy + dp(8.8f * s), cx - dp(18.2f * s), cy + dp(2.8f * s))
        bodyPath.cubicTo(
            cx - dp(18.6f * s), cy - dp(5.5f * s),
            cx - dp(15.2f * s), cy - dp(14.0f * s),
            cx - dp(14.0f * s), cy - dp(20.8f * s)
        )
        bodyPath.quadTo(cx - dp(13.2f * s), cy - dp(23.0f * s), cx - dp(11.6f * s), cy - dp(21.6f * s))
        bodyPath.quadTo(cx - dp(5.2f * s), cy - dp(13.2f * s), cx, cy - dp(12.8f * s))
        bodyPath.close()

        // 2. Idle bean-feet underneath flat cape edge
        if (sitScale > 0.05f) {
            drawIdleBeanFeet(canvas, skin, cx, bottomY, s, sitScale, isDarkMode)
        }

        // 3. Base body fill
        fillPaint.color = skin.bodyColor
        canvas.drawPath(bodyPath, fillPaint)

        // 4. Breed-specific markings clipped cleanly inside bodyPath!
        if (skin != CatSkin.BLACK) {
            canvas.save()
            canvas.clipPath(bodyPath)
            drawBreedMarkings(canvas, skin, cx, cy, s)
            canvas.restore()
        }

        // 5. Crisp outline when needed (light-colored breeds or dark mode)
        if (skin.needsLightOutline || isDarkMode) {
            strokePaint.color = if (skin == CatSkin.BLACK && isDarkMode) Color.parseColor("#3D424F") else skin.outlineColor
            strokePaint.strokeWidth = dp(1.15f * s)
            canvas.drawPath(bodyPath, strokePaint)
        }

        // 6. Eyes & Expression
        drawEyes(canvas, skin, cx, cy, s, sitScale, expression, gazeX, gazeY, isHappyTap)

        // 7. 3 Delicate whiskers on each cheek
        whiskerPaint.color = skin.whiskerColor
        whiskerPaint.strokeWidth = dp(1.05f * s)
        canvas.drawLine(cx - dp(10.8f * s), cy + dp(6.8f * s), cx - dp(19.2f * s), cy + dp(7.2f * s), whiskerPaint)
        canvas.drawLine(cx - dp(10.8f * s), cy + dp(8.7f * s), cx - dp(19.8f * s), cy + dp(10.1f * s), whiskerPaint)
        canvas.drawLine(cx - dp(10.6f * s), cy + dp(10.5f * s), cx - dp(18.6f * s), cy + dp(13.0f * s), whiskerPaint)

        canvas.drawLine(cx + dp(10.8f * s), cy + dp(6.8f * s), cx + dp(19.2f * s), cy + dp(7.2f * s), whiskerPaint)
        canvas.drawLine(cx + dp(10.8f * s), cy + dp(8.7f * s), cx + dp(19.8f * s), cy + dp(10.1f * s), whiskerPaint)
        canvas.drawLine(cx + dp(10.6f * s), cy + dp(10.5f * s), cx + dp(18.6f * s), cy + dp(13.0f * s), whiskerPaint)

        // 8. Password Shy Mode: paws raised over eyes
        if (expression == CatExpression.PASSWORD_SHY) {
            val pw = dp(7.4f * s)
            if (skin.needsLightOutline) {
                pawPaint.color = skin.outlineColor
                pawPaint.strokeWidth = pw + dp(2.0f * s)
                canvas.drawLine(cx - dp(11f * s), cy + dp(13f * s), cx - dp(6.8f * s), cy - dp(0.5f * s), pawPaint)
                canvas.drawLine(cx + dp(11f * s), cy + dp(13f * s), cx + dp(6.8f * s), cy - dp(0.5f * s), pawPaint)
            }
            pawPaint.strokeWidth = pw
            pawPaint.color = skin.leftPawColor
            canvas.drawLine(cx - dp(11f * s), cy + dp(13f * s), cx - dp(6.8f * s), cy - dp(0.5f * s), pawPaint)
            pawPaint.color = skin.rightPawColor
            canvas.drawLine(cx + dp(11f * s), cy + dp(13f * s), cx + dp(6.8f * s), cy - dp(0.5f * s), pawPaint)
        }
    }

    private fun drawIdleBeanFeet(
        canvas: Canvas,
        skin: CatSkin,
        cx: Float,
        bottomY: Float,
        s: Float,
        sitScale: Float,
        isDarkMode: Boolean
    ) {
        val ankleW = dp(3.0f * sitScale * s)
        val footRx = dp(4.0f * sitScale * s)
        val footRy = dp(4.6f * sitScale * s)
        val footCenterY = bottomY + dp(4.2f * sitScale * s)

        fun drawOneFoot(fx: Float, pawColor: Int) {
            if (skin.needsLightOutline || isDarkMode) {
                fillPaint.color = if (skin == CatSkin.BLACK) Color.parseColor("#3D424F") else skin.outlineColor
                val pad = dp(1.0f * s)
                tempRect.set(fx - footRx - pad, footCenterY - footRy - pad, fx + footRx + pad, footCenterY + footRy + pad)
                canvas.drawOval(tempRect, fillPaint)
            }
            fillPaint.color = pawColor
            canvas.drawRect(fx - ankleW * 0.7f, bottomY - dp(1.2f * s), fx + ankleW * 0.7f, footCenterY, fillPaint)
            tempRect.set(fx - footRx, footCenterY - footRy, fx + footRx, footCenterY + footRy)
            canvas.drawOval(tempRect, fillPaint)
        }

        drawOneFoot(cx - dp(8.6f * s), skin.leftPawColor)
        drawOneFoot(cx + dp(8.6f * s), skin.rightPawColor)
    }

    private fun drawBreedMarkings(canvas: Canvas, skin: CatSkin, cx: Float, cy: Float, s: Float) {
        when (skin) {
            CatSkin.ORANGE -> {
                // Soft pink inner ear triangles
                fillPaint.color = Color.parseColor("#FFD2C2")
                tempPath.reset()
                tempPath.moveTo(cx - dp(12.2f * s), cy - dp(19.2f * s))
                tempPath.lineTo(cx - dp(14.0f * s), cy - dp(12.2f * s))
                tempPath.lineTo(cx - dp(7.6f * s), cy - dp(13.5f * s))
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)

                tempPath.reset()
                tempPath.moveTo(cx + dp(12.2f * s), cy - dp(19.2f * s))
                tempPath.lineTo(cx + dp(14.0f * s), cy - dp(12.2f * s))
                tempPath.lineTo(cx + dp(7.6f * s), cy - dp(13.5f * s))
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)

                // Iconic 3 tabby forehead stripes
                strokePaint.color = Color.parseColor("#C96A18")
                strokePaint.strokeWidth = dp(2.0f * s)
                canvas.drawLine(cx, cy - dp(13.5f * s), cx, cy - dp(8.2f * s), strokePaint)
                canvas.drawLine(cx - dp(3.6f * s), cy - dp(13.2f * s), cx - dp(2.8f * s), cy - dp(8.8f * s), strokePaint)
                canvas.drawLine(cx + dp(3.6f * s), cy - dp(13.2f * s), cx + dp(2.8f * s), cy - dp(8.8f * s), strokePaint)

                // Soft cream chin bib
                fillPaint.color = Color.parseColor("#FFF0D8")
                tempRect.set(cx - dp(9.5f * s), cy + dp(6.0f * s), cx + dp(9.5f * s), cy + dp(17.5f * s))
                canvas.drawOval(tempRect, fillPaint)
            }

            CatSkin.CALICO -> {
                // Big warm orange patch over left ear & forehead
                fillPaint.color = Color.parseColor("#F08C3A")
                tempRect.set(cx - dp(23f * s), cy - dp(25f * s), cx + dp(2.5f * s), cy - dp(4.0f * s))
                canvas.drawOval(tempRect, fillPaint)

                // Charcoal black patch over right ear & right cheek
                fillPaint.color = Color.parseColor("#26282E")
                tempRect.set(cx + dp(3.0f * s), cy - dp(25f * s), cx + dp(24f * s), cy + dp(3.5f * s))
                canvas.drawOval(tempRect, fillPaint)

                // Small cute orange spot near bottom-right cape corner
                fillPaint.color = Color.parseColor("#F08C3A")
                canvas.drawCircle(cx + dp(13.5f * s), cy + dp(12.5f * s), dp(6.5f * s), fillPaint)

                // Subtle rosy blush under eyes
                blushPaint.alpha = 115
                tempRect.set(cx - dp(13.5f * s), cy + dp(4.6f * s), cx - dp(8.0f * s), cy + dp(7.4f * s))
                canvas.drawOval(tempRect, blushPaint)
                tempRect.set(cx + dp(8.0f * s), cy + dp(4.6f * s), cx + dp(13.5f * s), cy + dp(7.4f * s))
                canvas.drawOval(tempRect, blushPaint)
            }

            CatSkin.SIAMESE -> {
                // Iconic dark chocolate ears
                fillPaint.color = Color.parseColor("#473025")
                tempRect.set(cx - dp(22f * s), cy - dp(26f * s), cx - dp(3.0f * s), cy - dp(9.5f * s))
                canvas.drawOval(tempRect, fillPaint)
                tempRect.set(cx + dp(3.0f * s), cy - dp(26f * s), cx + dp(22f * s), cy - dp(9.5f * s))
                canvas.drawOval(tempRect, fillPaint)

                // Iconic Siamese central chocolate face mask ("挖煤" face!)
                fillPaint.color = Color.parseColor("#4A3226")
                tempRect.set(cx - dp(14.0f * s), cy - dp(8.0f * s), cx + dp(14.0f * s), cy + dp(10.5f * s))
                canvas.drawOval(tempRect, fillPaint)
            }

            CatSkin.BLACK -> {}
        }
    }

    private fun drawEyes(
        canvas: Canvas,
        skin: CatSkin,
        cx: Float,
        cy: Float,
        s: Float,
        sitScale: Float,
        expression: CatExpression,
        gazeX: Float,
        gazeY: Float,
        isHappyTap: Boolean
    ) {
        val eyeOffsetX = dp(6.8f * s)
        val eyeY = cy - dp(1.0f * s)
        val eyeRx = dp(5.15f * s)
        val eyeRy = dp(5.65f * s)
        val pupilRx = dp(2.05f * s)
        val pupilRy = dp(3.45f * s)
        val leftEx = cx - eyeOffsetX
        val rightEx = cx + eyeOffsetX

        eyeWhitePaint.color = skin.eyeWhiteColor
        pupilPaint.color = skin.pupilColor
        lidPaint.color = skin.blinkLidColor
        lidPaint.strokeWidth = dp(1.45f * s)

        val needEyeOutline = (skin == CatSkin.CALICO || skin == CatSkin.ORANGE)
        eyeBorderPaint.color = skin.outlineColor
        eyeBorderPaint.strokeWidth = dp(0.9f * s)

        if (isHappyTap) {
            canvas.drawLine(leftEx - dp(4.2f * s), eyeY + dp(1.5f * s), leftEx, eyeY - dp(2.8f * s), lidPaint)
            canvas.drawLine(leftEx, eyeY - dp(2.8f * s), leftEx + dp(4.2f * s), eyeY + dp(1.5f * s), lidPaint)
            canvas.drawLine(rightEx - dp(4.2f * s), eyeY + dp(1.5f * s), rightEx, eyeY - dp(2.8f * s), lidPaint)
            canvas.drawLine(rightEx, eyeY - dp(2.8f * s), rightEx + dp(4.2f * s), eyeY + dp(1.5f * s), lidPaint)
            blushPaint.alpha = 180
            canvas.drawOval(leftEx - dp(7f * s), eyeY + dp(4.2f * s), leftEx - dp(0.5f * s), eyeY + dp(7.6f * s), blushPaint)
            canvas.drawOval(rightEx + dp(0.5f * s), eyeY + dp(4.2f * s), rightEx + dp(7f * s), eyeY + dp(7.6f * s), blushPaint)
            return
        }

        when (expression) {
            CatExpression.BLINK -> {
                canvas.drawLine(leftEx - dp(4.5f * s), eyeY - dp(1.4f * s), leftEx + dp(4.0f * s), eyeY + dp(1.0f * s), lidPaint)
                canvas.drawLine(rightEx + dp(4.5f * s), eyeY - dp(1.4f * s), rightEx - dp(4.0f * s), eyeY + dp(1.0f * s), lidPaint)
            }

            CatExpression.ANGRY_DELETE -> {
                tempRect.set(leftEx - eyeRx, eyeY - eyeRy, leftEx + eyeRx, eyeY + eyeRy)
                canvas.drawOval(tempRect, eyeWhitePaint)
                if (needEyeOutline) canvas.drawOval(tempRect, eyeBorderPaint)
                tempRect.set(rightEx - eyeRx, eyeY - eyeRy, rightEx + eyeRx, eyeY + eyeRy)
                canvas.drawOval(tempRect, eyeWhitePaint)
                if (needEyeOutline) canvas.drawOval(tempRect, eyeBorderPaint)

                tempRect.set(leftEx + dp(0.4f * s) - pupilRx, eyeY + dp(0.9f * s) - pupilRy * 0.85f, leftEx + dp(0.4f * s) + pupilRx, eyeY + dp(0.9f * s) + pupilRy * 0.85f)
                canvas.drawOval(tempRect, pupilPaint)
                tempRect.set(rightEx - dp(0.4f * s) - pupilRx, eyeY + dp(0.9f * s) - pupilRy * 0.85f, rightEx - dp(0.4f * s) + pupilRx, eyeY + dp(0.9f * s) + pupilRy * 0.85f)
                canvas.drawOval(tempRect, pupilPaint)

                // Slanted angry upper eyelids matching skin forehead/mask color
                fillPaint.color = when (skin) {
                    CatSkin.SIAMESE -> Color.parseColor("#4A3226")
                    else -> skin.bodyColor
                }
                tempPath.reset()
                tempPath.moveTo(leftEx - eyeRx - dp(1.5f * s), eyeY - eyeRy - dp(1.5f * s))
                tempPath.lineTo(cx, eyeY - eyeRy - dp(1.5f * s))
                tempPath.lineTo(cx, eyeY + dp(1.2f * s))
                tempPath.lineTo(leftEx - eyeRx - dp(1.5f * s), eyeY - dp(2.4f * s))
                tempPath.close()

                tempPath.moveTo(rightEx + eyeRx + dp(1.5f * s), eyeY - eyeRy - dp(1.5f * s))
                tempPath.lineTo(cx, eyeY - eyeRy - dp(1.5f * s))
                tempPath.lineTo(cx, eyeY + dp(1.2f * s))
                tempPath.lineTo(rightEx + eyeRx + dp(1.5f * s), eyeY - dp(2.4f * s))
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)

                // Crisp angry brow slash on light breeds so the glare pops!
                if (needEyeOutline) {
                    strokePaint.color = skin.outlineColor
                    strokePaint.strokeWidth = dp(1.3f * s)
                    canvas.drawLine(leftEx - eyeRx, eyeY - dp(2.1f * s), cx - dp(0.5f * s), eyeY + dp(1.1f * s), strokePaint)
                    canvas.drawLine(rightEx + eyeRx, eyeY - dp(2.1f * s), cx + dp(0.5f * s), eyeY + dp(1.1f * s), strokePaint)
                }
            }

            CatExpression.NORMAL, CatExpression.PASSWORD_SHY -> {
                canvas.save()
                canvas.rotate(-6f, leftEx, eyeY)
                tempRect.set(leftEx - eyeRx, eyeY - eyeRy, leftEx + eyeRx, eyeY + eyeRy)
                canvas.drawOval(tempRect, eyeWhitePaint)
                if (needEyeOutline) canvas.drawOval(tempRect, eyeBorderPaint)
                canvas.restore()

                canvas.save()
                canvas.rotate(6f, rightEx, eyeY)
                tempRect.set(rightEx - eyeRx, eyeY - eyeRy, rightEx + eyeRx, eyeY + eyeRy)
                canvas.drawOval(tempRect, eyeWhitePaint)
                if (needEyeOutline) canvas.drawOval(tempRect, eyeBorderPaint)
                canvas.restore()

                val maxShiftX = dp(2.0f * s)
                val maxShiftY = dp(1.6f * s)
                val gx = gazeX * maxShiftX
                val gy = gazeY * maxShiftY
                val idleInward = if (sitScale > 0.5f) dp(0.55f * s) else 0f

                val lpx = leftEx + idleInward + gx
                val lpy = eyeY + dp(0.4f * s) + gy
                tempRect.set(lpx - pupilRx, lpy - pupilRy, lpx + pupilRx, lpy + pupilRy)
                canvas.drawOval(tempRect, pupilPaint)

                val rpx = rightEx - idleInward + gx
                val rpy = eyeY + dp(0.4f * s) + gy
                tempRect.set(rpx - pupilRx, rpy - pupilRy, rpx + pupilRx, rpy + pupilRy)
                canvas.drawOval(tempRect, pupilPaint)

                // Cute tiny white specular sparkle on Siamese blue eyes
                if (skin == CatSkin.SIAMESE) {
                    fillPaint.color = Color.WHITE
                    canvas.drawCircle(lpx - dp(0.6f * s), lpy - dp(1.1f * s), dp(0.75f * s), fillPaint)
                    canvas.drawCircle(rpx - dp(0.6f * s), rpy - dp(1.1f * s), dp(0.75f * s), fillPaint)
                }
            }
        }
    }
}
