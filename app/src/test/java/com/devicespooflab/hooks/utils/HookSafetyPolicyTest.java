package com.devicespooflab.hooks.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HookSafetyPolicyTest {
    @Test
    public void softRebootMustNotReuseCompletedBootState() {
        assertTrue(HookSafetyPolicy.isBootReady("1", "stopped"));
        assertFalse(HookSafetyPolicy.isBootReady("1", "running"));
        assertFalse(HookSafetyPolicy.isBootReady("1", "restarting"));
        assertFalse(HookSafetyPolicy.isBootReady("0", "stopped"));
        assertTrue(HookSafetyPolicy.isBootReady("1", "stopped"));
    }

    @Test
    public void missingOrUnknownBootStateKeepsRealValues() {
        assertFalse(HookSafetyPolicy.isBootReady(null, "stopped"));
        assertFalse(HookSafetyPolicy.isBootReady("", "stopped"));
        assertFalse(HookSafetyPolicy.isBootReady("2", "stopped"));
        assertFalse(HookSafetyPolicy.isBootReady("true", "stopped"));
        assertFalse(HookSafetyPolicy.isBootReady("1", null));
        assertFalse(HookSafetyPolicy.isBootReady("1", ""));
    }

    @Test
    public void systemAppsAndSecondaryUserSystemUidsAreProtected() {
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.service", "com.example.service", 10077, 1));
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.service", "com.example.service", 10077, 128));
        assertTrue(HookSafetyPolicy.isProtectedUid(1000));
        assertTrue(HookSafetyPolicy.isProtectedUid(101000));
        assertTrue(HookSafetyPolicy.isProtectedUid(99001));
        assertTrue(HookSafetyPolicy.isProtectedUid(-1));
        assertFalse(HookSafetyPolicy.isProtectedProcess("com.example.app", "com.example.app", 110123, 0));
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.app", "zygote64", 10123, 0));
    }

    @Test
    public void companionActivationCannotRunInsideAProtectedHost() {
        String companion = "com.spoofmydevice";
        assertFalse(HookSafetyPolicy.canInitializePackage(true, companion, "system_server", 1000, 0));
        assertFalse(HookSafetyPolicy.canInitializePackage(true, companion, "system_server", 101000, 0));
        assertFalse(HookSafetyPolicy.canInitializePackage(true, companion, "zygote64", 0, 0));
        assertFalse(HookSafetyPolicy.canInitializePackage(true, companion, companion, 10123, 1));
    }

    @Test
    public void secondaryLoadedPackagesCannotInitializeEvenTheCompanion() {
        assertFalse(HookSafetyPolicy.canInitializePackage(
            false, "com.spoofmydevice", "com.example.host", 10123, 0));
        assertFalse(HookSafetyPolicy.canInitializePackage(
            false, "com.example.library", "com.example.host", 10123, 0));
    }

    @Test
    public void primaryOrdinaryAppsAndTheCompanionRemainEligible() {
        assertTrue(HookSafetyPolicy.canInitializePackage(
            true, "com.spoofmydevice", "com.spoofmydevice", 10123, 0));
        assertTrue(HookSafetyPolicy.canInitializePackage(
            true, "com.example.app", "com.example.app:worker", 110123, 0));
        assertFalse(HookSafetyPolicy.canInitializePackage(
            true, "com.example.app", "com.example.app", 99001, 0));
        assertFalse(HookSafetyPolicy.canInitializePackage(
            true, "com.example.app", "com.example.app", 10123, 128));
    }

    @Test
    public void profilesCannotOverrideRuntimeBootControlProperties() {
        assertTrue(HookSafetyPolicy.isRuntimeStateProperty("sys.boot_completed"));
        assertTrue(HookSafetyPolicy.isRuntimeStateProperty("init.svc.bootanim"));
        assertTrue(HookSafetyPolicy.isRuntimeStateProperty("init.svc.zygote"));
        assertTrue(HookSafetyPolicy.isRuntimeStateProperty("service.bootanim.exit"));
        assertTrue(HookSafetyPolicy.isRuntimeStateProperty("sys.user.0.ce_available"));
        assertTrue(HookSafetyPolicy.isRuntimeStateProperty("vold.decrypt"));
        assertTrue(HookSafetyPolicy.isRuntimeStateProperty("ctl.restart"));
        assertFalse(HookSafetyPolicy.isRuntimeStateProperty("ro.build.fingerprint"));
        assertFalse(HookSafetyPolicy.isRuntimeStateProperty("ro.boot.serialno"));
    }

    @Test
    public void extendedBootReadinessRejectsSoftRebootAndShutdownSignals() {
        assertTrue(HookSafetyPolicy.isBootReady("1", "stopped", "1", "1", "", "", "running"));
        assertTrue(HookSafetyPolicy.isBootReady("1", "stopped", "", "", "", "", ""));
        assertFalse(HookSafetyPolicy.isBootReady("1", "stopped", "0", "1", "", "", "running"));
        assertFalse(HookSafetyPolicy.isBootReady("1", "stopped", "1", "0", "", "", "running"));
        assertFalse(HookSafetyPolicy.isBootReady("1", "stopped", "1", "1", "1reboot", "", "running"));
        assertFalse(HookSafetyPolicy.isBootReady("1", "stopped", "1", "1", "", "reboot", "running"));
        assertFalse(HookSafetyPolicy.isBootReady("1", "stopped", "1", "1", "", "", "restarting"));
        assertFalse(HookSafetyPolicy.isBootReady("1", "stopped", "1", "1", "", "", "stopped"));
    }

    @Test
    public void persistentSpecialZygoteAndCriticalSystemPackagesAreProtected() {
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.app", "com.example.app", 10123, 8));
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.app", "usap64", 10123, 0));
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.app", "usap32", 10123, 0));
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.app", "webview_zygote", 10123, 0));
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.app", "app_zygote", 10123, 0));
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.app", "system:ui", 10123, 0));
        assertTrue(HookSafetyPolicy.isProtectedProcess("com.example.app", "", 10123, 0));
        assertTrue(HookSafetyPolicy.isProtectedPackage("com.android.systemui.plugin"));
        assertTrue(HookSafetyPolicy.isProtectedPackage("com.google.android.webview"));
        assertTrue(HookSafetyPolicy.isProtectedPackage("com.google.android.trichromelibrary_677809133"));
        assertTrue(HookSafetyPolicy.isProtectedPackage("com.vivo.systemui"));
        assertTrue(HookSafetyPolicy.isProtectedPackage("com.vivo.aod"));
        assertTrue(HookSafetyPolicy.isProtectedPackage("com.rifsxd.ksunext"));
        assertTrue(HookSafetyPolicy.isProtectedPackage("com.android.permissioncontroller"));
        assertFalse(HookSafetyPolicy.isProtectedPackage("com.shopee.vn"));
    }
}
