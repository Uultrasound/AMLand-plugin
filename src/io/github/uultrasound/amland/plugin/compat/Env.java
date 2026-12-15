package io.github.uultrasound.amland.plugin.compat;

import android.util.Log;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import dev.amenhancer.plugin.api.PluginCall;
import dev.amenhancer.plugin.api.PluginContext;
import dev.amenhancer.plugin.api.PluginHook;
import dev.amenhancer.plugin.api.PluginHooks;
import dev.amenhancer.plugin.api.PluginRegistration;

/**
 * AM++ 插件 SDK 上的最小 Xposed 兼容层。
 * 原来的 AMLand 代码是通过 XposedBridge/XposedHelpers 写的，这里把这几个入口映射到
 * context.getHooks().hook(...)，让移植成本降到最低。
 */
public final class Env {
    private static final String TAG = "AMLand";

    private static PluginContext sContext;
    private static PluginHooks sHooks;
    private static ClassLoader sLoader;
    private static final List<PluginRegistration> REGS = new ArrayList<>();

    private Env() {
    }

    public static void install(PluginContext context, ClassLoader loader) {
        sContext = context;
        sHooks = context.getHooks();
        sLoader = loader;
    }

    public static ClassLoader loader() {
        return sLoader;
    }

    public static PluginContext context() {
        return sContext;
    }

    public static void log(String message, Throwable error) {
        if (sContext != null) {
            sContext.log(message, error);
        }
        if (error != null) {
            Log.e(TAG, message, error);
        } else {
            Log.i(TAG, message);
        }
    }

    static void register(Method method, final XC_MethodHook callback) {
        PluginHook hook = new PluginHook() {
            @Override
            public void before(PluginCall call) throws Exception {
                XC_MethodHook.MethodHookParam param = new XC_MethodHook.MethodHookParam();
                param.method = call.getMethod();
                param.thisObject = call.getReceiver();
                param.args = call.getArguments();
                try {
                    callback.dispatchBefore(param);
                } catch (Exception e) {
                    throw e;
                } catch (Throwable t) {
                    throw new RuntimeException(t);
                }
                // 1.6.48：before 里 setResult() 要能真的跳过原方法。
                // 以前只有 after 会写回结果，before 里的 setResult 等于没写 —— 所有"拦掉这次调用"
                // 的钩子（比如搬 RecyclerView 时跳过 onDetachedFromWindow 的回收）都从未生效过。
                if (param.resultSet) {
                    call.returnResult(param.result);
                }
                // 参数修改直接写回（SDK 的 getArguments() 是可变数组副本）
            }

            @Override
            public void after(PluginCall call) throws Exception {
                XC_MethodHook.MethodHookParam param = new XC_MethodHook.MethodHookParam();
                param.method = call.getMethod();
                param.thisObject = call.getReceiver();
                param.args = call.getArguments();
                param.result = call.getResult();
                param.throwable = call.getThrowable();
                try {
                    callback.dispatchAfter(param);
                } catch (Exception e) {
                    throw e;
                } catch (Throwable t) {
                    throw new RuntimeException(t);
                }
                if (param.resultSet) {
                    call.returnResult(param.result);
                }
            }
        };
        PluginRegistration reg = sHooks.hook(method, false, hook);
        synchronized (REGS) {
            REGS.add(reg);
        }
    }

    public static void closeAll() {
        synchronized (REGS) {
            for (PluginRegistration r : REGS) {
                try {
                    r.close();
                } catch (Throwable ignored) {
                }
            }
            REGS.clear();
        }
    }

    static boolean isHooked(Executable executable) {
        return executable instanceof Method;
    }
}
