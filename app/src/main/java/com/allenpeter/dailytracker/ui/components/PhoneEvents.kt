package com.allenpeter.dailytracker.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.PhoneCalendar
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Access to the phone's calendar, from any screen. */
class PhoneCalendarAccess(val allowed: Boolean, val dismissed: Boolean, val request: () -> Unit, val dismiss: () -> Unit, val version: Int)

@Composable
fun rememberPhoneCalendar(): PhoneCalendarAccess {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(PhoneCalendar.canRead(context)) }
    var dismissed by remember { mutableStateOf(PhoneCalendar.dismissed(context)) }
    var version by remember { mutableIntStateOf(0) }
    // Coming back to the app (e.g. after adding a meeting in Google Calendar): read the calendar again.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        val now = PhoneCalendar.canRead(context)
        // Just switched on in Android settings: show the events straight away.
        if (now && !allowed) PhoneCalendar.setShowing(context, true)
        allowed = now
        version++
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        version++
        if (granted) {
            PhoneCalendar.setShowing(context, true)
        } else {
            PhoneCalendar.dismiss(context)
            dismissed = true
        }
    }
    return PhoneCalendarAccess(
        allowed = allowed,
        dismissed = dismissed,
        request = {
            val activity = context.findActivity()
            // After two "Don't allow" taps Android stops showing its prompt — then open Daysum's
            // App info so the user can switch Calendar on under Permissions.
            val blocked = PhoneCalendar.asked(context) && activity != null &&
                !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_CALENDAR)
            dismissed = false
            if (blocked) {
                openAppPermissions(context)
            } else {
                PhoneCalendar.markAsked(context)
                launcher.launch(Manifest.permission.READ_CALENDAR)
            }
        },
        dismiss = {
            PhoneCalendar.dismiss(context)
            dismissed = true
        },
        version = version,
    )
}

private fun android.content.Context.findActivity(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

/** Daysum's App info page (Permissions → Calendar → Allow). */
fun openAppPermissions(context: android.content.Context) {
    val intent = android.content.Intent(
        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        android.net.Uri.parse("package:" + context.packageName),
    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
    android.widget.Toast.makeText(context, "Tap Permissions → Calendar → Allow", android.widget.Toast.LENGTH_LONG).show()
}

/** The phone's events on [day] (empty until calendar access is allowed). */
@Composable
fun phoneEventsOn(day: LocalDate, access: PhoneCalendarAccess): State<List<PhoneCalendar.Event>> {
    val context = LocalContext.current
    // Respects Settings → "Show Google Calendar events" on every screen.
    val show = PhoneCalendar.showing(context)
    return produceState(emptyList(), day, access.allowed, access.version, show) {
        value = if (access.allowed && show) withContext(Dispatchers.IO) { PhoneCalendar.eventsOn(context, day) } else emptyList()
    }
}

fun eventTime(e: PhoneCalendar.Event, is24: Boolean): String {
    if (e.allDay) return "All day"
    val f = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault())
    val zone = ZoneId.systemDefault()
    val s = Instant.ofEpochMilli(e.start).atZone(zone).toLocalTime()
    val en = Instant.ofEpochMilli(e.end).atZone(zone).toLocalTime()
    return "${s.format(f)} – ${en.format(f)}"
}

/** A meeting from the phone's calendar: colour bar, title, time. Tap to open it in the calendar app. */
@Composable
fun PhoneEventRow(e: PhoneCalendar.Event, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val c = Tracker.colors
    val bar = if (e.color != 0) Color(e.color) else MaterialTheme.colorScheme.primary
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.card)
            .clickable(onClickLabel = "Open in calendar") { PhoneCalendar.open(context, e) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(bar))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                listOfNotNull(eventTime(e, is24), e.location).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Icon(Icons.Rounded.CalendarMonth, contentDescription = "From your calendar", tint = c.faint, modifier = Modifier.size(18.dp))
    }
}

/** One-time invite to show the phone's calendar events, with a clear "No thanks". */
@Composable
fun CalendarInviteCard(access: PhoneCalendarAccess) {
    AppCard(color = MaterialTheme.colorScheme.primaryContainer) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("See your meetings here too", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Show events from your phone's calendar (Google, Outlook …) next to your tasks. Read-only — nothing leaves your phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row {
                    FilledTonalButton(onClick = access.request) { Text("Allow") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = access.dismiss) { Text("No thanks") }
                }
            }
        }
    }
}
