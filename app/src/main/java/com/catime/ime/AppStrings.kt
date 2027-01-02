package com.catime.ime

import android.content.Context
import com.catime.cat.CatSkin
import com.catime.cat.CatSkinStore
import com.catime.cat.KeyboardLayoutMode
import java.util.Locale

enum class UiLanguage(val id: String, val badgeLabel: String) {
    AUTO("auto", "Auto"),
    EN("en", "EN"),
    ZH("zh", "中文"),
    ZH_TW("zh-TW", "繁中");

    fun next(): UiLanguage = when (this) {
        AUTO -> EN
        EN -> ZH
        ZH -> ZH_TW
        ZH_TW -> AUTO
    }

    companion object {
        fun fromId(id: String?): UiLanguage = values().firstOrNull { it.id == id } ?: AUTO

        fun isSystemChinese(): Boolean =
            Locale.getDefault().language.lowercase().startsWith("zh")

        /** zh-TW, and Traditional Chinese without a region. Hong Kong and Macau do not use Zhuyin. */
        fun isSystemTaiwan(): Boolean = isSystemTraditional() && Locale.getDefault().country !in setOf("HK", "MO")

        private fun isSystemTraditional(): Boolean {
            val locale = Locale.getDefault()
            if (!isSystemChinese() || locale.script == "Hans") return false
            return locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")
        }

        fun resolveEffective(pref: UiLanguage): UiLanguage = when {
            pref != AUTO -> pref
            isSystemTraditional() -> ZH_TW
            isSystemChinese() -> ZH
            else -> EN
        }
    }
}

data class LocalizedCopy(
    val lang: UiLanguage,
    val appTitle: String,
    val appSubtitle: String,
    val statusReady: String,
    val statusEnabled: String,
    val statusDisabled: String,
    val chooseCatTitle: String,
    val chooseCatHint: String,
    val step1Title: String,
    val step1Desc: String,
    val step1CtaTodo: String,
    val step1CtaDone: String,
    val step2Title: String,
    val step2Desc: String,
    val step2CtaTodo: String,
    val step2CtaDone: String,
    val playgroundTitle: String,
    val playgroundNormalHint: String,
    val playgroundPwdHint: String,
    val footerCredit: String,
    val licenseButton: String,
    val licenseTitle: String,
    // Panel headers
    val panelLayouts: String,
    val panelSettings: String,
    val panelCats: String,
    val panelEmoji: String,
    val panelClipboard: String,
    // Layout cards
    val badgeCurrent: String,
    val badgeSwitch: String,
    // Settings tiles
    val setSound: String,
    val setHaptic: String,
    val setBtMute: String,
    val setTheme: String,
    val setUiLang: String,
    val setFuzzyPinyin: String,
    val setLexicon: String,
    val setLexiconSub: String,
    val setSwitchIme: String,
    val setSwitchImeSub: String,
    val setAuthor: String,
    val stateOn: String,
    val stateMuted: String,
    val stateOff: String,
    val stateDark: String,
    val stateLight: String,
    // Clipboard & Quick Phrases
    val tabClipboard: String,
    val tabPhrases: String,
    val clipCountFmt: String,
    val clipLocalHint: String,
    val clipEmpty: String,
    val clipDisabled: String,
    val clipPin: String,
    val clipUnpin: String,
    val clipSavePhrase: String,
    val clipDelete: String,
    val clipClearUnpinned: String,
    val clipBatchDone: String,
    val clipBatchDelete: String,
    val clipAddPhrase: String,
    val clipAddPhraseHint: String,
    val clipRecentPrefix: String,
    val clipSettingsTitle: String,
    val clipRecordToggle: String,
    val phraseEmpty: String,
    // Lexicon card in MainActivity
    val lexiconTitle: String,
    val lexiconDesc: String,
    val lexiconImport: String,
    val lexiconExport: String,
    val lexiconClearLearned: String,
    val lexiconFuzzyLabel: String,
    // Key labels
    val keySend: String,
    val keySearch: String,
    val keyGo: String,
    val keyNext: String,
    val keyDone: String,
    val keyConfirm: String,
    val keySpace: String,
    val keyClear: String,
    val keySymbols: String,
    val keyReturn: String,
    // Quick phrases
    val quickPhrases: List<String>
) {
    /** For one-off texts that are not worth a field of their own. */
    fun pick(zh: String, zhTw: String, en: String): String = when (lang) {
        UiLanguage.ZH -> zh
        UiLanguage.ZH_TW -> zhTw
        else -> en
    }
}

