package com.devicespooflab.hooks.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class RandomGeneratorTest {

    private static final String UUID_V4_REGEX =
        "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";
    private static final String MAC_REGEX = "[0-9a-f]{2}(:[0-9a-f]{2}){5}";

    @Test
    public void advancedIdentifiersUseValidFormats() {
        String imei = RandomGenerator.generateIMEI();
        String iccid = RandomGenerator.generateICCID();

        assertTrue(imei.matches("\\d{15}"));
        assertTrue(isValidLuhn(imei));
        assertTrue(iccid.matches("\\d{19}"));
        assertTrue(isValidLuhn(iccid));
        assertTrue(RandomGenerator.generateSerial().matches("[0-9A-HJ-NP-Z]{11}"));
        assertTrue(RandomGenerator.generateMEID().matches("[0-9A-F]{14}"));
        assertTrue(RandomGenerator.generateIMSI().matches("\\d{15}"));
        assertTrue(RandomGenerator.generatePhoneNumber().matches("\\+1\\d{10}"));
        assertTrue(RandomGenerator.generateGAID().matches(UUID_V4_REGEX));
        assertTrue(RandomGenerator.generateOAID().matches(UUID_V4_REGEX));
        assertTrue(RandomGenerator.generateBootId().matches(UUID_V4_REGEX));
        assertTrue(RandomGenerator.generateGSFId().matches("[0-9a-f]{16}"));
        assertTrue(RandomGenerator.generateAndroidId().matches("[0-9a-f]{16}"));
        assertEquals(32, RandomGenerator.generateMediaDrmId().length);

        String mac = RandomGenerator.generateMacAddress();
        assertTrue(mac.matches(MAC_REGEX));
        int firstOctet = Integer.parseInt(mac.substring(0, 2), 16);
        assertEquals(0, firstOctet & 0x01); // unicast
        assertEquals(0x02, firstOctet & 0x02); // locally administered

        String bssid = RandomGenerator.generateBssid();
        assertTrue(bssid.matches(MAC_REGEX));
        int bssidFirstOctet = Integer.parseInt(bssid.substring(0, 2), 16);
        assertEquals(0, bssidFirstOctet & 0x01); // unicast

        String ssid = RandomGenerator.generateSsid();
        assertFalse(ssid.trim().isEmpty());
        assertTrue(ssid.length() <= 32);
    }

    @Test
    public void imeiGeneratorUsesDiverseRealisticTacsWithValidLuhn() {
        Set<String> tacs = new HashSet<>();
        for (int i = 0; i < 60; i++) {
            String imei = RandomGenerator.generateIMEI();
            assertTrue(imei.matches("\\d{15}"));
            assertTrue(isValidLuhn(imei));
            tacs.add(imei.substring(0, 8));
        }
        assertTrue("Expected multiple TAC prefixes from realistic pool", tacs.size() > 1);
    }

    private boolean isValidLuhn(String value) {
        int sum = 0;
        boolean doubleDigit = false;
        for (int index = value.length() - 1; index >= 0; index--) {
            int digit = value.charAt(index) - '0';
            if (doubleDigit) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubleDigit = !doubleDigit;
        }
        return sum % 10 == 0;
    }
}
