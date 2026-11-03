package com.naxa.core.exports

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/** Paginated PDF writer; the outlet/date provenance footer is repeated on every page. */
object AndroidPdfExportWriter {
    fun create(context: Context, fileName: String, title: String, lines: List<String>, stamp: ExportStamp, language: String = "fr"): Uri {
        require(fileName.endsWith(".pdf", ignoreCase = true)) { "PDF_EXTENSION_REQUIRED" }
        require(!fileName.contains('/') && !fileName.contains('\\')) { "INVALID_EXPORT_FILE_NAME" }
        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
        val footer = stamp.footer(language)
        var pageNumber = 0
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create())
        var y = 82f

        fun drawFooter() {
            paint.textSize = 9f
            paint.isFakeBoldText = false
            page.canvas.drawText(footer.take(105), margin, pageHeight - 26f, paint)
            page.canvas.drawText("${pageNumber}", pageWidth - margin - 15f, pageHeight - 26f, paint)
        }
        fun startNextPage() {
            drawFooter()
            pdf.finishPage(page)
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create())
            y = 48f
        }

        paint.textSize = 20f
        paint.isFakeBoldText = true
        page.canvas.drawText(title.take(70), margin, 52f, paint)
        paint.textSize = 12f
        paint.isFakeBoldText = false
        for (line in lines) {
            if (y > pageHeight - 66f) startNextPage()
            page.canvas.drawText(line.take(100), margin, y, paint)
            y += 19f
        }
        drawFooter()
        pdf.finishPage(page)
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(directory, fileName)
        try {
            FileOutputStream(file).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        return FileProvider.getUriForFile(context, context.packageName + ".kiosko_export", file)
    }
}
