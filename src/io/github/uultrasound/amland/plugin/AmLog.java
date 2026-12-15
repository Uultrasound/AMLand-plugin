package io.github.uultrasound.amland.plugin;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedList;
import java.util.Locale;

/** 带内存缓冲的日志，可导出到公共「下载」目录。 */
public final class AmLog {

    private static final String TAG = "AMLand";
    private static final int MAX = 4000;
    private static final LinkedList<String> BUF = new LinkedList<>();
    // 每条日志都 new 一个 SimpleDateFormat 太浪费，按线程缓存
    private static final ThreadLocal<SimpleDateFormat> FMT = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);
        }
    };

    private AmLog() {
    }

    public static void i(String tag, String msg) {
        Log.i(tag, msg);
        add("I", tag, msg, null);
    }

    public static void e(String tag, String msg, Throwable t) {
        Log.e(tag, msg, t);
        add("E", tag, msg, t);
    }

    private static void add(String level, String tag, String msg, Throwable t) {
        String time = FMT.get().format(new Date());
        String thread = Thread.currentThread().getName();
        StringBuilder sb = new StringBuilder();
        sb.append(time).append(' ').append(level).append('/').append(tag)
                .append(" [").append(thread).append("] ").append(msg);
        if (t != null) sb.append('\n').append(Log.getStackTraceString(t));
        synchronized (BUF) {
            BUF.add(sb.toString());
            while (BUF.size() > MAX) BUF.removeFirst();
        }
    }

    /**
     * 导出日志到公共「下载」目录 Download/amland/，不需要存储权限（走 MediaStore）。
     * 返回给用户看的路径；MediaStore 不可用时退到 App 外部目录。
     */
    public static String export(Context context) {
        return export(context, "amland");
    }

    public static String export(Context context, String prefix) {
        if (context == null) return null;
        String name = prefix + "-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".log";
        String content = buildContent();
        String publicPath = writeDownloads(context, name, content);
        if (publicPath != null) {
            Log.i(TAG, "log exported -> " + publicPath);
            return publicPath;
        }
        return writeAppDir(context, name, content);
    }

    private static String buildContent() {
        StringBuilder sb = new StringBuilder();
        synchronized (BUF) {
            for (String line : BUF) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static String writeDownloads(Context context, String name, String content) {
        try {
            if (Build.VERSION.SDK_INT < 29) return null;
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/amland");
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = context.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return null;
            OutputStream os = context.getContentResolver().openOutputStream(uri);
            if (os == null) return null;
            os.write(content.getBytes("UTF-8"));
            os.flush();
            os.close();
            cv.clear();
            cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
            context.getContentResolver().update(uri, cv, null, null);
            return "Download/amland/" + name;
        } catch (Throwable t) {
            Log.e(TAG, "MediaStore export failed", t);
            return null;
        }
    }

    private static String writeAppDir(Context context, String name, String content) {
        try {
            File dir = new File(context.getExternalFilesDir(null), "amland");
            if (!dir.exists() && !dir.mkdirs()) {
                dir = new File(context.getFilesDir(), "amland");
                dir.mkdirs();
            }
            File out = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(out, false);
            fos.write(content.getBytes("UTF-8"));
            fos.flush();
            fos.close();
            Log.i(TAG, "log exported -> " + out.getAbsolutePath());
            return out.getAbsolutePath();
        } catch (Throwable t) {
            Log.e(TAG, "log export FAILED", t);
            return null;
        }
    }

    /**
     * 崩溃兜底导出：把当前内存日志（含刚写入的堆栈）落到 Download/amland/crash-*.log。
     * 由 LandscapeCore 安装的 UncaughtExceptionHandler 调用，必须在进程死之前同步写完。
     */
    public static String exportCrash(Context context) {
        try {
            return export(context, "crash");
        } catch (Throwable t) {
            Log.e(TAG, "crash export FAILED", t);
            return null;
        }
    }

    /** 取调用栈（用于追“谁把它还原成竖屏了”），跳过 AmLog 自己的帧。 */
    public static String stack(int depth) {
        StackTraceElement[] st = new Throwable().getStackTrace();
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (StackTraceElement e : st) {
            String c = e.getClassName();
            if (c.startsWith("io.github.uultrasound.amland.plugin.AmLog")) continue;
            sb.append("  at ").append(c).append('#').append(e.getMethodName())
                    .append(':').append(e.getLineNumber()).append('\n');
            if (++n >= depth) break;
        }
        return sb.toString();
    }

    public static int size() {
        synchronized (BUF) {
            return BUF.size();
        }
    }
}
