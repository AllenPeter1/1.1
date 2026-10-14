package com.allenpeter.dailytracker.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.animateFloat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.allenpeter.dailytracker.data.AssistantReply
import com.allenpeter.dailytracker.data.SmsCapture
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.ui.assistant.AssistantController
import com.allenpeter.dailytracker.ui.assistant.AssistantSheet
import com.allenpeter.dailytracker.ui.assistant.AssistantViewModel
import com.allenpeter.dailytracker.ui.assistant.LocalAssistant
import com.allenpeter.dailytracker.ui.assistant.rememberSpeechInput
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.calendar.CalendarScreen
import com.allenpeter.dailytracker.ui.daybook.DaybookScreen
import com.allenpeter.dailytracker.ui.entry.EntryScreen
import com.allenpeter.dailytracker.ui.entry.EntryViewModel
import com.allenpeter.dailytracker.ui.search.SearchScreen
import com.allenpeter.dailytracker.ui.settings.SettingsScreen
import com.allenpeter.dailytracker.ui.tasks.TaskSheet
import com.allenpeter.dailytracker.ui.tasks.TasksScreen
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate
import kotlinx.coroutines.launch

object Routes {
    const val TASKS = "tasks"
    const val CALENDAR = "calendar"
    const val DAYBOOK = "daybook"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val ENTRY =
        "entry?${EntryViewModel.ARG_ID}={${EntryViewModel.ARG_ID}}" +
            "&${EntryViewModel.ARG_DAY}={${EntryViewModel.ARG_DAY}}" +
            "&${EntryViewModel.ARG_TYPE}={${EntryViewModel.ARG_TYPE}}"

    fun newEntry(day: LocalDate? = null, type: TxType? = null): String = buildString {
        append("entry?")
        append(EntryViewModel.ARG_DAY).append('=').append(day?.toEpochDay() ?: EntryViewModel.NO_DAY)
        if (type != null) append('&').append(EntryViewModel.ARG_TYPE).append('=').append(type.name)
    }

    fun editEntry(id: Long): String = "entry?${EntryViewModel.ARG_ID}=$id"
}

private data class Tab(val route: String, val label: String, val selected: ImageVector, val unselected: ImageVector)

