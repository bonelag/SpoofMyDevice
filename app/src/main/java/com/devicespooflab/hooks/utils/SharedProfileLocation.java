package com.devicespooflab.hooks.utils;

import java.io.File;
import java.lang.reflect.Method;

/** LSPosed's module-owned shared directory, resolved without reading/waiting on preference values. */
public final class SharedProfileLocation {
    private static volatile File directory;
    private static volatile boolean startupResolved;
    private SharedProfileLocation() { }
    public static void use(File sharedDirectory) {
        directory = sharedDirectory;
        startupResolved = sharedDirectory != null;
    }

    /** Startup-safe resolver: never constructs XSharedPreferences (which parses XML synchronously). */
    public static File directoryForStartup() {
        File cached = directory;
        if (cached != null || startupResolved) return cached;
        File resolved = resolveFrameworkDirectory();
        if (resolved != null) directory = resolved;
        startupResolved = true;
        return resolved;
    }

    /** Background worker resolver: may also fall back to the public XSharedPreferences constructor. */
    public static File directory() {
        File cached = directory;
        if (cached != null) return cached;
        File resolved = resolveFrameworkDirectory();
        if (resolved != null) {
            directory = resolved;
            startupResolved = true;
            return resolved;
        }
        try {
            Class<?> preferencesType = Class.forName("de.robv.android.xposed.XSharedPreferences",
                false, SharedProfileLocation.class.getClassLoader());
            Object preferences = preferencesType.getConstructor(String.class, String.class)
                .newInstance("com.spoofmydevice", "app_profiles");
            directory = ((File) preferencesType.getMethod("getFile").invoke(preferences)).getParentFile();
            startupResolved = true;
            return directory;
        } catch (Throwable unavailable) { return null; }
    }

    private static File resolveFrameworkDirectory() {
        try {
            Class<?> preferencesType = Class.forName("de.robv.android.xposed.XSharedPreferences",
                false, SharedProfileLocation.class.getClassLoader());
            Method resolver = preferencesType.getDeclaredMethod("resolvePreferenceFile", String.class, String.class);
            resolver.setAccessible(true);
            File preferences = (File) resolver.invoke(null, "com.spoofmydevice", "app_profiles");
            return preferences == null ? null : preferences.getParentFile();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
