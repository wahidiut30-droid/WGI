package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.TaskItem
import com.example.data.TaskPriority
import com.example.data.UiState
import com.example.ui.components.formatRelativeCountdown
import com.example.ui.components.formatShortDate
import com.example.ui.components.isToday
import java.util.Calendar

private val TASK_CATEGORIES = listOf("Work", "Personal", "Finance", "Health", "Errands", "Study")

@Composable
fun TasksScreen(
    tasksState: UiState<List<TaskItem>>,
    defaultReminderMinutes: Long,
    onSaveTask: (TaskItem, (Boolean) -> Unit) -> Unit,
    onToggleTask: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onOpenNewTask: () -> Unit,
    showEditorSheet: Boolean,
    editingTask: TaskItem?,
    onEditTask: (TaskItem) -> Unit,
    onDismissSheet: () -> Unit,
) {
    var selectedFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Today", "Urgent", "Done")

    Column(modifier = Modifier.fillMaxSize()) {
        when (tasksState) {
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
                    Text(
                        text = tasksState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            is UiState.Success -> {
                val allTasks = tasksState.data
                val dueTodayCount = allTasks.count { !it.completed && isToday(it.dueAtMillis) }
                val urgentCount = allTasks.count { it.isUrgentDeadline }
                val doneCount = allTasks.count { it.completed }
                val nextUrgent = allTasks.firstOrNull { !it.completed && (it.isOverdue || it.isUrgentDeadline) }

                val filtered = remember(allTasks, selectedFilter) {
                    when (selectedFilter) {
                        "Today" -> allTasks.filter { !it.completed && isToday(it.dueAtMillis) }
                        "Urgent" -> allTasks.filter { it.isUrgentDeadline || it.isOverdue }
                        "Done" -> allTasks.filter { it.completed }
                        else -> allTasks
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Header
                    item {
                        Column {
                            Text(
                                text = "Today's Focus",
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Deadlines trigger high-priority push reminders automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Urgent Deadline Spotlight Banner
                    if (nextUrgent != null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable { onEditTask(nextUrgent) }
                                    .background(
                                        Brush.linearGradient(
                                            if (nextUrgent.isOverdue) {
                                                listOf(Color(0xFF7F1D1D), Color(0xFFDC2626))
                                            } else {
                                                listOf(Color(0xFF0F4243), Color(0xFF059669))
                                            }
                                        )
                                    )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(18.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.16f))
                                    ) {
                                        Icon(
                                            imageVector = if (nextUrgent.isOverdue) Icons.Rounded.PriorityHigh else Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            tint = Color(0xFFFDE68A),
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (nextUrgent.isOverdue) "OVERDUE DEADLINE" else "NEXT URGENT DEADLINE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFFDE68A)
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = nextUrgent.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatRelativeCountdown(nextUrgent.dueAtMillis)} • ${formatShortDate(nextUrgent.dueAtMillis)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // KPI Summary Strip
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TaskKpiCard("Due Today", dueTodayCount.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            TaskKpiCard("Urgent", urgentCount.toString(), MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                            TaskKpiCard("Done", doneCount.toString(), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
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
                                    modifier = Modifier.testTag("task_filter_${label.lowercase()}")
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_tasks_1797863398630),
                                        contentDescription = "No tasks remaining",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(150.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Text(
                                        text = if (selectedFilter == "All") "Your desk is clear" else "Nothing in $selectedFilter",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Add a task with a deadline to receive timely push reminders.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Button(
                                        onClick = onOpenNewTask,
                                        modifier = Modifier.testTag("empty_add_task_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Add Task")
                                    }
                                }
                            }
                        }
                    } else {
                        items(filtered, key = { it.id }) { task ->
                            TaskRowCard(
                                task = task,
                                onToggle = { onToggleTask(task) },
                                onClick = { onEditTask(task) },
                                onDelete = { onDeleteTask(task) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditorSheet) {
        TaskEditorBottomSheet(
            initialTask = editingTask,
            defaultReminderMinutes = defaultReminderMinutes,
            onDismiss = onDismissSheet,
            onSave = { task -> onSaveTask(task) { ok -> if (ok) onDismissSheet() } },
            onDelete = if (editingTask != null && editingTask.id.isNotBlank()) {
                { onDeleteTask(editingTask); onDismissSheet() }
            } else null
        )
    }
}

@Composable
private fun TaskKpiCard(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TaskRowCard(
    task: TaskItem,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = when {
        task.completed -> MaterialTheme.colorScheme.secondary
        task.isOverdue -> MaterialTheme.colorScheme.error
        task.priorityEnum == TaskPriority.URGENT -> MaterialTheme.colorScheme.error
        task.priorityEnum == TaskPriority.HIGH -> MaterialTheme.colorScheme.tertiary
        task.priorityEnum == TaskPriority.MEDIUM -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }
    val checkBg by animateColorAsState(
        if (task.completed) MaterialTheme.colorScheme.secondary else Color.Transparent,
        label = "check_bg"
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag("task_card_${task.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
        ) {
            // Left urgency rail
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
            // Minimum 48dp touch target check circle
            IconButton(
                onClick = onToggle,
                modifier = Modifier.testTag("task_toggle_${task.id}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(checkBg)
                        .border(2.dp, accent, CircleShape)
                ) {
                    if (task.completed) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Completed",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (task.completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (task.dueAtMillis > 0L) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (task.reminderEnabled) Icons.Rounded.Alarm else Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = if (task.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = formatShortDate(task.dueAtMillis),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (task.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = task.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("task_delete_${task.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete task",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskEditorBottomSheet(
    initialTask: TaskItem?,
    defaultReminderMinutes: Long,
    onDismiss: () -> Unit,
    onSave: (TaskItem) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember { mutableStateOf(initialTask?.title.orEmpty()) }
    var notes by remember { mutableStateOf(initialTask?.notes.orEmpty()) }
    var priority by remember { mutableStateOf(initialTask?.priorityEnum ?: TaskPriority.HIGH) }
    var category by remember { mutableStateOf(initialTask?.category ?: "Work") }
    var dueMillis by remember {
        mutableLongStateOf(
            initialTask?.dueAtMillis?.takeIf { it > 0L }
                ?: (System.currentTimeMillis() + 2L * 3_600_000L)
        )
    }
    var hasDeadline by remember { mutableStateOf(initialTask == null || initialTask.dueAtMillis > 0L) }
    var reminderEnabled by remember { mutableStateOf(initialTask?.reminderEnabled ?: true) }
    var reminderMinutes by remember { mutableLongStateOf(initialTask?.reminderMinutesBefore ?: defaultReminderMinutes) }

    val reminderOptions = listOf(0L to "At due", 15L to "15m", 30L to "30m", 60L to "1h", 1440L to "1d")

    fun pickDateTime() {
        val cal = Calendar.getInstance().apply { timeInMillis = dueMillis }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                cal.set(year, month, day)
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        cal.set(Calendar.HOUR_OF_DAY, hour)
                        cal.set(Calendar.MINUTE, minute)
                        cal.set(Calendar.SECOND, 0)
                        dueMillis = cal.timeInMillis
                        hasDeadline = true
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    false
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (initialTask == null) "New Task" else "Edit Task",
                    style = MaterialTheme.typography.headlineMedium
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 140) title = it },
                label = { Text("Task title") },
                placeholder = { Text("Pay electricity bill, submit report...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("task_title_input")
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { if (it.length <= 600) notes = it },
                label = { Text("Notes (optional)") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Priority", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                TaskPriority.entries.forEach { p ->
                    FilterChip(
                        selected = priority == p,
                        onClick = { priority = p },
                        label = { Text(p.label) }
                    )
                }
            }

            Text("Category", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                TASK_CATEGORIES.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat) }
                    )
                }
            }

            // Deadline & Reminder Controls
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (hasDeadline) formatShortDate(dueMillis) else "No deadline set",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        OutlinedButton(onClick = { pickDateTime() }) {
                            Text("Pick time")
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Push notification reminder", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = reminderEnabled && hasDeadline,
                            onCheckedChange = { reminderEnabled = it }
                        )
                    }

                    if (reminderEnabled && hasDeadline) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            reminderOptions.forEach { (mins, label) ->
                                FilterChip(
                                    selected = reminderMinutes == mins,
                                    onClick = { reminderMinutes = mins },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val saved = (initialTask ?: TaskItem()).copy(
                        title = title.trim(),
                        notes = notes.trim(),
                        priority = priority.name,
                        category = category,
                        dueAtMillis = if (hasDeadline) dueMillis else 0L,
                        reminderMinutesBefore = reminderMinutes,
                        reminderEnabled = reminderEnabled && hasDeadline,
                    )
                    onSave(saved)
                },
                enabled = title.trim().isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_task_button")
            ) {
                Text(if (initialTask == null) "Save Task" else "Update Task", fontWeight = FontWeight.Bold)
            }
        }
    }
}
