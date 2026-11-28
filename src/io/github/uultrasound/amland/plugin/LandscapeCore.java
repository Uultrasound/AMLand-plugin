package io.github.uultrasound.amland.plugin;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.Drawable;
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
    private static final String TAG = "AMLand";
    private static final boolean QUEUE_DOCK_ENABLED = false;
    /** iPad 方案：把播放页宿主放宽到整屏（和 dock 互斥，先只留一个开着）。 */
    private static final boolean QUEUE_WIDEN_ENABLED = false;
    private static final String TARGET_PKG = "com.apple.android.music";
    private static Activity sActivity;
    private static Context sAppCtx;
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
    private static boolean sRestoring = false;
    private static boolean sWatching = false;
    private static boolean sInFg = false;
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

    static void init(final String pkg, final ClassLoader classLoader) throws Exception {
        if (TARGET_PKG.equals(pkg)) {
            AmLog.i(TAG, "v5.0 loaded");
            try {
                if (sAppCtx == null) {
                    sAppCtx = io.github.uultrasound.amland.plugin.compat.Env.context().getApplication();
                    AmLog.i(TAG, "app context from plugin: " + (sAppCtx != null));
                }
            } catch (Throwable t) {
                AmLog.e(TAG, "app context init FAILED", t);
            }
            startWatcher();
            try {
                XposedHelpers.findAndHookMethod(Activity.class, "setRequestedOrientation", new Object[]{Integer.TYPE, new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.1
                    protected void beforeHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        if (!LandscapeCore.sRestoring && LandscapeCore.sWant) {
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
                XposedHelpers.findAndHookMethod(Activity.class, "onCreate", new Object[]{Bundle.class, new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.2
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        Activity activity = (Activity) methodHookParam.thisObject;
                        if (activity == null) {
                            return;
                        }
                        Activity unused = LandscapeCore.sActivity = activity;
                        if (LandscapeCore.sAppCtx == null) {
                            Context unused2 = LandscapeCore.sAppCtx = activity.getApplicationContext();
                        }
                        // 旋转会重建 Activity，新窗口默认回到竖屏，而 AM 未必会再调一次 setRequestedOrientation。
                        // 这里在重建后主动兜一次横屏，避免“转了又弹回竖屏”。
                        final Activity a = activity;
                        final boolean wantLang = LandscapeCore.sWant && LandscapeCore.mode();
                        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                            public void run() {
                                try {
                                    if (wantLang && LandscapeCore.sWant && LandscapeCore.mode()
                                            && a.getRequestedOrientation() != LandscapeCore.LANDSCAPE) {
                                        AmLog.i(LandscapeCore.TAG, "onCreate -> re-ensure landscape");
                                        LandscapeCore.setLandscape(a);
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                        }, 300L);
                    }
                }});
                XposedHelpers.findAndHookMethod(Activity.class, "onResume", new Object[]{new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.3
                    protected void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                        Activity activity = (Activity) methodHookParam.thisObject;
                        if (activity == null) {
                            return;
                        }
                        Activity unused = LandscapeCore.sActivity = activity;
                        boolean wasFg = LandscapeCore.sInFg;
                        LandscapeCore.sInFg = true;
                        if (!wasFg) {
                            LandscapeCore.sGrace = true;
                            LandscapeCore.sGraceAtMs = SystemClock.uptimeMillis();
                            AmLog.i(LandscapeCore.TAG, "back to foreground -> grace start");
                        }
                        if (LandscapeCore.sAppCtx == null) {
                            Context unused2 = LandscapeCore.sAppCtx = activity.getApplicationContext();
                        }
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
                            if (LandscapeCore.sWant && LandscapeCore.mode()) {
                                AmLog.i(LandscapeCore.TAG, "app to background -> keep landscape (strict check on resume)");
                                return;
                            }
                            LandscapeCore.resetLyrics(activity);
                            LandscapeCore.sArmed = false;
                            boolean unused = LandscapeCore.sWant = false;
                            if (LandscapeCore.mode()) {
                                LandscapeCore.setMode(false);
                                AmLog.i(LandscapeCore.TAG, "one-shot switch off (app to background)");
                            }
                            if (activity.getRequestedOrientation() != LandscapeCore.PORTRAIT) {
                                AmLog.i(LandscapeCore.TAG, "activity stopped -> reset portrait");
                                LandscapeCore.forcePortrait(activity);
                            }
                            return;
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
                        int readState = LandscapeCore.readState(LandscapeCore.findBehavior(LandscapeCore.activityOf(methodHookParam.thisObject)));
                        boolean z = readState == LandscapeCore.SHEET_EXPANDED || readState == -1;
                        AmLog.i(LandscapeCore.TAG, "sheet shown state=" + readState + " mode=" + LandscapeCore.mode());
                        if (z) {
                            LandscapeCore.attachRow(methodHookParam.thisObject, (View) methodHookParam.args[0], classLoader);
                        }
                    }
                }});
                AmLog.i(TAG, "hook action sheet OK");
            } catch (Throwable th4) {
                AmLog.e(TAG, "hook action sheet FAILED", th4);
            }
            try {
                XposedHelpers.findAndHookMethod("com.apple.android.music.common.actionsheet.t", classLoader, "getItemCount", new Object[]{new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.7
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
                XposedHelpers.findAndHookMethod("com.apple.android.music.common.actionsheet.t", classLoader, "getItemAtIndex", new Object[]{Integer.TYPE, new XC_MethodHook() { // from class: io.github.uultrasound.amland.plugin.LandscapeCore.8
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
                AmLog.i(TAG, "hook dataSource OK");
            } catch (Throwable th5) {
                AmLog.e(TAG, "hook dataSource FAILED", th5);
            }
            // 点击漏斗：Apple 用行号索引自己的列表（不含我们注入的行），点最后一行会越界崩溃，
            // 这里直接接管点击，既避免崩溃又能立刻生效。
            try {
                final Class<?> civCls = XposedHelpers.findClass("com.apple.android.music.model.CollectionItemView", classLoader);
                XposedHelpers.findAndHookMethod(
                        XposedHelpers.findClass("com.apple.android.music.common.actionsheet.e", classLoader),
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
                AmLog.i(TAG, "hook sheet click funnel OK");
            } catch (Throwable th6) {
                AmLog.e(TAG, "hook sheet click funnel FAILED", th6);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static void onSheetCall(XC_MethodHook.MethodHookParam methodHookParam) {
        int intValue;
        Object obj = methodHookParam.thisObject;
        if (obj == null || !obj.getClass().getName().endsWith("PlayerBottomSheetBehavior") || methodHookParam.args == null || methodHookParam.args.length != 1) {
            return;
        }
        Object obj2 = methodHookParam.args[0];
        if ((obj2 instanceof Integer) && (intValue = ((Integer) obj2).intValue()) >= 1 && intValue <= LANDSCAPE && intValue != sSheetState) {
            sSheetState = intValue;
            sSheetKnown = true;
            Activity activity = sActivity;
            AmLog.i(TAG, "player sheet state=" + intValue + " mode=" + mode() + " want=" + sWant);
            if (intValue == SHEET_EXPANDED) {
                sOutStreak = 0;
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
                if (sWant || sAppliedLandscape) {
                    AmLog.i(TAG, "player sheet closed -> reset portrait");
                    sWant = false;
                    if (activity != null) {
                        forcePortrait(activity);
                    }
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

    /* JADX INFO: Access modifiers changed from: private */
    /** 带字段缓存的快速读状态，供逐帧调用。 */
    static int readStateFast(Object obj) {
        if (obj == null) return -1;
        try {
            Class<?> cls = obj.getClass();
            if (sStateField == null || sStateFieldOwner != cls) {
                for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (f.getName().equals("n0") && f.getType() == Integer.TYPE) {
                            f.setAccessible(true);
                            sStateField = f;
                            sStateFieldOwner = cls;
                            break;
                        }
                    }
                    if (sStateField != null) break;
                }
            }
            if (sStateField == null) return readState(obj);
            Object v = sStateField.get(obj);
            return v instanceof Integer ? ((Integer) v).intValue() : -1;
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
        if (st == SHEET_EXPANDED) {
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
        int intValue;
        if (obj == null) {
            return -1;
        }
        Class<?> cls = obj.getClass();
        Class<?> cls2 = null;
        while (true) {
            int i = 0;
            if (cls != null) {
                if (cls.getName().endsWith("bottomsheet.BottomSheetBehavior")) {
                    cls2 = cls;
                }
                Field[] declaredFields = cls.getDeclaredFields();
                int length = declaredFields.length;
                while (i < length) {
                    Field field = declaredFields[i];
                    if (field.getName().equals("n0") && field.getType() == Integer.TYPE) {
                        try {
                            field.setAccessible(true);
                            Object obj2 = field.get(obj);
                            if (obj2 instanceof Integer) {
                                return ((Integer) obj2).intValue();
                            }
                            continue;
                        } catch (Throwable th) {
                        }
                    }
                    i++;
                }
                cls = cls.getSuperclass();
            } else {
                if (cls2 != null) {
                    Field[] declaredFields2 = cls2.getDeclaredFields();
                    int length2 = declaredFields2.length;
                    while (i < length2) {
                        Field field2 = declaredFields2[i];
                        try {
                            if (field2.getType() == Integer.TYPE) {
                                field2.setAccessible(true);
                                Object obj3 = field2.get(obj);
                                if ((obj3 instanceof Integer) && (intValue = ((Integer) obj3).intValue()) >= 1 && intValue <= LANDSCAPE) {
                                    return intValue;
                                }
                            }
                        } catch (Throwable th2) {
                        }
                        i++;
                    }
                }
                return -1;
            }
        }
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
                    // 横屏中或开关开着才需要密集判断，平时放慢到 1500ms，省电省 CPU
                    long delay = (LandscapeCore.sWant || LandscapeCore.mode()) ? 500L : 1500L;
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
                if (cw >= dp(50) && cw <= dp(125) && ch >= dp(26) && ch <= dp(82)) {
                    int[] cl = new int[2];
                    c.getLocationInWindow(cl);
                    if (cl[0] > a.getWindow().getDecorView().getWidth() * 0.36f) return c;
                }
            }
        }
        return null;
    }

    private static void resetLyrics(Activity a) {
        try {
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

    private static void uiTweak(Activity a) {
        try {
            boolean land = a.getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            if (!land) {
                restoreQueuePanel();
                resetLyrics(a);
                return;
            }
            View rc = id(a, "lyrics_main_content");
            View art = id(a, "artwork_container");
            if (rc == null || art == null) return;
            if (art.getWidth() == 0 || rc.getHeight() == 0) return;

            int[] rl = new int[2];
            rc.getLocationInWindow(rl);
            int[] al = new int[2];
            art.getLocationInWindow(al);
            int topPad = Math.max(0, al[1] - rl[1]);
            int rcBottom = rl[1] + rc.getHeight();

            View tr = sWTr == null ? null : sWTr.get();
            if (tr == null) {
                tr = findTranslate(a);
                if (tr != null) sWTr = new java.lang.ref.WeakReference<View>(tr);
            }
            int decH = a.getWindow().getDecorView().getHeight();
            int botPad = (int) (decH * 0.186f);
            if (tr != null) {
                int[] tl = new int[2];
                tr.getLocationInWindow(tl);
                int bp = Math.max(0, rcBottom - tl[1]);
                // 弹层/动画过程中控件可能量到错位的值，越界就退回默认下界
                if (bp > 0 && bp < decH * 0.47f) botPad = bp;
            }

            int target = al[1] + (int) (decH * 0.234f);
            int dy = rc.getHeight() / 2 - target;
            if (dy < 0) dy = 0;

            if (Math.abs(rc.getTranslationY() + dy) > 1f || !sLyricApplied) {
                if (rc instanceof ViewGroup) ((ViewGroup) rc).setClipToPadding(false);
                rc.setPadding(0, 0, 0, 0);
                rc.setTranslationY(-dy);
                int clipTop = dy + topPad - rl[1];
                int clipBot = dy + (rcBottom - botPad) - rl[1];
                if (clipBot - clipTop < decH * 0.31f) {
                    // 量到异常几何（弹层/重建中），退回「到翻译键默认高度」的视口
                    clipBot = dy + (rcBottom - (int) (decH * 0.186f)) - rl[1];
                }
                rc.setClipBounds(new android.graphics.Rect(0, clipTop, rc.getWidth(), clipBot));
                sLyricApplied = true;
                AmLog.i(TAG, "lyrics anchor shift=" + dy + " target=" + target
                        + " clipTop=" + clipTop + " clipBot=" + clipBot + " tr=" + (tr != null));
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "uiTweak FAILED", t);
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
        sIpqShotRef = null;
        sIpqScrimRef = null;
        sIpqFreezeRef = null;
        sIpqSongAsked = false;
        sIpqPaneAsked = false;
    }

    /** 视图树被 AM 重建后：把我们记着的旧引用清空，并把 AM 拉回 SONG 态，别让它自己弹出原生队列页。 */
    private static void resetStaleAfterDecorChange(View decor) {
        AmLog.i(TAG, "decor changed -> reset stale view refs ipq=" + sIpqOn);
        sQBtnComment = null;
        sQBtnQueue = null;
        sQProxyRef = null;
        for (int i = 0; i < 4; i++) { sQBtnRefs[i] = null; sQBtnVis[i] = -1; sQBtnAlpha[i] = -1f; }
        if (sIpqOn || sIpqOv != null) {
            boolean wasOpen = sIpqOn;
            AmLog.i(TAG, "decor changed -> queue panel lost, clean up wasOpen=" + wasOpen);
            resetIpqStateOnly();
            amppSelectPane("SONG");
            ipqHideQueueFragment(sActivity);
            final View d = decor;
            d.postDelayed(new Runnable() {
                public void run() {
                    View ly = findByIdName(d, "lyrics_main_content");
                    if (ly != null && ly.getVisibility() != View.VISIBLE) {
                        ly.setVisibility(View.VISIBLE);
                        AmLog.i(TAG, "decor changed -> lyrics visible again");
                    }
                    amppSelectPane("SONG");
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

    private static float sProxyDownX, sProxyDownY;

    private static boolean onProxyTouch(android.view.MotionEvent e) {
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
            sProxyDownX = e.getX();
            sProxyDownY = e.getY();
            return true;
        }
        if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
            float dx = Math.abs(e.getX() - sProxyDownX);
            float dy = Math.abs(e.getY() - sProxyDownY);
            if (dx > 30 || dy > 30) return true;
            View pv = sQProxyRef == null ? null : sQProxyRef.get();
            int split = (pv == null ? dp(130) : pv.getWidth() / 2);
            View cb0 = sQBtnComment == null ? null : sQBtnComment.get();
            View qb0 = sQBtnQueue == null ? null : sQBtnQueue.get();
            if (cb0 != null && qb0 != null) {
                split = (inWin(cb0)[0] + inWin(qb0)[0]) / 2 - (pv == null ? 0 : inWin(pv)[0]);
            }
            boolean right = e.getX() > split;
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
            View target = right
                    ? (sQBtnQueue == null ? null : sQBtnQueue.get())
                    : (sQBtnComment == null ? null : sQBtnComment.get());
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
            AmLog.i(TAG, "proxy tap " + (right ? "queue" : "comment")
                    + " performClick=" + ok + " vis=" + target.getVisibility()
                    + " wasEnabled=" + wasEn + " enabled=" + target.isEnabled());
            return true;
        }
        return false;
    }

    private static void queueTweak(Activity a) {
        ensureTapProxy(a);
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
                if (!b.isEnabled()) b.setEnabled(true);
                if (!b.isClickable()) b.setClickable(true);
                b.invalidate();
                n++;
            }
            sQBtnRefs[i] = null;
            sQBtnVis[i] = -1;
            sQBtnAlpha[i] = -1f;
        }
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
            if (a == null || !sIpqOn) return;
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
                ipqRemovePlaceholderWhenReady(col, rv);
                hideFloatButtons(dec);
                ipqScheduleSong(dec);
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
        try {
            Class<?> c = Class.forName(
                    "dev.amenhancer.module.hook.FragmentTabletDualPaneCoordinator");
            Object inst = c.getField("INSTANCE").get(null);
            java.lang.reflect.Field sf = c.getDeclaredField("sessions");
            sf.setAccessible(true);
            Object map = sf.get(inst);
            if (!(map instanceof java.util.Map)) return false;
            java.util.Map<?, ?> sessions = (java.util.Map<?, ?>) map;
            for (Object session : sessions.values()) {
                if (session == null) continue;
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
                // AM++ 用 lyricsExpanded 决定右列显示歌词还是队列；只切原生 pane 会被它盖回歌词。
                try {
                    java.lang.reflect.Field le = sc.getDeclaredField("lyricsExpanded");
                    le.setAccessible(true);
                    le.setBoolean(session, !"QUEUE".equals(paneName));
                    AmLog.i(TAG, "ampp lyricsExpanded -> " + le.getBoolean(session));
                } catch (Throwable t2) {
                    AmLog.e(TAG, "set lyricsExpanded FAILED", t2);
                }
                java.lang.reflect.Field mf = contract.getClass().getDeclaredField("selectPane");
                mf.setAccessible(true);
                Object mv = mf.get(contract);
                if (!(mv instanceof java.lang.reflect.Method)) return false;
                AmLog.i(TAG, "ampp selectPane sig=" + ((java.lang.reflect.Method) mv));
                ((java.lang.reflect.Method) mv).invoke(controller, pane, null);
                AmLog.i(TAG, "ampp select pane " + paneName + " ok");
                final Object fController = controller;
                final Class<?> fSc = sc;
                final Object fContract = contract;
                final Object sessionForProbe = session;
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                    public void run() {
                        try {
                            java.lang.reflect.Field pf = fSc.getDeclaredField("paneField");
                            pf.setAccessible(true);
                            Object paneObj = pf.get(fController);
                            java.lang.reflect.Field paneFld = fContract.getClass().getDeclaredField("pane");
                            paneFld.setAccessible(true);
                            Object cur = paneFld.get(fContract);
                            View qv = sDecorRef == null ? null : findByClassName(sDecorRef.get(), "androidx.recyclerview.widget.RecyclerView");
                            AmLog.i(TAG, "ampp after: paneField=" + paneObj + " pane=" + cur + " rv=" + (qv == null ? "null" : (idName(qv) + " " + qv.getWidth() + "x" + qv.getHeight() + " vis=" + qv.getVisibility())));
                            if (paneObj != null && !"QUEUE".equals(((Enum<?>) paneObj).name())) {
                                java.lang.reflect.Field stF2 = fSc.getDeclaredField("states");
                                stF2.setAccessible(true);
                                Object qPane = ((java.util.Map<?, ?>) stF2.get(sessionForProbe)).get("QUEUE");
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
                                    s1.setAccessible(true);
                                    s1.invoke(fController, qPane, null);
                                    AmLog.i(TAG, "fallback invoke ok, pane now=" + pf.get(fController));
                                }
                            }
                        } catch (Throwable t3) {
                            AmLog.e(TAG, "ampp after probe FAILED", t3);
                        }
                    }
                }, 500);
                return true;
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "ampp select pane FAILED " + paneName, t);
        }
        return false;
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
    private static int sIpqTries;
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

    private static java.lang.ref.WeakReference<View> sIpqFreezeRef;
    private static android.graphics.Bitmap sIpqFreezeBmp;
    private static boolean sIpqPaneAsked;
    private static int sIpqLeft = 0;

    /** PixelCopy 拍当前窗口（AM 的 ViewBackdrop 走不了软件 canvas，只能硬件截帧）。 */
    private static java.lang.ref.WeakReference<View> sIpqScrimRef;

    /** 左栏定格图：拍一张左栏的真实像素盖上去，挡掉 AM 的转场位移，又不是纯黑糊脸。 */
    private static java.lang.ref.WeakReference<View> sIpqShotRef;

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
    private static void ipqCaptureCover(View dec) {
        try {
            String key = ipqSongKey(dec);
            View iv = findByIdName(dec, "artwork_image");
            if (!(iv instanceof android.widget.ImageView)) return;
            android.graphics.drawable.Drawable d =
                    ((android.widget.ImageView) iv).getDrawable();
            android.graphics.Bitmap b = ipqBitmapOf(d);
            if (b == null || b.isRecycled() || b.getWidth() < 200) {
                AmLog.i(TAG, "ipq: cover capture skipped (bitmap " + (b == null ? "null"
                        : (b.isRecycled() ? "recycled" : b.getWidth() + "x" + b.getHeight())) + ")");
                return;
            }
            if (sIpqCoverBmp != null && !sIpqCoverBmp.isRecycled()) sIpqCoverBmp.recycle();
            sIpqCoverBmp = b.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
            sIpqCoverKey = key;
            AmLog.i(TAG, "ipq: cover cached " + sIpqCoverBmp.getWidth()
                    + "x" + sIpqCoverBmp.getHeight() + " key=" + key);
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq: cover capture FAILED", t);
        }
    }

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

    /** 开队列前先给左栏拍一张快照（PixelCopy），拍到再触发 AM 的 pane 切换。 */
    private static void ipqFreezeThenOpen(final Activity a) {
        try {
            final View dec = a.getWindow().getDecorView();
            final int w = dec.getWidth();
            final int h = dec.getHeight();
            int lw0 = sIpqLeft > 200 ? sIpqLeft : w;
            if (lw0 > w) lw0 = w;
            final int lw = lw0;
            if (w <= 0 || h <= 0) { ipqOpenNow(a); return; }
            final int cw = w;
            final android.graphics.Bitmap bmp =
                    android.graphics.Bitmap.createBitmap(cw, h, android.graphics.Bitmap.Config.ARGB_8888);
            android.os.Handler hd = new android.os.Handler(android.os.Looper.getMainLooper());
            android.view.PixelCopy.request(a.getWindow(), new android.graphics.Rect(0, 0, cw, h), bmp,
                    new android.view.PixelCopy.OnPixelCopyFinishedListener() {
                        public void onPixelCopyFinished(int r) {
                            try {
                                if (r == android.view.PixelCopy.SUCCESS) {
                                    android.widget.ImageView iv = new android.widget.ImageView(dec.getContext());
                                    iv.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
                                    iv.setImageBitmap(bmp);
                                    ((ViewGroup) dec).addView(iv,
                                            new android.widget.FrameLayout.LayoutParams(cw,
                                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
                                    sIpqShotRef = new java.lang.ref.WeakReference<View>(iv);
                                    AmLog.i(TAG, "ipq: full snapshot " + cw + "x" + h);
                                } else {
                                    bmp.recycle();
                                    AmLog.i(TAG, "ipq: snapshot failed r=" + r);
                                    ipqLeftScrimFallback(dec, lw);
                                }
                            } catch (Throwable t) {
                                AmLog.e(TAG, "ipq snapshot apply FAILED", t);
                            }
                            ipqOpenNow(a);
                        }
                    }, hd);
            AmLog.i(TAG, "ipq: snapshot requested " + cw + "x" + h);
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq snapshot FAILED", t);
            ipqOpenNow(a);
        }
    }

    private static void ipqLeftScrimFallback(View dec, int lw) {
        try {
            View scrim = new View(dec.getContext());
            scrim.setBackgroundColor(0xFF0E0E12);
            ((ViewGroup) dec).addView(scrim, new android.widget.FrameLayout.LayoutParams(lw,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
            sIpqScrimRef = new java.lang.ref.WeakReference<View>(scrim);
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq scrim FAILED", t);
        }
    }

    private static void ipqOpenNow(final Activity a) {
        if (sIpqPaneAsked) return;
        sIpqPaneAsked = true;
        // 快照已经铺满全屏，现在把我们的侧栏叠上去（同帧完成，不会露底）
        ipqEnsurePanel(a);
        boolean ok = amppSelectPane("QUEUE");
        AmLog.i(TAG, "ipq: open selectPane QUEUE ok=" + ok);
        View dec = a.getWindow().getDecorView();
        if (dec == null) { sIpqOn = false; return; }
        dec.postDelayed(new Runnable() {
            public void run() { ipqAttach(a); }
        }, 260);
    }

    private static int sIpqSongTries;
    private static java.lang.ref.WeakReference<View> sIpqQRootRef;
    private static int sIpqQRootVis = -1;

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
    private static void ipqFinishRestore(final View dec) {
        if (!sIpqOn) return;
        ipqDumpTree(dec);
        ipqHideQueueRoot(dec);
        ipqForceArtwork(dec);
        ipqUnfreeze(0);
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
        if (iv instanceof android.widget.ImageView) {
            android.widget.ImageView im = (android.widget.ImageView) iv;
            android.graphics.drawable.Drawable d = im.getDrawable();
            android.graphics.Bitmap b = ipqBitmapOf(d);
            boolean need = false;
            String state;
            if (d == null) { need = true; state = "null"; }
            else if (b == null) { need = true; state = d.getClass().getSimpleName() + " bmp=null"; }
            else if (b.isRecycled()) { need = true; state = "recycled"; }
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

    /** 冷启动直接进横屏时 AM 的封面经常不画（drawable 空 / alpha 0 / video_surface 挡着）。
     *  横屏播放态下低频巡一遍，坏了就从缓存或 MediaSession 的专辑图补回去。 */
    private static void ipqPatrolArtwork(Activity a) {
        if (a == null) return;
        View dec = a.getWindow().getDecorView();
        if (dec == null) return;
        try {
            View img = findByIdName(dec, "artwork_image");
            if (img == null || !(img instanceof android.widget.ImageView)) return;
            android.widget.ImageView iv = (android.widget.ImageView) img;
            android.graphics.drawable.Drawable d = iv.getDrawable();
            android.graphics.Bitmap b = ipqBitmapOf(d);
            boolean dtNull = (d == null);
            boolean bNull = (b == null);
            boolean bDead = (b != null && b.isRecycled());
            boolean bad = dtNull || bNull || bDead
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
            if (dtNull || bNull || bDead) {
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
            AmLog.e(TAG, "media session art FAILED", t);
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
            Object fm = a.getClass().getMethod("getSupportFragmentManager").invoke(a);
            Object listObj = fm.getClass().getMethod("getFragments").invoke(fm);
            if (!(listObj instanceof java.util.List)) return;
            for (Object f : (java.util.List<?>) listObj) {
                if (f == null) continue;
                if (!f.getClass().getName().contains("NewPlayerQueueViewFragment")) continue;
                Object v = f.getClass().getMethod("getView").invoke(f);
                if (v instanceof View && ((View) v).getVisibility() != View.GONE) {
                    ((View) v).setVisibility(View.GONE);
                    AmLog.i(TAG, "ipq: queue fragment view -> GONE");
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
        if (qr != null && qr.getVisibility() != View.INVISIBLE) {
            qr.setVisibility(View.INVISIBLE);
            AmLog.i(TAG, "ipq: queue root hidden " + qr.getClass().getSimpleName()
                    + " " + qr.getWidth() + "x" + qr.getHeight());
        }
    }

    /** 确认左栏真的回到了播放页（大封面在），没回就再调一次 selectPane(SONG)。 */
    private static void ensureSongPane(final View dec, final int tries) {
        if (!sIpqOn) return;
        View img = findByIdName(dec, "fullplayerSongImage");
        int w = img == null ? 0 : img.getWidth();
        if (w > 500 && img != null && img.isShown()) {
            AmLog.i(TAG, "ipq: song pane confirmed w=" + w + " try=" + tries);
            dec.postDelayed(new Runnable() {
                public void run() { ipqFinishRestore(dec); }
            }, 480);
            return;
        }
        if (w > 500) {
            // 大封面在，但被队列 sheet 盖着 —— 先不动，等 SONG 转场跑完再收尾
        }
        if (tries < 3) {
            boolean ok = amppSelectPane("SONG");
            AmLog.i(TAG, "ipq: song pane retry " + (tries + 1) + " ok=" + ok + " w=" + w);
            dec.postDelayed(new Runnable() {
                public void run() { ensureSongPane(dec, tries + 1); }
            }, 320);
        } else {
            AmLog.i(TAG, "ipq: song pane failed, w=" + w);
            ipqUnfreeze(160);
        }
    }

    private static void ipqUnfreeze(long delayMs) {
        final View sv = sIpqShotRef == null ? null : sIpqShotRef.get();
        if (sv == null) { ipqUnfreezeScrim(delayMs); return; }
        sv.postDelayed(new Runnable() {
            public void run() {
                sv.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                    public void run() {
                        if (sv.getParent() instanceof ViewGroup) {
                            ((ViewGroup) sv.getParent()).removeView(sv);
                        }
                        sIpqShotRef = null;
                        AmLog.i(TAG, "ipq: snapshot removed");
                    }
                }).start();
            }
        }, delayMs);
    }

    private static void ipqUnfreezeScrim(long delayMs) {
        final View sv = sIpqScrimRef == null ? null : sIpqScrimRef.get();
        if (sv == null) return;
        sv.postDelayed(new Runnable() {
            public void run() {
                sv.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                    public void run() {
                        if (sv.getParent() instanceof ViewGroup) {
                            ((ViewGroup) sv.getParent()).removeView(sv);
                        }
                        sIpqScrimRef = null;
                        AmLog.i(TAG, "ipq: scrim removed");
                    }
                }).start();
            }
        }, delayMs);
    }

    private static void ipqDropFreeze() {
        View sv = sIpqScrimRef == null ? null : sIpqScrimRef.get();
        if (sv != null && sv.getParent() instanceof ViewGroup) {
            ((ViewGroup) sv.getParent()).removeView(sv);
        }
        sIpqScrimRef = null;
        View shot = sIpqShotRef == null ? null : sIpqShotRef.get();
        if (shot != null && shot.getParent() instanceof ViewGroup) {
            ((ViewGroup) shot.getParent()).removeView(shot);
        }
        sIpqShotRef = null;
        View iv = sIpqFreezeRef == null ? null : sIpqFreezeRef.get();
        if (iv != null && iv.getParent() instanceof ViewGroup) {
            ((ViewGroup) iv.getParent()).removeView(iv);
        }
        sIpqFreezeRef = null;
        if (sIpqFreezeBmp != null) {
            sIpqFreezeBmp.recycle();
            sIpqFreezeBmp = null;
        }
    }

    private static void startIpq(final Activity a) {
        if (a == null || sIpqOn) return;
        try {
            android.content.res.Configuration cfg = a.getResources().getConfiguration();
            if (cfg.screenWidthDp < 600) {
                AmLog.i(TAG, "ipq: skip (narrow layout wdp=" + cfg.screenWidthDp + ")");
                return;
            }
        } catch (Throwable ignore) {}
        sIpqOn = true;
        sIpqTries = 0;
        sQueueOpen = true;
        sIpqPaneAsked = false;
        sIpqSongAsked = false;
        sIpqOpenAt = android.os.SystemClock.uptimeMillis();
        if (sWide) widenQueueHost2(a, false);
        // 先量好右栏左边界（此刻还是 SONG 态，歌词列在最左边，量得准）
        sIpqLeft = a.getWindow().getDecorView().getWidth() / 2;
        View dec = a.getWindow().getDecorView();
        View lyrV = findByIdName(dec, "lyrics_main_content");
        View hostV = findByIdName(dec, "player_fragments_host");
        if (lyrV != null) {
            int[] lw = inWin(lyrV);
            if (lw[0] >= 900 && dec.getWidth() > 0 && lw[0] < dec.getWidth() - 400) sIpqLeft = lw[0];
        } else if (hostV != null) {
            int[] hw = inWin(hostV);
            sIpqLeft = hw[0] + hostV.getWidth() + (int) (14f
                    * dec.getResources().getDisplayMetrics().density);
        }
        if (sIpqLeft > dec.getWidth() * 0.8f) sIpqLeft = dec.getWidth() / 2;
        forceSheetOpaque(dec);
        AmLog.i(TAG, "ipq: left=" + sIpqLeft);
        ipqCaptureCover(dec);
        // 顺序很关键：先拍快照、再建面板。反过来的话面板会先露一帧，
        // 随即被全屏快照盖住，等快照淡出时又"啪"地弹回来。
        ipqFreezeThenOpen(a);
    }

    private static boolean sIpqSongAsked;

    /** 占位字要等列表真的长出第一行再撤，否则会先露出一块空黑，过一秒才"啪"地填满。 */
    private static void ipqRemovePlaceholderWhenReady(final android.widget.LinearLayout col,
                                                      final View rv) {
        if (col == null) return;
        final int[] tries = new int[]{0};
        final Runnable task = new Runnable() {
            public void run() {
                if (sIpqCol == null || sIpqCol.get() != col) return;
                int n = (rv instanceof android.view.ViewGroup)
                        ? ((android.view.ViewGroup) rv).getChildCount() : 0;
                if (n > 0) {
                    ipqRemovePlaceholder(col);
                    AmLog.i(TAG, "ipq: placeholder removed (rows=" + n + ")");
                    return;
                }
                tries[0]++;
                if (tries[0] > 25) {
                    ipqRemovePlaceholder(col);
                    AmLog.i(TAG, "ipq: placeholder removed (timeout)");
                    return;
                }
                col.postDelayed(this, 100);
            }
        };
        col.post(task);
    }

    private static void ipqRemovePlaceholder(android.widget.LinearLayout col) {
        if (col == null) return;
        View ph = col.findViewWithTag("ipq_loading");
        if (ph != null) col.removeView(ph);
    }

    /** 列表已在我们侧栏里，排队把 AM 切回 SONG（只排一次）。 */
    private static void ipqScheduleSong(final View dec) {
        if (sIpqSongAsked) return;
        sIpqSongAsked = true;
        dec.postDelayed(new Runnable() {
            public void run() {
                if (!sIpqOn) return;
                boolean ok2 = amppSelectPane("SONG");
                AmLog.i(TAG, "ipq: back to SONG ok=" + ok2);
                dec.postDelayed(new Runnable() {
                    public void run() {
                        if (sIpqOn) amppSelectPane("SONG");
                    }
                }, 760);
                dec.postDelayed(new Runnable() {
                    public void run() { ensureSongPane(dec, 0); }
                }, 220);
                // 转场收尾可能比 760ms 更晚，补几次封面修复
                dec.postDelayed(new Runnable() {
                    public void run() { if (sIpqOn) ipqForceArtwork(dec); }
                }, 520);
                dec.postDelayed(new Runnable() {
                    public void run() { if (sIpqOn) ipqForceArtwork(dec); }
                }, 1300);
                dec.postDelayed(new Runnable() {
                    public void run() { if (sIpqOn) ipqForceArtwork(dec); }
                }, 2200);
            }
        }, 360);
    }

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

    private static void ipqAttach(final Activity a) {
        if (!sIpqOn) return;
        final Activity act = a == null ? sActivity : a;
        if (act == null) { sIpqOn = false; return; }
        final View dec = act.getWindow().getDecorView();
        if (dec == null) { sIpqOn = false; return; }
        if (!ipqEnsurePanel(act)) { sIpqOn = false; return; }
        final android.widget.LinearLayout col = sIpqCol == null ? null : sIpqCol.get();
        if (col == null) { sIpqOn = false; return; }
        final View rv = findByIdName(dec, "queue_main_content");
        if (rv == null) {
            if (sIpqTries++ < 8) {
                AmLog.i(TAG, "ipq: no rv yet try=" + sIpqTries);
                // 只在很晚的时候补一次 selectPane。每 600ms 重放一次会把 AM 的
                // pane 转场不断打断重来，超宽屏下转场慢，反而永远建不出队列页。
                if (sIpqTries == 5) amppSelectPane("QUEUE");
                dec.postDelayed(new Runnable() {
                    public void run() { ipqAttach(act); }
                }, 600);
            } else {
                AmLog.i(TAG, "ipq: give up, rv never appeared");
                logQueueDiag(act, dec);
                closeIpq();
            }
            return;
        }
        try {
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

            ipqRemovePlaceholderWhenReady(col, rv);

            if (sIpqRvParent == null && rv.getParent() instanceof ViewGroup) {
                sIpqRvParent = new java.lang.ref.WeakReference<ViewGroup>((ViewGroup) rv.getParent());
            }
            ipqComputeQueueRoot(dec, col);

            Object cur = rv.getParent();
            if (cur != col) {
                if (cur instanceof ViewGroup) {
                    ViewGroup op = (ViewGroup) cur;
                    sIpqRvParent = new java.lang.ref.WeakReference<ViewGroup>(op);
                    sIpqRvIdx = op.indexOfChild(rv);
                    sIpqRvLp = rv.getLayoutParams();
                    op.removeView(rv);
                }
                rv.setBackgroundColor(0x00000000);
                col.addView(rv, new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            }

            hideFloatButtons(dec);

            // 列表抢到手，立刻把 pane 切回 SONG：左栏恢复原生播放页，右栏由我们的侧栏接管
            ipqScheduleSong(dec);

            AmLog.i(TAG, "ipq: rv attached " + rv.getWidth() + "x" + rv.getHeight());
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq attach FAILED", t);
            sIpqOn = false;
        }
    }

    /** 立刻搭起我们自己的深色侧栏（header + 列表槽），点下去就有 UI，不等 AM。 */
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

            int bg = 0xFA121215;
            final int fg = 0xFFFFFFFF;
            int accent = 0xFFFF453A;
            int sub = 0x8CFFFFFF;

            android.widget.FrameLayout ov = new android.widget.FrameLayout(ctx);
            android.graphics.drawable.GradientDrawable gd =
                    new android.graphics.drawable.GradientDrawable();
            gd.setColor(bg);
            float r = 22f * d;
            gd.setCornerRadii(new float[]{r, r, 0f, 0f, 0f, 0f, r, r});
            ov.setBackground(gd);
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

            android.widget.TextView clr = new android.widget.TextView(ctx);
            clr.setText("清除");
            clr.setTextColor(accent);
            clr.setTextSize(15f);
            clr.setPadding((int) (10f * d), (int) (10f * d), (int) (10f * d), (int) (10f * d));
            clr.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    View cb = findByIdName(sActivity == null ? null : sActivity.getWindow().getDecorView(),
                            "clear_button");
                    if (cb != null) {
                        cb.setEnabled(true);
                        cb.setClickable(true);
                        boolean ok = cb.performClick();
                        AmLog.i(TAG, "ipq: clear performClick=" + ok);
                    } else {
                        AmLog.i(TAG, "ipq: no clear button");
                    }
                }
            });
            hdr.addView(clr, new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT));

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
            divider.setBackgroundColor(0x1FFFFFFF);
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

            // 只做位移，不做淡入：淡入过程会把底下的 AM 转场透出来
            ov.setTranslationX(200f);
            ov.setAlpha(1f);
            ov.bringToFront();
            ov.animate().translationX(0f).setDuration(260).start();
            AmLog.i(TAG, "ipq: panel shown at " + left + " col=" + colW + "x" + sh);
            return true;
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq panel FAILED", t);
            return false;
        }
    }

    private static void closeIpq() {
        if (!sIpqOn && sIpqOv == null && sIpqCol == null) return;
        sIpqOn = false;
        try {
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
                }
            }
            android.widget.FrameLayout ov = sIpqOv == null ? null : sIpqOv.get();
            if (ov != null && ov.getParent() instanceof ViewGroup) {
                ((ViewGroup) ov.getParent()).removeView(ov);
            }
            View qr = sIpqQRootRef == null ? null : sIpqQRootRef.get();
            // 退出时不要把 AM 的队列 sheet 放回左栏（那会蓋住播放页，露出"继续播放"小卡）
            if (qr != null) qr.setVisibility(View.INVISIBLE);
            sIpqQRootRef = null;
            sIpqQRootVis = -1;
            View hist = sIpqHist == null ? null : sIpqHist.get();
            if (hist != null && sIpqHistVis >= 0) hist.setVisibility(sIpqHistVis);
            ViewGroup panel = sIpqPanelRef == null ? null : sIpqPanelRef.get();
            if (panel != null) {
                panel.setClipChildren(sIpqPanelClipC);
                panel.setClipToPadding(sIpqPanelClipTP);
            }
            ipqDropFreeze();
            restoreFloatButtons();
            AmLog.i(TAG, "ipq: closed");
        } catch (Throwable t) {
            AmLog.e(TAG, "ipq close FAILED", t);
        }
        sIpqOv = null;
        sIpqCol = null;
        sIpqRvParent = null;
        sIpqRvLp = null;
        sIpqRvIdx = -1;
        sIpqHist = null;
        sIpqHistVis = -1;
        sIpqPanelRef = null;
        sIpqSongAsked = false;
        sQueueOpen = false;
        amppSelectPane("SONG");
        final View dec = sActivity == null ? null : sActivity.getWindow().getDecorView();
        if (dec != null) {
            dec.postDelayed(new Runnable() {
                public void run() { ipqForceArtwork(dec); }
            }, 300);
            dec.postDelayed(new Runnable() {
                public void run() { ipqForceArtwork(dec); }
            }, 900);
            dec.postDelayed(new Runnable() {
                public void run() { ipqForceArtwork(dec); }
            }, 1600);
        }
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

    public static void tick() {
        Activity activity = sActivity;
        if (activity == null || !sInFg) {
            return;
        }
        logCfgOnce(activity);
        ensureDebugReceiver();
        int readState = readState(findBehavior(activity));
        if (readState != sLastLoggedState) {
            AmLog.i(TAG, "state=" + readState + " want=" + sWant + " mode=" + mode());
            sLastLoggedState = readState;
        }
        if (readState < 0) {
            return;
        }
        long nowMs = SystemClock.uptimeMillis();
        if (mode() && readState == SHEET_EXPANDED && nowMs - sArtPatrolAt > 700) {
            sArtPatrolAt = nowMs;
            ipqPatrolArtwork(activity);
        }
        if (sHoldUntilMs > nowMs && mode() && sWant) {
            if (readState == SHEET_EXPANDED) {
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
            if (readState == SHEET_EXPANDED) {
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
        if (readState == SHEET_EXPANDED) {
            sLastExpandedMs = SystemClock.uptimeMillis();
            sWasExpanded = true;
            if (!sFrameWatching) startFrameWatch();
            uiTweak(activity);
            queueTweak(activity);
        }
        boolean mode = mode();
        // 快路径：已经确认在播放页待过，现在掉出来了，220ms 后复查一次；仍不在就马上回正，不等 2 个 tick。
        if (readState != SHEET_EXPANDED && sWant && mode && sWasExpanded && !sQuickPending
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
        if (readState == SHEET_EXPANDED && mode && sArmed) {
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
        if (readState == 2 || readState == 1 || readState == LANDSCAPE) {
            return;
        }
        sOutStreak++;
        AmLog.i(TAG, "out of player streak=" + sOutStreak + " state=" + readState + " want=" + sWant
                + " sinceExpanded=" + (SystemClock.uptimeMillis() - sLastExpandedMs));
        if (sOutStreak < 2) {
            return;
        }
        if (sWant && mode() && SystemClock.uptimeMillis() - sLastExpandedMs < 1200L) {
            AmLog.i(TAG, "out of player ignored: seen player recently");
            return;
        }
        sOutStreak = 0;
        sWasExpanded = false;
        if (sWant) {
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
        postLeaveCheck(from, 420L);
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
                int st;
                try {
                    st = readState(findBehavior(a));
                } catch (Throwable t) {
                    return;
                }
                if (st == SHEET_EXPANDED || st < 0) {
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

    /** 统一的“离开播放页”回正动作。 */
    private static void leaveNow(int st) {
        Activity a = sActivity;
        sWant = false;
        sArmed = false;
        sOutStreak = 0;
        sHoldUntilMs = 0L;
        sWasExpanded = false;
        sMissingFrames = 0;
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
        if (st == SHEET_EXPANDED || st < 0) return;
        scheduleLeave(st);
    }

    private static void setLandscape(final Activity a) {
        if (a == null) return;
        try {
            sRestoring = true;
            try {
                a.setRequestedOrientation(LANDSCAPE);
            } finally {
                sRestoring = false;
            }
        } catch (Throwable t) {
            AmLog.e(TAG, "setLandscape FAILED", t);
        }
        sAppliedLandscape = true;
        sLandscapeAtMs = SystemClock.uptimeMillis();
        sMissingFrames = 0;
        startFrameWatch();
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        startWatcher();
        AmLog.i(TAG, "landscape applied");
        // 刚旋转完 AM 的 sheet 可能停在 alpha 中间值（竖屏队列→横屏时特别明显），补几轮不透明
        final Activity fa = a;
        long[] ds = new long[]{350, 900, 1600};
        for (int i = 0; i < ds.length; i++) {
            sHandler.postDelayed(new Runnable() {
                public void run() { forceSheetOpaque(fa.getWindow().getDecorView()); }
            }, ds[i]);
        }
    }

    public static void forcePortrait(final Activity a) {
        AmLog.i(TAG, "forcePortrait\n" + AmLog.stack(10));
        if (a == null) return;
        try {
            AmLog.i(TAG, "forcePortrait -> req=" + a.getRequestedOrientation()
                    + " orientation=" + a.getResources().getConfiguration().orientation);
            sRestoring = true;
            try {
                a.setRequestedOrientation(PORTRAIT);
            } finally {
                sRestoring = false;
            }
            sAppliedLandscape = false;
        } catch (Throwable t) {
            AmLog.e(TAG, "forcePortrait FAILED", t);
        }
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        sHandler.postDelayed(new Runnable() {
            public void run() {
                try {
                    if (!sWant && a.getRequestedOrientation() != PORTRAIT) {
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

    /* JADX INFO: Access modifiers changed from: private */
    public static void attachRow(Object obj, View view, ClassLoader classLoader) {
        Drawable drawable;
        Object newInstance;
        try {
            Object callMethod = XposedHelpers.callMethod(XposedHelpers.getObjectField(obj, "f"), "getDataSource", new Object[0]);
            if (callMethod == null) {
                AmLog.i(TAG, "no dataSource");
                return;
            }
            String str = mode() ? "已开启" : "已关闭";
            Class findClass = XposedHelpers.findClass("com.apple.android.music.model.CommonHeaderCollectionItem", classLoader);
            try {
                drawable = sAppCtx.getDrawable(sAppCtx.getResources().getIdentifier("ic_nowplaying_fullscreen_cast", "drawable", TARGET_PKG));
            } catch (Throwable th) {
                drawable = null;
            }
            if (drawable != null) {
                newInstance = XposedHelpers.newInstance(findClass, new Object[]{ROW_TITLE, drawable});
            } else {
                newInstance = XposedHelpers.newInstance(findClass, new Object[]{ROW_TITLE});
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
            AmLog.i(TAG, "row item prepared: " + callMethod.getClass().getName());
            hookClick(view, obj);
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

    /* JADX INFO: Access modifiers changed from: private */
    public static void toggle(Object obj, Context context) {
        boolean mode = mode();
        setMode(!mode);
        Activity activityOf = activityOf(obj);
        if (activityOf == null) {
            activityOf = activityOf2(context);
        }
        if (activityOf != null) {
            if (!mode) {
                sArmed = true;
                sOutStreak = 0;
                sWant = true;
                sHoldUntilMs = SystemClock.uptimeMillis() + 8000L;
                setLandscape(activityOf);
            } else {
                sWant = false;
                forcePortrait(activityOf);
            }
        }
        if (obj != null) {
            try {
                obj.getClass().getMethod("dismiss", new Class[0]).invoke(obj, new Object[0]);
            } catch (Throwable th) {
            }
        }
        resetRow();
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
