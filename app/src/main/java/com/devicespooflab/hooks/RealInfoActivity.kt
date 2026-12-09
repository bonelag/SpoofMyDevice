package com.devicespooflab.hooks

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import com.devicespooflab.hooks.data.AppSettingsStore
import com.devicespooflab.hooks.ui.ConnectedInfoRow
import com.devicespooflab.hooks.ui.ConnectedSettingsRow
import com.devicespooflab.hooks.ui.MiuixAppInfoScreen
import com.devicespooflab.hooks.ui.SectionTitle
import com.devicespooflab.hooks.ui.SpoofMyDeviceTheme

class RealInfoActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettingsStore.applyActivityTheme(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SpoofMyDeviceTheme {
                val useMiuix = AppSettingsStore.getUiStyle(this) == AppSettingsStore.UI_STYLE_MIUIX
                if (useMiuix) {
                    MiuixAppInfoScreen(this)
                } else {
                    AppInfoScreen(this)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppInfoScreen(activity: RealInfoActivity) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val packageInfo = remember { activity.packageManager.getPackageInfo(activity.packageName, 0) }
    val appIcon = remember {
        activity.applicationInfo.loadIcon(activity.packageManager).toBitmap(128, 128).asImageBitmap()
    }
    val versionText = stringResource(
        R.string.app_info_version_format,
        packageInfo.versionName.orEmpty(),
        PackageInfoCompat.getLongVersionCode(packageInfo),
    )
    val overviewRows = listOf(
        stringResource(R.string.app_info_description_title) to stringResource(R.string.xposed_description),
        stringResource(R.string.app_info_package_title) to activity.packageName,
        stringResource(R.string.app_name) to versionText,
    )

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.toolbar_real_info)) },
                navigationIcon = {
                    IconButton(onClick = activity::finish) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.safe_mode_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                end = 16.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Image(
                            bitmap = appIcon,
                            contentDescription = null,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(18.dp)),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = versionText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.app_info_overview_title), Modifier.padding(top = 12.dp)) }
            overviewRows.forEachIndexed { index, row ->
                item { ConnectedInfoRow(index, overviewRows.size, row.first, row.second) }
            }
            item { SectionTitle(stringResource(R.string.app_info_credits_title), Modifier.padding(top = 12.dp)) }
            item { ConnectedInfoRow(0, 1, stringResource(R.string.app_info_credits_title), stringResource(R.string.app_info_credits_body)) }
            item { SectionTitle(stringResource(R.string.app_info_links_title), Modifier.padding(top = 12.dp)) }
            item {
                ConnectedSettingsRow(
                    index = 0,
                    count = 1,
                    title = stringResource(R.string.app_info_github_title),
                    summary = stringResource(R.string.app_info_github_summary),
                    icon = Icons.Outlined.Code,
                    onClick = {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
                    },
                )
            }
        }
    }
}

private const val GITHUB_URL = "https://github.com/BuSung-dev/SpoofMyDevice"
