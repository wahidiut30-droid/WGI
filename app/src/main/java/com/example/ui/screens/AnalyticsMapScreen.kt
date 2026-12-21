package com.example.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BudgetLimit
import com.example.data.ExpenseCategory
import com.example.data.ExpenseItem
import com.example.data.UiState
import com.example.ui.components.InteractiveExpenseMap
import com.example.ui.components.formatMoney
import com.example.ui.components.isSameMonth
import com.example.ui.theme.AmountRowStyle
import com.example.ui.viewmodel.InsightsState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun AnalyticsMapScreen(
    expensesState: UiState<List<ExpenseItem>>,
    budgetsState: UiState<List<BudgetLimit>>,
    insightsState: InsightsState,
    darkTheme: Boolean,
    defaultCurrency: String,
    onGenerateInsights: (List<ExpenseItem>) -> Unit,
    onUpsertBudget: (ExpenseCategory, Double) -> Unit,
    onExportCsv: (List<ExpenseItem>) -> Unit,
    onExportPdf: (List<ExpenseItem>) -> Unit,
) {
    var mode by remember { mutableIntStateOf(0) } // 0 = Insights, 1 = Map
    var selectedMapExpense by remember { mutableStateOf<ExpenseItem?>(null) }
    var budgetEditorCategory by remember { mutableStateOf<ExpenseCategory?>(null) }

    val expenses = (expensesState as? UiState.Success)?.data.orEmpty()
    val budgets = (budgetsState as? UiState.Success)?.data.orEmpty()
    val budgetMap = remember(budgets) { budgets.associateBy { it.categoryEnum } }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                text = if (mode == 0) "Analytics" else "Spend Map",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(10.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == 0,
                    onClick = { mode = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Rounded.BarChart, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("analytics_tab_insights")
                ) {
                    Text("Insights")
                }
                SegmentedButton(
                    selected = mode == 1,
                    onClick = { mode = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("analytics_tab_map")
                ) {
                    Text("Map")
                }
            }
        }

        if (mode == 1) {
            // INTERACTIVE PURCHASE MAP VIEW
            val mapped = remember(expenses) { expenses.filter { it.hasLocation } }
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
            ) {
                InteractiveExpenseMap(
                    expenses = expenses,
                    darkTheme = darkTheme,
                    defaultCurrency = defaultCurrency,
                    selectedExpense = selectedMapExpense,
                    onSelectExpense = { selectedMapExpense = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                if (mapped.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        mapped.take(12).forEach { exp ->
                            FilterChip(
                                selected = selectedMapExpense?.id == exp.id,
                                onClick = { selectedMapExpense = exp },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(exp.categoryEnum.color)
                                    )
                                },
                                label = {
                                    Text(
                                        "${exp.merchant.take(16)} • ${formatMoney(exp.amount, exp.currency.ifBlank { defaultCurrency })}",
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Tap 'Pin' when logging an expense to visualize purchases on this interactive map.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            // INSIGHTS, CHARTS, BUDGETS, AI COACH & EXPORTS
            val monthExpenses = remember(expenses) { expenses.filter { isSameMonth(it.spentAtMillis) } }
            val activeList = if (monthExpenses.isNotEmpty()) monthExpenses else expenses
            val totalSpent = remember(activeList) { activeList.sumOf { it.amount } }
            val byCategory = remember(activeList) {
                activeList.groupBy { it.categoryEnum }
                    .mapValues { (_, items) -> items.sumOf { it.amount } }
                    .entries.sortedByDescending { it.value }
            }

            val lastMonthTotal = remember(expenses) {
                expenses.filter { isSameMonth(it.spentAtMillis, -1) }.sumOf { it.amount }
            }

            val last7Days = remember(expenses) {
                val cal = Calendar.getInstance()
                val fmt = SimpleDateFormat("EEE", Locale.getDefault())
                (6 downTo 0).map { daysAgo ->
                    val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
                    val dayTotal = expenses.filter {
                        cal.timeInMillis = it.spentAtMillis
                        cal.get(Calendar.YEAR) == c.get(Calendar.YEAR) &&
                            cal.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)
                    }.sumOf { it.amount }
                    fmt.format(c.time).take(2) to dayTotal
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Export Bar (CSV & PDF)
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Export Financial Reports", style = MaterialTheme.typography.titleSmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { onExportCsv(expenses) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_csv_button")
                                ) {
                                    Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export CSV")
                                }
                                Button(
                                    onClick = { onExportPdf(expenses) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_pdf_button")
                                ) {
                                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export PDF")
                                }
                            }
                        }
                    }
                }

                // Category Donut Chart Card
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Text("Category Breakdown", style = MaterialTheme.typography.titleLarge)
                                    val subtitle = if (lastMonthTotal > 0.0) {
                                        val deltaPct = ((totalSpent - lastMonthTotal) / lastMonthTotal * 100).toInt()
                                        if (deltaPct >= 0) "+$deltaPct% vs last month" else "$deltaPct% vs last month"
                                    } else {
                                        "${activeList.size} recorded expenses"
                                    }
                                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(formatMoney(totalSpent, defaultCurrency), style = AmountRowStyle, color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.height(16.dp))

                            if (byCategory.isEmpty()) {
                                Text(
                                    "Log expenses to see category distribution.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    CategoryDonutChart(
                                        slices = byCategory.map { it.key.color to it.value },
                                        modifier = Modifier.size(132.dp)
                                    )
                                    Spacer(Modifier.width(18.dp))
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        byCategory.take(5).forEach { (cat, amt) ->
                                            val pct = if (totalSpent > 0) (amt / totalSpent * 100).toInt() else 0
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(10.dp)
                                                        .clip(CircleShape)
                                                        .background(cat.color)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    cat.label,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    "$pct%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 7-Day Spending Trend Bar Chart
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text("Last 7 Days", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(14.dp))
                            WeeklyBarChart(
                                data = last7Days,
                                barColor = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                last7Days.forEach { (label, _) ->
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Gemini AI Financial Insights Card
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("AI Spending Insights", style = MaterialTheme.typography.titleMedium)
                                }
                                TextButton(
                                    onClick = { onGenerateInsights(expenses) },
                                    modifier = Modifier.testTag("generate_ai_insights_btn")
                                ) {
                                    Text(if (insightsState is InsightsState.Success) "Refresh" else "Analyze")
                                }
                            }

                            when (insightsState) {
                                InsightsState.Idle -> {
                                    Text(
                                        "Tap Analyze to uncover your top spending drivers, saving opportunities, and payment patterns.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                InsightsState.Loading -> {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Analyzing your transactions...", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                is InsightsState.Streaming -> {
                                    Text(insightsState.text, style = MaterialTheme.typography.bodyMedium)
                                }
                                is InsightsState.Success -> {
                                    Text(insightsState.text, style = MaterialTheme.typography.bodyMedium)
                                }
                                is InsightsState.Error -> {
                                    Text(
                                        insightsState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                // Editable Category Budgets
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Monthly Budgets", style = MaterialTheme.typography.titleLarge)
                            ExpenseCategory.entries.take(6).forEach { cat ->
                                val spent = monthExpenses.filter { it.categoryEnum == cat }.sumOf { it.amount }
                                val limit = budgetMap[cat]?.monthlyLimit ?: 400.0
                                val progress = (spent / limit).toFloat().coerceIn(0f, 1f)
                                val over = spent > limit

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { budgetEditorCategory = cat }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(cat.label, style = MaterialTheme.typography.titleSmall)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "${formatMoney(spent, defaultCurrency)} / ${formatMoney(limit, defaultCurrency)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            IconButton(
                                                onClick = { budgetEditorCategory = cat }
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Edit,
                                                    contentDescription = "Edit ${cat.label} budget",
                                                    modifier = Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        color = if (over) MaterialTheme.colorScheme.error else cat.color,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    budgetEditorCategory?.let { cat ->
        val current = budgetMap[cat]?.monthlyLimit ?: 400.0
        BudgetEditorDialog(
            category = cat,
            initialLimit = current,
            currency = defaultCurrency,
            onDismiss = { budgetEditorCategory = null },
            onSave = { newLimit ->
                onUpsertBudget(cat, newLimit)
                budgetEditorCategory = null
            }
        )
    }
}

@Composable
private fun CategoryDonutChart(
    slices: List<Pair<Color, Double>>,
    modifier: Modifier = Modifier,
) {
    val total = slices.sumOf { it.second }.coerceAtLeast(0.01)
    Canvas(modifier = modifier) {
        val strokeWidth = 22.dp.toPx()
        val diameter = size.minDimension - strokeWidth
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        val arcSize = Size(diameter, diameter)
        var startAngle = -90f
        slices.forEach { (color, value) ->
            val sweep = (value / total * 360f).toFloat()
            if (sweep > 1f) {
                drawArc(
                    color = color,
                    startAngle = startAngle + 2f,
                    sweepAngle = (sweep - 4f).coerceAtLeast(1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
            startAngle += sweep
        }
    }
}

@Composable
private fun WeeklyBarChart(
    data: List<Pair<String, Double>>,
    barColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    val maxVal = (data.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0)
    Canvas(modifier = modifier) {
        val count = data.size.coerceAtLeast(1)
        val slotW = size.width / count
        val barW = slotW * 0.46f
        data.forEachIndexed { idx, (_, value) ->
            val x = idx * slotW + (slotW - barW) / 2f
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(barW, size.height),
                cornerRadius = CornerRadius(10f, 10f)
            )
            if (value > 0.0) {
                val h = ((value / maxVal) * size.height).toFloat().coerceAtLeast(10f)
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, size.height - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
        }
    }
}

@Composable
private fun BudgetEditorDialog(
    category: ExpenseCategory,
    initialLimit: Double,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
) {
    var text by remember { mutableStateOf(String.format(Locale.US, "%.0f", initialLimit)) }
    val parsed = text.toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${category.label} Monthly Budget") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Limit ($currency)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { parsed?.let(onSave) },
                enabled = parsed != null && parsed > 0.0 && parsed <= 1_000_000.0
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
