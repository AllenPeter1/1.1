package com.allenpeter.dailytracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.AppConfig
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Current time, refreshed every second while the composable is on screen. */
@Composable
fun rememberNow(): ZonedDateTime {
    val now by produceState(initialValue = ZonedDateTime.now()) {
        while (true) {
            value = ZonedDateTime.now()
            delay(1000L - (System.currentTimeMillis() % 1000L))
        }
    }
    return now
}

/**
 * The V1 masthead: greeting on the left; a live local clock with today's date, plus a second
 * "Chennai" clock (hidden when the phone is already on that time zone).
 */
@Composable
fun GreetingHeader(modifier: Modifier = Modifier) {
    val now = rememberNow()
    val timeFormat = remember { DateTimeFormatter.ofPattern("hh:mm:ss", Locale.getDefault()) }
    val periodFormat = remember { DateTimeFormatter.ofPattern("a", Locale.ENGLISH) }
    val secondZone = remember { runCatching { ZoneId.of(AppConfig.SECOND_CLOCK_ZONE) }.getOrNull() }
    val showSecond = secondZone != null && secondZone.rules.getOffset(now.toInstant()) != now.offset
    val gradient: Brush = Tracker.colors.gradient

    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(
            Dates.greeting(now.hour),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(
                Modifier.clearAndSetSemantics {
                    contentDescription = "Time ${now.format(timeFormat)} ${now.format(periodFormat)}, ${Dates.headerDate(now.toLocalDate())}"
                },
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(now.format(timeFormat), style = NumberStyles.clockLarge.copy(brush = gradient))
                    Text(
                        " " + now.format(periodFormat),
                        style = NumberStyles.clockSmall.copy(brush = gradient),
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                Text(
                    Dates.headerDate(now.toLocalDate()),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showSecond && secondZone != null) {
                val there = now.withZoneSameInstant(secondZone)
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "${AppConfig.SECOND_CLOCK_LABEL} time ${there.format(timeFormat)} ${there.format(periodFormat)}"
                    },
                ) {
                    Text(
                        AppConfig.SECOND_CLOCK_LABEL.uppercase(),
                        style = NumberStyles.label,
                        color = MaterialTheme.colorScheme.outline,
                    )
                    Text(
                        there.format(timeFormat) + " " + there.format(periodFormat),
                        style = NumberStyles.clockSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
