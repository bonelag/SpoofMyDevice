package com.devicespooflab.hooks.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.Cursor
import android.graphics.Bitmap
import android.media.MediaDrm
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.drawable.toBitmap
import com.devicespooflab.hooks.MainActivity
import com.devicespooflab.hooks.R
import com.devicespooflab.hooks.data.AppProfileStore
import com.devicespooflab.hooks.data.AppProfileSession
import com.devicespooflab.hooks.data.AppSettingsStore
import com.devicespooflab.hooks.data.ConfigFileManager
import com.devicespooflab.hooks.data.DevicePreset
import com.devicespooflab.hooks.data.DevicePresetCatalog
import com.devicespooflab.hooks.data.DeviceProfile
import com.devicespooflab.hooks.utils.ConfigManager
import com.devicespooflab.hooks.utils.RandomGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.LinkedHashMap
import java.util.Locale
import java.util.UUID

class SpoofAppState(val activity: AppCompatActivity) {

    private val configFileManager = ConfigFileManager()
    private val appProfileStore = AppProfileStore(configFileManager)
    private val presetCatalog = DevicePresetCatalog()

    var initialized by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var initError by mutableStateOf<String?>(null)
        private set
    var presets by mutableStateOf<List<DevicePreset>>(emptyList())
        private set
    var presetCacheCount by mutableStateOf(0)
        private set
    var presetCacheUpdatedAt by mutableStateOf(0L)
        private set
    var refreshingPresets by mutableStateOf(false)
        private set
    var loadedConfig by mutableStateOf<ConfigFileManager.LoadedConfig?>(null)
        private set
    var profileState by mutableStateOf<AppProfileStore.State?>(null)
        private set
    var activeProfileId by mutableStateOf<String?>(null)
        private set
    var hideSystemAppsInAppSettings by mutableStateOf(true)
        private set
    var installedApps by mutableStateOf(cachedInstalledApps.orEmpty())
        private set
    var installedAppsLoaded by mutableStateOf(cachedInstalledApps != null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var themeMode by mutableStateOf(AppSettingsStore.getThemeMode(activity))
        private set
    var languageMode by mutableStateOf(AppSettingsStore.getLanguageMode(activity))
        private set
    var systemColorsEnabled by mutableStateOf(AppSettingsStore.isSystemColorEnabled(activity))
        private set
    var colorStyle by mutableStateOf(AppSettingsStore.getColorStyle(activity))
        private set
    var uiStyle by mutableStateOf(AppSettingsStore.getUiStyle(activity))
        private set
    var autoRandomizeIdentifiersEnabled by mutableStateOf(AppSettingsStore.isAutoRandomizeIdentifiersEnabled(activity))
        private set

    val editor = ProfileEditorState()

    fun updateThemeMode(value: String) {
        AppSettingsStore.setThemeMode(activity, value)
        themeMode = AppSettingsStore.getThemeMode(activity)
    }

    fun updateLanguageMode(value: String) {
        AppSettingsStore.setLanguageMode(activity, value)
        languageMode = AppSettingsStore.getLanguageMode(activity)
        presets = presetCatalog.localizeCurrentDevicePreset(localizedContext(), presets)
    }

    fun updateSystemColors(enabled: Boolean) {
        AppSettingsStore.setSystemColorEnabled(activity, enabled)
        systemColorsEnabled = enabled
    }

    fun updateColorStyle(value: String) {
        AppSettingsStore.setColorStyle(activity, value)
        colorStyle = AppSettingsStore.getColorStyle(activity)
    }

    fun updateUiStyle(value: String) {
        AppSettingsStore.setUiStyle(activity, value)
        uiStyle = AppSettingsStore.getUiStyle(activity)
    }

    fun updateAutoRandomizeIdentifiers(enabled: Boolean) {
        AppSettingsStore.setAutoRandomizeIdentifiersEnabled(activity, enabled)
        autoRandomizeIdentifiersEnabled = AppSettingsStore.isAutoRandomizeIdentifiersEnabled(activity)
    }

    suspend fun initialize() {
        if (initialized || loading) {
            return
        }
        loading = true
        initError = null
        var ready = false
        try {
            val result = withContext(Dispatchers.IO) {
                val localizedContext = localizedContext()
                val loadedPresets = presetCatalog.load(localizedContext)
                val cacheInfo = presetCatalog.readCacheInfo(activity)
                val storedProfiles = AppProfileSession.ensureLoaded(
                    activity,
                    appProfileStore,
                    loadedPresets,
                    localizedContext.getString(R.string.profile_default_name),
                )
                val profile = storedProfiles.profiles.first()
                val config = configFileManager.loadContent(
                    appProfileStore.getStoreFile(activity),
                    profile.content,
                    loadedPresets,
                )
                InitBundle(loadedPresets, cacheInfo, storedProfiles, config)
            }
            presets = result.presets
            presetCacheCount = result.cacheInfo.presetCount
            presetCacheUpdatedAt = result.cacheInfo.updatedAtMillis
            profileState = result.profiles
            loadedConfig = result.config
            activeProfileId = result.profiles.profiles.first().id
            editor.reset(result.config)
            initialized = true
            ready = true
        } catch (error: Throwable) {
            val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
            initError = detail
            message = detail
        } finally {
            loading = false
        }
    }

    suspend fun saveEditor(profileName: String): String? {
        val storedProfiles = profileState ?: return null
        val profileId = activeProfileId ?: return null
        val currentConfig = loadedConfig ?: return null
        val normalizedProfileName = profileName.trim()
        if (normalizedProfileName.isEmpty()) {
            return null
        }
        loading = true
        try {
            val result = withContext(Dispatchers.IO) {
                val extraProperties = editor.buildExtraProperties(currentConfig.extraProperties).toMutableMap()
                extraProperties.remove(ConfigManager.KEY_APPLY_SCREEN_METRICS)
                extraProperties.remove(ConfigManager.KEY_SAFE_MODE_PACKAGES)
                val content = configFileManager.render(
                    editor.buildProfile(currentConfig.profile),
                    extraProperties,
                    editor.selectedPresetId,
                    editor.customMode,
                )
                val profiles = storedProfiles.profiles.map { profile ->
                    if (profile.id == profileId) {
                        AppProfileStore.Profile(
                            profile.id,
                            normalizedProfileName,
                            content,
                        )
                    } else {
                        profile
                    }
                }
                val updatedState = AppProfileStore.State(
                    profiles,
                    storedProfiles.assignments,
                    storedProfiles.globalProperties,
                )
                appProfileStore.save(activity, updatedState)
                AppProfileSession.update(updatedState)
                val config = configFileManager.loadContent(
                    appProfileStore.getStoreFile(activity),
                    content,
                    presets,
                )
                updatedState to config
            }
            profileState = result.first
            loadedConfig = result.second
            editor.reset(result.second)
            val profileName = result.first.findProfile(profileId)?.name.orEmpty()
            message = localizedContext().getString(R.string.profile_saved, profileName)
            return profileId
        } catch (exception: Exception) {
            message = localizedContext().getString(R.string.save_failed) + " " + exception.message
            return null
        } finally {
            loading = false
        }
    }

    suspend fun selectProfile(profileId: String): Boolean {
        return loadProfile(profileId)
    }

    suspend fun createProfile(name: String): String? {
        val storedProfiles = profileState ?: return null
        val currentConfig = loadedConfig ?: return null
        val profileName = name.trim()
        if (profileName.isEmpty()) {
            return null
        }
        loading = true
        try {
            val result = withContext(Dispatchers.IO) {
                val extraProperties = editor.buildExtraProperties(currentConfig.extraProperties).toMutableMap()
                extraProperties.remove(ConfigManager.KEY_APPLY_SCREEN_METRICS)
                extraProperties.remove(ConfigManager.KEY_SAFE_MODE_PACKAGES)
                val content = configFileManager.render(
                    editor.buildProfile(currentConfig.profile),
                    extraProperties,
                    editor.selectedPresetId,
                    editor.customMode,
                )
                val profile = AppProfileStore.Profile(UUID.randomUUID().toString(), profileName, content)
                val profiles = storedProfiles.profiles + profile
                val updatedState = AppProfileStore.State(
                    profiles,
                    storedProfiles.assignments,
                    storedProfiles.globalProperties,
                )
                appProfileStore.save(activity, updatedState)
                AppProfileSession.update(updatedState)
                val config = configFileManager.loadContent(
                    appProfileStore.getStoreFile(activity),
                    content,
                    presets,
                )
                Triple(updatedState, profile.id, config)
            }
            profileState = result.first
            activeProfileId = result.second
            loadedConfig = result.third
            editor.reset(result.third)
            message = localizedContext().getString(R.string.profile_created, profileName)
            return result.second
        } catch (exception: Exception) {
            message = localizedContext().getString(R.string.save_failed) + " " + exception.message
            return null
        } finally {
            loading = false
        }
    }

    fun assignedProfileName(packageName: String): String? {
        val storedProfiles = profileState ?: return null
        val profileId = storedProfiles.assignments[packageName] ?: return null
        return storedProfiles.findProfile(profileId)?.name
    }

    fun profileAssignmentCount(profileId: String): Int {
        return profileState?.assignments?.values?.count { it == profileId } ?: 0
    }

    fun defaultProfileId(): String? {
        return profileState?.globalProperties?.get(ConfigManager.KEY_DEFAULT_PROFILE_ID)
    }

    suspend fun setDefaultProfile(profileId: String?) {
        val storedProfiles = profileState ?: return
        loading = true
        try {
            val updatedState = withContext(Dispatchers.IO) {
                val globalProperties = LinkedHashMap(storedProfiles.globalProperties)
                if (profileId == null) {
                    globalProperties.remove(ConfigManager.KEY_DEFAULT_PROFILE_ID)
                } else {
                    globalProperties[ConfigManager.KEY_DEFAULT_PROFILE_ID] = profileId
                }
                val state = AppProfileStore.State(
                    storedProfiles.profiles,
                    storedProfiles.assignments,
                    globalProperties,
                )
                appProfileStore.save(activity, state)
                AppProfileSession.update(state)
                state
            }
            profileState = updatedState
            val profileName = profileId?.let { storedProfiles.findProfile(it)?.name.orEmpty() }
            message = if (profileId != null && profileName != null) {
                localizedContext().getString(R.string.profile_default_set_message, profileName)
            } else {
                localizedContext().getString(R.string.profile_default_removed_message)
            }
        } catch (exception: Exception) {
            message = localizedContext().getString(R.string.save_failed) + " " + exception.message
        } finally {
            loading = false
        }
    }

    suspend fun deleteProfile(profileId: String): Boolean {
        val storedProfiles = profileState ?: return false
        if (storedProfiles.profiles.size <= 1) {
            return false
        }
        val profile = storedProfiles.findProfile(profileId) ?: return false
        loading = true
        try {
            val updatedState = withContext(Dispatchers.IO) {
                val profiles = storedProfiles.profiles.filterNot { it.id == profileId }
                val assignments = LinkedHashMap(storedProfiles.assignments).apply {
                    entries.removeAll { it.value == profileId }
                }
                val globalProperties = LinkedHashMap(storedProfiles.globalProperties)
                if (globalProperties[ConfigManager.KEY_DEFAULT_PROFILE_ID] == profileId) {
                    globalProperties.remove(ConfigManager.KEY_DEFAULT_PROFILE_ID)
                }
                val state = AppProfileStore.State(
                    profiles,
                    assignments,
                    globalProperties,
                )
                appProfileStore.save(activity, state)
                AppProfileSession.update(state)
                state
            }
            profileState = updatedState
            if (activeProfileId == profileId) {
                loadProfile(updatedState.profiles.first().id)
            }
            message = localizedContext().getString(R.string.profile_deleted, profile.name)
            return true
        } catch (exception: Exception) {
            message = localizedContext().getString(R.string.profile_delete_failed) + " " + exception.message
            return false
        } finally {
            loading = false
        }
    }

    fun toggleSystemAppsInAppSettings() {
        hideSystemAppsInAppSettings = !hideSystemAppsInAppSettings
    }

    suspend fun ensureInstalledAppsLoaded() {
        if (installedAppsLoaded) {
            return
        }
        installedApps = loadInstalledApps()
        installedAppsLoaded = true
    }

    suspend fun refreshInstalledApps() {
        installedAppsMutex.withLock {
            cachedInstalledApps = null
        }
        installedAppsLoaded = false
        installedApps = loadInstalledApps()
        installedAppsLoaded = true
    }

    suspend fun reloadProfileState(profileId: String? = activeProfileId) {
        val storedProfiles = AppProfileSession.current() ?: return
        profileState = storedProfiles
        if (profileId != null && storedProfiles.findProfile(profileId) != null) {
            loadProfile(profileId)
        }
    }

    suspend fun reconcileUninstalledApps() {
        if (!initialized) {
            return
        }
        val previousAssignments = profileState?.assignments
        val updated = withContext(Dispatchers.IO) {
            runCatching { appProfileStore.pruneUninstalledPackages(activity) }.getOrNull()
        }
        if (updated != null) {
            AppProfileSession.update(updated)
            profileState = updated
        } else {
            AppProfileSession.current()?.let { profileState = it }
        }
        val cacheInfo = withContext(Dispatchers.IO) { presetCatalog.readCacheInfo(activity) }
        if (cacheInfo.updatedAtMillis != presetCacheUpdatedAt || cacheInfo.presetCount != presetCacheCount) {
            val reloadedPresets = withContext(Dispatchers.IO) { presetCatalog.load(localizedContext()) }
            presets = reloadedPresets
            presetCacheCount = cacheInfo.presetCount
            presetCacheUpdatedAt = cacheInfo.updatedAtMillis
        }
        val assignmentsChanged = updated != null && previousAssignments != updated.assignments
        if (installedAppsLoaded && (assignmentsChanged || cachedInstalledApps == null)) {
            refreshInstalledApps()
        }
    }

    private suspend fun loadProfile(profileId: String): Boolean {
        val storedProfiles = profileState ?: return false
        val profile = storedProfiles.findProfile(profileId) ?: return false
        val config = withContext(Dispatchers.IO) {
            configFileManager.loadContent(
                appProfileStore.getStoreFile(activity),
                profile.content,
                presets,
            )
        }
        activeProfileId = profile.id
        loadedConfig = config
        editor.reset(config)
        return true
    }

    suspend fun populatePresetsIfCacheEmpty() {
        if (!initialized || presetCacheCount > 0 || refreshingPresets) {
            return
        }
        refreshRemotePresets(userInitiated = false)
    }

    suspend fun refreshRemotePresets(userInitiated: Boolean) {
        if (refreshingPresets) {
            return
        }
        refreshingPresets = true
        try {
            val sourceUrl = AppSettingsStore.getPresetSourceUrl(activity)
            val result = withContext(Dispatchers.IO) {
                presetCatalog.refreshRemoteDetailed(localizedContext(), sourceUrl)
            }
            if (result.presets.isNotEmpty()) {
                presets = result.presets
            }
            presetCacheCount = result.remoteCount
            presetCacheUpdatedAt = result.updatedAtMillis
            if (userInitiated) {
                message = if (result.isUpdatedFromNetwork) {
                    localizedContext().getString(R.string.settings_preset_updated_count, result.remoteCount)
                } else {
                    localizedContext().getString(R.string.settings_preset_source_empty)
                }
            }
        } catch (_: Throwable) {
            if (userInitiated) {
                message = localizedContext().getString(R.string.settings_preset_source_failed)
            }
        } finally {
            refreshingPresets = false
        }
    }

    fun presetCacheSummary(context: Context): String {
        if (refreshingPresets) {
            return context.getString(R.string.settings_preset_updating)
        }
        if (presetCacheCount <= 0) {
            return context.getString(R.string.settings_preset_cache_empty)
        }
        val formattedTime = if (presetCacheUpdatedAt > 0L) {
            SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(presetCacheUpdatedAt))
        } else {
            "-"
        }
        return context.getString(R.string.settings_preset_cache_summary, presetCacheCount, formattedTime)
    }

