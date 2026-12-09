package com.example.data.sync

import android.content.Context
import android.os.Build
import com.example.R
import com.example.data.local.*
import com.example.data.local.EntityMappers.toDomain
import com.example.data.local.EntityMappers.toEntity
import com.example.data.model.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

data class SyncSummaryResult(
    val pushedCount: Int,
    val pulledCount: Int,
    val conflictResolvedCount: Int,
    val workspaceId: String,
    val isAdmin: Boolean
)

class FirestoreSyncRepository(
    private val db: FirebaseFirestore,
    private val dao: AppDao,
    private val prefs: PreferencesManager,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context, dao: AppDao, prefs: PreferencesManager) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        dao = dao,
        prefs = prefs
    )

    private fun requireUid(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In required before cloud sync.")
    }

    private fun currentEmailLower(): String {
        return auth.currentUser?.email?.trim()?.lowercase() ?: ""
    }

    /**
     * Resolves or initializes the user's Workspace (either as Admin owner or as an invited Worker).
     * Enforces the 4-device / 1-Admin + 3-Workers limit.
     */
    suspend fun ensureWorkspace(): Result<WorkspaceDoc> = try {
        val uid = requireUid()
        val email = currentEmailLower()
        val wsCol = db.collection("workspaces")

        // 1. Check if invited as a worker by verified email
        val invitedSnap = if (email.isNotBlank()) {
            wsCol.whereArrayContains("workerEmails", email).get().await()
        } else null
        val invitedDoc = invitedSnap?.documents?.firstOrNull()

        if (invitedDoc != null) {
            val ws = invitedDoc.toObject(WorkspaceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: WorkspaceDoc(id = invitedDoc.id)
            if (uid !in ws.memberUids) {
                if (ws.memberUids.size >= 4) {
                    return Result.failure(IllegalStateException("Workspace device/member limit (4) reached."))
                }
                val updatedMembers = (ws.memberUids + uid).distinct().take(4)
                wsCol.document(invitedDoc.id).update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            prefs.setActiveWorkspaceId(invitedDoc.id)
            Result.success(ws.copy(id = invitedDoc.id))
        } else {
            // 2. Check existing workspace where user is already a member or owner
            val memberSnap = wsCol.whereArrayContains("memberUids", uid).get().await()
            val existingDoc = memberSnap.documents.firstOrNull()
            if (existingDoc != null) {
                val ws = existingDoc.toObject(WorkspaceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: WorkspaceDoc(id = existingDoc.id)
                prefs.setActiveWorkspaceId(existingDoc.id)
                Result.success(ws.copy(id = existingDoc.id))
            } else {
                // 3. Create Admin workspace keyed by uid
                val businessName = prefs.getBusinessSettingsOnce().businessName.ifBlank { "MBA TRADER" }.take(120)
                val wsRef = wsCol.document(uid)
                val payload = mapOf(
                    "ownerUid" to uid,
                    "ownerEmail" to email.take(160),
                    "businessName" to businessName,
                    "memberUids" to listOf(uid),
                    "workerEmails" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                wsRef.set(payload).await()
                prefs.setActiveWorkspaceId(uid)
                Result.success(
                    WorkspaceDoc(
                        id = uid,
                        ownerUid = uid,
                        ownerEmail = email,
                        businessName = businessName,
                        memberUids = listOf(uid),
                        workerEmails = emptyList()
                    )
                )
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "workspaces")
        Result.failure(e)
    }

    /**
     * Full bidirectional conflict-resolved synchronization with live 1..100% progress updates.
     */
    suspend fun syncNow(onProgress: (Int) -> Unit = {}): Result<SyncSummaryResult> = try {
        val uid = requireUid()
        val emailLower = currentEmailLower()
        onProgress(5)

        val ws = ensureWorkspace().getOrThrow()
        val workspaceId = ws.id.ifBlank { uid }
        val isAdmin = ws.ownerUid == uid || workspaceId == uid
        val memberUids = (ws.memberUids + uid).distinct().take(4)
        val memberEmails = (listOf(ws.ownerEmail.lowercase()) + ws.workerEmails.map { it.lowercase() } + emailLower)
            .filter { it.isNotBlank() }
            .distinct()
            .take(4)

        val wsRef = db.collection("workspaces").document(workspaceId)
        val deviceId = prefs.getOrCreateDeviceId()

        onProgress(15)

        // Register / update this Android phone in devices subcollection (max 4 phones)
        val devicePayloadCreate = mapOf(
            "workspaceId" to workspaceId,
            "memberUids" to memberUids,
            "memberEmails" to memberEmails,
            "deviceName" to "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(80).ifBlank { "Android Phone" },
            "model" to Build.MODEL.take(80),
            "userUid" to uid,
            "userEmail" to emailLower.take(160),
            "role" to if (isAdmin) "ADMIN" else "WORKER",
            "lastSyncMillis" to System.currentTimeMillis(),
            "active" to true,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val devicePayloadUpdate = devicePayloadCreate.filterKeys { it != "createdAt" }
        upsertWithCreatedAtGuard(wsRef.collection("devices").document(deviceId), devicePayloadCreate, devicePayloadUpdate)

        var pushed = 0
        var pulled = 0
        var conflicts = 0

        // Helper for listing subcollections respecting rules (Owner unfiltered, Worker filtered by memberEmails)
        suspend fun fetchSubcollection(colName: String): List<DocumentSnapshot> {
            val col = wsRef.collection(colName)
            val query = if (workspaceId == uid) {
                col
            } else {
                col.whereArrayContains("memberEmails", emailLower)
            }
            return query.get().await().documents
        }

        // --- 1. CUSTOMERS & VENDORS (parties) ---
        onProgress(25)
        val localParties = dao.getAllPartiesIncludingDeleted().associateBy { it.id }.toMutableMap()
        val remoteCustomers = fetchSubcollection("customers")
        val remoteVendors = fetchSubcollection("vendors")
        val remotePartyMap = (remoteCustomers + remoteVendors).associateBy { it.id }

        // Push pending local parties
        for (p in localParties.values.filter { it.syncPending }) {
            val colName = if (p.partyType == PartyType.CUSTOMER.name) "customers" else "vendors"
            val remote = remotePartyMap[p.id]
            val remoteVer = remote?.getLong("version") ?: 0L
            val remoteUpdated = remote?.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
            if (remote != null && remoteVer > p.version && remoteUpdated > p.updatedAtMillis) {
                // Remote wins conflict
                conflicts++
                continue
            }
            val nextVer = maxOf(p.version, remoteVer) + 1L
            val base = partyToMap(p.copy(version = nextVer, updatedByUid = uid), workspaceId, memberUids, memberEmails)
            upsertWithCreatedAtGuard(wsRef.collection(colName).document(p.id), base + ("createdAt" to FieldValue.serverTimestamp()), base)
            dao.upsertParty(p.copy(syncPending = false, version = nextVer))
            pushed++
        }
        // Pull remote parties
        val partiesToSave = mutableListOf<PartyEntity>()
        for (doc in (remoteCustomers + remoteVendors)) {
            val local = localParties[doc.id]
            val remoteVer = doc.getLong("version") ?: 1L
            if (local == null || (!local.syncPending && remoteVer >= local.version)) {
                val pType = if (doc.reference.parent.id == "customers") PartyType.CUSTOMER.name else PartyType.VENDOR.name
                partiesToSave += PartyEntity(
                    id = doc.id,
                    partyType = pType,
                    name = (doc.getString("name") ?: "Shop").take(120),
                    phone = doc.getString("phone") ?: "",
                    address = doc.getString("address") ?: "",
                    openingBalance = doc.getDouble("openingBalance") ?: 0.0,
                    currentBalance = doc.getDouble("currentBalance") ?: 0.0,
                    active = doc.getBoolean("active") ?: true,
                    notes = doc.getString("notes") ?: "",
                    updatedByUid = doc.getString("updatedByUid") ?: uid,
                    version = remoteVer,
                    deleted = doc.getBoolean("deleted") ?: false,
                    syncPending = false,
                    createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
                    updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                )
                pulled++
            }
        }
        if (partiesToSave.isNotEmpty()) dao.upsertParties(partiesToSave)

        // --- 2. PRODUCTS ---
        onProgress(40)
        val localProducts = dao.getAllProductsIncludingDeleted().associateBy { it.id }
        val remoteProducts = fetchSubcollection("products")
        val remoteProdMap = remoteProducts.associateBy { it.id }

        for (prod in localProducts.values.filter { it.syncPending }) {
            val remote = remoteProdMap[prod.id]
            val remoteVer = remote?.getLong("version") ?: 0L
            if (remote != null && remoteVer > prod.version) {
                conflicts++
                continue
            }
            val nextVer = maxOf(prod.version, remoteVer) + 1L
            val base = productToMap(prod.copy(version = nextVer, updatedByUid = uid), workspaceId, memberUids, memberEmails)
            upsertWithCreatedAtGuard(wsRef.collection("products").document(prod.id), base + ("createdAt" to FieldValue.serverTimestamp()), base)
            dao.upsertProduct(prod.copy(syncPending = false, version = nextVer))
            pushed++
        }
        val productsToSave = mutableListOf<ProductEntity>()
        for (doc in remoteProducts) {
            val local = localProducts[doc.id]
            val remoteVer = doc.getLong("version") ?: 1L
            if (local == null || (!local.syncPending && remoteVer >= local.version)) {
                val variantsRaw = (doc.get("variants") as? List<*>) ?: emptyList<Any>()
                val variants = variantsRaw.mapNotNull { item ->
                    val m = item as? Map<*, *> ?: return@mapNotNull null
                    ProductVariant(
                        id = m["id"] as? String ?: "",
                        label = m["label"] as? String ?: "",
                        saleRate = (m["saleRate"] as? Number)?.toDouble() ?: 0.0,
                        purchaseRate = (m["purchaseRate"] as? Number)?.toDouble() ?: 0.0,
                        stockQty = (m["stockQty"] as? Number)?.toDouble() ?: 0.0
                    )
                }
                productsToSave += ProductEntity(
                    id = doc.id,
                    name = doc.getString("name") ?: "Product",
                    code = doc.getString("code") ?: "",
                    category = doc.getString("category") ?: "",
                    imageUri = doc.getString("imageUri") ?: "",
                    saleRate = doc.getDouble("saleRate") ?: 0.0,
                    purchaseRate = doc.getDouble("purchaseRate") ?: 0.0,
                    stockQty = doc.getDouble("stockQty") ?: 0.0,
                    minStockQty = doc.getDouble("minStockQty") ?: 5.0,
                    variantType = doc.getString("variantType") ?: VariantType.NONE.name,
                    variantsJson = EntityMappers.variantsToJson(variants),
                    active = doc.getBoolean("active") ?: true,
                    updatedByUid = doc.getString("updatedByUid") ?: uid,
                    version = remoteVer,
                    deleted = doc.getBoolean("deleted") ?: false,
                    syncPending = false,
                    createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
                    updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                )
                pulled++
            }
        }
        if (productsToSave.isNotEmpty()) dao.upsertProducts(productsToSave)

        // --- 3. TRANSACTIONS (Invoices, Estimates, Purchases) ---
        onProgress(55)
        val localTxs = dao.getAllTransactionsIncludingDeleted().associateBy { it.id }
        val remoteTxs = fetchSubcollection("transactions")
        val remoteTxMap = remoteTxs.associateBy { it.id }

        for (tx in localTxs.values.filter { it.syncPending }) {
            val remote = remoteTxMap[tx.id]
            val remoteVer = remote?.getLong("version") ?: 0L
            if (remote != null && remoteVer > tx.version) {
                conflicts++
                continue
            }
            val nextVer = maxOf(tx.version, remoteVer) + 1L
            val base = txToMap(tx.copy(version = nextVer, updatedByUid = uid), workspaceId, memberUids, memberEmails, uid)
            upsertWithCreatedAtGuard(wsRef.collection("transactions").document(tx.id), base + ("createdAt" to FieldValue.serverTimestamp()), base)
            dao.upsertTransaction(tx.copy(syncPending = false, version = nextVer))
            pushed++
        }
        val txsToSave = mutableListOf<TransactionEntity>()
        for (doc in remoteTxs) {
            val local = localTxs[doc.id]
            val remoteVer = doc.getLong("version") ?: 1L
            if (local == null || (!local.syncPending && remoteVer >= local.version)) {
                val itemsRaw = (doc.get("items") as? List<*>) ?: emptyList<Any>()
                val items = itemsRaw.mapIndexedNotNull { idx, item ->
                    val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
                    LineItem(
                        lineId = m["lineId"] as? String ?: "",
                        productId = m["productId"] as? String ?: "",
                        productName = m["productName"] as? String ?: "",
                        variantId = m["variantId"] as? String ?: "",
                        variantLabel = m["variantLabel"] as? String ?: "",
                        qty = (m["qty"] as? Number)?.toDouble() ?: 0.0,
                        rate = (m["rate"] as? Number)?.toDouble() ?: 0.0,
                        purchaseRate = (m["purchaseRate"] as? Number)?.toDouble() ?: 0.0,
                        lineTotal = (m["lineTotal"] as? Number)?.toDouble() ?: 0.0,
                        sortOrder = (m["sortOrder"] as? Number)?.toInt() ?: idx
                    )
                }
                txsToSave += TransactionEntity(
                    id = doc.id,
                    docType = doc.getString("docType") ?: DocType.INVOICE.name,
                    docNumber = doc.getString("docNumber") ?: "INV-0001",
                    dateMillis = (doc.get("dateMillis") as? Number)?.toLong() ?: System.currentTimeMillis(),
                    dueDateMillis = (doc.get("dueDateMillis") as? Number)?.toLong() ?: System.currentTimeMillis(),
                    partyId = doc.getString("partyId") ?: "",
                    partyName = doc.getString("partyName") ?: "",
                    partyPhone = doc.getString("partyPhone") ?: "",
                    partyAddress = doc.getString("partyAddress") ?: "",
                    itemsJson = EntityMappers.lineItemsToJson(items),
                    subtotal = doc.getDouble("subtotal") ?: 0.0,
                    discountType = doc.getString("discountType") ?: DiscountType.FIXED.name,
                    discountValue = doc.getDouble("discountValue") ?: 0.0,
                    discountAmount = doc.getDouble("discountAmount") ?: 0.0,
                    taxPercent = doc.getDouble("taxPercent") ?: 0.0,
                    taxAmount = doc.getDouble("taxAmount") ?: 0.0,
                    shippingCharge = doc.getDouble("shippingCharge") ?: 0.0,
                    includePreviousBalance = doc.getBoolean("includePreviousBalance") ?: false,
                    previousBalance = doc.getDouble("previousBalance") ?: 0.0,
                    grandTotal = doc.getDouble("grandTotal") ?: 0.0,
                    netPayable = doc.getDouble("netPayable") ?: 0.0,
                    paidAmount = doc.getDouble("paidAmount") ?: 0.0,
                    remainingBalance = doc.getDouble("remainingBalance") ?: 0.0,
                    status = doc.getString("status") ?: DocStatus.PENDING.name,
                    headNote = doc.getString("headNote") ?: "",
                    footNote = doc.getString("footNote") ?: "",
                    templateId = doc.getString("templateId") ?: "a4_full",
                    createdByUid = doc.getString("createdByUid") ?: uid,
                    createdByName = doc.getString("createdByName") ?: "",
                    updatedByUid = doc.getString("updatedByUid") ?: uid,
                    version = remoteVer,
                    deleted = doc.getBoolean("deleted") ?: false,
                    syncPending = false,
                    createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
                    updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                )
                pulled++
            }
        }
        if (txsToSave.isNotEmpty()) dao.upsertTransactions(txsToSave)

        // --- 4. PAYMENTS ---
        onProgress(70)
        val localPayments = dao.getAllPaymentsIncludingDeleted().associateBy { it.id }
        val remotePayments = fetchSubcollection("payments")
        val remotePayMap = remotePayments.associateBy { it.id }

        for (pay in localPayments.values.filter { it.syncPending }) {
            val remote = remotePayMap[pay.id]
            val remoteVer = remote?.getLong("version") ?: 0L
            if (remote != null && remoteVer > pay.version) {
                conflicts++
                continue
            }
            val nextVer = maxOf(pay.version, remoteVer) + 1L
            val base = paymentToMap(pay.copy(version = nextVer, updatedByUid = uid), workspaceId, memberUids, memberEmails, uid)
            upsertWithCreatedAtGuard(wsRef.collection("payments").document(pay.id), base + ("createdAt" to FieldValue.serverTimestamp()), base)
            dao.upsertPayment(pay.copy(syncPending = false, version = nextVer))
            pushed++
        }
        val paymentsToSave = mutableListOf<PaymentEntity>()
        for (doc in remotePayments) {
            val local = localPayments[doc.id]
            val remoteVer = doc.getLong("version") ?: 1L
            if (local == null || (!local.syncPending && remoteVer >= local.version)) {
                val allocsRaw = (doc.get("allocations") as? List<*>) ?: emptyList<Any>()
                val allocs = allocsRaw.mapNotNull { item ->
                    val m = item as? Map<*, *> ?: return@mapNotNull null
                    PaymentAllocation(
                        transactionId = m["transactionId"] as? String ?: "",
                        docNumber = m["docNumber"] as? String ?: "",
                        amount = (m["amount"] as? Number)?.toDouble() ?: 0.0
                    )
                }
                paymentsToSave += PaymentEntity(
                    id = doc.id,
                    partyType = doc.getString("partyType") ?: PartyType.CUSTOMER.name,
                    partyId = doc.getString("partyId") ?: "",
                    partyName = doc.getString("partyName") ?: "",
                    transactionId = doc.getString("transactionId") ?: "",
                    transactionNumber = doc.getString("transactionNumber") ?: "",
                    allocationsJson = EntityMappers.allocationsToJson(allocs),
                    accountName = doc.getString("accountName") ?: "Cash",
                    paymentType = doc.getString("paymentType") ?: PaymentType.PAYMENT.name,
                    amount = doc.getDouble("amount") ?: 0.0,
                    dateMillis = (doc.get("dateMillis") as? Number)?.toLong() ?: System.currentTimeMillis(),
                    notes = doc.getString("notes") ?: "",
                    createdByUid = doc.getString("createdByUid") ?: uid,
                    createdByName = doc.getString("createdByName") ?: "",
                    updatedByUid = doc.getString("updatedByUid") ?: uid,
                    version = remoteVer,
                    deleted = doc.getBoolean("deleted") ?: false,
                    syncPending = false,
                    createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
                    updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                )
                pulled++
            }
        }
        if (paymentsToSave.isNotEmpty()) dao.upsertPayments(paymentsToSave)

        // --- 5. RETURNS & EXPENSES & SUMMARY ---
        onProgress(82)
        val localReturns = dao.getAllReturnsIncludingDeleted().associateBy { it.id }
        val remoteReturns = fetchSubcollection("returns")
        for (ret in localReturns.values.filter { it.syncPending }) {
            val nextVer = ret.version + 1L
            val base = returnToMap(ret.copy(version = nextVer, updatedByUid = uid), workspaceId, memberUids, memberEmails, uid)
            upsertWithCreatedAtGuard(wsRef.collection("returns").document(ret.id), base + ("createdAt" to FieldValue.serverTimestamp()), base)
            dao.upsertReturn(ret.copy(syncPending = false, version = nextVer))
            pushed++
        }
        val returnsToSave = mutableListOf<ReturnEntity>()
        for (doc in remoteReturns) {
            val local = localReturns[doc.id]
            val remoteVer = doc.getLong("version") ?: 1L
            if (local == null || (!local.syncPending && remoteVer >= local.version)) {
                val itemsRaw = (doc.get("items") as? List<*>) ?: emptyList<Any>()
                val items = itemsRaw.mapNotNull { item ->
                    val m = item as? Map<*, *> ?: return@mapNotNull null
                    ReturnLineItem(
                        productId = m["productId"] as? String ?: "",
                        productName = m["productName"] as? String ?: "",
                        variantId = m["variantId"] as? String ?: "",
                        variantLabel = m["variantLabel"] as? String ?: "",
                        returnedQty = (m["returnedQty"] as? Number)?.toDouble() ?: 0.0,
                        rate = (m["rate"] as? Number)?.toDouble() ?: 0.0,
                        purchaseRate = (m["purchaseRate"] as? Number)?.toDouble() ?: 0.0,
                        lineTotal = (m["lineTotal"] as? Number)?.toDouble() ?: 0.0
                    )
                }
                returnsToSave += ReturnEntity(
                    id = doc.id,
                    returnType = doc.getString("returnType") ?: ReturnType.SALE_RETURN.name,
                    returnNumber = doc.getString("returnNumber") ?: "RET-001",
                    originalTxId = doc.getString("originalTxId") ?: "",
                    originalDocNumber = doc.getString("originalDocNumber") ?: "",
                    partyId = doc.getString("partyId") ?: "",
                    partyName = doc.getString("partyName") ?: "",
                    dateMillis = (doc.get("dateMillis") as? Number)?.toLong() ?: System.currentTimeMillis(),
                    itemsJson = EntityMappers.returnItemsToJson(items),
                    totalAmount = doc.getDouble("totalAmount") ?: 0.0,
                    settlementMode = doc.getString("settlementMode") ?: SettlementMode.BALANCE_ADJUST.name,
                    accountName = doc.getString("accountName") ?: "Cash",
                    notes = doc.getString("notes") ?: "",
                    createdByUid = doc.getString("createdByUid") ?: uid,
                    updatedByUid = doc.getString("updatedByUid") ?: uid,
                    version = remoteVer,
                    deleted = doc.getBoolean("deleted") ?: false,
                    syncPending = false,
                    createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
                    updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                )
                pulled++
            }
        }
        if (returnsToSave.isNotEmpty()) dao.upsertReturns(returnsToSave)

        val localExpenses = dao.getAllExpensesIncludingDeleted().associateBy { it.id }
        val remoteExpenses = fetchSubcollection("expenses")
        for (exp in localExpenses.values.filter { it.syncPending }) {
            val nextVer = exp.version + 1L
            val base = expenseToMap(exp.copy(version = nextVer, updatedByUid = uid), workspaceId, memberUids, memberEmails, uid)
            upsertWithCreatedAtGuard(wsRef.collection("expenses").document(exp.id), base + ("createdAt" to FieldValue.serverTimestamp()), base)
            dao.upsertExpense(exp.copy(syncPending = false, version = nextVer))
            pushed++
        }
        val expensesToSave = mutableListOf<ExpenseEntity>()
        for (doc in remoteExpenses) {
            val local = localExpenses[doc.id]
            val remoteVer = doc.getLong("version") ?: 1L
            if (local == null || (!local.syncPending && remoteVer >= local.version)) {
                expensesToSave += ExpenseEntity(
                    id = doc.id,
                    category = doc.getString("category") ?: "General",
                    dateMillis = (doc.get("dateMillis") as? Number)?.toLong() ?: System.currentTimeMillis(),
                    amount = doc.getDouble("amount") ?: 0.0,
                    accountName = doc.getString("accountName") ?: "Cash",
                    description = doc.getString("description") ?: "",
                    createdByUid = doc.getString("createdByUid") ?: uid,
                    updatedByUid = doc.getString("updatedByUid") ?: uid,
                    version = remoteVer,
                    deleted = doc.getBoolean("deleted") ?: false,
                    syncPending = false,
                    createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
                    updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                )
                pulled++
            }
        }
        if (expensesToSave.isNotEmpty()) dao.upsertExpenses(expensesToSave)

        // --- 6. DEVICES, WORKERS, ACTIVITY LOGS ---
        onProgress(92)
        for (log in dao.getPendingActivityLogs()) {
            val logMap = mapOf(
                "workspaceId" to workspaceId,
                "memberUids" to memberUids,
                "memberEmails" to memberEmails,
                "actorUid" to uid,
                "actorName" to log.actorName.take(80),
                "actionType" to log.actionType.ifBlank { "ACTION" }.take(40),
                "entityType" to log.entityType.ifBlank { "RECORD" }.take(40),
                "entityId" to log.entityId.take(128),
                "summary" to log.summary.take(300),
                "timestampMillis" to log.timestampMillis,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            wsRef.collection("activityLogs").document(log.id).set(logMap).await()
            dao.upsertActivityLog(log.copy(syncPending = false))
        }

        val remoteDevices = fetchSubcollection("devices").map { doc ->
            DeviceEntity(
                id = doc.id,
                deviceName = doc.getString("deviceName") ?: "Android Device",
                model = doc.getString("model") ?: "",
                userUid = doc.getString("userUid") ?: "",
                userEmail = doc.getString("userEmail") ?: "",
                role = doc.getString("role") ?: "WORKER",
                lastSyncMillis = (doc.get("lastSyncMillis") as? Number)?.toLong() ?: 0L,
                active = doc.getBoolean("active") ?: true
            )
        }
        if (remoteDevices.isNotEmpty()) dao.upsertDevices(remoteDevices)

        val remoteWorkers = fetchSubcollection("workers").map { doc ->
            WorkerEntity(
                id = doc.id,
                email = doc.getString("email") ?: "",
                displayName = doc.getString("displayName") ?: "",
                uid = doc.getString("uid") ?: "",
                role = doc.getString("role") ?: "WORKER",
                canCreateInvoice = doc.getBoolean("canCreateInvoice") ?: true,
                canEditInvoice = doc.getBoolean("canEditInvoice") ?: true,
                canDeleteInvoice = doc.getBoolean("canDeleteInvoice") ?: false,
                canCreatePurchase = doc.getBoolean("canCreatePurchase") ?: true,
                canEditPurchase = doc.getBoolean("canEditPurchase") ?: true,
                canAddPayment = doc.getBoolean("canAddPayment") ?: true,
                canManageProducts = doc.getBoolean("canManageProducts") ?: true,
                canViewReports = doc.getBoolean("canViewReports") ?: true,
                active = doc.getBoolean("active") ?: true,
                syncPending = false
            )
        }
        if (remoteWorkers.isNotEmpty()) dao.upsertWorkers(remoteWorkers)

        val now = System.currentTimeMillis()
        prefs.setLastSyncMillis(now)
        onProgress(100)

        Result.success(
            SyncSummaryResult(
                pushedCount = pushed,
                pulledCount = pulled,
                conflictResolvedCount = conflicts,
                workspaceId = workspaceId,
                isAdmin = isAdmin
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "workspaces/sync")
        Result.failure(e)
    }

    suspend fun addWorker(worker: WorkerAccount): Result<Unit> = try {
        val uid = requireUid()
        val emailLower = worker.email.trim().lowercase()
        require(emailLower.contains("@")) { "Enter a valid worker Google email address" }
        val ws = ensureWorkspace().getOrThrow()
        val existingWorkers = dao.getWorkersOnce().filter { it.role == "WORKER" }
        if (existingWorkers.size >= 3 && existingWorkers.none { it.email.equals(emailLower, true) }) {
            return Result.failure(IllegalStateException("Maximum 3 Worker accounts allowed (4 devices total with Admin)."))
        }
        val workspaceId = ws.id.ifBlank { uid }
        val updatedEmails = (ws.workerEmails.map { it.lowercase() } + emailLower).distinct().take(3)
        val wsRef = db.collection("workspaces").document(workspaceId)
        wsRef.update(
            mapOf(
                "workerEmails" to updatedEmails,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        val workerId = worker.id.ifBlank { "wrk_${emailLower.hashCode().toString().replace("-", "n")}" }
        val memberUids = (ws.memberUids + uid).distinct().take(4)
        val memberEmails = (listOf(ws.ownerEmail.lowercase()) + updatedEmails).distinct().take(4)
        val wMap = mapOf(
            "workspaceId" to workspaceId,
            "memberUids" to memberUids,
            "memberEmails" to memberEmails,
            "email" to emailLower.take(160),
            "displayName" to worker.displayName.ifBlank { emailLower.substringBefore("@") }.take(80),
            "uid" to worker.uid.take(128),
            "role" to "WORKER",
            "canCreateInvoice" to worker.canCreateInvoice,
            "canEditInvoice" to worker.canEditInvoice,
            "canDeleteInvoice" to worker.canDeleteInvoice,
            "canCreatePurchase" to worker.canCreatePurchase,
            "canEditPurchase" to worker.canEditPurchase,
            "canAddPayment" to worker.canAddPayment,
            "canManageProducts" to worker.canManageProducts,
            "canViewReports" to worker.canViewReports,
            "active" to worker.active,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        upsertWithCreatedAtGuard(wsRef.collection("workers").document(workerId), wMap + ("createdAt" to FieldValue.serverTimestamp()), wMap)
        dao.upsertWorker(worker.copy(id = workerId, email = emailLower).toEntity(syncPending = false))
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "workers")
        Result.failure(e)
    }

    suspend fun removeWorker(worker: WorkerAccount): Result<Unit> = try {
        val uid = requireUid()
        val ws = ensureWorkspace().getOrThrow()
        val workspaceId = ws.id.ifBlank { uid }
        val wsRef = db.collection("workspaces").document(workspaceId)
        val updatedEmails = ws.workerEmails.filterNot { it.equals(worker.email, ignoreCase = true) }
        val updatedUids = if (worker.uid.isNotBlank()) ws.memberUids.filterNot { it == worker.uid } else ws.memberUids
        wsRef.update(
            mapOf(
                "workerEmails" to updatedEmails,
                "memberUids" to updatedUids,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        if (worker.id.isNotBlank()) {
            wsRef.collection("workers").document(worker.id).delete().await()
            dao.deleteWorkerById(worker.id)
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "workers/${worker.id}")
        Result.failure(e)
    }

    suspend fun createCloudBackupCheckpoint(label: String): Result<BackupCheckpoint> = try {
        val uid = requireUid()
        val syncRes = syncNow().getOrThrow()
        val wsRef = db.collection("workspaces").document(syncRes.workspaceId)
        val count = dao.getAllTransactionsOnce().size + dao.getAllProductsOnce().size +
            dao.getAllPartiesOnce().size + dao.getAllPaymentsOnce().size
        val now = System.currentTimeMillis()
        val id = "bak_$now"
        val ws = ensureWorkspace().getOrThrow()
        val memberUids = (ws.memberUids + uid).distinct().take(4)
        val memberEmails = (listOf(ws.ownerEmail.lowercase()) + ws.workerEmails.map { it.lowercase() }).distinct().take(4)
        wsRef.collection("backups").document(id).set(
            mapOf(
                "workspaceId" to syncRes.workspaceId,
                "memberUids" to memberUids,
                "memberEmails" to memberEmails,
                "backupLabel" to label.ifBlank { "Cloud Backup" }.take(120),
                "recordCount" to count,
                "status" to "Completed",
                "createdByUid" to uid,
                "timestampMillis" to now,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        val checkpoint = BackupCheckpoint(
            id = id,
            backupLabel = label,
            recordCount = count,
            status = "Completed",
            createdByUid = uid,
            timestampMillis = now
        )
        dao.upsertBackup(
            BackupCheckpointEntity(
                id = id,
                backupLabel = label,
                recordCount = count,
                status = "Completed",
                createdByUid = uid,
                timestampMillis = now
            )
        )
        prefs.setBackupMeta(now, "Completed ($count records)")
        Result.success(checkpoint)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "backups")
        prefs.setBackupMeta(System.currentTimeMillis(), "Failed: ${e.localizedMessage}")
        Result.failure(e)
    }

    private suspend fun upsertWithCreatedAtGuard(
        docRef: DocumentReference,
        createMap: Map<String, Any>,
        updateMap: Map<String, Any>
    ) {
        val snap = docRef.get().await()
        if (!snap.exists()) {
            docRef.set(createMap).await()
        } else {
            docRef.update(updateMap).await()
        }
    }

    private fun partyToMap(
        p: PartyEntity,
        workspaceId: String,
        memberUids: List<String>,
        memberEmails: List<String>
    ): Map<String, Any> = mapOf(
        "workspaceId" to workspaceId,
        "memberUids" to memberUids,
        "memberEmails" to memberEmails,
        "name" to p.name.ifBlank { "Shop" }.take(120),
        "phone" to p.phone.take(40),
        "address" to p.address.take(240),
        "openingBalance" to p.openingBalance,
        "currentBalance" to p.currentBalance,
        "active" to p.active,
        "notes" to p.notes.take(500),
        "updatedByUid" to p.updatedByUid.ifBlank { workspaceId }.take(128),
        "version" to p.version.coerceAtLeast(1L),
        "deleted" to p.deleted,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun productToMap(
        p: ProductEntity,
        workspaceId: String,
        memberUids: List<String>,
        memberEmails: List<String>
    ): Map<String, Any> {
        val variantsList = EntityMappers.jsonToVariants(p.variantsJson).take(50).map { v ->
            mapOf(
                "id" to v.id,
                "label" to v.label,
                "saleRate" to v.saleRate,
                "purchaseRate" to v.purchaseRate,
                "stockQty" to v.stockQty
            )
        }
        return mapOf(
            "workspaceId" to workspaceId,
            "memberUids" to memberUids,
            "memberEmails" to memberEmails,
            "name" to p.name.ifBlank { "Product" }.take(120),
            "code" to p.code.take(64),
            "category" to p.category.take(60),
            "imageUri" to p.imageUri.take(500),
            "saleRate" to p.saleRate.coerceAtLeast(0.0),
            "purchaseRate" to p.purchaseRate.coerceAtLeast(0.0),
            "stockQty" to p.stockQty,
            "minStockQty" to p.minStockQty,
            "variantType" to p.variantType,
            "variants" to variantsList,
            "active" to p.active,
            "updatedByUid" to p.updatedByUid.ifBlank { workspaceId }.take(128),
            "version" to p.version.coerceAtLeast(1L),
            "deleted" to p.deleted,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    private fun txToMap(
        t: TransactionEntity,
        workspaceId: String,
        memberUids: List<String>,
        memberEmails: List<String>,
        fallbackUid: String
    ): Map<String, Any> {
        val itemsList = EntityMappers.jsonToLineItems(t.itemsJson).take(200).map { l ->
            mapOf(
                "lineId" to l.lineId,
                "productId" to l.productId,
                "productName" to l.productName,
                "variantId" to l.variantId,
                "variantLabel" to l.variantLabel,
                "qty" to l.qty,
                "rate" to l.rate,
                "purchaseRate" to l.purchaseRate,
                "lineTotal" to l.lineTotal,
                "sortOrder" to l.sortOrder
            )
        }
        return mapOf(
            "workspaceId" to workspaceId,
            "memberUids" to memberUids,
            "memberEmails" to memberEmails,
            "docType" to t.docType,
            "docNumber" to t.docNumber.ifBlank { "DOC-001" }.take(40),
            "dateMillis" to t.dateMillis,
            "dueDateMillis" to t.dueDateMillis,
            "partyId" to t.partyId.take(128),
            "partyName" to t.partyName.take(120),
            "partyPhone" to t.partyPhone.take(40),
            "partyAddress" to t.partyAddress.take(240),
            "items" to itemsList,
            "subtotal" to t.subtotal,
            "discountType" to t.discountType,
            "discountValue" to t.discountValue,
            "discountAmount" to t.discountAmount,
            "taxPercent" to t.taxPercent,
            "taxAmount" to t.taxAmount,
            "shippingCharge" to t.shippingCharge,
            "includePreviousBalance" to t.includePreviousBalance,
            "previousBalance" to t.previousBalance,
            "grandTotal" to t.grandTotal,
            "netPayable" to t.netPayable,
            "paidAmount" to t.paidAmount,
            "remainingBalance" to t.remainingBalance,
            "status" to t.status,
            "headNote" to t.headNote.take(500),
            "footNote" to t.footNote.take(500),
            "templateId" to t.templateId.take(64),
            "createdByUid" to t.createdByUid.ifBlank { fallbackUid }.take(128),
            "createdByName" to t.createdByName.take(80),
            "updatedByUid" to t.updatedByUid.ifBlank { fallbackUid }.take(128),
            "version" to t.version.coerceAtLeast(1L),
            "deleted" to t.deleted,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    private fun paymentToMap(
        p: PaymentEntity,
        workspaceId: String,
        memberUids: List<String>,
        memberEmails: List<String>,
        fallbackUid: String
    ): Map<String, Any> {
        val allocs = EntityMappers.jsonToAllocations(p.allocationsJson).take(50).map { a ->
            mapOf("transactionId" to a.transactionId, "docNumber" to a.docNumber, "amount" to a.amount)
        }
        return mapOf(
            "workspaceId" to workspaceId,
            "memberUids" to memberUids,
            "memberEmails" to memberEmails,
            "partyType" to p.partyType,
            "partyId" to p.partyId.ifBlank { "unknown" }.take(128),
            "partyName" to p.partyName.take(120),
            "transactionId" to p.transactionId.take(128),
            "transactionNumber" to p.transactionNumber.take(40),
            "allocations" to allocs,
            "accountName" to p.accountName.ifBlank { "Cash" }.take(60),
            "paymentType" to p.paymentType,
            "amount" to p.amount.coerceAtLeast(0.0),
            "dateMillis" to p.dateMillis,
            "notes" to p.notes.take(500),
            "createdByUid" to p.createdByUid.ifBlank { fallbackUid }.take(128),
            "createdByName" to p.createdByName.take(80),
            "updatedByUid" to p.updatedByUid.ifBlank { fallbackUid }.take(128),
            "version" to p.version.coerceAtLeast(1L),
            "deleted" to p.deleted,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    private fun returnToMap(
        r: ReturnEntity,
        workspaceId: String,
        memberUids: List<String>,
        memberEmails: List<String>,
        fallbackUid: String
    ): Map<String, Any> {
        val items = EntityMappers.jsonToReturnItems(r.itemsJson).take(200).map { i ->
            mapOf(
                "productId" to i.productId,
                "productName" to i.productName,
                "variantId" to i.variantId,
                "variantLabel" to i.variantLabel,
                "returnedQty" to i.returnedQty,
                "rate" to i.rate,
                "purchaseRate" to i.purchaseRate,
                "lineTotal" to i.lineTotal
            )
        }
        return mapOf(
            "workspaceId" to workspaceId,
            "memberUids" to memberUids,
            "memberEmails" to memberEmails,
            "returnType" to r.returnType,
            "returnNumber" to r.returnNumber.ifBlank { "RET-001" }.take(40),
            "originalTxId" to r.originalTxId.ifBlank { "none" }.take(128),
            "originalDocNumber" to r.originalDocNumber.take(40),
            "partyId" to r.partyId.ifBlank { "unknown" }.take(128),
            "partyName" to r.partyName.take(120),
            "dateMillis" to r.dateMillis,
            "items" to items,
            "totalAmount" to r.totalAmount.coerceAtLeast(0.0),
            "settlementMode" to r.settlementMode,
            "accountName" to r.accountName.take(60),
            "notes" to r.notes.take(500),
            "createdByUid" to r.createdByUid.ifBlank { fallbackUid }.take(128),
            "updatedByUid" to r.updatedByUid.ifBlank { fallbackUid }.take(128),
            "version" to r.version.coerceAtLeast(1L),
            "deleted" to r.deleted,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    private fun expenseToMap(
        e: ExpenseEntity,
        workspaceId: String,
        memberUids: List<String>,
        memberEmails: List<String>,
        fallbackUid: String
    ): Map<String, Any> = mapOf(
        "workspaceId" to workspaceId,
        "memberUids" to memberUids,
        "memberEmails" to memberEmails,
        "category" to e.category.ifBlank { "General" }.take(60),
        "dateMillis" to e.dateMillis,
        "amount" to e.amount.coerceAtLeast(0.0),
        "accountName" to e.accountName.ifBlank { "Cash" }.take(60),
        "description" to e.description.take(500),
        "createdByUid" to e.createdByUid.ifBlank { fallbackUid }.take(128),
        "updatedByUid" to e.updatedByUid.ifBlank { fallbackUid }.take(128),
        "version" to e.version.coerceAtLeast(1L),
        "deleted" to e.deleted,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
