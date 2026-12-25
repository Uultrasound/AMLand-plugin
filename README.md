# AMLand —— Apple Music 播放页横屏（AM++ 插件版）

给 Apple Music 安卓版补上「播放页横屏」：竖屏播放页的三点菜单里多一项 **横屏模式**，打开后播放页转成横屏，歌词按新的视口重新排布；点右下「队列」时，右栏切成 iPad 风格的双栏播放队列。离开播放页（收起面板 / 返回列表）自动转回竖屏。

这是 **AM++（[Zennmn/AM-plus-plus](https://github.com/Zennmn/AM-plus-plus)）插件**，通过 AM++ 的插件 SDK 注入，不需要额外的框架。

## 功能

- **横屏开关**：注入到 Apple Music 原生歌曲菜单，作为列表最后一项「横屏模式 已开启/已关闭」，副标题实时反映状态，图标为插件自绘。
- **横屏播放页**：横屏下播放页为左右双栏 —— 左侧专辑封面 / 标题 / 进度 / 播放控制，右侧实时歌词。
- **歌词视口重排**：横屏下把歌词整体上移并对 `lyrics_main_content` 做 `setClipBounds` 裁切，顶部对齐封面下沿、底部让出播放控制条，不遮挡控件、竖屏不受影响。
- **横屏队列页（仿 iPad 双栏）**：横屏下点右下「队列」，队列面板只驱动插件自己的右栏，不切 AM 原生 QUEUE pane；左栏按原生歌词展开/收起的节奏让位，队列行铺满整列，关掉或离开播放页自动还原。右栏队列是带 24dp 左侧圆角的材质面板，宿主队列的吸顶条（显示「历史记录 / 继续播放 / 队列」段名的那一行）搬进面板钉死显示，「历史记录 / 清除」行与残留细分隔线一并隐藏。
- **横屏 MV / 全屏页保持横屏**：MV 正在播（`video_surface` 活跃）或全屏视频页时保持横屏，不误转竖屏；从播放页裸退回主页 / 收起成迷你播放条时，按播放页根视图 `player_root` 的实际可见面积判定「已经离开」再自动转回竖屏；切后台再回来仍在播放页则继续保持。
- **MV 页音量条 / 间距**：横屏 MV / 全屏页只跑轻量 UI 修补（音量徽标缩放、播放控制与音量条下移、播放行间距、音量条防压兜底），不动歌词重排那套重活，避免把 MV 页的控件拉回默认位置。
- **MV / 全屏页开队列**：显式点「队列」时走插件自有的按需离屏预热（`amland_prewarm` 合成队列 fragment），不拉起宿主原生 QUEUE pane、不替换 `player_fragments_host` 当前页；只有按需预热真的失败才兜底宿主原生队列并同帧隐藏队列壳。
- **分辨率自适应**：面板宽度、按钮命中区、歌词视口、翻译键位置都按实际屏幕尺寸与控件坐标计算，不写死像素；已在 1080p / 1.5K / 2K / K80U 2772×1280 上实测。
- **操作细节**：横屏左栏「无损」徽标自动缩小，避免压到时间轴；歌词 / 队列按钮带按下反馈（透明度、轻微缩放和触感）。
- **自动回正**：离开播放页（面板收起、返回列表、切后台再回来已不在播放页）时，等收起动画播完再转回竖屏，不与动画抢帧；是否「还在播放页」看 `player_root` 的实际可见面积（≥30% 高、≥25% 宽且祖先链不透明），不再只看 `PlayerMainFragment` 是否 attached。
- **日志导出**：内置环形日志缓冲，可一键导出到 `Download/amland/amland-<时间>.log`。

## 1.2.0 队列交互

- 队列面板改为原位 280ms 线性淡入/淡出，开合与 AM 原生歌词展开/收起同一节奏。
- 打开队列时歌词文字先透明，面板盖住右栏后再恢复；关闭时先隐藏歌词再让 AM++ 动画收起。
- 左栏播放页保持 SONG 状态，不再切原生 QUEUE pane，不会出现双封面、整页位移或队列页残影。

## 1.0.37–1.0.44 修掉的交互问题

- **队列面板圆角**：面板和右侧幕布共用同一套 24dp 左侧圆角与渐变灰材质，圆角缺口里不再露出直角灰块。
- **K80U 播放键贴「无损 / Dolby Atmos」**：1280 高、520dpi 机型把播放/上一首/下一首整行再下移 10dp，与随机/循环同一条中线；1080p 的 K40s 不触发。
- **只留封面时开队列**：拍快照前先隐藏浮动按钮，快照里不再带旧歌词/队列按钮；开队列后整段会话保持快照，不再在约 2.6 秒时把整屏宽的 SONG 左栏放出来，避免封面跳到整屏居中、出现两份封面。
- **收回队列**：关闭时把同一张整屏快照恢复成整页盖住面板，面板原位淡出 120ms，不再横向滑出留下灰色竖条；面板拆掉和快照撤掉同一帧完成，不会出现「左快照 + 右实时页」的竖缝。
- **pane 状态**：队列开/关加 token 与序号，旧 PixelCopy/旧 500ms probe 直接丢弃；快速点 X、点封面、过场未收尾时不再把左栏切回 QUEUE 或停在历史记录页。

## 2.2.0 横屏与队列行为

- **MV / 全屏页保持横屏**：播放 MV（`video_surface` 上有活跃的宿主 `SurfaceTextureListener`）或处于全屏视频页时保持横屏；静态封面、歌词、暂停、缓冲、切后台回来只要还在播放页都不自动转回竖屏。
- **裸退回主页 / 迷你条自动竖屏**：按 `player_root` 的实际可见面积判定是否还在播放页（高 ≥30%、宽 ≥25%、祖先链 alpha >0.05），裸退到主页或只剩迷你播放条时自动转回竖屏；不会因为 `PlayerMainFragment` 还 attached 就误判为「还在播放页」。
- **MV 页音量条 / 间距**：MV / 全屏页只跑 `uiTweakMvLandscape`（音量徽标缩放 + 播放控制/音量条下移 + 播放行间距 + 音量条防压），不跑歌词裁剪/模糊那套重活，音量条不再被抬回默认位置。
- **MV / 全屏页开队列**：显式点队列时走插件自有的按需离屏预热（`amland_prewarm` 合成 `NewPlayerQueueViewFragment`），不切宿主原生 QUEUE pane、不替换 `player_fragments_host` 里当前 pane；只有按需预热失败（`sPrewarmFailed` 或 30×100ms 超时）才兜底宿主原生队列，并在关闭面板时回收合成 fragment。
- **右栏队列面板**：24dp 左侧圆角材质面板；宿主队列的吸顶条（显示当前段名——「历史记录」/「继续播放」/「队列」——的那一行）整体搬进面板钉死在标题下方，隐藏「历史记录 / 清除」行并清理残留细分隔线。
- **不做的**：打开队列默认停在列表最上方，**没有做「默认定位到继续播放」**（2.1.8/2117、2118 的定位尝试已全部回滚，见 CHANGELOG 与交接文档）。

## 截图

| 竖屏播放页菜单 | 横屏播放页 |
| --- | --- |
| ![菜单](docs/images/menu.webp) | ![横屏](docs/images/landscape.webp) |

## 兼容性

| 项目 | 要求 |
| --- | --- |
| Apple Music | **Google Play 版** `com.apple.android.music`；**基线组合：7.1.0（versionCode 1635）实测通过**（7.0.3 / 1626 亦可） |
| 宿主框架 | AM++ 插件 SDK **v1**；**基线组合：AM++ 1.7.5（versionCode 125）实测通过**（1.7.1 / 1.7.2 亦可；1.7.3 及之后见下） |
| 系统 | Android 8.0+（`minAndroidApi 26`），实测 Android 17 |
| 分辨率 | 横屏宽度 2400 / 2712 / 3200 px 档位实测通过；横屏 `wdp < 600` 时宿主走手机版单栏布局，插件会跳过队列面板 |

> 当前 2.2.0 的验收环境就是 **Apple Music 7.1.0（1635）+ AM++ 1.7.5 + AMLand 2.2.0**（REDMI K80 至尊版，2772×1280 横屏）。AM++ 官方目前只适配 Google Play 版 Apple Music，本插件同样只保证 Play 版；其它渠道包（如国区/第三方分发）类名与资源可能不同，未做验证。

### AM++ 1.7.3 及之后版本 —— 液态玻璃转屏崩溃

- **与 Apple Music 版本无关，只看 AM++ 版本。** 实测组合：AM 7.1.0（1635）+ AM++ 1.7.5 开着「播放页液态玻璃」时，播放页内横屏 → 竖屏必崩（`Unable to destroy activity`）；AM 7.0.3 配 AM++ 1.7.1 / 1.7.2 正常，换成 AM++ 1.7.3 及之后的任何版本、7.0.3 上同样复现。也就是说降低 Apple Music 版本躲不掉，只有关液态玻璃或退回 AM++ 1.7.2 有效。
- 不装本插件、只用系统级强制横屏同样复现，所以和插件无关。
- 崩溃栈：`Unable to destroy activity` ← `handleRelaunchActivityInner` ← `FragmentContainerView.removeView` ← `dispatchDetachedFromWindow` NPE（null child），**栈里没有本插件的帧**。
- 成因在 AM++ 的「平板播放器」改动：它把视图塞进 `FragmentContainerView`，转屏走 relaunch 销毁时宿主遍历子 View 做 remove，碰到已 detach 或 parent 不是自己的子 View 就 NPE。
- 规避：关闭「播放页液态玻璃」，或留在 AM++ 1.7.1 / 1.7.2。**截至 AM++ 1.7.5 仍未修复**，插件侧无法兜住。

### Apple Music 7.1.0 —— 已适配（2.0.0 起）

- 7.1.0（1635）从 **2.0.0** 起就是基线适配版本：入口不再依赖被删掉的 `common.actionsheet.t/e` 与固定字段名，播放页判定也不再只读 `BottomSheetBehavior` 的混淆字段（`getState()` 读不到时按可见面积/几何兜底）。
- 2.2.0 在 7.1.0（1635）+ AM++ 1.7.5 上验收通过：横屏保持、MV 页音量条/间距、MV 页按需预热开队列、圆角面板/吸顶条、裸退自动竖屏。
- 7.1.0 上仍需注意上面那节 AM++ 1.7.3+ 的液态玻璃转屏崩溃（那是 AM++ 的问题，与插件无关）。

## 安装

1. 先确认已装好 **AM++**，并在 AM++ 里启用。
2. 下载 Releases 里的 `amland-<version>.zip`（不要解压）。
3. AM++ →「插件」→ 右上角 `+` → 导入该 zip → 打开「下次启动启用」。
4. **重启 Apple Music**（AM++ 的插件启用/停用都在宿主重启后生效）。
5. 0.3.x 测试包的插件 ID 与 1.0.0 不同，AM++ 会当成两个插件；请先在 AM++ 里停用并删除旧的 `com.amland.landscape.plugin`，再导入 1.0.0。

## 使用

1. 竖屏进入播放页。
2. 点右下角 `⋯`，菜单最下方就是「横屏模式」，点一下即转横屏（副标题会变成「已开启」）。
3. 横屏下点右下角「队列」，右侧歌词列会切成播放队列；再点一次或点面板右上角 ✕ 收起。
4. 左滑/返回退出播放页，或把播放面板收起，会自动转回竖屏并把开关复位为关闭（一次开启只对当前这次播放页生效）。

## 构建

不需要 Gradle / Android Studio，`build.sh` 直接 javac + D8 + zip：

```bash
git clone https://github.com/Uultrasound/AMLand-plugin.git
cd AMLand-plugin
JDK=/path/to/jdk17 SDK=/path/to/android-sdk ./build.sh
# 产物：dist/amland-<version>.zip
```

依赖：

- JDK 17
- Android SDK：`platforms;android-35`、`build-tools;35.0.0`
- AM++ 的 `plugin-api` 源码（脚本会自动 clone 到 `.cache/am-plus-plus`，也可用 `AMPP_SRC` 指定）

也提供 GitHub Actions 工作流（`.github/workflows/build.yml`），打 tag 或手动触发即可产出 zip。

## 工作原理

- 插件入口 `LandscapePlugin`（`AmppPlugin` 子类），在 `onLoad` 里拿到宿主 `ClassLoader`，把全部 hook 注册进 AM++ 的 `PluginHooks`。
- `compat/` 是一层极薄的 API 兼容垫片：把 `XposedHelpers.findAndHookMethod / callMethod / newInstance`、`XposedBridge.hookMethod`、`XC_MethodHook` 映射到 `PluginHooks.hook(...)`，让已有的 hook 逻辑可以原样复用。
- 播放页判定（7.1.0 起）：优先读 `BottomSheetBehavior#getState()` 这个 B 级公开 API（`3` 展开=播放页，`4/5` 收起/隐藏=离开）；它被 R8 改名/不可用时退回“hook `setState` 的实录状态 + 字段值互相校验”，不再把 `state` 字段名当唯一锚点（7.1.0 里 `n0` 已经是尺寸值，见 [DEV-NOTES](docs/DEV-NOTES.md) 锚点策略）。「还在不在播放页」再叠加一层 `isPlayerPageForegroundVisible`：`player_root` 实际可见面积高 ≥30%、宽 ≥25%，祖先链 alpha >0.05，不只凭 `PlayerMainFragment` 是否 attached。
- 横屏由 `Activity.setRequestedOrientation(SCREEN_ORIENTATION_LANDSCAPE)` 驱动；`sWant` 期间拦截宿主把方向改回竖屏的调用。横屏保持统一看 `wantKeepLandscape`：横屏会话开启 + 仍在播放器上下文（`state` 3/4/6、或 `state<0` 且 `player_root` 前台可见、或顶层为 `FullScreenVideoActivity`、或 MV 页）就保持；真正离开播放器页或用户手动关闭才转回竖屏。
- MV 页判定 `mvPlaybackMarker`：`video_surface` 上挂着宿主自己的 `SurfaceTextureListener`（MV 为 `p89`）且 `artwork_image` 不可见；宿主播放模型（`PlayerMainFragment.M` 为 `MusicVideo`/`UploadedVideo`）只作后备。MV / 全屏页不跑 `maybePrewarmQueue`、`uiTweak` 重活，只跑 `uiTweakMvLandscape`。
- 队列面板自绘（1.2.0 起不再切 AM 的 `QUEUE` pane）：MV / 全屏页显式点队列时按需离屏预热一个合成 `NewPlayerQueueViewFragment`（`amland_prewarm`），预热就绪后把它的 `RecyclerView` 与吸顶条搬进右栏圆角面板；只有预热失败才 `ipqMvFallbackToNative` 兜底宿主原生队列并隐藏队列壳。面板宽度取左栏实际宽度停靠到右栏；若宿主自己把原生 pane 展开了，插件只同步它的材质，不接管它的行为。
- 离开判定分三层：逐帧探针（`Choreographer`，连续 4 帧离开展开态）→ 等收起动画停下（state 不再是 `1/2`）→ 转竖屏；`state` 不可用（MV 页等 `state=-1` 场景）时由 `player_root` 可见性与横屏会话状态兜底。

细节见 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)，性能相关见 [`docs/PERFORMANCE.md`](docs/PERFORMANCE.md)。**要改这份代码**，先看 [`docs/DEV-NOTES.md`](docs/DEV-NOTES.md)：版本号坑、废弃方案、锚点稳定性分级、待办都在那里。

