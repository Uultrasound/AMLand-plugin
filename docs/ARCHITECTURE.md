# 架构说明

## 组成

```
src/com/amland/plugin/
├── LandscapePlugin.java   # AmppPlugin 入口：onLoad / onStart / onStop / createSettings
├── LandscapeCore.java     # 全部业务逻辑（由 LSPosed 版 MainHook 机械移植）
├── AmLog.java             # 带环形缓冲的日志 + 导出到 Download/amland
└── compat/                # Xposed -> AM++ PluginHooks 的兼容垫片
    ├── Env.java           # 持有 PluginContext / PluginHooks / ClassLoader，注册与回收 hook
    ├── XC_MethodHook.java # 与 Xposed 同形的 before/after 回调
    ├── XposedBridge.java  # hookMethod
    └── XposedHelpers.java # findClass / findAndHookMethod / callMethod / newInstance / 字段读写
```

`compat` 是刻意的：原 LSPosed 版是 1600 行紧密耦合的 hook 代码，重写风险高，用一层薄垫片把 `PluginHooks.hook()` 伪装成 Xposed API，可以让旧逻辑原样跑，行为可对照验证。

## 关键 hook 点

| 目标 | 用途 |
| --- | --- |
| `Activity#setRequestedOrientation` | `sWant` 期间把宿主想改回竖屏的请求改写为横屏 |
| `Activity#onCreate / onResume / onStop` | 记录 Activity、初始化 app context、前台宽限窗口、切后台保持横屏 |
| `ActionSheetDialogFragment#onViewCreated` | 歌曲三点菜单出现时注入「横屏模式」行 |
| `common.actionsheet.t#getItemCount / getItemAtIndex` | 在数据源末尾追加我们的行 |
| `common.actionsheet.e#z(int, View, CollectionItemView)` | 接管点击漏斗，避免宿主按自己的行号索引越界 |
| `BottomSheetBehavior` 状态字段 `n0` | 判定当前是否停在播放页（3=展开，4/5=收起/隐藏） |

## 状态机（简版）

- `mode()`：开关持久化在宿主 `amland_prefs/landscape_mode`。
- `sWant`：本次播放页是否已经要求横屏。
- `sArmed`：宿主确实进过播放页（第一次 4/5 后置位），避免列表页误开横屏。
- `sGrace`：回前台后 1.5s 宽限窗口，窗口内仍是展开态就保持横屏。
- `sHoldUntilMs`：刚开启横屏后的 8s 保护窗口，期间不判离开。
- `sLastExpandedMs` / `sWasExpanded`：最近一次确认在播放页的时间与标记，用于防抖和快路径。

## 离开播放页的判定链

1. **逐帧探针**：横屏生效后 `Choreographer` 每帧读一次状态（字段已缓存，仅一次 `Field.get`）；连续 4 帧非展开态即认为离开。
2. **等动画**：420ms 后复查，若 state 仍是 `1/2`（`DRAGGING/SETTLING`）则每 150ms 再查，最多 5 次，动画停下再转。
3. **兜底**：500ms 轮询 + 「连续 2 次掉出」+「最近 1.2s 内见过播放页则忽略」。
4. 确认离开后：关开关 → 还原歌词视口 → `forcePortrait(Activity)`。

## 歌词视口

对 `lyrics_main_content` 整体 `translationY` 上移，并 `setClipBounds` 裁切：

- `target = artworkTop + 300`
- `dy = rc.height/2 - target`
- 上界 `dy + topPad - rl[1]`，下界 `dy + (rcBottom - botPad) - rl[1]`
- `botPad` 由翻译键位置测得，取不到时回退 238；裁切高度小于 400 时整体回退。
