package io.github.uultrasound.amland.plugin.compat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/** 旧代码里用到的 XposedHelpers 子集，全部基于插件 SDK 的 Hook 接口。 */
public final class XposedHelpers {

    private XposedHelpers() {
    }

    public static Class<?> findClass(String className, ClassLoader loader) {
        try {
            return Class.forName(className, false, loader);
        } catch (Throwable t) {
            throw new IllegalStateException("findClass failed: " + className, t);
        }
    }

    public static Method findAndHookMethod(Class<?> clazz, String methodName, Object... parameterTypesAndCallback) {
        Object[] parts = split(parameterTypesAndCallback);
        Class<?>[] types = typesOf(parts, 0, parts.length);
        XC_MethodHook callback = callbackOf(parameterTypesAndCallback);
        Method method;
        try {
            method = clazz.getDeclaredMethod(methodName, types);
        } catch (NoSuchMethodException e) {
            method = findMethodLoose(clazz, methodName, types, types.length);
            if (method == null) throw new IllegalStateException("no method " + clazz + "#" + methodName, e);
        }
        method.setAccessible(true);
        Env.register(method, callback);
        return method;
    }

    public static Method findAndHookMethod(String className, ClassLoader loader, String methodName,
                                           Object... parameterTypesAndCallback) {
        return findAndHookMethod(findClass(className, loader), methodName, parameterTypesAndCallback);
    }

    public static Object callMethod(Object instance, String methodName, Object... args) {
        if (instance == null) throw new IllegalArgumentException("instance is null: " + methodName);
        Class<?> clazz = instance instanceof Class ? (Class<?>) instance : instance.getClass();
        int argc = args == null ? 0 : args.length;
        Method method = findMethodLoose(clazz, methodName, args, argc);
        if (method == null) throw new IllegalStateException("no method " + clazz + "#" + methodName + "/" + argc);
        try {
            method.setAccessible(true);
            return method.invoke(instance instanceof Class ? null : instance, args);
        } catch (Throwable t) {
            throw new IllegalStateException("callMethod failed: " + methodName, t);
        }
    }

    public static Object newInstance(Class<?> clazz, Object... args) {
        int argc = args == null ? 0 : args.length;
        Constructor<?> best = null;
        for (Constructor<?> c : clazz.getDeclaredConstructors()) {
            if (c.getParameterTypes().length != argc) continue;
            if (matches(c.getParameterTypes(), args)) {
                if (best == null || !best.getParameterTypes()[0].isAssignableFrom(c.getParameterTypes()[0])) {
                    best = c;
                }
            }
        }
        if (best == null) {
            for (Constructor<?> c : clazz.getDeclaredConstructors()) {
                if (c.getParameterTypes().length == argc) {
                    best = c;
                    break;
                }
            }
        }
        if (best == null) throw new IllegalStateException("no ctor " + clazz + "/" + argc);
        try {
            best.setAccessible(true);
            return best.newInstance(args);
        } catch (Throwable t) {
            throw new IllegalStateException("newInstance failed: " + clazz, t);
        }
    }

    public static Object getObjectField(Object instance, String name) {
        Field f = findField(instance.getClass(), name);
        try {
            f.setAccessible(true);
            return f.get(instance);
        } catch (Throwable t) {
            throw new IllegalStateException("get field failed: " + name, t);
        }
    }

    public static void setObjectField(Object instance, String name, Object value) {
        Field f = findField(instance.getClass(), name);
        try {
            f.setAccessible(true);
            f.set(instance, value);
        } catch (Throwable t) {
            throw new IllegalStateException("set field failed: " + name, t);
        }
    }

    public static void setIntField(Object instance, String name, int value) {
        setObjectField(instance, name, value);
    }

    private static Field findField(Class<?> clazz, String name) {
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new IllegalStateException("no field " + clazz + "#" + name);
    }

    private static XC_MethodHook callbackOf(Object[] arr) {
        for (int i = arr.length - 1; i >= 0; i--) {
            if (arr[i] instanceof XC_MethodHook) return (XC_MethodHook) arr[i];
        }
        throw new IllegalArgumentException("no XC_MethodHook in arguments");
    }

    private static Object[] split(Object[] arr) {
        List<Object> list = new ArrayList<>();
        for (Object o : arr) {
            if (o instanceof XC_MethodHook) break;
            list.add(o);
        }
        return list.toArray();
    }

    private static Class<?>[] typesOf(Object[] parts, int from, int to) {
        Class<?>[] out = new Class<?>[to - from];
        for (int i = from; i < to; i++) {
            Object o = parts[i];
            if (o instanceof Class) {
                out[i - from] = (Class<?>) o;
            } else if (o instanceof String) {
                out[i - from] = XposedHelpers.findClass((String) o, Env.loader());
            } else {
                throw new IllegalArgumentException("bad parameter type: " + o);
            }
        }
        return out;
    }

    private static Method findMethodLoose(Class<?> clazz, String name, Object[] args, int argc) {
        Class<?>[] argTypes = new Class<?>[argc];
        for (int i = 0; i < argc; i++) {
            Object a = args[i];
            argTypes[i] = a == null ? null : a.getClass();
        }
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(name)) continue;
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length != argc) continue;
                boolean ok = true;
                for (int i = 0; i < argc; i++) {
                    if (!compatible(pts[i], argTypes[i])) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    if (Modifier.isStatic(m.getModifiers()) || !Modifier.isAbstract(m.getModifiers())) return m;
                }
            }
        }
        return null;
    }

    private static boolean matches(Class<?>[] pts, Object[] args) {
        if (args == null) return pts.length == 0;
        for (int i = 0; i < pts.length; i++) {
            if (!compatible(pts[i], args[i] == null ? null : args[i].getClass())) return false;
        }
        return true;
    }

    private static boolean compatible(Class<?> param, Class<?> arg) {
        if (arg == null) return !param.isPrimitive();
        if (param.isPrimitive()) {
            if (param == int.class) return arg == Integer.class || arg == Short.class || arg == Byte.class;
            if (param == long.class) return arg == Long.class || arg == Integer.class;
            if (param == float.class) return arg == Float.class || arg == Double.class || arg == Integer.class;
            if (param == double.class) return arg == Double.class || arg == Float.class || arg == Integer.class;
            if (param == boolean.class) return arg == Boolean.class;
            if (param == char.class) return arg == Character.class;
            if (param == byte.class) return arg == Byte.class;
            if (param == short.class) return arg == Short.class;
            return false;
        }
        return param.isAssignableFrom(arg);
    }
}
