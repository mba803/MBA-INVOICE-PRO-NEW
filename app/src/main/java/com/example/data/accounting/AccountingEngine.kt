package com.example.data.accounting

import com.example.data.local.SavedDateFilter
import com.example.data.model.*
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToLong

data class TransactionTotals(
    val subtotal: Double,
    val discountAmount: Double,
    val taxAmount: Double,
    val grandTotal: Double,
    val netPayable: Double,
    val remainingBalance: Double,
    val status: DocStatus
)

object AccountingEngine {

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun calculateTransactionTotals(
        docType: DocType,
        items: List<LineItem>,
        discountType: DiscountType,
        discountValue: Double,
        taxPercent: Double,
        shippingCharge: Double,
        includePreviousBalance: Boolean,
        previousBalance: Double,
        paidAmount: Double,
        explicitStatus: DocStatus? = null
    ): TransactionTotals {
        val subtotal = round2(items.sumOf { round2(it.qty * it.rate) })
        val rawDiscount = when (discountType) {
            DiscountType.FIXED -> discountValue.coerceAtLeast(0.0)
            DiscountType.PERCENT -> subtotal * (discountValue.coerceIn(0.0, 100.0) / 100.0)
        }
        val discountAmount = round2(rawDiscount.coerceAtMost(subtotal))
        val afterDiscount = (subtotal - discountAmount).coerceAtLeast(0.0)
        val taxAmount = round2(afterDiscount * (taxPercent.coerceAtLeast(0.0) / 100.0))
        val safeShipping = round2(shippingCharge.coerceAtLeast(0.0))
        val grandTotal = round2(afterDiscount + taxAmount + safeShipping)
        val prevEffect = if (includePreviousBalance && docType != DocType.ESTIMATE) previousBalance else 0.0
        val netPayable = round2(grandTotal + prevEffect)
        val safePaid = round2(paidAmount.coerceAtLeast(0.0))
        val remaining = round2((netPayable - safePaid).coerceAtLeast(0.0))

        val computedStatus = when {
            explicitStatus == DocStatus.RETURNED -> DocStatus.RETURNED
            explicitStatus == DocStatus.RECEIVED -> DocStatus.RECEIVED
            docType == DocType.ESTIMATE -> DocStatus.PENDING
            netPayable <= 0.009 && safePaid <= 0.009 && grandTotal == 0.0 -> DocStatus.PENDING
            remaining <= 0.009 && (netPayable > 0.0 || safePaid > 0.0) -> DocStatus.PAID
            safePaid > 0.009 -> DocStatus.PARTIAL
            else -> DocStatus.PENDING
        }

        return TransactionTotals(
            subtotal = subtotal,
            discountAmount = discountAmount,
            taxAmount = taxAmount,
            grandTotal = grandTotal,
            netPayable = netPayable,
            remainingBalance = remaining,
            status = computedStatus
        )
    }

    /**
     * Authoritative balance calculation for a Customer or Vendor.
     * Single source of truth: prevents duplicate or drifted balances when invoices, payments, or returns are edited/deleted.
     */
    fun calculatePartyBalance(
        party: Party,
        transactions: List<BusinessTransaction>,
        payments: List<PaymentRecord>,
        returns: List<ReturnRecord>,
        excludeTransactionId: String? = null
    ): Double {
        val targetDocType = if (party.partyType == PartyType.CUSTOMER) DocType.INVOICE else DocType.PURCHASE
        val targetReturnType = if (party.partyType == PartyType.CUSTOMER) ReturnType.SALE_RETURN else ReturnType.PURCHASE_RETURN

        val billSum = transactions
            .asSequence()
            .filter { !it.deleted && it.partyId == party.id && it.docType == targetDocType && it.id != excludeTransactionId }
            .sumOf { it.grandTotal }

        val activePayments = payments.filter { !it.deleted && it.partyId == party.id }
        val paidOrAdvance = activePayments
            .filter { it.paymentType == PaymentType.PAYMENT || it.paymentType == PaymentType.ADVANCE }
            .sumOf { it.amount }
        val refunds = activePayments
            .filter { it.paymentType == PaymentType.REFUND }
            .sumOf { it.amount }

        val returnAdjustments = returns
            .asSequence()
            .filter { !it.deleted && it.partyId == party.id && it.returnType == targetReturnType && it.settlementMode == SettlementMode.BALANCE_ADJUST }
            .sumOf { it.totalAmount }

        return round2(party.openingBalance + billSum - paidOrAdvance + refunds - returnAdjustments)
    }

