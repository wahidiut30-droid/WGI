package com.example.ui.screens

import android.Manifest
import android.app.DatePickerDialog
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.ExpenseCategory
import com.example.data.ExpenseItem
import com.example.data.ExpenseSource
import com.example.data.PaymentMethod
import com.example.location.LocationHelper
import com.example.ui.components.formatShortDate
import com.example.ui.viewmodel.ReceiptScanState
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.Locale

private val CURRENCY_OPTIONS = listOf("USD", "EUR", "GBP", "BDT", "INR", "CAD", "AUD", "JPY")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddExpenseSheet(
    initialExpense: ExpenseItem?,
    defaultCurrency: String,
    autoTagLocation: Boolean,
    receiptScanState: ReceiptScanState,
    onScanReceipt: (Uri) -> Unit,
    onClearScanState: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ExpenseItem) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var merchant by remember { mutableStateOf(initialExpense?.merchant.orEmpty()) }
    var amountText by remember {
        mutableStateOf(
            initialExpense?.amount?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
        )
    }
    var currency by remember { mutableStateOf(initialExpense?.currency ?: defaultCurrency) }
    var category by remember { mutableStateOf(initialExpense?.categoryEnum ?: ExpenseCategory.Food) }
    var paymentMethod by remember { mutableStateOf(initialExpense?.paymentMethodEnum ?: PaymentMethod.CARD) }
    var source by remember { mutableStateOf(initialExpense?.sourceEnum ?: ExpenseSource.MANUAL) }
    var cardLast4 by remember { mutableStateOf(initialExpense?.cardLast4.orEmpty()) }
    var notes by remember { mutableStateOf(initialExpense?.notes.orEmpty()) }
    var receiptSummary by remember { mutableStateOf(initialExpense?.receiptSummary.orEmpty()) }
    var spentAtMillis by remember {
        mutableLongStateOf(initialExpense?.spentAtMillis?.takeIf { it > 0L } ?: System.currentTimeMillis())
    }
    var latitude by remember { mutableStateOf(initialExpense?.latitude) }
    var longitude by remember { mutableStateOf(initialExpense?.longitude) }
    var locationName by remember { mutableStateOf(initialExpense?.locationName.orEmpty()) }
    var isFetchingLocation by remember { mutableStateOf(false) }
    var selectedReceiptUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun fetchLocation() {
        isFetchingLocation = true
        scope.launch {
            val captured = LocationHelper.getCurrentLocation(context)
            if (captured != null) {
                latitude = captured.latitude
                longitude = captured.longitude
                if (locationName.isBlank()) locationName = captured.label
            }
            isFetchingLocation = false
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.any { it }) {
            fetchLocation()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedReceiptUri = uri
            onScanReceipt(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            selectedReceiptUri = uri
            onScanReceipt(uri)
        }
    }

    fun launchCamera() {
        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val file = File(dir, "receipt_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    // Auto-tag location once on opening new expense if permission already granted
    LaunchedEffect(Unit) {
        if (initialExpense == null && autoTagLocation && LocationHelper.hasLocationPermission(context)) {
            fetchLocation()
        }
    }

    // Apply Gemini AI extracted receipt fields automatically
    LaunchedEffect(receiptScanState) {
        if (receiptScanState is ReceiptScanState.Success) {
            val r = receiptScanState.result
            merchant = r.merchant
            if (r.amount > 0.0) amountText = String.format(Locale.US, "%.2f", r.amount)
            currency = r.currency
            category = r.category
            paymentMethod = r.paymentMethod
            cardLast4 = r.cardLast4
            spentAtMillis = r.spentAtMillis
            if (r.locationName.isNotBlank()) locationName = r.locationName
            receiptSummary = r.summary
            source = ExpenseSource.RECEIPT_SCAN
        }
    }

    val parsedAmount = amountText.replace(",", "").toDoubleOrNull()
    val canSave = merchant.trim().isNotEmpty() && parsedAmount != null && parsedAmount > 0.0 && parsedAmount <= 1_000_000.0

    ModalBottomSheet(
        onDismissRequest = {
            onClearScanState()
            onDismiss()
        },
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
                    text = if (initialExpense == null) "Log Expense" else "Edit Expense",
                    style = MaterialTheme.typography.headlineMedium
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // AI Receipt Scanner Card
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "AI Receipt Scanner",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { launchCamera() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("scan_receipt_camera_btn")
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Camera")
                        }
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("scan_receipt_gallery_btn")
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick Photo")
                        }
                    }

                    if (selectedReceiptUri != null) {
                        AsyncImage(
                            model = selectedReceiptUri,
                            contentDescription = "Selected receipt preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }

                    when (receiptScanState) {
                        is ReceiptScanState.Scanning -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Reading merchant, total & items with Gemini...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        is ReceiptScanState.Success -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Receipt parsed! Review details below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        is ReceiptScanState.Error -> {
                            Text(
                                text = receiptScanState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        ReceiptScanState.Idle -> {}
                    }
                }
            }

            // Amount + Currency Row
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount") },
                    placeholder = { Text("0.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("expense_amount_input")
                )
                Box(modifier = Modifier.width(110.dp)) {
                    OutlinedTextField(
                        value = currency,
                        onValueChange = { if (it.length <= 6) currency = it.uppercase(Locale.US) },
                        label = { Text("Currency") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                CURRENCY_OPTIONS.forEach { code ->
                    FilterChip(
                        selected = currency == code,
                        onClick = { currency = code },
                        label = { Text(code) }
                    )
                }
            }

            OutlinedTextField(
                value = merchant,
                onValueChange = { if (it.length <= 100) merchant = it },
                label = { Text("Merchant / Store") },
                placeholder = { Text("Whole Foods, Amazon, Uber...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("expense_merchant_input")
            )

            Text("Category", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                ExpenseCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label) }
                    )
                }
            }

            Text("Payment Method", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                PaymentMethod.entries.forEach { method ->
                    FilterChip(
                        selected = paymentMethod == method,
                        onClick = { paymentMethod = method },
                        label = { Text(method.label) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = cardLast4,
                    onValueChange = { cardLast4 = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("Card last 4") },
                    placeholder = { Text("4821") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = spentAtMillis }
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                cal.set(y, m, d)
                                spentAtMillis = cal.timeInMillis
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    modifier = Modifier
                        .weight(1.3f)
                        .height(56.dp)
                ) {
                    Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(formatShortDate(spentAtMillis).substringBefore(","), maxLines = 1)
                }
            }

            // Location tagging section
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    isFetchingLocation -> "Getting GPS location..."
                                    latitude != null && longitude != null ->
                                        String.format(Locale.US, "Pinned (%.4f, %.4f)", latitude, longitude)
                                    else -> "Tag purchase location for map"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (LocationHelper.hasLocationPermission(context)) {
                                    fetchLocation()
                                } else {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                            Manifest.permission.ACCESS_FINE_LOCATION
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.testTag("tag_location_button")
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pin")
                        }
                    }

                    OutlinedTextField(
                        value = locationName,
                        onValueChange = { if (it.length <= 180) locationName = it },
                        label = { Text("Place / Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (receiptSummary.isNotBlank()) {
                OutlinedTextField(
                    value = receiptSummary,
                    onValueChange = { if (it.length <= 500) receiptSummary = it },
                    label = { Text("Receipt items summary") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { if (it.length <= 500) notes = it },
                label = { Text("Notes (optional)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val amt = parsedAmount ?: return@Button
                    val saved = (initialExpense ?: ExpenseItem()).copy(
                        merchant = merchant.trim(),
                        amount = amt,
                        currency = currency.trim().ifBlank { defaultCurrency }.uppercase(Locale.US),
                        category = category.label,
                        paymentMethod = paymentMethod.name,
                        source = source.name,
                        cardLast4 = cardLast4.trim(),
                        notes = notes.trim(),
                        receiptSummary = receiptSummary.trim(),
                        spentAtMillis = spentAtMillis,
                        latitude = latitude,
                        longitude = longitude,
                        locationName = locationName.trim(),
                    )
                    onSave(saved)
                },
                enabled = canSave,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_expense_button")
            ) {
                Text(if (initialExpense == null) "Save Expense" else "Update Expense", fontWeight = FontWeight.Bold)
            }
        }
    }
}
