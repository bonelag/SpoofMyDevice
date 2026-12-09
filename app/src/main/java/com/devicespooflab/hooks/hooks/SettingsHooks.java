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
    private static final String GSF_AUTHORITY = "com.google.android.gsf.gservices";

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        hookSettingsSecure(lpparam.classLoader);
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
                }
            }
        };

        try {
            XposedHelpers.findAndHookMethod(settingsSecure, "getString",
                ContentResolver.class, String.class, secureHook);
        } catch (NoSuchMethodError ignored) {
        }

        try {
            XposedHelpers.findAndHookMethod(settingsSecure, "getString",
                ContentResolver.class, String.class, String.class, secureHook);
        } catch (NoSuchMethodError ignored) {
        }

        try {
            XposedHelpers.findAndHookMethod(settingsSecure, "getStringForUser",
                ContentResolver.class, String.class, int.class, secureHook);
        } catch (NoSuchMethodError ignored) {
        }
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
