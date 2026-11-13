package com.allenpeter.dailytracker.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.NotificationAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.NotificationImportant
import androidx.compose.material.icons.rounded.MarkEmailUnread
import com.allenpeter.dailytracker.ui.assistant.LocalAssistant
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.TableView
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.AppConfig
import com.allenpeter.dailytracker.BuildConfig
import com.allenpeter.dailytracker.data.Accent
import com.allenpeter.dailytracker.data.AutoBackup
import com.allenpeter.dailytracker.domain.AutoBackupPlan
import com.allenpeter.dailytracker.domain.BackupFrequency
import com.allenpeter.dailytracker.ui.components.PrimaryButton
import com.allenpeter.dailytracker.data.ThemeMode
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.reminders.Notifications
import com.allenpeter.dailytracker.security.AppLock
import com.allenpeter.dailytracker.security.findFragmentActivity
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.BudgetDialog
import com.allenpeter.dailytracker.ui.components.ConfirmDialog
import com.allenpeter.dailytracker.ui.components.TimePickerSheet
import com.allenpeter.dailytracker.ui.tasks.NavClearance
import com.allenpeter.dailytracker.ui.theme.Tracker
import com.allenpeter.dailytracker.ui.theme.accentSwatch
import com.allenpeter.dailytracker.widget.TodayWidget
import java.time.LocalDate
import java.util.Currency
import java.util.Locale

private enum class SettingsDialog { NONE, CURRENCY, BUDGET, CHECK_IN_TIME, BACKUP_FREQUENCY, RESTORE, ERASE, SMS_INFO, SMS_IMPORT, BACKUP_PASSWORD, PAY_SETUP, PAY_FINISH, PAY_OPTIONS, PAY_LOG, OTHER_CURRENCIES, ADD_CURRENCY, BATTERY, GUIDE, EXPORT }