### 分辨率自适应

所有几何量都从当前窗口和控件实测坐标推导，没有按某一台机器写死：

- 队列按钮命中区按评论/队列两颗按钮的实际坐标与尺寸计算；
- 队列面板宽度取左栏（`player_fragments_host`）当前宽度，高度取窗口可用高度；
- 歌词视口上/下界按封面、翻译键位置换算；
- 日志里会打印一行 `cfg: dpi=… wdp=… hdp=… swdp=… layout=… isTablet=…`，便于核对当前资源桶。

实测矩阵（`adb shell wm size` 改逻辑分辨率，dpi 固定 520）：

| 逻辑分辨率（竖屏） | 横屏尺寸 | 结果 |
| --- | --- | --- |
| 1440×3200（2K） | 3200×1440 | 通过；`panel 3200x1440`、右栏 `rv 1708x625` |
| 1220×2712（1.5K） | 2712×1220 | 通过；右栏 `rv 1440x515` |
| 1080×2400（1080p，K40s 440dpi） | 2400×1080 | 通过；右栏 `rv 1120x451` |
| 1280×2772（K80U 原生 520dpi） | 2772×1280 | 通过；`panel 1302x1280`、右栏 `rv 1302x1089` |
| 720×1600 | 1600×720 | 宿主 `wdp=492`，走手机版布局、无平板双栏，插件主动跳过队列面板 |

