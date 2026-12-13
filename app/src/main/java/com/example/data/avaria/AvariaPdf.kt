package com.example.data.avaria

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

internal object AvariaPdf {
    fun write(report: AvariaReport, output: OutputStream) {
        require(report.finalized)
        val doc = PdfDocument()
        try {
            val width = 595
            val height = 842
            val navy = Color.rgb(21, 42, 65)
            val ink = Color.rgb(31, 49, 64)
            val gray = Color.rgb(230, 235, 242)
            val pale = Color.rgb(245, 248, 252)
            val x = intArrayOf(36, 121, 387, 475, 559)
            val normal = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = ink }
            val bold = TextPaint(normal).apply { typeface = Typeface.DEFAULT_BOLD }
            val white = TextPaint(bold).apply { color = Color.WHITE }
            val title = TextPaint(white).apply { textSize = 22f }
            val fill = Paint()
            fun layout(text: String, paint: TextPaint, available: Int) =
                StaticLayout.Builder.obtain(text, 0, text.length, paint, available)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
            var pageNumber = 0
            var page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, ++pageNumber).create())
            fun block(l: Float, t: Float, r: Float, b: Float, color: Int) {
                fill.color = color
                page.canvas.drawRect(l, t, r, b, fill)
            }
            fun cell(text: StaticLayout, left: Int, top: Int) {
                page.canvas.save()
                page.canvas.translate(left.toFloat(), top.toFloat())
                text.draw(page.canvas)
                page.canvas.restore()
            }
            fun header(): Int {
                block(36f, 32f, 559f, 80f, navy)
                page.canvas.drawText("Avaria CFT", 48f, 63f, title)
                val metadata = buildString {
                    append("Loja: ${report.store}    •    Setor: ${report.sector}")
                    append("\nData da avaria: ${report.day}    •    Controle: ${report.control}")
                    report.replacementLabel?.let { append("\n").append(it) }
                }
                val details = layout(metadata, normal, 520)
                cell(details, 36, 91)
                val y = 101 + details.height
                block(36f, y.toFloat(), 559f, y + 24f, navy)
                listOf("Código", "Descrição", "Validade", "Total").forEachIndexed { i, s ->
                    page.canvas.drawText(s, x[i] + 7f, y + 16f, white)
                }
                return y + 24
            }
            fun finishPage() {
                block(36f, 795f, 559f, 796f, gray)
                page.canvas.drawText("Para conferência • Não efetua baixa no estoque", 36f, 810f, normal)
                page.canvas.drawText("Pág. $pageNumber", 517f, 810f, bold)
                doc.finishPage(page)
            }
            var y = header()
            report.lines().forEachIndexed { row, line ->
                val description = line.name + if (line.manual) " (lançado manualmente)" else ""
                val values = listOf(line.key.code, description, line.key.expiry ?: "Não informada",
                    formatAvariaAmount(line.total, line.key.unit))
                val cells = values.mapIndexed { i, value ->
                    layout(value, if (i == 3) bold else normal, x[i + 1] - x[i] - 14)
                }
                val rowHeight = cells.maxOf { it.height }.coerceAtLeast(13) + 14
                if (y + rowHeight > 777) {
                    finishPage()
                    page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, ++pageNumber).create())
                    y = header()
                }
                if (row % 2 == 0) block(36f, y.toFloat(), 559f, (y + rowHeight).toFloat(), pale)
                cells.forEachIndexed { i, value -> cell(value, x[i] + 7, y + 7) }
                y += rowHeight
                block(36f, (y - 1).toFloat(), 559f, y.toFloat(), gray)
            }
            finishPage()
            doc.writeTo(output)
        } finally {
            doc.close()
        }
    }
}
