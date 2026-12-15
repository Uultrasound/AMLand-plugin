# 开发交接

给下一个改这份代码的人（包括几个月后的自己）看的。用户文档看 [README](../README.md)，每版改了什么看 [CHANGELOG](../CHANGELOG.md)，这份只写「为什么」和「别踩哪些坑」。

**更新规矩**：每次发版，同步更新本文的「当前状态」「验证状态」「待办」三节。过期的手册比没有更坑。

## 当前状态

| 项目 | 值 |
| --- | --- |
| 对外最新版 | `1.3.2`（tag `v1.3.2`，Release 2026-12-08） |
| 工作树 | 本地目录名是历史遗留（`AMLand-1.4.1-bgfix`），实际版本以 `plugin.json` 为准 |
| 本地已构建未发布 | `1.3.3`（歌词下界改成实测，见下文） |
| 基线组合 | Apple Music **7.0.3**（versionCode 1626）+ AM++ **1.7.1** |

### 版本号坑

1.4.x / 1.5.x 是开发期的内部编号（1.4.0 背景修复 → 1.4.1 删刷黑 → 1.5.0 磨砂 → 1.5.1 去描边 → 1.5.2 换歌联动 → 1.5.3 版本门禁），**从未对外发行**，内容已全部并入 `1.3.2`。CHANGELOG 底部「内部迭代记录」留着明细，别再拿这些号当发布版本。

另一个坑：曾有过一个也叫 `1.3.2` 的包（85,615 B，入口修复版，随 1.3.3~1.3.6 一起废弃），和现在发布的 `1.3.2`（87,244 B）不是同一个东西。有人报 `1.3.2` 的问题，先问包大小。

同理，现在这个未发布的 `1.3.3`（87,668 B）和旧树里废弃的 `1.3.3`（85,645 B）号相同、内容无关。

## 验证状态

| 版本 | 状态 |
| --- | --- |
| 1.3.2 | 真机跑过（K80U / AM 7.0.3 / AM++ 1.7.1），横屏、队列、磨砂、换歌联动均确认 |
| 1.3.3 | 仅构建通过，**未上机**。要分别在 AM++ 1.7.1 和 1.7.2 上各看一次——错位是在 1.7.1 上实测复现的，1.7.2 换了 LyricKt，行高行距不同，可能还有别的边界 |

「构建通过」只代表 javac + D8 + zip 没报错，不代表能跑。上机最小检查：竖屏进播放页看菜单有没有「横屏模式」→ 转横屏 → 开队列看材质 → 连切三首看底色跟不跟 → 返回确认没黑幕 → 浅色模式进搜索页确认不整页发黑。

## 已知问题

| 问题 | 根因 | 现状 |
| --- | --- | --- |
| AM 7.1.0 beta 上菜单里没有「横屏模式」 | 新版删掉了 `common.actionsheet.t/e`，数据源搬到混淆类 `jh`；`BottomSheetBehavior.state` 字段从 `n0` 改名，旧逻辑读到 0 判成「已收起」，门禁直接跳过挂载 | 未适配。1.3.2 分支曾写过入口补丁，随废弃分支丢弃，未合并 |
| 横屏歌词上下沿错位，最后一行只剩顶横 | 找不到翻译键（`tr=false`）时下界退回 `18.6% × 屏高`，在 K80U 上是 238px，正好切在一行字中间 | 1.3.3 已修（改成实测右下按钮排顶边），未发布 |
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

按优先级，都不着急（作者在备考，7.1 正式版出来前不动）：

- [ ] 发 1.3.3（歌词下界修复），上机验一遍再发
- [ ] `BottomSheetBehavior` 状态改走 `getState()`，字段反射降级为兜底 —— 零风险
- [ ] ActionSheet 不再认 FQCN，改 hook `Fragment#onViewCreated` + 按视图里的列表 id 筛选
- [ ] 菜单行彻底模板化：取数据源里真实一行的 `getClass()` 当模板
- [ ] 7.1.x 适配：等正式版、等 AM++ 修掉崩溃，再按上面三级锚点一次性重做
- [ ] 文件选择器/分享入口如果后续要加，注意 AM++ 设置页推荐的是 Miuix

## 代码地图

行号不可靠（每次改都变），按函数名搜：

- `LandscapeCore.java` —— 全部业务逻辑。`compat/` 是把 AM++ `PluginHooks` 包成 Xposed 风格 API 的垫片，见 [ARCHITECTURE](ARCHITECTURE.md)
- `attachRow` / `hookClick` —— 三点菜单注入与点击
- `tick()` —— 500ms 主循环，内部调 `maybeRefreshFrosted`
- `uiTweak` —— 歌词视口 `translationY` + `setClipBounds`，下界在 `lyricBottomTop`
- `ipqEnsurePanel` —— 自绘队列面板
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

新工作树没有 `.cache`，**必须显式传 `AMPP_SRC`**，否则脚本会去 clone 一份。`versionName` 与 `versionCode` 必须同步（1.3.2 → 1302，1.3.3 → 1303）。

发布走「一次性 GitHub Actions workflow + CDN 预构建包」：GitHub connector 没有创建 Release/tag/asset 的能力，所以把源码包和 zip 传到 CDN，workflow 里下载、校验 sha256、`softprops/action-gh-release` 建 Release，跑完即弃。参考 `.github/workflows/publish-1.3.2.yml`。

校验包内容：

```bash
unzip -o dist/x.zip code.jar && unzip code.jar
$SDK/build-tools/35.0.0/dexdump -d classes.dex | grep -c "<关键字符串>"
unzip -p dist/x.zip plugin.json | grep version
```
