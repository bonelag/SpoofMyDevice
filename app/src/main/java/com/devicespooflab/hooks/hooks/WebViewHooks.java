package com.devicespooflab.hooks.hooks;

import android.content.Context;
import android.os.Handler;
import android.os.Message;

import com.devicespooflab.hooks.utils.ConfigManager;
import com.devicespooflab.hooks.utils.RuntimeInitializerPolicy;
import com.devicespooflab.hooks.utils.RuntimeSdkScope;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Applies the active profile's User-Agent. Runtime API guards are installed only
 * when its effective SDK differs from the OS, so normal UI dispatch stays unhooked.
 */
public class WebViewHooks {

    private static final String TAG = "DeviceSpoofLab-WebView";
    private static final Set<Class<?>> SDK_RUNTIME_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> NATIVE_RUNTIME_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<ClassLoader> SDK_RUNTIME_LOADERS = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> USER_AGENT_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Map<Object, String> APPLIED_USER_AGENTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean runtimeSdkHooksInstalled;
    private static volatile boolean runtimeSdkGuardNeeded;

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            refreshRuntimeSdkGuard(lpparam);
            hookWebSettings(lpparam);
            hookDefaultUserAgent(lpparam);
            hookWebViewConstructor(lpparam);
        } catch (Throwable e) {
            XposedBridge.log(TAG + ": Failed to hook WebView: " + e.getMessage());
        }
    }

    /** Invoked on the main thread before initial or reloaded Build fields are applied. */
    public static void refreshRuntimeSdkGuard(XC_LoadPackage.LoadPackageParam lpparam) {
        runtimeSdkGuardNeeded = BuildHooks.requiresRuntimeSdkGuard(lpparam.packageName);
        if (!runtimeSdkGuardNeeded) return;
        hookNativeRuntimeInitializers(lpparam.classLoader);
        if (runtimeSdkHooksInstalled) return;
        hookRuntimeSdkReaders();
        hookRuntimeDispatch(lpparam.classLoader);
        runtimeSdkHooksInstalled = true;
    }

    private static boolean runtimeInfoClass(String name) {
        return name != null && (name.equals("org.chromium.base.AndroidInfo") || name.equals("org.chromium.base.BuildInfo"));
    }

    private static XC_MethodHook runtimeSdkHook() {
        return new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (runtimeSdkGuardNeeded) param.setObjectExtra("smd.runtimeSdk", BuildHooks.useRuntimeSdk());
            }
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Object lease = param.getObjectExtra("smd.runtimeSdk");
                if (lease instanceof RuntimeSdkScope.Lease) ((RuntimeSdkScope.Lease) lease).close();
            }
        };
    }

    private static void installRuntimeSdkReaders(Class<?> type) {
        if (!SDK_RUNTIME_CLASSES.add(type)) return;
        try {
            if (type.getClassLoader() != null) SDK_RUNTIME_LOADERS.add(type.getClassLoader());
            XC_MethodHook guard = runtimeSdkHook();
            for (Method method : type.getDeclaredMethods()) {
                try { XposedBridge.hookMethod(method, guard); }
                catch (Throwable ignored) { }
            }
            try { XposedBridge.hookAllConstructors(type, guard); }
            catch (Throwable ignored) { }
            XposedBridge.log(TAG + ": Runtime SDK guard installed for " + type.getName());
        } catch (Throwable unavailable) {
            SDK_RUNTIME_CLASSES.remove(type);
            XposedBridge.log(TAG + ": Runtime SDK guard failed for " + type.getName() + ": " + unavailable);
        }
    }

    private static void hookNativeRuntimeInitializers(ClassLoader loader) {
        for (String name : RuntimeInitializerPolicy.LIBRARY_CLASSES) {
            try {
                Class<?> type = XposedHelpers.findClassIfExists(name, loader);
                if (type != null) installNativeRuntimeInitializers(type);
            } catch (Throwable unavailable) {
                XposedBridge.log(TAG + ": Native initializer unavailable: " + name);
            }
        }
    }

    private static void installNativeRuntimeInitializers(Class<?> type) {
        if (!NATIVE_RUNTIME_CLASSES.add(type)) return;
        try {
            boolean installed = false;
            for (Method method : type.getDeclaredMethods()) {
                if (RuntimeInitializerPolicy.isInitializer(method.getName(), method.getModifiers(),
                    method.getReturnType(), method.getParameterTypes().length)) {
                    XposedBridge.hookMethod(method, runtimeSdkHook());
                    installed = true;
                }
            }
            if (installed) XposedBridge.log(TAG + ": Native initializer SDK guard installed for " + type.getName());
        } catch (Throwable unavailable) {
            NATIVE_RUNTIME_CLASSES.remove(type);
            XposedBridge.log(TAG + ": Native initializer SDK guard failed: " + type.getName());
        }
        // App native libraries share the app's loader. Do not classify its Handler callbacks
        // as Chromium callbacks, or ordinary app dispatch would also use the physical SDK.
    }

    private static boolean webViewRuntime(Object value) {
        if (value == null) return false;
        Class<?> type = value.getClass();
        String name = type.getName();
        ClassLoader loader = type.getClassLoader();
        return name.startsWith("org.chromium.") || name.startsWith("com.android.webview.chromium.")
            || name.startsWith("WV.") || (loader != null && SDK_RUNTIME_LOADERS.contains(loader));
    }

    private static void hookRuntimeDispatch(ClassLoader loader) {
        Class<?> webView = XposedHelpers.findClassIfExists("android.webkit.WebView", loader);
        if (webView != null) {
            XC_MethodHook guard = runtimeSdkHook();
            try { XposedBridge.hookAllConstructors(webView, guard); }
            catch (Throwable unavailable) { }
            for (Method method : webView.getDeclaredMethods()) {
                try { XposedBridge.hookMethod(method, guard); }
                catch (Throwable unavailable) { }
            }
        }
        Class<?> factory = XposedHelpers.findClassIfExists("android.webkit.WebViewFactory", loader);
        if (factory != null) {
            try { XposedBridge.hookAllMethods(factory, "getProvider", runtimeSdkHook()); }
            catch (Throwable unavailable) { }
        }
        Class<?> settings = XposedHelpers.findClassIfExists("android.webkit.WebSettings", loader);
        if (settings != null) {
            try { XposedBridge.hookAllMethods(settings, "getDefaultUserAgent", runtimeSdkHook()); }
            catch (Throwable unavailable) { }
        }
        try {
            XposedHelpers.findAndHookMethod(Handler.class, "dispatchMessage", Message.class, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!runtimeSdkGuardNeeded) return;
                    try {
                        Message message = (Message) param.args[0];
                        if (message == null) return;
                        Object callback = null;
                        try { callback = XposedHelpers.getObjectField(param.thisObject, "mCallback"); }
                        catch (Throwable ignored) { }
                        if (webViewRuntime(message.getCallback()) || webViewRuntime(param.thisObject)
                            || webViewRuntime(callback)) {
                            param.setObjectExtra("smd.runtimeSdk", BuildHooks.useRuntimeSdk());
                        }
                    } catch (Throwable ignored) {
                    }
                }
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    Object lease = param.getObjectExtra("smd.runtimeSdk");
                    if (lease instanceof RuntimeSdkScope.Lease) ((RuntimeSdkScope.Lease) lease).close();
                }
            });
        } catch (Throwable unavailable) {
        }
    }

    private static void hookRuntimeSdkReaders() {
        for (Method method : ClassLoader.class.getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (!method.getName().equals("loadClass") || types.length == 0 || types[0] != String.class) continue;
            try {
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) {
                        if (!runtimeSdkGuardNeeded) return;
                        String name = param.args[0] instanceof String ? (String) param.args[0] : null;
                        if (name != null && (runtimeInfoClass(name) || RuntimeInitializerPolicy.isLibraryClass(name))) {
                            param.setObjectExtra("smd.runtimeSdk", BuildHooks.useRuntimeSdk());
                        }
                    }
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        Object lease = param.getObjectExtra("smd.runtimeSdk");
                        if (lease == null) return;
                        try {
                            if (param.getResult() instanceof Class) {
                                Class<?> type = (Class<?>) param.getResult();
                                if (RuntimeInitializerPolicy.isLibraryClass(type.getName())) installNativeRuntimeInitializers(type);
                                else installRuntimeSdkReaders(type);
                            }
                        } finally { ((RuntimeSdkScope.Lease) lease).close(); }
                    }
                });
            } catch (Throwable unavailable) {
            }
        }
    }

    private static void hookDefaultUserAgent(XC_LoadPackage.LoadPackageParam lpparam) {
        Class<?> webSettingsClass = XposedHelpers.findClassIfExists(
            "android.webkit.WebSettings", lpparam.classLoader);
        if (webSettingsClass == null) {
            webSettingsClass = XposedHelpers.findClassIfExists("android.webkit.WebSettings", null);
        }
        if (webSettingsClass != null) {
            try {
                XposedHelpers.findAndHookMethod(webSettingsClass, "getDefaultUserAgent", Context.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                            String spoofedUA = ConfigManager.getWebViewUserAgent();
                            if (spoofedUA != null && !spoofedUA.trim().isEmpty()) {
                                param.setResult(spoofedUA);
                            }
                        }
                    });
            } catch (Throwable ignored) {
            }
        }
    }

    private static void hookWebSettings(XC_LoadPackage.LoadPackageParam lpparam) {
        // Don't hook WebSettings directly - it's abstract
        // Instead, hook the implementation class used by WebView
        // We hook it indirectly through WebView.getSettings()

        Class<?> webViewClass = XposedHelpers.findClassIfExists(
            "android.webkit.WebView", lpparam.classLoader);

        if (webViewClass == null) {
            return;
        }

        try {
            // Hook WebView.getSettings() to intercept and modify the returned WebSettings object
            XposedHelpers.findAndHookMethod(webViewClass, "getSettings",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                        Object settings = param.getResult();
                        if (settings != null) {
                            // Hook getUserAgentString() on the actual implementation class
                            Class<?> settingsClass = settings.getClass();

                            // Set spoofed UA once per WebSettings instance per UA value to avoid repeated IPC.
                            String spoofedUA = ConfigManager.getWebViewUserAgent();
                            if (spoofedUA != null && !spoofedUA.equals(APPLIED_USER_AGENTS.get(settings))) {
                                try {
                                    XposedHelpers.callMethod(settings, "setUserAgentString", spoofedUA);
                                    APPLIED_USER_AGENTS.put(settings, spoofedUA);
                                } catch (Exception e) {
                                    // Failed to set, that's okay
                                }
                            }

                            // getSettings() can run repeatedly; one callback per implementation
                            // prevents growing Xposed chains throughout the app's lifetime.
                            if (!USER_AGENT_CLASSES.add(settingsClass)) return;
                            try {
                                XposedHelpers.findAndHookMethod(settingsClass, "getUserAgentString",
                                    new XC_MethodHook() {
                                        @Override
                                        protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                                            String targetUA = ConfigManager.getWebViewUserAgent();
                                            if (targetUA != null && !targetUA.trim().isEmpty()) {
                                                param.setResult(targetUA);
                                            }
                                        }
                                    });
                            } catch (Throwable ignored) {
                                USER_AGENT_CLASSES.remove(settingsClass);
                            }
                        }
                    }
                });
        } catch (Exception e) {
            XposedBridge.log(TAG + ": Failed to hook WebView.getSettings(): " + e.getMessage());
        }
    }

    private static void hookWebViewConstructor(XC_LoadPackage.LoadPackageParam lpparam) {
        Class<?> webViewClass = XposedHelpers.findClassIfExists(
            "android.webkit.WebView", lpparam.classLoader);

        if (webViewClass == null) {
            return;
        }

        XC_MethodHook constructorHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    String spoofedUA = ConfigManager.getWebViewUserAgent();
                    if (spoofedUA == null) {
                        return;
                    }
                    Object settings = XposedHelpers.callMethod(param.thisObject, "getSettings");
                    if (settings != null && !spoofedUA.equals(APPLIED_USER_AGENTS.get(settings))) {
                        XposedHelpers.callMethod(settings, "setUserAgentString", spoofedUA);
                        APPLIED_USER_AGENTS.put(settings, spoofedUA);
                    }
                } catch (Exception ignored) {
                }
            }
        };

        try {
            XposedHelpers.findAndHookConstructor(webViewClass, Context.class, constructorHook);
        } catch (Exception e) {
            XposedBridge.log(TAG + ": Failed to hook WebView constructor: " + e.getMessage());
        }
        try {
            XposedHelpers.findAndHookConstructor(webViewClass, Context.class, android.util.AttributeSet.class, constructorHook);
        } catch (Exception e) {
            XposedBridge.log(TAG + ": Failed to hook WebView(Context, AttributeSet) constructor: " + e.getMessage());
        }
        try {
            XposedHelpers.findAndHookConstructor(webViewClass, Context.class, android.util.AttributeSet.class, int.class, constructorHook);
        } catch (Exception e) {
            XposedBridge.log(TAG + ": Failed to hook WebView(Context, AttributeSet, int) constructor: " + e.getMessage());
        }
        try {
            XposedHelpers.findAndHookConstructor(webViewClass, Context.class, android.util.AttributeSet.class, int.class, int.class, constructorHook);
        } catch (Throwable ignored) {
        }
    }
}
