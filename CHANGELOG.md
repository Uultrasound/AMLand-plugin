# Changelog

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