private val leftTabs = listOf(
    Tab(Routes.TASKS, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    Tab(Routes.CALENDAR, "Calendar", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
)
private val rightTabs = listOf(
    Tab(Routes.DAYBOOK, "Daybook", Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    Tab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
)
private val tabRoutes = (leftTabs + rightTabs).map { it.route }.toSet()

/** Adds tasks from the centre + button and from shortcuts, wherever the user is. */
class QuickAddViewModel(private val repository: TrackerRepository) : ViewModel() {
    fun save(task: TaskEntity) {
        if (task.text.isBlank()) return
        viewModelScope.launch { repository.addTask(task) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(
    shortcut: ShortcutAction?,
    onShortcutHandled: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val messenger = remember(scope, snackbar) { Messenger(scope, snackbar) }
    val quick = appViewModel { c, _ -> QuickAddViewModel(c.repository) }
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = currentRoute in tabRoutes
    var focusTaskField by rememberSaveable { mutableStateOf(false) }
    var showChooser by rememberSaveable { mutableStateOf(false) }
    var showTransfer by rememberSaveable { mutableStateOf(false) }
    /** Non-null while the "new task" sheet is open; the day it defaults to. */
    var newTaskDay by rememberSaveable { mutableStateOf<Long?>(null) }
    /** The day selected on the Calendar, so + on that screen adds to that day. */
    var calendarDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }

    fun targetDay(): LocalDate =
        if (currentRoute == Routes.CALENDAR) LocalDate.ofEpochDay(calendarDay) else LocalDate.now()

    var celebration by remember { mutableStateOf<Celebration?>(null) }
    val celebrate: (Celebration) -> Unit = remember { { c -> celebration = c } }

    // ---- Assistant: typed quick add, voice, shared / pasted SMS ----
    val context = LocalContext.current
    val assistantVm = appViewModel { c, _ -> AssistantViewModel(c) }
    val chat by assistantVm.chat.collectAsStateWithLifecycle()
    val thinking by assistantVm.thinking.collectAsStateWithLifecycle()
    val speakOn by assistantVm.speakReplies.collectAsStateWithLifecycle()

    /** Speaks the reply (if Talk back is on) and warns once if the media volume is at zero. */
    var warnedMuted by remember { mutableStateOf(false) }
    fun say(r: AssistantReply) {
        if (!speakOn) return
        assistantVm.speak(r)
        if (!warnedMuted && assistantVm.mediaMuted()) {
            warnedMuted = true
            messenger.show("Media volume is off. Turn it up to hear Daysum's reply.")
        }
    }
    /** True once the user spoke in this conversation: then replies are read aloud too. */
    var voiceChat by remember { mutableStateOf(false) }
    val taskLists by assistantVm.lists.collectAsStateWithLifecycle()
    val haptic = rememberHaptics()
    /** A task opened for editing from the assistant's "Edit" button. */
    var editTask by remember { mutableStateOf<TaskEntity?>(null) }

    fun afterAdd(r: AssistantReply, viaSheet: Boolean) {
        when (r.kind) {
            AssistantReply.Kind.TASK, AssistantReply.Kind.EXPENSE, AssistantReply.Kind.INCOME -> {
                haptic.success()
                celebrate(Celebration.Saved(if (r.kind == AssistantReply.Kind.TASK) "Task added" else "Saved"))
                if (!viaSheet) messenger.show(r.reply, "Undo") { assistantVm.undo(r) }
            }
            AssistantReply.Kind.ANSWER -> haptic.click()
            AssistantReply.Kind.NOT_UNDERSTOOD -> haptic.heavy()
        }
    }

    val openMic = rememberSpeechInput(
        onText = { text ->
            voiceChat = true
            assistantVm.handle(text, SmsCapture.SOURCE_VOICE, LocalDate.now(), showSheet = true) { r ->
                afterAdd(r, viaSheet = true)
                say(r)
            }
        },
        onProblem = { messenger.show(it) },
    )
    // Have the voice loaded a moment after the app opens, so even the first answer is quick.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2_500)
        assistantVm.warmUp()
    }
    // Load the voice while the user is still talking, so the answer starts straight away.
    val listen: () -> Unit = remember(openMic) {
        {
            assistantVm.warmUp()
            openMic()
        }
    }
    val assistantController = remember(listen) {
        AssistantController(
            listen = listen,
            submit = { text, day ->
                assistantVm.handle(text, SmsCapture.SOURCE_QUICK, day, showSheet = false) { r -> afterAdd(r, viaSheet = false) }
            },
            open = {
                haptic.click()
                assistantVm.openChat()
            },
        )
    }
    fun pasteSms() {
        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
        val text = runCatching { cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() }
            .getOrNull()?.trim()
        if (text.isNullOrEmpty()) {
            messenger.show("Copy a bank SMS first, then tap Paste bank SMS")
        } else {
            assistantVm.handle(text.take(1000), SmsCapture.SOURCE_SMS, LocalDate.now(), showSheet = true) { r -> afterAdd(r, viaSheet = true) }
        }
    }

    LaunchedEffect(shortcut) {
        when (val s = shortcut) {
            ShortcutAction.ADD_ENTRY -> navController.navigate(Routes.newEntry()) { launchSingleTop = true }
            ShortcutAction.ADD_TASK -> newTaskDay = LocalDate.now().toEpochDay()
            ShortcutAction.VOICE -> listen()
            ShortcutAction.OPEN_DAYBOOK -> navController.navigateTab(Routes.DAYBOOK)
            is ShortcutAction.OpenEntry -> navController.navigate(Routes.editEntry(s.id)) { launchSingleTop = true }
            is ShortcutAction.Shared -> assistantVm.handle(s.text, SmsCapture.SOURCE_SMS, LocalDate.now(), showSheet = true) { r ->
                afterAdd(r, viaSheet = true)
            }
            null -> Unit
        }
        if (shortcut != null) onShortcutHandled()
    }

    CompositionLocalProvider(
        LocalMessenger provides messenger,
        LocalCelebrate provides celebrate,
        LocalAssistant provides assistantController,
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            NavHost(
                navController = navController,
                startDestination = Routes.TASKS,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { fadeIn(tween(220)) },
                exitTransition = { fadeOut(tween(160)) },
            ) {
                composable(Routes.TASKS) {
                    TasksScreen(
                        focusAddField = focusTaskField,
                        onFocusHandled = { focusTaskField = false },
                        onSearch = { navController.navigate(Routes.SEARCH) },
                        onOpenDaybook = { navController.navigateTab(Routes.DAYBOOK) },
                    )
                }
                composable(Routes.CALENDAR) {
                    CalendarScreen(
                        onSelectedDay = { calendarDay = it.toEpochDay() },
                        onOpenEntry = { id -> navController.navigate(Routes.editEntry(id)) },
                    )
                }
                composable(Routes.DAYBOOK) {
                    DaybookScreen(
                        onAddEntry = { navController.navigate(Routes.newEntry()) },
                        onOpenEntry = { id -> navController.navigate(Routes.editEntry(id)) },
                    )
                }
                composable(Routes.SETTINGS) { SettingsScreen() }
                composable(Routes.SEARCH) {
                    SearchScreen(
                        onBack = { navController.popBackStack() },
                        onOpenEntry = { id -> navController.navigate(Routes.editEntry(id)) },
                    )
                }
                composable(
                    route = Routes.ENTRY,
                    arguments = listOf(
                        navArgument(EntryViewModel.ARG_ID) {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                        navArgument(EntryViewModel.ARG_DAY) {
                            type = NavType.LongType
                            defaultValue = EntryViewModel.NO_DAY
                        },
                        navArgument(EntryViewModel.ARG_TYPE) {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Up, tween(280)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, tween(240)) },
                ) {
                    EntryScreen(onDone = {
                        // Guard against a double pop (Close tapped while a save is finishing).
                        if (navController.currentBackStackEntry?.destination?.route == Routes.ENTRY) {
                            navController.popBackStack()
                        }
                    })
                }
            }

            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                FloatingNav(
                    currentRoute = currentRoute,
                    onTab = { navController.navigateTab(it) },
                    onAdd = { showChooser = true },
                )
            }

            // "Ask AI": the Daysum assistant, one tap away on every main screen.
            AnimatedVisibility(
                visible = showBottomBar && chat.isEmpty() && snackbar.currentSnackbarData == null,
                enter = scaleIn(initialScale = 0.6f) + fadeIn(),
                exit = scaleOut(targetScale = 0.6f) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 104.dp),
            ) {
                AskAiButton(onClick = assistantController.open)
            }

            SnackbarHost(
                snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (showBottomBar) 96.dp else 12.dp),
            )

            CelebrationOverlay(celebration, onFinished = { celebration = null })
        }

        if (showChooser) {
            AddChooser(
                dayLabel = Dates.relativeDayLabel(targetDay(), LocalDate.now()),
                onDismiss = { showChooser = false },
                onTask = {
                    showChooser = false
                    newTaskDay = targetDay().toEpochDay()
                },
                onPasteSms = {
                    showChooser = false
                    pasteSms()
                },
                onTransfer = {
                    showChooser = false
                    showTransfer = true
                },
                onMoney = { type ->
                    showChooser = false
                    val day = targetDay().let { if (it.isAfter(LocalDate.now())) LocalDate.now() else it }
                    navController.navigate(Routes.newEntry(day, type))
                },
            )
        }

        val mainCurrencyFlow = remember {
            (context.applicationContext as com.allenpeter.dailytracker.DailyTrackerApp).container.settingsRepository.settings
                .let { f -> kotlinx.coroutines.flow.flow { f.collect { emit(it.currencyCode) } } }
        }
        val mainCurrency by mainCurrencyFlow.collectAsState(initial = null)
        if (showTransfer && mainCurrency != null) {
            com.allenpeter.dailytracker.ui.daybook.TransferSheet(
                mainCurrency = mainCurrency!!,
                onDismiss = { showTransfer = false },
                onSaved = { msg ->
                    showTransfer = false
                    messenger.show(msg)
                },
            )
        }

        if (chat.isNotEmpty()) {
            AssistantSheet(
                chat = chat,
                thinking = thinking,
                speakOn = speakOn,
                onToggleSpeak = {
                    assistantVm.setSpeakReplies(!speakOn)
                    haptic.tick()
                },
                onDismiss = {
                    assistantVm.dismiss()
                    voiceChat = false
                },
                onUndo = { r ->
                    assistantVm.undo(r)
                    haptic.tick()
                },
                onEdit = { r ->
                    val entryId = r.entryId
                    val taskId = r.taskId
                    assistantVm.dismiss()
                    voiceChat = false
                    if (entryId != null) {
                        navController.navigate(Routes.editEntry(entryId)) { launchSingleTop = true }
                    } else if (taskId != null) {
                        assistantVm.loadTask(taskId) { editTask = it }
                    }
                },
                onMic = listen,
                onSend = { text ->
                    assistantVm.handle(text, SmsCapture.SOURCE_QUICK, LocalDate.now(), showSheet = true) { r ->
                        afterAdd(r, viaSheet = true)
                        if (voiceChat) say(r)
                    }
                },
            )
        }

        // Daysum closed unexpectedly last time: offer to send the report (never sent automatically).
        var crash by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) { crash = com.allenpeter.dailytracker.data.CrashLog.pending(context) }
        crash?.let { report ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = {
                    com.allenpeter.dailytracker.data.CrashLog.clear(context)
                    crash = null
                },
                title = { Text("Sorry, Daysum closed unexpectedly") },
                text = {
                    Text(
                        "Your data is safe. Would you like to send us a short technical report so we can fix it? " +
                            "It contains no tasks, amounts or personal details — you choose how to send it.",
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        com.allenpeter.dailytracker.data.CrashLog.send(context, report)
                        crash = null
                    }) { Text("Send report") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        com.allenpeter.dailytracker.data.CrashLog.clear(context)
                        crash = null
                    }) { Text("Not now") }
                },
            )
        }

        editTask?.let { task ->
            TaskSheet(
                initial = task,
                defaultDay = null,
                knownLists = taskLists,
                onDismiss = { editTask = null },
                onSave = {
                    assistantVm.saveTask(it)
                    editTask = null
                    messenger.show("Task updated")
                },
                onDelete = {
                    editTask = null
                    assistantVm.deleteTask(task)
                    haptic.heavy()
                    messenger.show("Task deleted", "Undo") { assistantVm.restoreTask(task) }
                },
            )
        }

        newTaskDay?.let { day ->
            TaskSheet(
                initial = null,
                defaultDay = LocalDate.ofEpochDay(day),
                knownLists = taskLists,
                onDismiss = { newTaskDay = null },
                onSave = {
                    quick.save(it)
                    newTaskDay = null
                    celebrate(Celebration.Saved("Task added"))
                },
            )
        }
    }
}

