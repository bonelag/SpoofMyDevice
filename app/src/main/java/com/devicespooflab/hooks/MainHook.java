package com.devicespooflab.hooks;

import android.annotation.SuppressLint;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.devicespooflab.hooks.hooks.AdvertisingIdHooks;
import com.devicespooflab.hooks.hooks.AppSetIdHooks;
import com.devicespooflab.hooks.hooks.BuildHooks;
import com.devicespooflab.hooks.hooks.DisplayHooks;
import com.devicespooflab.hooks.hooks.EmulatorDetectionHooks;
import com.devicespooflab.hooks.hooks.GetPropHooks;
import com.devicespooflab.hooks.hooks.HardwareHooks;
import com.devicespooflab.hooks.hooks.IdentitySurfaceHooks;
import com.devicespooflab.hooks.hooks.JavaSystemPropertyHooks;
import com.devicespooflab.hooks.hooks.LocaleHooks;
import com.devicespooflab.hooks.hooks.MediaDrmHooks;
import com.devicespooflab.hooks.hooks.OaidHooks;
import com.devicespooflab.hooks.hooks.OpenGLHooks;
import com.devicespooflab.hooks.hooks.PackageManagerHooks;
import com.devicespooflab.hooks.hooks.SettingsHooks;
import com.devicespooflab.hooks.hooks.SystemPropertiesHooks;
import com.devicespooflab.hooks.hooks.TelephonyHooks;
import com.devicespooflab.hooks.hooks.VendorSystemPropertiesHooks;
import com.devicespooflab.hooks.hooks.WebViewHooks;
import com.devicespooflab.hooks.utils.ApplicationHookCoordinator;
import com.devicespooflab.hooks.utils.ConfigManager;
import com.devicespooflab.hooks.utils.AtomicProfileStateWriter;
import com.devicespooflab.hooks.utils.HookSafetyPolicy;
import com.devicespooflab.hooks.utils.StartupIdentityCoordinator;
import com.devicespooflab.hooks.utils.ApplicationIdentityEpoch;
import com.devicespooflab.hooks.utils.NativeIdentity;
import com.devicespooflab.hooks.utils.RuntimeSdkScope;
import com.devicespooflab.hooks.utils.ScopedHardwareRuntime;

import java.util.Map;
import java.io.File;
import org.json.JSONObject;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Device identity runtime loaded only after a boot-ready primary application context exists.
 *
 * STANDALONE MODULE - No Magisk dependency.
 *
 * This module hooks Android APIs to spoof device identifiers and properties
 * that some apps read directly from Java APIs or SystemProperties.
 */
public final class MainHook {

    private static final String TAG = "SpoofMyDevice";
    private static final String MODULE_PACKAGE = "com.spoofmydevice";
    private static final int REAL_SDK_INT = Build.VERSION.SDK_INT;
    private static final Set<String> PROPERTY_HOOK_PROCESSES = ConcurrentHashMap.newKeySet();
    private static final Set<String> INITIALIZED_HOOK_PROCESSES = ConcurrentHashMap.newKeySet();
    private static final Set<String> CONFIG_RECEIVER_PROCESSES = ConcurrentHashMap.newKeySet();
    private static final Map<String, HookSession> HOOK_SESSIONS = new ConcurrentHashMap<>();

    private MainHook() { }

    private static boolean isBootReady() {
        return ModuleEntry.isBootReady();
    }

    private static boolean isEligibleApplication(XC_LoadPackage.LoadPackageParam lpparam) {
        return ModuleEntry.isEligibleApplication(lpparam);
    }

    /** Invoked reflectively after Android creates a validated context, before application construction. */
    public static boolean initializeBeforeApplicationCreated(
        XC_LoadPackage.LoadPackageParam lpparam, Context context
    ) {
        if (!isEligibleApplication(lpparam) || !isBootReady() || context == null
            || context.getApplicationInfo() == null
            || MODULE_PACKAGE.equals(lpparam.packageName)
            || !HookSafetyPolicy.matchesApplicationContext(lpparam.packageName, context.getPackageName(),
                context.getApplicationInfo().uid, android.os.Process.myUid(),
                Looper.getMainLooper() != null && Looper.myLooper() == Looper.getMainLooper())) return false;
        String processName = lpparam.processName == null ? lpparam.packageName : lpparam.processName;
        MainHook runtime = new MainHook();
        HookSession created = runtime.new HookSession(lpparam);
        HookSession session = HOOK_SESSIONS.putIfAbsent(processName, created);
        if (session == null) session = created;
        session.context = context;
        session.mainHandler = new Handler(Looper.getMainLooper());
        boolean ready = session.startupCoordinator.prepare();
        if (ready) {
            session.identityEpoch.accept(ConfigManager.currentProperties());
            XposedBridge.log(TAG + ": Complete startup identity ready before Application construction for "
                + lpparam.packageName + ", assigned=" + ConfigManager.hasAssignedProfile());
            session.recordStartupIdentity();
        }
        return ready;
    }

