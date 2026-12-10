package com.devicespooflab.hooks.hooks;

import com.devicespooflab.hooks.utils.ConfigManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hooks MediaDrm to spoof Widevine deviceUniqueId and provisioningUniqueId.
 * Native AMediaDrm_getPropertyByteArray is hooked in libsmdidentity.so.
 */
public class MediaDrmHooks {

    private static final String DEVICE_UNIQUE_ID = "deviceUniqueId";
    private static final String PROVISIONING_UNIQUE_ID = "provisioningUniqueId";

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        Class<?> mediaDrmClass = XposedHelpers.findClassIfExists(
            "android.media.MediaDrm",
            lpparam.classLoader
        );

        if (mediaDrmClass == null) {
            return;
        }

        try {
            XposedHelpers.findAndHookMethod(mediaDrmClass, "getPropertyByteArray",
                String.class,
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        String propertyName = (String) param.args[0];
                        if (DEVICE_UNIQUE_ID.equals(propertyName)) {
                            byte[] spoofedValue = ConfigManager.getMediaDrmId();
                            if (spoofedValue != null) {
                                param.setResult(spoofedValue);
                            }
                        } else if (PROVISIONING_UNIQUE_ID.equals(propertyName)) {
                            byte[] base = ConfigManager.getMediaDrmId();
                            if (base != null) {
                                param.setResult(deriveProvisioningId(base));
                            }
                        }
                    }
                });
        } catch (Throwable ignored) {
        }
    }

    private static byte[] deriveProvisioningId(byte[] base) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(base);
            digest.update(":provisioning".getBytes(StandardCharsets.UTF_8));
            return digest.digest();
        } catch (Throwable ignored) {
            return base.clone();
        }
    }
}
