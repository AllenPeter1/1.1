package com.allenpeter.dailytracker.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StarRate
import androidx.compose.material.icons.rounded.TableView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.AppConfig
import com.allenpeter.dailytracker.BuildConfig
import com.allenpeter.dailytracker.data.ThemeMode
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.ConfirmDialog
import com.allenpeter.dailytracker.ui.components.MonoLabel
import java.time.LocalDate
import java.util.Currency
import java.util.Locale

private enum class SettingsDialog { NONE, CURRENCY, THEME, RESTORE, ERASE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val vm = appViewModel { c, _ -> SettingsViewModel(c.settingsRepository, c.repository, c.backupManager) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var dialog by rememberSaveable { mutableStateOf(SettingsDialog.NONE) }

    LaunchedEffect(Unit) { vm.messages.collect { messenger.show(it) } }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(vm::exportCsv)
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::backup)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::restore)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Settings", style = MaterialTheme.typography.headlineSmall) }) },
        snackbarHost = { SnackbarHost(messenger.host) },
    ) { padding ->
        val s = settings ?: return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            MonoLabel("Preferences", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            SettingRow(
                icon = Icons.Rounded.CurrencyExchange,
                title = "Currency",
                subtitle = currencyLabel(s.currencyCode),
                onClick = { dialog = SettingsDialog.CURRENCY },
            )
            SettingRow(
                icon = Icons.Rounded.DarkMode,
                title = "Theme",
                subtitle = s.themeMode.label,
                onClick = { dialog = SettingsDialog.THEME },
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            MonoLabel("Your data", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            SettingRow(
                icon = Icons.Rounded.TableView,
                title = "Export Daybook to CSV",
                subtitle = "Open your income and expenses in Excel or Google Sheets",
                enabled = !busy,
                onClick = { csvLauncher.launch("daybook-${LocalDate.now()}.csv") },
            )
            SettingRow(
                icon = Icons.Rounded.Backup,
                title = "Back up to a file",
                subtitle = "Tasks, Daybook and settings: save to Drive, Downloads or anywhere",
                enabled = !busy,
                onClick = { backupLauncher.launch("daily-tracker-backup-${LocalDate.now()}.json") },
            )
            SettingRow(
                icon = Icons.Rounded.Restore,
                title = "Restore from backup",
                subtitle = "Replaces the data on this phone",
                enabled = !busy,
                onClick = { dialog = SettingsDialog.RESTORE },
            )
            SettingRow(
                icon = Icons.Rounded.DeleteForever,
                title = "Erase all data",
                subtitle = "Delete every task and entry and reset settings",
                enabled = !busy,
                destructive = true,
                onClick = { dialog = SettingsDialog.ERASE },
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            MonoLabel("About", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            SettingRow(
                icon = Icons.Rounded.PrivacyTip,
                title = "Privacy policy",
                subtitle = "Everything stays on your phone: no account, nothing leaves the device",
                trailing = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = { runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) } },
            )
            SettingRow(
                icon = Icons.Rounded.StarRate,
                title = "Rate Daily Tracker",
                subtitle = "It really helps a small app",
                trailing = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = {
                    runCatching { uriHandler.openUri("market://details?id=${context.packageName}") }
                        .recoverCatching { uriHandler.openUri("https://play.google.com/store/apps/details?id=${context.packageName}") }
                },
            )
            SettingRow(
                icon = Icons.Rounded.Mail,
                title = "Send feedback",
                subtitle = AppConfig.SUPPORT_EMAIL,
                onClick = { runCatching { uriHandler.openUri("mailto:${AppConfig.SUPPORT_EMAIL}?subject=Daily%20Tracker%20feedback") } },
            )
            SettingRow(
                icon = Icons.Rounded.Info,
                title = "Version",
                subtitle = "Daily Tracker ${BuildConfig.VERSION_NAME} · Created by Allen",
                onClick = null,
            )
            Spacer(Modifier.height(24.dp))
        }

        when (dialog) {
            SettingsDialog.CURRENCY -> CurrencyDialog(
                current = s.currencyCode,
                onDismiss = { dialog = SettingsDialog.NONE },
                onPick = {
                    vm.setCurrency(it)
                    dialog = SettingsDialog.NONE
                },
            )
            SettingsDialog.THEME -> ThemeDialog(
                current = s.themeMode,
                onDismiss = { dialog = SettingsDialog.NONE },
                onPick = {
                    vm.setTheme(it)
                    dialog = SettingsDialog.NONE
                },
            )
            SettingsDialog.RESTORE -> ConfirmDialog(
                title = "Restore from backup?",
                message = "Everything currently on this phone will be replaced by the backup's contents. " +
                    "Tip: back up first if you're not sure.",
                confirmLabel = "Choose file",
                onDismiss = { dialog = SettingsDialog.NONE },
                onConfirm = {
                    dialog = SettingsDialog.NONE
                    // Some file managers label .json as octet-stream or text, so accept those too.
                    restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                },
            )
            SettingsDialog.ERASE -> ConfirmDialog(
                title = "Erase all data?",
                message = "Every task, Daybook entry and setting will be permanently deleted from this phone.",
                confirmLabel = "Erase",
                destructive = true,
                onDismiss = { dialog = SettingsDialog.NONE },
                onConfirm = {
                    dialog = SettingsDialog.NONE
                    vm.eraseAll()
                },
            )
            SettingsDialog.NONE -> Unit
        }
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
    enabled: Boolean = true,
    destructive: Boolean = false,
    trailing: ImageVector? = null,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    ListItem(
        headlineContent = {
            Text(title, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        },
        supportingContent = { Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(icon, contentDescription = null, tint = tint) },
        trailingContent = if (trailing != null) {
            { Icon(trailing, contentDescription = null, modifier = Modifier.padding(4.dp)) }
        } else {
            null
        },
        colors = ListItemDefaults.colors(),
        modifier = if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier,
    )
}

private fun currencyLabel(code: String): String {
    val c = Money.currencyOrDefault(code)
    return "${c.currencyCode} · ${c.getDisplayName(Locale.getDefault())} (${c.getSymbol(Locale.getDefault())})"
}

/** Popular in India, the Gulf and globally first; then every other ISO currency. */
private val POPULAR = listOf(
    "INR", "AED", "USD", "EUR", "GBP", "SAR", "QAR", "OMR", "KWD", "BHD",
    "SGD", "MYR", "AUD", "CAD", "JPY", "CNY", "LKR", "BDT", "PKR", "NPR", "ZAR", "NGN", "KES",
)

@Composable
private fun CurrencyDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val all = remember {
        val available = Currency.getAvailableCurrencies().map { it.currencyCode }.toSet()
        val popular = POPULAR.filter { it in available }
        popular + (available - popular.toSet()).sorted()
    }
    val locale = Locale.getDefault()
    val filtered = remember(query) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter { code ->
            code.contains(q, ignoreCase = true) ||
                Currency.getInstance(code).getDisplayName(locale).contains(q, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Currency") },
        text = {
            Column {
                Text(
                    "Changing currency only changes the symbol shown; amounts aren't converted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp).selectableGroup()) {
                    items(filtered, key = { it }) { code ->
                        val c = Currency.getInstance(code)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = code == current, role = Role.RadioButton) { onPick(code) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = code == current, onClick = null)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text("$code  ${c.getSymbol(locale)}", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    c.getDisplayName(locale),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun ThemeDialog(current: ThemeMode, onDismiss: () -> Unit, onPick: (ThemeMode) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Theme") },
        text = {
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = mode == current, role = Role.RadioButton) { onPick(mode) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == current, onClick = null)
                        Text(mode.label, modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
