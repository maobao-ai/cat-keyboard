# 🐱 Cat Keyboard (`猫咪输入法` — Offline Cat Keyboard for Android)

[简体中文](README.md) | **English** | [日本語](README_ja.md)

> 𝕏 **Crafted by [@maobao_ai](https://x.com/maobao_ai)**  
> A **100% offline, 0-internet-permission, 0-sign-up, free** native Android keyboard powered by an **85,000+ offline lexicon & DAG/Viterbi continuous typing engine**, on-device SQLite self-learning, Sogou-style Clipboard + Quick Phrases, 4-group Fuzzy Pinyin, and Rime `.dict.yaml` import — where an animated cat strikes every key you press with elastic dual paws, real-time eye tracking, rapid-typing sweat drops, angry delete glares, combo popups, and automatic password blindfold privacy mode.

> 🍎 **Native iOS Repo**: [maobao-ai/cat-keyboard-ios](https://github.com/maobao-ai/cat-keyboard-ios)

---

## 🛡️ Native System IME Architecture

MaobaoCat is built natively as an Android system IME:

- **No High-Risk Accessibility Permission**: Zero `AccessibilityService`, zero system overlay permission, and zero `INTERNET` permission.
- **Zero Lag & Never Disconnects**: Cat physics and key input run synchronously in the same native IME process — never killed in the background.
- **No Manual Coordinate Calibration**: Native layout geometry tracks every key automatically across 9-Grid, 26-Key, English, and portrait/landscape.
- **Never Blocks Candidate Words**: Dedicated top-right cat stage keeps Pinyin preview, candidate pills, and toolbar controls completely unobstructed.
- **True OS-Level Integration**: Native password-field blindfold mode, contextual action keys (Send / Search / Done), and full theme switching.

---

## 🆕 What's New in `v1.1.0` (vs. `v1.0.0`)

Rebuilt from community feedback on `v1.0.0` to turn Cat Keyboard from a fun prototype into a daily-driver offline IME:

| Area | `v1.0.0` | `v1.1.0` |
| :--- | :--- | :--- |
| **Offline Lexicon** | ~3,700 chars + small phrase list | **85,000+ modern phrases** (1.53 MB binary dictionary, **5.6 MB** signed APK) |
| **Continuous Typing** | Basic greedy split | **Full Syllable DAG + Beam-5 Viterbi sentence decoder** (26-Key & T9), dynamic abbreviations (`srf → 输入法`) & typo tolerance |
| **Composing & Selection** | Ghost pinyin on cursor/backspace; 24-item cap | **Zero ghost pinyin**, step-by-step selection undo stack, **180-candidate 4-column grid**, clean space-separated Pinyin preview |
| **Offline Learning & Updates** | In-memory only | **On-device SQLite self-learning & bigrams** (time-decay), **long-press candidate demotion**, plus offline **Rime `.dict.yaml` / `.tsv` import & backup** |
| **Clipboard & Phrases** | Static phrases only | **Sogou-style Clipboard + Quick Phrases** with pin, save-to-phrase, batch delete & clear unpinned |
| **Fuzzy Pinyin & UI** | Not available | **4-group Fuzzy Pinyin** (`z/zh`, `an/ang`, `n/l`, `f/h`) + clear ON/OFF highlight states |
| **License & Notices** | Unspecified | **Apache License 2.0** + MIT lexicon attributions ([THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)) |

---

## ✨ Features

- **4 Selectable Cats** (instant switch inside the keyboard toolbar or app home screen):
  - **Black Cat** — Classic bell-cape silhouette, 3 cheek whiskers & dangling bean-feet
  - **Tabby** — Warm orange tabby forehead stripes, cream bib & orange paw prints
  - **Calico** — Two-tone orange & charcoal paws + dual-color paw prints
  - **Siamese** — Cream coat, chocolate mask/paws & sapphire blue vertical pupils
- **Procedural 60/120fps Cat Physics & Micro-Expressions**:
  - **Dual-Paw Strike Scheduler**: Dispatches the idle paw on rapid taps for simultaneous dual strikes, combining a 38ms straight snap strike with a 120ms quadratic Bezier whip retraction
  - **Real-Time Eye Tracking**: Pupils smoothly track every tapped key across the keyboard
  - **Interactive Easter Eggs**: Rapid typing triggers flying **blue sweat drops**; holding Backspace triggers **slanted angry squinted eyes** + rapid delete audio; hitting 30 / 50 / 100 taps pops orange combo counters
  - **Password Privacy Mode**: Automatically covers its eyes with both paws and hides paw prints in password fields
- **4 Built-in Layouts + Trilingual UI (`EN / 中文 / 繁中`)**:
  - **English 26-Key** — Auto-default on English devices, Shift + double-space `. ` support
  - **Pinyin 26-Key** — Standard QWERTY with uppercase key display + offline Chinese & Emoji dictionary
  - **Pinyin 9-Grid (T9)** — One-hand big keys + dynamic left-column syllable filter
  - **Zhuyin (Bopomofo, Dachen)** — Traditional Chinese on a borderless Gboard-style 4×10 grid: whole-sentence typing, optional tones, first-symbol abbreviations (`ㄋㄏ → 你好`), hold a key for its corner digit or letter. Default on Taiwan devices, with a Traditional Chinese UI
- **Privacy & Battery First**:
  - **Zero `INTERNET` permission** — 100% local offline execution, verifiable in source
  - Low-latency `SoundPool` key audio with automatic Bluetooth mute (prevents 200ms BT lag)
  - Animation loop auto-sleeps when hidden or idle for 0% background battery drain

---

## 📥 Download & Install (`v1.1.0`)

1. Download the release-signed APK from [Releases v1.1.0](https://github.com/maobao-ai/cat-keyboard/releases/tag/v1.1.0):
   - **Direct APK Download**: [CatKeyboard-v1.1.0.apk](https://github.com/maobao-ai/cat-keyboard/releases/download/v1.1.0/CatKeyboard-v1.1.0.apk) (~5.6 MB · Android 7.0+ / API 24+)
2. Tap the APK on your Android phone and allow installing unknown apps if prompted.
3. Open **MaobaoCat**:
   - **Step 1**: Tap **Enable in System Settings** and turn on **MaobaoCat**.
   - **Step 2**: Return to the app (Step 2 unlocks automatically), tap **Switch to MaobaoCat**, and select **MaobaoCat**.
4. Test right inside the **Live Typing Playground** (normal box + password blindfold box) or open any app!

---

## 🎮 Quick Tips

- Tap the **Cat icon** in the top toolbar (or the app home screen) to switch between **Black / Tabby / Calico / Siamese** anytime.
- Tap the **Keyboard icon** in the top toolbar to switch between **English 26-Key**, **Pinyin 26-Key**, **Pinyin 9-Grid**, and **Zhuyin**.
- Tap the **Gear icon** for Key Sound, Haptics, BT Auto-Mute, Dark Mode, and UI Language (`Auto / EN / 中文`). In any sub-panel, tap **`←`** (or swipe Back) to return directly to typing.

---

## 🧠 How It's Built (Concise Dev Breakdown)

- **3-Layer Pure-Kotlin Offline Stack (Zero NDK, Zero Internet)**:
  1. **IME & Single-Canvas Keyboard (`CatInputMethodService` + `CatKeyboardView`)**: Single-Canvas key rendering firing on `ACTION_DOWN` (zero system key-preview popups blocking the paws), supporting English 26-Key, uppercase Pinyin 26-Key, T9 Pinyin 9-Grid, and pure ASCII numeric/decimal fields.
  2. **Offline Pinyin + Viterbi Sentence + T9 + Emoji Engine (`OfflinePinyinEngine`)**: 85,000+ offline phrases & 13,311 per-reading characters with DAG/Viterbi continuous typing, 4-group fuzzy Pinyin, local SQLite self-learning, clipboard/quick phrases, and T9 digit-to-syllable filtering.
  3. **Procedural Cat Overlay (`CatOverlayView` + `CatVectorDrawer`)**: Non-intercepting transparent Canvas layer driving all 4 vector cat breeds at 60/120fps.
- **4 Tricks That Make the Cat Feel Alive**:
  - **Dual-Paw Scheduler & Whip Curve**: Dispatches the idle paw on rapid taps for simultaneous dual strikes; 38ms snap strike + 120ms quadratic Bezier whip retraction.
  - **Eye Tracking & Expression FSM**: Pupils lerp toward every struck key; 1.4s rolling tap rate triggers sweat drops; Backspace triggers slanted angry eyes; password fields trigger blindfold privacy mode.
  - **Zero-GC Particles & 0% Idle CPU**: 40-slot object pool for paw prints; `Choreographer` and blink timers auto-stop when hidden or idle.
  - **Zero-Lag Audio (`CatSoundEngine`)**: `SoundPool` + `AudioDeviceCallback` cached Bluetooth detection (zero Binder IPC on key press, auto-mutes on BT headphones).
- **3 Real Android IME Pitfalls Fixed**:
  - Overrode `onMeasure()` + `onEvaluateFullscreenMode() = false` so the transparent overlay never stretches the IME window fullscreen.
  - Implemented UTF-16 grapheme/ZWJ deletion (`deleteOneGraphemeBeforeCursor`) so Backspace never breaks multi-codepoint emojis (`🤷‍♂️`, `8️⃣`).
  - Overrode `onUpdateSelection()` to prevent ghost composing pinyin when tapping elsewhere or clearing host chat boxes.

---

## 🛠 Build from Source

Requirements: JDK 17 + Android SDK 34 (`compileSdk = 34`, `minSdk = 24`).

```bash
git clone https://github.com/maobao-ai/cat-keyboard.git
cd cat-keyboard
./gradlew assembleDebug
# Debug APK: app/build/outputs/apk/debug/app-debug.apk

# For a release-signed APK, configure keystore.properties and run:
./gradlew assembleRelease
# Release APK: app/build/outputs/apk/release/app-release.apk
```

---

## 📄 License & Brand Notice

- Source code in this repository is licensed under the [Apache License 2.0](LICENSE). Attribution notices are listed in [NOTICE](NOTICE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) (and bundled in-app under **Licenses**).
- **Trademarks & Brand Assets (All Rights Reserved)**: The names "Cat Keyboard", "CatMi", "MaobaoCat", "猫咪输入法", "猫包输入法", "Maobao AI", the official App Icon, and `@maobao_ai` branding are not covered by the Apache-2.0 code license and may not be used to impersonate the official app on app stores or other distribution channels.