    suspend fun updatePresetSource(sourceUrl: String) {
        AppSettingsStore.setPresetSourceUrl(activity, sourceUrl)
        refreshRemotePresets(true)
    }

    suspend fun updateScreenMetrics(enabled: Boolean) {
        val storedProfiles = profileState ?: return
        val globalProperties = LinkedHashMap(storedProfiles.globalProperties)
        globalProperties[ConfigManager.KEY_APPLY_SCREEN_METRICS] = enabled.toString()
        val updatedState = AppProfileStore.State(
            storedProfiles.profiles,
            storedProfiles.assignments,
            globalProperties,
        )
        withContext(Dispatchers.IO) {
            appProfileStore.save(activity, updatedState)
            AppProfileSession.update(updatedState)
        }
        profileState = updatedState
    }

    fun isScreenMetricsEnabled(): Boolean {
        val value = profileState?.globalProperties?.get(ConfigManager.KEY_APPLY_SCREEN_METRICS)
        return value == "1" || value.equals("true", true)
    }

    fun safeModePackages(): Set<String> {
        val value = profileState?.globalProperties?.get(ConfigManager.KEY_SAFE_MODE_PACKAGES).orEmpty()
        return value.split(',', '\n').map(String::trim).filter(String::isNotEmpty).toSet()
    }

