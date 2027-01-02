package com.catime.ime

import android.content.Context
import com.catime.cat.CatSkin
import com.catime.cat.CatSkinStore
import com.catime.cat.KeyboardLayoutMode
import java.util.Locale

enum class UiLanguage(val id: String, val badgeLabel: String) {
    AUTO("auto", "Auto"),
    EN("en", "EN"),
    ZH("zh", "中文");

    fun next(): UiLanguage = when (this) {
        AUTO -> EN
        EN -> ZH
        ZH -> AUTO
    }

    companion object {
        fun fromId(id: String?): UiLanguage = values().firstOrNull { it.id == id } ?: AUTO

        fun isSystemChinese(): Boolean =
            Locale.getDefault().language.lowercase().startsWith("zh")

        fun resolveEffective(pref: UiLanguage): UiLanguage {
            if (pref != AUTO) return pref
            return if (isSystemChinese()) ZH else EN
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
)

object AppStrings {

    fun current(context: Context): LocalizedCopy {
        val pref = CatSkinStore.getUiLanguage(context)
        return forLang(UiLanguage.resolveEffective(pref))
    }

    fun uiLangLabel(pref: UiLanguage, effective: UiLanguage): String = when (pref) {
        UiLanguage.AUTO -> if (effective == UiLanguage.ZH) "跟随系统 (中文)" else "Auto (EN)"
        UiLanguage.EN -> "English"
        UiLanguage.ZH -> "简体中文"
    }

    fun catName(skin: CatSkin, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (skin) {
            CatSkin.BLACK -> "小黑猫"
            CatSkin.ORANGE -> "大橘猫"
            CatSkin.CALICO -> "三花猫"
            CatSkin.SIAMESE -> "暹罗猫"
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
        }
        else -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "Pinyin 9-Grid"
            KeyboardLayoutMode.PINYIN_26 -> "Pinyin 26-Key"
            KeyboardLayoutMode.ENGLISH_26 -> "English 26-Key"
        }
    }

    fun layoutSubtitle(mode: KeyboardLayoutMode, lang: UiLanguage): String = when (lang) {
        UiLanguage.ZH -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "单手大键 · 左侧音节筛选"
            KeyboardLayoutMode.PINYIN_26 -> "标准全键 · 大写字母显示"
            KeyboardLayoutMode.ENGLISH_26 -> "英文直输 · 双击空格出句号"
        }
        else -> when (mode) {
            KeyboardLayoutMode.PINYIN_9 -> "One-hand T9 · Syllable filter"
            KeyboardLayoutMode.PINYIN_26 -> "Full QWERTY · Uppercase keys"
            KeyboardLayoutMode.ENGLISH_26 -> "Direct QWERTY · Double-space ."
        }
    }

    fun forLang(lang: UiLanguage): LocalizedCopy = when (lang) {
        UiLanguage.ZH -> LocalizedCopy(
            lang = UiLanguage.ZH,
            appTitle = "猫包输入法",
            appSubtitle = "纯离线本地输入 · 零联网权限 · 4 只猫咪随时换",
            statusReady = "已就绪 · 点击下方输入框体验",
            statusEnabled = "已开启 · 请点击第 2 步切换键盘",
            statusDisabled = "未启用 · 2 步快速开启猫包输入法",
            chooseCatTitle = "选择你的键盘猫咪",
            chooseCatHint = "键盘顶栏也可随时切",
            step1Title = "在系统设置中开启",
            step1Desc = "启用「猫包输入法」服务",
            step1CtaTodo = "去开启",
            step1CtaDone = "已开启",
            step2Title = "切换为猫包输入法",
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
