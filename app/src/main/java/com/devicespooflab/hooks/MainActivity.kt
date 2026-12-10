package com.devicespooflab.hooks

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.devicespooflab.hooks.data.AppSettingsStore
import com.devicespooflab.hooks.ui.SpoofAppState
import com.devicespooflab.hooks.ui.SpoofMyDeviceApp
import com.devicespooflab.hooks.ui.SpoofMyDeviceTheme
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettingsStore.applyActivityTheme(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val appState = remember { SpoofAppState(this) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(appState) {
                appState.initialize()
                if (appState.initialized) {
                    scope.launch {
                        appState.populatePresetsIfCacheEmpty()
                    }
                }
            }
            DisposableEffect(this, appState) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME && appState.initialized) {
                        scope.launch {
                            appState.reconcileUninstalledApps()
                        }
                    }
                }
                lifecycle.addObserver(observer)
                onDispose {
                    lifecycle.removeObserver(observer)
                }
            }
            SpoofMyDeviceTheme(
                themeMode = appState.themeMode,
                languageMode = appState.languageMode,
                useSystemColor = appState.systemColorsEnabled,
                colorStyle = appState.colorStyle,
                uiStyle = appState.uiStyle,
            ) {
                SpoofMyDeviceApp(appState)
            }
        }
    }

    fun isModuleActivated(): Boolean = false
}
