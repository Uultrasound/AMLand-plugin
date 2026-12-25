## 2.2.0

- **定版发布（versionCode 2200，由 2119 候选定版而来）**：2.2.0 = 2119 回滚版的定版。按仓库惯例 `2.1.0=2100`，本版 `versionName=2.2.0` / `versionCode=2200`；**行为代码与 2119 完全一致，未新增任何队列定位逻辑**。
  - 横屏 MV / 全屏页：保持横屏（不误转竖屏），裸退播放器页到主页/迷你播放器时自动回竖屏；音量条与播放控制间距由 `uiTweakMvLandscape` 修正。
  - 横屏 MV / 全屏页显式点队列：走插件自有按需预热（`ipq: MV/fullscreen explicit open -> on-demand prewarm (host pane untouched)`，不切宿主 QUEUE pane、不动 `player_fragments_host`），失败时 `ipqMvFallbackToNative` 兜底原生队列并同帧隐藏队列壳。
  - 右栏队列：圆角面板、吸顶条（段名）搬入并钉死、隐藏「历史记录/清除」行、细分隔线清理；打开队列默认停在列表最上面，不做自动定位（2117/2118 的定位尝试已全部回滚，代码不在版本内）。
  - 普通横屏播放页继续走 `uiTweak` 原路径，队列点击代理/圆角材质与 2113 一致。

以下为 2.1.8 候选迭代记录（2.1.8 从未对外发布，最终以 2.2.0 / versionCode 2200 定版；versionCode 2119 的记录即本版行为内容）：

- 2.1.8 候选修订（versionCode 2119，覆盖真机已装的 2118 候选）：按用户要求**回滚 2117/2118 的全部队列定位改动**（不再动 Apple Music 宿主原生那一套：对反射宿主 adapter/LayoutManager 顾虑大），行为恢复到 **2113/2116 基线**——打开队列停在列表最上面，不做任何自动定位。移除的内容：`ipqApplyQueueAnchor` 及 `ipqAttach` 中 `styleQueueSections(rv)` 之后的调用、`ipqAnchorResetRound` / `ipqAnchorNativeBegin`（2117 的 ipqAnchorNativeBegin/Done）、`IpAnchorRun`、`ipqTopAdapterPos` / `ipqInvokePos` / `ipqRvDragging`、`ipqStickyText` / `ipqFirstRowText` / `ipqCurFirstRow` / `sIpqAnchorRv`、`ipqAnchorAdapterInts` / `ipqSectionGuess` / `ipqAnchorNativeN` / `ipqIsSectionStart` / `ipqSectionByType` / `ipqTypeMethod`、`ipqAnchorLM` / `allFields` / `ipqAnchorScrollMethod` / `ipqAnchorScrollTo`、`IPQ_SEC_CONT` / `IPQ_SEC_HIST` 常量，以及 `sQueueAnchor` / `sQueueAnchorN` / `sIpqAnchorSeq` / `sIpqScrollCache` / `sIpqPosCache` / `sIpqLmRef` 全部字段；全部 `ipq: anchor …` 日志（lm/native/step/round/found/hold/reapplied/skip/not found/scroll method）与 `ipq: rv rebind skipped` 日志一并删除；`ipqAttach` 的 rebind 块恢复 2116 形态（有 adapter 就无条件重绑），`styleQueueSections(rv)` 之后直接接 `startFrostPoll(act)`。复核：源码与 dex 中 `anchor` 只剩既有的 `lyrics anchor shift`（另有 2112 的 `anchors` 局部变量，与定位无关），`getDeclaredField("n")` = 0、`findSectionPos`/`scanAnchor` = 0（不回归死代码）。2113/2116 已验收项原样保留：MV/全屏页显式开队列走插件自有按需预热（`ipq: MV/fullscreen explicit open -> on-demand prewarm (host pane untouched)`）、`ipqMvFallbackToNative` 原生兜底、横屏保持、裸退回竖屏、音量条/间距（`uiTweakMvLandscape`）、圆角面板/吸顶/历史隐藏。2117（宿主原生语义 `u1(n+1,0)`）与 2118（位置验证+六次机会+不重绑）的代码已全部移出，失败要点留档在交接文档 §14.12/§14.13/§14.14。
- 2.1.8 候选修订（versionCode 2118，覆盖真机已装的 2117 候选）：修 2117 实测的两处问题——① 定位只有一次性有效（第一次打开到位，关掉再开就不定位）；② 落点仍在列表最顶端。用户录屏现场（Taylor Swift《Welcome To New York》横屏，打开队列后右栏顶部吸顶条是「队列」/右侧「清除」，列表首行 Blank Space、Style，再往下才是「继续播放 / 来自 1989」段头）证明两件事：**落点等于「没滚动/滚动无效」**，不是「滚到历史段」；**顶部段名不一定是「历史记录」**（历史段为空时是「队列」），所以 2117 里任何「含『历史记录』才算被宿主拉回」的重贴判定必然失效。现在：① 定位成败一律用**最上沿行的适配器位置**（RecyclerView 上 `(View)->int` 候选 getChildAdapterPosition/getChildLayoutPosition/getChildPosition 在混淆包都改名，取所有候选返回值中的**最大值**，自动排掉 `ViewGroup.indexOfChild`），`top >= n` 即到位，段名文本只用于打日志，不再当门槛；② 改成**六次机会**（0/60/140/300/560/900ms）反复 `u1(pos,0)`，每次 40ms 后回读 top 位置，中间一次走 `pos=n`（段头贴顶）作第二候选；到位后最多 2 次校验式补滚，读到 `getScrollState()==1`（用户拖动）立即放手（`anchor stop (user dragging)` / `anchor reapply skipped (user moved)`）；③ **不再无条件重绑 adapter**：列表已有子 View 时只 `requestLayout`（日志 `ipq: rv rebind skipped kids=… items=…`），避免 `setAdapter(null)+setAdapter(ad)` 把滚动位置清 0、以及让宿主 adapter 的段索引（`yke.n` 只在 `w(List)` 里算）失效——这是「第一次到位、再开不定位」的主要来源；④ 每轮开队列复位 `sQueueAnchor/sQueueAnchorN/sIpqLmRef` 并递增序号（`ipqAnchorResetRound`），LayoutManager 每轮重新用 0 参 getter 解析（缓存只作兜底），不再让上一轮的 LM/位置串到这一轮；⑤ `n` 读到 0 或非法时先重试（8×120ms，列表可能刚 submit），仍不行才跳过，日志区分 `anchor skip reason=no-section-header n=-1`、`reason=no-section-after-first n=… guess=typewalk:… adapterInts=…`、`reason=no-items`、`no-layout-manager`、`no-scroll-method`；新增 `anchor step=k pos=… topBefore=… sticky=…` 与 `anchor step=k top=A->B hit=…`、`anchor found top=… n=… via=n+1|n`、`anchor not found top=…`。2113/2116 已验收项（MV 按需预热 `on-demand prewarm (host pane untouched)`、`ipqMvFallbackToNative` 兜底、横屏保持、裸退回竖屏、音量条/间距、圆角面板/吸顶/历史隐藏）不变；未重新引入 `findSectionPos`/逐位文本扫描。
- 2.1.8 候选修订（versionCode 2117，覆盖真机已装的 2116 候选）：按 **AM 宿主原生语义** 实现「打开队列默认定位继续播放」，不再做任何文本扫描。宿主做法（`am710/single/NewPlayerQueueViewFragment.java:906` onBottomSheetSlide 与 `:1220` onHiddenChanged 后 500ms 的 Runnable）就是 `s0.u1(adapter.n + 1, 0)`，`s0` 是 `LinearLayoutManager` 子类、`u1` = `scrollToPositionWithOffset`；`yke_QueueAdapter.java:318-328` 在 `super.w(list)` 前遍历 `if (item instanceof x39 && item.a != 0) { n = i; break; }`，即 **n = 第一个「非 0 段」section header 下标**，`n+1` = 继续播放段头后面第一首歌。2117 实现：① LayoutManager 改为结构发现（0 参 getter + 返回对象属 `androidx.recyclerview.widget.RecyclerView$n`/名字含 LayoutManager + 该对象上有 `(int,int)->void`），getter 拿不到时兜底扫 rv 字段，日志 `ipq: anchor lm <类名> via <getter|field>`；② 滚动方法按 `(int,int)->void` 取，优先宿主自用的 `u1`，其次 `y1`/`z1`，并用一次试调 + 首行文本变化判定 `ipq: anchor scroll method=<name> effective=<bool>`；③ `n` 先反射 adapter 的 `public int n`，拿不到再在 adapter 的 int 字段里按「0<v<items 且该位置 itemViewType 与前一位置不同」逐个校验，日志 `ipq: anchor native n=… items=… fieldVia=n|fallback:<字段名>|fallback:none`；④ 主路径 `u1(n+1,0)`，34ms 后读「吸顶条文本 + 列表最上沿行文本」，没出现「继续播放」再退 `u1(n,0)`（段头贴顶）作为第二候选，两轮都不命中仍按宿主原生主路径落地 `n+1` 并标 `via=n+1(host-native, marker-unseen)`；⑤ 防御：`items<=0`、`n<=0` 或 `n>=items`（prewarm 复刻列表可能只含历史段、没有非 0 段 header）时**完全不滚动**，打 `ipq: anchor skip reason=no-continue-section n=… items=… adapterInts=…`；⑥ 重贴只在「又回到历史记录段」时补，最多 2 次，用户自己滚到别的段一律不抢（`anchor reapply skipped (user moved)`）。2116 已验收项（MV 按需预热、`ipqMvFallbackToNative` 兜底、横屏保持、裸退回竖屏、音量条间距、圆角面板/吸顶/历史隐藏）不变；不重新引入 `findSectionPos`/逐位文本扫描。
- 2.1.8 候选修订（versionCode 2116，覆盖真机已装的 2115 候选）：**回退 2114/2115 的「打开队列默认定位继续播放段头」改动**，队列打开行为恢复成 2113（用户已验收）的等价状态——打开后停在列表最上面（历史记录段），不做任何自动定位。移除的内容：`ipqApplyQueueAnchor` 及其在 `ipqAttach` 中 `styleQueueSections(rv)` 之后的调用、`ipqAnchorLM`/`ipqScrollMethod`/`ipqScrollToPos`/`ipqAnchorCandidates`/`ipqAnchorBegin/Step/Probe/Hit/Miss`/`ipqAnchorRestore`/`ipqStickyText`/`ipqFirstRowText`/`ipqAdapterInts`/`ipqScheduleAnchorReapply` 全套、`sQueueAnchor`/`sQueueAnchorItems`/`sIpqScrollCache`/`sIpqLmRef`/`sIpqAnchorSeq` 等状态字段，以及 `prewarm: anchor deferred`、`anchor begin/probe/found/hold/reapplied/not found` 与 `diag open#… anchor=` 字段。`findSectionPos` 与旧的逐位 `scanAnchor` 维持删除状态（不回归死代码），rebind 后不做事先滚动（列表天然从 0 绑定，与 2113 视觉一致）。2113 已验收项全部原样保留：MV/全屏页显式开队列走插件自有按需预热（`ipq: MV/fullscreen explicit open -> on-demand prewarm (host pane untouched)`）、`ipqMvFallbackToNative` 原生兜底、横屏保持、裸退回竖屏、音量条/间距、圆角面板/吸顶/历史隐藏。
- 2.1.8 候选修订（versionCode 2115，覆盖真机已装的 2114 候选）：2114 的「默认定位继续播放段头」在横屏 MV 页实测失效（现场日志 `diag open#4 rv=1469x868 kids=5 items=35 vis=4 reuse=true sticky=0 anchor=-1 labels=[Dr. Jolin]…` + `ipq: anchor not found tried=35/35 items=35 cost=776ms`）。根因不在候选生成，而在**滚动本身是空操作**：AM 的 androidx 被 R8 整体混淆，`RecyclerView.getLayoutManager()` 的返回类型名是 `androidx.recyclerview.widget.RecyclerView$n`，旧 `scrollToPos` 按 `endsWith("LayoutManager")` 找 LayoutManager 永远匹配不到，于是 35 次探测全停在原位、每次都读到列表最上面那几行，最后还滚回 0。同样原因，`getItemViewType` 的方法名也被改成 `f(I)I`，按名字找必然拿不到类型，候选只能退化成全量逐位扫。现在：① LayoutManager 改为**结构发现**（不看方法名：0 参 getter + 返回类型属 `androidx.recyclerview.widget.RecyclerView$n`/名字含 LayoutManager + 该对象上有 `(int,int)->void` 滚动方法），滚动方法优先用宿主自己调用的 `LinearLayoutManager.u1(pos,0)`（即 `scrollToPositionWithOffset`），按 LM 类缓存；② 段起点候选按签名 `(int)->int` 找 adapter 的 itemViewType，并在宿主 adapter 上多个同签名方法里选「整列变化次数最少」的那个（避免误选「前 i 项里有几首歌」这类计数方法），变化过多则判定挑错、退回不依赖候选；③ 定位改为单调探测状态机：先按「上次缓存 + 段起点候选」逐个滚过去读文本（吸顶条 `sticky_header_container` 的文本 + 列表最上沿行文本，任一含「继续播放」即命中），候选全不中再「倍增找上界 + 二分收敛」，探测次数 ≤16、总时长 ≤1.8s；探测期间列表与吸顶条 INVISIBLE、结束统一恢复；④ 命中后 200/500/900ms 各校验一次，只有被宿主/AM++ 拉回去了才重贴（用户自己往上滚时不抢），日志 `anchor hold` / `anchor reapplied` 区分；⑤ 新增日志 `anchor begin … runs=N sticky=… adapterInts=…`、`anchor lm <LM类> via <getter>`、`anchor probe#k pos=… hit=… sticky=… first=…`（前 4 次），以及 `anchor found pos=… probes=… cost=…` / `anchor not found probes=…`；⑥ 每次打开带扫描序号，`ipqAttach` 重入时旧扫描自动退出。2113/2114 已验收的 MV 按需预热路径、横屏保持、裸退回竖屏、音量条/间距、圆角面板/吸顶/历史隐藏均未改动。
- 2.1.8 候选修订（versionCode 2114，覆盖真机已装的 2113 候选）：打开队列时默认定位到「继续播放」段头（此前一直停在最顶部的「历史记录」段）。根因有两处：`ipqAttach` 的 rebind 块在重挂 adapter 后硬编码 `scrollToPosition(0)`；而 `waitPrewarmReady` 用 `findSectionPos`（外部强 measure/layout，且离屏 rv 宽高常为 0）算出的 `sQueueAnchor` 基本恒为 -1，2.0.16 起就没人调用的 `scanAnchor` 也没接上，所以「默认定位继续播放」这条链路从未真正落地。现在：① 去掉 rebind 后的盲滚 0 与离屏 `findSectionPos`（只留 `prewarm: anchor deferred (panel scan) cache=…` 日志），不再破坏列表布局；② 新增 `ipqApplyQueueAnchor`，在 rv 真正挂进右栏、`adapterItemCount>0` 后定位段头：优先用缓存的 `sQueueAnchor` 先滚一次并校验首个可见行文本是否含「继续播放」，命中即用；不命中或没有缓存时扫描，候选位置由 adapter `getItemViewType` 的连续段起点生成（纯数据、无需 measure，长历史列表也只滚 2~12 步；拿不到类型时退化为前 40 条逐位扫），每步 16ms、总时长上限 1.2s，扫描期间列表 INVISIBLE、滚完再显示，最多只在打开时跑一次（不进 tick）；③ 命中后 200/500/900ms 各重贴一次，防止宿主/AM++ 打开后重排把滚动位置重置；④ 落点语义是「继续播放段头贴到列表可视区顶部」，历史段为空时天然停在 0。关闭时保留 anchor 缓存，重开时靠文本校验判断段结构是否变化（变化则重扫）。2113 已验收的 MV 按需预热路径、横屏保持、裸退回竖屏、音量条/间距、圆角面板/吸顶/历史隐藏均未改动。
- 2.1.8 候选修订（versionCode 2113，覆盖真机已装的 2112 候选）：回到 2110 行为基线，撤回 2111/2112 把 MV/全屏页显式开队列改走宿主原生 QUEUE pane 的过度改动。保留 2109 的 `uiTweakMvLandscape`、2110 的 `isPlayerPageForegroundVisible`/横屏保持/MV marker/裸退回竖屏/音量条与间距逻辑不动，不调用 `amppSelectPane`。MV/全屏页显式点击队列时直接走插件自有的按需预热 `prewarmQueue(a,true)`（2.1.7 的离屏 `amland_prewarm` 合成 `NewPlayerQueueViewFragment` 路径，不拉起宿主 QUEUE pane、不替换 `player_fragments_host` 当前 pane fragment、不触发 AM++ 转场），预热 ready 后仍由 `ipqOpenFast` 把 rv 搬进右栏圆角面板并保留吸顶条/历史隐藏/材质逻辑；MV 页跳过“复用既有原生队列 fragment”探测，避免把宿主隐藏队列重新 show。原来 2111 的宿主原生 `ipqOpenMvNativeQueue` 仅作为按需预热真正失败（`sPrewarmFailed` 或 30×100ms 超时）后的兜底，并保留 2112 的同帧隐藏队列壳、持续压制与直接 `t1(SONG)` 恢复；native 兜底失败后不再绕回 prewarm 死循环。按需预热只在显式点击时触发（`maybePrewarmQueue` 对 MV/全屏硬跳过不变），`sPrewarmFailed` 对 MV 不做二次重建，关闭队列后回收 `amland_prewarm` 合成 fragment，避免影响 MV 播放/封面。普通播放页 prewarm 快路径不变。
- 2.1.8 候选修订（versionCode 2112，覆盖真机已装的 2111 候选）：修复横屏 MV/全屏页打开队列后「宿主原生队列壳重新露出」与左栏播放页被重排成空封面。根因是 2111 只 GONE 了 `ipqComputeQueueRoot` 算出的内层 ConstraintLayout，且 hide 晚、只做一次，宿主/AM++ 在切回 SONG 的转场与后续布局里重新 show 原生队列 fragment 根；同时用 `amppSelectPane(SONG, force)` 触发 AM++ 重排并产生每秒 `spacing: translations lost -> re-apply`。现在 `ipqAttach` 捕获 `queue_main_content` 后同一帧调用 `ipqMvSuppressQueueShell`：从每个 `recycler_view_gradients`/原生 `queue_main_content` 锚点沿父链爬到 `player_fragments_host` 的直接子 View，连同 `findExistingQueueFragment` 的 root 整棵 GONE（绝不隐藏 `player_fragments_host` 本身、右栏 col 或含 `player_root` 的祖先）；并装 `ViewTreeObserver.OnPreDrawListener` + 120ms 轮询持续压制到面板关闭。切回 SONG 改为直接调用宿主 `PlayerMainFragment.t1(SONG)`（不再走 AM++ `selectPane`），每 180ms 校验宿主真实 pane 字段 `a==SONG`、原生队列壳不可见且 `artwork_container`/歌词可见后才置 `sIpqMvNativeRestored`；未达成继续重试并保持壳 GONE。关闭路径在 MV native 模式不再先还原 queue root/fragment view 为 VISIBLE，而是保持 GONE 后停掉压制；普通播放页 prewarm 快路径与圆角面板/吸顶条/历史隐藏逻辑不变。
- 2.1.8 候选修订（versionCode 2111，覆盖真机已装的 2110 候选）：修复横屏 MV/全屏页显式点击队列后报「队列加载失败，请关闭面板后重试」。2.1.8 起 MV/全屏页为避免干扰宿主跳过主动 `prewarmQueue`，但 `startIpq` 仍在 `!sIpqPrewarmUsed` 时无条件置 `sIpqPrewarmWait=true` 并进入 `ipqOpenFast → ipqAwaitPrewarm` 死等不存在的预热（3s watchdog `prewarmReady=false used=false rv=false rows=0 items=0`，90 次重试后报错）。现在 MV/全屏页显式点队列时清掉 `sIpqPrewarmWait`，改走原生 QUEUE pane 捕获分支：`requestHostPane("QUEUE")` 直接调用宿主 `PlayerMainFragment.t1(n.QUEUE, null)` 造出原生队列页，`ipqAttach` 从 decor 捕获 `queue_main_content`（跳过我们自己的右栏与隐藏旧副本）、搬入右栏并保留吸顶条/历史隐藏/圆角材质，随后按 220/650/1200ms 将宿主切回 SONG 并隐藏原生队列 fragment/root；原生分支不可用或 1s 内未出现队列时，才仅对本次显式点击按需 `prewarmQueue(a,true)` 兜底；普通播放页仍走 prewarm 快路径不回归。MV/全屏页 `ipqForceArtwork` 也被 `isMvDecor/isMvUiActivity` 拦住，收尾不碰 `artwork_image`。
- 2.1.8 候选修订（versionCode 2110，覆盖真机已装的 2109 候选）：修复裸退播放器页面到主页/迷你播放器后不自动回竖屏。新增 `isPlayerPageForegroundVisible`：不再只看 `PlayerMainFragment` 是否 attached，而是要求 `player_root`（缺失时退回 fragment 根视图）全局可见区域高 ≥30%、宽 ≥25%，且祖先链 alpha >0.05；`isPlayerContextForKeep`、`wantKeepLandscape`、`onSheetCall`、`postLeaveCheck`、`quickLeaveCheck`、`leaveNow`、`frameProbe` 与 `tick` 的 MV/歌词/播放页判定都接入该前台可见判定；`onSheetCall` 命中播放上下文时仍安排 240ms 复查；`tick` 对 state=-1 且播放页隐藏的情况补离页兜底；`postLeaveCheck`/`quickLeaveCheck` 不再无条件把 state<0 当作仍在播放页。横屏 MV/静态封面/暂停/全屏仍保持横屏。
- 2.1.8 候选修订（versionCode 2109，覆盖真机已装的 2108 候选）：修复横屏 MV 页音量条/播放控制被抬回默认位置——MV 页不能整段跳过 `uiTweak`，新增轻量 `uiTweakMvLandscape`，只执行 `tuneAudioBadge(a,true)` 与 `tuneLandscapeSpacing(a,true)`（含播放控制/音量条下移、播放行间距、音量条防压兜底），仍跳过歌词重排/歌词模糊/底部按钮 normalize 等重活；普通横屏页继续走原 `uiTweak` 不回归。
- 修复横屏 MV 播放中自动转回竖屏：`mvPlaybackMarker` 重写，主标记改为宿主 `video_surface` 上的 `SurfaceTextureListener`（MV 为 `p89`，类名兜底接受任意非空宿主监听），辅以 `video_surface` 可见/alpha 正常与 `artwork_image` 不可见；移除 2.1.7 要求的 `enter_full_screen` 可见和 `!imgVis` 硬条件（真实 MV 播放中宿主把 `enter_full_screen` 设为 GONE、`artwork_image` 随 `F1()` 切换），保留 `PlayerMainFragment.M` 的 `MusicVideo`/`UploadedVideo` 模型后备。
- 横屏保持不再绑定 `mvPlaybackMarker`：只要横屏会话仍开且仍在播放器上下文——MainActivity `state=3/4/6` 且 `PlayerMainFragment` 视图仍挂窗、`state<0` 且视图挂窗（MV/过渡页）、或顶层 `FullScreenVideoActivity`——静态封面、歌词、MV、暂停、缓冲都不自动回竖屏；`wantKeepLandscape`、`onSheetCall`、`postLeaveCheck`、`quickLeaveCheck`、`leaveNow`、`frameProbe` 全部接入同一保护。只有真正离开播放器页（视图卸载/非播放器页）或用户手动关闭横屏才 `forcePortrait`。
- 2.1.7 横屏队列圆角面板修复保留，但改为 MV 页最小路径 `queueTweakMvLandscape`：仅在横屏 MV 页执行 `ensureTapProxy`，队列面板已打开/需要挂载时才拉左栏与套圆角材质；MV/全屏页跳过 `ipqPatrolArtwork`、`ipqForceArtwork`、`maybePrewarmQueue`/`prewarmQueue`、pane guard 与自动横屏；`tickNeedsHeavyWork` 去掉 `mode()`，避免开关开着时主页也跑全套扫描重活。
- 低风险防御修补：`sIpqCoverKey` 写入 `ipqSongKey()` 真实 key；`sIpqCoverBmp` 只把副本交给宿主 `ImageView`，旧缓存仅在确认窗口 ImageView 未引用后回收；`ipqPatrolArtwork` 仅在 key 匹配时用缓存副本补图；`forceVisibleChain` 跳过 `artwork_image`（不再把宿主隐藏的封面层翻出来）；转场取色在 MV 页/隐藏封面时不从 `artwork_image` 取图。

