# 开发交接

给下一个改这份代码的人（包括几个月后的自己）看的。用户文档看 [README](../README.md)，每版改了什么看 [CHANGELOG](../CHANGELOG.md)，这份只写「为什么」和「别踩哪些坑」。

**更新规矩**：每次发版，同步更新本文的「当前状态」「验证状态」「待办」三节。过期的手册比没有更坑。

## 当前状态

| 项目 | 值 |
| --- | --- |
| 对外最新版 | `2.2.0`（versionCode `2200`，定版自 2119 回滚版；产物 `dist/amland-2.2.0.zip`，123,765 B，sha256 `4c974132…3918`） |
| 工作树 | 本地目录名是历史遗留（`AMLand-1.4.1-bgfix`），实际版本以 `plugin.json` 为准 |
| 本地已构建未发布 | 无（2.2.0 已定版；2.1.8 的 2109–2119 都是未对外发布的候选，最终收口为 2.2.0 / 2200） |
| 基线组合 | Apple Music **7.1.0**（versionCode 1635）+ AM++ **1.7.5**（versionCode 125） |

### 版本号坑

1.4.x / 1.5.x 是开发期的内部编号（1.4.0 背景修复 → 1.4.1 删刷黑 → 1.5.0 磨砂 → 1.5.1 去描边 → 1.5.2 换歌联动 → 1.5.3 版本门禁），**从未对外发行**，内容已全部并入 `1.3.2`。CHANGELOG 底部「内部迭代记录」留着明细，别再拿这些号当发布版本。

另一个坑：曾有过一个也叫 `1.3.2` 的包（85,615 B，入口修复版，随 1.3.3~1.3.6 一起废弃），和现在发布的 `1.3.2`（87,244 B）不是同一个东西。有人报 `1.3.2` 的问题，先问包大小。

`1.3.3` 那条线最终没有发行（87,668 B 那个包和旧树里废弃的 `1.3.3`（85,645 B）号相同、内容无关）。**2.0.0 是从 `1.3.1` 蓝本另起的一条线长出来的**（所以工作树叫 `1.4.1-bgfix`），但 1.3.3 的歌词下界修复（`lyricBottomTop` 改量右下按钮排实际顶边）已经并入，代码里带 `1.3.3：` 注释。

`1.6.0`～`1.6.58` 同样是内部迭代号，**从未单独发行**，内容全部并入 `2.0.0`；其中 `1.6.56` / `1.6.57` 的让位方案试过后回滚，没有进入这一版。别再拿 1.6.x 当可下载版本对外说。

`2.1.8` 的 `2109`–`2119` 是一串未对外发布的候选（共用 `versionName=2.1.8`，靠 `versionCode` 递增区分），最终收口为 **`2.2.0` / `2200`**（= 2119 回滚版定版）。以后再加版本按 `2.2.0 → 2200`、`2.2.1 → 2201` 同步改，别再沿用 21xx 的候选编号。

## 验证状态

| 版本 | 状态 |
| --- | --- |
| 1.3.2 | 真机跑过（K80U / AM 7.0.3 / AM++ 1.7.1），横屏、队列、磨砂、换歌联动均确认 |
| 2.0.0 | 两台真机跑过（K80U 2772×1280 + 另一台 / AM 7.1.0(1635) / AM++ 1.7.5(125)）：横屏、队列面板、磨砂、切后台回来保持横屏、转屏反复不闪退、面板连开 7 次均 `items=106`，均确认 |
| 2.0.1 | 仅构建通过，未上机。改动见 CHANGELOG：主页 tick 门控 / FM 缓存形状判定 / detach 冻结门 / 菜单期停重活 / toggle 防御性调整 |
| 1.3.3 | 未发行，仅构建通过。旧线遗留，勿再发布 |
| 2.2.0 | **定版（2026-12-24）**：`versionCode 2200`，内容 = 2119 回滚版（`classes.dex` sha256 `fc1a56a5…aaf6` 与 2119 候选一致）。验收组合：K80U / AM 7.1.0(1635) / AM++ 1.7.5(125) / AMLand 2.2.0 —— 横屏保持、裸退自动竖屏、MV 页音量条与间距、MV/全屏页按需预热开队列、圆角面板/吸顶条/隐藏历史行均按 2113 验收基线；**打开队列默认停在列表最上方，不含任何自动定位逻辑**（2109–2118 的候选均已并入或回滚，未单独发行） |

「构建通过」只代表 javac + D8 + zip 没报错，不代表能跑。上机最小检查：竖屏进播放页看菜单有没有「横屏模式」→ 转横屏 → 开队列看材质 → 连切三首看底色跟不跟 → 返回确认没黑幕 → 浅色模式进搜索页确认不整页发黑。