    suspend fun updateSafeModePackages(packageNames: Set<String>) {
        val storedProfiles = profileState ?: return
        val globalProperties = LinkedHashMap(storedProfiles.globalProperties)
        if (packageNames.isEmpty()) {
            globalProperties.remove(ConfigManager.KEY_SAFE_MODE_PACKAGES)
        } else {
            globalProperties[ConfigManager.KEY_SAFE_MODE_PACKAGES] = packageNames.joinToString(",")
        }
        val updatedState = AppProfileStore.State(
            storedProfiles.profiles,
            storedProfiles.assignments,
            globalProperties,
        )
        withContext(Dispatchers.IO) {
            appProfileStore.save(activity, updatedState)
            AppProfileSession.update(updatedState)
        }
        profileState = updatedState
    }

    suspend fun loadInstalledApps(): List<SafeAppEntry> = installedAppsMutex.withLock {
        cachedInstalledApps?.let { return it }
        return withContext(Dispatchers.IO) {
            val packageManager = activity.packageManager
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstalledPackages(0)
            }
            val installedPackageNames = packages.mapTo(HashSet(packages.size)) { it.packageName }
            if (installedPackageNames.isNotEmpty()) {
                val pruned = runCatching {
                    appProfileStore.pruneUninstalledAssignments(activity, installedPackageNames)
                }.getOrNull()
                if (pruned != null) {
                    AppProfileSession.update(pruned)
                    withContext(Dispatchers.Main) {
                        profileState = pruned
                    }
                }
            }
            packages.mapNotNull { packageInfo ->
                val applicationInfo = packageInfo.applicationInfo ?: return@mapNotNull null
                val packageName = packageInfo.packageName
                if (packageName == activity.packageName || packageName == "android") {
                    return@mapNotNull null
                }
                SafeAppEntry(
                    label = applicationInfo.loadLabel(packageManager).toString().ifBlank { packageName },
                    packageName = packageName,
                    versionName = packageInfo.versionName.orEmpty(),
                    systemApp = applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                    icon = applicationInfo.loadIcon(packageManager).toBitmap(96, 96),
                )
            }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                .also { cachedInstalledApps = it }
        }
    }

    suspend fun populateAdvancedDefaults() {
        val currentValues = withContext(Dispatchers.IO) {
            mapOf(
                ConfigManager.FIELD_ANDROID_ID to currentAndroidId(),
                ConfigManager.FIELD_IMEI to currentImei(),
                ConfigManager.FIELD_MEID to currentMeid(),
                ConfigManager.FIELD_IMSI to currentImsi(),
                ConfigManager.FIELD_ICCID to currentIccid(),
                ConfigManager.FIELD_PHONE_NUMBER to currentPhoneNumber(),
                ConfigManager.FIELD_GAID to currentGaid(),
                ConfigManager.FIELD_GSF_ID to currentGsfId(),
                ConfigManager.FIELD_MEDIA_DRM_ID to currentMediaDrmId(),
                ConfigManager.FIELD_APP_SET_ID to currentAppSetId(),
            )
        }
        currentValues.forEach { (fieldId, value) ->
            if (editor.advancedValues[fieldId].isNullOrBlank() && !value.isNullOrBlank()) {
                editor.advancedValues[fieldId] = value
            }
        }
    }

    fun presetLabel(presetId: String?): String {
        return presets.firstOrNull { it.id == presetId }?.displayName
            ?: localizedContext().getString(R.string.preset_unknown)
    }

    fun isModuleActivated(): Boolean {
        return (activity as? MainActivity)?.isModuleActivated() == true
    }

    fun consumeMessage() {
        message = null
    }

    private fun localizedContext(): Context {
        if (languageMode == AppSettingsStore.LANGUAGE_DEFAULT) {
            return activity
        }
        val locales = LocaleList.forLanguageTags(languageMode)
        val configuration = Configuration(activity.resources.configuration).apply {
            setLocales(locales)
            setLayoutDirection(locales[0])
        }
        return activity.createConfigurationContext(configuration)
    }

    @SuppressLint("MissingPermission")
    private fun currentImei(): String? = runCatching {
        val manager = activity.getSystemService(TelephonyManager::class.java) ?: return null
        manager.imei
    }.getOrNull()

    @SuppressLint("HardwareIds")
    private fun currentAndroidId(): String? = Settings.Secure.getString(
        activity.contentResolver,
        Settings.Secure.ANDROID_ID,
    )

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun currentMeid(): String? = runCatching {
        val manager = activity.getSystemService(TelephonyManager::class.java) ?: return null
        manager.meid
    }.getOrNull()

    @SuppressLint("HardwareIds", "MissingPermission")
    private fun currentImsi(): String? = runCatching {
        activity.getSystemService(TelephonyManager::class.java)?.subscriberId
    }.getOrNull()

    @SuppressLint("MissingPermission")
    private fun currentIccid(): String? = runCatching {
        activity.getSystemService(SubscriptionManager::class.java)
            ?.activeSubscriptionInfoList
            ?.firstOrNull()
            ?.iccId
    }.getOrNull()

    @SuppressLint("HardwareIds", "MissingPermission")
    @Suppress("DEPRECATION")
    private fun currentPhoneNumber(): String? = runCatching {
        activity.getSystemService(TelephonyManager::class.java)?.line1Number
    }.getOrNull()

    private fun currentGsfId(): String? {
        var cursor: Cursor? = null
        return try {
            cursor = activity.contentResolver.query(
                Uri.parse("content://com.google.android.gsf.gservices"),
                null,
                null,
                arrayOf("android_id"),
                null,
            )
            if (cursor != null && cursor.moveToFirst() && cursor.columnCount >= 2) cursor.getString(1) else null
        } catch (_: Throwable) {
            null
        } finally {
            cursor?.close()
        }
    }

    private fun currentMediaDrmId(): String? = runCatching {
        val mediaDrm = MediaDrm(WIDEVINE_UUID)
        try {
            mediaDrm.getPropertyByteArray("deviceUniqueId").toHex()
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                mediaDrm.close()
            } else {
                @Suppress("DEPRECATION")
                mediaDrm.release()
            }
        }
    }.getOrNull()

    private fun currentGaid(): String? = runCatching {
        val clientClass = Class.forName("com.google.android.gms.ads.identifier.AdvertisingIdClient")
        val info = clientClass.getMethod("getAdvertisingIdInfo", Context::class.java).invoke(null, activity)
        info?.javaClass?.getMethod("getId")?.invoke(info) as? String
    }.getOrNull()

    private fun currentAppSetId(): String? = runCatching {
        val appSetClass = Class.forName("com.google.android.gms.appset.AppSet")
        val client = appSetClass.getMethod("getClient", Context::class.java).invoke(null, activity)
        val task = client.javaClass.getMethod("getAppSetIdInfo").invoke(client)
        val taskClass = Class.forName("com.google.android.gms.tasks.Task")
        val tasksClass = Class.forName("com.google.android.gms.tasks.Tasks")
        val info = tasksClass.getMethod("await", taskClass).invoke(null, task)
        info?.javaClass?.getMethod("getId")?.invoke(info) as? String
    }.getOrNull()

    private data class InitBundle(
        val presets: List<DevicePreset>,
        val cacheInfo: DevicePresetCatalog.CacheInfo,
        val profiles: AppProfileStore.State,
        val config: ConfigFileManager.LoadedConfig,
    )

    companion object {
        private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)
        private val installedAppsMutex = Mutex()

        @Volatile
        private var cachedInstalledApps: List<SafeAppEntry>? = null

        @JvmStatic
        fun invalidateInstalledAppsCache() {
            cachedInstalledApps = null
        }
    }
}

