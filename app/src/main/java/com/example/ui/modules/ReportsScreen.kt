package com.example.ui.modules

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.accounting.AccountingEngine
import com.example.data.model.*
import com.example.export.CsvExportEngine
import com.example.export.PdfPrintEngine
import com.example.ui.components.CompactSearchField
import com.example.ui.components.CompactTopBar
import com.example.ui.components.DateFilterDropdownRow
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters

enum class ReportType(val number: Int, val label: String) {
    PRODUCT_SALES(1, "1. Product Sales"),
    TOP_SELLING_PRODUCTS(2, "2. Top Selling Products"),
    TOP_50_CUSTOMERS_VALUE(3, "3. Top 50 Cust (Value)"),
    TOP_50_CUSTOMERS_QTY(4, "4. Top 50 Cust (Qty)"),
    HIGH_VALUE_INVOICES(5, "5. High-Value Invoices"),
    DAILY_SALES(6, "6. Daily Sales"),
    MONTHLY_SALES(7, "7. Monthly Sales"),
    YEARLY_SALES(8, "8. Yearly Sales"),
    DAILY_PURCHASE(9, "9. Daily Purchase"),
    MONTHLY_PURCHASE(10, "10. Monthly Purchase"),
    PROFIT_AND_LOSS(11, "11. Profit & Loss"),
    EXPENSE_REPORT(12, "12. Expense Report"),
    STOCK_REPORT(13, "13. Stock Report"),
    LOW_STOCK_REPORT(14, "14. Low Stock Report"),
    CUSTOMER_OUTSTANDING(15, "15. Customer Outstanding"),
    VENDOR_OUTSTANDING(16, "16. Vendor Outstanding"),
    PAYMENT_REPORT(17, "17. Payment Report"),
    WORKER_ACTIVITY(18, "18. Worker Activity")
}

private data class ComputedReport(
    val headers: List<String>,
    val rows: List<List<String>>,
    val summaryText: String
)

