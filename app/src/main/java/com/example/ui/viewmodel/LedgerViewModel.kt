package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ReceiptScannerService
import com.example.capture.TransactionParser
import com.example.data.AppPreferences
import com.example.data.BudgetLimit
import com.example.data.DetectedPaymentDraft
import com.example.data.ExpenseCategory
import com.example.data.ExpenseItem
import com.example.data.ExpenseSource
import com.example.data.LedgerRepository
import com.example.data.PreferencesRepository
import com.example.data.ScannedReceiptResult
import com.example.data.TaskItem
import com.example.data.ThemeMode
import com.example.data.UiState
import com.example.export.ReportExporter
import com.example.location.LocationHelper
import com.example.notifications.TaskReminderScheduler
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "LedgerVM"
private const val STOP_TIMEOUT_MS = 5_000L

sealed interface ReceiptScanState {
    data object Idle : ReceiptScanState
    data object Scanning : ReceiptScanState
    data class Success(val result: ScannedReceiptResult) : ReceiptScanState
    data class Error(val message: String) : ReceiptScanState
}

sealed interface InsightsState {
    data object Idle : InsightsState
    data object Loading : InsightsState
    data class Streaming(val text: String) : InsightsState
    data class Success(val text: String) : InsightsState
    data class Error(val message: String) : InsightsState
}