## 2.1.7

- 修复 MV 视频封面页横屏打开队列没有圆角面板/点击无响应：7.1.0 上 `BottomSheetBehavior#getState` 不可用，MV 页 `readState` 恒为 -1；此前 `tick` 在状态未知时提前 return，跳过队列点击代理与 `queueTweak`，且 `sSheetKnown=false` 的低频门控会拦掉横屏会话期间的 tick。现在保证横屏/转场期间每个 tick 都运行，并且只对宿主标记为 MV 的页面启用 state=-1 兜底：按真机层级验证过的资源组合判定——`id/artwork_container` 下 `id/video_surface` 可见 + `id/enter_full_screen` 可见 + `id/artwork_image` 不可见（动态封面也会占用 `video_surface`，但宿主会隐藏 `enter_full_screen`，所以三件套可区分 MV 和动态封面）；同时保留 `PlayerMainFragment.M` 为 `MusicVideo`/`UploadedVideo` 作为后备，不再把所有 `PlayerMainFragment` 挂窗的 state=-1 页面一概按播放页内处理。
- 修复旋转黑幕偶发未撤除导致全屏黑屏：当前窗口已经是横屏（如 MV 全屏页）时不再铺转场黑幕/封面遮罩，因为此时 `setRequestedOrientation` 不会重建 Activity，黑幕没有人撤；自由窗口/小窗（多窗口）直接跳过黑幕与遮罩；旧窗口黑幕增加 1.8 秒超时兜底自动移除。
- 恢复 1.3.4 的黑幕登记兜底：所有铺过的黑幕登记到 `sCurtains`，非旋转重建的 onStop/onDestroy、回前台且无转场、tick 发现已不在横屏/转场时统一 `clearAllCurtains()`；旋转重建时只丢旧窗口引用不碰旧 ViewGroup。
- 黑幕清理路径补充日志：`old black curtain timeout removed`、`old black curtain removed`、`black curtain removed`、`curtain removed (clearAllCurtains)`、`rotation curtain skipped (...)`，便于后续日志定位。

## 2.1.6

- 修复 2.1.5 在液态玻璃菜单里「横屏模式」入口仍显示媒体插件读到的模板图标（投屏/全屏图标）：玻璃菜单行挂上点击后同步调用 `paintRowIcon`，换回 AMLand 自绘的横屏图标，并沿用该行自带的墨色 tint 适配亮/暗菜单。

## 2.1.5

- 兼容 AM++ 媒体增强插件开启「液态玻璃更多菜单」后的横屏入口：该插件会把原生 ActionSheet 列表隐藏，并用自建行视图重新渲染同一份数据源；AMLand 注入的「横屏模式」行虽然能显示，但点击走的是该插件自己的原生分发器（按位置索引原生菜单命令表），合成行不在表内所以无响应。现在 AMLand 会在菜单窗口里找到可见的玻璃菜单行，直接把点击重挂到自己的 `toggle` 上。
- 修复同步模板行时 `enabled` 可能被模板值覆盖为 false，导致第三方菜单把「横屏模式」行置灰并拦截点击；现在注入行固定保持可用。

## 2.1.4

- 修复重新进入横屏时音量条偶发错位压在随机/循环按钮上：AM++ 横屏会话尚未建好、读不到 `SongColumn` 时，旧兜底只按固定 dp 平移播放行/模式按钮，音量条仍停在原始位置。现在兜底改为按控件真实窗口坐标贴底摆放（音量条钉安全底边，播放行与 ModeButton 放在其上方），并在兜底期间每个 tick 重试读取几何，`SongColumn` 就绪后自动切回几何方案。
- 音量条探测增加 `isShown()`、屏幕内位置与预热子树过滤，避免命中隐藏副本。

## 2.1.3

- 修复横屏歌词页开关队列后退回播放页时，右侧「A/文」翻译悬浮按钮消失：队列隐藏悬浮按钮的逻辑此前会把原生 `translations_button` 也设为 INVISIBLE，触发 AM++ 的 `TabletTranslationButton` 关闭样式且不再重建。现在只隐藏右下角歌词/队列两颗 ImageButton，不触碰翻译按钮（队列面板本身覆盖右半边）。

## 2.1.2

- 修复裸退播放页回主页后不自动转竖屏：歌词 Fragment 在回主页后仍可能 attached 在视图树里（只是被收起的 sheet 挤到屏幕底部、只剩约 20% 屏高可见）。歌词页判定改为要求 `PlayerLyricsViewFragment` 视图可见且占屏（高度 ≥ 35%、宽度 ≥ 25%）；不可见时 `tick` 正常累计离页并回正。

## 2.1.1

- 修复歌词页横屏约 10 秒被误判离开播放页而自动退回竖屏：歌词页的播放 sheet 处于收起态（state=4），但 `PlayerLyricsViewFragment` 仍挂在窗口上；现在 state=4 且歌词 Fragment 挂窗时按“仍在播放页”处理，不再累计离页 streak，sheet 收起回调复查也会取消回正。
- 修复歌词页横屏打开队列没有圆角面板框：`queueTweak` / 点击代理此前只在 state 3/6 运行，歌词页 state=4 被跳过；现在歌词页也会安装队列点击代理并预热队列，打开队列走正常的 ipq 右栏面板。
- 保持 2.1.0 的旧基线删减结果不变，仅调整播放页判定。

## 2.1.0（旧基线首次瘦身）

- 主线回到 2.0.16 真机验证过的 `LandscapeCore`，3.0 重写归档在分支 `3.0.0-a1`（不再作为主线）。
- 删除已长期关闭的实验功能：`QUEUE_DOCK_ENABLED` 整套 dock 队列（`queueTweak` 尾部 251 行）、`QUEUE_WIDEN_ENABLED`、`ROTATION_SNAPSHOT_ENABLED` 旧窗口快照链（`captureRotationSnapshot` / `rotationWindowBackground` / `showOldFrameFreeze` / `coverDarken`）。
- 删除 30 个确认无调用点的方法（`setChildCount`、`hideQueueFloatButtons`、`widenQueueHost`、`hideHistoryRow`、`clearQueueViaService`、`autoDumpQueue`、`ipqDumpTree`、`logQueueDiag`、`ipqShiftPane*`、`ipqReturnNow`、`squeezePlayerForQueue`、`findNativeClear` 等）与 16 个只声明未使用的字段。
- `LandscapeCore.java` 12,068 行 → 10,837 行（-1,231 行）。行为与 2.0.16 一致，用于真机回归。

## 3.0.0-alpha3

- `DetachGuard` 验证有效：alpha2 在真机完整跑完进出横屏/开关/回竖屏，无 FATAL。
- 修 Spacing 日志里每 500ms 刷 `translations lost -> re-apply`：记录具体失配原因（host ty / ancestor / vol ty）便于定位；进入横屏前 3 秒如果 AM++ SongColumn 几何还没建好，不再先套 dp 兜底（避免先跳一下），等它建好直接按几何贴底。

## 3.0.0-alpha2

修 alpha1 一进横屏 ~3 秒必现的闪退：`ViewGroup.dispatchDetachedFromWindow` 空指针（`FragmentContainerView.removeView`）。

- 根因：Android 17 在 `dispatchDetachedFromWindow` 遍历子视图期间，子视图的 `onDetachedFromWindow` 同步 remove 兄弟视图（AM++ `TabletSongColumnLayout` 脱窗 → FragmentManager 销毁事务），`mChildren` 前移留 null 洞 → 框架循环按旧 count 读到 null 直接 NPE。2.0.6 就是修这个（旧 core 的 detach watcher），重写时被砍掉后 alpha1 复现。
- 修复：新增最小化 `DetachGuard`（约 150 行）——只保留 ① 遍历期间 defer 非 RecyclerView 父容器的 `remove*`；② 遍历前压实已存在的 null 洞。只在横屏会话/播放页窗口生效，`RecyclerView` 内部清理原样放行。

## 3.0.0-alpha1

推翻重写的第一版内核（新包 `io.github.uultrasound.amland.v3`，旧 `LandscapeCore.java` 保留在仓库里但不再编译/加载）。

- 只保留 4 个模块：`V3`（生命周期/开关/主循环）、`Sheet`（三点菜单注入与点击）、`Orientation`（锁横屏/离开播放页自动回竖屏）、`Spacing`（2.0.14~2.0.16 验证过的 SongColumn 几何底部间距 + translation 丢失重贴）。
- 去掉：ipq 自制队列/pro­warm、detach watcher、RV detach shield、旋转快照/黑幕、tap proxy、歌词修复/裁切、徽标缩放等全部历史补丁（本 alpha 版横屏里点队列会用 AM/AM++ 原生表现，右栏队列在 a2 以精简版回归）。
- 版本号 3.0.0-alpha1 (3001)。

## 2.0.16

把底部间距的判定锁死为「横屏 + 实际在播放页」。

- `tuneLandscapeSpacing` 入口加两道门：`!land` 直接 return；`!hasActivePlayerPage(a)`（`PlayerMainFragment` 的视图挂在窗口上）直接 return。
- 以前只要屏幕方向是横屏，在设置页/音质页/其他页面也会进来跑；几何读不到时还会走固定 dp 兜底去平移同名 id 的视图。现在非播放页一律不碰。

## 2.0.15

修「点一下『无损』徽标后横屏 UI 整体上移」：2.0.14 的几何本身没错，是**重进播放页后位移被丢了**。

- **现象与实测**：刚进横屏（图一）正常；点「无损」徽标（AM 跳到音质/相关页面再返回，PlayerMainFragment 视图整棵重建）回来（图二）后，进度条上移 20px、播放行上移 46px、音量条上移 65px——正好等于 2.0.14 算的 `controlDy=19.5 / modeDy=45.5 / volumeDy=65`，也就是我们设的 `translationY` 全没了，退回 AM++ 原始几何。
- **根因**：`tuneLandscapeSpacing` 的签名只含屏幕/容器/`player_controls`/`play_pause` 的尺寸和 top。视图重建后这些数值一模一样 → `sig == sSpacingSig` 直接 return，既没重算也没重新 setTranslationY。日志里 23:43:38 重新 `landscape applied` 之后也确实没有任何新的 `geom:` 行。
- **修复**：① 签名加入 `player_container` / `player_controls` / `play_pause` 的 `System.identityHashCode`（视图换实例必重算）；② 即使签名没变，也检查上次设置 translation 的 `player_controls` / 音量条是否还是同一批视图、translation 是否还在（`spacingTranslationsIntact`），不在就强制重走一遍，并打日志 `spacing: translations lost (view rebuilt/AM++ re-place) -> re-apply`。

## 2.0.14

横屏底部间距不再自己瞎写 dp，直接读 AM++ 排好的 `SongColumn` 几何来对齐。

- **思路**：AM++ 1.7.5 的平板双栏本身就是 `TabletSongColumnLayout` 用 `TabletArtworkLayoutPolicy.songColumn(...)` 算出一份 `SongColumn`（`progressTop / progressHeight / mediaTop / mediaButtonSize / volumeTop / volumeHeight / controlsBottom`），再用 `Properties.bounds` 把 `player_controls`、seek 行、播放行、音量条、随机/循环 `ModeButton` 摆好；徽标（`audio_badge_with_text` / `audio_badge_no_text` / `karaoke_badge`）在不在，它自己会通过 `nativeProgressLabelHeight()` 重算 `progressHeight`。我们之前用固定 16/30/8dp + `bottomShift` 是在它上面硬叠平移，徽标消失时对不上。
- **做法**：反射 `FragmentTabletDualPaneCoordinator.sessions` → `session.songColumn.getCurrentGeometry()`，取当前 `SongColumn` 的数值当基准，按「底边 12dp → 音量条(`volumeHeight`) → 间距 6dp → 播放行(`mediaButtonSize`) → 间距 8dp → seek 行底」这摞从下往上反推各层位移：
  `controlDy = targetSeekBottom - (rawTop + progressHeight)`；`modeDy = targetPlayTop - (rawTop + mediaTop - progressTop)`；`rowDy = modeDy - controlDy`；`volumeDy = targetVolTop - (rawTop + volumeTop - progressTop)`。
  这样 `modeDy == controlDy + rowDy` 恒等（不会再出现 2.0.12 播放行多走一份 extra 的错位），徽标被替换/隐藏时 `progressHeight` 变多少就自动补多少，整套永远贴底。
