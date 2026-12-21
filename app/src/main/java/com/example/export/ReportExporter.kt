package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.ExpenseItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private val fileDateFmt = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
    private val rowDateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    private val niceDateFmt = SimpleDateFormat("MMM d, yyyy", Locale.US)

    suspend fun exportCsvAndShare(
        context: Context,
        expenses: List<ExpenseItem>,
        defaultCurrency: String,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "dayledger_expenses_${fileDateFmt.format(Date())}.csv")

            val sb = StringBuilder()
            sb.appendLine("Date,Merchant,Amount,Currency,Category,PaymentMethod,CardLast4,Source,Location,Latitude,Longitude,Notes")
            expenses.sortedByDescending { it.spentAtMillis }.forEach { e ->
                sb.append(csvEscape(rowDateFmt.format(Date(e.spentAtMillis)))).append(',')
                sb.append(csvEscape(e.merchant)).append(',')
                sb.append(String.format(Locale.US, "%.2f", e.amount)).append(',')
                sb.append(csvEscape(e.currency.ifBlank { defaultCurrency })).append(',')
                sb.append(csvEscape(e.category)).append(',')
                sb.append(csvEscape(e.paymentMethod)).append(',')
                sb.append(csvEscape(e.cardLast4)).append(',')
                sb.append(csvEscape(e.source)).append(',')
                sb.append(csvEscape(e.locationName)).append(',')
                sb.append(e.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()).append(',')
                sb.append(e.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()).append(',')
                sb.appendLine(csvEscape(e.notes.ifBlank { e.receiptSummary }))
            }
            file.writeText(sb.toString(), Charsets.UTF_8)
            withContext(Dispatchers.Main) { shareFile(context, file, "text/csv", "Share CSV Expense Report") }
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportPdfAndShare(
        context: Context,
        expenses: List<ExpenseItem>,
        defaultCurrency: String,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "dayledger_report_${fileDateFmt.format(Date())}.pdf")

            val pdf = PdfDocument()
            val pageW = 595 // A4 width pt
            val pageH = 842 // A4 height pt
            val margin = 40f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 22f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val subTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(186, 230, 214)
                textSize = 11f
            }
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(15, 66, 67)
                textSize = 13f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(24, 34, 34)
                textSize = 9.5f
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(95, 108, 106)
                textSize = 8.5f
            }
            val moneyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(15, 66, 67)
                textSize = 9.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(220, 226, 222)
                strokeWidth = 1f
            }

            val total = expenses.sumOf { it.amount }
            val byCategory = expenses.groupBy { it.categoryEnum.label }
                .mapValues { (_, items) -> items.sumOf { it.amount } }
                .entries.sortedByDescending { it.value }

            var pageNum = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            var canvas: Canvas = page.canvas

            // Top Banner
            fillPaint.color = Color.rgb(15, 66, 67)
            canvas.drawRoundRect(RectF(0f, 0f, pageW.toFloat(), 112f), 0f, 0f, fillPaint)
            canvas.drawText("DayLedger Expense Report", margin, 48f, titlePaint)
            canvas.drawText(
                "Generated ${niceDateFmt.format(Date())}  •  ${expenses.size} transactions",
                margin,
                70f,
                subTitlePaint
            )

            // Total KPI pill
            val kpiRight = pageW - margin
            val totalPaint = Paint(titlePaint).apply {
                textAlign = Paint.Align.RIGHT
                textSize = 20f
                color = Color.rgb(52, 211, 153)
            }
            canvas.drawText(String.format(Locale.US, "%s %.2f", defaultCurrency, total), kpiRight, 58f, totalPaint)
            val kpiLabel = Paint(subTitlePaint).apply { textAlign = Paint.Align.RIGHT }
            canvas.drawText("TOTAL SPENT", kpiRight, 76f, kpiLabel)

            var y = 140f

            // Category Breakdown Visual Chart
            canvas.drawText("Category Breakdown", margin, y, headerPaint)
            y += 18f
            val maxCat = (byCategory.firstOrNull()?.value ?: 1.0).coerceAtLeast(1.0)
            val barMaxW = pageW - margin * 2 - 180f

            byCategory.take(7).forEach { (cat, amt) ->
                val pct = if (total > 0) (amt / total * 100.0) else 0.0
                canvas.drawText(cat, margin, y + 10f, bodyPaint)
                fillPaint.color = Color.rgb(235, 239, 236)
                val barLeft = margin + 95f
                canvas.drawRoundRect(RectF(barLeft, y + 1f, barLeft + barMaxW, y + 11f), 5f, 5f, fillPaint)
                fillPaint.color = Color.rgb(16, 185, 129)
                val fillW = (amt / maxCat * barMaxW).toFloat().coerceAtLeast(4f)
                canvas.drawRoundRect(RectF(barLeft, y + 1f, barLeft + fillW, y + 11f), 5f, 5f, fillPaint)
                canvas.drawText(
                    String.format(Locale.US, "%.2f (%.0f%%)", amt, pct),
                    pageW - margin,
                    y + 10f,
                    moneyPaint
                )
                y += 19f
            }

            y += 18f
            canvas.drawLine(margin, y, pageW - margin, y, linePaint)
            y += 22f
            canvas.drawText("Transaction Ledger", margin, y, headerPaint)
            y += 18f

            fun drawTableHeader(c: Canvas, topY: Float) {
                fillPaint.color = Color.rgb(237, 240, 234)
                c.drawRect(margin, topY - 12f, pageW - margin, topY + 6f, fillPaint)
                val hp = Paint(mutedPaint).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
                c.drawText("DATE", margin + 4f, topY, hp)
                c.drawText("MERCHANT / LOCATION", margin + 88f, topY, hp)
                c.drawText("CATEGORY", margin + 300f, topY, hp)
                c.drawText("METHOD", margin + 380f, topY, hp)
                val ra = Paint(hp).apply { textAlign = Paint.Align.RIGHT }
                c.drawText("AMOUNT", pageW - margin - 4f, topY, ra)
            }

            drawTableHeader(canvas, y)
            y += 20f

            expenses.sortedByDescending { it.spentAtMillis }.forEach { e ->
                if (y > pageH - 55f) {
                    pdf.finishPage(page)
                    pageNum += 1
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                    canvas = page.canvas
                    y = 52f
                    drawTableHeader(canvas, y)
                    y += 20f
                }

                canvas.drawText(niceDateFmt.format(Date(e.spentAtMillis)), margin + 4f, y, mutedPaint)
                val merchantLine = e.merchant.take(28)
                canvas.drawText(merchantLine, margin + 88f, y, bodyPaint)
                if (e.locationName.isNotBlank()) {
                    canvas.drawText(e.locationName.take(32), margin + 88f, y + 10f, mutedPaint)
                }
                canvas.drawText(e.category, margin + 300f, y, bodyPaint)
                val methodLabel = if (e.cardLast4.isNotBlank()) "${e.paymentMethodEnum.label} •${e.cardLast4}" else e.paymentMethodEnum.label
                canvas.drawText(methodLabel, margin + 380f, y, mutedPaint)
                canvas.drawText(
                    String.format(Locale.US, "%s %.2f", e.currency.ifBlank { defaultCurrency }, e.amount),
                    pageW - margin - 4f,
                    y,
                    moneyPaint
                )

                val rowBottom = if (e.locationName.isNotBlank()) y + 16f else y + 8f
                canvas.drawLine(margin, rowBottom, pageW - margin, rowBottom, linePaint)
                y = rowBottom + 14f
            }

            pdf.finishPage(page)
            FileOutputStream(file).use { out -> pdf.writeTo(out) }
            pdf.close()

            withContext(Dispatchers.Main) { shareFile(context, file, "application/pdf", "Share PDF Expense Report") }
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun csvEscape(value: String): String {
        val clean = value.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(',') || clean.contains('"')) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }
}
