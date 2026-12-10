package com.devicespooflab.hooks.data;

import android.content.Context;
import android.os.Build;
import android.telephony.TelephonyManager;
import android.util.DisplayMetrics;

import com.devicespooflab.hooks.R;
import com.devicespooflab.hooks.utils.AtomicProfileStateWriter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

public class DevicePresetCatalog {

    private static final String CACHE_NAME = "remote_device_presets.json";
    private static final String CACHE_KEY_SOURCE_URL = "sourceUrl";
    private static final String CACHE_KEY_UPDATED_AT = "updatedAt";
    private static final String CACHE_KEY_PRESETS = "presets";
    private static final String CURRENT_DEVICE_PRESET_ID = "current_device";
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 12000;

    private static final Object MEMORY_CACHE_LOCK = new Object();
    private static String memoryCachePath;
    private static long memoryCacheModified = -1L;
    private static long memoryCacheLength = -1L;
    private static List<DevicePreset> memoryCachedRemotePresets;
    private static CacheInfo memoryCacheInfo;

    public static final class CacheInfo {
        private final int presetCount;
        private final long updatedAtMillis;
        private final String sourceUrl;

        public CacheInfo(int presetCount, long updatedAtMillis, String sourceUrl) {
            this.presetCount = Math.max(0, presetCount);
            this.updatedAtMillis = Math.max(0L, updatedAtMillis);
            this.sourceUrl = sourceUrl == null ? "" : sourceUrl;
        }

        public int getPresetCount() {
            return presetCount;
        }

        public long getUpdatedAtMillis() {
            return updatedAtMillis;
        }

        public String getSourceUrl() {
            return sourceUrl;
        }

        public boolean hasCache() {
            return presetCount > 0;
        }
    }

    public static final class RefreshResult {
        private final List<DevicePreset> presets;
        private final int remoteCount;
        private final boolean updatedFromNetwork;
        private final long updatedAtMillis;
        private final String sourceUrl;

        public RefreshResult(
            List<DevicePreset> presets,
            int remoteCount,
            boolean updatedFromNetwork,
            long updatedAtMillis,
            String sourceUrl
        ) {
            this.presets = presets;
            this.remoteCount = Math.max(0, remoteCount);
            this.updatedFromNetwork = updatedFromNetwork;
            this.updatedAtMillis = Math.max(0L, updatedAtMillis);
            this.sourceUrl = sourceUrl == null ? "" : sourceUrl;
        }

        public List<DevicePreset> getPresets() {
            return presets;
        }

        public int getRemoteCount() {
            return remoteCount;
        }

        public boolean isUpdatedFromNetwork() {
            return updatedFromNetwork;
        }

        public long getUpdatedAtMillis() {
            return updatedAtMillis;
        }

        public String getSourceUrl() {
            return sourceUrl;
        }
    }

    public List<DevicePreset> load(Context context) {
        List<DevicePreset> cachedPresets = loadFromCache(context);
        return withCurrentDevicePreset(context, cachedPresets);
    }

    public boolean hasCachedPresets(Context context) {
        return readCacheInfo(context).hasCache();
    }

    public CacheInfo readCacheInfo(Context context) {
        if (context == null) {
            return new CacheInfo(0, 0L, "");
        }
        File cacheFile = getCacheFile(context);
        synchronized (MEMORY_CACHE_LOCK) {
            if (isMemoryCacheValidLocked(cacheFile) && memoryCacheInfo != null) {
                return memoryCacheInfo;
            }
        }
        return readCacheInfoFromFile(cacheFile);
    }

    public List<DevicePreset> refreshRemote(Context context, String sourceUrl) {
        return refreshRemoteDetailed(context, sourceUrl).getPresets();
    }

    public RefreshResult refreshRemoteDetailed(Context context, String sourceUrl) {
        String normalizedSource = sourceUrl == null ? "" : sourceUrl.trim();
        try {
            JSONArray normalizedArray = fetchRemotePresetArray(normalizedSource);
            List<DevicePreset> presets = parsePresetArray(normalizedArray);
            if (!presets.isEmpty()) {
                long updatedAt = System.currentTimeMillis();
                File cacheFile = getCacheFile(context);
                writeCacheToFile(cacheFile, normalizedSource, normalizedArray, updatedAt);
                CacheInfo info = new CacheInfo(presets.size(), updatedAt, normalizedSource);
                updateMemoryCache(cacheFile, presets, info);
                return new RefreshResult(
                    withCurrentDevicePreset(context, presets),
                    presets.size(),
                    true,
                    updatedAt,
                    normalizedSource
                );
            }
        } catch (Exception ignored) {
        }
        List<DevicePreset> cached = loadFromCache(context);
        CacheInfo existing = readCacheInfo(context);
        return new RefreshResult(
            withCurrentDevicePreset(context, cached),
            existing.getPresetCount(),
            false,
            existing.getUpdatedAtMillis(),
            existing.getSourceUrl()
        );
    }