> 720p 不是插件算错，而是 Apple Music 在该宽度下不进入平板双栏布局；此时横屏播放页与歌词仍可用，只是没有 iPad 式队列。

### 性能取向

插件只在必要时工作：横屏期间逐帧探针每 3 帧采样一次（一次缓存的字段读取）；无横屏时轮询 1500ms；不 hook 绘制/绑定类高频方法，不注册常驻 ViewTreeObserver，不做整树遍历；日志时间格式化复用 `ThreadLocal`。队列面板只在打开时挂载一次（按右栏尺寸重测一次），不在每帧扫描。

实测（REDMI K80 至尊版，Android 17）：横屏静置 + 队列打开，`gfxinfo` Janky 0%，p50 7ms；插件自身没有可观测的周期性 CPU 尖峰。

## 调试

日志导出：插件设置页「导出日志到 Download/amland」，或

```bash
adb shell am broadcast -a io.github.uultrasound.amland.exportlog -p com.apple.android.music
adb pull /sdcard/Download/amland/
```

`adb logcat -s AMLand AppleMusicEnhancer` 也能直接看。更多见 [`docs/DEBUG.md`](docs/DEBUG.md)。

调试广播（仅调试构建/已开启调试开关时可用）：

```bash
adb shell am broadcast -a io.github.uultrasound.amland.dump -p com.apple.android.music
adb shell am broadcast -a io.github.uultrasound.amland.dbg --es cmd dump -p com.apple.android.music
```

