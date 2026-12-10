package com.devicespooflab.hooks.hooks;

import android.content.ContentResolver;
import android.database.Cursor;
import android.database.CursorWrapper;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;

import com.devicespooflab.hooks.utils.ConfigManager;
import com.devicespooflab.hooks.utils.SpoofValueUtils;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hooks Settings.Secure and the GSF gservices ContentProvider to spoof Android ID and GSF ID.
 *
 * ContentResolver.query hooks use a strict authority fast-path so unrelated providers are untouched.
 */
public class SettingsHooks {

    private static final String ANDROID_ID = "android_id";
    private static final String GSF_ID = "gsf_id";
    private static final String DEVICE_NAME = "device_name";
    private static final String BLUETOOTH_NAME = "bluetooth_name";
    private static final String BLUETOOTH_ADDRESS = "bluetooth_address";
    private static final String BOOT_COUNT = "boot_count";
    private static final String GSF_AUTHORITY = "com.google.android.gsf.gservices";

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        hookSettingsSecure(lpparam.classLoader);
        hookSettingsGlobal(lpparam.classLoader);
        hookSettingsSystem(lpparam.classLoader);
        hookGservicesProvider(lpparam.classLoader);
    }

    private static void hookSettingsSecure(ClassLoader classLoader) {
        Class<?> settingsSecure = XposedHelpers.findClassIfExists(
            "android.provider.Settings$Secure",
            classLoader
        );
        if (settingsSecure == null) {
            return;
        }

        XC_MethodHook secureHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                String name = (String) param.args[1];
                if (name == null) {
                    return;
                }
                if (ANDROID_ID.equals(name)) {
                    String spoofedValue = ConfigManager.getAndroidId();
                    if (spoofedValue != null) {
                        param.setResult(spoofedValue);
                    }
                    return;
                }
                if (GSF_ID.equals(name) || name.contains("gsf")) {
                    String spoofedValue = ConfigManager.getGSFId();
                    if (spoofedValue != null) {
                        param.setResult(spoofedValue);
                    }
                    return;
                }
                if (BLUETOOTH_NAME.equals(name) || DEVICE_NAME.equals(name)) {
                    String deviceName = ConfigManager.getDeviceName();
                    if (deviceName != null) {
                        param.setResult(deviceName);
                    }
                    return;
                }
                if (BLUETOOTH_ADDRESS.equals(name)) {
                    String btMac = ConfigManager.getBluetoothMac();
                    if (btMac != null) {
                        param.setResult(btMac);
                    }
                }
            }
        };

        hookStringGetters(settingsSecure, secureHook);
    }

    private static void hookSettingsGlobal(ClassLoader classLoader) {
        Class<?> settingsGlobal = XposedHelpers.findClassIfExists(
            "android.provider.Settings$Global",
            classLoader
        );
        if (settingsGlobal == null) {
            return;
        }

        XC_MethodHook globalStringHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                String name = (String) param.args[1];
                if (name == null) {
                    return;
                }
                if (DEVICE_NAME.equals(name) || BLUETOOTH_NAME.equals(name)) {
                    String deviceName = ConfigManager.getDeviceName();
                    if (deviceName != null) {
                        param.setResult(deviceName);
                    }
                    return;
                }
                if (BOOT_COUNT.equals(name)) {
                    int bootCount = ConfigManager.getBootCount();
                    if (bootCount > 0) {
                        param.setResult(String.valueOf(bootCount));
                    }
                }
            }
        };
        hookStringGetters(settingsGlobal, globalStringHook);

        XC_MethodHook globalIntHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                String name = (String) param.args[1];
                if (BOOT_COUNT.equals(name)) {
                    int bootCount = ConfigManager.getBootCount();
                    if (bootCount > 0) {
                        param.setResult(bootCount);
                    }
                }
            }
        };
        try {
            XposedHelpers.findAndHookMethod(settingsGlobal, "getInt",
                ContentResolver.class, String.class, globalIntHook);
        } catch (Throwable ignored) { }
        try {
            XposedHelpers.findAndHookMethod(settingsGlobal, "getInt",
                ContentResolver.class, String.class, int.class, globalIntHook);
        } catch (Throwable ignored) { }
        try {
            XposedHelpers.findAndHookMethod(settingsGlobal, "getIntForUser",
                ContentResolver.class, String.class, int.class, globalIntHook);
        } catch (Throwable ignored) { }
        try {
            XposedHelpers.findAndHookMethod(settingsGlobal, "getIntForUser",
                ContentResolver.class, String.class, int.class, int.class, globalIntHook);
        } catch (Throwable ignored) { }
    }

    private static void hookSettingsSystem(ClassLoader classLoader) {
        Class<?> settingsSystem = XposedHelpers.findClassIfExists(
            "android.provider.Settings$System",
            classLoader
        );
        if (settingsSystem == null) {
            return;
        }
        XC_MethodHook systemStringHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                String name = (String) param.args[1];
                if (DEVICE_NAME.equals(name) || BLUETOOTH_NAME.equals(name)) {
                    String deviceName = ConfigManager.getDeviceName();
                    if (deviceName != null) {
                        param.setResult(deviceName);
                    }
                }
            }
        };
        hookStringGetters(settingsSystem, systemStringHook);
    }

    private static void hookStringGetters(Class<?> settingsClass, XC_MethodHook hook) {
        try {
            XposedHelpers.findAndHookMethod(settingsClass, "getString",
                ContentResolver.class, String.class, hook);
        } catch (Throwable ignored) { }
        try {
            XposedHelpers.findAndHookMethod(settingsClass, "getString",
                ContentResolver.class, String.class, String.class, hook);
        } catch (Throwable ignored) { }
        try {
            XposedHelpers.findAndHookMethod(settingsClass, "getStringForUser",
                ContentResolver.class, String.class, int.class, hook);
        } catch (Throwable ignored) { }
    }

    private static void hookGservicesProvider(ClassLoader classLoader) {
        Class<?> resolverClass = XposedHelpers.findClassIfExists("android.content.ContentResolver", classLoader);
        if (resolverClass == null) {
            resolverClass = ContentResolver.class;
        }

        XC_MethodHook queryHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object first = param.args.length > 0 ? param.args[0] : null;
                if (!(first instanceof Uri) || !GSF_AUTHORITY.equals(((Uri) first).getAuthority())) {
                    return;
                }
                Object result = param.getResult();
                if (!(result instanceof Cursor) || result instanceof GservicesCursor) {
                    return;
                }
                String gsfDecimal = SpoofValueUtils.formatGservicesGsfId(ConfigManager.getGSFId());
                if (gsfDecimal != null) {
                    param.setResult(new GservicesCursor((Cursor) result, gsfDecimal));
                }
            }
        };

        try {
            XposedHelpers.findAndHookMethod(resolverClass, "query",
                Uri.class, String[].class, Bundle.class, CancellationSignal.class, queryHook);
        } catch (NoSuchMethodError ignored) {
        }

        try {
            XposedHelpers.findAndHookMethod(resolverClass, "query",
                Uri.class, String[].class, String.class, String[].class, String.class, CancellationSignal.class, queryHook);
        } catch (NoSuchMethodError ignored) {
        }
    }

    private static final class GservicesCursor extends CursorWrapper {
        private final String spoofedGsfId;

        private GservicesCursor(Cursor cursor, String spoofedGsfId) {
            super(cursor);
            this.spoofedGsfId = spoofedGsfId;
        }

        private boolean isAndroidIdRow() {
            return getColumnCount() >= 2 && ANDROID_ID.equals(super.getString(0));
        }

        @Override
        public String getString(int columnIndex) {
            if (columnIndex == 1 && isAndroidIdRow()) {
                return spoofedGsfId;
            }
            return super.getString(columnIndex);
        }

        @Override
        public long getLong(int columnIndex) {
            if (columnIndex == 1 && isAndroidIdRow()) {
                try {
                    return Long.parseLong(spoofedGsfId);
                } catch (NumberFormatException ignored) {
                }
            }
            return super.getLong(columnIndex);
        }
    }
}
