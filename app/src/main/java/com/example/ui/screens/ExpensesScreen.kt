package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DetectedPaymentDraft
import com.example.data.ExpenseItem
import com.example.data.ExpenseSource
import com.example.data.PaymentMethod
import com.example.data.UiState
import com.example.ui.components.formatDateHeader
import com.example.ui.components.formatMoney
import com.example.ui.components.formatShortDate
import com.example.ui.components.icon
import com.example.ui.components.isSameMonth
import com.example.ui.theme.AmountHeroStyle
import com.example.ui.theme.AmountRowStyle

@Composable
fun ExpensesScreen(
    expensesState: UiState<List<ExpenseItem>>,
    pendingDrafts: List<DetectedPaymentDraft>,
    defaultCurrency: String,
    autoTagLocation: Boolean,
    receiptScanState: com.example.ui.viewmodel.ReceiptScanState,
    onScanReceipt: (Uri) -> Unit,
    onClearScanState: () -> Unit,
    onSaveExpense: (ExpenseItem, (Boolean) -> Unit) -> Unit,
    onDeleteExpense: (String) -> Unit,
    onApproveDraft: (DetectedPaymentDraft) -> Unit,
    onDismissDraft: (String) -> Unit,
    onParseAlertText: (String, (Boolean) -> Unit) -> Unit,
    showExpenseSheet: Boolean,
    editingExpense: ExpenseItem?,
    onOpenNewExpense: () -> Unit,
    onEditExpense: (ExpenseItem) -> Unit,
    onDismissExpenseSheet: () -> Unit,
) {
    var selectedFilter by remember { mutableStateOf("All") }
    var showPasteDialog by remember { mutableStateOf(false) }
    val filters = listOf("All", "Card", "Online", "Scanned", "Cash")

    Column(modifier = Modifier.fillMaxSize()) {
        when (expensesState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(expensesState.message, color = MaterialTheme.colorScheme.error)
                }
            }

            is UiState.Success -> {
                val all = expensesState.data
                val monthItems = remember(all) { all.filter { isSameMonth(it.spentAtMillis) } }
                val monthTotal = remember(monthItems) { monthItems.sumOf { it.amount } }
                val cardTotal = remember(monthItems) {
                    monthItems.filter { it.paymentMethodEnum == PaymentMethod.CARD }.sumOf { it.amount }
                }
                val onlineTotal = remember(monthItems) {
                    monthItems.filter { it.paymentMethodEnum == PaymentMethod.ONLINE || it.paymentMethodEnum == PaymentMethod.WALLET }.sumOf { it.amount }
                }
                val scannedCount = remember(monthItems) {
                    monthItems.count { it.sourceEnum == ExpenseSource.RECEIPT_SCAN }
                }

                val filtered = remember(all, selectedFilter) {
                    when (selectedFilter) {
                        "Card" -> all.filter { it.paymentMethodEnum == PaymentMethod.CARD }
                        "Online" -> all.filter { it.paymentMethodEnum == PaymentMethod.ONLINE || it.paymentMethodEnum == PaymentMethod.WALLET }
                        "Scanned" -> all.filter { it.sourceEnum == ExpenseSource.RECEIPT_SCAN }
                        "Cash" -> all.filter { it.paymentMethodEnum == PaymentMethod.CASH }
                        else -> all
                    }
                }

                val grouped = remember(filtered) {
                    filtered.groupBy { formatDateHeader(it.spentAtMillis) }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Column {
                            Text(
                                text = "Expenses",
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Card alerts, AI receipt scanning, and manual entries.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Monthly Spend Hero Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF0F4243), Color(0xFF0B2E30), Color(0xFF065F46))
                                    )
                                )
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                Text(
                                    text = "THIS MONTH'S SPEND",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFA7F3D0)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = formatMoney(monthTotal, defaultCurrency),
                                    style = AmountHeroStyle,
                                    color = Color.White
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    HeroChannelStat("Card", formatMoney(cardTotal, defaultCurrency), Modifier.weight(1f))
                                    HeroChannelStat("Online", formatMoney(onlineTotal, defaultCurrency), Modifier.weight(1f))
                                    HeroChannelStat("Receipts", "$scannedCount", Modifier.weight(0.7f))
                                }
                            }
                        }
                    }

                    // Quick Action Strip
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = onOpenNewExpense,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("quick_scan_add_expense")
                            ) {
                                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Scan / Add", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showPasteDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("paste_payment_alert_btn")
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Parse Alert", maxLines = 1)
                            }
                        }
                    }

                    // Pending Auto-Detected Payment Drafts Inbox
                    if (pendingDrafts.isNotEmpty()) {
                        item {
                            Text(
                                text = "Detected Payments (${pendingDrafts.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(pendingDrafts, key = { "draft_${it.id}" }) { draft ->
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f))
                                    ) {
                                        Icon(
                                            Icons.Rounded.CreditCard,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = draft.merchant,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatMoney(draft.amount, draft.currency)} • ${draft.paymentMethod.label}" +
                                                if (draft.cardLast4.isNotBlank()) " •${draft.cardLast4}" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (draft.locationName.isNotBlank()) {
                                            Text(
                                                text = draft.locationName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onApproveDraft(draft) },
                                        modifier = Modifier.testTag("approve_draft_${draft.id}")
                                    ) {
                                        Icon(Icons.Rounded.Check, contentDescription = "Approve expense", tint = MaterialTheme.colorScheme.secondary)
                                    }
                                    IconButton(
                                        onClick = { onDismissDraft(draft.id) },
                                        modifier = Modifier.testTag("dismiss_draft_${draft.id}")
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss draft", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }

                    // Filter Chips
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            filters.forEach { label ->
                                FilterChip(
                                    selected = selectedFilter == label,
                                    onClick = { selectedFilter = label },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("expense_filter_${label.lowercase()}")
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(28.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ReceiptLong,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Text("No expenses logged yet", style = MaterialTheme.typography.titleLarge)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Scan a receipt with AI, paste a bank alert, or add an expense manually.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Button(onClick = onOpenNewExpense) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Add First Expense")
                                    }
                                }
                            }
                        }
                    } else {
                        grouped.forEach { (dateHeader, dayItems) ->
                            item(key = "hdr_$dateHeader") {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp)
                                ) {
                                    Text(
                                        text = dateHeader,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = formatMoney(dayItems.sumOf { it.amount }, defaultCurrency),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            items(dayItems, key = { it.id }) { exp ->
                                ExpenseRowCard(
                                    expense = exp,
                                    defaultCurrency = defaultCurrency,
                                    onClick = { onEditExpense(exp) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExpenseSheet) {
        AddExpenseSheet(
            initialExpense = editingExpense,
            defaultCurrency = defaultCurrency,
            autoTagLocation = autoTagLocation,
            receiptScanState = receiptScanState,
            onScanReceipt = onScanReceipt,
            onClearScanState = onClearScanState,
            onDismiss = onDismissExpenseSheet,
            onSave = { expense -> onSaveExpense(expense) { ok -> if (ok) onDismissExpenseSheet() } },
            onDelete = if (editingExpense != null && editingExpense.id.isNotBlank()) {
                { onDeleteExpense(editingExpense.id); onDismissExpenseSheet() }
            } else null
        )
    }

    if (showPasteDialog) {
        PastePaymentAlertDialog(
            onDismiss = { showPasteDialog = false },
            onParse = { raw ->
                onParseAlertText(raw) { ok ->
                    if (ok) showPasteDialog = false
                }
            }
        )
    }
}

@Composable
private fun HeroChannelStat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = Color.White.copy(alpha = 0.11f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFB7DDD0))
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExpenseRowCard(
    expense: ExpenseItem,
    defaultCurrency: String,
    onClick: () -> Unit,
) {
    val cat = expense.categoryEnum
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag("expense_card_${expense.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(cat.color.copy(alpha = 0.14f))
            ) {
                Icon(cat.icon(), contentDescription = cat.label, tint = cat.color, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = expense.merchant,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = expense.paymentMethodEnum.label +
                            if (expense.cardLast4.isNotBlank()) " •${expense.cardLast4}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (expense.sourceEnum == ExpenseSource.RECEIPT_SCAN) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = "AI receipt scan",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    if (expense.hasLocation) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = "Pinned on map",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                if (expense.locationName.isNotBlank()) {
                    Text(
                        text = expense.locationName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "-${formatMoney(expense.amount, expense.currency.ifBlank { defaultCurrency })}",
                    style = AmountRowStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = formatShortDate(expense.spentAtMillis).substringAfter(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PastePaymentAlertDialog(
    onDismiss: () -> Unit,
    onParse: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Parse Card / Online Alert") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Paste any bank SMS, email receipt line, or card notification to auto-detect merchant, amount, category & card digits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("e.g. You spent \$42.80 at Whole Foods using Visa card ending 4821.") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onParse(text) },
                enabled = text.isNotBlank()
            ) {
                Text("Detect Expense", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
