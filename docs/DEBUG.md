# 调试

## 看日志

```bash
adb logcat -s AMLand AppleMusicEnhancer
```

插件内部所有日志都会进环形缓冲（最多 4000 条），并同步输出到 logcat（tag `AMLand`）。

## 导出日志文件

两种方式：

1. AM++ →「插件」→「AMLand 横屏」→「插件设置」→「导出日志到 Download/amland」
2. 广播：

```bash
adb shell am broadcast -a io.github.uultrasound.amland.exportlog -p com.apple.android.music
adb pull /sdcard/Download/amland/
```

文件写到公共下载目录 `Download/amland/amland-<时间戳>.log`（走 MediaStore，不需要存储权限）。MediaStore 不可用时退到 App 外部目录（`Android/data/com.apple.android.music/files/amland`）。

## 关键日志行

| 日志 | 含义 |
| --- | --- |
| `mode -> true/false` | 开关写入 prefs |
| `landscape applied` | 已请求横屏 |
| `state=3 want=true mode=true` | 轮询读到的状态 |
| `frame probe -> left player (state=x), wait animation then rotate` | 逐帧探针发现离开 |
| `leave waits animation: state=1 attempt=n` | 收起动画还没停，继续等 |
| `leave confirmed after animation (from=1 now=4)` | 动画结束，开始转竖屏 |
| `leave canceled: still in player` | 复查时又回到播放页，取消回正 |
| `forcePortrait` + 调用栈 | 谁把它拉回竖屏的 |

## 现场排查清单

- 菜单里没有「横屏模式」：看 `sheet shown` / `row item prepared` 是否出现；没有说明 `ActionSheetDialogFragment#onViewCreated` 没命中（类名随版本变化）。
- 点了没反应：看点击后是否有 `mode -> true`，没有则是 `sAppCtx` 或点击漏斗问题。
- 转了又弹回：看 `forcePortrait` 的调用栈，以及 `state=` 序列。
- 卡顿：看 `frame probe` 与 `forcePortrait` 的时间差，若同一毫秒说明没等动画。

## 调试广播

`LandscapeCore` 内置了一个私有调试广播，只在开发时用：

```bash
adb shell am broadcast -a io.github.uultrasound.amland.dump -p com.apple.android.music
```

会把当前窗口的 View 层级打到 logcat（递归、最多 1600 节点）。
