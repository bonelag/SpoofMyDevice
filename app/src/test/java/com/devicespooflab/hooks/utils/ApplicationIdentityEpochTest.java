package com.devicespooflab.hooks.utils;

import static org.junit.Assert.*;
import java.util.Map;
import org.junit.Test;

public class ApplicationIdentityEpochTest {
    @Test public void initialAndUnchangedSnapshotsDoNotCloseTheApplication() {
        ApplicationIdentityEpoch epoch = new ApplicationIdentityEpoch();
        assertFalse(epoch.accept(Map.of("ro.product.model", "Samsung")));
        assertFalse(epoch.accept(Map.of("ro.product.model", "Samsung")));
    }
    @Test public void changedEffectiveProfileRequiresFreshApplicationCaches() {
        ApplicationIdentityEpoch epoch = new ApplicationIdentityEpoch();
        epoch.accept(Map.of("ro.product.model", "Samsung"));
        assertTrue(epoch.accept(Map.of("ro.product.model", "Xiaomi")));
        assertFalse(epoch.accept(Map.of("ro.product.model", "Xiaomi")));
    }
    @Test public void validUnassignmentClearsCachedSpoofingThroughFreshStartup() {
        ApplicationIdentityEpoch epoch = new ApplicationIdentityEpoch();
        epoch.accept(Map.of("ro.product.model", "Samsung"));
        assertTrue(epoch.accept(Map.of()));
        assertFalse(epoch.accept(Map.of()));
    }
}