object AppStrings {

    fun current(context: Context): LocalizedCopy {
        val pref = CatSkinStore.getUiLanguage(context)
        return forLang(UiLanguage.resolveEffective(pref))
    }

    fun uiLangLabel(pref: UiLanguage, effective: UiLanguage): String = when (pref) {
        UiLanguage.AUTO -> when (effective) {
            UiLanguage.ZH -> "跟随系统 (中文)"
            UiLanguage.ZH_TW -> "跟隨系統（繁中）"
            else -> "Auto (EN)"
        }
        UiLanguage.EN -> "English"
        UiLanguage.ZH -> "简体中文"
        UiLanguage.ZH_TW -> "繁體中文"
    }

    fun catName(skin: CatSkin, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (skin) {
            CatSkin.BLACK -> "小黑猫"
            CatSkin.ORANGE -> "大橘猫"
            CatSkin.CALICO -> "三花猫"
            CatSkin.SIAMESE -> "暹罗猫"
        }
        UiLanguage.ZH_TW -> when (skin) {
            CatSkin.BLACK -> "小黑貓"
            CatSkin.ORANGE -> "大橘貓"
            CatSkin.CALICO -> "三花貓"
            CatSkin.SIAMESE -> "暹羅貓"
        }
        else -> when (skin) {
            CatSkin.BLACK -> "Black Cat"
            CatSkin.ORANGE -> "Tabby"
            CatSkin.CALICO -> "Calico"
            CatSkin.SIAMESE -> "Siamese"
        }
    }

    fun catTag(skin: CatSkin, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (skin) {
            CatSkin.BLACK -> "经典原版"
            CatSkin.ORANGE -> "虎斑胖橘"
            CatSkin.CALICO -> "异色双爪"
            CatSkin.SIAMESE -> "挖煤蓝瞳"
        }
        UiLanguage.ZH_TW -> when (skin) {
            CatSkin.BLACK -> "經典原版"
            CatSkin.ORANGE -> "虎斑胖橘"
            CatSkin.CALICO -> "異色雙爪"
            CatSkin.SIAMESE -> "重點色藍眼"
        }
        else -> when (skin) {
            CatSkin.BLACK -> "Classic Shadow"
            CatSkin.ORANGE -> "Warm Tabby"
            CatSkin.CALICO -> "Two-Tone Paws"
            CatSkin.SIAMESE -> "Sapphire Eyes"
        }
    }