class ProfileEditorState {

    var selectedPresetId by mutableStateOf<String?>(null)
    var customMode by mutableStateOf(false)
    val values = mutableStateMapOf<String, String>()
    val advancedValues = mutableStateMapOf<String, String>()
    val enabledFields = mutableStateMapOf<String, Boolean>()

    fun reset(config: ConfigFileManager.LoadedConfig) {
        selectedPresetId = config.selectedPresetId
        customMode = config.isCustomMode
        loadProfile(config.profile)
        advancedValues[ConfigManager.FIELD_ANDROID_ID] = config.profile.androidId.orEmpty()
        advancedValues[ConfigManager.FIELD_SERIAL_NUMBER] = config.profile.serialNumber.orEmpty()
        advancedPropertyKeys.forEach { (fieldId, propertyKey) ->
            advancedValues[fieldId] = config.extraProperties[propertyKey].orEmpty()
        }
        allFields.forEach { fieldId ->
            val value = config.extraProperties[ConfigManager.getTogglePropertyKey(fieldId)]
            enabledFields[fieldId] = value == null || value == "1" || value.equals("true", true)
        }
    }

    fun selectPreset(preset: DevicePreset, randomizeIdentifiers: Boolean = false) {
        selectedPresetId = preset.id
        customMode = randomizeIdentifiers
        loadProfile(preset.profile)
        if (randomizeIdentifiers) {
            randomizeAll()
        }
    }