    /**
     * Sum of allocated payment amounts applied to a specific invoice/purchase bill.
     */
    fun calculatePaidAmountForTransaction(
        txId: String,
        payments: List<PaymentRecord>
    ): Double {
        var total = 0.0
        for (p in payments) {
            if (p.deleted) continue
            if (p.paymentType == PaymentType.REFUND) continue
            if (p.allocations.isNotEmpty()) {
                total += p.allocations.filter { it.transactionId == txId }.sumOf { it.amount }
            } else if (p.transactionId == txId) {
                total += p.amount
            }
        }
        return round2(total)
    }

    /**
     * Chronological running ledger for a Customer (Shop Ledger) or Vendor (Vendor Ledger).
     */
    fun buildPartyLedger(
        party: Party,
        transactions: List<BusinessTransaction>,
        payments: List<PaymentRecord>,
        returns: List<ReturnRecord>,
        startMillis: Long? = null,
        endMillis: Long? = null
    ): List<LedgerEntry> {
        val targetDocType = if (party.partyType == PartyType.CUSTOMER) DocType.INVOICE else DocType.PURCHASE
        val targetReturnType = if (party.partyType == PartyType.CUSTOMER) ReturnType.SALE_RETURN else ReturnType.PURCHASE_RETURN

        val rawEntries = mutableListOf<LedgerEntry>()

        transactions.filter { !it.deleted && it.partyId == party.id && it.docType == targetDocType }
            .forEach { tx ->
                val isCustomer = party.partyType == PartyType.CUSTOMER
                rawEntries += LedgerEntry(
                    id = "tx_${tx.id}",
                    dateMillis = tx.dateMillis,
                    createdAtMillis = tx.createdAtMillis,
                    reference = tx.docNumber,
                    entryType = if (isCustomer) "Invoice" else "Purchase Bill",
                    debit = if (isCustomer) tx.grandTotal else 0.0,
                    credit = if (isCustomer) 0.0 else tx.grandTotal,
                    payment = 0.0,
                    runningBalance = 0.0,
                    notes = tx.headNote.ifBlank { "${tx.items.size} items" }
                )
            }

        payments.filter { !it.deleted && it.partyId == party.id }
            .forEach { p ->
                val isRefund = p.paymentType == PaymentType.REFUND
                val refLabel = p.transactionNumber.ifBlank {
                    when (p.paymentType) {
                        PaymentType.ADVANCE -> "Advance (${p.accountName})"
                        PaymentType.REFUND -> "Refund (${p.accountName})"
                        PaymentType.PAYMENT -> "Payment (${p.accountName})"
                    }
                }
                rawEntries += LedgerEntry(
                    id = "pay_${p.id}",
                    dateMillis = p.dateMillis,
                    createdAtMillis = p.createdAtMillis,
                    reference = refLabel,
                    entryType = p.paymentType.name,
                    debit = if (isRefund && party.partyType == PartyType.CUSTOMER) p.amount else 0.0,
                    credit = if (!isRefund && party.partyType == PartyType.CUSTOMER) p.amount else if (isRefund && party.partyType == PartyType.VENDOR) p.amount else 0.0,
                    payment = if (isRefund) -p.amount else p.amount,
                    runningBalance = 0.0,
                    notes = p.notes.ifBlank { p.accountName }
                )
            }

        returns.filter { !it.deleted && it.partyId == party.id && it.returnType == targetReturnType }
            .forEach { r ->
                val adjustsBalance = r.settlementMode == SettlementMode.BALANCE_ADJUST
                rawEntries += LedgerEntry(
                    id = "ret_${r.id}",
                    dateMillis = r.dateMillis,
                    createdAtMillis = r.createdAtMillis,
                    reference = r.returnNumber,
                    entryType = if (r.returnType == ReturnType.SALE_RETURN) "Sale Return" else "Purchase Return",
                    debit = 0.0,
                    credit = if (adjustsBalance) r.totalAmount else 0.0,
                    payment = if (adjustsBalance) r.totalAmount else 0.0,
                    runningBalance = 0.0,
                    notes = "${r.originalDocNumber} (${if (adjustsBalance) "Balance Adjusted" else "Cash Refund"})"
                )
            }

        rawEntries.sortWith(compareBy<LedgerEntry> { it.dateMillis }.thenBy { it.createdAtMillis })

        var running = party.openingBalance
        val allWithRunning = mutableListOf<LedgerEntry>()
        allWithRunning += LedgerEntry(
            id = "opening_${party.id}",
            dateMillis = party.createdAtMillis,
            createdAtMillis = 0L,
            reference = "OPENING",
            entryType = "Opening Balance",
            debit = if (party.openingBalance > 0) party.openingBalance else 0.0,
            credit = if (party.openingBalance < 0) abs(party.openingBalance) else 0.0,
            payment = 0.0,
            runningBalance = round2(running),
            notes = "Opening Balance"
        )

        for (e in rawEntries) {
            running = when (e.entryType) {
                "Invoice", "Purchase Bill" -> running + maxOf(e.debit, e.credit)
                "PAYMENT", "ADVANCE" -> running - e.payment
                "REFUND" -> running - e.payment // payment is negative for refund, so - (-amt) = +amt
                "Sale Return", "Purchase Return" -> running - e.payment
                else -> running
            }
            allWithRunning += e.copy(runningBalance = round2(running))
        }

        return if (startMillis != null && endMillis != null) {
            allWithRunning.filter { it.id.startsWith("opening_") || (it.dateMillis in startMillis..endMillis) }
        } else {
            allWithRunning
        }
    }

