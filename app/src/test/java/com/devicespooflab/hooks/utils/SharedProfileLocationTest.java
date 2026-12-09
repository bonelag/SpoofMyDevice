package com.devicespooflab.hooks.utils;

import static org.junit.Assert.assertEquals;

import java.io.File;
import org.junit.After;
import org.junit.Test;

public class SharedProfileLocationTest {

    public static final class FakeRemappedPrefs {
        @SuppressWarnings("unused")
        private static File resolvePreferenceFile(String packageName, String prefName) {
            return new File("/data/misc/apexdata/test-uuid/prefs/" + packageName + "/" + prefName + ".xml");
        }
    }

    public static final class FakeObfuscatedMethodPrefs {
        @SuppressWarnings("unused")
        private static File a(String packageName, String prefName) {
            return new File("/data/misc/apexdata/obf-uuid/prefs/" + packageName + "/" + prefName + ".xml");
        }
    }

    @After
    public void tearDown() {
        SharedProfileLocation.use(null);
    }

    @Test
    public void resolvesDirectoryFromRuntimeRemappedXSharedPreferencesClass() {
        File dir = SharedProfileLocation.directoryForStartup(FakeRemappedPrefs.class);
        assertEquals(new File("/data/misc/apexdata/test-uuid/prefs/com.spoofmydevice"), dir);
    }

    @Test
    public void resolvesDirectoryWhenStaticResolverMethodIsRenamed() {
        File dir = SharedProfileLocation.directoryForStartup(FakeObfuscatedMethodPrefs.class);
        assertEquals(new File("/data/misc/apexdata/obf-uuid/prefs/com.spoofmydevice"), dir);
    }
}
