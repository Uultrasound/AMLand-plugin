# Changelog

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
