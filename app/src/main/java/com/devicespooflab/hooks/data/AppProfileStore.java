package com.devicespooflab.hooks.data;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import com.devicespooflab.hooks.utils.ConfigManager;
import com.devicespooflab.hooks.utils.SharedProfileStatePublisher;
import com.devicespooflab.hooks.utils.SharedProfileLocation;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import com.devicespooflab.hooks.utils.AtomicProfileStateWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public final class AppProfileStore {

    public static final String FILE_NAME = "app_profiles.json";
    private static final int FORMAT_VERSION = 1;
    private static final Object STATE_IO_LOCK = new Object();

    private final ConfigFileManager configFileManager;

    public AppProfileStore(ConfigFileManager configFileManager) {
        this.configFileManager = configFileManager;
    }

    public State ensureLoaded(
        Context context,
        List<DevicePreset> presets,
        String defaultProfileName
    ) throws Exception {
        synchronized (STATE_IO_LOCK) {
            File storeFile = getStoreFile(context);
            if (storeFile.exists()) {
                return loadLocked(context);
            }

            Map<String, String> globalProperties = new LinkedHashMap<>();
            String profileContent;
            File legacyConfigFile = configFileManager.getConfigFile(context);
            if (legacyConfigFile.exists()) {
                String legacyContent = readFile(legacyConfigFile);
                ConfigFileManager.LoadedConfig legacyConfig = configFileManager.loadContent(
                    legacyConfigFile,
                    legacyContent,
                    presets
                );
                Map<String, String> profileProperties = legacyConfig.getExtraProperties();
                moveGlobalProperty(profileProperties, globalProperties, ConfigManager.KEY_APPLY_SCREEN_METRICS);
                moveGlobalProperty(profileProperties, globalProperties, ConfigManager.KEY_SAFE_MODE_PACKAGES);
                profileContent = configFileManager.render(
                    legacyConfig.getProfile(),
                    profileProperties,
                    legacyConfig.getSelectedPresetId(),
                    legacyConfig.isCustomMode()
                );
            } else {
                if (presets.isEmpty()) {
                    throw new IllegalStateException("No presets available.");
                }
                DevicePreset preset = presets.get(0);
                profileContent = configFileManager.render(
                    preset.getProfile(),
                    new LinkedHashMap<String, String>(),
                    preset.getId(),
                    false
                );
            }

            Profile defaultProfile = new Profile(
                UUID.randomUUID().toString(),
                defaultProfileName,
                profileContent
            );
            List<Profile> profiles = new ArrayList<>();
            profiles.add(defaultProfile);
            State state = new State(
                profiles,
                new LinkedHashMap<String, String>(),
                globalProperties
            );
            // Never fail first-run initialization when LSPosed/root shared mirrors are not yet active.
            saveLocked(context, state, false);
            if (legacyConfigFile.exists() && !legacyConfigFile.delete()) {
                android.util.Log.w("SpoofMyDevice", "Failed to remove migrated legacy config");
            }
            return state;
        }
    }

    public State load(Context context) throws Exception {
        synchronized (STATE_IO_LOCK) { return loadLocked(context); }
    }

    private State loadLocked(Context context) throws Exception {
        String content = readFile(getStoreFile(context));
        State state = parse(content);
        State reconciled = pruneMissingViaPackageManager(context, state);
        if (reconciled != state) {
            try {
                saveLocked(context, reconciled, false);
            } catch (Throwable error) {
                android.util.Log.w("SpoofMyDevice", "Failed to persist pruned profile state during load", error);
            }
            return reconciled;
        }
        try {
            boolean lsposedShared = exportToSharedPreferences(context, state, content);
            exportToSharedTmp(context, content, lsposedShared, false);
        } catch (Throwable error) {
            android.util.Log.w("SpoofMyDevice", "Shared profile export failed during load", error);
        }
        return state;
    }

    public State removePackageAssignment(Context context, String packageName) throws Exception {
        if (context == null || packageName == null || packageName.trim().isEmpty()) {
            return null;
        }
        synchronized (STATE_IO_LOCK) {
            File storeFile = getStoreFile(context);
            if (!storeFile.exists()) {
                return null;
            }
            State current = parse(readFile(storeFile));
            State updated = removePackageConfig(current, packageName);
            if (updated != current) {
                saveLocked(context, updated, false);
            }
            return updated;
        }
    }

    public State pruneUninstalledAssignments(Context context, Set<String> installedPackages) throws Exception {
        if (context == null || installedPackages == null || installedPackages.isEmpty()) {
            return null;
        }
        synchronized (STATE_IO_LOCK) {
            File storeFile = getStoreFile(context);
            if (!storeFile.exists()) {
                return null;
            }
            State current = parse(readFile(storeFile));
            State pruned = pruneAssignments(current, installedPackages);
            if (pruned != current) {
                saveLocked(context, pruned, false);
            }
            return pruned;
        }
    }

    public State pruneUninstalledPackages(Context context) throws Exception {
        if (context == null) {
            return null;
        }
        synchronized (STATE_IO_LOCK) {
            File storeFile = getStoreFile(context);
            if (!storeFile.exists()) {
                return null;
            }
            State current = parse(readFile(storeFile));
            State pruned = pruneMissingViaPackageManager(context, current);
            if (pruned != current) {
                saveLocked(context, pruned, false);
            }
            return pruned;
        }
    }

    /** Removes a single uninstalled package from assignments and safe-mode list. */
    public static State removePackageConfig(State state, String packageName) {
        if (state == null || packageName == null) {
            return state;
        }
        String normalized = packageName.trim();
        if (normalized.isEmpty()) {
            return state;
        }
        Map<String, String> assignments = state.getAssignments();
        boolean assignmentChanged = assignments.remove(normalized) != null;

        Map<String, String> globalProperties = state.getGlobalProperties();
        boolean safeModeChanged = removeFromSafeModePackages(globalProperties, normalized);

        if (!assignmentChanged && !safeModeChanged) {
            return state;
        }
        return new State(state.getProfiles(), assignments, globalProperties);
    }

    /** Removes any configured packages absent from installedPackages; no-op if installedPackages is empty. */
    public static State pruneAssignments(State state, Set<String> installedPackages) {
        if (state == null || installedPackages == null || installedPackages.isEmpty()) {
            return state;
        }
        Map<String, String> originalAssignments = state.getAssignments();
        Map<String, String> filteredAssignments = new LinkedHashMap<>();
        boolean assignmentChanged = false;
        for (Map.Entry<String, String> entry : originalAssignments.entrySet()) {
            String pkg = entry.getKey();
            if (pkg != null && installedPackages.contains(pkg)) {
                filteredAssignments.put(pkg, entry.getValue());
            } else {
                assignmentChanged = true;
            }
        }

        Map<String, String> globalProperties = state.getGlobalProperties();
        boolean safeModeChanged = retainSafeModePackages(globalProperties, installedPackages);

        if (!assignmentChanged && !safeModeChanged) {
            return state;
        }
        return new State(state.getProfiles(), filteredAssignments, globalProperties);
    }

    private static State pruneMissingViaPackageManager(Context context, State state) {
        if (context == null || state == null) {
            return state;
        }
        Map<String, String> assignments = state.getAssignments();
        List<String> safeModePackages = parseSafeModePackages(
            state.getGlobalProperties().get(ConfigManager.KEY_SAFE_MODE_PACKAGES)
        );
        if (assignments.isEmpty() && safeModePackages.isEmpty()) {
            return state;
        }
        PackageManager pm;
        try {
            pm = context.getPackageManager();
            if (pm == null || !isPackageInstalled(pm, context.getPackageName())) {
                return state;
            }
        } catch (Throwable ignored) {
            return state;
        }

        Set<String> presentPackages = new LinkedHashSet<>();
        Set<String> candidates = new LinkedHashSet<>(assignments.keySet());
        candidates.addAll(safeModePackages);
        for (String pkg : candidates) {
            if (pkg == null || pkg.trim().isEmpty()) {
                continue;
            }
            if (isPackageInstalledOrUncertain(pm, pkg)) {
                presentPackages.add(pkg);
            }
        }
        if (presentPackages.size() == candidates.size()) {
            return state;
        }
        if (presentPackages.isEmpty()) {
            // Every configured package was verified missing via NameNotFoundException while self exists.
            Map<String, String> globalProperties = state.getGlobalProperties();
            globalProperties.remove(ConfigManager.KEY_SAFE_MODE_PACKAGES);
            return new State(state.getProfiles(), new LinkedHashMap<String, String>(), globalProperties);
        }
        return pruneAssignments(state, presentPackages);
    }

    private static boolean isPackageInstalled(PackageManager pm, String packageName) {
        if (pm == null || packageName == null || packageName.isEmpty()) {
            return false;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0));
            } else {
                pm.getApplicationInfo(packageName, 0);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPackageInstalledOrUncertain(PackageManager pm, String packageName) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0));
            } else {
                pm.getApplicationInfo(packageName, 0);
            }
            return true;
        } catch (PackageManager.NameNotFoundException uninstalled) {
            return false;
        } catch (Throwable transientError) {
            // Preserve assignments on transient Binder/PM failures rather than deleting them.
            return true;
        }
    }

    private static List<String> parseSafeModePackages(String raw) {
        List<String> result = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return result;
        }
        for (String part : raw.split("[,\\n]")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !result.contains(trimmed)) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private static boolean removeFromSafeModePackages(Map<String, String> globalProperties, String packageName) {
        String raw = globalProperties.get(ConfigManager.KEY_SAFE_MODE_PACKAGES);
        List<String> packages = parseSafeModePackages(raw);
        if (!packages.remove(packageName)) {
            return false;
        }
        if (packages.isEmpty()) {
            globalProperties.remove(ConfigManager.KEY_SAFE_MODE_PACKAGES);
        } else {
            globalProperties.put(ConfigManager.KEY_SAFE_MODE_PACKAGES, joinCsv(packages));
        }
        return true;
    }

    private static boolean retainSafeModePackages(Map<String, String> globalProperties, Set<String> installedPackages) {
        String raw = globalProperties.get(ConfigManager.KEY_SAFE_MODE_PACKAGES);
        List<String> original = parseSafeModePackages(raw);
        if (original.isEmpty()) {
            return false;
        }
        List<String> kept = new ArrayList<>();
        for (String pkg : original) {
            if (installedPackages.contains(pkg)) {
                kept.add(pkg);
            }
        }
        if (kept.size() == original.size()) {
            return false;
        }
        if (kept.isEmpty()) {
            globalProperties.remove(ConfigManager.KEY_SAFE_MODE_PACKAGES);
        } else {
            globalProperties.put(ConfigManager.KEY_SAFE_MODE_PACKAGES, joinCsv(kept));
        }
        return true;
    }

    private static String joinCsv(List<String> values) {
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(values.get(index));
        }
        return builder.toString();
    }

    public void save(Context context, State state) throws Exception {
        synchronized (STATE_IO_LOCK) { saveLocked(context, state, true); }
    }

    private void saveLocked(Context context, State state, boolean requireSharedPublication) throws Exception {
        if (state.getProfiles().isEmpty()) {
            throw new IllegalArgumentException("At least one profile is required.");
        }

        JSONObject root = new JSONObject();
        root.put("version", FORMAT_VERSION);

        JSONArray profiles = new JSONArray();
        for (Profile profile : state.getProfiles()) {
            JSONObject profileJson = new JSONObject();
            profileJson.put("id", profile.getId());
            profileJson.put("name", profile.getName());
            profileJson.put("content", profile.getContent());
            profiles.put(profileJson);
        }
        root.put("profiles", profiles);
        root.put("assignments", toJsonObject(state.getAssignments()));
        root.put("globalProperties", toJsonObject(state.getGlobalProperties()));

        File storeFile = getStoreFile(context);
        String jsonString = root.toString(2);
        AtomicProfileStateWriter.write(storeFile, jsonString, false);

        boolean lsposedShared = exportToSharedPreferences(context, state, jsonString);
        exportToSharedTmp(context, jsonString, lsposedShared, requireSharedPublication);

        try {
            context.sendBroadcast(new Intent(ConfigManager.ACTION_CONFIG_CHANGED));
        } catch (Throwable ignored) {
        }
    }

    private void exportToSharedTmp(
        Context context,
        String jsonString,
        boolean lsposedShared,
        boolean requireSharedPublication
    ) throws Exception {
        if (jsonString == null || jsonString.isEmpty()) {
            return;
        }
        boolean publishedToLsposed = false;
        if (lsposedShared) {
            File sharedDirectory = SharedProfileLocation.directory();
            if (sharedDirectory != null) {
                try {
                    File sharedFile = new File(sharedDirectory, FILE_NAME);
                    AtomicProfileStateWriter.write(sharedFile, jsonString, true);
                    String verified = readFile(sharedFile);
                    if (jsonString.equals(verified)) {
                        publishedToLsposed = true;
                    }
                } catch (Exception unavailable) {
                    android.util.Log.w("SpoofMyDevice", "LSPosed shared state publication unavailable", unavailable);
                }
            }
        }
        File targetFile = new File("/data/local/tmp/spoofmydevice", FILE_NAME);
        try {
            SharedProfileStatePublisher.publish(targetFile, jsonString, context.getCacheDir(),
                (target, content) -> AtomicProfileStateWriter.write(target, content, true),
                (source, target) -> {
                    File rootStage = new File(target.getParentFile(), source.getName() + ".new");
                    String script = "mkdir -p " + quotePath(target.getParent())
                        + " && cat " + quotePath(source.getAbsolutePath()) + " > " + quotePath(rootStage.getAbsolutePath())
                        + " && cmp -s " + quotePath(source.getAbsolutePath()) + " " + quotePath(getStoreFile(context).getAbsolutePath())
                        + " && chmod 666 " + quotePath(rootStage.getAbsolutePath())
                        + " && mv -f " + quotePath(rootStage.getAbsolutePath()) + " " + quotePath(target.getAbsolutePath());
                    Process export = Runtime.getRuntime().exec(new String[]{"su", "-c", script});
                    if (!export.waitFor(3, TimeUnit.SECONDS)) {
                        export.destroy();
                        throw new java.io.IOException("Root profile export timed out");
                    }
                    if (export.exitValue() != 0) throw new java.io.IOException("Root profile export failed; shared state was not updated");
                });
        } catch (Exception mirrorFailure) {
            // Only fail save when LSPosed is active and neither shared destination could be written.
            if (requireSharedPublication && lsposedShared && !publishedToLsposed) {
                throw mirrorFailure;
            }
            android.util.Log.w("SpoofMyDevice", "Legacy shared mirror update skipped: " + mirrorFailure.getMessage());
        }
    }

    private static String quotePath(String path) { return "'" + path.replace("'", "'\\''") + "'"; }

    public File getStoreFile(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }

    public static String buildFullConfig(Profile profile, Map<String, String> globalProperties) {
        if (profile == null) {
            return null;
        }
        StringBuilder content = new StringBuilder(profile.getContent().trim());
        if (globalProperties != null && !globalProperties.isEmpty()) {
            content.append("\n\n# Global runtime options\n");
            for (Map.Entry<String, String> entry : globalProperties.entrySet()) {
                content.append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
            }
        }
        return content.toString();
    }

    private boolean exportToSharedPreferences(Context context, State state, String jsonString) {
        if (context == null || state == null) {
            return false;
        }
        boolean lsposedShared = false;
        try {
            SharedPreferences preferences;
            try {
                // LSPosed redirects this supported mode to a module-owned shared directory.
                preferences = context.getSharedPreferences("app_profiles", Context.MODE_WORLD_READABLE);
                lsposedShared = true;
            } catch (SecurityException inactiveModule) {
                SharedProfileLocation.use(null);
                preferences = context.getSharedPreferences("app_profiles", Context.MODE_PRIVATE);
            }
            exportToSinglePreferences(preferences, state, jsonString);
            // The companion's app class loader does not expose Xposed API classes.
            // Use the actual framework preference file selected by LSPosed instead.
            if (lsposedShared) {
                try {
                    java.lang.reflect.Field fileField = preferences.getClass().getDeclaredField("mFile");
                    fileField.setAccessible(true);
                    File preferencesFile = (File) fileField.get(preferences);
                    if (preferencesFile != null && preferencesFile.getParentFile() != null) {
                        SharedProfileLocation.use(preferencesFile.getParentFile());
                        AtomicProfileStateWriter.write(new File(context.getCacheDir(), "smd_export_location.txt"),
                            preferencesFile.getAbsolutePath(), false);
                    }
                } catch (Throwable unavailable) {
                    android.util.Log.w("SpoofMyDevice", "Shared preference file location unavailable", unavailable);
                }
            }
        } catch (Throwable ignored) {
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                Context deContext = context.createDeviceProtectedStorageContext();
                if (deContext != null) {
                    exportToSinglePreferences(deContext.getSharedPreferences("app_profiles", Context.MODE_PRIVATE), state, jsonString);
                }
            } catch (Throwable ignored) {
            }
        }

        try {
            File dataDir = new File(context.getApplicationInfo().dataDir);
            dataDir.setReadable(true, false);
            dataDir.setExecutable(true, false);

            File filesDir = context.getFilesDir();
            if (filesDir != null) {
                filesDir.setReadable(true, false);
                filesDir.setExecutable(true, false);
                File storeFile = getStoreFile(context);
                if (storeFile.exists()) {
                    storeFile.setReadable(true, false);
                }
            }

            File spDir = new File(dataDir, "shared_prefs");
            if (spDir.exists()) {
                spDir.setReadable(true, false);
                spDir.setExecutable(true, false);
                File spFile = new File(spDir, "app_profiles.xml");
                if (spFile.exists()) {
                    spFile.setReadable(true, false);
                }
            }
        } catch (Throwable ignored) {
        }
        return lsposedShared;
    }

    private void exportToSinglePreferences(SharedPreferences sp, State state, String jsonString) {
        if (sp == null) {
            return;
        }
        SharedPreferences.Editor editor = sp.edit();
        editor.clear();
        editor.putString("json_state", jsonString);

        String defaultProfileId = state.getGlobalProperties().get(ConfigManager.KEY_DEFAULT_PROFILE_ID);
        if (defaultProfileId != null) {
            Profile defaultProfile = state.findProfile(defaultProfileId);
            if (defaultProfile != null) {
                editor.putString("default_config", buildFullConfig(defaultProfile, state.getGlobalProperties()));
            }
        }

        for (Map.Entry<String, String> entry : state.getAssignments().entrySet()) {
            Profile profile = state.findProfile(entry.getValue());
            if (profile != null) {
                editor.putString("pkg_" + entry.getKey(), buildFullConfig(profile, state.getGlobalProperties()));
            }
        }
        editor.commit();
    }

    public static String readStateContent(Context context) {
        if (context == null) {
            return null;
        }
        try {
            return readFile(new File(context.getFilesDir(), FILE_NAME));
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String resolveConfig(Context context, String packageName) {
        if (context == null || packageName == null || packageName.trim().isEmpty()) {
            return null;
        }
        try {
            State state = parse(readFile(new File(context.getFilesDir(), FILE_NAME)));
            String profileId = state.getAssignments().get(packageName);
            if (profileId == null) {
                profileId = state.getGlobalProperties().get(ConfigManager.KEY_DEFAULT_PROFILE_ID);
                if (profileId == null) {
                    return null;
                }
            }
            Profile profile = state.findProfile(profileId);
            if (profile == null) {
                return null;
            }
            return buildFullConfig(profile, state.getGlobalProperties());
        } catch (Exception exception) {
            return null;
        }
    }

    private static State parse(String content) throws Exception {
        JSONObject root = new JSONObject(content);
        if (root.getInt("version") != FORMAT_VERSION) {
            throw new IllegalStateException("Unsupported app profile format.");
        }

        List<Profile> profiles = new ArrayList<>();
        JSONArray profilesJson = root.getJSONArray("profiles");
        for (int index = 0; index < profilesJson.length(); index++) {
            JSONObject profileJson = profilesJson.getJSONObject(index);
            profiles.add(
                new Profile(
                    profileJson.getString("id"),
                    profileJson.getString("name"),
                    profileJson.getString("content")
                )
            );
        }
        if (profiles.isEmpty()) {
            throw new IllegalStateException("No profiles are stored.");
        }

        return new State(
            profiles,
            toStringMap(root.getJSONObject("assignments")),
            toStringMap(root.getJSONObject("globalProperties"))
        );
    }

    private static JSONObject toJsonObject(Map<String, String> values) throws Exception {
        JSONObject result = new JSONObject();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            result.put(entry.getKey(), entry.getValue());
        }
        return result;
    }

    private static Map<String, String> toStringMap(JSONObject object) throws Exception {
        Map<String, String> result = new LinkedHashMap<>();
        java.util.Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            result.put(key, object.getString(key));
        }
        return result;
    }

    private static String readFile(File file) throws Exception {
        if (!file.exists()) {
            throw new IllegalStateException("App profile store does not exist.");
        }
        byte[] bytes = new byte[(int) file.length()];
        try (FileInputStream inputStream = new FileInputStream(file)) {
            int offset = 0;
            while (offset < bytes.length) {
                int read = inputStream.read(bytes, offset, bytes.length - offset);
                if (read < 0) {
                    break;
                }
                offset += read;
            }
            return new String(bytes, 0, offset, StandardCharsets.UTF_8);
        }
    }

    private static void moveGlobalProperty(
        Map<String, String> profileProperties,
        Map<String, String> globalProperties,
        String key
    ) {
        String value = profileProperties.remove(key);
        if (value != null) {
            globalProperties.put(key, value);
        }
    }

    public static final class Profile {
        private final String id;
        private final String name;
        private final String content;

        public Profile(String id, String name, String content) {
            if (id == null || id.trim().isEmpty()) {
                throw new IllegalArgumentException("Profile id is required.");
            }
            if (name == null || name.trim().isEmpty()) {
                throw new IllegalArgumentException("Profile name is required.");
            }
            this.id = id;
            this.name = name.trim();
            this.content = content;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getContent() {
            return content;
        }
    }

    public static final class State {
        private final List<Profile> profiles;
        private final Map<String, String> assignments;
        private final Map<String, String> globalProperties;

        public State(
            List<Profile> profiles,
            Map<String, String> assignments,
            Map<String, String> globalProperties
        ) {
            this.profiles = new ArrayList<>(profiles);
            this.assignments = new LinkedHashMap<>(assignments);
            this.globalProperties = new LinkedHashMap<>(globalProperties);
        }

        public List<Profile> getProfiles() {
            return new ArrayList<>(profiles);
        }

        public Map<String, String> getAssignments() {
            return new LinkedHashMap<>(assignments);
        }

        public Map<String, String> getGlobalProperties() {
            return new LinkedHashMap<>(globalProperties);
        }

        public Profile findProfile(String profileId) {
            for (Profile profile : profiles) {
                if (profile.getId().equals(profileId)) {
                    return profile;
                }
            }
            return null;
        }
    }
}
