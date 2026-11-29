package com.pulseboard.analytics.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class PdfRow(val label: String, val value: String)

data class PdfSection(val heading: String, val rows: List<PdfRow>, val note: String? = null)

data class PdfReport(
    val title: String,
    val subtitle: String,
    val meta: List<PdfRow>,
    val sections: List<PdfSection>,
    val footer: String,
)

class ExportManager(private val context: Context) {

    private fun exportDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    fun writeCsv(fileName: String, csv: String): File {
        val file = File(exportDir(), fileName)
        file.writeText(csv)
        return file
    }

    fun writePdf(fileName: String, report: PdfReport): File {
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 64f
        val margin = 44f
        val contentWidth = pageWidth - margin * 2

        val titlePaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(14, 17, 24)
            textSize = 22f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        val subtitlePaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(98, 106, 120)
            textSize = 11f
        }
        val headingPaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(92, 62, 240)
            textSize = 12f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(70, 78, 92)
            textSize = 11f
        }
        val valuePaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(14, 17, 24)
            textSize = 11f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        val notePaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(120, 128, 140)
            textSize = 9.5f
        }
        val divider = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(226, 229, 238)
            strokeWidth = 1f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed < pageHeight - 60f) return
            document.finishPage(page)
            pageNumber += 1
            page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = 64f
        }

        canvas.drawText(report.title, margin, y, titlePaint)
        y += 18f
        canvas.drawText(report.subtitle, margin, y, subtitlePaint)
        y += 20f
        canvas.drawLine(margin, y, margin + contentWidth, y, divider)
        y += 18f

        report.meta.forEach { row ->
            canvas.drawText(row.label, margin, y, labelPaint)
            val textWidth = valuePaint.measureText(row.value)
            canvas.drawText(row.value, pageWidth - margin - textWidth, y, valuePaint)
            y += 16f
        }
        y += 8f

        report.sections.forEach { section ->
            ensureSpace(40f)
            canvas.drawText(section.heading.uppercase(Locale.getDefault()), margin, y, headingPaint)
            y += 8f
            canvas.drawLine(margin, y, margin + contentWidth, y, divider)
            y += 16f
            section.rows.forEach { row ->
                ensureSpace(20f)
                canvas.drawText(row.label, margin, y, labelPaint)
                val textWidth = valuePaint.measureText(row.value)
                canvas.drawText(row.value, pageWidth - margin - textWidth, y, valuePaint)
                y += 15f
            }
            if (section.note != null) {
                ensureSpace(24f)
                wrap(section.note, notePaint, contentWidth).forEach { line ->
                    ensureSpace(14f)
                    canvas.drawText(line, margin, y, notePaint)
                    y += 12f
                }
            }
            y += 10f
        }

        ensureSpace(30f)
        canvas.drawLine(margin, y, margin + contentWidth, y, divider)
        y += 14f
        wrap(report.footer, notePaint, contentWidth).forEach { line ->
            ensureSpace(14f)
            canvas.drawText(line, margin, y, notePaint)
            y += 12f
        }

        document.finishPage(page)
        val file = File(exportDir(), fileName)
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }

    fun shareIntent(file: File, mimeType: String, label: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, label)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(intent, label).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        words.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    companion object {
        fun timestamp(): String =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US).format(LocalDateTime.now())
    }
}
