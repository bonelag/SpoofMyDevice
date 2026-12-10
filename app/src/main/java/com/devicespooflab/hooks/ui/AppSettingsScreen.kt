package com.devicespooflab.hooks.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devicespooflab.hooks.DiagnosticsActivity
import com.devicespooflab.hooks.R
import com.devicespooflab.hooks.RealInfoActivity
import com.devicespooflab.hooks.SafeModeAppsActivity
import com.devicespooflab.hooks.data.AppSettingsStore
import kotlinx.coroutines.launch

private data class SettingOption(val id: String, val labelRes: Int)

@Composable
fun AppSettingsScreen(appState: SpoofAppState, scaffoldPadding: PaddingValues) {
    val context = appState.activity
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val optionDialog = remember { mutableStateOf<String?>(null) }
    val presetSourceDialog = remember { mutableStateOf(false) }
    val safeModeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) {
            return@rememberLauncherForActivityResult
        }
        val packages = result.data
            ?.getStringArrayListExtra(SafeModeAppsActivity.EXTRA_RESULT_SELECTED_PACKAGES)
            ?.toSet()
            ?: emptySet()
        scope.launch { appState.updateSafeModePackages(packages) }
    }

    val themeOptions = listOf(
        SettingOption(AppSettingsStore.THEME_SYSTEM, R.string.theme_system),
        SettingOption(AppSettingsStore.THEME_LIGHT, R.string.theme_light),
        SettingOption(AppSettingsStore.THEME_DARK, R.string.theme_dark),
    )
    val themeIcons = listOf(
        Icons.Filled.BrightnessAuto,
        Icons.Filled.LightMode,
        Icons.Filled.DarkMode,
    )
    val languageOptions = listOf(
        SettingOption(AppSettingsStore.LANGUAGE_DEFAULT, R.string.language_default),
        SettingOption(AppSettingsStore.LANGUAGE_ENGLISH, R.string.language_english),
        SettingOption(AppSettingsStore.LANGUAGE_VIETNAMESE, R.string.language_vietnamese),
        SettingOption(AppSettingsStore.LANGUAGE_KOREAN, R.string.language_korean),
        SettingOption(AppSettingsStore.LANGUAGE_JAPANESE, R.string.language_japanese),
        SettingOption(AppSettingsStore.LANGUAGE_CHINESE_SIMPLIFIED, R.string.language_chinese),
    )
    val colorOptions = listOf(
        SettingOption(AppSettingsStore.COLOR_STYLE_MINT, R.string.color_style_mint),
        SettingOption(AppSettingsStore.COLOR_STYLE_BLUE, R.string.color_style_blue),
        SettingOption(AppSettingsStore.COLOR_STYLE_ROSE, R.string.color_style_rose),
        SettingOption(AppSettingsStore.COLOR_STYLE_AMBER, R.string.color_style_amber),
    )
    val uiStyleOptions = listOf(
        SettingOption(AppSettingsStore.UI_STYLE_MATERIAL, R.string.ui_style_material),
        SettingOption(AppSettingsStore.UI_STYLE_MIUIX, R.string.ui_style_miuix),
    )
    val systemColors = appState.systemColorsEnabled
    val appearanceCount = if (systemColors) 3 else 4
    LaunchedEffect(Unit) { listState.scrollToItem(0) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = scaffoldPadding.calculateTopPadding() + 4.dp,
            end = 16.dp,
            bottom = scaffoldPadding.calculateBottomPadding() + 24.dp,
        ),
    ) {
        item { SectionTitle(stringResource(R.string.settings_appearance_title)) }
        item {
            val selectedTheme = appState.themeMode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                themeOptions.forEachIndexed { index, option ->
                    val isSelected = selectedTheme == option.id
                    Surface(
                        onClick = { appState.updateThemeMode(option.id) },
                        modifier = Modifier
                            .weight(1f)
                            .height(68.dp)
                            .semantics {
                                role = Role.RadioButton
                                selected = isSelected
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = if (isSelected) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            null
                        },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = themeIcons[index],
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(option.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        item {
            ConnectedSettingsRow(
                index = 0,
                count = appearanceCount,
                title = stringResource(R.string.settings_system_colors_title),
                summary = stringResource(R.string.settings_system_colors_summary),
                icon = Icons.Outlined.Palette,
                checked = systemColors,
                onCheckedChange = { appState.updateSystemColors(it) },
            )
        }
        if (!systemColors) {
            item {
                ConnectedSettingsRow(
                    index = 1,
                    count = appearanceCount,
                    title = stringResource(R.string.settings_color_style_title),
                    summary = stringResource(
                        R.string.settings_color_style_summary,
                        optionLabel(colorOptions, appState.colorStyle),
                    ),
                    icon = Icons.Outlined.Palette,
                    trailingText = optionLabel(colorOptions, appState.colorStyle),
                    onClick = { optionDialog.value = "color" },
                )
            }
        }
        item {
            ConnectedSettingsRow(
                index = if (systemColors) 1 else 2,
                count = appearanceCount,
                title = stringResource(R.string.settings_language_title),
                summary = stringResource(R.string.settings_language_helper),
                icon = Icons.Outlined.Translate,
                trailingText = optionLabel(languageOptions, appState.languageMode),
                onClick = { optionDialog.value = "language" },
            )
        }
        item {
            ConnectedSettingsRow(
                index = appearanceCount - 1,
                count = appearanceCount,
                title = stringResource(R.string.settings_ui_style_title),
                summary = stringResource(R.string.settings_ui_style_summary),
                icon = Icons.Outlined.PhoneAndroid,
                trailingText = optionLabel(uiStyleOptions, appState.uiStyle),
                onClick = { optionDialog.value = "ui" },
            )
        }

        item { SectionTitle(stringResource(R.string.settings_runtime_title), Modifier.padding(top = 12.dp)) }
        item {
            ConnectedSettingsRow(
                index = 0,
                count = 3,
                title = stringResource(R.string.settings_resolution_title),
                summary = stringResource(R.string.settings_resolution_summary),
                icon = Icons.Outlined.AspectRatio,
                checked = appState.isScreenMetricsEnabled(),
                onCheckedChange = { enabled -> scope.launch { appState.updateScreenMetrics(enabled) } },
            )
        }
        item {
            ConnectedSettingsRow(
                index = 1,
                count = 3,
                title = stringResource(R.string.settings_auto_randomize_identifiers_title),
                summary = stringResource(R.string.settings_auto_randomize_identifiers_summary),
                icon = Icons.Filled.Casino,
                checked = appState.autoRandomizeIdentifiersEnabled,
                onCheckedChange = appState::updateAutoRandomizeIdentifiers,
            )
        }
        item {
            ConnectedSettingsRow(
                index = 2,
                count = 3,
                title = stringResource(R.string.settings_safe_mode_title),
                summary = if (appState.safeModePackages().isEmpty()) {
                    stringResource(R.string.settings_safe_mode_summary_disabled)
                } else {
                    stringResource(R.string.settings_safe_mode_summary_count, appState.safeModePackages().size)
                },
                icon = Icons.Outlined.Security,
                onClick = {
                    safeModeLauncher.launch(SafeModeAppsActivity.createIntent(context, appState.safeModePackages()))
                },
            )
        }

        item { SectionTitle(stringResource(R.string.settings_presets_title), Modifier.padding(top = 12.dp)) }
        item {
            ConnectedSettingsRow(
                index = 0,
                count = 2,
                title = stringResource(R.string.settings_preset_source_title),
                summary = AppSettingsStore.getPresetSourceUrl(context),
                icon = Icons.Outlined.Link,
                onClick = { presetSourceDialog.value = true },
            )
        }
        item {
            ConnectedSettingsRow(
                index = 1,
                count = 2,
                title = stringResource(R.string.settings_preset_update_title),
                summary = appState.presetCacheSummary(context),
                icon = Icons.Outlined.Sync,
                loading = appState.refreshingPresets,
                onClick = { scope.launch { appState.refreshRemotePresets(true) } },
            )
        }

        item { SectionTitle(stringResource(R.string.settings_tools_title), Modifier.padding(top = 12.dp)) }
        item {
            ConnectedSettingsRow(
                index = 0,
                count = 2,
                title = stringResource(R.string.settings_diagnostics_title),
                summary = stringResource(R.string.real_info_button_helper),
                icon = Icons.Outlined.BugReport,
                onClick = { context.startActivity(Intent(context, DiagnosticsActivity::class.java)) },
            )
        }
        item {
            ConnectedSettingsRow(
                index = 1,
                count = 2,
                title = stringResource(R.string.settings_real_info_title),
                summary = stringResource(R.string.settings_real_info_summary),
                icon = Icons.Outlined.Info,
                onClick = { context.startActivity(Intent(context, RealInfoActivity::class.java)) },
            )
        }
    }

    when (optionDialog.value) {
        "language" -> OptionDialog(
            title = stringResource(R.string.settings_choose_language),
            options = languageOptions,
            selectedId = appState.languageMode,
            onDismiss = { optionDialog.value = null },
            onSelect = {
                appState.updateLanguageMode(it)
                optionDialog.value = null
            },
        )
        "color" -> OptionDialog(
            title = stringResource(R.string.settings_choose_color_style),
            options = colorOptions,
            selectedId = appState.colorStyle,
            onDismiss = { optionDialog.value = null },
            onSelect = {
                appState.updateColorStyle(it)
                optionDialog.value = null
            },
        )
        "ui" -> OptionDialog(
            title = stringResource(R.string.settings_choose_ui_style),
            options = uiStyleOptions,
            selectedId = appState.uiStyle,
            onDismiss = { optionDialog.value = null },
            onSelect = {
                appState.updateUiStyle(it)
                optionDialog.value = null
            },
        )
    }

    if (presetSourceDialog.value) {
        PresetSourceDialog(
            currentUrl = AppSettingsStore.getPresetSourceUrl(context),
            onDismiss = { presetSourceDialog.value = false },
            onSave = {
                presetSourceDialog.value = false
                scope.launch { appState.updatePresetSource(it) }
            },
        )
    }
}

@Composable
private fun optionLabel(options: List<SettingOption>, selectedId: String): String {
    return options.firstOrNull { it.id == selectedId }?.let { stringResource(it.labelRes) }.orEmpty()
}

@Composable
private fun OptionDialog(
    title: String,
    options: List<SettingOption>,
    selectedId: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(option.id) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option.id == selectedId, onClick = { onSelect(option.id) })
                        Text(
                            text = stringResource(option.labelRes),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun PresetSourceDialog(currentUrl: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val defaultUrl = AppSettingsStore.DEFAULT_PRESET_SOURCE_URL
    val custom = remember { mutableStateOf(currentUrl != defaultUrl) }
    val url = remember { mutableStateOf(if (custom.value) currentUrl else "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_preset_source_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { custom.value = false }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = !custom.value, onClick = { custom.value = false })
                    Text(
                        text = stringResource(R.string.settings_preset_source_option_default),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { custom.value = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = custom.value, onClick = { custom.value = true })
                    Text(
                        text = stringResource(R.string.settings_preset_source_option_custom),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                if (custom.value) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = url.value,
                        onValueChange = { url.value = it },
                        label = { Text(stringResource(R.string.settings_preset_source_input_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(if (custom.value) url.value.trim() else defaultUrl) },
                enabled = !custom.value || url.value.isNotBlank(),
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