- **兜底**：AM++ 版本变了/拿不到 `SongColumn` 时自动退回 2.0.11 的固定 dp 方案（日志 `geom: SongColumn unavailable -> fallback dp spacing`）；`guardVolumeClearance` 仍保留。
- 日志字段：`geom: rawTop=… ph=… mediaOff=… volOff=… mediaH=… volH=… -> controlDy=… rowDy=… modeDy=… volumeDy=… screenH=…`。

## 2.0.13

回退 2.0.12 的「自适应贴底」，恢复 2.0.11 的横屏间距表现。

- **2.0.12 为什么错了**：横屏下底部是两套独立坐标系的叠加——`player_controls`（AM 原生，在 `player_container` 里，seeking 行 + 播放行）和 AM++ 平板模式的 `TabletSongColumnLayout`（整屏 overlay，随机/循环 `ModeButton` + `IosVolumeSliderView`，布局坐标即屏幕坐标）。原先是 `controlDy(19.5) + rowDy(26) = 45.5 == modeDy(45.5)`，播放行和随机/循环恰好对齐。2.0.12 把 extra 同时加进 controlDy 和 rowDy，播放行总共多走了 `2×extra`，而 ModeButton 只多了 `1×extra`，两者错开 43px；播放行还压到「无损」/时间行上，随机/循环则压到进度条上。
- **处理**：整块删除那 30 行自适应代码，源码回到 2.0.11 的固定值（16/30/8dp + `bottomShift` + 高分屏 `rowDy += 10dp`）。2.0.11 的闪退修复（离开播放页 drop 预热、容器脱窗 drop 预热）保留。
- **遗留**：开启人声分离插件时「无损」徽标被其 `PlayerBadgeBinder` 接管而消失，`player_controls` 变矮导致整块上移——这个问题需要先在「开着人声分离」的状态下量一遍真实坐标（`player_controls` / `player_container` / `ModeButton` / `IosVolumeSliderView` 的 bounds），再按同一偏移量同时移动三层，不能再把 extra 只加在部分层上。

## 2.0.12

修横屏左栏控件块「吊在半空」的上移观感，并厘清徽标消失的归属：

- **实测**（K80 Ultra 横屏 2772×1280，`uiautomator dump` 原始坐标）：`player_container=[58,256][1345,1247]`、`player_controls=[387,928][1091,1176]`、音量条底边 1176、`audio_badge_with_text=[649,982][830,1053]` 存在、歌词行 423–1264。控件块底距容器底 71px、距屏底 104px。
- **「无损」徽标消失不是 AMLand 造成的**：`tuneAudioBadge()` 只对徽标做 scale，全文件没有任何对 `audio_badge_with_text` 的 `GONE`/`removeView`。徽标消失与「人声分离（Audio-Enhancer / sing-for-android）」同时出现——它通过 `PlayerBadgeBinder` 接管播放页徽标并换成自己的按钮。实测未启用它时徽标在 [649,982][830,1053]。
- **上移的真实机制**：人声分离隐藏 `audio_badge_with_text` 后，`seek_bar_controls` 少了约 71px 一行，`player_controls` 变矮，整块在 `ConstraintLayout` 里向上收，固定 16/30/8dp 位移补不回来，底部就空出 100~180px。
- **修复**：不再只靠固定 dp。按 `player_controls` 的父容器真实底边反推需要再下压多少（目标 = 父底 - 8px），整块一起移动、内部间距不变，上限 40dp 防止顶到标题；日志 `bottom adaptive extra=… controlsBottom=… target=… parentBottom=…`。原先的 `bottom safe shift`（防音量条出屏）保留。
- 同时保留 2.0.11 的预热清理（离开播放页 / 容器脱窗即 drop）。

## 2.0.11

修 21:58:06 / 21:58:23 两次实机崩溃（装人声分离插件后「播放页 → 设置 → 音频质量」必崩）：

- **栈**：`IllegalArgumentException: No view found for id 0x8 (unknown) for fragment NewPlayerQueueViewFragment{…} tag=amland_prewarm`，第一次在 `m$f.run`（FM pending add），第二次在 `onBackPressed → m.V()`（FM 恢复/回退）。
- **根因**：2.0.8 为了保护预热事务，把预热容器挂进 `PlayerMainFragment` 自己的视图（不再挂 DecorView）。但离开播放页时该视图被销毁，容器随之消失，而预热 fragment 仍留在 childFM。此后 FM 执行挂起的 add、或按返回键恢复时，按动态容器 id 找不到视图，直接 FATAL。日志里 `21:58:00.774 tick: activePlayerPage=false` 之后没有任何清理动作，6 秒后就崩了。
- **为什么像“人声分离的锅”**：AM++ 的人声分离（Sing）接管歌词页与播放控件，改变了进入设置页时 `PlayerMainFragment` 视图销毁/重建的时序，更容易踩中这个孤儿 fragment，所以“不装就没事”。但崩溃栈里只有 AMLand 的 `amland_prewarm`，根因在我们。
- **修复**：① `tick` 中 `activePlayerPage` 翻成 `false` 时立即 `dropPrewarmFragment()`，不再把预热留到下一个页面；② 预热容器加 `OnAttachStateChangeListener`，容器脱离窗口时下一帧拆掉 fragment（比 1.5s 的 tick 快，覆盖毫秒级销毁路径）。两条路径都走既有的 `dropPrewarmFragment` → `defusePrewarmFragment` 兜底。
- 2.0.10 的真根视图预取、按屏宽离屏、`id()`/`collectViews` 跳过预热子树、`lyricBottomTop` 优先 `player_controls` 全部保留。

## 2.0.10

修 2.0.9 实机 logcat 复现的横屏 UI 错位（歌词区被压高、底部按钮压住歌词）：

- **根因**：`prewarmQueue` 按方法表顺序取第一个 0 参返回 View 的 getter，结果抓到 `PlayerMainFragment` 内部 704×704 的封面子视图，而不是播放页根布局。预热队列被挂进封面容器，且只按自身宽度 `w+8` 平移，仍落在屏幕内布局；队列里的 `controls / player_controls / current_player_item / vocal_ctrl` 又被 `Activity.findViewById` 优先命中，导致 `lyricBottomTop` 从真实 `player_controls` 的 928 被错误压到 880，`clipBot` 从 1115 收到 1067，底部按钮上移压住最后一行歌词。
- **修复**：`fragViewOf` 优先用仍保留的 `Fragment.getView()` 取真正根视图；预热容器改为挂到 `PlayerMainFragment` 根布局，并校验其中确实包含 `player_fragments_host`；预热根按整屏宽度 `decorW+8` 推到屏幕外，不再停在屏内。
- **隔离预热子树**：`id(Activity, name)` 命中 `amland_prewarm` 子树时改为在 decor 上重扫并跳过预热子树；`collectViews` 同样跳过预热子树；`lyricBottomTop` 优先 `player_controls`、排除预热/队列悬浮层和零宽视图。
- 2.0.9 的 `hasActivePlayerPage` 门控、无 `PlayerMainFragment` 不预热、反射缓存、`FullWidthAlphaGradientFlexboxLayout.v()` 渐变 mask 占位保持不变。

## 2.0.9

基于 AM 7.1.0 反编译结构做稳定性/流畅度优化：

- **播放页判断改为 Fragment 事实**：新增 `hasActivePlayerPage()`，只有当前 Fragment 树里存在已挂窗的 `PlayerMainFragment` 才跑 `watchFragments / uiTweak / queueTweak / ipqPatrolArtwork / paneGuard / 自动横屏`；进「设置 → 音频质量」（NavHost 的 `AudioQualitySettingsFragment`）时直接跳过这些重活，不再沿用旧 sheet state 误触发预热。
- **预热入口双保险**：`maybePrewarmQueue` 先检查 `hasActivePlayerPage`；`tick` 在 `sGrace` 恢复、主播放态、自动进横屏、按住横屏等分支都要求 `playerPage=true`。
- **反射缓存**：按 `Class` 缓存 `allMethods()`、View getter 候选表、`getChildFragmentManager` 访问器，减少每个 tick 重建方法表和重复扫描；`fragViewOf` / `prewarmQueue` 改用缓存候选。
- **人声渐变 guard 补 `v()`**：`FullWidthAlphaGradientFlexboxLayout.v()` 清空 Q/R 后立即补零高度 key=0 占位，防 `PlayerLyricsViewFragment.C2()` 在 `w()` 重算前取 `Q.get(0)` NPE。
- 2.0.8 的无 PlayerMainFragment 不预热、不挂 DecorView 的修复保持。

## 2.0.8

修实机 logcat（20:59:29）抓到的 `No view found for id 0x3 … tag=amland_prewarm` 闪退：

- **根因**：在「设置 → 音频质量」（`AudioQualitySettingsFragment`）时 `tick → queueTweak` 仍触发队列预热；当前没有 `PlayerMainFragment`，`prewarmQueue` 仍把预热容器挂到 `DecorView`，再用 Activity FM 做 `commitNow`。Activity FM 的宿主容器不是 DecorView，找不到动态容器 id `0x3`，抛 `IllegalArgumentException: No view found`；`commitPrewarmSync` 虽然 catch 住，但 FragmentManager 已留下 pending add，随后 `m$f.run` 在主线程执行它，直接 `FATAL EXCEPTION`。这也解释了 RNSol 的返回键闪退。
- **修复**：没有 `PlayerMainFragment` 时直接放弃本次预热，不再退回 `DecorView`；预热根只允许挂到 `PlayerMainFragment` 自己且已挂窗、有尺寸的视图里；`addView` 后再验证预热事务实际使用的 FM 宿主（childFM=PlayerMainFragment 视图，Activity FM=decor）能否通过 `findViewById` 找到容器，找不到就撤掉并放弃，避免把坏事务交给 FragmentManager。
- 2.0.7 的 `RecyclerView` detach 放行与返回键/保存态 prewarm 清理一并保留。

## 2.0.7

修 Issue #1 的两个新栈：

- **横屏转屏/Activity relaunch 确定性闪退**：`2.0.6` 的 `deferRemoval` 把 `ViewGroup.removeView*` 在 detach 期间一律跳过，连 `RecyclerView.onDetachedFromWindow → removeAndRecycleAllViews → removeViewAt` 也被拦了，子 View 保持 `isAttached:true`，随即抛 `IllegalArgumentException: Scrapped or attached views may not be recycled`（`listen_now_recycler`）。2.0.7 对 `RecyclerView` / `EpoxyRecyclerView` 放行内部删除，不再 defer。
- **按返回键 `No view found for id 0x2 … tag=amland_prewarm`**：记录预热实际使用的 `txFm`，清理时优先从该 FM 移除 fragment（parent 弱引用失效时从 fragment 自身反查 FM），不再出现只清引用却把 orphan fragment 留进 FM 的情况；`Activity.onBackPressed` 前先清理预热；FM 保存态过滤改成按 FM 类/方法分别安装，覆盖 PlayerMainFragment 的 childFM；清理失败时保留引用后续重试，不再丢弃 `sPrewarmFragRef`。

## 2.0.6

修 18:51:13 退出播放页回竖屏时（`returnTransition=true`，Activity relaunch）在 `MainActivity.onDestroy` 抛出的 `ViewGroup.dispatchDetachedFromWindow` NPE：

- 2.0.3 去掉 detach 快照冻结后，`dispatchDetachedFromWindow` 里的 `removeView` 又能在遍历过程中把 `mChildren` 前移、留 null 空洞；18:51:13 日志里 `watcher: removeView ... REMOVE-DURING-DETACH` 刷了一串（Compose `onDetachedFromWindow`、`TabletTranslationGlassSession.close` 等），随后栈在 `FragmentContainerView.removeView → ViewGroup.removeViewInternal → ViewGroup.dispatchDetachedFromWindow:4159` 踩到 null 子 View。
- 现在 `ViewGroup.removeView / removeViewAt / removeAllViews / removeViews / removeViewInLayout / removeAllViewsInLayout / removeViewInternal` 在父容器正处于 detach 遍历时直接 `setResult(null)` 跳过，不动树结构；该子 View 随后仍由父容器自己的 detach 循环正常 detach 一次，不再引入 2.0.3 那种手动快照的双重 detach。其它时机的删除完全原样执行。

## 2.0.5

兜底 18:34:01 人声分离按钮触发的 Apple Music 原生 NPE：

- 18:34 切换人声衰减时，`LocalMediaPlayerController.setVocalAttenuationMode(mode=0)` 后，AM 原生 `VocalAttenuationControl.p` → `PlayerLyricsViewFragment.C2` 回调执行 `FullWidthAlphaGradientFlexboxLayout$a.b(colors,...)`；此时 `FullWidthAlphaGradientFlexboxLayout.T.get(0)` 为 null（渐变 mask 表尚未生成或被清空），主线程直接 `NullPointerException`。栈里没有 AMLand 帧，是宿主 7.1.0 在「歌词渐变布局还没初始化完就点人声衰减」时的空指针。
- 2.0.5 在 `FullWidthAlphaGradientFlexboxLayout.w()` 后加保护：7.1.0 里字段 `T/U` 被混淆为 `N/O`、mask 构造器为 `(outer,0,0,0,0)`，钩子不写死字段名，遍历两个 SparseArray，若 `get(0)` 为空就补一个高度为 0 的占位 mask，真实 flexLines 生成后会被原生 `w()` 正常覆盖；人声衰减开关本身仍走原逻辑，不拦截点击、不吞异常。日志会打 `vocal gradient guard hooked=1` 与首次修复记录。

## 2.0.4

修 18:22:58 复现的 2.0.3 回归：打开队列先闪原生列表、卡一下再恢复，以及横屏歌词视口偶发上移。

- **点队列闪原生 UI + 卡顿**：`autoCaptureQueue` 在 `sIpqPrewarmWait=true`（预热还没就绪）时仍会 `findByIdName` 抓到原生隐藏队列的 `queue_main_content`，搬到右栏打出 `ipq: rv re-attached`；随后预热完成再把自绘列表挂上去，中间 200ms 的主线程 `commitNow` 就是“卡一下”。现在等待预热期间禁止 `autoCaptureQueue`，`collectByIdName` 也跳过 `amland_prewarm` 子树（预热根虽然平移到屏幕外，但 `isShown()` 仍为 true，之前 `findRightQueue` 会把它当右栏原生列表去刷材质）。预热延迟从旋转后 2.8s 降到 0.9s，减少点击时还没预热的竞态。
- **歌词视口偶发上移**：`lyricBottomTop` 的 `controls` 分支在横屏下可能拿到不可见或 0 尺寸的 `controls`，之前只按 height 回退 `player_controls`，失败后走全树扫描；扫描只判断 `cx >= 0.55W`，没有检查 x 是否在屏内，且没排除预热/队列悬浮层。预热队列根被 `translationX` 推到屏幕外，`isShown()` 还是 true，里面的可点控件参与了右下按钮探测，导致 `lyric bottom top` 在 957/1040 之间跳、歌词视口被随机压高（18:22:53→59 日志中 `clipBot` 1227→1144）。现在优先按 `isShown + height>0 + top>0.4H` 选 `controls`/`player_controls`，全树扫描排除 `amland_prewarm` 与队列面板/悬浮层，并要求候选 x 真在屏幕内；`findTranslate` 同样加屏幕边界与浮层排除。

## 2.0.3

修「点 AM 设置 / 转屏重建后闪退」：`java.lang.IllegalStateException: Expected AndroidViewHolder to be attached when observing reads.`

- 根因在 1.6.36 加的 detach 冻结：`ViewGroup.dispatchDetachedFromWindow` before hook 会把子视图快照出来、把 `mChildrenCount` 置 0、再手动对每个子 View 反射调 `dispatchDetachedFromWindow`，结束后还原计数。它绕过了 ViewGroup 自己的 detach 记账——Compose 的 `AndroidViewHolder.onDetachedFromWindow` 被额外调一次时从 snapshotObserver 摘观察者会抛 `IllegalStateException`；hook 把这次异常吞掉（日志 `detach: child threw xb0 IllegalStateException`）后状态已不一致，紧接着 `FragmentContainerView.removeView` 正常 detach 同一个 View 再抛一次，异常没人接，进程崩溃。17:32 / 17:41 / 17:50 三次崩溃栈和日志完全一致。
- 修复：去掉手动重派 detach 与 `mChildrenCount` 置 0/还原，只保留 `sanitizeHoles` 压实 null 空洞，detach 交回框架原生流程。
- **横屏底部控件偶发压到音量条**：`tuneLandscapeSpacing` 的签名缓存以前只看屏幕/容器宽度，首次算完后「无损」徽标异步出现（或人声分离插件注入 UI）把 controls 往下挤不会触发重算，`guardVolumeClearance` 不再执行。现在把 `controls`/`player_controls`/`play_pause` 的实时高度、top、子 View 数量纳入签名，布局一变就重新测量并补位。

## 2.0.2

修 2.0.1 发布后 Issue #1 复测反馈的两处问题。

- **播放页三点菜单「首次打开注入行缺失，重进才有」**（22:48 日志复现：`sheet shown state=4` 后没有 `dataSource`/`row item prepared`）：7.1.0 上 `getState` 不可用，`readState` 只能读缓存的 `sSheetState`，菜单弹出那一瞬它可能还停在 4（收起）。旧逻辑读到 4/5 就跳过注入，200ms 后再读还是 4 就直接放弃。现在：① 状态之外用播放页 sheet 的几何位置兜底（展开时 `top≈0`，收成迷你条时下移，`top > h/4` 才算收起）；② 菜单存活期间每 200ms 复查一次（最多 15 次 ≈3s），读到展开态或几何上已展开就补挂，菜单关了或已挂过就停。命中会打 `sheet retry attach state=… geo=… try=…`。

- **注入行点击的 attach 监听其实从未装上**（两版日志里都没有 `menu list attach-hook installed`）：`hookRowAttach` 在 `attachRow` 里同步调 `findList(root)`，但 `onViewCreated` 那一刻 RecyclerView 还没挂进根视图（`click attached` 要晚约 75ms 才来），`findList` 返回 null 就静默 return 了，Issue #3 的防线等于空着，全靠老的 60ms×20 轮询兜底。现在找不到列表会重试（120ms×最多 12 次，菜单存活时），装成功后再记入已装集合；装上会打 `menu list attach-hook installed`。