    fun setCustomMode(enabled: Boolean, presets: List<DevicePreset>) {
        customMode = enabled
        if (!enabled) {
            val preset = presets.firstOrNull { it.id == selectedPresetId } ?: presets.firstOrNull()
            if (preset != null) {
                selectPreset(preset)
            }
        }
    }

    fun buildProfile(baseProfile: DeviceProfile): DeviceProfile {
        return baseProfile.copy().apply {
            brand = value(ConfigManager.FIELD_BRAND)
            manufacturer = value(ConfigManager.FIELD_MANUFACTURER)
            model = value(ConfigManager.FIELD_MODEL)
            deviceCode = value(ConfigManager.FIELD_DEVICE)
            productName = value(ConfigManager.FIELD_PRODUCT)
            board = value(ConfigManager.FIELD_BOARD)
            hardware = value(ConfigManager.FIELD_HARDWARE)
            boardPlatform = value(ConfigManager.FIELD_BOARD_PLATFORM)
            buildRelease = value(ConfigManager.FIELD_ANDROID_RELEASE)
            buildSdk = value(ConfigManager.FIELD_SDK).toIntOrNull() ?: buildSdk
            securityPatch = value(ConfigManager.FIELD_SECURITY_PATCH)
            buildId = value(ConfigManager.FIELD_BUILD_ID)
            buildDisplayId = value(ConfigManager.FIELD_BUILD_DISPLAY_ID)
            buildIncremental = value(ConfigManager.FIELD_BUILD_INCREMENTAL)
            buildFingerprint = value(ConfigManager.FIELD_FINGERPRINT)
            screenWidth = value(ConfigManager.FIELD_SCREEN_WIDTH).toIntOrNull() ?: screenWidth
            screenHeight = value(ConfigManager.FIELD_SCREEN_HEIGHT).toIntOrNull() ?: screenHeight
            screenDensity = value(ConfigManager.FIELD_SCREEN_DENSITY).toIntOrNull() ?: screenDensity
            operatorAlpha = value(ConfigManager.FIELD_OPERATOR_ALPHA)
            operatorNumeric = value(ConfigManager.FIELD_OPERATOR_NUMERIC)
            simOperatorAlpha = value(ConfigManager.FIELD_SIM_OPERATOR_ALPHA).ifBlank { operatorAlpha }
            simOperatorNumeric = value(ConfigManager.FIELD_SIM_OPERATOR_NUMERIC).ifBlank { operatorNumeric }
            simCountryIso = value(ConfigManager.FIELD_SIM_COUNTRY)
            timezone = value(ConfigManager.FIELD_TIMEZONE)
            locale = value(ConfigManager.FIELD_LOCALE)
            androidId = advancedValue(ConfigManager.FIELD_ANDROID_ID)
            socModel = value(ConfigManager.FIELD_SOC_MODEL)
            socManufacturer = value(ConfigManager.FIELD_SOC_MANUFACTURER)
            bootloader = value(ConfigManager.FIELD_BOOTLOADER)
            baseband = value(ConfigManager.FIELD_BASEBAND)
            buildUser = value(ConfigManager.FIELD_BUILD_USER)
            buildHost = value(ConfigManager.FIELD_BUILD_HOST)
            buildDateUtc = value(ConfigManager.FIELD_BUILD_DATE_UTC)
            buildDate = value(ConfigManager.FIELD_BUILD_DATE)
            gnssModel = value(ConfigManager.FIELD_GNSS_MODEL)
            gnssYear = value(ConfigManager.FIELD_GNSS_YEAR).toIntOrNull() ?: gnssYear
            buildDescription = value(ConfigManager.FIELD_BUILD_DESCRIPTION)
            buildFlavor = value(ConfigManager.FIELD_BUILD_FLAVOR)
            buildProduct = value(ConfigManager.FIELD_BUILD_PRODUCT)
            buildCharacteristics = value(ConfigManager.FIELD_BUILD_CHARACTERISTICS)
            serialNumber = advancedValue(ConfigManager.FIELD_SERIAL_NUMBER)
            cpuAbi = value(ConfigManager.FIELD_CPU_ABI)
            cpuAbiList = value(ConfigManager.FIELD_CPU_ABI_LIST)
            cpuAbiList64 = value(ConfigManager.FIELD_CPU_ABI_LIST_64)
            cpuAbiList32 = value(ConfigManager.FIELD_CPU_ABI_LIST_32)
            userAgent = value(ConfigManager.FIELD_USER_AGENT)
            gpuVendor = value(ConfigManager.FIELD_GPU_VENDOR)
            gpuRenderer = value(ConfigManager.FIELD_GPU_RENDERER)
            glVersion = value(ConfigManager.FIELD_GL_VERSION)
            glslVersion = value(ConfigManager.FIELD_GLSL_VERSION)
            vulkanVersion = value(ConfigManager.FIELD_VULKAN_VERSION)
            vulkanDriverVersion = value(ConfigManager.FIELD_VULKAN_DRIVER_VERSION)
            vulkanLevel = value(ConfigManager.FIELD_VULKAN_LEVEL).toIntOrNull() ?: vulkanLevel
            cpuHardware = value(ConfigManager.FIELD_CPU_HARDWARE)
            cpuCores = value(ConfigManager.FIELD_CPU_CORES).toIntOrNull() ?: cpuCores
            val extraHardware = org.json.JSONObject(value(ConfigManager.FIELD_HARDWARE_PROPERTIES).ifBlank { "{}" })
            val parsedHardware = linkedMapOf<String, String>()
            extraHardware.keys().forEach { key ->
                val entry = extraHardware.getString(key)
                require(ConfigFileManager.isHardwareProperty(key) && key.matches(Regex("[A-Za-z0-9_.-]+"))) { "Invalid hardware property: $key" }
                require(!entry.contains('\n') && !entry.contains('\r') && !entry.contains('\u0000')) { "Hardware values must fit one line: $key" }
                parsedHardware[key] = entry
            }
            hardwareProperties = parsedHardware
        }
    }

