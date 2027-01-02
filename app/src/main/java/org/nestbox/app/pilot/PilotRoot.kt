// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.nestbox.app.ChecksActivity
import org.nestbox.app.DeviceChecks
import org.nestbox.app.DeviceProbe
import org.nestbox.app.DisplayActivity
import org.nestbox.app.AppLanguage
import org.nestbox.app.AppLanguageStore
import org.nestbox.app.Library
import org.nestbox.app.SettingsActivity
import org.nestbox.app.Updates
import org.nestbox.app.Vm
import org.nestbox.app.VmClient
import org.nestbox.app.VmSlots
import org.nestbox.app.VmState
import org.nestbox.app.VmStateMachine

private const val PREFS_NAME = "pilot_prefs"
private const val KEY_ONBOARDING_SEEN = "onboarding_seen"
private const val KEY_SETUP_COMPLETE = "setup_complete"
private const val KEY_NOTIFICATION_PERMISSION_ASKED = "notification_permission_asked"

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private sealed interface PilotScreen {
    data object Onboarding : PilotScreen
    data object Setup : PilotScreen
    data object ChatHome : PilotScreen
    data class TaskRunning(val goal: String, val vmLabel: String, val vmId: String) : PilotScreen
    data object ModelsLocal : PilotScreen
    data object ModelsCloud : PilotScreen
    data object CloudProviderPicker : PilotScreen
    data class LocalModelRun(val modelId: String) : PilotScreen
    data class ModelConfig(val providerId: String, val editId: String? = null) : PilotScreen
    data object Phones : PilotScreen
    data object Roms : PilotScreen
    data object Templates : PilotScreen
    data object Schedules : PilotScreen
    data object Runs : PilotScreen
    data object Workflows : PilotScreen
}

/**
 * Root of the NestPilot assistant UI.
 *
 * Virtual phone and ROM management are wired to the Nestbox runtime. The task
 * thread, simulated local downloads and the seeded demo endpoints are still
 * UI-preview data; model list fetching for new cloud endpoints is real.
 */