/** Floating bottom bar: Home, Calendar, a raised + in the middle, Daybook, Settings. */
@Composable
private fun FloatingNav(currentRoute: String?, onTab: (String) -> Unit, onAdd: () -> Unit) {
    val c = Tracker.colors
    val shape = RoundedCornerShape(24.dp)
    val haptic = rememberHaptics()
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(68.dp)
                .shadow(16.dp, shape, ambientColor = Color(0x33101828), spotColor = Color(0x33101828))
                .clip(shape)
                .background(c.card)
                .border(1.dp, c.line, shape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leftTabs.forEach { NavItem(it, currentRoute == it.route, Modifier.weight(1f)) { onTab(it.route) } }
            Spacer(Modifier.weight(1f))
            rightTabs.forEach { NavItem(it, currentRoute == it.route, Modifier.weight(1f)) { onTab(it.route) } }
        }
        val plusPress = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Box(
            Modifier
                .offset(y = (-26).dp)
                .pressScale(plusPress)
                .size(60.dp)
                .shadow(10.dp, CircleShape, spotColor = MaterialTheme.colorScheme.primary)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(
                    interactionSource = plusPress,
                    indication = androidx.compose.material3.ripple(),
                    onClickLabel = "Add a task or money",
                ) {
                    haptic.click()
                    onAdd()
                }
                .semantics { contentDescription = "Add" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp))
        }
    }
}

