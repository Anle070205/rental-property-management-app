package com.example.rental_property_management_app.utils

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object PdfExportUtils {

    fun exportTextDocumentPdf(
        context: Context,
        fileName: String,
        title: String,
        subtitle: String,
        lines: List<String>,
        chooserTitle: String
    ): File {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F766E")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#66736F")
            textSize = 11f
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#17201E")
            textSize = 11.5f
        }

        var y = 48f
        canvas.drawText(title, 40f, y, titlePaint)
        y += 20f
        canvas.drawText(subtitle, 40f, y, subPaint)
        y += 24f

        val maxWidthChars = 76
        for (rawLine in lines) {
            val subLines = if (rawLine.length <= maxWidthChars) listOf(rawLine)
            else rawLine.chunked(maxWidthChars)
            for (line in subLines) {
                if (y > pageHeight - 50) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                    canvas = page.canvas
                    y = 48f
                }
                canvas.drawText(line, 40f, y, bodyPaint)
                y += 17f
            }
        }
        doc.finishPage(page)

        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(outDir, fileName)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        shareFile(context, file, "application/pdf", chooserTitle)
        return file
    }

    fun exportCsvAndShare(
        context: Context,
        fileName: String,
        csvContent: String,
        chooserTitle: String
    ): File {
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(outDir, fileName)
        file.writeText(csvContent, Charsets.UTF_8)
        shareFile(context, file, "text/csv", chooserTitle)
        return file
    }

    private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
