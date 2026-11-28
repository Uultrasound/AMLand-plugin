# 性能说明

设计目标是「中低端机也能长期挂着」：插件只在必要时工作，热路径里不放全树遍历、不放反射建表、不重复申请帧回调。

## 各热点的开销

| 路径 | 频率 | 开销 |
| --- | --- | --- |
| 逐帧探针（`Choreographer`） | 横屏期间每 3 帧采样一次（约 20～40Hz） | 一次缓存的 `Field.get`，几微秒；行为对象所属 View 未挂窗口时才重扫一次 |
| 500ms 轮询 `tick()` | 横屏中或开关开着 500ms；否则 1500ms | 一次 `findBehavior`（走缓存 WeakReference）+ 一次 `readState` |
| `uiTweak` | 每 tick 调用 | 3 次 `getLocationInWindow`；`translationY` 已在目标位时直接跳过，不会重复触发布局 |
| 菜单注入 | 打开三点菜单时 | 一次性反射构造 + 字段拷贝，之后只做 count/index 替换 |
| 日志 | 事件发生时 | 环形缓冲 4000 条；时间格式化用 `ThreadLocal` 复用 `SimpleDateFormat` |

## 已移除/关掉的重负载

- **自动整树 dump**：早期调试用的 `autoDumpQueue()` 每 3 秒会遍历整棵 View 树找“队列”文本，命中后还会把整个装饰视图层级打进日志。已从 `tick()` 移除，只在手动广播时 dump。
- **队列侧栏扫描**：旧 `queueTweak()` 每 tick 扫 `player_fragments_host` 找 `queue_main_content` 的路径已停用（`QUEUE_DOCK_ENABLED=false`）；现在只在队列面板打开/尺寸变化时定位一次 RecyclerView，关闭时做一次还原，不在热路径里反复扫描。
- **每帧采样降频**：探针从每帧降到每 3 帧，延迟仍远小于收起动画时长（420ms 等待 + 150ms 复查）。
- **itemCount 日志**：从每次调用都打，改为条数变化时才打，避免菜单打开时几十行日志。

## 没有做的事（避免额外开销）

- 不注册任何 `ContentObserver` / 定时 Alarm / 后台 Service。
- 不 hook 高频方法（`onDraw`、`onBindViewHolder`、`dispatchTouchEvent` 之类）。
- 不用 `ViewTreeObserver` 常驻监听整棵树，只在需要时对目标 View 直接读写。
- 关闭横屏后逐帧探针立即停止（`sWant=false` 时不再重新 post）。
- 无横屏时轮询降速到 1500ms，且不读视图树以外的任何东西。

## 怎样实测

设备连上后：

```bash
# 帧率/掉帧
adb shell dumpsys gfxinfo com.apple.android.music reset
# 播放几分钟横屏后
adb shell dumpsys gfxinfo com.apple.android.music | grep -E "Janky|50th|90th|99th"

# CPU 占用（插件在宿主进程里）
adb shell top -d 5 -o PID,CPU,ARGS | grep apple.android.music

# 看插件自己有没有刷屏
adb logcat -d -s AMLand | wc -l
```

判断标准：横屏静置（歌词滚动中）时 CPU 不应有周期性尖峰；`logcat` 里不应出现每秒多条 `state=` 或 `out of player` 之类的刷屏。
