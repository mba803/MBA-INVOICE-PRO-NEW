package com.example.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.local.EntityMappers
import com.example.data.model.*
import com.example.util.Formatters
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

object PdfPrintEngine {

    private fun mmToPt(mm: Float): Float = mm * 72f / 25.4f

    /**
     * Draws a single invoice/estimate/purchase bill onto a Canvas sized in PostScript points (72 dpi).
     * Works identically for A4 Full (595x842), A4 Half (595x421), and A5 Portrait (420x595 = 148mm x 210mm).
     * Automatically paginates items if there are many rows so nothing overflows or clips.
     */
    fun renderTransactionToPdf(
        context: Context,
        tx: BusinessTransaction,
        settings: BusinessSettings,
        template: InvoiceTemplateConfig,
        partyCurrentBalance: Double
    ): File {
        val pageW = template.paperSize.widthPt
        val pageH = template.paperSize.heightPt
        val pdf = PdfDocument()

        val items = tx.items
        val margin = mmToPt(template.marginMm).coerceIn(12f, 48f)
        val contentH = pageH - margin * 2
        val headerEst = (110f * template.headerHeightScale).coerceIn(75f, 160f)
        val footerEst = 115f
        val rowH = ((template.tableTextSizeSp * 1.45f) + template.rowSpacingDp * 1.5f).coerceIn(13f, 28f)
        val availableForRows = (contentH - headerEst - footerEst).coerceAtLeast(rowH * 3)
        val rowsPerPage = (availableForRows / rowH).toInt().coerceAtLeast(5)
        val chunks = if (items.isEmpty()) listOf(emptyList()) else items.chunked(rowsPerPage)

        chunks.forEachIndexed { pageIdx, pageItems ->
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx + 1).create()
            val page = pdf.startPage(pageInfo)
            drawTransactionPage(
                canvas = page.canvas,
                pageW = pageW.toFloat(),
                pageH = pageH.toFloat(),
                tx = tx,
                settings = settings,
                template = template,
                partyCurrentBalance = partyCurrentBalance,
                pageItems = pageItems,
                startSerial = pageIdx * rowsPerPage + 1,
                isFirstPage = pageIdx == 0,
                isLastPage = pageIdx == chunks.lastIndex,
                pageNum = pageIdx + 1,
                totalPages = chunks.size
            )
            pdf.finishPage(page)
        }

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "${tx.docNumber.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    fun renderTransactionToBitmap(
        tx: BusinessTransaction,
        settings: BusinessSettings,
        template: InvoiceTemplateConfig,
        partyCurrentBalance: Double,
        scale: Float = 2.5f
    ): Bitmap {
        val pageW = (template.paperSize.widthPt * scale).roundToInt()
        val pageH = (template.paperSize.heightPt * scale).roundToInt()
        val bmp = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)
        drawTransactionPage(
            canvas = canvas,
            pageW = template.paperSize.widthPt.toFloat(),
            pageH = template.paperSize.heightPt.toFloat(),
            tx = tx,
            settings = settings,
            template = template,
            partyCurrentBalance = partyCurrentBalance,
            pageItems = tx.items,
            startSerial = 1,
            isFirstPage = true,
            isLastPage = true,
            pageNum = 1,
            totalPages = 1
        )
        return bmp
    }

    private fun drawTransactionPage(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        tx: BusinessTransaction,
        settings: BusinessSettings,
        template: InvoiceTemplateConfig,
        partyCurrentBalance: Double,
        pageItems: List<LineItem>,
        startSerial: Int,
        isFirstPage: Boolean,
        isLastPage: Boolean,
        pageNum: Int,
        totalPages: Int
    ) {
        canvas.drawColor(Color.WHITE)
        val margin = mmToPt(template.marginMm).coerceIn(12f, 48f)
        val rightEdge = pageW - margin
        val contentW = rightEdge - margin
        val accentColor = template.accentColorHex.toInt()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = template.headerTextSizeSp
            typeface = Typeface.create(Typeface.DEFAULT, if (template.boldHeader) Typeface.BOLD else Typeface.NORMAL)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = template.baseTextSizeSp
            typeface = Typeface.DEFAULT
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = template.baseTextSizeSp
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tablePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = template.tableTextSizeSp
        }
        val tableBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = template.tableTextSizeSp
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = (template.baseTextSizeSp - 1f).coerceAtLeast(7.5f)
            typeface = Typeface.create(Typeface.DEFAULT, if (template.italicNotes) Typeface.ITALIC else Typeface.NORMAL)
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(60, 60, 60)
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }
        val accentFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
        }

        var y = margin + titlePaint.textSize

        if (isFirstPage) {
            // Business Header
            val bizLine = buildString {
                append(settings.businessName.ifBlank { "MBA TRADER" })
                if (settings.ownerName.isNotBlank()) append(" • ${settings.ownerName}")
                if (settings.businessPhone.isNotBlank()) append(" • ${settings.businessPhone}")
            }
            titlePaint.textAlign = when (template.headerAlign) {
                "LEFT" -> Paint.Align.LEFT
                "RIGHT" -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            val headerX = when (template.headerAlign) {
                "LEFT" -> margin
                "RIGHT" -> rightEdge
                else -> pageW / 2f
            }
            canvas.drawText(bizLine, headerX, y, titlePaint)
            y += 6f

            if (template.showLogo) {
                val badgeW = 48f
                val badgeH = 14f
                val bx = when (template.headerAlign) {
                    "LEFT" -> margin
                    "RIGHT" -> rightEdge - badgeW
                    else -> (pageW - badgeW) / 2f
                }
                canvas.drawRoundRect(bx, y, bx + badgeW, y + badgeH, 3f, 3f, accentFill)
                val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 8.5f
                    typeface = Typeface.DEFAULT_BOLD
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("M B A", bx + badgeW / 2f, y + 10.5f, badgeText)
                y += badgeH + 8f
            } else {
                y += 4f
            }

            // Party & Doc Meta row
            val docLabel = when (tx.docType) {
                DocType.INVOICE -> "INVOICE"
                DocType.PURCHASE -> "PURCHASE BILL"
                DocType.ESTIMATE -> "ESTIMATE"
            }
            val partyLabel = if (tx.docType == DocType.PURCHASE) "Vendor Name & Address" else "Shop Name & Address"
            boldPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(partyLabel, margin, y, boldPaint)
            boldPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("$docLabel  ${tx.docNumber}", rightEdge, y, boldPaint)
            y += bodyPaint.textSize + 2f

            bodyPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(tx.partyName.ifBlank { "Walk-in Client" }, margin, y, bodyPaint)
            bodyPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(Formatters.date(tx.dateMillis, settings.dateFormatPattern), rightEdge, y, bodyPaint)
            y += bodyPaint.textSize + 2f

            if (tx.partyAddress.isNotBlank() || tx.partyPhone.isNotBlank()) {
                bodyPaint.textAlign = Paint.Align.LEFT
                canvas.drawText(listOf(tx.partyAddress, tx.partyPhone).filter { it.isNotBlank() }.joinToString(" • "), margin, y, bodyPaint)
            }
            bodyPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Due: ${Formatters.date(tx.dueDateMillis, settings.dateFormatPattern)}", rightEdge, y, bodyPaint)
            y += 10f
        } else {
            boldPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("${tx.docNumber} (Continued)", margin, y, boldPaint)
            boldPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Page $pageNum / $totalPages", rightEdge, y, boldPaint)
            y += 10f
        }

        // Table columns
        val colSrW = contentW * 0.08f
        val colProdW = contentW * 0.46f * template.tableScale.coerceIn(0.85f, 1.05f)
        val colQtyW = contentW * 0.12f
        val colRateW = contentW * 0.16f
        val colAmtW = contentW - (colSrW + colProdW + colQtyW + colRateW)

        val x0 = margin
        val x1 = x0 + colSrW
        val x2 = x1 + colProdW
        val x3 = x2 + colQtyW
        val x4 = x3 + colRateW
        val x5 = rightEdge

        val rowH = ((template.tableTextSizeSp * 1.45f) + template.rowSpacingDp * 1.5f).coerceIn(13f, 28f)

        // Table Header
        val headerBg = Paint().apply { color = Color.rgb(236, 245, 240); style = Paint.Style.FILL }
        canvas.drawRect(x0, y, x5, y + rowH, headerBg)
        if (template.showBorders) canvas.drawRect(x0, y, x5, y + rowH, linePaint)

        val textYOffset = (rowH + tableBoldPaint.textSize) / 2f - 2f
        tableBoldPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("Sr", x0 + 3f, y + textYOffset, tableBoldPaint)
        canvas.drawText("Product", x1 + 4f, y + textYOffset, tableBoldPaint)
        tableBoldPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Qty", x3 - 4f, y + textYOffset, tableBoldPaint)
        canvas.drawText("Rate", x4 - 4f, y + textYOffset, tableBoldPaint)
        canvas.drawText("Amount", x5 - 4f, y + textYOffset, tableBoldPaint)
        y += rowH

        // Table Rows
        pageItems.forEachIndexed { idx, item ->
            if (template.showBorders) {
                canvas.drawRect(x0, y, x5, y + rowH, linePaint)
                canvas.drawLine(x1, y, x1, y + rowH, linePaint)
                canvas.drawLine(x2, y, x2, y + rowH, linePaint)
                canvas.drawLine(x3, y, x3, y + rowH, linePaint)
                canvas.drawLine(x4, y, x4, y + rowH, linePaint)
            } else {
                canvas.drawLine(x0, y + rowH, x5, y + rowH, Paint(linePaint).apply { color = Color.LTGRAY })
            }
            val ty = y + textYOffset
            tablePaint.textAlign = Paint.Align.LEFT
            canvas.drawText("${startSerial + idx}", x0 + 3f, ty, tablePaint)
            val label = if (item.variantLabel.isNotBlank()) "${item.productName} (${item.variantLabel})" else item.productName
            val maxChars = ((colProdW / (template.tableTextSizeSp * 0.55f)).toInt()).coerceAtLeast(14)
            val clipped = if (label.length > maxChars) label.take(maxChars - 1) + "…" else label
            canvas.drawText(clipped, x1 + 4f, ty, tablePaint)
            tablePaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(Formatters.qty(item.qty), x3 - 4f, ty, tablePaint)
            canvas.drawText(Formatters.moneyPlain(item.rate), x4 - 4f, ty, tablePaint)
            canvas.drawText(Formatters.moneyPlain(item.lineTotal), x5 - 4f, ty, tablePaint)
            y += rowH
        }

        y += 10f

        if (isLastPage) {
            val leftColW = contentW * 0.52f
            val totalsLeft = margin + leftColW + 10f
            var ly = y
            var ry = y

            if (template.showNotes && (tx.headNote.isNotBlank() || tx.footNote.isNotBlank() || settings.defaultInvoiceNotes.isNotBlank())) {
                boldPaint.textAlign = Paint.Align.LEFT
                canvas.drawText("Notes:", margin, ly, boldPaint)
                ly += bodyPaint.textSize + 2f
                notePaint.textAlign = Paint.Align.LEFT
                val noteTxt = listOf(tx.headNote, tx.footNote.ifBlank { settings.defaultInvoiceNotes })
                    .filter { it.isNotBlank() }
                    .joinToString(" | ")
                canvas.drawText(noteTxt.take(65), margin, ly, notePaint)
                ly += notePaint.textSize + 6f
            }

            if (template.showPreviousBalance && tx.docType != DocType.ESTIMATE) {
                val outPaint = Paint(boldPaint).apply {
                    color = accentColor
                    isUnderlineText = template.underlineTotal
                    textAlign = Paint.Align.LEFT
                }
                canvas.drawText(
                    "Total Outstanding as on ${Formatters.date(System.currentTimeMillis(), settings.dateFormatPattern)}: ${Formatters.money(partyCurrentBalance, settings.currencySymbol)}",
                    margin,
                    ly + 8f,
                    outPaint
                )
            }

            // Right Totals Table
            val totPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = template.totalsTextSizeSp
                typeface = Typeface.DEFAULT_BOLD
            }
            fun drawTotRow(label: String, value: String, highlight: Boolean = false) {
                if (highlight) {
                    canvas.drawRect(totalsLeft, ry - totPaint.textSize, rightEdge, ry + 4f, Paint().apply {
                        color = Color.rgb(232, 245, 236)
                        style = Paint.Style.FILL
                    })
                }
                totPaint.textAlign = Paint.Align.LEFT
                canvas.drawText(label, totalsLeft + 4f, ry, totPaint)
                totPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(value, rightEdge - 4f, ry, totPaint)
                canvas.drawLine(totalsLeft, ry + 4f, rightEdge, ry + 4f, linePaint)
                ry += totPaint.textSize + 6f
            }

            drawTotRow("Subtotal", Formatters.money(tx.subtotal, settings.currencySymbol))
            if (tx.discountAmount > 0) drawTotRow("Discount", "-${Formatters.money(tx.discountAmount, settings.currencySymbol)}")
            if (tx.taxAmount > 0) drawTotRow("Tax", Formatters.money(tx.taxAmount, settings.currencySymbol))
            if (tx.shippingCharge > 0) drawTotRow("Shipping", Formatters.money(tx.shippingCharge, settings.currencySymbol))
            drawTotRow("Grand Total", Formatters.money(tx.grandTotal, settings.currencySymbol), highlight = true)
            if (tx.includePreviousBalance && tx.docType != DocType.ESTIMATE) {
                drawTotRow("Prev. Balance", Formatters.money(tx.previousBalance, settings.currencySymbol))
                drawTotRow("Net Payable", Formatters.money(tx.netPayable, settings.currencySymbol))
            }
            if (tx.paidAmount > 0) {
                drawTotRow("Paid", Formatters.money(tx.paidAmount, settings.currencySymbol))
            }
            drawTotRow("Balance", Formatters.money(tx.remainingBalance, settings.currencySymbol), highlight = true)
        }

        // Page footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 7.5f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "MBA INVOICE PRO • Page $pageNum of $totalPages",
            pageW / 2f,
            pageH - (margin * 0.45f),
            footerPaint
        )
    }

    /**
     * Bulk combined A4 PDF containing multiple invoices cleanly arranged on A4 Portrait pages.
     */
    fun renderBulkInvoicesPdf(
        context: Context,
        invoices: List<BusinessTransaction>,
        settings: BusinessSettings,
        partyBalances: Map<String, Double>,
        titleLabel: String
    ): File {
        val pageW = TemplatePaperSize.A4_FULL.widthPt
        val pageH = TemplatePaperSize.A4_FULL.heightPt
        val pdf = PdfDocument()
        val template = EntityMappers.defaultTemplates().first()

        if (invoices.isEmpty()) {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f; color = Color.BLACK }
            page.canvas.drawText("No invoices in selected period: $titleLabel", 40f, 60f, p)
            pdf.finishPage(page)
        } else {
            invoices.forEachIndexed { idx, tx ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
                drawTransactionPage(
                    canvas = page.canvas,
                    pageW = pageW.toFloat(),
                    pageH = pageH.toFloat(),
                    tx = tx,
                    settings = settings,
                    template = template,
                    partyCurrentBalance = partyBalances[tx.partyId] ?: tx.remainingBalance,
                    pageItems = tx.items,
                    startSerial = 1,
                    isFirstPage = true,
                    isLastPage = true,
                    pageNum = idx + 1,
                    totalPages = invoices.size
                )
                pdf.finishPage(page)
            }
        }

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "Bulk_Invoices_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    /**
     * Summary & Combined Bill A4 PDF / PNG Image (preserving highlight colors, excluding hidden rows).
     */
    fun renderSummaryPdf(
        context: Context,
        title: String,
        periodLabel: String,
        rows: List<SummaryRow>,
        settings: BusinessSettings
    ): File {
        val pageW = TemplatePaperSize.A4_FULL.widthPt
        val pageH = TemplatePaperSize.A4_FULL.heightPt
        val pdf = PdfDocument()
        val rowsPerPage = 32
        val chunks = if (rows.isEmpty()) listOf(emptyList()) else rows.chunked(rowsPerPage)

        chunks.forEachIndexed { pageIdx, chunk ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx + 1).create())
            drawSummaryPage(page.canvas, pageW.toFloat(), pageH.toFloat(), title, periodLabel, chunk, rows, settings, pageIdx + 1, chunks.size)
            pdf.finishPage(page)
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "Summary_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    fun renderSummaryBitmap(
        title: String,
        periodLabel: String,
        rows: List<SummaryRow>,
        settings: BusinessSettings
    ): Bitmap {
        val scale = 2.0f
        val rowCount = rows.size.coerceAtLeast(1)
        val logicalH = (160f + rowCount * 22f + 60f).coerceAtLeast(450f)
        val w = (595f * scale).roundToInt()
        val h = (logicalH * scale).roundToInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        drawSummaryPage(canvas, 595f, logicalH, title, periodLabel, rows, rows, settings, 1, 1)
        return bmp
    }

    private fun drawSummaryPage(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        title: String,
        periodLabel: String,
        chunk: List<SummaryRow>,
        allRows: List<SummaryRow>,
        settings: BusinessSettings,
        pageNum: Int,
        totalPages: Int
    ) {
        canvas.drawColor(Color.WHITE)
        val margin = 28f
        val right = pageW - margin
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 10f }
        val headBg = Paint().apply { color = Color.rgb(15, 107, 58); style = Paint.Style.FILL }
        val headTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 10f; typeface = Typeface.DEFAULT_BOLD }
        val cellTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 9.5f }
        val borderP = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.7f; style = Paint.Style.STROKE }

        var y = margin + 12f
        canvas.drawText("${settings.businessName} — $title", margin, y, titleP)
        y += 15f
        canvas.drawText("Period: $periodLabel  |  Items: ${allRows.size}", margin, y, subP)
        y += 12f

        val rowH = 22f
        canvas.drawRect(margin, y, right, y + rowH, headBg)
        headTxt.textAlign = Paint.Align.LEFT
        canvas.drawText("Product Name", margin + 6f, y + 14.5f, headTxt)
        headTxt.textAlign = Paint.Align.RIGHT
        canvas.drawText("Qty", right - 165f, y + 14.5f, headTxt)
        canvas.drawText("P. Rate", right - 85f, y + 14.5f, headTxt)
        canvas.drawText("Amount", right - 6f, y + 14.5f, headTxt)
        y += rowH

        chunk.forEach { row ->
            row.highlightColorArgb?.let { argb ->
                canvas.drawRect(margin, y, right, y + rowH, Paint().apply { color = argb.toInt(); style = Paint.Style.FILL })
            }
            canvas.drawRect(margin, y, right, y + rowH, borderP)
            cellTxt.textAlign = Paint.Align.LEFT
            val label = if (row.variantLabel.isNotBlank()) "${row.productName} (${row.variantLabel})" else row.productName
            canvas.drawText(label.take(44), margin + 6f, y + 14.5f, cellTxt)
            cellTxt.textAlign = Paint.Align.RIGHT
            canvas.drawText(Formatters.qty(row.combinedQty), right - 165f, y + 14.5f, cellTxt)
            canvas.drawText(Formatters.moneyPlain(row.purchaseRate), right - 85f, y + 14.5f, cellTxt)
            canvas.drawText(Formatters.moneyPlain(row.totalPurchaseAmount), right - 6f, y + 14.5f, cellTxt)
            y += rowH
        }

        if (pageNum == totalPages) {
            y += 14f
            val totalQty = allRows.sumOf { it.combinedQty }
            val totalAmt = allRows.sumOf { it.totalPurchaseAmount }
            titleP.textSize = 11f
            canvas.drawText("Total Qty: ${Formatters.qty(totalQty)}   |   Total Value: ${Formatters.money(totalAmt, settings.currencySymbol)}", margin, y, titleP)
        }
    }

    /**
     * Generic Ledger or Report Table PDF & Bitmap exporter.
     */
    fun renderTableReportPdf(
        context: Context,
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>,
        settings: BusinessSettings
    ): File {
        val pageW = TemplatePaperSize.A4_FULL.widthPt
        val pageH = TemplatePaperSize.A4_FULL.heightPt
        val pdf = PdfDocument()
        val rowsPerPage = 32
        val chunks = if (rows.isEmpty()) listOf(emptyList()) else rows.chunked(rowsPerPage)

        chunks.forEachIndexed { idx, chunk ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
            drawTablePage(page.canvas, pageW.toFloat(), title, subtitle, headers, chunk, settings, idx + 1, chunks.size)
            pdf.finishPage(page)
        }

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "Report_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    fun renderTableReportBitmap(
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>,
        settings: BusinessSettings
    ): Bitmap {
        val scale = 2.0f
        val logicalH = (140f + rows.size.coerceAtLeast(1) * 20f).coerceAtLeast(400f)
        val bmp = Bitmap.createBitmap((595f * scale).roundToInt(), (logicalH * scale).roundToInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        drawTablePage(canvas, 595f, title, subtitle, headers, rows, settings, 1, 1)
        return bmp
    }

    private fun drawTablePage(
        canvas: Canvas,
        pageW: Float,
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>,
        settings: BusinessSettings,
        pageNum: Int,
        totalPages: Int
    ) {
        canvas.drawColor(Color.WHITE)
        val margin = 24f
        val contentW = pageW - margin * 2
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 14f; typeface = Typeface.DEFAULT_BOLD }
        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 9.5f }
        val headBg = Paint().apply { color = Color.rgb(15, 107, 58); style = Paint.Style.FILL }
        val headTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 9f; typeface = Typeface.DEFAULT_BOLD }
        val cellTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 8.5f }
        val lineP = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.6f; style = Paint.Style.STROKE }

        var y = margin + 12f
        canvas.drawText("${settings.businessName} — $title", margin, y, titleP)
        y += 14f
        canvas.drawText("$subtitle   (Page $pageNum/$totalPages)", margin, y, subP)
        y += 10f

        val cols = headers.size.coerceAtLeast(1)
        val colW = contentW / cols
        val rowH = 19f

        canvas.drawRect(margin, y, pageW - margin, y + rowH, headBg)
        headers.forEachIndexed { c, h ->
            canvas.drawText(h.take(16), margin + c * colW + 4f, y + 13f, headTxt)
        }
        y += rowH

        rows.forEach { row ->
            canvas.drawRect(margin, y, pageW - margin, y + rowH, lineP)
            row.take(cols).forEachIndexed { c, cell ->
                canvas.drawText(cell.take(20), margin + c * colW + 4f, y + 13f, cellTxt)
            }
            y += rowH
        }
    }

    fun saveBitmapToCachePng(context: Context, bmp: Bitmap, fileNamePrefix: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "${fileNamePrefix}_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    fun saveImageToDownloads(context: Context, bmp: Bitmap, displayName: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$displayName.png")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MBAInvoicePro")
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return uri
    }

    fun savePdfToDownloads(context: Context, sourcePdf: File, displayName: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", sourcePdf)
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$displayName.pdf")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/MBAInvoicePro")
        }
        val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values) ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            sourcePdf.inputStream().use { input -> input.copyTo(out) }
        }
        return uri
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    /**
     * Native Android PrintManager integration with exact ISO_A5 (148mm x 210mm) Portrait or ISO_A4 attributes.
     */
    fun printPdfFile(
        context: Context,
        pdfFile: File,
        jobName: String,
        paperSize: TemplatePaperSize = TemplatePaperSize.A4_FULL
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val mediaSize = when (paperSize) {
            TemplatePaperSize.A5_PORTRAIT -> PrintAttributes.MediaSize.ISO_A5.asPortrait()
            TemplatePaperSize.A4_HALF -> PrintAttributes.MediaSize.ISO_A4.asPortrait()
            TemplatePaperSize.A4_FULL -> PrintAttributes.MediaSize.ISO_A4.asPortrait()
        }
        val attributes = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()

        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                try {
                    pdfFile.inputStream().use { input ->
                        FileOutputStream(destination?.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.localizedMessage)
                }
            }
        }
        printManager.print(jobName, adapter, attributes)
    }
}
