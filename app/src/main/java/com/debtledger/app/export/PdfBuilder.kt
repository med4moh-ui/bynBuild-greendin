package com.debtledger.app.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import java.io.File
import java.io.FileOutputStream

class PdfCell(val text: String, val color: Int = DARK, val bg: Int? = null) {
    companion object {
        const val DARK = 0xFF0F172A.toInt()
    }
}

class PdfBuilder(
    ctx: Context,
    private val shop: String,
    private val logo: Bitmap?,
    private val title: String,
    private val dateText: String,
    private val rtl: Boolean = true,
) {
    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var y = 0f
    private var pageNo = 0
    private val width = 595
    private val height = 842
    private val margin = 32f
    private val gray = 0xFF64748B.toInt()

    /** يفضّل الخط المتغيّر Cairo.ttf، ثم الملفات الثابتة، ثم خط النظام. */
    private fun loadFace(ctx: Context, weight: Int, staticName: String, fallback: Typeface): Typeface {
        runCatching {
            val t = Typeface.Builder(ctx.assets, "fonts/Cairo.ttf").setFontVariationSettings("'wght' $weight").build()
            if (t != null) return t
        }
        return runCatching { Typeface.createFromAsset(ctx.assets, "fonts/$staticName") }.getOrDefault(fallback)
    }

    private val regular: Typeface = loadFace(ctx, 400, "Cairo-Regular.ttf", Typeface.DEFAULT)
    private val bold: Typeface = loadFace(ctx, 700, "Cairo-Bold.ttf", Typeface.DEFAULT_BOLD)

    private fun paint(size: Float, color: Int, isBold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = if (isBold) bold else regular
        textSize = size
        this.color = color
    }

    private val pBody = paint(10f, PdfCell.DARK)
    private val pHead = paint(16f, PdfCell.DARK, true)
    private val pSection = paint(12f, PdfCell.DARK, true)
    private val pSub = paint(11f, gray)
    private val pSmall = paint(9f, gray)
    private val line = Paint().apply { color = 0xFFE2E8F0.toInt(); strokeWidth = 0.8f }
    private val headFill = Paint().apply { color = 0xFFF1F5F9.toInt() }

    /** حافة البداية: يمين الصفحة في RTL ويسارها في LTR. */
    private val startEdge: Float get() = if (rtl) width - margin else margin
    private val endEdge: Float get() = if (rtl) margin else width - margin

    /** يرسم النص مبتدئًا من حافة البداية (محاذاة يمين في RTL ويسار في LTR). */
    private fun drawAtStart(c: Canvas, text: String, edge: Float, baseline: Float, p: TextPaint) {
        c.drawText(text, if (rtl) edge - p.measureText(text) else edge, baseline, p)
    }

    private fun drawHeader(c: Canvas): Float {
        var edge = startEdge
        if (logo != null) {
            val box = if (rtl) RectF(edge - 36f, margin - 8f, edge, margin + 28f) else RectF(edge, margin - 8f, edge + 36f, margin + 28f)
            c.drawBitmap(logo, null, box, null)
            edge += if (rtl) -44f else 44f
        }
        drawAtStart(c, shop, edge, margin + 10f, pHead)
        drawAtStart(c, title, edge, margin + 28f, pSub)
        val dateX = if (rtl) endEdge else endEdge - pSmall.measureText(dateText)
        c.drawText(dateText, dateX, margin + 10f, pSmall)
        c.drawLine(margin, margin + 40f, width - margin, margin + 40f, line)
        return margin + 58f
    }

    private fun closePage() {
        val p = page ?: return
        val c = canvas ?: return
        val label = pageNo.toString()
        c.drawText(label, width / 2f - pSmall.measureText(label) / 2f, height - 16f, pSmall)
        doc.finishPage(p)
        page = null
        canvas = null
    }

    private fun newPage() {
        closePage()
        pageNo++
        val p = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNo).create())
        page = p
        canvas = p.canvas
        y = drawHeader(p.canvas)
    }

    private fun ensure(h: Float) {
        if (page == null || y + h > height - margin - 12f) newPage()
    }

    fun heading(text: String) {
        ensure(34f)
        drawAtStart(canvas!!, text, startEdge, y + 12f, pSection)
        y += 26f
    }

    fun keyValue(label: String, value: String, color: Int = PdfCell.DARK) {
        ensure(20f)
        val c = canvas!!
        drawAtStart(c, label, startEdge, y + 10f, pBody)
        val vp = TextPaint(pBody).apply { this.color = color; typeface = bold }
        val offset = maxOf(170f, pBody.measureText(label) + 24f)
        drawAtStart(c, value, if (rtl) startEdge - offset else startEdge + offset, y + 10f, vp)
        y += 18f
    }

    fun table(headers: List<String>, rows: List<List<PdfCell>>, weights: List<Float>) {
        val avail = width - 2 * margin
        val total = weights.sum()
        val widths = weights.map { it / total * avail }

        fun drawRow(cells: List<PdfCell>, h: Float, header: Boolean) {
            val c = canvas!!
            var cursor = startEdge
            cells.forEachIndexed { i, cell ->
                val w = widths[i]
                val left = if (rtl) cursor - w else cursor
                val right = left + w
                if (header) {
                    c.drawRect(left, y, right, y + h, headFill)
                } else if (cell.bg != null) {
                    c.drawRect(left + 1f, y + 1f, right - 1f, y + h - 1f, Paint().apply { color = cell.bg })
                }
                val p = TextPaint(if (header) pSub else pBody).apply {
                    if (header) typeface = bold else color = cell.color
                }
                val t = TextUtils.ellipsize(cell.text.replace("\n", " "), p, w - 8f, TextUtils.TruncateAt.END).toString()
                c.drawText(t, left + (w - p.measureText(t)) / 2f, y + h / 2f + 3.5f, p)
                cursor = if (rtl) left else right
            }
            c.drawLine(margin, y + h, width - margin, y + h, line)
            y += h
        }

        val headerCells = headers.map { PdfCell(it) }
        ensure(60f)
        drawRow(headerCells, 26f, true)
        rows.forEach { r ->
            if (y + 24f > height - margin - 12f) {
                newPage()
                drawRow(headerCells, 26f, true)
            }
            drawRow(r, 24f, false)
        }
        y += 12f
    }

    fun save(file: File) {
        if (pageNo == 0) newPage()
        closePage()
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
    }
}
