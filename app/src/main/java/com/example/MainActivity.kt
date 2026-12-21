package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.ReceiptScannerService
import com.example.ai.configureAppCheck
import com.example.auth.signOut
import com.example.data.AppPreferences
import com.example.data.ExpenseItem
import com.example.data.LedgerRepository
import com.example.data.PreferencesRepository
import com.example.data.TaskItem
import com.example.data.ThemeMode
import com.example.notifications.TaskReminderScheduler
import com.example.ui.screens.AnalyticsMapScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.DayLedgerTheme
import com.example.ui.viewmodel.LedgerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private data class NavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
)

private val NAV_TABS = listOf(
    NavTab("Tasks", Icons.Rounded.CheckCircle, Icons.Outlined.CheckCircle, "nav_tasks"),
    NavTab("Expenses", Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong, "nav_expenses"),
    NavTab("Insights", Icons.Rounded.Analytics, Icons.Outlined.Analytics, "nav_insights"),
    NavTab("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"),
)

class MainActivity : ComponentActivity() {

    private val sharedAlertText = mutableStateOf<String?>(null)
    private val initialTab = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        TaskReminderScheduler.ensureChannels(this)
        handleIncomingIntent(intent)
        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            val prefsRepo = remember { PreferencesRepository(context.applicationContext) }
            val appPrefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())

            val darkTheme = when (appPrefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            DayLedgerTheme(darkTheme = darkTheme) {
                AppContent(
                    darkTheme = darkTheme,
                    prefsRepo = prefsRepo,
                    initialTab = initialTab.intValue,
                    sharedAlertText = sharedAlertText.value,
                    onConsumeSharedAlert = { sharedAlertText.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.getStringExtra("open_tab")) {
            "tasks" -> initialTab.intValue = 0
            "expenses" -> initialTab.intValue = 1
            "insights" -> initialTab.intValue = 2
        }
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                sharedAlertText.value = shared
                initialTab.intValue = 1
            }
        }
    }
}

@Composable
private fun AppContent(
    darkTheme: Boolean,
    prefsRepo: PreferencesRepository,
    initialTab: Int,
    sharedAlertText: String?,
    onConsumeSharedAlert: () -> Unit,
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedLedgerShell(
                currentUserId = user.uid,
                userEmail = user.email,
                userDisplayName = user.displayName,
                darkTheme = darkTheme,
                prefsRepo = prefsRepo,
                initialTab = initialTab,
                sharedAlertText = sharedAlertText,
                onConsumeSharedAlert = onConsumeSharedAlert,
            )
        }
    }
}

@Composable
private fun AuthenticatedLedgerShell(
    currentUserId: String,
    userEmail: String?,
    userDisplayName: String?,
    darkTheme: Boolean,
    prefsRepo: PreferencesRepository,
    initialTab: Int,
    sharedAlertText: String?,
    onConsumeSharedAlert: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: LedgerViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                LedgerViewModel(
                    repository = LedgerRepository(db),
                    preferencesRepository = prefsRepo,
                    scannerService = ReceiptScannerService(),
                    currentUserId = currentUserId,
                    appContext = app.applicationContext,
                )
            }
        }
    )

    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val expensesState by viewModel.expensesState.collectAsStateWithLifecycle()
    val budgetsState by viewModel.budgetsState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val pendingDrafts by viewModel.pendingDrafts.collectAsStateWithLifecycle()
    val receiptScanState by viewModel.receiptScanState.collectAsStateWithLifecycle()
    val insightsState by viewModel.insightsState.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var showTaskSheet by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var showExpenseSheet by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseItem?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(initialTab) {
        selectedTab = initialTab
    }

    LaunchedEffect(sharedAlertText) {
        if (!sharedAlertText.isNullOrBlank()) {
            selectedTab = 1
            viewModel.parseAndQueueAlert(sharedAlertText)
            onConsumeSharedAlert()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                when (selectedTab) {
                    0 -> FloatingActionButton(
                        onClick = {
                            editingTask = null
                            showTaskSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_task")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add new task")
                    }
                    1 -> FloatingActionButton(
                        onClick = {
                            editingExpense = null
                            showExpenseSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_expense")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add new expense")
                    }
                }
            },
            bottomBar = {
                if (!isExpanded) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        NAV_TABS.forEachIndexed { idx, tab ->
                            val selected = selectedTab == idx
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        NAV_TABS.forEachIndexed { idx, tab ->
                            val selected = selectedTab == idx
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (selectedTab) {
                        0 -> TasksScreen(
                            tasksState = tasksState,
                            defaultReminderMinutes = prefs.defaultReminderMinutes,
                            onSaveTask = viewModel::saveTask,
                            onToggleTask = viewModel::toggleTaskDone,
                            onDeleteTask = viewModel::deleteTask,
                            onOpenNewTask = {
                                editingTask = null
                                showTaskSheet = true
                            },
                            showEditorSheet = showTaskSheet,
                            editingTask = editingTask,
                            onEditTask = { task ->
                                editingTask = task
                                showTaskSheet = true
                            },
                            onDismissSheet = {
                                showTaskSheet = false
                                editingTask = null
                            }
                        )

                        1 -> ExpensesScreen(
                            expensesState = expensesState,
                            pendingDrafts = pendingDrafts,
                            defaultCurrency = prefs.defaultCurrency,
                            autoTagLocation = prefs.autoTagLocationEnabled,
                            receiptScanState = receiptScanState,
                            onScanReceipt = viewModel::scanReceipt,
                            onClearScanState = viewModel::clearReceiptScanState,
                            onSaveExpense = viewModel::saveExpense,
                            onDeleteExpense = viewModel::deleteExpense,
                            onApproveDraft = viewModel::approveDraft,
                            onDismissDraft = viewModel::dismissDraft,
                            onParseAlertText = viewModel::parseAndQueueAlert,
                            showExpenseSheet = showExpenseSheet,
                            editingExpense = editingExpense,
                            onOpenNewExpense = {
                                editingExpense = null
                                showExpenseSheet = true
                            },
                            onEditExpense = { exp ->
                                editingExpense = exp
                                showExpenseSheet = true
                            },
                            onDismissExpenseSheet = {
                                showExpenseSheet = false
                                editingExpense = null
                                viewModel.clearReceiptScanState()
                            }
                        )

                        2 -> AnalyticsMapScreen(
                            expensesState = expensesState,
                            budgetsState = budgetsState,
                            insightsState = insightsState,
                            darkTheme = darkTheme,
                            defaultCurrency = prefs.defaultCurrency,
                            onGenerateInsights = viewModel::generateInsights,
                            onUpsertBudget = viewModel::upsertBudget,
                            onExportCsv = viewModel::exportCsv,
                            onExportPdf = viewModel::exportPdf,
                        )

                        3 -> SettingsScreen(
                            userEmail = userEmail,
                            userDisplayName = userDisplayName,
                            preferences = prefs,
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetCurrency = viewModel::setDefaultCurrency,
                            onSetAutoCapture = viewModel::setAutoCaptureEnabled,
                            onSetAutoTagLocation = viewModel::setAutoTagLocationEnabled,
                            onSetDefaultReminderMinutes = viewModel::setDefaultReminderMinutes,
                            onSignOut = {
                                signOut(credentialManager = credentialManager, scope = scope)
                            }
                        )
                    }
                }
            }
        }
    }
}
