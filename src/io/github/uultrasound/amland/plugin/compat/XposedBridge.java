package io.github.uultrasound.amland.plugin.compat;

import java.lang.reflect.Method;

/** 仅保留旧代码用到的 hookMethod。 */
public final class XposedBridge {

    private XposedBridge() {
    }

    public static void hookMethod(Method method, XC_MethodHook callback) {
        Env.register(method, callback);
    }

    public static void log(String message) {
        Env.log(message, null);
    }

    public static void log(Throwable error) {
        Env.log("hook error", error);
    }
}
