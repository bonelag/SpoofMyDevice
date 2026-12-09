package com.devicespooflab.hooks

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.graphics.drawable.toBitmap
import com.devicespooflab.hooks.data.AppProfileSession
import com.devicespooflab.hooks.data.AppProfileStore
import com.devicespooflab.hooks.data.AppSettingsStore
import com.devicespooflab.hooks.data.ConfigFileManager
import com.devicespooflab.hooks.ui.AppProfileAssignmentLoadingScreen
import com.devicespooflab.hooks.ui.AppProfileAssignmentScreen
import com.devicespooflab.hooks.ui.MiuixAppProfileAssignmentLoadingScreen
import com.devicespooflab.hooks.ui.MiuixAppProfileAssignmentScreen
import com.devicespooflab.hooks.ui.SpoofMyDeviceTheme
import com.devicespooflab.hooks.utils.ConfigManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit

class AppProfileAssignmentActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettingsStore.applyActivityTheme(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val targetPackage = intent.getStringExtra(EXTRA_PACKAGE_NAME)
        if (targetPackage.isNullOrBlank()) {
            finish()
            return
        }

        setContent {
            var screenState by remember { mutableStateOf<AssignmentScreenState?>(null) }
            var launching by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val useMiuix = AppSettingsStore.getUiStyle(this@AppProfileAssignmentActivity) == AppSettingsStore.UI_STYLE_MIUIX
            val profileEditorLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    AppProfileSession.current()?.let { profiles ->
                        screenState = screenState?.copy(profiles = profiles)
                    }
                }
            }

            LaunchedEffect(targetPackage) {
                screenState = loadAssignmentState(targetPackage)
            }

            SpoofMyDeviceTheme {
                val state = screenState
                if (state == null) {
                    if (useMiuix) {
                        MiuixAppProfileAssignmentLoadingScreen(onBack = ::finish)
                    } else {
                        AppProfileAssignmentLoadingScreen(onBack = ::finish)
                    }
                } else {
                    val assignedId = state.profiles.assignments[state.packageName]
                    val defaultProfileName = state.profiles.globalProperties[ConfigManager.KEY_DEFAULT_PROFILE_ID]?.let { id ->
                        state.profiles.profiles.find { it.id == id }?.name
                    }
                    val onSelect: (String?) -> Unit = { profileId ->
                        scope.launch {
                            val profiles = saveAssignment(state.packageName, profileId)
                            screenState = state.copy(profiles = profiles)
                            setResult(Activity.RESULT_OK)
                        }
                    }
                    val onLaunch: () -> Unit = {
                        if (!launching) {
                            launching = true
                            scope.launch {
                                try {
                                    val updated = saveAssignment(state.packageName, assignedId)
                                    screenState = state.copy(profiles = updated)
                                    setResult(Activity.RESULT_OK)
                                    forceStopAndLaunch(state.packageName)
                                } catch (error: Throwable) {
                                    Toast.makeText(
                                        this@AppProfileAssignmentActivity,
                                        error.message ?: getString(R.string.app_profile_launch_failed),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } finally {
                                    launching = false
                                }
                            }
                        }
                    }
                    val onCreate: () -> Unit = {
                        profileEditorLauncher.launch(
                            ProfileEditorActivity.createCreateIntent(this@AppProfileAssignmentActivity),
                        )
                    }

                    if (useMiuix) {
                        MiuixAppProfileAssignmentScreen(
                            label = state.label,
                            packageName = state.packageName,
                            icon = state.icon,
                            profiles = state.profiles.profiles,
                            assignedProfileId = assignedId,
                            defaultProfileName = defaultProfileName,
                            launching = launching,
                            onForceStopAndLaunch = onLaunch,
                            onProfileSelected = onSelect,
                            onCreateProfile = onCreate,
                            onBack = ::finish,
                        )
                    } else {
                        AppProfileAssignmentScreen(
                            label = state.label,
                            packageName = state.packageName,
                            icon = state.icon,
                            profiles = state.profiles.profiles,
                            assignedProfileId = assignedId,
                            defaultProfileName = defaultProfileName,
                            launching = launching,
                            onForceStopAndLaunch = onLaunch,
                            onProfileSelected = onSelect,
                            onCreateProfile = onCreate,
                            onBack = ::finish,
                        )
                    }
                }
            }
        }
    }

    private suspend fun forceStopAndLaunch(packageName: String) {
        val safePackage = packageName.trim()
        if (!SAFE_PACKAGE_REGEX.matches(safePackage)) {
            Toast.makeText(this, R.string.app_profile_launch_failed, Toast.LENGTH_SHORT).show()
            return
        }

        // 1. Force-stop via root if available, and also signal any hooked target process to exit cleanly.
        withContext(Dispatchers.IO) {
            runRootCommand("am force-stop '$safePackage'")
        }
        try {
            sendBroadcast(
                Intent(ConfigManager.ACTION_RESTART_APP)
                    .setPackage(safePackage)
                    .putExtra(ConfigManager.EXTRA_TARGET_PACKAGE, safePackage),
            )
        } catch (_: Throwable) {
        }

        // Allow Android to finish tearing down the previous process before cold-starting with the profile.
        delay(350)

        // 2. Launch the target app immediately in a fresh task.
        val launchIntent = packageManager.getLaunchIntentForPackage(safePackage)
            ?: packageManager.getLeanbackLaunchIntentForPackage(safePackage)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(launchIntent)
            return
        }

        val launchedViaRoot = withContext(Dispatchers.IO) {
            runRootCommand("monkey -p '$safePackage' -c android.intent.category.LAUNCHER 1")
        }
        if (!launchedViaRoot) {
            Toast.makeText(this, R.string.app_profile_launch_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun runRootCommand(command: String): Boolean {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
            val finished = process.waitFor(2, TimeUnit.SECONDS)
            if (!finished) {
                process.destroy()
                false
            } else {
                process.exitValue() == 0
            }
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun loadAssignmentState(packageName: String): AssignmentScreenState {
        return withContext(Dispatchers.IO) {
            val applicationInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
            val store = AppProfileStore(ConfigFileManager())
            AssignmentScreenState(
                label = applicationInfo.loadLabel(packageManager).toString().ifBlank { packageName },
                packageName = packageName,
                icon = applicationInfo.loadIcon(packageManager).toBitmap(96, 96),
                profiles = AppProfileSession.getOrLoad(this@AppProfileAssignmentActivity, store),
            )
        }
    }

    private suspend fun saveAssignment(packageName: String, profileId: String?): AppProfileStore.State {
        return withContext(Dispatchers.IO) {
            val store = AppProfileStore(ConfigFileManager())
            val state = AppProfileSession.getOrLoad(this@AppProfileAssignmentActivity, store)
            val assignments = LinkedHashMap(state.assignments)
            if (profileId == null) {
                assignments.remove(packageName)
            } else {
                assignments[packageName] = profileId
            }
            val updatedState = AppProfileStore.State(
                state.profiles,
                assignments,
                state.globalProperties,
            )
            store.save(this@AppProfileAssignmentActivity, updatedState)
            AppProfileSession.update(updatedState)
            updatedState
        }
    }

    private data class AssignmentScreenState(
        val label: String,
        val packageName: String,
        val icon: Bitmap,
        val profiles: AppProfileStore.State,
    )

    companion object {
        private const val EXTRA_PACKAGE_NAME = "package_name"
        private val SAFE_PACKAGE_REGEX = Regex("^[A-Za-z0-9._]+$")

        fun createIntent(context: Context, packageName: String): Intent {
            return Intent(context, AppProfileAssignmentActivity::class.java)
                .putExtra(EXTRA_PACKAGE_NAME, packageName)
        }
    }
}
