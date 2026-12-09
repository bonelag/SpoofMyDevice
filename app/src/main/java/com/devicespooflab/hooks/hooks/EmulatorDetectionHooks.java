package com.devicespooflab.hooks.hooks;

import com.devicespooflab.hooks.utils.ConfigManager;
import com.devicespooflab.hooks.utils.SpoofValueUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hooks to hide emulator-specific files and artifacts.
 *
 * This is a DEFENSIVE hook - it only hides emulator files that don't exist
 * on real devices. Safe to use on real rooted devices.
 *
 * Property-based detection (ro.kernel.qemu, ro.boot.qemu) is handled by
 * SystemPropertiesHooks.
 */
public class EmulatorDetectionHooks {

    private static final String TAG = "DeviceSpoofLab-Emulator";

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            hookFileExists();
            hookFileListFiles();
        } catch (Exception e) {
            XposedBridge.log(TAG + ": Failed to hook emulator detection: " + e.getMessage());
        }
    }

    /**
     * Hook File.exists() to return false for emulator-specific files.
     * Fast-exits with zero allocations whenever the file does not exist or no profile is assigned.
     */
    private static void hookFileExists() {
        try {
            XposedHelpers.findAndHookMethod(File.class, "exists",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!Boolean.TRUE.equals(param.getResult()) || !ConfigManager.hasAssignedProfile()) {
                            return;
                        }
                        File file = (File) param.thisObject;
                        if (SpoofValueUtils.isEmulatorPath(file.getPath())) {
                            param.setResult(false);
                        }
                    }
                });
        } catch (Exception e) {
            XposedBridge.log(TAG + ": Failed to hook File.exists(): " + e.getMessage());
        }
    }

    /**
     * Hook File.listFiles() to filter out emulator files from directory listings.
     * Allocates no intermediate list or array when no emulator entry is present.
     */
    private static void hookFileListFiles() {
        XC_MethodHook listHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!ConfigManager.hasAssignedProfile()) {
                    return;
                }
                File[] files = (File[]) param.getResult();
                if (files == null || files.length == 0) {
                    return;
                }
                File[] filtered = filterEmulatorFiles(files);
                if (filtered != files) {
                    param.setResult(filtered);
                }
            }
        };

        try {
            XposedHelpers.findAndHookMethod(File.class, "listFiles", listHook);
            XposedHelpers.findAndHookMethod(File.class, "listFiles", java.io.FileFilter.class, listHook);
            XposedHelpers.findAndHookMethod(File.class, "listFiles", java.io.FilenameFilter.class, listHook);
        } catch (Exception e) {
            XposedBridge.log(TAG + ": Failed to hook File.listFiles(): " + e.getMessage());
        }
    }

    private static File[] filterEmulatorFiles(File[] files) {
        List<File> filtered = null;
        for (int index = 0; index < files.length; index++) {
            File file = files[index];
            if (file != null && SpoofValueUtils.isEmulatorPath(file.getPath())) {
                if (filtered == null) {
                    filtered = new ArrayList<>(files.length - 1);
                    for (int prior = 0; prior < index; prior++) {
                        filtered.add(files[prior]);
                    }
                }
            } else if (filtered != null) {
                filtered.add(file);
            }
        }
        return filtered == null ? files : filtered.toArray(new File[0]);
    }
}
