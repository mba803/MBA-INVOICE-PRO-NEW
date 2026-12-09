package com.example.data.repository

import com.example.data.accounting.AccountingEngine
import com.example.data.local.*
import com.example.data.local.EntityMappers.toDomain
import com.example.data.local.EntityMappers.toEntity
import com.example.data.model.*
import com.example.data.sync.FirestoreSyncRepository
import com.example.data.sync.SyncSummaryResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class BusinessRepository(
    private val dao: AppDao,
    val prefs: PreferencesManager,
    private val syncRepo: FirestoreSyncRepository,
    private val currentUserId: String,
    private val currentUserName: String
) {
    val partiesFlow: Flow<List<Party>> = dao.observeAllParties().map { list -> list.map { it.toDomain() } }
    val productsFlow: Flow<List<Product>> = dao.observeAllProducts().map { list -> list.map { it.toDomain() } }
    val transactionsFlow: Flow<List<BusinessTransaction>> = dao.observeAllTransactions().map { list -> list.map { it.toDomain() } }
    val paymentsFlow: Flow<List<PaymentRecord>> = dao.observeAllPayments().map { list -> list.map { it.toDomain() } }
    val returnsFlow: Flow<List<ReturnRecord>> = dao.observeAllReturns().map { list -> list.map { it.toDomain() } }
    val expensesFlow: Flow<List<ExpenseRecord>> = dao.observeAllExpenses().map { list -> list.map { it.toDomain() } }
    val activityLogsFlow: Flow<List<ActivityLog>> = dao.observeActivityLogs().map { list -> list.map { it.toDomain() } }
    val workersFlow: Flow<List<WorkerAccount>> = dao.observeWorkers().map { list -> list.map { it.toDomain() } }
    val devicesFlow: Flow<List<DeviceRegistration>> = dao.observeDevices().map { list -> list.map { it.toDomain() } }
    val backupsFlow: Flow<List<BackupCheckpoint>> = dao.observeBackups().map { list -> list.map { it.toDomain() } }

    private val _syncStatus = MutableStateFlow(SyncStatus.IDLE)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _syncProgress = MutableStateFlow(0)
    val syncProgress: StateFlow<Int> = _syncProgress.asStateFlow()

    private val _lastSyncMessage = MutableStateFlow("")
    val lastSyncMessage: StateFlow<String> = _lastSyncMessage.asStateFlow()

    fun observeSummaryState(key: String): Flow<SummaryState?> =
        dao.observeSummaryState(key).map { it?.toDomain() }

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    private suspend fun logActivity(action: String, entityType: String, entityId: String, summary: String) {
        dao.upsertActivityLog(
            ActivityLogEntity(
                id = newId("log"),
                actorUid = currentUserId,
                actorName = currentUserName.ifBlank { "User" },
                actionType = action,
                entityType = entityType,
                entityId = entityId,
                summary = summary.take(300),
                timestampMillis = System.currentTimeMillis(),
                syncPending = true
            )
        )
    }

    // --- PARTY OPERATIONS ---
    suspend fun saveParty(party: Party): Result<Party> = runCatching {
        require(party.name.isNotBlank()) { "Name is required" }
        val isNew = party.id.isBlank()
        val id = if (isNew) newId(if (party.partyType == PartyType.CUSTOMER) "cust" else "vend") else party.id
        val now = System.currentTimeMillis()
        val saved = party.copy(
            id = id,
            updatedByUid = currentUserId,
            version = if (isNew) 1L else party.version + 1L,
            syncPending = true,
            createdAtMillis = if (isNew) now else party.createdAtMillis,
            updatedAtMillis = now
        )
        dao.runInTransaction {
            dao.upsertParty(saved.toEntity())
            recalculatePartyBalanceInternal(id)
            logActivity(if (isNew) "CREATE" else "UPDATE", party.partyType.name, id, "${if (isNew) "Added" else "Updated"} ${saved.name}")
        }
        triggerAutoSyncIfEnabled()
        dao.getPartyById(id)?.toDomain() ?: saved
    }

    suspend fun setPartyActive(partyId: String, active: Boolean): Result<Unit> = runCatching {
        val existing = dao.getPartyById(partyId)?.toDomain() ?: error("Record not found")
        dao.upsertParty(
            existing.copy(
                active = active,
                version = existing.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            ).toEntity()
        )
        triggerAutoSyncIfEnabled()
    }

    // --- PRODUCT OPERATIONS ---
    suspend fun saveProduct(product: Product): Result<Product> = runCatching {
        require(product.name.isNotBlank()) { "Product name is required" }
        if (product.variantType != VariantType.NONE) {
            require(product.variants.isNotEmpty()) { "Add at least one variant option" }
            product.variants.forEach { v ->
                require(v.label.isNotBlank()) { "Variant label cannot be blank" }
                require(v.saleRate >= 0.0 && v.purchaseRate >= 0.0) { "Variant rates must be non-negative" }
            }
        }
        val isNew = product.id.isBlank()
        val id = if (isNew) newId("prod") else product.id
        val now = System.currentTimeMillis()
        val totalStock = if (product.variantType != VariantType.NONE && product.variants.isNotEmpty()) {
            product.variants.sumOf { it.stockQty }
        } else product.stockQty

        val saved = product.copy(
            id = id,
            stockQty = totalStock,
            updatedByUid = currentUserId,
            version = if (isNew) 1L else product.version + 1L,
            syncPending = true,
            createdAtMillis = if (isNew) now else product.createdAtMillis,
            updatedAtMillis = now
        )
        dao.upsertProduct(saved.toEntity())
        logActivity(if (isNew) "CREATE" else "UPDATE", "PRODUCT", id, "${if (isNew) "Added" else "Updated"} product ${saved.name}")
        triggerAutoSyncIfEnabled()
        saved
    }

    suspend fun deleteProduct(productId: String): Result<Unit> = runCatching {
        val existing = dao.getProductById(productId)?.toDomain() ?: error("Product not found")
        dao.upsertProduct(
            existing.copy(
                deleted = true,
                version = existing.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            ).toEntity()
        )
        logActivity("DELETE", "PRODUCT", productId, "Deleted product ${existing.name}")
        triggerAutoSyncIfEnabled()
    }

    suspend fun adjustProductStock(
        productId: String,
        variantId: String,
        deltaQty: Double,
        reason: String
    ): Result<Unit> = runCatching {
        val prod = dao.getProductById(productId)?.toDomain() ?: error("Product not found")
        val settings = prefs.getBusinessSettingsOnce()
        val updatedProd = if (variantId.isNotBlank() && prod.variants.isNotEmpty()) {
            val updatedVars = prod.variants.map { v ->
                if (v.id == variantId) {
                    val next = v.stockQty + deltaQty
                    if (!settings.negativeStockAllowed && next < 0) error("Negative stock not allowed for ${prod.name} (${v.label})")
                    v.copy(stockQty = AccountingEngine.round2(next))
                } else v
            }
            prod.copy(
                variants = updatedVars,
                stockQty = AccountingEngine.round2(updatedVars.sumOf { it.stockQty }),
                version = prod.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            )
        } else {
            val next = prod.stockQty + deltaQty
            if (!settings.negativeStockAllowed && next < 0) error("Negative stock not allowed for ${prod.name}")
            prod.copy(
                stockQty = AccountingEngine.round2(next),
                version = prod.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
        dao.upsertProduct(updatedProd.toEntity())
        logActivity("STOCK_ADJUST", "PRODUCT", productId, "Stock ${if (deltaQty >= 0) "+" else ""}$deltaQty for ${prod.name}: $reason")
        triggerAutoSyncIfEnabled()
    }

    // --- TRANSACTION (INVOICE / ESTIMATE / PURCHASE) ---
    suspend fun generateNextDocNumber(docType: DocType): String {
        val settings = prefs.getBusinessSettingsOnce()
        val existingTxs = dao.getAllTransactionsOnce().filter { it.docType == docType.name }
        val prefix = when (docType) {
            DocType.INVOICE -> settings.invoicePrefix
            DocType.PURCHASE -> settings.purchasePrefix
            DocType.ESTIMATE -> settings.estimatePrefix
        }
        val baseSeq = when (docType) {
            DocType.INVOICE -> settings.nextInvoiceSeq
            DocType.PURCHASE -> settings.nextPurchaseSeq
            DocType.ESTIMATE -> settings.nextEstimateSeq
        }
        var seq = maxOf(baseSeq, existingTxs.size + 1)
        val existingNums = existingTxs.map { it.docNumber }.toSet()
        var candidate = "$prefix${seq.toString().padStart(4, '0')}"
        while (candidate in existingNums) {
            seq++
            candidate = "$prefix${seq.toString().padStart(4, '0')}"
        }
        return candidate
    }

    suspend fun getPartyPreviousBalanceExcluding(partyId: String, excludeTxId: String?): Double {
        if (partyId.isBlank()) return 0.0
        val party = dao.getPartyById(partyId)?.toDomain() ?: return 0.0
        val txs = dao.getTransactionsForParty(partyId).map { it.toDomain() }
        val pays = dao.getPaymentsForParty(partyId).map { it.toDomain() }
        val rets = dao.getReturnsForParty(partyId).map { it.toDomain() }
        return AccountingEngine.calculatePartyBalance(party, txs, pays, rets, excludeTransactionId = excludeTxId)
    }

    suspend fun saveTransaction(
        tx: BusinessTransaction,
        initialPaymentAmount: Double = 0.0,
        initialPaymentAccount: String = "Cash"
    ): Result<BusinessTransaction> = runCatching {
        val settings = prefs.getBusinessSettingsOnce()
        val isNew = tx.id.isBlank()
        val id = if (isNew) newId(tx.docType.name.lowercase().take(3)) else tx.id
        val docNum = tx.docNumber.ifBlank { generateNextDocNumber(tx.docType) }
        val now = System.currentTimeMillis()

        val previousTx = if (!isNew) dao.getTransactionById(id)?.toDomain() else null
        val allPaymentsForTx = if (!isNew) dao.getAllPaymentsOnce().map { it.toDomain() } else emptyList()
        val existingPaid = if (!isNew) AccountingEngine.calculatePaidAmountForTransaction(id, allPaymentsForTx) else 0.0
        val prevPartyBal = if (tx.partyId.isNotBlank()) getPartyPreviousBalanceExcluding(tx.partyId, id) else 0.0

        val effectivePaid = existingPaid + initialPaymentAmount.coerceAtLeast(0.0)
        val totals = AccountingEngine.calculateTransactionTotals(
            docType = tx.docType,
            items = tx.items,
            discountType = tx.discountType,
            discountValue = tx.discountValue,
            taxPercent = tx.taxPercent,
            shippingCharge = tx.shippingCharge,
            includePreviousBalance = tx.includePreviousBalance,
            previousBalance = prevPartyBal,
            paidAmount = effectivePaid,
            explicitStatus = if (tx.status == DocStatus.RECEIVED || tx.status == DocStatus.RETURNED) tx.status else null
        )

        val savedTx = tx.copy(
            id = id,
            docNumber = docNum,
            subtotal = totals.subtotal,
            discountAmount = totals.discountAmount,
            taxAmount = totals.taxAmount,
            previousBalance = prevPartyBal,
            grandTotal = totals.grandTotal,
            netPayable = totals.netPayable,
            paidAmount = AccountingEngine.round2(effectivePaid),
            remainingBalance = totals.remainingBalance,
            status = totals.status,
            createdByUid = if (isNew) currentUserId else tx.createdByUid.ifBlank { currentUserId },
            createdByName = if (isNew) currentUserName else tx.createdByName.ifBlank { currentUserName },
            updatedByUid = currentUserId,
            version = if (isNew) 1L else tx.version + 1L,
            syncPending = true,
            createdAtMillis = if (isNew) now else tx.createdAtMillis,
            updatedAtMillis = now
        )

        dao.runInTransaction {
            // 1. Update stock if enabled and docType != ESTIMATE
            if (settings.stockManagementEnabled && savedTx.docType != DocType.ESTIMATE) {
                applyStockDeltaForTransaction(
                    oldTx = previousTx,
                    newTx = savedTx,
                    negativeStockAllowed = settings.negativeStockAllowed
                )
            }

            // 2. Save transaction
            dao.upsertTransaction(savedTx.toEntity())

            // 3. Record initial payment if requested (> 0)
            if (initialPaymentAmount > 0.009 && savedTx.partyId.isNotBlank() && savedTx.docType != DocType.ESTIMATE) {
                val payId = newId("pay")
                val payEntity = PaymentRecord(
                    id = payId,
                    partyType = if (savedTx.docType == DocType.INVOICE) PartyType.CUSTOMER else PartyType.VENDOR,
                    partyId = savedTx.partyId,
                    partyName = savedTx.partyName,
                    transactionId = savedTx.id,
                    transactionNumber = savedTx.docNumber,
                    allocations = listOf(PaymentAllocation(savedTx.id, savedTx.docNumber, AccountingEngine.round2(initialPaymentAmount))),
                    accountName = initialPaymentAccount.ifBlank { "Cash" },
                    paymentType = PaymentType.PAYMENT,
                    amount = AccountingEngine.round2(initialPaymentAmount),
                    dateMillis = savedTx.dateMillis,
                    notes = "Payment on ${savedTx.docNumber}",
                    createdByUid = currentUserId,
                    createdByName = currentUserName,
                    updatedByUid = currentUserId,
                    version = 1L,
                    syncPending = true,
                    createdAtMillis = now,
                    updatedAtMillis = now
                ).toEntity()
                dao.upsertPayment(payEntity)
            }

            // 4. Recalculate party balance
            if (savedTx.partyId.isNotBlank()) {
                recalculatePartyBalanceInternal(savedTx.partyId)
            }
            if (previousTx != null && previousTx.partyId.isNotBlank() && previousTx.partyId != savedTx.partyId) {
                recalculatePartyBalanceInternal(previousTx.partyId)
            }

            // 5. Advance numbering sequence if new
            if (isNew) {
                val updatedSettings = when (savedTx.docType) {
                    DocType.INVOICE -> settings.copy(nextInvoiceSeq = settings.nextInvoiceSeq + 1)
                    DocType.PURCHASE -> settings.copy(nextPurchaseSeq = settings.nextPurchaseSeq + 1)
                    DocType.ESTIMATE -> settings.copy(nextEstimateSeq = settings.nextEstimateSeq + 1)
                }
                prefs.saveBusinessSettings(updatedSettings)
            }

            logActivity(
                action = if (isNew) "CREATE" else "UPDATE",
                entityType = savedTx.docType.name,
                entityId = savedTx.id,
                summary = "${savedTx.docNumber} for ${savedTx.partyName.ifBlank { "Walk-in" }} (${settings.currencySymbol}${savedTx.grandTotal})"
            )
        }

        triggerAutoSyncIfEnabled()
        savedTx
    }

    suspend fun updateTransactionStatus(txId: String, newStatus: DocStatus): Result<Unit> = runCatching {
        val tx = dao.getTransactionById(txId)?.toDomain() ?: error("Transaction not found")
        dao.upsertTransaction(
            tx.copy(
                status = newStatus,
                version = tx.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            ).toEntity()
        )
        logActivity("STATUS", tx.docType.name, txId, "${tx.docNumber} marked ${newStatus.name}")
        triggerAutoSyncIfEnabled()
    }

    suspend fun deleteTransaction(txId: String): Result<Unit> = runCatching {
        val existing = dao.getTransactionById(txId)?.toDomain() ?: error("Transaction not found")
        val settings = prefs.getBusinessSettingsOnce()
        val now = System.currentTimeMillis()

        dao.runInTransaction {
            if (settings.stockManagementEnabled && existing.docType != DocType.ESTIMATE && !existing.deleted) {
                applyStockDeltaForTransaction(
                    oldTx = existing,
                    newTx = null,
                    negativeStockAllowed = true // reversing sale/purchase safely
                )
            }
            dao.upsertTransaction(
                existing.copy(
                    deleted = true,
                    version = existing.version + 1L,
                    syncPending = true,
                    updatedByUid = currentUserId,
                    updatedAtMillis = now
                ).toEntity()
            )
            // Soft-delete payments exclusively tied to this transaction
            val partyPayments = dao.getPaymentsForParty(existing.partyId).map { it.toDomain() }
            partyPayments.filter { it.transactionId == txId && (it.allocations.isEmpty() || (it.allocations.size == 1 && it.allocations[0].transactionId == txId)) }
                .forEach { p ->
                    dao.upsertPayment(
                        p.copy(
                            deleted = true,
                            version = p.version + 1L,
                            syncPending = true,
                            updatedByUid = currentUserId,
                            updatedAtMillis = now
                        ).toEntity()
                    )
                }
            if (existing.partyId.isNotBlank()) {
                recalculatePartyBalanceInternal(existing.partyId)
            }
            logActivity("DELETE", existing.docType.name, txId, "Deleted ${existing.docNumber}")
        }
        triggerAutoSyncIfEnabled()
    }

    // --- PAYMENTS ---
    suspend fun savePayment(payment: PaymentRecord): Result<PaymentRecord> = runCatching {
        require(payment.partyId.isNotBlank()) { "Select customer or vendor" }
        require(payment.amount > 0.0) { "Payment amount must be greater than zero" }
        val isNew = payment.id.isBlank()
        val id = if (isNew) newId("pay") else payment.id
        val now = System.currentTimeMillis()
        val prevPayment = if (!isNew) dao.getPaymentById(id)?.toDomain() else null

        val saved = payment.copy(
            id = id,
            amount = AccountingEngine.round2(payment.amount),
            createdByUid = if (isNew) currentUserId else payment.createdByUid.ifBlank { currentUserId },
            createdByName = if (isNew) currentUserName else payment.createdByName.ifBlank { currentUserName },
            updatedByUid = currentUserId,
            version = if (isNew) 1L else payment.version + 1L,
            syncPending = true,
            createdAtMillis = if (isNew) now else payment.createdAtMillis,
            updatedAtMillis = now
        )

        dao.runInTransaction {
            dao.upsertPayment(saved.toEntity())
            val affectedTxIds = buildSet {
                if (saved.transactionId.isNotBlank()) add(saved.transactionId)
                saved.allocations.forEach { if (it.transactionId.isNotBlank()) add(it.transactionId) }
                if (prevPayment != null) {
                    if (prevPayment.transactionId.isNotBlank()) add(prevPayment.transactionId)
                    prevPayment.allocations.forEach { if (it.transactionId.isNotBlank()) add(it.transactionId) }
                }
            }
            affectedTxIds.forEach { refreshTransactionPaidState(it) }
            recalculatePartyBalanceInternal(saved.partyId)
            logActivity(if (isNew) "CREATE" else "UPDATE", "PAYMENT", id, "${saved.paymentType.name} ${saved.amount} (${saved.partyName})")
        }
        triggerAutoSyncIfEnabled()
        saved
    }

    suspend fun deletePayment(paymentId: String): Result<Unit> = runCatching {
        val existing = dao.getPaymentById(paymentId)?.toDomain() ?: error("Payment not found")
        val now = System.currentTimeMillis()
        dao.runInTransaction {
            dao.upsertPayment(
                existing.copy(
                    deleted = true,
                    version = existing.version + 1L,
                    syncPending = true,
                    updatedByUid = currentUserId,
                    updatedAtMillis = now
                ).toEntity()
            )
            val affectedTxIds = buildSet {
                if (existing.transactionId.isNotBlank()) add(existing.transactionId)
                existing.allocations.forEach { if (it.transactionId.isNotBlank()) add(it.transactionId) }
            }
            affectedTxIds.forEach { refreshTransactionPaidState(it) }
            recalculatePartyBalanceInternal(existing.partyId)
            logActivity("DELETE", "PAYMENT", paymentId, "Deleted payment ${existing.amount} for ${existing.partyName}")
        }
        triggerAutoSyncIfEnabled()
    }

    // --- RETURNS ---
    suspend fun saveReturn(ret: ReturnRecord): Result<ReturnRecord> = runCatching {
        require(ret.items.any { it.returnedQty > 0 }) { "Select at least one returned item quantity" }
        val settings = prefs.getBusinessSettingsOnce()
        val isNew = ret.id.isBlank()
        val id = if (isNew) newId("ret") else ret.id
        val now = System.currentTimeMillis()
        val total = AccountingEngine.round2(ret.items.sumOf { AccountingEngine.round2(it.returnedQty * it.rate) })
        val retNum = ret.returnNumber.ifBlank {
            val prefix = if (ret.returnType == ReturnType.SALE_RETURN) "SR-" else "PR-"
            "$prefix${(dao.getAllReturnsOnce().size + 1).toString().padStart(4, '0')}"
        }
        val saved = ret.copy(
            id = id,
            returnNumber = retNum,
            totalAmount = total,
            createdByUid = if (isNew) currentUserId else ret.createdByUid.ifBlank { currentUserId },
            updatedByUid = currentUserId,
            version = if (isNew) 1L else ret.version + 1L,
            syncPending = true,
            createdAtMillis = if (isNew) now else ret.createdAtMillis,
            updatedAtMillis = now
        )
        dao.runInTransaction {
            if (isNew && settings.stockManagementEnabled) {
                val sign = if (saved.returnType == ReturnType.SALE_RETURN) 1.0 else -1.0
                saved.items.forEach { item ->
                    if (item.returnedQty > 0 && item.productId.isNotBlank()) {
                        adjustProductStockRaw(item.productId, item.variantId, sign * item.returnedQty, settings.negativeStockAllowed)
                    }
                }
            }
            dao.upsertReturn(saved.toEntity())
            if (saved.partyId.isNotBlank()) {
                recalculatePartyBalanceInternal(saved.partyId)
            }
            // Mark original transaction as RETURNED if full return
            val orig = dao.getTransactionById(saved.originalTxId)?.toDomain()
            if (orig != null && total >= orig.grandTotal - 0.01) {
                dao.upsertTransaction(
                    orig.copy(
                        status = DocStatus.RETURNED,
                        version = orig.version + 1L,
                        syncPending = true,
                        updatedByUid = currentUserId,
                        updatedAtMillis = now
                    ).toEntity()
                )
            }
            logActivity("CREATE", saved.returnType.name, id, "${saved.returnNumber} for ${saved.originalDocNumber} ($total)")
        }
        triggerAutoSyncIfEnabled()
        saved
    }

    // --- EXPENSES ---
    suspend fun saveExpense(expense: ExpenseRecord): Result<ExpenseRecord> = runCatching {
        require(expense.amount > 0.0) { "Expense amount must be greater than zero" }
        val isNew = expense.id.isBlank()
        val id = if (isNew) newId("exp") else expense.id
        val now = System.currentTimeMillis()
        val saved = expense.copy(
            id = id,
            amount = AccountingEngine.round2(expense.amount),
            createdByUid = if (isNew) currentUserId else expense.createdByUid.ifBlank { currentUserId },
            updatedByUid = currentUserId,
            version = if (isNew) 1L else expense.version + 1L,
            syncPending = true,
            createdAtMillis = if (isNew) now else expense.createdAtMillis,
            updatedAtMillis = now
        )
        dao.upsertExpense(saved.toEntity())
        logActivity(if (isNew) "CREATE" else "UPDATE", "EXPENSE", id, "${saved.category}: ${saved.amount}")
        triggerAutoSyncIfEnabled()
        saved
    }

    suspend fun deleteExpense(expenseId: String): Result<Unit> = runCatching {
        val existing = dao.getExpenseById(expenseId)?.toDomain() ?: error("Expense not found")
        dao.upsertExpense(
            existing.copy(
                deleted = true,
                version = existing.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            ).toEntity()
        )
        logActivity("DELETE", "EXPENSE", expenseId, "Deleted expense ${existing.category}")
        triggerAutoSyncIfEnabled()
    }

    // --- SUMMARY (ISOLATED FROM BILLS/STOCK/LEDGERS) ---
    suspend fun updateSummaryState(summaryKey: String, hiddenKeys: Set<String>, highlights: Map<String, Long>) {
        val existing = dao.getAllSummaryStatesOnce().firstOrNull { it.summaryKey == summaryKey }
        val next = SummaryState(
            summaryKey = summaryKey,
            hiddenKeys = hiddenKeys,
            highlights = highlights,
            updatedByUid = currentUserId,
            version = (existing?.version ?: 0L) + 1L,
            syncPending = true,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertSummaryState(next.toEntity())
    }

    // --- SYNC & WORKERS & BACKUP ---
    suspend fun syncWithCloud(): Result<SyncSummaryResult> {
        _syncStatus.value = SyncStatus.SYNCING
        _syncProgress.value = 1
        val result = syncRepo.syncNow { pct -> _syncProgress.value = pct }
        result.fold(
            onSuccess = { res ->
                // Recalculate party balances locally after pull to ensure total ledger consistency
                dao.getAllPartiesOnce().forEach { p -> recalculatePartyBalanceInternal(p.id) }
                _syncStatus.value = SyncStatus.SYNCED
                _lastSyncMessage.value = "Synced (↑${res.pushedCount} ↓${res.pulledCount})"
            },
            onFailure = { err ->
                _syncStatus.value = SyncStatus.SYNC_FAILED
                _lastSyncMessage.value = err.localizedMessage ?: "Offline or sync failed"
            }
        )
        return result
    }

    private suspend fun triggerAutoSyncIfEnabled() {
        val pendingCount = dao.getAllTransactionsOnce().count { it.syncPending }
        if (pendingCount > 0) _syncStatus.value = SyncStatus.PENDING_SYNC
        if (prefs.getBusinessSettingsOnce().autoSyncEnabled) {
            syncWithCloud()
        }
    }

    suspend fun addWorker(worker: WorkerAccount): Result<Unit> = syncRepo.addWorker(worker)
    suspend fun removeWorker(worker: WorkerAccount): Result<Unit> = syncRepo.removeWorker(worker)
    suspend fun createCloudBackup(label: String): Result<BackupCheckpoint> = syncRepo.createCloudBackupCheckpoint(label)

    // Local JSON Backup Export & Restore (supports device recovery / manual file backup)
    suspend fun exportFullBackupJson(): String {
        val root = JSONObject().apply {
            put("version", 1)
            put("exportedAtMillis", System.currentTimeMillis())
            put("settings", PreferencesManager.serializeBusinessSettings(prefs.getBusinessSettingsOnce()))
            put("parties", JSONArray(dao.getAllPartiesOnce().map { p ->
                JSONObject().apply {
                    put("id", p.id); put("partyType", p.partyType); put("name", p.name)
                    put("phone", p.phone); put("address", p.address)
                    put("openingBalance", p.openingBalance); put("currentBalance", p.currentBalance)
                    put("active", p.active); put("notes", p.notes)
                    put("createdAtMillis", p.createdAtMillis); put("updatedAtMillis", p.updatedAtMillis)
                }
            }))
            put("products", JSONArray(dao.getAllProductsOnce().map { pr ->
                JSONObject().apply {
                    put("id", pr.id); put("name", pr.name); put("code", pr.code)
                    put("category", pr.category); put("imageUri", pr.imageUri)
                    put("saleRate", pr.saleRate); put("purchaseRate", pr.purchaseRate)
                    put("stockQty", pr.stockQty); put("minStockQty", pr.minStockQty)
                    put("variantType", pr.variantType); put("variantsJson", pr.variantsJson)
                    put("active", pr.active); put("createdAtMillis", pr.createdAtMillis)
                }
            }))
            put("transactions", JSONArray(dao.getAllTransactionsOnce().map { t ->
                JSONObject().apply {
                    put("id", t.id); put("docType", t.docType); put("docNumber", t.docNumber)
                    put("dateMillis", t.dateMillis); put("dueDateMillis", t.dueDateMillis)
                    put("partyId", t.partyId); put("partyName", t.partyName)
                    put("partyPhone", t.partyPhone); put("partyAddress", t.partyAddress)
                    put("itemsJson", t.itemsJson); put("subtotal", t.subtotal)
                    put("discountType", t.discountType); put("discountValue", t.discountValue)
                    put("discountAmount", t.discountAmount); put("taxPercent", t.taxPercent)
                    put("taxAmount", t.taxAmount); put("shippingCharge", t.shippingCharge)
                    put("includePreviousBalance", t.includePreviousBalance); put("previousBalance", t.previousBalance)
                    put("grandTotal", t.grandTotal); put("netPayable", t.netPayable)
                    put("paidAmount", t.paidAmount); put("remainingBalance", t.remainingBalance)
                    put("status", t.status); put("headNote", t.headNote); put("footNote", t.footNote)
                    put("templateId", t.templateId); put("createdAtMillis", t.createdAtMillis)
                }
            }))
            put("payments", JSONArray(dao.getAllPaymentsOnce().map { p ->
                JSONObject().apply {
                    put("id", p.id); put("partyType", p.partyType); put("partyId", p.partyId)
                    put("partyName", p.partyName); put("transactionId", p.transactionId)
                    put("transactionNumber", p.transactionNumber); put("allocationsJson", p.allocationsJson)
                    put("accountName", p.accountName); put("paymentType", p.paymentType)
                    put("amount", p.amount); put("dateMillis", p.dateMillis); put("notes", p.notes)
                    put("createdAtMillis", p.createdAtMillis)
                }
            }))
            put("returns", JSONArray(dao.getAllReturnsOnce().map { r ->
                JSONObject().apply {
                    put("id", r.id); put("returnType", r.returnType); put("returnNumber", r.returnNumber)
                    put("originalTxId", r.originalTxId); put("originalDocNumber", r.originalDocNumber)
                    put("partyId", r.partyId); put("partyName", r.partyName)
                    put("dateMillis", r.dateMillis); put("itemsJson", r.itemsJson)
                    put("totalAmount", r.totalAmount); put("settlementMode", r.settlementMode)
                    put("accountName", r.accountName); put("notes", r.notes)
                    put("createdAtMillis", r.createdAtMillis)
                }
            }))
            put("expenses", JSONArray(dao.getAllExpensesOnce().map { e ->
                JSONObject().apply {
                    put("id", e.id); put("category", e.category); put("dateMillis", e.dateMillis)
                    put("amount", e.amount); put("accountName", e.accountName); put("description", e.description)
                    put("createdAtMillis", e.createdAtMillis)
                }
            }))
        }
        return root.toString()
    }

    suspend fun restoreFromBackupJson(json: String): Result<Int> = runCatching {
        val root = JSONObject(json)
        val now = System.currentTimeMillis()
        var restored = 0
        dao.runInTransaction {
            root.optString("settings").takeIf { it.isNotBlank() }?.let {
                prefs.saveBusinessSettings(PreferencesManager.parseBusinessSettings(it))
            }
            val partiesArr = root.optJSONArray("parties")
            if (partiesArr != null) {
                val list = (0 until partiesArr.length()).map { i ->
                    val o = partiesArr.getJSONObject(i)
                    PartyEntity(
                        id = o.getString("id"), partyType = o.getString("partyType"), name = o.getString("name"),
                        phone = o.optString("phone"), address = o.optString("address"),
                        openingBalance = o.optDouble("openingBalance", 0.0), currentBalance = o.optDouble("currentBalance", 0.0),
                        active = o.optBoolean("active", true), notes = o.optString("notes"),
                        updatedByUid = currentUserId, version = 2L, deleted = false, syncPending = true,
                        createdAtMillis = o.optLong("createdAtMillis", now), updatedAtMillis = now
                    )
                }
                dao.upsertParties(list)
                restored += list.size
            }
            val prodArr = root.optJSONArray("products")
            if (prodArr != null) {
                val list = (0 until prodArr.length()).map { i ->
                    val o = prodArr.getJSONObject(i)
                    ProductEntity(
                        id = o.getString("id"), name = o.getString("name"), code = o.optString("code"),
                        category = o.optString("category"), imageUri = o.optString("imageUri"),
                        saleRate = o.optDouble("saleRate", 0.0), purchaseRate = o.optDouble("purchaseRate", 0.0),
                        stockQty = o.optDouble("stockQty", 0.0), minStockQty = o.optDouble("minStockQty", 5.0),
                        variantType = o.optString("variantType", VariantType.NONE.name),
                        variantsJson = o.optString("variantsJson", "[]"), active = o.optBoolean("active", true),
                        updatedByUid = currentUserId, version = 2L, deleted = false, syncPending = true,
                        createdAtMillis = o.optLong("createdAtMillis", now), updatedAtMillis = now
                    )
                }
                dao.upsertProducts(list)
                restored += list.size
            }
            val txArr = root.optJSONArray("transactions")
            if (txArr != null) {
                val list = (0 until txArr.length()).map { i ->
                    val o = txArr.getJSONObject(i)
                    TransactionEntity(
                        id = o.getString("id"), docType = o.getString("docType"), docNumber = o.getString("docNumber"),
                        dateMillis = o.optLong("dateMillis", now), dueDateMillis = o.optLong("dueDateMillis", now),
                        partyId = o.optString("partyId"), partyName = o.optString("partyName"),
                        partyPhone = o.optString("partyPhone"), partyAddress = o.optString("partyAddress"),
                        itemsJson = o.optString("itemsJson", "[]"), subtotal = o.optDouble("subtotal", 0.0),
                        discountType = o.optString("discountType", DiscountType.FIXED.name),
                        discountValue = o.optDouble("discountValue", 0.0), discountAmount = o.optDouble("discountAmount", 0.0),
                        taxPercent = o.optDouble("taxPercent", 0.0), taxAmount = o.optDouble("taxAmount", 0.0),
                        shippingCharge = o.optDouble("shippingCharge", 0.0),
                        includePreviousBalance = o.optBoolean("includePreviousBalance", false),
                        previousBalance = o.optDouble("previousBalance", 0.0),
                        grandTotal = o.optDouble("grandTotal", 0.0), netPayable = o.optDouble("netPayable", 0.0),
                        paidAmount = o.optDouble("paidAmount", 0.0), remainingBalance = o.optDouble("remainingBalance", 0.0),
                        status = o.optString("status", DocStatus.PENDING.name), headNote = o.optString("headNote"),
                        footNote = o.optString("footNote"), templateId = o.optString("templateId", "a4_full"),
                        createdByUid = currentUserId, createdByName = currentUserName, updatedByUid = currentUserId,
                        version = 2L, deleted = false, syncPending = true,
                        createdAtMillis = o.optLong("createdAtMillis", now), updatedAtMillis = now
                    )
                }
                dao.upsertTransactions(list)
                restored += list.size
            }
            val payArr = root.optJSONArray("payments")
            if (payArr != null) {
                val list = (0 until payArr.length()).map { i ->
                    val o = payArr.getJSONObject(i)
                    PaymentEntity(
                        id = o.getString("id"), partyType = o.getString("partyType"),
                        partyId = o.optString("partyId"), partyName = o.optString("partyName"),
                        transactionId = o.optString("transactionId"), transactionNumber = o.optString("transactionNumber"),
                        allocationsJson = o.optString("allocationsJson", "[]"),
                        accountName = o.optString("accountName", "Cash"),
                        paymentType = o.optString("paymentType", PaymentType.PAYMENT.name),
                        amount = o.optDouble("amount", 0.0), dateMillis = o.optLong("dateMillis", now),
                        notes = o.optString("notes"), createdByUid = currentUserId, createdByName = currentUserName,
                        updatedByUid = currentUserId, version = 2L, deleted = false, syncPending = true,
                        createdAtMillis = o.optLong("createdAtMillis", now), updatedAtMillis = now
                    )
                }
                dao.upsertPayments(list)
                restored += list.size
            }
            val expArr = root.optJSONArray("expenses")
            if (expArr != null) {
                val list = (0 until expArr.length()).map { i ->
                    val o = expArr.getJSONObject(i)
                    ExpenseEntity(
                        id = o.getString("id"), category = o.optString("category", "General"),
                        dateMillis = o.optLong("dateMillis", now), amount = o.optDouble("amount", 0.0),
                        accountName = o.optString("accountName", "Cash"), description = o.optString("description"),
                        createdByUid = currentUserId, updatedByUid = currentUserId, version = 2L, deleted = false,
                        syncPending = true, createdAtMillis = o.optLong("createdAtMillis", now), updatedAtMillis = now
                    )
                }
                dao.upsertExpenses(list)
                restored += list.size
            }
        }
        prefs.setBackupMeta(now, "Restored $restored records")
        triggerAutoSyncIfEnabled()
        restored
    }

    // --- INTERNAL TRANSACTION HELPERS ---
    private suspend fun recalculatePartyBalanceInternal(partyId: String) {
        val party = dao.getPartyById(partyId)?.toDomain() ?: return
        val txs = dao.getTransactionsForParty(partyId).map { it.toDomain() }
        val pays = dao.getPaymentsForParty(partyId).map { it.toDomain() }
        val rets = dao.getReturnsForParty(partyId).map { it.toDomain() }
        val balance = AccountingEngine.calculatePartyBalance(party, txs, pays, rets)
        dao.updatePartyBalance(partyId, balance, System.currentTimeMillis())
    }

    private suspend fun refreshTransactionPaidState(txId: String) {
        val tx = dao.getTransactionById(txId)?.toDomain() ?: return
        val pays = dao.getPaymentsForParty(tx.partyId).map { it.toDomain() }
        val paid = AccountingEngine.calculatePaidAmountForTransaction(txId, pays)
        val totals = AccountingEngine.calculateTransactionTotals(
            docType = tx.docType,
            items = tx.items,
            discountType = tx.discountType,
            discountValue = tx.discountValue,
            taxPercent = tx.taxPercent,
            shippingCharge = tx.shippingCharge,
            includePreviousBalance = tx.includePreviousBalance,
            previousBalance = tx.previousBalance,
            paidAmount = paid,
            explicitStatus = if (tx.status == DocStatus.RETURNED || tx.status == DocStatus.RECEIVED) tx.status else null
        )
        dao.upsertTransaction(
            tx.copy(
                paidAmount = paid,
                remainingBalance = totals.remainingBalance,
                status = totals.status,
                version = tx.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            ).toEntity()
        )
    }

    private suspend fun applyStockDeltaForTransaction(
        oldTx: BusinessTransaction?,
        newTx: BusinessTransaction?,
        negativeStockAllowed: Boolean
    ) {
        // Reverse oldTx impact, then apply newTx impact
        if (oldTx != null && oldTx.docType != DocType.ESTIMATE) {
            val reverseSign = if (oldTx.docType == DocType.INVOICE) 1.0 else -1.0
            oldTx.items.forEach { item ->
                if (item.productId.isNotBlank() && item.qty > 0) {
                    adjustProductStockRaw(item.productId, item.variantId, reverseSign * item.qty, true)
                }
            }
        }
        if (newTx != null && newTx.docType != DocType.ESTIMATE) {
            val applySign = if (newTx.docType == DocType.INVOICE) -1.0 else 1.0
            newTx.items.forEach { item ->
                if (item.productId.isNotBlank() && item.qty > 0) {
                    adjustProductStockRaw(item.productId, item.variantId, applySign * item.qty, negativeStockAllowed)
                }
            }
        }
    }

    private suspend fun adjustProductStockRaw(
        productId: String,
        variantId: String,
        delta: Double,
        negativeStockAllowed: Boolean
    ) {
        val prod = dao.getProductById(productId)?.toDomain() ?: return
        val updated = if (variantId.isNotBlank() && prod.variants.isNotEmpty()) {
            val nextVars = prod.variants.map { v ->
                if (v.id == variantId) {
                    val nextQty = AccountingEngine.round2(v.stockQty + delta)
                    if (!negativeStockAllowed && nextQty < 0) {
                        throw IllegalStateException("Insufficient stock for ${prod.name} (${v.label})")
                    }
                    v.copy(stockQty = nextQty)
                } else v
            }
            prod.copy(
                variants = nextVars,
                stockQty = AccountingEngine.round2(nextVars.sumOf { it.stockQty }),
                version = prod.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            )
        } else {
            val nextQty = AccountingEngine.round2(prod.stockQty + delta)
            if (!negativeStockAllowed && nextQty < 0) {
                throw IllegalStateException("Insufficient stock for ${prod.name}")
            }
            prod.copy(
                stockQty = nextQty,
                version = prod.version + 1L,
                syncPending = true,
                updatedByUid = currentUserId,
                updatedAtMillis = System.currentTimeMillis()
            )
        }
        dao.upsertProduct(updated.toEntity())
    }
}
