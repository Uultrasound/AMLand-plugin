# AMLand —— Apple Music 播放页横屏（AM++ 插件版）

给 Apple Music 安卓版补上「播放页横屏」：竖屏播放页的三点菜单里多一项 **横屏模式**，打开后播放页转成横屏，歌词按新的视口重新排布；点右下「队列」时，右栏切成 iPad 风格的双栏播放队列。离开播放页（收起面板 / 返回列表）自动转回竖屏。

这是 **AM++（[Zennmn/AM-plus-plus](https://github.com/Zennmn/AM-plus-plus)）插件**，通过 AM++ 的插件 SDK 注入，不需要额外的框架。

## 功能

- **横屏开关**：注入到 Apple Music 原生歌曲菜单，作为列表最后一项「横屏模式 已开启/已关闭」，副标题实时反映状态，图标为插件自绘。
- **横屏播放页**：横屏下播放页为左右双栏 —— 左侧专辑封面 / 标题 / 进度 / 播放控制，右侧实时歌词。
- **歌词视口重排**：横屏下把歌词整体上移并对 `lyrics_main_content` 做 `setClipBounds` 裁切，顶部对齐封面下沿、底部让出播放控制条，不遮挡控件、竖屏不受影响。
- **横屏队列页（仿 iPad 双栏）**：横屏下点右下「队列」，队列面板只驱动插件自己的右栏，不切 AM 原生 QUEUE pane；左栏按原生歌词展开/收起的节奏让位，队列行铺满整列，关掉或离开播放页自动还原。
- **分辨率自适应**：面板宽度、按钮命中区、歌词视口、翻译键位置都按实际屏幕尺寸与控件坐标计算，不写死像素；已在 1080p / 1.5K / 2K / K80U 2772×1280 上实测。
- **操作细节**：横屏左栏「无损」徽标自动缩小，避免压到时间轴；歌词 / 队列按钮带按下反馈（透明度、轻微缩放和触感）。
- **自动回正**：离开播放页（面板收起、返回列表、切后台再回来已不在播放页）时，等收起动画播完再转回竖屏，不与动画抢帧。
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

## 截图

| 竖屏播放页菜单 | 横屏播放页 |
| --- | --- |
| ![菜单](docs/images/menu.webp) | ![横屏](docs/images/landscape.webp) |

## 兼容性

| 项目 | 要求 |
| --- | --- |
| Apple Music | **Google Play 版** `com.apple.android.music`，7.0.3（versionCode 1626）实测通过 |
| 宿主框架 | AM++ 插件 SDK **v1**（`dev.amenhancer.module` 1.7.1 / 1.7.2 实测；1.7.3 及之后见下） |
| 系统 | Android 8.0+（`minAndroidApi 26`），实测 Android 17 |
| 分辨率 | 横屏宽度 2400 / 2712 / 3200 px 档位实测通过；横屏 `wdp < 600` 时宿主走手机版单栏布局，插件会跳过队列面板 |

> AM++ 官方目前只适配 Google Play 版 Apple Music，本插件同样只保证 Play 版；其它渠道包（如国区/第三方分发）类名与资源可能不同，未做验证。

### AM++ 1.7.3 及之后版本 —— 液态玻璃转屏崩溃

- **与 Apple Music 版本无关，只看 AM++ 版本。** AM 7.0.3 配 AM++ 1.7.1 / 1.7.2 正常；换成 AM++ 1.7.3 及之后的任何版本，只要开着「播放页液态玻璃」，在播放页内横屏 → 竖屏必崩，**7.0.3 上同样复现**。也就是说降低 Apple Music 版本躲不掉，只有关液态玻璃或退回 AM++ 1.7.2 有效。
- 不装本插件、只用系统级强制横屏同样复现，所以和插件无关。
- 崩溃栈：`Unable to destroy activity` ← `handleRelaunchActivityInner` ← `FragmentContainerView.removeView` ← `dispatchDetachedFromWindow` NPE（null child），**栈里没有本插件的帧**。
- 成因在 AM++ 的「平板播放器」改动：它把视图塞进 `FragmentContainerView`，转屏走 relaunch 销毁时宿主遍历子 View 做 remove，碰到已 detach 或 parent 不是自己的子 View 就 NPE。
- 规避：关闭「播放页液态玻璃」，或留在 AM++ 1.7.1 / 1.7.2。**截至最新版仍未修复**，插件侧无法兜住。

### Apple Music 7.1.0 beta —— 当前版本未适配

- **现在这条线（1.3.2）只测过 7.0.3。** 它是从 1.3.1 蓝本长出来的，不含 7.1.0 的任何入口修补。
- 7.1.0 上的症状：竖屏播放页三点菜单里不会出现「横屏模式」。原因有两处 —— `common.actionsheet.t` / `common.actionsheet.e` 两个类被删、数据源搬到混淆类 `jh`；`BottomSheetBehavior` 的 `state` 字段从 `n0` 改名，旧逻辑读不到值、按 0 判成「已收起」，门禁直接跳过挂载。
- 1.3.2 分支曾做过入口修补（门禁放宽成「只跳过明确收起/隐藏」、按实例反射挂 `getItemCount` / `getItemAtIndex`、200ms 补挂），但该分支连同 1.3.3~1.3.6 一起废弃，**未合并回当前线**。
- 即便把入口补丁移植回来，还会撞上上面那节说的 AM++ 液态玻璃转屏崩溃（那个问题跟 7.1.0 无关，AM++ 1.7.3+ 在任何 AM 版本上都会犯）。
- 结论：想用 7.1.0 = 先移植入口补丁（小改动，但要真机验证）+ 规避 AM++ 1.7.3 的崩溃。**目前没有实测组合**，别当已支持。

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
- 播放页判定读 `BottomSheetBehavior` 的 `state`：`3` 展开=播放页，`4/5` 收起/隐藏=离开。宿主每次发版都可能重排这个字段名（`n0`→`k0`），属 D 级锚点，见 [DEV-NOTES](docs/DEV-NOTES.md)。
- 横屏由 `Activity.setRequestedOrientation(SCREEN_ORIENTATION_LANDSCAPE)` 驱动；`sWant` 期间拦截宿主把方向改回竖屏的调用。
- 队列面板自绘（1.2.0 起不再切 AM 的 `QUEUE` pane）：面板宽度取左栏实际宽度停靠到右栏；若宿主自己把原生 pane 展开了，插件只同步它的材质，不接管它的行为。
- 离开判定分三层：逐帧探针（`Choreographer`，连续 4 帧离开展开态）→ 等收起动画停下（state 不再是 `1/2`）→ 转竖屏。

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

插件只在必要时工作：横屏期间逐帧探针每 3 帧采样一次（一次缓存的字段读取）；无横屏时轮询 1500ms；不 hook 绘制/绑定类高频方法，不注册常驻 ViewTreeObserver，不做整树遍历；日志时间格式化复用 `ThreadLocal`。队列定位只在面板打开/尺寸变化时做，不在每帧扫描。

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

- [ ] 横屏 `wdp < 600`（如 720p 宽度）时宿主没有平板双栏布局，队列面板不可用；这是宿主布局分支，不是插件能凭空造出来的，暂不强行适配。
- [ ] 平板/折叠屏未适配（Apple Music 有独立 tablet 分支，本插件不碰）。
- [ ] 插件设置页还是原生 View，未使用 AM++ 推荐的 Miuix 组件。
- [ ] 首次进入播放页时状态判定有一次 1.5s 保护窗口，期间不会误判离开。

## 许可

[MIT](LICENSE)。与 Apple、Apple Music、AM++ 项目均无隶属关系，仅为个人使用的第三方插件。