    /**
     * Last N historical records for (product + party) shown inside Add Item / Purchase Add Item.
     */
    fun getProductPartyHistory(
        transactions: List<BusinessTransaction>,
        docType: DocType,
        partyId: String,
        productId: String,
        limit: Int = 2
    ): List<HistoricalProductSale> {
        val result = mutableListOf<HistoricalProductSale>()
        transactions
            .asSequence()
            .filter { !it.deleted && it.docType == docType && (partyId.isBlank() || it.partyId == partyId) }
            .sortedByDescending { it.dateMillis }
            .forEach { tx ->
                tx.items.filter { it.productId == productId }.forEach { line ->
                    result += HistoricalProductSale(
                        dateMillis = tx.dateMillis,
                        qty = line.qty,
                        rate = line.rate,
                        variantLabel = line.variantLabel,
                        docNumber = tx.docNumber
                    )
                }
            }
        return result.take(limit)
    }

    /**
     * Consolidates all active INVOICE transactions in a date range into SummaryRows.
     */
    fun buildSummaryRows(
        transactions: List<BusinessTransaction>,
        products: List<Product>,
        summaryState: SummaryState?,
        startMillis: Long,
        endMillis: Long,
        includeHidden: Boolean
    ): List<SummaryRow> {
        val productMap = products.associateBy { it.id }
        val grouped = linkedMapOf<String, MutableList<LineItem>>()

        transactions
            .filter { !it.deleted && it.docType == DocType.INVOICE && it.dateMillis in startMillis..endMillis }
            .forEach { tx ->
                tx.items.forEach { item ->
                    val key = "${item.productId}|${item.variantId}"
                    grouped.getOrPut(key) { mutableListOf() }.add(item)
                }
            }

        val hiddenKeys = summaryState?.hiddenKeys ?: emptySet()
        val highlights = summaryState?.highlights ?: emptyMap()

        val rows = grouped.map { (key, lines) ->
            val first = lines.first()
            val product = productMap[first.productId]
            val variant = product?.variants?.firstOrNull { it.id == first.variantId }
            val pRate = when {
                variant != null && variant.purchaseRate > 0 -> variant.purchaseRate
                product != null && product.purchaseRate > 0 -> product.purchaseRate
                else -> lines.firstOrNull { it.purchaseRate > 0 }?.purchaseRate ?: 0.0
            }
            val totalQty = round2(lines.sumOf { it.qty })
            SummaryRow(
                key = key,
                productId = first.productId,
                productName = first.productName,
                variantId = first.variantId,
                variantLabel = first.variantLabel,
                combinedQty = totalQty,
                purchaseRate = pRate,
                totalPurchaseAmount = round2(totalQty * pRate),
                hidden = key in hiddenKeys,
                highlightColorArgb = highlights[key]
            )
        }.sortedBy { it.productName.lowercase() }

        return if (includeHidden) rows else rows.filter { !it.hidden }
    }

