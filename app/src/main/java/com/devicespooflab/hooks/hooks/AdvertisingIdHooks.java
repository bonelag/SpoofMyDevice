package com.devicespooflab.hooks.hooks;

import com.devicespooflab.hooks.utils.ConfigManager;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hooks Google Advertising ID (GAID) at constructor, Info getter, and internal GMS Binder proxy levels.
 */
public class AdvertisingIdHooks {

    private static final Set<Class<?>> HOOKED_INFO_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> HOOKED_SERVICE_CLASSES = ConcurrentHashMap.newKeySet();

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        hookInfoClass(XposedHelpers.findClassIfExists(
            "com.google.android.gms.ads.identifier.AdvertisingIdClient$Info",
            lpparam.classLoader
        ));
        hookInfoClass(XposedHelpers.findClassIfExists(
            "com.google.android.gms.common.api.internal.zzx",
            lpparam.classLoader
        ));
        hookBinderProxy(XposedHelpers.findClassIfExists(
            "com.google.android.gms.ads.identifier.internal.IAdvertisingIdService$Stub$Proxy",
            lpparam.classLoader
        ));
        for (String candidate : new String[]{
            "com.google.android.gms.internal.ads_identifier.zzd",
            "com.google.android.gms.internal.ads_identifier.zze",
            "com.google.android.gms.internal.ads_identifier.zzf"
        }) {
            hookBinderProxy(XposedHelpers.findClassIfExists(candidate, lpparam.classLoader));
        }

        Class<?> advertisingIdClientClass = XposedHelpers.findClassIfExists(
            "com.google.android.gms.ads.identifier.AdvertisingIdClient",
            lpparam.classLoader
        );
        if (advertisingIdClientClass != null) {
            try {
                XposedHelpers.findAndHookMethod(advertisingIdClientClass,
                    "getAdvertisingIdInfo",
                    android.content.Context.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object info = param.getResult();
                            if (info != null) {
                                hookInfoClass(info.getClass());
                            }
                        }
                    });
            } catch (Throwable ignored) {
            }
        }
    }

    private static void hookInfoClass(Class<?> infoClass) {
        if (infoClass == null || !HOOKED_INFO_CLASSES.add(infoClass)) {
            return;
        }
        // Intercept constructor (String, boolean) so inlined/direct field reads also see spoofed GAID.
        try {
            for (Constructor<?> constructor : infoClass.getDeclaredConstructors()) {
                Class<?>[] types = constructor.getParameterTypes();
                if (types.length == 2 && types[0] == String.class && types[1] == boolean.class) {
                    XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            String spoofedValue = ConfigManager.getGAID();
                            if (spoofedValue != null) {
                                param.args[0] = spoofedValue;
                                param.args[1] = Boolean.FALSE;
                            }
                        }
                    });
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            XposedHelpers.findAndHookMethod(infoClass, "getId",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        String spoofedValue = ConfigManager.getGAID();
                        if (spoofedValue != null) {
                            param.setResult(spoofedValue);
                        }
                    }
                });
        } catch (Throwable ignored) {
        }
        try {
            XposedHelpers.findAndHookMethod(infoClass, "isLimitAdTrackingEnabled",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (ConfigManager.getGAID() != null) {
                            param.setResult(false);
                        }
                    }
                });
        } catch (Throwable ignored) {
        }
    }

    private static void hookBinderProxy(Class<?> proxyClass) {
        if (proxyClass == null || proxyClass.isInterface() || !HOOKED_SERVICE_CLASSES.add(proxyClass)) {
            return;
        }
        try {
            for (Method method : proxyClass.getDeclaredMethods()) {
                Class<?>[] params = method.getParameterTypes();
                if (params.length == 0 && method.getReturnType() == String.class) {
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            String spoofedValue = ConfigManager.getGAID();
                            if (spoofedValue != null) {
                                param.setResult(spoofedValue);
                            }
                        }
                    });
                } else if (params.length == 1 && params[0] == boolean.class && method.getReturnType() == boolean.class) {
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (ConfigManager.getGAID() != null) {
                                param.setResult(false);
                            }
                        }
                    });
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