- **返回键闪退（`No view found for id … tag=amland_prewarm`，无崩溃栈）**：预热 `add` 事务原来走异步 `commit(false)`，只是排进下一条主线程消息；返回键在这条消息前销毁了 `PlayerMainFragment` 视图，事务执行时 `findViewById(容器 id)` 返回 null 直接抛异常。现在预热改为同步 `commitNow`（异常被捕获只放弃本次预热，不再退回异步），去掉 600ms 后对同一个 tx 的补提交；`handleActivityResumed` 时就把 FM 保存态过滤装上（不等首次预热），恢复路径同样剔除预热 fragment。


## 2.0.1

性能修复，针对酷安反馈 / GitHub Issue #1「主页滑动卡顿」里已核实的部分；逻辑路径不变，只减掉无谓的主线程扫描。

- 主页零重活：`tick()` 每 1.5s 一跳，以前不管在哪个页面都跑 `watchFragments` / `maybeRefreshFrosted` / `readState(findBehavior)`。现在只有播放页 sheet 可能展开、或横屏/转场/预热窗口还开着时才跑，停在主页、列表页直接返回。进播放页靠 `onSheetCall` 立即触发，不依赖 tick 发现。
- 修 FragmentManager 缓存永远失效：`findActivityFragmentManager` 原来用 `beginTxMethod(...) != null` 校验缓存，但 7.1.0 的 FragmentManager 已被 R8 抹掉 `beginTransaction`（只剩 `findFragmentById` 形状），校验恒失败 → 每 tick 退化成 depth≤5 的字段 BFS + 逐个方法反射。改成与 `scanForFragmentManager` 同一套形状判定，并按类缓存结果。
- detach 冻结加门：`ViewGroup.dispatchDetachedFromWindow` 原来是全局 hook，全 App 每个 ViewGroup 脱窗都要快照 + 置 0 + 反射重派。现在只在转屏/播放页/预热增删/销毁兜底窗口生效，主页切页、弹层不再被拦。
- 菜单打开期间停重活：ActionSheet 打开时 tick 跳过 `uiTweak` / `queueTweak` / `ipqPatrolArtwork`，毛玻璃轮询降频到 300ms；关菜单或根视图离窗后自动恢复（15s 超时兜底）。`out of player streak` 日志只在 `sWant` 时打印，不再每 tick 刷环形缓冲。
- 取消横屏的防御性小改（Issue 第 3 条，无崩溃栈佐证，只加防线）：`toggle` 包 try/catch；退出横屏改为先清状态 → 先关菜单 → 250ms 后再 `forcePortrait`；`dismissActionSheet` 不再 `dismiss()` + `dismissAllowingStateLoss()` 连调两次；`forcePortrait` 准备阶段失败不再放弃转屏，并补 `isDestroyed()` 判断。
- 补上 `onStop` finishing 分支漏掉的 `setMode(false)`：以前进程正常结束前 `KEY_LAND` 残留 true，下次冷启动菜单显示「已开启」，第一下点击只是把它关掉、不转屏。

- Issue 第 4 条（音量条与随机/循环按钮重叠）按分辨率适配：报告者为 OnePlus 13（3168×1440 / 560dpi = 横屏 905×411dp），播放页 `controls` 块高度是屏幕高度的 34.5%（不是固定 dp），这块比 1280 高 / 520dpi 的 K80U（853×394dp）高约 6dp，居中约束的播放行/随机循环行相对底边实际更低，固定 dp 位移后音量条顶进了那一行。新增 `guardVolumeClearance`：位移应用后按真实窗口坐标量「播放行/随机循环行底边 vs 音量条顶边」，间距 < 4dp 就把这几行往上抬回 4dp；K80U / K40S 间距足够时不做任何改动（同时兜底音量条越过底部安全区的情况），命中时会打 `guard volume:` 日志。

- 修复冷启动直接恢复在播放页时「横屏模式显示已开启却保持竖屏、点一下像没反应」：`sArmed` 只在看到过收起态（4/5）时才置位，冷启动直接展开（3）从没经过 4/5，tick 的「进入播放页自动横屏」分支进不去；若展开回调到达时 `sActivity` 还没就绪，`sWant` 置了 true 也再没人转屏。结果菜单里「横屏模式 已开启」但画面竖屏，第一次点击走到关闭分支（`forcePortrait` 对竖屏无效）看起来就是无反应，再点一次（已关闭→开启）才转。现在展开回调与 tick 看到播放页态都会补 `sArmed = true`。

- 横屏开关是一次性的（恢复 1.5.2 语义）：只有用户在三点菜单里点「横屏模式」才转横屏，离开播放页（`leaveNow`）、退出（finishing / 裸退）都会把开关关掉。另加保险：进程首次 `init` 时若发现 `KEY_LAND` 残留 true 且当前不在横屏配置，直接归零——上次被划掉/杀掉没走到清理时，菜单会显示「已开启」，点一下反被关掉不转屏，看起来就是「点了没反应」。撤回之前误加的「进播放页自动横屏」。

- 修「杀进程重开后点横屏模式没反应」的根因：日志实录插件日志出现在界面之前，但 `Activity#onCreate/onResume` 回调一次都没到（AM++ 懒加载，Activity 已存在），于是 `sActivity` 一直是 `null`、`sInFg` 一直是 `false`——展开回调里 `activity != null` 不成立转不了屏，点击时 `toggleInner` 拿不到 Activity 也会误走「关闭」分支。现在：① `activityOrAdopt()` 用反射问 `ActivityThread.mActivities` 要当前 Activity（框架类不混淆），在 `onSheetCall`、tick、`toggleInner` 都用它兜底；② 从菜单/播放页拿到的任意 View 反推 Activity 补进 `sActivity`（`adoptActivityFrom`），tick 在窗口有焦点时自补前台状态。开关只在用户点菜单时变，不自动横屏。

- 去掉 AM++ 管理器里的「冲突详情」提示：原来全局 hook `Activity.onResume` / `Activity.onPause`，AM++ 内置 `hle.metadata-lifecycle.activity` 也挂这两个方法。现在改用 `Application.registerActivityLifecycleCallbacks`，进程内所有 Activity 照样回调（逻辑体原样搬过去：`handleActivityResumed` / `handleActivityPaused`），不再占这两个生命周期钩子；`onCreate`（转屏重建兜底）与 `onStop` 钩子保留。

- 预热容器加「必须已挂到窗口」校验（Issue 评论反馈 `No view found for id … tag=amland_prewarm` 闪退）：`prewarmQueue` 选容器时要求 `parentView.isAttachedToWindow()`，否则退回 decor；decor 也没挂上就放弃这次预热；`addView` 后若 `root.isAttachedToWindow()` 仍为 false（脱窗的残留视图），立即移除并中止。配合 2.0.0 已有的「保存态剔除预热 fragment」兜底，避免容器 id 在 decor 里找不到时崩掉。

- 修「取消横屏时闪退」（Issue 第 3 条）的触发路径：注入行是菜单最后一行，旧 `hookClick` 只在菜单打开后 60ms×20 次内找行；横屏菜单矮、注入行不在首屏时永远挂不上点击，滑到底再点就走 AM 原生点击（按行号索引它自己的列表，越界）直接崩。现在 `attachRow` 额外挂 `RecyclerView.OnChildAttachStateChangeListener`（动态代理）：任何行一 attach 到窗口、`containsText(ROW_TITLE)` 命中就 `setOnClickListener → toggle`（`menu list attach-hook installed` 日志）；菜单打开期间 tick 再兜底调用 `ensureRowClick` 重挂一次（防 rebind 换回 AM 的监听）。原首屏轮询保留。

- 修主页门控失效（16:48 日志实录）：冷启动停在主页、从没打开过播放页时 `onSheetCall` 一次都不来，`sSheetKnown` 一直是 false，`tickNeedsHeavyWork` 开头的 `if (!sSheetKnown) return true` 让主页每 1.5s 照跑 `watchFragments`（walkFm 反射）/ `maybeRefreshFrosted`（毛玻璃预热）/ `findBehavior`（scanBehavior 全树）——和 2.0.0 卡顿一个样。改成未知态只做低频兜底（每 4 跳 ≈ 6s 一次），进播放页仍由 `onSheetCall` 立即触发。

- 修转屏后展开队列「队列加载失败」（16:52 日志实录）：`findActivityFragmentManager` 的按类缓存（`sFmOkClass`）只校验类形状，转屏重建后旧 FM 已 `destroyed` 但类一样，缓存直接命中旧 FM → prewarm 拿到旧 FM 的 fragment 列表（只有 MusicContentFragment）找不到 `PlayerMainFragment`，commit 报 `FragmentManager has been destroyed`，预热 fragment 永远没有 view → 面板空 → watchdog 弹「队列加载失败」。现在缓存同时绑定 Activity（`sFmActRef`），Activity 不一致就重新扫；`resetStaleAfterDecorChange` 里也清掉 `sFmRef`/`sFmActRef`。

- 修「退出横屏回主页后滑动又卡」（16:58 日志实录）：`activity stopped (bald exit)` 把 `sSheetKnown` 清成 false，回前台 `sGrace=true`；tick 在未知态 `if (readState < 0) return;` 提前返回，把 `sGrace` 卡死在 true。结果 `detachFreezeGate()` 恒真，主页每个 ViewGroup 脱窗都做快照+反射重派，且 tick 门控每跳都放行。现在未知态超过 1.5s 也会清掉 `sGrace`；`detachFreezeGate` 的 `sGrace` 改成带 1.5s 时限；未知态兜底扫描从每 4 跳（6s）放宽到每 8 跳（12s）。

未包含：

- Issue 附带的整包 patch 未直接合入（其中重写了 `hookClick` 点击挂载路径，且 detach 冻结的计数还原条件有风险）。

## 2.0.0

自 1.3.2 起的大版本，横屏主流程重做，首次按 Apple Music **7.1.0** 实测通过。

- 适配 Apple Music 7.1.0（versionCode 1635）：7.1.0 删掉了 `common.actionsheet.t` / `e`，把数据源搬进混淆类，`BottomSheetBehavior` 的 `state` 字段也改了名。入口不再按固定字段名判定，改为按实例形状识别，只跳过明确收起/隐藏的状态。宿主换个版本重排一遍名字也不会整条链断掉。
- 切后台回来不再强制竖屏：不管队列面板开没开，从后台切回前台都保持横屏。
- 修「切后台回来偶发变竖屏，再切横屏后队列列表整块顶到标题上」的布局错位。
- 修闪退（一）：`You cannot start a load for a destroyed activity`。预热用的 RecyclerView 属于已销毁的 Activity，却被 addView 进新窗口，子 View 的 databinding 拿着死 Activity 去起 Glide。现在按 View 反查 Activity，已销毁的一律不挂，并加了按 Activity 的失效清理。
- 修闪退（二）：`No view found for id … for fragment amland_prewarm`。转屏后 FragmentManager 会把我们的私有 fragment 从保存态里恢复回来，而容器 id 已经不存在了。现在过滤保存态里的预热 fragment，并在 `isChangingConfigurations` 时主动清理。
- 修预热 fragment 泄漏：`commitNow` 被 R8 改成单字母方法名后按名字永远找不到，退回异步 commit 后同一帧就判失败，接着对已删的 fragment 重发 remove 事务，一路重试到底，每转一次屏就多留一个 fragment。现在按方法形状（0 参、返回 void）找 commitNow，删除事务只发一次，判据改成「是否真的还在 FragmentManager 列表里」；最后一轮仍拆不掉就直接 defuse（清子视图、清掉指向根视图的 View 字段）。
- 磨砂背景取封面减负：原来每 120ms 在主线程对整棵 decor（约 960 个 View）做 DFS，每个节点都查一次资源名，一秒上万次字符串分配。现在缓存封面 View 并校验 `isAttachedToWindow`，每秒强制走一次原 DFS 校准，未命中完全回落原逻辑。

已知遗留：

- 打开队列面板的首帧仍可能抛一次 `Scrapped or attached views may not be recycled`，由 260ms 重试补挂，界面上看不到。
- 无歌词的歌曲（AM 里没有歌词的那种）展开队列时左栏不会位移，封面和底部控件会被右栏盖住一部分。

> `1.6.46`～`1.6.58` 是这一版的开发迭代，均未单独发行，内容已全部并入 2.0.0。其中 `1.6.56` / `1.6.57` 的无歌词让位方案试过后回滚，没有进入本版。

## 1.6.45

- 去掉头部自绘的「清除」。列表里已有一个「历史记录 / 清除」（只清历史），两个同名按钮作用域
  完全不同（一个清空整个队列），并排出现极易误触，且红色自绘与原生那一行风格也不统一。关闭 `✕` 保留。
- 去掉吸顶条下方那条通栏细线。原生那栏窄，1~2px 的短横不显眼；我们把吸顶条从 1469 拉到 2772
  之后，它跟着被拉成一条"划开整栏"的长线。新增 `hideHairlines()` 清扫，只认 `android.view.View`
  本体、高度 ≤5dp、带背景，子类（进度条等）一律不碰，命中数量打在 `ipq: hairlines hidden n=`。

## 1.6.44

- 修「打开队列一首歌都没有」：日志抓到 `ipq attach FAILED` +
  `IllegalArgumentException: Scrapped or attached views may not be recycled`，栈在
  `RecyclerView.onDetachedFromWindow ← removeViewInternal`。我们把列表从预热容器搬进侧栏时，
  它正处在刚 rebind 完（items=3 的空队列占位）的状态，回收撞上"还挂着的视图"直接抛，
  整个挂载进 catch —— 面板只剩标题条。改为在搬移窗口内跳过它的 `onDetachedFromWindow`
  （视图马上要换父容器重新 layout，那次回收无意义），窗口外不影响 AM 自身行为。
- 挂载失败不再直接放弃：260ms 后自动重挂，最多两次。

## 1.6.43

- 换歌时背景跟得慢，根因不在封面加载，在我们自己的轮询：以前只有 `tick()` 会发现换歌
  （横屏稳定后 1s 一轮），`maybeRefreshFrosted` 里还压着 1200ms 节流。
- 面板开着时改为 120ms 轻量轮询，只看 `artwork_image` 的 drawable 身份，不做遍历不做指纹；
  发现换代后再等 160ms（避开 AM 自己的封面淡入，否则会拿到旧图），随即重建。面板一关即停。

## 1.6.42

- 队列背景（磨砂玻璃）以前每次打开都现建，且中间有一段灰底：`ipqEnsurePanel` 里一检测到
  AM++ 有玻璃层就退回灰渐变，等下一个 tick 才被 `maybeRefreshFrosted` 盖成磨砂。
- 面板创建时直接用磨砂材质（它不透明、画在 decor 最上层，与底下有无玻璃层无关），消掉灰底中间态。
- 材质构建从"应用"里拆出（`ensureFrostedState`），面板没开时也在 tick 里提前建好并缓存，
  点开只做 `newDrawable`。
- 修掉重复构建：以前建完不记"已应用键"，下一个 tick 判键不一致又建一遍（日志里 built 紧跟 refreshed）。

## 1.6.41

**「播放队列打开后空白 / 只剩一条历史记录」的根因修复。** 1.6.40 的自动重建把一个偶发退化变成了每秒一次的
死循环，这一版把循环的两端都堵掉。

- 失效判定改口径：`maybePrewarmQueue` 以前要求列表「还挂在预热容器里」才算活着。但面板打开时我们本来就把
  这个 RecyclerView 搬进了右栏，它永远不在预热容器里 → 每个 tick 都判「stale state reset」→ 删一遍、建一遍。
  现在只认「还挂在当前 decor 里」。
- `dropPrewarmFragment` 改为优先走**同步** `commitNow` / `commitNowAllowingStateLoss`。以前用异步 `commit()`，
  同一帧回头查 `fragViewOf(frag).getParent()` 必然是 attached，判定必然失败，于是 fragment 一直删不掉、
  `known` 一路涨到 114。同步提交后判定才有意义；同步接口缺失时才退回异步。
- 兜底：两次真正重建之间加 1.5s 冷却，`dropPrewarmFragment` 加防重入。任何路径都不该再把这里变成死循环。
- 实测（25 次连续开合）：`known=1` 全程不增长，25 次 `diag open#` 全是 `items=103`，无 `stale state reset`、
  无 `still attached`、无 FATAL；关闭后 `rv returned … items=103` 正常回位。

## 1.6.40

- 面板退化（`items<=3` 且带「队列中无音乐」占位）时自动重建预热并重新挂载，最多 2 次。
- **撤回原因**：重建本身没有节流，配合 1.6.39 里仍会失败的 drop，形成每秒一轮的重建循环，面板反而彻底空白。
  1.6.41 从判定与提交两端修掉，重建逻辑得以真正生效。

## 1.6.39

- `dropPrewarmFragment` 改为不认名字的反射调用：`getChildFragmentManager` / `beginTransaction` 这些名字被 AM
  抹掉了，旧代码抛 `NoSuchMethodException` 又被 `catch` 吞掉，看上去「删除了」其实一次都没删成。
  改成从容器取子 FM、`newBackStackRecord`、扫四参 `doAddOp(…, opcode=3)`。

## 1.6.38

- 移除 1.6.34 的「删除推迟」屏蔽（`shieldDetach`）。1.6.36 的冻结遍历已覆盖同一问题，两者并存只会多一次
  "少删一帧" 的空转。`removeView / removeViewAt / removeAllViews` 钩子保留，但只在 detach 遍历中记录。
- 诊断收敛：`logRemoval` 从"销毁后 3 秒窗口内全打"改为"只在 `dispatchDetachedFromWindow` 遍历中打"，
  平时零输出。

## 1.6.37

- 修一处**退出应用时**的崩溃：`No view found for id 0x3e … for fragment NewPlayerQueueViewFragment (tag=amland_prewarm)`。
  预热 fragment 还挂在 FragmentManager 里，但容器已被拆，AM 销毁时 FM 按容器 id 找视图直接抛异常。
- `dropPrewarmFragment` 改为先确认 fragment 真的删除（看它还有没有 parent），删不掉就**保留屏外容器**；
  `commitNowAllowingStateLoss` 失败时退回 `commitAllowingStateLoss`，再失败延迟 120ms 重试两次。
- `Activity.onDestroy` 前先撤预热 fragment。

## 1.6.36

- **横竖屏切换闪退的真正修复。** 框架的 `ViewGroup.dispatchDetachedFromWindow` 会先缓存 `mChildren` 和计数，
  再按下标逐个 detach；只要遍历中有任何一条私有路径删掉子视图（这些路径挂不上钩），数组前移、尾部变 null，
  循环按旧下标跑就 NPE，整个 AM 进程被 `handleRelaunchActivity` 带走。
