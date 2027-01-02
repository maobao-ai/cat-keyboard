package com.catime.ime

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.catime.audio.CatSoundEngine
import com.catime.cat.CatSkinStore
import com.catime.cat.KeyboardLayoutMode
import com.catime.clipboard.ClipboardStore
import com.catime.pinyin.Candidate
import com.catime.pinyin.OfflinePinyinEngine
import com.catime.zhuyin.ZhuyinEngine
import com.catime.zhuyin.ZhuyinSymbols

/**
 * Android System InputMethodService for CatIME.
 * Supports Pinyin 9-Grid (T9 + left syllable filter), Pinyin 26-Key (uppercase display), English 26-Key
 * and Zhuyin (Traditional Chinese, Dachen arrangement).
 */
class CatInputMethodService : InputMethodService() {

    private data class SelectedStep(
        val text: String,
        val consumedRaw: String,
        val reading: String = ""
    )

    private lateinit var pinyinEngine: OfflinePinyinEngine
    private lateinit var zhuyinEngine: ZhuyinEngine
    private lateinit var soundEngine: CatSoundEngine
    private lateinit var clipboardStore: ClipboardStore
    private var clipboardManager: ClipboardManager? = null
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var lastClipTimestampMs: Long = -1L
    private var lastClipHash: Int = 0
    private var recentClipText: String? = null
    private var recentClipCapturedAtMs: Long = 0L

    private var container: CatKeyboardContainer? = null
    private var skinPrefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private val composingBuffer = StringBuilder()
    private val selectedSteps = ArrayList<SelectedStep>()
    private var pinnedT9Syllable: String? = null
    private var currentCandidates: List<Candidate> = emptyList()
    private var defaultActionLabel: String = "发送"
    private var currentImeAction: Int = EditorInfo.IME_ACTION_UNSPECIFIED
    private var isPasswordField: Boolean = false

    // Host InputConnection composing synchronization state (prevents async ghost pinyin on cursor)
    private var hostHasActiveComposing: Boolean = false
    private var lastSentComposingText: String = ""
    private var lastHostEditUptimeMs: Long = 0L

    private val t9PunctCycle = listOf("，", "。", "？", "！", "@", ".")
    private var t9PunctIndex = 0
    private var lastT9PunctTapMs = 0L
    private var lastEnglishSpaceMs = 0L

    // Composing text before the last Zhuyin key, restored when that key turns out to be a long press
    private var rawBeforeLastZhuyinKey: String? = null

    private fun hasActiveComposing(): Boolean = composingBuffer.isNotEmpty() || selectedSteps.isNotEmpty()

    private fun selectedPrefixText(): String =
        if (selectedSteps.isEmpty()) "" else selectedSteps.joinToString("") { it.text }