/** Floating "Ask AI" pill that opens the same Daysum assistant chat. */
@Composable
private fun AskAiButton(onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val glow = androidx.compose.animation.core.rememberInfiniteTransition(label = "ai")
    val shine by glow.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(tween(2400), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "shine",
    )
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier
            .shadow(12.dp, shape, spotColor = primary)
            .clip(shape)
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(primary, androidx.compose.ui.graphics.lerp(primary, Color(0xFF8B5CF6), 0.35f + 0.4f * shine)),
                ),
            )
            .clickable(onClickLabel = "Open the Daysum assistant", onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 12f * shine },
        )
        Spacer(Modifier.width(8.dp))
        Text("Ask AI", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun NavItem(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val haptic = rememberHaptics()
    val color = if (selected) MaterialTheme.colorScheme.primary else Tracker.colors.faint
    Column(
        modifier
            .height(68.dp)
            .selectable(selected = selected, role = Role.Tab) {
                if (!selected) haptic.tick()
                onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(if (selected) tab.selected else tab.unselected, contentDescription = null, tint = color)
        Spacer(Modifier.height(3.dp))
        Text(tab.label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

/** The centre + asks first: is this a task, or money? */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddChooser(
    dayLabel: String,
    onDismiss: () -> Unit,
    onTask: () -> Unit,
    onMoney: (TxType) -> Unit,
    onPasteSms: () -> Unit,
    onTransfer: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val c = Tracker.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.card) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("What do you want to add?", style = MaterialTheme.typography.titleLarge)
            Text("For $dayLabel", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChoiceCard(
                icon = Icons.Rounded.TaskAlt,
                title = "Task",
                subtitle = "Something to do — with a reminder if you like",
                tint = MaterialTheme.colorScheme.primary,
                soft = MaterialTheme.colorScheme.primaryContainer,
                onClick = onTask,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChoiceCard(
                    icon = Icons.AutoMirrored.Rounded.TrendingDown,
                    title = "Expense",
                    subtitle = "Money out",
                    tint = c.expense,
                    soft = c.expenseSoft,
                    onClick = { onMoney(TxType.EXPENSE) },
                    modifier = Modifier.weight(1f),
                    compact = true,
                )
                ChoiceCard(
                    icon = Icons.AutoMirrored.Rounded.TrendingUp,
                    title = "Income",
                    subtitle = "Money in",
                    tint = c.income,
                    soft = c.incomeSoft,
                    onClick = { onMoney(TxType.INCOME) },
                    modifier = Modifier.weight(1f),
                    compact = true,
                )
            }
            // Sent money home (AED → INR) or between any two of your currencies.
            ChoiceCard(
                icon = Icons.Rounded.SwapHoriz,
                title = "Transfer",
                subtitle = "Money sent between your currencies — e.g. AED → INR",
                tint = MaterialTheme.colorScheme.primary,
                soft = MaterialTheme.colorScheme.secondaryContainer,
                onClick = onTransfer,
                compact = true,
            )
            // Copied a bank / card / UPI SMS? One tap turns it into an entry — no SMS permission needed.
            ChoiceCard(
                icon = Icons.Rounded.ContentPaste,
                title = "Paste bank SMS",
                subtitle = "Copy a bank, card or UPI message, then tap here",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                soft = MaterialTheme.colorScheme.surfaceVariant,
                onClick = onPasteSms,
            )
        }
    }
}

@Composable
private fun ChoiceCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    soft: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(20.dp)
    val haptic = rememberHaptics()
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier
            .pressScale(press)
            .fillMaxWidth()
            .clip(shape)
            .background(soft)
            .clickable(interactionSource = press, indication = androidx.compose.material3.ripple()) {
                haptic.click()
                onClick()
            }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(if (compact) 40.dp else 48.dp).clip(RoundedCornerShape(14.dp)).background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = tint)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!compact) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = tint)
    }
}

/** Bottom-bar navigation: one copy of each tab, with its scroll state kept when switching. */
private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
