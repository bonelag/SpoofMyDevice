package com.devicespooflab.hooks.data;

import static org.junit.Assert.*;

import java.io.File;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class DevicePresetCatalogCacheTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    private JSONArray samplePresetArray() throws Exception {
        JSONObject p1 = new JSONObject();
        p1.put("id", "rog_phone_9_pro");
        p1.put("brandLabel", "ASUS");
        p1.put("modelLabel", "ROG Phone 9 Pro");
        p1.put("summary", "Snapdragon 8 Elite");
        JSONObject prof1 = new JSONObject();
        prof1.put("brand", "asus");
        prof1.put("manufacturer", "asus");
        prof1.put("model", "AI2501");
        p1.put("profile", prof1);

        JSONObject p2 = new JSONObject();
        p2.put("id", "pixel_9_pro");
        p2.put("brandLabel", "Google");
        p2.put("modelLabel", "Pixel 9 Pro");
        p2.put("summary", "Tensor G4");
        JSONObject prof2 = new JSONObject();
        prof2.put("brand", "google");
        prof2.put("manufacturer", "Google");
        prof2.put("model", "Pixel 9 Pro");
        p2.put("profile", prof2);

        return new JSONArray().put(p1).put(p2);
    }

    @Test
    public void writeAndReadCachePreservesPresetsTimestampAndSourceUrlOffline() throws Exception {
        File cacheFile = new File(temporary.getRoot(), "remote_device_presets.json");
        assertFalse(DevicePresetCatalog.readCacheInfoFromFile(cacheFile).hasCache());
        assertTrue(DevicePresetCatalog.loadPresetsFromFile(cacheFile).isEmpty());

        long timestamp = 1796934000000L;
        String source = "https://github.com/bonelag/SpoofMyDevice";
        DevicePresetCatalog.writeCacheToFile(cacheFile, source, samplePresetArray(), timestamp);

        DevicePresetCatalog.CacheInfo info = DevicePresetCatalog.readCacheInfoFromFile(cacheFile);
        assertTrue(info.hasCache());
        assertEquals(2, info.getPresetCount());
        assertEquals(timestamp, info.getUpdatedAtMillis());
        assertEquals(source, info.getSourceUrl());

        List<DevicePreset> loaded = DevicePresetCatalog.loadPresetsFromFile(cacheFile);
        assertEquals(2, loaded.size());
        assertEquals("rog_phone_9_pro", loaded.get(0).getId());
        assertEquals("AI2501", loaded.get(0).getProfile().getModel());
        assertEquals("pixel_9_pro", loaded.get(1).getId());
        assertEquals("Pixel 9 Pro", loaded.get(1).getProfile().getModel());
    }

    @Test
    public void corruptCacheFileFailsSafelyWithoutThrowing() throws Exception {
        File cacheFile = new File(temporary.getRoot(), "broken_presets.json");
        java.nio.file.Files.write(cacheFile.toPath(), "{not-valid-json".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        DevicePresetCatalog.CacheInfo info = DevicePresetCatalog.readCacheInfoFromFile(cacheFile);
        assertFalse(info.hasCache());
        assertEquals(0, info.getPresetCount());
        assertTrue(DevicePresetCatalog.loadPresetsFromFile(cacheFile).isEmpty());
    }
}
