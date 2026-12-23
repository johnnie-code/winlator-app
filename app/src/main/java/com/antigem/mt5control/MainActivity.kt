package com.antigem.mt5control

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            // Denial is fine: the dashboard keeps working, alerts are simply skipped.
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ControlStore.init(applicationContext)
        NotificationCenter.init(applicationContext)
        VpsManager.init(applicationContext)
        BotStore.init(applicationContext)
        BotController.init(applicationContext)
        AgentApiServer.init(applicationContext)
        JobManager.startPolling(applicationContext)
        RuntimeManager.refreshStatus(applicationContext)
        BotController.maybeAutoStart(applicationContext)

        val serviceIntent = Intent(this, BridgeService::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            startService(serviceIntent)
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.dark(
                android.graphics.Color.TRANSPARENT,
            ),
        )
        AppUpdater.checkForUpdate()
        setContent {
            Mt5ControlTheme {
                Mt5ControlApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        RuntimeManager.refreshStatus(applicationContext)
    }
}

@Composable
private fun Mt5ControlApp() {
    val context = LocalContext.current
    val ui by ControlStore.ui.collectAsState()
    val flags by ControlStore.flags.collectAsState()
    val runtime by RuntimeManager.state.collectAsState()
    val updaterState by AppUpdater.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var activeTab by rememberSaveable { mutableStateOf(NavTab.CHARTS) }
    var showStopConfirm by remember { mutableStateOf(false) }
    var showQuickActions by remember { mutableStateOf(false) }
    var showOnboarding by remember { mutableStateOf(!isOnboardingDone(context)) }
    val workspaceName = remember { RuntimeManager.getWorkspaceDir(context).name }

    // Zero PC setup: on launch, auto-start the terminal/runtime if it is not
    // already running. No Setup tab and no blocking setup flow — the user lands
    // on the Charts tab immediately while the runtime starts in the background.
    LaunchedEffect(Unit) {
        if (!runtime.runtimeRunning) {
            scope.launch {
                RuntimeManager.launchMt5Terminal(context)
            }
        }
    }

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .crimsonBackdrop(),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                DaylightTopBar(
                    ui = ui,
                    flags = flags,
                    runtimeRunning = runtime.runtimeRunning,
                    onStopTerminal = { showStopConfirm = true },
                    onRefresh = { RuntimeManager.refreshStatus(context) },
                    onOpenQuickActions = { showQuickActions = true },
                )
            },
            bottomBar = {
                DaylightBottomNav(
                    activeTab = activeTab,
                    onSelect = { activeTab = it },
                )
            },
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = Color(0xFF15151A),
                        contentColor = CrimsonPalette.TextPrimary,
                        actionColor = CrimsonPalette.Ember,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                }
            },
        ) { innerPadding ->
            val contentModifier = Modifier.padding(innerPadding)
            SharedAxisContent(
                targetState = activeTab,
                modifier = contentModifier,
            ) { state ->
                when (state as NavTab) {
                    NavTab.CHARTS -> ChartsScreen(
                        ui = ui,
                        onShowMessage = showMessage,
                        modifier = Modifier.fillMaxSize(),
                    )
                    NavTab.BOTS -> BotsScreen(
                        onShowMessage = showMessage,
                        modifier = Modifier.fillMaxSize(),
                    )
                    NavTab.KRONOS -> KronosScreen(
                        onShowMessage = showMessage,
                        modifier = Modifier.fillMaxSize(),
                    )
                    NavTab.PROFILE -> ProfileScreen(
                        onShowMessage = showMessage,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        OnboardingOverlay(
            visible = showOnboarding,
            onFinish = {
                markOnboardingDone(context)
                showOnboarding = false
            },
            onOpenSetup = {
                markOnboardingDone(context)
                showOnboarding = false
                activeTab = NavTab.CHARTS
            },
            onOpenCharts = {
                markOnboardingDone(context)
                showOnboarding = false
                activeTab = NavTab.CHARTS
            },
            onShowMessage = showMessage,
        )

        QuickActionSheet(
            visible = showQuickActions,
            onDismiss = { showQuickActions = false },
            onSelectTab = { activeTab = it },
            onShowMessage = showMessage,
            onReplayOnboarding = { showOnboarding = true },
        )

        UpdateDialog(
            state = updaterState,
            onUpdateNow = { AppUpdater.downloadAndInstall(context) },
            onDismiss = { AppUpdater.dismiss() },
        )

        if (showStopConfirm) {
            AlertDialog(
                onDismissRequest = { showStopConfirm = false },
                containerColor = Color(0xFF15151A),
                titleContentColor = CrimsonPalette.TextPrimary,
                textContentColor = CrimsonPalette.TextSecondary,
                shape = RoundedCornerShape(14.dp),
                title = {
                    Text(
                        text = "Stop MT5 PC?",
                        style = MtType.titleLg.copy(fontSize = 15.sp),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                text = {
                    Text(
                        text = "This shuts down the running Wine/MT5 session and closes the PC. Use \"Back to App\" inside the PC to keep it running in the background instead.",
                        style = MtType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp),
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showStopConfirm = false
                            RuntimeManager.shutdownRuntime(context)
                            showMessage("MT5 runtime stopped")
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPalette.LossRed,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = "Stop MT5",
                            style = MtType.buttonMd.copy(fontSize = 12.sp),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showStopConfirm = false }) {
                        Text(
                            text = "Cancel",
                            style = MtType.buttonMd.copy(fontSize = 12.sp),
                            color = CrimsonPalette.Ember,
                        )
                    }
                },
            )
        }
    }
}
