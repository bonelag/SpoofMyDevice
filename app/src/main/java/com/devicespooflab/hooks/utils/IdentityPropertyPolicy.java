package com.devicespooflab.hooks.utils;

/** Driver and ABI values are identity only for application readers, never platform selection code. */
public final class IdentityPropertyPolicy {
    private IdentityPropertyPolicy() { }

    public static boolean sensitive(String key) {
        return key != null && (key.equals("ro.hardware") || key.equals("ro.board.platform")
            || key.equals("ro.hardware.egl") || key.equals("ro.hardware.vulkan") || key.equals("ro.boot.hardware.vulkan")
            || key.equals("ro.hardware.gralloc") || key.equals("ro.hardware.power") || key.startsWith("ro.product.cpu.abi")
            || key.startsWith("ro.gfx.driver.")
            || key.startsWith("ro.mediatek.") || key.startsWith("ro.vendor.mediatek.")
            || key.startsWith("ro.vendor.mtk_") || key.startsWith("ro.mtk."));
    }

    public static boolean preservePlatformCaller(String key, StackTraceElement[] stack) {
        return preservePlatformCaller(key, stack, null);
    }

    public static boolean preservePlatformCaller(String key, StackTraceElement[] stack, String hookedMethodName) {
        if (!sensitive(key)) return false;
        if (stack == null || stack.length == 0) return true;
        int start = findCallerStart(stack, hookedMethodName);
        for (int index = start; index < stack.length; index++) {
            String name = stack[index].getClassName();
            if (isInternalSkipFrame(name)) continue;
            return name.startsWith("android.") || name.startsWith("com.android.") || name.startsWith("com.samsung.android.")
                || name.startsWith("com.oplus.") || name.startsWith("com.vivo.") || name.startsWith("miui.")
                || name.startsWith("java.")
                || name.startsWith("javax.") || name.startsWith("libcore.") || name.startsWith("dalvik.");
        }
        return true;
    }

    private static int findCallerStart(StackTraceElement[] stack, String hookedMethodName) {
        int lastSystemProp = -1;
        int lastHook = -1;
        for (int index = 0; index < stack.length; index++) {
            String name = stack[index].getClassName();
            if (isSystemPropertyApi(name)) {
                lastSystemProp = index;
            }
            if (name.startsWith("com.devicespooflab.hooks.")) {
                lastHook = index;
            }
        }
        if (lastSystemProp >= 0) {
            return lastSystemProp + 1;
        }
        if (lastHook >= 0) {
            int limit = Math.min(stack.length, lastHook + 12);
            for (int index = lastHook + 1; index < limit; index++) {
                StackTraceElement frame = stack[index];
                if (isSyntheticHookerFrame(frame, hookedMethodName)) {
                    return index + 1;
                }
            }
            return lastHook + 1;
        }
        return 0;
    }

    private static boolean isSyntheticHookerFrame(StackTraceElement frame, String hookedMethodName) {
        String className = frame.getClassName();
        if (className.startsWith("_LSP_HOOKER_") || className.startsWith("LSPHooker_")) {
            return true;
        }
        String methodName = frame.getMethodName();
        boolean matchesMethod = hookedMethodName != null
            ? hookedMethodName.equals(methodName)
            : isSystemPropertyMethodName(methodName);
        return matchesMethod && frame.getLineNumber() <= 0;
    }

    private static boolean isSystemPropertyMethodName(String methodName) {
        return "get".equals(methodName) || "getInt".equals(methodName)
            || "getLong".equals(methodName) || "getBoolean".equals(methodName);
    }

    private static boolean isInternalSkipFrame(String name) {
        return name.equals("dalvik.system.VMStack")
            || name.equals("java.lang.Thread")
            || isSystemPropertyApi(name)
            || name.startsWith("java.lang.reflect.")
            || name.startsWith("jdk.internal.reflect.")
            || name.startsWith("sun.reflect.")
            || name.startsWith("com.devicespooflab.hooks.")
            || name.startsWith("de.robv.android.xposed.")
            || name.startsWith("org.lsposed.")
            || name.startsWith("_LSP_HOOKER_")
            || name.startsWith("LSPHooker_")
            || name.endsWith(".XC_MethodHook")
            || name.endsWith(".XposedBridge")
            || name.contains(".XC_MethodHook$")
            || name.contains(".XposedBridge$");
    }

    private static boolean isSystemPropertyApi(String name) {
        return name.startsWith("android.os.SystemProperties")
            || name.equals("android.os.SemSystemProperties")
            || name.equals("com.samsung.android.os.SemSystemProperties");
    }
}
