package com.devicespooflab.hooks.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devicespooflab.hooks.R
import com.devicespooflab.hooks.data.AppSettingsStore
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SafeModeScreen(
    appState: SpoofAppState,
    initialSelectedPackages: Set<String>,
    onSelectionChanged: (Set<String>) -> Unit,
    onBack: () -> Unit,
) {
    val apps = remember { mutableStateListOf<SafeAppEntry>() }
    val selected = remember { mutableStateListOf<String>().apply { addAll(initialSelectedPackages) } }
    var loading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var hideSystemApps by remember { mutableStateOf(true) }
    var showOptions by remember { mutableStateOf(false) }
    var showExplanation by remember {
        mutableStateOf(!AppSettingsStore.isSafeModeExplanationDismissed(appState.activity))
    }
    var doNotShowAgain by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun toggle(packageName: String) {
        if (selected.contains(packageName)) {
            selected.remove(packageName)
        } else {
            selected.add(packageName)
        }
        onSelectionChanged(selected.toSet())
    }

    fun dismissExplanation() {
        if (doNotShowAgain) {
            AppSettingsStore.setSafeModeExplanationDismissed(appState.activity, true)
        }
        showExplanation = false
    }

    LaunchedEffect(Unit) {
        val selectedAtEntry = initialSelectedPackages
        apps.addAll(
            appState.loadInstalledApps().sortedWith(
                compareBy<SafeAppEntry> { !selectedAtEntry.contains(it.packageName) }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label },
            ),
        )
        loading = false
    }
    BackHandler(onBack = onBack)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings_safe_mode_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.safe_mode_back))
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showOptions = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.safe_mode_more_options),
                            )
                        }
                        DropdownMenu(
                            expanded = showOptions,
                            onDismissRequest = { showOptions = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.safe_mode_hide_system_apps)) },
                                leadingIcon = {
                                    Checkbox(checked = hideSystemApps, onCheckedChange = null)
                                },
                                onClick = {
                                    hideSystemApps = !hideSystemApps
                                    showOptions = false
                                },
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        if (loading) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                LoadingIndicator(modifier = Modifier.progressSemantics())
                Spacer(modifier = Modifier.height(MdSpacing.sm))
                Text(
                    text = stringResource(R.string.app_profile_loading_apps),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        val visibleApps = apps.filter {
            !hideSystemApps || !it.systemApp || selected.contains(it.packageName)
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                scope.launch {
                    isRefreshing = true
                    appState.refreshInstalledApps()
                    val selectedAtEntry = selected.toSet()
                    apps.clear()
                    apps.addAll(
                        appState.installedApps.sortedWith(
                            compareBy<SafeAppEntry> { !selectedAtEntry.contains(it.packageName) }
                                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label },
                        ),
                    )
                    isRefreshing = false
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = paddingValues.calculateBottomPadding() + 24.dp,
                ),
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.safe_mode_apps_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.safe_mode_selected_count, selected.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (visibleApps.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.safe_mode_empty),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    itemsIndexed(visibleApps, key = { _, app -> app.packageName }) { index, app ->
                        val checked = selected.contains(app.packageName)
                        val versionText = if (app.versionName.isBlank()) {
                            stringResource(R.string.safe_mode_version_unknown)
                        } else {
                            stringResource(R.string.safe_mode_version_format, app.versionName)
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (index < visibleApps.lastIndex) Modifier.padding(bottom = ConnectedItemGap) else Modifier),
                            shape = connectedCardShape(index, visibleApps.size),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { toggle(app.packageName) }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Image(
                                    bitmap = app.icon.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = versionText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { toggle(app.packageName) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExplanation) {
        AlertDialog(
            onDismissRequest = ::dismissExplanation,
            title = { Text(stringResource(R.string.settings_safe_mode_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.safe_mode_explanation))
                    Spacer(Modifier.height(MdSpacing.sm))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { doNotShowAgain = !doNotShowAgain }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = doNotShowAgain,
                            onCheckedChange = { doNotShowAgain = it },
                        )
                        Text(stringResource(R.string.safe_mode_dont_show_again))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = ::dismissExplanation) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}