@Composable
fun ReportsScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val dateFilter by vm.dateFilter.collectAsStateWithLifecycle()
    val transactions by vm.transactions.collectAsStateWithLifecycle()
    val products by vm.products.collectAsStateWithLifecycle()
    val parties by vm.parties.collectAsStateWithLifecycle()
    val payments by vm.payments.collectAsStateWithLifecycle()
    val returns by vm.returns.collectAsStateWithLifecycle()
    val expenses by vm.expenses.collectAsStateWithLifecycle()
    val activityLogs by vm.activityLogs.collectAsStateWithLifecycle()

    var selectedReport by remember { mutableStateOf(ReportType.PRODUCT_SALES) }
    var search by remember { mutableStateOf("") }
    var sortAsc by remember { mutableStateOf(false) }

    val (startMs, endMs) = remember(dateFilter) { AccountingEngine.resolveDateRange(dateFilter) }

    val reportData = remember(
        selectedReport, transactions, products, parties, payments, returns, expenses, activityLogs, startMs, endMs, settings.currencySymbol, settings.dateFormatPattern
    ) {
        buildReportData(
            type = selectedReport,
            txs = transactions,
            products = products,
            parties = parties,
            payments = payments,
            returns = returns,
            expenses = expenses,
            logs = activityLogs,
            startMs = startMs,
            endMs = endMs,
            cur = settings.currencySymbol,
            dateFmt = settings.dateFormatPattern
        )
    }

    val filteredRows = remember(reportData, search, sortAsc) {
        val q = search.trim().lowercase()
        val matching = if (q.isEmpty()) reportData.rows else reportData.rows.filter { r ->
            r.any { it.lowercase().contains(q) }
        }
        if (sortAsc) matching.reversed() else matching
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CompactTopBar(
                title = "Business Reports (18)",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { sortAsc = !sortAsc }) {
                        Icon(Icons.Default.SwapVert, contentDescription = "Reverse Sort")
                    }
                    IconButton(onClick = {
                        val bmp = PdfPrintEngine.renderTableReportBitmap(selectedReport.label, reportData.summaryText, reportData.headers, filteredRows, settings)
                        val f = PdfPrintEngine.saveBitmapToCachePng(context, bmp, "Report_${selectedReport.number}")
                        PdfPrintEngine.shareFile(context, f, "image/png", "Share Report Image")
                    }) { Icon(Icons.Default.Image, contentDescription = "Share Report Image") }
                    IconButton(onClick = {
                        val csv = CsvExportEngine.exportTableCsv(context, "Report_${selectedReport.number}", reportData.headers, filteredRows)
                        PdfPrintEngine.shareFile(context, csv, "text/csv", "Export CSV")
                    }) { Icon(Icons.Default.TableChart, contentDescription = "Export CSV") }
                    IconButton(onClick = {
                        val pdf = PdfPrintEngine.renderTableReportPdf(context, selectedReport.label, reportData.summaryText, reportData.headers, filteredRows, settings)
                        PdfPrintEngine.shareFile(context, pdf, "application/pdf", "Share Report PDF")
                    }) { Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF") }
                    IconButton(onClick = {
                        val pdf = PdfPrintEngine.renderTableReportPdf(context, selectedReport.label, reportData.summaryText, reportData.headers, filteredRows, settings)
                        PdfPrintEngine.printPdfFile(context, pdf, selectedReport.label, TemplatePaperSize.A4_FULL)
                    }) { Icon(Icons.Default.Print, contentDescription = "Print Report") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Horizontal selector for all 18 reports
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReportType.entries.forEach { rt ->
                    FilterChip(
                        selected = selectedReport == rt,
                        onClick = { selectedReport = rt },
                        label = { Text(rt.label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                        modifier = Modifier.testTag("report_chip_${rt.number}")
                    )
                }
            }

            DateFilterDropdownRow(context = context, filter = dateFilter, onFilterChange = { vm.updateDateFilter(it) })
            CompactSearchField(value = search, onValueChange = { search = it }, placeholder = "Filter report rows...")

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(selectedReport.label, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    Text(reportData.summaryText, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }

            // Table Header
            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp)) {
                    reportData.headers.forEachIndexed { idx, h ->
                        Text(
                            h,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(if (idx == 0) 1.4f else 1f)
                        )
                    }
                }
            }

            if (filteredRows.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("No data available for ${selectedReport.label} in this range.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(filteredRows) { row ->
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                row.forEachIndexed { idx, cell ->
                                    Text(
                                        cell,
                                        fontSize = 10.5.sp,
                                        fontWeight = if (idx == 0 || idx == row.lastIndex) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(if (idx == 0) 1.4f else 1f).padding(end = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildReportData(
    type: ReportType,
    txs: List<BusinessTransaction>,
    products: List<Product>,
    parties: List<Party>,
    payments: List<PaymentRecord>,
    returns: List<ReturnRecord>,
    expenses: List<ExpenseRecord>,
    logs: List<ActivityLog>,
    startMs: Long,
    endMs: Long,
    cur: String,
    dateFmt: String
): ComputedReport {
    val invoices = txs.filter { it.docType == DocType.INVOICE && it.dateMillis in startMs..endMs }
    val purchases = txs.filter { it.docType == DocType.PURCHASE && it.dateMillis in startMs..endMs }

    return when (type) {
        ReportType.PRODUCT_SALES, ReportType.TOP_SELLING_PRODUCTS -> {
            val map = linkedMapOf<String, Triple<String, Double, Double>>()
            invoices.forEach { tx ->
                tx.items.forEach { it ->
                    val k = it.productName + if (it.variantLabel.isNotBlank()) " (${it.variantLabel})" else ""
                    val old = map[k] ?: Triple(k, 0.0, 0.0)
                    map[k] = Triple(k, old.second + it.qty, old.third + it.lineTotal)
                }
            }
            val list = map.values.sortedByDescending { if (type == ReportType.TOP_SELLING_PRODUCTS) it.second else it.third }
            ComputedReport(
                headers = listOf("Product", "Qty Sold", "Revenue"),
                rows = list.map { listOf(it.first, Formatters.qty(it.second), Formatters.money(it.third, cur)) },
                summaryText = "Total: ${Formatters.money(list.sumOf { it.third }, cur)}"
            )
        }
        ReportType.TOP_50_CUSTOMERS_VALUE -> {
            val map = invoices.groupBy { it.partyName.ifBlank { "Walk-in" } }
                .map { (name, list) -> Triple(name, list.size, list.sumOf { it.grandTotal }) }
                .sortedByDescending { it.third }.take(50)
            ComputedReport(
                headers = listOf("Customer", "Bills", "Total Value"),
                rows = map.map { listOf(it.first, it.second.toString(), Formatters.money(it.third, cur)) },
                summaryText = "Top ${map.size} Customers"
            )
        }
        ReportType.TOP_50_CUSTOMERS_QTY -> {
            val map = invoices.groupBy { it.partyName.ifBlank { "Walk-in" } }
                .map { (name, list) ->
                    val q = list.sumOf { t -> t.items.sumOf { it.qty } }
                    Triple(name, q, list.sumOf { it.grandTotal })
                }.sortedByDescending { it.second }.take(50)
            ComputedReport(
                headers = listOf("Customer", "Total Qty", "Sales"),
                rows = map.map { listOf(it.first, Formatters.qty(it.second), Formatters.money(it.third, cur)) },
                summaryText = "Top ${map.size} by Qty"
            )
        }
        ReportType.HIGH_VALUE_INVOICES -> {
            val sorted = invoices.sortedByDescending { it.grandTotal }
            ComputedReport(
                headers = listOf("Invoice", "Customer", "Date", "Amount"),
                rows = sorted.map { listOf(it.docNumber, it.partyName, Formatters.date(it.dateMillis, dateFmt), Formatters.money(it.grandTotal, cur)) },
                summaryText = "${sorted.size} Invoices"
            )
        }
        ReportType.DAILY_SALES -> {
            val grouped = invoices.groupBy { Formatters.dayKey(it.dateMillis) }.toSortedMap(compareByDescending { it })
            ComputedReport(
                headers = listOf("Day", "Invoices", "Total Sales"),
                rows = grouped.map { (day, list) -> listOf(day, list.size.toString(), Formatters.money(list.sumOf { it.grandTotal }, cur)) },
                summaryText = Formatters.money(invoices.sumOf { it.grandTotal }, cur)
            )
        }
        ReportType.MONTHLY_SALES -> {
            val grouped = invoices.groupBy { Formatters.monthYear(it.dateMillis) }
            ComputedReport(
                headers = listOf("Month", "Invoices", "Total Sales"),
                rows = grouped.map { (m, list) -> listOf(m, list.size.toString(), Formatters.money(list.sumOf { it.grandTotal }, cur)) },
                summaryText = Formatters.money(invoices.sumOf { it.grandTotal }, cur)
            )
        }
        ReportType.YEARLY_SALES -> {
            val grouped = invoices.groupBy {
                val c = java.util.Calendar.getInstance().apply { timeInMillis = it.dateMillis }
                c.get(java.util.Calendar.YEAR).toString()
            }.toSortedMap(compareByDescending { it })
            ComputedReport(
                headers = listOf("Year", "Invoices", "Total Sales"),
                rows = grouped.map { (y, list) -> listOf(y, list.size.toString(), Formatters.money(list.sumOf { it.grandTotal }, cur)) },
                summaryText = Formatters.money(invoices.sumOf { it.grandTotal }, cur)
            )
        }
        ReportType.DAILY_PURCHASE -> {
            val grouped = purchases.groupBy { Formatters.dayKey(it.dateMillis) }.toSortedMap(compareByDescending { it })
            ComputedReport(
                headers = listOf("Day", "Bills", "Purchases"),
                rows = grouped.map { (d, list) -> listOf(d, list.size.toString(), Formatters.money(list.sumOf { it.grandTotal }, cur)) },
                summaryText = Formatters.money(purchases.sumOf { it.grandTotal }, cur)
            )
        }
        ReportType.MONTHLY_PURCHASE -> {
            val grouped = purchases.groupBy { Formatters.monthYear(it.dateMillis) }
            ComputedReport(
                headers = listOf("Month", "Bills", "Purchases"),
                rows = grouped.map { (m, list) -> listOf(m, list.size.toString(), Formatters.money(list.sumOf { it.grandTotal }, cur)) },
                summaryText = Formatters.money(purchases.sumOf { it.grandTotal }, cur)
            )
        }
        ReportType.PROFIT_AND_LOSS -> {
            val pl = AccountingEngine.calculateProfitAndLoss(txs, returns, expenses, products, startMs, endMs)
            ComputedReport(
                headers = listOf("Line Item", "Amount"),
                rows = listOf(
                    listOf("Gross Sales", Formatters.money(pl.grossSales, cur)),
                    listOf("Less: Sale Discounts", "-${Formatters.money(pl.saleDiscounts, cur)}"),
                    listOf("Less: Sale Returns", "-${Formatters.money(pl.saleReturns, cur)}"),
                    listOf("Net Sales", Formatters.money(pl.netSales, cur)),
                    listOf("Cost of Goods Sold (Net)", Formatters.money(pl.netCogs, cur)),
                    listOf("Gross Profit", Formatters.money(pl.grossProfit, cur)),
                    listOf("Less: Operating Expenses", "-${Formatters.money(pl.totalExpenses, cur)}"),
                    listOf("NET PROFIT / (LOSS)", Formatters.money(pl.netProfit, cur))
                ),
                summaryText = "Net Profit: ${Formatters.money(pl.netProfit, cur)}"
            )
        }
        ReportType.EXPENSE_REPORT -> {
            val exps = expenses.filter { it.dateMillis in startMs..endMs }.sortedByDescending { it.dateMillis }
            ComputedReport(
                headers = listOf("Date", "Category", "Account", "Amount"),
                rows = exps.map { listOf(Formatters.date(it.dateMillis, dateFmt), it.category, it.accountName, Formatters.money(it.amount, cur)) },
                summaryText = Formatters.money(exps.sumOf { it.amount }, cur)
            )
        }
        ReportType.STOCK_REPORT -> {
            val sorted = products.sortedBy { it.name.lowercase() }
            val totalVal = sorted.sumOf { it.stockQty * it.purchaseRate }
            ComputedReport(
                headers = listOf("Product", "Qty", "Pur.Rate", "Stock Value"),
                rows = sorted.map { listOf(it.name, Formatters.qty(it.stockQty), Formatters.moneyPlain(it.purchaseRate), Formatters.money(it.stockQty * it.purchaseRate, cur)) },
                summaryText = "Value: ${Formatters.money(totalVal, cur)}"
            )
        }
        ReportType.LOW_STOCK_REPORT -> {
            val low = products.filter { it.active && it.stockQty <= it.minStockQty }.sortedBy { it.stockQty }
            ComputedReport(
                headers = listOf("Product", "Stock", "Min Level", "Status"),
                rows = low.map { listOf(it.name, Formatters.qty(it.stockQty), Formatters.qty(it.minStockQty), if (it.stockQty <= 0) "OUT" else "LOW") },
                summaryText = "${low.size} Low Items"
            )
        }
        ReportType.CUSTOMER_OUTSTANDING -> {
            val custs = parties.filter { it.partyType == PartyType.CUSTOMER && it.currentBalance > 0.01 }.sortedByDescending { it.currentBalance }
            ComputedReport(
                headers = listOf("Customer", "Phone", "Balance Due"),
                rows = custs.map { listOf(it.name, it.phone.ifBlank { "-" }, Formatters.money(it.currentBalance, cur)) },
                summaryText = "Receivable: ${Formatters.money(custs.sumOf { it.currentBalance }, cur)}"
            )
        }
        ReportType.VENDOR_OUTSTANDING -> {
            val vends = parties.filter { it.partyType == PartyType.VENDOR && it.currentBalance > 0.01 }.sortedByDescending { it.currentBalance }
            ComputedReport(
                headers = listOf("Vendor", "Phone", "Balance Payable"),
                rows = vends.map { listOf(it.name, it.phone.ifBlank { "-" }, Formatters.money(it.currentBalance, cur)) },
                summaryText = "Payable: ${Formatters.money(vends.sumOf { it.currentBalance }, cur)}"
            )
        }
        ReportType.PAYMENT_REPORT -> {
            val list = payments.filter { it.dateMillis in startMs..endMs }.sortedByDescending { it.dateMillis }
            ComputedReport(
                headers = listOf("Date", "Party", "Account", "Type", "Amount"),
                rows = list.map { listOf(Formatters.date(it.dateMillis, dateFmt), it.partyName, it.accountName, it.paymentType.name, Formatters.money(it.amount, cur)) },
                summaryText = Formatters.money(list.sumOf { it.amount }, cur)
            )
        }
        ReportType.WORKER_ACTIVITY -> {
            val list = logs.filter { it.timestampMillis in startMs..endMs }.sortedByDescending { it.timestampMillis }
            ComputedReport(
                headers = listOf("Time", "User", "Action", "Summary"),
                rows = list.map { listOf(Formatters.dateTime(it.timestampMillis), it.actorName, "${it.actionType} ${it.entityType}", it.summary) },
                summaryText = "${list.size} Events"
            )
        }
    }
}