- 改法：进入遍历时把子视图快照出来，把 `mChildrenCount` 临时置 0（框架的循环空转），由插件按快照逐个
  `dispatchDetachedFromWindow`，退出时还原计数。数组不再被并发改写，空位无从产生。
- 实测：单次测试 7315 次冻结遍历，0 次 FATAL。

## 1.6.35

- 屏蔽范围从"正在遍历的那个容器"扩大到"任何一层 detach 在进行"。
- 进遍历前先压实已存在的空位（`HOLE … why=dispatch`）。
- 尝试给 `removeViewInternal` / `removeViewInLayout` / `removeViews` / `detachViewsFromParent` /
  `removeDetachedView` 挂探针，全部 `IllegalArgumentException`（私有方法挂不上），结论：拦不住，改走冻结。

## 1.6.34

- 兜底：detach 期间把 `removeView / removeViewAt / removeAllViews` 推迟到下一帧（`shield: defer`）。
- 实测仍崩（26 次屏蔽全部命中公开接口，崩溃点不在这里），但把 AM++ 的
  `TabletTranslationGlassSession$mount$9.onViewDetachedFromWindow:132 → close:210 → removeView` 打了出来。

## 1.6.33

- `dispatchDetachedFromWindow` 深度计数（`sDetachDepth`），删除日志带 `detachDepth` 与
  `<<< REMOVE-DURING-DETACH` 标记。
- `callerFrames` 过滤插件自身、AM++ 运行时、`de.robv`、反射帧，只留真正调用方。

## 1.6.32

- `removeView / removeViewAt / removeAllViews` 探针：销毁窗口内打印父容器、子视图和调用栈。
- `scanHoles / sanitizeHoles`：反射读写 `mChildren` / `mChildrenCount`，销毁前扫树压实空位。

## 1.6.31

- 面板退化修复（"高强度召回后只剩历史记录一段"）：
  - 复用探测跳过我们自己 `new` 出来的预热 fragment（它们只有历史记录，没有队列/继续播放，被当原生实例复用就是退化本身）
  - `closeIpqNow` 里"还队列根可见性"是死代码（先置 `sIpqQRootRef = null` 再读，永远 null），改为先还原再丢引用
- 新增 `diag open#N` 单行诊断（`rv/kids/items/vis/reuse/frag/synthetic/fragView/sticky/labels`）。

## 1.6.30

- 崩溃兜底记录器：未捕获异常时把状态快照写进 `Download/amland/crash-*.log`
  （`want/applied/ipqOn/entering/restoring/returnTransition/req/cfgOri/finishing/destroyed`）。

## 1.6.29

- 面板退化补三处还原：队列 fragment 视图可见性、队列根可见性、玻璃浮层存在时跳过磨砂。

## 1.6.26

- **回滚扫描锚点。** 1.6.24 的强 measure/layout 扫描导致列表空白、只到顶部，整段锚点逻辑删除，
  回到 1.6.23 的直接搬运。`scanAnchor` 保留但不再调用。

## 1.6.9 – 1.6.25（归档汇总）

这段时间没有逐版记录，按主题归并：

- 反射搬运原生 `NewPlayerQueueViewFragment` 进右侧双栏 overlay，打通 FragmentManager / 事务 / `doAddOp` opcode
  （必须为 1 = OP_ADD）、`copyFacadeFields` 补门面字段等一连串问题。
- 三段（历史记录 / 队列 / 继续播放）顺序修正；原生吸顶条随滚动换字，钉死吸顶行。
- 1.6.15 改文案并隐藏 `clear_button` 被否（原生「队列 / 清除」标题行必须保留），已回退。
- 1.6.24 尝试用强 measure/layout 扫描定位「继续播放」段，失败，1.6.26 整套回滚。
- 侧栏磨砂玻璃、换歌自动刷新在 1.6.13 / 1.6.14 落地。

## 1.6.8

- 反编译 7.1.0 找到视图不出来的真正原因：`NewPlayerQueueViewFragment.onCreate` 直接读基类 `c` 的门面字段
  `c.a`（`Lqxf;`）并写 `a.a0 = PlayerMainFragment$n.QUEUE`，`c.b` 是 `Ldxf;`。正常由 `PlayerMainFragment` 注入
  （它自己也持有同类型字段，例如 `y : Lqxf;`）。我们手动 `new` 的实例这两个字段是 null，`onCreate` 当场炸，
  视图自然永远出不来（日志表现为 `prewarm post: view=null` + `timeout, no queue_main_content`）。
- 新增 `copyFacadeFields`：遍历 fragment 自身→`c` 的字段，凡是 `com.apple.*` 类型且当前为 null 的，
  就在 `PlayerMainFragment` 同类型字段里找非空实例注进去，再提交事务。日志会打 `facade fields copied=N`。
- 1.6.7 的 opcode 修正（`doAddOp` 第 4 参必须是 1 = OP_ADD）保留。

## 1.6.7

- 1.6.6 日志终于走通：`fm via container … frag=NavHostFragment` → `fragment added parent=PlayerMainFragment tx=a`，说明 FM / 事务 / add 全通了，只是视图不出来。
- 根因是 **op code 传错**：`BackStackRecord.d(int, Fragment, String, int)` 的第 4 参是 `doAddOp` 的 opcode，必须是 `1`（OP_ADD）。1.6.4~1.6.6 传的是 `0`（OP_NULL），事务提交了但 execute 时这条 op 什么都不做，所以 `queue_main_content` 永远等不到。改回 `1`。
- 增加 `prewarm post: view=…` 打点（提交 600ms 后看 fragment 到底有没有 view、多大），方便下一轮直接判断。

## 1.6.6

- 1.6.5 的 accessor 一次没命中，说明扫到的 `f/a/d` 根本不是 Fragment —— 说明 FragmentManager 这条路靠字段扫是走不通的。
- 换一条**确定存在**的路：decor 里的 `FragmentContainerView`（类名没被混淆）持有子 Fragment，`androidx.fragment.app.g` 上任何 0 参返回 FragmentManager 的方法都能吐出 FM。方法名可能被抹，所以按「0 参 + 返回类型是 Fragment 子类」取 fragment，再按「0 参 + 返回 FragmentManager 类型」取 FM。
- `fm scan` 日志改成打全类名，方便下轮直接看清扫到了什么。

## 1.6.5

- 1.6.4 日志的 `fm scan depth` 显示：从 MainActivity 扫到 `f/a/d` 就再也扫不到 `m`（FragmentManager）了，FM 根本不在可达字段链上。
- 改为「问对象自己」：扫的过程中，只要某个对象有 **0 参方法返回 FragmentManager 类型**（`Fragment.getParentFragmentManager` / `Activity.getSupportFragmentManager`），直接调用它拿 FM。日志实测这条链上是有 Fragment 实例的。
- 拿到 FM 后仍走 `new androidx.fragment.app.a(fm)` → `d(...)` → `h(false)` 挂载。

## 1.6.4

- 1.6.3 日志证到 `fragBase=androidx.fragment.app.g` 对了，但 `fm=null`：静态解析 7.1.0 的 dex 后发现 **`FragmentManager` 上是真的没有 `beginTransaction` 了**（R8 内联掉了），所以按「返回事务类的方法」找 FM 永远找不到。
- 改用两个真实锚点（dex 已验证）：
  - `FragmentManager` = `androidx.fragment.app.m`，稳定特征是 `findFragmentById` —— `(int) → Fragment`；
  - 事务 = `androidx.fragment.app.a`（BackStackRecord），**公开构造器直接吃 FragmentManager**，`add` 是 `d(int, Fragment, String, int)`。
- 于是不再找 `beginTransaction`，直接 `new a(fm)` → `d(containerId, frag, tag, 0)` → `h(false)`（commit）把队列 fragment 挂进面板容器。
- 全程仍按形态校验（包前缀 + 签名），不做盲写名字调用。

## 1.6.3

- 真正的根因：7.1.0 把**整个 androidx.fragment 包**都混淆了，`Fragment` 变成 `androidx.fragment.app.g`，`FragmentManager` / `FragmentTransaction` 的类名和方法名全被抹掉。所以 1.6.2 里 `Class.forName("androidx.fragment.app.FragmentManager")` 必然 `ClassNotFoundException`（日志已证）。
- 改成完全不依赖名字的「按形状查找」：
  - Fragment 基类 = 队列 fragment 继承链上第一个 `androidx.fragment.*` 类；
  - FragmentTransaction = 带 `add(int, Fragment, String)` 方法的类；
  - FragmentManager = 有 0 参方法返回该事务类的对象，从 Activity 按字段广度优先扫出来（只展开 `androidx.` / `com.apple.` 类型），并缓存。
- `getFragments` / `beginTransaction` / `getView` / `commit` 全部按签名形态反射，不再写死方法名。
- 队列 fragment 改用自带的 `newInstance(Bundle)` 创建；拿不到 `PlayerMainFragment` 时不再判失败，直接挂到 DecorView 上。
- 保留 1.6.2 的三条容错（`fragment.m`/`.e` 缺失可跳过、`getSupportFragmentManager` 不再调用、AM++ `applyPanePresentation` 失败一次即停用）。

## 1.6.2

- 修「队列加载失败，请关闭面板后重试」：7.1.0 把 `MainActivity` 上 `W`→`a`→`d` 这套混淆字段换掉了，`findActivityFragmentManager` 一直返回 null，预热在 `parent not found` 就断了。改用 androidx 公开静态方法 `FragmentManager.findFragment(View)`，从 `player_fragments_host` 反推所属 fragment 再取 FragmentManager；`prewarm` 的 parent 也加了同样的兜底。
- `prewarmQueue` 里 `com.apple.android.music.player.fragment.m` / `.e` 在 7.1.0 的 dex 中已不存在（原先 `Class.forName` 不在 try 内，直接让整条预热判失败），改为可选：查无此类就跳过控制器字段照常 add。
- `ipqHideQueueFragment` 不再对 Activity 调 `getSupportFragmentManager`（7.1.0 抛 NoSuchMethodException），改走新的 FragmentManager 查找。
- 停掉 AM++ `applyPanePresentation` 的每帧异常：1.7.5 没这个方法，失败一次即永久停用该路径，日志不再刷屏。

# Changelog

## 1.6.1
按 1.6.0 的真机几何打点，修掉两个把 band 带偏的地方。

实测（横屏 dec=1280）：

```
lyr[0+1280] art[144] band[144,718]
recycler_view_gradients[0+1280] controls[0+0] player_controls[948+248] vocal_ctrl[0+0]
botPad=365  lyric bottom top=728
```

- **基准点自我叠加**：`getLocationInWindow` 已经把 `translationY` 算进去了，上一帧平移过 -197，
  下一帧再拿它算 `topPad`，等于拿「移过之后的位置」当基准，band 每帧往上爬。
  改成 `baseTop = rl[1] - round(translationY)`，用未平移的顶边算 `topPad / clipBot`。
- **`controls` 在横屏是 0 尺寸**：它是竖屏的底部块。横屏真正有尺寸的是 `player_controls[948+248]`，
  所以下沿取 948 - 3dp，而不是回退到遍历。
- **遍历兜底排除歌词列**：歌词行本身 `clickable`（点歌词跳转），旧逻辑把它当成“右下按钮”，
  量到 728 就把下沿压进歌词中间。现在整棵 `lyrics_main_content` 子树都跳过。

## 1.6.0
按 AM 7.1.0 反编译出来的真实结构，重做横屏歌词视口的上下沿。

反编译 `fragment_player_lyrics_sheet.xml`（7.1.0）得到的结构：

```
container(root)
├─ current_player_item        顶部条（封面卡 + 歌名/歌手 + 更多/关闭）
├─ recycler_view_gradients
│   └─ lyrics_main_content    歌词 RecyclerView（0x7f0a0735）
├─ tap_target_guideline       Guideline（百分比）
├─ controls_tap_target        从 guide 到底部的黑色遮罩
├─ controls (height_percent)  底部控制块，内含 player_controls
├─ vocal_ctrl                 人声分离
└─ no_lyrics_available_message
```

- **上沿公式多减了 `rl[1]`**：`clipBounds` 用的是控件自身坐标，而歌词列整体平移了 `-dy`，
  控件内 y 对应窗口是 `rl[1] - dy + y`。旧代码写 `clipTop = dy + topPad - rl[1]`，
  上沿落在 `al[1] - rl[1]`，比封面顶边高出整整一个 `rl[1]`（歌词列在窗口里的 y）。
  下沿 `clipBot` 里 `rl[1]` 正好抵消所以是对的 —— 一上一下不同规则，看起来就是「上下沿不按规则」。
  改成 `clipTop = dy + topPad`。
- **下沿改用真实 id**：优先 `controls` → `player_controls`，取顶边作下界；取不到才回退到原来
  「右下角可点控件」的遍历。旧写法在 7.1.0 上量到 728/848/1065 三种值轮着来，视口高度跟着抖。
- **加校验**：`lyricClipMatches()` 每帧核对 `translationY` + `clipBounds`，被 AM 重排冲掉就重新贴。
  旧逻辑只看 `translationY` 变没变，`sLyricApplied` 一旦为 true 就再也不管 clip 被改。
- **加几何打点**：`lyrics geom ...` 每 2.5 秒一条，打印 `lyrics_main_content / artwork_container /
  recycler_view_gradients / current_player_item / controls / player_controls / vocal_ctrl` 的窗口位置，
  加上最终 band 的窗口上下沿，方便直接核对规则。

## 1.5.4
把转屏黑幕加回来 —— 没有系统旋转动画的机器，硬切太生硬。

- `sCurtainOff` 改回 `false`：`showOldBlackCurtain`（转之前旧窗口铺黑，让 system old-window snapshot
  和卡片都是黑的）+ `maybeAttachRotationCover`（新窗口先铺封面平均色，等播放页真的画出来再淡出）重新生效。
- `rotationCoverReady` 放宽：7.1.0 上 `player_container` 取不到时，只要播放页容器铺开超过 1/3 屏高就算就绪，
  不再一路判「没就绪」。
- 黑幕压的时间从 6s/2.5s 收到 2.6s/1.5s：它只负责盖住转屏那一瞬，不能压成“看起来卡死了”。
- 旧窗口快照（`ROTATION_SNAPSHOT_ENABLED`）仍然是关的，那条路径是整张 bitmap 贴过去，风险高。

## 1.5.3
修「退出播放页后回正太慢」（约 2.5s 才转回来）。

- **进入宽限把真正的收起吞掉了**：`if (sEntering || age < 3000)` 里 `sEntering` 要等 `leaveNow` 才清，
  转完横屏之后每次真收起都被判成“刚进横屏”直接 return，只能等 tick 的 2 次 streak（≈2s）+ 复检。
  改成 `sWant && sEntering && age < 2500`，并且 `forcePortrait` 一进来就 `sEntering = false`。
- **新增 `sLastCreateMs`**：转屏重建后 1.5s 内的 sheet=4 一律忽略（那一定是重建的假信号），
  用这个替代原来过粗的 sEntering 宽限，真收起就能立刻响应。
- **复检延时 420ms → 240ms**；开关已关时 `sOutStreak` 不再要求 2，第一次 tick 就回正。

## 1.5.2
修「竖屏点播放栏，没碰菜单却自己横屏／横竖来回抽」。

- **tick 漏判 state 3**：判断写的是 `readState == LANDSCAPE`（=6），state 3（播放页展开）会一路走到
  `sOutStreak++`。日志实录 `out of player streak=5 state=3 want=true` —— 人在播放页里被判成已离开，
  接着 scheduleLeave + 回竖屏。改用 `isPlayerState(readState)`。
- **sheet 报 4 不再立刻回竖屏**：转屏重建时 sheet 必然先报一次 4，立刻 `forcePortrait` 会和“刚转过来”打架。
  交给 `scheduleLeave`，420ms 后复查，回到 3/6 就取消。
- **横屏改一次性**：离开播放页（含裸退）就把开关关掉、状态清空。下次进播放页是竖屏，
  只有用户自己在三点菜单点开才横屏。

## 1.5.1
修「进横屏 → 裸退 → 再点下栏播放器 → 界面缩成一条横屏卡片、上下全黑」。

- 以前 `onStop` 里遇到「开关还开着」就直接 `return`，注释写的是“留到回前台再判”。
  可裸退时窗口还是 `2772x1280`，显示已经转回竖屏，系统只能按 `1280/2772` 把它缩到 591 高居中画出来——
  就是那块“横屏播放页缩成一条”的东西，跟黑幕无关，是窗口尺寸和显示方向对不上。
- 现在裸退（home / back / 划掉）一律当场回竖屏：清 `sWant/sAppliedLandscape/sEntering`、
  清 sheet 状态缓存、`forcePortrait`，把下一次进入当成全新一次来做。
- 进入期的 3 秒宽限（1.5.0）继续兜住“重建时 sheet 先报 4”的假离开。

## 1.5.0
把“转屏控制”从四个地方抢方向盘，砍回到一个地方。

- **删掉帧探针**（`frameProbe`）。7.1.0 的 sheet 在转场动画里会短暂报 `1/2`，旧逻辑把它当“已经离开播放页”，
  一判错就跑 `forcePortrait` + 挂黑幕 —— 视频里那块黑屏就是它。
- **删掉黑幕和旧窗口快照**（`showOldBlackCurtain` / `maybeAttachRotationSnapshot` / `maybeAttachRotationCover`）。
  本来只是为了盖住旋转那一帧，结果一直挂着不撤，成了“黑屏”的主角。
- **删掉 `quickLeaveCheck` 快路径**，和 tick 里的 out-streak 抢跑重复。
- **`setRequestedOrientation` 不再见一枪改一枪**：只有「刚进横屏 3 秒内」或「播放页确实还开着（state 3/6）」才接管，
  其余放行 AM 自己的请求。这是之前 4 次 relaunch 来回横竖的根源。
- **进后台不再自动关开关**。开关只认用户点击，否则一进后台就变「已关闭」。
- 转场统一走 `JUMPCUT`（不播旋转动画），进入/退出各只请求一次方向。

## 1.4.4
修 7.1.0 上「点下栏播放器进去一会儿就被弹回竖屏 / 黑屏」。

- 根因：`BottomSheetBehavior.STATE_HALF_EXPANDED = 6`。7.1.0 在转场后会短暂停在 6，`frame probe` 只认 3，
  连判 4 帧就当成「已经离开播放页」→ `leaveNow` → `mode -> false` + `forcePortrait` + 挂黑幕，
  一次误判把整套回竖屏流程跑了一遍。日志实录：`frame probe -> left player (state=6)` → `leave confirmed (from=6 now=6)` → `mode -> false`。