    fun buildExtraProperties(baseProperties: Map<String, String>): Map<String, String> {
        val result = LinkedHashMap(baseProperties)
        advancedPropertyKeys.forEach { (fieldId, key) ->
            val value = advancedValues[fieldId].orEmpty().trim()
            if (value.isEmpty()) result.remove(key) else result[key] = value
        }
        allFields.forEach { fieldId ->
            val key = ConfigManager.getTogglePropertyKey(fieldId)
            if (enabledFields[fieldId] == false) result[key] = "false" else result.remove(key)
        }
        return result
    }

    fun randomize(fieldId: String) {
        advancedValues[fieldId] = when (fieldId) {
            ConfigManager.FIELD_ANDROID_ID -> RandomGenerator.generateAndroidId()
            ConfigManager.FIELD_SERIAL_NUMBER -> RandomGenerator.generateSerial()
            ConfigManager.FIELD_BOOT_ID -> RandomGenerator.generateBootId()
            ConfigManager.FIELD_IMEI -> RandomGenerator.generateIMEI()
            ConfigManager.FIELD_MEID -> RandomGenerator.generateMEID()
            ConfigManager.FIELD_IMSI -> RandomGenerator.generateIMSI()
            ConfigManager.FIELD_ICCID -> RandomGenerator.generateICCID()
            ConfigManager.FIELD_PHONE_NUMBER -> RandomGenerator.generatePhoneNumber()
            ConfigManager.FIELD_GAID -> RandomGenerator.generateGAID()
            ConfigManager.FIELD_OAID -> RandomGenerator.generateOAID()
            ConfigManager.FIELD_GSF_ID -> RandomGenerator.generateGSFId()
            ConfigManager.FIELD_MEDIA_DRM_ID -> RandomGenerator.generateMediaDrmId().toHex()
            ConfigManager.FIELD_APP_SET_ID -> RandomGenerator.generateGAID()
            ConfigManager.FIELD_WIFI_MAC -> RandomGenerator.generateMacAddress()
            ConfigManager.FIELD_WIFI_BSSID -> RandomGenerator.generateBssid()
            ConfigManager.FIELD_WIFI_SSID -> RandomGenerator.generateSsid()
            ConfigManager.FIELD_BLUETOOTH_MAC -> RandomGenerator.generateMacAddress()
            else -> return
        }
    }

    fun randomizeAll() {
        advancedFields.forEach(::randomize)
    }

    fun clearAdvanced() {
        advancedFields.forEach { advancedValues[it] = "" }
    }