    public List<DevicePreset> localizeCurrentDevicePreset(Context context, List<DevicePreset> presets) {
        return withCurrentDevicePreset(context, presets);
    }

    private List<DevicePreset> loadFromCache(Context context) {
        File cacheFile = getCacheFile(context);
        synchronized (MEMORY_CACHE_LOCK) {
            if (isMemoryCacheValidLocked(cacheFile) && memoryCachedRemotePresets != null) {
                return new ArrayList<>(memoryCachedRemotePresets);
            }
        }
        List<DevicePreset> parsed = loadPresetsFromFile(cacheFile);
        CacheInfo info = readCacheInfoFromFile(cacheFile);
        if (cacheFile.isFile()) {
            updateMemoryCache(cacheFile, parsed, info);
        }
        return parsed;
    }

    static List<DevicePreset> loadPresetsFromFile(File cacheFile) {
        if (cacheFile == null || !cacheFile.isFile()) {
            return Collections.emptyList();
        }
        try (InputStream inputStream = new FileInputStream(cacheFile)) {
            JSONArray array = extractPresetArrayStatic(readFullyStatic(inputStream));
            return new DevicePresetCatalog().parsePresetArray(array);
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    static CacheInfo readCacheInfoFromFile(File cacheFile) {
        if (cacheFile == null || !cacheFile.isFile()) {
            return new CacheInfo(0, 0L, "");
        }
        try (InputStream inputStream = new FileInputStream(cacheFile)) {
            String raw = readFullyStatic(inputStream);
            String trimmed = raw == null ? "" : raw.trim();
            if (trimmed.isEmpty()) {
                return new CacheInfo(0, 0L, "");
            }
            if (trimmed.startsWith("[")) {
                JSONArray array = new JSONArray(trimmed);
                return new CacheInfo(array.length(), cacheFile.lastModified(), "");
            }
            JSONObject payload = new JSONObject(trimmed);
            JSONArray presets = payload.optJSONArray(CACHE_KEY_PRESETS);
            int count = presets == null ? 0 : presets.length();
            long updatedAt = payload.optLong(CACHE_KEY_UPDATED_AT, cacheFile.lastModified());
            String sourceUrl = payload.optString(CACHE_KEY_SOURCE_URL, "");
            return new CacheInfo(count, updatedAt, sourceUrl);
        } catch (Exception ignored) {
            return new CacheInfo(0, 0L, "");
        }
    }

    static void writeCacheToFile(File cacheFile, String sourceUrl, JSONArray array, long updatedAtMillis) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put(CACHE_KEY_SOURCE_URL, sourceUrl == null ? "" : sourceUrl);
        payload.put(CACHE_KEY_UPDATED_AT, updatedAtMillis);
        payload.put(CACHE_KEY_PRESETS, array);
        AtomicProfileStateWriter.write(cacheFile, payload.toString(2), false);
    }

    private static boolean isMemoryCacheValidLocked(File cacheFile) {
        return cacheFile != null
            && cacheFile.isFile()
            && cacheFile.getAbsolutePath().equals(memoryCachePath)
            && cacheFile.lastModified() == memoryCacheModified
            && cacheFile.length() == memoryCacheLength;
    }

    private static void updateMemoryCache(File cacheFile, List<DevicePreset> presets, CacheInfo info) {
        if (cacheFile == null || !cacheFile.isFile()) {
            return;
        }
        synchronized (MEMORY_CACHE_LOCK) {
            memoryCachePath = cacheFile.getAbsolutePath();
            memoryCacheModified = cacheFile.lastModified();
            memoryCacheLength = cacheFile.length();
            memoryCachedRemotePresets = Collections.unmodifiableList(new ArrayList<>(presets));
            memoryCacheInfo = info;
        }
    }

    private static JSONArray extractPresetArrayStatic(String rawJson) throws Exception {
        String trimmed = rawJson == null ? "" : rawJson.trim();
        if (trimmed.startsWith("[")) {
            return new JSONArray(trimmed);
        }
        JSONObject payload = new JSONObject(trimmed);
        JSONArray presets = payload.optJSONArray(CACHE_KEY_PRESETS);
        return presets == null ? new JSONArray() : presets;
    }

    private static String readFullyStatic(InputStream inputStream) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            output.write(buffer, 0, read);
        }
        return output.toString(StandardCharsets.UTF_8.name());
    }

    private File getCacheFile(Context context) {
        return new File(context.getFilesDir(), CACHE_NAME);
    }

    private List<DevicePreset> withCurrentDevicePreset(Context context, List<DevicePreset> source) {
        ArrayList<DevicePreset> merged = new ArrayList<>();
        merged.add(createCurrentDevicePreset(context));
        if (source != null) {
            for (DevicePreset preset : source) {
                if (preset == null || CURRENT_DEVICE_PRESET_ID.equals(preset.getId())) {
                    continue;
                }
                merged.add(preset);
            }
        }
        return merged;
    }

    private DevicePreset createCurrentDevicePreset(Context context) {
        DeviceProfile profile = new DeviceProfile();
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();

        profile.setBrand(Build.BRAND);
        profile.setManufacturer(Build.MANUFACTURER);
        profile.setModel(Build.MODEL);
        profile.setProductName(Build.PRODUCT);
        profile.setDeviceCode(Build.DEVICE);
        profile.setBoard(Build.BOARD);
        profile.setHardware(Build.HARDWARE);
        profile.setBuildFingerprint(Build.FINGERPRINT);
        profile.setBuildId(Build.ID);
        profile.setBuildDisplayId(Build.DISPLAY);
        profile.setBuildIncremental(Build.VERSION.INCREMENTAL);
        profile.setBuildRelease(Build.VERSION.RELEASE);
        profile.setBuildSdk(Build.VERSION.SDK_INT);
        String realDescription = readSystemProperty("ro.build.description");
        if (realDescription.isEmpty()) {
            realDescription = String.format(Locale.US, "%s-%s %s %s %s %s",
                Build.PRODUCT, Build.TYPE, Build.VERSION.RELEASE, Build.ID, Build.VERSION.INCREMENTAL, Build.TAGS);
        }
        profile.setBuildDescription(realDescription);
        profile.setBuildFlavor(Build.PRODUCT + "-" + Build.TYPE);
        profile.setBuildProduct(Build.PRODUCT);
        profile.setBuildCharacteristics(isTablet(metrics) ? "tablet" : "nosdcard");
        profile.setScreenWidth(metrics.widthPixels);
        profile.setScreenHeight(metrics.heightPixels);
        profile.setScreenDensity(metrics.densityDpi);
        profile.setTimezone(TimeZone.getDefault().getID());
        profile.setLocale(Locale.getDefault().toLanguageTag());
        profile.setUserAgent(buildDefaultUserAgent(profile));
        profile.setBootloader(Build.BOOTLOADER);
        profile.setCpuAbi(Build.CPU_ABI);
        profile.setCpuAbiList(joinAbis(Build.SUPPORTED_ABIS));
        profile.setCpuAbiList64(joinAbis(Build.SUPPORTED_64_BIT_ABIS));
        profile.setCpuAbiList32(joinAbis(Build.SUPPORTED_32_BIT_ABIS));
        profile.setSocModel(readBuildField("SOC_MODEL"));
        profile.setSocManufacturer(readBuildField("SOC_MANUFACTURER"));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            profile.setSecurityPatch(Build.VERSION.SECURITY_PATCH);
        }

        try {
            TelephonyManager telephonyManager = context.getSystemService(TelephonyManager.class);
            if (telephonyManager != null) {
                profile.setOperatorAlpha(telephonyManager.getNetworkOperatorName());
                profile.setOperatorNumeric(telephonyManager.getNetworkOperator());
                profile.setSimOperatorAlpha(telephonyManager.getSimOperatorName());
                profile.setSimOperatorNumeric(telephonyManager.getSimOperator());
                profile.setSimCountryIso(telephonyManager.getSimCountryIso());
            }
        } catch (Throwable ignored) {
        }

        profile.applyFallbacks();
        return new DevicePreset(
            CURRENT_DEVICE_PRESET_ID,
            context.getString(R.string.preset_current_device_brand),
            firstNonBlank(profile.getModel(), context.getString(R.string.preset_current_device_model)),
            context.getString(R.string.preset_current_device_summary),
            profile
        );
    }

    private JSONArray extractPresetArray(String rawJson) throws Exception {
        String trimmed = rawJson == null ? "" : rawJson.trim();
        if (trimmed.startsWith("[")) {
            return new JSONArray(trimmed);
        }
        JSONObject payload = new JSONObject(trimmed);
        JSONArray presets = payload.optJSONArray(CACHE_KEY_PRESETS);
        return presets == null ? new JSONArray() : presets;
    }

    private JSONArray fetchRemotePresetArray(String sourceUrl) throws Exception {
        String apiUrl = toGithubContentsApiUrl(sourceUrl);
        JSONArray normalizedArray = new JSONArray();
        Set<String> seenIds = new HashSet<>();

        readJsonFilesFromApiUrl(apiUrl, normalizedArray, seenIds, true);
        return normalizedArray;
    }

    private void readJsonFilesFromApiUrl(String apiUrl, JSONArray normalizedArray, Set<String> seenIds, boolean lookForPresetsDir) {
        try {
            JSONArray contents = new JSONArray(readUrl(apiUrl));
            String presetsDirUrl = null;

            for (int index = 0; index < contents.length(); index++) {
                JSONObject item = contents.getJSONObject(index);
                String type = item.optString("type");
                String name = item.optString("name");

                if ("file".equalsIgnoreCase(type) && name.toLowerCase(Locale.US).endsWith(".json")) {
                    String downloadUrl = item.optString("download_url");
                    if (downloadUrl != null && !downloadUrl.trim().isEmpty()) {
                        try {
                            JSONObject sourceJson = new JSONObject(readUrl(downloadUrl));
                            JSONObject normalized = normalizePresetJson(name, sourceJson);
                            String id = normalized.optString("id");
                            if (seenIds.add(id)) {
                                normalizedArray.put(normalized);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                } else if (lookForPresetsDir && "dir".equalsIgnoreCase(type) && "presets".equalsIgnoreCase(name)) {
                    presetsDirUrl = item.optString("url");
                }
            }

            if (lookForPresetsDir) {
                if (presetsDirUrl != null && !presetsDirUrl.trim().isEmpty()) {
                    readJsonFilesFromApiUrl(presetsDirUrl, normalizedArray, seenIds, false);
                } else if (normalizedArray.length() == 0 && !apiUrl.contains("/contents/presets")) {
                    String fallbackPresetsUrl = buildSubdirApiUrl(apiUrl, "presets");
                    readJsonFilesFromApiUrl(fallbackPresetsUrl, normalizedArray, seenIds, false);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private String buildSubdirApiUrl(String baseApiUrl, String subdir) {
        int queryIndex = baseApiUrl.indexOf('?');
        if (queryIndex != -1) {
            String path = baseApiUrl.substring(0, queryIndex);
            String query = baseApiUrl.substring(queryIndex);
            return path + "/" + subdir + query;
        }
        return baseApiUrl + "/" + subdir;
    }

    private JSONObject normalizePresetJson(String fileName, JSONObject sourceJson) throws Exception {
        String fileBaseName = fileName.replaceFirst("(?i)\\.json$", "").trim();
        JSONObject profileJson = sourceJson.optJSONObject("profile");
        if (profileJson == null) {
            profileJson = sourceJson;
        }

        String manufacturer = firstNonBlank(
            profileJson.optString("manufacturer"),
            profileJson.optString("brand")
        );
        String model = firstNonBlank(
            profileJson.optString("model"),
            fileBaseName
        );
        String brandLabel = firstNonBlank(sourceJson.optString("brandLabel"), manufacturer);
        String modelLabel = firstNonBlank(sourceJson.optString("modelLabel"), model);

        JSONObject normalized = new JSONObject();
        normalized.put("id", firstNonBlank(sourceJson.optString("id"), slugify(fileBaseName)));
        normalized.put("brandLabel", brandLabel);
        normalized.put("modelLabel", modelLabel);
        normalized.put("summary", firstNonBlank(sourceJson.optString("summary"), buildSummary(profileJson)));
        normalized.put("profile", profileJson);
        return normalized;
    }

    private List<DevicePreset> parsePresetArray(JSONArray array) {
        List<DevicePreset> presets = new ArrayList<>();
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.optJSONObject(index);
            if (item == null) {
                continue;
            }
            JSONObject profileJson = item.optJSONObject("profile");
            if (profileJson == null) {
                continue;
            }
            DeviceProfile profile = readProfile(profileJson);
            profile.applyFallbacks();
            presets.add(new DevicePreset(
                item.optString("id", slugify(item.optString("modelLabel"))),
                item.optString("brandLabel", firstNonBlank(profile.getManufacturer(), profile.getBrand())),
                item.optString("modelLabel", profile.getModel()),
                item.optString("summary"),
                profile
            ));
        }
        return presets;
    }

    private String toGithubContentsApiUrl(String sourceUrl) throws Exception {
        String trimmed = AppSettingsStore.DEFAULT_PRESET_SOURCE_URL.equals(sourceUrl)
            ? sourceUrl
            : sourceUrl.trim();
        if (trimmed.startsWith("https://api.github.com/repos/")) {
            if (trimmed.endsWith("/contents")) {
                return trimmed;
            }
            if (trimmed.contains("/contents/")) {
                return trimmed;
            }
        }

        String normalized = trimmed
            .replace("git@github.com:", "https://github.com/")
            .replace(".git", "");
        if (!normalized.startsWith("https://github.com/")) {
            throw new IllegalArgumentException("Only GitHub repository URLs are supported.");
        }

        String[] parts = normalized.substring("https://github.com/".length()).split("/");
        if (parts.length < 2) {
            throw new IllegalArgumentException("Invalid GitHub repository URL.");
        }

        String owner = parts[0];
        String repo = parts[1];
        StringBuilder builder = new StringBuilder("https://api.github.com/repos/")
            .append(owner)
            .append("/")
            .append(repo)
            .append("/contents");

        if (parts.length > 4 && "tree".equals(parts[2])) {
            String branch = parts[3];
            StringBuilder pathBuilder = new StringBuilder();
            for (int i = 4; i < parts.length; i++) {
                if (pathBuilder.length() > 0) {
                    pathBuilder.append("/");
                }
                pathBuilder.append(parts[i]);
            }
            builder.append("/").append(pathBuilder);
            builder.append("?ref=").append(URLEncoder.encode(branch, StandardCharsets.UTF_8.name()));
        }

        return builder.toString();
    }

    private String readUrl(String urlValue) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlValue).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "SpoofMyDevice");
        connection.setInstanceFollowRedirects(true);
        try (InputStream inputStream = connection.getInputStream()) {
            return readFully(inputStream);
        } finally {
            connection.disconnect();
        }
    }

    private String readFully(InputStream inputStream) throws Exception {
        try (InputStream stream = inputStream;
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, read);
            }
            return outputStream.toString(StandardCharsets.UTF_8.name());
        }
    }

    private String buildSummary(JSONObject profileJson) {
        String soc = firstNonBlank(
            profileJson.optString("socModel"),
            profileJson.optString("boardPlatform")
        );
        String release = firstNonBlank(profileJson.optString("buildRelease"), "Android");
        if (soc.isEmpty()) {
            return "Android " + release;
        }
        return soc + " - Android " + release;
    }

    private String buildDefaultUserAgent(DeviceProfile profile) {
        return String.format(
            Locale.US,
            "Mozilla/5.0 (Linux; Android %s; %s) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
            firstNonBlank(profile.getBuildRelease(), String.valueOf(Build.VERSION.SDK_INT)),
            firstNonBlank(profile.getModel(), "Android")
        );
    }

    private boolean isTablet(DisplayMetrics metrics) {
        if (metrics == null || metrics.densityDpi <= 0) {
            return false;
        }
        int smallestWidthDp = Math.round((Math.min(metrics.widthPixels, metrics.heightPixels) * 160f) / metrics.densityDpi);
        return smallestWidthDp >= 600;
    }

    private String joinAbis(String[] abis) {
        if (abis == null || abis.length == 0) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String abi : abis) {
            if (abi == null || abi.trim().isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(abi.trim());
        }
        return builder.toString();
    }

    private String readBuildField(String fieldName) {
        try {
            Object value = Build.class.getField(fieldName).get(null);
            return value instanceof String ? (String) value : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private String readSystemProperty(String key) {
        try {
            Class<?> clazz = Class.forName("android.os.SystemProperties");
            Object value = clazz.getMethod("get", String.class, String.class).invoke(null, key, "");
            return value instanceof String ? (String) value : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private String slugify(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.US);
        return normalized.replace(" ", "_").replace("-", "_");
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private DeviceProfile readProfile(JSONObject jsonObject) {
        DeviceProfile profile = new DeviceProfile();
        profile.setBrand(jsonObject.optString("brand"));
        profile.setManufacturer(jsonObject.optString("manufacturer"));
        profile.setModel(jsonObject.optString("model"));
        profile.setProductName(jsonObject.optString("productName"));
        profile.setDeviceCode(jsonObject.optString("deviceCode"));
        profile.setBoard(jsonObject.optString("board"));
        profile.setHardware(jsonObject.optString("hardware"));
        profile.setBoardPlatform(jsonObject.optString("boardPlatform"));
        profile.setBuildFingerprint(jsonObject.optString("buildFingerprint"));
        profile.setBuildId(jsonObject.optString("buildId"));
        profile.setBuildDisplayId(jsonObject.optString("buildDisplayId"));
        profile.setBuildIncremental(jsonObject.optString("buildIncremental"));
        profile.setBuildRelease(jsonObject.optString("buildRelease"));
        profile.setBuildSdk(jsonObject.optInt("buildSdk"));
        profile.setSecurityPatch(jsonObject.optString("securityPatch"));
        profile.setBuildDescription(jsonObject.optString("buildDescription"));
        profile.setBuildFlavor(jsonObject.optString("buildFlavor"));
        profile.setBuildProduct(jsonObject.optString("buildProduct"));
        profile.setBuildCharacteristics(jsonObject.optString("buildCharacteristics"));
        profile.setScreenWidth(jsonObject.optInt("screenWidth"));
        profile.setScreenHeight(jsonObject.optInt("screenHeight"));
        profile.setScreenDensity(jsonObject.optInt("screenDensity"));
        profile.setOperatorAlpha(jsonObject.optString("operatorAlpha"));
        profile.setOperatorNumeric(jsonObject.optString("operatorNumeric"));
        profile.setSimOperatorAlpha(jsonObject.optString("simOperatorAlpha"));
        profile.setSimOperatorNumeric(jsonObject.optString("simOperatorNumeric"));
        profile.setSimCountryIso(jsonObject.optString("simCountryIso"));
        profile.setTimezone(jsonObject.optString("timezone"));
        profile.setLocale(jsonObject.optString("locale"));
        profile.setUserAgent(jsonObject.optString("userAgent"));
        profile.setSerialNumber(jsonObject.optString("serialNumber"));
        profile.setBootloader(jsonObject.optString("bootloader"));
        profile.setAndroidId(jsonObject.optString("androidId"));
        profile.setCpuAbi(jsonObject.optString("cpuAbi"));
        profile.setCpuAbiList(jsonObject.optString("cpuAbiList"));
        profile.setCpuAbiList64(jsonObject.optString("cpuAbiList64"));
        profile.setCpuAbiList32(jsonObject.optString("cpuAbiList32"));
        profile.setSocModel(jsonObject.optString("socModel"));
        profile.setSocManufacturer(jsonObject.optString("socManufacturer"));
        profile.setBaseband(jsonObject.optString("baseband"));
        profile.setBuildUser(jsonObject.optString("buildUser"));
        profile.setBuildHost(jsonObject.optString("buildHost"));
        profile.setBuildDateUtc(jsonObject.optString("buildDateUtc"));
        profile.setBuildDate(jsonObject.optString("buildDate"));
        profile.setGnssModel(jsonObject.optString("gnssModel"));
        profile.setGnssYear(jsonObject.optInt("gnssYear", 0));
        profile.setGpuVendor(jsonObject.optString("gpuVendor"));
        profile.setGpuRenderer(jsonObject.optString("gpuRenderer"));
        profile.setGlVersion(jsonObject.optString("glVersion"));
        profile.setGlslVersion(jsonObject.optString("glslVersion"));
        profile.setVulkanVersion(jsonObject.optString("vulkanVersion"));
        profile.setVulkanDriverVersion(jsonObject.optString("vulkanDriverVersion"));
        profile.setVulkanLevel(jsonObject.optInt("vulkanLevel", 1));
        profile.setCpuHardware(jsonObject.optString("cpuHardware"));
        profile.setCpuCores(jsonObject.optInt("cpuCores", 8));
        JSONObject hardware = jsonObject.optJSONObject("hardwareProperties");
        if (hardware != null) {
            java.util.Map<String, String> entries = new java.util.LinkedHashMap<>();
            java.util.Iterator<String> keys = hardware.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (ConfigFileManager.isHardwareProperty(key)) entries.put(key, hardware.optString(key));
            }
            profile.setHardwareProperties(entries);
        }
        return profile;
    }
}