- 现在 3 和 6 都算「人在播放页」（`isPlayerState`），所有 leave 判定统一走它：frame probe、quickLeaveCheck、scheduleLeave 复查、进横屏/保持横屏分支。
- 黑幕就绪判定加 7.1.0 兜底：`player_fragments_host` 找不到时退一步看播放页 sheet 是否已在窗口里，避免一直判「没就绪」压成黑屏。

## 1.4.3
- 裸退（back / 被系统结束）时先回正再销毁：Activity 正在 finish 就不再「保持横屏」，清掉黑幕和状态后退回竖屏，避免进程挂掉后桌面跟着横屏。
- AM++ 1.7.5 已经没有 `FragmentTabletDualPaneSession.applyPanePresentation`（SDK v2 换实现），反射失败一次就置死、不再每帧试，去掉每 1.5s 一条的 NoSuchMethodException 噪音。

## 1.4.2
修 1.4.1 打开三点菜单直接卡死（ANR，`Waited 5000ms for MotionEvent(action=DOWN)`）。

- 根因是我自己在 1.4.1 引入的死循环：`readState` 里 `n0` 字段越界时走 `continue`，跳过了 `i++`，同一个字段被反复 `Field.get`。7.1.0 的 `n0` 恰好越界（2772），于是主线程原地打转。
- `readState` 整体重写：`getState()` → `setState(int)` 实录状态 → `n0`（带 0..6 校验）。不再有第二个扫描分支，也不会有跳不过去的自增。
- `getState()` 反射失败一次就置 `sApiDead`，不再逐帧抛异常（7.1.0 上它大概率被改名了）。

## 1.4.1
修 1.4.0 在 7.1.0 上的「进横屏立刻弹回竖屏」。

- 根因：`BottomSheetBehavior` 的状态字段 `n0` 在 7.1.0 里换了含义（实测读到的是 2772 / 1280 这种屏幕尺寸值），旧代码不带范围校验直接采信，逐帧探针以为已经离开播放页，1.5s 后就把窗口转回竖屏。
- 读取顺序改成：`getState()`（可用时）→ `setState(int)` 调的实录状态 → 值落在 0..6 的字段。`sSheetState` 这条在 7.1.0 上实测是准的（日志里 2/3/4/5/6 全程正确）。
- `n0` 分支加 0..6 范围校验，越界就当没读到。
- `setState` 只认播放页那个 behavior（`*PlayerBottomSheetBehavior` 或已缓存的实例），避免其它 sheet 覆盖状态。

## 1.4.0
适配 Apple Music 7.1.0（versionCode 1631+）。横屏主体逻辑没动，重做的是「横屏模式」这一行怎么挂进三点菜单。

- **入口不再依赖被删的 actionsheet 类**：`common.actionsheet.t` / `e` 在 7.1.0 已删除，原来按类名挂的 `getItemCount` / `getItemAtIndex` 和点击漏斗改成「类还在就挂、不在就跳过」，不再抛异常。
- **数据源按实例挂**：从当前 sheet 的列表 adapter（或 fragment 字段）拿到数据源对象，用它的**实际类**反射取 `getItemCount` / `getItemAtIndex`，一个类只挂一次，按 `thisObject` 过滤当前 sheet。类名每版都变也不影响。
- **状态读取改走 androidx API**：优先调 `BottomSheetBehavior.getState()`（公共 API，字段改名也读得到），失败才退回字段扫描；`onSheetCall` 也从「认 AM 自己的 PlayerBottomSheetBehavior 子类名」改成「认任意 *BottomSheetBehavior 父类」。
- **门禁放宽 + 补挂**：从「只认 expanded / unknown」（7.1.0 上 create 阶段可能读到 0 被当成收起，直接跳过挂载）改成「只跳过明确 collapsed / hidden」，读不到就 200ms 后再看一次。
- **兜底**：数据源拿不到时从 RecyclerView 的 adapter 取；行类型 `CommonHeaderCollectionItem` 不存在就从数据源里取一条真实行当模板、用它的类实例化；`ActionSheetDialogFragment` 整类没了就退到 `Fragment#onViewCreated`，用「类名含 actionsheet」或「列表里是 HeaderCollectionItem 行」两条结构特征筛选。
- 同一 sheet 重复触发不会挂出两行。

## 1.3.3
- 歌词视口的下界改成实测：取右下那排控件（查看完整歌词 / 队列 / 音量…）里最靠上的顶边，再留 3dp。
- 起因：宿主不画翻译键时（日志里 `tr=false`），下界退回 18.6% 这个默认值，在 K80U 横屏上正好压进最后一行歌词，只露出字的顶横，看像一道断线。
- 翻译键存在时仍取两者里更保守的那个（`max`），保证不压到翻译键。
- 上界仍是封面容器顶边，未改。

## 1.3.2
自 1.3.1 起的打磨版，横屏主流程一行没动，只修观感和材质。

- **浅色模式整页发黑**：删掉「转屏时把窗口背景刷成纯黑」这一步。AM 在 onCreate 阶段会按窗口背景亮度给搜索框、右上角菜单圆按钮这类半透明控件定色，刷黑后定成深灰，且不随背景还原恢复。
- **横屏队列改成磨砂玻璃**：取当前封面缩到 128px 宽做两趟可分离盒式模糊，放大回去后叠整体压暗 + 自上而下加深，左侧 24dp 圆角。自绘侧栏、AM 原生 pane、pane 内贴底材质三处统一走这套。
- **去掉穿帮线条**：材质改为完全不透明并去掉 1dp 描边。半透明版会让背后 AM 原生 pane 的卡片边线透上来（顶边横线、左上角大弧、右侧竖线）；头部那条分隔线同时淡到 8% 白。
- **材质跟着换歌**：签名 = 歌曲标题/副标题 + 封面 8×8 采样指纹，变了就重建，1.6s 节流。原来只比对 pane 引用和日夜模式，换歌后面板一直停在上首歌的底色。
- **贴底材质复用**：不再每次重刷都 addView 一层新的，避免连切几首叠好几层。
- 取不到封面时仍退回原来的灰渐变，不影响 1.2.x 以来的观感。

## 内部迭代记录（版本号未对外发行）
以下 1.4.x / 1.5.x 是开发期的内部编号，内容已并入 1.3.2，明细留在这里便于追溯。

hangelog

### 1.5.3
- 宿主版本门禁：读 `com.apple.android.music` 的 versionCode，高于 1626（7.0.3）就判为未适配。
- 菜单行仍在，但副标题显示「AM 7.1.0-beta 未适配」，点它是 Toast 提示回退 7.0.3，不转屏、不改开关状态、不留黑幕。
- 原因：7.1.0 beta 改了 actionsheet 类与 `BottomSheetBehavior.state` 字段，入口逻辑跟不上；同时 AM++ 1.7.3 在 7.1.0 上转屏必崩（`FragmentContainerView.removeView` NPE），插件侧兜不住。

### 1.5.2
- 队列材质跟着换歌：签名 = 歌曲标题/副标题 + 封面 8x8 采样指纹，签名变了就重建材质。
- 原生 pane 的重刷条件原来只看 pane 引用和日夜模式，换歌不会触发，等于一直停在上首歌的底色；现在把签名也纳入判定，1.6s 节流。
- 贴底那层材质改成复用同一个 View，不再每次重刷都叠一层新的。

### 1.5.1
- 修 1.5.0 磨砂材质的穿帮线条：材质改成完全不透明，去掉 1dp 描边。
- 原因：半透明底 + 描边会让背后 AM 原生 pane 的卡片边线透出来（顶边横线、左上角大弧、右侧竖线）。
- 头部那条分隔线从 12% 白降到 8% 白，避免在磨砂上显成一道硬线。

### 1.5.0
- 蓝本：1.4.1（1.3.1 + 移除窗口背景刷黑），只加横屏队列的材质。
- 横屏队列面板从固定灰渐变改成磨砂玻璃：取当前封面，缩到 128px 宽做两趟可分离盒式模糊，再放大回去，叠一层整体压暗 + 自上而下加深的渐变，配 1dp 白描边和左侧 24dp 圆角。
- 自绘侧栏、AM 原生 pane、pane 内那层贴底材质三处都统一走这套材质；取不到封面时自动退回原来的灰渐变。
- 换歌时面板材质跟着更新（1.2s 节流）。

### 1.4.1
- 蓝本：1.3.1 发布版，只删一处。
- 彻底移除「转屏时把窗口背景刷成纯黑」这一步。AM 在 onCreate 阶段会按窗口背景亮度给半透明控件（搜索框、右上角菜单圆按钮）定色，刷黑后它们会定成深灰且不会随背景还原而恢复。
- 首帧防闪交给 onCreate.after 挂的黑幕：窗口要到 onResume 之后才真正绘制，黑幕在那之前已经铺好。

## 1.3.1
- 基于正式发布 1.3.0 的最小补丁：横屏切回竖屏也先铺纯黑幕，不再直接裸切。
- 复用竖屏转横屏的黑幕时序：旧横屏窗口先铺黑、抓封面主色，再请求竖屏；新竖屏窗口首帧黑底，播放页就绪后淡出，最长只压 2.5 秒。
- 回竖屏没有 ActionSheet 要关，合成等待从 300ms 缩到 120ms + 两帧，少等约 180ms；进横屏仍保持原 300ms。
- 不改 1.3.0 的横屏转场、队列和歌词逻辑，只复用现有黑幕路径并增加一个回竖屏标记。

## 1.3.0
- 正式版发布：汇总 1.2.x 的横屏队列、歌词联动、转场黑幕、日志页配色等改动。
- 横屏转场改为纯黑幕布：旧窗口先铺黑，新 Activity 首帧黑底，播放页可见后立即撤幕；不再露 AM 主页/彩色方块背景。
- 插件设置/日志页适配深浅色主题，修正白底白字；导出日志按钮改为蓝色圆角样式。

## 1.2.28
- 重做插件设置/日志页：不再白底白字，按深浅色主题取色，正文深灰、标题黑色加粗。
- 标题与正文分开，去掉重复的「AMLand 横屏」；正文支持选中复制。
- 导出按钮改成蓝色圆角、白字、48dp 高，和页面留出间距。
- 页面加白色/深色圆角卡片背景，避免直接贴宿主白底。

## 1.2.27
- 缩短黑幕：撤幕条件从“SHEET_EXPANDED + artwork drawable 都就绪”改成“全屏播放页 player_fragments_host / player_container 真的可见”。
- 这样 AM 播放页一出来就撤黑，不再等封面/歌词/队列全部加载完；预计黑屏从 6~7 秒降到 2~3 秒。
- 仍保留 1.2.26 的提前挂幕，避免中间闪 AM 主页/彩色方块。

## 1.2.26
- 修 1.2.25 的黑幕晚挂问题：不再等 `decor.isAttachedToWindow()` 和宽高，`onCreate.after` 直接把黑幕 add 到 decor 上，MATCH_PARENT 首次 layout 铺满。
- 目标是消掉 1.2.25 黑幕中间闪一下 AM 主页（约 2.3–2.5s）的鬼影；黑幕仍保持到播放页/封面就绪或 6s 上限。

## 1.2.25
- 按用户建议改成“纯黑幕布”：转屏前在旧窗口铺纯黑，多等 300ms 让 ActionSheet 真正关掉，再等两帧让黑幕进 old-window snapshot。
- 新 Activity 首帧窗口背景改为纯黑；新窗口遮罩也改为纯黑，不再贴旧播放页/封面渐变色。
- 黑幕最多盖 6 秒，等播放页和封面真就绪后再淡出；期间吃掉触摸，避免误操作。
- 关闭旧窗口快照路径，避免 1.2.24 里“旧竖屏画面被转 90° 后一直挂到 5 秒”的鬼影。

## 1.2.24
- 转屏时给 WindowManager 设 `rotationAnimation=JUMPCUT`，尝试跳过 MIUI 的旧窗口缩小小卡片动画。
- 重新启用新 Activity 的旧帧遮罩；遮罩不再固定 900ms 淡出，而是最多等 2.6s，`rotationCoverReady` 真就绪后再淡出，覆盖 AM 的灰壳。
- 去掉 1.2.23 在当前旧窗口上叠加静态帧的做法（旧帧来不及参与系统 snapshot，反而会留下小卡片里的菜单）。

## 1.2.23
- 转横屏前先关三点菜单，避免菜单窗口跟着 Activity 旋转、系统多等一轮窗口动画。
- 抓一张干净播放页静态帧铺在当前窗口，等一帧画出来后再 setRequestedOrientation；系统 old-window snapshot 不再抓进菜单/灰底。
- 新 Activity 的 window background 从纯封面主色改成旧播放页截图（按目标方向旋转后 FILL），Activity 重建后的灰壳阶段直接接上旧帧。
- 新 Activity 只在系统配置仍是竖屏（或 requestedOrientation 还是 PORTRAIT）时才补转，避免配置已横屏还再 set 一次导致二次 relaunch。

## 1.2.19
- 关闭面板的同一帧就把代理热区放回 `VISIBLE`，不再等 `tick`。原来面板滑走后有约 0.3–0.5 秒队列按钮裸露，第一下会落到 AM++ 原生按钮上并 `selectPane(QUEUE)`，这是 1.2.15 录屏 2.0s 左侧原生队列的直接来源。
- 关闭收尾同时把原生 `NewPlayerQueueViewFragment` 的 view 和队列根压成 `GONE`，并在 `close` 的 +300/+900 两拍继续压，防止 AM 的 pane 状态和 fragment 生命周期不同步、晚一拍又露“继续播放”。
- 预热根关闭态从 `INVISIBLE` 改为 `GONE`，避免它仍参与 AM 左栏布局、被左栏一挪就带出来；重新挂载前再放回 `VISIBLE`，保证列表不是 0x0。
- 保留 1.2.15 的“只走预热”、1.2.16 的预热重试、1.2.17 的关闭滑出、1.2.18 的 `performClick` 拦截。

## 1.2.18
- 拦截 `View.performClick`：命中我们的队列按钮时只走 AMLand 面板，不再执行 AM++ 原生队列 listener。避免代理热区没盖住时，物理点击把原生 QUEUE pane 打开。
- 保留 1.2.15 的“只走预热”、1.2.16 的预热重试、1.2.17 的关闭滑出。

## 1.2.17
- 关闭队列不再整块 alpha 淡出：面板半透明期间歌词会透上来，和队列行叠成两层字。改为保持不透明、整块向右滑出 280ms，滑完再拆。
- 1.2.15 的“只走预热、不召原生 QUEUE”和 1.2.16 的预热重试保留。

## 1.2.16
- 1.2.15 断开原生队列后，预热失败会直接报错；这版在面板内自动重建预热，最多重试两次（间隔 160ms），仍不召唤原生 QUEUE。
- 等待预热的上限从 45 tick 放宽到 90 tick，给慢机重建 Fragment 留时间。
- 保留 1.2.15 的“绝不回退原生队列”与 1.2.14 的根视图隐藏。

## 1.2.15
- 彻底断掉原生 AM QUEUE 线路：`ipqAttach` 不再 `findByIdName("queue_main_content")` 回退到原生队列，也删除 `amppSelectPane("QUEUE")` 兜底。队列只允许使用我们预热的 `NewPlayerQueueViewFragment` 列表。
- 预热未就绪时只等待/报错，不再召唤原生 QUEUE pane；避免关闭侧栏后原生队列页透明地压在播放页上。
- 1.2.14 的预热根 `INVISIBLE` 收尾保留。

## 1.2.14
- 修复关闭队列后 `历史记录 / 继续播放` 和旧封面残留在播放页上的问题：预热根在队列挂载完成、关闭、转屏前统一设 `INVISIBLE`，不再只靠 `alpha 0.01 + translationX` 藏在屏幕外。
- 队列重新打开前短暂恢复预热根可见（仍在屏幕外、alpha 0.01），保证 RecyclerView 继续绑定新数据，再挂到侧栏后立刻隐藏。
- 1.2.13 的 ActionSheet 关闭、封面缓存、首帧窗口背景保留。

## 1.2.13
- ActionSheet 关闭改成遍历 support/native FragmentManager，真正 dismiss 后再转屏；等待从 190ms 降到 50ms，减少 1.2.12 的额外延迟。
- 旋转前缓存当前封面 bitmap 到 `sIpqCoverBmp`，新 Activity 的 `artwork_image` 空窗可直接补图。
- 封面主色遮罩去掉 `mode()` 竞态限制，最短保留 500ms，并只在 `SHEET_EXPANDED + artwork 就绪` 时提前淡出，避免新 Activity 主页误判导致遮罩早退。
- 新 Activity `onCreate` 前把 Window 背景设为封面主色，压掉首帧白/紫闪。
- 旧窗口快照仍关闭，不参与转场。

## 1.2.12
- 转场去菜单残影：点击“横屏模式”后先 dismiss AM 原生 ActionSheet，等 190ms 关闭动画走完再 `setRequestedOrientation`，不再把整个菜单一起转成横条。
- 新增封面主色遮罩：旋转前只取当前封面主色，不画旧窗口；新 Activity 铺一层同色渐变，等播放页和封面就绪后 240ms 淡出。用来遮住新 Activity 的紫色主页、白色占位和灰色播放器壳。
- 旧窗口快照仍然关闭（`ROTATION_SNAPSHOT_ENABLED=false`），不参与转场。
- 保留 1.2.6–1.2.8 性能优化；1.2.11 回滚基线不变。

## 1.2.11
- 回滚：关闭 1.2.9/1.2.10 的旧窗口快照遮罩。AM 在 `setRequestedOrientation` 后先重建 Activity，旧窗口和方向时序不可控；快照会变成屏幕中间横条，甚至抓到旧主页，反而把漏背景时间拉长。
- 保留 1.2.6–1.2.8 的性能优化（队列预热延后、旋转前收队列、扫描降频、tick 放宽），转场表现回到 1.2.8 基线。
- 快照代码保留但由 `ROTATION_SNAPSHOT_ENABLED=false` 关闭，后续要做“保窗口/旧帧”时再单独开实验分支。

