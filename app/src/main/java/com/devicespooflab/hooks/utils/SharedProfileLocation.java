package com.devicespooflab.hooks.utils;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** LSPosed's module-owned shared directory, resolved without hardcoded obfuscated package names. */
public final class SharedProfileLocation {
    private static volatile File directory;
    private static volatile boolean startupResolved;
    private SharedProfileLocation() { }

    public static void use(File sharedDirectory) {
        directory = sharedDirectory;
        startupResolved = sharedDirectory != null;
    }

    /** Startup-safe resolver accepting the runtime-remapped XSharedPreferences class. */
    public static File directoryForStartup(Class<?> preferencesType) {
        File cached = directory;
        if (cached != null || startupResolved) return cached;
        File resolved = resolveFrameworkDirectory(preferencesType);
        if (resolved == null) {
            resolved = resolveViaConstructor(preferencesType);
        }
        if (resolved != null) directory = resolved;
        startupResolved = true;
        return resolved;
    }

    public static File directoryForStartup() {
        return directoryForStartup(null);
    }

    /** Background worker / companion resolver. */
    public static File directory(Class<?> preferencesType) {
        File cached = directory;
        if (cached != null) return cached;
        File resolved = resolveFrameworkDirectory(preferencesType);
        if (resolved == null) {
            resolved = resolveViaConstructor(preferencesType);
        }
        if (resolved != null) {
            directory = resolved;
            startupResolved = true;
        }
        return resolved;
    }

    public static File directory() {
        return directory(null);
    }

    private static Class<?> loadPreferencesType(Class<?> supplied) {
        if (supplied != null) return supplied;
        try {
            return Class.forName("de.robv.android.xposed.XSharedPreferences",
                false, SharedProfileLocation.class.getClassLoader());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static File resolveFrameworkDirectory(Class<?> suppliedType) {
        Class<?> preferencesType = loadPreferencesType(suppliedType);
        if (preferencesType == null) return null;
        try {
            Method resolver = findStaticFileResolver(preferencesType);
            if (resolver == null) return null;
            resolver.setAccessible(true);
            Object result = resolver.invoke(null, "com.spoofmydevice", "app_profiles");
            if (result instanceof File) {
                return ((File) result).getParentFile();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Method findStaticFileResolver(Class<?> preferencesType) {
        try {
            return preferencesType.getDeclaredMethod("resolvePreferenceFile", String.class, String.class);
        } catch (NoSuchMethodException ignored) {
        }
        for (Method method : preferencesType.getDeclaredMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) || method.getReturnType() != File.class) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length == 2 && params[0] == String.class && params[1] == String.class) {
                return method;
            }
        }
        return null;
    }

    private static File resolveViaConstructor(Class<?> suppliedType) {
        Class<?> preferencesType = loadPreferencesType(suppliedType);
        if (preferencesType == null) return null;
        try {
            Object preferences = preferencesType.getConstructor(String.class, String.class)
                .newInstance("com.spoofmydevice", "app_profiles");
            Object file = preferencesType.getMethod("getFile").invoke(preferences);
            return file instanceof File ? ((File) file).getParentFile() : null;
        } catch (Throwable unavailable) {
            return null;
        }
    }
}
