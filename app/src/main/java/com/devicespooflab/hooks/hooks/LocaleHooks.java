package com.devicespooflab.hooks.hooks;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.LocaleList;

import com.devicespooflab.hooks.utils.ConfigManager;

import java.time.ZoneId;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class LocaleHooks {
    private static final ThreadLocal<Boolean> UPDATING_RESOURCES = new ThreadLocal<>();
    private static final AtomicBoolean RESOURCE_FAILURE_LOGGED = new AtomicBoolean();
    private static volatile Locale cachedListLocale;
    private static volatile LocaleList cachedLocaleList;
    private static volatile String cachedTimeZoneId;
    private static volatile TimeZone cachedTimeZone;
    private static volatile String cachedZoneIdText;
    private static volatile ZoneId cachedZoneId;

    private LocaleHooks() {
    }

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam, Context startupContext) {
        hookLocaleDefaults();
        hookTimeZoneDefaults();
        if (ConfigManager.getProfileLocale() != null) {
            hookResourceAccess(lpparam);
            applyContextLocale(startupContext, lpparam.packageName);
        }
    }

    private static void hookLocaleDefaults() {
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Locale locale = ConfigManager.getProfileLocale();
                if (locale != null) {
                    param.setResult(locale);
                }
            }
        };

        try {
            XposedHelpers.findAndHookMethod(Locale.class, "getDefault", hook);
        } catch (Throwable ignored) {
        }

        try {
            XposedHelpers.findAndHookMethod(Locale.class, "getDefault", Locale.Category.class, hook);
        } catch (Throwable ignored) {
        }

        XC_MethodHook listHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Locale locale = ConfigManager.getProfileLocale();
                if (locale != null) {
                    LocaleList list = cachedLocaleList;
                    if (list == null || !locale.equals(cachedListLocale)) {
                        list = new LocaleList(locale);
                        cachedListLocale = locale;
                        cachedLocaleList = list;
                    }
                    param.setResult(list);
                }
            }
        };
        for (String method : new String[]{"getDefault", "getAdjustedDefault"}) {
            try {
                XposedHelpers.findAndHookMethod(LocaleList.class, method, listHook);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void hookResourceAccess(XC_LoadPackage.LoadPackageParam lpparam) {
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Context context = (Context) param.thisObject;
                    if (context == null) return;
                    if (context instanceof ContextWrapper && ((ContextWrapper) context).getBaseContext() == null) return;
                    if (param.getResult() instanceof Resources && lpparam.packageName.equals(context.getPackageName())) {
                        applyResourcesLocale((Resources) param.getResult());
                    }
                } catch (Throwable error) {
                    logResourceFailure(error);
                }
            }
        };
        for (String type : new String[]{"android.app.ContextImpl", "android.view.ContextThemeWrapper"}) {
            try {
                XposedHelpers.findAndHookMethod(type, lpparam.classLoader, "getResources", hook);
            } catch (Throwable error) {
                XposedBridge.log("SpoofMyDevice: Resource locale hook unavailable for " + type + ": " + error);
            }
        }
    }

    private static void applyContextLocale(Context context, String packageName) {
        if (context == null) return;
        try {
            if (!packageName.equals(context.getPackageName())) return;
            applyResourcesLocale(context.getResources());
        } catch (Throwable error) {
            logResourceFailure(error);
        }
    }

    @SuppressWarnings("deprecation")
    private static void applyResourcesLocale(Resources resources) {
        if (resources == null) return;
        Locale locale = ConfigManager.getProfileLocale();
        if (locale == null) return;
        Configuration current;
        try {
            current = resources.getConfiguration();
            LocaleList locales = current.getLocales();
            if (locales.size() == 1 && locale.equals(locales.get(0))) return;
        } catch (Throwable error) {
            logResourceFailure(error);
            return;
        }
        if (Boolean.TRUE.equals(UPDATING_RESOURCES.get())) return;

        UPDATING_RESOURCES.set(true);
        try {
            Configuration localized = new Configuration(current);
            localized.setLocale(locale);
            // Update resource selection as well as the locale reported by configuration getters.
            resources.updateConfiguration(localized, null);
        } catch (Throwable error) {
            logResourceFailure(error);
        } finally {
            UPDATING_RESOURCES.remove();
        }
    }

    private static void logResourceFailure(Throwable error) {
        if (RESOURCE_FAILURE_LOGGED.compareAndSet(false, true)) {
            XposedBridge.log("SpoofMyDevice: App resource locale update failed: " + error);
        }
    }

    private static void hookTimeZoneDefaults() {
        try {
            XposedHelpers.findAndHookMethod(TimeZone.class, "getDefault",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        String timezone = ConfigManager.getTimezone();
                        if (timezone != null) {
                            TimeZone template = cachedTimeZone;
                            if (template == null || !timezone.equals(cachedTimeZoneId)) {
                                template = TimeZone.getTimeZone(timezone);
                                cachedTimeZoneId = timezone;
                                cachedTimeZone = template;
                            }
                            param.setResult(template.clone());
                        }
                    }
                });
        } catch (Throwable ignored) {
        }

        try {
            XposedHelpers.findAndHookMethod(ZoneId.class, "systemDefault",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        String timezone = ConfigManager.getTimezone();
                        if (timezone == null) {
                            return;
                        }
                        try {
                            ZoneId zone = cachedZoneId;
                            if (zone == null || !timezone.equals(cachedZoneIdText)) {
                                zone = ZoneId.of(timezone);
                                cachedZoneIdText = timezone;
                                cachedZoneId = zone;
                            }
                            param.setResult(zone);
                        } catch (Throwable ignored) {
                        }
                    }
                });
        } catch (Throwable ignored) {
        }
    }
}