    /** Configuration IPC and live reload registration still wait for successful primary creation. */
    public static void initializeAfterApplicationCreated(
        XC_LoadPackage.LoadPackageParam lpparam, Application application
    ) {
        if (!isEligibleApplication(lpparam) || !isBootReady() || application == null
            || MODULE_PACKAGE.equals(lpparam.packageName)
            || application.getBaseContext() == null
            || !lpparam.packageName.equals(application.getPackageName())
            || !lpparam.packageName.equals(application.getBaseContext().getPackageName())
            || Looper.getMainLooper() == null || Looper.myLooper() != Looper.getMainLooper()) {
            return;
        }
        String processName = lpparam.processName == null ? lpparam.packageName : lpparam.processName;
        HookSession session = HOOK_SESSIONS.get(processName);
        if (session == null) {
            XposedBridge.log(TAG + ": Startup context hook was not reached; late identity installation skipped for " + lpparam.packageName);
            return;
        }
        session.application = application;
        session.context = application.getBaseContext();
        session.mainHandler = new Handler(Looper.getMainLooper());
        XposedBridge.log(TAG + ": Deferred runtime loaded after Application.onCreate for " + lpparam.packageName);
        session.hookCoordinator.applicationAttached();
        session.hookCoordinator.applicationCreated();
    }

