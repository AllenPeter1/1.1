package com.allenpeter.dailytracker.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.allenpeter.dailytracker.AppConfig
import com.allenpeter.dailytracker.ui.theme.Tracker

/** One part of the policy: a heading and its paragraphs (a line starting with "• " is a point). */
private data class PolicySection(val title: String, val lines: List<String>)

private val POLICY = listOf(
    PolicySection(
        "The short version",
        listOf(
            "Daysum does not collect, send, sell or share any personal data. There is no account, no ads, no analytics and no tracking. The app does not even have permission to use the internet.",
        ),
    ),
    PolicySection(
        "Data stored on your phone",
        listOf(
            "Your tasks, money entries and settings are saved only in the app's private storage on your phone. Nobody else — including the developer — can see them.",
        ),
    ),
    PolicySection(
        "Backups and exports",
        listOf(
            "• Files you create: \"Export to CSV\" and \"Back up to a file\" write a file to the place you pick (for example Downloads or Google Drive). That file is yours. With \"Protect with a password\" on, backups are encrypted (AES-256).",
            "• Automatic backup: if you choose a backup location, Daysum refreshes that one file when you tap \"Back up now\" and, if you turn it on, on the schedule you pick. If the location is Google Drive, the Drive app uploads it to your own account. Daysum never signs in to Google and the developer cannot see the file.",
            "• Android device backup: if Google backup is on for your phone, Android may include Daysum's data in your personal, encrypted device backup. This is handled by Google under your account.",
        ),
    ),
    PolicySection(
        "Problem reports",
        listOf(
            "If Daysum closes unexpectedly, a short technical report (error details, app version, phone model — no tasks, amounts or personal data) is kept on your phone. Next time you open the app you're asked whether to send it, using an app you choose such as email. If you say no, it is deleted.",
        ),
    ),
    PolicySection(
        "Permissions — all optional",
        listOf(
            "• Notifications — to show your reminders and the daily check-in.",
            "• Alarms & reminders — so reminders ring at the exact minute you chose.",
            "• Run at start-up — to put your reminders back after the phone restarts.",
            "• Bank payment alerts (off by default) — only if you turn on \"Spot bank payments\" and allow Notification access. Daysum checks each new notification only to see whether it is a completed bank, card or UPI payment. If it is, it keeps just the amount, currency, payee, payment type and time. Chats, one-time passwords, offers and everything else are ignored and never stored. Daysum cannot read your SMS inbox.",
            "• Text you share to Daysum — when you share or paste a bank message or any text, Daysum reads only that text to create the entry or task.",
            "• Microphone — only while the listening card is open, using your phone's own speech recognition. Audio is never recorded, stored or sent by Daysum.",
            "• Calendar (read-only) — only if you allow it, to show your events next to your tasks. Daysum never changes or copies them.",
            "• Fingerprint / screen lock — only for App lock. Daysum never sees your fingerprint; Android only says whether you unlocked.",
            "Daysum does not access your contacts, location, camera or any files except the ones you pick.",
        ),
    ),
    PolicySection(
        "Children",
        listOf("Daysum is a general productivity and budgeting app and is not aimed at children under 13. It collects no data from anyone."),
    ),
    PolicySection(
        "Deleting your data",
        listOf("Use Settings → \"Erase all data\", or uninstall Daysum. Both remove everything the app stored on your phone."),
    ),
    PolicySection(
        "Changes",
        listOf("If this policy ever changes — for example if a future feature needs data to leave your phone — it will be updated here and explained in the app before that feature is used."),
    ),
)

/** The privacy policy, built into the app: readable offline, no web page needed. */
@Composable
fun PrivacyPolicyScreen(onClose: () -> Unit) {
    val c = Tracker.colors
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Text("Privacy policy", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() })
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Your data stays on your phone", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("No account · No ads · No tracking · No internet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item {
                    Text("Daysum · Last updated ${AppConfig.PRIVACY_UPDATED}", style = MaterialTheme.typography.labelMedium, color = c.faint)
                }
                items(POLICY) { s -> Section(s) }
                item {
                    Section(
                        PolicySection(
                            "Contact",
                            listOf(
                                if (AppConfig.SUPPORT_EMAIL.isNotBlank()) "Questions? Email ${AppConfig.SUPPORT_EMAIL}."
                                else "Questions? Contact the developer through Daysum's Google Play page.",
                            ),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun Section(s: PolicySection) {
    val c = Tracker.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(1.dp, c.line, shape)
            .padding(16.dp),
    ) {
        Text(s.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() })
        s.lines.forEach { line ->
            Spacer(Modifier.height(6.dp))
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
