package com.devicespooflab.hooks.utils;

import static org.junit.Assert.*;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class ApplicationHookCoordinatorTest {
    @Test public void configurationAndHooksWaitUntilApplicationOnCreateReturns() {
        Queue<Runnable> main = new ArrayDeque<>();
        AtomicBoolean insideOnCreate = new AtomicBoolean(true);
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger installs = new AtomicInteger();
        ApplicationHookCoordinator coordinator = new ApplicationHookCoordinator(() -> true, main::add,
            () -> {
                assertFalse("Configuration must leave Application.onCreate", insideOnCreate.get());
                loads.incrementAndGet();
            }, installs::incrementAndGet);
        coordinator.applicationAttached();
        assertTrue(main.isEmpty());
        coordinator.applicationCreated();
        assertEquals(0, loads.get());
        assertEquals(0, installs.get());
        insideOnCreate.set(false);
        main.remove().run();
        assertEquals(1, loads.get());
        assertEquals(0, installs.get());
        coordinator.snapshotReady();
        main.remove().run();
        assertEquals(1, installs.get());
    }

    @Test public void snapshotsBeforeApplicationCreationCannotInstallIdentity() {
        Queue<Runnable> main = new ArrayDeque<>();
        AtomicInteger installs = new AtomicInteger();
        ApplicationHookCoordinator coordinator = new ApplicationHookCoordinator(() -> true, main::add,
            () -> {}, installs::incrementAndGet);
        coordinator.snapshotReady();
        main.remove().run();
        coordinator.applicationAttached();
        coordinator.snapshotReady();
        main.remove().run();
        assertEquals(0, installs.get());
        coordinator.applicationCreated();
        main.remove().run();
        coordinator.snapshotReady();
        main.remove().run();
        assertEquals(1, installs.get());
    }

    @Test public void softRebootBeforeDispatchCancelsConfigurationAndIdentity() {
        Queue<Runnable> main = new ArrayDeque<>();
        AtomicBoolean ready = new AtomicBoolean(true);
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger installs = new AtomicInteger();
        ApplicationHookCoordinator coordinator = new ApplicationHookCoordinator(ready::get, main::add,
            loads::incrementAndGet, installs::incrementAndGet);
        coordinator.applicationAttached();
        coordinator.applicationCreated();
        ready.set(false);
        main.remove().run();
        coordinator.snapshotReady();
        main.remove().run();
        assertEquals(0, loads.get());
        assertEquals(0, installs.get());
    }

    @Test public void creationWithoutAValidatedAttachCannotStartConfiguration() {
        Queue<Runnable> main = new ArrayDeque<>();
        AtomicInteger loads = new AtomicInteger();
        ApplicationHookCoordinator coordinator = new ApplicationHookCoordinator(() -> true, main::add,
            loads::incrementAndGet, () -> {});
        coordinator.applicationCreated();
        assertTrue(main.isEmpty());
        coordinator.applicationAttached();
        coordinator.applicationCreated();
        coordinator.applicationAttached();
        assertEquals(1, main.size());
        main.remove().run();
        assertEquals(1, loads.get());
    }

    @Test public void nativeInitializationUsesPhysicalSdkBeforeAssignedBuildIsApplied() {
        Queue<Runnable> main = new ArrayDeque<>();
        AtomicInteger sdk = new AtomicInteger(35);
        AtomicInteger nativeApi = new AtomicInteger(-1);
        AtomicBoolean bypass = new AtomicBoolean();
        RuntimeSdkScope scope = new RuntimeSdkScope(35, sdk::get, sdk::set, bypass::set);
        ApplicationHookCoordinator coordinator = new ApplicationHookCoordinator(() -> true, main::add,
            () -> {}, () -> {
                try (RuntimeSdkScope.Lease lease = scope.enter()) {
                    assertTrue(bypass.get());
                    nativeApi.set(sdk.get());
                }
                sdk.set(34);
            });
        coordinator.applicationAttached();
        coordinator.applicationCreated();
        main.remove().run();
        assertEquals(35, sdk.get());
        assertEquals(-1, nativeApi.get());
        coordinator.snapshotReady();
        main.remove().run();
        assertEquals(35, nativeApi.get());
        assertEquals(34, sdk.get());
        assertFalse(bypass.get());
        assertFalse(RuntimeSdkScope.active());
    }

    @Test public void failedNativeLoadingKeepsOriginalSdkAndClosesTheScope() {
        Queue<Runnable> main = new ArrayDeque<>();
        AtomicInteger sdk = new AtomicInteger(35);
        AtomicBoolean bypass = new AtomicBoolean();
        RuntimeSdkScope scope = new RuntimeSdkScope(35, sdk::get, sdk::set, bypass::set);
        ApplicationHookCoordinator coordinator = new ApplicationHookCoordinator(() -> true, main::add,
            () -> {}, () -> {
                try (RuntimeSdkScope.Lease lease = scope.enter()) {
                    throw new IllegalStateException("Native initialization failed");
                }
            });
        coordinator.applicationAttached();
        coordinator.applicationCreated();
        main.remove().run();
        coordinator.snapshotReady();
        assertThrows(IllegalStateException.class, () -> main.remove().run());
        assertEquals(35, sdk.get());
        assertFalse(bypass.get());
        assertFalse(RuntimeSdkScope.active());
    }
}
