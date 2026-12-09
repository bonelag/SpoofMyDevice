package com.devicespooflab.hooks.utils;

import java.util.Collections;
import java.util.IllformedLocaleException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.Consumer;

/** Readers never wait for the preference, file, or provider operation of a reload. */
public final class RuntimeConfigStore {

    private final Object reloadLock = new Object();
    private volatile Snapshot snapshot;

    public RuntimeConfigStore(Snapshot initialSnapshot) {
        snapshot = Objects.requireNonNull(initialSnapshot);
    }

    public Snapshot current() {
        return snapshot;
    }

    public boolean reload(Supplier<Snapshot> loader) {
        synchronized (reloadLock) {
            // Publish only a complete snapshot. A failed loader leaves the old one intact.
            Snapshot loaded = loader.get();
            if (loaded == null) {
                return false;
            }
            snapshot = loaded;
            return true;
        }
    }

    /** The initial snapshot also waits for complete disk views; readers never see a partial identity. */
    public boolean reloadForStartup(Supplier<Snapshot> loader, Consumer<Snapshot> prepare) {
        synchronized (reloadLock) {
            if (!snapshot.fromEmbeddedDefaults) return false;
            Snapshot loaded = loader.get();
            if (loaded == null) return false;
            prepare.accept(loaded);
            snapshot = loaded;
            return true;
        }
    }

    public static final class Snapshot {
        public final Map<String, String> properties;
        public final boolean fromEmbeddedDefaults;
        public final HardwareIdentity hardware;
        public final Locale profileLocale;

        public Snapshot(Map<String, String> properties, boolean fromEmbeddedDefaults) {
            Map<String, String> resolved = new LinkedHashMap<>(properties);
            boolean assigned = !fromEmbeddedDefaults && !resolved.isEmpty();
            String localeToggle = resolved.get(ConfigManager.KEY_SPOOF_TOGGLE_PREFIX + ConfigManager.FIELD_LOCALE);
            profileLocale = assigned && (localeToggle == null || localeToggle.trim().isEmpty()
                || "1".equals(localeToggle.trim()) || "true".equalsIgnoreCase(localeToggle.trim()))
                ? resolveLocale(resolved) : null;
            this.properties = Collections.unmodifiableMap(resolved);
            this.fromEmbeddedDefaults = fromEmbeddedDefaults;
            this.hardware = new HardwareIdentity(this.properties, assigned);
        }

        private static Locale resolveLocale(Map<String, String> resolved) {
            Locale locale = parseLocale(resolved.get("persist.sys.locale"));
            if (locale == null) locale = parseLocale(resolved.get("ro.product.locale"));
            if (locale == null) return null;
            String tag = locale.toLanguageTag();
            resolved.put("persist.sys.locale", tag);
            resolved.put("ro.product.locale", tag);
            resolved.put("ro.product.locale.language", locale.getLanguage());
            resolved.put("ro.product.locale.region", locale.getCountry());
            return locale;
        }

        private static Locale parseLocale(String tag) {
            if (tag == null || tag.trim().isEmpty()) return null;
            try {
                Locale locale = new Locale.Builder().setLanguageTag(tag.trim().replace('_', '-')).build();
                return locale.getLanguage().isEmpty() ? null : locale;
            } catch (IllformedLocaleException invalidTag) {
                return null;
            }
        }

        public boolean hasAssignedProfile() {
            return !fromEmbeddedDefaults && !properties.isEmpty();
        }
    }
}