    override fun onCreate() {
        super.onCreate()
        pinyinEngine = OfflinePinyinEngine(this)
        zhuyinEngine = ZhuyinEngine(this)
        soundEngine = CatSoundEngine(this)
        clipboardStore = ClipboardStore.getInstance(this)
        Thread { pinyinEngine.ensureLoaded() }.start()
        setupClipboardMonitor()
        skinPrefListener = CatSkinStore.registerListener(
            context = this,
            onSkinChanged = { newSkin -> container?.setCatSkin(newSkin) },
            onLanguageChanged = {
                container?.refreshLocalization()
                refreshActionLabelForCurrentCopy()
            },
            onFuzzyChanged = { mask ->
                pinyinEngine.fuzzyPinyinMask = mask
                if (hasActiveComposing()) refreshCandidates()
            },
            onLexiconChanged = {
                Thread { pinyinEngine.reloadUserLexicon() }.start()
                zhuyinEngine.reloadUserLexicon()
            }
        )
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    private fun setupClipboardMonitor() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboardManager = cm
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            captureSystemClipboard(fromListener = true)
        }
        clipListener = listener
        runCatching { cm.addPrimaryClipChangedListener(listener) }
    }

    private fun captureSystemClipboard(fromListener: Boolean) {
        if (isPasswordField || !CatSkinStore.isClipboardEnabled(this)) return
        val cm = clipboardManager ?: return
        runCatching {
            val desc = cm.primaryClipDescription ?: return
            // Avoid redundant getPrimaryClip() reads on Android 12+ unless timestamp actually advanced
            val ts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) desc.timestamp else 0L
            if (!fromListener && ts > 0L && ts == lastClipTimestampMs) return

            // Privacy guardrail: skip Android 13+ sensitive/password manager copies
            val extras = desc.extras
            val isSensitive = extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true ||
                extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
            if (isSensitive) {
                if (ts > 0L) lastClipTimestampMs = ts
                return
            }

            if (!cm.hasPrimaryClip()) return
            val clip = cm.primaryClip ?: return
            if (clip.itemCount <= 0) return
            val raw = clip.getItemAt(0).coerceToText(this)?.toString()?.trim() ?: return
            if (raw.isEmpty()) return

            if (ts > 0L) lastClipTimestampMs = ts
            val hash = raw.hashCode()
            if (!fromListener && hash == lastClipHash) return
            lastClipHash = hash

            clipboardStore.addClip(raw)
            recentClipText = raw
            recentClipCapturedAtMs = System.currentTimeMillis()
            container?.onClipboardUpdated(raw)
        }
    }

    override fun onCreateInputView(): View {
        val root = CatKeyboardContainer(this, soundEngine, clipboardStore)
        root.callbacks = object : CatKeyboardContainer.HostCallbacks {
            override fun onKeyPressed(key: KeySpec) = handleKey(key)
            override fun onKeyLongPressed(key: KeySpec) = handleKeyLongPress(key)
            override fun onCandidateSelected(candidate: Candidate) = commitCandidate(candidate)
            override fun onCandidateLongPressed(candidate: Candidate): Boolean = handleCandidateLongPress(candidate)
            override fun onUndoSelectedStepRequested() = undoLastSelectedStep()
            override fun onDirectTextInsert(text: String) {
                commitBestComposingIfNeeded()
                commitHostText(currentInputConnection, text)
            }
            override fun onLayoutModeChanged(mode: KeyboardLayoutMode) {
                if (mode == KeyboardLayoutMode.ZHUYIN) zhuyinEngine.preload()
                resetComposing(clearTextInHost = true)
            }
            override fun onSwitchImeRequested() {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
            override fun onHideKeyboardRequested() {
                requestHideSelf(0)
            }
            override fun onOpenSettingsRequested() {
                val intent = Intent(this@CatInputMethodService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
            override fun onOpenAddPhraseRequested() {
                val intent = Intent(this@CatInputMethodService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(MainActivity.EXTRA_OPEN_ADD_PHRASE, true)
                }
                startActivity(intent)
            }
            override fun onSyncClipboardRequested() {
                captureSystemClipboard(fromListener = false)
            }
            override fun onRecentCopyDismissed() {
                recentClipText = null
            }
            override fun onThemeChanged(isDark: Boolean, backgroundColor: Int) {
                syncSystemNavBar(isDark, backgroundColor)
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            root.setBottomSystemInset(navBottom)
            insets
        }

        syncSystemNavBar(root.isDarkTheme(), root.getCurrentThemeBackground())

        container = root
        return root
    }

    private fun syncSystemNavBar(isDark: Boolean, bgColor: Int) {
        window?.window?.let { win ->
            win.navigationBarColor = bgColor
            WindowInsetsControllerCompat(win, win.decorView).isAppearanceLightNavigationBars = !isDark
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        lastT9PunctTapMs = 0L
        lastEnglishSpaceMs = 0L
        // Starting a new input session: clear local composing state without deleting text in new editor
        clearComposingInternal(finishInHost = false, clearTextInHost = false)
        container?.refreshLocalization()
        applyEditorInfo(info)
        container?.setCatSkin(CatSkinStore.getSkin(this))
        container?.let { syncSystemNavBar(it.isDarkTheme(), it.getCurrentThemeBackground()) }
        captureSystemClipboard(fromListener = false)
        // Show 60-second recent-copy quick paste pill when returning to a non-password field
        val recent = recentClipText
        if (!isPasswordField && recent != null && (System.currentTimeMillis() - recentClipCapturedAtMs) <= 60_000L) {
            container?.showRecentCopySuggestion(recent)
        } else {
            container?.dismissRecentCopySuggestion()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        container?.applyConfiguration(newConfig)
        refreshActionLabelForCurrentCopy()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!hasActiveComposing()) return

        val elapsed = SystemClock.uptimeMillis() - lastHostEditUptimeMs
        if (elapsed < 160L) return

        val noComposingInHost = (candidatesStart == -1 && candidatesEnd == -1)
        val selectionRangeActive = (newSelStart != newSelEnd)
        val cursorLeftComposing = (candidatesStart >= 0 && candidatesEnd >= candidatesStart) &&
            (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        // Host Undo / field clear: composing span vanished AND either cursor jumped backward or quiet window passed
        val externalClearOrUndo = noComposingInHost && (newSelStart < oldSelStart || elapsed >= 360L)

        if (selectionRangeActive || cursorLeftComposing || externalClearOrUndo) {
            // Host app moved cursor, cleared text, or triggered external Undo:
            // ALWAYS finish composing in host if still open so raw pinyin never remains stuck on cursor.
            clearComposingInternal(finishInHost = !noComposingInHost, clearTextInHost = false)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && isInputViewShown && container?.handleBackPressed() == true) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        isPasswordField = false
        container?.onHideCleanup()
        // Finish any open composing span cleanly when keyboard closes
        clearComposingInternal(finishInHost = hostHasActiveComposing, clearTextInHost = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        clipListener?.let { l -> runCatching { clipboardManager?.removePrimaryClipChangedListener(l) } }
        skinPrefListener?.let { CatSkinStore.unregisterListener(this, it) }
        soundEngine.release()
        zhuyinEngine.release()
    }

    private fun setHostComposing(ic: InputConnection?, text: String) {
        ic ?: return
        lastHostEditUptimeMs = SystemClock.uptimeMillis()
        ic.beginBatchEdit()
        if (text.isEmpty()) {
            if (hostHasActiveComposing) {
                ic.commitText("", 1)
                ic.finishComposingText()
            }
            hostHasActiveComposing = false
            lastSentComposingText = ""
        } else {
            ic.setComposingText(text, 1)
            hostHasActiveComposing = true
            lastSentComposingText = text
        }
        ic.endBatchEdit()
    }

    private fun commitHostText(ic: InputConnection?, text: String) {
        ic ?: return
        lastHostEditUptimeMs = SystemClock.uptimeMillis()
        ic.beginBatchEdit()
        ic.commitText(text, 1)
        ic.finishComposingText()
        ic.endBatchEdit()
        hostHasActiveComposing = false
        lastSentComposingText = ""
    }

    private fun applyEditorInfo(info: EditorInfo?) {
        val root = container ?: return
        val inputType = info?.inputType ?: InputType.TYPE_CLASS_TEXT
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val cls = inputType and InputType.TYPE_MASK_CLASS

        isPasswordField = (cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)

        val preferAsciiEnglish = cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_URI ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            )

        root.setFieldContext(isPassword = isPasswordField, preferAsciiEnglish = preferAsciiEnglish)
        if (CatSkinStore.getPreferredChineseLayout(this) == KeyboardLayoutMode.ZHUYIN) zhuyinEngine.preload()

        val isNumericOrDateTime = (cls == InputType.TYPE_CLASS_NUMBER ||
            cls == InputType.TYPE_CLASS_PHONE ||
            cls == InputType.TYPE_CLASS_DATETIME)
        if (isNumericOrDateTime) {
            root.keyboardView.setSymbolsMode(true, forceAscii = true)
        } else {
            root.keyboardView.setSymbolsMode(false)
        }

        val imeOptions = info?.imeOptions ?: 0
        currentImeAction = imeOptions and EditorInfo.IME_MASK_ACTION
        refreshActionLabelForCurrentCopy()
    }

    private fun refreshActionLabelForCurrentCopy() {
        val copy = AppStrings.current(this)
        defaultActionLabel = when (currentImeAction) {
            EditorInfo.IME_ACTION_SEND -> copy.keySend
            EditorInfo.IME_ACTION_SEARCH -> copy.keySearch
            EditorInfo.IME_ACTION_GO -> copy.keyGo
            EditorInfo.IME_ACTION_NEXT -> copy.keyNext
            EditorInfo.IME_ACTION_DONE -> copy.keyDone
            else -> copy.keySend
        }
        updateActionButtonLabel()
    }

    private fun updateActionButtonLabel() {
        val kb = container?.keyboardView ?: return
        val copy = AppStrings.current(this)
        val label = if (hasActiveComposing()) {
            if (kb.getLayoutMode() == KeyboardLayoutMode.PINYIN_26) copy.keyConfirm else copy.keyConfirm
        } else {
            defaultActionLabel
        }
        kb.setActionLabel(label)
        kb.setActionIcon(
            if (hasActiveComposing()) {
                ActionIcon.ENTER
            } else {
                when (currentImeAction) {
                    EditorInfo.IME_ACTION_SEND -> ActionIcon.SEND
                    EditorInfo.IME_ACTION_SEARCH -> ActionIcon.SEARCH
                    EditorInfo.IME_ACTION_GO -> ActionIcon.GO
                    EditorInfo.IME_ACTION_NEXT -> ActionIcon.NEXT
                    EditorInfo.IME_ACTION_DONE -> ActionIcon.DONE
                    else -> ActionIcon.ENTER
                }
            }
        )
    }

    private fun undoLastSelectedStep() {
        if (selectedSteps.isEmpty()) return
        val popped = selectedSteps.removeAt(selectedSteps.lastIndex)
        composingBuffer.insert(0, popped.consumedRaw)
        pinnedT9Syllable = null
        refreshCandidates()
    }

    private fun handleCandidateLongPress(candidate: Candidate): Boolean {
        if (candidate.isEmoji) return false
        if (candidate.reading.isNotEmpty()) {
            zhuyinEngine.removeUserWord(candidate.text)
        } else {
            pinyinEngine.removeUserWord(candidate.text)
        }
        val message = if (AppStrings.current(this).lang == UiLanguage.ZH_TW) "已重設詞頻" else "已重置词频"
        Toast.makeText(this, "$message: ${candidate.text}", Toast.LENGTH_SHORT).show()
        refreshCandidates()
        return true
    }

    /** The tap of [key] was already handled on touch down: take it back and type the alternate instead. */
    private fun handleKeyLongPress(key: KeySpec) {
        val ic = currentInputConnection ?: return
        val rawBefore = rawBeforeLastZhuyinKey
        if (key.code == KeyCode.ZHUYIN && rawBefore != null) {
            composingBuffer.clear()
            composingBuffer.append(rawBefore)
            refreshCandidates()
            commitBestComposingIfNeeded()
        } else if (ic.getTextBeforeCursor(key.value.length, 0)?.toString() == key.value) {
            ic.deleteSurroundingText(key.value.length, 0)
        }
        rawBeforeLastZhuyinKey = null
        commitHostText(ic, key.longPressValue)
    }

    private fun handleKey(key: KeySpec) {
        val ic = currentInputConnection ?: return
        val root = container ?: return
        val kb = root.keyboardView
        val mode = kb.getLayoutMode()

        when (key.code) {
            KeyCode.CHAR -> {
                val ch = key.value
                val isAsciiLetter = ch.length == 1 && ch[0].lowercaseChar() in 'a'..'z'
                if (mode == KeyboardLayoutMode.PINYIN_26 && !kb.isSymbols() && !isPasswordField && isAsciiLetter) {
                    composingBuffer.append(ch.lowercase())
                    refreshCandidates()
                } else {
                    // Chinese punctuation typed while composing commits top Chinese candidate first!
                    commitBestComposingIfNeeded()
                    commitHostText(ic, ch)
                    if (kb.isShift() && mode == KeyboardLayoutMode.ENGLISH_26) {
                        kb.setShift(false)
                    }
                }
            }

            KeyCode.ZHUYIN -> {
                val symbol = key.value[0]
                if (ZhuyinSymbols.isTone(symbol) && composingBuffer.isEmpty()) {
                    // A tone mark with nothing to modify is typed as is
                    rawBeforeLastZhuyinKey = null
                    commitBestComposingIfNeeded()
                    commitHostText(ic, key.value)
                } else {
                    val before = composingBuffer.toString()
                    rawBeforeLastZhuyinKey = before
                    composingBuffer.clear()
                    composingBuffer.append(ZhuyinSymbols.append(before, symbol))
                    refreshCandidates()
                }
            }

            KeyCode.T9_DIGIT -> {
                val digit = key.value
                if (digit.length == 1 && digit[0] in '2'..'9' && !isPasswordField) {
                    composingBuffer.append(digit)
                    pinnedT9Syllable = null
                    refreshCandidates()
                }
            }

            KeyCode.T9_SYLLABLE -> {
                val syl = key.value
                if (composingBuffer.isNotEmpty() && syl.isNotEmpty()) {
                    pinnedT9Syllable = if (pinnedT9Syllable.equals(syl, ignoreCase = true)) null else syl
                    refreshCandidates()
                }
            }

            KeyCode.T9_PUNCT -> {
                commitBestComposingIfNeeded()
                val now = System.currentTimeMillis()
                val prevPunct = t9PunctCycle[t9PunctIndex]
                val before = ic.getTextBeforeCursor(prevPunct.length, 0)?.toString()
                if (now - lastT9PunctTapMs < 650L && before == prevPunct) {
                    // Multi-tap cycling on T9 '1' key: ， -> 。 -> ？ -> ！ -> @ -> .
                    t9PunctIndex = (t9PunctIndex + 1) % t9PunctCycle.size
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(prevPunct.length, 0)
                    ic.commitText(t9PunctCycle[t9PunctIndex], 1)
                    ic.endBatchEdit()
                } else {
                    t9PunctIndex = 0
                    commitHostText(ic, t9PunctCycle[0])
                }
                lastT9PunctTapMs = now
            }

            KeyCode.CLEAR_COMPOSING -> {
                resetComposing(clearTextInHost = true)
            }

            KeyCode.COMMA -> {
                // Mainstream Chinese IME habit: typing comma while composing commits top Chinese candidate + ，!
                commitBestComposingIfNeeded()
                commitHostText(ic, key.value)
            }

            KeyCode.BACKSPACE -> {
                if (composingBuffer.isNotEmpty()) {
                    composingBuffer.deleteCharAt(composingBuffer.length - 1)
                    pinnedT9Syllable = null
                    if (composingBuffer.isEmpty() && selectedSteps.isNotEmpty()) {
                        // Pop the last selected prefix step back to raw pinyin so user can re-pick!
                        val popped = selectedSteps.removeAt(selectedSteps.lastIndex)
                        composingBuffer.append(popped.consumedRaw)
                    }
                    refreshCandidates()
                } else if (selectedSteps.isNotEmpty()) {
                    undoLastSelectedStep()
                } else {
                    // Safety net: ensure no residual composing span blocks deleteSurroundingText
                    if (hostHasActiveComposing) {
                        ic.finishComposingText()
                        hostHasActiveComposing = false
                        lastSentComposingText = ""
                    }
                    val selected = ic.getSelectedText(0)
                    if (!selected.isNullOrEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        deleteOneGraphemeBeforeCursor(ic)
                    }
                }
            }

            KeyCode.SPACE -> {
                if (hasActiveComposing()) {
                    if (currentCandidates.isNotEmpty()) {
                        commitCandidate(currentCandidates[0])
                    } else {
                        commitRawComposing()
                    }
                } else if (mode == KeyboardLayoutMode.ENGLISH_26 && !isPasswordField) {
                    // Classic English typing ergonomics: double-tap space within 420ms -> ". "
                    val now = System.currentTimeMillis()
                    val before = ic.getTextBeforeCursor(2, 0)
                    if (now - lastEnglishSpaceMs < 420L &&
                        before != null && before.length == 2 &&
                        before[1] == ' ' && before[0].isLetterOrDigit()
                    ) {
                        ic.beginBatchEdit()
                        ic.deleteSurroundingText(1, 0)
                        ic.commitText(". ", 1)
                        ic.endBatchEdit()
                        lastEnglishSpaceMs = 0L
                    } else {
                        ic.commitText(" ", 1)
                        lastEnglishSpaceMs = now
                    }
                } else {
                    ic.commitText(" ", 1)
                }
            }

            KeyCode.SHIFT -> {
                if (mode == KeyboardLayoutMode.ENGLISH_26) {
                    kb.setShift(!kb.isShift())
                }
            }

            KeyCode.MODE_SYMBOLS -> {
                commitBestComposingIfNeeded()
                kb.setSymbolsMode(!kb.isSymbols())
            }

            KeyCode.LANG_TOGGLE -> {
                if (!isPasswordField) {
                    commitBestComposingIfNeeded()
                    val nextMode = if (mode.isChinese) {
                        KeyboardLayoutMode.ENGLISH_26
                    } else {
                        CatSkinStore.getPreferredChineseLayout(this)
                    }
                    root.applyLayoutMode(nextMode, persist = true)
                }
            }

            KeyCode.ACTION -> {
                if (hasActiveComposing()) {
                    // Mainstream Chinese IME habit:
                    // - In 26-Key Pinyin: Enter commits raw English letters (mixed CN/EN without switching mode!)
                    // - In T9 9-Grid: Enter commits top Chinese candidate (raw digits are not useful)
                    if (mode == KeyboardLayoutMode.PINYIN_26) {
                        commitRawComposing()
                    } else if (currentCandidates.isNotEmpty()) {
                        commitCandidate(currentCandidates[0])
                    } else {
                        commitRawComposing()
                    }
                } else {
                    val performed = when (currentImeAction) {
                        EditorInfo.IME_ACTION_SEND,
                        EditorInfo.IME_ACTION_SEARCH,
                        EditorInfo.IME_ACTION_GO,
                        EditorInfo.IME_ACTION_NEXT,
                        EditorInfo.IME_ACTION_DONE -> ic.performEditorAction(currentImeAction)
                        else -> false
                    }
                    if (!performed) {
                        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                    }
                }
            }
        }
    }

    private fun refreshCandidates() {
        val raw = composingBuffer.toString()
        val ic = currentInputConnection
        val root = container ?: return
        val mode = root.keyboardView.getLayoutMode()

        if (raw.isEmpty() && selectedSteps.isEmpty()) {
            clearComposingInternal(finishInHost = true, clearTextInHost = true)
            return
        }

        val prefix = selectedPrefixText()
        if (mode == KeyboardLayoutMode.PINYIN_9) {
            val t9Res = pinyinEngine.queryT9(raw, pinnedT9Syllable, maxCount = 180)
            currentCandidates = t9Res.candidates
            val hostPreview = prefix + t9Res.displayPinyin
            setHostComposing(ic, hostPreview)
            root.updateCandidates(
                selectedPrefix = prefix,
                composingPinyin = t9Res.displayPinyin,
                candidates = currentCandidates
            )
            root.keyboardView.setT9State(true, t9Res.matchedSyllables, pinnedT9Syllable)
        } else if (mode == KeyboardLayoutMode.ZHUYIN) {
            currentCandidates = zhuyinEngine.query(raw)
            setHostComposing(ic, prefix + raw)
            root.updateCandidates(selectedPrefix = prefix, composingPinyin = raw, candidates = currentCandidates)
            root.keyboardView.setComposingActive(true)
        } else {
            currentCandidates = pinyinEngine.query(raw, maxCount = 180)
            val displayPinyin = pinyinEngine.formatComposing(raw)
            val hostPreview = prefix + displayPinyin
            setHostComposing(ic, hostPreview)
            root.updateCandidates(
                selectedPrefix = prefix,
                composingPinyin = displayPinyin,
                candidates = currentCandidates
            )
            root.keyboardView.setComposingActive(true)
        }
        updateActionButtonLabel()
    }

    private fun commitCandidate(candidate: Candidate) {
        val ic = currentInputConnection ?: return
        if (composingBuffer.isEmpty()) {
            val fullText = selectedPrefixText() + candidate.text
            commitHostText(ic, fullText)
            clearComposingInternal(finishInHost = false, clearTextInHost = false)
            return
        }
        val mode = container?.keyboardView?.getLayoutMode()
        val consumed = candidate.consumedLen.coerceIn(1, composingBuffer.length)
        val consumedRaw = composingBuffer.substring(0, consumed)

        if (consumed >= composingBuffer.length) {
            // All remaining syllables consumed -> commit entire accumulated sentence atomically!
            val finalWords = ArrayList<String>(selectedSteps.size + 1)
            val fullRawPinyin = StringBuilder()
            for (step in selectedSteps) {
                finalWords.add(step.text)
                fullRawPinyin.append(step.consumedRaw)
            }
            finalWords.add(candidate.text)
            fullRawPinyin.append(consumedRaw)

            val finalSentence = finalWords.joinToString("")
            commitHostText(ic, finalSentence)
            if (mode == KeyboardLayoutMode.ZHUYIN) {
                learnZhuyin(candidate)
            } else if (!candidate.isEmoji) {
                pinyinEngine.recordSelection(
                    word = candidate.text,
                    fullSentence = finalSentence,
                    fullPinyin = fullRawPinyin.toString(),
                    wordsInSentence = finalWords
                )
            }
            clearComposingInternal(finishInHost = false, clearTextInHost = false)
        } else {
            // Partial prefix selection: push to selectedSteps stack (supports Backspace undo & full-sentence learning!)
            selectedSteps.add(SelectedStep(candidate.text, consumedRaw, candidate.reading))
            composingBuffer.delete(0, consumed)
            // Trim leading separator apostrophe if left behind
            while (composingBuffer.isNotEmpty() && composingBuffer[0] == '\'') {
                composingBuffer.deleteCharAt(0)
            }
            if (mode == KeyboardLayoutMode.PINYIN_9) pinnedT9Syllable = null
            refreshCandidates()
        }
    }

    private fun learnZhuyin(last: Candidate) {
        if (last.isEmoji) return
        zhuyinEngine.recordSelection(selectedSteps.map { it.text to it.reading } + (last.text to last.reading))
    }

    private fun commitBestComposingIfNeeded() {
        if (!hasActiveComposing()) return
        val prefix = selectedPrefixText()
        val bestRest = if (currentCandidates.isNotEmpty()) {
            currentCandidates[0].text
        } else {
            composingBuffer.toString().replace("'", "")
        }
        val finalText = prefix + bestRest
        commitHostText(currentInputConnection, finalText)
        if (container?.keyboardView?.getLayoutMode() == KeyboardLayoutMode.ZHUYIN) {
            currentCandidates.firstOrNull()?.let { learnZhuyin(it) }
        } else if (currentCandidates.isNotEmpty() && !currentCandidates[0].isEmoji) {
            val rawAll = selectedSteps.joinToString("") { it.consumedRaw } + composingBuffer.toString()
            pinyinEngine.recordSelection(
                word = currentCandidates[0].text,
                fullSentence = finalText,
                fullPinyin = rawAll,
                wordsInSentence = selectedSteps.map { it.text } + currentCandidates[0].text
            )
        }
        clearComposingInternal(finishInHost = false, clearTextInHost = false)
    }

    private fun commitRawComposing() {
        if (!hasActiveComposing()) return
        val rawText = selectedPrefixText() + composingBuffer.toString().replace("'", "")
        commitHostText(currentInputConnection, rawText)
        clearComposingInternal(finishInHost = false, clearTextInHost = false)
    }

    private fun clearComposingInternal(finishInHost: Boolean, clearTextInHost: Boolean) {
        composingBuffer.clear()
        selectedSteps.clear()
        pinnedT9Syllable = null
        currentCandidates = emptyList()
        val ic = currentInputConnection
        if (ic != null) {
            if (clearTextInHost) {
                setHostComposing(ic, "")
            } else if (finishInHost) {
                lastHostEditUptimeMs = SystemClock.uptimeMillis()
                ic.finishComposingText()
                hostHasActiveComposing = false
                lastSentComposingText = ""
            } else {
                hostHasActiveComposing = false
                lastSentComposingText = ""
            }
        } else {
            hostHasActiveComposing = false
            lastSentComposingText = ""
        }
        container?.updateCandidates("", "", emptyList())
        container?.keyboardView?.setT9State(false, emptyList(), null)
        container?.keyboardView?.setComposingActive(false)
        updateActionButtonLabel()
    }

    private fun deleteOneGraphemeBeforeCursor(ic: InputConnection) {
        val before = ic.getTextBeforeCursor(12, 0)
        if (before.isNullOrEmpty()) {
            ic.deleteSurroundingText(1, 0)
            return
        }
        var idx = before.length
        var deleteCount = 0

        fun stepBackCodePoint(): Int {
            if (idx <= 0) return -1
            val low = before[idx - 1]
            if (Character.isLowSurrogate(low) && idx >= 2 && Character.isHighSurrogate(before[idx - 2])) {
                val cp = Character.toCodePoint(before[idx - 2], low)
                idx -= 2
                deleteCount += 2
                return cp
            }
            idx -= 1
            deleteCount += 1
            return low.code
        }

        var cp = stepBackCodePoint()
        if (cp == 0x20E3) {
            cp = stepBackCodePoint()
            if (cp == 0xFE0F) {
                stepBackCodePoint()
            }
        } else {
            while (cp == 0xFE0F || cp == 0xFE0E || cp in 0x1F3FB..0x1F3FF) {
                cp = stepBackCodePoint()
            }
            if (cp in 0x1F1E6..0x1F1FF && idx >= 2) {
                val prevLow = before[idx - 1]
                val prevHigh = before[idx - 2]
                if (Character.isLowSurrogate(prevLow) && Character.isHighSurrogate(prevHigh)) {
                    val prevCp = Character.toCodePoint(prevHigh, prevLow)
                    if (prevCp in 0x1F1E6..0x1F1FF) {
                        stepBackCodePoint()
                    }
                }
            }
            while (idx > 0 && before[idx - 1].code == 0x200D) {
                stepBackCodePoint()
                var nextCp = stepBackCodePoint()
                while (nextCp == 0xFE0F || nextCp == 0xFE0E || nextCp in 0x1F3FB..0x1F3FF) {
                    nextCp = stepBackCodePoint()
                }
            }
        }

        ic.deleteSurroundingText(deleteCount.coerceAtLeast(1), 0)
    }

    private fun resetComposing(clearTextInHost: Boolean = true) {
        clearComposingInternal(finishInHost = true, clearTextInHost = clearTextInHost)
    }
}
