package com.devicespooflab.hooks.utils;

import static org.junit.Assert.*;
import org.junit.Test;

public class IdentityPropertyPolicyTest {
    private StackTraceElement frame(String name) { return new StackTraceElement(name, "read", "Source.java", 1); }

    @Test public void frameworkDriverReadsPreservePhysicalValues() {
        assertTrue(IdentityPropertyPolicy.preservePlatformCaller("ro.hardware.egl", new StackTraceElement[]{
            frame("com.devicespooflab.hooks.hooks.SystemPropertiesHooks"), frame("android.os.SystemProperties"),
            frame("android.graphics.GraphicsEnvironment"), frame("com.example.App")}));
        assertTrue(IdentityPropertyPolicy.preservePlatformCaller("ro.product.cpu.abilist", new StackTraceElement[]{
            frame("android.os.SystemProperties"), frame("libcore.io.NativeLoader")}));
    }

    @Test public void reflectedAppReadsStillUseProfileValues() {
        assertFalse(IdentityPropertyPolicy.preservePlatformCaller("ro.board.platform", new StackTraceElement[]{
            frame("java.lang.Thread"), frame("de.robv.android.xposed.XposedBridge"), frame("android.os.SystemProperties"),
            frame("java.lang.reflect.Method"), frame("b1.S")}));
        assertFalse(IdentityPropertyPolicy.preservePlatformCaller("ro.hardware.vulkan", new StackTraceElement[]{
            frame("org.lsposed.lspd.NativeBridge"), frame("androidx.example.Reader")}));
        assertFalse(IdentityPropertyPolicy.preservePlatformCaller("ro.hardware.egl", new StackTraceElement[]{
            frame("android.os.SemSystemProperties"), frame("b1.S")}));
    }

    @Test public void ordinaryIdentityFieldsDoNotNeedCallerFiltering() {
        assertFalse(IdentityPropertyPolicy.preservePlatformCaller("ro.product.model", new StackTraceElement[]{
            frame("android.app.Application")}));
        assertFalse(IdentityPropertyPolicy.sensitive("sys.boot_completed"));
    }

    @Test public void obfuscatedLsposedHookerFramesAreSkippedWhenFindingCaller() {
        assertFalse(IdentityPropertyPolicy.preservePlatformCaller("ro.board.platform", new StackTraceElement[]{
            frame("java.lang.Thread"),
            frame("com.devicespooflab.hooks.hooks.SystemPropertiesHooks$1"),
            frame("y.CUUOpkfeJybxJuzsjxFm.XC_MethodHook"),
            frame("u"),
            frame("n"),
            frame("android.location.GloosedCeentmCek"),
            frame("android.os.SystemProperties"),
            frame("java.lang.reflect.Method"),
            frame("ru.andr7e.deviceinfohw.Reader"),
        }));
        assertTrue(IdentityPropertyPolicy.preservePlatformCaller("ro.hardware.egl", new StackTraceElement[]{
            frame("java.lang.Thread"),
            frame("y.CUUOpkfeJybxJuzsjxFm.XC_MethodHook"),
            frame("u"),
            frame("android.location.GloosedCeentmCek"),
            frame("android.os.SystemProperties"),
            frame("android.opengl.EGL14"),
        }));
    }

    @Test public void lsplantDirectReplacementWithoutSystemPropertiesFrameIdentifiesRealCaller() {
        StackTraceElement[] appStack = new StackTraceElement[]{
            new StackTraceElement("dalvik.system.VMStack", "getThreadStackTrace", "VMStack.java", -2),
            new StackTraceElement("java.lang.Thread", "getStackTrace", "Thread.java", 1841),
            new StackTraceElement("com.devicespooflab.hooks.hooks.SystemPropertiesHooks$1", "afterHookedMethod", "SystemPropertiesHooks.java", 52),
            new StackTraceElement("y.CUUOpkfeJybxJuzsjxFm.XC_MethodHook", "callAfterHookedMethod", "r8-map-id", 1),
            new StackTraceElement("u", "intercept", "r8-map-id", 103),
            new StackTraceElement("n", "proceed", "r8-map-id", 35),
            new StackTraceElement("android.net.ShidckSheramDreamoosh", "get", "ShidckSheramDreamoosh.java", -1),
            new StackTraceElement("java.lang.reflect.Method", "invoke", "Method.java", -2),
            new StackTraceElement("ru.andr7e.deviceinfohw.SystemReader", "getPlatform", "SystemReader.java", 44),
        };
        assertFalse(IdentityPropertyPolicy.preservePlatformCaller("ro.board.platform", appStack, "get"));
        assertFalse(IdentityPropertyPolicy.preservePlatformCaller("ro.gfx.driver.0", appStack, "get"));

        StackTraceElement[] driverStack = new StackTraceElement[]{
            new StackTraceElement("dalvik.system.VMStack", "getThreadStackTrace", "VMStack.java", -2),
            new StackTraceElement("java.lang.Thread", "getStackTrace", "Thread.java", 1841),
            new StackTraceElement("com.devicespooflab.hooks.hooks.SystemPropertiesHooks$1", "afterHookedMethod", "SystemPropertiesHooks.java", 52),
            new StackTraceElement("y.CUUOpkfeJybxJuzsjxFm.XC_MethodHook", "callAfterHookedMethod", "r8-map-id", 1),
            new StackTraceElement("u", "intercept", "r8-map-id", 103),
            new StackTraceElement("n", "proceed", "r8-map-id", 35),
            new StackTraceElement("android.net.ShidckSheramDreamoosh", "get", "ShidckSheramDreamoosh.java", -1),
            new StackTraceElement("android.graphics.HardwareRenderer", "setup", "HardwareRenderer.java", 210),
        };
        assertTrue(IdentityPropertyPolicy.preservePlatformCaller("ro.hardware.egl", driverStack, "get"));
        assertTrue(IdentityPropertyPolicy.preservePlatformCaller("ro.gfx.driver.0", driverStack, "get"));
    }

    @Test public void unknownCallerFailsClosedOnlyForDriverProperties() {
        assertTrue(IdentityPropertyPolicy.preservePlatformCaller("ro.vendor.mediatek.platform", new StackTraceElement[0]));
        assertFalse(IdentityPropertyPolicy.preservePlatformCaller("ro.product.nickname", new StackTraceElement[0]));
    }
}