## 1.2.10
- 修复 1.2.9 快照遮罩在“窗口还没真正转成横屏”时就挂上，导致旧画面变成屏幕中间一条横向小卡片的问题；现在等 decor 宽度 > 高度后再挂，旋转前每 50ms 重试，最多等 1200ms。
- 快照改为只抓 `player_fragments_host` 播放页宿主，不再把三点菜单/底部 sheet 一起抓进快照，避免旧菜单在转场里出现鬼影。
- 快照仍只抓第一次竖屏进横屏；回竖屏/超时/重复旋转会摘掉旧遮罩并回收位图。

## 1.2.9
- 漏背景修复：横屏旋转前抓一张旧播放页快照，Activity 重建后的新窗口首帧先显示这张快照，等 AM 自己画出横屏首帧后再淡出，遮住原来会露出的 AM 灰底/背景空窗。
- 快照只抓一次：只在第一次从竖屏进横屏时抓，`onCreate` 的 re-ensure 不会重复抓横屏画面；从横屏回竖屏会主动回收。
- 快照为半分辨率 ARGB 位图，旋转 90° 后铺满横屏窗口；如果 AM 首帧慢于 900ms，仍会先露快照再淡出。

## 1.2.8
- 性能：横屏落地后的队列预热从 1200ms 推迟到 2800ms，避开 AM 首帧；K40S 上 23.160 的 `doFrame 280ms` 不再和转场抢主线程。
- 性能：横屏旋转前把队列浮层直接藏掉，不再让旧窗口带着队列卡片参与转场；新窗口仍按重建后的 clean player 处理。
- 性能：`normalizeBottomButtons` 复用 `sQBtnComment/sQBtnQueue` 缓存，挂得住就不再每 tick 全树 `collectButtonsRaw`。
- 性能：歌词模糊兜底从每 500ms 扫一次放宽到 1500ms；`forceSheetOpaque` 从 3 次补偿减到 2 次。
- 性能：横屏稳定 2.5 秒后 tick 从 500ms 放宽到 1000ms，减少稳态全树复查。

## 1.2.7
- 回归：自定义“清除”只触发 `header_queue_history` 的原生清除，仍然只清播放历史，不动“继续播放”队列；不再走 `clearQueueSection`/`ACTION_CLEAR_QUEUE_SECTION` 兜底。
- 历史为空时 `E6.a()` 本来就不会弹确认框（`a0.h0=false` 直接 return），现在按这个原生语义处理并打 `clear history empty` 日志。

## 1.2.6
- 性能：横竖屏切换后的前 300ms 只做轻量方向校验，`uiTweak` 里的全树间距/材质扫描、`queueTweak` 的预热和队列捕获延后，避免和 AM 的 Activity relaunch/layout 抢主线程。
- 性能：`tuneLandscapeSpacing` 增加布局签名，尺寸不变时不再每 500ms 遍历整棵 View 树；`bottom safe shift` 日志只在数值变化时打印。
- 性能：`findRightQueue` 增加右栏列表缓存；队列关闭时不再每 tick 全树扫描 `queue_main_content`。
- 性能：队列材质/文字样式限制为 1.6s 一次；`ipqPatrolArtwork` 从 700ms 放宽到 900ms，并在首次 `SecurityException` 后关闭 MediaSession 取图，避免每 900ms 抛异常 + 打整段堆栈。

## 1.2.5
- 明确区分两个同 id 的 `header_history_container`：`header_queue_history` 的“清除”只清媒体库播放历史，且历史为空时 `E6.a()` 直接 return，所以 `performClick=true` 也不会弹确认框；`header_queue_section` 才是“播放队列”的清除。
- 自定义“清除”现在只对 `header_queue_section` 的原生按钮执行 `performClick`，跳过历史 header；找不到有效 section 按钮时退回服务层 `clearQueueSection()`。
- 新增 `layout=...` 日志，可直接确认拿到的是 history 还是 section。

## 1.2.4
- “清除”按钮改走同进程 `MediaPlaybackService` 的 `Q.i.clearQueueSection()` / `Q.h.clearQueueSection()`，不再只依赖 MediaSession 自定义 action；`H0(0)` 只作为兜底。
- 增加 `ipq: clear found / via Y9.f / via controller / service failed` 日志，可直接判断服务实例和控制器的状态。
- debug 广播新增 `clear` 命令，便于不注入触摸也能复现。

## 1.2.3
- 修复队列右栏“清除”按钮偶发点击无效：原先 `performClick` 可能命中 `header_history_container` 里已 GONE、binding 已为空的 `clear_button`，`performClick` 返回 true 但实际没清；预热使用中 `findByIdName` 又会跳过预热子树，直接报 `no clear button`。现在改为直接调用 AM 的 `ACTION_CLEAR_QUEUE_SECTION`，失败再按当前可见的原生按钮兜底。
- 清理按钮不再依赖 `sPrewarmClearRef`：预热 root 里有两个同 id 的 `clear_button`，按 `isShown()` 优先挑当前真正可见的那个，并在日志里打印候选状态。

## 1.2.2
- 修「Activity 重建后播放队列偶发一直载入」的根因：旧预热 `FrameLayout` 已随旧 decor 销毁，但 `sPrewarmRootRef` 仍非 null，`maybePrewarmQueue` 误以为“已在预热”直接 return，点击时又不 post 新预热，只能空等 45 tick 后自动关闭。现在以 root/rv 是否真正挂在当前 decor 上为准，重建时清掉旧引用并重新预热。
- `resetStaleAfterDecorChange` 无条件回收预热 fragment；横竖屏切换、从列表回播放页、Activity 重建后不再复用旧 View。

## 1.2.1
- 修复偶发“播放队列一直停在载入播放队列…”：预热失败/挂载异常不再只静默置 `sIpqOn=false`，会把占位字改成明确的失败提示，并加 3 秒看门狗。
- 修复空面板点击穿透：面板 `FrameLayout` 现在消费触摸，列表没挂上时点空白区域不会误触后面的歌词/播放控件。
- 队列打开时若预热曾失败，会清掉失败标记并异步重新预热一次；不再把一次失败锁死整个横屏会话。
- `RecyclerView` 首次 layout 前 `childCount=0` 时，改用 adapter 的 `getItemCount()` 判断是否已有歌曲，及时撤掉占位字。
- 点击队列不再在回调线程里同步创建预热 fragment，慢机上避免点一下先卡几百毫秒。

## 1.2.0
- 版本号升级到 1.2.0（versionCode 1200）。
- 横屏队列面板改为只驱动插件自己的右栏，不再切 AM 原生 `QUEUE` pane：左栏播放页保持 SONG 状态，不会出现双封面、整页位移或队列页残影。
- 开合观感按 AM 原生歌词展开/收起重做：面板原位 280ms 线性淡入/淡出，左栏交给 AM++ 的 `applyPanePresentation(true)` 带动画切换，封面、标题、进度条与底部按钮同一条节奏。
- 打开时先把歌词文字临时透明，面板盖住右栏后再恢复；关闭时先隐藏歌词，再让 AM++ 动画收起。
- 1.1.x 的预热队列、`FragmentTransaction` 反射、队列列表重新挂载和 `setAdapter` 重绑逻辑保留。

## 1.1.0
- 版本号升级到 1.1.0（versionCode 1100，高于 1.0.44 的 144，可直接覆盖安装）；功能与 1.0.44 一致。
- 收回队列改成原位淡出 120ms，不再横向滑出：用户截图里的「灰色隔断」其实是面板左缘滑过屏幕时的最后一条边，90ms 也会被截到。原位淡出时面板边缘不动，背后铺整屏快照，不会留下竖条。
- 打开面板时显式把 `alpha` 置 1，避免复用视图时继承上一次关闭的透明度。

## 1.0.43
- 修「队列开着约 3 秒后播放页自己移动」的真正触发点：1.0.42 只改了 `ipqFinishRestore`，但 `ensureSongPane` 在 2.6 秒没等到封面回到左半栏时仍会兜底 `ipqShowLiveLeft + ipqUnfreeze(160)`，把整屏宽的 SONG 左栏放出来。现在兜底只藏队列页、不再揭左栏，快照保持到关队列。
- 修「收回队列右边有隔断」：快照改成整屏抓取，开队列时用矩阵裁出左半；关闭时把同一张快照恢复成整屏原页面，盖住面板滑出露出的实时页，不再出现「左快照 + 右实时页」的竖缝。

## 1.0.42
- 修「队列开着几秒后播放页自己移动、出现两份封面」：`ipqFinishRestore` 在队列会话里提前 `ipqShowLiveLeft + ipqUnfreeze`，把真实 SONG 左栏（整屏宽度布局）放了出来，和半栏快照错位。现在队列打开期间一直保持快照，关队列时才揭真实左栏。
- 修「收回队列时右边像有一道灰色隔断」：面板滑出原来 240ms、减速曲线，最后一段会在屏幕最右留一条灰竖条。改为 90ms 加速曲线，并按整屏宽度位移，保证完全滑出。

## 1.0.41
- 修「播放页只留封面时收回队列，右下角出现两组歌词/队列按钮」：开队列的 PixelCopy 是整屏快照，右下两颗按钮会一起被拍进去。队列态按钮被隐藏后位置又和播放页不同，收回时快照里的旧按钮与实时页按钮叠在一起。现在拍快照前先隐藏浮动按钮，并等一帧（48ms）再抓，快照里不再带按钮。

## 1.0.40
- K80U（1280 高 / 520dpi）播放键贴住「无损 / Dolby Atmos」：`bottomShift` 把整组控件上移后，播放行额外下移被抵消，实测徽标底 1053、播放键顶 1047。对高屏高密度机型把播放/上一首/下一首这组再下移 10dp，和随机/循环同一条中线，并拉开与徽标的间距；1080p 的 K40s 不受影响。

## 1.0.39
- 修队列面板左上/左下圆角缺口里露出深灰直角：`ipqShowCurtain` 的幕布原来是 `0xFF38383A` 直角矩形，和面板 24dp 圆角不重合。幕布改为面板同款渐变并加同样的左侧圆角，圆角外直接透出专辑背景。

## 1.0.38
- 修「队列开着点专辑封面，左栏变成历史记录/小封面」：队列列表搬进侧栏后 `ipqScheduleSong` 已要求 pane 回 SONG，但之前排下的 QUEUE 重试仍可能在 j/k 被点封面复位后突然成功，把左栏切成队列页。`ipqRetryQueueSelect` 现在一旦 `sIpqSongAsked` 就丢弃所有后续 QUEUE 重试。

## 1.0.37
- 修关闭队列后左栏歌词双影：`ipqRevealAfterSong` 原来用 `ipqUnfreeze(0)` 让快照淡出 220ms，快照为了对齐封面做过左裁，里面的歌词比真实左栏偏左，淡出期间两套歌词并排。pane 已回到 SONG 后直接 `ipqDropFreeze()` 撤快照，不再交叉淡化。

## 1.0.36
- 快速关队列时不再强行清掉 `PlayerMainFragment` 的 `j/k` 过渡标志：如果 QUEUE 转场还没收尾，关闭第一次和 +300ms 先让路，等它自己结束再切 SONG；只有 +900ms 兜底才强清。避免两套 pane 转场叠在左栏，留下双封面/队列页鬼影。
- 每次 select 尝试（包括因过渡忙被跳过的）都推进 `sPaneSelectSeq`，确保开队列时排下的旧 500ms probe 不会在关闭后又把 pane 补回 QUEUE。
- 开队列同样先让路：SONG 转场没收尾时延迟 160/320/700ms 再补切 QUEUE；此时快照和侧栏已经盖住画面，不会露白。

## 1.0.35
- 增加 `sPaneSelectSeq`：每次 select 自增序号，500ms probe 回来发现不是最新序号就丢弃，不再按旧目标兜底。
- 关闭时保留全屏快照，等 pane 真正回到 SONG 后再显真实左栏并解冻，避免快照先淡出、左栏还没切好。

## 1.0.34
- 兜底 probe 只补“本次请求的目标 pane”，不再“只要不是 QUEUE 就切 QUEUE”。
- selectPane 前清 `PlayerMainFragment` 的 `j/k` 过渡守卫，修过渡被打断后永久 no-op。

## 1.0.33
- 修 `paneField` 的真实读法：AM++ session 里的 `paneField` 是一个 `java.lang.reflect.Field`，之前把它当枚举，probe 每次 `ClassCastException`，`amppCurrentPaneName()` 永远返回 null，导致 `ipqEnsureSongPane` 在 +300/+900 仍然反复 selectPane，同 pane 二次转场会把左栏淡出。
- 现在 `paneValueOf(session, controller)` 用 session 的 Field 去 controller 读真实 pane；`amppApplyLyricsPresentation`、probe、`amppCurrentPaneName` 全部走这个路径。已是 SONG 时只 apply presentation，不再重复切 pane。
- 去掉硬编码的 `AMLand core 1.0.28 loaded`（之前 1.0.31/32 日志也误报 1.0.28）。

## 1.0.32
- 关闭队列不再在动画开始时切 SONG，避免打断还在跑的 QUEUE 过渡；等面板拆掉后再切。
- `amppSelectPane` 改为优先对 attached session 调用：AM++ 的 sessions map 里残留旧 session 时，之前无条件取第一个会「日志 ok 但界面没切」。
- 修正 `paneField` 反射读错 receiver（之前 `pf.get(controller)` 必报 `Expected receiver of type ...Session, but got PlayerMainFragment`），现在能读到真实 pane。
- `ipqEnsureSongPane`：已是 SONG 只重算 presentation，只有仍是 QUEUE 才再 selectPane，避免同 pane 反复转场把左栏淡出。

## 1.0.31
- 修复「队列点开后快速点 X」后停在 QUEUE 左栏（历史记录/清除还在、右侧歌词露出来）：close 开始时的 SONG 切换会被 AM 还在跑的 QUEUE 过渡吞掉。面板拆掉后重新 reassert SONG，并在 +300/+900ms 各补一次；新开队列会让旧 close token 失效，避免误切。

## 1.0.30
- 修复「队列点开后快速点 X」后左栏只剩空白：快速关闭会打断 AM 的 pane 过渡，player_fragments_host 可能被停在 INVISIBLE；关闭/恢复时补回 host 的 visibility、translation 和 transitionAlpha，并打日志。

## 1.0.29
- 修复「队列点开后快速点 X」：PixelCopy 回调晚于关闭时会重新搭出侧栏/幕布，并把左栏藏掉，导致只剩歌词或卡片缺失。给每次开队列加会话 token，关闭后旧快照/旧 open 回调直接丢弃；关闭时也作废所有待回调。

## 1.0.28（2026-11-29）

- 歌词模糊兜底：AMLand 不生成模糊，但 AM++ 的「双向歌词模糊」偶发会把 `RenderEffect` 留在原生歌词行上。横屏非队列态每 500ms 扫一次 `lyrics_main_content`，发现 View RenderEffect / TextPaint MaskFilter 就清掉，并打 `lyrics blur cleared n=` 日志。

## 1.0.27（2026-11-29）

- 修「收起歌词只留封面」开队列时封面慢半拍：开队列时按目标左半栏位置裁切快照（封面/标题/控件第一帧就在队列左侧），不再等 AM 转场后才归位。
- 队列内部重新使用双栏 `lyricsExpanded=true`，歌词列由同色幕布和面板盖住；关闭队列时再恢复用户进入前的收起状态。
- 快照位移只在该用户收起歌词时启用；歌词已展开时保持整屏快照，避免几十像素的二次跳动。

## 1.0.26（2026-11-29）

- 修复「收起歌词只留封面」后开/关队列状态丢失：进入队列前记录 AM++ 的 `lyricsExpanded`，队列内部的 SONG 切换不再强制 `true`，关队列时原样恢复；收起歌词后关队列仍是封面态。
- 开队列时先铺右栏同色灰幕布，面板背景从第一帧就盖住歌词，只让内容从右侧滑入，滑动过程中不再从面板左边缘露出一条歌词。
- 队列打开期间暂时隐藏真实左栏，等封面回到左半边、位置确认后再撤快照并显出来；不再出现快照下面第二份封面、慢半拍才归位。
- 队列左边界改为量 `lyrics_main_content` 的 pane 根，面板能盖住整列歌词而不是差一条内边距。

## 1.0.25（2026-11-29）

- 歌词召唤按钮左移 24dp，拉开与队列按钮的间距。
- 触摸代理分界改为「歌词按钮右边到队列按钮左边」的中点，避免两颗按钮热区交叉误触。

## 1.0.24（2026-11-29）

- 队列收回新增反向滑动动画：面板向右滑出 240ms，滑完再拆视图；不再瞬间消失。
- 关闭动画期间阻止重复打开，动画结束/被打断都有兜底清理。

## 1.0.23（2026-11-29）

- 撤回 1.0.20～1.0.22 的屏幕外队列预热：AM 7.0.3 的 FragmentManager/FragmentTransaction 被 R8 混淆，预热 fragment 挂载无法稳定完成；按约定不再折腾这条路径。
- 队列恢复 1.0.19 的稳定原生流程，保留 1.0.18 的底部安全区适配；预热代码保留但不触发，后续可彻底清理。

## 1.0.22（2026-11-29）

- 继续修复预热：AM 的根 Fragment 列表里只有 1 个宿主 fragment，`PlayerMainFragment` 在子 FragmentManager 里。改为递归遍历 fragment 树查找，找到后再把预热队列 fragment 挂到它的 childFragmentManager。
- 预热失败仍自动回退，不影响正常队列。

## 1.0.21（2026-11-29）

- 修复 1.0.20 预热路径在 AM 7.0.3 上 `MainActivity` 没有 `getSupportFragmentManager` 导致的挂载失败：改为沿 AM 内部 `FragmentActivity` 的 `W(FragmentController).a(host).d(FragmentManager)` 取 FragmentManager，再枚举 fragment。
- 预热仍保持失败自动回退；日志版本号同步改为 1.0.21，方便确认加载。

## 1.0.20（2026-11-29）

- 横屏稳定 1.2s 后在屏幕外预热 AM 原生队列 fragment：首次点队列直接复用预热好的 RecyclerView，不再现场等列表构造（K80U 冷启动首开原来约 1.1s 才长出第一行）。
- 预热视图挂在 `player_fragments_host` 内、整体平移到屏幕外并打 tag，正常 `findByIdName` 会跳过；未就绪或预热失败自动回退原来的 `selectPane(QUEUE)` 流程。
- 预热打开路径不再切 AM 的 QUEUE/SONG pane，侧栏关闭后队列 view 收回预热容器，第二次及以后打开保持热态。

## 1.0.19（2026-11-29）

