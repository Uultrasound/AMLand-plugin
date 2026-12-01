package io.github.uultrasound.amland.plugin;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.amenhancer.plugin.api.AmppPlugin;
import dev.amenhancer.plugin.api.PluginContext;
import dev.amenhancer.plugin.api.PluginSettingsSession;

import io.github.uultrasound.amland.plugin.compat.Env;

/** AMLand 横屏功能在 AM++ 插件体系下的入口。 */
public final class LandscapePlugin extends AmppPlugin {

    private PluginContext runtime;

    @Override
    public void onLoad(PluginContext context) throws Exception {
        runtime = context;
        Env.install(context, context.getHostClassLoader());
        context.log("onLoad: host=" + context.getHostPackageName()
                + " " + context.getHostVersionName() + "(" + context.getHostVersionCode() + ")", null);
        LandscapeCore.init(context.getHostPackageName(), context.getHostClassLoader());
        context.onClose(new Runnable() {
            @Override
            public void run() {
                Env.closeAll();
            }
        });
    }

    @Override
    public void onStart() throws Exception {
        runtime.log("onStart: AMLand 横屏已启用", null);
    }

    @Override
    public void onStop() throws Exception {
        runtime.log("onStop: AMLand 横屏已停止", null);
    }

    @Override
    public PluginSettingsSession createSettings(Context context) throws Exception {
        final Context ui = context;
        float dp = ui.getResources().getDisplayMetrics().density;
        boolean night = (ui.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;

        int pageBg = night ? 0xFF1C1C1E : 0xFFFFFFFF;
        int primary = night ? 0xFFF2F2F7 : 0xFF1C1C1E;
        int secondary = night ? 0xFFAEAEB2 : 0xFF3A3A3C;
        int hint = night ? 0xFF8E8E93 : 0xFF6E6E73;
        int accent = 0xFF0A84FF;

        LinearLayout root = new LinearLayout(ui);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(24 * dp);
        root.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(pageBg);
        bg.setCornerRadius(18 * dp);
        root.setBackground(bg);

        TextView title = new TextView(ui);
        title.setText("AMLand 横屏");
        title.setTextColor(primary);
        title.setTextSize(24f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView sub = new TextView(ui);
        sub.setText("AM++ 横屏插件");
        sub.setTextColor(hint);
        sub.setTextSize(13f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Math.round(2 * dp);
        root.addView(sub, subLp);

        TextView body = new TextView(ui);
        body.setText("宿主：" + runtime.getHostPackageName()
                + "\n版本：" + runtime.getHostVersionName()
                + "\n日志条数：" + AmLog.size()
                + "\n导出位置：内部存储/Download/amland/");
        body.setTextColor(secondary);
        body.setTextSize(14f);
        body.setLineSpacing(Math.round(4 * dp), 1.0f);
        body.setTextIsSelectable(true);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = Math.round(18 * dp);
        root.addView(body, bodyLp);

        TextView help = new TextView(ui);
        help.setText("在竖屏播放页的三点菜单里找「横屏模式」，点开后切横屏；离开播放页自动还原。");
        help.setTextColor(hint);
        help.setTextSize(13f);
        help.setLineSpacing(Math.round(3 * dp), 1.0f);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        helpLp.topMargin = Math.round(16 * dp);
        root.addView(help, helpLp);

        android.widget.Button export = new android.widget.Button(ui);
        export.setText("导出日志到 Download/amland");
        export.setAllCaps(false);
        export.setTextColor(0xFFFFFFFF);
        export.setTextSize(15f);
        export.setTypeface(null, android.graphics.Typeface.BOLD);
        android.graphics.drawable.GradientDrawable buttonBg =
                new android.graphics.drawable.GradientDrawable();
        buttonBg.setColor(accent);
        buttonBg.setCornerRadius(12 * dp);
        export.setBackground(buttonBg);
        export.setPadding(Math.round(16 * dp), Math.round(12 * dp),
                Math.round(16 * dp), Math.round(12 * dp));
        export.setMinHeight(0);
        export.setMinimumHeight(0);
        export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String path = AmLog.export(ui);
                android.widget.Toast.makeText(ui,
                        path == null
                                ? "导出失败（看 logcat 的 MediaStore export failed）"
                                : "已导出到：\n" + path,
                        android.widget.Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout.LayoutParams exportLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.round(48 * dp));
        exportLp.topMargin = Math.round(24 * dp);
        root.addView(export, exportLp);

        return new PluginSettingsSession() {
            @Override
            public View getView() {
                return root;
            }

            @Override
            public void close() {
            }
        };
    }
}
