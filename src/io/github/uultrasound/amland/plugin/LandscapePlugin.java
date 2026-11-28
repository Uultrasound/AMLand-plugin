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
        LinearLayout root = new LinearLayout(ui);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * ui.getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView t = new TextView(ui);
        t.setText("AMLand 横屏\n\n宿主：" + runtime.getHostPackageName()
                + "\n版本：" + runtime.getHostVersionName()
                + "\n日志条数：" + AmLog.size()
                + "\n日志导出位置：内部存储/Download/amland/"
                + "\n\n在竖屏播放页的三点菜单里找「横屏模式」，点开后切横屏；离开播放页自动还原。");
        t.setTextColor(Color.WHITE);
        t.setTextSize(14f);
        root.addView(t);

        android.widget.Button export = new android.widget.Button(ui);
        export.setText("导出日志到 Download/amland");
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
        root.addView(export);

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
