package com.devicespooflab.hooks.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.devicespooflab.hooks.data.ConfigFileManager;
import com.devicespooflab.hooks.data.DeviceProfile;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class SpoofCompletenessTest {

    @Test
    public void simAndNetworkOperatorToggleMappingsAreDistinct() {
        assertEquals(ConfigManager.FIELD_OPERATOR_ALPHA, ConfigManager.getToggleFieldForSystemProperty("gsm.operator.alpha"));
        assertEquals(ConfigManager.FIELD_SIM_OPERATOR_ALPHA, ConfigManager.getToggleFieldForSystemProperty("gsm.sim.operator.alpha"));
        assertEquals(ConfigManager.FIELD_OPERATOR_NUMERIC, ConfigManager.getToggleFieldForSystemProperty("gsm.operator.numeric"));
        assertEquals(ConfigManager.FIELD_SIM_OPERATOR_NUMERIC, ConfigManager.getToggleFieldForSystemProperty("gsm.sim.operator.numeric"));
        assertEquals(ConfigManager.FIELD_SIM_COUNTRY, ConfigManager.getToggleFieldForSystemProperty("gsm.sim.operator.iso-country"));
        assertEquals(ConfigManager.FIELD_SIM_COUNTRY, ConfigManager.getToggleFieldForSystemProperty("gsm.operator.iso-country"));
        assertEquals(ConfigManager.FIELD_BASEBAND, ConfigManager.getToggleFieldForSystemProperty("gsm.version.baseband1"));
        assertEquals(ConfigManager.FIELD_BASEBAND, ConfigManager.getToggleFieldForSystemProperty("ro.boot.baseband"));
    }

    @Test
    public void synthesizedPropertiesUseSelectedModelAndDeviceWithoutHardcodedSku() {
        Map<String, String> samsung = new LinkedHashMap<>();
        samsung.put("ro.product.brand", "samsung");
        samsung.put("ro.product.model", "SM-F741B");
        samsung.put("ro.product.device", "b6q");
        samsung.put("gsm.sim.operator.iso-country", "us");
        Map<String, String> samsungTarget = new LinkedHashMap<>();
        ConfigManager.populateSynthesizedProperties(samsung, new HardwareIdentity(samsung, true), samsungTarget);
        assertEquals("SM-F741B", samsungTarget.get("ro.boot.product.hardware.sku"));
        assertEquals("us", samsungTarget.get("gsm.operator.iso-country"));
        assertEquals("dpi", samsungTarget.get("ro.build.user"));

        Map<String, String> xiaomi = new LinkedHashMap<>();
        xiaomi.put("ro.product.brand", "Xiaomi");
        xiaomi.put("ro.product.model", "24101PNB7C");
        xiaomi.put("ro.product.device", "haotian");
        xiaomi.put("spoof.enabled.baseband", "false");
        xiaomi.put("spoof.enabled.gnss_model", "false");
        Map<String, String> xiaomiTarget = new LinkedHashMap<>();
        ConfigManager.populateSynthesizedProperties(xiaomi, new HardwareIdentity(xiaomi, true), xiaomiTarget);
        assertEquals("haotian", xiaomiTarget.get("ro.boot.product.hardware.sku"));
        assertFalse(xiaomiTarget.containsKey("gsm.version.baseband"));
        assertFalse(xiaomiTarget.containsKey("ro.hardware.gps"));
    }

    @Test
    public void configFileManagerEmitsNetworkCountryAndNormalizesLegacyLocale() {
        DeviceProfile profile = new DeviceProfile();
        profile.setBrand("google");
        profile.setManufacturer("Google");
        profile.setModel("Pixel 10 Pro");
        profile.setSimCountryIso("jp");
        profile.setLocale("en_US");
        String rendered = new ConfigFileManager().render(profile, Collections.emptyMap(), "pixel_10_pro", false);
        assertTrue(rendered.contains("gsm.sim.operator.iso-country=jp\n"));
        assertTrue(rendered.contains("gsm.operator.iso-country=jp\n"));
        assertTrue(rendered.contains("ro.product.locale.language=en\n"));
        assertTrue(rendered.contains("ro.product.locale.region=US\n"));
    }

    @Test
    public void gservicesGsfFormatterProducesSignedDecimalForHexAndPreservesDecimal() {
        assertNull(SpoofValueUtils.formatGservicesGsfId(null));
        assertNull(SpoofValueUtils.formatGservicesGsfId("   "));
        assertEquals("3928475619283746512", SpoofValueUtils.formatGservicesGsfId("3928475619283746512"));
        String fromHex = SpoofValueUtils.formatGservicesGsfId("a1b2c3d4e5f60718");
        assertTrue(fromHex.matches("\\d+"));
        long parsed = Long.parseLong(fromHex);
        assertEquals(0x21b2c3d4e5f60718L, parsed);
        assertEquals(fromHex, SpoofValueUtils.formatGservicesGsfId("0xA1B2:C3D4-E5F6 0718"));
    }

    @Test
    public void emulatorPathMatcherIsCaseInsensitiveAndHasNoFalsePositives() {
        assertTrue(SpoofValueUtils.isEmulatorPath("/dev/qemu_pipe"));
        assertTrue(SpoofValueUtils.isEmulatorPath("/dev/GOLDfish_pipe"));
        assertTrue(SpoofValueUtils.isEmulatorPath("/sys/devices/virtual/misc/ranchu_pipe"));
        assertTrue(SpoofValueUtils.isEmulatorPath("/system/lib64/libc_malloc_debug_QEMU.so"));
        assertTrue(SpoofValueUtils.isEmulatorPath("/system/bin/vbox_guest"));
        assertFalse(SpoofValueUtils.isEmulatorPath(null));
        assertFalse(SpoofValueUtils.isEmulatorPath(""));
        assertFalse(SpoofValueUtils.isEmulatorPath("/data/user/0/com.example/files/config.json"));
        assertFalse(SpoofValueUtils.isEmulatorPath("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq"));
    }
}
