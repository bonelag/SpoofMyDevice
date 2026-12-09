package com.devicespooflab.hooks.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devicespooflab.hooks.R

private data class HomeInfo(
    val icon: ImageVector,
    val label: String,
    val value: String,
)

@Composable
fun HomeScreen(appState: SpoofAppState, scaffoldPadding: PaddingValues) {
    val config = appState.loadedConfig ?: return
    val profile = config.profile
    val moduleActivated = appState.isModuleActivated()
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { listState.scrollToItem(0) }
    val profileInfo = listOf(
        HomeInfo(
            Icons.Outlined.PhoneAndroid,
            stringResource(R.string.home_info_profile_model_title),
            profile.model,
        ),
        HomeInfo(
            Icons.AutoMirrored.Outlined.FormatListBulleted,
            stringResource(R.string.home_info_profile_preset_title),
            stringResource(
                R.string.home_info_profile_preset_value_format,
                appState.presetLabel(config.selectedPresetId),
                stringResource(if (config.isCustomMode) R.string.mode_custom else R.string.mode_preset),
            ),
        ),
        HomeInfo(
            Icons.Outlined.Info,
            stringResource(R.string.home_info_profile_android_title),
            stringResource(R.string.home_info_android_value_format, profile.buildRelease, profile.buildSdk),
        ),
        HomeInfo(
            Icons.Outlined.AspectRatio,
            stringResource(R.string.home_info_profile_display_title),
            stringResource(
                R.string.home_info_display_value_format,
                profile.screenWidth,
                profile.screenHeight,
                profile.screenDensity,
            ),
        ),
        HomeInfo(
            Icons.Outlined.Folder,
            stringResource(R.string.home_config_file_title),
            stringResource(
                R.string.home_info_config_value_format,
                config.configFile.name,
                DateFormat.format("yyyy-MM-dd HH:mm", config.configFile.lastModified()),
            ),
        ),
    )
    val statusContainerColor = if (moduleActivated) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        lerp(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.errorContainer,
            0.42f,
        )
    }
    val statusContentColor = if (moduleActivated) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    val statusAccentColor = if (moduleActivated) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = scaffoldPadding.calculateTopPadding() + 8.dp,
            end = 16.dp,
            bottom = scaffoldPadding.calculateBottomPadding() + 24.dp,
        ),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = statusContainerColor),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(164.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 22.dp, vertical = 20.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (moduleActivated) R.string.home_module_active_title else R.string.home_module_inactive_title,
                            ),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = statusContentColor,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                if (moduleActivated) R.string.home_module_active_body else R.string.home_module_inactive_body,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = statusContentColor.copy(alpha = 0.80f),
                            modifier = Modifier.fillMaxWidth(0.76f),
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = stringResource(R.string.home_active_profile_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusContentColor.copy(alpha = 0.68f),
                        )
                        Text(
                            text = profile.model,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = statusContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(0.72f),
                        )
                    }
                    Icon(
                        imageVector = if (moduleActivated) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                        contentDescription = null,
                        tint = statusAccentColor.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(104.dp)
                            .offset(x = 20.dp, y = 16.dp),
                    )
                }
            }
        }
        if (appState.defaultProfileId() == null && moduleActivated) {
            item { Spacer(Modifier.height(10.dp)) }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = lerp(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            Color(0xFFFF9800),
                            0.20f,
                        ),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Warning,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = Color(0xFFFF9800),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.home_no_default_profile_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.home_no_default_profile_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(6.dp)) }
        item { SectionTitle(stringResource(R.string.home_active_profile_title)) }
        profileInfo.forEachIndexed { index, info ->
            item(key = info.label) {
                ConnectedInfoRow(
                    index = index,
                    count = profileInfo.size,
                    label = info.label,
                    value = info.value,
                    icon = info.icon,
                )
            }
        }
    }
}
