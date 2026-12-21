package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.data.ExpenseCategory
import com.example.data.ExpenseItem
import com.example.data.PaymentMethod
import com.example.data.ScannedReceiptResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

private const val TAG = "ReceiptScannerAI"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_IMAGE_DIM = 1400

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class ReceiptScannerService {

    private val receiptSchema = Schema.obj(
        properties = mapOf(
            "merchant" to Schema.string(description = "Store or merchant name on the receipt"),
            "amount" to Schema.double(description = "Final grand total paid as a positive decimal number"),
            "currency" to Schema.string(description = "3-letter ISO currency code such as USD, EUR, GBP, BDT, INR"),
            "category" to Schema.enumeration(
                values = ExpenseCategory.entries.map { it.label },
                description = "Closest spending category"
            ),
            "paymentMethod" to Schema.enumeration(
                values = PaymentMethod.entries.map { it.name },
                description = "Payment method shown on the receipt"
            ),
            "cardLast4" to Schema.string(description = "Last 4 digits of card if visible, else empty string"),
            "dateIso" to Schema.string(description = "Receipt date in yyyy-MM-dd format if visible, else empty string"),
            "locationName" to Schema.string(description = "Store street address or city if visible, else empty string"),
            "summary" to Schema.string(description = "Concise comma-separated summary of main line items, max 240 chars"),
        ),
        optionalProperties = listOf("cardLast4", "dateIso", "locationName", "summary")
    )

    private fun receiptConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = receiptSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun insightConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryReceiptModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = receiptConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackReceiptModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = receiptConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryInsightModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = insightConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackInsightModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = insightConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun scanReceipt(context: Context, imageUri: Uri, defaultCurrency: String): Result<ScannedReceiptResult> {
        return try {
            val bitmap = withContext(Dispatchers.IO) { decodeScaledBitmap(context, imageUri) }
                ?: return Result.failure(IllegalArgumentException("Could not read receipt image."))

            val prompt = content {
                image(bitmap)
                text(
                    "Extract the expense details from this receipt accurately. " +
                        "Default currency is $defaultCurrency if no currency symbol is clearly visible. " +
                        "Return the grand total paid (including tax and tip if shown). " +
                        "Keep summary concise (under 240 characters)."
                )
            }

            val jsonString = runWithFallback(primaryReceiptModel, fallbackReceiptModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("Receipt scanner returned an empty response."))
            }

            val obj = JSONObject(jsonString)
            val merchant = obj.optString("merchant", "Receipt Purchase").trim().ifBlank { "Receipt Purchase" }.take(100)
            val amount = obj.optDouble("amount", 0.0).let { if (it.isFinite() && it > 0.0) it else 0.0 }
            val currency = obj.optString("currency", defaultCurrency).trim().uppercase(Locale.US).ifBlank { defaultCurrency }.take(6)
            val category = ExpenseCategory.fromRaw(obj.optString("category", "Other"))
            val paymentMethod = PaymentMethod.fromRaw(obj.optString("paymentMethod", "CARD"))
            val cardLast4 = obj.optString("cardLast4", "").filter { it.isDigit() }.takeLast(4)
            val locationName = obj.optString("locationName", "").trim().take(180)
            val summary = obj.optString("summary", "").trim().take(500)
            val dateIso = obj.optString("dateIso", "").trim()
            val spentAtMillis = parseIsoDateOrNow(dateIso)

            Result.success(
                ScannedReceiptResult(
                    merchant = merchant,
                    amount = amount,
                    currency = currency,
                    category = category,
                    paymentMethod = paymentMethod,
                    cardLast4 = cardLast4,
                    spentAtMillis = spentAtMillis,
                    locationName = locationName,
                    summary = summary,
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Receipt scan timed out after fallback attempt", e)
            Result.failure(Exception("Receipt scanning timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Receipt scanning failed", e)
            Result.failure(e)
        }
    }

    fun streamSpendingInsights(expenses: List<ExpenseItem>, currency: String): Flow<String> = flow {
        val total = expenses.sumOf { it.amount }
        val byCat = expenses.groupBy { it.categoryEnum.label }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries.sortedByDescending { it.value }
            .joinToString("; ") { "${it.key}: $currency ${String.format(Locale.US, "%.2f", it.value)}" }
        val topMerchants = expenses.groupBy { it.merchant }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries.sortedByDescending { it.value }
            .take(5)
            .joinToString("; ") { "${it.key}: $currency ${String.format(Locale.US, "%.2f", it.value)}" }
        val byMethod = expenses.groupBy { it.paymentMethodEnum.label }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries.joinToString("; ") { "${it.key}: $currency ${String.format(Locale.US, "%.2f", it.value)}" }

        val prompt = """
            You are a concise, practical personal finance analyst inside DayLedger.
            Based ONLY on the user's real expenses below, write 3 crisp, actionable insights (no markdown headers, plain short bullets starting with "• ", max 95 words total).
            Include: top spending driver, one smart saving tip, and one observation on payment channels.

            Total expenses (${expenses.size} items): $currency ${String.format(Locale.US, "%.2f", total)}
            Category totals: $byCat
            Top merchants: $topMerchants
            Payment methods: $byMethod
        """.trimIndent()

        val accumulated = StringBuilder()
        runWithFallback(primaryInsightModel, fallbackInsightModel) { model ->
            accumulated.clear()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("Insights model returned an empty response.")
        }
    }

    private fun parseIsoDateOrNow(iso: String): Long {
        if (iso.isBlank()) return System.currentTimeMillis()
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            fmt.isLenient = false
            fmt.parse(iso)?.time ?: System.currentTimeMillis()
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sample = 1
        while (maxDim / sample > MAX_IMAGE_DIM) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }
}