class LedgerViewModel(
    private val repository: LedgerRepository,
    private val preferencesRepository: PreferencesRepository,
    private val scannerService: ReceiptScannerService,
    private val currentUserId: String,
    private val appContext: Context,
) : ViewModel() {

    val tasksState: StateFlow<UiState<List<TaskItem>>> = repository.observeTasks(currentUserId)
        .map<List<TaskItem>, UiState<List<TaskItem>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing tasks", root)
            emit(UiState.Error(root.message ?: "Failed to load tasks."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val expensesState: StateFlow<UiState<List<ExpenseItem>>> = repository.observeExpenses(currentUserId)
        .map<List<ExpenseItem>, UiState<List<ExpenseItem>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing expenses", root)
            emit(UiState.Error(root.message ?: "Failed to load expenses."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val budgetsState: StateFlow<UiState<List<BudgetLimit>>> = repository.observeBudgets(currentUserId)
        .map<List<BudgetLimit>, UiState<List<BudgetLimit>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing budgets", root)
            emit(UiState.Error(root.message ?: "Failed to load budgets."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val preferences: StateFlow<AppPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AppPreferences())

    val pendingDrafts: StateFlow<List<DetectedPaymentDraft>> = preferencesRepository.pendingDrafts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val _receiptScanState = MutableStateFlow<ReceiptScanState>(ReceiptScanState.Idle)
    val receiptScanState: StateFlow<ReceiptScanState> = _receiptScanState.asStateFlow()

    private val _insightsState = MutableStateFlow<InsightsState>(InsightsState.Idle)
    val insightsState: StateFlow<InsightsState> = _insightsState.asStateFlow()

    private val _toastMessages = MutableSharedFlow<String>()
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    // --- TASKS ---

    fun saveTask(task: TaskItem, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.saveTask(task)
            res.onSuccess { docId ->
                val saved = task.copy(id = docId)
                TaskReminderScheduler.scheduleTaskReminder(appContext, saved)
                _toastMessages.emit(if (task.id.isBlank()) "Task added & reminder armed" else "Task updated")
                onComplete(true)
            }.onFailure { err ->
                _toastMessages.emit(err.message ?: "Could not save task.")
                onComplete(false)
            }
        }
    }

    fun toggleTaskDone(task: TaskItem) {
        viewModelScope.launch {
            val nextDone = !task.completed
            repository.toggleTaskDone(task.id, nextDone)
                .onSuccess {
                    if (nextDone) {
                        TaskReminderScheduler.cancelTaskReminder(appContext, task.id)
                    } else {
                        TaskReminderScheduler.scheduleTaskReminder(appContext, task.copy(status = "OPEN"))
                    }
                }
                .onFailure { err ->
                    _toastMessages.emit(err.message ?: "Failed to update task.")
                }
        }
    }

    fun deleteTask(task: TaskItem) {
        viewModelScope.launch {
            TaskReminderScheduler.cancelTaskReminder(appContext, task.id)
            repository.deleteTask(task.id)
                .onSuccess { _toastMessages.emit("Task deleted") }
                .onFailure { err -> _toastMessages.emit(err.message ?: "Failed to delete task.") }
        }
    }

    // --- EXPENSES ---

    fun saveExpense(expense: ExpenseItem, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            repository.saveExpense(expense)
                .onSuccess {
                    _toastMessages.emit(if (expense.id.isBlank()) "Expense logged" else "Expense updated")
                    onComplete(true)
                }
                .onFailure { err ->
                    _toastMessages.emit(err.message ?: "Could not save expense.")
                    onComplete(false)
                }
        }
    }

    fun deleteExpense(expenseId: String) {
        viewModelScope.launch {
            repository.deleteExpense(expenseId)
                .onSuccess { _toastMessages.emit("Expense removed") }
                .onFailure { err -> _toastMessages.emit(err.message ?: "Failed to remove expense.") }
        }
    }

    fun upsertBudget(category: ExpenseCategory, monthlyLimit: Double) {
        viewModelScope.launch {
            repository.upsertBudget(category, monthlyLimit)
                .onSuccess { _toastMessages.emit("${category.label} budget saved") }
                .onFailure { err -> _toastMessages.emit(err.message ?: "Could not save budget.") }
        }
    }

    // --- RECEIPT SCANNING (Firebase AI Logic) ---

    fun scanReceipt(imageUri: Uri) {
        viewModelScope.launch {
            _receiptScanState.value = ReceiptScanState.Scanning
            val result = scannerService.scanReceipt(
                context = appContext,
                imageUri = imageUri,
                defaultCurrency = preferences.value.defaultCurrency
            )
            _receiptScanState.value = result.fold(
                onSuccess = { ReceiptScanState.Success(it) },
                onFailure = { ReceiptScanState.Error(it.message ?: "Failed to scan receipt.") }
            )
        }
    }

    fun clearReceiptScanState() {
        _receiptScanState.value = ReceiptScanState.Idle
    }

    // --- AI SPENDING INSIGHTS ---

    fun generateInsights(expenses: List<ExpenseItem>) {
        if (expenses.isEmpty()) {
            _insightsState.value = InsightsState.Error("Add a few expenses first to generate AI insights.")
            return
        }
        viewModelScope.launch {
            _insightsState.value = InsightsState.Loading
            try {
                var latest = ""
                scannerService.streamSpendingInsights(expenses, preferences.value.defaultCurrency)
                    .collect { partial ->
                        latest = partial
                        _insightsState.value = InsightsState.Streaming(partial)
                    }
                if (latest.isNotBlank()) {
                    _insightsState.value = InsightsState.Success(latest)
                } else {
                    _insightsState.value = InsightsState.Error("Model returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Insights generation timed out", e)
                _insightsState.value = InsightsState.Error("AI insights timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI insights failed", e)
                _insightsState.value = InsightsState.Error(e.localizedMessage ?: "Could not generate insights.")
            }
        }
    }

    // --- AUTO-DETECTED PAYMENT DRAFTS ---

    fun parseAndQueueAlert(rawText: String, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val draft = TransactionParser.parse("", rawText, preferences.value.defaultCurrency)
            if (draft == null) {
                _toastMessages.emit("No card or online charge detected in that message.")
                onResult(false)
                return@launch
            }
            val loc = if (preferences.value.autoTagLocationEnabled) {
                LocationHelper.getCurrentLocation(appContext)
            } else null
            val enriched = if (loc != null) {
                draft.copy(latitude = loc.latitude, longitude = loc.longitude, locationName = loc.label)
            } else draft
            preferencesRepository.addDraft(enriched)
            _toastMessages.emit("Detected ${enriched.currency} ${String.format("%.2f", enriched.amount)} at ${enriched.merchant}")
            onResult(true)
        }
    }

    fun approveDraft(draft: DetectedPaymentDraft) {
        viewModelScope.launch {
            val expense = ExpenseItem(
                merchant = draft.merchant,
                amount = draft.amount,
                currency = draft.currency,
                category = draft.category.label,
                paymentMethod = draft.paymentMethod.name,
                source = ExpenseSource.AUTO_NOTIFICATION.name,
                notes = draft.rawMessage.take(200),
                spentAtMillis = draft.detectedAtMillis,
                latitude = draft.latitude,
                longitude = draft.longitude,
                locationName = draft.locationName,
                cardLast4 = draft.cardLast4,
            )
            repository.saveExpense(expense)
                .onSuccess {
                    preferencesRepository.removeDraft(draft.id)
                    _toastMessages.emit("Logged ${draft.merchant}")
                }
                .onFailure { err ->
                    _toastMessages.emit(err.message ?: "Failed to approve draft.")
                }
        }
    }

    fun dismissDraft(draftId: String) {
        viewModelScope.launch {
            preferencesRepository.removeDraft(draftId)
        }
    }

    // --- EXPORT ---

    fun exportCsv(expenses: List<ExpenseItem>) {
        if (expenses.isEmpty()) {
            viewModelScope.launch { _toastMessages.emit("No expenses to export yet.") }
            return
        }
        viewModelScope.launch {
            ReportExporter.exportCsvAndShare(appContext, expenses, preferences.value.defaultCurrency)
                .onFailure { err -> _toastMessages.emit(err.message ?: "CSV export failed.") }
        }
    }

    fun exportPdf(expenses: List<ExpenseItem>) {
        if (expenses.isEmpty()) {
            viewModelScope.launch { _toastMessages.emit("No expenses to export yet.") }
            return
        }
        viewModelScope.launch {
            ReportExporter.exportPdfAndShare(appContext, expenses, preferences.value.defaultCurrency)
                .onFailure { err -> _toastMessages.emit(err.message ?: "PDF export failed.") }
        }
    }

    // --- PREFERENCES ---

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setDefaultCurrency(currency: String) {
        viewModelScope.launch { preferencesRepository.setDefaultCurrency(currency) }
    }

    fun setAutoCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoCaptureEnabled(enabled) }
    }

    fun setAutoTagLocationEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoTagLocationEnabled(enabled) }
    }

    fun setDefaultReminderMinutes(minutes: Long) {
        viewModelScope.launch { preferencesRepository.setDefaultReminderMinutes(minutes) }
    }
}
