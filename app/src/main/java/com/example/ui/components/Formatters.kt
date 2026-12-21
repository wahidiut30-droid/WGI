package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.LocalGroceryStore
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.ExpenseCategory
import com.example.data.PaymentMethod
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Currency
import java.util.Date
import java.util.Locale

fun formatMoney(amount: Double, currencyCode: String = "USD"): String {
    return try {
        val fmt = NumberFormat.getCurrencyInstance(Locale.getDefault())
        fmt.currency = Currency.getInstance(currencyCode.uppercase(Locale.US))
        fmt.maximumFractionDigits = 2
        fmt.minimumFractionDigits = 2
        fmt.format(amount)
    } catch (_: Exception) {
        String.format(Locale.US, "%s %.2f", currencyCode.uppercase(Locale.US), amount)
    }
}

fun formatShortDate(millis: Long): String {
    if (millis <= 0L) return "No deadline"
    val cal = Calendar.getInstance()
    val todayYear = cal.get(Calendar.YEAR)
    val todayDay = cal.get(Calendar.DAY_OF_YEAR)
    cal.timeInMillis = millis
    val targetYear = cal.get(Calendar.YEAR)
    val targetDay = cal.get(Calendar.DAY_OF_YEAR)

    val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
    val dayFmt = SimpleDateFormat("MMM d", Locale.getDefault())
    return when {
        targetYear == todayYear && targetDay == todayDay -> "Today, ${timeFmt.format(Date(millis))}"
        targetYear == todayYear && targetDay == todayDay + 1 -> "Tomorrow, ${timeFmt.format(Date(millis))}"
        targetYear == todayYear && targetDay == todayDay - 1 -> "Yesterday, ${timeFmt.format(Date(millis))}"
        else -> "${dayFmt.format(Date(millis))}, ${timeFmt.format(Date(millis))}"
    }
}

fun formatRelativeCountdown(dueMillis: Long): String {
    if (dueMillis <= 0L) return "Unscheduled"
    val diff = dueMillis - System.currentTimeMillis()
    val absMin = kotlin.math.abs(diff) / 60_000L
    val text = when {
        absMin < 1L -> "now"
        absMin < 60L -> "${absMin}m"
        absMin < 1440L -> "${absMin / 60L}h ${absMin % 60L}m"
        else -> "${absMin / 1440L}d ${(absMin % 1440L) / 60L}h"
    }
    return when {
        diff < 0L -> "Overdue $text"
        absMin < 1L -> "Due right now"
        else -> "Due in $text"
    }
}

fun formatDateHeader(millis: Long): String {
    val cal = Calendar.getInstance()
    val todayYear = cal.get(Calendar.YEAR)
    val todayDay = cal.get(Calendar.DAY_OF_YEAR)
    cal.timeInMillis = millis
    return when {
        cal.get(Calendar.YEAR) == todayYear && cal.get(Calendar.DAY_OF_YEAR) == todayDay -> "Today"
        cal.get(Calendar.YEAR) == todayYear && cal.get(Calendar.DAY_OF_YEAR) == todayDay - 1 -> "Yesterday"
        else -> SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(millis))
    }
}

fun ExpenseCategory.icon(): ImageVector = when (this) {
    ExpenseCategory.Food -> Icons.Rounded.Restaurant
    ExpenseCategory.Groceries -> Icons.Rounded.LocalGroceryStore
    ExpenseCategory.Transport -> Icons.Rounded.DirectionsCar
    ExpenseCategory.Shopping -> Icons.Rounded.ShoppingBag
    ExpenseCategory.Bills -> Icons.Rounded.ReceiptLong
    ExpenseCategory.Health -> Icons.Rounded.LocalHospital
    ExpenseCategory.Entertainment -> Icons.Rounded.Movie
    ExpenseCategory.Travel -> Icons.Rounded.Flight
    ExpenseCategory.Tech -> Icons.Rounded.Laptop
    ExpenseCategory.Other -> Icons.Rounded.MoreHoriz
}

fun PaymentMethod.icon(): ImageVector = when (this) {
    PaymentMethod.CARD -> Icons.Rounded.CreditCard
    PaymentMethod.ONLINE -> Icons.Rounded.Public
    PaymentMethod.CASH -> Icons.Rounded.Payments
    PaymentMethod.BANK_TRANSFER -> Icons.Rounded.AccountBalance
    PaymentMethod.WALLET -> Icons.Rounded.AccountBalanceWallet
}

fun isSameMonth(millis: Long, targetMonthOffset: Int = 0): Boolean {
    val now = Calendar.getInstance().apply { add(Calendar.MONTH, targetMonthOffset) }
    val target = Calendar.getInstance().apply { timeInMillis = millis }
    return now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.MONTH) == target.get(Calendar.MONTH)
}

fun isToday(millis: Long): Boolean {
    if (millis <= 0L) return false
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = millis }
    return now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
}