    private fun loadProfile(profile: DeviceProfile) {
        values[ConfigManager.FIELD_BRAND] = profile.brand.orEmpty()
        values[ConfigManager.FIELD_MANUFACTURER] = profile.manufacturer.orEmpty()
        values[ConfigManager.FIELD_MODEL] = profile.model.orEmpty()
        values[ConfigManager.FIELD_DEVICE] = profile.deviceCode.orEmpty()
        values[ConfigManager.FIELD_PRODUCT] = profile.productName.orEmpty()
        values[ConfigManager.FIELD_BOARD] = profile.board.orEmpty()
        values[ConfigManager.FIELD_HARDWARE] = profile.hardware.orEmpty()
        values[ConfigManager.FIELD_BOARD_PLATFORM] = profile.boardPlatform.orEmpty()
        values[ConfigManager.FIELD_ANDROID_RELEASE] = profile.buildRelease.orEmpty()
        values[ConfigManager.FIELD_SDK] = profile.buildSdk.toString()
        values[ConfigManager.FIELD_SECURITY_PATCH] = profile.securityPatch.orEmpty()
        values[ConfigManager.FIELD_BUILD_ID] = profile.buildId.orEmpty()
        values[ConfigManager.FIELD_BUILD_DISPLAY_ID] = profile.buildDisplayId.orEmpty()
        values[ConfigManager.FIELD_BUILD_INCREMENTAL] = profile.buildIncremental.orEmpty()
        values[ConfigManager.FIELD_FINGERPRINT] = profile.buildFingerprint.orEmpty()
        values[ConfigManager.FIELD_SCREEN_WIDTH] = profile.screenWidth.toString()
        values[ConfigManager.FIELD_SCREEN_HEIGHT] = profile.screenHeight.toString()
        values[ConfigManager.FIELD_SCREEN_DENSITY] = profile.screenDensity.toString()
        values[ConfigManager.FIELD_OPERATOR_ALPHA] = profile.operatorAlpha.orEmpty()
        values[ConfigManager.FIELD_OPERATOR_NUMERIC] = profile.operatorNumeric.orEmpty()
        values[ConfigManager.FIELD_SIM_OPERATOR_ALPHA] = profile.simOperatorAlpha.orEmpty()
        values[ConfigManager.FIELD_SIM_OPERATOR_NUMERIC] = profile.simOperatorNumeric.orEmpty()
        values[ConfigManager.FIELD_SIM_COUNTRY] = profile.simCountryIso.orEmpty()
        values[ConfigManager.FIELD_TIMEZONE] = profile.timezone.orEmpty()
        values[ConfigManager.FIELD_LOCALE] = profile.locale.orEmpty()
        values[ConfigManager.FIELD_SOC_MODEL] = profile.socModel.orEmpty()
        values[ConfigManager.FIELD_SOC_MANUFACTURER] = profile.socManufacturer.orEmpty()
        values[ConfigManager.FIELD_BOOTLOADER] = profile.bootloader.orEmpty()
        values[ConfigManager.FIELD_BASEBAND] = profile.baseband.orEmpty()
        values[ConfigManager.FIELD_BUILD_USER] = profile.buildUser.orEmpty()
        values[ConfigManager.FIELD_BUILD_HOST] = profile.buildHost.orEmpty()
        values[ConfigManager.FIELD_BUILD_DATE_UTC] = profile.buildDateUtc.orEmpty()
        values[ConfigManager.FIELD_BUILD_DATE] = profile.buildDate.orEmpty()
        values[ConfigManager.FIELD_GNSS_MODEL] = profile.gnssModel.orEmpty()
        values[ConfigManager.FIELD_GNSS_YEAR] = if (profile.gnssYear > 0) profile.gnssYear.toString() else ""
        values[ConfigManager.FIELD_BUILD_DESCRIPTION] = profile.buildDescription.orEmpty()
        values[ConfigManager.FIELD_BUILD_FLAVOR] = profile.buildFlavor.orEmpty()
        values[ConfigManager.FIELD_BUILD_PRODUCT] = profile.buildProduct.orEmpty()
        values[ConfigManager.FIELD_BUILD_CHARACTERISTICS] = profile.buildCharacteristics.orEmpty()
        values[ConfigManager.FIELD_CPU_ABI] = profile.cpuAbi.orEmpty()
        values[ConfigManager.FIELD_CPU_ABI_LIST] = profile.cpuAbiList.orEmpty()
        values[ConfigManager.FIELD_CPU_ABI_LIST_64] = profile.cpuAbiList64.orEmpty()
        values[ConfigManager.FIELD_CPU_ABI_LIST_32] = profile.cpuAbiList32.orEmpty()
        values[ConfigManager.FIELD_USER_AGENT] = profile.userAgent.orEmpty()
        values[ConfigManager.FIELD_GPU_VENDOR] = profile.gpuVendor.orEmpty()
        values[ConfigManager.FIELD_GPU_RENDERER] = profile.gpuRenderer.orEmpty()
        values[ConfigManager.FIELD_GL_VERSION] = profile.glVersion.orEmpty()
        values[ConfigManager.FIELD_GLSL_VERSION] = profile.glslVersion.orEmpty()
        values[ConfigManager.FIELD_VULKAN_VERSION] = profile.vulkanVersion.orEmpty()
        values[ConfigManager.FIELD_VULKAN_DRIVER_VERSION] = profile.vulkanDriverVersion.orEmpty()
        values[ConfigManager.FIELD_VULKAN_LEVEL] = if (profile.vulkanLevel > 0) profile.vulkanLevel.toString() else "1"
        values[ConfigManager.FIELD_CPU_HARDWARE] = profile.cpuHardware.orEmpty()
        values[ConfigManager.FIELD_CPU_CORES] = if (profile.cpuCores > 0) profile.cpuCores.toString() else "8"
        values[ConfigManager.FIELD_HARDWARE_PROPERTIES] = org.json.JSONObject(profile.hardwareProperties).toString(2)
    }