@Composable
fun SettingsScreen() {
    // The privacy policy opens inside the app, so it works offline and never shows a web error.
    var showPolicy by remember { mutableStateOf(false) }
    if (showPolicy) PrivacyPolicyScreen(onClose = { showPolicy = false })
    val vm = appViewModel { c, _ -> SettingsViewModel(c) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val backupPlace by vm.backupPlace.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var dialog by rememberSaveable { mutableStateOf(SettingsDialog.NONE) }
    // Bumped on every resume so permission-dependent rows refresh after visiting system settings.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val notificationsOn = remember(resumes) { Notifications.canPost(context) }
    // "Spot bank payments": on in Daysum + Android's Notification access.
    var payVersion by remember { mutableIntStateOf(0) }
    val payOn = remember(resumes, payVersion) { com.allenpeter.dailytracker.data.PaymentSpotter.on(context) }
    val payAccess = remember(resumes, payVersion) { com.allenpeter.dailytracker.data.PaymentSpotter.accessGranted(context) }
    val exactOn = remember(resumes) { vm.canUseExactTiming() }
    val batteryOk = remember(resumes) { vm.isBatteryUnrestricted() }
    val lockAvailable = remember(resumes) { AppLock.isAvailable(context) }
    val smsReadable = remember(resumes) { vm.canReadSms() }
    val smsReceivable = remember(resumes) { vm.canReceiveSms() }
    val assistant = LocalAssistant.current
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        resumes++
        if (result[android.Manifest.permission.RECEIVE_SMS] == true) {
            vm.setSmsAuto(true)
            // Pick up the last 30 days straight away, so the Daybook fills in without another tap.
            if (result[android.Manifest.permission.READ_SMS] == true) vm.importSms()
        } else {
            messenger.show("SMS access wasn't allowed. You can still paste a bank SMS from the + button.")
        }
    }
    LaunchedEffect(resumes) { if (resumes > 1) vm.rearm() }

    LaunchedEffect(Unit) { vm.messages.collect { messenger.show(it) } }

    // Export to Excel: tick Tasks, Money or both (both ticked by default).
    var exportTasks by rememberSaveable { mutableStateOf(true) }
    var exportMoney by rememberSaveable { mutableStateOf(true) }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { vm.exportExcel(it, tasks = exportTasks, money = exportMoney) }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::backup)
    }
    val backupFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::chooseBackupFile)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::restore)
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        resumes++
        if (granted) vm.setCheckIn(true) else openNotificationSettings(context)
    }

    val prompt by vm.passwordPrompt.collectAsStateWithLifecycle()
    prompt?.let { p ->
        EnterBackupPasswordDialog(
            wrong = p.wrong,
            onDismiss = vm::dismissPasswordPrompt,
            onOpen = { pw -> vm.restore(p.uri, pw) },
        )
    }

    val s = settings ?: return
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        // ---- Appearance ----
        GroupTitle("Appearance")
        SettingsCard {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeTile("Light", Icons.Rounded.LightMode, s.themeMode == ThemeMode.LIGHT, Modifier.weight(1f)) { vm.setTheme(ThemeMode.LIGHT) }
                ThemeTile("Dark", Icons.Rounded.DarkMode, s.themeMode == ThemeMode.DARK, Modifier.weight(1f)) { vm.setTheme(ThemeMode.DARK) }
                ThemeTile("Auto", Icons.Rounded.SettingsBrightness, s.themeMode == ThemeMode.SYSTEM, Modifier.weight(1f)) { vm.setTheme(ThemeMode.SYSTEM) }
            }
            Spacer(Modifier.height(16.dp))
            Text("Accent colour", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Accent.entries.forEach { a ->
                    val selected = a == s.accent
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(accentSwatch(a))
                            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .selectable(selected = selected, role = Role.RadioButton) { vm.setAccent(a) }
                            .semantics { contentDescription = a.label },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // ---- Money ----
        GroupTitle("Money")
        SettingsCard(padded = false) {
            SettingRow(Icons.Rounded.CurrencyExchange, "Currency", currencyLabel(s.currencyCode)) { dialog = SettingsDialog.CURRENCY }
            // Money kept in other currencies too (an INR account in India next to AED in Dubai).
            // Off by default: everything simply in the main currency. Yes = amounts can be entered in
            // other currencies too, converted to the main one at the user's rate.
            val fxOn = remember(resumes, payVersion) { com.allenpeter.dailytracker.data.MyCurrencies.enabled(context) }
            val extras = remember(resumes, payVersion) { com.allenpeter.dailytracker.data.MyCurrencies.extras(context) }
            SwitchRow(
                Icons.Rounded.CurrencyExchange,
                "Use other currencies",
                if (fxOn) "Yes — enter amounts in other currencies, converted to ${s.currencyCode}"
                else "No — everything in ${s.currencyCode}",
                checked = fxOn,
                onCheckedChange = { on ->
                    com.allenpeter.dailytracker.data.MyCurrencies.setEnabled(context, on)
                    payVersion++
                    if (on && com.allenpeter.dailytracker.data.MyCurrencies.extras(context).isEmpty()) dialog = SettingsDialog.OTHER_CURRENCIES
                },
            )
            if (fxOn) {
                SettingRow(
                    Icons.Rounded.CurrencyExchange,
                    "Other currencies",
                    if (extras.isEmpty()) "Add one — e.g. INR" else extras.joinToString(" · ") + " — converted to ${s.currencyCode} at your rate",
                ) { dialog = SettingsDialog.OTHER_CURRENCIES }
            }
        }

        // ---- Smart features (always on; only SMS needs a one-time permission) ----
        GroupTitle("Smart features")
        SettingsCard(padded = false) {
            if (!com.allenpeter.dailytracker.data.Features.AUTO_SMS) {
                when {
                    payOn && payAccess -> SettingRow(
                        Icons.Rounded.Sms,
                        "Spotting bank payments",
                        com.allenpeter.dailytracker.data.PaymentSpotter.Source.entries
                            .filter { com.allenpeter.dailytracker.data.PaymentSpotter.sourceOn(context, it) }
                            .joinToString(", ") { it.label } +
                            " · " + listOfNotNull(
                                "notify".takeIf { com.allenpeter.dailytracker.data.PaymentSpotter.notifyOn(context) },
                                "review in Daybook".takeIf { com.allenpeter.dailytracker.data.PaymentSpotter.reviewOn(context) },
                                "add automatically".takeIf { com.allenpeter.dailytracker.data.PaymentSpotter.autoAddOn(context) },
                            ).joinToString(", "),
                    ) { dialog = SettingsDialog.PAY_OPTIONS }
                    payOn -> SettingRow(
                        Icons.Rounded.Sms,
                        "Finish setup: allow notification access",
                        "Needed to spot bank payments — tap to open Android settings",
                    ) { dialog = SettingsDialog.PAY_FINISH }
                    else -> SettingRow(
                        Icons.Rounded.Sms,
                        "Spot bank payments automatically",
                        "Bank SMS and bank app alerts become entries — you confirm each one",
                    ) { dialog = SettingsDialog.PAY_SETUP }
                }
            } else if (s.smsAuto && smsReceivable) {
                SettingRow(
                    Icons.Rounded.Sms,
                    "Bank payments are logged automatically",
                    "Card, bank and UPI SMS become entries",
                    onClick = null,
                )
            } else {
                SettingRow(
                    Icons.Rounded.Sms,
                    "Log bank payments automatically",
                    "Allow SMS once — card, bank and UPI messages become entries",
                ) { dialog = SettingsDialog.SMS_INFO }
            }
            // Phone calendar (Google, Outlook …): can be switched on any time, even after "No thanks".
            val phoneCal = com.allenpeter.dailytracker.ui.components.rememberPhoneCalendar()
            var calShowing by remember(phoneCal.allowed, phoneCal.version) {
                mutableStateOf(com.allenpeter.dailytracker.data.PhoneCalendar.showing(context))
            }
            SwitchRow(
                Icons.Rounded.Schedule,
                "Show Google Calendar events",
                when {
                    !phoneCal.allowed -> "Off — turn on to see your meetings next to your tasks"
                    calShowing -> "On — meetings and events appear in Home and Calendar"
                    else -> "Off — calendar access is allowed but hidden"
                },
                checked = phoneCal.allowed && calShowing,
                onCheckedChange = { on ->
                    if (on && !phoneCal.allowed) {
                        phoneCal.request()
                    } else {
                        com.allenpeter.dailytracker.data.PhoneCalendar.setShowing(context, on)
                        calShowing = on
                    }
                },
            )
            if (phoneCal.allowed && calShowing) {
                var pickCalendars by remember { mutableStateOf(false) }
                SettingRow(
                    Icons.Rounded.Schedule,
                    "Choose calendars",
                    "Birthdays, holidays, other accounts — pick what shows in Daysum",
                ) { pickCalendars = true }
                if (pickCalendars) {
                    com.allenpeter.dailytracker.ui.components.CalendarsDialog(onDismiss = { pickCalendars = false }, onChanged = {})
                }
            }
            SwitchRow(
                Icons.Rounded.RecordVoiceOver,
                "Talk back",
                if (s.speakReplies) "Yes — the assistant answers out loud" else "No — answers are shown on screen only",
                checked = s.speakReplies,
                onCheckedChange = vm::setSpeakReplies,
            )
        }

        // ---- Reminders ----
        GroupTitle("Tasks")
        SettingsCard(padded = false) {
            // Off by default: done tasks stay simple. On: when each was added, completed and how long it took.
            remember { com.allenpeter.dailytracker.ui.tasks.ViewPrefs.load(context) }
            val tracking = com.allenpeter.dailytracker.ui.tasks.ViewPrefs.tracking
            SwitchRow(
                Icons.Rounded.Schedule,
                "Task tracking",
                if (tracking) "On — done tasks show when they were added, completed and how long it took"
                else "Off — done tasks stay simple",
                checked = tracking,
                onCheckedChange = { com.allenpeter.dailytracker.ui.tasks.ViewPrefs.setTracking(context, it) },
            )
        }

        GroupTitle("Reminders")
        SettingsCard(padded = false) {
            if (!notificationsOn) {
                SettingRow(
                    Icons.Rounded.NotificationsOff,
                    "Notifications are off",
                    "Turn them on so task reminders can ring",
                    tint = Tracker.colors.expense,
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openNotificationSettings(context)
                    }
                }
            }
            SwitchRow(
                Icons.Rounded.NotificationsActive,
                "Daily check-in",
                if (s.dailyCheckIn) {
                    "Every day at " + ReminderTimes.timeLabel(s.checkInTime, DateFormat.is24HourFormat(context)) + " · tap to change"
                } else {
                    "An evening nudge to log what you spent"
                },
                checked = s.dailyCheckIn,
                onRowClick = { dialog = SettingsDialog.CHECK_IN_TIME },
                onCheckedChange = { on ->
                    if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsOn) {
                        notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        vm.setCheckIn(on)
                    }
                },
            )
            if (!exactOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingRow(
                    Icons.Rounded.AlarmOn,
                    "Ring reminders on time",
                    "Allow \"Alarms & reminders\" so reminders aren't delayed",
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                        )
                    }
                }
            }
        }

        // ---- Security & extras ----
        GroupTitle("Privacy & extras")
        SettingsCard(padded = false) {
            if (lockAvailable || s.appLock) {
                SwitchRow(
                    Icons.Rounded.Fingerprint,
                    "App lock",
                    "Ask for fingerprint or screen lock when opening",
                    checked = s.appLock,
                    onCheckedChange = { on ->
                        val activity = context.findFragmentActivity()
                        if (activity == null) {
                            vm.setAppLock(on)
                        } else {
                            AppLock.authenticate(
                                activity,
                                if (on) "Turn on app lock" else "Turn off app lock",
                                onSuccess = {
                                    vm.setAppLock(on)
                                    messenger.show(if (on) "App lock is on" else "App lock is off")
                                },
                            )
                        }
                    },
                )
            }
            val widgets = remember { AppWidgetManager.getInstance(context) }
            if (widgets != null && widgets.isRequestPinAppWidgetSupported) {
                SettingRow(Icons.Rounded.Widgets, "Add home-screen widget", "See today's tasks and spending at a glance") {
                    runCatching { widgets.requestPinAppWidget(ComponentName(context, TodayWidget::class.java), null, null) }
                }
            } else {
                SettingRow(
                    Icons.Rounded.PhonelinkSetup,
                    "Home-screen widget",
                    "Long-press your home screen → Widgets → Daysum",
                    onClick = null,
                )
            }
        }

        // ---- Backup (WhatsApp-style) ----
        GroupTitle("Backup")
        SettingsCard(padded = false) {
            val hasFile = s.backupUri != null
            val failed = s.backupError
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val tint = when {
                    !hasFile -> Tracker.colors.faint
                    failed != null -> Tracker.colors.expense
                    else -> Tracker.colors.income
                }
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (hasFile && failed == null) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Last backup", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        AutoBackupPlan.lastLabel(s.lastBackupAt, LocalDate.now(), DateFormat.is24HourFormat(context)) +
                            if (s.lastBackupAt > 0) " · ${s.lastBackupItems} items" else "",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (failed != null) {
                        Text(failed, style = MaterialTheme.typography.bodySmall, color = Tracker.colors.expense)
                    } else if (!hasFile) {
                        Text(
                            "Keep a copy in Google Drive so you never lose your tasks and money entries.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            SettingRow(
                Icons.Rounded.AddToDrive,
                "Backup location",
                backupPlace ?: "Choose Google Drive or a folder on this phone",
                enabled = !busy,
            ) { backupFileLauncher.launch(AutoBackup.FILE_NAME) }
            SettingRow(
                Icons.Rounded.Schedule,
                "Back up automatically",
                if (s.backupFrequency == BackupFrequency.OFF) "Off" else s.backupFrequency.label + " · around 2 AM",
                enabled = !busy,
            ) {
                if (hasFile) dialog = SettingsDialog.BACKUP_FREQUENCY else backupFileLauncher.launch(AutoBackup.FILE_NAME)
            }
            SettingRow(
                Icons.Rounded.Lock,
                "Protect with a password",
                if (s.backupPassword != null) "On · only you can open your backups" else "Off · lock your backups so only you can open them",
                enabled = !busy,
            ) { dialog = SettingsDialog.BACKUP_PASSWORD }
            PrimaryButton(
                text = if (busy) "Backing up…" else "Back up now",
                icon = Icons.Rounded.CloudUpload,
                enabled = !busy,
                onClick = { if (hasFile) vm.backupNow() else backupFileLauncher.launch(AutoBackup.FILE_NAME) },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
            )
        }

        // ---- Data ----
        GroupTitle("Your data")
        SettingsCard(padded = false) {
            SettingRow(Icons.Rounded.SaveAlt, "Save a one-time copy", "A dated copy anywhere you like, separate from the backup", enabled = !busy) {
                backupLauncher.launch("daily-tracker-backup-${LocalDate.now()}.json")
            }
            SettingRow(Icons.Rounded.Restore, "Restore a backup", "Replaces what's on this phone", enabled = !busy) {
                dialog = SettingsDialog.RESTORE
            }
            SettingRow(Icons.Rounded.TableView, "Export to Excel (CSV)", "Tasks, money or both — date by date, for Excel or Google Sheets", enabled = !busy) {
                dialog = SettingsDialog.EXPORT
            }
            SettingRow(
                Icons.Rounded.DeleteForever,
                "Erase all data",
                "Delete every task and entry from this phone",
                enabled = !busy,
                tint = Tracker.colors.expense,
                titleColor = Tracker.colors.expense,
            ) { dialog = SettingsDialog.ERASE }
        }

        SettingsCard(padded = false) {
            SettingRow(
                Icons.Rounded.PrivacyTip,
                "Privacy policy",
                "No account, no ads, no tracking",
            ) { showPolicy = true }
        }
        Text(
            "Daysum ${BuildConfig.VERSION_NAME} · Your day, summed up · Everything stays on your phone\n" +
                com.allenpeter.dailytracker.data.BuiltInVoice.CREDITS,
            style = MaterialTheme.typography.bodySmall,
            color = Tracker.colors.faint,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }

    val cur = s
    when (dialog) {
        SettingsDialog.CURRENCY -> CurrencyDialog(
            current = cur.currencyCode,
            onDismiss = { dialog = SettingsDialog.NONE },
            onPick = {
                vm.setCurrency(it)
                dialog = SettingsDialog.NONE
            },
        )
        SettingsDialog.BUDGET -> Unit
        SettingsDialog.CHECK_IN_TIME -> TimePickerSheet(
            initial = cur.checkInTime,
            title = "Daily check-in time",
            onDismiss = { dialog = SettingsDialog.NONE },
            onPicked = {
                vm.setCheckInTime(it)
                dialog = SettingsDialog.NONE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsOn) {
                    notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
        SettingsDialog.BACKUP_FREQUENCY -> FrequencyDialog(
            current = cur.backupFrequency,
            onDismiss = { dialog = SettingsDialog.NONE },
            onPick = {
                vm.setBackupFrequency(it)
                dialog = SettingsDialog.NONE
            },
        )
        SettingsDialog.RESTORE -> AlertDialog(
            onDismissRequest = { dialog = SettingsDialog.NONE },
            title = { Text("Restore a backup?") },
            text = {
                Text(
                    "Everything currently on this phone will be replaced by the backup." +
                        if (cur.backupUri != null) "\n\nYour backup: ${AutoBackupPlan.lastLabel(cur.lastBackupAt, LocalDate.now(), DateFormat.is24HourFormat(context))}" else "",
                )
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        dialog = SettingsDialog.NONE
                        // Some file managers label .json as octet-stream or text, so accept those too.
                        restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                    }) { Text("Choose file") }
                    if (cur.backupUri != null) {
                        TextButton(onClick = {
                            dialog = SettingsDialog.NONE
                            vm.restoreFromBackupFile()
                        }) { Text("Restore") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { dialog = SettingsDialog.NONE }) { Text("Cancel") } },
        )
        SettingsDialog.EXPORT -> AlertDialog(
            onDismissRequest = { dialog = SettingsDialog.NONE },
            title = { Text("Export to Excel") },
            text = {
                Column {
                    Text(
                        "Choose what to include. Rows are sorted date by date.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    ExportOption("Tasks", "Done or open, time, tag, steps, notes", exportTasks) { exportTasks = it }
                    ExportOption("Money", "Income and spending, category, amount, paid with", exportMoney) { exportMoney = it }
                    if (exportTasks && exportMoney) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Both go in one sheet with a Kind column (Task / Money), so each day shows its tasks and spending together.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = exportTasks || exportMoney,
                    onClick = {
                        dialog = SettingsDialog.NONE
                        val what = when {
                            exportTasks && exportMoney -> "tasks-money"
                            exportTasks -> "tasks"
                            else -> "money"
                        }
                        csvLauncher.launch("daysum-$what-${LocalDate.now()}.csv")
                    },
                ) { Text("Export") }
            },
            dismissButton = { TextButton(onClick = { dialog = SettingsDialog.NONE }) { Text("Cancel") } },
        )
        SettingsDialog.BACKUP_PASSWORD -> BackupPasswordDialog(
            hasPassword = cur.backupPassword != null,
            onDismiss = { dialog = SettingsDialog.NONE },
            onSave = {
                vm.setBackupPassword(it)
                dialog = SettingsDialog.NONE
            },
        )
        SettingsDialog.ERASE -> ConfirmDialog(
            title = "Erase all data?",
            message = "Every task, entry, reminder and setting will be permanently deleted from this phone.",
            confirmLabel = "Erase",
            destructive = true,
            onDismiss = { dialog = SettingsDialog.NONE },
            onConfirm = {
                dialog = SettingsDialog.NONE
                vm.eraseAll()
            },
        )
        SettingsDialog.SMS_INFO -> if (!com.allenpeter.dailytracker.data.Features.AUTO_SMS) AlertDialog(
            onDismissRequest = { dialog = SettingsDialog.NONE },
            title = { Text("Add a bank SMS") },
            text = {
                Text(
                    "Two quick ways, no permissions needed:\n\n" +
                        "• In your Messages app, long-press the bank, card or UPI SMS → Share → Add to Daysum.\n" +
                        "• Or copy the SMS and paste it into the assistant (Ask AI).\n\n" +
                        "Daysum reads the amount, shop and date and adds the entry. You can edit it any time. " +
                        "Daysum never reads your other messages.",
                )
            },
            confirmButton = { TextButton(onClick = { dialog = SettingsDialog.NONE }) { Text("Got it") } },
        ) else AlertDialog(
            onDismissRequest = { dialog = SettingsDialog.NONE },
            title = { Text("Add bank SMS automatically?") },
            text = {
                Text(
                    "Daysum will read new SMS on this phone and keep only bank, card and UPI payment messages " +
                        "(amount, shop, card or UPI). OTPs, offers and personal messages are ignored and never saved.\n\n" +
                        "Nothing is uploaded — Daysum has no internet access. You can turn this off any time.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = SettingsDialog.NONE
                    smsPermission.launch(arrayOf(android.Manifest.permission.RECEIVE_SMS, android.Manifest.permission.READ_SMS))
                }) { Text("Allow SMS access") }
            },
            dismissButton = { TextButton(onClick = { dialog = SettingsDialog.NONE }) { Text("Not now") } },
        )
        SettingsDialog.PAY_SETUP -> AlertDialog(
            onDismissRequest = { dialog = SettingsDialog.NONE },
            title = { Text("Spot bank payments automatically?") },
            text = {
                Text(
                    "When your bank texts you or its app sends an alert, Daysum spots the payment and asks if you want to add it " +
                        "— for example “AED 45.00 at Lulu Hypermarket”.\n\n" +
                        "• Only payment alerts are used. Chats, OTPs, offers and other notifications are ignored and never stored.\n" +
                        "• Nothing is added until you tap Add.\n" +
                        "• Nothing leaves your phone — Daysum has no internet access.\n\n" +
                        "Next, Android opens “Notification access”: switch on Daysum, then come back.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = SettingsDialog.NONE
                    com.allenpeter.dailytracker.data.PaymentSpotter.setOn(context, true)
                    payVersion++
                    com.allenpeter.dailytracker.data.PaymentSpotter.openAccessSettings(context)
                }) { Text("Turn on") }
            },
            dismissButton = { TextButton(onClick = { dialog = SettingsDialog.NONE }) { Text("Not now") } },
        )
        SettingsDialog.PAY_FINISH -> AlertDialog(
            onDismissRequest = { dialog = SettingsDialog.NONE },
            title = { Text("Allow notification access") },
            text = {
                Text(
                    "In Android settings, find Daysum under “Notification access” (or “Device & app notifications”) and switch it on.\n\n" +
                        "If Android says “Restricted setting”: open Settings → Apps → Daysum, tap ⋮ (top right) → " +
                        "“Allow restricted settings”, then try again.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = SettingsDialog.NONE
                    com.allenpeter.dailytracker.data.PaymentSpotter.openAccessSettings(context)
                }) { Text("Open settings") }
            },
            dismissButton = {
                TextButton(onClick = {
                    dialog = SettingsDialog.NONE
                    com.allenpeter.dailytracker.data.PaymentSpotter.setOn(context, false)
                    payVersion++
                }) { Text("Cancel setup") }
            },
        )
        SettingsDialog.PAY_OPTIONS -> AlertDialog(
            onDismissRequest = { dialog = SettingsDialog.NONE },
            title = { Text("Bank payments") },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    // Where to read payments from — any mix (at least one stays ticked).
                    Text(
                        "Read payments from:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    com.allenpeter.dailytracker.data.PaymentSpotter.Source.entries.forEach { src ->
                        val on = remember(payVersion) { com.allenpeter.dailytracker.data.PaymentSpotter.sourceOn(context, src) }
                        val othersOn = remember(payVersion) {
                            com.allenpeter.dailytracker.data.PaymentSpotter.Source.entries.count { it != src && com.allenpeter.dailytracker.data.PaymentSpotter.sourceOn(context, it) }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !on || othersOn > 0) {
                                    com.allenpeter.dailytracker.data.PaymentSpotter.setSource(context, src, !on)
                                    payVersion++
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(
                                checked = on,
                                enabled = !on || othersOn > 0,
                                onCheckedChange = {
                                    com.allenpeter.dailytracker.data.PaymentSpotter.setSource(context, src, it)
                                    payVersion++
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(src.label, style = MaterialTheme.typography.bodyLarge)
                                Text(src.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "When a payment is spotted:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    // Any mix. Adding automatically leaves nothing to review; at least one stays ticked.
                    val nOn = remember(payVersion) { com.allenpeter.dailytracker.data.PaymentSpotter.notifyOn(context) }
                    val rOn = remember(payVersion) { com.allenpeter.dailytracker.data.PaymentSpotter.reviewOn(context) }
                    val aOn = remember(payVersion) { com.allenpeter.dailytracker.data.PaymentSpotter.autoAddOn(context) }
                    val onCount = listOf(nOn, rOn, aOn).count { it }
                    listOf(
                        Triple("Notify me", "A notification for each payment — Add, Edit or Ignore (or Undo when added automatically)", nOn),
                        Triple("Keep in Daybook to review", if (aOn) "Not needed while payments are added automatically" else "Tick, edit, then add them together", rOn),
                        Triple("Add automatically", "Straight into the Daybook — duplicates are always skipped", aOn),
                    ).forEachIndexed { index, (label, detail, on) ->
                        // Can't untick the last one; "review" can't be ticked while adding automatically.
                        val enabled = !(on && onCount == 1) && !(index == 1 && aOn)
                        fun toggle(v: Boolean) {
                            when (index) {
                                0 -> com.allenpeter.dailytracker.data.PaymentSpotter.setAction(context, notify = v)
                                1 -> com.allenpeter.dailytracker.data.PaymentSpotter.setAction(context, review = v)
                                else -> com.allenpeter.dailytracker.data.PaymentSpotter.setAction(context, auto = v)
                            }
                            payVersion++
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = enabled) { toggle(!on) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(checked = on, enabled = enabled, onCheckedChange = { toggle(it) })
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "The same payment is never added twice — even when your bank app, wallet and SMS all report it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { dialog = SettingsDialog.PAY_LOG }, contentPadding = PaddingValues(0.dp)) {
                        Text("Payment missing? See what Daysum read →")
                    }
                    if (!batteryOk) {
                        TextButton(onClick = { dialog = SettingsDialog.BATTERY }, contentPadding = PaddingValues(0.dp)) {
                            Text("Payments not showing up? Phone tips →")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = SettingsDialog.NONE }) { Text("Done") } },
            dismissButton = {
                TextButton(onClick = {
                    dialog = SettingsDialog.NONE
                    com.allenpeter.dailytracker.data.PaymentSpotter.setOn(context, false)
                    payVersion++
                    messenger.show("Turned off. You can also remove Daysum from Notification access in Android settings.")
                }) { Text("Turn off", color = MaterialTheme.colorScheme.error) }
            },
        )
        SettingsDialog.PAY_LOG -> {
            var logVersion by remember { mutableStateOf(0) }
            val log = remember(logVersion) { com.allenpeter.dailytracker.data.PaymentSpotter.alertLog(context) }
            val fmt = remember { java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, h:mm a") }
            AlertDialog(
                onDismissRequest = { dialog = SettingsDialog.PAY_OPTIONS },
                title = { Text("What Daysum read") },
                text = {
                    Column(Modifier.heightIn(max = 460.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                        Text(
                            "Notifications from bank, card and wallet apps in the last 2 days, and what Daysum did with each. " +
                                "Kept only on this phone. If a payment is missing, take a screenshot of this list and share it with support.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        if (log.isEmpty()) {
                            Text(
                                "Nothing yet. If you got a bank alert after turning this on and it isn't here, Android isn't passing it to Daysum — " +
                                    "check Notification access and the battery settings for Daysum.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        log.forEach { e ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Text(
                                    e.app + " · " + java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault()).format(fmt),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (e.title.isNotBlank()) Text(e.title, style = MaterialTheme.typography.labelLarge)
                                Text(e.text.ifBlank { "(no text)" }, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(
                                    e.outcome,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (e.outcome.startsWith("Spotted")) com.allenpeter.dailytracker.ui.theme.Tracker.colors.income else MaterialTheme.colorScheme.error,
                                )
                            }
                            androidx.compose.material3.HorizontalDivider()
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = SettingsDialog.PAY_OPTIONS }) { Text("Done") } },
                dismissButton = {
                    if (log.isNotEmpty()) TextButton(onClick = {
                        com.allenpeter.dailytracker.data.PaymentSpotter.clearAlertLog(context)
                        logVersion++
                    }) { Text("Clear") }
                },
            )
        }
        SettingsDialog.GUIDE -> androidx.compose.ui.window.Dialog(
            onDismissRequest = { dialog = SettingsDialog.NONE },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            com.allenpeter.dailytracker.ui.intro.GuideScreen(
                currencyCode = cur.currencyCode,
                finishLabel = "Got it",
                onFinish = { dialog = SettingsDialog.NONE },
                onSkip = { dialog = SettingsDialog.NONE },
            )
        }
        SettingsDialog.BATTERY -> {
            val guide = remember { com.allenpeter.dailytracker.data.KeepAlive.guide() }
            AlertDialog(
                onDismissRequest = { dialog = SettingsDialog.NONE },
                title = { Text("Phone tips") },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "If payments or reminders sometimes don't show up, these ${guide.brand} settings help:",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        guide.steps.forEachIndexed { i, step ->
                            Row {
                                Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(22.dp))
                                Text(step, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { com.allenpeter.dailytracker.data.KeepAlive.openAppInfo(context) }) { Text("App info") }
                            if (guide.hasAutoStart) {
                                TextButton(onClick = { com.allenpeter.dailytracker.data.KeepAlive.openAutoStart(context) }) { Text("Auto-start") }
                            } else {
                                TextButton(onClick = { com.allenpeter.dailytracker.data.KeepAlive.openBatteryList(context) }) { Text("Battery list") }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = SettingsDialog.NONE }) { Text("Done") } },
            )
        }
        SettingsDialog.OTHER_CURRENCIES -> {
            val extras = com.allenpeter.dailytracker.data.MyCurrencies.extras(context)
            AlertDialog(
                onDismissRequest = { dialog = SettingsDialog.NONE },
                title = { Text("Other currencies") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Currencies you sometimes pay or get paid in — like INR back home. When adding an entry, tap the " +
                                "currency and type the amount as it was; Daysum converts it to ${cur.currencyCode} at the exchange rate " +
                                "(you can change it) and keeps the original in the note. Everything stays in one simple book.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        if (extras.isEmpty()) {
                            Text("None yet.", style = MaterialTheme.typography.bodyLarge)
                        }
                        extras.forEach { code ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(currencyLabel(code), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    com.allenpeter.dailytracker.data.MyCurrencies.remove(context, code)
                                    payVersion++
                                }) { Text("Remove") }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = SettingsDialog.NONE }) { Text("Done") } },
                dismissButton = { TextButton(onClick = { dialog = SettingsDialog.ADD_CURRENCY }) { Text("Add currency") } },
            )
        }
        SettingsDialog.ADD_CURRENCY -> CurrencyDialog(
            current = "",
            title = "Add a currency",
            hint = "Pick the currency of your other account. Your main currency stays ${cur.currencyCode}.",
            onDismiss = { dialog = SettingsDialog.OTHER_CURRENCIES },
            onPick = {
                if (it != cur.currencyCode) com.allenpeter.dailytracker.data.MyCurrencies.add(context, it)
                payVersion++
                dialog = SettingsDialog.OTHER_CURRENCIES
            },
        )
        SettingsDialog.SMS_IMPORT -> ConfirmDialog(
            title = "Import recent bank SMS?",
            message = "Add payments from the last 30 days that aren't in your Daybook yet. You can edit or delete any of them.",
            confirmLabel = "Import",
            onDismiss = { dialog = SettingsDialog.NONE },
            onConfirm = {
                dialog = SettingsDialog.NONE
                vm.importSms()
            },
        )
        SettingsDialog.NONE -> Unit
    }
}

private fun openNotificationSettings(context: android.content.Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }
}

@Composable
private fun FrequencyDialog(current: BackupFrequency, onDismiss: () -> Unit, onPick: (BackupFrequency) -> Unit) {
    val order = listOf(BackupFrequency.DAILY, BackupFrequency.WEEKLY, BackupFrequency.MONTHLY, BackupFrequency.OFF)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Back up automatically") },
        text = {
            Column(Modifier.selectableGroup()) {
                order.forEach { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = f == current, role = Role.RadioButton) { onPick(f) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = f == current, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(f.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Runs around 2 AM when the battery isn't low. Your backup file is replaced each time, just like WhatsApp.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp).semantics { heading() },
    )
}

@Composable
private fun SettingsCard(padded: Boolean = true, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tracker.colors.card)
            .border(1.dp, Tracker.colors.line, shape)
            .padding(if (padded) PaddingValues(16.dp) else PaddingValues(vertical = 4.dp)),
    ) { content() }
}

@Composable
private fun ThemeTile(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Tracker.colors.card2)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.primary,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    trailing: ImageVector? = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
    onClick: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) titleColor else Tracker.colors.faint)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onClick != null && trailing != null) {
            Icon(trailing, contentDescription = null, tint = Tracker.colors.faint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onRowClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(
                if (onRowClick != null && checked) {
                    Modifier.clickable(onClick = onRowClick)
                } else {
                    Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                },
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = MaterialTheme.colorScheme.primary
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun currencyLabel(code: String): String {
    val c = Money.currencyOrDefault(code)
    return "${c.currencyCode} · ${c.getDisplayName(Locale.getDefault())}"
}

/** Popular in India, the Gulf and globally first; then every other ISO currency. */
private val POPULAR = listOf(
    "AED", "INR", "USD", "EUR", "GBP", "SAR", "QAR", "OMR", "KWD", "BHD",
    "SGD", "MYR", "AUD", "CAD", "JPY", "CNY", "LKR", "BDT", "PKR", "NPR", "PHP", "EGP", "ZAR", "NGN", "KES",
)

@Composable
fun CurrencyDialog(
    current: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    title: String = "Currency",
    hint: String = "Changing currency only changes the symbol shown; amounts aren't converted.",
) {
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
        title = { Text(title) },
        text = {
            Column {
                Text(
                    hint,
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
                    shape = RoundedCornerShape(14.dp),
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


/** One tickable line in the Export to Excel dialog. */
@Composable
private fun ExportOption(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
