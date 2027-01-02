# 🐱 猫包输入法 (`MaobaoCat` - Offline Cat Keyboard)

**简体中文** | [English](README_en.md)

> 𝕏 **Crafted by [@maobao_ai](https://x.com/maobao_ai)**  
> 一款 **0 联网权限、0 注册、0 收费** 的纯离线原生安卓猫咪输入法：内置 **85,000+ 现代词库与 DAG/Viterbi 整句连打引擎**、本地 SQLite 自学习词频与搭配记忆、搜狗式「剪贴板 + 常用语」双栏、4 组模糊音与 Rime 离线词包导入；敲哪个键小猫就伸爪拍哪个键，支持弹性双爪连打、实时眼神追踪、高速流汗、长按退格生气瞪眼、连击彩蛋与密码框自动双手捂眼防窥。

> 🍎 **iOS 原生版仓库**：[maobao-ai/cat-keyboard-ios](https://github.com/maobao-ai/cat-keyboard-ios)

---

## ✨ 核心特性

- **内置 4 只猫咪（顶栏猫头图标或 App 首页随时秒切）**：
  - **小黑猫（经典原版）** — 招牌小斗篷剪影、三根胡须与摇晃小豆脚
  - **大橘猫（虎斑胖橘）** — 暖橘额头虎斑、奶油下巴与橘色爪印
  - **三花猫（异色双爪）** — 左橘右炭双色猫爪 + 敲出双色肉垫爪印
  - **暹罗猫（挖煤蓝瞳）** — 奶白被毛、巧克力挖煤脸/爪与蓝宝石竖瞳
- **60/120fps 纯代码物理动效与微表情**：
  - **双爪并行调度**：高速打字自动派发空闲猫爪实现双爪齐拍，38ms 瞬发直拍 + 120ms 二次贝塞尔甩尾回弹
  - **实时视线追踪**：双瞳实时平滑看向每一个被敲击的按键
  - **互动彩蛋**：连打过快触发**蓝色动态汗珠**；长按退格切换**半月生气眯眼 + 高频连删音效**；累计敲击 30 / 50 / 100 次弹出橙色连击数字
  - **密码防窥模式**：切入任意密码输入框时，小猫自动**双手捂眼**并隐藏按键爪印
- **3 套键盘布局 + 中英双语界面自适应**：
  - **拼音 9 宫格（T9）** — 单手大键 + 左侧动态音节筛选
  - **拼音 26 键** — 标准全键、全大写字母视觉显示 + 本地离线词库与 Emoji 联想
  - **英文 26 键** — 支持 Shift 大小写与双击空格自动句号（`. `），英文系统默认启用
- **隐私与省电**：
  - **系统级 0 `INTERNET` 权限** — 无任何网络请求，100% 本地离线运行
  - 低延迟 `SoundPool` 按键音，连接蓝牙耳机自动静音（防 200ms 蓝牙延迟与底噪）
  - 键盘隐藏或无操作时自动暂停渲染帧循环，后台 0% 耗电

---

## 📥 下载与安装（`v1.1.0`）

1. 前往 [Releases v1.1.0](https://github.com/maobao-ai/cat-keyboard/releases/tag/v1.1.0) 或直接下载正式签名包：
   - **APK 直装下载**：[CatKeyboard-v1.1.0.apk](https://github.com/maobao-ai/cat-keyboard/releases/download/v1.1.0/CatKeyboard-v1.1.0.apk)（约 5.6 MB · Android 7.0+ / API 24+）
2. 在安卓手机上点击安装（若系统提示未知来源，允许安装即可）。
3. 打开 **「猫包输入法」** App：
   - **第 1 步**：点击「在系统设置中开启」，打开「猫包输入法」开关。
   - **第 2 步**：返回 App 后第 2 步自动亮起，点击「切换为猫包输入法」选中即可。
4. 直接在首页「即时手感测试区」（含普通框与密码防窥框）或微信、备忘录等任意 App 中开始打字！

---

## 🎮 玩法与快捷功能

- **换猫**：点击键盘顶栏第 3 个 **猫头图标**（或在 App 首页）一键切换 **小黑猫 / 大橘猫 / 三花猫 / 暹罗猫**。
- **切换键盘布局**：点击顶栏第 2 个 **键盘图标**，支持 **拼音 9 宫格 / 拼音 26 键 / 英文 26 键** 切换；底栏 `中/英` 键自动记住常用中文布局。
- **键盘内快捷设置**：点击左上角 **齿轮图标** 可直接开关按键音、触感震动、蓝牙自动静音、深色/浅色主题与界面语言（`Auto / EN / 中文`）；展开任意面板时点击左上角 `←` 或系统返回键即可回到打字界面。

---

## 🧠 开发实现原理（精简拆解）

- **3 层纯 Kotlin 离线架构（零 NDK、零联网）**：
  1. **系统输入法与单画布键盘（`CatInputMethodService` + `CatKeyboardView`）**：整块键盘单 Canvas 自绘并在 `ACTION_DOWN` 瞬时触发（取消系统放大弹窗避免遮挡猫爪），原生支持拼音 9 宫格、全大写拼音 26 键、英文 26 键及数字框半角符号适配。
  2. **离线拼音 + 整句连打 + T9 + Emoji 引擎（`OfflinePinyinEngine`）**：内置 85,000+ 离线词库与 13,311 单字读音，支持 DAG/Viterbi 整句连打、4 组模糊音、本地 SQLite 自学习与本地剪贴板/常用语，同时支持全拼与 T9 左侧音节筛选。
  3. **程序化猫咪矢量浮层（`CatOverlayView` + `CatVectorDrawer`）**：不拦截触摸事件的透明覆盖层，以 60/120fps 实时绘制 4 种猫咪轮廓、花纹、微表情与猫爪。
- **让小猫“活起来”的 4 个核心细节**：
  - **双爪并行调度与弹性甩尾**：连续快打时自动分配空闲爪形成双爪齐拍；38ms 直线出击 + 120ms 二次贝塞尔曲线回弹。
  - **眼神追踪与情绪状态机**：瞳孔平滑插值看向目标键；1.4 秒滑动窗口高频敲击触发汗珠；长按退格切换生气斜眼；密码框自动捂眼。
  - **零 GC 粒子池与后台零耗电**：40 槽位固定对象池复用爪印；监听 `onWindowVisibilityChanged` 与空闲状态自动停掉 `Choreographer` 帧回调。
  - **零延迟音频引擎（`CatSoundEngine`）**：基于 `SoundPool` 与 `AudioDeviceCallback` 缓存蓝牙连接状态（按键瞬间零 Binder IPC），连蓝牙耳机自动静音。
- **解决的 3 个真实 Android IME 工程坑**：
  - 重写 `onMeasure()` 与 `onEvaluateFullscreenMode() = false`，防止透明浮层把输入法窗口拉成全屏。
  - 实现 UTF-16 字素簇与 ZWJ 退格删除（`deleteOneGraphemeBeforeCursor`），防止删组合 Emoji（如 `🤷‍♂️`、`8️⃣`）出现乱码方块。
  - 重写 `onUpdateSelection()` 并校验光标变化，杜绝点选其它位置或清空输入框后残留幽灵拼音。

---

## 🛠 从源码编译

环境要求：JDK 17 + Android SDK 34（`compileSdk = 34`，`minSdk = 24`）。

```bash
git clone https://github.com/maobao-ai/cat-keyboard.git
cd cat-keyboard
./gradlew assembleDebug
# 调试包输出：app/build/outputs/apk/debug/app-debug.apk

# 如需编译正式签名 Release 包，在根目录配置 keystore.properties 后执行：
./gradlew assembleRelease
# 正式包输出：app/build/outputs/apk/release/app-release.apk
```

---

## 📄 开源协议与品牌声明

- 本仓库源代码采用 [Apache License 2.0](LICENSE) 开源协议；归属声明见 [NOTICE](NOTICE)，第三方离线词库与依赖库合规致谢详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)（同时内置于 App 首页「开源许可」弹窗）。
- **商标与品牌资产保留所有权利**：「MaobaoCat」「猫包输入法」「Maobao AI」、官方 App 图标及 `@maobao_ai` 品牌标识不属于开源授权范围，禁止未经许可用于冒充官方应用分发或上架应用商店。
