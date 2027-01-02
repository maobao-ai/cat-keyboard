package com.catime.ime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsControllerCompat
import com.catime.cat.CatExpression
import com.catime.cat.CatSkin
import com.catime.cat.CatSkinStore
import com.catime.cat.CatVectorDrawer
import com.catime.clipboard.ClipboardStore
import com.catime.pinyin.OfflinePinyinEngine

/**
 * Interactive minimalist cat mascot perched on the onboarding header.
 */
private class HeroCatView(context: Context) : View(context) {
    private val drawer = CatVectorDrawer(resources.displayMetrics.density)

    var skin: CatSkin = CatSkin.BLACK
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private var blinking = false
    private var happySquint = false
    private val handler = Handler(Looper.getMainLooper())

    private val blinkTask = object : Runnable {
        override fun run() {
            if (!happySquint) {
                blinking = true
                invalidate()
                handler.postDelayed({
                    blinking = false
                    invalidate()
                }, 130L)
            }
            handler.postDelayed(this, 3200L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.postDelayed(blinkTask, 1800L)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            happySquint = true
            invalidate()
            handler.postDelayed({
                happySquint = false
                invalidate()
            }, 500L)
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawer.drawCatBodyAndFace(
            canvas = canvas,
            skin = skin,
            cx = width * 0.5f,
            cy = height * 0.50f,
            scale = 1.48f,
            sitScale = 1f,
            expression = if (blinking) CatExpression.BLINK else CatExpression.NORMAL,
            gazeX = 0f,
            gazeY = 0f,
            isDarkMode = false,
            isHappyTap = happySquint
        )
    }
}

/**
 * Bilingual (EN / ZH) minimalist onboarding, 4-Cat skin studio & live typing playground.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_OPEN_ADD_PHRASE = "extra_open_add_phrase"
    }

    private lateinit var heroCat: HeroCatView
    private lateinit var langPill: TextView
    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var statusPill: LinearLayout
    private lateinit var chooseCatTitle: TextView
    private lateinit var chooseCatHint: TextView
    private lateinit var step1Row: LinearLayout
    private lateinit var step1Circle: TextView
    private lateinit var step1Title: TextView
    private lateinit var step1Desc: TextView
    private lateinit var step1Action: TextView
    private lateinit var step2Row: LinearLayout
    private lateinit var step2Circle: TextView
    private lateinit var step2Title: TextView
    private lateinit var step2Desc: TextView
    private lateinit var step2Action: TextView
    private lateinit var playgroundTitle: TextView
    private lateinit var normalInput: EditText
    private lateinit var pwdInput: EditText
    private lateinit var fuzzyRowTitle: TextView
    private lateinit var fuzzyRowSub: TextView
    private lateinit var fuzzyTogglePill: TextView
    private lateinit var lexiconRowTitle: TextView
    private lateinit var lexiconStatsText: TextView
    private lateinit var lexiconManagePill: TextView
    private lateinit var licensePill: TextView

    private val skinCardMap = LinkedHashMap<CatSkin, Pair<LinearLayout, TextView>>()
    private var prefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private lateinit var lexiconEngine: OfflinePinyinEngine

    private val importDictLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        Thread {
            val count = runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    lexiconEngine.importOfflineDictionary(stream)
                } ?: 0
            }.getOrDefault(0)
            CatSkinStore.notifyLexiconChanged(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val msg = if (count > 0) "成功导入 $count 条离线词条" else "未识别到有效词条（支持 Rime .dict.yaml / .tsv / .txt）"
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                refreshLexiconStats()
            }
        }.start()
    }

    private val exportDictLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        Thread {
            val count = runCatching {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    lexiconEngine.exportUserDictionary(stream)
                } ?: 0
            }.getOrDefault(0)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(this, "已本地备份 $count 条个人词条", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private val d: Float get() = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * d).toInt()
    private fun dpF(v: Float): Float = v * d

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val currentSkin = CatSkinStore.getSkin(this)
        lexiconEngine = OfflinePinyinEngine(this)
        val pageBg = Color.parseColor("#F6F7FA")
        val scroll = ScrollView(this).apply {
            setBackgroundColor(pageBg)
            isVerticalScrollBarEnabled = false
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20f), dp(14f), dp(20f), dp(30f))
        }

        // ---- 0. Top-right instant Language Switcher Pill (Auto / EN / 中文) ----
        val topBar = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        heroCat = HeroCatView(this).apply {
            skin = currentSkin
            layoutParams = FrameLayout.LayoutParams(dp(110f), dp(84f), Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(4f)
            }
        }
        langPill = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#4B5160"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dpF(14f)
                setStroke(dp(1f), Color.parseColor("#E5E8F0"))
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.TOP
            )
            setOnClickListener {
                val next = CatSkinStore.getUiLanguage(this@MainActivity).next()
                CatSkinStore.setUiLanguage(this@MainActivity, next)
                applyLocalization()
            }
        }
        topBar.addView(heroCat)
        topBar.addView(langPill)
        root.addView(topBar)

        // ---- 1. Hero Title & Author Badge ----
        titleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(2f), 0, 0)
        }
        val authorChip = TextView(this).apply {
            text = "X: @maobao_ai"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#4B5160"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(10f), dp(3f), dp(10f), dp(3f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#ECEFF5"))
                cornerRadius = dpF(12f)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5f)
                bottomMargin = dp(4f)
            }
        }
        subtitleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#7A8191"))
            gravity = Gravity.CENTER
            setPadding(0, dp(2f), 0, dp(9f))
        }

        statusPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(5f), dp(14f), dp(5f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14f) }
        }
        statusDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(7f), dp(7f)).apply {
                marginEnd = dp(7f)
            }
        }
        statusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        statusPill.addView(statusDot)
        statusPill.addView(statusText)

        root.addView(titleText)
        root.addView(authorChip)
        root.addView(subtitleText)
        root.addView(statusPill)

        // ---- 2. 4-Cat Breed Selector Card ----
        val skinCard = makeCard().apply {
            setPadding(dp(14f), dp(12f), dp(14f), dp(14f))
        }
        val skinHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2f), 0, dp(2f), dp(10f))
        }
        chooseCatTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        chooseCatHint = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#9097A6"))
        }
        skinHeader.addView(chooseCatTitle)
        skinHeader.addView(chooseCatHint)
        skinCard.addView(skinHeader)

        val skinRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        CatSkin.values().forEachIndexed { idx, catSkin ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4f), dp(8f), dp(4f), dp(8f))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = if (idx < CatSkin.values().size - 1) dp(7f) else 0
                }
                setOnClickListener {
                    CatSkinStore.setSkin(this@MainActivity, catSkin)
                    applySelectedSkinUI(catSkin)
                }
            }
            val preview = MiniCatPreviewView(this, catSkin, previewScale = 0.78f).apply {
                layoutParams = LinearLayout.LayoutParams(dp(48f), dp(50f))
            }
            val label = TextView(this).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(3f), 0, 0)
            }
            tile.addView(preview)
            tile.addView(label)
            skinRow.addView(tile)
            skinCardMap[catSkin] = tile to label
        }
        skinCard.addView(skinRow)
        root.addView(skinCard)

        // ---- 3. 2-Step Onboarding Card ----
        val setupCard = makeCard()
        val s1 = makeStepRow("1", true) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        step1Row = s1.row
        step1Circle = s1.circle
        step1Title = s1.title
        step1Desc = s1.desc
        step1Action = s1.cta

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#F0F2F6"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1f)).apply {
                marginStart = dp(52f)
                marginEnd = dp(16f)
            }
        }

        val s2 = makeStepRow("2", false) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            val isEnabledNow = runCatching {
                imm.enabledInputMethodList.any { it.packageName == packageName }
            }.getOrDefault(false)
            if (isEnabledNow) {
                imm.showInputMethodPicker()
            }
        }
        step2Row = s2.row
        step2Circle = s2.circle
        step2Title = s2.title
        step2Desc = s2.desc
        step2Action = s2.cta

        setupCard.addView(s1.row)
        setupCard.addView(divider)
        setupCard.addView(s2.row)
        root.addView(setupCard)

        // ---- 4. Live Typing Playground Card ----
        val playCard = makeCard().apply {
            setPadding(dp(16f), dp(14f), dp(16f), dp(16f))
        }
        playgroundTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(2f), 0, 0, dp(10f))
        }

        normalInput = EditText(this).apply {
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(Color.parseColor("#16181D"))
            setHintTextColor(Color.parseColor("#9BA2B0"))
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5F6FA"))
                cornerRadius = dpF(12f)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
        }

        pwdInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.parseColor("#16181D"))
            setHintTextColor(Color.parseColor("#9BA2B0"))
            setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5F6FA"))
                cornerRadius = dpF(12f)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        playCard.addView(playgroundTitle)
        playCard.addView(normalInput)
        playCard.addView(pwdInput)
        root.addView(playCard)

        // ---- 4.5 Minimalist Pinyin & Offline Lexicon Card (clean 2-row list, advanced ops in dialog) ----
        val lexCard = makeCard()

        val fuzzyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(13f), dp(16f), dp(13f))
            setOnClickListener { showFuzzyPinyinDialog() }
        }
        val fuzzyTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10f)
            }
        }
        fuzzyRowTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        fuzzyRowSub = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#868D9C"))
            setPadding(0, dp(2f), 0, 0)
            maxLines = 1
        }
        fuzzyTextCol.addView(fuzzyRowTitle)
        fuzzyTextCol.addView(fuzzyRowSub)

        fuzzyTogglePill = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
        }
        fuzzyRow.addView(fuzzyTextCol)
        fuzzyRow.addView(fuzzyTogglePill)

        val lexDivider = View(this).apply {
            setBackgroundColor(Color.parseColor("#F0F2F6"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1f)
            ).apply {
                marginStart = dp(16f)
                marginEnd = dp(16f)
            }
        }

        val lexiconRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(13f), dp(16f), dp(13f))
            setOnClickListener { showLexiconManageDialog() }
        }
        val lexTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10f)
            }
        }
        lexiconRowTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        lexiconStatsText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#868D9C"))
            setPadding(0, dp(2f), 0, 0)
            maxLines = 1
        }
        lexTextCol.addView(lexiconRowTitle)
        lexTextCol.addView(lexiconStatsText)

        lexiconManagePill = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#4B5160"))
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F1F3F7"))
                cornerRadius = dpF(14f)
            }
        }
        lexiconRow.addView(lexTextCol)
        lexiconRow.addView(lexiconManagePill)

        lexCard.addView(fuzzyRow)
        lexCard.addView(lexDivider)
        lexCard.addView(lexiconRow)
        root.addView(lexCard)

        // ---- 5. Creator Signature & Open Source Licenses Row ----
        val footerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4f)
                bottomMargin = dp(4f)
            }
        }
        val authorPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(7f), dp(13f), dp(7f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#ECEFF5"))
                cornerRadius = dpF(20f)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8f) }
        }
        authorPill.addView(TextView(this).apply {
            text = "Crafted by  X: @maobao_ai"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#4B5160"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        })
        licensePill = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(13f), dp(7f), dp(13f), dp(7f))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dpF(20f)
                setStroke(dp(1f), Color.parseColor("#DCE0E8"))
            }
            setOnClickListener { showOpenSourceLicensesDialog() }
        }
        footerRow.addView(authorPill)
        footerRow.addView(licensePill)
        root.addView(footerRow)

        scroll.addView(root)
        setContentView(scroll)

        applyLocalization()
        applySelectedSkinUI(currentSkin)

        prefListener = CatSkinStore.registerListener(
            context = this,
            onSkinChanged = { newSkin -> runOnUiThread { applySelectedSkinUI(newSkin) } },
            onLanguageChanged = { runOnUiThread { applyLocalization() } }
        )

        if (intent?.getBooleanExtra(EXTRA_OPEN_ADD_PHRASE, false) == true) {
            window.decorView.post { showAddQuickPhraseDialog() }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADD_PHRASE, false) == true) {
            showAddQuickPhraseDialog()
        }
    }

    private fun styleRoundedDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dpF(20f)
            }
        )
    }

    private fun showAddQuickPhraseDialog() {
        val copy = AppStrings.current(this)
        val input = EditText(this).apply {
            hint = copy.clipAddPhraseHint
            minLines = 2
            maxLines = 5
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle(copy.clipAddPhrase.removePrefix("+ ").trim())
            .setView(input)
            .setPositiveButton(copy.keyConfirm) { _, _ ->
                val text = input.text?.toString()?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    ClipboardStore.getInstance(this).addQuickPhrase(text)
                    Toast.makeText(this, "${copy.tabPhrases} +1 ✓", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(copy.pick("取消", "取消", "Cancel"), null)
            .show()
        styleRoundedDialog(dlg)
    }

    override fun onDestroy() {
        super.onDestroy()
        prefListener?.let { CatSkinStore.unregisterListener(this, it) }
    }

    private fun applyLocalization() {
        val pref = CatSkinStore.getUiLanguage(this)
        val copy = AppStrings.current(this)
        langPill.text = "🌐 ${pref.badgeLabel}"
        titleText.text = copy.appTitle
        subtitleText.text = copy.appSubtitle
        chooseCatTitle.text = copy.chooseCatTitle
        chooseCatHint.text = copy.chooseCatHint
        step1Title.text = copy.step1Title
        step1Desc.text = copy.step1Desc
        step2Title.text = copy.step2Title
        step2Desc.text = copy.step2Desc
        playgroundTitle.text = copy.playgroundTitle
        normalInput.hint = copy.playgroundNormalHint
        pwdInput.hint = copy.playgroundPwdHint
        fuzzyRowTitle.text = copy.setFuzzyPinyin
        fuzzyRowSub.text = copy.lexiconFuzzyLabel
        lexiconRowTitle.text = copy.lexiconTitle
        lexiconManagePill.text = copy.pick("管理", "管理", "Manage")
        licensePill.text = copy.licenseButton
        for ((skin, pair) in skinCardMap) {
            pair.second.text = AppStrings.catName(skin, copy.lang)
        }
        refreshLexiconStats()
        refreshStatus()
    }

    private fun showOpenSourceLicensesDialog() {
        val copy = AppStrings.current(this)
        val noticesText = runCatching {
            assets.open("THIRD_PARTY_NOTICES.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse {
            "MaobaoCat (猫咪输入法)\nCopyright 2026-2027 Maobao AI (X: @maobao_ai)\nLicensed under the Apache License, Version 2.0.\n\nThird-Party Attributions: jieba (MIT), pypinyin (MIT), pinyin-data (MIT), phrase-pinyin-data (MIT), Unicode Unihan Database, AndroidX & Material Components (Apache-2.0)."
        }
        val scrollBox = ScrollView(this).apply {
            setPadding(dp(20f), dp(10f), dp(20f), dp(6f))
        }
        val tv = TextView(this).apply {
            text = noticesText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#373D4A"))
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        scrollBox.addView(tv)
        val dlg = AlertDialog.Builder(this)
            .setTitle(copy.licenseTitle)
            .setView(scrollBox)
            .setPositiveButton(copy.pick("关闭", "關閉", "Close"), null)
            .show()
        styleRoundedDialog(dlg)
    }

    private fun showFuzzyPinyinDialog() {
        val copy = AppStrings.current(this)
        val labels = arrayOf(
            copy.pick("平翘舌（z↔zh, c↔ch, s↔sh）", "平翹舌（z↔zh, c↔ch, s↔sh）", "Flat / Retroflex (z↔zh, c↔ch, s↔sh)"),
            copy.pick(
                "前后鼻音（an↔ang, en↔eng, in↔ing）",
                "前後鼻音（an↔ang, en↔eng, in↔ing）",
                "Front / Back Nasal (an↔ang, en↔eng, in↔ing)"
            ),
            copy.pick("鼻边音（n↔l）", "鼻邊音（n↔l）", "Nasal / Lateral (n↔l)"),
            copy.pick("唇齿音（f↔h）", "唇齒音（f↔h）", "Labiodental (f↔h)")
        )
        val flags = intArrayOf(
            CatSkinStore.FUZZY_FLAT_RETROFLEX,
            CatSkinStore.FUZZY_NASAL,
            CatSkinStore.FUZZY_N_L,
            CatSkinStore.FUZZY_F_H
        )
        var curMask = CatSkinStore.getFuzzyPinyinMask(this)
        val checked = BooleanArray(flags.size) { i -> (curMask and flags[i]) != 0 }

        val dlg = AlertDialog.Builder(this)
            .setTitle(copy.setFuzzyPinyin)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                curMask = if (isChecked) curMask or flags[which] else curMask and flags[which].inv()
            }
            .setPositiveButton(copy.keyConfirm) { _, _ ->
                CatSkinStore.setFuzzyPinyinMask(this, curMask)
                refreshLexiconStats()
            }
            .setNegativeButton(copy.pick("取消", "取消", "Cancel"), null)
            .show()
        styleRoundedDialog(dlg)
    }

    private fun showLexiconManageDialog() {
        val copy = AppStrings.current(this)
        val stats = lexiconEngine.userStore.getStats()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(4f))
        }

        // Crisp 3-pill stats row (zero awkward wrap!)
        val metricsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        fun addMetricPill(label: String, value: String) {
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6f), dp(7f), dp(6f), dp(7f))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F5F6FA"))
                    cornerRadius = dpF(10f)
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(3f), 0, dp(3f), 0)
                }
            }
            pill.addView(TextView(this).apply {
                text = value
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setTextColor(Color.parseColor("#16181D"))
            })
            pill.addView(TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTextColor(Color.parseColor("#868D9C"))
                setPadding(0, dp(1f), 0, 0)
            })
            metricsRow.addView(pill)
        }
        addMetricPill(copy.pick("内置词库", "內建詞庫", "Built-in"), if (copy.lang == UiLanguage.ZH_TW) "170,000+" else "85,000+")
        addMetricPill(copy.pick("自学习词", "已學習詞", "Learned"), stats.learnedCount.toString())
        addMetricPill(copy.pick("已导入词", "已匯入詞", "Imported"), stats.importedCount.toString())
        box.addView(metricsRow)

        // Flush-left single-line privacy note (no full-width parenthesis indent)
        box.addView(TextView(this).apply {
            text = copy.pick("纯本机离线存储 · 0 联网权限", "只存在這台手機 · 0 連網權限", "100% local offline · Zero network permission")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#868D9C"))
            setPadding(dp(4f), 0, 0, dp(12f))
        })

        var dialog: AlertDialog? = null
        fun addActionItem(title: String, sub: String, danger: Boolean = false, onClick: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14f), dp(12f), dp(12f), dp(12f))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (danger) "#FFF4F6" else "#F5F6FA"))
                    cornerRadius = dpF(12f)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8f) }
                setOnClickListener {
                    dialog?.dismiss()
                    onClick()
                }
            }
            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8f)
                }
            }
            textCol.addView(TextView(this).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setTextColor(Color.parseColor(if (danger) "#D94469" else "#16181D"))
            })
            textCol.addView(TextView(this).apply {
                text = sub
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(Color.parseColor("#7D8594"))
                setPadding(0, dp(2f), 0, 0)
                maxLines = 1
            })
            val chevron = TextView(this).apply {
                text = "›"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(Color.parseColor(if (danger) "#E58DA3" else "#B2B8C4"))
            }
            row.addView(textCol)
            row.addView(chevron)
            box.addView(row)
        }

        addActionItem(
            title = copy.lexiconImport,
            sub = copy.pick("支持 Rime .dict.yaml / .tsv / .txt，纯本地解析", "支援 Rime .dict.yaml / .tsv / .txt，全程離線解析", "Supports Rime .dict.yaml / .tsv / .txt locally")
        ) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            importDictLauncher.launch(intent)
        }

        addActionItem(
            title = copy.lexiconExport,
            sub = copy.pick("导出为本地 .tsv 文件，换机不丢失习惯词", "匯出成本機 .tsv 檔，換手機也能保留習慣用詞", "Export learned words as local .tsv backup")
        ) {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/plain"
                putExtra(Intent.EXTRA_TITLE, "catime-user-dict.tsv")
            }
            exportDictLauncher.launch(intent)
        }

        addActionItem(
            title = copy.lexiconClearLearned,
            sub = copy.pick("清除自学习词与搭配记忆，不影响内置词库", "清除已學習的詞與搭配記錄，不影響內建詞庫", "Erase learned words & bigrams, keeps built-in dict"),
            danger = true
        ) {
            confirmClearLearnedWords()
        }

        dialog = AlertDialog.Builder(this)
            .setTitle(copy.lexiconTitle)
            .setView(box)
            .setNegativeButton(copy.pick("关闭", "關閉", "Close"), null)
            .show()
        dialog?.let { styleRoundedDialog(it) }
    }

    private fun confirmClearLearnedWords() {
        val copy = AppStrings.current(this)
        val stats = lexiconEngine.userStore.getStats()
        val dlg = AlertDialog.Builder(this)
            .setTitle(copy.pick("确认清空学习词？", "確定清空已學習的詞？", "Reset Learned Words?"))
            .setMessage(
                copy.pick(
                    "将清除本机已自动学习的 ${stats.learnedCount} 个词条与 ${stats.bigramCount} 条搭配记忆，此操作不可撤销。",
                    "將清除這台手機已學習的 ${stats.learnedCount} 個詞與 ${stats.bigramCount} 筆搭配記錄，此操作無法復原。",
                    "This will permanently erase ${stats.learnedCount} learned words and ${stats.bigramCount} bigrams on this device."
                )
            )
            .setPositiveButton(copy.pick("确认清空", "確定清空", "Reset")) { _, _ ->
                lexiconEngine.clearLearnedUserDictionary()
                CatSkinStore.notifyLexiconChanged(this)
                Toast.makeText(this, copy.pick("已清空本地学习记录", "已清空本機學習記錄", "Learned words cleared"), Toast.LENGTH_SHORT).show()
                refreshLexiconStats()
            }
            .setNegativeButton(copy.pick("取消", "取消", "Cancel"), null)
            .show()
        styleRoundedDialog(dlg)
    }

    private fun refreshLexiconStats() {
        val copy = AppStrings.current(this)
        val mask = CatSkinStore.getFuzzyPinyinMask(this)
        val activeGroups = Integer.bitCount(mask)
        fuzzyTogglePill.text = when {
            activeGroups == 0 -> copy.stateOff
            activeGroups == 4 -> copy.stateOn
            else -> copy.pick("已开 ${activeGroups} 项", "已開 ${activeGroups} 項", "$activeGroups/4 On")
        }
        fuzzyTogglePill.setTextColor(if (activeGroups > 0) Color.WHITE else Color.parseColor("#6B7280"))
        fuzzyTogglePill.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (activeGroups > 0) "#E5587B" else "#F1F3F7"))
            cornerRadius = dpF(14f)
        }
        val stats = lexiconEngine.userStore.getStats()
        val extra = if (stats.importedCount > 0) {
            copy.pick(" · 已导入 ", " · 已匯入 ", " · Imported ") + stats.importedCount
        } else {
            ""
        }
        lexiconStatsText.text = copy.pick(
            "内置 85,000+ 词 · 已自动学习 ${stats.learnedCount} 词$extra",
            "內建 170,000+ 注音詞 · 已自動學習 ${stats.learnedCount} 詞$extra",
            "85,000+ built-in · Learned ${stats.learnedCount}$extra"
        )
    }

    private fun applySelectedSkinUI(selected: CatSkin) {
        heroCat.skin = selected
        for ((skin, pair) in skinCardMap) {
            val (tile, label) = pair
            val isSel = (skin == selected)
            tile.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isSel) "#FFF2F6" else "#F7F8FB"))
                cornerRadius = dpF(12f)
                if (isSel) {
                    setStroke(dp(1.8f), Color.parseColor("#E5587B"))
                } else {
                    setStroke(dp(1f), Color.parseColor("#ECEFF5"))
                }
            }
            label.setTextColor(Color.parseColor(if (isSel) "#D94469" else "#4C5260"))
            label.typeface = Typeface.create(Typeface.SANS_SERIF, if (isSel) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun makeCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dpF(18f)
                setStroke(dp(1f), Color.parseColor("#EBEEF4"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12f) }
        }
    }

    private data class StepRowViews(
        val row: LinearLayout,
        val circle: TextView,
        val title: TextView,
        val desc: TextView,
        val cta: TextView
    )

    private fun makeStepRow(
        number: String,
        ctaPrimary: Boolean,
        onClick: () -> Unit
    ): StepRowViews {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(13f), dp(16f), dp(13f))
            setOnClickListener { onClick() }
        }

        val circle = TextView(this).apply {
            text = number
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#16181D"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#F0F2F6"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(26f), dp(26f)).apply {
                marginEnd = dp(12f)
            }
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tvTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.parseColor("#16181D"))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tvDesc = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#868D9C"))
            setPadding(0, dp(2f), 0, 0)
        }
        textCol.addView(tvTitle)
        textCol.addView(tvDesc)

        val cta = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            setTextColor(if (ctaPrimary) Color.WHITE else Color.parseColor("#16181D"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (ctaPrimary) "#E5587B" else "#F1F3F7"))
                cornerRadius = dpF(16f)
            }
        }

        row.addView(circle)
        row.addView(textCol)
        row.addView(cta)
        return StepRowViews(row, circle, tvTitle, tvDesc, cta)
    }

    override fun onResume() {
        super.onResume()
        applyLocalization()
        applySelectedSkinUI(CatSkinStore.getSkin(this))
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            refreshStatus()
            window.decorView.postDelayed({
                if (!isFinishing && !isDestroyed) refreshStatus()
            }, 250L)
        }
    }

    private fun refreshStatus() {
        val copy = AppStrings.current(this)
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = runCatching {
            imm.enabledInputMethodList.any { it.packageName == packageName }
        }.getOrDefault(false)
        val defaultIme = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull() ?: ""
        val selected = enabled && defaultIme.contains(packageName)

        if (enabled) {
            step1Circle.text = "✓"
            step1Circle.setTextColor(Color.WHITE)
            step1Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1E9E63"))
            }
            step1Action.text = copy.step1CtaDone
            step1Action.setTextColor(Color.parseColor("#1E9E63"))
            step1Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#E8F7EF"))
                cornerRadius = dpF(16f)
            }
        } else {
            step1Circle.text = "1"
            step1Circle.setTextColor(Color.parseColor("#D94469"))
            step1Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FCEBF0"))
            }
            step1Action.text = copy.step1CtaTodo
            step1Action.setTextColor(Color.WHITE)
            step1Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#E5587B"))
                cornerRadius = dpF(16f)
            }
        }

        if (!enabled) {
            // Disabled & grayed out until Step 1 is enabled
            step2Row.isEnabled = false
            step2Row.isClickable = false
            step2Row.alpha = 0.55f
            step2Circle.text = "2"
            step2Circle.setTextColor(Color.parseColor("#A6AEBC"))
            step2Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#F1F3F7"))
            }
            step2Action.text = copy.step2CtaTodo
            step2Action.setTextColor(Color.parseColor("#A0A7B5"))
            step2Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#ECEFF4"))
                cornerRadius = dpF(16f)
            }
        } else if (selected) {
            step2Row.isEnabled = true
            step2Row.isClickable = true
            step2Row.alpha = 1.0f
            step2Circle.text = "✓"
            step2Circle.setTextColor(Color.WHITE)
            step2Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1E9E63"))
            }
            step2Action.text = copy.step2CtaDone
            step2Action.setTextColor(Color.parseColor("#1E9E63"))
            step2Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#E8F7EF"))
                cornerRadius = dpF(16f)
            }
        } else {
            // Step 1 enabled -> unlock Step 2 and highlight in primary red
            step2Row.isEnabled = true
            step2Row.isClickable = true
            step2Row.alpha = 1.0f
            step2Circle.text = "2"
            step2Circle.setTextColor(Color.parseColor("#D94469"))
            step2Circle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FCEBF0"))
            }
            step2Action.text = copy.step2CtaTodo
            step2Action.setTextColor(Color.WHITE)
            step2Action.background = GradientDrawable().apply {
                setColor(Color.parseColor("#E5587B"))
                cornerRadius = dpF(16f)
            }
        }

        val (dotHex, pillBgHex, textHex, label) = when {
            selected -> arrayOf("#1E9E63", "#E8F7EF", "#157A4B", copy.statusReady)
            enabled -> arrayOf("#E68A00", "#FFF5E5", "#A66300", copy.statusEnabled)
            else -> arrayOf("#E5587B", "#FCEBF0", "#C43B5E", copy.statusDisabled)
        }
        statusDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(dotHex))
        }
        statusPill.background = GradientDrawable().apply {
            setColor(Color.parseColor(pillBgHex))
            cornerRadius = dpF(20f)
        }
        statusText.setTextColor(Color.parseColor(textHex))
        statusText.text = label
    }
}
