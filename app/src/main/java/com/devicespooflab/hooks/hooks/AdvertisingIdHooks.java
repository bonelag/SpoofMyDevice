package com.devicespooflab.hooks.hooks;

import com.devicespooflab.hooks.utils.ConfigManager;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hooks Google Advertising ID (GAID) to return spoofed value.
 */
public class AdvertisingIdHooks {

    private static final Set<Class<?>> HOOKED_INFO_CLASSES = ConcurrentHashMap.newKeySet();

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        hookInfoClass(XposedHelpers.findClassIfExists(
            "com.google.android.gms.ads.identifier.AdvertisingIdClient$Info",
            lpparam.classLoader
        ));
        hookInfoClass(XposedHelpers.findClassIfExists(
            "com.google.android.gms.common.api.internal.zzx",
            lpparam.classLoader
        ));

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
            } catch (NoSuchMethodError ignored) {
            }
        }
    }

    private static void hookInfoClass(Class<?> infoClass) {
        if (infoClass == null || !HOOKED_INFO_CLASSES.add(infoClass)) {
            return;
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
            HOOKED_INFO_CLASSES.remove(infoClass);
        }
    }
}