## 已知问题

| 问题 | 根因 | 现状 |
| --- | --- | --- |
| AM 7.1.0 上菜单里没有「横屏模式」（1.3.x 时代） | 新版删掉了 `common.actionsheet.t/e`，数据源搬到混淆类 `jh`；`BottomSheetBehavior.state` 字段从 `n0` 改名，旧逻辑读到 0 判成「已收起」，门禁直接跳过挂载 | **2.0.0 已适配**：门禁不再按固定字段名判定，见上文锚点策略。仅 Play 版验证 |
| 横屏歌词上下沿错位，最后一行只剩顶横 | 找不到翻译键（`tr=false`）时下界退回 `18.6% × 屏高`，在 K80U 上是 238px，正好切在一行字中间 | 已修：`lyricBottomTop` 优先量右下按钮排（`controls` / `player_controls`）的实际顶边，量不到才退回 18.6%。2.0.0 已包含；宿主再改布局仍可能复发，日志看 `lyric bottom top(id)=` |
| AM++ 1.7.3 及之后（含最新版，2026-12 确认未修）+ 开液态玻璃，播放页内横→竖闪退 | 1.7.3 的平板播放器往 `FragmentContainerView` 里加视图，销毁时留下空子视图 → `Unable to destroy activity`。栈里没有插件的帧 | 与 AM 版本无关：7.0.3 + 1.7.1/1.7.2 正常，但 7.0.3 + 1.7.3+ 一样崩，降 AM 版本躲不掉。不装本插件、仅系统强制横屏同样复现 → 与我们无关。插件侧兜不住。规避：关液态玻璃或退 1.7.2 |
| 弹「冲突详情：多个注册可能修改同一目标 … Activity.onResume()」 | 我们和 AM++ 内置的 `hle.metadata-lifecycle.activity` 都 hook 了 `Activity.onResume` | 提示而已，关掉即可，不影响功能 |
| 退出播放页偶尔不回正 / 回竖屏黑幕残留 | 历史问题，未定位 | 未验证在当前版本是否复现 |
| 国行版（及第三方分发渠道）装上去没反应 | 与 Play 版是两套独立构建：签名、R8 映射、资源裁剪、内置服务都不同。而且 **AM++ 本身在国行版上就不生效**，用户连前置条件都满足不了 | 不支持，不做适配。README 已声明只保证 Play 版 |

## 废弃方案（别重走）

**1.3.3~1.3.6 那一批转场/退出/销毁改动全部作废。** 当初是在「AM 7.1.0 有 bug」的错误假设下做的：`toggle` try/catch、`onStop` 撤幕、`Activity.onDestroy` hook、看门狗、按继承链 hook `onDestroy`、在 `FragmentContainerView.removeView` 上吞异常、销毁期不碰视图树。

真实根因是 **AM++ 1.7.3 自己**（关掉 AM++ 就不崩，逐版本回退确认 1.7.3 必崩、1.7.2 正常）。所以这些改动不仅无效，还会掩盖问题。方向已定：不修宿主的 bug、不吞异常、不按继承链乱 hook。

其余废弃项：

- `TransitionContainer` 重构版
- 清队列逻辑：`header_queue_section` / `ACTION_CLEAR_QUEUE_SECTION` / `H0(0)`，任何版本都不要重新引入
- 1.5.3 的宿主版本门禁（读 `versionCode` > 1626 就挡），代码已移除。要恢复只需三步：读 `PackageInfo` 缓存 `versionCode`、`attachRow` 里把副标题换成「未适配」、`toggle` 开头拦截并 Toast，约 20 行
- **1.6.56 / 1.6.57 的「无歌词歌曲几何让位」**：量封面中心去位移 `player_container`，目标点按 `屏宽 × 0.235` 算错了（AM++ 自己的分栏是 4:3，正确值是 `2/7`），结果有歌词时也跟着动，而 `player_controls` 在播放页 fragment 之外根本没动。已整块删除，回滚后 `classes.dex` 与 1.6.55 逐字节一致

## 锚点策略

宿主每次更新都会重新打包，R8 映射随机重排。所以锚点按稳定性分成四级，**新代码禁止把 D 级名字当唯一锚点**：

