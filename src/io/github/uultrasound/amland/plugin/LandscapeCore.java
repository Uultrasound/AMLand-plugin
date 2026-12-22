package io.github.uultrasound.amland.plugin;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewGroup;
import android.widget.TextView;
import io.github.uultrasound.amland.plugin.compat.XC_MethodHook;
import io.github.uultrasound.amland.plugin.compat.XposedBridge;
import io.github.uultrasound.amland.plugin.compat.XposedHelpers;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;

/* loaded from: classes.dex */
public class LandscapeCore {
    private static final String KEY_LAND = "landscape_mode";
    private static final int LANDSCAPE = 6;
    private static final String PLAYER_VIEW = "com.apple.android.music.player.LyricsBackgroundLayerView";
    private static final int PORTRAIT = 7;
    private static final String PREFS = "amland_prefs";
    private static final String ROW_TAG = "amland_landscape_row";
    private static final String ROW_TITLE = "横屏模式";
    private static final String SHEET_CLASS = "com.apple.android.music.common.actionsheet.ActionSheetDialogFragment";
    private static final int SHEET_COLLAPSED = 4;
    private static final int SHEET_EXPANDED = 3;
    private static final int SHEET_HIDDEN = 5;
    /** Material BottomSheetBehavior.STATE_HALF_EXPANDED = 6。7.1.0 播完转场后会短暂停在 6，
     *  以前只认 3，于是被当成「已经离开播放页」直接回竖屏，连带黑幕/relaunch 一顿操作。 */
    private static final int SHEET_HALF_EXPANDED = 6;

    /** 3 和 6 都算「人在播放页」。 */
    static boolean isPlayerState(int st) {
        return st == SHEET_EXPANDED || st == SHEET_HALF_EXPANDED;
    }
    private static final String TAG = "AMLand";
    private static final boolean QUEUE_DOCK_ENABLED = false;
    /** iPad 方案：把播放页宿主放宽到整屏（和 dock 互斥，先只留一个开着）。 */
    private static final boolean QUEUE_WIDEN_ENABLED = false;
    /** 横屏落地后先让 AM 自己画完首帧，再开始建队列预热，避免 280ms 的 doFrame 抢在转场里。 */
    private static final long PREWARM_AFTER_LANDSCAPE_MS = 900L;
    /** 1.2.11：旧窗口快照在 AM 的 relaunch/方向时序下会变成横条或抓到旧主页，先关闭。 */
    private static final boolean ROTATION_SNAPSHOT_ENABLED = false;
    /** 1.3.1：回竖屏没有 ActionSheet 要关，黑幕合成等待比进横屏短；仅这一处提速。 */
    private static final long PORTRAIT_CURTAIN_COMPOSITE_MS = 120L;
    private static final String TARGET_PKG = "com.apple.android.music";
    private static Activity sActivity;
    private static Context sAppCtx;
    /** 1.6.30：崩溃兜底（把异常堆栈落到 Download/amland/crash-*.log）只装一次。 */
    private static volatile boolean sCrashRecorderOn = false;
    /** 1.6.31：我们自己造的预热 fragment 清单（含已经被 drop、但事务没收拾干净仍留在 FM 里的那些）。
     *  复用分支必须跳过它们：它们只有 qxf 推过来的历史记录，没有「队列 / 继续播放」，
     *  被当成原生实例复用就会退化成「只剩历史记录」。 */
    private static final java.util.ArrayList<java.lang.ref.WeakReference<Object>> sSyntheticFrags =
            new java.util.ArrayList<>();
    /** 1.6.31：开关计数，只用于日志对号。 */
    private static int sIpqSeq = 0;
    /** 1.6.40：本次打开已经重建过几次队列（退化时自动重建，最多 2 次）。 */
    private static int sIpqRepairs = 0;
    /** 1.6.32：detach 期间「谁删了兄弟视图」的探针。 */
    private static volatile boolean sDetachWatchOn = false;
    private static volatile long sDestroyAtMs = -1L;
    private static java.lang.reflect.Field sFldChildren;
    private static java.lang.reflect.Field sFldCount;
    /** 1.6.33：dispatchDetachedFromWindow 的嵌套深度。 */
    private static int sDetachDepth = 0;
    /** 1.6.34：此刻正在遍历子视图的容器（用于判定“同步删除会踩空”）。 */
    private static final java.util.ArrayList<android.view.ViewGroup> sDetachGroups =
            new java.util.ArrayList<>();
    /** 1.6.36：detach 冻结期间保存的 {ViewGroup, View[], 原计数}。 */
    private static final java.util.ArrayList<Object[]> sDetachSnaps = new java.util.ArrayList<>();
    /** 2.0.1：每次 dispatchDetachedFromWindow 进来时是否过了冻结门，after 里按同一份结果配对。 */
    private static final java.util.ArrayList<Boolean> sDetachFrozen = new java.util.ArrayList<>();
    /** 1.6.36：打印冻结日志（排查期true，稳定后可关）。 */
    private static boolean sLogDetach = false;
    private static Object sBeh;
    private static Handler sHandler;
    private static long sLandscapeAtMs;
    private static int sOriginalCount;
    private static int sLastLoggedCount = -1;
    private static Object sRowItem;
    private static Object sSheetFrag;
    private static boolean sSheetKnown;
    private static int sSheetState;
    private static WeakReference<View> sSheetViewRef;
    private static Object sSource;
    private static int sTickRuns;
    private static int sLastLoggedState = -99;
    private static boolean sWant = false;
    private static boolean sAppliedLandscape = false;
    // 1.2.9：旋转前抓一张旧窗口快照，新 Activity 首帧先盖上去，避免 AM 灰底/背景空窗露出来。
    private static android.graphics.Bitmap sRotationSnapshot;
    /** 1.2.12：不画旧帧，只取封面主色/渐变色，在新 Activity 上铺一层纯色遮灰。 */
    private static int sRotationCoverColor;
    private static boolean sRotationCoverArmed;
    private static long sRotationCoverAtMs;
    /** 1.5.0：进入横屏的短状态，只有这段时间才强行锁横屏，其余放行 AM 自己的请求。 */
    static boolean sEntering;
    static long sEnterAtMs;
    /** 1.5.3：最近一次 Activity.onCreate 的时刻。转屏重建期间 sheet 会先报一次 4，用它把这阵子的 4 忽略掉。 */
    static long sLastCreateMs;
    // 1.5.0：非 final（不是编译期常量），用来整体关掉帧探针/黑幕又保留旧代码
    static boolean sProbeOff = true;
    static boolean sCurtainOff = false; // 1.5.4：黑幕重新打开（转屏时需要它接住那一帧）
    private static WeakReference<View> sRotationCoverOverlayRef = new WeakReference<>(null);
    /** 1.3.1：横屏回竖屏复用同一套纯黑幕；sWant 此时已经是 false，需要单独记住。 */
    private static boolean sReturnTransition;
    private static long sRotationSnapshotAtMs;
    private static long sRotationSnapshotAttachAtMs;
    private static WeakReference<View> sRotationOverlayRef = new WeakReference<>(null);
    private static WeakReference<View> sOldFreezeRef = new WeakReference<>(null);
    /** 1.2.25：转屏前的纯黑幕布；旧窗口 snapshot 是黑的，MIUI 缩成卡片也不会露出播放页/菜单。 */
    private static WeakReference<View> sOldBlackCurtainRef = new WeakReference<>(null);
    /* 1.5.0：横屏队列的磨砂玻璃材质（当前封面模糊 + 压暗）缓存。 */
    private static android.graphics.drawable.Drawable.ConstantState sFrostState;
    private static String sFrostStateKey = "";
    private static String sFrostApplyKey = "";
    /** 1.6.43：面板开着时的轻量轮询——盯封面 drawable 的换代，换歌就立刻换材质。 */
    private static Runnable sFrostPollRunnable;
    private static int sFrostSrcId = Integer.MIN_VALUE;
    private static long sFrostPendingAt = 0;
    /** 1.6.44：正在把 RecyclerView 从预热容器搬进侧栏。窗口期内屏蔽它的 onDetachedFromWindow。 */
    private static volatile boolean sIpqMovingRv = false;
    private static boolean sRvShieldInstalled = false;
    /** 1.6.47：横屏里发现 AM 还停在 QUEUE pane（切后台转竖屏再转回来就会这样），纠回 SONG。 */
    private static long sPaneGuardAt = 0;
    private static int sPaneGuardTries = 0;
    private static long sFrostApplyAtMs;
    private static boolean sRestoring = false;
    private static boolean sWatching = false;
    private static boolean sInFg = false;
    // 1.6.51：onPause 已到但 onStop 还没到的这段时间，算子已经"在后台"了
    private static volatile boolean sPaused = false;
    private static boolean sArmed = false;
    private static int sOutStreak = 0;
    // 从后台回到前台后的宽限窗口：先等界面重建完，再严格判断「是否仍停在播放页」
    private static boolean sGrace = false;
    private static long sGraceAtMs = 0L;
    // 刚点开横屏时的保护窗口：这段时间内不做“离开播放页就还原”的判定，
    // 避免首次开启时旋转过程中状态读不到播放页而被误判回竖屏。
    private static long sHoldUntilMs = 0L;
    // 最近一次确认“停在播放页”的时刻，防止状态抖动（3<->4）被误判成离开
    private static long sLastExpandedMs = 0L;
    // 曾经真的在播放页待过（用于「刚离开就立刻回正」的快路径）
    private static boolean sWasExpanded = false;
    private static boolean sQuickPending = false;
    // 逐帧探针：进入横屏后每帧看一眼播放页还在不在，掉了就立刻回正（不再靠 500ms 轮询）
    private static boolean sFrameWatching = false;
    private static int sMissingFrames = 0;
    private static int sFrameSkip = 0;
    private static boolean sLeaveScheduled = false;
    private static int sLeaveAttempts = 0;
    private static java.lang.reflect.Field sStateField;
    private static Class<?> sStateFieldOwner;
    // 调试用：adb broadcast 触发一次视图树 dump
    private static boolean sDebugRegistered = false;
    private static int sDumpCount = 0;
    private static long sQueueDumpAtMs = 0L;
    // 调试开关：关掉后完全不动队列面板（用来看 AM 横屏原生态）
    private static boolean sDockEnabled = true;
    private static boolean sQMaskKilled = false;

    static {
        sSheetState = -1;
        sOriginalCount = -1;
    }

    /**
     * 1.6.30：装一个 UncaughtExceptionHandler，闪退时把堆栈和我们自己的状态一起写进
     * Download/amland/crash-*.log，再把异常交回上一个 handler。
     * 之所以要这个：真机 adb 掉线抓不到 logcat，而「横屏从菜单切回竖屏就闪退」到底崩在谁家，
     * 只有拿到栈才能定论——栈里有 io.github.uultrasound.amland 的帧才是我们的锅。
     */
    /**
     * 2.0.5：兜底 Apple Music 7.1.0 的人声衰减切换 NPE。
     * 点击人声按钮时 PlayerLyricsViewFragment 回调会取
     * FullWidthAlphaGradientFlexboxLayout.T.get(0) 并调用 a.b(colors,...)；
     * 如果渐变布局的 mask 表还没生成（w() 时 flexLines 为空或被 v() 清空），
     * get(0) 为 null 直接把主线程崩掉。这里在 w() 之后保证 key=0 至少有一个
     * 占位 mask（rect 高度为 0，不参与绘制），等真实 flexLines 生成后由原 w()
     * 覆盖；点的仍是原生逻辑，人声开关照常生效。
     */
    private static boolean sVocalGuardOn = false;
    private static boolean sVocalGuardLogged = false;
    private static void installVocalGradientGuard(ClassLoader cl) {
        if (sVocalGuardOn) return;
        sVocalGuardOn = true;
        try {
            Class<?> grad = Class.forName(
                    "com.apple.android.music.common.views.FullWidthAlphaGradientFlexboxLayout",
                    false, cl);
            Class<?> mask = Class.forName(
                    "com.apple.android.music.common.views.FullWidthAlphaGradientFlexboxLayout$a",
                    false, cl);
            // 7.1.0：内部类 a 的构造器是 (outer, a, b, c, d)，字段 T/U 被混淆成 N/O；
            // 旧版是 (a,b,c,d) + this$0。这里按签名找，不写死字段名。
            java.lang.reflect.Constructor<?> maskCtor = null;
            for (java.lang.reflect.Constructor<?> c : mask.getDeclaredConstructors()) {
                Class<?>[] pt = c.getParameterTypes();
                if (pt.length == 5 && pt[0].isAssignableFrom(grad)
                        && pt[1] == Integer.TYPE && pt[2] == Integer.TYPE
                        && pt[3] == Integer.TYPE && pt[4] == Integer.TYPE) {
                    maskCtor = c;
                    break;
                }
            }
            if (maskCtor == null) {
                throw new NoSuchMethodException("mask ctor (outer,int,int,int,int) not found");
            }
            maskCtor.setAccessible(true);
            final java.lang.reflect.Constructor<?> ctor = maskCtor;
            final java.util.List<java.lang.reflect.Field> arrays = new java.util.ArrayList<>();
            for (java.lang.reflect.Field f : grad.getDeclaredFields()) {
                if (android.util.SparseArray.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    arrays.add(f);
                }
            }
            if (arrays.isEmpty()) {
                throw new NoSuchFieldException("no SparseArray mask fields");
            }
            int hooked = 0;
            for (final Method m : grad.getDeclaredMethods()) {
                if (!"w".equals(m.getName()) || m.getParameterTypes().length != 2) continue;
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object layout = param.thisObject;
                            if (layout == null) return;
                            for (java.lang.reflect.Field f : arrays) {
                                Object raw = f.get(layout);
                                if (!(raw instanceof android.util.SparseArray)) continue;
                                android.util.SparseArray<?> masks = (android.util.SparseArray<?>) raw;
                                if (masks.get(0) != null) continue;
                                Object placeholder = ctor.newInstance(layout, 0, 0, 0, 0);
                                ((android.util.SparseArray<Object>) masks).put(0, placeholder);
                                if (!sVocalGuardLogged) {
                                    sVocalGuardLogged = true;
                                    AmLog.i(TAG, "vocal gradient guard: placeholder key=0 field="
                                            + f.getName() + " size=" + masks.size());
                                }
                            }
                        } catch (Throwable t) {
                            AmLog.e(TAG, "vocal gradient guard repair FAILED", t);
                        }
                    }
                });
                hooked++;
            }
            AmLog.i(TAG, "vocal gradient guard hooked=" + hooked
                    + " maskFields=" + arrays.size());
        } catch (Throwable t) {
            AmLog.e(TAG, "vocal gradient guard install FAILED", t);
        }
    }

    private static void installCrashRecorder() {
        if (sCrashRecorderOn) return;
        sCrashRecorderOn = true;
        try {
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread t, Throwable e) {
                    try {
                        AmLog.e(TAG, "UNCAUGHT thread=" + (t == null ? "?" : t.getName())
                                + " state:" + stateSnapshot(), e);
                        String path = AmLog.exportCrash(sAppCtx);
                        android.util.Log.e(TAG, "crash log written -> " + path);
                    } catch (Throwable ignored) {
                        // 崩溃路径里不允许再抛
                    }
                    if (prev != null) prev.uncaughtException(t, e);
                }
            });
            AmLog.i(TAG, "crash recorder installed prev=" + prev);
        } catch (Throwable t) {
            AmLog.e(TAG, "crash recorder install FAILED", t);
        }
    }

    /** 崩溃时打一行状态，便于事后判断「崩在什么阶段」。 */
    private static String stateSnapshot() {
        StringBuilder sb = new StringBuilder();
        sb.append(" want=").append(sWant)
                .append(" applied=").append(sAppliedLandscape)
                .append(" ipqOn=").append(sIpqOn)
                .append(" entering=").append(sEntering)
                .append(" restoring=").append(sRestoring)
                .append(" returnTransition=").append(sReturnTransition);
        try {
            Activity a = sActivity;
            if (a != null) {
                sb.append(" act=").append(a.getClass().getSimpleName())
                        .append(" req=").append(a.getRequestedOrientation())
                        .append(" cfgOri=").append(a.getResources().getConfiguration().orientation)
                        .append(" finishing=").append(a.isFinishing());
                if (Build.VERSION.SDK_INT >= 17) sb.append(" destroyed=").append(a.isDestroyed());
            }
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }

    /**
     * 1.6.32：抓「横转竖闪退」的元凶。
     * 崩溃是 ViewGroup.dispatchDetachedFromWindow 循环里踩到 null 子视图（NPE）。
     * 唯一能造成空洞的写法：某个子视图在 onDetachedFromWindow 里把「同一个父容器里的兄弟」删了。
     * 这里在 Activity.onDestroy 前后开一个时间窗，把窗口内的 removeView/removeViewAt/removeAllViews
     * 连同调用栈一起打出来——谁删的、删的谁，一目了然。
     */
    /**
     * 1.6.44：RecyclerView 被搬进侧栏时会走 onDetachedFromWindow，它内部要把 scrap 视图回收一遍；
     * 但这时列表刚好在 rebind（预热 fragment 的 items=3 刚绑完），回收撞上"还挂着的视图"，
     * 抛 IllegalArgumentException: Scrapped or attached views may not be recycled，
     * 整个 ipqAttach 直接失败 —— 面板只剩标题条、一首歌都没有。
     * 我们不关心它那次回收（视图马上要换父容器重新 layout），只在搬移窗口里跳过它。
     */
    private static void installRvDetachShield() {
        if (sRvShieldInstalled) return;
        sRvShieldInstalled = true;
        try {
            Class<?> rvCls = XposedHelpers.findClass("androidx.recyclerview.widget.RecyclerView",
                    LandscapeCore.class.getClassLoader());
            XposedHelpers.findAndHookMethod(rvCls, "onDetachedFromWindow", new XC_MethodHook() {
                // 1.6.49：before 里的 setResult 在 AM++ 的 SDK 下不生效（结果只能在 after 写回），
                // 所以改成"让它抛，抛完在 after 把异常吞掉"。after 里 setResult 会走
                // call.returnResult(null)，SDK 同时把 throwable 清成 null，这次 detach 才算真正作废。
                protected void afterHookedMethod(XC_MethodHook.MethodHookParam p) {
                    Throwable t = p.getThrowable();
                    if (t == null) return;
                    String msg = String.valueOf(t.getMessage());
                    if (!(t instanceof IllegalArgumentException) || !msg.contains("Scrapped")) return;
                    AmLog.i(TAG, "rv: detach throwable swallowed (moving=" + sIpqMovingRv + ")");
                    p.setResult(null);
                }
            });
            AmLog.i(TAG, "rv detach shield installed");
        } catch (Throwable t) {
            AmLog.i(TAG, "rv detach shield install failed " + t);
        }
    }

    private static void installDetachWatcher() {
        if (sDetachWatchOn) return;
        sDetachWatchOn = true;
        try {
            XposedHelpers.findAndHookMethod(Activity.class, "onDestroy", new XC_MethodHook() {
                protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                    sDestroyAtMs = SystemClock.uptimeMillis();
                    try {
                        Activity a = (Activity) p.thisObject;
                        AmLog.i(TAG, "watcher: onDestroy begin "
                                + (a == null ? "?" : a.getClass().getSimpleName()));
                    } catch (Throwable ignore) {
                    }
                }
            });
        } catch (Throwable t) {
            AmLog.e(TAG, "watcher: hook onDestroy FAILED", t);
        }
        try {
            XposedHelpers.findAndHookMethod(android.view.ViewGroup.class, "removeView",
                    android.view.View.class, new XC_MethodHook() {
                        protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                            Object child = p.args == null || p.args.length == 0 ? null : p.args[0];
                            if (deferRemoval(p, p.thisObject, child, "removeView")) return;
                            logRemoval(p.thisObject, child, "removeView");
                        }
                    });
            XposedHelpers.findAndHookMethod(android.view.ViewGroup.class, "removeViewAt",
                    Integer.TYPE, new XC_MethodHook() {
                        protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                            int idx = ((Integer) p.args[0]).intValue();
                            Object child = null;
                            try {
                                if (p.thisObject instanceof android.view.ViewGroup) {
                                    child = ((android.view.ViewGroup) p.thisObject).getChildAt(idx);
                                }
                            } catch (Throwable ignore) {
                            }
                            if (deferRemoval(p, p.thisObject, child, "removeViewAt(" + idx + ")")) return;
                            logRemoval(p.thisObject, child, "removeViewAt(" + idx + ")");
                        }
                    });
            XposedHelpers.findAndHookMethod(android.view.ViewGroup.class, "removeAllViews",
                    new XC_MethodHook() {
                        protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                            if (deferRemoval(p, p.thisObject, null, "removeAllViews")) return;
                            logRemoval(p.thisObject, null, "removeAllViews");
                        }
                    });
            // 2.0.6：其它删除入口也一并拦。只要父容器正在 dispatchDetachedFromWindow 遍历中，
            // removeView/removeViewAt/removeAllViews/removeViews 也会把 mChildren 前移、留下 null 洞，
            // 循环拿旧 count 继续读就会在 child.dispatchDetachedFromWindow() 空指针。
            try {
                XposedHelpers.findAndHookMethod(android.view.ViewGroup.class, "removeViewInLayout",
                        android.view.View.class, new XC_MethodHook() {
                            protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                                Object child = p.args == null || p.args.length == 0 ? null : p.args[0];
                                deferRemoval(p, p.thisObject, child, "removeViewInLayout");
                            }
                        });
            } catch (Throwable ignore) {}
            try {
                XposedHelpers.findAndHookMethod(android.view.ViewGroup.class, "removeViews",
                        Integer.TYPE, Integer.TYPE, new XC_MethodHook() {
                            protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                                deferRemoval(p, p.thisObject, null, "removeViews");
                            }
                        });
            } catch (Throwable ignore) {}
            try {
                XposedHelpers.findAndHookMethod(android.view.ViewGroup.class, "removeAllViewsInLayout",
                        new XC_MethodHook() {
                            protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                                deferRemoval(p, p.thisObject, null, "removeAllViewsInLayout");
                            }
                        });
            } catch (Throwable ignore) {}
            try {
                for (Method m : android.view.ViewGroup.class.getDeclaredMethods()) {
                    if (!"removeViewInternal".equals(m.getName()) || m.getParameterTypes().length != 2) continue;
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                            deferRemoval(p, p.thisObject, null, "removeViewInternal");
                        }
                    });
                }
            } catch (Throwable ignore) {}
            AmLog.i(TAG, "watcher: ViewGroup removal hooks installed");
            // 1.6.36：不再指望“拦住谁”。框架的遍历是
            //   final View[] children = mChildren; count = mChildrenCount;
            //   for (i<count) children[i].dispatchDetachedFromWindow();
            // 只要遍历中有任何一条我们挂不上钩的私有路径删了子视图，children[i] 就会变成 null。
            // 做法：遍历开始时把子视图快照出来，把 mChildrenCount 临时置 0（框架的循环于是空转），
            // 由我们自己按快照逐个 detach；结束时还原计数。数组不再被并发改写，空位无从产生。
            XposedHelpers.findAndHookMethod(android.view.ViewGroup.class,
                    "dispatchDetachedFromWindow", new XC_MethodHook() {
                        protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                            // 2.0.1：全局冰冻不再对全 App 生效。主页/列表页的 ViewGroup 脱窗（切页、弹层、
                            // 列表回收）跟我们的转屏无关，以前每个 ViewGroup 都要做一遍快照+反射重派，是主页卡顿源之一。
                            boolean gate = detachFreezeGate();
                            sDetachFrozen.add(Boolean.valueOf(gate));
                            if (!gate) return;
                            sDetachDepth++;
                            try {
                                if (!(p.thisObject instanceof android.view.ViewGroup)) return;
                                final android.view.ViewGroup vg =
                                        (android.view.ViewGroup) p.thisObject;
                                sDetachGroups.add(vg);
                                sanitizeHoles(vg, "dispatch");
                                // 2.0.3：删掉「快照 + 把 mChildrenCount 置 0 + 手动对每个子 View
                                // 反射调 dispatchDetachedFromWindow」那套冻结。它会绕过 ViewGroup
                                // 自己的 detach 记账：Compose 的 AndroidViewHolder 在 onDetachedFromWindow
                                // 里要从 snapshotObserver 摘观察者，被我们提前/额外调一次后直接抛
                                // IllegalStateException（Expected AndroidViewHolder to be attached...），
                                // 我们在这里吞掉后 FragmentContainerView.removeView 正常 detach 又抛一次，
                                // 进程崩溃（点 AM 设置/转屏重建后必现）。现在只压实 null 空洞，detach 交给框架。
                            } catch (Throwable t) {
                                AmLog.i(TAG, "detach: freeze failed " + t);
                            }
                        }

                        protected void afterHookedMethod(XC_MethodHook.MethodHookParam p) {
                            int gn = sDetachFrozen.size();
                            boolean gate = gn > 0 && Boolean.TRUE.equals(sDetachFrozen.remove(gn - 1));
                            if (!gate) return;
                            if (sDetachDepth > 0) sDetachDepth--;
                            try {
                                int n = sDetachGroups.size();
                                if (n > 0) sDetachGroups.remove(n - 1);
                            } catch (Throwable ignore) {
                            }
                            // 2.0.3：mChildrenCount 不再被我们改动，无需还原。
                        }
                    });
            AmLog.i(TAG, "watcher: detach freeze installed");
        } catch (Throwable t) {
            AmLog.e(TAG, "watcher: hook ViewGroup removal FAILED", t);
        }
        // 兜底：销毁前扫一遍树，把已经存在的「空洞」找出来并压实，避免它再炸。
        try {
            XposedHelpers.findAndHookMethod(Activity.class, "onDestroy", new XC_MethodHook() {
                protected void beforeHookedMethod(XC_MethodHook.MethodHookParam p) {
                    try {
                        Activity a = (Activity) p.thisObject;
                        // 1.6.37：先把我们自己造的预热 fragment 从 FM 里撤掉，再让它销毁。
                        dropPrewarmFragment();
                        View d = a == null || a.getWindow() == null ? null : a.getWindow().getDecorView();
                        if (d instanceof ViewGroup) scanHoles((ViewGroup) d, "onDestroy");
                    } catch (Throwable ignore) {
                    }
                }
            });
        } catch (Throwable t) {
            AmLog.e(TAG, "watcher: hook hole scan FAILED", t);
        }
    }

    /** 2.0.1：detach 冻结只在跟横屏/播放页相关的窗口里生效（转屏、预热增删、销毁兜底）；
     *  主页等无关页面的 ViewGroup 脱窗一律直接放行，不再做快照+反射重派。 */
    private static boolean detachFreezeGate() {
        if (sIpqMovingRv || sPrewarmDropping) return true;
        if (sWant || sAppliedLandscape || sEntering || sReturnTransition || sRestoring) return true;
        if (isPlayerState(sSheetKnown ? sSheetState : -1)) return true;
        if (sGrace && SystemClock.uptimeMillis() - sGraceAtMs < 1500L) return true;
        long d = sDestroyAtMs;
        return d > 0 && SystemClock.uptimeMillis() - d < 3000L;
    }

    /** 1.6.36：安全地写 mChildrenCount（超过数组长度时截断）。 */
    private static void setChildCount(android.view.ViewGroup vg, int n) {
        View[] arr = null;
        try {
            arr = (View[]) XposedHelpers.getObjectField(vg, "mChildren");
        } catch (Throwable t) {
            try {
                if (sFldChildren == null) {
                    sFldChildren = android.view.ViewGroup.class.getDeclaredField("mChildren");
                    sFldChildren.setAccessible(true);
                }
                arr = (View[]) sFldChildren.get(vg);
            } catch (Throwable t2) {
                AmLog.i(TAG, "detach: mChildren unreadable " + t2);
                return;
            }
        }
        if (n < 0) n = 0;
        if (arr != null && n > arr.length) n = arr.length;
        try {
            XposedHelpers.setIntField(vg, "mChildrenCount", n);
        } catch (Throwable t) {
            try {
                if (sFldCount == null) {
                    sFldCount = android.view.ViewGroup.class.getDeclaredField("mChildrenCount");
                    sFldCount.setAccessible(true);
                }
                sFldCount.setInt(vg, n);
            } catch (Throwable t2) {
                AmLog.i(TAG, "detach: mChildrenCount unwritable " + t2);
            }
        }
    }

    /**
     * 2.0.6：只要 parent 自己正在 dispatchDetachedFromWindow 的遍历里，就跳过这次删除。
     * 原因：父容器进入遍历后 count 已缓存，子视图的 onDetachedFromWindow 里同步删兄弟/删自己
     * （Compose dispose、FragmentTransition、悬浮玻璃会话 close 都会做）会把 mChildren 前移，
     * 数组尾部留下 null，循环下一次就 NPE。
     * 跳过删除不动树结构：被删的子 View 随后仍会被父容器自己的 detach 循环正常 detach 一次，
     * 不再出现 2.0.3 里“手动快照重派导致双重 detach”的问题。仅对 detach 遍历中的父容器生效，
     * 其它时机的 removeView 原样执行。
     */
    private static boolean deferRemoval(XC_MethodHook.MethodHookParam p, Object parent,
            Object child, String how) {
        try {
            if (sDetachDepth <= 0 || !(parent instanceof android.view.ViewGroup)) return false;
            boolean active = false;
            for (int i = sDetachGroups.size() - 1; i >= 0; i--) {
                if (sDetachGroups.get(i) == parent) { active = true; break; }
            }
            if (!active) return false;
            String pc = parent.getClass().getName();
            String cc = child == null ? "-" : child.getClass().getName()
                    + (child instanceof View ? "#" + Integer.toHexString(System.identityHashCode(child)) : "");
            AmLog.i(TAG, "watcher: DEFER " + how + " parent=" + pc + " child=" + cc
                    + " detachDepth=" + sDetachDepth);
            p.setResult(null);
            return true;
        } catch (Throwable t) {
            AmLog.i(TAG, "watcher: deferRemoval failed " + t);
            return false;
        }
    }

    /** 只在销毁时间窗内打，避免平时刷屏。 */
    private static void logRemoval(Object parent, Object child, String how) {
        if (sDetachDepth <= 0) return;
        long now = SystemClock.uptimeMillis();
        long since = sDestroyAtMs < 0 ? Long.MAX_VALUE : now - sDestroyAtMs;
        try {
            String pc = parent == null ? "?" : parent.getClass().getName();
            String cc = child == null ? "-" : child.getClass().getName()
                    + (child instanceof View
                    ? "#" + Integer.toHexString(System.identityHashCode(child)) : "");
            // 1.6.33：sDetachDepth > 0 说明这次删除发生在 dispatchDetachedFromWindow 的遍历里，
            // 那就是 NPE 的成因（数组前移、循环仍按旧 count 跑）。
            AmLog.i(TAG, "watcher: " + how + " parent=" + pc + " child=" + cc
                    + " t=" + since + "ms detachDepth=" + sDetachDepth
                    + (sDetachDepth > 0 ? "  <<< REMOVE-DURING-DETACH" : "")
                    + "\n" + callerFrames(12));
        } catch (Throwable ignore) {
        }
    }

    /** 只留真正调用方的帧：把自己和插件运行时的帧都剔掉。 */
    private static String callerFrames(int depth) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (StackTraceElement e : new Throwable().getStackTrace()) {
            String c = e.getClassName();
            if (c.startsWith("io.github.uultrasound.amland.plugin")) continue;
            if (c.startsWith("dev.amenhancer.plugin.runtime.Plugin")) continue;
            if (c.startsWith("de.robv") || c.startsWith("java.lang.reflect")) continue;
            sb.append("  at ").append(c).append('#').append(e.getMethodName())
                    .append(':').append(e.getLineNumber()).append('\n');
            if (++n >= depth) break;
        }
        return sb.toString();
    }

    /** 递归检查并压实 null 空洞（正常情况不会有，出现就说明有人绕过了 ViewGroup 的记账）。 */
    private static void scanHoles(ViewGroup vg, String why) {
        if (vg == null) return;
        sanitizeHoles(vg, why);
        int n = vg.getChildCount();
        for (int i = 0; i < n; i++) {
            View c = vg.getChildAt(i);
            if (c instanceof ViewGroup) scanHoles((ViewGroup) c, why);
        }
    }

    private static void sanitizeHoles(ViewGroup vg, String why) {
        try {
            if (sFldChildren == null) {
                sFldChildren = android.view.ViewGroup.class.getDeclaredField("mChildren");
                sFldChildren.setAccessible(true);
                sFldCount = android.view.ViewGroup.class.getDeclaredField("mChildrenCount");
                sFldCount.setAccessible(true);
            }
            View[] arr = (View[]) sFldChildren.get(vg);
            int n = sFldCount == null ? 0 : sFldCount.getInt(vg);
            if (arr == null || n <= 0 || n > arr.length) return;
            int nulls = 0;
            int first = -1;
            for (int i = 0; i < n; i++) {
                if (arr[i] == null) {
                    nulls++;
                    if (first < 0) first = i;
                }
            }
            if (nulls == 0) return;
            int w = 0;
            for (int i = 0; i < n; i++) {
                if (arr[i] != null) arr[w++] = arr[i];
            }
            for (int i = w; i < n; i++) arr[i] = null;
            sFldCount.setInt(vg, w);
            AmLog.i(TAG, "watcher: HOLE " + why + " parent=" + vg.getClass().getName()
                    + " count=" + n + " nulls=" + nulls + " first=" + first
                    + " -> compacted=" + w);
        } catch (Throwable t) {
            AmLog.i(TAG, "watcher: hole scan failed " + t);
        }
    }

    /** 2.0.1：原 Activity.onResume afterHook 体，改由 Application.ActivityLifecycleCallbacks 调，避免与 AM++ 内置生命周期 HLE 撞方法。 */
    private static void handleActivityResumed(Activity activity) {
        try {

                        
                        if (activity == null) {
                            return;
                        }
                        Activity unused = LandscapeCore.sActivity = activity;
                        try {
                            // 2.0.2：预热 fragment 留在 childFM saved state 里，恢复时容器 id 已重新生成，
                            // 同样会 "No view found for id"。这里尽早把保存态过滤挂到 FM 类上（只需一次），
                            // 后续任何保存/重建（包括恢复出来的 FM）都会剔除 tag=amland_prewarm。
                            LandscapeCore.ensureFmSaveFilter(LandscapeCore.findActivityFragmentManager(activity));
                        } catch (Throwable ignore) {}
                        boolean wasFg = LandscapeCore.sInFg;
                        LandscapeCore.sInFg = true;
                        LandscapeCore.sPaused = false;
                        if (!wasFg) {
                            LandscapeCore.sGrace = true;
                            LandscapeCore.sGraceAtMs = SystemClock.uptimeMillis();
                            AmLog.i(LandscapeCore.TAG, "back to foreground -> grace start");
                            // 1.6.46：从后台回来时 AM 可能还停在 QUEUE pane（我们面板没开的时候
                            // 那就是它原生队列露在右栏）。横屏模式下发现这种残留就切回播放页。
                            final Activity act2 = activity;
                            try {
                                act2.getWindow().getDecorView().postDelayed(new Runnable() {
                                    public void run() {
                                        try {
                                            if (!LandscapeCore.mode() || LandscapeCore.sIpqOn) return;
                                            String pane = LandscapeCore.amppCurrentPaneName();
                                            if ("SONG".equals(pane)) return;
                                            AmLog.i(LandscapeCore.TAG,
                                                    "resume: pane stuck at " + pane + " -> back to SONG");
                                            LandscapeCore.ipqEnsureSongPane(Boolean.TRUE, "resume");
                                        } catch (Throwable ignore5) {
                                        }
                                    }
                                }, 700L);
                                // 1.6.50：回来时如果横屏请求被系统/AM 抹掉了，重新按一次。
                                act2.getWindow().getDecorView().postDelayed(new Runnable() {
                                    public void run() {
                                        try {
                                            if (!LandscapeCore.sWant || !LandscapeCore.mode()) return;
                                            if (act2.getRequestedOrientation() == LandscapeCore.LANDSCAPE) return;
                                            AmLog.i(LandscapeCore.TAG, "resume: re-apply landscape (req="
                                                    + act2.getRequestedOrientation() + ")");
                                            LandscapeCore.setLandscape(act2);
                                        } catch (Throwable ignore6) {
                                        }
                                    }
                                }, 320L);
                            } catch (Throwable ignore6) {
                            }
                        }
                        if (LandscapeCore.sAppCtx == null) {
                            Context unused2 = LandscapeCore.sAppCtx = activity.getApplicationContext();
                        }
                        // onCreate 时如果系统配置还没切到横屏，onResume 再兜一次遮罩。
                        LandscapeCore.maybeAttachRotationSnapshot(activity);
                        LandscapeCore.maybeAttachRotationCover(activity);
        } catch (Throwable ignored) {
        }
    }

    /** 2.0.1：原 Activity.onPause afterHook 体（同上）。 */
    private static void handleActivityPaused(Activity act) {
        if (act == null) return;
        try {

                        
                        LandscapeCore.sPaused = true;
                        if (LandscapeCore.sWant) {
                            AmLog.i(LandscapeCore.TAG, "onPause (keep landscape)");
                        }
        } catch (Throwable ignored) {
        }
    }

    static void init(final String pkg, final ClassLoader classLoader) throws Exception {
        if (TARGET_PKG.equals(pkg)) {
            AmLog.i(TAG, "AMLand core loaded");
            try {
                if (sAppCtx == null) {
                    sAppCtx = io.github.uultrasound.amland.plugin.compat.Env.context().getApplication();
                    AmLog.i(TAG, "app context from plugin: " + (sAppCtx != null));
                }
            } catch (Throwable t) {
                AmLog.e(TAG, "app context init FAILED", t);
            }
            // 2.0.1：开关语义是「这一次横屏」——用户在菜单里点开才转，离开播放页就关上。
            // 进程刚起时不可能有横屏会话在跑，若 KEY_LAND 残留 true（上次被划掉/被杀没走到清理），
            // 菜单会显示「已开启」，用户点一下反被关掉不转屏，看起来就是「点了没反应」。
            // 只在进程内第一次 init 归零；同一进程转屏重建不会再进这里（landscape 配置下也跳过）。
            if (!sInitResetDone) {
                sInitResetDone = true;
                boolean landCfg = false;
                try {
                    landCfg = sAppCtx != null && sAppCtx.getResources().getConfiguration().orientation
                            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
                } catch (Throwable ignored) {
                }
                if (mode() && !landCfg) {
                    setMode(false);
                    AmLog.i(TAG, "stale landscape switch cleared on process start");
                }
            }
            // 2.0.1：原来全局 hook Activity.onResume / onPause，AM++ 管理器报「冲突详情」：
            // 内置 hle.metadata-lifecycle.activity 也挂这两个方法。改用 Application 的
            // ActivityLifecycleCallbacks，效果相同（进程内所有 Activity 都会回调），且不再占生命周期钩子。
            try {
                android.app.Application app = sAppCtx instanceof android.app.Application
                        ? (android.app.Application) sAppCtx
                        : (sAppCtx == null ? null : (android.app.Application) sAppCtx.getApplicationContext());
                if (app != null) {
                    app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
                        public void onActivityCreated(Activity a, Bundle b) {
                        }

                        public void onActivityStarted(Activity a) {
                        }

                        public void onActivityResumed(Activity a) {
                            handleActivityResumed(a);
                        }

                        public void onActivityPaused(Activity a) {
                            handleActivityPaused(a);
                        }

                        public void onActivityStopped(Activity a) {
                        }

                        public void onActivitySaveInstanceState(Activity a, Bundle b) {
                        }

                        public void onActivityDestroyed(Activity a) {
                        }
                    });
                    AmLog.i(TAG, "activity lifecycle via Application callbacks");
                }
            } catch (Throwable t) {
                AmLog.e(TAG, "register activity lifecycle callbacks FAILED", t);
            }
            installCrashRecorder();
            installVocalGradientGuard(classLoader);
            installDetachWatcher();
            installRvDetachShield();
            startWatcher();
            try {
                XposedHelpers.findAndHookMethod(Activity.class, "setRequestedOrientation", new Object[]{Integer.TYPE, new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.1
                    protected void beforeHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        if (!LandscapeCore.sRestoring && LandscapeCore.sWant && LandscapeCore.wantKeepLandscape()) {
                            Object obj = methodHookParam.args[0];
                            if ((obj instanceof Integer) && ((Integer) obj).intValue() != LandscapeCore.LANDSCAPE) {
                                AmLog.i(LandscapeCore.TAG, "req=" + obj + " -> " + LandscapeCore.LANDSCAPE + " (sWant)");
                                methodHookParam.args[0] = Integer.valueOf(LandscapeCore.LANDSCAPE);
                            }
                        }
                    }
                }});
                AmLog.i(TAG, "hook setRequestedOrientation OK");
            } catch (Throwable th) {
                AmLog.e(TAG, "hook setRequestedOrientation FAILED", th);
            }
            try {
                // 1.2.13：新 Activity 的首帧窗口背景先设成封面主色，避免先闪白/紫；content 起来后自然盖住。
                XposedHelpers.findAndHookMethod(Activity.class, "onCreate", new Object[]{Bundle.class, new XC_MethodHook() {
                    protected void beforeHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        Activity activity = (Activity) methodHookParam.thisObject;
                        if (activity == null || !LandscapeCore.sRotationCoverArmed
                                || (!LandscapeCore.sWant && !LandscapeCore.sReturnTransition)) return;
                        LandscapeCore.setRotationAnimationJumpcut(activity);
                        // 1.4.1：不再把窗口背景刷成纯黑。
                        // AM 在 onCreate 期间就会按窗口背景亮度给搜索框、右上角菜单按钮这些半透明控件定色，
                        // 刷黑会让它们定成深色且不会自己恢复（1.4.0 只把背景还原了，控件还是残留深色）。
                        // 首帧防闪由 onCreate.after 挂的黑幕负责，窗口要到 onResume 后才会真正画出来，够盖住。
                    }
                }});
                AmLog.i(TAG, "hook window background OK");
            } catch (Throwable th) {
                AmLog.e(TAG, "hook window background FAILED", th);
            }
            try {
                XposedHelpers.findAndHookMethod(Activity.class, "onCreate", new Object[]{Bundle.class, new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.2
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        Activity activity = (Activity) methodHookParam.thisObject;
                        if (activity == null) {
                            return;
                        }
                        Activity unused = LandscapeCore.sActivity = activity;
                        LandscapeCore.sLastCreateMs = SystemClock.uptimeMillis();
                        if (LandscapeCore.sAppCtx == null) {
                            Context unused2 = LandscapeCore.sAppCtx = activity.getApplicationContext();
                        }
                        // 新横屏窗口一创建就把旧窗口快照盖上去；等 AM 自己画出首帧后再淡出。
                        LandscapeCore.maybeAttachRotationSnapshot(activity);
                        LandscapeCore.maybeAttachRotationCover(activity);
                        // 旋转会重建 Activity，新窗口默认回到竖屏，而 AM 未必会再调一次 setRequestedOrientation。
                        // 这里在重建后主动兜一次横屏，避免“转了又弹回竖屏”。
                        final Activity a = activity;
                        final boolean wantLang = LandscapeCore.sWant && LandscapeCore.mode();
                        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                            public void run() {
                                try {
                                    // 1.2.23：只在系统配置还是竖屏时才补转。新 Activity 通常
                                    // requestedOrientation=-1，但配置已经是横屏，旧条件会在
                                    // 300ms 后再 setRequestedOrientation 一次，等于二次 relaunch。
                                    android.content.res.Configuration cfg =
                                            a.getResources().getConfiguration();
                                    if (wantLang && LandscapeCore.sWant && LandscapeCore.mode()
                                            && LandscapeCore.sEntering
                                            && SystemClock.uptimeMillis() - LandscapeCore.sEnterAtMs < 3000L
                                            && (cfg.orientation
                                            != android.content.res.Configuration.ORIENTATION_LANDSCAPE
                                            || a.getRequestedOrientation() == LandscapeCore.PORTRAIT)) {
                                        AmLog.i(LandscapeCore.TAG, "onCreate -> re-ensure landscape");
                                        LandscapeCore.setLandscape(a);
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                        }, 300L);
                    }
                }});

                XposedHelpers.findAndHookMethod(Activity.class, "onStop", new Object[]{new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.4
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        boolean z;
                        Activity activity = (Activity) methodHookParam.thisObject;
                        if (activity == null) {
                            return;
                        }
                        try {
                            z = activity.isChangingConfigurations();
                        } catch (Throwable th2) {
                            z = false;
                        }
                        LandscapeCore.sInFg = false;
                        long uptimeMillis = SystemClock.uptimeMillis() - LandscapeCore.sLandscapeAtMs;
                        if (!z && uptimeMillis >= 2000) {
                            // 划到后台（进程还没死）：屏幕保持横屏，不转竖屏、关开关留到回前台再判。
                            // 回前台后由 tick 在宽限窗口内严格校验「是否仍停在播放页」：
                            //   还在播放页 -> 继续横屏；已经退回列表/收起 -> 才算离开，关开关并转竖屏。
                            // 裸退（back 关掉 Activity / 被系统结束）时屏幕不能留在横屏，
                            // 否则进程崩掉后桌面会跟着横着，看起来像插件把系统搞坏了。
                            boolean finishing = false;
                            try {
                                finishing = activity.isFinishing();
                            } catch (Throwable ignored) {
                            }
                            if (finishing) {
                                AmLog.i(LandscapeCore.TAG, "activity finishing -> reset portrait before destroy");
                                LandscapeCore.resetLyrics(activity);
                                // 2.0.1：横屏是一次性的，开关随会话结束一起关掉，下次点菜单才是从「已关闭」->「已开启」。
                                if (LandscapeCore.mode()) {
                                    LandscapeCore.setMode(false);
                                }
                                LandscapeCore.sArmed = false;
                                LandscapeCore.sWant = false;
                                LandscapeCore.sAppliedLandscape = false;
                                LandscapeCore.clearRotationSnapshot();
                                LandscapeCore.clearRotationCover();
                                if (activity.getRequestedOrientation() != LandscapeCore.PORTRAIT) {
                                    LandscapeCore.forcePortrait(activity);
                                }
                                return;
                            }
                            // 1.5.1：裸退（home / back / 划掉）一律先回竖屏再走，不再“留到回前台再判”。
                            // 留着横屏的后果：窗口还是 2772x1280，显示已经转回竖屏，
                            // 系统只能按 1280/2772 把它缩到 591 高居中显示——
                            // 也就是视频里那块“横屏播放页缩成一条、上下全黑、点不动”。
                            if (LandscapeCore.sWant) {
                                // 1.6.50：只要开关还开着，切后台就什么都不动——保持横屏请求、保持开关。
                                // 以前这里对"面板没开"的情况会走下面那套裸退：关开关 + forcePortrait，
                                // 于是切后台就转竖屏，回前台还是竖屏（用户 19:35 视频）。
                                // 面板开着时多一步：把面板收起、右栏回播放页，回来不至于露出原生队列。
                                if (LandscapeCore.sIpqOn) {
                                    AmLog.i(LandscapeCore.TAG, "background with panel open -> "
                                            + "close panel, keep landscape");
                                    try {
                                        LandscapeCore.closeIpq();
                                    } catch (Throwable ignore3) {
                                    }
                                    try {
                                        LandscapeCore.ipqEnsureSongPane(Boolean.TRUE, "bg");
                                    } catch (Throwable ignore4) {
                                    }
                                } else {
                                    AmLog.i(LandscapeCore.TAG, "background -> keep landscape (panel closed)");
                                }
                                return;
                            }
                            AmLog.i(LandscapeCore.TAG, "activity stopped -> reset portrait (bald exit, want="
                                    + LandscapeCore.sWant + " mode=" + LandscapeCore.mode() + ")");
                            LandscapeCore.sWant = false;
                            LandscapeCore.sEntering = false;
                            LandscapeCore.sAppliedLandscape = false;
                            LandscapeCore.sArmed = false;
                            LandscapeCore.sOutStreak = 0;
                            LandscapeCore.sMissingFrames = 0;
                            LandscapeCore.sHoldUntilMs = 0L;
                            LandscapeCore.sSheetKnown = false;
                            LandscapeCore.sSheetState = 0;
                            if (LandscapeCore.mode()) {
                                LandscapeCore.setMode(false);
                                AmLog.i(LandscapeCore.TAG, "bald exit -> switch off");
                            }
                            LandscapeCore.clearRotationSnapshot();
                            LandscapeCore.clearRotationCover();
                            LandscapeCore.resetLyrics(activity);
                            try {
                                LandscapeCore.restoreQueuePanel();
                            } catch (Throwable ignored2) {
                            }
                            // 1.5.0：进后台不再自动关开关。开关只认用户点击，
                            // 否则一进后台开关就变「已关闭」，再回前台状态全乱。
                            if (activity.getRequestedOrientation() != LandscapeCore.PORTRAIT) {
                                AmLog.i(LandscapeCore.TAG, "activity stopped -> reset portrait");
                                LandscapeCore.forcePortrait(activity);
                            }
                            return;
                        }
                        if (z) {
                            // 1.6.54：配置变更（转屏）会把 Activity 拆掉重建，预热的实例已经没用了，
                            // 立刻把引用清掉，别让它被下一次打开当成"就绪"去 addView。
                            try {
                                LandscapeCore.purgeDeadPrewarm("config-change");
                            } catch (Throwable ignore7) {
                            }
                        }
                        AmLog.i(LandscapeCore.TAG, "onStop skipped (changingConfig=" + z + " age=" + uptimeMillis + ")");
                    }
                }});
                AmLog.i(TAG, "hook activity lifecycle OK");
            } catch (Throwable th2) {
                AmLog.e(TAG, "hook activity lifecycle FAILED", th2);
            }
            try {
                int i = 0;
                for (Method method : XposedHelpers.findClass("com.google.android.material.bottomsheet.BottomSheetBehavior", classLoader).getDeclaredMethods()) {
                    if (Modifier.isPublic(method.getModifiers()) || Modifier.isProtected(method.getModifiers())) {
                        Class<?>[] parameterTypes = method.getParameterTypes();
                        if (parameterTypes.length == 1 && parameterTypes[0] == Integer.TYPE && method.getReturnType() == Void.TYPE) {
                            XposedBridge.hookMethod(method, new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.5
                                protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                                    LandscapeCore.onSheetCall(methodHookParam);
                                }
                            });
                            i++;
                        }
                    }
                }
                AmLog.i(TAG, "hook player sheet OK, methods=" + i);
            } catch (Throwable th3) {
                AmLog.e(TAG, "hook player sheet FAILED", th3);
            }
            try {
                XposedHelpers.findAndHookMethod(SHEET_CLASS, classLoader, "onViewCreated", new Object[]{View.class, Bundle.class, new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.6
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        LandscapeCore.onSheetViewReady(methodHookParam.thisObject, (View) methodHookParam.args[0], classLoader);
                    }
                }});
                AmLog.i(TAG, "hook action sheet OK");
            } catch (Throwable th4) {
                AmLog.e(TAG, "hook action sheet FAILED, trying Fragment fallback", th4);
                // 7.1.x：ActionSheetDialogFragment 可能整类改名/搬家。挂基类 Fragment#onViewCreated，
                // 用「类名含 ActionSheet」或「列表里是 CommonHeaderCollectionItem 行」两条结构特征筛。
                try {
                    XposedHelpers.findAndHookMethod("androidx.fragment.app.Fragment", classLoader, "onViewCreated",
                            new Object[]{View.class, Bundle.class, new XC_MethodHook() {
                                protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                                    Object frag = methodHookParam.thisObject;
                                    View root = (View) methodHookParam.args[0];
                                    if (!LandscapeCore.looksLikeActionSheet(frag, root)) return;
                                    AmLog.i(LandscapeCore.TAG, "sheet via Fragment fallback: " + frag.getClass().getName());
                                    LandscapeCore.onSheetViewReady(frag, root, classLoader);
                                }
                            }});
                    AmLog.i(TAG, "hook action sheet via Fragment fallback OK");
                } catch (Throwable th4b) {
                    AmLog.e(TAG, "hook action sheet fragment fallback FAILED", th4b);
                }
            }
            try {
                Class<?> legacyDs = null;
                try {
                    legacyDs = XposedHelpers.findClass("com.apple.android.music.common.actionsheet.t", classLoader);
                } catch (Throwable ignored) {
                }
                if (legacyDs == null) {
                    AmLog.i(TAG, "legacy dataSource absent (7.1.0+), per-sheet hooks only");
                } else {
                XposedHelpers.findAndHookMethod(legacyDs, "getItemCount", new Object[]{new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.7
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        if (methodHookParam.thisObject != LandscapeCore.sSource || LandscapeCore.sRowItem == null) {
                            return;
                        }
                        int intValue = ((Integer) methodHookParam.getResult()).intValue();
                        int unused = LandscapeCore.sOriginalCount = intValue;
                        int i2 = intValue + 1;
                        methodHookParam.setResult(Integer.valueOf(i2));
                        if (LandscapeCore.sLastLoggedCount != i2) {
                            LandscapeCore.sLastLoggedCount = i2;
                            AmLog.i(LandscapeCore.TAG, "itemCount " + intValue + " -> " + i2);
                        }
                    }
                }});
                XposedHelpers.findAndHookMethod(legacyDs, "getItemAtIndex", new Object[]{Integer.TYPE, new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.8
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        if (methodHookParam.thisObject != LandscapeCore.sSource || LandscapeCore.sRowItem == null || LandscapeCore.sOriginalCount < 0) {
                            return;
                        }
                        Object obj = methodHookParam.args[0];
                        if ((obj instanceof Integer) && ((Integer) obj).intValue() == LandscapeCore.sOriginalCount) {
                            AmLog.i(LandscapeCore.TAG, "return row item for index " + obj);
                            methodHookParam.setResult(LandscapeCore.sRowItem);
                        }
                    }
                }});
                sLegacyDsHooked = true;
                AmLog.i(TAG, "hook dataSource OK (legacy)");
                }
            } catch (Throwable th5) {
                AmLog.e(TAG, "hook dataSource FAILED", th5);
            }
            // 点击漏斗：Apple 用行号索引自己的列表（不含我们注入的行），点最后一行会越界崩溃，
            // 这里直接接管点击，既避免崩溃又能立刻生效。
            try {
                Class<?> funnelCls = null;
                try {
                    funnelCls = XposedHelpers.findClass("com.apple.android.music.common.actionsheet.e", classLoader);
                } catch (Throwable ignored) {
                }
                final Class<?> civCls = XposedHelpers.findClass("com.apple.android.music.model.CollectionItemView", classLoader);
                if (funnelCls == null) {
                    AmLog.i(TAG, "legacy click funnel absent (7.1.0+), row click handled by view hook");
                } else {
                XposedHelpers.findAndHookMethod(
                        funnelCls,
                        "z", new Object[]{Integer.TYPE, View.class, civCls, new XC_MethodHook() {
                            protected void beforeHookedMethod(XC_MethodHook.MethodHookParam param) throws Throwable {
                                if (sRowItem == null) return;
                                int idx = ((Integer) param.args[0]).intValue();
                                int size = -1;
                                try {
                                    Object listObj = XposedHelpers.getObjectField(param.thisObject, "U");
                                    if (listObj instanceof java.util.List) {
                                        size = ((java.util.List) listObj).size();
                                    }
                                } catch (Throwable ignored) {
                                }
                                if (idx < size) return;
                                param.setResult(null);
                                if (!isOurItem(param.args[2])) {
                                    AmLog.i(TAG, "suppress oob click idx=" + idx + " size=" + size);
                                    return;
                                }
                                AmLog.i(TAG, "funnel click idx=" + idx + " size=" + size);
                                Object frag = null;
                                try {
                                    frag = XposedHelpers.getObjectField(param.thisObject, "T");
                                } catch (Throwable ignored) {
                                }
                                Context ctx = param.args[1] instanceof View
                                        ? ((View) param.args[1]).getContext() : sAppCtx;
                                toggle(frag, ctx);
                            }
                        }});
                AmLog.i(TAG, "hook sheet click funnel OK (legacy)");
                }
            } catch (Throwable th6) {
                AmLog.e(TAG, "hook sheet click funnel FAILED", th6);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    /** 1.5.0：该不该强行保持横屏。
     *  只在两种情况下接管：刚进横屏的 3s 窗口期；或播放页确实还开着（state 3/6）。
     *  其余全部放行 AM 自己的 setRequestedOrientation，不再“每一枪都改”。 */
    static boolean wantKeepLandscape() {
        if (sEntering) return SystemClock.uptimeMillis() - sEnterAtMs < 3000L;
        return isPlayerState(sSheetKnown ? sSheetState : -1);
    }

    public static void onSheetCall(XC_MethodHook.MethodHookParam methodHookParam) {
        int intValue;
        Object obj = methodHookParam.thisObject;
        if (obj == null || !isPlayerSheetBehavior(obj) || methodHookParam.args == null || methodHookParam.args.length != 1) {
            return;
        }
        Object obj2 = methodHookParam.args[0];
        if ((obj2 instanceof Integer) && (intValue = ((Integer) obj2).intValue()) >= 1 && intValue <= LANDSCAPE && intValue != sSheetState) {
            sSheetState = intValue;
            sSheetKnown = true;
            // 2.0.1：这里必须补 Activity。实测日志（15:02:51 加载）里 onCreate/onResume 一次没到，
            // sActivity 恒 null → 展开回调只能把 sWant 置 true 就 return，之后没人转屏，
            // 用户看到的就是「开关开着、播放页竖着、点一下还没反应」。
            Activity activity = activityOrAdopt();
            AmLog.i(TAG, "player sheet state=" + intValue + " mode=" + mode() + " want=" + sWant);
            if (intValue == SHEET_EXPANDED) {
                sOutStreak = 0;
                sEntering = false;
                if (mode()) {
                    sWant = true;
                    if (activity != null) {
                        setLandscape(activity);
                        return;
                    }
                    return;
                }
                sWant = false;
                return;
            }
            if (intValue == SHEET_COLLAPSED || intValue == SHEET_HIDDEN) {
                long nowMs = SystemClock.uptimeMillis();
                long age = nowMs - sEnterAtMs;
                // 1.5.3：转屏重建期间 AM 会重建 sheet，重建时必然先报一次 4。
                // 旧条件写的是 `sEntering || age < 3000`，而 sEntering 要等 leaveNow 才清，
                // 等于转完横屏之后每次真收起也会被吞掉，最后只能等 tick 慢慢发现 —— 这就是“回正太慢”。
                if (nowMs - sLastCreateMs < 1500L) {
                    AmLog.i(TAG, "sheet closed ignored (just relaunched)");
                    return;
                }
                if (sWant && sEntering && age < 2500L) {
                    AmLog.i(TAG, "sheet closed ignored (entry grace age=" + age + ")");
                    return;
                }
                if (bgLike()) {
                    // 1.6.51：按 home 时 AM 会先把播放页 sheet 收起来（日志实录 state=2 -> state=4），
                    // 以前就把这当成"用户离开播放页"，240ms 后确认、转竖屏——回到前台已经是竖的。
                    AmLog.i(TAG, "sheet closed in background -> ignore (keep landscape)");
                    return;
                }
                if (sWant || sAppliedLandscape) {
                    // 1.5.2：不再立刻回竖屏。转屏重建时 sheet 必然先报一次 4，
                    // 立刻 forcePortrait 会和“刚转过来”打架，来回横竖。
                    // 交给 scheduleLeave：420ms 后复查，回到 3/6 就取消。
                    AmLog.i(TAG, "player sheet closed -> schedule leave (recheck)");
                    scheduleLeave(intValue);
                }
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static Object findBehavior(Activity activity) {
        Object lpBehavior;
        if (activity == null) {
            return null;
        }
        try {
            View view = sSheetViewRef == null ? null : sSheetViewRef.get();
            if (view != null && view.isAttachedToWindow() && (lpBehavior = lpBehavior(view.getLayoutParams())) != null) {
                sBeh = lpBehavior;
                return lpBehavior;
            }
            return scanBehavior(activity.getWindow().getDecorView());
        } catch (Throwable th) {
            return null;
        }
    }

    private static Object scanBehavior(View view) {
        Object lpBehavior;
        if (view == null) {
            return null;
        }
        try {
            ViewGroup.LayoutParams layoutParams = view.getLayoutParams();
            if (layoutParams != null && (lpBehavior = lpBehavior(layoutParams)) != null) {
                sBeh = lpBehavior;
                sSheetViewRef = new WeakReference<>(view);
                return lpBehavior;
            }
        } catch (Throwable th) {
        }
        if (view instanceof ViewGroup) {
            ViewGroup viewGroup = (ViewGroup) view;
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                Object scanBehavior = scanBehavior(viewGroup.getChildAt(i));
                if (scanBehavior != null) {
                    return scanBehavior;
                }
            }
        }
        return null;
    }

    private static Object lpBehavior(Object obj) {
        if (obj == null) {
            return null;
        }
        for (Class<?> cls = obj.getClass(); cls != null; cls = cls.getSuperclass()) {
            for (Field field : cls.getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object obj2 = field.get(obj);
                    if (obj2 != null && obj2.getClass().getName().endsWith("BottomSheetBehavior")) {
                        return obj2;
                    }
                } catch (Throwable th) {
                }
            }
        }
        return null;
    }

    /** Material 的 BottomSheetBehavior 类；7.1.0 起状态字段会改名，类名比字段稳。 */
    private static Class<?> sBsbCls;

    private static Class<?> sheetBehaviorClass(ClassLoader cl) {
        if (sBsbCls != null) return sBsbCls;
        try {
            sBsbCls = XposedHelpers.findClass(
                    "com.google.android.material.bottomsheet.BottomSheetBehavior", cl);
        } catch (Throwable t) {
            sBsbCls = null;
        }
        return sBsbCls;
    }

    /** 是否任意一层父类叫 *BottomSheetBehavior / *SheetBehavior（不认 AM 自己的子类名）。 */
    static boolean isSheetBehavior(Object o) {
        if (o == null) return false;
        Class<?> c0 = sheetBehaviorClass(o.getClass().getClassLoader());
        if (c0 != null && c0.isInstance(o)) return true;
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            String n = c.getName();
            if (n.endsWith("BottomSheetBehavior") || n.endsWith("SheetBehavior")) return true;
        }
        return false;
    }

    /** 只认播放页那一个 behavior：AM 自己的 PlayerBottomSheetBehavior，或已缓存的那个实例。 */
    static boolean isPlayerSheetBehavior(Object o) {
        if (o == null) return false;
        if (sBeh != null && sBeh == o) return true;
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            String n = c.getName();
            if (n.endsWith("PlayerBottomSheetBehavior") || n.endsWith("PlayerSheetBehavior")) return true;
        }
        return isSheetBehavior(o) && sBeh == null;
    }

    /** B 级锚点：BottomSheetBehavior#getState() 公共 API，字段改名也读得到。 */
    private static boolean sApiDead;

    static int stateViaApi(Object beh) {
        if (beh == null || sApiDead) return -1;
        try {
            Object r = XposedHelpers.callMethod(beh, "getState");
            if (r instanceof Integer) {
                int v = ((Integer) r).intValue();
                if (v >= 0 && v <= 6) return v;
            }
        } catch (Throwable t) {
            // 7.1.0 上 getState 可能被 R8 改名，一次失败就别再逐帧反射
            sApiDead = true;
            AmLog.i(TAG, "getState unavailable: " + t);
        }
        return -1;
    }

    /* JADX INFO: Access modifiers changed from: private */
    /** 带字段缓存的快速读状态，供逐帧调用。 */
    static int readStateFast(Object obj) {
        if (obj == null) return -1;
        try {
            int api = stateViaApi(obj);
            if (api >= 0) return api;
            // 7.1.0：字段名整体打乱，n0 已经不是 state（实测是 2772/1280 这种尺寸值）。
            // setState 的实录状态最可靠，字段只在「值跟实录对得上」时才认。
            if (sSheetKnown) return sSheetState;
            if (sStateField != null) {
                Object v = sStateField.get(obj);
                if (v instanceof Integer) {
                    int iv = ((Integer) v).intValue();
                    if (iv >= 0 && iv <= 6) return iv;
                }
            }
            return -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 逐帧探针：播放页一旦掉出（state != 3 连续 4 帧）立刻回竖屏。 */
    private static void startFrameWatch() {
        if (sFrameWatching) return;
        sFrameWatching = true;
        android.view.Choreographer.getInstance().postFrameCallback(new android.view.Choreographer.FrameCallback() {
            public void doFrame(long frameTimeNanos) {
                boolean keep;
                try {
                    keep = frameProbe();
                } catch (Throwable t) {
                    keep = sWant;
                }
                if (keep) {
                    android.view.Choreographer.getInstance().postFrameCallback(this);
                } else {
                    sFrameWatching = false;
                }
            }
        });
    }

    private static boolean frameProbe() {
        if (!sWant) return false;
        if (sProbeOff) return false;
        // 1.5.0：帧探针整体停用。7.1.0 转场动画里 sheet 会短暂报 1/2，旧逻辑把它当“已离开播放页”，
        // 一判错就跑 forcePortrait + 挂黑幕，是黑屏和“转完立刻弹回竖屏”的主因。
        // 离开播放页现在只由 onSheetCall 的单点判定（state 4/5）负责。
        // 每 3 帧采样一次（约 20～40Hz），延迟仍远小于收起动画时长，开销降到 1/3
        if ((sFrameSkip++ % 3) != 0) return true;
        Activity a = sActivity;
        if (a == null) return true;
        Object beh = sBeh;
        View sheetView = sSheetViewRef == null ? null : sSheetViewRef.get();
        if (beh == null || sheetView == null || !sheetView.isAttachedToWindow()) {
            beh = findBehavior(a);
        }
        int st = readStateFast(beh);
        if (isPlayerState(st)) {
            sMissingFrames = 0;
            sLastExpandedMs = SystemClock.uptimeMillis();
            sWasExpanded = true;
            return true;
        }
        if (st < 0) return true;
        if (SystemClock.uptimeMillis() - sLandscapeAtMs < 1500L) return true;
        sMissingFrames++;
        if (sMissingFrames >= 4) {
            AmLog.i(TAG, "frame probe -> left player (state=" + st + "), wait animation then rotate");
            scheduleLeave(st);
            return false;
        }
        return true;
    }

    public static int readState(Object obj) {
        if (obj == null) {
            return sSheetKnown ? sSheetState : -1;
        }
        int api = stateViaApi(obj);
        if (api >= 0) {
            return api;
        }
        // setState(int) 的实录状态：7.0.3 / 7.1.0 都准，字段名怎么改都不受影响
        if (sSheetKnown) {
            return sSheetState;
        }
        // 老版本（7.0.x）字段还叫 n0，值一定落在 0..6；越界说明这个 n0 已经不是状态了
        for (Class<?> c = obj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType() != Integer.TYPE || !"n0".equals(f.getName())) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object v = f.get(obj);
                    if (v instanceof Integer) {
                        int iv = ((Integer) v).intValue();
                        if (iv >= 0 && iv <= 6) {
                            return iv;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return -1;
    }

    private static void startWatcher() {
        if (sWatching) {
            return;
        }
        sWatching = true;
        if (sHandler == null) {
            sHandler = new Handler(Looper.getMainLooper());
        }
        sHandler.postDelayed(new Runnable() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.9
            @Override // java.lang.Runnable
            public void run() {
                try {
                    LandscapeCore.tick();
                } catch (Throwable th) {
                    AmLog.e(LandscapeCore.TAG, "tick FAILED", th);
                }
                if (LandscapeCore.sHandler != null) {
                    // 横屏中或开关开着才需要密集判断；转场前 2.5 秒保持 500ms，稳定后放宽到 1s。
                    long delay = 1500L;
                    if (LandscapeCore.sWant || LandscapeCore.mode()) {
                        long landAge = SystemClock.uptimeMillis() - LandscapeCore.sLandscapeAtMs;
                        delay = (LandscapeCore.sWant && landAge < 2500L) ? 500L : 1000L;
                    }
                    LandscapeCore.sHandler.postDelayed(this, delay);
                }
            }
        }, 500L);
    }

        /* ---- landscape lyrics viewport: align top with artwork, bottom with transport row ---- */
    private static boolean sLyricApplied = false;
    private static long sLastLyricLog = -1;
    private static java.lang.ref.WeakReference<View> sWTr;

    private static View id(Activity a, String name) {
        try {
            int rid = a.getResources().getIdentifier(name, "id", a.getPackageName());
            return rid == 0 ? null : a.findViewById(rid);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void collectViews(View v, java.util.List<View> out) {
        if (v == null || out.size() > 4000) return;
        out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectViews(g.getChildAt(i), out);
        }
    }

    private static View findTranslate(Activity a) {
        View root = id(a, "player_root");
        if (!(root instanceof ViewGroup)) return null;
        ViewGroup rp = (ViewGroup) root;
        for (int i = 0; i < rp.getChildCount(); i++) {
            View child = rp.getChildAt(i);
            if (child == null || child.getWidth() < 1200) continue;
            java.util.List<View> all = new java.util.ArrayList<View>();
            java.util.List<View> skip = new java.util.ArrayList<View>();
            View rc = id(a, "lyrics_main_content");
            if (rc != null) collectViews(rc, skip);
            collectViews(child, all);
            for (int j = 0; j < all.size(); j++) {
                View c = all.get(j);
                if (skip.contains(c)) continue;
                int cw = c.getWidth(), ch = c.getHeight();
                if (inQueueOverlay(c)) continue;
                if (cw >= dp(50) && cw <= dp(125) && ch >= dp(26) && ch <= dp(82)) {
                    int[] cl = new int[2];
                    c.getLocationInWindow(cl);
                    int dw = a.getWindow().getDecorView().getWidth();
                    if (cl[0] > dw * 0.36f && cl[0] + cw <= dw + 2) return c;
                }
            }
        }
        return null;
    }

    private static void resetLyrics(Activity a) {
        try {
            tuneAudioBadge(a, false);
            View rc = id(a, "lyrics_main_content");
            boolean had = false;
            if (rc != null) {
                had = rc.getPaddingTop() != 0 || rc.getPaddingBottom() != 0
                        || rc.getTranslationY() != 0f;
                rc.setPadding(rc.getPaddingLeft(), 0, rc.getPaddingRight(), 0);
                rc.setClipBounds(null);
                rc.setTranslationY(0f);
            }
            if (had) AmLog.i(TAG, "lyrics viewport reset");
            sLyricApplied = false;
        } catch (Throwable t) {
            AmLog.e(TAG, "resetLyrics FAILED", t);
        }
    }

    /** 歌词列所在的右栏根。AM++ 切回 SONG 时有时只把 lyricsExpanded 置回 true，
     *  却没有重跑 paneMotion，右栏根会停在 INVISIBLE/alpha=0，歌词按钮却仍是选中态。 */
    private static View lyricsPaneRoot(View lyrics) {
        View child = lyrics;
        View v = lyrics;
        for (int i = 0; v != null && i < 12; i++) {
            android.view.ViewParent p = v.getParent();
            if (!(p instanceof View)) break;
            View pv = (View) p;
            if ("player_root".equals(idName(pv))) return child;
            child = v;
            v = pv;
        }
        return null;
    }

    /** 按封面实际位置判断用户当前是不是「歌词展开」布局。
     *  反射字段偶尔会停在 true 但界面仍是整屏播放页，这时不能再信字段：
     *  整屏时封面中心约在 0.5 屏宽，展开歌词后会被 AM++ 推到约 0.26 屏宽。 */
    private static boolean ipqLyricsExpandedByGeometry(View dec) {
        try {
            if (dec == null || dec.getWidth() <= 0) return false;
            View art = findByIdName(dec, "fullplayerSongImage");
            if (art == null || art.getWidth() <= 0) return false;
            int[] loc = new int[2];
            art.getLocationInWindow(loc);
            int center = loc[0] + art.getWidth() / 2;
            boolean expanded = center < dec.getWidth() * 0.42f;
            AmLog.i(TAG, "ipq: lyrics geometry center=" + center
                    + "/" + dec.getWidth() + " expanded=" + expanded);
            return expanded;
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq: lyrics geometry FAILED", t);
            return false;
        }
    }

    private static Boolean amppLyricsExpanded() {
        try {
            Class<?> c = Class.forName(
                    "dev.amenhancer.module.hook.FragmentTabletDualPaneCoordinator");
            Object inst = c.getField("INSTANCE").get(null);
            java.lang.reflect.Field sf = c.getDeclaredField("sessions");
            sf.setAccessible(true);
            Object map = sf.get(inst);
            if (!(map instanceof java.util.Map)) return null;
            Boolean fallback = null;
            for (Object session : ((java.util.Map<?, ?>) map).values()) {
                if (session == null) continue;
                java.lang.reflect.Field le = session.getClass().getDeclaredField("lyricsExpanded");
                le.setAccessible(true);
                boolean v = le.getBoolean(session);
                // 优先取当前挂在窗口上的活动 session；sessions 里可能混着已经失活的 fragment，
                // 不能因为其中随便一个 true 就把用户收起的歌词判成展开。
                if (sessionAttached(session)) return Boolean.valueOf(v);
                if (fallback == null) fallback = Boolean.valueOf(v);
            }
            return fallback;
        } catch (Throwable ignore) {}
        return null;
    }

    private static boolean sessionAttached(Object session) {
        try {
            java.lang.reflect.Field rf = session.getClass().getDeclaredField("root");
            rf.setAccessible(true);
            Object root = rf.get(session);
            return root instanceof View && ((View) root).isAttachedToWindow();
        } catch (Throwable ignore) {
            return false;
        }
    }

    /** 让 AM++ 按它自己的 paneMotion 重算左右栏位置和右栏可见性。 */
    private static boolean amppApplyLyricsPresentation() {
        return amppApplyLyricsPresentation(false);
    }

    private static boolean sAmppPaneApiDead = false;

    private static boolean amppApplyLyricsPresentation(boolean animate) {
        // 1.6.2：AM++ 1.7.5 的 FragmentTabletDualPaneSession 没有 applyPanePresentation，
        // 以前每次 tick 都抛一次 NoSuchMethodException，日志被刷成瀑布。失败一次就永久放弃这条路径。
        if (sAmppPaneApiDead) return false;
        try {
            Class<?> c = Class.forName(
                    "dev.amenhancer.module.hook.FragmentTabletDualPaneCoordinator");
            Object inst = c.getField("INSTANCE").get(null);
            java.lang.reflect.Field sf = c.getDeclaredField("sessions");
            sf.setAccessible(true);
            Object map = sf.get(inst);
            if (!(map instanceof java.util.Map)) return false;
            Object first = null;
            for (Object session : ((java.util.Map<?, ?>) map).values()) {
                if (session == null) continue;
                if (first == null) first = session;
                if (!sessionAttached(session)) continue;
                java.lang.reflect.Field cf = session.getClass().getDeclaredField("controller");
                cf.setAccessible(true);
                Object controller = cf.get(session);
                Object paneObj = paneValueOf(session, controller);
                String paneName = paneObj instanceof Enum ? ((Enum<?>) paneObj).name() : null;
                if (!"SONG".equals(paneName)) {
                    AmLog.i(TAG, "ampp applyPanePresentation skipped pane=" + paneName);
                    return false;
                }
                java.lang.reflect.Method m = session.getClass()
                        .getDeclaredMethod("applyPanePresentation", Boolean.TYPE);
                m.setAccessible(true);
                m.invoke(session, Boolean.valueOf(animate));
                AmLog.i(TAG, "ampp applyPanePresentation ok animate=" + animate);
                return true;
            }
            if (first != null) {
                java.lang.reflect.Field cf = first.getClass().getDeclaredField("controller");
                cf.setAccessible(true);
                Object controller = cf.get(first);
                Object paneObj = paneValueOf(first, controller);
                String paneName = paneObj instanceof Enum ? ((Enum<?>) paneObj).name() : null;
                if (!"SONG".equals(paneName)) {
                    AmLog.i(TAG, "ampp applyPanePresentation skipped pane=" + paneName);
                    return false;
                }
                java.lang.reflect.Method m = first.getClass()
                        .getDeclaredMethod("applyPanePresentation", Boolean.TYPE);
                m.setAccessible(true);
                m.invoke(first, Boolean.valueOf(animate));
                AmLog.i(TAG, "ampp applyPanePresentation ok (fallback) animate=" + animate);
                return true;
            }
        } catch (Throwable t) {
            if (t instanceof NoSuchMethodException) {
                sAmppPaneApiDead = true;
                AmLog.i(TAG, "ampp applyPanePresentation absent (AM++ 1.7.5) -> disabled");
            } else {
                AmLog.e(TAG, "ampp applyPanePresentation FAILED", t);
            }
        }
        return false;
    }

    /** 直接改 AM++ 的 lyricsExpanded 并让它重算 pane 呈现。
     *  不调用 selectPane：同一 pane 反复 select 会触发整套转场，左栏会闪。 */
    private static boolean amppSetLyricsExpanded(boolean want) {
        return amppSetLyricsExpanded(want, false);
    }

    private static boolean amppSetLyricsExpanded(boolean want, boolean animate) {
        try {
            Class<?> c = Class.forName(
                    "dev.amenhancer.module.hook.FragmentTabletDualPaneCoordinator");
            Object inst = c.getField("INSTANCE").get(null);
            java.lang.reflect.Field sf = c.getDeclaredField("sessions");
            sf.setAccessible(true);
            Object map = sf.get(inst);
            if (!(map instanceof java.util.Map)) return false;
            boolean found = false;
            for (Object session : ((java.util.Map<?, ?>) map).values()) {
                if (session == null || !sessionAttached(session)) continue;
                java.lang.reflect.Field le = session.getClass().getDeclaredField("lyricsExpanded");
                le.setAccessible(true);
                le.setBoolean(session, want);
                found = true;
                AmLog.i(TAG, "ipq: lyricsExpanded -> " + want);
            }
            if (!found) return false;
            boolean ok = amppApplyLyricsPresentation(animate);
            AmLog.i(TAG, "ipq: lyrics apply -> " + want + " ok=" + ok + " animate=" + animate);
            return ok;
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq: set lyricsExpanded FAILED " + want, t);
            return false;
        }
    }

    private static long sLastLyricsRepairAt = -1L;

    /** 修复「歌词按钮选中但右栏空」：只在歌词应展开时动手，用户主动收起时保持收起。 */
    private static void repairLandscapeLyrics(Activity a, String why) {
        if (sIpqOn) return;
        View lyr = id(a, "lyrics_main_content");
        if (lyr == null) return;
        View pane = lyricsPaneRoot(lyr);
        boolean paneHidden = pane != null && (pane.getVisibility() != View.VISIBLE
                || pane.getAlpha() < 0.99f);
        boolean lyricsHidden = lyr.getVisibility() != View.VISIBLE || lyr.getAlpha() < 0.99f;
        if (!paneHidden && !lyricsHidden) return;
        Boolean expanded = amppLyricsExpanded();
        if (expanded != null && !expanded.booleanValue()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (sLastLyricsRepairAt > 0 && now - sLastLyricsRepairAt < 600L) return;
        sLastLyricsRepairAt = now;
        boolean applied = amppApplyLyricsPresentation();
        AmLog.i(TAG, "lyrics repair(" + why + ") expanded=" + expanded + " apply=" + applied);
        // AM++ 不在/反射失败时的兜底：至少把歌词列本身和它的根恢复绘制。
        View host = id(a, "player_fragments_host");
        if (host != null && host.getTranslationX() != 0f && !ipqReturnAnimating()) {
            host.animate().cancel();
            host.setTranslationX(0f);
        }
        View pane2 = lyricsPaneRoot(lyr);
        if (pane2 != null) {
            if (pane2.getTranslationX() != 0f) {
                pane2.animate().cancel();
                pane2.setTranslationX(0f);
            }
            if (pane2.getVisibility() != View.VISIBLE) pane2.setVisibility(View.VISIBLE);
            if (pane2.getAlpha() < 1f) {
                pane2.animate().cancel();
                pane2.setAlpha(1f);
            }
        }
        if (lyr.getVisibility() != View.VISIBLE) lyr.setVisibility(View.VISIBLE);
        if (lyr.getAlpha() < 1f) lyr.setAlpha(1f);
    }

    private static long sLastLyricBlurSweepAt = 0L;
    private static java.lang.reflect.Method sGetRenderEffect;
    private static java.lang.reflect.Method sSetRenderEffect;
    private static boolean sRenderEffectApiTried = false;

    /** AM++ 的「双向歌词模糊」会给原生歌词行写 RenderEffect。偶发情况下它的 runtime
     *  在设置关闭后仍把 effect 留在 View 上；AMLand 不生成模糊，但作为横屏宿主可以做一层兜底：
     *  每 1.5 秒扫一次歌词容器，发现 RenderEffect 就清掉，并打日志确认是谁留下的。 */
    private static void sweepLyricBlurIfNeeded(Activity a) {
        if (a == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - sLastLyricBlurSweepAt < 1500L) return;
        sLastLyricBlurSweepAt = now;
        try {
            View lyrics = id(a, "lyrics_main_content");
            if (lyrics == null) return;
            int n = clearLyricRenderEffects(lyrics, 0);
            if (n > 0) AmLog.i(TAG, "lyrics blur cleared n=" + n);
        } catch (Throwable t) {
            AmLog.e(TAG, "lyrics blur sweep FAILED", t);
        }
    }

    private static int clearLyricRenderEffects(View v, int depth) {
        if (v == null || depth > 12) return 0;
        int n = 0;
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            try {
                if (!sRenderEffectApiTried) {
                    sRenderEffectApiTried = true;
                    sGetRenderEffect = View.class.getMethod("getRenderEffect");
                    sSetRenderEffect = View.class.getMethod("setRenderEffect",
                            Class.forName("android.graphics.RenderEffect"));
                }
                if (sGetRenderEffect != null && sGetRenderEffect.invoke(v) != null) {
                    if (sSetRenderEffect != null) sSetRenderEffect.invoke(v, new Object[]{null});
                    n++;
                }
            } catch (Throwable ignore) {}
        }
        if (v instanceof TextView) {
            try {
                android.graphics.Paint p = ((TextView) v).getPaint();
                if (p != null && p.getMaskFilter() != null) {
                    p.setMaskFilter(null);
                    n++;
                }
            } catch (Throwable ignore) {}
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                n += clearLyricRenderEffects(g.getChildAt(i), depth + 1);
            }
        }
        return n;
    }

    private static String sFragSig = "";
    private static long sFragDumpAtMs = 0;

    /** 每次 fragment 集合变化时打一次全景：类名 + 视图尺寸 + 队列 fragment 的字段。
     *  用来抓「AM 自己竖屏打开队列」时的真实结构（混淆改了就能马上看出来）。 */
    private static void watchFragments(Activity a) {
        long now = SystemClock.uptimeMillis();
        if (now - sFragDumpAtMs < 300) return;
        sFragDumpAtMs = now;
        Object fm = findActivityFragmentManager(a);
        if (fm == null) return;
        StringBuilder sig = new StringBuilder();
        StringBuilder out = new StringBuilder();
        walkFm(fm, sig, out, 0);
        String sg = sig.toString();
        if (sg.equals(sFragSig)) return;
        sFragSig = sg;
        AmLog.i(TAG, "fragtree " + out);
    }

    private static void walkFm(Object fm, StringBuilder sig, StringBuilder out, int depth) {
        if (fm == null || depth > 2) return;
        java.util.List<?> list = findFragmentList(fm);
        if (list == null) return;
        for (Object f : list) {
            if (f == null) continue;
            String cn = f.getClass().getName();
            String simple = cn.substring(cn.lastIndexOf('.') + 1);
            View v = fragViewOf(f);
            sig.append(simple).append(v == null ? "-" : "v");
            out.append(depth == 0 ? "" : "  ").append(simple)
               .append('(').append(v == null ? "noView"
                       : (v.getWidth() + "x" + v.getHeight())).append(')');
            if (cn.contains("Queue")) {
                out.append("{").append(fieldSummary(f)).append("}");
                if (v != null) out.append("{ids:").append(treeSummary(v)).append("}");
            }
            out.append(' ');
            Object childFm = null;
            for (Method m : allMethods(f.getClass())) {
                if (m.getParameterTypes().length != 0) continue;
                if (Modifier.isStatic(m.getModifiers())) continue;
                if (!m.getReturnType().getName().startsWith("androidx.fragment.")) continue;
                try { m.setAccessible(true); childFm = m.invoke(f); } catch (Throwable ignore) {}
                if (childFm != null) break;
            }
            if (childFm != null) {
                out.append("[").append(simple).append(":");
                walkFm(childFm, sig, out, depth + 1);
                out.append("] ");
            }
        }
    }

    private static String fieldSummary(Object o) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Class<?> k = o.getClass(); k != null && k != Object.class && n < 14; k = k.getSuperclass()) {
            for (java.lang.reflect.Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (n++ >= 14) break;
                try {
                    f.setAccessible(true);
                    Object v = f.get(o);
                    sb.append(f.getName()).append(':').append(v == null ? "null" : "ok").append(' ');
                } catch (Throwable ignore) {}
            }
        }
        return sb.toString();
    }

    private static void uiTweak(Activity a) {
        try {
            boolean land = a.getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            long nowUi = SystemClock.uptimeMillis();
            boolean settling = sOrientationChangedAtMs > 0
                    && nowUi - sOrientationChangedAtMs < 300L;
            tuneAudioBadge(a, land);
            if (!settling) {
                tuneLandscapeSpacing(a, land);
                ensureNativeQueueLeftPane(a, land);
                styleNativeQueueMaterial(a, land);
            }
            if (!land) {
                restoreQueuePanel();
                resetLyrics(a);
                return;
            }
            if (!sIpqOn) normalizeBottomButtons();
            if (!sIpqOn) sweepLyricBlurIfNeeded(a);
            // 1.0.23：预热方案在 AM 7.0.3 上被 R8 混淆的 FragmentTransaction 卡住，按约定撤回，恢复 1.0.19 行为。
            repairLandscapeLyrics(a, "tick");
            View rc = id(a, "lyrics_main_content");
            View art = id(a, "artwork_container");
            if (rc == null || art == null) return;
            if (art.getWidth() == 0 || rc.getHeight() == 0) return;

            int[] rl = new int[2];
            rc.getLocationInWindow(rl);
            int[] al = new int[2];
            art.getLocationInWindow(al);
            // 1.6.1：getLocationInWindow 已经把 translationY 算进去了。上一帧我们平移过 -dy，
            // 再拿它当基准，每帧都会自我叠加，band 一路往上爬。先把平移加回去。
            int baseTop = rl[1] - Math.round(rc.getTranslationY());
            int topPad = Math.max(0, al[1] - baseTop);
            int rcBottom = baseTop + rc.getHeight();

            View tr = sWTr == null ? null : sWTr.get();
            if (tr == null) {
                tr = findTranslate(a);
                if (tr != null) sWTr = new java.lang.ref.WeakReference<View>(tr);
            }
            View decor = a.getWindow().getDecorView();
            int decH = decor.getHeight();
            int decW = decor.getWidth();
            int botPad = (int) (decH * 0.186f);
            // 1.3.3：底界优先量右下那排按钮的实际顶边。宿主不画翻译键时（tr=false），18.6% 这个
            // 默认值会把视口下沿压进最后一行歌词里，只露出字的顶横，看着像一道断线。
            int btnTop = lyricBottomTop(a, decW, decH);
            if (btnTop > 0) {
                int padBtn = rcBottom - btnTop + dp(3);
                if (padBtn > 0 && padBtn < decH * 0.47f) botPad = padBtn;
            }
            if (tr != null) {
                int[] tl = new int[2];
                tr.getLocationInWindow(tl);
                int bp = Math.max(0, rcBottom - tl[1]);
                // 弹层/动画过程中控件可能量到错位的值，越界就退回默认下界；翻译键在按钮排上方，取更保守的那个
                if (bp > 0 && bp < decH * 0.47f && bp > botPad) botPad = bp;
            }

            int target = al[1] + (int) (decH * 0.234f);
            int dy = rc.getHeight() / 2 - target;
            if (dy < 0) dy = 0;

            // 视口上沿 = 封面顶边，下沿 = 底部控制块顶边 - 3dp。
            // 注意坐标：clipBounds 用的是「控件自身坐标系」，而 rc 整体还平移了 -dy，
            // 所以控件内 y 对应到窗口是 rl[1] - dy + y。
            // 上沿曾经写成 dy + topPad - rl[1]，多减了一个 rl[1]（歌词列的窗口 y），
            // 结果上沿落在 al[1] - rl[1]，比封面顶边高出 rl[1] 像素 —— 这就是「上沿不按规则」。
            int clipTop = dy + topPad;
            int clipBot = dy + (rcBottom - botPad) - baseTop;
            if (clipBot - clipTop < decH * 0.31f) {
                clipBot = dy + (rcBottom - (int) (decH * 0.186f)) - baseTop;
            }
            if (!lyricClipMatches(rc, clipTop, clipBot, dy)) {
                if (rc instanceof ViewGroup) ((ViewGroup) rc).setClipToPadding(false);
                rc.setPadding(0, 0, 0, 0);
                rc.setTranslationY(-dy);
                rc.setClipBounds(new android.graphics.Rect(0, clipTop, rc.getWidth(), clipBot));
                sLyricApplied = true;
                AmLog.i(TAG, "lyrics anchor shift=" + dy + " target=" + target
                        + " clipTop=" + clipTop + " clipBot=" + clipBot
                        + " topWindow=" + (baseTop + topPad)
                        + " botWindow=" + (rcBottom - botPad)
                        + " botPad=" + botPad + " artTop=" + al[1] + " tr=" + (tr != null));
            }
            logLyricGeometry(a, rc, decH, rl, al, botPad, clipTop, clipBot);
        } catch (Throwable t) {
            AmLog.e(TAG, "uiTweak FAILED", t);
        }
    }

    private static boolean isDescendant(View v, View ancestor) {
        android.view.ViewParent p = v.getParent();
        while (p != null) {
            if (p == ancestor) return true;
            if (!(p instanceof View)) return false;
            p = ((View) p).getParent();
        }
        return false;
    }

    /** 1.6.0：视口是否已经是我们算的那个。AM 7.1.0 自己会重排歌词列，
     *  clipBounds 被冲掉时这里能发现并重新贴一次，而不是一直以为「已经设过了」。 */
    private static boolean lyricClipMatches(View rc, int top, int bot, int dy) {
        if (!sLyricApplied) return false;
        if (Math.abs(rc.getTranslationY() + dy) > 1f) return false;
        android.graphics.Rect b = rc.getClipBounds();
        if (b == null) return false;
        return Math.abs(b.top - top) <= 1 && Math.abs(b.bottom - bot) <= 1;
    }

    private static long sLastLyricGeomAt = 0L;

    /** 1.6.0：横屏歌词几何一次性打点，用来核对「上下沿到底落在哪」。
     *  字段对应 7.1.0 fragment_player_lyrics_sheet 的真实结构。 */
    private static void logLyricGeometry(Activity a, View rc, int decH,
            int[] rl, int[] al, int botPad, int clipTop, int clipBot) {
        long now = SystemClock.uptimeMillis();
        if (now - sLastLyricGeomAt < 2500L) return;
        sLastLyricGeomAt = now;
        try {
            StringBuilder sb = new StringBuilder("lyrics geom");
            sb.append(" dec=").append(decH);
            int baseTop = rl[1] - Math.round(rc.getTranslationY());
            sb.append(" lyr[").append(baseTop).append('+').append(rc.getHeight())
              .append(" ty=").append(Math.round(rc.getTranslationY())).append(']');
            sb.append(" art[").append(al[1]).append(']');
            sb.append(" band[").append(baseTop + clipTop)
              .append(',').append(baseTop + clipBot).append(']');
            String[] ids = {"recycler_view_gradients", "current_player_item", "controls",
                    "player_controls", "vocal_ctrl", "tap_target_guideline"};
            for (int i = 0; i < ids.length; i++) {
                View v = id(a, ids[i]);
                if (v == null) {
                    sb.append(' ').append(ids[i]).append("=null");
                    continue;
                }
                int[] l = new int[2];
                v.getLocationInWindow(l);
                sb.append(' ').append(ids[i]).append('[').append(l[1]).append('+')
                  .append(v.getHeight()).append(']');
            }
            sb.append(" botPad=").append(botPad);
            AmLog.i(TAG, sb.toString());
        } catch (Throwable ignored) {
        }
    }

    /** 右下那排控件（查看完整歌词 / 队列 / 音量…）里最靠上的顶边，作为歌词视口的下界。 */
    private static int lyricBottomTop(Activity a, int decW, int decH) {
        long now = SystemClock.uptimeMillis();
        if (sLyricBottomY > 0 && now - sLyricBottomAtMs < 800L) return sLyricBottomY;
        int top = -1;
        try {
            // 7.1.0 的歌词页：底部控制块是 controls（FrameLayout, height_percent），
            // 里面 include 了 player_controls。取它的顶边就是「右下那排按钮」的上界，
            // 比遍历右下角所有可点控件稳定得多（旧写法量到 728/848/1065 三种值轮着来）。
            // 横屏下 controls 是 0 尺寸（那是竖屏的底部块），有尺寸的是 player_controls。
            View c1 = id(a, "controls");
            View c2 = id(a, "player_controls");
            String picked = null;
            if (c1 != null && c1.isShown() && c1.getHeight() > 0) {
                int[] l = new int[2];
                c1.getLocationInWindow(l);
                if (l[1] > decH * 0.40f) { top = l[1]; picked = "controls"; }
            }
            if (top <= 0 && c2 != null && c2.isShown() && c2.getHeight() > 0) {
                int[] l = new int[2];
                c2.getLocationInWindow(l);
                if (l[1] > decH * 0.40f) { top = l[1]; picked = "player_controls"; }
            }
            if (top > 0) AmLog.i(TAG, "lyric bottom top(id)=" + top + " via " + picked);
        } catch (Throwable t) {
            AmLog.i(TAG, "lyricBottomTop(id) failed: " + t);
        }
        if (top > 0) {
            sLyricBottomY = top;
            sLyricBottomAtMs = now;
            return top;
        }
        try {
            View root = id(a, "player_root");
            if (root instanceof ViewGroup) {
                java.util.List<View> all = new java.util.ArrayList<View>();
                collectViews(root, all);
                int limit = Integer.MAX_VALUE;
                View lyricRoot = id(a, "lyrics_main_content");
                for (int i = 0; i < all.size(); i++) {
                    View v = all.get(i);
                    if (v == null || !v.isShown() || !v.isClickable() || v.getWidth() < dp(20)) continue;
                    // 1.6.1：歌词行本身可点（点歌词跳转），以前被当成右下按钮，量到 728 把下沿压进歌词中间。
                    if (lyricRoot != null && isDescendant(v, lyricRoot)) continue;
                    // 预热队列/队列面板在屏幕外或悬浮层里，isShown 仍为 true；误扫会让歌词视口随机上移。
                    if (inQueueOverlay(v)) continue;
                    int[] l = new int[2];
                    v.getLocationInWindow(l);
                    int cx = l[0] + v.getWidth() / 2;
                    if (l[0] < 0 || cx < decW * 0.55f || cx > decW) continue;
                    if (l[1] < decH * 0.55f) continue;
                    if (l[1] < limit) limit = l[1];
                }
                if (limit != Integer.MAX_VALUE) top = limit;
            }
        } catch (Throwable t) {
            AmLog.i(TAG, "lyricBottomTop failed: " + t);
        }
        sLyricBottomY = top;
        sLyricBottomAtMs = now;
        AmLog.i(TAG, "lyric bottom top=" + top);
        return top;
    }

    /** 横屏左栏比竖屏窄得多，「无损」徽标按原尺寸会顶到时间轴。
     *  这里只缩绘制、不动布局，竖屏恢复 1.0。 */
    private static final float BADGE_LAND_SCALE = 0.82f;
    private static boolean sBadgeScaled;

    /** 1080p 机型按屏宽再收一点，避免「无损」相对屏幕显得过大；2772 宽保持 0.82。 */
    private static float badgeLandScale(Activity a) {
        try {
            int sw = a.getResources().getDisplayMetrics().widthPixels;
            if (sw > 0 && sw < 2772) {
                return Math.max(0.68f, BADGE_LAND_SCALE * sw / 2772f);
            }
        } catch (Throwable ignore) {}
        return BADGE_LAND_SCALE;
    }

    private static void tuneAudioBadge(Activity a, boolean land) {
        try {
            View badge = id(a, "audio_badge_with_text");
            if (badge == null) return;
            float want = land ? badgeLandScale(a) : 1f;
            if (Math.abs(badge.getScaleX() - want) > 0.01f
                    || Math.abs(badge.getScaleY() - want) > 0.01f) {
                badge.setScaleX(want);
                badge.setScaleY(want);
                if (land != sBadgeScaled) {
                    sBadgeScaled = land;
                    AmLog.i(TAG, "badge scale " + want + " land=" + land
                            + " w=" + badge.getWidth() + " h=" + badge.getHeight());
                }
            }
        } catch (Throwable t) {
        }
    }

    /** 横屏左栏底部留白偏紧：播放控制整体下移，音量条再下移；
     *  播放行单独再下移一点，拉开与上方「无损」徽标的距离。 */
    private static final float LAND_CONTROLS_DY_DP = 16f;
    private static final float LAND_VOLUME_DY_DP = 30f;
    private static final float LAND_PLAY_ROW_DY_DP = 8f;

    private static void tuneLandscapeSpacing(Activity a, boolean land) {
        try {
            View dec = a == null ? null : a.getWindow().getDecorView();
            if (dec == null) return;
            int screenW = dec.getWidth() > 0 ? dec.getWidth()
                    : a.getResources().getDisplayMetrics().widthPixels;
            int screenH = dec.getHeight() > 0 ? dec.getHeight()
                    : a.getResources().getDisplayMetrics().heightPixels;
            View pc0 = id(a, "player_container");
            View lyr0 = id(a, "lyrics_main_content");
            // 2.0.3：签名以前只看屏幕/容器宽度，第一次算完后「无损」徽标异步出现、或人声分离等
            // 插件往播放页插 UI 把 controls 往下挤，都不会触发重算，guardVolumeClearance 也就
            // 不再跑 → 偶发压到音量条。现在把 controls/player_controls/play_pause 的实时几何
            // 和孩子数纳入签名，布局一变就重算。
            View ctl0 = id(a, "controls");
            View pctl0 = id(a, "player_controls");
            View pp0 = id(a, "play_pause");
            int sig = screenW * 31 + screenH * 7
                    + (pc0 == null ? 0 : pc0.getWidth() * 17)
                    + (lyr0 == null ? 0 : lyr0.getWidth() * 3)
                    + (sIpqOn ? 1 : 0);
            sig = sig * 31 + (ctl0 == null ? 0 : ctl0.getHeight() * 131 + ctl0.getTop() * 7
                    + (ctl0 instanceof android.view.ViewGroup ? ((android.view.ViewGroup) ctl0).getChildCount() * 17 : 0));
            sig = sig * 31 + (pctl0 == null ? 0 : pctl0.getHeight() * 137 + pctl0.getTop() * 11
                    + (pctl0 instanceof android.view.ViewGroup ? ((android.view.ViewGroup) pctl0).getChildCount() * 19 : 0));
            sig = sig * 31 + (pp0 == null ? 0 : pp0.getTop() * 13 + pp0.getHeight() * 23);
            if (sig == sSpacingSig) return;
            sSpacingSig = sig;
            java.util.ArrayList<View> all = new java.util.ArrayList<View>();
            collectViews(dec, all);
            View controls = null;
            View playerControls = null;
            View volume = null;
            for (int i = 0; i < all.size(); i++) {
                View v = all.get(i);
                int[] p = inWin(v);
                if (p[0] < 0 || p[0] >= screenW / 2) continue;
                if (controls == null && "controls".equals(idName(v)) && v.getWidth() > 200) {
                    controls = v;
                }
                if (playerControls == null && "player_controls".equals(idName(v)) && v.getWidth() > 200) {
                    playerControls = v;
                }
                if (volume == null && "IosVolumeSliderView".equals(v.getClass().getSimpleName())
                        && v.getWidth() > 100) {
                    volume = v;
                }
            }
            // 队列关闭时左栏可能没有 #controls 包裹层，直接只有 #player_controls；
            // 1.0.9 就是漏了这种布局，导致随机/循环动了、中间三个反而没动。
            View controlHost = controls != null ? controls : playerControls;
            float d = a.getResources().getDisplayMetrics().density;
            float controlDy = land ? LAND_CONTROLS_DY_DP * d : 0f;
            float volumeDy = land ? LAND_VOLUME_DY_DP * d : 0f;
            float rowDy = land ? LAND_PLAY_ROW_DY_DP * d : 0f;
            float modeDy = land ? (LAND_CONTROLS_DY_DP + LAND_PLAY_ROW_DY_DP) * d : 0f;
            // 固定 dp 下移在 520dpi / 1280 高的 K80U 上会把音量条压到距底边 6px。
            // 按音量条的实际底边反推一个全局上移量，整块底部组件一起抬，
            // 保持进度、无损徽标、播放行、音量条之间的相对间距不变。
            float bottomShift = 0f;
            if (land && volume != null) {
                int[] vp = inWin(volume);
                float currentVolumeDy = volume.getTranslationY();
                float baseBottom = vp[1] + volume.getHeight() - currentVolumeDy;
                float safeBottom = Math.max(36f, 12f * d);
                float allowedVolumeDy = screenH - safeBottom - baseBottom;
                if (allowedVolumeDy < volumeDy) {
                    bottomShift = Math.max(allowedVolumeDy - volumeDy, -48f * d);
                    controlDy += bottomShift;
                    volumeDy += bottomShift;
                    rowDy += bottomShift;
                    modeDy += bottomShift;
                    if (Math.abs(bottomShift - sLastBottomShift) > 1f) {
                        sLastBottomShift = bottomShift;
                        AmLog.i(TAG, "bottom safe shift=" + bottomShift
                                + " screenH=" + screenH + " baseBottom=" + baseBottom
                                + " safe=" + safeBottom + " volBottom=" + (vp[1] + volume.getHeight()));
                    }
                }
            }
            // K80U 这类 1280 高 / 520dpi 的机器，全局 bottomShift 把播放行一起往上顶，
            // 播放键顶到「无损 / Dolby Atmos」下沿（实测 badge bottom=1053、play top=1047）。
            // 同时播放行比下面随机/循环那一行高 33px，完全没对齐。这里只把播放/上一首/下一首
            // 这组小按钮再下移 10dp，让它和随机/循环同心中线，且与徽标拉开约 26px。
            if (land && screenH >= 1200 && d >= 3.0f) {
                rowDy += 10f * d;
            }
            if (controlHost != null) {
                if (Math.abs(controlHost.getTranslationY() - controlDy) > 0.5f) {
                    controlHost.setTranslationY(controlDy);
                }
            }
            if (volume != null) {
                if (Math.abs(volume.getTranslationY() - volumeDy) > 0.5f) {
                    volume.setTranslationY(volumeDy);
                }
            }
            tunePlayRow(a, controlHost, rowDy, d);
            tuneModeButtons(all, screenW, modeDy, d);
            guardVolumeClearance(a, dec, all, land, screenW, d);
        } catch (Throwable t) {
            AmLog.e(TAG, "tuneLandscapeSpacing FAILED", t);
        }
    }

    /** 2.0.1：OnePlus 13 这类 3168×1440 / 560dpi（横屏 905×411dp）机型，播放页 controls
     *  块高度按屏幕高度百分比（34.5%）算，比 1280 高 / 520dpi（853×394dp）的 K80U 多约 6dp，
     *  居中约束的播放行/随机循环行相对底边更低；固定 dp 位移把音量条按安全底边钉底后，
     *  音量条顶边会顶进随机/循环行（Issue #1 第 4 条）。
     *  这里按各视图渲染后的真实窗口坐标做兜底：只把已压到音量条的播放行/随机循环行往上抬，
     *  间距足够的机型（K80U / K40S）deficit<=0 完全不动。 */
    private static void guardVolumeClearance(Activity a, View dec, java.util.List<View> all,
                                             boolean land, int screenW, float density) {
        if (!land || a == null || dec == null || all == null) return;
        try {
            View volume = null;
            for (int i = 0; i < all.size(); i++) {
                View v = all.get(i);
                if (v == null || v.getVisibility() != View.VISIBLE) continue;
                if (!"IosVolumeSliderView".equals(v.getClass().getSimpleName())) continue;
                if (v.getWidth() <= 100 || v.getHeight() <= 0) continue;
                int[] p = inWin(v);
                if (p[0] < 0 || p[0] >= screenW / 2) continue;
                volume = v;
                break;
            }
            if (volume == null) return;
            int[] volP = inWin(volume);
            float volTop = volP[1];
            float volBottom = volP[1] + volume.getHeight();
            // 音量条自己越过了底部安全区也先拉回来
            float safeBottom = Math.max(36f, 12f * density);
            float lift = 0f;
            if (volBottom > dec.getHeight() - safeBottom) {
                lift = volBottom - (dec.getHeight() - safeBottom);
                volume.setTranslationY(volume.getTranslationY() - lift);
                volTop -= lift;
            }
            java.util.ArrayList<View> rows = new java.util.ArrayList<View>();
            int pid = a.getResources().getIdentifier("play_pause", "id", a.getPackageName());
            View play = pid == 0 ? null : dec.findViewById(pid);
            int maxSize = (int) (80 * density);
            int rowBand = (int) (12 * density);
            if (play != null && play.getVisibility() == View.VISIBLE) {
                int[] pp = inWin(play);
                if (pp[0] < 0 || pp[0] >= screenW / 2) play = null;
            }
            if (play != null && play.getVisibility() == View.VISIBLE
                    && play.getParent() instanceof ViewGroup) {
                ViewGroup parent = (ViewGroup) play.getParent();
                int beaconTop = play.getTop();
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View ch = parent.getChildAt(i);
                    if (ch == null || ch.getVisibility() != View.VISIBLE) continue;
                    if (ch.getWidth() <= 0 || ch.getWidth() > maxSize) continue;
                    if (ch.getHeight() <= 0 || ch.getHeight() > maxSize) continue;
                    if (Math.abs(ch.getTop() - beaconTop) > rowBand) continue;
                    rows.add(ch);
                }
            }
            for (int i = 0; i < all.size(); i++) {
                View v = all.get(i);
                if (v == null || v.getVisibility() != View.VISIBLE) continue;
                if (!"ModeButton".equals(v.getClass().getSimpleName())) continue;
                if (v.getWidth() <= 0 || v.getWidth() > maxSize) continue;
                if (v.getHeight() <= 0 || v.getHeight() > maxSize) continue;
                int[] p = inWin(v);
                if (p[0] < 0 || p[0] >= screenW / 2) continue;
                rows.add(v);
            }
            float rowBottom = -1f;
            for (int i = 0; i < rows.size(); i++) {
                View v = rows.get(i);
                int[] p = inWin(v);
                float b = p[1] + v.getHeight();
                if (b > rowBottom) rowBottom = b;
            }
            if (rowBottom < 0f) return;
            float minGap = 4f * density;
            float deficit = (rowBottom + minGap) - volTop;
            if (deficit > 0.5f) {
                for (int i = 0; i < rows.size(); i++) {
                    View v = rows.get(i);
                    v.setTranslationY(v.getTranslationY() - deficit);
                }
                AmLog.i(TAG, "guard volume: lifted rows by " + deficit + "dp=" + (deficit / density)
                        + " rowBottom=" + rowBottom + " volTop=" + volTop
                        + " rows=" + rows.size() + " screenH=" + dec.getHeight());
            } else if (Math.abs(lift) > 0.5f) {
                AmLog.i(TAG, "guard volume: lifted volume by " + lift + "dp=" + (lift / density));
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "guardVolumeClearance FAILED", t);
        }
    }


    /** 播放/上一首/下一首/随机/循环这一行是 #player_controls 的直接子 View，
     *  不是同一个容器；按同一 top 行成组下移，避免只动 play_pause 导致按钮错位。 */
    private static void tunePlayRow(Activity a, View controls, float rowDy, float density) {
        if (a == null || controls == null) return;
        try {
            int pid = a.getResources().getIdentifier("play_pause", "id", a.getPackageName());
            View play = pid == 0 ? null : controls.findViewById(pid);
            if (play == null || !(play.getParent() instanceof ViewGroup)) return;
            ViewGroup parent = (ViewGroup) play.getParent();
            int beaconTop = play.getTop();
            int rowBand = (int) (12 * density);
            int maxSize = (int) (80 * density);
            for (int i = 0; i < parent.getChildCount(); i++) {
                View ch = parent.getChildAt(i);
                if (ch == null || ch.getVisibility() != View.VISIBLE) continue;
                if (ch.getWidth() > maxSize || ch.getHeight() > maxSize) continue;
                if (Math.abs(ch.getTop() - beaconTop) > rowBand) continue;
                if (Math.abs(ch.getTranslationY() - rowDy) > 0.5f) {
                    ch.setTranslationY(rowDy);
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "tunePlayRow FAILED", t);
        }
    }

    /** 原生队列在左右各有一份 queue_main_content；findViewById 会先命中左栏隐藏副本。
     *  这里按 isShown + 屏幕右半区筛，拿到真正显示的右栏列表。 */
    private static View findRightQueue(Activity a, boolean requireShown) {
        if (a == null) return null;
        View root = a.getWindow().getDecorView();
        java.util.ArrayList<View> hits = new java.util.ArrayList<View>();
        collectByIdName(root, "queue_main_content", hits);
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        for (int i = 0; i < hits.size(); i++) {
            View v = hits.get(i);
            if (v == null || v.getWidth() < 200) continue;
            if (requireShown && !v.isShown()) continue;
            int[] p = inWin(v);
            if (p[0] > screenW / 3) return v;
        }
        return null;
    }

    /** 每 500ms 全树扫 queue_main_content 太贵；缓存当前 decor 下的右栏列表。 */
    private static View findRightQueueCached(Activity a, boolean requireShown) {
        if (a == null) return null;
        View cached = sRightQueueRef == null ? null : sRightQueueRef.get();
        View decor = null;
        try { decor = a.getWindow().getDecorView(); } catch (Throwable ignore) {}
        if (cached != null && decor != null && attachedTo(cached, decor)
                && cached.getWidth() >= 200 && (!requireShown || cached.isShown())) {
            return cached;
        }
        View found = findRightQueue(a, requireShown);
        if (found != null) sRightQueueRef = new java.lang.ref.WeakReference<View>(found);
        return found;
    }

    private static void collectByIdName(View v, String name, java.util.List<View> out) {
        if (v == null) return;
        Object tag = v.getTag();
        if (tag instanceof String && ((String) tag).startsWith("amland_prewarm")) return;
        if (name.equals(nameOf(v))) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectByIdName(g.getChildAt(i), name, out);
        }
    }

    /** 预热队列根被平移到屏幕外，但 isShown()/坐标判断仍可能命中；播放页量测统一跳过。 */
    private static boolean inPrewarmSubtree(View v) {
        if (v == null) return false;
        View pre = sPrewarmRootRef == null ? null : sPrewarmRootRef.get();
        for (View p = v; p != null; ) {
            Object tag = p.getTag();
            if (p == pre || (tag instanceof String && ((String) tag).startsWith("amland_prewarm"))) {
                return true;
            }
            android.view.ViewParent par = p.getParent();
            p = par instanceof View ? (View) par : null;
        }
        return false;
    }

    /** 队列面板 / 悬浮层 / 预热子树里的控件不能参与播放页右下控件、翻译键的探测。 */
    private static boolean inQueueOverlay(View v) {
        if (inPrewarmSubtree(v)) return true;
        View panel = sIpqPanelRef == null ? null : sIpqPanelRef.get();
        View col = sIpqCol == null ? null : sIpqCol.get();
        View ov = sIpqOv == null ? null : sIpqOv.get();
        for (View p = v; p != null; ) {
            if (p == panel || p == col || p == ov) return true;
            android.view.ViewParent par = p.getParent();
            p = par instanceof View ? (View) par : null;
        }
        return false;
    }

    /** 原生队列打开时 AM++ 偶发把左栏 #player_container 设成 GONE，左半边整块空白。
     *  只在右侧 queue_main_content 可见时兜底拉回 VISIBLE，不动正常收起状态。 */
    private static boolean sNativePcFixLogged;
    private static void ensureNativeQueueLeftPane(Activity a, boolean land) {
        if (!land || a == null) {
            sNativePcFixLogged = false;
            return;
        }
        // 队列没开时不要再全树扫 queue_main_content；sQPanelRef 只有队列打开才会被设置。
        if (!sIpqOn && (sQPanelRef == null || sQPanelRef.get() == null)) return;
        try {
            View q = findRightQueueCached(a, true);
            if (q == null) return;
            View pc = id(a, "player_container");
            if (pc == null || pc.getWidth() < 200) return;
            if (pc.getVisibility() != View.VISIBLE) {
                int oldVis = pc.getVisibility();
                pc.setVisibility(View.VISIBLE);
                if (!sNativePcFixLogged) {
                    sNativePcFixLogged = true;
                    AmLog.i(TAG, "native queue: player_container restored from vis=" + oldVis);
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ensureNativeQueueLeftPane FAILED", t);
        }
    }

    private static java.lang.ref.WeakReference<View> sMatPaneRef;
    private static java.lang.ref.WeakReference<View> sMatOverlayRef;
    private static boolean sMatNight;
    /** 1.5.2：材质缓存对应的歌曲签名，换歌时据此重刷。 */
    private static String sMatKey = "";
    /** 1.3.3：歌词视口下界（右下控件排顶边），800ms 内复用。 */
    private static int sLyricBottomY = -1;
    private static long sLyricBottomAtMs;
    private static long sMatProbeAt;

    /** 原生队列右栏的“苹果材质”：浅色暖灰半透明、深色炭灰半透明，
     *  左缘大圆角 + 1px 细描边，并把面板内文字切成对应明暗，避免白字压浅底。 */
    private static void styleNativeQueueMaterial(Activity a, boolean land) {
        if (!land || a == null) {
            sMatPaneRef = null;
            return;
        }
        if (!sIpqOn && (sQPanelRef == null || sQPanelRef.get() == null)) {
            sMatPaneRef = null;
            return;
        }
        try {
            View q = findRightQueueCached(a, false);
            if (q == null) {
                if (SystemClock.uptimeMillis() - sMatProbeAt > 5000) {
                    sMatProbeAt = SystemClock.uptimeMillis();
                    AmLog.i(TAG, "queue material probe: no shown right queue");
                }
                sMatPaneRef = null;
                return;
            }

            View pane = q;
            ViewParent par = q.getParent();
            while (par instanceof View) {
                View v = (View) par;
                if (v.getWidth() > q.getWidth() + 2) break;
                if (v.getHeight() < a.getResources().getDisplayMetrics().heightPixels * 0.9) break;
                pane = v;
                par = v.getParent();
            }

            boolean night = (a.getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            boolean fresh = sMatPaneRef == null || sMatPaneRef.get() != pane || sMatNight != night;
            long nowStyle = SystemClock.uptimeMillis();
            if (!fresh && nowStyle - sLastQueueStyleAtMs < 1600L) return;
            sLastQueueStyleAtMs = nowStyle;
            if (!fresh) {
                // 1.5.2：换歌也要重刷材质，不然面板一直停在上首歌的底色。
                String probe = frostedKey(a);
                if (!probe.equals(sMatKey)) fresh = true;
            }
            if (fresh) {
                sMatPaneRef = new java.lang.ref.WeakReference<View>(pane);
                sMatNight = night;
                sMatKey = frostedKey(a);
                int top = 0xF2505052;
                int bottom = 0xF238383A;
                int stroke = 0x1FFFFFFF;
                float r = dp(24);
                // 1.5.0：原生 pane 也换成磨砂玻璃，取不到封面退回灰渐变。
                if (!applyFrostedPanel(pane, a, r, dp(1))) {
                    android.graphics.drawable.GradientDrawable gd =
                            new android.graphics.drawable.GradientDrawable(
                                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                                    new int[]{top, bottom});
                    gd.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
                    gd.setStroke(dp(1), stroke);
                    pane.setBackground(gd);
                    pane.setClipToOutline(true);
                }
                if (pane instanceof ViewGroup) {
                    ViewGroup pg = (ViewGroup) pane;
                    for (int i = 0; i < pg.getChildCount(); i++) {
                        View c = pg.getChildAt(i);
                        if (c != null && c.getHeight() >= pane.getHeight() * 0.9) {
                            c.setBackground(null);
                        }
                    }
                    clearOpaqueBlackBackgrounds(pg);
                    // 原生 pane 根自己的黑色背景会盖住 root background；插一层贴底材质，
                    // 内容仍在它上面，视觉上就是整块苹果材质。
                    if (pane instanceof android.widget.FrameLayout) {
                        View existing = sMatOverlayRef == null ? null : sMatOverlayRef.get();
                        android.widget.FrameLayout ov = null;
                        if (existing instanceof android.widget.FrameLayout && existing.getParent() == pane) {
                            ov = (android.widget.FrameLayout) existing;
                        }
                        boolean created = ov == null;
                        if (created) ov = new android.widget.FrameLayout(pane.getContext());
                        if (!applyFrostedPanel(ov, a, r, dp(1))) {
                            android.graphics.drawable.GradientDrawable og =
                                    new android.graphics.drawable.GradientDrawable(
                                            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                                            new int[]{top, bottom});
                            og.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
                            og.setStroke(dp(1), stroke);
                            ov.setBackground(og);
                        }
                        if (created) {
                            ov.setClickable(false);
                            ov.setFocusable(false);
                            ov.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                            pg.addView(ov, 0, new android.widget.FrameLayout.LayoutParams(
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
                            sMatOverlayRef = new java.lang.ref.WeakReference<View>(ov);
                        }
                    }
                }
                AmLog.i(TAG, "queue material: night=" + night + " pane="
                        + pane.getClass().getSimpleName() + " " + pane.getWidth() + "x" + pane.getHeight());
            }
            styleQueueTexts(pane, night);
        } catch (Throwable t) {
            AmLog.e(TAG, "styleNativeQueueMaterial FAILED", t);
        }
    }

    private static void clearOpaqueBlackBackgrounds(View v) {
        if (!(v instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) v;
        if (!v.getClass().getName().contains("MaterialCardView")) {
            android.graphics.drawable.Drawable bg = v.getBackground();
            if (bg instanceof android.graphics.drawable.ColorDrawable) {
                int c = ((android.graphics.drawable.ColorDrawable) bg).getColor();
                int lum = (((c >> 16) & 0xff) + ((c >> 8) & 0xff) + (c & 0xff)) / 3;
                if (android.graphics.Color.alpha(c) > 230 && lum < 40) v.setBackground(null);
            }
        }
        for (int i = 0; i < g.getChildCount(); i++) clearOpaqueBlackBackgrounds(g.getChildAt(i));
    }

    private static void styleQueueTexts(View v, boolean night) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            CharSequence cs = tv.getText();
            if (cs != null && "清除".contentEquals(cs)) return;
            String n = nameOf(tv);
            boolean secondary = "subtitle".equals(n)
                    || "header_playlist_title_textview".equals(n)
                    || "mini_player_subtitle".equals(n);
            tv.setTextColor(secondary ? 0xB3EBEBF0 : 0xFFF5F5F7);
            tv.setAlpha(secondary ? 0.72f : 1f);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) styleQueueTexts(g.getChildAt(i), night);
        }
    }

    /** 随机/循环是 #player_controls 之外的 ModeButton，不跟播放键同一父容器；
     *  必须补同样的位移，否则播放行会出现两端不动、中间下移的错位。 */
    private static void tuneModeButtons(java.util.List<View> all, int screenW,
                                        float modeDy, float density) {
        try {
            int maxSize = (int) (80 * density);
            for (int i = 0; i < all.size(); i++) {
                View v = all.get(i);
                if (v == null || v.getVisibility() != View.VISIBLE) continue;
                if (!"ModeButton".equals(v.getClass().getSimpleName())) continue;
                int[] p = inWin(v);
                if (p[0] < 0 || p[0] >= screenW / 2) continue;
                if (v.getWidth() <= 0 || v.getWidth() > maxSize) continue;
                if (v.getHeight() <= 0 || v.getHeight() > maxSize) continue;
                if (Math.abs(v.getTranslationY() - modeDy) > 0.5f) {
                    v.setTranslationY(modeDy);
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "tuneModeButtons FAILED", t);
        }
    }

    private static View childContaining(ViewGroup host, String idName) {
        if (host == null) return null;
        try {
            for (int i = 0; i < host.getChildCount(); i++) {
                View ch = host.getChildAt(i);
                java.util.List<View> all = new java.util.ArrayList<View>();
                collectViews(ch, all);
                for (int j = 0; j < all.size(); j++) {
                    if (idName.equals(nameOf(all.get(j)))) return ch;
                }
            }
        } catch (Throwable t) {
        }
        return null;
    }

    private static String nameOf(View v) {
        try {
            if (v == null || v.getId() == View.NO_ID) return null;
            return v.getResources().getResourceEntryName(v.getId());
        } catch (Throwable t) {
            return null;
        }
    }

    private static java.lang.ref.WeakReference<View> sQPanelRef;
    private static int sQOrigW = Integer.MIN_VALUE;
    private static int sQOrigH = Integer.MIN_VALUE;
    private static int sQOrigMl, sQOrigMt, sQOrigMr, sQOrigMb;
    private static java.lang.ref.WeakReference<View> sQRvRef;
    private static int[] sQRvPad;
    private static boolean sQApplied;
    private static java.lang.ref.WeakReference<View> sQRightColRef;
    private static int sQRightColOrigVis = View.VISIBLE;
    private static java.lang.ref.WeakReference<View> sQLyricsRef;
    private static int sQLyricsOrigVis = View.VISIBLE;
    private static boolean sQLayerCleared;
    private static java.lang.ref.WeakReference<View> sQLiftRv;
    private static java.lang.ref.WeakReference<View> sQLiftParent;
    private static boolean sQFloatLogged;
    private static int sQLiftIndex;
    // 队列列（1421 宽）比 player_fragments_host（1287 宽）宽，挂在 host 下时
    // 超出 host bounds 的那一截永远收不到触摸 —— 列表要挂到整屏宽的那层容器上。
    private static java.lang.ref.WeakReference<View> sQTouchHost;
    // 我们自己的「右列浮层」：FrameLayout 加到 player_sheet_container 所在的那个 RelativeLayout 里，
    // 只盖住右列（1299,0,1421,1280）。列表/表头都挂它 —— FragmentContainerView 拒绝挂外来 View，
    // 而原 host 只有 1287 宽，列宽 1421 超出那截点不到。
    private static java.lang.ref.WeakReference<View> sQOverlayRef;
    private static boolean sQOverlayLogged;
    private static java.lang.ref.WeakReference<View> sQHdrRef;
    private static java.lang.ref.WeakReference<View> sQHdrParent;
    private static int sQHdrIndex = -1;
    // 搬走时原件自己的 LayoutParams 要留着，还原时原样塞回去。
    // 之前用 addView(view, index) 会生成默认 LP，位置全靠父容器重新算 —— 实测还原到
    // [58,152] / [58,1432] 这种鬼地方，队列页布局整个错位，点按钮自然没反应。
    private static android.view.ViewGroup.LayoutParams sQLiftLp;
    private static android.view.ViewGroup.LayoutParams sQHdrLp;
    // 右下角浮动按钮（评论/队列/翻译）：队列态直接按引用藏起来，离开时按原值还原。
    // 上一版是每帧重收集 → 收集会跳过 INVISIBLE → 槽位前移 → 把“已隐藏”写成原值，
    // 于是按钮被永久 INVISIBLE（既不画也不收触摸）。这里只记录一次、按引用还原。
    private static java.lang.ref.WeakReference<View>[] sQBtnRefs = new java.lang.ref.WeakReference[4];
    private static int[] sQBtnVis = new int[]{-1, -1, -1, -1};
    private static float[] sQBtnAlpha = new float[]{-1f, -1f, -1f, -1f};
    private static java.lang.ref.WeakReference<View> sQHistRef;
    private static int sQHistVis = View.VISIBLE;
    private static java.lang.ref.WeakReference<View> sQHostRef;
    private static int sQHostW = Integer.MIN_VALUE;
    private static int sQHostH = Integer.MIN_VALUE;
    private static java.lang.ref.WeakReference<View>[] sQFloatRefs = new java.lang.ref.WeakReference[8];
    private static int[] sQFloatVis = new int[]{-1,-1,-1,-1,-1,-1,-1,-1};
    private static boolean sQNativeLogged;
    private static boolean sQFadeZeroed;
    private static boolean sQRootLogged;
    private static java.lang.ref.WeakReference<View> sQLyricsColRef;
    private static int sQLyricsColVis = -1;
    private static java.lang.ref.WeakReference<View> sQPcRef;
    private static float sQPcTy;
    private static int sPCNormalTop = -1;
    private static int sQPcVis = -1;
    // 队列页里这三块在“缩小版 iPad 双栏”里不需要：顶部小封面行、随机/循环按钮、底部播放控制条
    private static final String[] sQHideIds = {"current_player_item", "player_action_buttons", "controls"};
    private static java.lang.ref.WeakReference<View>[] sQHideRefs = new java.lang.ref.WeakReference[sQHideIds.length];
    private static int[] sQHideVis = {-1, -1, -1};

    private static int[] inWin(View v) {
        int[] l = new int[2];
        v.getLocationInWindow(l);
        return l;
    }

    /** 像素换算：所有原本按 2772×1280 手量的坐标，能换算成 dp/比例的都不再写死。 */
    private static int dp(float v) {
        return (int) (v * android.content.res.Resources.getSystem()
                .getDisplayMetrics().density + 0.5f);
    }

    /** 横屏队列：仿 iPad 的双栏「缩小版」——左栏播放页原样不动，
     *  右栏歌词整列被队列页整块盖住。做法是把队列面板本身搬进歌词列，
     *  同时把面板里不属于“列表”的部分（小封面行/随机循环/底部控制条）收起，
     *  列表 padding 清 0，让队列行占满整列。不做任何 re-parent。 */
    /**
     * 队列态检测“这帧没看到队列”。原来一漏就立刻还原，而 AM 每帧重排时状态会瞬变，
     * 于是变成 停靠→还原→停靠 的抖动（按钮忽隐忽现、画面闪）。现在连续漏 3 帧才还原。
     */
    private static int sQMiss;
    private static boolean sForceQ;
    private static java.lang.ref.WeakReference<View> sDecorRef;
    private static java.lang.ref.WeakReference<View> sQProxyRef;
    private static java.lang.ref.WeakReference<View> sQBtnComment;
    private static java.lang.ref.WeakReference<View> sQBtnQueue;

    private static void missTick(String why) {
        sQMiss++;
        if (sQApplied) AmLog.i(TAG, "dock release: " + why);
        restoreQueuePanel();
    }

    /**
     * 浮动按钮（评论/队列）一直「点不动」：层级里它们在最上面，但实测 tap 根本落不到它们身上。
     * 这里在它们自己那一层上盖一块透明的手势代理：点下坐标就替用户点按钮，
     * 点得动点不动都会打日志（proxy tap ... performClick），能直接分清是热区被吃还是按钮回调坏了。
     */
    /** 新老 decor 替换（Activity 重建 / 息屏解锁后界面重建）时，旧的按钮/浮层引用全部作废。 */
    private static boolean attachedTo(View v, View root) {
        View cur = v;
        for (int i = 0; cur != null && i < 40; i++) {
            if (cur == root) return true;
            android.view.ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return false;
    }

    /** 面板/浮层是否还真的挂在当前窗口里。 */
    private static boolean ipqAlive() {
        android.widget.FrameLayout ov = sIpqOv == null ? null : sIpqOv.get();
        android.widget.LinearLayout col = sIpqCol == null ? null : sIpqCol.get();
        if (ov == null || col == null) return false;
        if (ov.getWindowToken() == null || col.getWindowToken() == null) return false;
        View dec = sActivity == null ? null : sActivity.getWindow().getDecorView();
        return dec != null && attachedTo(ov, dec);
    }

    /** 只清我们自己记的旧引用，不碰 AM 的 pane。 */
    private static void resetIpqStateOnly() {
        sIpqOn = false;
        sQueueOpen = false;
        sIpqOpenToken++;
        sIpqOv = null;
        sIpqCol = null;
        sIpqRvParent = null;
        sIpqRvLp = null;
        sIpqRvIdx = -1;
        sIpqHist = null;
        sIpqHistVis = -1;
        sIpqPanelRef = null;
        sIpqQRootRef = null;
        sIpqQRootVis = -1;
        sIpqSongAsked = false;
        sIpqPaneAsked = false;
        sIpqFinishScheduled = false;
        sIpqFinishArmed = false;
    }

    /** 视图树被 AM 重建后：把我们记着的旧引用清空，并把 AM 拉回 SONG 态，别让它自己弹出原生队列页。 */
    private static void resetStaleAfterDecorChange(View decor) {
        AmLog.i(TAG, "decor changed -> reset stale view refs ipq=" + sIpqOn);
        sQBtnComment = null;
        sQBtnQueue = null;
        sQProxyRef = null;
        sRightQueueRef = null;
        sMatPaneRef = null;
        sSpacingSig = 0;
        // 2.0.1：Activity 重建后旧 FM 已 destroyed，缓存一并作废，下次重新扫新 Activity 的 FM。
        sFmRef = null;
        sFmActRef = null;
        for (int i = 0; i < 4; i++) { sQBtnRefs[i] = null; sQBtnVis[i] = -1; sQBtnAlpha[i] = -1f; }
        // Activity 重建后旧的预热 root 已经跟着旧 decor 一起被扔掉，但 WeakReference 本身
        // 还是非 null。若不在这里清掉，下一次点队列会误判“已有预热”，既不重建也不报错，
        // 只能干等 45 个 tick 后自动关闭（酷安反馈的“载入播放队列…”就是这个状态）。
        dropPrewarmFragment();
        sPrewarmFailed = false;
        AmLog.i(TAG, "decor changed -> prewarm reset");
        if (sIpqOn || sIpqOv != null) {
            boolean wasOpen = sIpqOn;
            Boolean lyricsWant = sLyricsBeforeQueue;
            AmLog.i(TAG, "decor changed -> queue panel lost, clean up wasOpen=" + wasOpen
                    + " lyricsWant=" + lyricsWant);
            resetIpqStateOnly();
            amppSelectPane("SONG", lyricsWant);
            ipqHideQueueFragment(sActivity);
            final View d = decor;
            final Boolean fWant = lyricsWant;
            d.postDelayed(new Runnable() {
                public void run() {
                    if (fWant == null || fWant.booleanValue()) {
                        View ly = findByIdName(d, "lyrics_main_content");
                        if (ly != null && ly.getVisibility() != View.VISIBLE) {
                            ly.setVisibility(View.VISIBLE);
                            AmLog.i(TAG, "decor changed -> lyrics visible again");
                        }
                    }
                    amppSelectPane("SONG", fWant);
                    ipqHideQueueFragment(sActivity);
                    forceSheetOpaque(d);
                }
            }, 420);
            if (wasOpen) {
                // 面板本来开着，界面被重建后不自动重开（重开要重走 QUEUE 转场，会闪一下），
                // 只把 AM 拉回干净的播放页；用户再点队列就是一次全新的打开。
                final View d2 = decor;
                d2.postDelayed(new Runnable() {
                    public void run() {
                        AmLog.i(TAG, "panel lost after rebuild, staying on clean player (tap to reopen)");
                    }
                }, 1500);
            }
        }
    }

    private static void ensureTapProxy(Activity a) {
        try {
            View decor = a == null ? null : a.getWindow().getDecorView();
            if (decor == null) return;
            View prevDecor = sDecorRef == null ? null : sDecorRef.get();
            if (prevDecor != null && prevDecor != decor) resetStaleAfterDecorChange(decor);
            sDecorRef = new java.lang.ref.WeakReference<View>(decor);
            View qbv0 = sQBtnQueue == null ? null : sQBtnQueue.get();
            View cbv0 = sQBtnComment == null ? null : sQBtnComment.get();
            if ((qbv0 != null && !attachedTo(qbv0, decor)) || (cbv0 != null && !attachedTo(cbv0, decor))) {
                AmLog.i(TAG, "proxy: old buttons detached -> recollect");
                sQBtnComment = null;
                sQBtnQueue = null;
                sQProxyRef = null;
            }
            View pv0 = sQProxyRef == null ? null : sQProxyRef.get();
            if (pv0 != null && !attachedTo(pv0, decor)) sQProxyRef = null;
            if (sQBtnComment == null || sQBtnComment.get() == null
                    || sQBtnQueue == null || sQBtnQueue.get() == null) {
                java.util.ArrayList<View> hits = new java.util.ArrayList<View>();
                collectButtonsRaw(decor, hits);
                if (hits.size() >= 2) {
                    View c0 = hits.get(0);
                    View c1 = hits.get(1);
                    if (inWin(c0)[0] > inWin(c1)[0]) { View t0 = c0; c0 = c1; c1 = t0; }
                    sQBtnComment = new java.lang.ref.WeakReference<View>(c0);
                    sQBtnQueue = new java.lang.ref.WeakReference<View>(c1);
                    offsetCommentButton(c0);
                    AmLog.i(TAG, "proxy found buttons comment@" + inWin(c0)[0] + " queue@"
                            + inWin(c1)[0]);
                }
            }
            View qb = sQBtnQueue == null ? null : sQBtnQueue.get();
            if (qb == null) return;
            ViewGroup host = qb.getParent() instanceof ViewGroup
                    ? (ViewGroup) qb.getParent() : null;
            if (host == null) return;
            View proxy = sQProxyRef == null ? null : sQProxyRef.get();
            if (proxy == null || proxy.getParent() != host) {
                proxy = new View(a);
                proxy.setBackgroundColor(0x00000000);
                proxy.setOnTouchListener(new View.OnTouchListener() {
                    public boolean onTouch(View v, android.view.MotionEvent e) {
                        return onProxyTouch(e);
                    }
                });
                View cbx = sQBtnComment == null ? null : sQBtnComment.get();
                if (cbx == null) return;
                offsetCommentButton(cbx);
                int[] hw = inWin(host);
                int[] cw = inWin(cbx);
                int[] qw = inWin(qb);
                int pad = (int) (8f * decor.getResources().getDisplayMetrics().density);
                int pl = Math.min(cw[0], qw[0]) - hw[0] - pad;
                int pt = Math.min(cw[1], qw[1]) - hw[1] - pad;
                int pr = Math.max(cw[0] + cbx.getWidth(), qw[0] + qb.getWidth()) - hw[0] + pad;
                int pb = Math.max(cw[1] + cbx.getHeight(), qw[1] + qb.getHeight()) - hw[1] + pad;
                int pw2 = Math.max(1, pr - pl);
                int ph2 = Math.max(1, pb - pt);
                android.view.ViewGroup.LayoutParams fl;
                if (host instanceof android.widget.FrameLayout) {
                    fl = new android.widget.FrameLayout.LayoutParams(pw2, ph2);
                } else if (host instanceof android.widget.RelativeLayout) {
                    fl = new android.widget.RelativeLayout.LayoutParams(pw2, ph2);
                } else {
                    fl = new android.view.ViewGroup.LayoutParams(pw2, ph2);
                }
                if (fl instanceof android.view.ViewGroup.MarginLayoutParams) {
                    ((android.view.ViewGroup.MarginLayoutParams) fl).leftMargin = pl;
                    ((android.view.ViewGroup.MarginLayoutParams) fl).topMargin = pt;
                }
                AmLog.i(TAG, "proxy rect " + pw2 + "x" + ph2 + " @" + pl + "," + pt);
                host.addView(proxy, fl);
                sQProxyRef = new java.lang.ref.WeakReference<View>(proxy);
                AmLog.i(TAG, "proxy added " + host.getClass().getSimpleName());
            }
            int want = sIpqOn ? View.GONE : View.VISIBLE;
            if (proxy.getVisibility() != want) proxy.setVisibility(want);
            if (want == View.VISIBLE) {
                // 日志证明了：退出队列后这两颗按钮是 enabled=false，所以物理点、performClick 全都白点。
                // 谁把它关的不管，这里每帧把它撬回可用状态（只在状态变化时打日志，不刷屏）。
                View cb = sQBtnComment == null ? null : sQBtnComment.get();
                forceUsable(cb, "comment");
                forceUsable(qb, "queue");
                normalizeBottomButtons();
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ensureTapProxy FAILED", t);
        }
    }

    private static boolean sQBtnEnForceLogged;

    private static void forceUsable(View b, String what) {
        if (b == null) return;
        boolean ch = false;
        if (!b.isEnabled()) { b.setEnabled(true); ch = true; }
        if (!b.isClickable()) { b.setClickable(true); ch = true; }
        if (ch && !sQBtnEnForceLogged) {
            sQBtnEnForceLogged = true;
            AmLog.i(TAG, "force usable " + what + " enabled=true clickable=true");
        }
    }

    /** 底部歌词/队列两颗按钮。只对这两颗做半透明复位，避免误伤翻译按钮。 */
    private static boolean isBottomToggle(View b) {
        if (b == null) return false;
        View c = sQBtnComment == null ? null : sQBtnComment.get();
        View q = sQBtnQueue == null ? null : sQBtnQueue.get();
        return b == c || b == q;
    }

    private static boolean sBottomEnableGuard;

    /** AM++ 的 TabletPlayerComponents 会持续把这两颗按钮 setEnabled(false)，tick 里补 true
     *  下一帧又被压回去，视觉上就是一直灰。这里直接在 View.setEnabled 入口拦掉针对这两颗的 false。 */
    private static boolean sQueueClickGuard;

    /** 1.2.18：代理热区一旦没盖住队列按钮，物理点击会落到 AM++ 原生队列按钮上，
     *  它自己会 selectPane(QUEUE)。这里直接拦 View.performClick：只要是我们的队列按钮，
     *  就只驱动自家面板，原生 listener 一律不执行。 */
    private static void installQueueClickGuard() {
        if (sQueueClickGuard) return;
        try {
            XposedHelpers.findAndHookMethod(View.class, "performClick", new Object[]{
                    new XC_MethodHook() {
                        protected void beforeHookedMethod(MethodHookParam p) throws Throwable {
                            if (!(p.thisObject instanceof View)) return;
                            View q = sQBtnQueue == null ? null : sQBtnQueue.get();
                            if (q == null || p.thisObject != q) return;
                            p.setResult(Boolean.TRUE);
                            Activity a = sActivity;
                            if (a == null) return;
                            AmLog.i(TAG, "queue click guard: intercept native performClick ipq=" + sIpqOn);
                            if (sIpqOn) closeIpq();
                            else startIpq(a);
                        }
                    }});
            sQueueClickGuard = true;
            AmLog.i(TAG, "queue click guard installed");
        } catch (Throwable t) {
            AmLog.e(TAG, "queue click guard FAILED", t);
        }
    }

    private static void ensureBottomEnableGuard() {
        if (sBottomEnableGuard) return;
        try {
            XposedHelpers.findAndHookMethod(View.class, "setEnabled", new Object[]{
                    Boolean.TYPE, new XC_MethodHook() {
                        protected void beforeHookedMethod(MethodHookParam p) throws Throwable {
                            if (p.args == null || p.args.length == 0) return;
                            if (!(p.args[0] instanceof Boolean) || ((Boolean) p.args[0]).booleanValue()) return;
                            if (p.thisObject instanceof View && isBottomToggle((View) p.thisObject)) {
                                p.args[0] = Boolean.TRUE;
                            }
                        }
                    }});
            sBottomEnableGuard = true;
            AmLog.i(TAG, "bottom enable guard installed");
        } catch (Throwable t) {
            AmLog.e(TAG, "bottom enable guard FAILED", t);
        }
    }

    private static void normalizeBottomToggle(View b, boolean selected) {
        if (b == null) return;
        ensureBottomEnableGuard();
        installQueueClickGuard();
        if (b.isPressed()) b.setPressed(false);
        if (b.getAlpha() < 1f) b.setAlpha(1f);
        if (b.getVisibility() != View.VISIBLE) b.setVisibility(View.VISIBLE);
        if (b instanceof android.widget.ImageView) {
            android.widget.ImageView iv = (android.widget.ImageView) b;
            if (iv.getImageAlpha() != 255) iv.setImageAlpha(255);
        }
        if (!b.isEnabled()) b.setEnabled(true);
        if (!b.isClickable()) b.setClickable(true);
        if (b.isSelected() != selected) b.setSelected(selected);
        // AM 的队列/歌词 sheet 会给整条 media controls 根做半透明转场；
        // 子按钮 alpha 是 1 也会跟着变暗，所以把最近几层透明祖先一起拉回来。
        android.view.ViewParent p = b.getParent();
        for (int i = 0; p instanceof View && i < 4; i++) {
            View pv = (View) p;
            if (pv.getAlpha() < 1f) {
                pv.animate().cancel();
                pv.setAlpha(1f);
            }
            p = pv.getParent();
        }
        b.refreshDrawableState();
    }

    /** 退出队列后按实际 pane 把两颗按钮恢复到正常亮度/正确选中态。 */
    private static void normalizeBottomButtons() {
        if (sIpqOn) return;
        Boolean expanded = amppLyricsExpanded();
        boolean lyricsSelected = expanded == null || expanded.booleanValue();
        View dec = sActivity == null ? null : sActivity.getWindow().getDecorView();
        View cb = sQBtnComment == null ? null : sQBtnComment.get();
        View qb = sQBtnQueue == null ? null : sQBtnQueue.get();
        // 1.2.8：缓存两颗按钮，挂得住就不再每 tick 全树 collectButtonsRaw。
        if (dec != null && cb != null && qb != null
                && attachedTo(cb, dec) && attachedTo(qb, dec)) {
            if (inWin(cb)[0] > inWin(qb)[0]) {
                View tmp = cb;
                cb = qb;
                qb = tmp;
                sQBtnComment = new java.lang.ref.WeakReference<View>(cb);
                sQBtnQueue = new java.lang.ref.WeakReference<View>(qb);
            }
            offsetCommentButton(cb);
            normalizeBottomToggle(cb, lyricsSelected);
            normalizeBottomToggle(qb, false);
            return;
        }
        if (dec != null) {
            java.util.ArrayList<View> hits = new java.util.ArrayList<View>();
            collectButtonsRaw(dec, hits);
            if (hits.size() >= 2) {
                View c0 = hits.get(0);
                View c1 = hits.get(1);
                if (inWin(c0)[0] > inWin(c1)[0]) { View t0 = c0; c0 = c1; c1 = t0; }
                sQBtnComment = new java.lang.ref.WeakReference<View>(c0);
                sQBtnQueue = new java.lang.ref.WeakReference<View>(c1);
                offsetCommentButton(c0);
                normalizeBottomToggle(c0, lyricsSelected);
                normalizeBottomToggle(c1, false);
                return;
            }
        }
        View cbFallback = sQBtnComment == null ? null : sQBtnComment.get();
        offsetCommentButton(cbFallback);
        normalizeBottomToggle(cbFallback, lyricsSelected);
        normalizeBottomToggle(sQBtnQueue == null ? null : sQBtnQueue.get(), false);
    }

    private static float sProxyDownX, sProxyDownY;

    private static java.lang.ref.WeakReference<View> sProxyPressed;
    private static float sProxyPressedAlpha = 1f;
    private static float sProxyPressedScale = 1f;

    /** 歌词按钮和队列按钮原本只隔约 8dp，触摸热区会打架；把歌词按钮整体左移 24dp，
     *  并把代理分界线放在「歌词按钮右边」和「队列按钮左边」的中间，而不是两个左边缘的中点。 */
    private static void offsetCommentButton(View cb) {
        if (cb == null) return;
        float dx = -24f * cb.getResources().getDisplayMetrics().density;
        if (Math.abs(cb.getTranslationX() - dx) > 0.5f) cb.setTranslationX(dx);
    }

    /** 透明代理截走了触摸，底层按钮收不到 pressed 态，就会一直灰着。
     *  代理自己给命中的那颗做按下动画：降 alpha + 轻微缩放 + 震动。 */
    private static View proxyTargetAt(float x) {
        View pv = sQProxyRef == null ? null : sQProxyRef.get();
        int split = (pv == null ? dp(130) : pv.getWidth() / 2);
        View cb0 = sQBtnComment == null ? null : sQBtnComment.get();
        View qb0 = sQBtnQueue == null ? null : sQBtnQueue.get();
        if (cb0 != null && qb0 != null) {
            int cbRight = inWin(cb0)[0] + cb0.getWidth();
            split = (cbRight + inWin(qb0)[0]) / 2 - (pv == null ? 0 : inWin(pv)[0]);
        }
        return x > split
                ? (sQBtnQueue == null ? null : sQBtnQueue.get())
                : (sQBtnComment == null ? null : sQBtnComment.get());
    }

    private static void proxyPressDown(float x) {
        try {
            View t = proxyTargetAt(x);
            if (t == null) return;
            if (isBottomToggle(t)) {
                if (t.isPressed()) t.setPressed(false);
                if (t.getAlpha() < 1f) t.setAlpha(1f);
                if (t instanceof android.widget.ImageView) {
                    android.widget.ImageView iv = (android.widget.ImageView) t;
                    if (iv.getImageAlpha() != 255) iv.setImageAlpha(255);
                }
            }
            sProxyPressed = new java.lang.ref.WeakReference<View>(t);
            sProxyPressedAlpha = t.getAlpha();
            sProxyPressedScale = t.getScaleX();
            t.setEnabled(true);
            t.setClickable(true);
            t.setPressed(true);
            t.setAlpha(Math.max(0.35f, sProxyPressedAlpha * 0.70f));
            t.setScaleX(sProxyPressedScale * 0.94f);
            t.setScaleY(sProxyPressedScale * 0.94f);
            t.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        } catch (Throwable t) {
        }
    }

    private static void proxyPressUp() {
        try {
            View t = sProxyPressed == null ? null : sProxyPressed.get();
            if (t != null) {
                t.setPressed(false);
                if (isBottomToggle(t)) {
                    t.setAlpha(1f);
                    if (t instanceof android.widget.ImageView) {
                        android.widget.ImageView iv = (android.widget.ImageView) t;
                        if (iv.getImageAlpha() != 255) iv.setImageAlpha(255);
                    }
                    t.refreshDrawableState();
                } else {
                    t.setAlpha(sProxyPressedAlpha);
                }
                t.setScaleX(sProxyPressedScale);
                t.setScaleY(sProxyPressedScale);
            }
        } catch (Throwable t) {
        } finally {
            sProxyPressed = null;
        }
    }

    private static boolean onProxyTouch(android.view.MotionEvent e) {
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
            sProxyDownX = e.getX();
            sProxyDownY = e.getY();
            proxyPressDown(e.getX());
            return true;
        }
        if (e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
            proxyPressUp();
            return true;
        }
        if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
            float dx = Math.abs(e.getX() - sProxyDownX);
            float dy = Math.abs(e.getY() - sProxyDownY);
            proxyPressUp();
            if (dx > 30 || dy > 30) return true;
            boolean right = proxyTargetAt(e.getX()) == (sQBtnQueue == null ? null : sQBtnQueue.get());
            if (right) {
                if (sIpqOn && !ipqAlive()) {
                    AmLog.i(TAG, "proxy tap: panel lost, reset then reopen");
                    resetIpqStateOnly();
                }
                if (sIpqOn) closeIpq();
                else startIpq(sActivity);
                return true;
            }
            if (sIpqOn) closeIpq();
            View target = sQBtnComment == null ? null : sQBtnComment.get();
            if (target == null) {
                AmLog.i(TAG, "proxy tap: no target");
                return true;
            }
            // AM 每帧把这两颗按钮重新绑成 enabled=false，靠 tick 里补是补不住（tick 间隔 1.5s）。
            // 所以就在真的按下去这一瞬间补：先撬回 enabled，再走 performClick。
            boolean wasEn = target.isEnabled();
            target.setEnabled(true);
            target.setClickable(true);
            boolean ok = target.performClick();
            AmLog.i(TAG, "proxy tap comment"
                    + " performClick=" + ok + " vis=" + target.getVisibility()
                    + " wasEnabled=" + wasEn + " enabled=" + target.isEnabled());
            return true;
        }
        return false;
    }

    private static void queueTweak(Activity a) {
        ensureTapProxy(a);
        long nowQ = SystemClock.uptimeMillis();
        if (sOrientationChangedAtMs > 0 && nowQ - sOrientationChangedAtMs < 300L) return;
        maybePrewarmQueue(a);
        autoCaptureQueue(a);
        if (!QUEUE_DOCK_ENABLED) return;
        if (!sDockEnabled) {
            if (sForceQ) AmLog.i(TAG, "dock skip: sDockEnabled=false");
            restoreQueuePanel();
            return;
        }
        try {
            // 记住“平时”播放卡在 host 里的 top（没开队列时才有意义）
            if (!sQApplied) {
                View pcProbe = id(a, "player_container");
                if (pcProbe != null && pcProbe.getTop() > 0) sPCNormalTop = pcProbe.getTop();
            }
            boolean land = a.getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            View host = id(a, "player_fragments_host");
            View lyrics = id(a, "lyrics_main_content");
            if (!land || !(host instanceof ViewGroup) || lyrics == null) {
                missTick(!land ? "portrait" : (host == null ? "no host" : "no lyrics"));
                return;
            }
            View panel = sQPanelRef == null ? null : sQPanelRef.get();
            if (panel == null || panel.getParent() != host) {
                panel = childContaining((ViewGroup) host, "queue_main_content");
            }
            if (sForceQ && panel != null && panel.getVisibility() != View.VISIBLE) {
                panel.setVisibility(View.VISIBLE);
                panel.requestLayout();
            }
            if (panel == null || panel.getVisibility() != View.VISIBLE
                    || lyrics.getWidth() == 0 || host.getWidth() == 0) {
                missTick("panel=" + (panel == null ? "null" : panel.getClass().getSimpleName())
                        + " vis=" + (panel == null ? -1 : panel.getVisibility())
                        + " lyricsW=" + lyrics.getWidth() + " hostW=" + host.getWidth());
                return;
            }
            sQMiss = 0;

            int[] hl = inWin(host);
            int[] rl = inWin(lyrics);
            int targetLeft = rl[0];
            if (!sQApplied && !sQNativeLogged) {
                sQNativeLogged = true;
                int[] np = inWin(panel);
                AmLog.i(TAG, "native queue: panel=[" + np[0] + "," + np[1] + "]["
                        + panel.getWidth() + "x" + panel.getHeight() + "]");
                logQueueList("native", panel);
            }
            int targetW = lyrics.getWidth();
            int targetH = host.getHeight();

            if (sQOrigW == Integer.MIN_VALUE) {
                ViewGroup.LayoutParams lp0 = panel.getLayoutParams();
                sQOrigW = lp0.width;
                sQOrigH = lp0.height;
                if (lp0 instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) lp0;
                    sQOrigMl = m.leftMargin;
                    sQOrigMt = m.topMargin;
                    sQOrigMr = m.rightMargin;
                    sQOrigMb = m.bottomMargin;
                }
                sQPanelRef = new java.lang.ref.WeakReference<View>(panel);
            }

            ViewGroup.LayoutParams lp = panel.getLayoutParams();
            boolean dirty = lp.width != targetW || lp.height != targetH;
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) lp;
                if (m.leftMargin != 0 || m.topMargin != 0 || m.rightMargin != 0 || m.bottomMargin != 0) {
                    m.setMargins(0, 0, 0, 0);
                    dirty = true;
                }
            }
            if (dirty) {
                lp.width = targetW;
                lp.height = targetH;
                panel.setLayoutParams(lp);
            }

            View qParent = (View) panel.getParent();
            int[] pal = inWin(qParent);
            float baseX = pal[0] + panel.getLeft();
            float baseY = pal[1] + panel.getTop();
            float tx = targetLeft - baseX;
            float ty = hl[1] - baseY;
            if (Math.abs(panel.getTranslationX() - tx) > 0.5f) panel.setTranslationX(tx);
            if (Math.abs(panel.getTranslationY() - ty) > 0.5f) panel.setTranslationY(ty);

            // 一次性打印 player_root 的绘制顺序（谁盖住了队列面板就能一眼看出）
            if (!sQRootLogged) {
                sQRootLogged = true;
                View root = id(a, "player_root");
                if (root instanceof ViewGroup) {
                    ViewGroup rg = (ViewGroup) root;
                    StringBuilder sb = new StringBuilder("player_root children=" + rg.getChildCount() + ":");
                    for (int i = 0; i < rg.getChildCount(); i++) {
                        View c = rg.getChildAt(i);
                        int[] cw = inWin(c);
                        sb.append("[").append(i).append(" ").append(c.getClass().getSimpleName())
                                .append(" id=").append(idName(c)).append(" v=").append(c.getVisibility())
                                .append(" a=").append(c.getAlpha())
                                .append(" ").append(c.getWidth()).append("x").append(c.getHeight())
                                .append(" @").append(cw[0]).append(",").append(cw[1]).append("]");
                    }
                    AmLog.i(TAG, sb.toString());
                }
            }

            // 收起面板里不属于列表的部件（GONE，让 ConstraintLayout 把它们折叠掉，列表自然铺满）
            for (int i = 0; i < sQHideIds.length; i++) {
                View hv = sQHideRefs[i] == null ? null : sQHideRefs[i].get();
                if (hv == null) {
                    hv = findInside(panel, sQHideIds[i]);
                    if (hv != null) {
                        sQHideVis[i] = hv.getVisibility();
                        sQHideRefs[i] = new java.lang.ref.WeakReference<View>(hv);
                    }
                }
                if (hv != null && hv.getVisibility() != View.GONE) hv.setVisibility(View.GONE);
            }

            // 列表原本 paddingBottom=352（给底部控制条让位），清掉才看得见行
            View rv = findInside(panel, "queue_main_content");
            if (rv != null) {
                if (sQRvRef == null || sQRvRef.get() != rv) {
                    sQRvPad = new int[]{rv.getPaddingLeft(), rv.getPaddingTop(),
                            rv.getPaddingRight(), rv.getPaddingBottom()};
                    sQRvRef = new java.lang.ref.WeakReference<View>(rv);
                }
                if (rv.getPaddingLeft() != 0 || rv.getPaddingTop() != 0
                        || rv.getPaddingRight() != 0 || rv.getPaddingBottom() != 0) {
                    rv.setPadding(0, 0, 0, 0);
                }
                if (rv instanceof ViewGroup && ((ViewGroup) rv).getClipToPadding()) {
                    ((ViewGroup) rv).setClipToPadding(false);
                }
                Object holder = rv.getParent();
                if (holder instanceof View) {
                    zeroGradientFade((View) holder);
                    killGradientMasks((View) holder);
                    try {
                        java.lang.reflect.Method m = holder.getClass().getMethod(
                                "setCanvasLayerPaint", android.graphics.Paint.class);
                        m.invoke(holder, new Object[]{null});
                        ((View) holder).invalidate();
                        if (!sQLayerCleared) {
                            sQLayerCleared = true;
                            AmLog.i(TAG, "queue holder canvasLayerPaint cleared");
                        }
                    } catch (Throwable t) {
                        AmLog.e(TAG, "clear canvasLayerPaint FAILED", t);
                    }
                }
            }

            // 歌词整列隐藏：歌词列在 host 之外的另一条 FragmentContainerView 上，
            // 只把 lyrics_main_content 设 INVISIBLE 时外层容器（带背景/底色）仍然绘制，
            // 会把队列行盖住 —— 这里顺着单子节点链爬到列根，整根隐掉。
            hideLyricsColumnRoot(host, lyrics, panel);

            // 歌词整列隐藏（它绘制在后，会盖住队列）
            View rightCol = null;
            View v = lyrics;
            while (v != null) {
                ViewParent p = v.getParent();
                if (p == host) { rightCol = v; break; }
                if (!(p instanceof View)) break;
                v = (View) p;
            }
            if (rightCol != null && rightCol != panel) {
                if (sQRightColRef == null || sQRightColRef.get() != rightCol) {
                    sQRightColOrigVis = rightCol.getVisibility();
                    sQRightColRef = new java.lang.ref.WeakReference<View>(rightCol);
                }
                if (rightCol.getVisibility() != View.INVISIBLE) rightCol.setVisibility(View.INVISIBLE);
            }
            // 整列歌词本体也直接藏掉（有时歌词不在 host 的直接子节点下，祖先找不到）
            if (sQLyricsRef == null || sQLyricsRef.get() != lyrics) {
                sQLyricsOrigVis = lyrics.getVisibility();
                sQLyricsRef = new java.lang.ref.WeakReference<View>(lyrics);
            }
            if (lyrics.getVisibility() != View.INVISIBLE) lyrics.setVisibility(View.INVISIBLE);

            // 左栏拉回正常位置（队列态 AM 会把播放卡整体下移，父级又裁切，封面就没了）
            View pc = id(a, "player_container");
            if (pc != null) {
                if (sQPcRef == null || sQPcRef.get() != pc) {
                    sQPcTy = pc.getTranslationY();
                    sQPcVis = pc.getVisibility();
                    sQPcRef = new java.lang.ref.WeakReference<View>(pc);
                }
                if (pc.getVisibility() != View.VISIBLE) pc.setVisibility(View.VISIBLE);
                int[] cl = inWin(pc);
                float baseTy = cl[1] - pc.getTranslationY();
                // 队列态 AM 会把播放卡顶到屏幕最上面（封面被屏幕上沿裁掉），
                // 所以要拉回“平时”的位置。平时的高度在没开队列时记下来。
                int wantTop = sPCNormalTop > 0 ? sPCNormalTop : pc.getTop();
                float pty = (hl[1] + wantTop) - baseTy;
                if (Math.abs(pc.getTranslationY() - pty) > 1f) pc.setTranslationY(pty);
                if (pc instanceof ViewGroup && ((ViewGroup) pc).getClipChildren()) {
                    ((ViewGroup) pc).setClipChildren(false);
                }
            }
            // 右列浮层：自建一块只盖右列的 FrameLayout（1299,0,1421×1280），列表和表头挂进去。
            // 0.3.17 用户实测「可以滑动了」，说明这条路的热区是对的；0.3.20 的扩宽 host 反而把列搞乱。
            View qRv = findInside(panel, "queue_main_content");
            if (qRv == null) qRv = sQLiftRv == null ? null : sQLiftRv.get();
            View qHdr = findInside(panel, "sticky_header_clip_container");
            if (qHdr == null) qHdr = sQHdrRef == null ? null : sQHdrRef.get();
            android.widget.FrameLayout ov = ensureQueueOverlay(a, panel);
            if (ov != null) {
                int colW = ov.getWidth() > 0 ? ov.getWidth() : panel.getWidth();
                int colH = ov.getHeight() > 0 ? ov.getHeight() : panel.getHeight();
                int hdrH = qHdr != null && qHdr.getHeight() > 0 ? qHdr.getHeight() : 224;
                if (colW <= 0 || colH <= 0) {
                    AmLog.i(TAG, "overlay not measured yet " + colW + "x" + colH);
                } else {
                    liftQueueHeader(ov, qHdr, colW);
                    liftQueueList(ov, qRv, hdrH, colW, colH);
                }
            }
            // 浮动按钮（评论/队列/翻译）盖在行上面，队列态直接藏掉
            hideFloatButtons(a.getWindow().getDecorView());

            resetArtwork(a, "artwork_container");
            resetArtwork(a, "fullplayerSongImage");
            resetArtwork(a, "artwork_image");

            if (!sQApplied) {
                sQApplied = true;
                AmLog.i(TAG, "queue dock v2: panel=" + panel.getClass().getSimpleName()
                        + " parent=" + (panel.getParent() == null ? "null"
                        : panel.getParent().getClass().getSimpleName())
                        + " -> [" + targetLeft + "," + (int) ty + "][" + targetW + "x" + targetH + "]"
                        + " rv=" + (rv == null ? "null" : rv.getWidth() + "x" + rv.getHeight()));
                revealSubtree(panel, 0);
                logQueueDock(panel, rv);
                dumpDock(panel);
                // 队列刚打开时补几次，避免等下一次 500ms tick 才摆正
                if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
                for (int k = 1; k <= 3; k++) {
                    sHandler.postDelayed(new Runnable() {
                        public void run() {
                            if (sQApplied && sActivity != null) queueTweak(sActivity);
                        }
                    }, 120L * k);
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "queueTweak FAILED", t);
        }
    }

    /** 队列页整块搬过来后，把 AM 转场残留的低 alpha 拉回（共享元素/入场淡入跳过时会留 0.x）。 */
    private static void revealSubtree(View v, int depth) {
        if (v == null || depth > 24) return;
        try {
            if (v.getVisibility() == View.VISIBLE) {
                if (v.getAlpha() < 1f) v.setAlpha(1f);
                if (v.getTransitionAlpha() < 1f) v.setTransitionAlpha(1f);
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) revealSubtree(g.getChildAt(i), depth + 1);
            }
        } catch (Throwable t) {
        }
    }

    /** 停靠后打一份队列面板结构 + 列表适配器状态，用来定位「列表没有行」。 */
    /** 爬到歌词列的根：一直向上走，直到再上一级已经是「包含队列面板」的公共父级
     *  （也就是 player_root）为止；这样歌词列的底色/渐变背景、翻译按钮等会一起消失。 */
    private static void hideLyricsColumnRoot(View host, View lyrics, View panel) {
        try {
            View node = lyrics;
            for (int i = 0; i < 12; i++) {
                ViewParent p = node.getParent();
                if (!(p instanceof ViewGroup)) break;
                ViewGroup g = (ViewGroup) p;
                if (g == host) break;
                if (containsView(g, panel)) break;
                node = g;
            }
            if (node == lyrics) return;
            if (sQLyricsColRef == null || sQLyricsColRef.get() != node) {
                sQLyricsColVis = node.getVisibility();
                sQLyricsColRef = new java.lang.ref.WeakReference<View>(node);
                ViewGroup g = (ViewGroup) node.getParent();
                StringBuilder sb = new StringBuilder("lyrics col root="
                        + node.getClass().getSimpleName() + " id=" + idName(node)
                        + " " + node.getWidth() + "x" + node.getHeight()
                        + " parent=" + g.getClass().getSimpleName()
                        + " id=" + idName(g) + " size=" + g.getWidth() + "x" + g.getHeight()
                        + " children=");
                for (int i = 0; i < g.getChildCount(); i++) {
                    View c = g.getChildAt(i);
                    sb.append("[").append(i).append(" ").append(c.getClass().getSimpleName())
                            .append(" id=").append(idName(c)).append(" v=").append(c.getVisibility())
                            .append(" ").append(c.getWidth()).append("x").append(c.getHeight()).append("]");
                }
                AmLog.i(TAG, sb.toString());
            }
            if (node.getVisibility() != View.INVISIBLE) node.setVisibility(View.INVISIBLE);
        } catch (Throwable t) {
            AmLog.e(TAG, "hideLyricsColumnRoot FAILED", t);
        }
    }

    private static boolean containsView(ViewGroup g, View target) {
        ViewParent p = target.getParent();
        for (int i = 0; i < 12 && p != null; i++) {
            if (p == g) return true;
            if (!(p instanceof View)) return false;
            p = ((View) p).getParent();
        }
        return false;
    }

    private static String idName(View v) {
        try {
            int vid = v.getId();
            if (vid == View.NO_ID) return "none";
            android.content.res.Resources r = v.getContext().getResources();
            return r.getResourceEntryName(vid);
        } catch (Throwable t) {
            return "?";
        }
    }

    /** 把 AlphaGradientFrameLayout 的上下渐隐尺寸归零：AM 的队列页按 controls 顶部算渐隐高度，
     *  我们把 controls 收起来后这个高度会盖满整个列表，导致行几乎全透明。 */
    private static void zeroGradientFade(View g) {
        try {
            java.lang.reflect.Method[] ms = g.getClass().getMethods();
            for (java.lang.reflect.Method m : ms) {
                if (m.getName().equals("d") && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[0] == Integer.TYPE
                        && m.getParameterTypes()[1] == Integer.TYPE) {
                    m.invoke(g, new Object[]{Integer.valueOf(0), Integer.valueOf(0)});
                    if (!sQFadeZeroed) {
                        sQFadeZeroed = true;
                        AmLog.i(TAG, "queue gradient fade zeroed");
                    }
                    return;
                }
            }
        } catch (Throwable t) {
            if (!sQFadeZeroed) {
                sQFadeZeroed = true;
                AmLog.e(TAG, "zeroGradientFade FAILED", t);
            }
        }
    }

    /** AlphaGradientFrameLayout 的上下渐隐是 DST_IN 遮罩：AM 按「controls 顶部」算渐隐高度，
     *  我们把 controls 收起后它的 getTop()==0，渐隐长度直接等于整列高度 —— 于是整列被啃成透明，
     *  只剩背景色，看着像「行没画出来」。这里把它的 4 个开关字段（top/bottom/left/right fade）
     *  全部置 false，dispatchDraw 就走最普通的路径，完全不画遮罩。 */
    private static void hideQueueFloatButtons(View root) {
        try {
            int w = root.getWidth();
            int h = root.getHeight();
            java.util.ArrayList<View> hits = new java.util.ArrayList<View>();
            View tv = findByIdName(root, "translations_button");
            if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getWidth() > 0) hits.add(tv);
            collectFloatButtons(root, w, h, hits);
            for (int i = 0; i < sQFloatRefs.length; i++) {
                if (i < hits.size()) {
                    View v = hits.get(i);
                    if (sQFloatRefs[i] == null || sQFloatRefs[i].get() != v) {
                        sQFloatVis[i] = v.getVisibility();
                        sQFloatRefs[i] = new java.lang.ref.WeakReference<View>(v);
                    }
                    if (v.getVisibility() != View.INVISIBLE) v.setVisibility(View.INVISIBLE);
                } else if (sQFloatRefs[i] != null) {
                    View old = sQFloatRefs[i].get();
                    if (old != null && sQFloatVis[i] >= 0) old.setVisibility(sQFloatVis[i]);
                    sQFloatRefs[i] = null;
                    sQFloatVis[i] = -1;
                }
            }
            if (!sQFloatLogged && hits.size() > 0) {
                sQFloatLogged = true;
                StringBuilder sb = new StringBuilder("queue float buttons hidden (" + hits.size() + "):");
                for (View v : hits) {
                    int[] p = inWin(v);
                    sb.append(" [").append(idName(v)).append(" ").append(v.getClass().getSimpleName())
                      .append(" ").append(v.getWidth()).append("x").append(v.getHeight())
                      .append(" @").append(p[0]).append(",").append(p[1]).append("]");
                }
                AmLog.i(TAG, sb.toString());
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "hideQueueFloatButtons FAILED", t);
        }
    }

    /** 把 host 扩到整屏宽，让 1421 宽的队列列完整落在 host 内（竖屏就是这么合适的）。 */
    private static void widenQueueHost(View host) {
        try {
            if (host == null) return;
            ViewGroup.LayoutParams lp = host.getLayoutParams();
            if (lp == null) return;
            if (sQHostRef == null || sQHostRef.get() != host) {
                sQHostW = lp.width;
                sQHostH = lp.height;
                sQHostRef = new java.lang.ref.WeakReference<View>(host);
            }
            int wantW = 2772;
            if (lp.width != wantW) {
                lp.width = wantW;
                host.setLayoutParams(lp);
                host.requestLayout();
                AmLog.i(TAG, "host widened to " + wantW + " (was " + sQHostW + ")");
            }
            if (host instanceof ViewGroup) {
                ViewGroup hg = (ViewGroup) host;
                if (hg.getClipChildren()) hg.setClipChildren(false);
                if (hg.getClipToPadding()) hg.setClipToPadding(false);
            }
            ViewParent hp = host.getParent();
            if (hp instanceof ViewGroup) {
                ViewGroup hpg = (ViewGroup) hp;
                if (hpg.getClipChildren()) hpg.setClipChildren(false);
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "widenQueueHost FAILED", t);
        }
    }

    private static void restoreQueueHost() {
        try {
            View host = sQHostRef == null ? null : sQHostRef.get();
            if (host != null && sQHostW != Integer.MIN_VALUE) {
                ViewGroup.LayoutParams lp = host.getLayoutParams();
                if (lp != null && lp.width != sQHostW) {
                    lp.width = sQHostW;
                    host.setLayoutParams(lp);
                    host.requestLayout();
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "restoreQueueHost FAILED", t);
        }
        sQHostRef = null;
        sQHostW = Integer.MIN_VALUE;
        sQHostH = Integer.MIN_VALUE;
    }

    /** 队列态把右下角浮动按钮藏起来（按引用记录一次，退出时原样还原）。 */
    private static void hideFloatButtons(View root) {
        try {
            if (root == null) return;
            View first = sQBtnRefs[0] == null ? null : sQBtnRefs[0].get();
            if (first != null && !attachedTo(first, root)) {
                for (int i = 0; i < 4; i++) { sQBtnRefs[i] = null; sQBtnVis[i] = -1; sQBtnAlpha[i] = -1f; }
            }
            int slot = 0;
            if (sQBtnRefs[0] == null) {
                View t = findByIdName(root, "translations_button");
                if (t != null) {
                    sQBtnVis[slot] = t.getVisibility();
                    sQBtnRefs[slot] = new java.lang.ref.WeakReference<View>(t);
                }
                slot++;
            } else {
                slot = 1;
                for (int i = 0; i < 4; i++) if (sQBtnRefs[i] != null) slot = Math.max(slot, i + 1);
            }
            java.util.ArrayList<View> hits = new java.util.ArrayList<View>();
            collectButtonsRaw(root, hits);
            for (int i = 0; i < hits.size() && slot < 4; i++) {
                View b = hits.get(i);
                if (alreadySaved(b)) continue;
                sQBtnVis[slot] = b.getVisibility();
                sQBtnRefs[slot] = new java.lang.ref.WeakReference<View>(b);
                slot++;
            }
            int n = 0;
            for (int i = 0; i < 4; i++) {
                View b = sQBtnRefs[i] == null ? null : sQBtnRefs[i].get();
                if (b == null) continue;
                if (isBottomToggle(b)) {
                    if (b.isPressed()) b.setPressed(false);
                    if (b.getAlpha() < 1f) b.setAlpha(1f);
                    if (b instanceof android.widget.ImageView) {
                        android.widget.ImageView iv = (android.widget.ImageView) b;
                        if (iv.getImageAlpha() != 255) iv.setImageAlpha(255);
                    }
                    sQBtnAlpha[i] = 1f;
                }
                if (b.getVisibility() != View.INVISIBLE) b.setVisibility(View.INVISIBLE);
                if (sQBtnAlpha[i] < 0) sQBtnAlpha[i] = b.getAlpha();
                if (b.getAlpha() != 0f) b.setAlpha(0f);
                n++;
            }
            AmLog.i(TAG, "float buttons hidden n=" + n);
        } catch (Throwable t) {
            AmLog.e(TAG, "hideFloatButtons FAILED", t);
        }
    }

    private static boolean alreadySaved(View b) {
        for (int i = 0; i < 4; i++) {
            View s = sQBtnRefs[i] == null ? null : sQBtnRefs[i].get();
            if (s == b) return true;
        }
        return false;
    }

    /** 不看 visibility 收集右下角按钮（INVISIBLE 的也要能再次抓到）。 */
    private static void collectButtonsRaw(View v, java.util.ArrayList<View> out) {
        if (out.size() >= 4) return;
        if (v instanceof android.widget.ImageButton) {
            int[] p = inWin(v);
            android.util.DisplayMetrics dm = v.getResources().getDisplayMetrics();
            if (p[0] >= dm.widthPixels * 0.68f && p[1] >= dm.heightPixels * 0.70f) out.add(v);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectButtonsRaw(g.getChildAt(i), out);
        }
    }

    private static void restoreFloatButtons() {
        int n = 0;
        for (int i = 0; i < 4; i++) {
            View b = sQBtnRefs[i] == null ? null : sQBtnRefs[i].get();
            if (b != null && sQBtnVis[i] >= 0) {
                b.setVisibility(sQBtnVis[i]);
                if (sQBtnAlpha[i] >= 0f) b.setAlpha(sQBtnAlpha[i]);
                if (isBottomToggle(b)) {
                    if (b.isPressed()) b.setPressed(false);
                    b.setAlpha(1f);
                    if (b instanceof android.widget.ImageView) {
                        android.widget.ImageView iv = (android.widget.ImageView) b;
                        if (iv.getImageAlpha() != 255) iv.setImageAlpha(255);
                    }
                }
                if (!b.isEnabled()) b.setEnabled(true);
                if (!b.isClickable()) b.setClickable(true);
                b.invalidate();
                n++;
            }
            sQBtnRefs[i] = null;
            sQBtnVis[i] = -1;
            sQBtnAlpha[i] = -1f;
        }
        normalizeBottomButtons();
        if (n > 0) AmLog.i(TAG, "float buttons restored n=" + n);
    }

    /** 隐藏列表最上面的「历史记录 / 清除」那一行（iPad 版没有它）。 */
    private static void hideHistoryRow(View rv) {
        try {
            if (!(rv instanceof ViewGroup)) return;
            View h = findByIdName(rv, "header_history_container");
            if (h == null) return;
            if (sQHistRef == null || sQHistRef.get() != h) {
                sQHistVis = h.getVisibility();
                sQHistRef = new java.lang.ref.WeakReference<View>(h);
            }
            if (h.getVisibility() != View.GONE) h.setVisibility(View.GONE);
        } catch (Throwable t) {
        }
    }

    /** 兜底修复：离开队列后这两个浮动按钮必须是 VISIBLE + 可点，否则用户点是死键。 */
    private static void repairFloatButtons(View root) {
        try {
            if (root == null) return;
            int n = repairFloatButtonsWalk(root, 0);
            AmLog.i(TAG, "repairFloatButtons n=" + n);
        } catch (Throwable t) {
            AmLog.e(TAG, "repairFloatButtons FAILED", t);
        }
    }

    /** 不看 visibility 扫（INVISIBLE 的按钮正是要救的那个），只看位置落在右下角。 */
    private static int repairFloatButtonsWalk(View v, int n) {
        if (v instanceof android.widget.ImageButton) {
            int[] p = inWin(v);
            android.util.DisplayMetrics dm = v.getResources().getDisplayMetrics();
            if (p[0] >= dm.widthPixels * 0.68f && p[1] >= dm.heightPixels * 0.70f) {
                if (v.getVisibility() != View.VISIBLE) v.setVisibility(View.VISIBLE);
                if (!v.isEnabled()) v.setEnabled(true);
                if (!v.isClickable()) v.setClickable(true);
                v.invalidate();
                if (v.getParent() instanceof View) ((View) v.getParent()).invalidate();
                n++;
            }
            return n;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) n = repairFloatButtonsWalk(g.getChildAt(i), n);
        }
        return n;
    }

    private static void collectFloatButtons(View v, int w, int h, java.util.ArrayList<View> out) {
        if (out.size() >= 4) return;
        if (v.getVisibility() == View.VISIBLE && v.getWidth() > 0 && v.getHeight() > 0
                && (v instanceof android.widget.ImageButton
                    || v instanceof android.widget.Button)) {
            int[] p = inWin(v);
            if (p[0] >= w * 0.72 && p[1] >= h * 0.45) out.add(v);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectFloatButtons(g.getChildAt(i), w, h, out);
        }
    }

    private static void restoreQueueFloatButtons() {
        for (int i = 0; i < sQFloatRefs.length; i++) {
            if (sQFloatRefs[i] != null) {
                View v = sQFloatRefs[i].get();
                if (v != null && sQFloatVis[i] >= 0) v.setVisibility(sQFloatVis[i]);
            }
            sQFloatRefs[i] = null;
            sQFloatVis[i] = -1;
        }
    }

    // ===== v3：先用 AM 原生 selectPane(QUEUE) 把队列 fragment 造出来，抢走它的视图，
    // 再切回 SONG 恢复左栏，然后把抢来的面板塞进右列浮层。=====
    private static java.lang.ref.WeakReference<View> sQCapRef;
    private static java.lang.ref.WeakReference<android.widget.FrameLayout> sQOv2Ref;
    private static boolean sV3Running;
    private static boolean sQueueOpen;
    /** panel 刚点开的时刻：AM 的队列 fragment 是异步造的，这段窗口里 rv 还不存在。 */
    private static long sIpqOpenAt;
    /** 横屏进入后把原生队列 fragment 在屏幕外先养起来：首次点队列不再等它现场造列表。 */
    private static java.lang.ref.WeakReference<android.widget.FrameLayout> sPrewarmRootRef;
    private static java.lang.ref.WeakReference<View> sPrewarmRvRef;
    private static java.lang.ref.WeakReference<View> sPrewarmClearRef;
    private static java.lang.ref.WeakReference<Object> sPrewarmFragRef;
    private static java.lang.ref.WeakReference<Object> sPrewarmParentRef;
    private static boolean sPrewarmReady;
    private static boolean sPrewarmUsed;
    private static boolean sPrewarmFailed;
    private static boolean sIpqPrewarmUsed;
    /** 预热还在加载时，先开我们的面板并等它，不要退回 AM QUEUE pane。 */
    private static boolean sIpqPrewarmWait;
    /** 1.6.41：上一次真正建预热的时间，防止 tick 反复重建（1.6.40 的死循环）。 */
    private static long sPrewarmBuiltAt = 0;
    /** 1.6.41：正在执行 drop，防重入。 */
    private static boolean sPrewarmDropping = false;
    /** 1.6.55：本次拆除是否已经发过 OP_REMOVE 事务。发了就不再重复建事务，
     *  否则 120ms 后才执行的异步 commit 会让「同一帧判失败 → 重建事务 → 对着已删的
     *  fragment 再 doAddOp → 再抛异常」无限循环。 */
    private static boolean sPrewarmDropIssued = false;

    /** 横屏稳定 1.2s 后在屏幕外把 AM 原生队列 fragment 先建好，让第一次点队列直接复用。
     *  预热视图打在 player_fragments_host 里并整体平移到屏幕外，alpha 0.01，
     *  findByIdName 会跳过带这个 tag 的子树，避免污染正常队列查找。 */
    private static void maybePrewarmQueue(Activity a) {
        if (a == null || sIpqOn || sPrewarmFailed) return;
        View decor = null;
        try { decor = a.getWindow().getDecorView(); } catch (Throwable ignore) {}
        android.widget.FrameLayout root = sPrewarmRootRef == null ? null : sPrewarmRootRef.get();
        View rv = sPrewarmRvRef == null ? null : sPrewarmRvRef.get();
        boolean rootAlive = root != null && decor != null && attachedTo(root, decor);
        // 1.6.41：只认“还挂在当前 decor 里”。面板把列表搬进右栏之后，它早就不在
        // 预热容器里了——以前这里按“必须挂在预热容器”判断，于是每次 tick 都误判成
        // 尸体、删一遍、重建一遍，known 从 8 涨到 114，面板永远是空的。
        boolean rvAlive = rv != null && decor != null && attachedTo(rv, decor);
        if (rvAlive) return;
        if (sPrewarmReady || sPrewarmRootRef != null) {
            if (!rootAlive) {
                AmLog.i(TAG, "prewarm: stale state reset rootAlive=false ready=" + sPrewarmReady);
                dropPrewarmFragment();
                sPrewarmFailed = false;
            } else {
                // 容器还在 decor 里：要么正在长，要么列表已经被面板借走。都不该动。
                return;
            }
        }
        // 冷却：两次真正重建至少隔 1.5s，避免任何路径把这里变成死循环。
        if (SystemClock.uptimeMillis() - sPrewarmBuiltAt < 1500L) return;
        if (SystemClock.uptimeMillis() - sLandscapeAtMs < PREWARM_AFTER_LANDSCAPE_MS) return;
        prewarmQueue(a);
    }

    private static Object getObjectFieldDeep(Object o, String name) {
        if (o == null) return null;
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (Throwable ignore) {}
            c = c.getSuperclass();
        }
        return null;
    }

    /** 7.1.0 把整个 androidx.fragment 包都混淆了：Fragment 叫 g，FragmentManager /
     *  FragmentTransaction 的类名和方法名全被抹掉，按名字反射一律 ClassNotFoundException
     *  （1.6.2 的 findFragment(View) 就是这么死的）。改成按「形状」找：
     *    Fragment 基类 = 队列 fragment 继承链上第一个 androidx.fragment.* 类；
     *    FragmentTransaction = 带 add(int, Fragment, String) 的类；
     *    FragmentManager = 有 0 参方法返回那个事务类的对象。
     *  这样 7.0/7.1 换代也不会再因为改名而整条断掉。 */
    private static Class<?> sFragBaseCls;
    private static java.lang.ref.WeakReference<Object> sFmRef;

    static Class<?> fragBaseClass(Activity a) {
        if (sFragBaseCls != null) return sFragBaseCls;
        if (a == null) return null;
        try {
            Class<?> c = Class.forName(
                    "com.apple.android.music.player.fragment.NewPlayerQueueViewFragment",
                    false, a.getClassLoader());
            for (Class<?> k = c.getSuperclass(); k != null; k = k.getSuperclass()) {
                if (k.getName().startsWith("androidx.fragment.")) {
                    sFragBaseCls = k;
                    AmLog.i(TAG, "frag base class = " + k.getName());
                    break;
                }
            }
        } catch (Throwable t) {
            AmLog.i(TAG, "fragBaseClass failed: " + t);
        }
        return sFragBaseCls;
    }

    /** 把 PlayerMainFragment 上的播放门面按类型补到手动创建的 fragment 上。 */
    private static int copyFacadeFields(Object parent, Object frag) {
        if (parent == null || frag == null) return 0;
        int n = 0;
        for (Class<?> k = frag.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
            if (k.getName().startsWith("androidx.")) break;
            for (Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> t = f.getType();
                if (t.isPrimitive() || t.isArray()) continue;
                if (!t.getName().startsWith("com.apple.")) continue;
                try {
                    f.setAccessible(true);
                    if (f.get(frag) != null) continue;
                    Object v = findFieldOfType(parent, t);
                    if (v != null) { f.set(frag, v); n++; }
                } catch (Throwable ignore) {}
            }
        }
        return n;
    }

    private static Object findFieldOfType(Object o, Class<?> type) {
        for (Class<?> k = o.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() != type) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(o);
                    if (v != null) return v;
                } catch (Throwable ignore) {}
            }
        }
        return null;
    }

    /** 造一个 FragmentTransaction：优先 androidx.fragment.app.a（BackStackRecord），
     *  它的公开构造器参数就是 FragmentManager；找不到就按形状找「单参构造器能接受 FM」的类。 */
    /** 提交事务。之前这里捡了「0 参返回 int」的第一个方法，实际命中的是 Object.hashCode()，
     *  事务从来没提交过（所以 fragment 永远 view=null、容器永远空）。
     *  优先用 BackStackRecord 的 (boolean)->int（commitInternal），退回非 Object 声明的 0 参 int。 */
    private static String txOps(Object tx) {
        if (tx == null) return "-";
        try {
            for (java.lang.reflect.Field f : tx.getClass().getDeclaredFields()) {
                if (!java.util.List.class.isAssignableFrom(f.getType())
                        && !f.getType().isArray()) continue;
                f.setAccessible(true);
                Object v = f.get(tx);
                if (v instanceof java.util.Collection) return String.valueOf(((java.util.Collection<?>) v).size());
                if (v != null && v.getClass().isArray()) return String.valueOf(java.lang.reflect.Array.getLength(v));
            }
        } catch (Throwable ignore) {}
        return "?";
    }

    /**
     * 1.6.55：R8 把 commitNow / commitNowAllowingStateLoss 也改成单字母了，
     * 1.6.41 那个「名字以 commitNow 开头」的过滤条件永远匹配不到 —— 这就是
     * 「prewarm: fragment still attached retry=2/1/0」一直在刷、预热 fragment 一直删不掉的原因。
     * 现在只按形状找：0 参、返回 void（这个类里只有 commitNow 两个重载长这样）。
     */
    /** 2.0.2：同步提交预热事务。返回 1=成功，-1=调用了但抛异常（调用方必须放弃本次预热，不能再退回异步），0=找不到同步方法。 */
    private static int commitPrewarmSync(Object tx, View root) {
        if (tx == null) return 0;
        boolean sawMethod = false;
        for (Method m : allMethods(tx.getClass())) {
            if (m.getReturnType() != Void.TYPE) continue;
            if (m.getParameterTypes().length != 0) continue;
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (m.getDeclaringClass() == Object.class) continue;
            sawMethod = true;
            try {
                m.setAccessible(true);
                m.invoke(tx);
                AmLog.i(TAG, "prewarm sync commit via " + m.getName() + "()");
                return 1;
            } catch (Throwable t) {
                Throwable c = t instanceof java.lang.reflect.InvocationTargetException
                        ? ((java.lang.reflect.InvocationTargetException) t).getTargetException() : t;
                AmLog.e(TAG, "prewarm sync commit " + m.getName() + " threw "
                        + c.getClass().getSimpleName() + ": " + c.getMessage()
                        + " rootAttached=" + (root != null && root.isAttachedToWindow()), c);
                return -1;
            }
        }
        return sawMethod ? -1 : 0;
    }

    private static boolean commitTxNow(Object tx) {
        if (tx == null) return false;
        for (Method m : allMethods(tx.getClass())) {
            if (m.getReturnType() != Void.TYPE) continue;
            if (m.getParameterTypes().length != 0) continue;
            if (Modifier.isStatic(m.getModifiers())) continue;
            try {
                m.setAccessible(true);
                m.invoke(tx);
                AmLog.i(TAG, "prewarm commitNow via " + m.getName() + "()");
                return true;
            } catch (Throwable t) {
                Throwable c = t instanceof java.lang.reflect.InvocationTargetException
                        ? ((java.lang.reflect.InvocationTargetException) t).getTargetException() : t;
                AmLog.i(TAG, "prewarm commitNow " + m.getName() + " failed "
                        + c.getClass().getSimpleName() + ": " + c.getMessage());
            }
        }
        return false;
    }

    private static boolean commitTx(Object tx) {
        if (tx == null) return false;
        for (Method m : allMethods(tx.getClass())) {
            if (m.getReturnType() != Integer.TYPE) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 1 || p[0] != Boolean.TYPE) continue;
            try {
                m.setAccessible(true);
                m.invoke(tx, Boolean.FALSE);
                AmLog.i(TAG, "prewarm commit via " + m.getName() + "(false)");
                return true;
            } catch (Throwable t) {
                Throwable c = t instanceof java.lang.reflect.InvocationTargetException
                        ? ((java.lang.reflect.InvocationTargetException) t).getTargetException() : t;
                AmLog.i(TAG, "prewarm commit " + m.getName() + "(false) failed "
                        + c.getClass().getSimpleName() + ": " + c.getMessage());
            }
        }
        for (Method m : allMethods(tx.getClass())) {
            if (m.getReturnType() != Integer.TYPE) continue;
            if (m.getParameterTypes().length != 0) continue;
            if (m.getDeclaringClass() == Object.class) continue;
            if ("hashCode".equals(m.getName())) continue;
            try {
                m.setAccessible(true);
                m.invoke(tx);
                AmLog.i(TAG, "prewarm commit via " + m.getName() + "()");
                return true;
            } catch (Throwable t) {
                Throwable c = t instanceof java.lang.reflect.InvocationTargetException
                        ? ((java.lang.reflect.InvocationTargetException) t).getTargetException() : t;
                AmLog.i(TAG, "prewarm commit " + m.getName() + "() failed "
                        + c.getClass().getSimpleName() + ": " + c.getMessage());
            }
        }
        return false;
    }

    private static Object newBackStackRecord(Object fm, Class<?> fragBase) {
        if (fm == null) return null;
        Class<?> fmCls = fm.getClass();
        java.util.ArrayList<Class<?>> cands = new java.util.ArrayList<Class<?>>();
        try {
            cands.add(Class.forName("androidx.fragment.app.a", false, fmCls.getClassLoader()));
        } catch (Throwable ignore) {}
        try {
            cands.add(Class.forName("androidx.fragment.app.u", false, fmCls.getClassLoader()));
        } catch (Throwable ignore) {}
        for (Class<?> txCls : cands) {
            for (java.lang.reflect.Constructor<?> ctor : txCls.getDeclaredConstructors()) {
                Class<?>[] ps = ctor.getParameterTypes();
                if (ps.length != 1 || !ps[0].isAssignableFrom(fmCls)) continue;
                try {
                    ctor.setAccessible(true);
                    Object tx = ctor.newInstance(fm);
                    AmLog.i(TAG, "prewarm tx=" + txCls.getName() + " fm=" + fmCls.getName());
                    return tx;
                } catch (Throwable t) {
                    AmLog.i(TAG, "tx ctor failed " + txCls.getName() + ": " + t);
                }
            }
        }
        return null;
    }

    /** 继承链上的全部方法（含非 public）。7.1.0 里 FragmentTransaction.add 是包级可见的
     *  e(I, Fragment, String)，getMethods() 根本看不到，这就是 1.6.3 扫不到 FM 的原因。 */
    private static java.util.List<Method> allMethods(Class<?> c) {
        java.util.ArrayList<Method> out = new java.util.ArrayList<Method>();
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                String key = m.getName() + "/" + java.util.Arrays.toString(m.getParameterTypes());
                if (seen.add(key)) out.add(m);
            }
        }
        try {
            for (Method m : c.getMethods()) {
                String key = m.getName() + "/" + java.util.Arrays.toString(m.getParameterTypes());
                if (seen.add(key)) out.add(m);
            }
        } catch (Throwable ignore) {}
        return out;
    }

    /** 事务类上的 add(int, fragment, String[, int]) */
    private static Method txAddMethod(Class<?> tx, Class<?> frag) {
        if (tx == null || frag == null) return null;
        for (Method m : allMethods(tx)) {
            Class<?>[] q = m.getParameterTypes();
            if (q.length >= 3 && q.length <= 4 && q[0] == Integer.TYPE
                    && frag.isAssignableFrom(q[1]) && q[2] == String.class) {
                try { m.setAccessible(true); } catch (Throwable ignore) {}
                return m;
            }
        }
        return null;
    }

    /** fm 类上返回事务对象的那个 0 参方法（= beginTransaction） */
    private static Method beginTxMethod(Class<?> fmCls, Class<?> frag) {
        if (fmCls == null || frag == null) return null;
        for (Method m : allMethods(fmCls)) {
            if (m.getParameterTypes().length != 0) continue;
            Class<?> r = m.getReturnType();
            if (r.isPrimitive() || r == Void.TYPE) continue;
            if (txAddMethod(r, frag) != null) {
                try { m.setAccessible(true); } catch (Throwable ignore) {}
                return m;
            }
        }
        return null;
    }

    private static Class<?> sFmOkClass;
    private static java.lang.ref.WeakReference<Activity> sFmActRef;

    private static Object findActivityFragmentManager(Activity a) {
        if (a == null) return null;
        Class<?> frag = fragBaseClass(a);
        if (frag == null) return null;
        Object cached = sFmRef == null ? null : sFmRef.get();
        Activity cachedAct = sFmActRef == null ? null : sFmActRef.get();
        if (cached != null) {
            // 2.0.1：旧校验 beginTxMethod(cached.getClass(), frag) != null 在 7.1.0 上永远失败
            // （FragmentManager 的 beginTransaction 已被 R8 抹掉，shape 对不上），于是每个 tick 都退化成
            // 全量字段 BFS。改成与 scanForFragmentManager 同一套形状判定（findFragmentById），并按类缓存结果。
            // 但缓存必须绑定 Activity：转屏后 Activity 重建，旧的 FM 已 destroyed 且类形状一样，
            // 只按类校验会直接命中旧 FM → prewarm 里 "FragmentManager has been destroyed"，
            // 转屏后队列预热全部失效（16:52 日志实录）。cachedAct != a 就当缓存失效重新扫。
            Class<?> cc = cached.getClass();
            boolean sameAct = cachedAct == a;
            if (sameAct && cc == sFmOkClass) return cached;
            if (sameAct && isFragmentManager(cc, frag)) {
                sFmOkClass = cc;
                return cached;
            }
        }
        Object found = scanForFragmentManager(a, frag);
        if (found == null) found = fmFromDecorViews(a);
        if (found != null) {
            sFmOkClass = found.getClass();
            sFmRef = new java.lang.ref.WeakReference<Object>(found);
            sFmActRef = new java.lang.ref.WeakReference<Activity>(a);
            AmLog.i(TAG, "fm shape=" + found.getClass().getName());
        }
        return found;
    }

    /** 7.1.0 里 FragmentManager 是 androidx.fragment.app.m：它没有 beginTransaction 保留下来，
     *  唯一稳定的形状是 findFragmentById —— (int) 返回 Fragment。 */
    private static boolean isFragmentManager(Class<?> c, Class<?> frag) {
        if (c == null || frag == null) return false;
        if (!c.getName().startsWith("androidx.fragment.")) return false;
        for (Method m : allMethods(c)) {
            Class<?>[] q = m.getParameterTypes();
            if (q.length == 1 && q[0] == Integer.TYPE && frag.isAssignableFrom(m.getReturnType())) return true;
        }
        return false;
    }

    /** 7.1.0 里 FM 不在被扫到的字段链上，但任何一个 Fragment 都能用 0 参方法直接吐出 FM。
     *  所以先看对象自己有没有「0 参 → 返回 FragmentManager 类型」的方法。 */
    private static Object fmFromAccessor(Object o) {
        if (o == null || sFragBaseCls == null) return null;
        Class<?> c = o.getClass();
        for (Method m : allMethods(c)) {
            if (m.getParameterTypes().length != 0) continue;
            Class<?> r = m.getReturnType();
            if (r.isPrimitive() || r == Void.TYPE) continue;
            if (!isFragmentManager(r, sFragBaseCls)) continue;
            try {
                m.setAccessible(true);
                Object v = m.invoke(o);
                if (v != null) return v;
            } catch (Throwable ignore) {}
        }
        return null;
    }

    /** 从 Activity 出发按字段广度优先扫，找出 FragmentManager（type 只展开 androidx./com.apple.）。 */
    private static Object scanForFragmentManager(Activity a, Class<?> frag) {
        java.util.ArrayList<Object> layer = new java.util.ArrayList<Object>();
        java.util.IdentityHashMap<Object, Object> seen = new java.util.IdentityHashMap<Object, Object>();
        layer.add(a);
        seen.put(a, a);
        for (int depth = 0; depth < 5 && !layer.isEmpty(); depth++) {
            java.util.ArrayList<Object> next = new java.util.ArrayList<Object>();
            StringBuilder visited = new StringBuilder();
            for (Object o : layer) {
                if (o == null) continue;
                Class<?> c = o.getClass();
                if (visited.length() < 600) visited.append(c.getName()).append(',');
                // 先问对象自己：有没有 0 参方法直接返回 FragmentManager
                // （Fragment 的 getParentFragmentManager / Activity 的 getSupportFragmentManager）。
                Object viaAcc = fmFromAccessor(o);
                if (viaAcc != null) {
                    AmLog.i(TAG, "fm via accessor on " + c.getSimpleName() + " depth=" + depth);
                    return viaAcc;
                }
                if (isFragmentManager(c, frag)) {
                    AmLog.i(TAG, "fm scan hit depth=" + depth + " " + c.getName());
                    return o;
                }
                for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
                    for (Field f : k.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers())) continue;
                        Class<?> ft = f.getType();
                        if (ft.isPrimitive() || ft.isArray()) continue;
                        String fn = ft.getName();
                        if (!fn.startsWith("androidx.") && !fn.startsWith("com.apple.")) continue;
                        try {
                            f.setAccessible(true);
                            Object v = f.get(o);
                            if (v != null && !seen.containsKey(v)) { seen.put(v, v); next.add(v); }
                        } catch (Throwable ignore) {}
                    }
                }
            }
            AmLog.i(TAG, "fm scan depth=" + depth + " saw " + visited);
            layer = next;
        }
        return null;
    }

    /** 还有一条完全确定的路：decor 里的 FragmentContainerView 类名没被混淆，
     *  它持有子 Fragment，而任意 Fragment 都能问出 FragmentManager。
     *  方法名可能被抹，所以按「0 参 + 返回类型是 Fragment 子类」找。 */
    private static Object fmFromDecorViews(Activity a) {
        try {
            View dec = a.getWindow().getDecorView();
            java.util.ArrayList<View> q = new java.util.ArrayList<View>();
            q.add(dec);
            int guard = 0;
            while (!q.isEmpty() && guard++ < 6000) {
                View v = q.remove(0);
                String cn = v.getClass().getName();
                if (cn.endsWith("FragmentContainerView")) {
                    Object f = fragOfContainer(v);
                    if (f != null) {
                        Object fm = fmFromAccessor(f);
                        if (fm != null) {
                            AmLog.i(TAG, "fm via container " + cn + " frag="
                                    + f.getClass().getName());
                            return fm;
                        }
                    }
                }
                if (v instanceof ViewGroup) {
                    ViewGroup g = (ViewGroup) v;
                    for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i));
                }
            }
            AmLog.i(TAG, "fm via container: none (scanned " + guard + " views)");
        } catch (Throwable t) {
            AmLog.i(TAG, "fmFromDecorViews failed " + t);
        }
        return null;
    }

    private static Object fragOfContainer(View v) {
        for (Method m : allMethods(v.getClass())) {
            if (m.getParameterTypes().length != 0) continue;
            Class<?> r = m.getReturnType();
            if (sFragBaseCls == null || r.isPrimitive() || !sFragBaseCls.isAssignableFrom(r)) continue;
            try {
                m.setAccessible(true);
                Object f = m.invoke(v);
                if (f != null) return f;
            } catch (Throwable ignore) {}
        }
        return null;
    }

    private static java.util.List<?> findFragmentList(Object fm) {
        if (fm == null) return null;
        // 7.1.0 的 getFragments 名字也被抹了：找 0 参、返回 List/ArrayList 的方法。
        for (Method m : fm.getClass().getMethods()) {
            if (m.getParameterTypes().length != 0) continue;
            Class<?> r = m.getReturnType();
            if (!java.util.List.class.isAssignableFrom(r)
                    && !java.util.ArrayList.class.isAssignableFrom(r)) continue;
            try {
                Object v = m.invoke(fm);
                if (v instanceof java.util.List) {
                    java.util.List<?> l = (java.util.List<?>) v;
                    for (Object f : l) {
                        if (f != null && f.getClass().getName().contains("PlayerMainFragment")) return l;
                    }
                    if (!l.isEmpty()) return l;
                }
            } catch (Throwable ignore) {}
        }
        java.util.List<?> fallback = null;
        String[] names = new String[]{"getFragments", "a", "d", "e"};
        for (String name : names) {
            try {
                Method m = fm.getClass().getMethod(name);
                if (m.getParameterTypes().length != 0) continue;
                if (!java.util.List.class.isAssignableFrom(m.getReturnType())
                        && !java.util.ArrayList.class.isAssignableFrom(m.getReturnType())) continue;
                Object r = m.invoke(fm);
                if (r instanceof java.util.List) {
                    java.util.List<?> l = (java.util.List<?>) r;
                    if (fallback == null) fallback = l;
                    for (Object f : l) {
                        if (f != null && f.getClass().getName().contains("PlayerMainFragment")) return l;
                    }
                }
            } catch (Throwable ignore) {}
        }
        // AM 7.0.3 的 FragmentManager 里 c 是 FragmentStore，f() 返回 fragment 列表。
        try {
            Object store = getObjectFieldDeep(fm, "c");
            if (store != null) {
                Method f = store.getClass().getMethod("f");
                if (f.getParameterTypes().length == 0) {
                    Object r = f.invoke(store);
                    if (r instanceof java.util.List) {
                        java.util.List<?> l = (java.util.List<?>) r;
                        for (Object fr : l) {
                            if (fr != null && fr.getClass().getName().contains("PlayerMainFragment")) return l;
                        }
                        if (fallback == null) fallback = l;
                    }
                }
            }
        } catch (Throwable ignore) {}
        return fallback;
    }

    private static Object findPlayerMainFragment(Object fm, int depth) {
        if (fm == null || depth > 5) return null;
        java.util.List<?> list = findFragmentList(fm);
        if (list == null) return null;
        for (Object f : list) {
            if (f != null && f.getClass().getName().contains("PlayerMainFragment")) return f;
        }
        for (Object f : list) {
            if (f == null) continue;
            try {
                Object child = f.getClass().getMethod("getChildFragmentManager").invoke(f);
                Object hit = findPlayerMainFragment(child, depth + 1);
                if (hit != null) return hit;
            } catch (Throwable ignore) {}
        }
        return null;
    }

    private static String fragNames(java.util.List<?> list) {
        StringBuilder sb = new StringBuilder();
        if (list == null) return "null";
        for (int i = 0; i < list.size() && i < 8; i++) {
            Object f = list.get(i);
            if (f != null) sb.append(i == 0 ? "" : ",").append(f.getClass().getSimpleName());
        }
        return sb.length() == 0 ? "empty" : sb.toString();
    }

    /** 原生队列页是 NavController 带参数建的：onCreateView 里会把 arguments 中
     *  G0 这个 key 的 Parcelable 取出来塞进静态字段 H0（并把 h0 置 true）。
     *  我们手动 newInstance 时传的是空 Bundle，H0 永远是 null，队列页拿不到这次
     *  会话的播放状态——表现出来就是列表里没有「历史记录」那一段，吸顶条也只写
     *  「队列」（因为最顶上的段确实只剩队列了）。
     *  这里把 AM 自己缓存的 H0 按它自己的 key 塞回 arguments，走回原生初始化路径。 */
    private static android.os.Bundle queueArgsBundle(Class<?> fragCls) {
        android.os.Bundle b = new android.os.Bundle();
        try {
            String key = null;
            try {
                java.lang.reflect.Field kf = fragCls.getDeclaredField("G0");
                kf.setAccessible(true);
                Object kv = kf.get(null);
                if (kv instanceof String) key = (String) kv;
            } catch (Throwable ignore) {}
            Object state = null;
            try {
                java.lang.reflect.Field sf = fragCls.getDeclaredField("H0");
                sf.setAccessible(true);
                state = sf.get(null);
            } catch (Throwable ignore) {}
            if (key != null && state instanceof android.os.Parcelable) {
                b.putParcelable(key, (android.os.Parcelable) state);
                AmLog.i(TAG, "prewarm: args restored key=" + key + " state="
                        + state.getClass().getSimpleName());
            } else {
                AmLog.i(TAG, "prewarm: args empty key=" + key + " state=" + state);
            }
        } catch (Throwable t) {
            AmLog.i(TAG, "prewarm: args probe failed " + t);
        }
        return b;
    }

    /** 找 FM 树里已经存在的原生队列页实例（不是我们自己 new 的那一个）。
     *  原生实例是 NavController 带着队列状态参数建出来的，列表里三段齐全
     *  （历史记录 / 队列 / 继续播放），直接借它的 RecyclerView 比自己造一个靠谱。 */
    private static Object findExistingQueueFragment(Object fm, int depth) {
        if (fm == null || depth > 3) return null;
        java.util.List<?> list = findFragmentList(fm);
        if (list == null) return null;
        Object mine = sPrewarmFragRef == null ? null : sPrewarmFragRef.get();
        for (Object f : list) {
            if (f == null || f == mine) continue;
            String cn = f.getClass().getName();
            if (cn.endsWith("NewPlayerQueueViewFragment") && fragViewOf(f) != null) {
                // 1.6.31：跳过我们自己造的实例（含上一轮没被清干净的）。
                // 它们的数据只有历史记录那一段，复用它们就是「退化」本身。
                if (isSyntheticFragment(f)) {
                    AmLog.i(TAG, "prewarm: skip synthetic queue frag "
                            + Integer.toHexString(System.identityHashCode(f)));
                    continue;
                }
                return f;
            }
            Object childFm = null;
            for (Method m : allMethods(f.getClass())) {
                if (m.getParameterTypes().length != 0) continue;
                if (Modifier.isStatic(m.getModifiers())) continue;
                if (!m.getReturnType().getName().startsWith("androidx.fragment.")) continue;
                try { m.setAccessible(true); childFm = m.invoke(f); } catch (Throwable ignore) {}
                if (childFm != null) break;
            }
            if (childFm != null) {
                Object r = findExistingQueueFragment(childFm, depth + 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    /** 1.6.31：这个 fragment 是不是我们自己 new 出来的预热实例。 */
    private static boolean isSyntheticFragment(Object f) {
        if (f == null) return false;
        for (int i = sSyntheticFrags.size() - 1; i >= 0; i--) {
            Object o = sSyntheticFrags.get(i).get();
            if (o == null) {
                sSyntheticFrags.remove(i);
                continue;
            }
            if (o == f) return true;
        }
        return false;
    }

    /** 1.6.55：登记表里还活着的实例数。known 会把「已经回收的弱引用」也算进去，
     *  光看 known 刷到 7 会误判成泄漏，得看 alive。 */
    private static int aliveSynthetic() {
        int n = 0;
        for (int i = sSyntheticFrags.size() - 1; i >= 0; i--) {
            if (sSyntheticFrags.get(i).get() == null) sSyntheticFrags.remove(i);
            else n++;
        }
        return n;
    }

    private static void prewarmQueue(Activity a) {
        sPrewarmBuiltAt = SystemClock.uptimeMillis();
        try {
            View dec = a.getWindow().getDecorView();
            if (!(dec instanceof ViewGroup)) return;
            Object fm = findActivityFragmentManager(a);
            Class<?> fragBase = fragBaseClass(a);
            if (fm == null || fragBase == null) {
                AmLog.i(TAG, "prewarm: no FragmentManager fm=" + fm + " fragBase=" + fragBase);
                sPrewarmFailed = true;
                return;
            }
            // 先看有没有已经存在的原生队列实例：它带着原生参数建的，三段齐全。
            try {
                Object nativeQ = findExistingQueueFragment(fm, 0);
                if (nativeQ != null) {
                    View nv = fragViewOf(nativeQ);
                    View nrv = nv == null ? null : findRaw(nv, "queue_main_content");
                    if (nrv == null && nv != null) nrv = findRecycler(nv);
                    if (nrv != null) {
                        if (nv != null && nv.getVisibility() != View.VISIBLE) {
                            nv.setVisibility(View.VISIBLE);
                            AmLog.i(TAG, "prewarm: reuse - native view was hidden, show it");
                        }
                        AmLog.i(TAG, "prewarm: reuse native queue instance rv="
                                + nrv.getWidth() + "x" + nrv.getHeight()
                                + " items=" + adapterItemCount(nrv));
                        sPrewarmFragRef = new java.lang.ref.WeakReference<Object>(nativeQ);
                        sPrewarmRvRef = new java.lang.ref.WeakReference<View>(nrv);
                        sPrewarmReady = true;
                        sPrewarmFailed = false;
                        return;
                    }
                }
            } catch (Throwable t) {
                AmLog.i(TAG, "prewarm: reuse probe failed " + t);
            }
            Object parent = findPlayerMainFragment(fm, 0);
            View parentView = null;
            if (parent != null) {
                try {
                    // getView 的名字也被抹了：找 0 参、返回 View 的方法。
                    for (Method m : parent.getClass().getMethods()) {
                        if (m.getParameterTypes().length != 0) continue;
                        if (!View.class.isAssignableFrom(m.getReturnType())) continue;
                        Object v = m.invoke(parent);
                        if (v instanceof View && ((View) v).getWidth() > 0) { parentView = (View) v; break; }
                    }
                } catch (Throwable ignore) {}
            }
            if (parent == null) {
                AmLog.i(TAG, "prewarm: no PlayerMainFragment, mount on decor list="
                        + fragNames(findFragmentList(fm)));
            }
            // 优先挂播放页父容器；它量不出来时退回 DecorView，避免整条预热因为
            // 父 view 还没测量就直接失败。
            ViewGroup pv = null;
            // 2.0.1：容器必须真的挂在窗口层级里（isAttachedToWindow），否则 commit 时 FragmentManager
            // 在 decor 里找不到这个 id，抛 "No view found for id … tag=amland_prewarm" 直接闪退
            // （Issue #1 反馈的正是这条）。父容器没挂上就退回 decor；decor 也没挂上就放弃这次预热。
            if (parentView instanceof ViewGroup
                    && ((ViewGroup) parentView).getWidth() >= 400
                    && ((ViewGroup) parentView).getHeight() >= 400
                    && parentView.isAttachedToWindow()) {
                pv = (ViewGroup) parentView;
            } else if (dec instanceof ViewGroup && dec.isAttachedToWindow()) {
                pv = (ViewGroup) dec;
            }
            if (pv == null) {
                AmLog.i(TAG, "prewarm: no attached container parentView="
                        + (parentView == null ? "null" : parentView.getClass().getSimpleName()
                        + " attached=" + parentView.isAttachedToWindow()));
                sPrewarmFailed = true;
                return;
            }
            int w = pv.getWidth();
            int h = pv.getHeight();
            if (w < 400 || h < 400) return;
            AmLog.i(TAG, "prewarm: container=" + (pv == dec ? "decor" : "player")
                    + " " + w + "x" + h);

            android.widget.FrameLayout root = new android.widget.FrameLayout(a);
            root.setTag("amland_prewarm");
            // 以前靠 alpha 0.01 让容器“看不见但要排版”。AM++ 的液态玻璃会遍历层级、
            // 按 alpha 判断要不要叠一层玻璃，这个半透明容器就会被当成图层处理。
            // 改成不透明但整块推到屏幕外：一样能排版、同样看不见，也不会被当成玻璃目标。
            root.setAlpha(1f);
            root.setTranslationX(w + 8);
            root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            root.setId(View.generateViewId());
            pv.addView(root, new android.widget.FrameLayout.LayoutParams(w, h));
            if (!root.isAttachedToWindow()) {
                // addView 之后还没 attach，说明这个 pv 是脱窗的（比如旧 fragment 的残留视图）。
                // 再 commit 就会崩，直接撤掉这次预热。
                try {
                    pv.removeView(root);
                } catch (Throwable ignored) {
                }
                AmLog.i(TAG, "prewarm: root not attached after addView -> abort");
                sPrewarmFailed = true;
                return;
            }
            sPrewarmRootRef = new java.lang.ref.WeakReference<android.widget.FrameLayout>(root);
            sPrewarmParentRef = new java.lang.ref.WeakReference<Object>(parent);
            sPrewarmDropIssued = false;   // 1.6.55：新实例，拆标记归零

            Class<?> fragCls = Class.forName(
                    "com.apple.android.music.player.fragment.NewPlayerQueueViewFragment",
                    false, a.getClassLoader());
            // 7.1.0 的队列 fragment 有自己的 newInstance(Bundle)，优先用它（内部只做 setArguments）。
            Object frag = null;
            try {
                Method ni = fragCls.getMethod("newInstance", android.os.Bundle.class);
                frag = ni.invoke(null, queueArgsBundle(fragCls));
            } catch (Throwable ignore) {}
            if (frag == null) frag = fragCls.getDeclaredConstructor().newInstance();
            // 1.6.31：登记成「自己造的」，后面复用探测一律跳过它。
            sSyntheticFrags.add(new java.lang.ref.WeakReference<Object>(frag));
            AmLog.i(TAG, "prewarm: synthetic frag " + Integer.toHexString(System.identityHashCode(frag))
                    + " known=" + sSyntheticFrags.size()
                    + " alive=" + aliveSynthetic());
            // 队列 fragment 的基类链（…→ b → c）上挂着播放门面：c.a 是 Lqxf、c.b 是 Ldxf，
            // 正常由 PlayerMainFragment 注入（它自己也持有同类型字段）。手动 new 的实例这些字段是 null，
            // onCreate 里 `this.a.a0 = QUEUE` 会直接炸，视图也就永远出不来。按类型补上。
            int copied = copyFacadeFields(parent, frag);
            AmLog.i(TAG, "prewarm: facade fields copied=" + copied);

            // R8 把 beginTransaction 整个内联掉了，FM 上根本没有这个方法；
            // 但 androidx.fragment.app.a 的构造器直接吃 FragmentManager，add 是 d(int, Fragment, String, int)。
            // 关键：必须挂在 PlayerMainFragment 的子 FragmentManager 里。
            // 挂在 Activity 的 FM 上，fragment.getParentFragment() 是 null，
            // AM 那条「父播放页 → 队列页」的回调（J(PlayerMainFragment$n)）根本不会触发，
            // 结果就是只有 qxf 门面推过来的历史记录，没有「继续播放」那一段。
            Object childFm = childFmOf(parent);
            Object txFm = childFm != null ? childFm : fm;
            if (childFm != null) AmLog.i(TAG, "prewarm: use childFragmentManager of PlayerMainFragment");
            ensureFmSaveFilter(txFm);
            Object tx = newBackStackRecord(txFm, fragBase);
            if (tx == null) {
                AmLog.i(TAG, "prewarm: no transaction class for fm=" + fm.getClass().getName());
                dropPrewarmFragment(); sPrewarmFailed = true; return;
            }
            Method add = txAddMethod(tx.getClass(), fragBase);
            if (add == null) {
                AmLog.i(TAG, "prewarm: add(int,Fragment,String) not found on " + tx.getClass().getName());
                dropPrewarmFragment(); sPrewarmFailed = true; return;
            }
            if (add.getParameterTypes().length == 3) add.invoke(tx, root.getId(), frag, "amland_prewarm");
            // 四参形态是 doAddOp(containerId, fragment, tag, opcode)，opcode=1 才是 OP_ADD。
            // 1.6.4~1.6.6 这里误传 0（OP_NULL），事务照建、视图永远不出来。
            else add.invoke(tx, root.getId(), frag, "amland_prewarm", 1);
            // 2.0.2：预热 add 必须同步执行。异步 commit 只是排进主线程消息队列，返回键在这条消息
            // 之前销毁了 PlayerMainFragment 的视图，事务执行时 host.findViewById(容器id) 返回 null，
            // FragmentManager 抛 IllegalStateException "No view found for id … (tag=amland_prewarm)"
            // 直接闪退（Issue #1 的返回键闪退最像这条）。commitNow 当场执行，异常也只 abort 本次预热。
            int sync = commitPrewarmSync(tx, root);
            if (sync == -1) {
                AmLog.i(TAG, "prewarm: sync commit FAILED -> abort prewarm");
                dropPrewarmFragment(); sPrewarmFailed = true; return;
            }
            boolean committed = sync == 1 || commitTx(tx);
            if (!committed) {
                AmLog.i(TAG, "prewarm: commit not found on " + tx.getClass().getName());
                dropPrewarmFragment(); sPrewarmFailed = true; return;
            }
            sPrewarmFragRef = new java.lang.ref.WeakReference<Object>(frag);
            final Object fragForLog = frag;
            final Object fmForLog = fm;
            final Object txForLog = tx;
            root.postDelayed(new Runnable() {
                public void run() {
                    View pv2 = fragViewOf(fragForLog);
                    AmLog.i(TAG, "prewarm post: view=" + (pv2 == null ? "null"
                            : pv2.getClass().getSimpleName() + " " + pv2.getWidth()
                            + "x" + pv2.getHeight() + " kids="
                            + (pv2 instanceof ViewGroup ? ((ViewGroup) pv2).getChildCount() : -1))
                            + " txOps=" + txOps(txForLog)
                            + " fmList=" + fragNames(findFragmentList(fmForLog)));
                    // 2.0.2：以前这里 pv2==null 就再 commit 一次同一个 tx，容器已销毁时照样会崩；
                    // 现在只记日志并让预热判失败，不再补提交（同步提交后正常情况 view 早已就绪）。
                    if (pv2 == null) {
                        AmLog.i(TAG, "prewarm post: view null after 600ms -> abort (no re-commit)");
                        sPrewarmFailed = true;
                    }
                }
            }, 600);
            AmLog.i(TAG, "prewarm: fragment added parent="
                    + (parent == null ? "activity" : parent.getClass().getSimpleName())
                    + " tx=" + tx.getClass().getSimpleName() + " root=" + w + "x" + h);
            waitPrewarmReady(root, 0);
        } catch (Throwable t) {
            AmLog.e(TAG, "prewarm FAILED", t);
            sPrewarmFailed = true;
            dropPrewarmFragment();
        }
    }

    /** 深度优先找第一个 RecyclerView。 */
    /** 取 fragment 的 childFragmentManager（0 参、返回 androidx.fragment.* 的 FragmentManager）。 */
    private static Object childFmOf(Object frag) {
        if (frag == null) return null;
        for (Method m : allMethods(frag.getClass())) {
            if (m.getParameterTypes().length != 0) continue;
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (!m.getReturnType().getName().startsWith("androidx.fragment.")) continue;
            try {
                m.setAccessible(true);
                Object v = m.invoke(frag);
                if (v == null) continue;
                // 必须是 FragmentManager（有 E(int)->Fragment 这类特征）
                if (isFragmentManagerShape(v.getClass())) return v;
            } catch (Throwable ignore) {}
        }
        return null;
    }

    private static boolean isFragmentManagerShape(Class<?> c) {
        for (Method m : allMethods(c)) {
            Class<?>[] q = m.getParameterTypes();
            if (q.length == 1 && q[0] == Integer.TYPE
                    && m.getReturnType().getName().startsWith("androidx.fragment.")) return true;
        }
        return false;
    }

    private static View findRecycler(View root) {
        java.util.ArrayList<View> q = new java.util.ArrayList<View>();
        q.add(root);
        int guard = 0;
        while (!q.isEmpty() && guard++ < 4000) {
            View v = q.remove(0);
            if (v.getClass().getName().endsWith("RecyclerView")) return v;
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i));
            }
        }
        return null;
    }

    /** RecyclerView 上 adapter 的 itemCount；没 adapter 返回 -1。 */
    private static Object adapterOf(View rv) {
        try {
            for (Method m : allMethods(rv.getClass())) {
                if (m.getParameterTypes().length != 0) continue;
                if (Modifier.isStatic(m.getModifiers())) continue;
                String rn = m.getReturnType().getName();
                if (!rn.endsWith("Adapter") && !rn.endsWith("$f")) continue;
                m.setAccessible(true);
                Object v = m.invoke(rv);
                if (v != null) return v;
            }
        } catch (Throwable ignore) {}
        return null;
    }

    private static boolean hasAdapter(View rv) {
        return adapterOf(rv) != null;
    }

    private static int adapterItemCount(View rv) {
        try {
            Object adapter = adapterOf(rv);
            if (adapter == null) return -1;
            for (Method m : allMethods(adapter.getClass())) {
                if (m.getParameterTypes().length != 0) continue;
                if (m.getReturnType() != Integer.TYPE) continue;
                if (m.getDeclaringClass() == Object.class) continue;
                if ("hashCode".equals(m.getName())) continue;
                m.setAccessible(true);
                Object n = m.invoke(adapter);
                if (n instanceof Integer) return ((Integer) n).intValue();
            }
        } catch (Throwable ignore) {}
        return -1;
    }

    private static String treeSummary(View root) {
        StringBuilder sb = new StringBuilder();
        java.util.ArrayList<View> q = new java.util.ArrayList<View>();
        q.add(root);
        int guard = 0;
        while (!q.isEmpty() && guard++ < 60) {
            View v = q.remove(0);
            if (v != root) sb.append(v.getClass().getSimpleName()).append('[').append(idName(v)).append("] ");
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i));
            }
        }
        return sb.length() == 0 ? "empty" : sb.toString();
    }

    /** 安全地取 fragment 的 view：有些 0 参返回 View 的方法（requireView）会抛。 */
    private static View fragViewOf(Object frag) {
        if (frag == null) return null;
        // 0 参返回 View 的方法有好几个（getView 被抹名了，但 fragment 里还有一堆子 view 的
        // 字段 getter）。之前取第一个，抓到的是 155px 高的 controls 条，误判成「没视图」。
        // 改成取面积最大的那个 —— 根视图一定是最大的。
        View best = null;
        long bestArea = -1;
        for (Method m : allMethods(frag.getClass())) {
            if (m.getParameterTypes().length != 0) continue;
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (!View.class.isAssignableFrom(m.getReturnType())) continue;
            try {
                m.setAccessible(true);
                Object v = m.invoke(frag);
                if (!(v instanceof View)) continue;
                View vv = (View) v;
                if (vv.getParent() == null) continue;
                long area = (long) vv.getWidth() * vv.getHeight();
                if (area > bestArea) { bestArea = area; best = vv; }
            } catch (Throwable ignore) {}
        }
        return best;
    }

    /** 原生打开队列时默认把「继续播放」那一段顶到最上面。我们抢来的列表是滚到 0 的，
     *  所以这里先在离屏状态下把列表逐行滚一遍，找到「继续播放」段头所在的位置，
     *  记下来，等挂进面板后再按这个位置对齐。 */
    private static int sQueueAnchor = -1;

    private static int findSectionPos(View rv, String want) {
        try {
            Method lmGetter = null;
            for (Method m : allMethods(rv.getClass())) {
                if (m.getParameterTypes().length == 0
                        && m.getReturnType().getName().endsWith("RecyclerView$LayoutManager")) { lmGetter = m; break; }
                if (m.getParameterTypes().length == 0
                        && m.getReturnType().getName().endsWith("LayoutManager")) { lmGetter = m; break; }
            }
            if (lmGetter == null) return -1;
            Object lm = lmGetter.invoke(rv);
            if (lm == null) return -1;
            Method toPos = null;
            for (Method m : allMethods(lm.getClass())) {
                Class<?>[] q = m.getParameterTypes();
                if (q.length == 2 && q[0] == Integer.TYPE && q[1] == Integer.TYPE) { toPos = m; break; }
            }
            if (toPos == null) return -1;
            int w = rv.getWidth() > 0 ? rv.getWidth() : 1000;
            int h = rv.getHeight() > 0 ? rv.getHeight() : 1000;
            int count = adapterItemCount(rv);
            if (count <= 0) count = 200;
            for (int i = 0; i < count && i < 200; i++) {
                toPos.invoke(lm, Integer.valueOf(i), Integer.valueOf(0));
                rv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                rv.layout(0, 0, w, h);
                View first = rv instanceof ViewGroup ? ((ViewGroup) rv).getChildAt(0) : null;
                String t = textsOf(first, 6);
                if (t != null && t.contains(want)) {
                    AmLog.i(TAG, "ipq: anchor found at " + i + " " + t);
                    return i;
                }
            }
            AmLog.i(TAG, "ipq: anchor not found in " + count);
        } catch (Throwable t) {
            AmLog.i(TAG, "ipq: anchor probe failed " + t);
        }
        return -1;
    }

    /** 逐位置步进找「继续播放」段头。每步只做 scrollToPosition，交给 RecyclerView 自己排版，
     *  不像之前那样在外部强 measure/layout（那会把列表搞成空白）。视图此时是 INVISIBLE，不会闪。 */
    private static void scanAnchor(final View rv, final int i, final int count) {
        if (!(rv instanceof ViewGroup)) return;
        try {
            if (i > count) {
                rv.setVisibility(View.VISIBLE);
                if (sQueueAnchor >= 0) scrollToPos(rv, sQueueAnchor);
                else {
                    try {
                        rv.getClass().getMethod("scrollToPosition", Integer.TYPE)
                                .invoke(rv, Integer.valueOf(0));
                    } catch (Throwable ignore) {}
                }
                AmLog.i(TAG, "ipq: anchor scan done pos=" + sQueueAnchor);
                return;
            }
            rv.getClass().getMethod("scrollToPosition", Integer.TYPE).invoke(rv, Integer.valueOf(i));
        } catch (Throwable t) {
            rv.setVisibility(View.VISIBLE);
            AmLog.i(TAG, "ipq: anchor scan failed " + t);
            return;
        }
        rv.postDelayed(new Runnable() {
            public void run() {
                View f0 = ((ViewGroup) rv).getChildAt(0);
                String t = textsOf(f0, 4);
                if (t != null && t.contains("继续播放")) {
                    sQueueAnchor = i;
                    scrollToPos(rv, i);
                    rv.setVisibility(View.VISIBLE);
                    AmLog.i(TAG, "ipq: anchor found " + i + " " + t);
                    for (int k = 0; k < 2; k++) {
                        rv.postDelayed(new Runnable() {
                            public void run() {
                                scrollToPos(rv, sQueueAnchor);
                                View c0 = ((ViewGroup) rv).getChildAt(0);
                                AmLog.i(TAG, "ipq: anchor reapply " + sQueueAnchor
                                        + " first=" + textsOf(c0, 4));
                            }
                        }, 260L + k * 420L);
                    }
                    return;
                }
                scanAnchor(rv, i + 1, count);
            }
        }, 8L);
    }

    private static void scrollToPos(View rv, int pos) {
        try {
            for (Method m : allMethods(rv.getClass())) {
                if (m.getParameterTypes().length == 0
                        && m.getReturnType().getName().endsWith("LayoutManager")) {
                    Object lm = m.invoke(rv);
                    if (lm == null) continue;
                    for (Method mm : allMethods(lm.getClass())) {
                        Class<?>[] q = mm.getParameterTypes();
                        if (q.length == 2 && q[0] == Integer.TYPE && q[1] == Integer.TYPE) {
                            mm.invoke(lm, Integer.valueOf(pos), Integer.valueOf(0));
                            return;
                        }
                    }
                }
            }
        } catch (Throwable ignore) {}
    }

    /** 把 1~2px 的细分隔线找出来隐藏掉（吸顶条搬进面板后，AM 的分割线会残留一条）。 */
    private static int hideThinLines(ViewGroup g, float dp) {
        int n = 0;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            int hh = c.getHeight();
            if (c instanceof android.widget.TextView) continue;
            if (hh > 0 && hh <= Math.max(3f, dp * 2.5f) && c.getVisibility() == View.VISIBLE) {
                c.setVisibility(View.INVISIBLE);
                n++;
            }
            if (c instanceof ViewGroup) n += hideThinLines((ViewGroup) c, dp);
        }
        return n;
    }

    /** 打印一层子树（id/尺寸/位移），确认吸顶条内部结构。 */
    private static String stickyTree(View v) {
        if (v == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append(v.getClass().getSimpleName()).append('(').append(idName(v)).append(' ')
          .append(v.getWidth()).append('x').append(v.getHeight())
          .append(" ty=").append(v.getTranslationY()).append(')');
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            sb.append('{');
            for (int i = 0; i < g.getChildCount() && i < 8; i++) {
                View c = g.getChildAt(i);
                sb.append(c.getClass().getSimpleName()).append('(').append(idName(c)).append(' ')
                  .append(c.getWidth()).append('x').append(c.getHeight())
                  .append(" vis=").append(c.getVisibility()).append(") ");
            }
            sb.append('}');
        }
        return sb.toString();
    }

    /** 把一棵 view 树里的文本按顺序串起来，用来确认某个段头/吸顶条到底存在不存在。 */
    private static String textsOf(View root, int max) {
        if (root == null) return "null";
        java.util.ArrayList<View> q = new java.util.ArrayList<View>();
        StringBuilder sb = new StringBuilder();
        q.add(root);
        int guard = 0, n = 0;
        while (!q.isEmpty() && guard++ < 6000 && n < max) {
            View v = q.remove(0);
            if (v instanceof android.widget.TextView) {
                CharSequence cs = ((android.widget.TextView) v).getText();
                String t = cs == null ? "" : cs.toString().trim();
                if (t.length() > 0 && t.length() < 40) { sb.append('[').append(t).append(']'); n++; }
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i));
            }
        }
        return sb.toString();
    }

    /** adapter 的 itemViewType 连续段：段头行和歌曲行的 type 不一样，能看出三段怎么排的。 */
    private static String typeRuns(View rv) {
        try {
            Object ad = adapterOf(rv);
            if (ad == null) return "noadapter";
            Method cnt = null, typ = null;
            for (Method m : allMethods(ad.getClass())) {
                Class<?>[] q = m.getParameterTypes();
                if (q.length == 0 && m.getReturnType() == Integer.TYPE
                        && "getItemCount".equals(m.getName())) cnt = m;
                if (q.length == 1 && q[0] == Integer.TYPE && m.getReturnType() == Integer.TYPE
                        && "getItemViewType".equals(m.getName())) typ = m;
            }
            if (cnt == null || typ == null) return "noMethods cnt=" + (cnt != null) + " typ=" + (typ != null);
            cnt.setAccessible(true);
            typ.setAccessible(true);
            int n = (Integer) cnt.invoke(ad);
            StringBuilder sb = new StringBuilder("n=" + n + " ");
            int prev = -99, run = 0;
            for (int i = 0; i < n && i < 300; i++) {
                int t = (Integer) typ.invoke(ad, i);
                if (t == prev) { run++; continue; }
                if (prev != -99) sb.append(prev).append('x').append(run).append(' ');
                prev = t; run = 1;
            }
            if (prev != -99) sb.append(prev).append('x').append(run);
            return sb.toString();
        } catch (Throwable t) {
            return "err " + t;
        }
    }

    private static void waitPrewarmReady(final View root, final int tries) {
        if (root == null) { sPrewarmFailed = true; return; }
        root.postDelayed(new Runnable() {
            public void run() {
                if (sPrewarmRootRef == null || sPrewarmRootRef.get() != root) return;
                // 7.1.0 的队列布局不保证还有 queue_main_content 这个 id（binding 里 RecyclerView
                // 是 hke.Z），所以改成：容器里出现 RecyclerView 且它挂上了 adapter 就算就绪。
                View rv = findRaw(root, "queue_main_content");
                if (rv == null) rv = findRecycler(root);
                if (rv != null) {
                    // adapter 可能还没挂上（AM 是在 onViewCreated 之后才 attach 数据），
                    // 之前死等 items>=0 会一直超时，然后把已经建好的 fragment 直接丢掉。
                    int items = adapterItemCount(rv);
                    if (true) {
                        sPrewarmRvRef = new java.lang.ref.WeakReference<View>(rv);
                        View clear = findRaw(root, "clear_button");
                        if (clear != null) sPrewarmClearRef = new java.lang.ref.WeakReference<View>(clear);
                        sPrewarmReady = true;
                        int rows = rv instanceof ViewGroup ? ((ViewGroup) rv).getChildCount() : 0;
                        AmLog.i(TAG, "prewarm: ready items=" + items + " adapter=" + hasAdapter(rv) + " rows=" + rows
                                + " rv=" + rv.getWidth() + "x" + rv.getHeight());
                        AmLog.i(TAG, "prewarm: types " + typeRuns(rv));
                        sQueueAnchor = findSectionPos(rv, "继续播放");
                        AmLog.i(TAG, "prewarm: labels " + textsOf(root, 30));
                        return;
                    }
                }
                if (tries >= 35) {
                    AmLog.i(TAG, "prewarm: timeout, no queue list tree=" + treeSummary(root));
                    sPrewarmFailed = true;
                    dropPrewarmFragment();
                    return;
                }
                waitPrewarmReady(root, tries + 1);
            }
        }, 100);
    }

    /** 销毁屏幕外的预热 fragment/容器。退出横屏时调用，避免下一次进入重复挂一份。 */
    private static void dropPrewarmFragment() {
        dropPrewarmFragment(2);
    }

    /**
     * 1.6.37：拆预热容器之前必须确认 fragment 真的从 FragmentManager 里删掉了。
     * 否则 FM 销毁时按容器 id 找视图 → No view found for id 0x3e → 直接崩。
     * 删不掉时宁可留着那个屏外容器，也不能让容器先没。
     */
    private static void dropPrewarmFragment(final int retry) {
        if (sPrewarmDropping) return;
        sPrewarmDropping = true;
        try {
            dropPrewarmFragment0(retry);
        } finally {
            sPrewarmDropping = false;
        }
    }

    /**
     * 1.6.55：拆除判据从「commit 的返回值」改成「FM 里还有没有这个 fragment」。
     * 旧实现有两个假阴性：
     *  1) commitTxNow 按名字找 commitNow，R8 改名后永远找不到 → 退回异步 commit；
     *  2) 异步 commit 下一帧才执行，同一帧查「视图还挂着」必然为 true → 判失败 →
     *     120ms 后重建事务，而这时 fragment 已经被删了，doAddOp(OP_REMOVE) 又抛异常 →
     *     再判失败…… 一路 retry=2/1/0 走完，引用全留着，日志看起来像「删不掉」。
     * 现在：事务只发一次（sPrewarmDropIssued），判成功只看 fragInList + 视图挂载。
     */
    private static void dropPrewarmFragment0(final int retry) {
        Object parent = sPrewarmParentRef == null ? null : sPrewarmParentRef.get();
        Object frag = sPrewarmFragRef == null ? null : sPrewarmFragRef.get();
        if (frag == null) {
            clearPrewarmRefs();
            return;
        }
        Object cfm = childFmOf(parent);
        boolean inFm = fragInList(cfm == null ? null : findFragmentList(cfm), frag);
        View fv = fragViewOf(frag);
        boolean attachedView = fv != null && fv.getParent() != null;

        if (!inFm && !attachedView) {
            AmLog.i(TAG, "prewarm: dropped frag=" + Integer.toHexString(System.identityHashCode(frag))
                    + " (fm=false view=false round=" + (2 - retry) + ")");
            clearPrewarmRefs();
            return;
        }
        if (!inFm) {
            // 已经不在 FM 里，只是视图还挂在离屏容器上 —— 自己摘，不用再碰 FM。
            try {
                if (fv.getParent() instanceof ViewGroup) ((ViewGroup) fv.getParent()).removeView(fv);
            } catch (Throwable ignore) {}
            AmLog.i(TAG, "prewarm: dropped frag=" + Integer.toHexString(System.identityHashCode(frag))
                    + " (fm=false view detached round=" + (2 - retry) + ")");
            clearPrewarmRefs();
            return;
        }
        if (retry > 0) {
            if (!sPrewarmDropIssued) sPrewarmDropIssued = issueRemoveTx(parent, frag);
            final android.os.Handler h = new android.os.Handler(Looper.getMainLooper());
            h.postDelayed(new Runnable() {
                public void run() { dropPrewarmFragment(retry - 1); }
            }, 120L);
            return;
        }
        // 兜底：轮到最后一轮它还在 FM 里。1.6.37 的教训是容器绝不能先拆（否则 AM 销毁时
        // 按容器 id 找视图 → No view found），但也不能就这么把 106 行列表原样留着。
        defusePrewarmFragment(frag, fv);
        AmLog.i(TAG, "prewarm: defused (still in fm) frag="
                + Integer.toHexString(System.identityHashCode(frag)) + " issued=" + sPrewarmDropIssued);
        sPrewarmFragRef = null;
        sPrewarmReady = false;
        sPrewarmUsed = false;
        sPrewarmDropIssued = false;
        // parent / root 引用故意保留：fragment 还在 FM 里，容器拆了会崩。
    }

    private static boolean fragInList(java.util.List<?> list, Object frag) {
        if (list == null || frag == null) return false;
        for (int i = 0; i < list.size(); i++) if (list.get(i) == frag) return true;
        return false;
    }

    /** 发一次 OP_REMOVE 事务。优先同步 commitNow（立刻生效），拿不到再异步 commit。 */
    private static boolean issueRemoveTx(Object parent, Object frag) {
        try {
            Object cfm = childFmOf(parent);
            if (cfm == null) {
                AmLog.i(TAG, "prewarm: drop - no childFragmentManager");
                return false;
            }
            Object tx = newBackStackRecord(cfm, null);
            if (tx == null) {
                AmLog.i(TAG, "prewarm: drop - no transaction class");
                return false;
            }
            Method op = null;
            for (Method m : allMethods(tx.getClass())) {
                Class<?>[] q = m.getParameterTypes();
                if (q.length != 4 || q[0] != Integer.TYPE) continue;
                if (!q[1].isAssignableFrom(frag.getClass())) continue;
                if (q[2] != String.class || q[3] != Integer.TYPE) continue;
                m.setAccessible(true);
                op = m;
                break;
            }
            if (op == null) {
                AmLog.i(TAG, "prewarm: drop - doAddOp(4) not found");
                return false;
            }
            op.invoke(tx, Integer.valueOf(0), frag, "amland_prewarm", Integer.valueOf(3)); // OP_REMOVE
            if (commitTxNow(tx)) {
                AmLog.i(TAG, "prewarm: remove tx committed now ops=" + txOps(tx));
                return true;
            }
            boolean async = commitTx(tx);
            AmLog.i(TAG, "prewarm: remove tx queued async=" + async + " ops=" + txOps(tx));
            return async;
        } catch (Throwable t) {
            AmLog.i(TAG, "prewarm: drop failed " + t.getClass().getSimpleName() + ": " + t.getMessage());
            return false;
        }
    }

    /**
     * 1.6.55：删不掉时的降级止血。重的东西全挂在 fragment.mView 那棵树下面
     * （RecyclerView + 适配器 + 106 行 item 视图 + 封面 ImageView），
     * 所以先把子视图清空、再把「值等于这棵根视图」的字段置 null，
     * 这样 FM 里只剩一个空壳，等它随 Activity 一起回收。全程按字段值定位，不认被 R8 抹掉的名字。
     */
    private static void defusePrewarmFragment(Object frag, View fv) {
        if (fv == null) return;
        try {
            if (fv instanceof ViewGroup) ((ViewGroup) fv).removeAllViews();
        } catch (Throwable ignore) {}
        int nulled = 0;
        for (Class<?> k = frag.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
            for (java.lang.reflect.Field f : k.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                if (!View.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    if (f.get(frag) == fv) {
                        f.set(frag, null);
                        nulled++;
                    }
                } catch (Throwable ignore) {}
            }
        }
        try {
            if (fv.getParent() instanceof ViewGroup) ((ViewGroup) fv.getParent()).removeView(fv);
        } catch (Throwable ignore) {}
        AmLog.i(TAG, "prewarm: defuse cleared kids + nulled fields=" + nulled);
    }

    private static void clearPrewarmRefs() {
        try {
            android.widget.FrameLayout root = sPrewarmRootRef == null ? null : sPrewarmRootRef.get();
            if (root != null && root.getParent() instanceof ViewGroup) {
                ((ViewGroup) root.getParent()).removeView(root);
            }
        } catch (Throwable ignore) {}
        sPrewarmRootRef = null;
        sPrewarmRvRef = null;
        sPrewarmClearRef = null;
        sPrewarmFragRef = null;
        sPrewarmParentRef = null;
        sPrewarmReady = false;
        sPrewarmUsed = false;
        sPrewarmDropIssued = false;
    }

    /** 预热根只在“屏幕外、alpha 0.01”时应该存在；队列关闭/挂载完成后必须 INVISIBLE，
     *  否则 AM 把左栏一挪，它就会从面板底下透出“历史记录/继续播放”和旧封面。 */
    private static void setPrewarmVisible(boolean visible) {
        try {
            android.widget.FrameLayout root =
                    sPrewarmRootRef == null ? null : sPrewarmRootRef.get();
            if (root != null) {
                int want = visible ? View.VISIBLE : View.INVISIBLE;
                if (root.getVisibility() != want) root.setVisibility(want);
            }
        } catch (Throwable ignore) {
        }
    }

    private static ViewGroup findSheetRL(View dec) {
        View sheet = findByIdName(dec, "player_sheet_container");
        if (sheet == null || !(sheet instanceof ViewGroup)) return null;
        ViewGroup sg = (ViewGroup) sheet;
        for (int i = 0; i < sg.getChildCount(); i++) {
            View c = sg.getChildAt(i);
            if (c.getWidth() < 2000 || c.getHeight() < 1000) continue;
            if (c instanceof android.widget.RelativeLayout) return (ViewGroup) c;
            if (c instanceof android.widget.FrameLayout
                    && c.getClass() == android.widget.FrameLayout.class) return (ViewGroup) c;
        }
        return null;
    }

    /** tick 里发现「队列面板真的出现了」（AM++ 那颗按钮点下去会走原生，队列列会插进左 host），
     *  就立刻抓走它搬到右列。不依赖我们自己的透明代理有没有吃到那一下。 */
    private static void autoCaptureQueue(Activity a) {
        try {
            if (a == null || !sIpqOn || sIpqPrewarmUsed || sIpqPrewarmWait) return;
            View dec = a.getWindow().getDecorView();
            if (dec == null) return;
            View rv = findByIdName(dec, "queue_main_content");
            if (rv == null) {
                long age = android.os.SystemClock.uptimeMillis() - sIpqOpenAt;
                if (age < 6000) {
                    // AM 的 QUEUE pane 还在异步创建，别把刚打开的 panel 当成"队列已消失"关掉
                    AmLog.i(TAG, "ipq: queue not ready yet, wait age=" + age);
                    return;
                }
                AmLog.i(TAG, "ipq: queue gone, auto close");
                closeIpq();
                return;
            }
            hideFloatButtons(dec);
            android.widget.LinearLayout col = sIpqCol == null ? null : sIpqCol.get();
            if (col == null) return;
            if (rv.getParent() != col) {
                if (rv.getParent() instanceof ViewGroup) {
                    ViewGroup op = (ViewGroup) rv.getParent();
                    sIpqRvParent = new java.lang.ref.WeakReference<ViewGroup>(op);
                    sIpqRvIdx = op.indexOfChild(rv);
                    sIpqRvLp = rv.getLayoutParams();
                    op.removeView(rv);
                }
                col.addView(rv, new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                ipqRemovePlaceholderWhenReady(col, rv, dec);
                hideFloatButtons(dec);
                AmLog.i(TAG, "ipq: rv re-attached");
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "autoCapture FAILED", t);
        }
    }


    // ===== iPad 做法：不搬控件，只把播放页宿主的宽度补到整屏 =====
    // AM 原生双栏（iPad）布局是按整屏宽度算的：左播放卡 + 右队列列。手机上宿主只有
    // 1287 宽，队列列因此被挤在中间。把宿主放宽到整屏，让 AM 自己的约束重排。
    private static java.lang.ref.WeakReference<View> sWHostRef;
    private static android.view.ViewGroup.LayoutParams sWHostLp;
    private static float sWHostTx;
    private static boolean sWide;
    private static float sMiniPlayerOrigA = -1f;

    /** 队列态把右列歌词整列藏掉，免得它从半透明面板底下透出来。 */
    private static java.lang.ref.WeakReference<View> sLyricsColRef;
    private static int sLyricsColVis = -1;

    private static void hideLyricsColumn(View dec, boolean hide) {
        try {
            if (hide) {
                View lyr = findByIdName(dec, "lyrics_main_content");
                if (lyr == null) return;
                View up = lyr;
                for (int i = 0; i < 4; i++) {
                    View p = up.getParent() instanceof View ? (View) up.getParent() : null;
                    if (p == null) break;
                    int[] w = inWin(p);
                    if (w[0] >= 1200 && p.getWidth() >= 1200) { up = p; break; }
                    up = p;
                }
                if (sLyricsColRef == null || sLyricsColRef.get() != up) {
                    sLyricsColRef = new java.lang.ref.WeakReference<View>(up);
                    sLyricsColVis = up.getVisibility();
                    up.setVisibility(View.INVISIBLE);
                    AmLog.i(TAG, "lyrics column hidden " + up.getClass().getSimpleName()
                            + " " + up.getWidth() + "x" + up.getHeight() + " was=" + sLyricsColVis);
                }
            } else {
                View up = sLyricsColRef == null ? null : sLyricsColRef.get();
                if (up != null && sLyricsColVis >= 0) up.setVisibility(sLyricsColVis);
                sLyricsColRef = null;
                sLyricsColVis = -1;
                AmLog.i(TAG, "lyrics column restored");
            }
        } catch (Throwable t) { AmLog.e(TAG, "hideLyrics FAILED", t); }
    }

    private static boolean sLpHooked;

    /** AM 每次 layout 都会把宿主的 LayoutParams 宽度改回 1287，光每 500ms 补一次会一直闪。
     *  这里直接把 View.setLayoutParams 挂上，轮到我们的宿主就强行改回整屏宽。 */
    private static void installLpHook() {
        if (sLpHooked) return;
        sLpHooked = true;
        try {
            java.lang.reflect.Method m = View.class.getDeclaredMethod("setLayoutParams",
                    android.view.ViewGroup.LayoutParams.class);
            m.setAccessible(true);
            io.github.uultrasound.amland.plugin.compat.XposedBridge.hookMethod(m,
                    new io.github.uultrasound.amland.plugin.compat.XC_MethodHook() {
                        protected void beforeHookedMethod(MethodHookParam p) {
                            try {
                                if (!sWide) return;
                                View host = sWHostRef == null ? null : sWHostRef.get();
                                if (host == null || p.thisObject != host) return;
                                android.view.ViewGroup.LayoutParams lp =
                                        (android.view.ViewGroup.LayoutParams) p.args[0];
                                if (lp == null) return;
                                View v = (View) p.thisObject;
                                int sw = v.getResources().getDisplayMetrics().widthPixels;
                                if (lp.width > 0 && lp.width < sw - 100) {
                                    lp.width = sw;
                                    AmLog.i(TAG, "lp hook: host width forced " + sw);
                                }
                            } catch (Throwable t) { }
                        }
                    });
            AmLog.i(TAG, "lp hook installed");
        } catch (Throwable t) {
            AmLog.e(TAG, "lp hook FAILED", t);
        }
    }

    private static void widenQueueHost2(Activity a, boolean wide) {
        try {
            if (a == null) { return; }
            View dec = a.getWindow().getDecorView();
            if (dec == null) { return; }
            View host = findByIdName(dec, "player_fragments_host");
            if (host == null) { return; }
            if (wide) {
                if (!sWide) {
                    sWHostRef = new java.lang.ref.WeakReference<View>(host);
                    sWHostLp = host.getLayoutParams();
                    sWHostTx = host.getTranslationX();
                    sWide = true;
                    AmLog.i(TAG, "widen: save host " + host.getWidth() + "x" + host.getHeight()
                            + " tx=" + sWHostTx + " lpW=" + (sWHostLp == null ? "null" : sWHostLp.width));
                }
                installLpHook();
                int sw = dec.getWidth();
                android.view.ViewGroup.LayoutParams lp = host.getLayoutParams();
                if (lp != null && sw > 0 && lp.width != sw) {
                    lp.width = sw;
                    host.setLayoutParams(lp);
                    AmLog.i(TAG, "widen: host width -> " + sw);
                }
                if (host.getTranslationX() != 0) host.setTranslationX(0);
                hideLyricsColumn(dec, true);
                View mp = findByIdName(dec, "mini_player");
                if (mp != null && mp.getAlpha() < 1f) {
                    if (sMiniPlayerOrigA < 0) sMiniPlayerOrigA = mp.getAlpha();
                    mp.setAlpha(1f);
                    AmLog.i(TAG, "widen: mini_player alpha 1 (children="
                            + (mp instanceof ViewGroup ? ((ViewGroup) mp).getChildCount() : -1) + ")");
                }
                hideFloatButtons(dec);
                ViewGroup p0 = host.getParent() instanceof ViewGroup ? (ViewGroup) host.getParent() : null;
                for (int i = 0; p0 != null && i < 3; i++) {
                    p0.setClipChildren(false);
                    p0.setClipToPadding(false);
                    p0 = p0.getParent() instanceof ViewGroup ? (ViewGroup) p0.getParent() : null;
                }
                host.requestLayout();
            } else {
                View h = sWHostRef == null ? null : sWHostRef.get();
                if (h != null && sWHostLp != null) {
                    h.setLayoutParams(sWHostLp);
                    h.setTranslationX(sWHostTx);
                    h.requestLayout();
                }
                hideLyricsColumn(dec, false);
                View mp2 = findByIdName(dec, "mini_player");
                if (mp2 != null && sMiniPlayerOrigA >= 0) { mp2.setAlpha(sMiniPlayerOrigA); sMiniPlayerOrigA = -1f; }
                sWide = false;
                sWHostRef = null;
                sWHostLp = null;
                AmLog.i(TAG, "widen: restored");
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "widen FAILED", t);
        }
    }

    /** 把队列列表从 AlphaGradientFrameLayout 摘出来挂到右列浮层：0,headerH 起，列宽 × 剩余高度。
     *  只有换父级行才会真正绘制；挂在浮层上坐标固定，不用每 tick 追位置。 */
    private static void liftQueueList(View overlay, View rv, int top, int colW, int colH) {
        try {
            if (rv == null || !(overlay instanceof ViewGroup)) return;
            ViewGroup ov = (ViewGroup) overlay;
            int wantH = colH - top;
            if (rv.getParent() == ov) {
                android.view.ViewGroup.LayoutParams lp0 = rv.getLayoutParams();
                if (lp0 instanceof android.widget.FrameLayout.LayoutParams) {
                    android.widget.FrameLayout.LayoutParams f0 =
                            (android.widget.FrameLayout.LayoutParams) lp0;
                    if (f0.width != colW || f0.height != wantH
                            || f0.leftMargin != 0 || f0.topMargin != top) {
                        f0.width = colW;
                        f0.height = wantH;
                        f0.leftMargin = 0;
                        f0.topMargin = top;
                        rv.requestLayout();
                    }
                }
                return;
            }
            Object cur = rv.getParent();
            if (!(cur instanceof ViewGroup)) return;
            ViewGroup old = (ViewGroup) cur;
            sQLiftParent = new java.lang.ref.WeakReference<View>(old);
            sQLiftIndex = old.indexOfChild(rv);
            sQLiftLp = rv.getLayoutParams();
            old.removeView(rv);
            boolean ok = addWithWindowRect(ov, rv, 0, top, colW, wantH);
            if (!ok) {
                int idx = Math.min(sQLiftIndex < 0 ? old.getChildCount() : sQLiftIndex,
                        old.getChildCount());
                if (sQLiftLp != null) old.addView(rv, idx, sQLiftLp);
                else old.addView(rv, idx);
                sQLiftParent = null;
                sQLiftIndex = -1;
                sQLiftLp = null;
                return;
            }
            sQLiftRv = new java.lang.ref.WeakReference<View>(rv);
            AmLog.i(TAG, "queue list lifted " + colW + "x" + wantH + " at 0," + top + " ok=" + ok);
        } catch (Throwable t) {
            AmLog.e(TAG, "liftQueueList FAILED", t);
        }
    }

    /** 分组表头（继续播放/清除）也搬进浮层，位置 0,0，宽度跟列一致。 */
    private static void liftQueueHeader(View overlay, View hdr, int colW) {
        try {
            if (hdr == null || !(overlay instanceof ViewGroup)) return;
            ViewGroup ov = (ViewGroup) overlay;
            int wantH = hdr.getHeight() > 0 ? hdr.getHeight() : 224;
            if (hdr.getParent() == ov) {
                android.view.ViewGroup.LayoutParams lp0 = hdr.getLayoutParams();
                if (lp0 instanceof android.widget.FrameLayout.LayoutParams) {
                    android.widget.FrameLayout.LayoutParams f0 =
                            (android.widget.FrameLayout.LayoutParams) lp0;
                    if (f0.width != colW || f0.height != wantH) {
                        f0.width = colW;
                        f0.height = wantH;
                        hdr.requestLayout();
                    }
                }
                return;
            }
            Object cur = hdr.getParent();
            if (!(cur instanceof ViewGroup)) return;
            ViewGroup old = (ViewGroup) cur;
            sQHdrParent = new java.lang.ref.WeakReference<View>(old);
            sQHdrIndex = old.indexOfChild(hdr);
            sQHdrLp = hdr.getLayoutParams();
            old.removeView(hdr);
            boolean ok = addWithWindowRect(ov, hdr, 0, 0, colW, wantH);
            if (!ok) {
                int idx = Math.min(sQHdrIndex < 0 ? old.getChildCount() : sQHdrIndex,
                        old.getChildCount());
                if (sQHdrLp != null) old.addView(hdr, idx, sQHdrLp);
                else old.addView(hdr, idx);
                sQHdrParent = null;
                sQHdrIndex = -1;
                sQHdrLp = null;
                return;
            }
            sQHdrRef = new java.lang.ref.WeakReference<View>(hdr);
            AmLog.i(TAG, "queue header lifted " + colW + "x" + wantH + " ok=" + ok);
        } catch (Throwable t) {
            AmLog.e(TAG, "liftQueueHeader FAILED", t);
        }
    }

    /** 离开队列时把浮层整块摘掉（列表/表头由调用方先搬回原父容器）。 */
    private static void removeQueueOverlay() {
        try {
            android.widget.FrameLayout ov =
                    sQOverlayRef == null ? null : (android.widget.FrameLayout) sQOverlayRef.get();
            if (ov != null) {
                Object p = ov.getParent();
                if (p instanceof ViewGroup) ((ViewGroup) p).removeView(ov);
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "removeQueueOverlay FAILED", t);
        }
        sQOverlayRef = null;
        sQOverlayLogged = false;
    }

    private static void unliftQueueList() {
        try {
            View rv = sQLiftRv == null ? null : sQLiftRv.get();
            View owner = sQLiftParent == null ? null : sQLiftParent.get();
            if (rv != null) {
                Object cur = rv.getParent();
                if (cur instanceof ViewGroup) ((ViewGroup) cur).removeView(rv);
                if (owner instanceof ViewGroup) {
                    ViewGroup o = (ViewGroup) owner;
                    int idx = sQLiftIndex < 0 ? o.getChildCount() : sQLiftIndex;
                    idx = Math.min(idx, o.getChildCount());
                    if (sQLiftLp != null) o.addView(rv, idx, sQLiftLp);
                    else o.addView(rv, idx);
                    o.requestLayout();
                    rv.requestLayout();
                    rv.invalidate();
                    AmLog.i(TAG, "queue list restored to " + o.getClass().getSimpleName()
                            + " idx=" + idx + " lp=" + (sQLiftLp == null ? "null"
                            : (sQLiftLp.width + "x" + sQLiftLp.height)));
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "unliftQueueList FAILED", t);
        }
        sQLiftRv = null;
        sQLiftParent = null;
        sQLiftIndex = -1;
        sQLiftLp = null;
    }

    private static void unliftQueueHeader() {
        try {
            View hdr = sQHdrRef == null ? null : sQHdrRef.get();
            View owner = sQHdrParent == null ? null : sQHdrParent.get();
            if (hdr != null) {
                Object cur = hdr.getParent();
                if (cur instanceof ViewGroup) ((ViewGroup) cur).removeView(hdr);
                if (owner instanceof ViewGroup) {
                    ViewGroup o = (ViewGroup) owner;
                    int idx = sQHdrIndex < 0 ? o.getChildCount() : sQHdrIndex;
                    idx = Math.min(idx, o.getChildCount());
                    if (sQHdrLp != null) o.addView(hdr, idx, sQHdrLp);
                    else o.addView(hdr, idx);
                    o.requestLayout();
                    hdr.requestLayout();
                    hdr.invalidate();
                    AmLog.i(TAG, "queue header restored to " + o.getClass().getSimpleName()
                            + " idx=" + idx + " lp=" + (sQHdrLp == null ? "null"
                            : (sQHdrLp.width + "x" + sQHdrLp.height)));
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "unliftQueueHeader FAILED", t);
        }
        sQHdrRef = null;
        sQHdrParent = null;
        sQHdrIndex = -1;
        sQHdrLp = null;
    }

    /** 按容器类型挑对 LayoutParams 再按窗口坐标摆 —— 挂错 LP 类型会在 layout 时崩。 */
    private static boolean addWithWindowRect(ViewGroup c, View child, int x, int y, int w, int h) {
        try {
            android.view.ViewGroup.LayoutParams lp;
            if (c instanceof android.widget.FrameLayout) {
                android.widget.FrameLayout.LayoutParams fl =
                        new android.widget.FrameLayout.LayoutParams(w, h);
                fl.leftMargin = x;
                fl.topMargin = y;
                lp = fl;
            } else if (c instanceof android.widget.RelativeLayout) {
                android.widget.RelativeLayout.LayoutParams rl =
                        new android.widget.RelativeLayout.LayoutParams(w, h);
                rl.leftMargin = x;
                rl.topMargin = y;
                lp = rl;
            } else {
                AmLog.i(TAG, "no LP for " + c.getClass().getSimpleName());
                return false;
            }
            c.addView(child, lp);
            return true;
        } catch (Throwable t) {
            AmLog.e(TAG, "addWithWindowRect FAILED", t);
            return false;
        }
    }

    private static void killGradientMasks(View g) {
        try {
            java.lang.reflect.Field[] fs = g.getClass().getDeclaredFields();
            int n = 0;
            for (java.lang.reflect.Field f : fs) {
                if (f.getType() == Boolean.TYPE) {
                    f.setAccessible(true);
                    if (f.getBoolean(g)) {
                        f.setBoolean(g, false);
                        n++;
                    }
                }
            }
            if (n > 0) {
                g.invalidate();
                if (!sQMaskKilled) {
                    sQMaskKilled = true;
                    AmLog.i(TAG, "queue gradient masks off (" + n + ")");
                }
            }
        } catch (Throwable t) {
            if (!sQMaskKilled) {
                sQMaskKilled = true;
                AmLog.e(TAG, "killGradientMasks FAILED", t);
            }
        }
    }

    private static String readSuppressed(View rv) {
        try {
            java.lang.reflect.Method m = rv.getClass().getMethod("isLayoutSuppressed");
            return String.valueOf(m.invoke(rv));
        } catch (Throwable t) {
            return "?";
        }
    }

    /** 打一行列表状态：行数、适配器、布局管理器、是否被抑制布局、粘性头数量。 */
    private static void logQueueList(String tag, View panel) {
        try {
            View rv = findInside(panel, "queue_main_content");
            if (rv == null) {
                AmLog.i(TAG, "queue list[" + tag + "]: no rv");
                return;
            }
            Object ad = XposedHelpers.callMethod(rv, "getAdapter");
            Object lm = XposedHelpers.callMethod(rv, "getLayoutManager");
            View sticky = findInside(panel, "sticky_header_container");
            StringBuilder sb = new StringBuilder("queue list[" + tag + "]: rv=")
                    .append(rv.getWidth()).append('x').append(rv.getHeight())
                    .append(" rows=").append(((ViewGroup) rv).getChildCount())
                    .append(" ad=").append(ad == null ? "null" : ad.getClass().getName())
                    .append(" lm=").append(lm == null ? "null" : lm.getClass().getName())
                    .append(" sup=").append(readSuppressed(rv))
                    .append(" stickyChildren=").append(sticky instanceof ViewGroup
                    ? ((ViewGroup) sticky).getChildCount() : -1);
            if (ad != null) {
                java.lang.reflect.Field[] fs = ad.getClass().getDeclaredFields();
                for (java.lang.reflect.Field f : fs) {
                    try {
                        f.setAccessible(true);
                        Object o = f.get(ad);
                        if (o instanceof java.util.Collection) {
                            sb.append(" ").append(f.getName()).append(".size=")
                                    .append(((java.util.Collection) o).size());
                        }
                    } catch (Throwable t) {
                    }
                }
            }
            AmLog.i(TAG, sb.toString());
        } catch (Throwable t) {
            AmLog.e(TAG, "logQueueList FAILED", t);
        }
    }

    private static void dumpDock(final View panel) {
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        sHandler.postDelayed(new Runnable() {
            public void run() {
                try {
                    sDumpCount = 0;
                    AmLog.i(TAG, "=== dock dump start ===");
                    dumpView(panel, 0);
                    View host = id(sActivity, "player_fragments_host");
                    if (host instanceof ViewGroup) {
                        ViewGroup h = (ViewGroup) host;
                        for (int i = 0; i < h.getChildCount(); i++) {
                            View c = h.getChildAt(i);
                            AmLog.i(TAG, "hostChild[" + i + "] " + c.getClass().getSimpleName()
                                    + " " + nameOf(c) + " " + c.getWidth() + "x" + c.getHeight());
                        }
                    }
                    View rv = findInside(panel, "queue_main_content");
                    if (rv != null) {
                        Object lm = XposedHelpers.callMethod(rv, "getLayoutManager");
                        Object ad = XposedHelpers.callMethod(rv, "getAdapter");
                        AmLog.i(TAG, "rv lm=" + (lm == null ? "null" : lm.getClass().getName())
                                + " adapter=" + (ad == null ? "null" : ad.getClass().getName())
                                + " children=" + ((ViewGroup) rv).getChildCount());
                        if (ad != null) {
                            java.lang.reflect.Method[] ms = ad.getClass().getMethods();
                            for (java.lang.reflect.Method m : ms) {
                                if (m.getParameterTypes().length == 0 && m.getReturnType() == Integer.TYPE
                                        && m.getName().toLowerCase().contains("count")) {
                                    try {
                                        AmLog.i(TAG, "adapter." + m.getName() + "=" + m.invoke(ad));
                                    } catch (Throwable t) {
                                    }
                                }
                            }
                        }
                        // 行数为 0 时做非破坏性恢复：解除布局抑制 + 请求重新布局
                        if (ad != null && ((ViewGroup) rv).getChildCount() == 0) {
                            try {
                                java.lang.reflect.Method sup = null;
                                java.lang.reflect.Method[] rms = rv.getClass().getMethods();
                                for (java.lang.reflect.Method m : rms) {
                                    if (m.getName().equals("suppressLayout")
                                            && m.getParameterTypes().length == 1) {
                                        sup = m;
                                        break;
                                    }
                                }
                                if (sup != null) sup.invoke(rv, new Object[]{Boolean.FALSE});
                                rv.requestLayout();
                                AmLog.i(TAG, "rv relayout requested, suppressed=" + readSuppressed(rv));
                            } catch (Throwable t) {
                                AmLog.e(TAG, "rv relayout FAILED", t);
                            }
                        }
                    }
                    AmLog.i(TAG, "=== dock dump end ===");
                } catch (Throwable t) {
                    AmLog.e(TAG, "dumpDock FAILED", t);
                }
            }
        }, 900L);
    }

    private static void logQueueDock(final View panel, final View rv) {
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        sHandler.postDelayed(new Runnable() {
            public void run() {
                try {
                    View host = id(sActivity, "player_fragments_host");
                    StringBuilder sb = new StringBuilder("queue dock check:");
                    sb.append(" host=").append(host == null ? "null" : host.getWidth() + "x" + host.getHeight());
                    if (panel != null) {
                        int[] pl = inWin(panel);
                        sb.append(" | panel=[").append(pl[0]).append(',').append(pl[1]).append("][")
                                .append(panel.getWidth()).append('x').append(panel.getHeight()).append(']')
                                .append(" vis=").append(panel.getVisibility())
                                .append(" a=").append(panel.getAlpha())
                                .append(" ta=").append(panel.getTransitionAlpha())
                                .append(" parent=").append(panel.getParent() == null ? "null"
                                : panel.getParent().getClass().getSimpleName());
                        Object par = panel.getParent();
                        if (par instanceof View) {
                            View pv = (View) par;
                            sb.append(" parVis=").append(pv.getVisibility())
                                    .append(" parA=").append(pv.getAlpha());
                        }
                    }
                    if (rv != null) {
                        int[] rl = inWin(rv);
                        sb.append(" | rv=[").append(rl[0]).append(',').append(rl[1]).append("][")
                                .append(rv.getWidth()).append('x').append(rv.getHeight()).append(']')
                                .append(" a=").append(rv.getAlpha())
                                .append(" ta=").append(rv.getTransitionAlpha());
                        if (rv instanceof ViewGroup) {
                            ViewGroup g = (ViewGroup) rv;
                            sb.append(" rows=").append(g.getChildCount());
                            if (g.getChildCount() > 0) {
                                View r0 = g.getChildAt(0);
                                sb.append(" row0=").append(r0.getWidth()).append('x').append(r0.getHeight())
                                        .append("@").append((int) r0.getAlpha());
                            }
                        }
                        try {
                            Object ad = XposedHelpers.callMethod(rv, "getAdapter");
                            if (ad != null) sb.append(" items=").append(XposedHelpers.callMethod(ad, "getItemCount"));
                        } catch (Throwable t) {
                        }
                        Object par = rv.getParent();
                        if (par instanceof View) {
                            View pv = (View) par;
                            int[] gl = inWin(pv);
                            sb.append(" | holder=").append(pv.getClass().getSimpleName())
                                    .append("[").append(pv.getWidth()).append('x').append(pv.getHeight()).append(']')
                                    .append(" a=").append(pv.getAlpha())
                                    .append(" layer=").append(pv.getLayerType())
                                    .append(" padB=").append(pv.getPaddingBottom())
                                    .append(" clipPad=").append(pv instanceof ViewGroup
                                    ? ((ViewGroup) pv).getClipToPadding() : false);
                            java.lang.reflect.Field[] fs = pv.getClass().getDeclaredFields();
                            int paintCount = 0;
                            for (java.lang.reflect.Field f : fs) {
                                if (f.getType() == android.graphics.Paint.class) {
                                    paintCount++;
                                    try {
                                        f.setAccessible(true);
                                        Object o = f.get(pv);
                                        if (o instanceof android.graphics.Paint) {
                                            sb.append(" paint[").append(f.getName()).append("].a=")
                                                    .append(((android.graphics.Paint) o).getAlpha());
                                        }
                                    } catch (Throwable t) {
                                    }
                                }
                            }
                            sb.append(" paints=").append(paintCount);
                            ViewGroup.LayoutParams plp = pv.getLayoutParams();
                            sb.append(" holderLp=").append(plp.width).append('x').append(plp.height);
                        }
                    }
                    View lyrics = id(sActivity, "lyrics_main_content");
                    if (lyrics != null) {
                        StringBuilder chain = new StringBuilder();
                        View v = lyrics;
                        for (int k = 0; k < 8 && v != null; k++) {
                            chain.append(k == 0 ? "" : "<-").append(v.getClass().getSimpleName());
                            sb.append("");
                            ViewParent p = v.getParent();
                            if (!(p instanceof View)) break;
                            v = (View) p;
                        }
                        sb.append(" | lyricsVis=").append(lyrics.getVisibility())
                                .append(" chain=").append(chain);
                    }
                    AmLog.i(TAG, sb.toString());
                } catch (Throwable t) {
                    AmLog.e(TAG, "logQueueDock FAILED", t);
                }
            }
        }, 500L);
    }

    private static void logArt(Activity a, String tag) {
        try {
            View ac = id(a, "artwork_container");
            View ai = id(a, "artwork_image");
            View fpi = id(a, "fullplayerSongImage");
            android.graphics.drawable.Drawable d = null;
            if (ai instanceof android.widget.ImageView) d = ((android.widget.ImageView) ai).getDrawable();
            AmLog.i(TAG, "art[" + tag + "] ac vis=" + (ac == null ? -1 : ac.getVisibility())
                    + " a=" + (ac == null ? -1 : ac.getAlpha())
                    + " ta=" + (ac == null ? -1 : ac.getTransitionAlpha())
                    + " ai vis=" + (ai == null ? -1 : ai.getVisibility())
                    + " a=" + (ai == null ? -1 : ai.getAlpha())
                    + " ta=" + (ai == null ? -1 : ai.getTransitionAlpha())
                    + " drawable=" + (d == null ? "null" : d.getClass().getSimpleName()
                    + " " + d.getIntrinsicWidth() + "x" + d.getIntrinsicHeight())
                    + " fpi vis=" + (fpi == null ? -1 : fpi.getVisibility())
                    + " a=" + (fpi == null ? -1 : fpi.getAlpha()));
        } catch (Throwable t) {
            AmLog.e(TAG, "logArt FAILED", t);
        }
    }

    /** 队列态 AM 会把封面做“共享元素”转场搬去队列顶部的小图里，
     *  这里每 tick 拉回 1:1（含 transitionAlpha，共享元素用的是它）。 */
    private static void resetArtwork(Activity a, String name) {
        try {
            View v = id(a, name);
            if (v == null) return;
            if (v.getVisibility() != View.VISIBLE) v.setVisibility(View.VISIBLE);
            if (v.getAlpha() < 1f) v.setAlpha(1f);
            if (v.getTransitionAlpha() < 1f) v.setTransitionAlpha(1f);
            if (v.getScaleX() < 0.99f) v.setScaleX(1f);
            if (v.getScaleY() < 0.99f) v.setScaleY(1f);
            if (v.getClipBounds() != null) v.setClipBounds(null);
            if (v instanceof android.view.ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                if (g.getChildCount() > 0) {
                    View c0 = g.getChildAt(0);
                    if (c0.getAlpha() < 1f) c0.setAlpha(1f);
                    if (c0.getTransitionAlpha() < 1f) c0.setTransitionAlpha(1f);
                }
            }
        } catch (Throwable t) {
        }
    }

    private static View findInside(View root, String name) {
        if (root == null) return null;
        if (name.equals(nameOf(root))) return root;
        if (!(root instanceof ViewGroup)) return null;
        ViewGroup g = (ViewGroup) root;
        for (int i = 0; i < g.getChildCount(); i++) {
            View f = findInside(g.getChildAt(i), name);
            if (f != null) return f;
        }
        return null;
    }

    private static View findRv(Activity a) {
        View panel = sQPanelRef == null ? null : sQPanelRef.get();
        if (panel == null) {
            View host = id(a, "player_fragments_host");
            if (!(host instanceof ViewGroup)) return null;
            panel = childContaining((ViewGroup) host, "queue_main_content");
        }
        return findInside(panel, "queue_main_content");
    }

    /** 关掉队列 / 退出播放页时把面板、隐藏部件、歌词列、左栏全部还原。 */
    private static void restoreQueuePanel() {
        if (sIpqOn || sIpqOv != null) closeIpq();
        // 没进过队列就别做任何事 —— 否则每 500ms 走一遍全量还原，白白重刷按钮
        if (!sQApplied && sQOverlayRef == null && sQBtnVis[0] < 0
                && sQHostRef == null
                && sQLiftRv == null && sQHdrRef == null) return;
        try {
            restoreFloatButtons();
            restoreQueueHost();
            View hist = sQHistRef == null ? null : sQHistRef.get();
            if (hist != null && sQHistVis >= 0) hist.setVisibility(sQHistVis);
            sQHistRef = null;
            sQHistVis = View.VISIBLE;
            View panel = sQPanelRef == null ? null : sQPanelRef.get();
            if (panel != null) {
                panel.setTranslationX(0f);
                panel.setTranslationY(0f);
                if (sQOrigW != Integer.MIN_VALUE) {
                    ViewGroup.LayoutParams lp = panel.getLayoutParams();
                    if (lp instanceof ViewGroup.MarginLayoutParams) {
                        ((ViewGroup.MarginLayoutParams) lp)
                                .setMargins(sQOrigMl, sQOrigMt, sQOrigMr, sQOrigMb);
                    }
                    lp.width = sQOrigW;
                    lp.height = sQOrigH;
                    panel.setLayoutParams(lp);
                }
            }
            for (int i = 0; i < sQHideRefs.length; i++) {
                View hv = sQHideRefs[i] == null ? null : sQHideRefs[i].get();
                if (hv != null && sQHideVis[i] >= 0) hv.setVisibility(sQHideVis[i]);
                sQHideRefs[i] = null;
                sQHideVis[i] = -1;
            }
            if (sQRvPad != null) {
                View rv = sQRvRef == null ? null : sQRvRef.get();
                if (rv != null) rv.setPadding(sQRvPad[0], sQRvPad[1], sQRvPad[2], sQRvPad[3]);
            }
            sQRvPad = null;
            sQRvRef = null;
            View rightCol = sQRightColRef == null ? null : sQRightColRef.get();
            if (rightCol != null) rightCol.setVisibility(sQRightColOrigVis);
            sQRightColRef = null;
            View lyr = sQLyricsRef == null ? null : sQLyricsRef.get();
            if (lyr != null) lyr.setVisibility(sQLyricsOrigVis);
            sQLyricsRef = null;
            View lyrCol = sQLyricsColRef == null ? null : sQLyricsColRef.get();
            if (lyrCol != null && sQLyricsColVis >= 0) lyrCol.setVisibility(sQLyricsColVis);
            sQLyricsColRef = null;
            sQLyricsColVis = -1;
            // 浮动按钮现在不用手动隐藏了：右列被我们自己的浮层整块盖住，行就画在它们上面。
            // 之前那套 INVISIBLE/还原在多次进出队列后会互相覆盖，把按钮永久藏掉（点不动）。
            restoreQueueFloatButtons();
            removeQueueOverlay();
            unliftQueueList();
            unliftQueueHeader();
            repairFloatButtons(sActivity == null ? null : sActivity.getWindow().getDecorView());
            sQTouchHost = null;
            View pc = sQPcRef == null ? null : sQPcRef.get();
            if (pc != null) {
                pc.setTranslationY(sQPcTy);
                if (sQPcVis >= 0) pc.setVisibility(sQPcVis);
            }
            sQPcRef = null;
            sQPcVis = -1;
            if (sQApplied) AmLog.i(TAG, "queue panel restored");
            sQApplied = false;
            sQPanelRef = null;
            sQOrigW = Integer.MIN_VALUE;
            sQOrigH = Integer.MIN_VALUE;
        } catch (Throwable t) {
            AmLog.e(TAG, "restoreQueuePanel FAILED", t);
        }
    }

    /** 现场调试命令：cmd = vis:id:0|4|8 / alpha:id:0.5 / bg:id:null / click:id / tree:id / chain:id */
    private static void dbgCmd(String cmd) {
        try {
            if (cmd == null) return;
            String[] a = cmd.split(":");
            View root = sActivity == null ? null : sActivity.getWindow().getDecorView();
            if (root == null) { AmLog.i(TAG, "dbg: no decor"); return; }
            if (a[0].equals("chain")) {
                View v = findByIdName(root, a[1]);
                if (v == null) { AmLog.i(TAG, "dbg chain: not found " + a[1]); return; }
                StringBuilder sb = new StringBuilder("chain of " + a[1] + ":");
                View cur = v;
                for (int i = 0; i < 14 && cur != null; i++) {
                    ViewGroup.LayoutParams lp = cur.getLayoutParams();
                    sb.append(" <- {").append(cur.getClass().getSimpleName())
                            .append(" id=").append(idName(cur))
                            .append(" ").append(cur.getWidth()).append("x").append(cur.getHeight())
                            .append(" at(").append(cur.getLeft()).append(",").append(cur.getTop()).append(")")
                            .append(" a=").append(cur.getAlpha())
                            .append(" v=").append(cur.getVisibility());
                    if (cur instanceof ViewGroup) {
                        ViewGroup g = (ViewGroup) cur;
                        sb.append(" clip=").append(g.getClipChildren())
                          .append(" clipPad=").append(g.getClipToPadding())
                          .append(" n=").append(g.getChildCount());
                    }
                    sb.append("}");
                    ViewParent p = cur.getParent();
                    cur = (p instanceof View) ? (View) p : null;
                }
                AmLog.i(TAG, sb.toString());
                return;
            }
            if (a[0].equals("tree")) {
                View v = findByIdName(root, a[1]);
                if (v == null) { AmLog.i(TAG, "dbg tree: not found " + a[1]); return; }
                dumpView(v, 0);
                return;
            }
            if (a[0].equals("vis")) {
                View v = findByIdName(root, a[1]);
                if (v == null) { AmLog.i(TAG, "dbg vis: not found " + a[1]); return; }
                v.setVisibility(Integer.parseInt(a[2]));
                v.invalidate();
                AmLog.i(TAG, "dbg vis " + a[1] + " -> " + a[2] + " (" + v.getWidth() + "x" + v.getHeight() + ")");
                return;
            }
            if (a[0].equals("alpha")) {
                View v = findByIdName(root, a[1]);
                if (v == null) { AmLog.i(TAG, "dbg alpha: not found " + a[1]); return; }
                v.setAlpha(Float.parseFloat(a[2]));
                v.invalidate();
                AmLog.i(TAG, "dbg alpha " + a[1] + " -> " + a[2]);
                return;
            }
            if (a[0].equals("bg")) {
                View v = findByIdName(root, a[1]);
                if (v == null) { AmLog.i(TAG, "dbg bg: not found " + a[1]); return; }
                v.setBackground(null);
                v.invalidate();
                AmLog.i(TAG, "dbg bg " + a[1] + " cleared");
                return;
            }
            if (a[0].equals("click")) {
                View v = findByIdName(root, a[1]);
                if (v == null) { AmLog.i(TAG, "dbg click: not found " + a[1]); return; }
                v.performClick();
                AmLog.i(TAG, "dbg click " + a[1] + " ok");
                return;
            }
            if (a[0].equals("clear")) {
                AmLog.i(TAG, "dbg clear requested");
                ipqClearQueue(sActivity);
                return;
            }
            if (a[0].equals("fade0")) {
                View rv = findByIdName(root, "queue_main_content");
                if (rv == null) { AmLog.i(TAG, "dbg fade0: no rv"); return; }
                Object h0 = rv.getParent();
                if (!(h0 instanceof View)) { AmLog.i(TAG, "dbg fade0: no holder"); return; }
                zeroGradientFade((View) h0);
                killGradientMasks((View) h0);
                AmLog.i(TAG, "dbg fade0 on " + ((View) h0).getClass().getSimpleName()
                        + " " + ((View) h0).getWidth() + "x" + ((View) h0).getHeight());
                return;
            }
            if (a[0].equals("probe")) {
                View rv = findByIdName(root, "queue_main_content");
                if (rv == null) { AmLog.i(TAG, "dbg probe: no rv"); return; }
                Object ho = rv.getParent();
                if (!(ho instanceof View)) { AmLog.i(TAG, "dbg probe: no holder"); return; }
                View h = (View) ho;
                StringBuilder sb = new StringBuilder("probe rv@" + System.identityHashCode(rv)
                        + " " + rv.getWidth() + "x" + rv.getHeight()
                        + " a=" + rv.getAlpha() + " v=" + rv.getVisibility()
                        + " hw=" + rv.isHardwareAccelerated()
                        + " layer=" + rv.getLayerType()
                        + " kids=" + ((ViewGroup) rv).getChildCount()
                        + " holder=" + h.getClass().getSimpleName() + "@" + System.identityHashCode(h)
                        + " " + h.getWidth() + "x" + h.getHeight()
                        + " ha=" + h.getAlpha());
                for (java.lang.reflect.Field f : h.getClass().getDeclaredFields()) {
                    if (f.getType() == Boolean.TYPE) {
                        f.setAccessible(true);
                        sb.append(" ").append(f.getName()).append("=").append(f.getBoolean(h));
                    }
                }
                if (((ViewGroup) rv).getChildCount() > 0) {
                    View k0 = ((ViewGroup) rv).getChildAt(0);
                    android.graphics.Rect r0 = new android.graphics.Rect();
                    k0.getDrawingRect(r0);
                    sb.append(" | kid0=").append(k0.getClass().getSimpleName())
                            .append(" a=").append(k0.getAlpha())
                            .append(" tA=").append(k0.getTransitionAlpha())
                            .append(" v=").append(k0.getVisibility())
                            .append(" y=").append(k0.getTop()).append("..").append(k0.getBottom())
                            .append(" rect=").append(r0.toShortString());
                }
                AmLog.i(TAG, sb.toString());
                return;
            }
            if (a[0].equals("lift")) {
                View rvOld = sQLiftRv == null ? null : sQLiftRv.get();
                if (rvOld != null) {
                    View lp0 = sQLiftParent == null ? null : sQLiftParent.get();
                    if (lp0 instanceof ViewGroup) {
                        Object p0 = rvOld.getParent();
                        if (p0 instanceof ViewGroup) ((ViewGroup) p0).removeView(rvOld);
                        ((ViewGroup) lp0).addView(rvOld,
                                Math.min(sQLiftIndex, ((ViewGroup) lp0).getChildCount()));
                    }
                    sQLiftRv = null;
                    AmLog.i(TAG, "dbg lift off");
                    return;
                }
                View rv = findByIdName(root, "queue_main_content");
                View panel = findByIdName(root, "container");
                if (rv == null || panel == null) {
                    AmLog.i(TAG, "dbg lift: missing rv/panel");
                    return;
                }
                android.widget.FrameLayout ov = ensureQueueOverlay(sActivity, panel);
                if (ov == null) {
                    AmLog.i(TAG, "dbg lift: no overlay");
                    return;
                }
                int colW = panel.getWidth();
                int colH = panel.getHeight();
                View hdr = findByIdName(root, "sticky_header_clip_container");
                int hdrH = hdr != null && hdr.getHeight() > 0 ? hdr.getHeight() : 224;
                liftQueueHeader(ov, hdr, colW);
                liftQueueList(ov, rv, hdrH, colW, colH);
                AmLog.i(TAG, "dbg lift -> overlay " + colW + "x" + colH + " hdr=" + hdrH);
                return;
            }
            if (a[0].equals("widenq")) {
                AmLog.i(TAG, "dbg widenq act=" + (sActivity != null));
                widenQueueHost2(sActivity, true);
                return;
            }
            if (a[0].equals("unwidenq")) {
                widenQueueHost2(sActivity, false);
                return;
            }
            if (a[0].equals("v3")) {
                sQueueOpen = true;
                AmLog.i(TAG, "dbg v3");
                v3Start();
                return;
            }
            if (a[0].equals("v3drop")) {
                sQueueOpen = false;
                v3Drop();
                return;
            }
            if (a[0].equals("dockoff")) { sDockEnabled = false; AmLog.i(TAG, "dbg dock off"); return; }
            if (a[0].equals("dockon")) { sDockEnabled = true; AmLog.i(TAG, "dbg dock on"); return; }
            if (a[0].equals("dump")) { dumpDecor("dbg"); return; }
            if (a[0].equals("btninfo")) { btnInfo(root); return; }
            if (a[0].equals("ownq")) {
                sForceQ = !sForceQ;
                Activity act = sActivity;
                AmLog.i(TAG, "dbg ownq -> " + sForceQ + " act=" + (act != null)
                        + " dock=" + sDockEnabled);
                if (!sForceQ) restoreQueuePanel();
                else if (act != null) queueTweak(act);
                return;
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "dbgCmd FAILED " + cmd, t);
        }
    }

    /** 把右下角那两颗按钮的真实身份挖出来：id、监听器实现类、parent 链、enabled/clickable。 */
    private static void btnInfo(View root) {
        java.util.ArrayList<View> hits = new java.util.ArrayList<View>();
        collectButtonsRaw(root, hits);
        for (View v : hits) {
            StringBuilder sb = new StringBuilder("btn: id=" + idName(v)
                    + " @" + inWin(v)[0] + "," + inWin(v)[1]
                    + " " + v.getWidth() + "x" + v.getHeight()
                    + " enabled=" + v.isEnabled() + " clickable=" + v.isClickable()
                    + " focusable=" + v.isFocusable()
                    + " desc=" + v.getContentDescription());
            String chain = "";
            Object p = v.getParent();
            int guard = 0;
            while (p instanceof View && guard++ < 8) {
                View pv = (View) p;
                chain += " <- " + pv.getClass().getSimpleName()
                        + "[" + idName(pv) + "]";
                p = pv.getParent();
            }
            sb.append(" chain=").append(chain);
            try {
                java.lang.reflect.Field f = View.class.getDeclaredField("mListenerInfo");
                f.setAccessible(true);
                Object li = f.get(v);
                if (li != null) {
                    for (String n : new String[]{"mOnClickListener", "mOnTouchListener",
                            "mOnLongClickListener"}) {
                        try {
                            java.lang.reflect.Field g = li.getClass().getDeclaredField(n);
                            g.setAccessible(true);
                            Object o = g.get(li);
                            sb.append(" ").append(n).append("=")
                                    .append(o == null ? "null" : o.getClass().getName());
                            if (o != null) {
                                StringBuilder fs = new StringBuilder("(");
                                for (java.lang.reflect.Field ff : o.getClass().getDeclaredFields()) {
                                    try {
                                        ff.setAccessible(true);
                                        fs.append(ff.getName()).append("=")
                                                .append(ff.get(o)).append(",");
                                    } catch (Throwable t2) {
                                    }
                                }
                                sb.append(fs).append(")");
                            }
                        } catch (Throwable t3) {
                            sb.append(" ").append(n).append("=<err " + t3 + ">");
                        }
                    }
                }
            } catch (Throwable t) {
                sb.append(" listener=err " + t);
            }
            AmLog.i(TAG, sb.toString());
        }
        if (hits.isEmpty()) AmLog.i(TAG, "btn: none found");
    }

    /** 调 AM++ 自己的双栏面板切换（它内部就是这么切 SONG/QUEUE 的），绕开那颗转发按钮。 */
    private static boolean amppSelectPane(String paneName) {
        return amppSelectPane(paneName,
                "QUEUE".equals(paneName) ? Boolean.FALSE : Boolean.TRUE);
    }

    /** 只切 pane，不动用户当前歌词展开状态。 */
    private static boolean amppSelectPaneKeepLyrics(String paneName) {
        return amppSelectPane(paneName, null);
    }

    /** lyricsExpanded 传 null 表示保留当前值；传 false/true 才强制改。 */
    private static boolean amppSelectPane(String paneName, Boolean lyricsExpanded) {
        return amppSelectPane(paneName, lyricsExpanded, false);
    }

    /** forceBusy=true 才允许清掉 PlayerMainFragment 的 j/k 过渡守卫。
     *  关闭路径第一次/300ms 不硬闯：过渡还在跑时硬闯会叠出第二套封面。900ms 兜底才强清。 */
    private static boolean amppSelectPane(String paneName, Boolean lyricsExpanded, boolean forceBusy) {
        try {
            Class<?> c = Class.forName(
                    "dev.amenhancer.module.hook.FragmentTabletDualPaneCoordinator");
            Object inst = c.getField("INSTANCE").get(null);
            java.lang.reflect.Field sf = c.getDeclaredField("sessions");
            sf.setAccessible(true);
            Object map = sf.get(inst);
            if (!(map instanceof java.util.Map)) return false;
            java.util.Map<?, ?> sessions = (java.util.Map<?, ?>) map;
            Object fallback = null;
            for (Object session : sessions.values()) {
                if (session == null) continue;
                if (fallback == null) fallback = session;
                if (!sessionAttached(session)) {
                    AmLog.i(TAG, "ampp select " + paneName + " skip detached session");
                    continue;
                }
                if (amppSelectPaneOnSession(session, paneName, lyricsExpanded, forceBusy)) {
                    AmLog.i(TAG, "ampp select " + paneName + " on attached session");
                    return true;
                }
            }
            if (fallback != null) {
                AmLog.i(TAG, "ampp select " + paneName + " fallback first session");
                return amppSelectPaneOnSession(fallback, paneName, lyricsExpanded, forceBusy);
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ampp select pane FAILED " + paneName, t);
        }
        return false;
    }

    /** 只对指定 session 调一次 selectPane；map 里可能有已 detach 的旧 session，
     *  之前无条件取第一个，会出现「日志 ok 但界面没切」的情况。 */
    private static boolean amppSelectPaneOnSession(Object session, String paneName,
                                                   Boolean lyricsExpanded, boolean forceBusy) {
        // 每次尝试先推进序号：即使这次因为过渡忙被跳过，也要让更早的 500ms probe 失效。
        final int fSelectSeqEarly = ++sPaneSelectSeq;
        try {
            Class<?> sc = session.getClass();
            java.lang.reflect.Field cf = sc.getDeclaredField("controller");
            cf.setAccessible(true);
            Object controller = cf.get(session);
            java.lang.reflect.Field nf = sc.getDeclaredField("native");
            nf.setAccessible(true);
            Object contract = nf.get(session);
            java.lang.reflect.Field stf = sc.getDeclaredField("states");
            stf.setAccessible(true);
            Object st = stf.get(session);
            if (!(st instanceof java.util.Map)) return false;
            Object pane = ((java.util.Map<?, ?>) st).get(paneName);
            if (pane == null) return false;
            // 关键：队列打开过渡还没走完时，不要硬清 j/k 再叠一次 SONG 过渡。
            // 清守卫 = 让第二套 pane 转场与第一套重叠，封面会留下一个“鬼影”。
            // 关闭第一次和 +300ms 都先让路；只有 +900ms 兜底才允许强清。
            boolean busy = paneTransitionBusy(controller);
            if (busy && !forceBusy) {
                AmLog.i(TAG, "ampp select " + paneName
                        + " skipped: transition busy, wait retry");
                return false;
            }
            // AM++ 用 lyricsExpanded 决定右列显示歌词还是队列；只切原生 pane 会被它盖回歌词。
            try {
                java.lang.reflect.Field le = sc.getDeclaredField("lyricsExpanded");
                le.setAccessible(true);
                if (lyricsExpanded != null) {
                    le.setBoolean(session, lyricsExpanded.booleanValue());
                }
                AmLog.i(TAG, "ampp select " + paneName + " lyricsExpanded -> "
                        + le.getBoolean(session) + (lyricsExpanded == null ? " (kept)" : ""));
            } catch (Throwable t2) {
                AmLog.e(TAG, "set lyricsExpanded FAILED", t2);
            }
            java.lang.reflect.Field mf = contract.getClass().getDeclaredField("selectPane");
            mf.setAccessible(true);
            Object mv = mf.get(contract);
            if (!(mv instanceof java.lang.reflect.Method)) return false;
            AmLog.i(TAG, "ampp selectPane sig=" + ((java.lang.reflect.Method) mv));
            // PlayerMainFragment.s1 开头是 if (!j && !k) { j = k = true; ... }。
            // 队列过渡被打断时 j/k 会永久留在 true，之后所有 selectPane 都静默 no-op。
            // 这里只在兜底（+900ms）或过渡空闲时提交；空闲时 j/k 本来就是 false，不用清。
            if (busy) {
                resetPaneTransitionGuards(controller);
            }
            ((java.lang.reflect.Method) mv).invoke(controller, pane, null);
            AmLog.i(TAG, "ampp select pane " + paneName + " ok");
            final Object fController = controller;
            final Class<?> fSc = sc;
            final Object fContract = contract;
            final Object sessionForProbe = session;
            final Object fTargetPane = pane;
            final String fTargetName = paneName;
            final int fSelectSeq = fSelectSeqEarly;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                public void run() {
                    try {
                        if (fSelectSeq != sPaneSelectSeq) {
                            AmLog.i(TAG, "ampp stale probe dropped seq=" + fSelectSeq
                                    + " cur=" + sPaneSelectSeq + " target=" + fTargetName);
                            return;
                        }
                        Object paneObj = paneValueOf(sessionForProbe, fController);
                        java.lang.reflect.Field paneFld = fContract.getClass().getDeclaredField("pane");
                        paneFld.setAccessible(true);
                        Object cur = paneFld.get(fContract);
                        View qv = sDecorRef == null ? null : findByClassName(sDecorRef.get(), "androidx.recyclerview.widget.RecyclerView");
                        String actual = paneObj instanceof Enum ? ((Enum<?>) paneObj).name() : String.valueOf(paneObj);
                        AmLog.i(TAG, "ampp after: paneField=" + actual + " pane=" + cur + " rv=" + (qv == null ? "null" : (idName(qv) + " " + qv.getWidth() + "x" + qv.getHeight() + " vis=" + qv.getVisibility())));
                        // 之前的 fallback 只修“开队列”：只要当前不是 QUEUE 就强行切 QUEUE。
                        // 关闭路径 select SONG 成功后，500ms 后这条 fallback 又把 pane 切回 QUEUE，
                        // 左栏于是又变成队列页。这里改成只补“当初请求的目标 pane”。
                        if (!fTargetName.equals(actual)) {
                            java.lang.reflect.Method s1 = null;
                            for (java.lang.reflect.Method m : fController.getClass().getDeclaredMethods()) {
                                if (!m.getName().equals("s1") && !m.getName().equals("setPane")) continue;
                                if (m.getParameterCount() != 2) continue;
                                Class<?>[] pt = m.getParameterTypes();
                                if (!pt[0].isEnum()) continue;
                                s1 = m;
                                AmLog.i(TAG, "fallback candidate " + m);
                                break;
                            }
                            if (s1 != null) {
                                resetPaneTransitionGuards(fController);
                                s1.setAccessible(true);
                                s1.invoke(fController, fTargetPane, null);
                                AmLog.i(TAG, "fallback invoke target=" + fTargetName + " ok, pane now=" + paneValueOf(sessionForProbe, fController));
                            }
                        }
                    } catch (Throwable t3) {
                        AmLog.e(TAG, "ampp after probe FAILED", t3);
                    }
                }
            }, 500);
            return true;
        } catch (Throwable t) {
            AmLog.e(TAG, "ampp select pane on session FAILED " + paneName, t);
            return false;
        }
    }

    /** 读 PlayerMainFragment 的 j/k，不清。true 表示 s1 的转场还没结束。 */
    private static boolean paneTransitionBusy(Object controller) {
        try {
            java.lang.reflect.Field jf = controller.getClass().getDeclaredField("j");
            java.lang.reflect.Field kf = controller.getClass().getDeclaredField("k");
            jf.setAccessible(true);
            kf.setAccessible(true);
            boolean busy = jf.getBoolean(controller) || kf.getBoolean(controller);
            if (busy) {
                AmLog.i(TAG, "ampp transition busy j=" + jf.getBoolean(controller)
                        + " k=" + kf.getBoolean(controller));
            }
            return busy;
        } catch (Throwable ignore) {
        }
        return false;
    }

    /** PlayerMainFragment 的过渡守卫。s1 只有在 j/k 都是 false 时才真正提交 pane 切换；
     *  队列打开动画被快速关闭打断后，j/k 可能永远停在 true。 */
    private static void resetPaneTransitionGuards(Object controller) {
        try {
            java.lang.reflect.Field jf = controller.getClass().getDeclaredField("j");
            java.lang.reflect.Field kf = controller.getClass().getDeclaredField("k");
            jf.setAccessible(true);
            kf.setAccessible(true);
            boolean j = jf.getBoolean(controller);
            boolean k = kf.getBoolean(controller);
            if (j || k) {
                jf.setBoolean(controller, false);
                kf.setBoolean(controller, false);
                AmLog.i(TAG, "ampp guard reset j=" + j + " k=" + k + " -> false/false");
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ampp guard reset FAILED", t);
        }
    }

    /** 读取当前真实 pane，优先 attached session。读不到返回 null。 */
    private static String amppCurrentPaneName() {
        try {
            Class<?> c = Class.forName(
                    "dev.amenhancer.module.hook.FragmentTabletDualPaneCoordinator");
            Object inst = c.getField("INSTANCE").get(null);
            java.lang.reflect.Field sf = c.getDeclaredField("sessions");
            sf.setAccessible(true);
            Object map = sf.get(inst);
            if (!(map instanceof java.util.Map)) return null;
            Object fallback = null;
            for (Object session : ((java.util.Map<?, ?>) map).values()) {
                if (session == null) continue;
                if (fallback == null) fallback = session;
                if (!sessionAttached(session)) continue;
                return paneNameOf(session);
            }
            if (fallback != null) return paneNameOf(fallback);
        } catch (Throwable ignore) {
        }
        return null;
    }

    private static String paneNameOf(Object session) {
        try {
            java.lang.reflect.Field cf = session.getClass().getDeclaredField("controller");
            cf.setAccessible(true);
            Object controller = cf.get(session);
            Object paneObj = paneValueOf(session, controller);
            return paneObj instanceof Enum ? ((Enum<?>) paneObj).name() : null;
        } catch (Throwable ignore) {
            return null;
        }
    }

    /** AM++ 的 session.paneField 本身是一个 java.lang.reflect.Field，
     *  要拿它去 controller 上读，才是真正的 pane 枚举。之前把它当枚举，
     *  所以 probe 一直 ClassCastException，ensure SONG 也永远读到 null。 */
    private static Object paneValueOf(Object session, Object controller) throws Exception {
        java.lang.reflect.Field holderF = session.getClass().getDeclaredField("paneField");
        holderF.setAccessible(true);
        Object holder = holderF.get(session);
        if (holder instanceof java.lang.reflect.Field) {
            java.lang.reflect.Field f = (java.lang.reflect.Field) holder;
            f.setAccessible(true);
            return f.get(controller);
        }
        return holder;
    }

    private static void collectByName(View v, String name, java.util.ArrayList<View> out) {
        if (v == null) return;
        if (name.equals(idName(v))) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectByName(g.getChildAt(i), name, out);
        }
    }


    private static View findByClassName(View v, String cls) {
        if (v == null) return null;
        if (v.getClass().getName().equals(cls)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findByClassName(g.getChildAt(i), cls);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static String listenerName(View v) {
        try {
            java.lang.reflect.Field f = View.class.getDeclaredField("mListenerInfo");
            f.setAccessible(true);
            Object li = f.get(v);
            if (li == null) return "null";
            java.lang.reflect.Field g = li.getClass().getDeclaredField("mOnClickListener");
            g.setAccessible(true);
            Object o = g.get(li);
            return o == null ? "null" : o.getClass().getName();
        } catch (Throwable t) {
            return "err";
        }
    }

    private static View findByIdName(View v, String name) {
        if (v == null) return null;
        Object tag = v.getTag();
        if (tag instanceof String && ((String) tag).startsWith("amland_prewarm")) return null;
        if (name.equals(idName(v))) return v;
        if (name.startsWith("#")) {
            try {
                if (v.getId() == Integer.parseInt(name.substring(1))) return v;
            } catch (Throwable t) {
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findByIdName(g.getChildAt(i), name);
                if (r != null) return r;
            }
        }
        return null;
    }

    /** 预热的队列视图被打了标签，普通 findByIdName 会跳过整棵子树；
     *  这里只给 prewarm 自己用，绕开跳过逻辑。 */
    private static View findRaw(View v, String name) {
        if (v == null) return null;
        if (name.equals(idName(v))) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findRaw(g.getChildAt(i), name);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static void collectRaw(View v, String name, java.util.List<View> out) {
        if (v == null || out == null) return;
        if (name.equals(idName(v))) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectRaw(g.getChildAt(i), name, out);
        }
    }

    /** 原生队列里有两个同 id 的 clear_button（历史记录 / 播放队列 section）。
     *  findByIdName 会跳过预热子树，而 header_history_container 又被我们 GONE 掉；
     *  所以按“当前真的可见”优先找，找不到再退回第一个。 */
    private static View findNativeClear(Activity a) {
        View dec = a == null ? null : a.getWindow().getDecorView();
        if (dec == null) return null;
        java.util.List<View> all = new java.util.ArrayList<View>();
        collectRaw(dec, "clear_button", all);
        View first = null;
        for (View v : all) {
            boolean shown = v.isShown();
            AmLog.i(TAG, "ipq: clear candidate " + v.getClass().getSimpleName()
                    + " shown=" + shown + " enabled=" + v.isEnabled()
                    + " vis=" + v.getVisibility());
            if (first == null) first = v;
            if (shown) return v;
        }
        return first;
    }

    /** 自定义“清除”只对齐 AM 原生“历史记录”的清除，不动播放队列。
     *  AM 的历史清除在历史为空时本来就不弹确认框，这是预期行为。 */
    private static void ipqClearQueue(Activity a) {
        if (a == null) {
            AmLog.i(TAG, "ipq: clear skipped (no activity)");
            return;
        }
        if (ipqTryNativeHistoryClear(a)) return;
        AmLog.i(TAG, "ipq: clear history button not found");
    }

    /** 只找 header_queue_history 的 clear_button。它被 hideHistoryRow 设成 GONE 也没关系：
     *  E6.a() 自己不看 isShown，只看 binding.a0 和 a0.h0；历史为空时静默返回。 */
    private static boolean ipqTryNativeHistoryClear(Activity a) {
        View dec = a == null ? null : a.getWindow().getDecorView();
        if (dec == null) return false;
        java.util.List<View> all = new java.util.ArrayList<View>();
        collectRaw(dec, "clear_button", all);
        for (View v : all) {
            View header = ancestorById(v, "header_history_container");
            Object binding = null;
            if (header != null) {
                try { binding = header.getTag(2131362524); } catch (Throwable ignore) {}
            }
            Object layoutTag = header == null ? null : header.getTag();
            String ltag = layoutTag instanceof String ? (String) layoutTag : "";
            Object player = null;
            if (binding != null) {
                try { player = XposedHelpers.getObjectField(binding, "a0"); } catch (Throwable ignore) {}
            }
            AmLog.i(TAG, "ipq: clear history candidate shown=" + v.isShown()
                    + " header=" + (header != null)
                    + " layout=" + ltag
                    + " binding=" + (binding == null ? "null" : binding.getClass().getSimpleName())
                    + " player=" + (player == null ? "null" : player.getClass().getSimpleName()));
            if (!ltag.contains("header_queue_history")) continue;
            if (player == null) continue;
            boolean hasHistory = true;
            try {
                Object hv = XposedHelpers.getObjectField(player, "h0");
                if (hv instanceof Boolean) hasHistory = ((Boolean) hv).booleanValue();
            } catch (Throwable ignore) {}
            if (!hasHistory) {
                AmLog.i(TAG, "ipq: clear history empty (no dialog by design)");
                return true;
            }
            v.setEnabled(true);
            v.setClickable(true);
            boolean ok = v.performClick();
            AmLog.i(TAG, "ipq: clear history performClick=" + ok + " (dialog expected)");
            return true;
        }
        return false;
    }

    private static View ancestorById(View v, String id) {
        View cur = v;
        for (int i = 0; i < 12 && cur != null; i++) {
            if (id.equals(idName(cur))) return cur;
            ViewParent p = cur.getParent();
            cur = (p instanceof View) ? (View) p : null;
        }
        return null;
    }

    /** 清除按钮走服务里的本地队列管理器，绕开 MediaSession 自定义 action。
     *  旧方案 H0(0) 在 controller 未连接时 q0 返回 -100，日志却看不出没生效。
     *  MediaPlaybackService 与 UI 同进程，可以从 ActivityThread.mServices 里拿实例。 */
    private static boolean clearQueueViaService(Activity a) {
        try {
            Class<?> atCls = Class.forName("android.app.ActivityThread", false, a.getClassLoader());
            Object at = atCls.getMethod("currentActivityThread").invoke(null);
            Object services = XposedHelpers.getObjectField(at, "mServices");
            Iterable<?> it = null;
            if (services instanceof java.util.Map) {
                it = ((java.util.Map<?, ?>) services).values();
            } else if (services instanceof Iterable) {
                it = (Iterable<?>) services;
            }
            if (it == null) {
                AmLog.i(TAG, "ipq: clear service map=" + services);
                return false;
            }
            for (Object svc : it) {
                if (svc == null) continue;
                String cn = svc.getClass().getName();
                if (!cn.endsWith("MediaPlaybackService")) continue;
                AmLog.i(TAG, "ipq: clear found " + cn);
                Object mgr = XposedHelpers.getObjectField(svc, "Q");
                if (mgr == null) continue;
                Object y9 = XposedHelpers.getObjectField(mgr, "i");
                if (y9 != null) {
                    XposedHelpers.callMethod(y9, "clearQueueSection");
                    AmLog.i(TAG, "ipq: clear via Y9.f");
                    return true;
                }
                Object ctrl = XposedHelpers.getObjectField(mgr, "h");
                if (ctrl != null) {
                    XposedHelpers.callMethod(ctrl, "clearQueueSection");
                    AmLog.i(TAG, "ipq: clear via controller");
                    return true;
                }
            }
        } catch (Throwable t) {
            AmLog.i(TAG, "ipq: clear service failed " + t);
        }
        return false;
    }

    private static void ensureDebugReceiver() {
        Context ctx = sAppCtx;
        if (ctx == null || sDebugRegistered) return;
        try {
            android.content.IntentFilter flt = new android.content.IntentFilter("io.github.uultrasound.amland.dump");
            flt.addAction("io.github.uultrasound.amland.exportlog");
            flt.addAction("io.github.uultrasound.amland.dbg");
            ctx.registerReceiver(new android.content.BroadcastReceiver() {
                public void onReceive(Context c, android.content.Intent i) {
                    try {
                        if ("io.github.uultrasound.amland.exportlog".equals(i.getAction())) { AmLog.export(c); return; }
                        if ("io.github.uultrasound.amland.dbg".equals(i.getAction())) { dbgCmd(i.getStringExtra("cmd")); return; }
                        dumpDecor("broadcast");
                    } catch (Throwable t) {
                        AmLog.e(TAG, "dumpDecor FAILED", t);
                    }
                }
            }, flt, 2 /* RECEIVER_EXPORTED */);
            sDebugRegistered = true;
            AmLog.i(TAG, "debug receiver registered");
        } catch (Throwable t) {
            AmLog.e(TAG, "register debug receiver FAILED", t);
        }
    }

    private static void autoDumpQueue(Activity a) {
        try {
            if (SystemClock.uptimeMillis() - sQueueDumpAtMs < 3000) return;
            View root = a.getWindow().getDecorView();
            if (root == null) return;
            if (findText(root, "队列", 0)) {
                sQueueDumpAtMs = SystemClock.uptimeMillis();
                dumpDecor("queue-detected");
            }
        } catch (Throwable t) {
        }
    }

    private static boolean findText(View v, String target, int depth) {
        if (v == null || depth > 40) return false;
        if (v instanceof TextView && v.getVisibility() == View.VISIBLE) {
            CharSequence tx = ((TextView) v).getText();
            if (tx != null && target.contentEquals(tx)) return true;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (findText(g.getChildAt(i), target, depth + 1)) return true;
            }
        }
        return false;
    }

    private static void dumpDecor(String why) {
        Activity a = sActivity;
        if (a == null) return;
        sDumpCount = 0;
        AmLog.i(TAG, "=== dump start (" + why + ") ===");
        try {
            dumpView(a.getWindow().getDecorView(), 0);
        } catch (Throwable t) {
            AmLog.e(TAG, "dump FAILED", t);
        }
        AmLog.i(TAG, "=== dump end ===");
    }

    private static void dumpView(View v, int depth) {
        if (v == null || depth > 40 || sDumpCount > 1600) return;
        sDumpCount++;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < depth; i++) sb.append('.');
        sb.append(' ').append(v.getClass().getSimpleName());
        if (v.getId() != View.NO_ID) {
            try {
                sb.append(" #").append(v.getResources().getResourceEntryName(v.getId()));
            } catch (Throwable t) {
                sb.append(" #").append(v.getId());
            }
        }
        int[] loc = new int[]{0, 0};
        v.getLocationInWindow(loc);
        sb.append(" [").append(loc[0]).append(',').append(loc[1]).append("][")
                .append(v.getWidth()).append('x').append(v.getHeight()).append(']');
        if (v.getVisibility() != View.VISIBLE) sb.append(" vis=").append(v.getVisibility());
        if (v.getAlpha() != 1f) sb.append(" a=").append((int) (v.getAlpha() * 100));
        if (v instanceof android.widget.ScrollView) sb.append(" sy=").append(((android.widget.ScrollView) v).getScrollY());
        if (v.getClass().getSimpleName().equals("RecyclerView")) {
            try {
                sb.append(" c=").append(((ViewGroup) v).getChildCount())
                        .append(" lt=").append(v.getLayerType() != View.LAYER_TYPE_NONE);
            } catch (Throwable t) {
            }
        }
        if (v instanceof TextView) {
            CharSequence tx = ((TextView) v).getText();
            if (tx != null && tx.length() > 0) {
                sb.append(" \"").append(tx.length() > 20 ? tx.subSequence(0, 20) : tx).append('"');
            }
        }
        AmLog.i(TAG, sb.toString());
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dumpView(g.getChildAt(i), depth + 1);
        }
    }

    // ===== 5.0 真·iPad 双栏：左列保留 AM 自己的队列页（迷你播放卡 + 三胶囊 + 播放控件），
    // 右列整块盖一层「播放队列 + 清除」的单段 header + 原生队列列表。=====
    private static boolean sIpqOn;
    /** 开队列会话 token：异步 PixelCopy 回调回来时如果用户已经关了队列，不能再用旧帧开面板。 */
    private static int sIpqOpenToken;
    /** 每次 selectPane 的序号：旧的 500ms probe 回来时如果已经有新的切换，不能再按旧目标兜底。
     *  典型竞态：开队列的 probe 在关队列之后才回来，看到 SONG 就强行补 QUEUE，把刚切好的 SONG 顶掉。 */
    private static volatile int sPaneSelectSeq;
    private static boolean sIpqCloseRevealed;
    private static int sIpqTries;
    /** 1.2.16：预热失败不退回原生 QUEUE，而是在当前面板里重建预热，最多再试两次。 */
    private static int sIpqPrewarmRetries;
    /** 搬进面板的那条原生吸顶条，关面板时要按原位还回去；
     *  不还的话第二次打开时 AM 的队列视图里已经没有它了，会退化成一堆没段头的列表。 */
    private static java.lang.ref.WeakReference<View> sIpqStickyRef;
    private static java.lang.ref.WeakReference<ViewGroup> sIpqStickyParent;
    private static int sIpqStickyIdx = -1;
    private static android.view.ViewGroup.LayoutParams sIpqStickyLp;
    private static java.lang.ref.WeakReference<ViewGroup> sIpqRvParent;
    private static android.view.ViewGroup.LayoutParams sIpqRvLp;
    private static int sIpqRvIdx = -1;
    private static java.lang.ref.WeakReference<android.widget.FrameLayout> sIpqOv;
    private static java.lang.ref.WeakReference<android.widget.LinearLayout> sIpqCol;
    private static java.lang.ref.WeakReference<View> sIpqHist;
    private static int sIpqHistVis = -1;
    private static java.lang.ref.WeakReference<View> sIpqHostRef;
    private static float sIpqHostA = 1f;
    private static java.lang.ref.WeakReference<ViewGroup> sIpqPanelRef;
    private static boolean sIpqPanelClipC, sIpqPanelClipTP;

    // v3 / steal 分支已废弃（0.3.43 起统一走 ipq 双栏），保留同名入口给 dbg 用。
    // 旧 dock 浮层入口已废弃；保留签名避免编译错误。
    private static android.widget.FrameLayout ensureQueueOverlay(Activity a, View panel) {
        return null;
    }

    private static void v3Start() {
        if (sActivity != null) startIpq(sActivity);
    }

    private static void v3Drop() {
        closeIpq();
    }

    private static boolean sIpqPaneAsked;
    private static int sIpqLeft = 0;
    /** 进入队列前用户自己的歌词展开状态。队列内部切 SONG 时不能顺手把它改成 true，
     *  否则用户主动收起的「只留封面」会在关队列后变回默认有歌词。 */
    private static Boolean sLyricsBeforeQueue = null;

    /** ensureSongPane 只允许收尾一次。 */
    private static boolean sIpqFinishScheduled;
    private static boolean sIpqFinishArmed;

    /** PixelCopy 拍当前窗口（AM 的 ViewBackdrop 走不了软件 canvas，只能硬件截帧）。 */
    /** 队列稳定后如果 AM 正在播动态封面，把真实左栏按快照同样的 -dx 平移，
     *  再在快照上给封面位置挖一个透明洞，让 TextureView 的动态画面透出来。
     *  这样静态 UI 仍然由快照锁住，封面不再被整块焊死。 */
    private static boolean sIpqArtShifted;
    /** 队列里为了只透出封面，把实时页其它文字/按钮临时藏掉。 */
    private static java.util.HashMap<View, Integer> sIpqIsoVis;

    /** AM 在 fragment 销毁时会把封面 Bitmap recycle 掉，视图还在但 onDraw 直接跳过。
     *  这里自己留一份拷贝，回 SONG 后原图没了就把它塞回去。 */
    private static android.graphics.Bitmap sIpqCoverBmp;
    private static String sIpqCoverKey;

    /** 从 Drawable 里挖出 Bitmap：AM 的封面 Drawable 是自绘类，Bitmap 存在字段里。 */
    private static android.graphics.Bitmap ipqBitmapOf(android.graphics.drawable.Drawable d) {
        if (d == null) return null;
        if (d instanceof android.graphics.drawable.BitmapDrawable) {
            return ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
        }
        try {
            java.lang.reflect.Field[] fs = d.getClass().getDeclaredFields();
            for (java.lang.reflect.Field f : fs) {
                if (f.getType() != android.graphics.Bitmap.class) continue;
                f.setAccessible(true);
                Object v = f.get(d);
                if (v instanceof android.graphics.Bitmap) return (android.graphics.Bitmap) v;
            }
        } catch (Throwable ignore) {}
        return null;
    }

    /** 开队列前把当前正常封面拷一份（只在封面真的能画的时候更新）。 */
    

    private static String ipqSongKey(View dec) {
        String t = "";
        String st = "";
        try {
            View tv = findByIdName(dec, "title");
            if (tv instanceof android.widget.TextView) t = String.valueOf(((android.widget.TextView) tv).getText());
            View sv = findByIdName(dec, "subtitle");
            if (sv instanceof android.widget.TextView) st = String.valueOf(((android.widget.TextView) sv).getText());
        } catch (Throwable ignore) {}
        return t + "|" + st;
    }

    /** 队列期间右栏的灰色幕布：和面板同色，先于快照铺上，滑动时歌词不会从左边漏出来。 */
    

    /** 关闭时把左半裁剪快照恢复成整屏原页面，盖住面板滑出的整段过程。 */
    

    /** 把原始播放页整页熄灭，只让第二盏灯（我们自己叠的 ImageView）亮。 */
    

    

    

    /** 动态封面活跃时，只把封面容器按快照同样的 -dx 平移，不挪整页。
     *  这样左边歌词/控件不会跟着走，避免整页抖动。 */
    

    /** 在快照上按封面当前位置挖透明洞；洞内看到的是下面已经平移对齐的实时 TextureView。 */
    

    /** 关闭 / 撤快照前把洞补回静态像素，避免快照恢复整屏时露出一块透明区。 */
    

    /** 队列里快照洞只应该透出封面；把实时页其它文字/按钮临时 INVISIBLE，
     *  否则 AM 队列布局和快照位置不完全一致时，洞边会露出第二套标题/按钮。 */
    private static void ipqHideTreeUi(View v, java.util.HashMap<View, Integer> map) {
        if (v == null) return;
        if (v instanceof android.widget.TextView
                || v instanceof android.widget.ImageButton
                || v instanceof android.widget.Button
                || v instanceof android.widget.SeekBar
                || v instanceof android.widget.ProgressBar
                || (v.isClickable() && !(v instanceof ViewGroup))) {
            if (v.getVisibility() == View.VISIBLE) {
                map.put(v, View.VISIBLE);
                v.setVisibility(View.INVISIBLE);
            }
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ipqHideTreeUi(g.getChildAt(i), map);
            }
        }
    }

    private static void ipqHideOutsidePath(ViewGroup g, java.util.List<View> path,
                                           java.util.HashMap<View, Integer> map) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (path.contains(c)) {
                if (c == path.get(path.size() - 1)) continue;
                if (c instanceof ViewGroup) ipqHideOutsidePath((ViewGroup) c, path, map);
            } else {
                ipqHideTreeUi(c, map);
            }
        }
    }

    private static void ipqIsolateLiveArt(View dec) {
        try {
            View host = findByIdName(dec, "player_fragments_host");
            View art = findByIdName(dec, "artwork_container");
            if (host == null || art == null) return;
            if (sIpqIsoVis == null) sIpqIsoVis = new java.util.HashMap<View, Integer>();
            java.util.List<View> path = new java.util.ArrayList<View>();
            View v = art;
            while (v != null) {
                path.add(v);
                if (v == host) break;
                android.view.ViewParent p = v.getParent();
                v = p instanceof View ? (View) p : null;
            }
            if (v != host) return;
            if (!(host instanceof ViewGroup)) return;
            java.util.Collections.reverse(path);
            ipqHideOutsidePath((ViewGroup) host, path, sIpqIsoVis);
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq isolate live art FAILED", t);
        }
    }

    private static void ipqRestoreLiveArt() {
        if (sIpqIsoVis == null) return;
        try {
            for (java.util.Map.Entry<View, Integer> e : sIpqIsoVis.entrySet()) {
                View v = e.getKey();
                if (v != null && v.getVisibility() != e.getValue()) {
                    v.setVisibility(e.getValue());
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq restore live art FAILED", t);
        }
        sIpqIsoVis.clear();
        sIpqIsoVis = null;
    }

    private static void ipqResetArtworkShift(View dec) {
        if (!sIpqArtShifted) return;
        try {
            View art = findByIdName(dec, "artwork_container");
            if (art != null) {
                art.animate().cancel();
                if (art.getTranslationX() != 0f) art.setTranslationX(0f);
                if (art.getTranslationY() != 0f) art.setTranslationY(0f);
                art.invalidate();
                AmLog.i(TAG, "ipq: artwork shift reset");
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq reset artwork shift FAILED", t);
        } finally {
            sIpqArtShifted = false;
        }
    }

    /** 关闭时先藏掉实时左栏，快照补洞后再恢复整屏。 */
    

    /** 释放洞补丁。快照已经被撤掉时只清状态。 */
    


    

    /** 开队列前先给左栏拍一张快照（PixelCopy），拍到再触发 AM 的 pane 切换。 */
    

    

    /** 只驱动我们自己的队列面板：不 selectPane、不拍快照、不动 AM 左栏。 */
    private static void ipqOpenFast(final Activity a, final int token) {
        if (token != sIpqOpenToken || !sIpqOn || sIpqClosing) return;
        View dec = a == null ? null : a.getWindow().getDecorView();
        if (dec == null) { sIpqOn = false; return; }
        hideFloatButtons(dec);
        if (!ipqEnsurePanel(a)) {
            sIpqOn = false;
            return;
        }
        sIpqPaneAsked = true;
        if (sIpqPrewarmUsed) {
            setPrewarmVisible(true);
            dec.post(new Runnable() {
                public void run() { ipqAttach(a, token); }
            });
        } else {
            ipqAwaitPrewarm(a, token, dec, 0);
        }
        AmLog.i(TAG, "ipq: fast panel attached, AM pane untouched");
    }

    /** 1.6.53：取一个 View 所属的 Activity（ContextWrapper 逐层剥）。 */
    private static Activity activityOf(View v) {
        try {
            android.content.Context c = v == null ? null : v.getContext();
            int guard = 0;
            while (c instanceof android.content.ContextWrapper && guard++ < 8) {
                if (c instanceof Activity) return (Activity) c;
                c = ((android.content.ContextWrapper) c).getBaseContext();
            }
            return c instanceof Activity ? (Activity) c : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 1.6.53：预热实例不属于当前 Activity（转屏后旧 Activity 已 destroy）时，
     *  把它 addView 进新窗口会在子 View 的 onViewAttachedToWindow 里用已销毁的
     *  Activity 起 Glide 加载 —— "You cannot start a load for a destroyed activity"，
     *  直接 FATAL。这是 100% 复现的那条闪退。 */
    private static boolean prewarmDeadFor(View rv, Activity a) {
        if (rv == null) return false;
        Activity host = activityOf(rv);
        if (host == null) return false;
        if (host == a) {
            try {
                return host.isDestroyed() || host.isFinishing();
            } catch (Throwable t) {
                return false;
            }
        }
        try {
            return host.isDestroyed() || host.isFinishing() || host != a;
        } catch (Throwable t) {
            return true;
        }
    }

    private static void purgeDeadPrewarm(String why) {
        AmLog.i(TAG, "prewarm: purge dead instance (" + why + ")");
        sPrewarmRvRef = null;
        sPrewarmRootRef = null;
        sPrewarmReady = false;
        sPrewarmFailed = false;
        sPrewarmBuiltAt = 0L;
        sIpqPrewarmUsed = false;
        if (sPrewarmFragRef != null) sPrewarmFragRef.clear();
    }

    /** 1.6.54：我们造的预热 fragment 绝不能进 FragmentManager 的保存态。
     *  否则转屏后新 Activity 恢复它时找不到容器视图，直接
     *  "No view found for id 0x… for fragment NewPlayerQueueViewFragment… tag=amland_prewarm" 崩掉。
     *  做法：在 saveAllState 形态的方法返回后，把它从 Parcelable 的列表里剔出去。 */
    private static boolean summaryHasPrewarmTag(Object o) {
        Class<?> c = o.getClass();
        int depth = 0;
        while (c != null && c != Object.class && depth++ < 8) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType() != String.class) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(o);
                    if (v instanceof String && ((String) v).startsWith("amland_prewarm")) return true;
                } catch (Throwable ignore) {
                }
            }
            c = c.getSuperclass();
        }
        return false;
    }

    private static int stripPrewarmFromState(Object state, int depth) {
        if (state == null || depth > 4) return 0;
        int removed = 0;
        Class<?> c = state.getClass();
        int guard = 0;
        while (c != null && c != Object.class && guard++ < 8) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                if (!java.util.List.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(state);
                    if (!(v instanceof java.util.List)) continue;
                    java.util.List<?> list = (java.util.List<?>) v;
                    java.util.Iterator<?> it = list.iterator();
                    while (it.hasNext()) {
                        Object e = it.next();
                        if (e == null) continue;
                        if (summaryHasPrewarmTag(e)) {
                            it.remove();
                            removed++;
                        } else {
                            removed += stripPrewarmFromState(e, depth + 1);
                        }
                    }
                } catch (Throwable ignore) {
                }
            }
            c = c.getSuperclass();
        }
        return removed;
    }

    private static boolean sFmSaveFilterOn = false;

    private static void ensureFmSaveFilter(Object fm) {
        if (sFmSaveFilterOn || fm == null) return;
        sFmSaveFilterOn = true;
        int n = 0;
        try {
            for (final Method m : allMethods(fm.getClass())) {
                if (m.getParameterTypes().length != 0) continue;
                if (Modifier.isStatic(m.getModifiers())) continue;
                if (!android.os.Parcelable.class.isAssignableFrom(m.getReturnType())) continue;
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        protected void afterHookedMethod(MethodHookParam p) {
                            try {
                                int k = stripPrewarmFromState(p.getResult(), 0);
                                if (k > 0) {
                                    AmLog.i(TAG, "fm save: dropped prewarm fragments n=" + k
                                            + " via " + m.getName());
                                }
                            } catch (Throwable ignore) {
                            }
                        }
                    });
                    n++;
                } catch (Throwable ignore) {
                }
            }
        } catch (Throwable ignore) {
        }
        AmLog.i(TAG, "fm save filter installed hooks=" + n + " fm=" + fm.getClass().getName());
    }

    /** 预热列表还没出来：面板已经开着，AM 左栏保持活着，轮询到列表再挂。 */
    private static void ipqAwaitPrewarm(final Activity a, final int token,
                                        final View dec, final int tries) {
        if (token != sIpqOpenToken || !sIpqOn || sIpqClosing) return;
        View rv = sPrewarmRvRef == null ? null : sPrewarmRvRef.get();
        if (prewarmDeadFor(rv, a)) {
            purgeDeadPrewarm("await");
            dec.post(new Runnable() {
                public void run() { prewarmQueue(a); }
            });
            rv = null;
        }
        if (sPrewarmReady && rv != null) {
            sIpqPrewarmUsed = true;
            sIpqPrewarmWait = false;
            // 1.2.19：关闭态把预热根改成了 GONE，重新挂载前必须放回 VISIBLE，
            // 否则 rv 在 GONE 的父容器里量出来是 0x0，面板会空。
            setPrewarmVisible(true);
            AmLog.i(TAG, "ipq: prewarm ready, attach after " + tries + " ticks");
            ipqAttach(a, token);
            return;
        }
        if (sPrewarmFailed && sIpqPrewarmRetries < 2) {
            // 预热失败多数是 player 容器/子 FragmentManager 还没量好；丢掉重建一次，
            // 不召唤原生 QUEUE。再失败才告诉用户。
            sIpqPrewarmRetries++;
            AmLog.i(TAG, "ipq: prewarm retry " + sIpqPrewarmRetries + " tries=" + tries);
            dropPrewarmFragment();
            sPrewarmFailed = false;
            dec.post(new Runnable() {
                public void run() { prewarmQueue(a); }
            });
            dec.postDelayed(new Runnable() {
                public void run() { ipqAwaitPrewarm(a, token, dec, tries + 1); }
            }, 160L);
            return;
        }
        if (sPrewarmFailed || tries >= 90) {
            // 预热彻底失败：面板留着显示错误，不要“点了没反应”直接消失。
            AmLog.i(TAG, "ipq: prewarm failed while waiting tries=" + tries
                    + " failed=" + sPrewarmFailed + " retries=" + sIpqPrewarmRetries);
            ipqShowQueueError("队列加载失败，请关闭面板后重试");
            return;
        }
        dec.postDelayed(new Runnable() {
            public void run() { ipqAwaitPrewarm(a, token, dec, tries + 1); }
        }, 100L);
    }

    

    /** 开队列时如果 AM 的 SONG 转场还没收尾，先不硬切 QUEUE（否则两套转场叠在一起，
     *  左栏会留下双封面/队列页鬼影）。面板和快照已经遮住，等转场空闲再补切。 */
    

    private static int sIpqSongTries;
    private static java.lang.ref.WeakReference<View> sIpqQRootRef;
    private static int sIpqQRootVis = -1;
    /** 被我们 GONE 掉的原生队列 fragment view 及其原可见性；
     *  不恢复的话，下一次“规规矩矩”再打开时借到的是一个 GONE 的视图。 */
    private static java.lang.ref.WeakReference<View> sIpqFragViewRef;
    private static int sIpqFragViewVis = -1;

    private static boolean ipqIsAncestor(View maybeAnc, View v) {
        View p = v;
        for (int i = 0; i < 12 && p != null; i++) {
            if (p == maybeAnc) return true;
            p = p.getParent() instanceof View ? (View) p.getParent() : null;
        }
        return false;
    }

    private static void ipqComputeQueueRoot(View dec, View col) {
        if (sIpqQRootRef != null) return;
        ViewGroup op = sIpqRvParent == null ? null : sIpqRvParent.get();
        if (op == null) return;
        View stopHost = findByIdName(dec, "player_fragments_host");
        View qr = op;
        for (int i = 0; i < 10; i++) {
            View par = qr.getParent() instanceof View ? (View) qr.getParent() : null;
            if (par == null || par == dec || par == stopHost) break;
            qr = par;
        }
        if (qr == col || ipqIsAncestor(qr, col)) {
            AmLog.i(TAG, "ipq: queue root skipped (would hit our col)");
            return;
        }
        sIpqQRootRef = new java.lang.ref.WeakReference<View>(qr);
        sIpqQRootVis = qr.getVisibility();
        AmLog.i(TAG, "ipq: queue root " + qr.getClass().getSimpleName()
                + " " + qr.getWidth() + "x" + qr.getHeight() + " vis=" + sIpqQRootVis);
    }

    /** AM 切回 SONG 后，左侧队列 sheet 有可能还压在播放页上面 —— 直接把它按掉。 */
    /** SONG 转场结束后统一收尾：藏队列页 + 找回大封面。 */
    

    /** 快照期间把真实左栏藏掉，避免 AM 的 SONG 转场在快照底下露出第二份封面。 */
    

    private static void ipqShowLiveLeft(View dec) {
        ipqResetArtworkShift(dec);
        ipqRestoreLiveArt();
        try {
            View host = sIpqHostRef == null ? null : sIpqHostRef.get();
            if (host == null) host = findByIdName(dec, "player_fragments_host");
            if (host == null) return;
            if (host.getVisibility() != View.VISIBLE) {
                AmLog.i(TAG, "ipq: live left visibility " + host.getVisibility() + " -> VISIBLE");
                host.setVisibility(View.VISIBLE);
            }
            if (host.getTranslationX() != 0f && !ipqReturnAnimating()) {
                host.animate().cancel();
                host.setTranslationX(0f);
            }
            if (host.getTranslationY() != 0f) {
                host.animate().cancel();
                host.setTranslationY(0f);
            }
            host.setAlpha(sIpqHostA > 0.01f ? sIpqHostA : 1f);
            try { host.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            host.invalidate();
            AmLog.i(TAG, "ipq: live left shown vis=" + host.getVisibility()
                    + " a=" + host.getAlpha() + " tx=" + host.getTranslationX());
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq show live left FAILED", t);
        }
        sIpqHostRef = null;
        sIpqHostA = 1f;
    }

    private static java.lang.ref.WeakReference<View> sIpqPcRef;
    private static int sIpqPcW0 = -1;
    private static java.lang.ref.WeakReference<View> sIpqHostWRef;
    private static int sIpqHostW0 = -1;
    private static boolean sIpqPcSqueezed;

    /** 队列面板是覆盖在整屏上的：不把左栏压到面板左边，封面、进度条、右侧按钮都会被面板切掉。
     *  这里只改 player_container 的宽度，让 AM 自己的 ConstraintLayout 把内容重新居中到左半屏；
     *  不 translate 整页，关闭时宽度还原。 */
    private static void squeezePlayerForQueue(View dec, int left) {
        try {
            // 注意：bottom_navigation.xml 里也有一个 player_container，findByIdName 先撞到的
            // 往往是底部 mini player 容器，改它宽度对播放页没有任何影响。
            // 这里必须取 music_player 的根 ConstraintLayout：artwork_container 的直接父 View。
            // artwork_container 在 cover_expression_holder / profile_preference 里也有同名 id，
            // 直接按 id 找还是会找错。fullplayerSongImage 只在 music_player.xml 出现一次，
            // 从它往上走到 id=player_container 的 ConstraintLayout，才是播放页真正的根。
            View card = findByIdName(dec, "fullplayerSongImage");
            View pc = null;
            if (card != null) {
                View p = card;
                for (int i = 0; i < 4; i++) {
                    if (!(p.getParent() instanceof View)) break;
                    p = (View) p.getParent();
                    if ("player_container".equals(idName(p))) { pc = p; break; }
                }
            }
            if (pc == null) pc = findByIdName(dec, "player_container");
            if (pc == null || left <= 0) return;
            View host = findByIdName(dec, "player_fragments_host");
            if (!sIpqPcSqueezed) {
                sIpqPcRef = new java.lang.ref.WeakReference<View>(pc);
                sIpqPcW0 = pc.getLayoutParams() == null
                        ? pc.getWidth() : pc.getLayoutParams().width;
                if (host != null) {
                    sIpqHostWRef = new java.lang.ref.WeakReference<View>(host);
                    sIpqHostW0 = host.getLayoutParams() == null
                            ? host.getWidth() : host.getLayoutParams().width;
                }
                sIpqPcSqueezed = true;
            }
            // FragmentContainerView 可能把子 view 强制按自己的宽度测量，只改 player_container
            // 不一定生效；连 host 一起收窄，让 AM 自己重新走一遍 measure/layout。
            View host2 = sIpqHostWRef == null ? host : sIpqHostWRef.get();
            if (host2 != null) {
                android.view.ViewGroup.LayoutParams hlp = host2.getLayoutParams();
                if (hlp != null && hlp.width != left) {
                    hlp.width = left;
                    host2.setLayoutParams(hlp);
                    host2.requestLayout();
                }
            }
            android.view.ViewGroup.LayoutParams lp = pc.getLayoutParams();
            if (lp != null && lp.width != left) {
                lp.width = left;
                pc.setLayoutParams(lp);
                pc.requestLayout();
                AmLog.i(TAG, "ipq: left pane squeezed to " + left + " (was " + sIpqPcW0 + ")");
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq squeeze left FAILED", t);
        }
    }

    private static void restorePlayerWidth(View dec) {
        if (!sIpqPcSqueezed) return;
        try {
            View host = sIpqHostWRef == null ? null : sIpqHostWRef.get();
            if (host != null && sIpqHostW0 != -1) {
                android.view.ViewGroup.LayoutParams hlp = host.getLayoutParams();
                if (hlp != null) {
                    hlp.width = sIpqHostW0;
                    host.setLayoutParams(hlp);
                    host.requestLayout();
                }
            }
            View pc = sIpqPcRef == null ? null : sIpqPcRef.get();
            if (pc == null) pc = findByIdName(dec, "player_container");
            if (pc != null) {
                android.view.ViewGroup.LayoutParams lp = pc.getLayoutParams();
                if (lp != null) {
                    lp.width = sIpqPcW0;
                    pc.setLayoutParams(lp);
                    pc.requestLayout();
                    AmLog.i(TAG, "ipq: left pane width restored to " + sIpqPcW0);
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq restore left width FAILED", t);
        } finally {
            sIpqPcSqueezed = false;
            sIpqPcRef = null;
            sIpqPcW0 = -1;
            sIpqHostWRef = null;
            sIpqHostW0 = -1;
        }
    }

    /** AM++ 的 paneMotion 有时把整个左栏平移走，cover 仍 isShown 但已经压到队列面板下面。
     *  这里只归零左栏根的位移，不碰封面内部的居中偏移。 */
    private static void restoreLeftPaneGeometry(View dec) {
        restorePlayerWidth(dec);
        try {
            View host = findByIdName(dec, "player_fragments_host");
            if (host != null) {
                if (host.getVisibility() != View.VISIBLE) {
                    AmLog.i(TAG, "ipq: left host visibility " + host.getVisibility() + " -> VISIBLE");
                    host.setVisibility(View.VISIBLE);
                }
                if (host.getTranslationX() != 0f && !ipqReturnAnimating()) {
                    host.animate().cancel();
                    host.setTranslationX(0f);
                    AmLog.i(TAG, "ipq: left host translationX -> 0");
                }
                if (host.getAlpha() < 1f) {
                    host.animate().cancel();
                    host.setAlpha(1f);
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "restoreLeftPaneGeometry FAILED", t);
        }
    }

    /** AM 的动态封面走 video_surface：动态图开始播放时 AM 会把 artwork_image
     *  设为 GONE（PlayerSongViewFragment 里 setVisibility(8)）。此时不能再把静态封面
     *  撬出来，否则会把 TextureView 上的动态封面整块盖住。 */
    /** 只有“真的没有可画位图”的封面才需要补静态图。自定义/动态 Drawable 的
     *  Bitmap 字段本来就是空的，不能把它当成坏图。 */
    private static boolean ipqBitmapUnavailable(android.graphics.drawable.Drawable d,
                                                android.graphics.Bitmap b) {
        if (d == null) return true;
        if (b != null && b.isRecycled()) return true;
        return d instanceof android.graphics.drawable.BitmapDrawable && b == null;
    }

    private static boolean ipqMotionArtworkActive(View dec) {
        try {
            View vs = findByIdName(dec, "video_surface");
            if (!(vs instanceof android.view.TextureView)) return false;
            android.view.TextureView tv = (android.view.TextureView) vs;
            if (!tv.isAvailable() || !tv.isShown()
                    || tv.getWidth() <= 0 || tv.getHeight() <= 0) return false;
            View ai = findByIdName(dec, "artwork_image");
            // 动态图播放时 artwork_image 被 AM 主动隐藏/移出；静态图则保持 VISIBLE。
            return ai == null || ai.getVisibility() != View.VISIBLE;
        } catch (Throwable ignore) {
            return false;
        }
    }

    /** 同一首歌一旦确认过动态封面，关闭队列的过渡帧里即使 video_surface
     *  短暂 isShown=false，也不能马上把静态 artwork_image 盖回去 ——
     *  AM 只会在动态开始时隐藏一次静态层，盖回去后不会自己再隐藏。 */
    private static String sArtMotionKey;

    /** 比 ipqMotionArtworkActive 宽松：不要求 video_surface 当前 isShown。
     *  关闭队列时 AM 可能把左栏临时设成不可见，但 TextureView 还在、这是动态封面，
     *  不能因为这一帧就判定成静态。 */
    private static boolean ipqMotionSurfaceAlive(View dec) {
        try {
            View vs = findByIdName(dec, "video_surface");
            if (!(vs instanceof android.view.TextureView)) return false;
            android.view.TextureView tv = (android.view.TextureView) vs;
            if (!tv.isAvailable() || tv.getWidth() <= 0 || tv.getHeight() <= 0) return false;
            View ai = findByIdName(dec, "artwork_image");
            return ai == null || ai.getVisibility() != View.VISIBLE;
        } catch (Throwable ignore) {
            return false;
        }
    }

    private static boolean ipqMotionDriveActive(View dec) {
        boolean active = ipqMotionArtworkActive(dec) || ipqMotionSurfaceAlive(dec);
        if (active) {
            String k = ipqSongKey(dec);
            if (k != null && k.length() > 0) sArtMotionKey = k;
            return true;
        }
        if (sArtMotionKey != null) {
            String k = ipqSongKey(dec);
            return k != null && k.equals(sArtMotionKey);
        }
        return false;
    }


    /** AM 回 SONG 后大封面有时 alpha 被压成 0，这里把它和祖先一起撬回可见。 */
    private static void ipqForceArtwork(View dec) {
        forceSheetOpaque(dec);
        View art = findByIdName(dec, "artwork_container");
        View img = findByIdName(dec, "fullplayerSongImage");
        if (art != null) {
            AmLog.i(TAG, "ipq: artwork vis=" + art.getVisibility() + " alpha=" + art.getAlpha()
                    + " talpha=" + art.getTransitionAlpha()
                    + " " + art.getWidth() + "x" + art.getHeight());
            forceVisibleChain(art);
            forceTransitionChain(art, dec);
        }
        if (img != null) {
            String dr = "?";
            try {
                if (img instanceof android.widget.ImageView) {
                    android.graphics.drawable.Drawable dd =
                            ((android.widget.ImageView) img).getDrawable();
                    dr = dd == null ? "null" : dd.getClass().getSimpleName();
                }
            } catch (Throwable ignore) {}
            AmLog.i(TAG, "ipq: artwork img vis=" + img.getVisibility()
                    + " alpha=" + img.getAlpha() + " talpha=" + img.getTransitionAlpha()
                    + " w=" + img.getWidth() + " drawable=" + dr
                    + " layer=" + img.getLayerType());
            if (img.getAlpha() < 1f) img.setAlpha(1f);
            if (img.getVisibility() != View.VISIBLE) img.setVisibility(View.VISIBLE);
            try { img.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            try {
                if (img instanceof android.widget.ImageView) {
                    android.graphics.drawable.Drawable dd =
                            ((android.widget.ImageView) img).getDrawable();
                    if (dd != null) {
                        // 重新挂一次 drawable：转场被打断时 ImageView 的渲染节点可能还停在旧状态
                        ((android.widget.ImageView) img).setImageDrawable(null);
                        ((android.widget.ImageView) img).setImageDrawable(dd);
                    }
                }
            } catch (Throwable ignore) {}
            img.invalidate();
        }
        View iv = findByIdName(dec, "artwork_image");
        if (ipqMotionDriveActive(dec)) {
            AmLog.i(TAG, "ipq: motion artwork active, keep artwork_image state");
        } else if (iv instanceof android.widget.ImageView) {
            android.widget.ImageView im = (android.widget.ImageView) iv;
            android.graphics.drawable.Drawable d = im.getDrawable();
            android.graphics.Bitmap b = ipqBitmapOf(d);
            boolean need = ipqBitmapUnavailable(d, b);
            String state;
            if (d == null) state = "null";
            else if (b == null) state = d.getClass().getSimpleName() + " bmp=null";
            else if (b.isRecycled()) state = "recycled";
            else state = "ok " + b.getWidth() + "x" + b.getHeight();
            AmLog.i(TAG, "ipq: cover img talpha=" + im.getTransitionAlpha()
                    + " alpha=" + im.getAlpha() + " w=" + im.getWidth()
                    + " drawable=" + state + " key=" + ipqSongKey(dec));
            try { im.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            if (im.getAlpha() < 1f) {
                im.setAlpha(1f);
                AmLog.i(TAG, "ipq: cover alpha -> 1");
            }
            if (im.getVisibility() != View.VISIBLE) im.setVisibility(View.VISIBLE);
            if (need && sIpqCoverBmp != null && !sIpqCoverBmp.isRecycled()) {
                String cur = ipqSongKey(dec);
                if (cur.equals(sIpqCoverKey) || sIpqCoverKey == null) {
                    // 用我们自己的拷贝重新挂上去：AM 的 Bitmap 可能已经被 recycle
                    im.setImageBitmap(sIpqCoverBmp);
                    im.setVisibility(View.VISIBLE);
                    im.setAlpha(1f);
                    im.invalidate();
                    AmLog.i(TAG, "ipq: cover restored from cache " + sIpqCoverBmp.getWidth()
                            + "x" + sIpqCoverBmp.getHeight());
                } else {
                    AmLog.i(TAG, "ipq: cover cache key mismatch cur=" + cur + " old=" + sIpqCoverKey);
                }
            }
        }
        View pc = findByIdName(dec, "player_container");
        if (pc != null) {
            try { pc.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            pc.invalidate();
        }
    }

    /** 共享元素转场残留的 transitionAlpha 只在绘制层生效，getAlpha() 看不出来。 */
    private static long sArtPatrolAt;
    private static String sArtPatrolLast = "";
    /** 这台机器没有 MEDIA_CONTENT_CONTROL，MediaSession 查询必然 SecurityException；
     *  只记一次，后面直接跳过，别每 900ms 抛一次 + 打整段堆栈。 */
    private static boolean sMediaSessionArtDenied;

    /** 冷启动直接进横屏时 AM 的封面经常不画（drawable 空 / alpha 0 / video_surface 挡着）。
     *  横屏播放态下低频巡一遍，坏了就从缓存或 MediaSession 的专辑图补回去。 */
    private static void ipqPatrolArtwork(Activity a) {
        if (a == null) return;
        View dec = a.getWindow().getDecorView();
        if (dec == null) return;
        try {
            if (ipqMotionDriveActive(dec)) {
                if (!"motion".equals(sArtPatrolLast)) {
                    sArtPatrolLast = "motion";
                    AmLog.i(TAG, "patrol: art skipped (motion artwork active)");
                }
                return;
            }
            View img = findByIdName(dec, "artwork_image");
            if (img == null || !(img instanceof android.widget.ImageView)) return;
            android.widget.ImageView iv = (android.widget.ImageView) img;
            android.graphics.drawable.Drawable d = iv.getDrawable();
            android.graphics.Bitmap b = ipqBitmapOf(d);
            boolean dtNull = (d == null);
            boolean bNull = (b == null);
            boolean bDead = (b != null && b.isRecycled());
            boolean bad = ipqBitmapUnavailable(d, b)
                    || iv.getVisibility() != View.VISIBLE
                    || iv.getAlpha() < 1f
                    || iv.getTransitionAlpha() < 1f;
            String sig = (dtNull ? "d0" : "d1") + (bNull ? "b0" : (bDead ? "br" : "b1"))
                    + " v" + iv.getVisibility() + " a" + iv.getAlpha()
                    + " t" + iv.getTransitionAlpha();
            if (!bad) {
                if (!sig.equals(sArtPatrolLast)) {
                    sArtPatrolLast = sig;
                    AmLog.i(TAG, "patrol: art ok " + sig);
                }
                return;
            }
            if (!sig.equals(sArtPatrolLast)) {
                sArtPatrolLast = sig;
                View vs = findByIdName(dec, "video_surface");
                AmLog.i(TAG, "patrol: art bad " + sig
                        + " drawable=" + (d == null ? "null" : d.getClass().getName())
                        + " bmp=" + (b == null ? "null" : (b.isRecycled() ? "recycled" : b.getWidth() + "x" + b.getHeight()))
                        + " video_surface=" + (vs == null ? "null" : ("vis" + vs.getVisibility() + " " + vs.getWidth() + "x" + vs.getHeight())));
            }
            iv.setVisibility(View.VISIBLE);
            if (iv.getAlpha() < 1f) iv.setAlpha(1f);
            try { iv.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            forceTransitionChain(iv, dec);
            forceSheetOpaque(dec);
            if (ipqBitmapUnavailable(d, b)) {
                android.graphics.Bitmap fix = null;
                if (sIpqCoverBmp != null && !sIpqCoverBmp.isRecycled()) fix = sIpqCoverBmp;
                if (fix == null) fix = ipqMediaSessionArt(a);
                if (fix != null) {
                    iv.setImageBitmap(fix);
                    iv.setVisibility(View.VISIBLE);
                    iv.setAlpha(1f);
                    try { iv.setTransitionAlpha(1f); } catch (Throwable ignore) {}
                    AmLog.i(TAG, "patrol: art restored " + fix.getWidth() + "x" + fix.getHeight()
                            + (fix == sIpqCoverBmp ? " from cache" : " from media session"));
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "patrol FAILED", t);
        }
    }

    private static android.graphics.Bitmap ipqMediaSessionArt(Activity a) {
        if (sMediaSessionArtDenied) return null;
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) a.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return null;
            java.util.List<android.media.session.MediaController> cs = msm.getActiveSessions(null);
            if (cs == null) return null;
            for (android.media.session.MediaController c : cs) {
                if (!"com.apple.android.music".equals(c.getPackageName())) continue;
                android.media.MediaMetadata md = c.getMetadata();
                if (md == null) continue;
                android.graphics.Bitmap b = md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (b == null) b = md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART);
                if (b == null) b = md.getBitmap(android.media.MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                if (b != null) return b;
            }
        } catch (Throwable t) {
            String cn = t.getClass().getName();
            if (cn.contains("SecurityException")) {
                if (!sMediaSessionArtDenied) {
                    sMediaSessionArtDenied = true;
                    AmLog.e(TAG, "media session art FAILED (permission denied, disabled)", t);
                }
            } else {
                AmLog.e(TAG, "media session art FAILED", t);
            }
        }
        return null;
    }

    /** AM 的播放 sheet 从 alpha=0 动画到 1（fragment_music_content.xml 中 player_coordinator
     *  初始 alpha=0）。pane 切换被打断时它停在中间值，整个播放页就会"蒙灰"。 */
    private static void forceSheetOpaque(View dec) {
        if (dec == null) return;
        try {
            View co = findByIdName(dec, "player_coordinator");
            if (co != null) {
                if (co.getAlpha() < 1f) {
                    float was = co.getAlpha();
                    co.setAlpha(1f);
                    AmLog.i(TAG, "sheet alpha " + was + " -> 1");
                }
                try { co.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            }
            View pc = findByIdName(dec, "player_container");
            if (pc != null) {
                if (pc.getAlpha() < 1f) pc.setAlpha(1f);
                try { pc.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            }
            View ph = findByIdName(dec, "player_fragments_host");
            if (ph != null) {
                if (ph.getVisibility() != View.VISIBLE) {
                    AmLog.i(TAG, "sheet host visibility " + ph.getVisibility() + " -> VISIBLE");
                    ph.setVisibility(View.VISIBLE);
                }
                if (ph.getAlpha() < 1f) ph.setAlpha(1f);
                try { ph.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "forceSheetOpaque FAILED", t);
        }
    }

    private static void forceTransitionChain(View v, View stop) {
        View p = v;
        for (int i = 0; i < 12 && p != null && p != stop; i++) {
            try { p.setTransitionAlpha(1f); } catch (Throwable ignore) {}
            p = p.getParent() instanceof View ? (View) p.getParent() : null;
        }
    }

    private static void forceVisibleChain(View v) {
        if (v == null) return;
        if (v.getVisibility() != View.VISIBLE) v.setVisibility(View.VISIBLE);
        if (v.getAlpha() < 1f) v.setAlpha(1f);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c.getVisibility() != View.VISIBLE) c.setVisibility(View.VISIBLE);
                if (c.getAlpha() < 1f) c.setAlpha(1f);
            }
        }
        v.requestLayout();
        v.invalidate();
    }

    /** 一次性把 host 子层和封面的祖先链打出来，定位到底是谁盖住了封面。 */
    private static void ipqDumpTree(View dec) {
        try {
            View host = findByIdName(dec, "player_fragments_host");
            if (host instanceof ViewGroup) {
                ViewGroup hg = (ViewGroup) host;
                for (int i = 0; i < hg.getChildCount(); i++) {
                    View c = hg.getChildAt(i);
                    AmLog.i(TAG, "dump host[" + i + "] " + c.getClass().getSimpleName()
                            + " " + c.getWidth() + "x" + c.getHeight()
                            + " vis=" + c.getVisibility() + " a=" + c.getAlpha()
                            + " hasArt=" + (findByIdName(c, "fullplayerSongImage") != null)
                            + " hasRv=" + (findByIdName(c, "queue_main_content") != null));
                }
            }
            View img = findByIdName(dec, "fullplayerSongImage");
            View p = img;
            for (int i = 0; i < 14 && p != null; i++) {
                int[] wl = inWin(p);
                AmLog.i(TAG, "dump img anc[" + i + "] " + p.getClass().getSimpleName()
                        + " id=" + idName(p) + " " + p.getWidth() + "x" + p.getHeight()
                        + " @" + wl[0] + "," + wl[1]
                        + " vis=" + p.getVisibility() + " a=" + p.getAlpha()
                        + " ta=" + p.getTransitionAlpha()
                        + " tx=" + p.getTranslationX() + " ty=" + p.getTranslationY()
                        + " sx=" + p.getScaleX() + " sy=" + p.getScaleY());
                p = p.getParent() instanceof View ? (View) p.getParent() : null;
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq dump FAILED", t);
        }
    }

    private static void ipqHideQueueFragment(Activity a) {
        if (a == null) return;
        try {
            Object fm = findActivityFragmentManager(a);
            java.util.List<?> list = findFragmentList(fm);
            if (list == null) return;
            for (Object f : list) {
                if (f == null) continue;
                if (!f.getClass().getName().contains("NewPlayerQueueViewFragment")) continue;
                Object v = f.getClass().getMethod("getView").invoke(f);
                if (v instanceof View && ((View) v).getVisibility() != View.GONE) {
                    if (sIpqFragViewRef == null || sIpqFragViewRef.get() != v) {
                        sIpqFragViewRef = new java.lang.ref.WeakReference<View>((View) v);
                        sIpqFragViewVis = ((View) v).getVisibility();
                    }
                    ((View) v).setVisibility(View.GONE);
                    AmLog.i(TAG, "ipq: queue fragment view -> GONE (was " + sIpqFragViewVis + ")");
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq: hide queue fragment failed", t);
        }
    }

    private static void ipqHideQueueRoot(View dec) {
        View qr = sIpqQRootRef == null ? null : sIpqQRootRef.get();
        if (qr != null) {
            View img0 = findByIdName(qr, "fullplayerSongImage");
            if (img0 != null) {
                AmLog.i(TAG, "ipq: queue root contains artwork -> skip hide (would kill cover)");
                return;
            }
        }
        if (qr != null && qr.getVisibility() != View.GONE) {
            qr.setVisibility(View.GONE);
            AmLog.i(TAG, "ipq: queue root hidden " + qr.getClass().getSimpleName()
                    + " " + qr.getWidth() + "x" + qr.getHeight());
        }
    }

    /** 确认左栏真的回到了播放页（大封面在），没回就再调一次 selectPane(SONG)。 */
    

    

    

    

    /** 快照相对当前屏幕要左移多少：让封面中心落到队列态左半边的中心。
     *  用户收起歌词时封面在整屏居中，这个位移会很大；展开歌词时只有几十像素。 */
    

    private static void startIpq(final Activity a) {
        if (a == null || sIpqOn || sIpqClosing) return;
        try {
            android.content.res.Configuration cfg = a.getResources().getConfiguration();
            if (cfg.screenWidthDp < 600) {
                AmLog.i(TAG, "ipq: skip (narrow layout wdp=" + cfg.screenWidthDp + ")");
                return;
            }
        } catch (Throwable ignore) {}
        ipqRestoreLiveArt();
        ipqResetArtworkShift(a.getWindow().getDecorView());
        sIpqOn = true;
        sIpqOpenToken++;
        sIpqTries = 0;
        sIpqPrewarmRetries = 0;
        sQueueOpen = true;
        sIpqPaneAsked = false;
        sIpqSongAsked = false;
        sIpqFinishScheduled = false;
        sIpqFinishArmed = false;
        sIpqOpenAt = android.os.SystemClock.uptimeMillis();
        sIpqPrewarmRestored = false;
        // 预热失败不能锁死整个横屏会话：点队列时清掉失败标记，重新异步预热一次。
        if (sPrewarmFailed) {
            AmLog.i(TAG, "ipq: reset failed prewarm on open");
            dropPrewarmFragment();
            sPrewarmFailed = false;
        }
        // Activity 重建后 WeakReference 仍非 null、但 root 已不在新 decor 下；1.2.1 只看
        // sPrewarmReady 会误判可用，然后 attach 到旧 View 或干脆干等。这里以“是否还挂在
        // 当前 decor 上”为准，旧的直接丢掉重建。
        View ipqDecor = a.getWindow().getDecorView();
        android.widget.FrameLayout preRoot = sPrewarmRootRef == null ? null : sPrewarmRootRef.get();
        View preRv = sPrewarmRvRef == null ? null : sPrewarmRvRef.get();
        boolean preRootAlive = preRoot != null && ipqDecor != null && attachedTo(preRoot, ipqDecor);
        boolean preRvAlive = sPrewarmReady && preRv != null && preRoot != null
                && attachedTo(preRv, preRoot);
        if ((sPrewarmReady && !preRvAlive) || (sPrewarmRootRef != null && !preRootAlive)) {
            AmLog.i(TAG, "ipq: stale prewarm on open -> reset rootAlive=" + preRootAlive
                    + " ready=" + sPrewarmReady);
            dropPrewarmFragment();
            sPrewarmFailed = false;
            preRootAlive = false;
            preRvAlive = false;
        }
        sIpqPrewarmUsed = sPrewarmReady && sPrewarmRvRef != null && sPrewarmRvRef.get() != null
                && preRootAlive;
        sIpqRepairs = 0;
        sIpqPrewarmWait = false;
        if (!sIpqPrewarmUsed) {
            // 预热还没就绪也不要退回 AM QUEUE pane。先让我们的面板开出来，
            // AM 左栏保持 SONG 活着，等预热列表长出来再挂进去。
            sIpqPrewarmWait = true;
            if (sPrewarmRootRef == null || sPrewarmRootRef.get() == null) {
                // 绝不能在点击回调里同步建 fragment：慢机上这就是几百毫秒的“卡一下”。
                ipqDecor.post(new Runnable() {
                    public void run() { prewarmQueue(a); }
                });
            }
            AmLog.i(TAG, "ipq: prewarm pending, will wait");
        }
        if (sIpqPrewarmUsed) AmLog.i(TAG, "ipq: using prewarm queue");
        if (sWide) widenQueueHost2(a, false);
        // 先量好右栏左边界（此刻还是 SONG 态，歌词列在最左边，量得准）
        sIpqLeft = a.getWindow().getDecorView().getWidth() / 2;
        View dec = a.getWindow().getDecorView();
        View lyrV = findByIdName(dec, "lyrics_main_content");
        View hostV = findByIdName(dec, "player_fragments_host");
        // 反射字段和画面可能不同步：1.1.17 就出现过字段 true、界面仍整屏，
        // 结果开队列时跳过展开、关闭后才慢慢展开。这里以封面实际位置为准。
        Boolean fieldLyrics = amppLyricsExpanded();
        boolean geoLyrics = ipqLyricsExpandedByGeometry(dec);
        sLyricsBeforeQueue = Boolean.valueOf(geoLyrics);
        AmLog.i(TAG, "ipq: lyrics before queue=" + sLyricsBeforeQueue
                + " field=" + fieldLyrics + " geo=" + geoLyrics);
        if (lyrV != null) {
            // lyrics_main_content 自身可能带内边距，直接用它的 pane 根量，面板才能把整列歌词盖住。
            View lyrPane = lyricsPaneRoot(lyrV);
            View measure = lyrPane != null ? lyrPane : lyrV;
            int[] lw = inWin(measure);
            if (lw[0] >= 900 && dec.getWidth() > 0 && lw[0] < dec.getWidth() - 400) sIpqLeft = lw[0];
        } else if (hostV != null) {
            int[] hw = inWin(hostV);
            sIpqLeft = hw[0] + hostV.getWidth() + (int) (14f
                    * dec.getResources().getDisplayMetrics().density);
        }
        if (sIpqLeft > dec.getWidth() * 0.8f) sIpqLeft = dec.getWidth() / 2;
        // 面板宽度固定为屏幕右侧 47%，不要随歌词展开/收起在 1299/1470 之间跳。
        if (dec.getWidth() > 0) sIpqLeft = Math.round(dec.getWidth() * 0.47f);
        // 预热队列已经可用：横屏下点队列按钮就只开我们自己的右栏，
        // 完全不碰 AM 的 SONG/QUEUE pane，不拍快照、不冻屏、不藏左栏。
        if (sIpqPrewarmUsed) setPrewarmVisible(true);
        if (sIpqPrewarmUsed || sIpqPrewarmWait) {
            AmLog.i(TAG, "ipq: fast open (no AM pane switch) prewarm=" + sIpqPrewarmUsed);
            ipqOpenFast(a, sIpqOpenToken);
            return;
        }
        // 预热不可用时不退回 AM QUEUE / 快照冻屏；宁可这次不开队列。
        AmLog.i(TAG, "ipq: prewarm unavailable, skip open (no AM pane switch)");
        sIpqOn = false;
        sQueueOpen = false;
}

    private static boolean sIpqSongAsked;
    private static boolean sIpqPrewarmRestored;

    /** 占位字要等列表真的长出第一行再撤，否则会先露出一块空黑，过一秒才"啪"地填满。 */
    /** 原生那条「队列 / 清除」是 AM 自己的分段标题，必须保留。
     *  但它原来是在 2772 宽的父容器里量的，搬到右栏后宽度没重算，「清除」会被右边缘裁掉一半。
     *  这里只做宽度的重新贴合，不动文案、不动可见性。 */
    /** 1.6.45：清掉通栏细线。只认 android.view.View 本体 + 高度<=5dp + 有背景，
     *  子类（ProgressBar 等）和其它控件一律不碰。返回隐藏了几个。 */
    private static int hideHairlines(View root, String why) {
        int n = 0;
        if (root == null) return 0;
        java.util.ArrayDeque<View> q = new java.util.ArrayDeque<View>();
        q.add(root);
        int guard = 0;
        while (!q.isEmpty() && guard++ < 4000) {
            View v = q.poll();
            if (v == null) continue;
            try {
                if (v.getClass() == View.class) {
                    int h = v.getHeight();
                    if (h <= 0 && v.getLayoutParams() != null) h = v.getLayoutParams().height;
                    if (h > 0 && h <= Math.round(5f * v.getResources().getDisplayMetrics().density)
                            && v.getBackground() != null) {
                        if (v.getVisibility() != View.GONE) {
                            v.setVisibility(View.GONE);
                            n++;
                            AmLog.i(TAG, "ipq: hairline gone why=" + why + " h=" + h
                                    + " bg=" + v.getBackground().getClass().getSimpleName());
                        }
                        continue;
                    }
                }
            } catch (Throwable ignore) {
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i));
            }
        }
        return n;
    }

    private static void styleQueueSections(View rv) {
        try {
            View root = rv;
            for (int i = 0; i < 6 && root.getParent() instanceof View; i++) {
                root = (View) root.getParent();
            }
            View header = findByIdName(root, "sticky_header_container");
            if (header == null) header = findByIdName(root, "sticky_header_clip_container");
            if (header == null) {
                AmLog.i(TAG, "ipq: sticky header not found");
                return;
            }
            int before = header.getWidth();
            for (int i = 0; i < 3; i++) {
                ViewGroup.LayoutParams lp = header.getLayoutParams();
                if (lp == null) break;
                if (lp.width != android.view.ViewGroup.LayoutParams.MATCH_PARENT) {
                    lp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
                    header.setLayoutParams(lp);
                }
                header.requestLayout();
                header = header.getParent() instanceof View ? (View) header.getParent() : header;
                if (header == rv) break;
            }
            rv.requestLayout();
            // 1.6.45：吸顶条被我们拉成整列宽之后，它下面那条 1~2dp 的分隔线也从"局部短横"
            // 变成一条横跨整个右栏的通栏线，很刺眼。这里只清掉这种真正的细线：
            // 必须是 android.view.View 本体（不含子类）、高度 <= 5dp、带背景，避免误伤进度条之类。
            int killed = hideHairlines(header, "sticky") + hideHairlines(rv, "list");
            AmLog.i(TAG, "ipq: hairlines hidden n=" + killed);
            AmLog.i(TAG, "ipq: sticky header widen " + before + " -> "
                    + (findByIdName(root, "sticky_header_container") == null ? "?"
                       : String.valueOf(findByIdName(root, "sticky_header_container").getWidth())));
        } catch (Throwable t) {
            AmLog.i(TAG, "ipq: styleQueueSections failed " + t);
        }
    }

    private static void ipqRemovePlaceholderWhenReady(final android.widget.LinearLayout col,
                                                      final View rv, final View dec) {
        if (col == null) return;
        final int[] tries = new int[]{0};
        final Runnable task = new Runnable() {
            public void run() {
                if (sIpqCol == null || sIpqCol.get() != col) return;
                int n = (rv instanceof android.view.ViewGroup)
                        ? ((android.view.ViewGroup) rv).getChildCount() : 0;
                // RecyclerView 还没完成第一次 layout 时 childCount 是 0，但 adapter 里
                // 已经有歌；这时也应该撤占位字，否则会一直停在“载入播放队列…”。
                if (n <= 0) n = ipqAdapterCount(rv);
                if (n > 0) {
                    ipqRemovePlaceholder(col);
                    AmLog.i(TAG, "ipq: placeholder removed (rows=" + n + ")");
                    if (sIpqPrewarmUsed) ipqFinishRestorePrewarm(dec);
                    return;
                }
                tries[0]++;
                if (tries[0] > 25) {
                    ipqRemovePlaceholder(col);
                    AmLog.i(TAG, "ipq: placeholder removed (timeout)");
                    if (sIpqPrewarmUsed) ipqFinishRestorePrewarm(dec);
                    return;
                }
                col.postDelayed(this, 100);
            }
        };
        col.post(task);
    }

    private static int ipqAdapterCount(View rv) {
        try {
            Object ad = rv.getClass().getMethod("getAdapter").invoke(rv);
            if (ad == null) return 0;
            Object n = ad.getClass().getMethod("getItemCount").invoke(ad);
            return n instanceof Integer ? (Integer) n : 0;
        } catch (Throwable ignore) {}
        return 0;
    }

    /** 加载失败时不能只把 sIpqOn 置 false 留个空白面板：必须把占位字改成可理解的错误。 */
    private static void ipqShowQueueError(String msg) {
        try {
            android.widget.LinearLayout col = sIpqCol == null ? null : sIpqCol.get();
            if (col == null) return;
            View ph = col.findViewWithTag("ipq_loading");
            if (ph instanceof android.widget.TextView) {
                ((android.widget.TextView) ph).setText(msg);
                ((android.widget.TextView) ph).setClickable(false);
            }
            AmLog.i(TAG, "ipq: error shown msg=" + msg);
        } catch (Throwable ignore) {}
    }

    private static void ipqFinishRestorePrewarm(View dec) {
        if (!sIpqOn || sIpqPrewarmRestored) return;
        sIpqPrewarmRestored = true;
        setPrewarmVisible(false);
        restoreFloatButtons();
        ipqShowLiveLeft(dec);
        ipqForceArtwork(dec);
        AmLog.i(TAG, "ipq: prewarm restore (left already SONG)");
    }

    private static void ipqRemovePlaceholder(android.widget.LinearLayout col) {
        if (col == null) return;
        View ph = col.findViewWithTag("ipq_loading");
        if (ph != null) col.removeView(ph);
    }

    /** 列表已在我们侧栏里，排队把 AM 切回 SONG（只排一次）。 */
    

    /** 抓队列失败时把 fragment / host 结构打出来，定位是 AM 没造队列页还是我们找错位置。 */
    private static void logQueueDiag(Activity act, View dec) {
        try {
            View host = findByIdName(dec, "player_fragments_host");
            if (host instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) host;
                StringBuilder sb = new StringBuilder("diag host n=" + g.getChildCount());
                for (int i = 0; i < g.getChildCount() && i < 4; i++) {
                    View c = g.getChildAt(i);
                    sb.append(" [").append(c.getClass().getSimpleName())
                            .append(" id=").append(idName(c))
                            .append(" ").append(c.getWidth()).append("x").append(c.getHeight())
                            .append(" vis=").append(c.getVisibility()).append("]");
                }
                AmLog.i(TAG, sb.toString());
            } else {
                AmLog.i(TAG, "diag host=null");
            }
            Object fm = act.getClass().getMethod("getSupportFragmentManager").invoke(act);
            if (fm != null) {
                Object list = fm.getClass().getMethod("getFragments").invoke(fm);
                if (list instanceof java.util.List) {
                    java.util.List<?> l = (java.util.List<?>) list;
                    StringBuilder sb = new StringBuilder("diag frags=" + l.size());
                    for (int i = 0; i < l.size() && i < 6; i++) {
                        Object fr = l.get(i);
                        if (fr == null) continue;
                        View fv = null;
                        try {
                            fv = (View) fr.getClass().getMethod("getView").invoke(fr);
                        } catch (Throwable ignore) {}
                        sb.append(" [").append(fr.getClass().getSimpleName())
                                .append(" id=").append(fv == null ? "-" : idName(fv))
                                .append(" vis=").append(fv == null ? "-" : String.valueOf(fv.getVisibility()))
                                .append(" ").append(fv == null ? "-" : (fv.getWidth() + "x" + fv.getHeight()))
                                .append("]");
                    }
                    AmLog.i(TAG, sb.toString());
                }
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "diag FAILED", t);
        }
    }

    /** 1.6.40：面板内容退化时，把当前预热实例整个换掉再挂一次。 */
    private static void ipqRebuildQueue(final Activity act, final View dec) {
        if (act == null || dec == null) return;
        final int token = sIpqOpenToken;
        try {
            View old = sPrewarmRvRef == null ? null : sPrewarmRvRef.get();
            if (old != null && old.getParent() instanceof ViewGroup) {
                ((ViewGroup) old.getParent()).removeView(old);
            }
            View sh = sIpqStickyRef == null ? null : sIpqStickyRef.get();
            if (sh != null && sh.getParent() instanceof ViewGroup) {
                ((ViewGroup) sh.getParent()).removeView(sh);
            }
            sIpqStickyRef = null;
            dropPrewarmFragment();
            sPrewarmFailed = false;
            sIpqPrewarmUsed = false;
            sIpqTries = 0;
            prewarmQueue(act);
            AmLog.i(TAG, "rebuild: prewarm restarted");
            dec.postDelayed(new Runnable() {
                public void run() {
                    if (token != sIpqOpenToken || !sIpqOn) return;
                    sIpqPrewarmUsed = sPrewarmReady && sPrewarmRvRef != null
                            && sPrewarmRvRef.get() != null;
                    AmLog.i(TAG, "rebuild: re-attach used=" + sIpqPrewarmUsed
                            + " ready=" + sPrewarmReady);
                    ipqAttach(act, token);
                }
            }, 500L);
        } catch (Throwable t) {
            AmLog.e(TAG, "rebuild FAILED", t);
        }
    }

    private static void ipqAttach(final Activity a, final int token) {
        if (token != sIpqOpenToken || !sIpqOn) return;
        final Activity act = a == null ? sActivity : a;
        if (act == null) { sIpqOn = false; return; }
        final View dec = act.getWindow().getDecorView();
        if (dec == null) { sIpqOn = false; return; }
        if (!ipqEnsurePanel(act)) { sIpqOn = false; return; }
        final android.widget.LinearLayout col = sIpqCol == null ? null : sIpqCol.get();
        if (col == null) { sIpqOn = false; return; }
        // 1.2.15：只认我们自己预热出来的队列列表。绝不再 findByIdName 找原生队列，
        // 也绝不 amppSelectPane("QUEUE")——那会把 AM 的原生 QUEUE pane 召回来，
        // 关掉侧栏后它就透明地压在播放页上，露“历史记录/继续播放”。
        final View rv = sIpqPrewarmUsed
                ? (sPrewarmRvRef == null ? null : sPrewarmRvRef.get())
                : null;
        if (rv == null) {
            AmLog.i(TAG, "ipq: prewarm rv not ready, refuse native fallback");
            if (sPrewarmFailed) {
                ipqShowQueueError("队列加载失败，请关闭面板后重试");
                return;
            }
            if (sIpqTries++ < 60) {
                dec.postDelayed(new Runnable() {
                    public void run() { ipqAttach(act, token); }
                }, 100L);
            } else {
                ipqShowQueueError("队列加载失败，请关闭面板后重试");
            }
            return;
        }
        if (prewarmDeadFor(rv, act)) {
            // 走到这里就说明预热的列表是旧 Activity 的：绝不能 addView 进新窗口。
            purgeDeadPrewarm("attach");
            AmLog.i(TAG, "ipq: refuse attaching dead prewarm");
            if (sIpqTries++ < 40) {
                final Activity fa = act;
                final int ft = token;
                dec.postDelayed(new Runnable() {
                    public void run() { ipqAttach(fa, ft); }
                }, 200L);
            } else {
                ipqShowQueueError("队列加载失败，请关闭面板后重试");
            }
            return;
        }
        try {
            if (!sIpqPrewarmUsed) {
            // rv 还挂在原生队列面板里：先藏掉面板内的「历史记录/清除」，并夹紧它的绘制范围
            View panel = rv;
            for (int i = 0; i < 7; i++) {
                if (!(panel.getParent() instanceof View)) break;
                panel = (View) panel.getParent();
                if (findByIdName(panel, "header_history_container") != null) break;
                if (panel.getWidth() >= 1000 && panel.getHeight() >= 800) break;
            }
            View hist = findByIdName(panel == null ? dec : panel, "header_history_container");
            if (hist == null) hist = findByIdName(panel == null ? dec : panel,
                    "sticky_header_clip_container");
            if (hist != null && sIpqHist == null) {
                sIpqHist = new java.lang.ref.WeakReference<View>(hist);
                sIpqHistVis = hist.getVisibility();
                hist.setVisibility(View.GONE);
            }
            if (panel != null && panel != col && sIpqPanelRef == null
                    && panel instanceof ViewGroup) {
                ViewGroup pg = (ViewGroup) panel;
                sIpqPanelRef = new java.lang.ref.WeakReference<ViewGroup>(pg);
                sIpqPanelClipC = pg.getClipChildren();
                sIpqPanelClipTP = pg.getClipToPadding();
                pg.setClipChildren(true);
                pg.setClipToPadding(true);
            }
            }

            ipqRemovePlaceholderWhenReady(col, rv, dec);

            if (sIpqRvParent == null && rv.getParent() instanceof ViewGroup) {
                sIpqRvParent = new java.lang.ref.WeakReference<ViewGroup>((ViewGroup) rv.getParent());
            }
            if (!sIpqPrewarmUsed) ipqComputeQueueRoot(dec, col);

            Object cur = rv.getParent();
            if (cur != col) {
                if (cur instanceof ViewGroup) {
                    ViewGroup op = (ViewGroup) cur;
                    sIpqRvParent = new java.lang.ref.WeakReference<ViewGroup>(op);
                    sIpqRvIdx = op.indexOfChild(rv);
                    sIpqRvLp = rv.getLayoutParams();
                    sIpqMovingRv = true;
                    try {
                        op.removeView(rv);
                    } finally {
                        sIpqMovingRv = false;
                    }
                } else if (cur != null) {
                    // 非 ViewGroup 的 parent 拿不下来，继续 addView 会抛
                    // “child already has a parent”，然后留下永久载入中。
                    AmLog.i(TAG, "ipq: rv parent is not ViewGroup " + cur.getClass().getName());
                    ipqShowQueueError("队列加载失败，请关闭面板后重试");
                    sIpqOn = false;
                    return;
                }
                rv.setBackgroundColor(0x00000000);
                col.addView(rv, new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                // 「历史记录 / 清除」这条是吸顶条，在 RecyclerView 外面（fragment 根视图的
                // sticky_header_container 里），只搬列表就会把它丢掉。一起搬到列表上面。
                try {
                    Object qf = sPrewarmFragRef == null ? null : sPrewarmFragRef.get();
                    View fv = qf == null ? null : fragViewOf(qf);
                    View sh = fv == null ? null : findRaw(fv, "sticky_header_container");
                    if (sh == null && fv != null) sh = findRaw(fv, "sticky_header_clip_container");
                    View prevSh = sIpqStickyRef == null ? null : sIpqStickyRef.get();
                    if (sh != null && sh == prevSh && sh.getParent() == col) {
                        AmLog.i(TAG, "ipq: sticky already in panel");
                        sh = null;
                    }
                    if (sh != null && sh != rv && sh.getParent() instanceof ViewGroup) {
                        ViewGroup sp0 = (ViewGroup) sh.getParent();
                        sIpqStickyParent = new java.lang.ref.WeakReference<ViewGroup>(sp0);
                        sIpqStickyIdx = sp0.indexOfChild(sh);
                        sIpqStickyLp = sh.getLayoutParams();
                        sIpqStickyRef = new java.lang.ref.WeakReference<View>(sh);
                        sp0.removeView(sh);
                        android.widget.LinearLayout.LayoutParams hlp =
                                new android.widget.LinearLayout.LayoutParams(
                                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                        // col 的第 0 个孩子是面板自己的标题条（播放队列 / 清除 / ×），
                        // 吸顶条必须插在它下面，插到 0 就会把「历史记录」顶到「播放队列」上面。
                        int hIdx = col.getChildCount() < 1 ? 0 : 1;
                        col.addView(sh, hIdx, hlp);
                        sh.setVisibility(View.VISIBLE);
                        AmLog.i(TAG, "ipq: sticky header moved size=" + sh.getWidth() + "x" + sh.getHeight()
                                + " labels=" + textsOf(sh, 8));
                        // 这条吸顶条在原生页面里靠 translationY + 裁切做「顶上去/被挤走」的动画，
                        // 搬到面板固定槽位后就会变成文字被切一半、还留一条分割线。
                        // 这里把它钉死：位移恒 0、不裁切、隐藏内部细分隔线。
                        final View shPin = sh;
                        final float dpPin = sh.getResources().getDisplayMetrics().density;
                        sh.post(new Runnable() {
                            public void run() {
                                try {
                                    shPin.setTranslationY(0f);
                                    if (shPin instanceof ViewGroup) {
                                        ViewGroup sg = (ViewGroup) shPin;
                                        sg.setClipChildren(false);
                                        sg.setClipToPadding(false);
                                        int hid = hideThinLines(sg, dpPin);
                                        AmLog.i(TAG, "ipq: sticky pinned hid=" + hid + " "
                                                + stickyTree(shPin));
                                    }
                                } catch (Throwable ignore) {}
                            }
                        });
                    } else {
                        AmLog.i(TAG, "ipq: sticky header missing sh=" + sh + " fv=" + fv);
                    }
                } catch (Throwable t) {
                    AmLog.i(TAG, "ipq: sticky move failed " + t);
                }
                if (sIpqPrewarmUsed) setPrewarmVisible(false);
                // 抢过来的 RecyclerView 还带着原来 2772x579 的测量尺寸，塞进 1469 宽的右栏后
                // 宽度比栏还宽、高度只有半截，列表被裁掉一大块。这里按右栏尺寸强制重测一次。
                final View rvFix = rv;
                final android.widget.LinearLayout colFix = col;
                col.post(new Runnable() {
                    public void run() {
                        try {
                            int cw = colFix.getWidth();
                            int ch = colFix.getHeight();
                            if (cw <= 0 || ch <= 0) return;
                            // 1.6.52：以前这里直接 layout(0, 0, cw, h)，等于把列表钉死在 col 顶部，
                            // 面板标题「播放队列」和吸顶条「历史记录/清除」就被列表整个盖住了。
                            // 现在按"列表上面那些兄弟的实际高度"算真实 top 再放。
                            int top = 0;
                            int idxRv = colFix.indexOfChild(rvFix);
                            for (int i = 0; i < idxRv; i++) {
                                View c = colFix.getChildAt(i);
                                if (c != null && c.getVisibility() != View.GONE) {
                                    int hh = c.getMeasuredHeight() > 0 ? c.getMeasuredHeight() : c.getHeight();
                                    top += hh;
                                }
                            }
                            int avail = ch - top;
                            if (avail <= 0) avail = ch;
                            rvFix.measure(View.MeasureSpec.makeMeasureSpec(cw, View.MeasureSpec.EXACTLY),
                                    View.MeasureSpec.makeMeasureSpec(avail, View.MeasureSpec.AT_MOST));
                            rvFix.layout(0, top, cw, top + rvFix.getMeasuredHeight());
                            AmLog.i(TAG, "ipq: rv remeasured " + rvFix.getWidth() + "x" + rvFix.getHeight()
                                    + " top=" + top + " col=" + cw + "x" + ch);
                            AmLog.i(TAG, "ipq: labels now " + textsOf(rvFix, 24));
                        } catch (Throwable t) {
                            AmLog.i(TAG, "ipq: remeasure failed " + t);
                        }
                    }
                });
            }
            // 从预热 fragment 里把 RecyclerView 摘出来后，AM 的 RecyclerView 可能还停在
            // 旧的 2772 测量尺寸/空绑定状态；重新挂一次 adapter 强制重绑，避免面板一片空白。
            try {
                rv.setVisibility(View.VISIBLE);
                Object ad = rv.getClass().getMethod("getAdapter").invoke(rv);
                if (ad != null) {
                    Class<?> adCls = Class.forName(
                            "androidx.recyclerview.widget.RecyclerView$Adapter",
                            false, rv.getClass().getClassLoader());
                    Method sa = rv.getClass().getMethod("setAdapter", adCls);
                    sa.invoke(rv, new Object[]{null});
                    sa.invoke(rv, ad);
                    rv.getClass().getMethod("scrollToPosition", Integer.TYPE)
                            .invoke(rv, 0);
                    int n = (Integer) ad.getClass().getMethod("getItemCount").invoke(ad);
                    AmLog.i(TAG, "ipq: rv adapter rebound items=" + n);
                }
            } catch (Throwable ignore) {}

            hideFloatButtons(dec);

            // 列表抢到手后不要立刻切 SONG：冷启动首开会打断队列页的首次布局/图片绑定。
            // 等侧栏里真的长出第一行再切，等待期间由全屏快照 + 占位字撑住。
            AmLog.i(TAG, "ipq: rv attached " + rv.getWidth() + "x" + rv.getHeight());
            styleQueueSections(rv);
            // 1.6.31：每次打开打一行对号日志。退化时把这一行和好的一行并排看，
            // 差在 items / kids / fragView 哪一项，就是漏还的那一处。
            startFrostPoll(act);
            final View rvDiag = rv;
            final int diagSeq = ++sIpqSeq;
            dec.postDelayed(new Runnable() {
                public void run() {
                    try {
                        Object qf = sPrewarmFragRef == null ? null : sPrewarmFragRef.get();
                        View fv = qf == null ? null : fragViewOf(qf);
                        View sh = sIpqStickyRef == null ? null : sIpqStickyRef.get();
                        AmLog.i(TAG, "diag open#" + diagSeq
                                + " rv=" + rvDiag.getWidth() + "x" + rvDiag.getHeight()
                                + " kids=" + (rvDiag instanceof ViewGroup
                                ? ((ViewGroup) rvDiag).getChildCount() : -1)
                                + " items=" + adapterItemCount(rvDiag)
                                + " vis=" + rvDiag.getVisibility()
                                + " reuse=" + sIpqPrewarmUsed
                                + " frag=" + (qf == null ? "null"
                                : Integer.toHexString(System.identityHashCode(qf)))
                                + " synthetic=" + isSyntheticFragment(qf)
                                + " fragView=" + (fv == null ? "null"
                                : fv.getWidth() + "x" + fv.getHeight() + "/vis" + fv.getVisibility())
                                + " sticky=" + (sh == null ? "null" : String.valueOf(sh.getVisibility()))
                                + " labels=" + textsOf(rvDiag, 12));
                        // 1.6.40：退化 = 列表只剩历史记录 + AM 的「队列中无音乐」占位，
                        // 当前正在播的歌根本不在里面。这种实例不会自己刷新，只能重建。
                        int items = adapterItemCount(rvDiag);
                        String lab = textsOf(rvDiag, 16);
                        if (items <= 3 && lab != null && lab.contains("队列中无音乐")
                                && sIpqRepairs < 2 && sIpqOn) {
                            sIpqRepairs++;
                            AmLog.i(TAG, "diag open#" + diagSeq + " DEGENERATE items=" + items
                                    + " -> rebuild #" + sIpqRepairs);
                            ipqRebuildQueue(act, dec);
                        }
                    } catch (Throwable t) {
                        AmLog.i(TAG, "diag open#" + diagSeq + " failed " + t);
                    }
                }
            }, 500L);
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq attach FAILED " + t, t);
            // 面板已经挂在 DecorView 上了，不能只把 sIpqOn 置 false 就走：
            // 那样会留下永久“载入播放队列…”的空白面板。
            if (sIpqTries < 2 && act != null) {
                final Activity retryAct = act;
                final int retryToken = token;
                sIpqTries++;
                AmLog.i(TAG, "ipq attach retry #" + sIpqTries + " in 260ms");
                try {
                    if (dec != null) {
                        dec.postDelayed(new Runnable() {
                            public void run() {
                                if (!sIpqOn) return;
                                try {
                                    ipqAttach(retryAct, retryToken);
                                } catch (Throwable ignore) {
                                }
                            }
                        }, 260L);
                        return;
                    }
                } catch (Throwable ignore) {
                }
            }
            ipqShowQueueError("队列加载失败，请关闭面板后重试");
            sIpqOn = false;
        }
    }

    /** 面板滑入时先把歌词文字透明掉，借 AM++ 的展开布局把左栏推左；
     *  等面板完全盖住右栏再恢复透明度，这样滑入途中不会露出歌词。 */
    private static void ipqForceLyricsHidden(final Activity a, final int token,
                                             final long untilMs) {
        if (a == null) return;
        final View dec = a.getWindow().getDecorView();
        if (dec == null) return;
        View lyr = findByIdName(dec, "lyrics_main_content");
        if (lyr != null) lyr.setAlpha(0f);
        if (sIpqClosing) return;
        if (android.os.SystemClock.uptimeMillis() >= untilMs
                || !sIpqOn || sIpqOpenToken != token) {
            if (lyr != null) lyr.setAlpha(1f);
            return;
        }
        dec.postDelayed(new Runnable() {
            public void run() { ipqForceLyricsHidden(a, token, untilMs); }
        }, 40L);
    }

    private static void ipqRestoreLyricsAlpha() {
        try {
            Activity a = sActivity;
            if (a == null) return;
            View lyr = findByIdName(a.getWindow().getDecorView(), "lyrics_main_content");
            if (lyr != null) lyr.setAlpha(1f);
        } catch (Throwable ignore) {}
    }

    private static void ipqHideLyricsOnce() {
        try {
            Activity a = sActivity;
            if (a == null) return;
            View lyr = findByIdName(a.getWindow().getDecorView(), "lyrics_main_content");
            if (lyr != null) lyr.setAlpha(0f);
        } catch (Throwable ignore) {}
    }

    /** 立刻搭起我们自己的深色侧栏（header + 列表槽），点下去就有 UI，不等 AM。 */
    /** AM++（dev.amenhancer.module）的液态玻璃会在播放页塞一个 GlassHostView。
     *  它在同一块区域也会做模糊/上色，我们再叠一层磨砂就是双重模糊，容易糊成一团。
     *  这里只按类名探测，不依赖它的任何类（它改了我们也不至于崩）。 */
    private static boolean hasGlassOverlay(View dec) {
        try {
            java.util.ArrayList<View> q = new java.util.ArrayList<View>();
            q.add(dec);
            int guard = 0;
            while (!q.isEmpty() && guard++ < 6000) {
                View v = q.remove(0);
                String cn = v.getClass().getName();
                if (cn.contains("GlassHostView") || cn.contains("amenhancer.glass")) return true;
                if (v instanceof ViewGroup) {
                    ViewGroup g = (ViewGroup) v;
                    for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i));
                }
            }
        } catch (Throwable ignore) {}
        return false;
    }

    private static boolean ipqEnsurePanel(Activity a) {
        if (sIpqCol != null && sIpqCol.get() != null && sIpqOv != null && sIpqOv.get() != null) {
            return true;
        }
        Activity act = a == null ? sActivity : a;
        if (act == null) return false;
        final View dec = act.getWindow().getDecorView();
        if (dec == null) return false;
        try {
            // 面板直接挂 DecorView 最上层：AM 的歌词/队列 fragment 在 sheet 里是后画的，
            // 挂在 sheet 里会被它们以低透明度盖出一层"鬼影"文字。
            ViewGroup target = dec instanceof ViewGroup ? (ViewGroup) dec : null;
            if (target == null) { AmLog.i(TAG, "ipq: no decor"); return false; }
            int sw = dec.getWidth();
            int sh = dec.getHeight();
            int insetTop = 0;
            try {
                android.view.WindowInsets ins = dec.getRootWindowInsets();
                if (ins != null) {
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        insetTop = ins.getInsets(android.view.WindowInsets.Type.statusBars()).top;
                    } else {
                        insetTop = ins.getSystemWindowInsetTop();
                    }
                }
            } catch (Throwable ignore) {}
            android.content.Context ctx = dec.getContext();
            float d = dec.getResources().getDisplayMetrics().density;

            int left = sIpqLeft;
            if (left <= 0 || left > sw * 0.8f) left = sw / 2;
            int colW = sw - left;

            final int fg = 0xFFFFFFFF;
            int accent = 0xFFFF453A;
            int sub = 0x8CFFFFFF;

            android.widget.FrameLayout ov = new android.widget.FrameLayout(ctx);
            // 1.5.0：自绘侧栏直接用磨砂玻璃（当前封面模糊 + 压暗），取不到封面才退回灰渐变。
            float r = 24f * d;
            // 1.6.42：以前这里一看到 AM++ 有玻璃层就退回灰渐变，等下一个 tick 再把磨砂材质盖上去，
            // 于是每次打开都先看到 1~2 秒的灰底。磨砂是不透明材质、画在 decor 最上层，
            // 和底下有没有玻璃层无关，直接一次到位。
            boolean glassPeers = hasGlassOverlay(dec);
            boolean frosted = applyFrostedPanel(ov, act, r, d);
            AmLog.i(TAG, "ipq: panel bg frosted=" + frosted + " glassPeers=" + glassPeers);
            if (!frosted) {
                android.graphics.drawable.GradientDrawable gd =
                        new android.graphics.drawable.GradientDrawable(
                                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                                new int[]{0xFF505052, 0xFF38383A});
                gd.setCornerRadii(new float[]{r, r, 0f, 0f, 0f, 0f, r, r});
                gd.setStroke((int) (1f * d), 0x1FFFFFFF);
                ov.setBackground(gd);
                ov.setClipToOutline(true);
            }
            // 面板是 DecorView 最上层；空白区域也必须吃掉触摸，否则列表没挂上时
            // 点击会穿透到后面的歌词/播放控件。
            ov.setClickable(true);
            ov.setFocusable(true);
            android.widget.FrameLayout.LayoutParams f =
                    new android.widget.FrameLayout.LayoutParams(colW, sh);
            f.leftMargin = left;
            f.topMargin = 0;
            target.addView(ov, f);

            android.widget.LinearLayout col = new android.widget.LinearLayout(ctx);
            col.setOrientation(android.widget.LinearLayout.VERTICAL);
            if (insetTop > 0) col.setPadding(0, insetTop, 0, 0);
            AmLog.i(TAG, "ipq: panel " + sw + "x" + sh + " insetTop=" + insetTop);
            ov.addView(col, new android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));

            android.widget.LinearLayout hdr = new android.widget.LinearLayout(ctx);
            hdr.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            hdr.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int pad = (int) (26f * d);
            hdr.setPadding(pad, 0, (int) (18f * d), 0);

            android.widget.TextView title = new android.widget.TextView(ctx);
            title.setText("播放队列");
            title.setTextColor(fg);
            title.setTextSize(17f);
            title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
            hdr.addView(title, new android.widget.LinearLayout.LayoutParams(0,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            // 1.6.45：去掉头部右侧的“清除”。列表里已经有一个“历史记录/清除”，两个同名按钮
            // 作用域完全不同（一个是清空整个播放队列，一个是清历史），并排出现极易误触，
            // 而且这个是自绘的，和原生那一行不是一个风格。关闭按钮保留。
            android.widget.TextView cls = new android.widget.TextView(ctx);
            cls.setText("✕");
            cls.setTextColor(sub);
            cls.setTextSize(17f);
            cls.setPadding((int) (12f * d), (int) (8f * d), (int) (2f * d), (int) (8f * d));
            cls.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { closeIpq(); }
            });
            hdr.addView(cls, new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT));

            col.addView(hdr, new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, (int) (58f * d)));

            View divider = new View(ctx);
            divider.setBackgroundColor(0x14FFFFFF);
            col.addView(divider, new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, (int) (1f * d)));

            android.widget.TextView ph = new android.widget.TextView(ctx);
            ph.setTag("ipq_loading");
            ph.setText("载入播放队列…");
            ph.setTextColor(sub);
            ph.setTextSize(15f);
            ph.setGravity(android.view.Gravity.CENTER);
            col.addView(ph, new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            sIpqOv = new java.lang.ref.WeakReference<android.widget.FrameLayout>(ov);
            sIpqCol = new java.lang.ref.WeakReference<android.widget.LinearLayout>(col);

            // 照搬原生歌词展开的观感：面板停在最终位置，和左栏一起做约 280ms 的线性过渡。
            // AM++ 展开歌词会直接把左栏切到半屏布局，所以先记下旧的封面位置，
            // 等新布局画出来之前把播放页容器反向位移钉住，再从旧位置线性推回去。
            ov.setAlpha(0f);
            ov.setClipChildren(true);
            col.setTranslationX(0f);
            ov.setTranslationX(0f);
            ov.bringToFront();
            if (!Boolean.TRUE.equals(sLyricsBeforeQueue)) {
                ipqForceLyricsHidden(act, sIpqOpenToken,
                        android.os.SystemClock.uptimeMillis() + 520L);
                final int fromCenter = ipqCoverCenter(dec);
                if (fromCenter > 0) sIpqFullCenter = fromCenter;
                boolean ok = amppSetLyricsExpanded(true, true);
                AmLog.i(TAG, "ipq: expand on open ok=" + ok + " from=" + fromCenter);
            }
            ov.animate().alpha(1f).setDuration(280L)
                    .setInterpolator(new android.view.animation.LinearInterpolator())
                    .start();
            // 看门狗：预热/挂载如果卡住，不能让用户无限看“载入播放队列…”。
            // 3 秒后检查占位字是否还在，并把当前预热状态写进日志。
            final android.widget.LinearLayout wcol = col;
            final int panelToken = sIpqOpenToken;
            dec.postDelayed(new Runnable() {
                public void run() {
                    try {
                        if (!sIpqOn || sIpqOpenToken != panelToken
                                || sIpqCol == null || sIpqCol.get() != wcol) return;
                        View ph = wcol.findViewWithTag("ipq_loading");
                        if (ph == null) return;
                        View rv = sIpqPrewarmUsed && sPrewarmRvRef != null
                                ? sPrewarmRvRef.get() : findByIdName(dec, "queue_main_content");
                        int rows = rv instanceof ViewGroup ? ((ViewGroup) rv).getChildCount() : 0;
                        int items = rv == null ? 0 : ipqAdapterCount(rv);
                        AmLog.i(TAG, "ipq: watchdog prewarmReady=" + sPrewarmReady
                                + " used=" + sIpqPrewarmUsed + " rv=" + (rv != null)
                                + " rows=" + rows + " items=" + items);
                        if (rv != null && (rows > 0 || items > 0)) {
                            ipqRemovePlaceholder(wcol);
                            if (sIpqPrewarmUsed) ipqFinishRestorePrewarm(dec);
                        } else {
                            ipqShowQueueError("队列加载失败，请关闭面板后重试");
                        }
                    } catch (Throwable ignore) {}
                }
            }, 3000L);
            AmLog.i(TAG, "ipq: panel shown at " + left + " col=" + colW + "x" + sh);
            return true;
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq panel FAILED", t);
            return false;
        }
    }

    private static boolean sIpqClosing;
    private static int sIpqFullCenter = 0;
    private static long sIpqReturnAnimUntil = 0L;

    private static boolean ipqReturnAnimating() {
        return SystemClock.uptimeMillis() < sIpqReturnAnimUntil;
    }

    private static int ipqCoverCenter(View dec) {
        try {
            View art = findByIdName(dec, "fullplayerSongImage");
            if (art == null || art.getWidth() <= 0) return -1;
            int[] loc = new int[2];
            art.getLocationInWindow(loc);
            return loc[0] + art.getWidth() / 2;
        } catch (Throwable ignore) {}
        return -1;
    }

    /** 只认 music_player 的整页根，不认某个单独被 AM 平移的封面容器。
     *  否则封面动了、标题/进度条没动，打开队列时下面的组件会自己走一套。 */
    private static View ipqFindPlayerMover(View dec) {
        try {
            View art = findByIdName(dec, "fullplayerSongImage");
            View host = findByIdName(dec, "player_fragments_host");
            View pageRoot = null;
            View v = art;
            for (int i = 0; v != null && i < 14; i++) {
                if (v != art && "player_container".equals(idName(v))) {
                    pageRoot = v;
                    break;
                }
                ViewParent p = v.getParent();
                if (!(p instanceof View)) break;
                v = (View) p;
            }
            if (pageRoot != null && pageRoot.getWidth() > 0) {
                AmLog.i(TAG, "ipq: mover=player_container tx=" + pageRoot.getTranslationX()
                        + " w=" + pageRoot.getWidth());
                return pageRoot;
            }
            // 兜底：player_fragments_host 里面积最大的可见子页。
            View fallback = null;
            int bestArea = -1;
            if (host instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) host;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View c = g.getChildAt(i);
                    if (c != null && c.getVisibility() == View.VISIBLE && c.getWidth() > 0) {
                        int area = c.getWidth() * c.getHeight();
                        if (area > bestArea) { bestArea = area; fallback = c; }
                    }
                }
            }
            if (fallback == null) fallback = art;
            AmLog.i(TAG, "ipq: mover fallback=" + fallback.getClass().getSimpleName()
                    + " id=" + idName(fallback) + " tx=" + fallback.getTranslationX());
            return fallback;
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq: find mover FAILED", t);
        }
        return null;
    }

    /** AM++ 切歌词布局是瞬时的；在它真正画出来之前，把播放页容器按旧封面位置反向钉住，
     *  再和面板一起做 280ms 线性位移，观感才和原生歌词展开/收起一致。 */
    private static void ipqShiftPane(final View dec, final int token,
                                     final int fromCenter, final boolean opening) {
        if (dec == null || fromCenter <= 0) return;
        final long until = android.os.SystemClock.uptimeMillis() + 340L;
        sIpqReturnAnimUntil = until;
        final android.view.ViewTreeObserver vto = dec.getViewTreeObserver();
        if (vto == null || !vto.isAlive()) {
            ipqShiftPaneNow(dec, fromCenter, opening);
            return;
        }
        vto.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            public boolean onPreDraw() {
                try {
                    if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                } catch (Throwable ignore) {}
                ipqShiftPaneNow(dec, fromCenter, opening);
                return true;
            }
        });
    }

    private static void ipqShiftPaneNow(final View dec, final int fromCenter,
                                        final boolean opening) {
        if (dec == null) return;
        View mover = ipqFindPlayerMover(dec);
        if (mover == null) return;
        int toCenter = ipqCoverCenter(dec);
        if (toCenter <= 0) return;
        float want = mover.getTranslationX() + (fromCenter - toCenter);
        if (Math.abs(want) < dp(6)) {
            AmLog.i(TAG, "ipq: pane shift negligible from=" + fromCenter + " to=" + toCenter);
            return;
        }
        mover.animate().cancel();
        mover.setTranslationX(want);
        final long until = sIpqReturnAnimUntil;
        mover.animate().translationX(0f).setDuration(280L)
                .setInterpolator(new android.view.animation.LinearInterpolator())
                .withEndAction(new Runnable() {
                    public void run() {
                        mover.setTranslationX(0f);
                        if (sIpqReturnAnimUntil == until) sIpqReturnAnimUntil = 0L;
                    }
                }).start();
        AmLog.i(TAG, "ipq: pane shift " + (opening ? "open" : "close")
                + " tx=" + want + " -> 0 from=" + fromCenter + " to=" + toCenter
                + " mover=" + mover.getClass().getSimpleName() + " id=" + idName(mover));
    }

    /** 收起时 AM++ 会立刻把半屏布局切成整屏。先给播放页容器一个「负位移」抵消这次布局跳变，
     *  让它看起来还停在半屏；再和面板一起 280ms 线性推回 0。 */
    private static void ipqCloseShift(final View dec, final int fromCenter, final int fullCenter) {
        if (dec == null || fromCenter <= 0 || fullCenter <= 0) {
            amppSetLyricsExpanded(false);
            return;
        }
        View mover = ipqFindPlayerMover(dec);
        if (mover == null) {
            AmLog.i(TAG, "ipq: close shift no mover, collapse directly");
            amppSetLyricsExpanded(false);
            return;
        }
        float offset = fromCenter - fullCenter;   // 负值：先把视觉位置钉在左边
        long until = android.os.SystemClock.uptimeMillis() + 340L;
        sIpqReturnAnimUntil = until;
        mover.animate().cancel();
        mover.setTranslationX(offset);
        amppSetLyricsExpanded(false);
        final View m = mover;
        final long guard = until;
        m.animate().translationX(0f).setDuration(280L)
                .setInterpolator(new android.view.animation.LinearInterpolator())
                .withEndAction(new Runnable() {
                    public void run() {
                        m.setTranslationX(0f);
                        if (sIpqReturnAnimUntil == guard) sIpqReturnAnimUntil = 0L;
                    }
                }).start();
        AmLog.i(TAG, "ipq: close shift " + offset + " -> 0 from=" + fromCenter
                + " full=" + fullCenter + " mover=" + mover.getClass().getSimpleName()
                + " id=" + idName(mover));
    }

    /** 收起歌词会让左栏从半屏布局瞬移回整屏。先在下一帧把视觉位置补回半屏，
     *  再用 650ms 线性位移归零；比 AM++ 直接切布局慢，和面板收起的观感接上。 */
    private static void ipqAnimateReturn(final View dec, final View mover,
                                         final int fromCenter, final int token) {
        if (dec == null || mover == null || fromCenter <= 0) return;
        final long until = android.os.SystemClock.uptimeMillis() + 720L;
        sIpqReturnAnimUntil = until;
        final android.view.ViewTreeObserver vto = dec.getViewTreeObserver();
        if (vto == null || !vto.isAlive()) {
            ipqReturnNow(dec, mover, fromCenter, token);
            return;
        }
        vto.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            public boolean onPreDraw() {
                try {
                    if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                } catch (Throwable ignore) {}
                ipqReturnNow(dec, mover, fromCenter, token);
                return true;
            }
        });
    }

    private static void ipqReturnNow(final View dec, final View mover,
                                     final int fromCenter, final int token) {
        if (dec == null || mover == null) return;
        if (sIpqOn || sIpqOpenToken != token) return;
        int toCenter = ipqCoverCenter(dec);
        if (toCenter <= 0) return;
        float tx = mover.getTranslationX();
        float want = tx + (fromCenter - toCenter);
        if (Math.abs(want) < dp(18)) {
            mover.setTranslationX(0f);
            sIpqReturnAnimUntil = 0L;
            AmLog.i(TAG, "ipq: return already home");
            return;
        }
        mover.animate().cancel();
        mover.setTranslationX(want);
        final long until = sIpqReturnAnimUntil;
        mover.animate().translationX(0f).setDuration(650L)
                .setInterpolator(new android.view.animation.LinearInterpolator())
                .withEndAction(new Runnable() {
                    public void run() {
                        mover.setTranslationX(0f);
                        if (sIpqReturnAnimUntil == until) sIpqReturnAnimUntil = 0L;
                    }
                }).start();
        AmLog.i(TAG, "ipq: return animate tx=" + want + " -> 0 from="
                + fromCenter + " to=" + toCenter);
    }


    /**
     * 旋转前把队列浮层直接藏掉：不走 closeIpq 的 280ms 淡出和 pane 切换，
     * 避免旧窗口带着队列卡片一起被系统抓进转场，也避免新 Activity 首帧还在收队列。
     * 只清“显示”，不销毁预热；新 decor 上的 resetStaleAfterDecorChange 会按旧逻辑兜底。
     */
    private static void ipqPreHideForRotation() {
        if (!sIpqOn && sIpqOv == null && sIpqCol == null) return;
        boolean wasOpen = sIpqOn;
        sIpqOpenToken++;
        sIpqOn = false;
        sQueueOpen = false;
        sIpqClosing = false;
        setPrewarmVisible(false);
        try {
            android.widget.FrameLayout ov = sIpqOv == null ? null : sIpqOv.get();
            if (ov != null) {
                ov.animate().cancel();
                ov.setVisibility(View.GONE);
            }
            android.widget.LinearLayout col = sIpqCol == null ? null : sIpqCol.get();
            if (col != null && col.getVisibility() != View.GONE) {
                col.setVisibility(View.GONE);
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq: pre-hide for rotation FAILED", t);
        }
        AmLog.i(TAG, "ipq: pre-hide for rotation wasOpen=" + wasOpen);
    }

    private static void closeIpq() {
        if (sIpqClosing) return;
        // 让所有还没回来的开队列回调作废，尤其是 open 后立刻点 X 的 PixelCopy 帧。
        sIpqOpenToken++;
        final int closeToken = sIpqOpenToken;
        if (!sIpqOn && sIpqOv == null && sIpqCol == null) return;
        final boolean prewarm = sIpqPrewarmUsed;
        final android.widget.FrameLayout ov = sIpqOv == null ? null : sIpqOv.get();
        boolean animate = ov != null
                && ov.getParent() instanceof ViewGroup
                && ov.getWidth() > 0
                && !sRestoring && sWant;
        sIpqOn = false;
        sQueueOpen = false;
        sIpqCloseRevealed = false;
        // 1.2.19：面板一开就 GONE 的代理热区，必须在“开始收起”的同一帧放回来。
        // 否则面板滑走后的 0.3–0.5 秒里队列按钮是裸露的，第一下会落到 AM++ 原生按钮上，
        // 直接 selectPane(QUEUE)，这就是 1.2.15 录屏 2.0s 左侧原生队列的来源。
        try {
            ensureTapProxy(sActivity);
            AmLog.i(TAG, "ipq: close proxy restored early");
        } catch (Throwable ignore) {}
        // 关队列时不要立刻把真实左栏放出来：AM 还是 QUEUE，放出来会先闪一下队列页。
        // 快照继续盖着，等 closeIpqNow 把 pane 真正切回 SONG 再揭。
        final View dec0 = sActivity == null ? null : sActivity.getWindow().getDecorView();
        if (!animate) {
            closeIpqNow(prewarm, false, closeToken);
            return;
        }
        // 关闭也走原生歌词收起的观感：面板原地淡出，同时让 AM++ 把封面滑回中间；
        // 不再手工做「先补位再平移」的补间。
        sIpqClosing = true;
        if (Boolean.FALSE.equals(sLyricsBeforeQueue)) {
            ipqHideLyricsOnce();
            amppSetLyricsExpanded(false, true);
        }
        // 不在关闭动画开始时切 SONG：快速点 X 时 AM 的 QUEUE 过渡可能还在跑，
        // 这一下会把过渡打断，等面板拆掉后再切（closeIpqNow）。
        try {
            final Runnable finish = new Runnable() {
                public void run() {
                    if (!sIpqClosing) return;
                    sIpqClosing = false;
                    closeIpqNow(prewarm, true, closeToken);
                }
            };
            // 1.2.17：关闭不能整块 alpha 淡出。面板半透明的那 280ms 里，下面已经展开的
            // 歌词会透上来，和队列行叠成两层字。改成整块不透明地向右滑出，滑完再拆。
            ov.setAlpha(1f);
            ov.setTranslationX(0f);
            ov.animate().translationX(ov.getWidth())
                    .setDuration(280L)
                    .setInterpolator(new android.view.animation.LinearInterpolator())
                    .withEndAction(finish).start();
            // 动画被打断/视图被摘走时兜底，避免 sIpqClosing 卡死。
            ov.postDelayed(finish, 320L);
            AmLog.i(TAG, "ipq: closing animate");
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq: closing animate FAILED", t);
            sIpqClosing = false;
            closeIpqNow(prewarm, false, closeToken);
        }
    }

    private static void closeIpqNow(boolean prewarm, boolean paneAlready, int closeToken) {
        final Boolean lyricsWant = sLyricsBeforeQueue;
        final View decNow = sActivity == null ? null : sActivity.getWindow().getDecorView();
        // 先不揭真实左栏、也不撤快照：这一刻 AM 往往还是 QUEUE，揭开会露出队列页左半边。
        // ipqReassertSong 里会等 pane 真变 SONG 后再 ipqShowLiveLeft + ipqUnfreeze。
        try {
            // 先把吸顶条按原位还回 AM 的队列视图，再归还列表。
            try {
                View sh = sIpqStickyRef == null ? null : sIpqStickyRef.get();
                ViewGroup sp = sIpqStickyParent == null ? null : sIpqStickyParent.get();
                if (sh != null) {
                    if (sh.getParent() instanceof ViewGroup) ((ViewGroup) sh.getParent()).removeView(sh);
                    if (sp != null) {
                        int sidx = sIpqStickyIdx < 0 ? sp.getChildCount() : sIpqStickyIdx;
                        sidx = Math.min(sidx, sp.getChildCount());
                        if (sIpqStickyLp != null) sp.addView(sh, sidx, sIpqStickyLp);
                        else sp.addView(sh, sidx);
                        sp.requestLayout();
                        AmLog.i(TAG, "ipq: sticky returned idx=" + sidx);
                    } else {
                        AmLog.i(TAG, "ipq: sticky parent gone, drop");
                    }
                }
            } catch (Throwable ignore) {}
            sIpqStickyRef = null;
            sIpqStickyParent = null;
            sIpqStickyIdx = -1;
            sIpqStickyLp = null;
            View rv = findInsideNullable(sIpqCol == null ? null : sIpqCol.get());
            if (rv != null) {
                View colv = sIpqCol == null ? null : (View) sIpqCol.get();
                if (rv.getParent() instanceof ViewGroup) ((ViewGroup) rv.getParent()).removeView(rv);
                ViewGroup op = sIpqRvParent == null ? null : sIpqRvParent.get();
                if (op != null) {
                    int idx = sIpqRvIdx < 0 ? op.getChildCount() : sIpqRvIdx;
                    idx = Math.min(idx, op.getChildCount());
                    if (sIpqRvLp != null) op.addView(rv, idx, sIpqRvLp);
                    else op.addView(rv, idx);
                    op.requestLayout();
                    AmLog.i(TAG, "ipq: rv returned idx=" + idx + " to "
                            + op.getClass().getSimpleName()
                            + " items=" + adapterItemCount(rv)
                            + " vis=" + rv.getVisibility());
                } else {
                    AmLog.i(TAG, "ipq: rv original parent gone, drop rv");
                }
            }
            android.widget.FrameLayout ov = sIpqOv == null ? null : sIpqOv.get();
            if (ov != null && ov.getParent() instanceof ViewGroup) {
                ((ViewGroup) ov.getParent()).removeView(ov);
            }
            setPrewarmVisible(false);
            View qr = sIpqQRootRef == null ? null : sIpqQRootRef.get();
            // 1.6.31：这里原来先把 ref 清空、再在下面那一段“还可见性”，所以那段永远不执行，
            // 队列根关掉后一直停在 INVISIBLE——AM 自己的队列页也会跟着不见。
            // 改成先还原、再丢引用；防误露靠 ipqHideQueueFragment 把 fragment view GONE。
            if (qr != null) {
                if (sIpqQRootVis >= 0) {
                    if (qr.getVisibility() != sIpqQRootVis) qr.setVisibility(sIpqQRootVis);
                    AmLog.i(TAG, "ipq: queue root restored vis=" + sIpqQRootVis);
                } else {
                    qr.setVisibility(View.INVISIBLE);
                }
            }
            sIpqQRootRef = null;
            sIpqQRootVis = -1;
            View hist = sIpqHist == null ? null : sIpqHist.get();
            if (hist != null && sIpqHistVis >= 0) hist.setVisibility(sIpqHistVis);
            // 关闭时把我们 GONE 掉的原生队列 fragment view / 队列根都还原，
            // 否则第二次“正常退出再打开”会借到一个 GONE 的视图，退化成没段头的老样子。
            try {
                View fv = sIpqFragViewRef == null ? null : sIpqFragViewRef.get();
                if (fv != null && sIpqFragViewVis >= 0) {
                    fv.setVisibility(sIpqFragViewVis);
                    AmLog.i(TAG, "ipq: queue fragment view restored " + sIpqFragViewVis);
                }
            } catch (Throwable ignore) {}
            sIpqFragViewRef = null;
            sIpqFragViewVis = -1;
            ViewGroup panel = sIpqPanelRef == null ? null : sIpqPanelRef.get();
            if (panel != null) {
                panel.setClipChildren(sIpqPanelClipC);
                panel.setClipToPadding(sIpqPanelClipTP);
            }
            // ipqDropFreeze 只在确认 SONG 后做；这里先保留快照，避免露出 QUEUE 左栏。
            // 1.2.19：不只是把队列根 INVISIBLE，还要把原生队列 fragment 的 view 也 GONE。
            // 1.2.15 录屏里 2.0s 左侧“继续播放”就是它晚一拍又露出来。
            ipqHideQueueFragment(sActivity);
            ipqHideQueueRoot(decNow);
            restoreFloatButtons();
            ensureTapProxy(sActivity);
            AmLog.i(TAG, "ipq: closed");
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq close FAILED", t);
        }
        stopFrostPoll();
        sIpqOv = null;
        sIpqCol = null;
        sIpqClosing = false;
        sIpqRvParent = null;
        sIpqRvLp = null;
        sIpqRvIdx = -1;
        sIpqHist = null;
        sIpqHistVis = -1;
        sIpqPanelRef = null;
        sIpqSongAsked = false;
        sIpqPrewarmUsed = false;
        sIpqPrewarmRestored = false;
        sQueueOpen = false;
        sIpqFinishScheduled = false;
        sIpqFinishArmed = false;
        // 面板拆掉的同一帧就尝试换回真实左栏。之前等 80ms，面板已经滑走、
        // 快照只盖住左半，右边先露出整屏实时页，中间会有一道明显的竖缝。
        if (decNow != null) ipqRevealAfterSong(decNow, closeToken, false);
        // 关键：把进入队列前的歌词状态原样还回去。用户主动收起的「只留封面」不能被 AM++ 的 SONG 默认展开覆盖。
        // 不在这里调：closeIpqNow 结束时统一重试，避开刚被 QUEUE 过渡吞掉的那一帧。
        repairLandscapeLyrics(sActivity, "close");
        if (!Boolean.FALSE.equals(lyricsWant)) ipqRestoreLyricsAlpha();
        final View dec = decNow;
        if (dec != null) {
            restoreLeftPaneGeometry(dec);
            normalizeBottomButtons();
            dec.postDelayed(new Runnable() {
                public void run() {
                    ipqForceArtwork(dec);
                    restoreLeftPaneGeometry(dec);
                    normalizeBottomButtons();
                    ipqRestoreLyricsAlpha();
                    repairLandscapeLyrics(sActivity, "close+300");
                }
            }, 300);
            dec.postDelayed(new Runnable() {
                public void run() {
                    ipqForceArtwork(dec);
                    restoreLeftPaneGeometry(dec);
                    normalizeBottomButtons();
                    repairLandscapeLyrics(sActivity, "close+900");
                }
            }, 900);
            dec.postDelayed(new Runnable() {
                public void run() { ipqForceArtwork(dec); }
            }, 1600);
        }
        sLyricsBeforeQueue = null;
        ipqReassertSong(lyricsWant, closeToken, decNow);
        ipqScheduleRevealAfterSong(decNow, closeToken);
    }

    /** 快照现在会盖到 pane 真正变 SONG 为止。队列页左半边不能提前露。 */
    private static void ipqRevealAfterSong(View dec, int closeToken, boolean force) {
        if (sIpqCloseRevealed || sIpqOn || sIpqClosing || sIpqOpenToken != closeToken) return;
        String pane = amppCurrentPaneName();
        if (!force && !"SONG".equals(pane)) return;
        sIpqCloseRevealed = true;
        ipqShowLiveLeft(dec);
        restoreLeftPaneGeometry(dec);
        ipqForceArtwork(dec);
        AmLog.i(TAG, "ipq: close reveal pane=" + pane + " force=" + force);
    }

    private static void ipqScheduleRevealAfterSong(final View dec, final int closeToken) {
        if (dec == null) return;
        final long[] delays = new long[]{80L, 160L, 260L, 420L, 700L, 1100L, 1600L};
        for (int i = 0; i < delays.length; i++) {
            final boolean force = i == delays.length - 1;
            dec.postDelayed(new Runnable() {
                public void run() { ipqRevealAfterSong(dec, closeToken, force); }
            }, delays[i]);
        }
    }

    /** 关闭队列后把 AM 真正切回 SONG。快速点 X 时，close 开始时那次 SONG 调用
     *  经常被还在跑的 QUEUE 过渡覆盖，所以面板拆掉后再补一次，并在 300/900ms 重试。 */
    private static void ipqReassertSong(final Boolean lyricsWant, final int closeToken,
                                        final View dec) {
        if (sIpqOn || sIpqClosing || sIpqOpenToken != closeToken) return;
        if (ipqEnsureSongPane(lyricsWant, "close")) {
            AmLog.i(TAG, "ipq: reassert SONG after close lyrics=" + lyricsWant);
        }
        if (dec == null) return;
        dec.postDelayed(new Runnable() {
            public void run() {
                if (sIpqOn || sIpqClosing || sIpqOpenToken != closeToken) return;
                ipqEnsureSongPane(lyricsWant, "+300");
            }
        }, 300L);
        dec.postDelayed(new Runnable() {
            public void run() {
                if (sIpqOn || sIpqClosing || sIpqOpenToken != closeToken) return;
                ipqEnsureSongPane(lyricsWant, "+900");
            }
        }, 900L);
    }

    /** 当前已是 SONG 就只重算 presentation；只有还停在 QUEUE 时才再 selectPane。
     *  同 pane 反复 selectPane 会触发 AM++ 再做一次转场，左栏反而被淡出。 */
    private static boolean ipqEnsureSongPane(Boolean lyricsWant, String why) {
        String pane = amppCurrentPaneName();
        if (!"SONG".equals(pane)) {
            // 第一次和 +300 只让路，等 AM 自己的 QUEUE 转场收尾；+900 才强清 j/k 兜底。
            boolean force = "+900".equals(why);
            boolean ok = amppSelectPane("SONG", lyricsWant, force);
            if (!ok && "SONG".equals(amppCurrentPaneName())) {
                amppApplyLyricsPresentation();
            }
            AmLog.i(TAG, "ipq: ensure SONG(" + why + ") pane=" + pane
                    + " select=" + ok + " force=" + force);
            return ok;
        }
        boolean applied = amppApplyLyricsPresentation();
        // 已经是 SONG 也可能有 queue fragment 没退干净（AM 的 pane 状态和 fragment 生命周期不同步）。
        // 每次确认 SONG 都顺手把队列 fragment / 队列根压回 GONE，尤其是 close 的 +300/+900 两拍。
        ipqHideQueueFragment(sActivity);
        ipqHideQueueRoot(sActivity == null ? null : sActivity.getWindow().getDecorView());
        AmLog.i(TAG, "ipq: ensure SONG(" + why + ") pane=SONG apply=" + applied);
        return applied;
    }

    private static View findInsideNullable(android.widget.LinearLayout col) {
        if (col == null) return null;
        for (int i = 0; i < col.getChildCount(); i++) {
            View c = col.getChildAt(i);
            if ("queue_main_content".equals(idName(c))) return c;
        }
        return null;
    }

    private static int sLastCfgSig;
    /** 旋转后前几百毫秒只做轻量方向校验，别和 AM 的 relaunch/layout 抢主线程。 */
    private static int sLastTickOrientation = -1;
    private static long sOrientationChangedAtMs;
    private static int sSpacingSig;
    private static long sLastQueueStyleAtMs;
    private static float sLastBottomShift = Float.MIN_VALUE;
    private static java.lang.ref.WeakReference<View> sRightQueueRef;

    private static void logCfgOnce(Activity activity) {
        try {
            android.content.res.Configuration cfg = activity.getResources().getConfiguration();
            android.util.DisplayMetrics dm2 = activity.getResources().getDisplayMetrics();
            int sig = dm2.densityDpi * 7919 + cfg.screenWidthDp * 31
                    + cfg.screenHeightDp * 7 + cfg.smallestScreenWidthDp;
            if (sig == sLastCfgSig) return;
            sLastCfgSig = sig;
            int tablet = 0;
            try {
                int id = activity.getResources().getIdentifier(
                        "is_tablet", "bool", activity.getPackageName());
                if (id != 0 && activity.getResources().getBoolean(id)) tablet = 1;
            } catch (Throwable ignore) {}
            AmLog.i(TAG, "cfg: dpi=" + dm2.densityDpi + " dens=" + dm2.density
                    + " wdp=" + cfg.screenWidthDp + " hdp=" + cfg.screenHeightDp
                    + " swdp=" + cfg.smallestScreenWidthDp
                    + " layout=0x" + Integer.toHexString(cfg.screenLayout)
                    + " isTablet=" + tablet);
        } catch (Throwable ignore) {}
    }

    /** 2.0.1：ActionSheet 菜单是否开着。菜单打开期间 tick 不做全树/毛玻璃重活（菜单滑动卡顿源之一）。 */
    private static volatile boolean sMenuOpen = false;
    private static long sMenuOpenAtMs = 0L;
    private static WeakReference<View> sMenuRootRef;

    /** 2.0.1：菜单根挂在窗口上就视为打开；离窗/超时自愈，防止某个机型 detach 回调丢了把 tick 永久关死。 */
    private static boolean menuOpenNow() {
        if (!sMenuOpen) return false;
        long age = SystemClock.uptimeMillis() - sMenuOpenAtMs;
        View r = sMenuRootRef == null ? null : sMenuRootRef.get();
        if (age > 15000L || ((r == null || !r.isAttachedToWindow()) && age > 1500L)) {
            sMenuOpen = false;
            sMenuRootRef = null;
            return false;
        }
        return true;
    }

    private static void markMenuOpen(final View root) {
        sMenuOpen = true;
        sMenuOpenAtMs = SystemClock.uptimeMillis();
        try {
            if (root == null) return;
            View old = sMenuRootRef == null ? null : sMenuRootRef.get();
            if (old == root) return;
            sMenuRootRef = new WeakReference<View>(root);
            root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                public void onViewAttachedToWindow(View v) {
                }

                public void onViewDetachedFromWindow(View v) {
                    if (sMenuRootRef != null && sMenuRootRef.get() == v) {
                        sMenuOpen = false;
                        sMenuRootRef = null;
                    }
                }
            });
        } catch (Throwable ignore) {
        }
    }

    private static void clearMenuOpen() {
        sMenuOpen = false;
        sMenuRootRef = null;
    }

    /** 2.0.1：只有播放页可能展开、或横屏/转场/预热窗口还开着时，tick 才做扫描类重活；主页/列表页直接跳过。 */
    private static int sUnknownTickSkip = 0;

    private static boolean tickNeedsHeavyWork(Activity activity, long nowMs) {
        if (!sSheetKnown) {
            // 2.0.1：冷启动停在主页、从没打开过播放页时，onSheetCall 一次都不来，sSheetKnown 永远是 false。
            // 旧写法这里直接 return true → 主页每 1.5s 照样全树扫描（findBehavior→scanBehavior、walkFm
            // 反射、毛玻璃预热），门控等于失效，主页又回到卡顿（16:48 日志实录：整段 0 条 player sheet state，
            // 主页滑动照跑重活）。未知态只做低频兜底（每 4 跳 ≈ 6s 一次）；真正进播放页由 onSheetCall 立即触发。
            if ((sUnknownTickSkip++ % 8) != 0) return false;
            return true;
        }
        if (isPlayerState(sSheetState)) return true;
        if (sWant || mode() || sAppliedLandscape || sEntering || sReturnTransition || sRestoring) return true;
        if (sGrace || sHoldUntilMs > nowMs || sFrameWatching || sIpqOn) return true;
        try {
            if (activity.getRequestedOrientation() == LANDSCAPE) return true;
        } catch (Throwable ignore) {
        }
        return false;
    }

    public static void tick() {
        Activity activity = activityOrAdopt();
        if (activity == null) {
            return;
        }
        if (!sInFg) {
            // 2.0.1：AM++ 懒加载插件时可能错过 onCreate/onResume（实测插件日志早于界面出现，
            // 但 lifecycle 回调一次都没到），sActivity 补上后 sInFg 仍是 false，tick 被永久关死。
            // 窗口有焦点就说明在前台，补一次。
            boolean focused = false;
            try {
                focused = activity.hasWindowFocus();
            } catch (Throwable ignored) {
            }
            if (!focused) return;
            sInFg = true;
            sPaused = false;
            AmLog.i(TAG, "tick: adopt foreground (missed onResume)");
        }
        logCfgOnce(activity);
        ensureDebugReceiver();
        long nowMs = SystemClock.uptimeMillis();
        // 2.0.1：主页零重活。tick 每 1.5s 一跳，但只有播放页 sheet 可能展开（或横屏/转场/预热/毛玻璃还挂着）
        // 时才需要扫描；停在主页/列表页时直接返回，不再每 tick 跑 watchFragments / maybeRefreshFrosted /
        // scanBehavior 全树扫描。进播放页由 onSheetCall 立即触发，不靠 tick 发现。
        if (!tickNeedsHeavyWork(activity, nowMs)) {
            return;
        }
        boolean menuNow = menuOpenNow();
        if (!menuNow) {
            watchFragments(activity);
            maybeRefreshFrosted(activity);
        } else {
            ensureRowClick();
        }
        int nowOrientation = activity.getResources().getConfiguration().orientation;
        if (nowOrientation != sLastTickOrientation) {
            sLastTickOrientation = nowOrientation;
            sOrientationChangedAtMs = nowMs;
            sSpacingSig = 0;
            sRightQueueRef = null;
            sLastQueueStyleAtMs = 0L;
            sLastBottomShift = Float.MIN_VALUE;
        }
        boolean settling = sOrientationChangedAtMs > 0
                && nowMs - sOrientationChangedAtMs < 300L;
        int readState = readState(findBehavior(activity));
        if (readState != sLastLoggedState) {
            AmLog.i(TAG, "state=" + readState + " want=" + sWant + " mode=" + mode());
            sLastLoggedState = readState;
        }
        if (readState < 0) {
            // 2.0.1：未知态（退横屏/回主页时 sSheetKnown 被清掉、getState 又不可用）以前直接 return，
            // sGrace 永远清不掉 → 之后每个 tick 都越过门控跑重活，而且 detachFreezeGate 恒真，
            // 主页每个 ViewGroup 脱窗都做快照+反射重派 → 「退出重进又卡」（16:58 日志实录）。
            if (sGrace && SystemClock.uptimeMillis() - sGraceAtMs >= 1500L) {
                sGrace = false;
                AmLog.i(TAG, "resume -> no player page (state=-1)");
            }
            return;
        }
        if (!settling && !menuNow && mode() && readState == SHEET_EXPANDED
                && nowMs - sArtPatrolAt > 900) {
            sArtPatrolAt = nowMs;
            ipqPatrolArtwork(activity);
        }
        // 1.6.47：面板没开的时候，横屏里右栏露出 AM 原生队列是"pane 残留"。
        // 触发路径很固定：切后台 -> 我们按裸退流程转竖屏 -> 再转回横屏，AM 把上次的 QUEUE 选择恢复了。
        // 这里做一次有节制的纠正：1.2s 一次，最多 4 次，回到 SONG 就清零。
        if (!settling && mode() && sWant && !sIpqOn && isPlayerState(readState)) {
            if (nowMs - sPaneGuardAt > 1200L) {
                sPaneGuardAt = nowMs;
                String pane = null;
                try {
                    pane = amppCurrentPaneName();
                } catch (Throwable ignore) {
                }
                if ("SONG".equals(pane)) {
                    sPaneGuardTries = 0;
                } else if (pane != null && sPaneGuardTries < 4) {
                    sPaneGuardTries++;
                    AmLog.i(TAG, "pane guard: stuck at " + pane + " -> SONG try#" + sPaneGuardTries);
                    try {
                        ipqEnsureSongPane(Boolean.TRUE, "guard" + sPaneGuardTries);
                    } catch (Throwable ignore) {
                    }
                }
            }
        }
        if (sHoldUntilMs > nowMs && mode() && sWant) {
            if (!menuNow && isPlayerState(readState)) {
                uiTweak(activity);
                queueTweak(activity);
            }
            if (activity.getRequestedOrientation() != LANDSCAPE && nowMs - sLandscapeAtMs > 800) {
                AmLog.i(TAG, "hold -> re-ensure landscape (state=" + readState + ")");
                setLandscape(activity);
            }
            return;
        }
        if (sGrace) {
            long graceAge = SystemClock.uptimeMillis() - sGraceAtMs;
            if (isPlayerState(readState)) {
                sGrace = false;
                sOutStreak = 0;
                AmLog.i(TAG, "resume -> still in player, keep landscape");
                ensureTapProxy(activity);
                if (sIpqOn && !ipqAlive()) {
                    AmLog.i(TAG, "resume: queue panel lost (view tree rebuilt)");
                    resetStaleAfterDecorChange(activity.getWindow().getDecorView());
                }
                boolean md = mode();
                if (md && sWant && activity.getRequestedOrientation() != LANDSCAPE
                        && SystemClock.uptimeMillis() - sLandscapeAtMs > 1000) {
                    AmLog.i(TAG, "resume -> re-ensure landscape");
                    setLandscape(activity);
                }
                return;
            }
            if (graceAge < 1500) {
                return;
            }
            sGrace = false;
            AmLog.i(TAG, "resume -> no player page (state=" + readState + ")");
        }
        if (isPlayerState(readState)) {
            sLastExpandedMs = SystemClock.uptimeMillis();
            sWasExpanded = true;
            if (!sFrameWatching) startFrameWatch();
            if (!menuNow) {
                uiTweak(activity);
                queueTweak(activity);
            }
        }
        boolean mode = mode();
        // 快路径：已经确认在播放页待过，现在掉出来了，220ms 后复查一次；仍不在就马上回正，不等 2 个 tick。
        if (false && !isPlayerState(readState) && sWant && mode && sWasExpanded && !sQuickPending
                && SystemClock.uptimeMillis() - sLandscapeAtMs > 2000L) {
            sQuickPending = true;
            if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
            sHandler.postDelayed(new Runnable() {
                public void run() {
                    sQuickPending = false;
                    quickLeaveCheck();
                }
            }, 220L);
        }
        if (readState == SHEET_COLLAPSED || readState == SHEET_HIDDEN) {
            sArmed = true;
        }
        // 2.0.1：菜单开着的时候绝不转屏。之前冷启动兜底写成「菜单一冒头就转」，
        // 结果用户点三点菜单的瞬间整屏带菜单一起翻成横屏，观感像 bug。
        // 现在改由本函数在 tick 里拿到 Activity（ActivityThread）后自己转，
        // 万一菜单先出现，就等菜单关掉再转。
        if (isPlayerState(readState) && mode && sArmed && !menuOpenNow()) {
            sOutStreak = 0;
            if (!sWant) {
                AmLog.i(TAG, "enter player -> landscape");
                sWant = true;
                setLandscape(activity);
                return;
            } else {
                if (SystemClock.uptimeMillis() - sLandscapeAtMs > 1500 && activity.getRequestedOrientation() != LANDSCAPE) {
                    AmLog.i(TAG, "ensure landscape");
                    setLandscape(activity);
                    return;
                }
                return;
            }
        }
        // 1.5.2：这里必须用 isPlayerState。旧代码写 readState == LANDSCAPE(=6)，
        // state 3（展开）会一路走到 sOutStreak++，日志实录「out of player streak=5 state=3」
        // —— 人在播放页里被判成已离开，接着 scheduleLeave + 回竖屏。
        if (isPlayerState(readState) || readState == 2 || readState == 1) {
            return;
        }
        sOutStreak++;
        // 2.0.1：只在真的还想保持在横屏（sWant）时才记；否则停在非播放页时每 tick 一条，白占环形日志。
        if (sWant) {
            AmLog.i(TAG, "out of player streak=" + sOutStreak + " state=" + readState + " want=" + sWant
                    + " sinceExpanded=" + (SystemClock.uptimeMillis() - sLastExpandedMs));
        }
        // 1.5.3：开关已经关了（sWant=false）就没必要再等第二个 tick 确认，直接回正，省 1 秒。
        if (sOutStreak < 2 && sWant) {
            return;
        }
        if (sWant && mode() && SystemClock.uptimeMillis() - sLastExpandedMs < 1200L) {
            AmLog.i(TAG, "out of player ignored: seen player recently");
            return;
        }
        sOutStreak = 0;
        sWasExpanded = false;
        if (sWant) {
            if (SystemClock.uptimeMillis() - sEnterAtMs < 3000L) return;
            AmLog.i(TAG, "leave player (state=" + readState + ") -> schedule rotate back");
            scheduleLeave(readState);
            return;
        }
        restoreQueuePanel();
        resetLyrics(activity);
        if (activity.getRequestedOrientation() != PORTRAIT) {
            if (sAppliedLandscape || activity.getRequestedOrientation() == LANDSCAPE) {
                AmLog.i(TAG, "reset portrait (state=" + readState + " mode=" + mode + ")");
                forcePortrait(activity);
            }
        }
    }

    /**
     * 等播放器的收起动画走完再回正：先等 420ms，然后复检一次，
     * 仍是“不在播放页”才真正转竖屏，避免在动画中间旋转造成掉帧/卡顿。
     */
    private static void scheduleLeave(int fromState) {
        if (sLeaveScheduled) return;
        sLeaveScheduled = true;
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        final int from = fromState;
        sLeaveAttempts = 0;
        postLeaveCheck(from, 240L);
    }

    private static void scheduleLeaveRetry() {
        sLeaveScheduled = true;
        postLeaveCheck(-1, 150L);
    }

    private static void postLeaveCheck(final int fromState, long delayMs) {
        sHandler.postDelayed(new Runnable() {
            public void run() {
                sLeaveScheduled = false;
                Activity a = sActivity;
                if (a == null || !sWant) return;
                if (bgLike()) {
                    AmLog.i(TAG, "leave canceled: app in background (keep landscape)");
                    return;
                }
                int st;
                try {
                    st = readState(findBehavior(a));
                } catch (Throwable t) {
                    return;
                }
                if (isPlayerState(st) || st < 0) {
                    AmLog.i(TAG, "leave canceled: still in player (state=" + st + ")");
                    return;
                }
                // state 1/2 是 DRAGGING/SETTLING，说明收起动画还在走，等它停下再转，避免旋转和动画抢帧
                if ((st == 1 || st == 2) && sLeaveAttempts < 5) {
                    sLeaveAttempts++;
                    AmLog.i(TAG, "leave waits animation: state=" + st + " attempt=" + sLeaveAttempts);
                    scheduleLeaveRetry();
                    return;
                }
                sLeaveAttempts = 0;
                AmLog.i(TAG, "leave confirmed after animation (from=" + fromState + " now=" + st + ")");
                leaveNow(st);
            }
        }, delayMs);
    }

    /** 1.6.51：还没真正回到前台（onPause 已到、或窗口没焦点）就当后台处理。 */
    private static boolean bgLike() {
        if (!sInFg || sPaused) return true;
        Activity a = sActivity;
        if (a == null) return true;
        try {
            if (!a.hasWindowFocus()) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 统一的“离开播放页”回正动作。 */
    private static void leaveNow(int st) {
        if (bgLike()) {
            AmLog.i(TAG, "leave aborted: background -> keep landscape");
            return;
        }
        Activity a = sActivity;
        sWant = false;
        sArmed = false;
        sOutStreak = 0;
        sHoldUntilMs = 0L;
        sWasExpanded = false;
        sMissingFrames = 0;
        sEntering = false;
        // 2.0.1：横屏是一次性的：离开播放页就关开关（只有用户点菜单才会再开）。
        if (mode()) setMode(false);
        try {
            restoreQueuePanel();
            if (a != null) resetLyrics(a);
        } catch (Throwable ignored) {
        }
        if (a != null && a.getRequestedOrientation() != PORTRAIT) {
            forcePortrait(a);
        }
    }

    /** 快路径：刚离开播放页，复查一次仍然不在就直接回竖屏。 */
    private static void quickLeaveCheck() {
        Activity a = sActivity;
        if (a == null || !sWant || !mode()) return;
        int st;
        try {
            st = readState(findBehavior(a));
        } catch (Throwable t) {
            return;
        }
        if (isPlayerState(st) || st < 0) return;
        scheduleLeave(st);
    }

    /** 1.2.23：旋转前把旧播放页截图铺满当前窗口，盖住三点菜单和旧背景。
     *  只画播放页宿主，不抓 sheet；等一帧让系统拿到干净 snapshot 后再转方向。 */
    private static boolean showOldFrameFreeze(Activity a) {
        android.graphics.Bitmap bmp = sRotationSnapshot;
        if (bmp == null || bmp.isRecycled() || a == null) return false;
        try {
            View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) return false;
            android.widget.FrameLayout ov = new android.widget.FrameLayout(a);
            ov.setBackgroundColor(0xFF000000);
            ov.setClickable(false);
            ov.setFocusable(false);
            android.widget.ImageView iv = new android.widget.ImageView(a);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(bmp);
            iv.setClickable(false);
            ov.addView(iv, new android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
            ((ViewGroup) decor).addView(ov, new android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
            sOldFreezeRef = new java.lang.ref.WeakReference<View>(ov);
            ov.postDelayed(new Runnable() {
                public void run() {
                    try {
                        ViewParent p = ov.getParent();
                        if (p instanceof ViewGroup) ((ViewGroup) p).removeView(ov);
                    } catch (Throwable ignored) {}
                }
            }, 2200L);
            AmLog.i(TAG, "old frame freeze " + bmp.getWidth() + "x" + bmp.getHeight());
            return true;
        } catch (Throwable t) {
            AmLog.e(TAG, "old frame freeze FAILED", t);
            return false;
        }
    }

    /** 1.2.9：旋转前把旧窗口画到一张半分辨率位图，供新 Activity 首帧遮灰。 */
    private static void captureRotationSnapshot(final Activity a) {
        if (a == null) return;
        View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
        if (decor == null) return;
        // 只画播放页宿主，不要把三点菜单/底部 sheet 一起抓进快照；菜单会是一个明显的鬼影。
        View source = findByIdName(decor, "player_fragments_host");
        if (source == null || source.getWidth() <= 1 || source.getHeight() <= 1
                || source.getVisibility() != View.VISIBLE) {
            source = decor;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        if (w <= 0 || h <= 0) {
            w = a.getResources().getDisplayMetrics().widthPixels;
            h = a.getResources().getDisplayMetrics().heightPixels;
            source = decor;
        }
        if (w <= 1 || h <= 1) return;
        int bw = Math.max(1, w / 2);
        int bh = Math.max(1, h / 2);
        try {
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                    bw, bh, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);
            canvas.scale(bw / (float) w, bh / (float) h);
            source.draw(canvas);
            // 如果上一轮的遮罩还挂在某个旧窗口上，先摘掉再回收旧 bitmap，避免它继续画已回收的位图。
            View oldOverlay = sRotationOverlayRef.get();
            if (oldOverlay != null && oldOverlay.getParent() instanceof ViewGroup) {
                ((ViewGroup) oldOverlay.getParent()).removeView(oldOverlay);
            }
            sRotationOverlayRef = new WeakReference<>(null);
            android.graphics.Bitmap old = sRotationSnapshot;
            sRotationSnapshot = bmp;
            sRotationSnapshotAtMs = SystemClock.uptimeMillis();
            sRotationSnapshotAttachAtMs = 0L;
            if (old != null && old != bmp && !old.isRecycled()) old.recycle();
            AmLog.i(TAG, "rotation snapshot captured " + bw + "x" + bh + " src=" + w + "x" + h);
        } catch (Throwable t) {
            AmLog.e(TAG, "rotation snapshot FAILED", t);
        }
    }

    /** 新 Activity 首帧加一层旧窗口快照；900ms 后淡出，让 AM 自己的横屏首帧接上。 */
    private static void maybeAttachRotationSnapshot(final Activity a) {
        if (sCurtainOff) return; // 1.5.0：旧窗口快照停用，黑屏的另一半来源
        if (!ROTATION_SNAPSHOT_ENABLED) return;
        if (a == null || !sWant) return;
        final android.graphics.Bitmap bmp = sRotationSnapshot;
        if (bmp == null || bmp.isRecycled()) return;
        long now = SystemClock.uptimeMillis();
        if (now - sRotationSnapshotAtMs > 4000L) {
            clearRotationSnapshot();
            return;
        }
        View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
        if (decor == null) return;
        if (!decor.isAttachedToWindow()) {
            if (sRotationSnapshotAttachAtMs == 0L) sRotationSnapshotAttachAtMs = now;
            if (now - sRotationSnapshotAttachAtMs < 1200L) {
                decor.postDelayed(new Runnable() {
                    public void run() { maybeAttachRotationSnapshot(a); }
                }, 50L);
            }
            return;
        }
        // 关键：onCreate 时窗口可能还是竖屏尺寸，直接加会把快照变成屏幕中间的一条横条。
        // 必须等 decor 真正变成横屏尺寸（宽 > 高）再挂遮罩；没转完就 50ms 后再试。
        if (decor.getWidth() <= 1 || decor.getHeight() <= 1
                || decor.getWidth() <= decor.getHeight()) {
            if (sRotationSnapshotAttachAtMs == 0L) sRotationSnapshotAttachAtMs = now;
            if (now - sRotationSnapshotAttachAtMs < 1200L) {
                decor.postDelayed(new Runnable() {
                    public void run() { maybeAttachRotationSnapshot(a); }
                }, 50L);
            } else {
                AmLog.i(TAG, "rotation snapshot attach timeout decor="
                        + decor.getWidth() + "x" + decor.getHeight());
            }
            return;
        }
        View old = sRotationOverlayRef.get();
        if (old != null && old.getParent() != null) return;
        int sw = decor.getWidth();
        int sh = decor.getHeight();
        final android.widget.FrameLayout overlay = new android.widget.FrameLayout(a);
        overlay.setClickable(false);
        overlay.setFocusable(false);
        overlay.setBackgroundColor(0xFF000000);
        android.widget.ImageView iv = new android.widget.ImageView(a);
        iv.setImageBitmap(bmp);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
        iv.setClickable(false);
        // 竖屏快照旋转 90° 后正好铺满横屏窗口；比拉伸/裁切更接近系统旋转转场。
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                sh, sw, android.view.Gravity.CENTER);
        iv.setLayoutParams(lp);
        iv.setRotation(90f);
        overlay.addView(iv);
        if (!(decor instanceof ViewGroup)) return;
        ((ViewGroup) decor).addView(overlay, new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        sRotationOverlayRef = new WeakReference<View>(overlay);
        sRotationSnapshotAttachAtMs = 0L;
        AmLog.i(TAG, "rotation snapshot overlay added " + sw + "x" + sh);
        final long overlayAttachedAt = SystemClock.uptimeMillis();
        overlay.postDelayed(new Runnable() {
            public void run() {
                if (overlay.getParent() == null) return;
                long age = SystemClock.uptimeMillis() - overlayAttachedAt;
                // 1.2.24：原来固定 900ms 淡出，AM 的灰壳还没结束就把灰露出来了。
                // 现在最多等 2.6s，播放页/封面真的就绪后再淡出。
                if (age < 2600L && (age < 600L || !rotationCoverReady(a))) {
                    overlay.postDelayed(this, 100L);
                    return;
                }
                overlay.animate().alpha(0f).setDuration(240L).withEndAction(new Runnable() {
                    public void run() {
                        try {
                            ViewParent parent = overlay.getParent();
                            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(overlay);
                        } catch (Throwable ignored) {
                        }
                        if (sRotationOverlayRef.get() == overlay) sRotationOverlayRef = new WeakReference<>(null);
                        if (sRotationSnapshot == bmp) clearRotationSnapshot();
                    }
                }).start();
            }
        }, 300L);
    }

    /** 1.2.25：转之前先在旧 Activity 上铺纯黑，让系统 old-window snapshot 和卡片都是黑的。 */
    private static boolean showOldBlackCurtain(final Activity a) {
        if (sCurtainOff) return false; // 1.5.0：黑幕停用。它就是视频里那块黑屏
        if (a == null || a.isFinishing()) return false;
        try {
            View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) return false;
            View old = sOldBlackCurtainRef.get();
            if (old != null && old.getParent() == decor) return true;
            android.widget.FrameLayout curtain = new android.widget.FrameLayout(a);
            curtain.setBackgroundColor(0xFF000000);
            curtain.setClickable(true);
            curtain.setFocusable(false);
            ((ViewGroup) decor).addView(curtain, new android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
            sOldBlackCurtainRef = new WeakReference<View>(curtain);
            AmLog.i(TAG, "old black curtain added " + decor.getWidth() + "x" + decor.getHeight());
            return true;
        } catch (Throwable t) {
            AmLog.e(TAG, "old black curtain FAILED", t);
            return false;
        }
    }

    private static void clearRotationSnapshot() {
        View oldCurtain = sOldBlackCurtainRef.get();
        if (oldCurtain != null && oldCurtain.getParent() instanceof ViewGroup) {
            ((ViewGroup) oldCurtain.getParent()).removeView(oldCurtain);
        }
        sOldBlackCurtainRef = new WeakReference<>(null);
        View oldFreeze = sOldFreezeRef.get();
        if (oldFreeze != null && oldFreeze.getParent() instanceof ViewGroup) {
            ((ViewGroup) oldFreeze.getParent()).removeView(oldFreeze);
        }
        sOldFreezeRef = new WeakReference<>(null);
        View oldOverlay = sRotationOverlayRef.get();
        if (oldOverlay != null && oldOverlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) oldOverlay.getParent()).removeView(oldOverlay);
        }
        sRotationOverlayRef = new WeakReference<>(null);
        android.graphics.Bitmap bmp = sRotationSnapshot;
        sRotationSnapshot = null;
        sRotationSnapshotAtMs = 0L;
        sRotationSnapshotAttachAtMs = 0L;
        sReturnTransition = false;
        if (bmp != null && !bmp.isRecycled()) bmp.recycle();
    }

    /** 1.2.24：让 WindowManager 用 JUMPCUT 处理这次方向变化，跳过 MIUI 的卡片缩小动画。
     *  rotationAnimation 是 WindowManager.LayoutParams 的 hidden/public 字段，反射设置最稳。 */
    private static void setRotationAnimationJumpcut(Activity a) {
        if (a == null) return;
        try {
            android.view.WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            Field f = lp.getClass().getField("rotationAnimation");
            f.setInt(lp, 0); // ROTATION_ANIMATION_JUMPCUT
            a.getWindow().setAttributes(lp);
            AmLog.i(TAG, "rotationAnimation -> JUMPCUT");
        } catch (Throwable t) {
            AmLog.e(TAG, "rotationAnimation JUMPCUT FAILED", t);
        }
    }

    /** 把自己刚抓的竖屏旧帧旋成横屏尺寸，给新 Activity 当 window background。
     *  位图只用于 1 秒左右的灰壳阶段，之后会被 AM 自己画的内容盖住；不参与点击。 */
    private static android.graphics.Bitmap rotationWindowBackground(Activity a) {
        android.graphics.Bitmap src = sRotationSnapshot;
        if (src == null || src.isRecycled()) return null;
        try {
            int rotation;
            try {
                rotation = a.getWindowManager().getDefaultDisplay().getRotation();
            } catch (Throwable t) {
                rotation = 0;
            }
            android.content.res.Configuration cfg = a.getResources().getConfiguration();
            if (rotation == 0 && cfg.orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                rotation = 1;
            }
            android.graphics.Matrix m = new android.graphics.Matrix();
            if (rotation == 1) m.postRotate(90f);
            else if (rotation == 2) m.postRotate(180f);
            else if (rotation == 3) m.postRotate(270f);
            android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(
                    src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            if (out == src) {
                // 旋转角度为 0 时 createBitmap 可能直接返回 src；窗口背景会持有它，
                // 后面 clearRotationSnapshot recycle 就会变成 recycled bitmap。
                out = src.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
            }
            return out;
        } catch (Throwable t) {
            AmLog.e(TAG, "rotation background FAILED", t);
            return null;
        }
    }

    /** 1.2.12：只取当前封面主色，不抓旧窗口。新 Activity 先铺一层同色背景，等播放页/封面就绪后淡出。 */
    private static void captureRotationCoverColor(final Activity a) {
        if (a == null) return;
        try {
            View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (decor == null) return;
            View v = findByIdName(decor, "artwork_image");
            if (!(v instanceof android.widget.ImageView)) {
                v = findByIdName(decor, "fullplayerSongImage");
            }
            android.graphics.Bitmap bmp = null;
            if (v instanceof android.widget.ImageView) {
                bmp = ipqBitmapOf(((android.widget.ImageView) v).getDrawable());
            }
            if (bmp == null && sIpqCoverBmp != null && !sIpqCoverBmp.isRecycled()) {
                bmp = sIpqCoverBmp;
            }
            if (bmp != null && !bmp.isRecycled()) {
                sRotationCoverColor = coverAverageColor(bmp);
                // 1.2.13：把当前封面复制一份，新 Activity 的 artwork 空窗可以直接补，不等 AM 重新加载。
                try {
                    android.graphics.Bitmap copy = bmp.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                    if (copy != null) {
                        if (sIpqCoverBmp != null && sIpqCoverBmp != copy && !sIpqCoverBmp.isRecycled()) {
                            sIpqCoverBmp.recycle();
                        }
                        sIpqCoverBmp = copy;
                        sIpqCoverKey = null;
                    }
                } catch (Throwable ignored) {
                }
            } else {
                sRotationCoverColor = 0xFF1B1B1D;
            }
            sRotationCoverArmed = true;
            sRotationCoverAtMs = SystemClock.uptimeMillis();
            AmLog.i(TAG, "rotation cover color=#" + Integer.toHexString(sRotationCoverColor)
                    + " src=" + (bmp == null ? "fallback" : bmp.getWidth() + "x" + bmp.getHeight()));
        } catch (Throwable t) {
            sRotationCoverColor = 0xFF1B1B1D;
            sRotationCoverArmed = true;
            sRotationCoverAtMs = SystemClock.uptimeMillis();
            AmLog.e(TAG, "rotation cover color FAILED", t);
        }
    }

    private static int coverAverageColor(android.graphics.Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return 0xFF1B1B1D;
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        if (w < 2 || h < 2) return 0xFF1B1B1D;
        int step = Math.max(1, Math.min(w, h) / 12);
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = step / 2; y < h; y += step) {
            for (int x = step / 2; x < w; x += step) {
                int c = bmp.getPixel(x, y);
                if (((c >>> 24) & 0xFF) < 16) continue;
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
                n++;
            }
        }
        if (n == 0) return 0xFF1B1B1D;
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(android.graphics.Color.rgb(
                (int) (r / n), (int) (g / n), (int) (b / n)), hsv);
        hsv[1] = Math.min(hsv[1], 0.55f);
        hsv[2] = Math.max(0.16f, Math.min(0.42f, hsv[2] * 0.65f));
        return android.graphics.Color.HSVToColor(hsv);
    }

    private static int coverDarken(int color, float factor) {
        int r = Math.round(((color >> 16) & 0xFF) * factor);
        int g = Math.round(((color >> 8) & 0xFF) * factor);
        int b = Math.round((color & 0xFF) * factor);
        return android.graphics.Color.argb(255, Math.min(255, r), Math.min(255, g), Math.min(255, b));
    }

    private static void maybeAttachRotationCover(final Activity a) {
        if (sCurtainOff) return; // 1.5.0：黑幕停用
        if (!sRotationCoverArmed || a == null
                || (!sWant && !sReturnTransition)) return;
        if (a.isFinishing()) return;
        if (SystemClock.uptimeMillis() - sRotationCoverAtMs > 8000L) {
            clearRotationCover();
            return;
        }
        final View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
        if (decor != null && decor.getWidth() > 1 && decor.getHeight() > 1) {
            boolean wantLandscape = !sReturnTransition;
            boolean dimsReady = wantLandscape
                    ? decor.getWidth() > decor.getHeight()
                    : decor.getHeight() > decor.getWidth();
            if (!dimsReady) {
                // 只把黑幕挂到目标方向的新窗口，避免挂到 setRequestedOrientation 后
                // 还没退场的旧 Activity 上，导致新窗口反而没有黑幕。
                decor.postDelayed(new Runnable() {
                    public void run() {
                        maybeAttachRotationCover(a);
                    }
                }, 50L);
                return;
            }
        }
        View old = sRotationCoverOverlayRef.get();
        if (old != null && old.getParent() != null) return;
        if (decor == null) return;
        // 1.2.26：onCreate.after 里 decor 往往还没 attach，但这时 content 已经 set 完。
        // 直接 addView 即可，MATCH_PARENT 会在第一次 layout 时铺满；不要等 attach，
        // 否则 AM 会先画一帧主页/灰壳，黑幕晚 200~300ms 才盖上。
        if (!(decor instanceof ViewGroup)) return;
        final android.widget.FrameLayout overlay = new android.widget.FrameLayout(a);
        // 1.2.25：不再用封面渐变色，纯黑。黑屏比“旧帧/灰壳/桌面小卡片”干净。
        overlay.setBackgroundColor(0xFF000000);
        overlay.setClickable(true);
        overlay.setFocusable(false);
        ((ViewGroup) decor).addView(overlay, new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        sRotationCoverOverlayRef = new WeakReference<View>(overlay);
        AmLog.i(TAG, "black curtain added " + decor.getWidth() + "x" + decor.getHeight());
        final long attachedAt = SystemClock.uptimeMillis();
        overlay.postDelayed(new Runnable() {
            public void run() {
                if (overlay.getParent() == null) return;
                long age = SystemClock.uptimeMillis() - attachedAt;
                // 1.2.25：黑幕一直盖到播放页/封面真就绪，最多 6s；不再 1.2s 就撤。
                // 1.3.1：回竖屏是补丁路径，最多只压 2.5s，避免又出现长时间黑屏。
                long maxHold = sReturnTransition ? 1500L : 2600L; // 1.5.4：黑幕只负责盖住转屏那一瞬，别压太久
                if (age < maxHold && (age < 500L || !rotationCoverReady(a))) {
                    overlay.postDelayed(this, 100L);
                    return;
                }
                overlay.animate().alpha(0f).setDuration(220L).withEndAction(new Runnable() {
                    public void run() {
                        try {
                            ViewParent parent = overlay.getParent();
                            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(overlay);
                        } catch (Throwable ignored) {
                        }
                        if (sRotationCoverOverlayRef.get() == overlay) {
                            sRotationCoverOverlayRef = new WeakReference<>(null);
                        }
                        sRotationCoverArmed = false;
                        sReturnTransition = false;
                    }
                }).start();
            }
        }, 300L);
    }

    /** 黑幕撤掉的时机：只要全屏播放页真的已经显示出来，不要求封面/歌词/队列全部加载完。
     *  1.2.27：之前等 SHEET_EXPANDED + artwork drawable，会把黑幕拖到 6~7 秒；
     *  实际播放页在 4 秒左右就已经可见，黑色方块背景也已经没了。 */
    private static boolean rotationCoverReady(final Activity a) {
        if (sCurtainOff) return true;
        try {
            View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (decor == null) return false;
            View host = findByIdName(decor, "player_fragments_host");
            if (host == null) {
                // 7.1.0 起这个 id 可能改名/被合并：退一步看播放页 sheet 本身是否已经在窗口里，
                // 免得黑幕一直判「没就绪」把屏压死成黑屏。
                View sv = sSheetViewRef == null ? null : sSheetViewRef.get();
                return sv != null && sv.isShown() && sv.getHeight() > 10;
            }
            if (!host.isShown() || host.getWidth() < 10 || host.getHeight() < 10) return false;
            View player = findByIdName(decor, "player_container");
            if (player == null) {
                // 7.1.0 上这个 id 取不到时，只要播放页容器已经铺开就算就绪，
                // 否则黑幕会一直判「没就绪」压到 maxHold 才撤。
                return host.getHeight() > decor.getHeight() / 3;
            }
            if (player.getVisibility() != View.VISIBLE || !player.isShown()) {
                return false;
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void clearRotationCover() {
        View old = sRotationCoverOverlayRef.get();
        if (old != null && old.getParent() instanceof ViewGroup) {
            ((ViewGroup) old.getParent()).removeView(old);
        }
        sRotationCoverOverlayRef = new WeakReference<>(null);
        sRotationCoverArmed = false;
        sRotationCoverAtMs = 0L;
        sReturnTransition = false;
    }

    private static void setLandscape(final Activity a) {
        if (a == null) return;
        sReturnTransition = false;
        boolean firstLandscape = !sAppliedLandscape;
        // 队列开着时先把浮层藏掉再转：旧窗口的队列卡片不参与系统转场，新窗口也少一层要收拾的视图。
        ipqPreHideForRotation();
        // 1.2.23：转之前先把三点菜单关掉。菜单窗口跟着 Activity 一起转时，
        // 系统会多等一轮窗口动画，实测会把整段转场拖到 2s 左右。
        dismissActionSheet(a, null);
        // 1.2.25：先把旧窗口铺成纯黑，并多等 300ms 让 ActionSheet 真正关掉。
        // MIUI 把旧窗口缩成卡片时，卡片里是黑的，不再是菜单/播放页。
        final boolean curtainAdded = firstLandscape && showOldBlackCurtain(a);
        if (firstLandscape) {
            // 保留封面复制，供新窗口 artwork 空窗补图；不再抓旧窗口快照。
            captureRotationCoverColor(a);
        }
        setRotationAnimationJumpcut(a);
        final Runnable apply = new Runnable() {
            public void run() {
                try {
                    if (!sWant || a.isFinishing()) return;
                    sRestoring = true;
                    try {
                        a.setRequestedOrientation(LANDSCAPE);
                    } finally {
                        sRestoring = false;
                    }
                } catch (Throwable t) {
                    AmLog.e(TAG, "setLandscape FAILED", t);
                }
            }
        };
        final View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
        if (curtainAdded && decor != null) {
            // 300ms 关菜单，再等两帧让黑幕真的合成进旧窗口，最后才转。
            decor.postDelayed(new Runnable() {
                public void run() {
                    decor.postOnAnimation(new Runnable() {
                        public void run() {
                            decor.postOnAnimation(apply);
                        }
                    });
                }
            }, 300L);
        } else {
            apply.run();
        }
        sAppliedLandscape = true;
        sLandscapeAtMs = SystemClock.uptimeMillis();
        sEnterAtMs = SystemClock.uptimeMillis();
        sMissingFrames = 0;
        startFrameWatch();
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        startWatcher();
        AmLog.i(TAG, "landscape applied");
        // 刚旋转完 AM 的 sheet 可能停在 alpha 中间值（竖屏队列→横屏时特别明显），补几轮不透明
        final Activity fa = a;
        long[] ds = new long[]{350, 900};
        for (int i = 0; i < ds.length; i++) {
            sHandler.postDelayed(new Runnable() {
                public void run() { forceSheetOpaque(fa.getWindow().getDecorView()); }
            }, ds[i]);
        }
    }

    public static void forcePortrait(final Activity a) {
        AmLog.i(TAG, "forcePortrait\n" + AmLog.stack(10));
        // 1.5.3：一旦决定回竖屏，进入宽限期就作废，别再用 sEntering 把后面的收起事件吞掉。
        sEntering = false;
        if (a == null) return;
        // 2.0.1：准备阶段（黑幕/抓色）失败不能放弃转竖屏——旧写法直接 return，而 sWant/mode 已经清了，
        // 结果窗口卡在横屏且再没人来纠正。失败就无黑幕直接转。
        boolean fromLandscape0 = false;
        boolean curtainAdded0 = false;
        View decor0 = null;
        try {
            AmLog.i(TAG, "forcePortrait -> req=" + a.getRequestedOrientation()
                    + " orientation=" + a.getResources().getConfiguration().orientation);
            decor0 = a.getWindow() == null ? null : a.getWindow().getDecorView();
            int dw = decor0 == null ? 0 : decor0.getWidth();
            int dh = decor0 == null ? 0 : decor0.getHeight();
            fromLandscape0 = sAppliedLandscape && sInFg && !a.isFinishing()
                    && (dw > dh || a.getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
            if (fromLandscape0) {
                // 1.3.1：沿用竖屏转横屏的黑幕路径：旧窗口先铺黑、抓封面主色，
                // 再等 120ms + 两帧让黑幕进 old-window snapshot，最后才请求竖屏。
                sReturnTransition = true;
                curtainAdded0 = showOldBlackCurtain(a);
                captureRotationCoverColor(a);
                sRotationCoverArmed = true;
                sRotationCoverAtMs = SystemClock.uptimeMillis();
                setRotationAnimationJumpcut(a);
                AmLog.i(TAG, "portrait black curtain armed curtain=" + curtainAdded0);
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "forcePortrait prepare FAILED (rotate anyway)", t);
            curtainAdded0 = false;
        }
        final boolean fromLandscape = fromLandscape0;
        final boolean curtainAdded = curtainAdded0;
        final View decor = decor0;
        final Runnable apply = new Runnable() {
            public void run() {
                try {
                    if (a.isFinishing() || (Build.VERSION.SDK_INT >= 17 && a.isDestroyed())) {
                        sAppliedLandscape = false;
                        clearRotationSnapshot();
                        clearRotationCover();
                        return;
                    }
                    sRestoring = true;
                    try {
                        a.setRequestedOrientation(PORTRAIT);
                    } finally {
                        sRestoring = false;
                    }
                    AmLog.i(TAG, "forcePortrait applied req=PORTRAIT ipqOn=" + sIpqOn);
                    sAppliedLandscape = false;
                    if (!fromLandscape) {
                        clearRotationSnapshot();
                        clearRotationCover();
                    }
                    if (!sIpqOn) dropPrewarmFragment();
                    sPrewarmFailed = false;
                } catch (Throwable t) {
                    AmLog.e(TAG, "forcePortrait FAILED", t);
                }
            }
        };
        if (curtainAdded && decor != null) {
            // 与 setLandscape 同一套合成时序，但回竖屏没有 ActionSheet 要关：
            // 120ms + 两帧足够让黑幕进 old-window snapshot，比原来少等约 180ms。
            decor.postDelayed(new Runnable() {
                public void run() {
                    decor.postOnAnimation(new Runnable() {
                        public void run() {
                            decor.postOnAnimation(apply);
                        }
                    });
                }
            }, PORTRAIT_CURTAIN_COMPOSITE_MS);
        } else {
            apply.run();
        }
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        sHandler.postDelayed(new Runnable() {
            public void run() {
                try {
                    if (!sWant && !a.isFinishing()
                            && !(Build.VERSION.SDK_INT >= 17 && a.isDestroyed())
                            && a.getRequestedOrientation() != PORTRAIT) {
                        sRestoring = true;
                        try {
                            a.setRequestedOrientation(PORTRAIT);
                        } finally {
                            sRestoring = false;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }, 500L);
    }

    /** 已挂过 count/index 的数据源类（7.1.x 类名每版都会变，按实例类挂、每类一次）。 */
    private static final java.util.HashSet<Class<?>> sHookedDsClasses = new java.util.HashSet<>();
    private static boolean sLegacyDsHooked;

    private static boolean hasMethod(Class<?> cls, String name, Class<?>... params) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                c.getDeclaredMethod(name, params);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /** 7.1.x：类名可能整体换掉，从数据源里取一条真实行当模板，用它自己的类。 */
    private static Class<?> resolveRowItemClass(Object source, ClassLoader cl) {
        try {
            return XposedHelpers.findClass("com.apple.android.music.model.CommonHeaderCollectionItem", cl);
        } catch (Throwable ignored) {
        }
        try {
            Object c = XposedHelpers.callMethod(source, "getItemCount");
            int n = c instanceof Integer ? ((Integer) c).intValue() : 0;
            for (int i = 0; i < Math.min(n, 8); i++) {
                Object it = XposedHelpers.callMethod(source, "getItemAtIndex", i);
                if (it != null && hasMethod(it.getClass(), "setSubTitle")) {
                    AmLog.i(TAG, "row item class from template row: " + it.getClass().getName());
                    return it.getClass();
                }
            }
        } catch (Throwable t) {
            AmLog.i(TAG, "resolveRowItemClass template failed: " + t);
        }
        return null;
    }

    /** 数据源：先按 7.0.x 的 fragment 字段拿，拿不到直接从列表 adapter 取（不认字段名）。 */
    private static Object resolveDataSource(Object frag, View root) {
        try {
            for (Class<?> c = frag.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    Object v;
                    try {
                        f.setAccessible(true);
                        v = f.get(frag);
                    } catch (Throwable t) {
                        continue;
                    }
                    if (v == null) continue;
                    try {
                        Object ds = XposedHelpers.callMethod(v, "getDataSource");
                        if (ds != null && hasMethod(ds.getClass(), "getItemAtIndex", Integer.TYPE)) {
                            AmLog.i(TAG, "dataSource via field " + f.getName() + " -> " + ds.getClass().getName());
                            return ds;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable t) {
            AmLog.i(TAG, "dataSource field scan failed: " + t);
        }
        try {
            if (root instanceof ViewGroup) {
                ViewGroup list = findList((ViewGroup) root);
                if (list != null) {
                    Object ad = XposedHelpers.callMethod(list, "getAdapter");
                    if (ad != null && hasMethod(ad.getClass(), "getItemAtIndex", Integer.TYPE)) {
                        AmLog.i(TAG, "dataSource via adapter -> " + ad.getClass().getName());
                        return ad;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * 7.1.0 把数据源搬进了混淆类，类名每版都可能变；
     * 按实例反射取声明方法，一个类只挂一次，用 thisObject 过滤当前 sheet。
     */
    private static void ensureDataSourceHooks(Object source) {
        if (source == null || sLegacyDsHooked) return;
        Class<?> cls = source.getClass();
        synchronized (sHookedDsClasses) {
            if (sHookedDsClasses.contains(cls)) return;
            java.lang.reflect.Method count = null;
            java.lang.reflect.Method at = null;
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                if (count == null) {
                    try {
                        count = c.getDeclaredMethod("getItemCount", new Class<?>[0]);
                    } catch (Throwable ignored) {
                    }
                }
                if (at == null) {
                    try {
                        at = c.getDeclaredMethod("getItemAtIndex", new Class<?>[]{Integer.TYPE});
                    } catch (Throwable ignored) {
                    }
                }
                if (count != null && at != null) break;
            }
            if (count == null || at == null) {
                AmLog.i(TAG, "dataSource hooks skipped: " + cls.getName());
                return;
            }
            try {
                XposedHelpers.findAndHookMethod(count.getDeclaringClass(), "getItemCount", new Object[]{new XC_MethodHook() {
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam param) {
                        if (param.thisObject != sSource || sRowItem == null) return;
                        Object r = param.getResult();
                        if (!(r instanceof Integer)) return;
                        int n = ((Integer) r).intValue();
                        sOriginalCount = n;
                        int i2 = n + 1;
                        param.setResult(Integer.valueOf(i2));
                        if (sLastLoggedCount != i2) {
                            sLastLoggedCount = i2;
                            AmLog.i(TAG, "itemCount " + n + " -> " + i2);
                        }
                    }
                }});
                XposedHelpers.findAndHookMethod(at.getDeclaringClass(), "getItemAtIndex", new Object[]{Integer.TYPE, new XC_MethodHook() {
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam param) {
                        if (param.thisObject != sSource || sRowItem == null || sOriginalCount < 0) return;
                        Object a = param.args[0];
                        if (a instanceof Integer && ((Integer) a).intValue() == sOriginalCount) {
                            AmLog.i(TAG, "return row item for index " + a);
                            param.setResult(sRowItem);
                        }
                    }
                }});
                sHookedDsClasses.add(cls);
                AmLog.i(TAG, "dataSource hooks installed on " + count.getDeclaringClass().getName());
            } catch (Throwable t) {
                AmLog.e(TAG, "dataSource hooks FAILED on " + cls.getName(), t);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    /** 7.1.0：状态字段改名后 onCreate 时可能读到 0/-1。只跳过明确收起/隐藏，未知就补挂一次。 */
    /** 7.1.0 上 getState 不可用，readState 只能拿缓存 sSheetState，它会滞后（22:48 日志：播放页里
     *  点三点菜单，onViewCreated 时读到的还是 4）。所以除状态外再用播放页 sheet 的几何位置兜底：
     *  BottomSheet 展开时贴窗口顶部（top≈0），收成迷你条/隐藏时整体下移。 */
    private static boolean playerPageExpandedGeometrically() {
        try {
            View sheet = sSheetViewRef == null ? null : sSheetViewRef.get();
            if (sheet == null || !sheet.isAttachedToWindow()) return false;
            int h = sheet.getHeight();
            if (h <= 0) return false;
            return sheet.getTop() <= Math.max(1, h / 4);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean rowInjectAllowed(Object frag, View root) {
        int st = readState(findBehavior(activityOf(frag)));
        if (st < 0 && sSheetKnown) st = sSheetState;
        if (st != SHEET_COLLAPSED && st != SHEET_HIDDEN) return true;
        return playerPageExpandedGeometrically();
    }

    static void onSheetViewReady(final Object frag, final View root, final ClassLoader cl) {
        try {
            adoptActivityFrom(root);
            int st = readState(findBehavior(activityOf(frag)));
            if (st < 0 && sSheetKnown) st = sSheetState;
            AmLog.i(TAG, "sheet shown state=" + st + " mode=" + mode());
            if (rowInjectAllowed(frag, root)) {
                attachRow(frag, root, cl);
                return;
            }
            // 2.0.2：菜单弹出瞬间播放页状态可能还没更新（读到的还是 4/5），旧逻辑 200ms 复查一次失败
            // 就放弃，注入行永远不出现（Issue 反馈“首次打开缺失，重进菜单才有”，22:48 日志复现）。
            // 改为菜单存活期间持续复查（≤3s），读到展开态或几何上播放页已展开就补挂；
            // 菜单关闭（root 脱窗）或已挂过就停。
            final int[] tries = new int[1];
            final Handler h = new Handler(Looper.getMainLooper());
            h.postDelayed(new Runnable() {
                public void run() {
                    try {
                        if (root == null || !root.isAttachedToWindow()) return;
                        if (sSheetFrag == frag && sRowItem != null) return;
                        if (rowInjectAllowed(frag, root)) {
                            AmLog.i(TAG, "sheet retry attach state=" + readState(findBehavior(activityOf(frag)))
                                    + " geo=" + playerPageExpandedGeometrically() + " try=" + tries[0]);
                            attachRow(frag, root, cl);
                            return;
                        }
                        if (++tries[0] < 15) h.postDelayed(this, 200L);
                    } catch (Throwable ignored) {
                    }
                }
            }, 200L);
        } catch (Throwable t) {
            AmLog.e(TAG, "onSheetViewReady FAILED", t);
        }
    }

    /** 结构特征：类名含 actionsheet，或者列表里已经是 CommonHeaderCollectionItem 行。 */
    private static boolean looksLikeActionSheet(Object frag, View root) {
        if (frag == null || root == null) return false;
        try {
            if (frag.getClass().getName().toLowerCase().contains("actionsheet")) return true;
        } catch (Throwable ignored) {
        }
        try {
            if (!(root instanceof ViewGroup)) return false;
            ViewGroup list = findList((ViewGroup) root);
            if (list == null) return false;
            Object ad = XposedHelpers.callMethod(list, "getAdapter");
            if (ad == null) return false;
            Object c = XposedHelpers.callMethod(ad, "getItemCount");
            int n = c instanceof Integer ? ((Integer) c).intValue() : 0;
            for (int i = 0; i < Math.min(n, 3); i++) {
                Object it = XposedHelpers.callMethod(ad, "getItemAtIndex", i);
                if (it != null && it.getClass().getName().contains("HeaderCollectionItem")) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static void attachRow(Object obj, View view, ClassLoader classLoader) {
        Drawable drawable;
        Object newInstance;
        markMenuOpen(view); // 2.0.1：菜单打开期间 tick 不做全树/毛玻璃重活
        adoptActivityFrom(view); // 2.0.1：插件晚加载时把 sActivity 补上，点击/tick 才有 Activity 可用
        if (obj != null && obj == sSheetFrag && sRowItem != null) {
            AmLog.i(TAG, "row already attached for this sheet");
            return;
        }
        try {
            Object callMethod = resolveDataSource(obj, view);
            if (callMethod == null) {
                AmLog.i(TAG, "no dataSource");
                return;
            }
            String str = mode() ? "已开启" : "已关闭";
            Class findClass = resolveRowItemClass(callMethod, classLoader);
            if (findClass == null) {
                AmLog.e(TAG, "row item class not found", new Throwable("no class"));
                return;
            }
            try {
                drawable = sAppCtx.getDrawable(sAppCtx.getResources().getIdentifier("ic_nowplaying_fullscreen_cast", "drawable", TARGET_PKG));
            } catch (Throwable th) {
                drawable = null;
            }
            newInstance = null;
            try {
                newInstance = drawable != null
                        ? XposedHelpers.newInstance(findClass, new Object[]{ROW_TITLE, drawable})
                        : XposedHelpers.newInstance(findClass, new Object[]{ROW_TITLE});
            } catch (Throwable thCtor) {
                AmLog.i(TAG, "row ctor (String,Drawable) failed: " + thCtor);
            }
            if (newInstance == null) {
                try {
                    newInstance = XposedHelpers.newInstance(findClass, new Object[]{ROW_TITLE});
                } catch (Throwable thCtor2) {
                    AmLog.e(TAG, "row ctor (String) failed", thCtor2);
                    return;
                }
            }
            try {
                XposedHelpers.callMethod(newInstance, "setSubTitle", new Object[]{str});
            } catch (Throwable th2) {
                AmLog.i(TAG, "setSubTitle failed: " + th2);
            }
            try {
                XposedHelpers.setObjectField(newInstance, "subTitle", str);
            } catch (Throwable th3) {
                AmLog.i(TAG, "subTitle field failed: " + th3);
            }
            // 让注入行与真实菜单行结构一致：直接 new 出来的 CommonHeaderCollectionItem 缺少真实行里
            // 决定「视图类型 / 图标 / 行高」的那些字段，菜单会拿另一种行来渲染它（无图标、行高被压扁、
            // 贴着屏幕底部被裁掉），冷启动时最明显。这里从数据源里取一条真实行当模板，把字段拷过来再改回自己的文案。
            try {
                syncWithTemplate(callMethod, findClass, newInstance, drawable);
            } catch (Throwable th5) {
                AmLog.i(TAG, "template sync failed: " + th5);
            }
            AmLog.i(TAG, "row subtitle=" + str + " mode=" + mode());
            sSource = callMethod;
            sRowItem = newInstance;
            sOriginalCount = -1;
            sSheetFrag = obj;
            ensureDataSourceHooks(callMethod);
            AmLog.i(TAG, "row item prepared: " + callMethod.getClass().getName());
            hookClick(view, obj);
            hookRowAttach(view, obj, 0);
            // 插入后强制列表重新量一次，避免行高按旧数据算（冷启动时最后一行被裁切就是这个原因）
            final View sheetView = view;
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                public void run() {
                    try {
                        ViewGroup list = findList((ViewGroup) sheetView);
                        if (list == null) return;
                        list.requestLayout();
                        AmLog.i(TAG, "notifyDataSetChanged done, list=" + list.getHeight());
                    } catch (Throwable t) {
                        AmLog.i(TAG, "notify nudge failed: " + t);
                    }
                }
            }, 150L);
        } catch (Throwable th4) {
            AmLog.e(TAG, "attachRow FAILED", th4);
        }
    }

    private static void hookClick(final View view, final Object obj) {
        final Handler handler = new Handler(Looper.getMainLooper());
        final int[] iArr = {0};
        handler.post(new Runnable() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.11
            @Override // java.lang.Runnable
            public void run() {
                try {
                    View findRowItem = LandscapeCore.findRowItem(view);
                    if (findRowItem != null) {
                        findRowItem.setOnClickListener(new View.OnClickListener() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.11.1
                            @Override // android.view.View.OnClickListener
                            public void onClick(View view2) {
                                LandscapeCore.toggle(obj, view2.getContext());
                            }
                        });
                        AmLog.i(LandscapeCore.TAG, "click attached, row=" + findRowItem.getWidth() + "x" + findRowItem.getHeight());
                        paintRowIcon(findRowItem);
                        handler.postDelayed(new Runnable() {
                            public void run() {
                                View again = LandscapeCore.findRowItem(view);
                                if (again != null) LandscapeCore.paintRowIcon(again);
                            }
                        }, 300L);
                        handler.postDelayed(new Runnable() {
                            public void run() {
                                View again = LandscapeCore.findRowItem(view);
                                if (again != null) LandscapeCore.paintRowIcon(again);
                            }
                        }, 900L);
                        return;
                    }
                } catch (Throwable th) {
                    AmLog.e(LandscapeCore.TAG, "hookClick FAILED", th);
                }
                int[] iArr2 = iArr;
                int i = iArr2[0] + 1;
                iArr2[0] = i;
                if (i < 20) {
                    handler.postDelayed(this, 60L);
                }
            }
        });
    }

    // 2.0.1：注入行的点击必须「无论滑到哪里」都挂上。旧 hookClick 只在菜单打开后 60ms×20 次里
    // 找一次行；横屏菜单矮，注入行在最后一行，不在首屏时永远挂不上 → 用户滑到底再点，
    // 事件走到 AM 原生点击（按行号索引它自己的 8 条列表，第 9 行越界）→ 闪退（Issue #1 第 3 条）。
    private static final java.util.Map<View, Boolean> sClickLists =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<View, Boolean>());

    private static void attachRowClick(final View row, final Object obj) {
        if (row == null) return;
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    toggle(obj, v.getContext());
                } catch (Throwable t) {
                    AmLog.e(TAG, "row click FAILED", t);
                }
            }
        });
        try {
            paintRowIcon(row);
        } catch (Throwable ignored) {
        }
    }

    /** 用 RecyclerView 的子视图 attach 回调：任何行（含被回收后重新绑定的）一进窗口就认一次、
     *  重挂我们的点击，不轮询、不在滚动时扫整棵树。 */
    private static void hookRowAttach(final View view, final Object obj, final int attempt) {
        try {
            ViewGroup list = view instanceof ViewGroup ? findList((ViewGroup) view) : null;
            if (list == null) {
                // 2.0.2：onViewCreated 那一刻 ActionSheet 的 RecyclerView 还没挂进根视图
                // （日志里 click attached 要晚 ~75ms 才出现），旧写法在这里静默 return，
                // attach 监听其实从来没装上（两版日志都没有 "menu list attach-hook installed"）。
                // 没找到就重试几次，最多 ~1.4s。
                // onViewCreated 时 Fragment 根视图通常还没 attach 到窗口，不能拿 isAttachedToWindow 当条件
                // （22:56 日志装了 2.0.2 仍无 installed 就是因为这个）；仅按次数重试，列表关掉后自然找不到。
                if (attempt < 12 && view != null) {
                    new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                        public void run() {
                            hookRowAttach(view, obj, attempt + 1);
                        }
                    }, 120L);
                }
                return;
            }
            synchronized (sClickLists) {
                if (sClickLists.containsKey(list)) return;
            }
            Class<?> iface = null;
            try {
                iface = Class.forName("androidx.recyclerview.widget.RecyclerView$OnChildAttachStateChangeListener",
                        false, list.getClass().getClassLoader());
            } catch (Throwable ignored) {
            }
            if (iface != null) {
                Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                        list.getClass().getClassLoader(), new Class<?>[]{iface},
                        new java.lang.reflect.InvocationHandler() {
                            public Object invoke(Object pr, java.lang.reflect.Method m, Object[] args) {
                                try {
                                    if ("onChildViewAttachedToWindow".equals(m.getName())
                                            && args != null && args.length == 1 && args[0] instanceof View) {
                                        final View child = (View) args[0];
                                        child.post(new Runnable() {
                                            public void run() {
                                                try {
                                                    if (containsText(child, ROW_TITLE)) {
                                                        attachRowClick(child, obj);
                                                    }
                                                } catch (Throwable ignored) {
                                                }
                                            }
                                        });
                                    }
                                } catch (Throwable ignored) {
                                }
                                return null;
                            }
                        });
                list.getClass().getMethod("addOnChildAttachStateChangeListener", iface).invoke(list, proxy);
                synchronized (sClickLists) {
                    sClickLists.put(list, Boolean.TRUE);
                }
                AmLog.i(TAG, "menu list attach-hook installed");
                return;
            }
        } catch (Throwable t) {
            AmLog.i(TAG, "menu list attach-hook failed: " + t);
        }
        // 拿不到接口也不覆盖 AM 自己的 hierarchy listener；首屏行由 hookClick 的短轮询、后续行由 tick 兜底。
    }

    /** 菜单开着时 tick 顺带兜底一次：行已可见就把点击重挂回我们的（防 RecyclerView rebind 换掉）。 */
    private static void ensureRowClick() {
        try {
            if (sRowItem == null || sSheetFrag == null) return;
            View root = sMenuRootRef == null ? null : sMenuRootRef.get();
            if (root == null) return;
            View row = findRowItem(root);
            if (row != null) attachRowClick(row, sSheetFrag);
        } catch (Throwable ignored) {
        }
    }

    /** 1.2.13：不只依赖传进来的 obj，遍历 support/native FragmentManager 把 ActionSheet 真正关掉。 */
    private static void dismissActionSheet(Activity a, Object obj) {
        clearMenuOpen(); // 2.0.1：主动关菜单即解除菜单门（根视图离窗回调再兜一次）
        if (obj != null) {
            // 2.0.1：只调一次。旧写法 dismiss() + dismissAllowingStateLoss() 连调，第二次在已移除的
            // fragment 上再提交一次事务，转屏重建窗口期容易抛 IllegalStateException。
            boolean done = false;
            try {
                obj.getClass().getMethod("dismissAllowingStateLoss", new Class[0]).invoke(obj, new Object[0]);
                done = true;
            } catch (Throwable ignored) {
            }
            if (!done) {
                try {
                    obj.getClass().getMethod("dismiss", new Class[0]).invoke(obj, new Object[0]);
                } catch (Throwable ignored) {
                }
            }
        }
        if (a == null) return;
        String[] fms = {"getSupportFragmentManager", "getFragmentManager"};
        for (String name : fms) {
            try {
                Object fm = a.getClass().getMethod(name, new Class[0]).invoke(a, new Object[0]);
                java.util.List<?> fs = (java.util.List<?>) fm.getClass().getMethod("getFragments", new Class[0]).invoke(fm, new Object[0]);
                if (fs == null) continue;
                for (Object f : fs) {
                    if (f == null) continue;
                    String cn = f.getClass().getName();
                    if (!cn.equals(SHEET_CLASS) && !cn.endsWith("ActionSheetDialogFragment")) continue;
                    try {
                        f.getClass().getMethod("dismissAllowingStateLoss", new Class[0]).invoke(f, new Object[0]);
                    } catch (Throwable ignored) {
                        try {
                            f.getClass().getMethod("dismiss", new Class[0]).invoke(f, new Object[0]);
                        } catch (Throwable ignored2) {
                        }
                    }
                    AmLog.i(TAG, "dismiss action sheet " + cn);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static void toggle(Object obj, Context context) {
        try {
            toggleInner(obj, context);
        } catch (Throwable t) {
            // 2.0.1：点击路径绝不把异常抛回 AM（宿主栈里没有我们的留痕，直崩难定位）。
            AmLog.e(TAG, "toggle FAILED", t);
        }
    }

    private static void toggleInner(Object obj, Context context) {
        boolean mode = mode();
        Activity activityOf = activityOf(obj);
        if (activityOf == null) {
            activityOf = activityOf2(context);
        }
        if (activityOf == null) {
            // 2.0.1：AM++ 懒加载插件时 Activity 的生命周期回调一次都收不到，sActivity 恒 null。
            // 点击时再拿不到 Activity 就会走「关闭」分支且 forcePortrait 无效果 —— 看起来点了没反应。
            activityOf = activityOrAdopt();
        }
        if (activityOf != null && !mode) {
            setMode(true);
            sArmed = true;
            sOutStreak = 0;
            sWant = true;
            sEntering = true;
            sEnterAtMs = SystemClock.uptimeMillis();
            sHoldUntilMs = SystemClock.uptimeMillis() + 8000L;
            // 1.2.13：先真正关掉 ActionSheet，只留 50ms 让窗口移除，再转屏；比 1.2.12 少等 140ms。
            dismissActionSheet(activityOf, obj);
            resetRow();
            final Activity target = activityOf;
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                public void run() {
                    try {
                        if (target != null && !target.isFinishing()) setLandscape(target);
                    } catch (Throwable t) {
                        AmLog.e(TAG, "delayed setLandscape FAILED", t);
                    }
                }
            }, 50L);
            return;
        }
        // 2.0.1：退出横屏（在菜单里点「横屏模式」取消）。旧路径先 forcePortrait（菜单还开着就转屏+挂黑幕）
        // 再关菜单，转屏重建和菜单事务撞在一起；改成与进入对称：先清状态 -> 先关菜单 ->
        // 等菜单窗口离窗（250ms）-> 再转竖屏。
        setMode(false);
        sWant = false;
        sArmed = false;
        sOutStreak = 0;
        sHoldUntilMs = 0L;
        sEntering = false;
        if (activityOf != null) {
            dismissActionSheet(activityOf, obj);
            resetRow();
            final Activity target = activityOf;
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                public void run() {
                    try {
                        if (target != null && !target.isFinishing()) forcePortrait(target);
                    } catch (Throwable t) {
                        AmLog.e(TAG, "delayed forcePortrait FAILED", t);
                    }
                }
            }, 250L);
        } else {
            dismissActionSheet(null, obj);
            resetRow();
        }
    }

    private static boolean isOurItem(Object item) {
        if (item == null) return false;
        String[] names = {"getContentTitle1", "getContentTitle2", "getContentTitle3",
                "getContentBody1", "getContentBody2", "getContentBody3", "getCaption", "getTitle"};
        for (int i = 0; i < names.length; i++) {
            try {
                Object v = XposedHelpers.callMethod(item, names[i], new Object[0]);
                if (v != null && v.toString().contains(ROW_TITLE)) return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static void syncWithTemplate(Object source, Class<?> itemClass, Object item, Drawable icon) {
        Object template = null;
        for (int i = 0; i < 8 && template == null; i++) {
            try {
                Object it = XposedHelpers.callMethod(source, "getItemAtIndex", i);
                if (it != null && it.getClass() == itemClass) template = it;
            } catch (Throwable ignored) {
            }
        }
        if (template == null) {
            AmLog.i(TAG, "template row not found");
            return;
        }
        int copied = 0;
        for (Class<?> c = itemClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    Object tv = f.get(template);
                    Object mv = f.get(item);
                    if (tv == mv || (tv != null && tv.equals(mv))) continue;
                    f.set(item, tv);
                    copied++;
                    AmLog.i(TAG, "sync " + f.getName() + " : " + f.getType().getSimpleName()
                            + " " + (tv instanceof Drawable ? "drawable" : String.valueOf(tv)));
                } catch (Throwable ignored) {
                }
            }
        }
        AmLog.i(TAG, "template sync copied=" + copied + " from " + template.getClass().getSimpleName());
        // 标题/副标题改回我们自己的
        try { XposedHelpers.callMethod(item, "setTitle", new Object[]{ROW_TITLE}); } catch (Throwable ignored) { }
        try { XposedHelpers.callMethod(item, "setSubTitle", new Object[]{mode() ? "已开启" : "已关闭"}); } catch (Throwable ignored) { }
        // 图标换成横屏图标（抄来的是模板行的图标）
        if (icon != null) {
            for (Class<?> c = itemClass; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    if (Drawable.class.isAssignableFrom(f.getType())) {
                        try {
                            f.setAccessible(true);
                            f.set(item, icon);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }
    }

    /* ---------- 自绘横屏图标 ---------- */

    private static Drawable sRowIcon;

    private static Drawable rowIcon(Context ctx) {
        if (sRowIcon != null) return sRowIcon;
        try {
            float d = ctx.getResources().getDisplayMetrics().density;
            int size = Math.round(24f * d);
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFFFFFFFF);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(1.7f * d);
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            float w = size, h = size;
            // 横过来的手机
            android.graphics.RectF phone = new android.graphics.RectF(w * 0.22f, h * 0.36f, w * 0.78f, h * 0.64f);
            canvas.drawRoundRect(phone, 2.4f * d, 2.4f * d, p);
            canvas.drawLine(w * 0.30f, h * 0.50f, w * 0.42f, h * 0.50f, p);
            // 旋转箭头（上半圈）＋ 箭头尖
            android.graphics.Path arc = new android.graphics.Path();
            android.graphics.RectF oval = new android.graphics.RectF(w * 0.08f, h * 0.08f, w * 0.92f, h * 0.92f);
            arc.addArc(oval, 195f, 110f);
            canvas.drawPath(arc, p);
            android.graphics.Path head = new android.graphics.Path();
            head.moveTo(w * 0.10f, h * 0.30f);
            head.lineTo(w * 0.24f, h * 0.26f);
            head.lineTo(w * 0.17f, h * 0.15f);
            head.close();
            p.setStyle(android.graphics.Paint.Style.FILL);
            canvas.drawPath(head, p);
            sRowIcon = new android.graphics.drawable.BitmapDrawable(ctx.getResources(), bmp);
        } catch (Throwable t) {
            AmLog.e(TAG, "rowIcon FAILED", t);
            sRowIcon = null;
        }
        return sRowIcon;
    }

    /** 直接把行里的 ImageView 换成自绘的横屏图标，绕开 AM 行模板自己的图标绑定逻辑。 */
    static void paintRowIcon(View row) {
        if (row == null) return;
        try {
            Drawable d = rowIcon(row.getContext());
            if (d == null) return;
            java.util.List<android.widget.ImageView> list = new java.util.ArrayList<>();
            collectImageViews(row, list);
            for (android.widget.ImageView iv : list) {
                if (iv.getVisibility() != View.VISIBLE) continue;
                iv.setImageDrawable(d);
                iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                AmLog.i(TAG, "row icon painted " + iv.getWidth() + "x" + iv.getHeight());
                break;
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "paintRowIcon FAILED", t);
        }
    }

    private static void collectImageViews(View v, java.util.List<android.widget.ImageView> out) {
        if (v instanceof android.widget.ImageView) {
            out.add((android.widget.ImageView) v);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectImageViews(g.getChildAt(i), out);
        }
    }

    /* ---------------------- 1.5.0 磨砂玻璃材质 ---------------------- */

    /** 取当前封面当材质源：优先实时页面上的 artwork，其次转场时留下的拷贝。 */
    private static android.graphics.Bitmap frostSource(Activity a) {
        try {
            View decor = a == null || a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (decor != null) {
                View v = findByIdName(decor, "artwork_image");
                if (!(v instanceof android.widget.ImageView)) v = findByIdName(decor, "fullplayerSongImage");
                if (v instanceof android.widget.ImageView) {
                    android.graphics.Bitmap b = ipqBitmapOf(((android.widget.ImageView) v).getDrawable());
                    if (b != null && !b.isRecycled() && b.getWidth() > 8) return b;
                }
            }
        } catch (Throwable ignored) {
        }
        if (sIpqCoverBmp != null && !sIpqCoverBmp.isRecycled()) return sIpqCoverBmp;
        return null;
    }

    /** 8x8 采样算个指纹：换封面立刻能发现，代价可以忽略。 */
    private static int coverSignature(android.graphics.Bitmap b) {
        if (b == null || b.isRecycled()) return 0;
        try {
            android.graphics.Bitmap tiny = android.graphics.Bitmap.createScaledBitmap(b, 8, 8, true);
            int[] px = new int[64];
            tiny.getPixels(px, 0, 8, 0, 0, 8, 8);
            int h = 17;
            for (int i = 0; i < 64; i++) h = h * 31 + px[i];
            if (tiny != b) tiny.recycle();
            return h;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static String frostedKey(Activity a) {
        String k = "";
        try {
            View decor = a == null || a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (decor != null) k = ipqSongKey(decor);
        } catch (Throwable ignored) {
        }
        if (k == null) k = "";
        if (k.length() == 0) {
            android.graphics.Bitmap b = sIpqCoverBmp;
            k = b == null || b.isRecycled() ? "none" : ("cover" + b.getWidth() + "x" + b.getHeight());
        }
        int sig = coverSignature(frostSource(a));
        return k + "|" + sig;
    }

    /** 缩到很小 → 两趟可分离盒式模糊 → 放大回去。小图上做，代价可以忽略。 */
    private static android.graphics.Bitmap frostBlur(android.graphics.Bitmap src, int targetW) {
        if (src == null || src.isRecycled()) return null;
        try {
            int sw = Math.max(1, src.getWidth());
            int sh = Math.max(1, src.getHeight());
            int w = Math.max(24, Math.min(targetW, sw));
            int h = Math.max(24, (int) ((float) sh * w / sw));
            android.graphics.Bitmap small = android.graphics.Bitmap.createBitmap(
                    w, h, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(small);
            android.graphics.Paint bp = new android.graphics.Paint();
            bp.setFilterBitmap(true);
            c.drawBitmap(src, null, new android.graphics.Rect(0, 0, w, h), bp);
            int[] px = new int[w * h];
            small.getPixels(px, 0, w, 0, 0, w, h);
            int r = Math.max(2, Math.min(6, w / 14));
            px = boxBlurPass(px, w, h, r, true);
            px = boxBlurPass(px, w, h, r, false);
            px = boxBlurPass(px, w, h, r, true);
            px = boxBlurPass(px, w, h, r, false);
            small.setPixels(px, 0, w, 0, 0, w, h);
            return small;
        } catch (Throwable t) {
            AmLog.e(TAG, "frostBlur FAILED", t);
            return null;
        }
    }

    private static int[] boxBlurPass(int[] in, int w, int h, int r, boolean horizontal) {
        int[] out = new int[in.length];
        int len = horizontal ? w : h;
        int outer = horizontal ? h : w;
        for (int o = 0; o < outer; o++) {
            int s0 = 0, s1 = 0, s2 = 0, s3 = 0, cnt = 0;
            for (int i = -r; i < len; i++) {
                int add = i + r;
                if (add < len) {
                    int p = horizontal ? in[o * w + add] : in[add * w + o];
                    s0 += (p >>> 24) & 0xFF;
                    s1 += (p >>> 16) & 0xFF;
                    s2 += (p >>> 8) & 0xFF;
                    s3 += p & 0xFF;
                    cnt++;
                }
                int rem = i - r - 1;
                if (rem >= 0) {
                    int p = horizontal ? in[o * w + rem] : in[rem * w + o];
                    s0 -= (p >>> 24) & 0xFF;
                    s1 -= (p >>> 16) & 0xFF;
                    s2 -= (p >>> 8) & 0xFF;
                    s3 -= p & 0xFF;
                    cnt--;
                }
                if (i >= 0 && cnt > 0) {
                    int d = horizontal ? (o * w + i) : (i * w + o);
                    out[d] = (((s0 / cnt) & 0xFF) << 24) | (((s1 / cnt) & 0xFF) << 16)
                            | (((s2 / cnt) & 0xFF) << 8) | ((s3 / cnt) & 0xFF);
                }
            }
        }
        return out;
    }

    private static android.graphics.drawable.Drawable.ConstantState buildFrostedState(
            Activity a, float radiusPx, float dpi) {
        android.graphics.Bitmap bmp = frostBlur(frostSource(a), 128);
        if (bmp == null) return null;
        try {
            // 1.5.1：材质做成完全不透明。
            // 之前描边 + 半透明底会让背后 AM 原生 pane 的卡片边线透出来，
            // 顶边一条横线、左上角一道大弧、右边一条竖线，就是那些"不和谐的线条"。
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(
                    w, h, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(out);
            c.drawColor(0xFF0A0A0C);
            android.graphics.Paint cover = new android.graphics.Paint();
            cover.setFilterBitmap(true);
            cover.setAlpha(235);
            c.drawBitmap(bmp, 0f, 0f, cover);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setColor(0x33000000);
            c.drawRect(0, 0, w, h, p);
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    0x1A000000, 0x99000000, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            android.graphics.drawable.BitmapDrawable bd =
                    new android.graphics.drawable.BitmapDrawable(a.getResources(), out);
            bd.setFilterBitmap(true);
            return bd.getConstantState();
        } catch (Throwable t) {
            AmLog.e(TAG, "buildFrostedState FAILED", t);
            return null;
        }
    }

    /** 把面板换成磨砂玻璃；取不到封面时返回 false，由调用方退回原来的灰渐变。 */
    /** 只负责“把材质建好并缓存”，不碰视图。预热阶段就是靠这个提前付掉构建成本。 */
    private static android.graphics.drawable.Drawable.ConstantState ensureFrostedState(
            Activity a, float radiusPx, float dpi, String why) {
        if (a == null) return null;
        String k2 = frostedKey(a);
        String key = k2 + "|" + (int) radiusPx;
        android.graphics.drawable.Drawable.ConstantState cs = sFrostState;
        if (cs != null && key.equals(sFrostStateKey)) return cs;
        long t0 = SystemClock.uptimeMillis();
        cs = buildFrostedState(a, radiusPx, dpi);
        sFrostState = cs;
        sFrostStateKey = cs == null ? "" : key;
        if (cs != null) {
            // 建好了就等于已经应用到当前歌曲：不记这一笔，下一个 tick 会再建一遍（重复构建）。
            sFrostApplyKey = k2;
            sFrostApplyAtMs = SystemClock.uptimeMillis();
            AmLog.i(TAG, "frosted material built key=" + key + " why=" + why
                    + " cost=" + (SystemClock.uptimeMillis() - t0) + "ms");
        }
        return cs;
    }

    private static boolean applyFrostedPanel(View v, Activity a, float radiusPx, float dpi) {
        if (v == null || a == null) return false;
        try {
            android.graphics.drawable.Drawable.ConstantState cs =
                    ensureFrostedState(a, radiusPx, dpi, "open");
            if (cs == null) return false;
            android.graphics.drawable.Drawable d = cs.newDrawable(v.getResources());
            v.setBackground(d);
            setRoundedLeftOutline(v, radiusPx);
            v.setClipToOutline(true);
            return true;
        } catch (Throwable t) {
            AmLog.e(TAG, "applyFrostedPanel FAILED", t);
            return false;
        }
    }

    /** 左边两角 24dp 圆角、右边贴边的轮廓，给 clipToOutline 用。 */
    private static void setRoundedLeftOutline(View v, final float radiusPx) {
        try {
            v.setOutlineProvider(new android.view.ViewOutlineProvider() {
                public void getOutline(View view, android.graphics.Outline outline) {
                    try {
                        int w = view.getWidth();
                        int h = view.getHeight();
                        if (w <= 0 || h <= 0) return;
                        android.graphics.Path path = new android.graphics.Path();
                        float rr = Math.min(radiusPx, Math.min(w, h) / 2f);
                        path.addRoundRect(0f, 0f, (float) w, (float) h,
                                new float[]{rr, rr, 0f, 0f, 0f, 0f, rr, rr},
                                android.graphics.Path.Direction.CW);
                        outline.setConvexPath(path);
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** 换歌时给已经开着的自绘面板换一张材质，1.2s 节流。 */
    /** 当前封面 drawable 的身份。换歌时 AM 会把 artwork_image 的 drawable 换掉，这里据此立刻发现。 */
    /* 1.6.58：这里原来每 120ms 对整棵 decor 做一次 DFS（findByIdName 每个节点都要
     * Resources.getResourceEntryName，等于一秒上万次字符串分配全压在主线程），
     * 面板开着时会有可感知的小卡顿。改成缓存封面 ImageView：
     * 缓存只是捷径 —— 失效、强制刷新或读不到，都回落到原来那段整树查找，
     * 取到的结果和 1.6.55 一模一样，最坏情况就是多跑一次 DFS。 */
    private static java.lang.ref.WeakReference<View> sFrostArtRef;
    private static int sFrostArtTick = 0;

    private static int frostSourceId(Activity a) {
        try {
            View decor = a == null || a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (decor == null) return 0;
            sFrostArtTick++;
            boolean refresh = (sFrostArtTick % 8) == 0;   // 每 8 轮（约 1s）强制校准一次
            View art = sFrostArtRef == null ? null : sFrostArtRef.get();
            if (art != null && !art.isAttachedToWindow()) {  // 转屏/换页后旧引用立即作废
                art = null;
                sFrostArtRef = null;
            }
            if (art == null || refresh) {
                View v = findByIdName(decor, "artwork_image");
                if (!(v instanceof android.widget.ImageView)) v = findByIdName(decor, "fullplayerSongImage");
                art = v instanceof android.widget.ImageView ? v : null;
                sFrostArtRef = art == null ? null : new java.lang.ref.WeakReference<View>(art);
            }
            if (art instanceof android.widget.ImageView) {
                android.graphics.drawable.Drawable dr = ((android.widget.ImageView) art).getDrawable();
                return dr == null ? 0 : System.identityHashCode(dr);
            }
        } catch (Throwable ignore) {
        }
        return 0;
    }

    /**
     * 1.6.43：面板开着时每 120ms 看一眼封面有没有换。
     * 以前只能等 tick（横屏稳定后 1s 一轮）+ 1200ms 节流，换歌要等一两秒背景才跟上。
     * 这里不等整轮 tick，直接把「封面换代 → 重建材质」的链路缩短到一两帧；
     * 换完封面等 160ms 再取，避开 AM 自己的封面淡入，取到的就是新图。
     */
    private static void startFrostPoll(final Activity a) {
        stopFrostPoll();
        if (a == null || a.getWindow() == null) return;
        final View dec = a.getWindow().getDecorView();
        if (dec == null) return;
        sFrostSrcId = frostSourceId(a);
        sFrostPendingAt = 0;
        sFrostPollRunnable = new Runnable() {
            public void run() {
                if (!sIpqOn || a.isFinishing()) {
                    sFrostPollRunnable = null;
                    return;
                }
                try {
                    android.widget.FrameLayout ov = sIpqOv == null ? null : sIpqOv.get();
                    if (ov == null) {
                        sFrostPollRunnable = null;
                        return;
                    }
                    long now = SystemClock.uptimeMillis();
                    // 2.0.1：菜单打开期间不做毛玻璃重算/取封面，降频到 300ms 等菜单关掉
                    if (menuOpenNow()) {
                        dec.postDelayed(this, 300L);
                        return;
                    }
                    int id = frostSourceId(a);
                    if (id != 0 && id != sFrostSrcId) {
                        sFrostSrcId = id;
                        sFrostPendingAt = now;
                    }
                    if (sFrostPendingAt > 0) {
                        long age = now - sFrostPendingAt;
                        if (age >= 160L) {
                            String before = sFrostApplyKey;
                            float d = a.getResources().getDisplayMetrics().density;
                            boolean ok = applyFrostedPanel(ov, a, 24f * d, d);
                            if (ok && !before.equals(sFrostApplyKey)) {
                                sFrostPendingAt = 0;
                                AmLog.i(TAG, "ipq: frosted switched (artwork changed) lag=" + age + "ms");
                            } else if (age > 1200L) {
                                // 封面始终没到位（比如纯色封面取不到位图），放弃这一轮，别再空转。
                                sFrostPendingAt = 0;
                                AmLog.i(TAG, "ipq: frosted switch gave up after " + age + "ms");
                            }
                        }
                    }
                } catch (Throwable ignore) {
                }
                dec.postDelayed(this, 120L);
            }
        };
        dec.postDelayed(sFrostPollRunnable, 120L);
    }

    private static void stopFrostPoll() {
        if (sFrostPollRunnable == null) return;
        try {
            Activity a = sActivity;
            View decor = a == null || a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (decor != null) decor.removeCallbacks(sFrostPollRunnable);
        } catch (Throwable ignore) {
        }
        sFrostPollRunnable = null;
        sFrostPendingAt = 0;
    }

    private static void maybeRefreshFrosted(Activity a) {
        try {
            if (a == null) return;
            long now = SystemClock.uptimeMillis();
            if (now - sFrostApplyAtMs < 1200L) return;
            android.widget.FrameLayout ov = sIpqOv == null ? null : sIpqOv.get();
            if (ov == null) {
                // 面板没开：把当前封面的材质先在后台时间线里建好（屏幕外预热的一部分），
                // 点开面板时直接 newDrawable，不再现场模糊。
                if (frostSource(a) == null) return;
                sFrostApplyAtMs = now;
                float d = a.getResources().getDisplayMetrics().density;
                ensureFrostedState(a, 24f * d, d, "prewarm");
                return;
            }
            String key = frostedKey(a);
            if (key.equals(sFrostApplyKey)) return;
            sFrostApplyAtMs = now;
            float d = ov.getResources().getDisplayMetrics().density;
            if (applyFrostedPanel(ov, a, 24f * d, d)) {
                AmLog.i(TAG, "ipq: frosted material refreshed");
            }
        } catch (Throwable ignored) {
        }
    }

    private static void resetRow() {
        sSource = null;
        sRowItem = null;
        sOriginalCount = -1;
        sSheetFrag = null;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static View findRowItem(View view) {
        ViewGroup findList = findList((ViewGroup) view);
        if (findList == null) {
            return null;
        }
        for (int i = 0; i < findList.getChildCount(); i++) {
            View childAt = findList.getChildAt(i);
            if (containsText(childAt, ROW_TITLE)) {
                return childAt;
            }
        }
        return null;
    }

    private static ViewGroup findList(ViewGroup viewGroup) {
        ViewGroup findList;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View childAt = viewGroup.getChildAt(i);
            if (childAt.getClass().getName().contains("RecyclerView")) {
                return (ViewGroup) childAt;
            }
            if ((childAt instanceof ViewGroup) && (findList = findList((ViewGroup) childAt)) != null) {
                return findList;
            }
        }
        return null;
    }

    private static boolean containsText(View view, String str) {
        CharSequence text;
        if ((view instanceof TextView) && (text = ((TextView) view).getText()) != null && text.toString().contains(str)) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup viewGroup = (ViewGroup) view;
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                if (containsText(viewGroup.getChildAt(i), str)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean playerVisible(Activity activity) {
        if (activity == null) {
            activity = sActivity;
        }
        if (activity == null) {
            return false;
        }
        try {
            View decorView = activity.getWindow().getDecorView();
            int i = activity.getResources().getDisplayMetrics().heightPixels / 2;
            LinkedHashMap linkedHashMap = new LinkedHashMap();
            boolean scan = scan(decorView, i, linkedHashMap);
            AmLog.i(TAG, "scan found=" + scan + " playerViews=" + linkedHashMap);
            return scan;
        } catch (Throwable th) {
            AmLog.e(TAG, "scan FAILED", th);
            return false;
        }
    }

    private static boolean scan(View view, int i, Map<String, String> map) {
        if (view == null) {
            return false;
        }
        try {
            String name = view.getClass().getName();
            if (name.startsWith("com.apple.android.music.player.")) {
                map.put(name.substring(name.lastIndexOf(46) + 1), (view.isShown() ? "S" : "-") + view.getHeight());
                if (name.equals(PLAYER_VIEW) && view.isShown()) {
                    if (view.getHeight() >= i) {
                        return true;
                    }
                }
            }
        } catch (Throwable th) {
        }
        if (view instanceof ViewGroup) {
            ViewGroup viewGroup = (ViewGroup) view;
            for (int i2 = 0; i2 < viewGroup.getChildCount(); i2++) {
                if (scan(viewGroup.getChildAt(i2), i, map)) {
                    return true;
                }
            }
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static Activity activityOf(Object obj) {
        if (obj == null) {
            return sActivity;
        }
        try {
            Object invoke = obj.getClass().getMethod("getActivity", new Class[0]).invoke(obj, new Object[0]);
            if (invoke instanceof Activity) {
                return (Activity) invoke;
            }
        } catch (Throwable th) {
        }
        return sActivity;
    }

    /** 2.0.1：从 ActivityThread.mActivities 里取当前活着的 Activity（框架类名不混淆）。 */
    private static Activity currentActivityViaAT() {
        try {
            Class<?> atCls = Class.forName("android.app.ActivityThread");
            java.lang.reflect.Method cur = atCls.getDeclaredMethod("currentActivityThread");
            cur.setAccessible(true);
            Object at = cur.invoke(null);
            if (at == null) return null;
            java.lang.reflect.Field f = atCls.getDeclaredField("mActivities");
            f.setAccessible(true);
            Object map = f.get(at);
            if (map instanceof java.util.Map) {
                for (Object rec : ((java.util.Map<?, ?>) map).values()) {
                    Activity a = activityOfRecord(rec);
                    if (a != null) return a;
                }
            } else if (map instanceof android.util.SparseArray) {
                android.util.SparseArray<?> sa = (android.util.SparseArray<?>) map;
                for (int i = 0; i < sa.size(); i++) {
                    Activity a = activityOfRecord(sa.valueAt(i));
                    if (a != null) return a;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean sAtAdoptWarned = false;
    private static boolean sInitResetDone = false;

    /** 2.0.1：拿当前 Activity；sActivity 空就反射问 ActivityThread 要一个。 */
    private static Activity activityOrAdopt() {
        Activity a = sActivity;
        if (a != null && !a.isFinishing()) {
            return a;
        }
        a = currentActivityViaAT();
        if (a != null) {
            sActivity = a;
            AmLog.i(TAG, "adopt activity via ActivityThread: " + a.getClass().getSimpleName());
        } else if (!sAtAdoptWarned) {
            sAtAdoptWarned = true;
            AmLog.i(TAG, "adopt via ActivityThread failed (reflection blocked?)");
        }
        return a;
    }

    private static Activity activityOfRecord(Object rec) {
        try {
            if (rec == null) return null;
            java.lang.reflect.Field f = rec.getClass().getDeclaredField("activity");
            f.setAccessible(true);
            Object v = f.get(rec);
            if (v instanceof Activity) {
                Activity a = (Activity) v;
                if (!a.isFinishing()) return a;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 2.0.1：插件晚于 Activity 启动（AM++ 懒加载）时 sActivity 一直是 null，
     *  展开回调拿不到 Activity 就永远不转屏、tick 也直接返回。从看到的任何 View 反推 Activity 补上。 */
    private static void adoptActivityFrom(View v) {
        try {
            if (v == null) return;
            Activity cur = sActivity;
            boolean alive = false;
            try {
                alive = cur != null && !cur.isFinishing()
                        && (Build.VERSION.SDK_INT < 17 || !cur.isDestroyed());
            } catch (Throwable ignored) {
            }
            if (alive) return;
            Activity a = activityOf2(v.getContext());
            if (a == null || a.isFinishing()) return;
            sActivity = a;
            AmLog.i(TAG, "adopt activity from view: " + a.getClass().getSimpleName());
        } catch (Throwable ignored) {
        }
    }

    private static Activity activityOf2(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static boolean mode() {
        try {
            if (sAppCtx == null) {
                return false;
            }
            return sAppCtx.getSharedPreferences(PREFS, 0).getBoolean(KEY_LAND, false);
        } catch (Throwable th) {
            return false;
        }
    }

    private static void setMode(boolean z) {
        try {
            if (sAppCtx == null) {
                return;
            }
            sAppCtx.getSharedPreferences(PREFS, 0).edit().putBoolean(KEY_LAND, z).apply();
            AmLog.i(TAG, "mode -> " + z);
        } catch (Throwable th) {
            AmLog.e(TAG, "setMode FAILED", th);
        }
    }
}
