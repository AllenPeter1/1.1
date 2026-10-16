package com.allenpeter.dailytracker.ui.intro

import android.Manifest
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.reminders.Notifications
import com.allenpeter.dailytracker.ui.components.BudgetDialog
import com.allenpeter.dailytracker.ui.components.PrimaryButton
import com.allenpeter.dailytracker.ui.settings.CurrencyDialog
import com.allenpeter.dailytracker.ui.theme.Jakarta
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TITLE = "Daysum"

/**
 * Opening animation: the logo pops in and each letter of "Daysum" drops into place.
 * First run: then a "Get started" button and a short setup page. Later launches: a quick
 * version that moves on by itself.
 */
@Composable
fun IntroScreen(
    firstRun: Boolean,
    brand: Color,
    defaultCurrency: String,
    onFinished: (currency: String, budgetCents: Long) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(0) }
    AnimatedContent(targetState = page, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "intro") { p ->
        when (p) {
            0 -> Splash(
                brand = brand,
                quick = !firstRun,
                // First run: straight to setup — the hands-on tour then teaches the app on the real screens.
                onContinue = { if (firstRun) page = 2 else onFinished(defaultCurrency, -1) },
            )
            // First run: a short "how it works" guide (skippable), then the two setup choices.
            1 -> GuideScreen(
                currencyCode = defaultCurrency,
                finishLabel = "Set up Daysum",
                onFinish = { page = 2 },
                onSkip = { page = 2 },
            )
            else -> Setup(defaultCurrency, onFinished)
        }
    }
}

@Composable
private fun Splash(brand: Color, quick: Boolean, onContinue: () -> Unit) {
    val context = LocalContext.current
    val reduceMotion = remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
    val speed = if (quick) 0.6f else 1f
    val logo = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val letters = remember { List(TITLE.length) { Animatable(if (reduceMotion) 1f else 0f) } }
    val tagline = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val button = remember { Animatable(if (reduceMotion || quick) 1f else 0f) }
    val dropPx = with(LocalDensity.current) { 80.dp.toPx() }

    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            launch { logo.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow)) }
            letters.forEachIndexed { i, a ->
                launch {
                    delay(((550 + i * 70) * speed).toLong())
                    a.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 260f))
                }
            }
            launch {
                delay((1600 * speed).toLong())
                tagline.animateTo(1f, tween(500))
            }
            if (!quick) {
                launch {
                    delay(2100L)
                    button.animateTo(1f, tween(450))
                }
            }
        }
        if (quick) {
            delay(if (reduceMotion) 300L else 1700L)
            onContinue()
        }
    }

    val pulse = rememberInfiniteTransition(label = "pulse")
    val ring by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Restart),
        label = "ring",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(brand)
            .systemBarsPadding(),
    ) {
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(150.dp)) {
                if (!reduceMotion) {
                    Box(
                        Modifier
                            .size(96.dp)
                            .graphicsLayer {
                                val s = 1f + 0.5f * ring
                                scaleX = s
                                scaleY = s
                                alpha = 0.35f * (1f - ring) * logo.value.coerceIn(0f, 1f)
                            }
                            .clip(RoundedCornerShape(30.dp))
                            .border(3.dp, Color.White, RoundedCornerShape(30.dp)),
                    )
                }
                Box(
                    Modifier
                        .size(96.dp)
                        .graphicsLayer {
                            scaleX = logo.value
                            scaleY = logo.value
                            rotationZ = (1f - logo.value) * -25f
                        }
                        .clip(RoundedCornerShape(30.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.EventAvailable, contentDescription = null, tint = brand, modifier = Modifier.size(52.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.clearAndSetSemantics { contentDescription = TITLE; heading() }) {
                TITLE.forEachIndexed { i, ch ->
                    val a = letters[i]
                    Text(
                        ch.toString(),
                        color = Color.White,
                        fontFamily = Jakarta,
                        fontSize = 38.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                        modifier = Modifier.graphicsLayer {
                            translationY = (1f - a.value) * -dropPx
                            alpha = a.value.coerceIn(0f, 1f)
                            val s = 0.6f + 0.4f * a.value
                            scaleX = s
                            scaleY = s
                        },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Your day, summed up",
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.graphicsLayer {
                    alpha = tagline.value
                    translationY = (1f - tagline.value) * 24f
                },
            )
        }
        if (!quick) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(24.dp)
                    .graphicsLayer {
                        alpha = button.value
                        translationY = (1f - button.value) * 40f
                    },
            ) {
                PrimaryButton(
                    text = "Get started",
                    onClick = onContinue,
                    enabled = button.value > 0.5f,
                    container = Color.White,
                    content = brand,
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "No account needed. Everything stays on your phone.",
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Setup(defaultCurrency: String, onFinished: (String, Long) -> Unit) {
    val context = LocalContext.current
    var currency by rememberSaveable { mutableStateOf(defaultCurrency) }
    var budget by rememberSaveable { mutableStateOf(0L) }
    var pickCurrency by rememberSaveable { mutableStateOf(false) }
    var editBudget by rememberSaveable { mutableStateOf(false) }
    var notifications by remember { mutableStateOf(Notifications.canPost(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text("Make it yours", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            Text(
                "Two quick choices. You can change any of them later in Settings.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            SetupRow(
                icon = Icons.Rounded.AccountBalanceWallet,
                title = "Currency",
                value = "${Money.currencyOrDefault(currency).currencyCode} · ${Money.currencyOrDefault(currency).getDisplayName(Locale.getDefault())}",
                done = true,
                onClick = { pickCurrency = true },
            )
            SetupRow(
                icon = Icons.Rounded.NotificationsActive,
                title = "Reminders",
                value = if (notifications) "Allowed — tasks can remind you" else "Allow notifications for task reminders",
                done = notifications,
                onClick = {
                    if (!notifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
            )
            Spacer(Modifier.height(4.dp))
            Feature(Icons.Rounded.TaskAlt, "Tasks with reminders and repeats")
            Feature(Icons.Rounded.CalendarMonth, "A calendar of what you did and spent")
            Feature(Icons.Rounded.Savings, "A Daybook with goals and insights")
        }
        PrimaryButton(
            text = "Start using Daysum",
            onClick = { onFinished(currency, budget) },
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }

    if (pickCurrency) {
        CurrencyDialog(current = currency, onDismiss = { pickCurrency = false }, onPick = {
            currency = it
            pickCurrency = false
        })
    }
    if (editBudget) {
        BudgetDialog(currencyCode = currency, currentCents = budget, onDismiss = { editBudget = false }, onSave = {
            budget = it
            editBudget = false
        })
    }
}

@Composable
private fun SetupRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String, done: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tracker.colors.card)
            .border(1.dp, Tracker.colors.line, shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (done) Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", tint = Tracker.colors.income)
    }
}

@Composable
private fun Feature(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