| 级别 | 类型 | 例子 | 稳定性 |
| --- | --- | --- | --- |
| A | 资源 id | `lyrics_main_content`、`artwork_container`、`player_root`、`player_fragments_host`、`audio_badge_with_text` | 不参与混淆，跨版本稳 |
| A | 框架/系统方法 | `Activity#onCreate/onResume/onStop`、`setRequestedOrientation`、`Choreographer`、`Window` | 稳 |
| B | androidx 公开 API | `BottomSheetBehavior.getState()` 及常量 3/4/5、`RecyclerView.Adapter`、`Fragment#onViewCreated` | 稳，且 consumer rules 会保留 |
| C | 结构特征 | 继承链扫描、方法签名匹配、实例反射挂 `getItemCount`/`getItemAtIndex` | 较稳，大重构才会失效 |
| D | 混淆名 | `com.apple.android.music.common.actionsheet.*`、`CommonHeaderCollectionItem`、字段 `n0`/`k0`/`mState`、类 `jh` | 每次发版都可能变，只做兜底并打日志 |

优先级从高到低。7.1.0 的教训就是门禁把 C 级锚点写成了 D 级字段名，宿主一改字段就整条链断掉。

## 待办

按优先级，都不着急：

- [ ] 消除打开队列面板首帧那条 `Scrapped or attached views may not be recycled`。1.6.44 / 1.6.48 / 1.6.49 三代屏蔽手段都没真正生效（没有 `rv: detach throwable swallowed` 日志佐证），现在靠 260ms 重试兜住
- [ ] 无歌词歌曲展开队列时左栏不位移（右栏盖住封面和底部控件）。1.6.56 / 1.6.57 试过几何让位，已回滚；重做前先把 decor 下几层的 id + bounds 打出来，别再猜 `player_container` / `player_controls`
- [ ] `BottomSheetBehavior` 状态改走 `getState()`，字段反射降级为兜底 —— 零风险
- [ ] ActionSheet 不再认 FQCN，改 hook `Fragment#onViewCreated` + 按视图里的列表 id 筛选
- [ ] 菜单行彻底模板化：取数据源里真实一行的 `getClass()` 当模板
- [ ] 文件选择器/分享入口如果后续要加，注意 AM++ 设置页推荐的是 Miuix

## 代码地图

行号不可靠（每次改都变），按函数名搜：

- `LandscapeCore.java` —— 全部业务逻辑。`compat/` 是把 AM++ `PluginHooks` 包成 Xposed 风格 API 的垫片，见 [ARCHITECTURE](ARCHITECTURE.md)
- `attachRow` / `hookClick` —— 三点菜单注入与点击
- `tick()` —— 500ms 主循环，内部调 `maybeRefreshFrosted`
- `uiTweak` —— 歌词视口 `translationY` + `setClipBounds`，下界在 `lyricBottomTop`
- `ipqEnsurePanel` —— 自绘队列面板
- `dropPrewarmFragment0` / `issueRemoveTx` / `defusePrewarmFragment` —— 预热 fragment 的拆除链路（2.0.0）
- `ensureFmSaveFilter` / `stripPrewarmFromState` —— 把 `amland_prewarm` 从 FragmentManager 保存态里剔掉，防转屏恢复时「找不到容器 id」
- `frostSourceId` —— 每 120ms 取封面 View，现带 `sFrostArtRef` 缓存 + 每 8 轮一次原 DFS 校准
- `styleNativeQueueMaterial` —— 原生 pane 材质，`fresh` 判定里比对 `sMatKey`
- 磨砂材质全套集中在 `resetRow()` **之前**：`buildFrostedState` / `applyFrostedPanel` / `frostSource` / `frostBlur` / `boxBlurPass` / `frostedKey` / `coverSignature`

> `ARCHITECTURE.md` 里的 hook 表写于 1.3.1，仍是 `common.actionsheet.t/e` + 字段 `n0` 那套旧锚点，已经部分失效。以本文的锚点策略为准。

## 构建与发布

```bash
cd <worktree>
AMPP_SRC=<旧树>/.cache/am-plus-plus/plugin-api/src/main/java \
JDK=$HOME/.cache/amland/jdk17 \
SDK=$HOME/.cache/amland/sdk \
./build.sh
# 产物 dist/amland-<ver>.zip
```

新工作树没有 `.cache`，**必须显式传 `AMPP_SRC`**，否则脚本会去 clone 一份。`versionName` 与 `versionCode` 必须同步（1.3.2 → 1302、2.0.0 → 2000）。

发布走「一次性 GitHub Actions workflow + CDN 预构建包」：GitHub connector 没有创建 Release/tag/asset 的能力，所以把源码包和 zip 传到 CDN，workflow 里下载、校验 sha256、`softprops/action-gh-release` 建 Release，跑完即弃。参考 `.github/workflows/publish-1.3.2.yml`。

校验包内容：

```bash
unzip -o dist/x.zip code.jar && unzip code.jar
$SDK/build-tools/35.0.0/dexdump -d classes.dex | grep -c "<关键字符串>"
unzip -p dist/x.zip plugin.json | grep version
```