    private void initializePropertyHooks(XC_LoadPackage.LoadPackageParam lpparam) {
        String processName = lpparam.processName == null ? lpparam.packageName : lpparam.processName;
        if (!PROPERTY_HOOK_PROCESSES.add(processName)) {
            return;
        }

        // Capture real fields before SystemProperties hooks can affect Build initialization.
        BuildHooks.captureOriginals(lpparam.classLoader);

        try {
            SystemPropertiesHooks.hook(lpparam);
            XposedBridge.log(TAG + ": SystemPropertiesHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": SystemPropertiesHooks failed: " + throwable.getMessage());
        }

        try {
            VendorSystemPropertiesHooks.hook(lpparam);
            XposedBridge.log(TAG + ": VendorSystemPropertiesHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": VendorSystemPropertiesHooks failed: " + throwable.getMessage());
        }

        try {
            JavaSystemPropertyHooks.hook(lpparam);
            XposedBridge.log(TAG + ": JavaSystemPropertyHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": JavaSystemPropertyHooks failed: " + throwable.getMessage());
        }
    }

    private void initializeHooks(XC_LoadPackage.LoadPackageParam lpparam, Context context) {
        String processName = lpparam.processName == null ? lpparam.packageName : lpparam.processName;
        if (!INITIALIZED_HOOK_PROCESSES.add(processName)) return;

        BuildHooks.captureOriginals(lpparam.classLoader);
        // Resolve native/platform APIs against the physical OS before applying assigned Build.
        try (RuntimeSdkScope.Lease runtime = BuildHooks.useRuntimeSdk()) {
            initializeRuntimeHooks(lpparam, context);
        }
        BuildHooks.hook(lpparam);
        XposedBridge.log(TAG + ": All hooks initialized for " + lpparam.packageName);
    }

    private void initializeRuntimeHooks(XC_LoadPackage.LoadPackageParam lpparam, Context context) {
        String nativeLibDir = lpparam.appInfo == null ? null : lpparam.appInfo.nativeLibraryDir;
        NativeIdentity.install(lpparam.classLoader, nativeLibDir);
        try {
            IdentitySurfaceHooks.hook(lpparam);
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": IdentitySurfaceHooks failed: " + throwable.getMessage());
        }
        initializePropertyHooks(lpparam);

        try {
            GetPropHooks.hook(lpparam);
            XposedBridge.log(TAG + ": GetPropHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": GetPropHooks failed: " + throwable.getMessage());
        }

        try {
            LocaleHooks.hook(lpparam, context);
            XposedBridge.log(TAG + ": LocaleHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": LocaleHooks failed: " + throwable.getMessage());
        }

        try {
            HardwareHooks.hook(lpparam);
            XposedBridge.log(TAG + ": HardwareHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": HardwareHooks failed: " + throwable.getMessage());
        }

        try {
            OpenGLHooks.hook(lpparam);
            XposedBridge.log(TAG + ": OpenGLHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": OpenGLHooks failed: " + throwable.getMessage());
        }

        try {
            DisplayHooks.hook(lpparam);
            XposedBridge.log(TAG + ": DisplayHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": DisplayHooks failed: " + throwable.getMessage());
        }

        try {
            EmulatorDetectionHooks.hook(lpparam);
            XposedBridge.log(TAG + ": EmulatorDetectionHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": EmulatorDetectionHooks failed: " + throwable.getMessage());
        }

        try {
            TelephonyHooks.hook(lpparam);
            XposedBridge.log(TAG + ": TelephonyHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": TelephonyHooks failed: " + throwable.getMessage());
        }

        try {
            SettingsHooks.hook(lpparam);
            XposedBridge.log(TAG + ": SettingsHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": SettingsHooks failed: " + throwable.getMessage());
        }

        try {
            AdvertisingIdHooks.hook(lpparam);
            XposedBridge.log(TAG + ": AdvertisingIdHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": AdvertisingIdHooks failed: " + throwable.getMessage());
        }

        try {
            OaidHooks.hook(lpparam);
            XposedBridge.log(TAG + ": OaidHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": OaidHooks failed: " + throwable.getMessage());
        }

        if (REAL_SDK_INT >= 30) {
            try {
                AppSetIdHooks.hook(lpparam);
                XposedBridge.log(TAG + ": AppSetIdHooks loaded");
            } catch (Throwable throwable) {
                XposedBridge.log(TAG + ": AppSetIdHooks failed: " + throwable.getMessage());
            }
        }

        try {
            MediaDrmHooks.hook(lpparam);
            XposedBridge.log(TAG + ": MediaDrmHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": MediaDrmHooks failed: " + throwable.getMessage());
        }

        try {
            WebViewHooks.hook(lpparam);
            XposedBridge.log(TAG + ": WebViewHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": WebViewHooks failed: " + throwable.getMessage());
        }

        try {
            PackageManagerHooks.hook(lpparam);
            XposedBridge.log(TAG + ": PackageManagerHooks loaded");
        } catch (Throwable throwable) {
            XposedBridge.log(TAG + ": PackageManagerHooks failed: " + throwable.getMessage());
        }

    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerConfigChangeReceiver(Context context, HookSession session) {
        XC_LoadPackage.LoadPackageParam lpparam = session.lpparam;
        String processName = lpparam.processName == null ? lpparam.packageName : lpparam.processName;
        if (!CONFIG_RECEIVER_PROCESSES.add(processName)) {
            return;
        }

        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                if (intent == null) {
                    return;
                }
                String action = intent.getAction();
                if (ConfigManager.ACTION_CONFIG_CHANGED.equals(action)) {
                    // Return to Android immediately; do not start the provider while handling a broadcast.
                    session.requestReload();
                } else if (ConfigManager.ACTION_RESTART_APP.equals(action)) {
                    String requestedPackage = intent.getStringExtra(ConfigManager.EXTRA_TARGET_PACKAGE);
                    if (!MODULE_PACKAGE.equals(lpparam.packageName)
                        && lpparam.packageName.equals(requestedPackage)
                        && isEligibleApplication(lpparam)
                        && isBootReady()) {
                        XposedBridge.log(TAG + ": Restart requested for " + lpparam.packageName + "; exiting process");
                        android.os.Process.killProcess(android.os.Process.myPid());
                        System.exit(0);
                    }
                }
            }
        };

        try {
            IntentFilter filter = new IntentFilter(ConfigManager.ACTION_CONFIG_CHANGED);
            filter.addAction(ConfigManager.ACTION_RESTART_APP);
            if (REAL_SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(receiver, filter);
            }
        } catch (Throwable throwable) {
            CONFIG_RECEIVER_PROCESSES.remove(processName);
            XposedBridge.log(TAG + ": Config receiver registration failed for "
                + lpparam.packageName + ": " + throwable);
        }
    }

    private final class HookSession {
        private final XC_LoadPackage.LoadPackageParam lpparam;
        private final AtomicBoolean reloadRequested = new AtomicBoolean();
        private final AtomicBoolean reloadRunning = new AtomicBoolean();
        private final ApplicationHookCoordinator hookCoordinator;
        private volatile Handler mainHandler;
        private volatile Application application;
        private volatile Context context;
        private final StartupIdentityCoordinator startupCoordinator;
        private final ApplicationIdentityEpoch identityEpoch = new ApplicationIdentityEpoch();

        private HookSession(XC_LoadPackage.LoadPackageParam lpparam) {
            this.lpparam = lpparam;
            startupCoordinator = new StartupIdentityCoordinator(this::canPrepareStartup, () -> {
                ConfigManager.init(lpparam.packageName);
                return ConfigManager.loadStartupCache(context,
                    snapshot -> ScopedHardwareRuntime.prepareStartup(context, snapshot));
            }, () -> {
                if (ConfigManager.hasAssignedProfile()) initializeHooks(lpparam, context);
            });
            hookCoordinator = new ApplicationHookCoordinator(this::canApplyConfig, task -> {
                Handler handler = mainHandler;
                if (handler != null) handler.post(task);
            }, this::requestReload, this::applyCurrentConfig);
        }

        private void requestReload() {
            if (context == null || mainHandler == null || !isBootReady()) {
                return;
            }
            reloadRequested.set(true);
            if (reloadRunning.compareAndSet(false, true)) {
                ConfigWorker.EXECUTOR.execute(this::reloadOnWorker);
            }
        }

        private void reloadOnWorker() {
            try {
                do {
                    reloadRequested.set(false);
                    if (!isBootReady()) {
                        return;
                    }
                    try {
                        Context attachedContext = context;
                        Handler attachedHandler = mainHandler;
                        if (attachedContext == null || attachedHandler == null) {
                            return;
                        }
                        // ConfigManager's initialization and all transports belong on this worker.
                        ConfigManager.init(lpparam.packageName);
                        registerConfigChangeReceiver(attachedContext, this);
                        if (ConfigManager.forceReload(attachedContext,
                            snapshot -> ScopedHardwareRuntime.prepare(attachedContext, snapshot))) {
                            hookCoordinator.snapshotReady();
                        }
                    } catch (Throwable throwable) {
                        XposedBridge.log(TAG + ": Background config load failed for "
                            + lpparam.packageName + ": " + throwable);
                    }
                } while (reloadRequested.get());
            } finally {
                reloadRunning.set(false);
                // Cover a change arriving between the final check and releasing the worker.
                if (reloadRequested.get()) {
                    requestReload();
                }
            }
        }

        private boolean canApplyConfig() {
            Handler handler = mainHandler;
            return application != null && canPrepareStartup() && handler != null;
        }

        private boolean canPrepareStartup() {
            Handler handler = mainHandler;
            return context != null && handler != null && Looper.myLooper() == handler.getLooper()
                && lpparam.packageName.equals(context.getPackageName())
                && isEligibleApplication(lpparam) && isBootReady();
        }

        private void recordStartupIdentity() {
            try {
                if (context == null || context.getApplicationInfo() == null
                    || context.getApplicationInfo().dataDir == null) return;
                JSONObject report = new JSONObject();
                report.put("phase", "before-application-construction");
                report.put("package", lpparam.packageName);
                report.put("process", android.os.Process.myPid());
                report.put("assigned", ConfigManager.hasAssignedProfile());
                report.put("model", Build.MODEL);
                report.put("brand", Build.BRAND);
                report.put("sdk", Build.VERSION.SDK_INT);
                report.put("native_available", NativeIdentity.isAvailable());
                report.put("profile_locale", ConfigManager.getLocaleTag());
                report.put("generation", ScopedHardwareRuntime.current().generation);
                Class<?> properties = Class.forName("android.os.SystemProperties");
                java.lang.reflect.Method getter = properties.getDeclaredMethod("get", String.class);
                report.put("marketing_name", getter.invoke(null, "ro.product.nickname"));
                report.put("soc_manufacturer", getter.invoke(null, "ro.soc.manufacturer"));
                final File target = new File(context.getApplicationInfo().dataDir, "cache/smd_startup_report.json");
                final String payload = report.toString(2);
                // Keep fsync/file writes off the main thread during application construction.
                ConfigWorker.EXECUTOR.execute(() -> {
                    try {
                        AtomicProfileStateWriter.write(target, payload, false);
                    } catch (Throwable ignored) {
                    }
                });
            } catch (Throwable error) {
                XposedBridge.log(TAG + ": Startup identity report unavailable: " + error);
            }
        }

        private void applyCurrentConfig() {
            if (!canApplyConfig() || MODULE_PACKAGE.equals(lpparam.packageName)) return;
            try {
                if (identityEpoch.accept(ConfigManager.currentProperties())) {
                    // Arbitrary Application/static/native caches need a fresh process.
                    // This is only the already-validated scoped app, never a system process.
                    XposedBridge.log(TAG + ": Effective identity changed; closing app process for a fresh startup: " + lpparam.packageName);
                    System.exit(0);
                    return;
                }
                if (ConfigManager.hasAssignedProfile()) {
                    initializeHooks(lpparam, context);
                }
                String processName = lpparam.processName == null ? lpparam.packageName : lpparam.processName;
                if (PROPERTY_HOOK_PROCESSES.contains(processName)) {
                    WebViewHooks.refreshRuntimeSdkGuard(lpparam);
                    // Also restore original Build fields when a profile is removed.
                    BuildHooks.reapply(lpparam.classLoader, lpparam.packageName);
                }
            } catch (Throwable throwable) {
                XposedBridge.log(TAG + ": Applying cached config failed for "
                    + lpparam.packageName + ": " + throwable);
            }
        }
    }

    private static final class ConfigWorker {
        // Lazy holder: runtime class loading still does not create a configuration worker.
        private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "spoofmydevice-config");
            thread.setDaemon(true);
            return thread;
        });
    }

}
