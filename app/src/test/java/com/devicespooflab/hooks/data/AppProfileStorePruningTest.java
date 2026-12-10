package com.devicespooflab.hooks.data;

import static org.junit.Assert.*;

import com.devicespooflab.hooks.utils.ConfigManager;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

public class AppProfileStorePruningTest {

    private AppProfileStore.State sampleState() {
        List<AppProfileStore.Profile> profiles = Arrays.asList(
            new AppProfileStore.Profile("default-id", "Default", "ro.product.model=Pixel 9"),
            new AppProfileStore.Profile("rog-id", "ASUS ROG Phone 9 Pro", "ro.product.model=AI2501")
        );
        Map<String, String> assignments = new LinkedHashMap<>();
        assignments.put("ru.andr7e.deviceinfohw", "rog-id");
        assignments.put("flar2.devcheck", "rog-id");
        assignments.put("com.shopee.vn", "rog-id");

        Map<String, String> globals = new LinkedHashMap<>();
        globals.put(ConfigManager.KEY_DEFAULT_PROFILE_ID, "default-id");
        globals.put(ConfigManager.KEY_SAFE_MODE_PACKAGES, "com.shopee.vn,ru.andr7e.deviceinfohw");

        return new AppProfileStore.State(profiles, assignments, globals);
    }

    @Test
    public void pruneAssignmentsRemovesUninstalledAppsAndPreservesInstalledOnes() {
        AppProfileStore.State state = sampleState();
        Set<String> installed = new LinkedHashSet<>(Arrays.asList("ru.andr7e.deviceinfohw", "com.android.settings"));

        AppProfileStore.State pruned = AppProfileStore.pruneAssignments(state, installed);

        assertNotSame(state, pruned);
        assertEquals(Collections.singletonMap("ru.andr7e.deviceinfohw", "rog-id"), pruned.getAssignments());
        assertEquals("ru.andr7e.deviceinfohw", pruned.getGlobalProperties().get(ConfigManager.KEY_SAFE_MODE_PACKAGES));
        assertEquals("default-id", pruned.getGlobalProperties().get(ConfigManager.KEY_DEFAULT_PROFILE_ID));
        assertEquals(2, pruned.getProfiles().size());
    }

    @Test
    public void pruneAssignmentsIsNoOpWhenAllConfiguredAppsRemainInstalledOrInputEmpty() {
        AppProfileStore.State state = sampleState();
        Set<String> allInstalled = new LinkedHashSet<>(Arrays.asList(
            "ru.andr7e.deviceinfohw", "flar2.devcheck", "com.shopee.vn"
        ));

        assertSame(state, AppProfileStore.pruneAssignments(state, allInstalled));
        assertSame(state, AppProfileStore.pruneAssignments(state, Collections.emptySet()));
        assertSame(state, AppProfileStore.pruneAssignments(state, null));
    }

    @Test
    public void removePackageConfigClearsSingleUninstalledPackageToNoConfig() {
        AppProfileStore.State state = sampleState();

        AppProfileStore.State afterFirst = AppProfileStore.removePackageConfig(state, "com.shopee.vn");
        assertNotSame(state, afterFirst);
        assertFalse(afterFirst.getAssignments().containsKey("com.shopee.vn"));
        assertEquals("rog-id", afterFirst.getAssignments().get("ru.andr7e.deviceinfohw"));
        assertEquals("rog-id", afterFirst.getAssignments().get("flar2.devcheck"));
        assertEquals("ru.andr7e.deviceinfohw", afterFirst.getGlobalProperties().get(ConfigManager.KEY_SAFE_MODE_PACKAGES));

        AppProfileStore.State afterSecond = AppProfileStore.removePackageConfig(afterFirst, "ru.andr7e.deviceinfohw");
        assertFalse(afterSecond.getAssignments().containsKey("ru.andr7e.deviceinfohw"));
        assertFalse(afterSecond.getGlobalProperties().containsKey(ConfigManager.KEY_SAFE_MODE_PACKAGES));

        // Removing an already unconfigured package is a no-op.
        assertSame(afterSecond, AppProfileStore.removePackageConfig(afterSecond, "com.never.configured"));
    }
}
