package com.example.data

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.CategoryBills
import com.example.ui.theme.CategoryEntertainment
import com.example.ui.theme.CategoryFood
import com.example.ui.theme.CategoryGroceries
import com.example.ui.theme.CategoryHealth
import com.example.ui.theme.CategoryOther
import com.example.ui.theme.CategoryShopping
import com.example.ui.theme.CategoryTech
import com.example.ui.theme.CategoryTransport
import com.example.ui.theme.CategoryTravel
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class TaskPriority(val label: String, val rank: Int) {
    URGENT("Urgent", 4),
    HIGH("High", 3),
    MEDIUM("Medium", 2),
    LOW("Low", 1);

    companion object {
        fun fromRaw(raw: String): TaskPriority =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

enum class TaskStatus {
    OPEN,
    DONE;

    companion object {
        fun fromRaw(raw: String): TaskStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OPEN
    }
}

enum class ExpenseCategory(val label: String, val color: Color) {
    Food("Food", CategoryFood),
    Groceries("Groceries", CategoryGroceries),
    Transport("Transport", CategoryTransport),
    Shopping("Shopping", CategoryShopping),
    Bills("Bills", CategoryBills),
    Health("Health", CategoryHealth),
    Entertainment("Entertainment", CategoryEntertainment),
    Travel("Travel", CategoryTravel),
    Tech("Tech", CategoryTech),
    Other("Other", CategoryOther);

    companion object {
        fun fromRaw(raw: String): ExpenseCategory =
            entries.firstOrNull { it.label.equals(raw.trim(), ignoreCase = true) } ?: Other
    }
}

enum class PaymentMethod(val label: String) {
    CARD("Card"),
    ONLINE("Online"),
    CASH("Cash"),
    BANK_TRANSFER("Bank"),
    WALLET("Wallet");

    companion object {
        fun fromRaw(raw: String): PaymentMethod =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: CARD
    }
}

enum class ExpenseSource(val label: String) {
    MANUAL("Manual"),
    RECEIPT_SCAN("Receipt Scan"),
    AUTO_NOTIFICATION("Auto-Detected");

    companion object {
        fun fromRaw(raw: String): ExpenseSource =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: MANUAL
    }
}

@Keep
@IgnoreExtraProperties
data class TaskItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val notes: String = "",
    val priority: String = "MEDIUM",
    val status: String = "OPEN",
    val dueAtMillis: Long = 0L,
    val reminderMinutesBefore: Long = 30L,
    val reminderEnabled: Boolean = true,
    val category: String = "Work",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val priorityEnum: TaskPriority get() = TaskPriority.fromRaw(priority)
    val completed: Boolean get() = TaskStatus.fromRaw(status) == TaskStatus.DONE
    val isUrgentDeadline: Boolean
        get() {
            if (completed || dueAtMillis <= 0L) return false
            val delta = dueAtMillis - System.currentTimeMillis()
            return priorityEnum == TaskPriority.URGENT || delta <= 24L * 60L * 60L * 1000L
        }
    val isOverdue: Boolean
        get() = !completed && dueAtMillis > 0L && dueAtMillis < System.currentTimeMillis()
}

@Keep
@IgnoreExtraProperties
data class ExpenseItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val merchant: String = "",
    val amount: Double = 0.0,
    val currency: String = "USD",
    val category: String = "Food",
    val paymentMethod: String = "CARD",
    val source: String = "MANUAL",
    val notes: String = "",
    val spentAtMillis: Long = 0L,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationName: String = "",
    val receiptSummary: String = "",
    val cardLast4: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val categoryEnum: ExpenseCategory get() = ExpenseCategory.fromRaw(category)
    val paymentMethodEnum: PaymentMethod get() = PaymentMethod.fromRaw(paymentMethod)
    val sourceEnum: ExpenseSource get() = ExpenseSource.fromRaw(source)
    val hasLocation: Boolean
        get() = latitude != null && longitude != null &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0
}

@Keep
@IgnoreExtraProperties
data class BudgetLimit(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "Food",
    val monthlyLimit: Double = 500.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val categoryEnum: ExpenseCategory get() = ExpenseCategory.fromRaw(category)
}

data class DetectedPaymentDraft(
    val id: String,
    val merchant: String,
    val amount: Double,
    val currency: String,
    val category: ExpenseCategory,
    val paymentMethod: PaymentMethod,
    val cardLast4: String,
    val rawMessage: String,
    val detectedAtMillis: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationName: String = "",
)

data class ScannedReceiptResult(
    val merchant: String,
    val amount: Double,
    val currency: String,
    val category: ExpenseCategory,
    val paymentMethod: PaymentMethod,
    val cardLast4: String,
    val spentAtMillis: Long,
    val locationName: String,
    val summary: String,
)

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultCurrency: String = "USD",
    val autoCaptureEnabled: Boolean = true,
    val autoTagLocationEnabled: Boolean = true,
    val defaultReminderMinutes: Long = 30L,
)
