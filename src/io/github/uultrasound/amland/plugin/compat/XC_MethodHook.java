package io.github.uultrasound.amland.plugin.compat;

import java.lang.reflect.Executable;

/** 与 Xposed 的 XC_MethodHook 同形，便于原样移植旧代码。 */
public abstract class XC_MethodHook {

    public static final class MethodHookParam {
        public Executable method;
        public Object thisObject;
        public Object[] args;
        public Object result;
        public Throwable throwable;
        boolean resultSet;

        public Object getResult() {
            return result;
        }

        public void setResult(Object value) {
            result = value;
            resultSet = true;
        }

        public Throwable getThrowable() {
            return throwable;
        }

        public void setThrowable(Throwable error) {
            throwable = error;
        }

        public Object[] getArgs() {
            return args;
        }
    }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
    }

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
    }

    final void dispatchBefore(MethodHookParam param) throws Throwable {
        beforeHookedMethod(param);
    }

    final void dispatchAfter(MethodHookParam param) throws Throwable {
        afterHookedMethod(param);
    }
}