@Composable
fun PilotRoot() {
    val context = LocalContext.current
    val state = remember { sharedPilotAppState(context.applicationContext) }
    val pendingPhoneConfirmation by state.phoneActionGate.pending.collectAsState()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { state.syncScheduledTasks() }
    val onboardingSeen = prefs.getBoolean(KEY_ONBOARDING_SEEN, false)
    val setupWasComplete = prefs.getBoolean(KEY_SETUP_COMPLETE, false)
    var setupComplete by remember { mutableStateOf(setupWasComplete) }
    var backStack by remember {
        mutableStateOf(
            listOf(
                when (pilotStart(onboardingSeen, setupWasComplete)) {
                    PilotStart.ONBOARDING -> PilotScreen.Onboarding
                    PilotStart.SETUP -> PilotScreen.Setup
                    PilotStart.CHAT -> PilotScreen.ChatHome
                },
            ),
        )
    }
    var menuOpen by remember { mutableStateOf(false) }
    var languageOpen by remember { mutableStateOf(false) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<Updates.Result?>(null) }
    var vmPickerOpen by remember { mutableStateOf(false) }
    var deviceChecks by remember { mutableStateOf<List<DeviceChecks.Check>>(emptyList()) }
    var deviceChecksLoaded by remember { mutableStateOf(false) }
    var checksRefresh by remember { mutableStateOf(0) }
    var notificationsAllowed by remember { mutableStateOf(hasNotificationPermission(context)) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsAllowed = granted
    }

    // Real Nestbox runtime state.
    val slots by VmClient.slots.collectAsState()
    val job by VmClient.job.collectAsState()
    var containers by remember { mutableStateOf<List<Library.Container>>(emptyList()) }
    var roms by remember { mutableStateOf<List<Library.Rom>>(emptyList()) }
    var reloadKey by remember { mutableStateOf(0) }
    var containersLoaded by remember { mutableStateOf(false) }
    var targetVmId by remember { mutableStateOf(state.chatPhoneTargetId) }
    var pendingOpenVmId by remember { mutableStateOf<String?>(null) }
    var userTakeoverActive by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
    if (event == Lifecycle.Event.ON_RESUME) {
    reloadKey += 1
    state.syncScheduledTasks()
    checksRefresh += 1
                notificationsAllowed = hasNotificationPermission(context)
                if (userTakeoverActive) {
                    userTakeoverActive = false
                    val target = state.currentChatPhoneTarget
                    val vmStopped = state.chatSending && target != null &&
                        VmClient.statusOf(target).state != VmState.RUNNING
                    if (vmStopped) state.cancelChatTask()
                    state.resumePhoneTaskAfterTakeover()
                    if (!vmStopped && state.chatSending) {
                        showPilotToast(context, "已返回对话，AI 继续执行任务")
                    }
                }
            } else if (event == Lifecycle.Event.ON_STOP) {
                state.phoneActionGate.cancelAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Re-run the real DeviceChecks after returning from Settings, Shizuku or the
    // full 手机检查 page. The logic is the inherited detection code; the setup
    // page only renders its results inline.
    LaunchedEffect(checksRefresh) {
        deviceChecksLoaded = false
        deviceChecks = emptyList()
        val evaluated = withContext(Dispatchers.IO) {
            try {
                DeviceChecks.evaluate(DeviceProbe.facts(context.applicationContext))
            } catch (_: Throwable) {
                emptyList()
            }
        }
        deviceChecks = evaluated
        deviceChecksLoaded = true
    }

    // A fresh install asks once for notifications when it reaches preparation:
    // wireless-debugging pairing and virtual-phone status both need them.
    LaunchedEffect(backStack.lastOrNull(), notificationsAllowed) {
        if (backStack.lastOrNull() == PilotScreen.Setup &&
            !notificationsAllowed &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !prefs.getBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)
        ) {
            prefs.edit().putBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, true).apply()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(job.state, job.kind, reloadKey) {
        val (loadedContainers, loadedRoms) = withContext(Dispatchers.IO) {
            Library.containers(context.filesDir) to Library.roms(context.filesDir)
        }
        containers = loadedContainers
        roms = loadedRoms
        containersLoaded = true
    }

    // Open the display of a virtual phone as soon as a requested start finishes.
    LaunchedEffect(slots, pendingOpenVmId) {
        val id = pendingOpenVmId ?: return@LaunchedEffect
        if (vmStateOf(slots, id) == VmState.RUNNING) {
            pendingOpenVmId = null
            context.startActivity(DisplayActivity.intent(context, id))
        }
    }

    val targetVm = containers.firstOrNull { it.id == targetVmId }
        ?: containers.firstOrNull { vmStateOf(slots, it.id) == VmState.RUNNING }
        ?: containers.firstOrNull()
    val hostScreen = remember(context) { Library.Screen.host(context) }
    val createVmScreen = hostScreen ?: Library.Screen.DEFAULT
    val setupVm = containers.firstOrNull { vmStateOf(slots, it.id) == VmState.RUNNING } ?: targetVm
    val setupState = setupVm?.let { vmStateOf(slots, it.id) } ?: VmState.STOPPED
    val setupRunning = setupVm != null && setupState == VmState.RUNNING
    val checksComplete = pilotChecksComplete(deviceChecksLoaded, deviceChecks)
    val setupModelReady = state.defaultLocalModel() != null || state.defaultCloudEndpoint() != null
    val setupGate = pilotSetupGate(
        deviceChecksLoaded,
        checksComplete,
        setupVm != null,
        setupModelReady,
    )

    fun toast(message: String) {
        showPilotToast(context, message)
    }

    fun chooseLanguage(language: AppLanguage) {
        languageOpen = false
        if (AppLanguageStore.get(context) != language) {
            AppLanguageStore.set(context, language)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                (context as? Activity)?.recreate()
            }
        }
    }

    fun checkForUpdates() {
        if (updateChecking) {
            toast("正在检查更新…")
            return
        }
        updateChecking = true
        menuOpen = false
        toast("正在检查更新…")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                Updates.check(PILOT_VERSION, roms.map { it.id }.toSet())
            }
            updateChecking = false
            updateResult = result
        }
    }

    fun markOnboardingSeen() {
        prefs.edit().putBoolean(KEY_ONBOARDING_SEEN, true).apply()
    }

    fun markSetupComplete() {
        setupComplete = true
        prefs.edit().putBoolean(KEY_SETUP_COMPLETE, true).apply()
    }

    fun openNotificationSettings() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            } catch (_: Exception) {
                toast("无法打开系统通知设置")
            }
        }
    }

    /** Asks the Nestbox runtime to start a container. Returns false if it could not start. */
    fun beginStart(id: String): Boolean {
        val container = containers.firstOrNull { it.id == id }
        if (container == null) {
            toast("没有找到这台虚拟手机")
            return false
        }
        val gpu = Library.settings(Vm.containerDir(context, id)).gpu
        return when (VmClient.start(id, gpu)) {
            VmClient.Start.STARTED, VmClient.Start.ALREADY_RUNNING -> true
            VmClient.Start.NO_SLOT -> {
                toast("最多同时运行 ${VmSlots.COUNT} 台虚拟手机，请先停止一台")
                false
            }
            VmClient.Start.FAILED -> {
                toast("启动失败，请稍后再试")
                false
            }
        }
    }

    /** Opens the virtual phone; starts it first when it is stopped. */
    fun openDisplayOrStart(id: String): Boolean {
        return when (vmStateOf(slots, id)) {
            VmState.RUNNING -> {
                context.startActivity(DisplayActivity.intent(context, id))
                true
            }
            VmState.STARTING -> {
                pendingOpenVmId = id
                toast("虚拟手机正在启动，启动后会打开画面…")
                true
            }
            VmState.STOPPING -> {
                toast("虚拟手机正在停止，请稍后再打开")
                false
            }
            else -> if (beginStart(id)) {
                pendingOpenVmId = id
                toast("正在启动虚拟手机，启动后会自动打开画面…")
                true
            } else {
                false
            }
        }
    }

    /** Starts or stops a virtual phone; stopping the task's target also cancels the task. */
    fun toggleVmPower(id: String) {
        when (vmStateOf(slots, id)) {
            VmState.RUNNING -> {
                val cancelled = state.cancelChatTaskIfTarget(id)
                VmClient.stop(id)
                toast(if (cancelled) "任务已取消，可发送“继续”恢复执行" else "正在关闭虚拟手机…")
            }
            VmState.STOPPED -> if (beginStart(id)) {
                toast("正在启动虚拟手机…")
            }
            VmState.STARTING -> toast("虚拟手机正在启动，请稍候")
            VmState.STOPPING -> toast("虚拟手机正在停止，请稍候")
        }
    }

    fun openDisplayForTakeover(id: String) {
        val paused = state.chatSending && !userTakeoverActive
        if (paused) {
            state.pausePhoneTaskForTakeover()
            userTakeoverActive = true
            toast("AI 正在暂停，操作完成后返回即可继续")
        }
        if (!openDisplayOrStart(id) && paused) {
            state.resumePhoneTaskAfterTakeover()
            userTakeoverActive = false
            toast("无法打开虚拟手机画面，AI 继续执行")
        }
    }

    fun cancelTaskForVmStop(id: String) {
        if (state.cancelChatTaskIfTarget(id)) {
            toast("任务已取消，可发送“继续”恢复执行")
        }
    }

    fun startTask(goal: String) {
        val vm = targetVm
        if (vm == null) {
            toast("还没有虚拟手机，请先创建并启动一台")
            backStack = backStack + PilotScreen.Phones
            return
        }
        val label = androidLabel(vm.androidApi)
        when (vmStateOf(slots, vm.id)) {
            VmState.RUNNING -> {
                backStack = backStack + PilotScreen.TaskRunning(goal, label, vm.id)
            }
            VmState.STARTING -> toast("虚拟手机正在启动，请稍后再发送")
            VmState.STOPPING -> toast("虚拟手机正在停止，请稍后")
            else -> if (beginStart(vm.id)) {
                // The runtime starts the VM; the task page below is still a UI
                // preview until the assistant executor is wired in.
                toast("正在启动 $label，任务会绑定到这台虚拟手机")
                backStack = backStack + PilotScreen.TaskRunning(goal, label, vm.id)
            }
        }
    }

    // Chat is tied to the prepared virtual phone. A phone that is only created
    // and stopped is enough on the preparation page: entering chat starts it in
    // the background without opening its display or asking for another tap.
    val chatVisible = backStack.lastOrNull() == PilotScreen.ChatHome
    LaunchedEffect(chatVisible, targetVm?.id, setupComplete) {
        if (!chatVisible || !setupComplete) return@LaunchedEffect
        val vm = targetVm ?: return@LaunchedEffect
        if (vmStateOf(slots, vm.id) != VmState.STOPPED) return@LaunchedEffect
        VmClient.withService(context, containerId = vm.id) { _ ->
            if (backStack.lastOrNull() == PilotScreen.ChatHome &&
                setupComplete &&
                vmStateOf(slots, vm.id) == VmState.STOPPED &&
                beginStart(vm.id)
            ) {
                toast("正在自动启动 ${vm.name}…")
            }
        }
    }

    // An AlarmManager getActivity PendingIntent opens the assistant with a
    // schedule id. Wait until history, containers and the target VM are ready,
    // then run the saved prompt as a fresh conversation on that VM.
    val pendingScheduleId = ScheduleLaunch.pendingId
    LaunchedEffect(
        pendingScheduleId, containersLoaded, setupComplete, state.chatSending,
        state.workflowRunning, slots, backStack, targetVmId,
    ) {
        val scheduleId = pendingScheduleId ?: return@LaunchedEffect
        if (!containersLoaded) return@LaunchedEffect
        val schedule = state.scheduledTasks.firstOrNull { it.id == scheduleId }
        if (schedule == null) {
            ScheduleLaunch.pendingId = null
            toast("定时任务不存在或已被删除")
            return@LaunchedEffect
        }
        if (!schedule.enabled) {
            ScheduleLaunch.pendingId = null
            return@LaunchedEffect
        }
        if (!setupComplete) {
            ScheduleLaunch.pendingId = null
            toast("请先完成初始设置，再运行定时任务")
            return@LaunchedEffect
        }
        val vm = containers.firstOrNull { it.id == schedule.targetVmId }
        if (vm == null) {
            ScheduleLaunch.pendingId = null
            toast("定时任务绑定的虚拟手机已不存在")
            return@LaunchedEffect
        }
        if (state.chatSending || state.workflowRunning) return@LaunchedEffect
        if (backStack.lastOrNull() != PilotScreen.ChatHome) backStack = listOf(PilotScreen.ChatHome)
        menuOpen = false
        if (targetVmId != vm.id) {
            targetVmId = vm.id
            state.setChatPhoneTarget(vm.id)
        }
        when (vmStateOf(slots, vm.id)) {
            VmState.RUNNING -> {
                if (state.chatMessages.isNotEmpty()) state.startNewConversation()
                val error = state.sendChatMessage(
                    schedule.prompt,
                    emptyList(),
                    vm.id,
                    RunRequestInfo(
                        prompt = schedule.prompt,
                        title = schedule.title,
                        source = TaskRunSource.SCHEDULED,
                        scheduleId = schedule.id,
                    ),
                )
                state.markScheduledRun(schedule.id)
                ScheduleLaunch.pendingId = null
                toast(if (error == null) "正在执行定时任务：${schedule.title}" else "定时任务未执行：$error")
            }
            VmState.STOPPED -> {
                if (beginStart(vm.id)) toast("定时任务：正在启动 ${vm.name}…")
            }
            else -> Unit
        }
    }

    val romPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val started = withContext(Dispatchers.IO) {
                try {
                    var size = 0L
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst() && !cursor.isNull(0)) size = cursor.getLong(0)
                    }
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        VmClient.importRom(pfd, size, allowUnsigned = false)
                    } ?: false
                } catch (_: Exception) {
                    false
                }
            }
            if (!started) toast("无法导入 ROM：文件无法读取，或已有任务正在运行")
        }
    }

    val isHome = backStack.lastOrNull() == PilotScreen.ChatHome
    val mandatorySetup = backStack.lastOrNull() == PilotScreen.Setup && !setupComplete
    // At the mandatory setup root the system back button closes the app
    // instead of skipping preparation. Sub-pages of setup still go back to it.
    BackHandler(enabled = !mandatorySetup && (vmPickerOpen || menuOpen || !isHome)) {
        when {
            vmPickerOpen -> vmPickerOpen = false
            menuOpen -> menuOpen = false
            backStack.lastOrNull() == PilotScreen.Onboarding -> {
                markOnboardingSeen()
                backStack = listOf(if (setupComplete) PilotScreen.ChatHome else PilotScreen.Setup)
            }
            backStack.size > 1 -> backStack = backStack.dropLast(1)
            else -> backStack = listOf(PilotScreen.ChatHome)
        }
    }

    val targetVmStatus = targetVm?.let { VmClient.statusOf(slots, it.id) }
    val phonePreviewVisible = backStack.lastOrNull() == PilotScreen.ChatHome &&
        state.chatMessages.isNotEmpty() &&
        targetVmStatus?.state == VmState.RUNNING

    Box(modifier = Modifier.fillMaxSize().pilotBackground()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
        ) {
            when (val screen = backStack.last()) {
                PilotScreen.Onboarding -> PilotOnboardingScreen(
                    onSkip = {
                        markOnboardingSeen()
                        backStack = listOf(if (setupComplete) PilotScreen.ChatHome else PilotScreen.Setup)
                    },
                    onStartSetup = {
                        markOnboardingSeen()
                        backStack = listOf(PilotScreen.Setup)
                    },
                    onOpenLanguage = { languageOpen = true },
                )

                PilotScreen.Setup -> PilotSetupScreen(
                    vmCount = containers.size,
                    vmRunning = setupRunning,
                    vmName = setupVm?.name,
                    vmStatus = vmStateText(setupState),
                    state = state,
                    checks = deviceChecks,
                    checksLoaded = deviceChecksLoaded,
                    notificationsGranted = notificationsAllowed,
                    onOpenChecks = { context.startActivity(Intent(context, ChecksActivity::class.java)) },
                    onOpenNotificationSettings = { openNotificationSettings() },
                    onOpenPhones = { backStack = listOf(PilotScreen.Setup, PilotScreen.Phones) },
                    onOpenRoms = { backStack = backStack + PilotScreen.Roms },
                    onOpenModels = { backStack = listOf(PilotScreen.Setup, PilotScreen.ModelsLocal) },
                    onEnterChat = {
                        if (setupGate == PilotSetupGate.READY) {
                            setupVm?.let {
                                targetVmId = it.id
                                state.setChatPhoneTarget(it.id)
                            }
                            markSetupComplete()
                            backStack = listOf(PilotScreen.ChatHome)
                        } else {
                            toast("请先完成页面上的准备项")
                        }
                    },
                    onOpenLanguage = { languageOpen = true },
                )

                PilotScreen.ChatHome -> PilotChatHomeScreen(
                    state = state,
                    targetVmLabel = targetVm?.let { androidLabel(it.androidApi) },
                    targetVmId = targetVm?.id,
                    targetVmState = targetVmStatus?.state,
                    reservePreviewSpace = phonePreviewVisible,
                    onOpenMenu = { menuOpen = true },
                    onChooseVm = { vmPickerOpen = true },
                    onToggleVmPower = {
                        val vm = targetVm
                        if (vm == null) {
                            toast("还没有虚拟手机，请先创建一台")
                            backStack = backStack + PilotScreen.Phones
                        } else {
                            toggleVmPower(vm.id)
                        }
                    },
                    onSelfOperate = {
                        val vm = targetVm
                        if (vm == null) {
                            toast("还没有虚拟手机，请先创建一台")
                            backStack = backStack + PilotScreen.Phones
                        } else {
                            openDisplayForTakeover(vm.id)
                        }
                    },
                    onOpenModelSettings = { backStack = backStack + PilotScreen.ModelsLocal },
                )

                is PilotScreen.TaskRunning -> PilotTaskScreen(
                    goal = screen.goal,
                    vmLabel = screen.vmLabel,
                    onBack = { backStack = backStack.dropLast(1) },
                    onSelfOperate = { openDisplayOrStart(screen.vmId) },
                )

                PilotScreen.ModelsLocal -> PilotModelsLocalScreen(
                    state = state,
                    onBack = { backStack = backStack.dropLast(1) },
                    onOpenCloud = { backStack = backStack.dropLast(1) + PilotScreen.ModelsCloud },
                    onRunLocal = { id -> backStack = backStack + PilotScreen.LocalModelRun(id) },
                )

                is PilotScreen.LocalModelRun -> PilotLocalModelRunScreen(
                    modelId = screen.modelId,
                    state = state,
                    onBack = { backStack = backStack.dropLast(1) },
                )

                PilotScreen.ModelsCloud -> PilotModelsCloudScreen(
                    state = state,
                    onBack = { backStack = backStack.dropLast(1) },
                    onOpenLocal = { backStack = backStack.dropLast(1) + PilotScreen.ModelsLocal },
                    onAddEndpoint = { backStack = backStack + PilotScreen.CloudProviderPicker },
                    onEditEndpoint = { id ->
                        state.endpoint(id)?.let { endpoint ->
                            backStack = backStack + PilotScreen.ModelConfig(endpoint.provider.id, id)
                        }
                    },
                )

                PilotScreen.CloudProviderPicker -> PilotCloudProviderPickerScreen(
                    onBack = { backStack = backStack.dropLast(1) },
                    onPick = { provider ->
                        backStack = backStack.dropLast(1) + PilotScreen.ModelConfig(provider.id)
                    },
                )

                is PilotScreen.ModelConfig -> {
                    val provider = CloudProvider.byId(screen.providerId)
                    if (provider != null) {
                        PilotCloudConfigScreen(
                            state = state,
                            provider = provider,
                            editId = screen.editId,
                            onBack = { backStack = backStack.dropLast(1) },
                            onSaved = { backStack = backStack.dropLast(1) },
                            onDeleted = { backStack = backStack.dropLast(1) },
                        )
                    } else {
                        LaunchedEffect(screen.providerId) { backStack = backStack.dropLast(1) }
                    }
                }

                PilotScreen.Phones -> PilotPhonesScreen(
                    containers = containers,
                    roms = roms,
                    statuses = slots,
                    job = job,
                    createScreen = createVmScreen,
                    hostScreen = hostScreen,
                    onBack = { backStack = backStack.dropLast(1) },
                    onOpenRoms = { backStack = backStack + PilotScreen.Roms },
                    onStart = { id -> beginStart(id) },
                    onStop = { id ->
                        cancelTaskForVmStop(id)
                        VmClient.stop(id)
                    },
                    onOpenDisplay = { id -> context.startActivity(DisplayActivity.intent(context, id)) },
                    onCreate = { romId, name ->
                        if (VmClient.createContainer(romId, name, createVmScreen)) {
                            toast("正在创建虚拟手机…")
                        } else {
                            toast("无法创建：已有任务正在运行")
                        }
                    },
                    onDelete = { id ->
                        if (VmClient.deleteContainer(id)) {
                            toast("正在删除虚拟手机…")
                        } else {
                            toast("无法删除：请先停止虚拟手机")
                        }
                    },
                    onSettings = { id ->
                        context.startActivity(
                            Intent(context, SettingsActivity::class.java)
                                .putExtra(SettingsActivity.EXTRA_CONTAINER, id)
                        )
                    },
                    onHandToAi = { id ->
                        targetVmId = id
                        state.setChatPhoneTarget(id)
                        backStack = listOf(
                            if (setupComplete) PilotScreen.ChatHome else PilotScreen.Setup,
                        )
                        menuOpen = false
                    },
                )

                PilotScreen.Roms -> PilotRomsScreen(
                    roms = roms,
                    job = job,
                    onBack = { backStack = backStack.dropLast(1) },
                    onImportFile = { romPicker.launch(arrayOf("*/*")) },
                    onDownloadRom = { url ->
                        if (VmClient.downloadRom(url, allowUnsigned = false)) {
                            toast("开始下载 ROM…")
                        } else {
                            toast("无法开始下载：已有任务正在运行")
                        }
                    },
                    onDeleteRom = { id ->
                        if (!VmClient.deleteRom(id)) {
                            toast("无法删除 ROM：它可能仍被虚拟手机使用，或已有任务正在运行")
                        }
                    },
                )

                PilotScreen.Templates -> PilotTemplatesScreen(
                    state = state,
                    containers = containers,
                    defaultTargetId = targetVmId,
                    onBack = {
                        backStack = if (backStack.size > 1) backStack.dropLast(1) else listOf(PilotScreen.ChatHome)
                    },
                    onUsePrompt = { prompt ->
                        state.pendingChatDraft = prompt
                        backStack = listOf(PilotScreen.ChatHome)
                        menuOpen = false
                    },
                )

                PilotScreen.Schedules -> PilotSchedulesScreen(
                    state = state,
                    containers = containers,
                    defaultTargetId = targetVmId,
                    onBack = {
                        backStack = if (backStack.size > 1) backStack.dropLast(1) else listOf(PilotScreen.ChatHome)
                    },
                )

                PilotScreen.Runs -> PilotRunHistoryScreen(
                    runs = state.runHistory,
                    screenshotDirectory = RunScreenshots.directory(context),
                    onBack = {
                        backStack = if (backStack.size > 1) backStack.dropLast(1) else listOf(PilotScreen.ChatHome)
                    },
                    onDelete = { id -> state.deleteRunRecord(id) },
                    onClear = { state.clearRunHistory() },
                )

                PilotScreen.Workflows -> PilotWorkflowsScreen(
                    state = state,
                    targetVmId = targetVmId,
                    targetVmName = targetVm?.name,
                    targetVmRunning = targetVmStatus?.state == VmState.RUNNING,
                    onBack = {
                        backStack = if (backStack.size > 1) backStack.dropLast(1) else listOf(PilotScreen.ChatHome)
                    },
                )
            }
        }

        ChatPhonePreview(
            visible = phonePreviewVisible,
            status = targetVmStatus,
            active = phonePreviewVisible && state.phoneTask != null,
            onOpen = { targetVm?.let { openDisplayOrStart(it.id) } },
        )

        if (vmPickerOpen) {
            PilotVmPickerSheet(
                containers = containers,
                statuses = slots,
                selectedId = targetVm?.id,
                onSelect = { id ->
                    targetVmId = id
                    state.setChatPhoneTarget(id)
                    vmPickerOpen = false
                    val chosen = containers.firstOrNull { it.id == id }
                    if (chosen != null) {
                        val stateText = vmStateText(vmStateOf(slots, id))
                        toast("已选择 ${chosen.name} · $stateText")
                    }
                },
                onTogglePower = { id -> toggleVmPower(id) },
                onManage = {
                    vmPickerOpen = false
                    backStack = backStack + PilotScreen.Phones
                },
                onDismiss = { vmPickerOpen = false },
            )
        }

        if (menuOpen) {
            val scrimInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x57101B16))
                    .clickable(interactionSource = scrimInteraction, indication = null) { menuOpen = false },
            )
            val panelInteraction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(304.dp)
                    .background(PilotColors.Paper)
                    .clickable(interactionSource = panelInteraction, indication = null) {}
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PilotBrandMark(38.dp)
                    Spacer(Modifier.width(11.dp))
                    Column {
                        Text("机巧", style = PilotType.PageTitle)
                        Text("UI 预览 · 开发中", fontSize = 11.sp, color = PilotColors.Muted)
                    }
                }
                Spacer(Modifier.height(14.dp))
                PilotDivider()
                Spacer(Modifier.height(8.dp))
                DrawerItem(PilotIcons.Edit, "新对话", "回到对话首页") {
                    backStack = listOf(PilotScreen.ChatHome)
                    menuOpen = false
                }
                DrawerItem(PilotIcons.Phone, "虚拟手机", "创建、启动、停止、删除与 ROM 管理") {
                    backStack = listOf(PilotScreen.ChatHome, PilotScreen.Phones)
                    menuOpen = false
                }
                DrawerItem(PilotIcons.Layers, "模型设置", "本地模型 · 云端端点") {
                    backStack = listOf(PilotScreen.ChatHome, PilotScreen.ModelsLocal)
                    menuOpen = false
                }
                DrawerItem(PilotIcons.File, "任务模板", "保存常用指令，一键填入或定时运行") {
                    backStack = listOf(PilotScreen.ChatHome, PilotScreen.Templates)
                    menuOpen = false
                }
                DrawerItem(PilotIcons.Clock, "定时任务", "按时间在虚拟手机上自动运行模板") {
                    backStack = listOf(PilotScreen.ChatHome, PilotScreen.Schedules)
                    menuOpen = false
                }
                DrawerItem(PilotIcons.Chart, "运行历史", "查看任务结果与失败截图") {
                    backStack = listOf(PilotScreen.ChatHome, PilotScreen.Runs)
                    menuOpen = false
                }
                DrawerItem(PilotIcons.Sliders, "操作工作流", "录制并回放虚拟手机操作") {
                    backStack = listOf(PilotScreen.ChatHome, PilotScreen.Workflows)
                    menuOpen = false
                }
                DrawerItem(PilotIcons.Globe, "语言", "跟随系统 · 简体中文 · English") {
                    menuOpen = false
                    languageOpen = true
                }
                DrawerItem(
                    PilotIcons.Refresh,
                    if (updateChecking) "正在检查更新…" else "检查更新",
                    "查看 GitHub 上的最新正式版",
                ) {
                    checkForUpdates()
                }
                DrawerItem(PilotIcons.Sparkle, "新手引导", "再看一次初次使用说明") {
                    backStack = listOf(PilotScreen.Onboarding)
                    menuOpen = false
                }
                Spacer(Modifier.height(16.dp))
                PilotDivider()
                Spacer(Modifier.height(12.dp))
                Text("原型说明", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF5C7367))
                Spacer(Modifier.height(6.dp))
                Text(
                    "虚拟手机与 ROM 管理使用机巧内置的 Nestbox 运行时；本地和云端模型可用于真实对话，附件支持拍照、相册和文本文件，API Key 加密保存在本机。支持工具调用的模型可以开关应用、点击/长按、滑动、输入、调节音量和媒体控制，也能启动或停止整台虚拟手机（不是锁屏）。对话里的任务卡显示计划、步骤、进度和操作记录，任务暂停后可一键继续；回复支持流式输出和停止生成。付款、删除、发送、通话、账号、权限和密码/安全设置等操作会先弹出风险确认。侧栏提供任务模板、定时任务、对话备份与搜索、设备身份和检查更新；完整虚拟手机画面支持 Android 系统画中画。屏幕读取优先使用无障碍层级，必要时在本机用截图 OCR 识别文字；不会把截图上传到云端。运行历史会保存最近任务的结果和本机失败截图，可在侧栏查看、删除或清空；操作工作流可录制虚拟手机上的手势和系统按键并重复回放，也支持重命名和删除。",
                    fontSize = 10.5.sp,
                    lineHeight = 16.sp,
                    color = Color(0xFF7C9085),
                )
                Spacer(Modifier.height(18.dp))
                Text("机巧 $PILOT_VERSION", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PilotColors.Muted)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Based on Nestbox by BrainCluster and contributors",
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = PilotColors.Muted,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "GPL-3.0-or-later · 开源协议与改动记录见仓库",
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = PilotColors.Muted,
                )
            }
        }
    }

    if (languageOpen) {
        PilotLanguageDialog(
            current = AppLanguageStore.get(context),
            onSelect = ::chooseLanguage,
            onDismiss = { languageOpen = false },
        )
    }

    updateResult?.let { result ->
        PilotUpdateDialog(
            result = result,
            roms = roms,
            onDismiss = { updateResult = null },
        )
    }

    pendingPhoneConfirmation?.let { request ->
        PhoneConfirmationDialog(
            request = request,
            onConfirm = { state.phoneActionGate.confirm(request.id) },
            onCancel = { state.phoneActionGate.cancel(request.id) },
        )
    }
}

@Composable
private fun DrawerItem(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(PilotColors.MintSoft),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(icon, 18.dp, PilotColors.Primary)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(title, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
            Text(subtitle, fontSize = 10.5.sp, lineHeight = 15.sp, color = PilotColors.Muted)
        }
    }
}
