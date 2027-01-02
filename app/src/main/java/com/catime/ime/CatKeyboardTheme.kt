package com.catime.ime

import android.graphics.Color

data class CatKeyboardColors(
    val background: Int,
    val keyBg: Int,
    val keyPressedBg: Int,
    val keyText: Int,
    val keyShadow: Int,
    val fnKeyBg: Int,
    val fnKeyPressedBg: Int,
    val fnKeyText: Int,
    val actionKeyBg: Int,
    val actionKeyPressedBg: Int,
    val actionKeyText: Int,
    val candidateText: Int,
    val firstCandidateBg: Int,
    val firstCandidateText: Int,
    val pinyinText: Int,
    val toolbarIcon: Int,
    val toolbarActivePillBg: Int,
    val toolbarActiveIcon: Int
)

object CatKeyboardThemes {
    val LIGHT = CatKeyboardColors(
        background = Color.parseColor("#E8EBF0"),
        keyBg = Color.parseColor("#FFFFFF"),
        keyPressedBg = Color.parseColor("#B8BDC6"),       // Exact gray pressed state from video
        keyText = Color.parseColor("#1C1D21"),
        keyShadow = Color.parseColor("#C7CCD4"),
        fnKeyBg = Color.parseColor("#AEB5C0"),
        fnKeyPressedBg = Color.parseColor("#FFFFFF"),     // Exact white inverted press state for backspace/fn
        fnKeyText = Color.parseColor("#23262B"),
        actionKeyBg = Color.parseColor("#E5587B"),        // Signature pink send/confirm button
        actionKeyPressedBg = Color.parseColor("#C84364"),
        actionKeyText = Color.parseColor("#FFFFFF"),
        candidateText = Color.parseColor("#222429"),
        firstCandidateBg = Color.parseColor("#EA6586"),   // Signature pink candidate highlight pill
        firstCandidateText = Color.parseColor("#1A1B1E"),
        pinyinText = Color.parseColor("#353942"),
        toolbarIcon = Color.parseColor("#2C2F36"),
        toolbarActivePillBg = Color.parseColor("#E5587B"),
        toolbarActiveIcon = Color.parseColor("#FFFFFF")
    )

    val DARK = CatKeyboardColors(
        background = Color.parseColor("#1C1E24"),
        keyBg = Color.parseColor("#323640"),
        keyPressedBg = Color.parseColor("#545B6B"),
        keyText = Color.parseColor("#F2F4F8"),
        keyShadow = Color.parseColor("#121318"),
        fnKeyBg = Color.parseColor("#262A33"),
        fnKeyPressedBg = Color.parseColor("#474D5C"),
        fnKeyText = Color.parseColor("#DDE1EB"),
        actionKeyBg = Color.parseColor("#E5587B"),
        actionKeyPressedBg = Color.parseColor("#C84364"),
        actionKeyText = Color.parseColor("#FFFFFF"),
        candidateText = Color.parseColor("#EDF0F5"),
        firstCandidateBg = Color.parseColor("#E5587B"),
        firstCandidateText = Color.parseColor("#FFFFFF"),
        pinyinText = Color.parseColor("#AAB2C2"),
        toolbarIcon = Color.parseColor("#D5DAE5"),
        toolbarActivePillBg = Color.parseColor("#E5587B"),
        toolbarActiveIcon = Color.parseColor("#FFFFFF")
    )

    // Flat Material look of the Zhuyin keyboard: borderless keys, gray space pill, round blue action key
    val MATERIAL_LIGHT = CatKeyboardColors(
        background = Color.parseColor("#F2F3F5"),
        keyBg = Color.parseColor("#FFFFFF"),
        keyPressedBg = Color.parseColor("#D2D5DA"),
        keyText = Color.parseColor("#202124"),
        keyShadow = Color.parseColor("#DADCE0"),
        fnKeyBg = Color.parseColor("#DADCE0"),
        fnKeyPressedBg = Color.parseColor("#BDC1C6"),
        fnKeyText = Color.parseColor("#3C4043"),
        actionKeyBg = Color.parseColor("#4285F4"),
        actionKeyPressedBg = Color.parseColor("#3367D6"),
        actionKeyText = Color.parseColor("#FFFFFF"),
        candidateText = Color.parseColor("#202124"),
        firstCandidateBg = Color.parseColor("#D2E3FC"),
        firstCandidateText = Color.parseColor("#174EA6"),
        pinyinText = Color.parseColor("#5F6368"),
        toolbarIcon = Color.parseColor("#5F6368"),
        toolbarActivePillBg = Color.parseColor("#4285F4"),
        toolbarActiveIcon = Color.parseColor("#FFFFFF")
    )

    val MATERIAL_DARK = CatKeyboardColors(
        background = Color.parseColor("#202124"),
        keyBg = Color.parseColor("#303134"),
        keyPressedBg = Color.parseColor("#4A4D51"),
        keyText = Color.parseColor("#E8EAED"),
        keyShadow = Color.parseColor("#3C4043"),
        fnKeyBg = Color.parseColor("#3C4043"),
        fnKeyPressedBg = Color.parseColor("#5F6368"),
        fnKeyText = Color.parseColor("#E8EAED"),
        actionKeyBg = Color.parseColor("#4285F4"),
        actionKeyPressedBg = Color.parseColor("#3367D6"),
        actionKeyText = Color.parseColor("#FFFFFF"),
        candidateText = Color.parseColor("#E8EAED"),
        firstCandidateBg = Color.parseColor("#394457"),
        firstCandidateText = Color.parseColor("#AECBFA"),
        pinyinText = Color.parseColor("#9AA0A6"),
        toolbarIcon = Color.parseColor("#BDC1C6"),
        toolbarActivePillBg = Color.parseColor("#4285F4"),
        toolbarActiveIcon = Color.parseColor("#FFFFFF")
    )

    fun of(material: Boolean, dark: Boolean): CatKeyboardColors = when {
        material -> if (dark) MATERIAL_DARK else MATERIAL_LIGHT
        else -> if (dark) DARK else LIGHT
    }
}
