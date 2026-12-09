package com.example.data.local

import com.example.data.model.*
import org.json.JSONArray
import org.json.JSONObject

object EntityMappers {

    fun variantsToJson(list: List<ProductVariant>): String {
        val arr = JSONArray()
        list.forEach { v ->
            arr.put(JSONObject().apply {
                put("id", v.id)
                put("label", v.label)
                put("saleRate", v.saleRate)
                put("purchaseRate", v.purchaseRate)
                put("stockQty", v.stockQty)
            })
        }
        return arr.toString()
    }

    fun jsonToVariants(json: String): List<ProductVariant> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ProductVariant(
                    id = o.optString("id", ""),
                    label = o.optString("label", ""),
                    saleRate = o.optDouble("saleRate", 0.0),
                    purchaseRate = o.optDouble("purchaseRate", 0.0),
                    stockQty = o.optDouble("stockQty", 0.0)
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    fun lineItemsToJson(list: List<LineItem>): String {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().apply {
                put("lineId", item.lineId)
                put("productId", item.productId)
                put("productName", item.productName)
                put("variantId", item.variantId)
                put("variantLabel", item.variantLabel)
                put("qty", item.qty)
                put("rate", item.rate)
                put("purchaseRate", item.purchaseRate)
                put("lineTotal", item.lineTotal)
                put("sortOrder", item.sortOrder)
            })
        }
        return arr.toString()
    }

    fun jsonToLineItems(json: String): List<LineItem> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LineItem(
                    lineId = o.optString("lineId", ""),
                    productId = o.optString("productId", ""),
                    productName = o.optString("productName", ""),
                    variantId = o.optString("variantId", ""),
                    variantLabel = o.optString("variantLabel", ""),
                    qty = o.optDouble("qty", 0.0),
                    rate = o.optDouble("rate", 0.0),
                    purchaseRate = o.optDouble("purchaseRate", 0.0),
                    lineTotal = o.optDouble("lineTotal", 0.0),
                    sortOrder = o.optInt("sortOrder", i)
                )
            }.sortedBy { it.sortOrder }
        } catch (_: Exception) { emptyList() }
    }

    fun allocationsToJson(list: List<PaymentAllocation>): String {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(JSONObject().apply {
                put("transactionId", a.transactionId)
                put("docNumber", a.docNumber)
                put("amount", a.amount)
            })
        }
        return arr.toString()
    }

    fun jsonToAllocations(json: String): List<PaymentAllocation> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PaymentAllocation(
                    transactionId = o.optString("transactionId", ""),
                    docNumber = o.optString("docNumber", ""),
                    amount = o.optDouble("amount", 0.0)
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    fun returnItemsToJson(list: List<ReturnLineItem>): String {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().apply {
                put("productId", item.productId)
                put("productName", item.productName)
                put("variantId", item.variantId)
                put("variantLabel", item.variantLabel)
                put("returnedQty", item.returnedQty)
                put("rate", item.rate)
                put("purchaseRate", item.purchaseRate)
                put("lineTotal", item.lineTotal)
            })
        }
        return arr.toString()
    }

    fun jsonToReturnItems(json: String): List<ReturnLineItem> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ReturnLineItem(
                    productId = o.optString("productId", ""),
                    productName = o.optString("productName", ""),
                    variantId = o.optString("variantId", ""),
                    variantLabel = o.optString("variantLabel", ""),
                    returnedQty = o.optDouble("returnedQty", 0.0),
                    rate = o.optDouble("rate", 0.0),
                    purchaseRate = o.optDouble("purchaseRate", 0.0),
                    lineTotal = o.optDouble("lineTotal", 0.0)
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    fun stringSetToJson(set: Set<String>): String = JSONArray(set.toList()).toString()

    fun jsonToStringSet(json: String): Set<String> {
        if (json.isBlank()) return emptySet()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        } catch (_: Exception) { emptySet() }
    }

    fun highlightsToJson(map: Map<String, Long>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    fun jsonToHighlights(json: String): Map<String, Long> {
        if (json.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val result = mutableMapOf<String, Long>()
            obj.keys().forEach { key ->
                result[key] = obj.optLong(key, 0L)
            }
            result
        } catch (_: Exception) { emptyMap() }
    }

    fun PartyEntity.toDomain(): Party = Party(
        id = id,
        partyType = enumValues<PartyType>().firstOrNull { it.name == partyType } ?: PartyType.CUSTOMER,
        name = name,
        phone = phone,
        address = address,
        openingBalance = openingBalance,
        currentBalance = currentBalance,
        active = active,
        notes = notes,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun Party.toEntity(): PartyEntity = PartyEntity(
        id = id,
        partyType = partyType.name,
        name = name,
        phone = phone,
        address = address,
        openingBalance = openingBalance,
        currentBalance = currentBalance,
        active = active,
        notes = notes,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun ProductEntity.toDomain(): Product = Product(
        id = id,
        name = name,
        code = code,
        category = category,
        imageUri = imageUri,
        saleRate = saleRate,
        purchaseRate = purchaseRate,
        stockQty = stockQty,
        minStockQty = minStockQty,
        variantType = enumValues<VariantType>().firstOrNull { it.name == variantType } ?: VariantType.NONE,
        variants = jsonToVariants(variantsJson),
        active = active,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun Product.toEntity(): ProductEntity = ProductEntity(
        id = id,
        name = name,
        code = code,
        category = category,
        imageUri = imageUri,
        saleRate = saleRate,
        purchaseRate = purchaseRate,
        stockQty = stockQty,
        minStockQty = minStockQty,
        variantType = variantType.name,
        variantsJson = variantsToJson(variants),
        active = active,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun TransactionEntity.toDomain(): BusinessTransaction = BusinessTransaction(
        id = id,
        docType = enumValues<DocType>().firstOrNull { it.name == docType } ?: DocType.INVOICE,
        docNumber = docNumber,
        dateMillis = dateMillis,
        dueDateMillis = dueDateMillis,
        partyId = partyId,
        partyName = partyName,
        partyPhone = partyPhone,
        partyAddress = partyAddress,
        items = jsonToLineItems(itemsJson),
        subtotal = subtotal,
        discountType = enumValues<DiscountType>().firstOrNull { it.name == discountType } ?: DiscountType.FIXED,
        discountValue = discountValue,
        discountAmount = discountAmount,
        taxPercent = taxPercent,
        taxAmount = taxAmount,
        shippingCharge = shippingCharge,
        includePreviousBalance = includePreviousBalance,
        previousBalance = previousBalance,
        grandTotal = grandTotal,
        netPayable = netPayable,
        paidAmount = paidAmount,
        remainingBalance = remainingBalance,
        status = enumValues<DocStatus>().firstOrNull { it.name == status } ?: DocStatus.PENDING,
        headNote = headNote,
        footNote = footNote,
        templateId = templateId,
        createdByUid = createdByUid,
        createdByName = createdByName,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun BusinessTransaction.toEntity(): TransactionEntity = TransactionEntity(
        id = id,
        docType = docType.name,
        docNumber = docNumber,
        dateMillis = dateMillis,
        dueDateMillis = dueDateMillis,
        partyId = partyId,
        partyName = partyName,
        partyPhone = partyPhone,
        partyAddress = partyAddress,
        itemsJson = lineItemsToJson(items),
        subtotal = subtotal,
        discountType = discountType.name,
        discountValue = discountValue,
        discountAmount = discountAmount,
        taxPercent = taxPercent,
        taxAmount = taxAmount,
        shippingCharge = shippingCharge,
        includePreviousBalance = includePreviousBalance,
        previousBalance = previousBalance,
        grandTotal = grandTotal,
        netPayable = netPayable,
        paidAmount = paidAmount,
        remainingBalance = remainingBalance,
        status = status.name,
        headNote = headNote,
        footNote = footNote,
        templateId = templateId,
        createdByUid = createdByUid,
        createdByName = createdByName,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun PaymentEntity.toDomain(): PaymentRecord = PaymentRecord(
        id = id,
        partyType = enumValues<PartyType>().firstOrNull { it.name == partyType } ?: PartyType.CUSTOMER,
        partyId = partyId,
        partyName = partyName,
        transactionId = transactionId,
        transactionNumber = transactionNumber,
        allocations = jsonToAllocations(allocationsJson),
        accountName = accountName,
        paymentType = enumValues<PaymentType>().firstOrNull { it.name == paymentType } ?: PaymentType.PAYMENT,
        amount = amount,
        dateMillis = dateMillis,
        notes = notes,
        createdByUid = createdByUid,
        createdByName = createdByName,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun PaymentRecord.toEntity(): PaymentEntity = PaymentEntity(
        id = id,
        partyType = partyType.name,
        partyId = partyId,
        partyName = partyName,
        transactionId = transactionId,
        transactionNumber = transactionNumber,
        allocationsJson = allocationsToJson(allocations),
        accountName = accountName,
        paymentType = paymentType.name,
        amount = amount,
        dateMillis = dateMillis,
        notes = notes,
        createdByUid = createdByUid,
        createdByName = createdByName,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun ReturnEntity.toDomain(): ReturnRecord = ReturnRecord(
        id = id,
        returnType = enumValues<ReturnType>().firstOrNull { it.name == returnType } ?: ReturnType.SALE_RETURN,
        returnNumber = returnNumber,
        originalTxId = originalTxId,
        originalDocNumber = originalDocNumber,
        partyId = partyId,
        partyName = partyName,
        dateMillis = dateMillis,
        items = jsonToReturnItems(itemsJson),
        totalAmount = totalAmount,
        settlementMode = enumValues<SettlementMode>().firstOrNull { it.name == settlementMode } ?: SettlementMode.BALANCE_ADJUST,
        accountName = accountName,
        notes = notes,
        createdByUid = createdByUid,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun ReturnRecord.toEntity(): ReturnEntity = ReturnEntity(
        id = id,
        returnType = returnType.name,
        returnNumber = returnNumber,
        originalTxId = originalTxId,
        originalDocNumber = originalDocNumber,
        partyId = partyId,
        partyName = partyName,
        dateMillis = dateMillis,
        itemsJson = returnItemsToJson(items),
        totalAmount = totalAmount,
        settlementMode = settlementMode.name,
        accountName = accountName,
        notes = notes,
        createdByUid = createdByUid,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun ExpenseEntity.toDomain(): ExpenseRecord = ExpenseRecord(
        id = id,
        category = category,
        dateMillis = dateMillis,
        amount = amount,
        accountName = accountName,
        description = description,
        createdByUid = createdByUid,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun ExpenseRecord.toEntity(): ExpenseEntity = ExpenseEntity(
        id = id,
        category = category,
        dateMillis = dateMillis,
        amount = amount,
        accountName = accountName,
        description = description,
        createdByUid = createdByUid,
        updatedByUid = updatedByUid,
        version = version,
        deleted = deleted,
        syncPending = syncPending,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    fun SummaryStateEntity.toDomain(): SummaryState = SummaryState(
        summaryKey = summaryKey,
        hiddenKeys = jsonToStringSet(hiddenKeysJson),
        highlights = jsonToHighlights(highlightsJson),
        updatedByUid = updatedByUid,
        version = version,
        syncPending = syncPending,
        updatedAtMillis = updatedAtMillis
    )

    fun SummaryState.toEntity(): SummaryStateEntity = SummaryStateEntity(
        summaryKey = summaryKey,
        hiddenKeysJson = stringSetToJson(hiddenKeys),
        highlightsJson = highlightsToJson(highlights),
        updatedByUid = updatedByUid,
        version = version,
        syncPending = syncPending,
        updatedAtMillis = updatedAtMillis
    )

    fun ActivityLogEntity.toDomain(): ActivityLog = ActivityLog(
        id = id,
        actorUid = actorUid,
        actorName = actorName,
        actionType = actionType,
        entityType = entityType,
        entityId = entityId,
        summary = summary,
        timestampMillis = timestampMillis
    )

    fun WorkerEntity.toDomain(): WorkerAccount = WorkerAccount(
        id = id,
        email = email,
        displayName = displayName,
        uid = uid,
        role = role,
        canCreateInvoice = canCreateInvoice,
        canEditInvoice = canEditInvoice,
        canDeleteInvoice = canDeleteInvoice,
        canCreatePurchase = canCreatePurchase,
        canEditPurchase = canEditPurchase,
        canAddPayment = canAddPayment,
        canManageProducts = canManageProducts,
        canViewReports = canViewReports,
        active = active
    )

    fun WorkerAccount.toEntity(syncPending: Boolean = true): WorkerEntity = WorkerEntity(
        id = id,
        email = email,
        displayName = displayName,
        uid = uid,
        role = role,
        canCreateInvoice = canCreateInvoice,
        canEditInvoice = canEditInvoice,
        canDeleteInvoice = canDeleteInvoice,
        canCreatePurchase = canCreatePurchase,
        canEditPurchase = canEditPurchase,
        canAddPayment = canAddPayment,
        canManageProducts = canManageProducts,
        canViewReports = canViewReports,
        active = active,
        syncPending = syncPending
    )

    fun DeviceEntity.toDomain(): DeviceRegistration = DeviceRegistration(
        id = id,
        deviceName = deviceName,
        model = model,
        userUid = userUid,
        userEmail = userEmail,
        role = role,
        lastSyncMillis = lastSyncMillis,
        active = active
    )

    fun BackupCheckpointEntity.toDomain(): BackupCheckpoint = BackupCheckpoint(
        id = id,
        backupLabel = backupLabel,
        recordCount = recordCount,
        status = status,
        createdByUid = createdByUid,
        timestampMillis = timestampMillis
    )

    fun defaultTemplates(): List<InvoiceTemplateConfig> = listOf(
        InvoiceTemplateConfig(
            id = "a4_full",
            name = "1. A4 Full Page",
            paperSize = TemplatePaperSize.A4_FULL,
            baseTextSizeSp = 11f,
            headerTextSizeSp = 16f,
            tableTextSizeSp = 10f,
            totalsTextSizeSp = 11f,
            showBorders = true,
            headerAlign = "CENTER",
            marginMm = 10f
        ),
        InvoiceTemplateConfig(
            id = "a4_full_16px",
            name = "2. A4 Full Page (16px Text)",
            paperSize = TemplatePaperSize.A4_FULL,
            baseTextSizeSp = 16f,
            headerTextSizeSp = 19f,
            tableTextSizeSp = 15f,
            totalsTextSizeSp = 16f,
            showBorders = true,
            headerAlign = "CENTER",
            marginMm = 10f
        ),
        InvoiceTemplateConfig(
            id = "a4_half",
            name = "3. A4 Half Page",
            paperSize = TemplatePaperSize.A4_HALF,
            baseTextSizeSp = 9.5f,
            headerTextSizeSp = 13f,
            tableTextSizeSp = 9f,
            totalsTextSizeSp = 10f,
            showBorders = true,
            headerAlign = "LEFT",
            marginMm = 8f,
            rowSpacingDp = 2f
        ),
        InvoiceTemplateConfig(
            id = "a5_portrait",
            name = "4. A5 Portrait (148×210mm)",
            paperSize = TemplatePaperSize.A5_PORTRAIT,
            baseTextSizeSp = 9.5f,
            headerTextSizeSp = 13f,
            tableTextSizeSp = 8.5f,
            totalsTextSizeSp = 9.5f,
            showBorders = true,
            headerAlign = "CENTER",
            marginMm = 7f,
            rowSpacingDp = 2f
        ),
        InvoiceTemplateConfig(
            id = "custom_template",
            name = "5. Custom Template",
            paperSize = TemplatePaperSize.A4_FULL,
            baseTextSizeSp = 12f,
            headerTextSizeSp = 16f,
            tableTextSizeSp = 11f,
            totalsTextSizeSp = 12f,
            showBorders = true,
            headerAlign = "LEFT",
            marginMm = 10f,
            customCreated = true
        ),
        InvoiceTemplateConfig(
            id = "compact_pro",
            name = "6. Compact Executive Pro",
            paperSize = TemplatePaperSize.A5_PORTRAIT,
            baseTextSizeSp = 9f,
            headerTextSizeSp = 12f,
            tableTextSizeSp = 8.5f,
            totalsTextSizeSp = 9.5f,
            showBorders = false,
            headerAlign = "LEFT",
            marginMm = 6f,
            rowSpacingDp = 2f,
            accentColorHex = 0xFF111827
        )
    )
}
