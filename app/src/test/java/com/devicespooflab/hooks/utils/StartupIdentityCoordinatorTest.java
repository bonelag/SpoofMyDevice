package com.devicespooflab.hooks.utils;

import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class StartupIdentityCoordinatorTest {
    @Test public void contextGateRejectsSystemProtectedForeignUidPackageAndThread() {
        assertTrue(HookSafetyPolicy.matchesApplicationContext("example.app", "example.app", 10294, 10294, true));
        assertFalse(HookSafetyPolicy.matchesApplicationContext("example.app", "example.app", 10294, 1000, true));
        assertFalse(HookSafetyPolicy.matchesApplicationContext("example.app", "different.app", 10294, 10294, true));
        assertFalse(HookSafetyPolicy.matchesApplicationContext("example.app", "example.app", 10294, 10294, false));
        assertFalse(HookSafetyPolicy.matchesApplicationContext("com.android.systemui", "com.android.systemui", 1000, 1000, true));
        assertFalse(HookSafetyPolicy.matchesApplicationContext("com.android.systemui", "com.android.systemui", 10294, 10294, true));
        assertFalse(HookSafetyPolicy.matchesApplicationContext("com.bbk.launcher2", "com.bbk.launcher2", 10294, 10294, true));
    }
    @Test public void firstConstructorAttachProviderAndOnCreateReadsAllSeeCompletedIdentity() {
        for (String packageName : new String[]{"example.first", "example.second", "example.third"}) {
            AtomicBoolean filesReady = new AtomicBoolean();
            AtomicReference<String> build = new AtomicReference<>("physical");
            AtomicReference<String> nativeProperty = new AtomicReference<>("physical");
            StartupIdentityCoordinator startup = new StartupIdentityCoordinator(() -> true,
                () -> { filesReady.set(true); return true; }, () -> {
                    assertTrue(filesReady.get());
                    nativeProperty.set("configured");
                    build.set("configured");
                });
            assertTrue(packageName, startup.prepare());
            String constructorCache = build.get();
            String attachCache = nativeProperty.get();
            String providerCache = build.get();
            String onCreateCache = nativeProperty.get();
            assertEquals("configured", constructorCache);
            assertEquals("configured", attachCache);
            assertEquals("configured", providerCache);
            assertEquals("configured", onCreateCache);
        }
    }

    @Test public void protectedOrBootingProcessNeverReadsConfigurationOrInstallsHooks() {
        AtomicInteger actions = new AtomicInteger();
        StartupIdentityCoordinator startup = new StartupIdentityCoordinator(() -> false,
            () -> { actions.incrementAndGet(); return true; }, actions::incrementAndGet);
        assertFalse(startup.prepare());
        assertEquals(0, actions.get());
    }

    @Test public void bootReadinessLostDuringPreparationPreventsNativeInstallation() {
        AtomicBoolean allowed = new AtomicBoolean(true);
        AtomicInteger installs = new AtomicInteger();
        StartupIdentityCoordinator startup = new StartupIdentityCoordinator(allowed::get,
            () -> { allowed.set(false); return true; }, installs::incrementAndGet);
        assertFalse(startup.prepare());
        assertEquals(0, installs.get());
    }

    @Test public void missingLocalSnapshotCannotFallBackToLateIdentityInstallation() {
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger installs = new AtomicInteger();
        StartupIdentityCoordinator startup = new StartupIdentityCoordinator(() -> true,
            () -> { attempts.incrementAndGet(); return false; }, installs::incrementAndGet);
        assertFalse(startup.prepare());
        assertFalse(startup.prepare());
        assertEquals(1, attempts.get());
        assertEquals(0, installs.get());
    }

    @Test public void contextAndInstrumentationFactoryHooksShareOneCompletedInstallation() {
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger installs = new AtomicInteger();
        StartupIdentityCoordinator startup = new StartupIdentityCoordinator(() -> true,
            () -> { loads.incrementAndGet(); return true; }, installs::incrementAndGet);
        assertTrue(startup.prepare());
        assertTrue(startup.prepare());
        assertEquals(1, loads.get());
        assertEquals(1, installs.get());
    }

    @Test public void failedNativeInitializationRestoresPhysicalSdkAndDoesNotMarkStartupReady() {
        AtomicInteger sdk = new AtomicInteger(35);
        AtomicBoolean bypass = new AtomicBoolean();
        RuntimeSdkScope scope = new RuntimeSdkScope(35, sdk::get, sdk::set, bypass::set);
        StartupIdentityCoordinator startup = new StartupIdentityCoordinator(() -> true, () -> true, () -> {
            try (RuntimeSdkScope.Lease lease = scope.enter()) {
                assertEquals(35, sdk.get());
                assertTrue(bypass.get());
                throw new IllegalStateException("Native failed");
            }
        });
        assertThrows(IllegalStateException.class, startup::prepare);
        assertFalse(startup.prepare());
        assertEquals(35, sdk.get());
        assertFalse(bypass.get());
        assertFalse(RuntimeSdkScope.active());
    }
}
