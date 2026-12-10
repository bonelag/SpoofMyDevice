package com.devicespooflab.hooks.ui

import com.devicespooflab.hooks.data.DevicePreset
import com.devicespooflab.hooks.data.DeviceProfile
import com.devicespooflab.hooks.utils.ConfigManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileEditorStateRandomizeTest {

    private fun preset(id: String, brand: String, model: String): DevicePreset {
        val profile = DeviceProfile().apply {
            this.brand = brand
            this.manufacturer = brand
            this.model = model
        }
        return DevicePreset(id, brand, model, model, profile)
    }

    private val identifierFields = listOf(
        ConfigManager.FIELD_ANDROID_ID,
        ConfigManager.FIELD_SERIAL_NUMBER,
        ConfigManager.FIELD_BOOT_ID,
        ConfigManager.FIELD_IMEI,
        ConfigManager.FIELD_MEID,
        ConfigManager.FIELD_IMSI,
        ConfigManager.FIELD_ICCID,
        ConfigManager.FIELD_PHONE_NUMBER,
        ConfigManager.FIELD_GAID,
        ConfigManager.FIELD_OAID,
        ConfigManager.FIELD_GSF_ID,
        ConfigManager.FIELD_MEDIA_DRM_ID,
        ConfigManager.FIELD_APP_SET_ID,
        ConfigManager.FIELD_WIFI_MAC,
        ConfigManager.FIELD_WIFI_BSSID,
        ConfigManager.FIELD_WIFI_SSID,
        ConfigManager.FIELD_BLUETOOTH_MAC,
    )

    @Test
    fun selectPresetWithAutoRandomizeGeneratesFreshIdentifiersOnEverySwitch() {
        val editor = ProfileEditorState()
        val presetA = preset("rog_9", "asus", "AI2501")
        val presetB = preset("pixel_9", "google", "Pixel 9 Pro")

        editor.selectPreset(presetA, randomizeIdentifiers = true)
        val firstSnapshot = identifierFields.associateWith { editor.advancedValues[it].orEmpty() }
        identifierFields.forEach { field ->
            assertTrue("Expected non-blank randomized $field", firstSnapshot[field].orEmpty().isNotBlank())
        }
        assertTrue(editor.customMode)

        editor.selectPreset(presetB, randomizeIdentifiers = true)
        val secondSnapshot = identifierFields.associateWith { editor.advancedValues[it].orEmpty() }
        identifierFields.forEach { field ->
            assertTrue("Expected non-blank randomized $field on switch", secondSnapshot[field].orEmpty().isNotBlank())
        }
        assertNotEquals(firstSnapshot, secondSnapshot)

        // Switching back to preset A also re-randomizes identifiers.
        editor.selectPreset(presetA, randomizeIdentifiers = true)
        val thirdSnapshot = identifierFields.associateWith { editor.advancedValues[it].orEmpty() }
        assertNotEquals(secondSnapshot, thirdSnapshot)
        assertNotEquals(firstSnapshot, thirdSnapshot)
    }

    @Test
    fun selectPresetWithoutAutoRandomizePreservesExistingIdentifiers() {
        val editor = ProfileEditorState()
        val presetA = preset("rog_9", "asus", "AI2501")
        val presetB = preset("pixel_9", "google", "Pixel 9 Pro")

        editor.advancedValues[ConfigManager.FIELD_ANDROID_ID] = "0123456789abcdef"
        editor.advancedValues[ConfigManager.FIELD_SERIAL_NUMBER] = "R3CT12345AB"
        editor.advancedValues[ConfigManager.FIELD_IMEI] = "358476312425861"
        editor.advancedValues[ConfigManager.FIELD_OAID] = "11111111-2222-4333-8444-555555555555"
        editor.advancedValues[ConfigManager.FIELD_WIFI_MAC] = "02:aa:bb:cc:dd:ee"

        editor.selectPreset(presetA, randomizeIdentifiers = false)
        assertFalse(editor.customMode)
        assertEquals("0123456789abcdef", editor.advancedValues[ConfigManager.FIELD_ANDROID_ID])
        assertEquals("R3CT12345AB", editor.advancedValues[ConfigManager.FIELD_SERIAL_NUMBER])
        assertEquals("358476312425861", editor.advancedValues[ConfigManager.FIELD_IMEI])
        assertEquals("11111111-2222-4333-8444-555555555555", editor.advancedValues[ConfigManager.FIELD_OAID])
        assertEquals("02:aa:bb:cc:dd:ee", editor.advancedValues[ConfigManager.FIELD_WIFI_MAC])

        editor.selectPreset(presetB, randomizeIdentifiers = false)
        assertEquals("0123456789abcdef", editor.advancedValues[ConfigManager.FIELD_ANDROID_ID])
        assertEquals("R3CT12345AB", editor.advancedValues[ConfigManager.FIELD_SERIAL_NUMBER])
        assertEquals("358476312425861", editor.advancedValues[ConfigManager.FIELD_IMEI])
        assertEquals("11111111-2222-4333-8444-555555555555", editor.advancedValues[ConfigManager.FIELD_OAID])
        assertEquals("02:aa:bb:cc:dd:ee", editor.advancedValues[ConfigManager.FIELD_WIFI_MAC])
    }

    @Test
    fun buildProfileAndExtraPropertiesPersistAllNewIdentifiersAndToggles() {
        val editor = ProfileEditorState()
        val presetA = preset("rog_9", "asus", "AI2501")
        editor.selectPreset(presetA, randomizeIdentifiers = true)
        editor.enabledFields[ConfigManager.FIELD_OAID] = false
        editor.enabledFields[ConfigManager.FIELD_BOOT_ID] = false

        val built = editor.buildProfile(presetA.profile)
        assertEquals(editor.advancedValues[ConfigManager.FIELD_ANDROID_ID], built.androidId)
        assertEquals(editor.advancedValues[ConfigManager.FIELD_SERIAL_NUMBER], built.serialNumber)

        val extra = editor.buildExtraProperties(emptyMap())
        assertEquals(editor.advancedValues[ConfigManager.FIELD_OAID], extra[ConfigManager.KEY_SPOOF_OAID])
        assertEquals(editor.advancedValues[ConfigManager.FIELD_BOOT_ID], extra[ConfigManager.KEY_SPOOF_BOOT_ID])
        assertEquals(editor.advancedValues[ConfigManager.FIELD_WIFI_MAC], extra[ConfigManager.KEY_SPOOF_WIFI_MAC])
        assertEquals(editor.advancedValues[ConfigManager.FIELD_WIFI_BSSID], extra[ConfigManager.KEY_SPOOF_WIFI_BSSID])
        assertEquals(editor.advancedValues[ConfigManager.FIELD_WIFI_SSID], extra[ConfigManager.KEY_SPOOF_WIFI_SSID])
        assertEquals(editor.advancedValues[ConfigManager.FIELD_BLUETOOTH_MAC], extra[ConfigManager.KEY_SPOOF_BLUETOOTH_MAC])
        assertEquals("false", extra[ConfigManager.getTogglePropertyKey(ConfigManager.FIELD_OAID)])
        assertEquals("false", extra[ConfigManager.getTogglePropertyKey(ConfigManager.FIELD_BOOT_ID)])
    }
}
