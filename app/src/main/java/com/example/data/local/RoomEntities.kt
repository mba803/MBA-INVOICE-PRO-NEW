package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "parties")
data class PartyEntity(
    @PrimaryKey val id: String,
    val partyType: String, // CUSTOMER, VENDOR
    val name: String,
    val phone: String,
    val address: String,
    val openingBalance: Double,
    val currentBalance: Double,
    val active: Boolean,
    val notes: String,
    val updatedByUid: String,
    val version: Long,
    val deleted: Boolean,
    val syncPending: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey val id: String,
    val name: String,
    val code: String,
    val category: String,
    val imageUri: String,
    val saleRate: Double,
    val purchaseRate: Double,
    val stockQty: Double,
    val minStockQty: Double,
    val variantType: String,
    val variantsJson: String,
    val active: Boolean,
    val updatedByUid: String,
    val version: Long,
    val deleted: Boolean,
    val syncPending: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(
    tableName = "transactions",
    indices = [Index("docType"), Index("partyId"), Index("dateMillis")]
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val docType: String, // INVOICE, ESTIMATE, PURCHASE
    val docNumber: String,
    val dateMillis: Long,
    val dueDateMillis: Long,
    val partyId: String,
    val partyName: String,
    val partyPhone: String,
    val partyAddress: String,
    val itemsJson: String,
    val subtotal: Double,
    val discountType: String,
    val discountValue: Double,
    val discountAmount: Double,
    val taxPercent: Double,
    val taxAmount: Double,
    val shippingCharge: Double,
    val includePreviousBalance: Boolean,
    val previousBalance: Double,
    val grandTotal: Double,
    val netPayable: Double,
    val paidAmount: Double,
    val remainingBalance: Double,
    val status: String,
    val headNote: String,
    val footNote: String,
    val templateId: String,
    val createdByUid: String,
    val createdByName: String,
    val updatedByUid: String,
    val version: Long,
    val deleted: Boolean,
    val syncPending: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(
    tableName = "payments",
    indices = [Index("partyId"), Index("transactionId"), Index("dateMillis")]
)
data class PaymentEntity(
    @PrimaryKey val id: String,
    val partyType: String,
    val partyId: String,
    val partyName: String,
    val transactionId: String,
    val transactionNumber: String,
    val allocationsJson: String,
    val accountName: String,
    val paymentType: String,
    val amount: Double,
    val dateMillis: Long,
    val notes: String,
    val createdByUid: String,
    val createdByName: String,
    val updatedByUid: String,
    val version: Long,
    val deleted: Boolean,
    val syncPending: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(
    tableName = "returns",
    indices = [Index("originalTxId"), Index("partyId")]
)
data class ReturnEntity(
    @PrimaryKey val id: String,
    val returnType: String,
    val returnNumber: String,
    val originalTxId: String,
    val originalDocNumber: String,
    val partyId: String,
    val partyName: String,
    val dateMillis: Long,
    val itemsJson: String,
    val totalAmount: Double,
    val settlementMode: String,
    val accountName: String,
    val notes: String,
    val createdByUid: String,
    val updatedByUid: String,
    val version: Long,
    val deleted: Boolean,
    val syncPending: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "expenses", indices = [Index("dateMillis")])
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val category: String,
    val dateMillis: Long,
    val amount: Double,
    val accountName: String,
    val description: String,
    val createdByUid: String,
    val updatedByUid: String,
    val version: Long,
    val deleted: Boolean,
    val syncPending: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "summary_states")
data class SummaryStateEntity(
    @PrimaryKey val summaryKey: String,
    val hiddenKeysJson: String,
    val highlightsJson: String,
    val updatedByUid: String,
    val version: Long,
    val syncPending: Boolean,
    val updatedAtMillis: Long
)

@Entity(tableName = "activity_logs")
data class ActivityLogEntity(
    @PrimaryKey val id: String,
    val actorUid: String,
    val actorName: String,
    val actionType: String,
    val entityType: String,
    val entityId: String,
    val summary: String,
    val timestampMillis: Long,
    val syncPending: Boolean
)

@Entity(tableName = "workers")
data class WorkerEntity(
    @PrimaryKey val id: String,
    val email: String,
    val displayName: String,
    val uid: String,
    val role: String,
    val canCreateInvoice: Boolean,
    val canEditInvoice: Boolean,
    val canDeleteInvoice: Boolean,
    val canCreatePurchase: Boolean,
    val canEditPurchase: Boolean,
    val canAddPayment: Boolean,
    val canManageProducts: Boolean,
    val canViewReports: Boolean,
    val active: Boolean,
    val syncPending: Boolean
)

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val deviceName: String,
    val model: String,
    val userUid: String,
    val userEmail: String,
    val role: String,
    val lastSyncMillis: Long,
    val active: Boolean
)

@Entity(tableName = "backups")
data class BackupCheckpointEntity(
    @PrimaryKey val id: String,
    val backupLabel: String,
    val recordCount: Int,
    val status: String,
    val createdByUid: String,
    val timestampMillis: Long
)
