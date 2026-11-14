package com.devicespooflab.hooks.utils;

import java.io.File;
import java.lang.reflect.Method;

/** LSPosed's module-owned shared directory, resolved without reading/waiting on preference values. */
public final class SharedProfileLocation {
    private static volatile File directory;
    private SharedProfileLocation() { }
    public static void use(File sharedDirectory) { directory = sharedDirectory; }

    public static File directory() {
        File cached = directory;
        if (cached != null) return cached;
        try {
            Class<?> preferencesType = Class.forName("de.robv.android.xposed.XSharedPreferences",
                false, SharedProfileLocation.class.getClassLoader());
            Method resolver = preferencesType.getDeclaredMethod("resolvePreferenceFile", String.class, String.class);
            resolver.setAccessible(true);
            File preferences = (File) resolver.invoke(null, "com.spoofmydevice", "app_profiles");
            directory = preferences.getParentFile();
            return directory;
        } catch (Throwable ignored) {
            try {
                Class<?> preferencesType = Class.forName("de.robv.android.xposed.XSharedPreferences",
                    false, SharedProfileLocation.class.getClassLoader());
                Object preferences = preferencesType.getConstructor(String.class, String.class)
                    .newInstance("com.spoofmydevice", "app_profiles");
                directory = ((File) preferencesType.getMethod("getFile").invoke(preferences)).getParentFile();
                return directory;
            } catch (Throwable unavailable) { return null; }
        }
    }
}