    fun layoutTitle(mode: KeyboardLayoutMode, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "拼音 9 宫格"
            KeyboardLayoutMode.PINYIN_26 -> "拼音 26 键"
            KeyboardLayoutMode.ENGLISH_26 -> "英文 26 键"
            KeyboardLayoutMode.ZHUYIN -> "注音（大千）"
        }
        UiLanguage.ZH_TW -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "拼音 9 宮格"
            KeyboardLayoutMode.PINYIN_26 -> "拼音 26 鍵"
            KeyboardLayoutMode.ENGLISH_26 -> "英文 26 鍵"
            KeyboardLayoutMode.ZHUYIN -> "注音（大千）"
        }
        else -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "Pinyin 9-Grid"
            KeyboardLayoutMode.PINYIN_26 -> "Pinyin 26-Key"
            KeyboardLayoutMode.ENGLISH_26 -> "English 26-Key"
            KeyboardLayoutMode.ZHUYIN -> "Zhuyin (Bopomofo)"
        }
    }

    fun layoutSubtitle(mode: KeyboardLayoutMode, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "单手大键 · 左侧音节筛选"
            KeyboardLayoutMode.PINYIN_26 -> "标准全键 · 大写字母显示"
            KeyboardLayoutMode.ENGLISH_26 -> "英文直输 · 双击空格出句号"
            KeyboardLayoutMode.ZHUYIN -> "繁体中文 · 长按输入数字字母"
        }
        UiLanguage.ZH_TW -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "簡體中文 · 單手大鍵"
            KeyboardLayoutMode.PINYIN_26 -> "簡體中文 · 標準全鍵"
            KeyboardLayoutMode.ENGLISH_26 -> "英文直接輸入 · 連按兩次空白鍵輸入句號"
            KeyboardLayoutMode.ZHUYIN -> "標準排列 · 長按輸入數字和英文"
        }
        else -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "One-hand T9 · Syllable filter"
            KeyboardLayoutMode.PINYIN_26 -> "Full QWERTY · Uppercase keys"
            KeyboardLayoutMode.ENGLISH_26 -> "Direct QWERTY · Double-space ."
            KeyboardLayoutMode.ZHUYIN -> "Traditional Chinese · Hold for 1 2 3"
        }
    }

    fun forLang(lang: UiLanguage): LocalizedCopy = when (lang) {
        UiLanguage.ZH -> LocalizedCopy(
            lang = UiLanguage.ZH,
            appTitle = "猫咪输入法",
            appSubtitle = "纯离线本地输入 · 零联网权限 · 4 只猫咪随时换",
            statusReady = "已就绪 · 点击下方输入框体验",
            statusEnabled = "已开启 · 请点击第 2 步切换键盘",
            statusDisabled = "未启用 · 2 步快速开启猫咪输入法",
            chooseCatTitle = "选择你的键盘猫咪",
            chooseCatHint = "键盘顶栏也可随时切",
            step1Title = "在系统设置中开启",
            step1Desc = "启用「猫咪输入法」服务",
            step1CtaTodo = "去开启",
            step1CtaDone = "已开启",
            step2Title = "切换为猫咪输入法",
            step2Desc = "设为当前键盘立即体验",
            step2CtaTodo = "去切换",
            step2CtaDone = "使用中",
            playgroundTitle = "即时手感测试",
            playgroundNormalHint = "试试快速连打、长按退格生气、或 30 连击…",
            playgroundPwdHint = "密码框测试：小猫会自动双手捂眼防窥",
            footerCredit = "Crafted by  X: @maobao_ai",
            licenseButton = "开源许可",
            licenseTitle = "开源协议与第三方声明",
            panelLayouts = "键盘布局",
            panelSettings = "快捷设置",
            panelCats = "选择猫咪",
            panelEmoji = "表情",
            panelClipboard = "剪贴板",
            badgeCurrent = "当前使用 ✓",
            badgeSwitch = "切换",
            setSound = "按键音效",
            setHaptic = "按键震动",
            setBtMute = "蓝牙自动静音",
            setTheme = "键盘主题",
            setUiLang = "界面语言",
            setFuzzyPinyin = "模糊音",
            setLexicon = "离线词库",
            setLexiconSub = "导入词包 / 备份",
            setSwitchIme = "切换输入法",
            setSwitchImeSub = "系统键盘列表",
            setAuthor = "关于作者",
            stateOn = "已开启",
            stateMuted = "已静音",
            stateOff = "已关闭",
            stateDark = "深色模式",
            stateLight = "浅色模式",
            tabClipboard = "剪贴板",
            tabPhrases = "常用语",
            clipCountFmt = "共%d/%d条",
            clipLocalHint = "仅存本机",
            clipEmpty = "暂无剪贴板记录\n复制文字后会自动显示在这里 · 自动忽略密码",
            clipDisabled = "剪贴板记录已关闭\n点击右上角齿轮图标可重新开启",
            clipPin = "置顶",
            clipUnpin = "取消置顶",
            clipSavePhrase = "存为常用语",
            clipDelete = "删除",
            clipClearUnpinned = "清空未置顶",
            clipBatchDone = "完成",
            clipBatchDelete = "删除已选(%d)",
            clipAddPhrase = "+ 添加常用语",
            clipAddPhraseHint = "输入新的常用语，如地址、邮箱或快捷回复…",
            clipRecentPrefix = "刚复制：",
            clipSettingsTitle = "剪贴板设置",
            clipRecordToggle = "自动记录剪贴板",
            phraseEmpty = "暂无常用语，点上方按钮添加或从剪贴板转存",
            lexiconTitle = "离线词库管理",
            lexiconDesc = "内置 85,000+ 词 · 本地自动学习，0 联网权限",
            lexiconImport = "导入离线词包",
            lexiconExport = "备份个人词库",
            lexiconClearLearned = "清空已学习词条",
            lexiconFuzzyLabel = "平翘舌 · 前后鼻音 · n/l · f/h",
            keySend = "发送",
            keySearch = "搜索",
            keyGo = "前往",
            keyNext = "下一项",
            keyDone = "完成",
            keyConfirm = "确认",
            keySpace = "空格",
            keyClear = "重输",
            keySymbols = "符号",
            keyReturn = "返回",
            quickPhrases = listOf(
                "好的收到～", "稍等一下马上到！", "哈哈哈哈哈太好笑了", "辛苦啦！",
                "在干嘛呢？", "晚安好梦 🌙", "吃了吗？", "喵喵喵 🐾"
            )
        )

        UiLanguage.ZH_TW -> LocalizedCopy(
            lang = UiLanguage.ZH_TW,
            appTitle = "貓咪輸入法",
            appSubtitle = "完全離線 · 零連網權限 · 4 隻貓咪隨時換",
            statusReady = "準備好了 · 點下方輸入框試打",
            statusEnabled = "已開啟 · 請點第 2 步切換鍵盤",
            statusDisabled = "尚未啟用 · 2 步驟開啟貓咪輸入法",
            chooseCatTitle = "選擇你的鍵盤貓咪",
            chooseCatHint = "在鍵盤工具列也能隨時換",
            step1Title = "在系統設定中開啟",
            step1Desc = "啟用「貓咪輸入法」",
            step1CtaTodo = "前往開啟",
            step1CtaDone = "已開啟",
            step2Title = "切換到貓咪輸入法",
            step2Desc = "設為目前使用的鍵盤",
            step2CtaTodo = "前往切換",
            step2CtaDone = "使用中",
            playgroundTitle = "試打看看",
            playgroundNormalHint = "試試快速連打、長按刪除鍵惹牠生氣，或 30 連擊…",
            playgroundPwdHint = "密碼欄位測試：貓咪會自動遮住眼睛",
            footerCredit = "Crafted by  X: @maobao_ai",
            licenseButton = "開源授權",
            licenseTitle = "開源授權與第三方聲明",
            panelLayouts = "鍵盤版面",
            panelSettings = "快速設定",
            panelCats = "選擇貓咪",
            panelEmoji = "表情符號",
            panelClipboard = "剪貼簿",
            badgeCurrent = "使用中 ✓",
            badgeSwitch = "切換",
            setSound = "按鍵音效",
            setHaptic = "按鍵震動",
            setBtMute = "藍牙自動靜音",
            setTheme = "鍵盤主題",
            setUiLang = "介面語言",
            setFuzzyPinyin = "模糊音（拼音）",
            setLexicon = "離線詞庫",
            setLexiconSub = "匯入詞庫 / 備份",
            setSwitchIme = "切換輸入法",
            setSwitchImeSub = "系統鍵盤清單",
            setAuthor = "關於作者",
            stateOn = "已開啟",
            stateMuted = "已靜音",
            stateOff = "已關閉",
            stateDark = "深色模式",
            stateLight = "淺色模式",
            tabClipboard = "剪貼簿",
            tabPhrases = "常用語",
            clipCountFmt = "共 %d/%d 筆",
            clipLocalHint = "只存在這台手機",
            clipEmpty = "剪貼簿沒有記錄\n複製的文字會自動出現在這裡 · 自動略過密碼",
            clipDisabled = "剪貼簿記錄已關閉\n點右上角的齒輪可以重新開啟",
            clipPin = "置頂",
            clipUnpin = "取消置頂",
            clipSavePhrase = "存為常用語",
            clipDelete = "刪除",
            clipClearUnpinned = "清空未置頂",
            clipBatchDone = "完成",
            clipBatchDelete = "刪除已選 (%d)",
            clipAddPhrase = "+ 新增常用語",
            clipAddPhraseHint = "輸入常用語，例如地址、電子郵件或快速回覆…",
            clipRecentPrefix = "剛複製：",
            clipSettingsTitle = "剪貼簿設定",
            clipRecordToggle = "自動記錄剪貼簿",
            phraseEmpty = "還沒有常用語，點上方按鈕新增，或從剪貼簿存入",
            lexiconTitle = "離線詞庫管理",
            lexiconDesc = "內建 170,000+ 注音詞 · 在手機上自動學習，0 連網權限",
            lexiconImport = "匯入離線詞庫",
            lexiconExport = "備份個人詞庫",
            lexiconClearLearned = "清空已學習的詞",
            lexiconFuzzyLabel = "平翹舌 · 前後鼻音 · n/l · f/h",
            keySend = "傳送",
            keySearch = "搜尋",
            keyGo = "前往",
            keyNext = "下一個",
            keyDone = "完成",
            keyConfirm = "確定",
            keySpace = "空白",
            keyClear = "清除",
            keySymbols = "符號",
            keyReturn = "返回",
            quickPhrases = listOf(
                "好的，收到～", "等我一下，馬上到！", "哈哈哈哈哈太好笑了", "辛苦了！",
                "在幹嘛？", "晚安，好夢 🌙", "吃飽了嗎？", "喵喵喵 🐾"
            )
        )

        else -> LocalizedCopy(
            lang = UiLanguage.EN,
            appTitle = "MaobaoCat",
            appSubtitle = "100% Offline Cat Keyboard · Zero Internet · 4 Selectable Cats",
            statusReady = "Ready · Tap the box below to try it out",
            statusEnabled = "Enabled · Tap Step 2 to switch keyboard",
            statusDisabled = "Not active · Enable MaobaoCat in 2 steps",
            chooseCatTitle = "Choose Your Keyboard Cat",
            chooseCatHint = "Switch anytime in toolbar",
            step1Title = "Enable in System Settings",
            step1Desc = "Turn on \"MaobaoCat\" service",
            step1CtaTodo = "Enable",
            step1CtaDone = "Enabled",
            step2Title = "Switch to MaobaoCat",
            step2Desc = "Select as your active keyboard",
            step2CtaTodo = "Switch",
            step2CtaDone = "Active",
            playgroundTitle = "Live Typing Playground",
            playgroundNormalHint = "Type fast for sweat drops, hold delete for angry eyes, hit 30 combo…",
            playgroundPwdHint = "Password test: Cat covers its eyes for privacy",
            footerCredit = "Crafted by  X: @maobao_ai",
            licenseButton = "Licenses",
            licenseTitle = "Open Source Licenses",
            panelLayouts = "Keyboard Layout",
            panelSettings = "Quick Settings",
            panelCats = "Choose Cat",
            panelEmoji = "Emoji",
            panelClipboard = "Clipboard",
            badgeCurrent = "Active ✓",
            badgeSwitch = "Use",
            setSound = "Key Sound",
            setHaptic = "Haptics",
            setBtMute = "BT Auto-Mute",
            setTheme = "Theme",
            setUiLang = "Language",
            setFuzzyPinyin = "Fuzzy Pinyin",
            setLexicon = "Offline Dict",
            setLexiconSub = "Import / Backup",
            setSwitchIme = "Switch IME",
            setSwitchImeSub = "System keyboard list",
            setAuthor = "Creator",
            stateOn = "On",
            stateMuted = "Muted",
            stateOff = "Off",
            stateDark = "Dark",
            stateLight = "Light",
            tabClipboard = "Clipboard",
            tabPhrases = "Phrases",
            clipCountFmt = "%d/%d items",
            clipLocalHint = "Local only",
            clipEmpty = "Clipboard is empty\nCopied text appears here · Passwords skipped",
            clipDisabled = "Clipboard history is paused\nTap the gear icon above to enable",
            clipPin = "Pin",
            clipUnpin = "Unpin",
            clipSavePhrase = "Save Phrase",
            clipDelete = "Delete",
            clipClearUnpinned = "Clear Unpinned",
            clipBatchDone = "Done",
            clipBatchDelete = "Delete (%d)",
            clipAddPhrase = "+ Add Phrase",
            clipAddPhraseHint = "Enter a reusable snippet, address, or reply…",
            clipRecentPrefix = "Copied: ",
            clipSettingsTitle = "Clipboard Settings",
            clipRecordToggle = "Auto-record clipboard",
            phraseEmpty = "No quick phrases yet. Add one above or save from Clipboard.",
            lexiconTitle = "Offline Lexicon",
            lexiconDesc = "85,000+ built-in phrases · 100% local learning",
            lexiconImport = "Import Offline Dict",
            lexiconExport = "Backup Learned Words",
            lexiconClearLearned = "Reset Learned Words",
            lexiconFuzzyLabel = "z/zh · c/ch · s/sh · an/ang · n/l · f/h",
            keySend = "Send",
            keySearch = "Search",
            keyGo = "Go",
            keyNext = "Next",
            keyDone = "Done",
            keyConfirm = "OK",
            keySpace = "space",
            keyClear = "Clear",
            keySymbols = "#+=",
            keyReturn = "ABC",
            quickPhrases = listOf(
                "Sounds good!", "On my way!", "Haha love it 😂", "Thank you!",
                "What's up?", "Good night 🌙", "Got it 👍", "Meow meow 🐾"
            )
        )
    }
}