## 已知问题 / Roadmap

- [ ] **打开队列默认停在列表最上方（第 0 位），未做「默认定位到继续播放」**。这是当前已知行为，不是 bug：2.1.8 里两轮定位尝试（按宿主原生 `u1(n+1, 0)` 语义、以及位置验证版）都因不稳定被整体回滚，2.2.0 不含任何自动定位代码（详见 [CHANGELOG](CHANGELOG.md) 的 2116/2119 条目）。
- [ ] 横屏 `wdp < 600`（如 720p 宽度）时宿主没有平板双栏布局，队列面板不可用；这是宿主布局分支，不是插件能凭空造出来的，暂不强行适配。
- [ ] 平板/折叠屏未适配（Apple Music 有独立 tablet 分支，本插件不碰）。
- [ ] 插件设置页还是原生 View，未使用 AM++ 推荐的 Miuix 组件。
- [ ] 首次进入播放页时状态判定有一次 1.5s 保护窗口，期间不会误判离开。
- [ ] AM++ 1.7.3 及之后（含 1.7.5）开着「播放页液态玻璃」时播放页内横→竖闪退：AM++ 的问题，插件侧兜不住，规避方法见上文「兼容性」。

## 问题反馈

**有 bug 或兼容性问题请直接发 [GitHub Issues](https://github.com/Uultrasound/AMLand-plugin/issues)**（附日志更好定位）。发之前请先确认用的是 Play 版 Apple Music 和最新 Release，并尽量带上：

1. **复现步骤**：从哪一页点的什么按钮、做过哪些操作、多久复现、是否必现（例如「横屏 MV 页 → 点队列 → 关掉再开」）。
2. **版本**：Apple Music 版本号（设置 → 关于，如 7.1.0 / 1635）、AM++ 版本号、AMLand 版本号（`plugin.json` 的 versionName / versionCode，或设置页显示）。
3. **已启用模块 / 插件清单**：AM++ 里启用的其它插件、LSPosed 模块（尤其是与本插件同时 hook 播放页的）；是否开了「播放页液态玻璃」。
4. **日志**：插件设置页「导出日志到 Download/amland」导出的 `amland-<时间>.log`，或 `adb logcat -s AMLand AppleMusicEnhancer` 的相关片段（从操作前抓到操作后 10 秒左右即可）；如果有闪退，再附 `adb logcat -b crash` 里的堆栈。

不是插件问题（比如上一条 AM++ 液态玻璃崩溃、或国行/第三方渠道包）也会在 Issue 里说明原因，方便后来人搜到。

## 许可

[MIT](LICENSE)。与 Apple、Apple Music、AM++ 项目均无隶属关系，仅为个人使用的第三方插件。
