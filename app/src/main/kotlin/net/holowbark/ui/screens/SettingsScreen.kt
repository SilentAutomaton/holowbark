package net.holowbark.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.holowbark.R
import net.holowbark.ui.DialogText
import net.holowbark.ui.SwitchRow
import net.holowbark.ui.TunnelViewModel
import net.holowbark.ui.contentWidth

/**
 * Everything that is not connecting. Grouped by what the user is trying to fix:
 * what to connect to, what to connect through, and what to do when it breaks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: TunnelViewModel,
    onBack: () -> Unit,
    onOpenServer: () -> Unit,
    onOpenPeers: () -> Unit,
    onOpenSplit: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    val awgConfig by vm.awgConfig.collectAsState()
    val selectedPeers by vm.selectedPeers.collectAsState()
    val autoPeerSearch by vm.autoPeerSearch.collectAsState()
    val oled by vm.oledTheme.collectAsState()
    val yggDns by vm.yggDnsEnabled.collectAsState()
    val bypassedApps by vm.bypassedApps.collectAsState()
    val bypassedSubnets by vm.bypassedSubnets.collectAsState()
    val appsAllowList by vm.appsAllowList.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.contentWidth().verticalScroll(rememberScrollState()),
        ) {
            SettingsRow(
                icon = Icons.Default.VpnKey,
                title = "Server",
                subtitle = awgConfig?.endpoint ?: "No config imported",
                onClick = onOpenServer,
            )
            SettingsRow(
                icon = Icons.Default.Hub,
                title = "Peers",
                subtitle = when {
                    autoPeerSearch && selectedPeers.isEmpty() -> stringResource(R.string.settings_peers_auto)
                    autoPeerSearch -> stringResource(R.string.settings_peers_auto_count, selectedPeers.size)
                    selectedPeers.isEmpty() -> "None selected"
                    else -> "${selectedPeers.size} selected"
                },
                onClick = onOpenPeers,
            )
            SettingsRow(
                icon = Icons.Default.CallSplit,
                title = stringResource(R.string.split_title),
                subtitle = bypassSummary(bypassedApps.size, bypassedSubnets.size, appsAllowList),
                onClick = onOpenSplit,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SwitchRow(
                icon = Icons.Default.Dns,
                title = stringResource(R.string.dns_title),
                subtitle = stringResource(R.string.dns_subtitle),
                checked = yggDns,
                onToggle = vm::toggleYggDns,
            )
            // Always-On auto-start is tested from API 29 only; TunnelService has the same limit.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) AlwaysOnRow()
            SwitchRow(
                icon = Icons.Default.Contrast,
                title = stringResource(R.string.oled_title),
                subtitle = stringResource(R.string.oled_subtitle),
                checked = oled,
                onToggle = vm::toggleOledTheme,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SettingsRow(
                icon = Icons.Default.Terminal,
                title = "Logs",
                subtitle = "The last 500 lines",
                onClick = onOpenLogs,
            )
            IdentityRow(vm)
        }
    }
        }
}

/** Names both halves, because an empty one still leaves the other in force. */
@Composable
private fun bypassSummary(apps: Int, subnets: Int, allowList: Boolean): String {
    if (apps == 0 && subnets == 0) return stringResource(R.string.split_nothing_bypasses)
    val appCount = pluralStringResource(R.plurals.split_apps, apps, apps)
    val subnetCount = pluralStringResource(R.plurals.split_subnets, subnets, subnets)
    // An empty allow list carries every app, so it reads as the ordinary case.
    if (!allowList || apps == 0) return stringResource(R.string.split_summary, appCount, subnetCount)
    if (subnets == 0) return stringResource(R.string.split_summary_inside, appCount)
    return stringResource(R.string.split_summary_inside_subnets, appCount, subnetCount)
}

/** Android owns Always-On and lockdown, so the row only leads to its screen. */
@Composable
private fun AlwaysOnRow() {
    val context = LocalContext.current
    SettingsRow(
        icon = Icons.Default.Shield,
        title = stringResource(R.string.always_on_title),
        subtitle = stringResource(R.string.always_on_subtitle),
        onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } },
    )
}

@Composable
private fun IdentityRow(vm: TunnelViewModel) {
    var confirming by rememberSaveable { mutableStateOf(false) }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Regenerate identity?") },
            text = {
                DialogText(
                    "Your overlay address is derived from this key, so a new key means " +
                    "a new address — and any server allow-listing the old one stops " +
                    "accepting you until it is updated."
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.resetYggKey(); confirming = false }) {
                    Text("Regenerate")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text("Keep it") }
            },
        )
    }

    SettingsRow(
        icon = Icons.Default.Fingerprint,
        title = "Identity",
        subtitle = "Regenerate the Yggdrasil key",
        onClick = { confirming = true },
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}
