package com.devicespooflab.hooks.utils;

import java.io.File;

/** Independent ShadowHook or PairIP integrity runtimes must not collide with native libc/linker hooks. */
public final class NativeRuntimeConflictPolicy {
    private static final String[] CONFLICT_CLASSES = {
        "com.bytedance.shadowhook.ShadowHook",
        "com.pairip.VMRunner",
        "com.pairip.application.Application"
    };
    private static final String[] CONFLICT_LIBS = {
        "libshadowhook.so",
        "libpairipcore.so"
    };

    private NativeRuntimeConflictPolicy() { }

    public static boolean hasHostShadowHook(ClassLoader hostLoader, ClassLoader moduleLoader) {
        return hasHostShadowHook(hostLoader, moduleLoader, null);
    }

    public static boolean hasHostShadowHook(ClassLoader hostLoader, ClassLoader moduleLoader, String nativeLibraryDir) {
        if (nativeLibraryDir != null && !nativeLibraryDir.isEmpty()) {
            for (String library : CONFLICT_LIBS) {
                try {
                    if (new File(nativeLibraryDir, library).isFile()) return true;
                } catch (Throwable ignored) {
                }
            }
        }
        if (hostLoader == null || hostLoader == moduleLoader) return false;
        for (String className : CONFLICT_CLASSES) {
            try {
                // Resolve metadata only: probing must not initialize the host's native engine.
                Class<?> runtime = Class.forName(className, false, hostLoader);
                if (runtime.getClassLoader() != moduleLoader) return true;
            } catch (ClassNotFoundException ignored) {
            } catch (LinkageError incompleteHostRuntime) {
                // A host-owned runtime with unresolved dependencies is not safe to interpose on.
                return true;
            }
        }
        return false;
    }
}
