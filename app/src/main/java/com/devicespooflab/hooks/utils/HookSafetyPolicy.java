package com.devicespooflab.hooks.utils;

/** Decisions that must not read preferences, start another app, or acquire a Binder service. */
public final class HookSafetyPolicy {

    private static final int PER_USER_RANGE = 100000;
    private static final int FIRST_APPLICATION_UID = 10000;
    private static final int LAST_APPLICATION_UID = 19999;
    // FLAG_SYSTEM (1) | FLAG_PERSISTENT (8) | FLAG_UPDATED_SYSTEM_APP (128)
    private static final int PROTECTED_APP_FLAGS = 1 | 8 | 128;

    private HookSafetyPolicy() {
    }

    public static boolean isBootReady(String bootCompleted, String bootAnimationState) {
        // A soft reboot can leave sys.boot_completed=1 while bootanimation runs again.
        return "1".equals(bootCompleted) && "stopped".equals(bootAnimationState);
    }

    public static boolean isBootReady(
        String bootCompleted,
        String bootAnimationState,
        String devBootComplete,
        String bootAnimExit,
        String shutdownRequested,
        String powerCtl,
        String surfaceFlingerState
    ) {
        if (!isBootReady(bootCompleted, bootAnimationState)) {
            return false;
        }
        if (devBootComplete != null && !devBootComplete.isEmpty() && !"1".equals(devBootComplete)) {
            return false;
        }
        if (bootAnimExit != null && !bootAnimExit.isEmpty() && !"1".equals(bootAnimExit)) {
            return false;
        }
        if (shutdownRequested != null && !shutdownRequested.isEmpty()) {
            return false;
        }
        if (powerCtl != null && !powerCtl.isEmpty()) {
            return false;
        }
        if (surfaceFlingerState != null && !surfaceFlingerState.isEmpty() && !"running".equals(surfaceFlingerState)) {
            return false;
        }
        return true;
    }

    public static boolean isProtectedUid(int uid) {
        int appId = uid % PER_USER_RANGE;
        return uid < 0 || appId < FIRST_APPLICATION_UID || appId > LAST_APPLICATION_UID;
    }

    public static boolean matchesApplicationContext(String packageName, String contextPackage,
                                                    int applicationUid, int processUid, boolean mainThread) {
        return mainThread && applicationUid == processUid && !isProtectedUid(processUid)
            && !isProtectedPackage(packageName) && packageName.equals(contextPackage);
    }

    /** Applies to every module entry path, including the companion activation check. */
    public static boolean canInitializePackage(
        boolean isFirstApplication,
        String packageName,
        String processName,
        int processUid,
        int applicationFlags
    ) {
        return isFirstApplication
            && !isProtectedProcess(packageName, processName, processUid, applicationFlags);
    }

    public static boolean isProtectedProcess(
        String packageName,
        String processName,
        int processUid,
        int applicationFlags
    ) {
        return isProtectedUid(processUid)
            || (applicationFlags & PROTECTED_APP_FLAGS) != 0
            || isProtectedPackage(packageName)
            || processName == null
            || processName.isEmpty()
            || "zygote".equals(processName)
            || "zygote64".equals(processName)
            || "usap32".equals(processName)
            || "usap64".equals(processName)
            || "webview_zygote".equals(processName)
            || "app_zygote".equals(processName)
            || "system_server".equals(processName)
            || processName.startsWith("system:");
    }

    public static boolean isProtectedPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return true;
        }
        return "android".equals(packageName)
            || "system".equals(packageName)
            || "system_server".equals(packageName)
            || "com.android.systemui".equals(packageName)
            || packageName.startsWith("com.android.systemui.")
            || packageName.startsWith("org.lsposed.")
            || packageName.startsWith("io.github.lsposed.")
            || packageName.startsWith("me.weishu.kernelsu")
            || packageName.startsWith("io.github.a13e300.ksu")
            || packageName.startsWith("com.rifsxd.ksunext")
            || packageName.startsWith("me.bmax.apatch")
            || packageName.startsWith("com.topjohnwu.magisk")
            || packageName.contains(".launcher")
            || packageName.startsWith("com.android.launcher")
            || packageName.startsWith("com.bbk.launcher")
            || packageName.startsWith("com.miui.home")
            || packageName.startsWith("com.miui.securitycenter")
            || packageName.startsWith("com.xiaomi.xmsf")
            || packageName.startsWith("com.oplus.exsystemservice")
            || packageName.startsWith("com.coloros.safecenter")
            || packageName.startsWith("com.vivo.upslide")
            || packageName.startsWith("com.vivo.daemonService")
            || packageName.startsWith("com.vivo.fingerprint")
            || packageName.startsWith("com.vivo.ambient")
            || packageName.startsWith("com.vivo.secime")
            || packageName.startsWith("com.vivo.systemui")
            || packageName.startsWith("com.vivo.hiboard")
            || packageName.startsWith("com.vivo.abe")
            || packageName.startsWith("com.vivo.pem")
            || packageName.startsWith("com.vivo.rms")
            || packageName.startsWith("com.vivo.sps")
            || packageName.startsWith("com.vivo.vtouch")
            || packageName.startsWith("com.vivo.smartmultiwindow")
            || packageName.startsWith("com.vivo.faceui")
            || packageName.startsWith("com.vivo.biometrics")
            || packageName.startsWith("com.vivo.aod")
            || packageName.startsWith("com.bbk.account")
            || packageName.startsWith("com.iqoo.secure")
            || packageName.contains("inputmethod")
            || packageName.startsWith("com.android.server")
            || packageName.startsWith("com.android.keyguard")
            || packageName.startsWith("com.android.wallpaper")
            || packageName.startsWith("com.android.phone")
            || packageName.startsWith("com.android.settings")
            || packageName.startsWith("com.android.shell")
            || packageName.startsWith("com.android.bluetooth")
            || packageName.startsWith("com.android.nfc")
            || packageName.startsWith("com.android.se")
            || packageName.startsWith("com.android.networkstack")
            || packageName.startsWith("com.android.providers.")
            || packageName.startsWith("com.android.permissioncontroller")
            || packageName.startsWith("com.google.android.permissioncontroller")
            || packageName.startsWith("com.android.packageinstaller")
            || packageName.startsWith("com.google.android.packageinstaller")
            || packageName.startsWith("com.android.provision")
            || packageName.startsWith("com.google.android.setupwizard")
            || packageName.equals("com.android.webview")
            || packageName.equals("com.google.android.webview")
            || packageName.startsWith("com.google.android.trichromelibrary");
    }

    public static boolean isRuntimeStateProperty(String key) {
        return key != null && (key.startsWith("init.svc.")
            || key.startsWith("sys.boot")
            || key.startsWith("sys.user.")
            || key.startsWith("vold.")
            || key.startsWith("ctl.")
            || "dev.bootcomplete".equals(key)
            || "service.bootanim.exit".equals(key)
            || "sys.shutdown.requested".equals(key)
            || "sys.powerctl".equals(key));
    }
}
