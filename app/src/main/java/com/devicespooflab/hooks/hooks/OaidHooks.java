package com.devicespooflab.hooks.hooks;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.database.CursorWrapper;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;

import com.devicespooflab.hooks.utils.ConfigManager;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hooks OEM and MSA Open Anonymous Device Identifier (OAID) providers:
 * - Vivo IdProvider ContentProvider (content://com.vivo.vms.IdProvider/IdentifierId/OAID)
 * - MSA / com.bun.miitmdid IdSupplier & MdidSdkHelper
 * - Huawei HMS AdvertisingIdClient$Info
 * - Xiaomi IdProviderImpl
 * - Samsung IDeviceIdService
 * - OPPO / OnePlus / Realme HeyTap OpenID
 */
public final class OaidHooks {

    private static final String VIVO_ID_AUTHORITY = "com.vivo.vms.IdProvider";
    private static final Set<Class<?>> HOOKED_SUPPLIER_CLASSES = ConcurrentHashMap.newKeySet();

    private OaidHooks() { }

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader loader = lpparam.classLoader;
        hookVivoIdProvider(loader);
        hookHuaweiHms(loader);
        hookXiaomiIdProvider(loader);
        hookSamsungDeviceIdService(loader);
        hookHeyTapOpenId(loader);
        hookMsaSdk(loader);
    }

    private static void hookVivoIdProvider(ClassLoader loader) {
        Class<?> resolverClass = XposedHelpers.findClassIfExists("android.content.ContentResolver", loader);
        if (resolverClass == null) {
            resolverClass = ContentResolver.class;
        }
        XC_MethodHook queryHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object first = param.args.length > 0 ? param.args[0] : null;
                if (!(first instanceof Uri)) {
                    return;
                }
                Uri uri = (Uri) first;
                if (!VIVO_ID_AUTHORITY.equals(uri.getAuthority())) {
                    return;
                }
                String path = uri.getPath();
                if (path == null || !path.contains("OAID")) {
                    return;
                }
                Object result = param.getResult();
                if (!(result instanceof Cursor) || result instanceof OaidCursor) {
                    return;
                }
                String spoofed = ConfigManager.getOAID();
                if (spoofed != null) {
                    param.setResult(new OaidCursor((Cursor) result, spoofed));
                }
            }
        };
        try {
            XposedHelpers.findAndHookMethod(resolverClass, "query",
                Uri.class, String[].class, Bundle.class, CancellationSignal.class, queryHook);
        } catch (Throwable ignored) { }
        try {
            XposedHelpers.findAndHookMethod(resolverClass, "query",
                Uri.class, String[].class, String.class, String[].class, String.class, CancellationSignal.class, queryHook);
        } catch (Throwable ignored) { }
    }

    private static void hookHuaweiHms(ClassLoader loader) {
        Class<?> infoClass = XposedHelpers.findClassIfExists(
            "com.huawei.hms.ads.identifier.AdvertisingIdClient$Info", loader);
        if (infoClass == null) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(infoClass, "getId", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    String spoofed = ConfigManager.getOAID();
                    if (spoofed != null) {
                        param.setResult(spoofed);
                    }
                }
            });
        } catch (Throwable ignored) { }
        try {
            XposedHelpers.findAndHookMethod(infoClass, "isLimitAdTrackingEnabled", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (ConfigManager.getOAID() != null) {
                        param.setResult(false);
                    }
                }
            });
        } catch (Throwable ignored) { }
    }

    private static void hookXiaomiIdProvider(ClassLoader loader) {
        Class<?> provider = XposedHelpers.findClassIfExists("com.android.id.impl.IdProviderImpl", loader);
        if (provider == null) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(provider, "getOAID", Context.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    String spoofed = ConfigManager.getOAID();
                    if (spoofed != null) {
                        param.setResult(spoofed);
                    }
                }
            });
        } catch (Throwable ignored) { }
    }

    private static void hookSamsungDeviceIdService(ClassLoader loader) {
        Class<?> proxy = XposedHelpers.findClassIfExists(
            "com.samsung.android.deviceidservice.IDeviceIdService$Stub$Proxy", loader);
        if (proxy == null) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(proxy, "getOAID", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    String spoofed = ConfigManager.getOAID();
                    if (spoofed != null) {
                        param.setResult(spoofed);
                    }
                }
            });
        } catch (Throwable ignored) { }
    }

    private static void hookHeyTapOpenId(ClassLoader loader) {
        Class<?> proxy = XposedHelpers.findClassIfExists(
            "com.heytap.openid.IOpenID$Stub$Proxy", loader);
        if (proxy == null) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(proxy, "getSerID", String.class, String.class, String.class,
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object signType = param.args[2];
                        if ("OUID".equals(signType)) {
                            String spoofed = ConfigManager.getOAID();
                            if (spoofed != null) {
                                param.setResult(spoofed);
                            }
                        }
                    }
                });
        } catch (Throwable ignored) { }
    }

    private static void hookMsaSdk(ClassLoader loader) {
        Class<?> helper = XposedHelpers.findClassIfExists("com.bun.miitmdid.core.MdidSdkHelper", loader);
        if (helper == null) {
            return;
        }
        for (Method method : helper.getDeclaredMethods()) {
            if (!"InitSdk".equals(method.getName())) {
                continue;
            }
            try {
                de.robv.android.xposed.XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args == null) {
                            return;
                        }
                        for (Object arg : param.args) {
                            if (arg == null) {
                                continue;
                            }
                            hookMsaListener(arg.getClass());
                        }
                    }
                });
            } catch (Throwable ignored) { }
        }
    }

    private static void hookMsaListener(Class<?> listenerClass) {
        if (listenerClass == null || !HOOKED_SUPPLIER_CLASSES.add(listenerClass)) {
            return;
        }
        for (Method method : listenerClass.getDeclaredMethods()) {
            if (!"OnSupport".equals(method.getName()) && !"onSupport".equals(method.getName())) {
                continue;
            }
            try {
                de.robv.android.xposed.XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args == null) {
                            return;
                        }
                        for (Object arg : param.args) {
                            if (arg != null && !(arg instanceof Boolean)) {
                                hookOaidGetter(arg.getClass());
                            }
                        }
                    }
                });
            } catch (Throwable ignored) { }
        }
    }

    private static void hookOaidGetter(Class<?> supplierClass) {
        if (supplierClass == null || !HOOKED_SUPPLIER_CLASSES.add(supplierClass)) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(supplierClass, "getOAID", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    String spoofed = ConfigManager.getOAID();
                    if (spoofed != null) {
                        param.setResult(spoofed);
                    }
                }
            });
        } catch (Throwable ignored) { }
    }

    private static final class OaidCursor extends CursorWrapper {
        private final String spoofedOaid;

        private OaidCursor(Cursor cursor, String spoofedOaid) {
            super(cursor);
            this.spoofedOaid = spoofedOaid;
        }

        @Override
        public String getString(int columnIndex) {
            int valueCol = getColumnIndex("value");
            if (columnIndex == valueCol || (valueCol < 0 && columnIndex == 0)) {
                return spoofedOaid;
            }
            return super.getString(columnIndex);
        }
    }
}