    /**
     * Computes actual Profit & Loss across a date range using actual purchase & sale rates, discounts, returns, and expenses.
     */
    data class ProfitLossSummary(
        val grossSales: Double,
        val saleDiscounts: Double,
        val saleReturns: Double,
        val netSales: Double,
        val costOfGoodsSold: Double,
        val returnedCogs: Double,
        val netCogs: Double,
        val grossProfit: Double,
        val totalExpenses: Double,
        val netProfit: Double
    )

    fun calculateProfitAndLoss(
        invoices: List<BusinessTransaction>,
        returns: List<ReturnRecord>,
        expenses: List<ExpenseRecord>,
        products: List<Product>,
        startMillis: Long,
        endMillis: Long
    ): ProfitLossSummary {
        val productMap = products.associateBy { it.id }
        val filteredInvoices = invoices.filter {
            !it.deleted && it.docType == DocType.INVOICE && it.dateMillis in startMillis..endMillis
        }
        val filteredReturns = returns.filter {
            !it.deleted && it.returnType == ReturnType.SALE_RETURN && it.dateMillis in startMillis..endMillis
        }
        val filteredExpenses = expenses.filter {
            !it.deleted && it.dateMillis in startMillis..endMillis
        }

        val grossSales = round2(filteredInvoices.sumOf { it.subtotal })
        val saleDiscounts = round2(filteredInvoices.sumOf { it.discountAmount })
        val saleReturns = round2(filteredReturns.sumOf { it.totalAmount })
        val netSales = round2(grossSales - saleDiscounts - saleReturns)

        val cogs = round2(filteredInvoices.sumOf { tx ->
            tx.items.sumOf { item ->
                val p = productMap[item.productId]
                val v = p?.variants?.firstOrNull { it.id == item.variantId }
                val cost = when {
                    item.purchaseRate > 0 -> item.purchaseRate
                    v != null && v.purchaseRate > 0 -> v.purchaseRate
                    p != null -> p.purchaseRate
                    else -> 0.0
                }
                item.qty * cost
            }
        })

        val retCogs = round2(filteredReturns.sumOf { ret ->
            ret.items.sumOf { item ->
                val p = productMap[item.productId]
                val v = p?.variants?.firstOrNull { it.id == item.variantId }
                val cost = when {
                    item.purchaseRate > 0 -> item.purchaseRate
                    v != null && v.purchaseRate > 0 -> v.purchaseRate
                    p != null -> p.purchaseRate
                    else -> 0.0
                }
                item.returnedQty * cost
            }
        })

        val netCogs = round2((cogs - retCogs).coerceAtLeast(0.0))
        val grossProfit = round2(netSales - netCogs)
        val totalExpenses = round2(filteredExpenses.sumOf { it.amount })
        val netProfit = round2(grossProfit - totalExpenses)

        return ProfitLossSummary(
            grossSales = grossSales,
            saleDiscounts = saleDiscounts,
            saleReturns = saleReturns,
            netSales = netSales,
            costOfGoodsSold = cogs,
            returnedCogs = retCogs,
            netCogs = netCogs,
            grossProfit = grossProfit,
            totalExpenses = totalExpenses,
            netProfit = netProfit
        )
    }

    fun resolveDateRange(filter: SavedDateFilter, nowMillis: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return when (filter.filterType) {
            DateFilterType.ALL_TIME -> 0L to Long.MAX_VALUE
            DateFilterType.DAILY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                start to cal.timeInMillis
            }
            DateFilterType.MONTHLY -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                start to cal.timeInMillis
            }
            DateFilterType.YEARLY -> {
                cal.set(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                cal.set(Calendar.MONTH, Calendar.DECEMBER)
                cal.set(Calendar.DAY_OF_MONTH, 31)
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                start to cal.timeInMillis
            }
            DateFilterType.CUSTOM -> {
                val s = if (filter.customStartMillis > 0L) filter.customStartMillis else 0L
                val e = if (filter.customEndMillis > 0L) filter.customEndMillis else nowMillis
                minOf(s, e) to maxOf(s, e)
            }
        }
    }
}