- 优化冷启动后第一次打开横屏队列的卡顿：原来列表搬进侧栏 360ms 后就把 AM 切回 SONG，打断队列页首次布局/图片绑定，第一行要 1.3s 才出现。改为等侧栏列表真的长出第一行后再切 SONG，等待期间保留全屏快照和「载入播放队列…」占位；超时兜底仍会切回。

## 1.0.18（2026-11-29）

- 修复 K80U（2772×1280、520dpi）横屏播放组件触底：固定 16/30dp 下移会把音量条底边压到距屏幕仅 6px。改为按音量条实际底边计算全局上移量，整块底部组件一起抬，保留进度条、无损徽标、播放行、音量条之间的相对间距；K40s 只微调。

## 1.0.17（2026-11-29）

- 修复队列弹出先黑一下：用户看到的右栏是插件自绘 `sIpqOv`，创建时底色写死 `0xFA121215`。改为创建即固定灰材质（`#505052 → #38383A`、95% 不透明、白字、24dp 左圆角、1px 描边），不再等 tick 二次刷。

## 1.0.16（2026-11-29）

- 队列材质改为固定中性灰（`#525254 → #3A3A3C`、92% 不透明、白色文字），不再跟随深/浅色切白或切黑。
- 材质可提前套到已存在但未显示的右栏队列 pane；递归清掉 pane 内不透明黑色 ColorDrawable 容器，减少“先黑一下再变色”。

## 1.0.15（2026-11-29）

- 修正右栏队列命中阈值：AM++ 双栏分界在 2400 宽屏上约 x=1124，旧条件 `x >= screenW/2 (1200)` 会漏掉；改为 `x > screenW/3`，材质/左栏兜底现在能命中。

## 1.0.14（2026-11-29）

- 队列材质改为在右栏 pane 根插入贴底材质层，避免原生黑色背景/子容器把 root background 盖住；加 `AMLand core 1.0.14 loaded` 和 probe 日志，便于确认新版本是否真的加载。

## 1.0.13（2026-11-29）

- 修复队列材质/左栏兜底命中错误副本的问题：AM++ 左右各有一份 queue_main_content，findViewById 会先拿到左栏隐藏副本；改为按 isShown + 屏幕右半区筛选真正显示的右栏列表。

## 1.0.12（2026-11-29）

- 原生队列右栏试用苹果材质：浅色暖灰半透明、深色炭灰半透明，左缘 24dp 圆角 + 1px 描边；面板内文字同步切换明暗，避免白字压浅底。

## 1.0.11（2026-11-29）

- 修复原生队列偶发把左栏 #player_container 设成 GONE 导致左半边整块空白：右侧 queue_main_content 可见时，tick 里把左栏 player_container 拉回 VISIBLE，不动正常收起状态。

## 1.0.10（2026-11-29）

- 兼容「队列关闭、左栏没有 #controls 包裹层」的布局：找不到 #controls 时直接以 #player_controls 作为锚点下移 16dp，再让播放行在同一锚点内下移 8dp；随机/循环 ModeButton 继续补 24dp，五个按钮最终都在 y≈955。
- 修复 1.0.9 中间三个按钮没动、随机/循环反而单独下移的错位。

## 1.0.9（2026-11-29）

- 修复 1.0.8 只移动播放键/上一首/下一首、没有移动随机/循环 ModeButton 导致的错位；现在五个按钮整行同步下移 8dp。
- 音量条再下移 4dp 到 30dp，保持播放行与音量条之间的间隙。

## 1.0.8（2026-11-29）

- 播放键/上一首/下一首/随机/循环这一行单独再下移 6dp，和上方「无损」徽标拉开距离；音量条同步再下移 4dp，避免被播放行压住。

## 1.0.7（2026-11-29）

- 在 1.0.6 基础上继续下移：播放控制块总位移改为 16dp，音量条 22dp；播放键与音量条之间保留约 17px 间距，音量条底部不压手势条。

## 1.0.6（2026-11-29）

- 横屏左栏底部间距调整：播放控制块整体下移 8dp，音量条再下移 18dp，让音量条和播放键之间留出空隙，同时利用底部原本空出来的空间；竖屏恢复原位。
- 保持 1.0.5 的按钮 enabled 守卫和 1.0.4 的亮度兜底。

## 1.0.5（2026-11-29）

- 真正修掉退出队列后底部按钮变灰：现场 dump 显示两颗 `ImageButton` 的 `enabled=false`，不是 alpha 问题。AM++ 的 `TabletPlayerComponents` 会持续把它们 `setEnabled(false)`，普通 tick 补 true 下一帧又被压回去；现在在 `View.setEnabled` 入口拦截针对这两颗按钮的 false，强制保持 enabled，视觉上不再进入 disabled 的灰色状态。
- 保留 1.0.4 的 VISIBLE/alpha/父容器复位作为兜底。

## 1.0.4（2026-11-29）

- 进一步修退出队列后底部歌词/队列按钮接近透明：不再只改按钮自身 alpha；每次横屏 tick 重新扫描底部两颗按钮，强制 `VISIBLE`、`alpha=1`、`imageAlpha=255`，并把最近 4 层透明祖先一起拉回不透明（AM 的 media controls 根会在队列转场里被做成半透明）。
- 保留 1.0.3 的代理按下基准修复和 `selected` 同步。

## 1.0.3（2026-11-29）

- 修复打开队列后底部「歌词 / 队列」按钮变暗：代理按下时不再把上一轮的半透明 alpha 当作基准，隐藏/恢复时也把这两颗按钮强制拉回不透明，并在退出队列后按实际 pane 同步 selected 状态。
- 修复队列打开时左栏播放页被 AM++ 的 paneMotion 平移走、和队列面板重叠或露出空白：切回 SONG 后重跑 `applyPanePresentation` 并把 `player_fragments_host` 的 translationX 归零；封面是否在左栏内也纳入 `ensureSongPane` 的确认条件。
- 「无损」徽标改为按屏宽缩放：2772 宽机型维持 0.82，1080p（2400 宽）约 0.71，最低 0.68，避免小屏上相对过大。

## 1.0.2（2026-11-29）

- 修复横屏关闭队列后右栏歌词空白、但歌词按钮仍高亮：AM++ 只把 `lyricsExpanded` 置回 true，没有重跑 `paneMotion`，右栏根停在 `INVISIBLE / alpha=0`。现在关闭队列后会让 AM++ 重算面板表现，并在歌词应展开时把右栏根、歌词视图和左右栏位移一起复位。
- 歌词栏修复只在 `lyricsExpanded=true` 时生效，用户主动收起歌词时不会被强行弹出。

## 1.0.1（2026-11-29）

- 横屏左栏的「无损」音质徽标缩放到 0.82，避免顶到左右时间轴；竖屏保持原尺寸。
- 修复横屏左下角「歌词 / 播放队列」按钮没有按动反馈：透明点击代理现在会在按下时给按钮加 `pressed` 态、降低 alpha、轻微缩放并触发触感反馈，抬起或取消后恢复。

## 1.0.0（2026-11-29）

- 公开发布基线：插件 ID 改为 `io.github.uultrasound.amland`，Java 包名同步改为 `io.github.uultrasound.amland.plugin`；`versionName` / `versionCode` 重置为 `1.0.0` / `100`。
- 功能与 0.3.79 相同，本次只做包名与版本号整理。
- **ID 变了，AM++ 会把 1.0.0 当成另一个插件**：装过 0.3.x 测试包的，先在 AM++ 里停用/删除旧插件，再导入 1.0.0。
- 调试广播前缀同步改为 `io.github.uultrasound.amland.dump` / `.dbg` / `.exportlog`。

## 0.3.79（2026-11-29）

本版把横屏队列从「能打开」推进到「可日常使用」，并完成分辨率自适应。

### 横屏队列

- 横屏点「队列」后，面板按 iPad 双栏停靠：左栏播放页原样不动，右栏铺满队列列表。
- 定位并隐藏歌词列根（不只是 `lyrics_main_content`），解决 AM 的歌词底色盖住队列行的问题。
- 队列列表上方 sticky 头保留，历史记录段标题缺失问题定位为宿主 `addHeadersInEachSection()` 只构造类型 4/7/9 头，类型 0 的 `header_queue_history` 无构造点；插件不伪造宿主数据。
- 面板关闭、退出播放页、Activity 重建后都能还原歌词列与面板状态；DecorView 变化时主动重置 stale view 引用。
- 修正「息屏再解锁 / 退出播放器再进」偶发回到旧 bug 队列：恢复时先校验面板与 RecyclerView 是否仍挂在当前窗口，失效则重置状态而不是复用旧引用。

### 分辨率自适应

- 代理点击框改为按评论/队列两颗按钮的实际坐标与尺寸计算。
- 按钮收集阈值改为按屏宽/屏高比例（0.68 / 0.70），翻译键尺寸改用 dp，歌词视口改按比例。
- 启动队列面板的左边界从屏宽一半起算，上限 `sw * 0.8`。
- 日志新增 `cfg: dpi / wdp / hdp / swdp / layout / isTablet`，方便核对资源桶。
- `wdp < 600` 时直接跳过队列面板：宿主在该宽度下走手机版布局，没有平板双栏可停靠。
- 2K（3200×1440）偶发队列加载失败修复：不再每 600ms 重发一次 `amppSelectPane("QUEUE")` 打断 AM 的 pane 转场；改为等待约 2.4s 后只补发一次。2K 下实测 268ms 完成 `rv attached 1708x625`。
- 队列 RecyclerView 等待窗口从 2.6s 放宽到 6s；失败时 dump fragment/host 结构（`diag host` / `diag frags`）便于定位。

### 诊断

- 新增 `com.amland.dump`（整棵 DecorView）与 `com.amland.dbg`（chain/tree/vis/alpha/bg/click/probe/lift/widenq/unwidenq/v3/v3drop/dockoff/dockon/dump/btninfo/ownq）调试广播。
- 保留环形日志与一键导出，默认不自动 dump 整树。

### 实测

- 2K 3200×1440：通过，`rv 1708x625`。
- 1.5K 2712×1220：通过，`rv 1440x515`。
- 1080p 2400×1080：通过，`rv 1120x451`。
- 720p 1600×720：宿主 `wdp=492` 无平板布局，插件跳过队列面板。
- 性能：横屏 + 队列打开，Janky 0%，p50 7ms。

> 0.3.8–0.3.78 为队列实现过程中的连续迭代版本，未逐版归档；本版为当前发布基线。

## 0.3.7

- 0.3.6 的列根查找停得太早（只到 `recycler_view_gradients` 的父级，那只是歌词列内部的一个 ConstraintLayout），底色依旧压在上面。
- 改为「一直向上，直到上一级已经包含队列面板（即 `player_root`）为止」，此时拿到的是歌词列真正的外层 FrameLayout，整根 INVISIBLE，连底色一起消失；退出时还原。
- 新增一次性 `player_root children=[...]` 日志（顺序 + 可见性 + alpha + 窗口坐标），用来确认到底是谁绘制在 host 之后。

## 0.3.6

- 面板几何完全对齐：dump 出现理想的 `#container [1299,0][1421x1280]`，`#queue_main_content` 6 行，行位置正确（`#upnext_item_container [1299,448]` 起）。
- 定位“行被盖住”的真凶：歌词列不在 `player_fragments_host` 里，只把 `lyrics_main_content` 设 INVISIBLE 时，其外层容器（带底色）仍然绘制，把队列行盖成一片褐色。
- 顺着「只有 1 个子 View」的祖先链爬到歌词列根，整根 INVISIBLE；日志打印 `lyrics col root=... children=[...]` 便于核对。
- 恢复（退出队列）时一并还原列根可见性。

## 0.3.5

- 修复面板整体上浮 106px：基准坐标改用「父容器窗口坐标 + getLeft/getTop」，不再从被平移过的 `getLocationInWindow` 反推，避免每帧漂移。
- 队列列表渐隐归零：`AlphGradientFrameLayout` 的上下渐隐高度是 AM 按 `controls` 顶部算出来的，`controls` 被收起后这个高度会盖满整列，行几乎全透明——每帧把两个渐隐尺寸置 0（日志 `queue gradient fade zeroed`）。

## 0.3.4

- 撤掉 0.3.3 的重挂 Adapter 实验（`setAdapter(null)` 会直接把队列内容清空，导致右栏空白）。
- 改为非破坏性恢复：行数为 0 时解除 `suppressLayout` 并 `requestLayout()`。
- 停靠前先记一份原生态数据 `native queue:`（AM 自己在左栏时的面板尺寸与列表状态），用来对比「横屏下 AM 原生队列是不是本来就没有行」。
- 新增 `queue list[...]` 一行状态：行数、适配器/布局管理器类名、是否被抑制、粘性头子 View 数、适配器里的集合字段大小。

## 0.3.3

- 修正上一版判断：渐变容器上的 `canvasLayerPaint` 本来就是 `null`（实测 4 个 255 的 Paint 都是渐变色笔，清空它没有作用），列表不显示另有原因。
- 新增 `dock dump`：停靠后 900ms 打印队列面板整棵视图树（类名/资源 id/窗口坐标/可见性/文本）、host 的每个子 View、RecyclerView 的 LayoutManager 与 Adapter 类名、适配器各 `*count*` 方法返回值，用来判断「列表到底有没有行」。
- 实验性兜底：若 900ms 时 RecyclerView 行数为 0 且 Adapter 存在，则重挂一次 Adapter 强制重新绑定。

## 0.3.2

- 关键修复：横屏队列内容被 AM 加在 `AlphaGradientFrameLayout` 上的 `canvasLayerPaint`（淡入遮罩）整块打到接近透明，这就是「列表行不渲染」的真正原因。停靠时调用 `setCanvasLayerPaint(null)` 清掉该遮罩并重绘。
- 诊断补充：`queue dock check` 会打印 holder 上每个 `Paint` 的 alpha 和 holder 的 LayoutParams 尺寸。

## 0.3.1

- 队列停靠修正：除了隐藏歌词所在的整列，还直接隐藏歌词列表本体 `lyrics_main_content`（之前祖先链没命中 host，导致歌词仍叠在队列上）。
- 停靠瞬间对队列面板整棵子树做一次 `alpha/transitionAlpha` 拉回 1，清掉 AM 入场转场跳过留下的半透明状态。
- 诊断日志增强：`queue dock check` 现在会打印面板/列表的 alpha、transitionAlpha、父容器类名与 alpha、列表 `rows`/`items`、holder 的 padding/clip、歌词可见性与祖先链，便于定位「行不显示」到底是没有行还是被压了透明度。

## 0.3.0

- **横屏队列页（按 iPad 双栏仿制）**：横屏点右下「队列」后，队列页整块搬到右栏歌词区，歌词整列隐藏，左栏播放页保持原样（封面/标题/控制不动）。
  - 实现方式改为「整块搬运队列面板」：不再把 RecyclerView 从渐变容器里摘出来重挂，而是把队列页根 `#container` 直接定位到歌词列（改 LayoutParams + 平移），页面内部结构保持原样。
  - 面板里的「顶部小封面行 / 随机·循环按钮 / 底部播放控制条」置为 `GONE`，让 ConstraintLayout 把它们折叠掉，队列列表铺满整列。
  - 列表 `paddingBottom=352` 清 0、关闭 `clipToPadding`（这正是横屏下队列行看不见的直接原因）。
  - 队列打开期间每 tick 复位左栏：播放卡下移归零、封面 `alpha/transitionAlpha` 拉回 1（AM 队列态会做共享元素转场把封面“搬”到队列顶部小图）。
  - 队列页关闭或离开播放页时完整还原（面板 LayoutParams/平移、被隐藏部件、歌词列、左栏）。
- 队列打开后额外补 3 次 120ms 内的重排，避免要等下一次 500ms tick 才摆正。
- 新增停靠诊断日志：`queue dock v2` / `queue dock check`（面板与列表的实际几何、父容器类名、行数与首行高度）。
- 版本号 0.2.8 → 0.3.0（versionCode 10 → 11）。

## 0.2.8

- 性能收敛（面向中低端机）：
  - 移除 `tick()` 里的自动整树 dump（原每 3 秒遍历一次 View 树找“队列”文本并整树打日志）。
  - 队列侧栏扫描 `queueTweak()` 默认关闭（`QUEUE_DOCK_ENABLED=false`），不再每 tick 扫宿主视图树。
  - 逐帧探针降频到每 3 帧采样一次；日志时间格式化改用 `ThreadLocal` 复用。
  - 无横屏时轮询从 500ms 放慢到 1500ms。
  - `itemCount` 日志改为条数变化时输出。
- 新增 `docs/PERFORMANCE.md`，说明各热点开销与实测方法。

## 0.2.7

- 离开播放页改为「等收起动画停下再转竖屏」：探针发现离开后先等 420ms，若仍是 `DRAGGING/SETTLING`（state 1/2）则每 150ms 复查，动画稳定后才转，修掉了旋转与动画抢帧导致的掉帧。
- 逐帧探针（`Choreographer`）替代部分 500ms 轮询判断，状态字段做缓存，每帧开销可忽略。
- 复查期间若又回到播放页（state 3），自动取消回正。

## 0.2.6

- 新增逐帧探针，离开播放页的发现延迟从「最多 500ms」降到 4 帧（约 33～66ms）。

## 0.2.5

- 新增「快路径」：确认在播放页待过后，一旦掉出 220ms 复查即回正。
- 状态抖动容错：最近 1.2s 内见过播放页时不算离开。

## 0.2.4

- 修复「安装/更新后第一次点横屏模式会转过去又弹回」：插件 `onLoad` 时就用宿主 Application 初始化上下文，第一次点击即可正常写 prefs。
- 离开判定增加「最近 3 秒内见过播放页则忽略」的防抖。

## 0.2.3

- 日志导出改到公共下载目录 `Download/amland/`（走 MediaStore，无需存储权限）。
- Activity 重建后主动兜一次横屏，修掉旋转重建后弹回竖屏。
- 增加 `forcePortrait` 调用栈日志。

## 0.2.2

- 菜单行图标改为插件自绘的横屏图标，不再受 AM 行模板影响。
- 新增日志导出（最初版本写 App 外部目录）。

## 0.2.1

- 修复注入行视图类型不匹配：从真实菜单行复制字段当模板，注入行与原生行对齐（图标、缩进、行高一致），不再被底边裁切。
- 插入后强制列表重新测量。

## 0.2.0

- 重构为 AM++ 插件形态：新增 `compat` 兼容层与 `LandscapePlugin` 入口，`LandscapeCore` 保留原逻辑。

## 0.1.0

- 插件连通性 demo：宿主版本识别、生命周期观察、设置页。