    private fun value(fieldId: String): String = values[fieldId].orEmpty().trim()
    private fun advancedValue(fieldId: String): String = advancedValues[fieldId].orEmpty().trim()

    private data class InitBundle(
        val presets: List<DevicePreset>,
        val cacheInfo: DevicePresetCatalog.CacheInfo,
        val profiles: AppProfileStore.State,
        val config: ConfigFileManager.LoadedConfig,
    )

    companion object {
        val profileFields = listOf(
            ConfigManager.FIELD_BRAND,
            ConfigManager.FIELD_MANUFACTURER,
            ConfigManager.FIELD_MODEL,
            ConfigManager.FIELD_DEVICE,
            ConfigManager.FIELD_PRODUCT,
            ConfigManager.FIELD_BOARD,
            ConfigManager.FIELD_HARDWARE,
            ConfigManager.FIELD_BOARD_PLATFORM,
            ConfigManager.FIELD_ANDROID_RELEASE,
            ConfigManager.FIELD_SDK,
            ConfigManager.FIELD_SECURITY_PATCH,
            ConfigManager.FIELD_BUILD_ID,
            ConfigManager.FIELD_BUILD_DISPLAY_ID,
            ConfigManager.FIELD_BUILD_INCREMENTAL,
            ConfigManager.FIELD_FINGERPRINT,
            ConfigManager.FIELD_SCREEN_WIDTH,
            ConfigManager.FIELD_SCREEN_HEIGHT,
            ConfigManager.FIELD_SCREEN_DENSITY,
            ConfigManager.FIELD_OPERATOR_ALPHA,
            ConfigManager.FIELD_OPERATOR_NUMERIC,
            ConfigManager.FIELD_SIM_OPERATOR_ALPHA,
            ConfigManager.FIELD_SIM_OPERATOR_NUMERIC,
            ConfigManager.FIELD_SIM_COUNTRY,
            ConfigManager.FIELD_TIMEZONE,
            ConfigManager.FIELD_LOCALE,
            ConfigManager.FIELD_SOC_MODEL,
            ConfigManager.FIELD_SOC_MANUFACTURER,
            ConfigManager.FIELD_BOOTLOADER,
            ConfigManager.FIELD_BASEBAND,
            ConfigManager.FIELD_BUILD_USER,
            ConfigManager.FIELD_BUILD_HOST,
            ConfigManager.FIELD_BUILD_DATE_UTC,
            ConfigManager.FIELD_BUILD_DATE,
            ConfigManager.FIELD_GNSS_MODEL,
            ConfigManager.FIELD_GNSS_YEAR,
            ConfigManager.FIELD_BUILD_DESCRIPTION,
            ConfigManager.FIELD_BUILD_FLAVOR,
            ConfigManager.FIELD_BUILD_PRODUCT,
            ConfigManager.FIELD_BUILD_CHARACTERISTICS,
            ConfigManager.FIELD_CPU_ABI,
            ConfigManager.FIELD_CPU_ABI_LIST,
            ConfigManager.FIELD_CPU_ABI_LIST_64,
            ConfigManager.FIELD_CPU_ABI_LIST_32,
            ConfigManager.FIELD_USER_AGENT,
            ConfigManager.FIELD_GPU_VENDOR,
            ConfigManager.FIELD_GPU_RENDERER,
            ConfigManager.FIELD_GL_VERSION,
            ConfigManager.FIELD_GLSL_VERSION,
            ConfigManager.FIELD_VULKAN_VERSION,
            ConfigManager.FIELD_VULKAN_DRIVER_VERSION,
            ConfigManager.FIELD_VULKAN_LEVEL,
            ConfigManager.FIELD_CPU_HARDWARE,
            ConfigManager.FIELD_CPU_CORES,
        )
        val advancedFields = listOf(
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
        val allFields = profileFields + advancedFields
        val advancedPropertyKeys = mapOf(
            ConfigManager.FIELD_BOOT_ID to ConfigManager.KEY_SPOOF_BOOT_ID,
            ConfigManager.FIELD_IMEI to ConfigManager.KEY_SPOOF_IMEI,
            ConfigManager.FIELD_MEID to ConfigManager.KEY_SPOOF_MEID,
            ConfigManager.FIELD_IMSI to ConfigManager.KEY_SPOOF_IMSI,
            ConfigManager.FIELD_ICCID to ConfigManager.KEY_SPOOF_ICCID,
            ConfigManager.FIELD_PHONE_NUMBER to ConfigManager.KEY_SPOOF_PHONE_NUMBER,
            ConfigManager.FIELD_GAID to ConfigManager.KEY_SPOOF_GAID,
            ConfigManager.FIELD_OAID to ConfigManager.KEY_SPOOF_OAID,
            ConfigManager.FIELD_GSF_ID to ConfigManager.KEY_SPOOF_GSF_ID,
            ConfigManager.FIELD_MEDIA_DRM_ID to ConfigManager.KEY_SPOOF_MEDIA_DRM_ID,
            ConfigManager.FIELD_APP_SET_ID to ConfigManager.KEY_SPOOF_APP_SET_ID,
            ConfigManager.FIELD_WIFI_MAC to ConfigManager.KEY_SPOOF_WIFI_MAC,
            ConfigManager.FIELD_WIFI_BSSID to ConfigManager.KEY_SPOOF_WIFI_BSSID,
            ConfigManager.FIELD_WIFI_SSID to ConfigManager.KEY_SPOOF_WIFI_SSID,
            ConfigManager.FIELD_BLUETOOTH_MAC to ConfigManager.KEY_SPOOF_BLUETOOTH_MAC,
        )
    }
}

data class SafeAppEntry(
    val label: String,
    val packageName: String,
    val versionName: String,
    val systemApp: Boolean,
    val icon: Bitmap,
)

private fun ByteArray.toHex(): String = joinToString("") { byte -> "%02x".format(byte) }
