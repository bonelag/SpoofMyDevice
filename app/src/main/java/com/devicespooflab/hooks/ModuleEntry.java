package com.devicespooflab.hooks;

import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.os.Looper;

import com.devicespooflab.hooks.utils.ApplicationHookCoordinator;
import com.devicespooflab.hooks.utils.HookSafetyPolicy;

import java.io.File;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** LSPosed can construct this class before any package callback or application exists. */
public final class ModuleEntry implements IXposedHookLoadPackage {
    private static final String TAG = "SpoofMyDevice";
    private static final String MODULE_PACKAGE = "com.spoofmydevice";
    private final AtomicBoolean lifecycleRegistered = new AtomicBoolean();

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!isEligibleApplication(lpparam) || !isBootReady()
            || !lifecycleRegistered.compareAndSet(false, true)) return;
        // Keep identity/runtime classes out of this class's type references. ART may
        // resolve those references while LSPosed loads the entry, before these checks.
        LifecycleSession session = new LifecycleSession(lpparam);
        session.register();
    }

    static boolean isEligibleApplication(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.appInfo == null) return false;
        try {
            int uid = android.os.Process.myUid();
            if (lpparam.appInfo.uid != uid) return false;
            return HookSafetyPolicy.canInitializePackage(lpparam.isFirstApplication,
                lpparam.packageName, lpparam.processName, uid, lpparam.appInfo.flags);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isBootReady() {
        try {
            Method getter = BootPropertyReader.GETTER;
            String completed = readOriginalProperty(getter, "sys.boot_completed");
            String animation = readOriginalProperty(getter, "init.svc.bootanim");
            String devComplete = readOriginalProperty(getter, "dev.bootcomplete");
            String animExit = readOriginalProperty(getter, "service.bootanim.exit");
            String shutdown = readOriginalProperty(getter, "sys.shutdown.requested");
            String powerCtl = readOriginalProperty(getter, "sys.powerctl");
            String surfaceFlinger = readOriginalProperty(getter, "init.svc.surfaceflinger");
            return HookSafetyPolicy.isBootReady(completed, animation, devComplete, animExit,
                shutdown, powerCtl, surfaceFlinger);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String readOriginalProperty(Method getter, String key) throws Throwable {
        Object value = XposedBridge.invokeOriginalMethod(getter, null, new Object[]{key});
        return value instanceof String ? (String) value : "";
    }

    private static final class LifecycleSession {
        private final XC_LoadPackage.LoadPackageParam lpparam;
        private final ApplicationHookCoordinator coordinator;
        private final AtomicBoolean activationStarted = new AtomicBoolean();
        private final AtomicBoolean startupAttempted = new AtomicBoolean();
        private volatile boolean startupFailed;
        private volatile Throwable startupFailure;
        private Handler handler;
        private Application application;
        private Context context;

        private LifecycleSession(XC_LoadPackage.LoadPackageParam lpparam) {
            this.lpparam = lpparam;
            coordinator = new ApplicationHookCoordinator(this::allowed, task -> {
                if (handler != null) handler.post(task);
            }, this::loadRuntime, () -> { });
        }

        private void register() {
            try {
                if (!MODULE_PACKAGE.equals(lpparam.packageName)) {
                    XC_MethodHook startup = new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam param) {
                            if (!"newApplication".equals(param.method.getName())) return;
                            for (Object argument : param.args) {
                                if (argument instanceof Context) {
                                    prepareRuntime((Context) argument, param);
                                    return;
                                }
                            }
                        }
                        @Override protected void afterHookedMethod(MethodHookParam param) {
                            if ("createAppContext".equals(param.method.getName()) && !param.hasThrowable()
                                && param.getResult() instanceof Context) prepareRuntime((Context) param.getResult(), param);
                        }
                    };
                    // These are platform factories, never target-package/private cache classes.
                    // No identity class is resolved while LSPosed constructs this bootstrap.
                    Class<?> contextImpl = XposedHelpers.findClassIfExists("android.app.ContextImpl", lpparam.classLoader);
                    if (contextImpl != null) {
                        for (Method method : contextImpl.getDeclaredMethods()) {
                            if (method.getName().equals("createAppContext")
                                && Context.class.isAssignableFrom(method.getReturnType())) XposedBridge.hookMethod(method, startup);
                        }
                    }
                    Class<?> instrumentation = XposedHelpers.findClass("android.app.Instrumentation", lpparam.classLoader);
                    for (Method method : instrumentation.getDeclaredMethods()) {
                        if (method.getName().equals("newApplication") && method.getReturnType() == Application.class) {
                            XposedBridge.hookMethod(method, startup);
                        }
                    }
                }
                XposedHelpers.findAndHookMethod("android.app.Application", lpparam.classLoader,
                    "attach", Context.class, new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam param) {
                            if (param.hasThrowable() || !isEligibleApplication(lpparam) || !isBootReady()) return;
                            try {
                                Context supplied = (Context) param.args[0];
                                Looper main = Looper.getMainLooper();
                                Application attached = (Application) param.thisObject;
                                if (supplied == null || !lpparam.packageName.equals(supplied.getPackageName())
                                    || main == null || Looper.myLooper() != main
                                    || (application != null && application != attached)) return;
                                handler = new Handler(main);
                                application = attached;
                                context = supplied;
                                XposedBridge.log(TAG + ": Primary application attached for " + lpparam.packageName);
                                coordinator.applicationAttached();
                            } catch (Throwable error) {
                                XposedBridge.log(TAG + ": Primary attach validation failed: " + error);
                            }
                        }
                    });
                XposedHelpers.findAndHookMethod("android.app.Instrumentation", lpparam.classLoader,
                    "callApplicationOnCreate", Application.class, new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam param) {
                            if (param.hasThrowable() || !allowed()) return;
                            try {
                                Application created = (Application) param.args[0];
                                if (created != application || created.getBaseContext() == null
                                    || !lpparam.packageName.equals(created.getPackageName())
                                    || !lpparam.packageName.equals(created.getBaseContext().getPackageName())) return;
                                XposedBridge.log(TAG + ": Primary Application.onCreate completed for " + lpparam.packageName);
                                if (MODULE_PACKAGE.equals(lpparam.packageName)) {
                                    if (activationStarted.compareAndSet(false, true)) activateCompanion();
                                } else {
                                    coordinator.applicationCreated();
                                }
                            } catch (Throwable error) {
                                XposedBridge.log(TAG + ": Application completion validation failed: " + error);
                            }
                        }
                    });
            } catch (Throwable error) {
                XposedBridge.log(TAG + ": Primary application lifecycle hooks unavailable: " + error);
            }
        }

        private void prepareRuntime(Context supplied, XC_MethodHook.MethodHookParam param) {
            if (MODULE_PACKAGE.equals(lpparam.packageName) || application != null
                || !isEligibleApplication(lpparam) || !isBootReady()) return;
            Looper main;
            try {
                main = Looper.getMainLooper();
                if (supplied == null || supplied.isDeviceProtectedStorage()) return;
                ApplicationInfo info = supplied.getApplicationInfo();
                if (info == null || info.dataDir == null || !new File(info.dataDir).isDirectory()) return;
                if (!HookSafetyPolicy.matchesApplicationContext(lpparam.packageName,
                    supplied.getPackageName(), info.uid, android.os.Process.myUid(),
                    main != null && Looper.myLooper() == main)) return;
            } catch (Throwable ignored) {
                return;
            }
            if (!startupAttempted.compareAndSet(false, true)) {
                // Only fail after a completed startup failure; never fail on same-thread reentry.
                if (startupFailed && isBootReady()) param.setThrowable(new IllegalStateException(
                    "SpoofMyDevice startup preparation did not complete", startupFailure));
                return;
            }
            context = supplied;
            handler = new Handler(main);
            try {
                Class<?> runtime = Class.forName("com.devicespooflab.hooks.MainHook", true,
                    ModuleEntry.class.getClassLoader());
                Object ready = runtime.getMethod("initializeBeforeApplicationCreated",
                    XC_LoadPackage.LoadPackageParam.class, Context.class).invoke(null, lpparam, supplied);
                if (!Boolean.TRUE.equals(ready)) throw new IllegalStateException("Local startup identity unavailable");
            } catch (Throwable error) {
                startupFailure = error;
                startupFailed = true;
                XposedBridge.log(TAG + ": Complete startup identity failed for " + lpparam.packageName + ": " + error);
                // Only fail a validated third-party app when the device is still fully booted.
                if (isBootReady()) {
                    param.setThrowable(new IllegalStateException(
                        "SpoofMyDevice startup configuration unavailable; save the profile and reopen this app", error));
                }
            }
        }

        private boolean allowed() {
            return application != null && context != null && handler != null
                && Looper.myLooper() == handler.getLooper()
                && isEligibleApplication(lpparam) && isBootReady();
        }

        private void loadRuntime() {
            if (!allowed()) return;
            try {
                // Only IPC/live reload follows this queue. Complete initial identity
                // was prepared by the validated platform context/application factory.
                Class<?> runtime = Class.forName("com.devicespooflab.hooks.MainHook", true,
                    ModuleEntry.class.getClassLoader());
                runtime.getMethod("initializeAfterApplicationCreated",
                    XC_LoadPackage.LoadPackageParam.class, Application.class).invoke(null, lpparam, application);
            } catch (Throwable error) {
                XposedBridge.log(TAG + ": Deferred runtime loading failed: " + error);
            }
        }

        private void activateCompanion() {
            try {
                // Preserve activation before the first Activity, after successful Application creation.
                XposedHelpers.findAndHookMethod("com.devicespooflab.hooks.MainActivity", lpparam.classLoader,
                    "isModuleActivated", XC_MethodReplacement.returnConstant(true));
                XposedBridge.log(TAG + ": Activation check hooked for companion app");
            } catch (Throwable error) {
                XposedBridge.log(TAG + ": Failed to hook activation check: " + error);
            }
            try {
                XposedHelpers.findAndHookMethod("com.devicespooflab.hooks.ui.SpoofAppState", lpparam.classLoader,
                    "isModuleActivated", XC_MethodReplacement.returnConstant(true));
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class BootPropertyReader {
        private static final Method GETTER = findGetter();

        private static Method findGetter() {
            try {
                Class<?> properties = Class.forName("android.os.SystemProperties");
                Method getter = properties.getDeclaredMethod("get", String.class);
                getter.setAccessible(true);
                return getter;
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Original boot properties unavailable", error);
            }
        }
    }
}
