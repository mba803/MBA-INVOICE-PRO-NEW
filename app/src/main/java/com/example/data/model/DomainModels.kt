package com.example.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import androidx.annotation.Keep

enum class DocType { INVOICE, ESTIMATE, PURCHASE }

enum class DocStatus { PAID, PARTIAL, PENDING, RECEIVED, RETURNED }

enum class DiscountType { FIXED, PERCENT }

enum class VariantType(val displayName: String, val allowsPerVariantRate: Boolean) {
    NONE("No Variants", false),
    SIZE("Size (S/M/L/XL)", true),
    ML("ML", true),
    BULK_QTY("Bulk Quantity", true),
    COLOR("Color", false),
    NUMBER("Number", false)
}

enum class PartyType { CUSTOMER, VENDOR }

enum class PaymentType { PAYMENT, ADVANCE, REFUND }

enum class ReturnType { SALE_RETURN, PURCHASE_RETURN }

enum class SettlementMode { BALANCE_ADJUST, CASH_REFUND }

enum class DateFilterType(val label: String) {
    ALL_TIME("All Time"),
    DAILY("Daily"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    CUSTOM("Custom")
}

enum class SyncStatus(val label: String) {
    IDLE("Idle"),
    PENDING_SYNC("Pending Sync"),
    SYNCING("Syncing"),
    SYNCED("Synced Successfully"),
    SYNC_FAILED("Sync Failed")
}

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

enum class BrandPalette(val label: String, val primaryHex: Long, val accentHex: Long, val darkBgHex: Long) {
    MBA_BLACK_GREEN("MBA Black & Green", 0xFF0F6B3A, 0xFF16A34A, 0xFF0D1410),
    EMERALD_MINT("Emerald Mint", 0xFF059669, 0xFF34D399, 0xFF0F1A16),
    TEAL_SLATE("Royal Teal", 0xFF0D9488, 0xFF2DD4BF, 0xFF0E181A),
    FOREST_GOLD("Forest & Amber", 0xFF15803D, 0xFFD97706, 0xFF121611),
    OCEAN_BLUE("Ocean Emerald", 0xFF0284C7, 0xFF10B981, 0xFF0E161E),
    PLUM_SAGE("Plum & Sage", 0xFF7C3AED, 0xFF10B981, 0xFF16121E)
}

enum class AppFontStyle(val label: String) {
    OUTFIT("Outfit Modern"),
    PLUS_JAKARTA("Plus Jakarta Clean"),
    JETBRAINS_MONO("Mono Tabular")
}

enum class TemplatePaperSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4_FULL("A4 Full Page", 595, 842),
    A4_HALF("A4 Half Page", 595, 421),
    A5_PORTRAIT("A5 Portrait (148×210mm)", 420, 595)
}

data class ProductVariant(
    val id: String = "",
    val label: String = "",
    val saleRate: Double = 0.0,
    val purchaseRate: Double = 0.0,
    val stockQty: Double = 0.0
)

data class LineItem(
    val lineId: String = "",
    val productId: String = "",
    val productName: String = "",
    val variantId: String = "",
    val variantLabel: String = "",
    val qty: Double = 0.0,
    val rate: Double = 0.0,
    val purchaseRate: Double = 0.0,
    val lineTotal: Double = 0.0,
    val sortOrder: Int = 0
)

data class PaymentAllocation(
    val transactionId: String = "",
    val docNumber: String = "",
    val amount: Double = 0.0
)

data class ReturnLineItem(
    val productId: String = "",
    val productName: String = "",
    val variantId: String = "",
    val variantLabel: String = "",
    val returnedQty: Double = 0.0,
    val rate: Double = 0.0,
    val purchaseRate: Double = 0.0,
    val lineTotal: Double = 0.0
)

data class Party(
    val id: String = "",
    val partyType: PartyType = PartyType.CUSTOMER,
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val openingBalance: Double = 0.0,
    val currentBalance: Double = 0.0,
    val active: Boolean = true,
    val notes: String = "",
    val updatedByUid: String = "",
    val version: Long = 1L,
    val deleted: Boolean = false,
    val syncPending: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class Product(
    val id: String = "",
    val name: String = "",
    val code: String = "",
    val category: String = "",
    val imageUri: String = "",
    val saleRate: Double = 0.0,
    val purchaseRate: Double = 0.0,
    val stockQty: Double = 0.0,
    val minStockQty: Double = 5.0,
    val variantType: VariantType = VariantType.NONE,
    val variants: List<ProductVariant> = emptyList(),
    val active: Boolean = true,
    val updatedByUid: String = "",
    val version: Long = 1L,
    val deleted: Boolean = false,
    val syncPending: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class BusinessTransaction(
    val id: String = "",
    val docType: DocType = DocType.INVOICE,
    val docNumber: String = "",
    val dateMillis: Long = System.currentTimeMillis(),
    val dueDateMillis: Long = System.currentTimeMillis(),
    val partyId: String = "",
    val partyName: String = "",
    val partyPhone: String = "",
    val partyAddress: String = "",
    val items: List<LineItem> = emptyList(),
    val subtotal: Double = 0.0,
    val discountType: DiscountType = DiscountType.FIXED,
    val discountValue: Double = 0.0,
    val discountAmount: Double = 0.0,
    val taxPercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val shippingCharge: Double = 0.0,
    val includePreviousBalance: Boolean = false,
    val previousBalance: Double = 0.0,
    val grandTotal: Double = 0.0,
    val netPayable: Double = 0.0,
    val paidAmount: Double = 0.0,
    val remainingBalance: Double = 0.0,
    val status: DocStatus = DocStatus.PENDING,
    val headNote: String = "",
    val footNote: String = "",
    val templateId: String = "a4_full",
    val createdByUid: String = "",
    val createdByName: String = "",
    val updatedByUid: String = "",
    val version: Long = 1L,
    val deleted: Boolean = false,
    val syncPending: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class PaymentRecord(
    val id: String = "",
    val partyType: PartyType = PartyType.CUSTOMER,
    val partyId: String = "",
    val partyName: String = "",
    val transactionId: String = "",
    val transactionNumber: String = "",
    val allocations: List<PaymentAllocation> = emptyList(),
    val accountName: String = "Cash",
    val paymentType: PaymentType = PaymentType.PAYMENT,
    val amount: Double = 0.0,
    val dateMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    val createdByUid: String = "",
    val createdByName: String = "",
    val updatedByUid: String = "",
    val version: Long = 1L,
    val deleted: Boolean = false,
    val syncPending: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class ReturnRecord(
    val id: String = "",
    val returnType: ReturnType = ReturnType.SALE_RETURN,
    val returnNumber: String = "",
    val originalTxId: String = "",
    val originalDocNumber: String = "",
    val partyId: String = "",
    val partyName: String = "",
    val dateMillis: Long = System.currentTimeMillis(),
    val items: List<ReturnLineItem> = emptyList(),
    val totalAmount: Double = 0.0,
    val settlementMode: SettlementMode = SettlementMode.BALANCE_ADJUST,
    val accountName: String = "Cash",
    val notes: String = "",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    val version: Long = 1L,
    val deleted: Boolean = false,
    val syncPending: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class ExpenseRecord(
    val id: String = "",
    val category: String = "General",
    val dateMillis: Long = System.currentTimeMillis(),
    val amount: Double = 0.0,
    val accountName: String = "Cash",
    val description: String = "",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    val version: Long = 1L,
    val deleted: Boolean = false,
    val syncPending: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class SummaryState(
    val summaryKey: String = "",
    val hiddenKeys: Set<String> = emptySet(),
    val highlights: Map<String, Long> = emptyMap(), // key -> ARGB color hex
    val updatedByUid: String = "",
    val version: Long = 1L,
    val syncPending: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class SummaryRow(
    val key: String,
    val productId: String,
    val productName: String,
    val variantId: String,
    val variantLabel: String,
    val combinedQty: Double,
    val purchaseRate: Double,
    val totalPurchaseAmount: Double,
    val hidden: Boolean,
    val highlightColorArgb: Long?
)

data class LedgerEntry(
    val id: String,
    val dateMillis: Long,
    val createdAtMillis: Long,
    val reference: String,
    val entryType: String,
    val debit: Double,
    val credit: Double,
    val payment: Double,
    val runningBalance: Double,
    val notes: String
)

data class InvoiceTemplateConfig(
    val id: String = "a4_full",
    val name: String = "A4 Full Page",
    val paperSize: TemplatePaperSize = TemplatePaperSize.A4_FULL,
    val baseTextSizeSp: Float = 11f,
    val headerTextSizeSp: Float = 16f,
    val tableTextSizeSp: Float = 10f,
    val totalsTextSizeSp: Float = 11f,
    val boldHeader: Boolean = true,
    val italicNotes: Boolean = false,
    val underlineTotal: Boolean = false,
    val showBorders: Boolean = true,
    val showLogo: Boolean = true,
    val showPreviousBalance: Boolean = true,
    val showNotes: Boolean = true,
    val headerAlign: String = "CENTER", // LEFT, CENTER, RIGHT
    val marginMm: Float = 10f,
    val rowSpacingDp: Float = 4f,
    val headerHeightScale: Float = 1.0f,
    val tableScale: Float = 1.0f,
    val accentColorHex: Long = 0xFF0F6B3A,
    val customCreated: Boolean = false
)

data class PaymentAccount(
    val name: String = "Cash",
    val type: String = "CASH",
    val details: String = "",
    val openingBalance: Double = 0.0
)

data class WorkerAccount(
    val id: String = "",
    val email: String = "",
    val displayName: String = "",
    val uid: String = "",
    val role: String = "WORKER",
    val canCreateInvoice: Boolean = true,
    val canEditInvoice: Boolean = true,
    val canDeleteInvoice: Boolean = false,
    val canCreatePurchase: Boolean = true,
    val canEditPurchase: Boolean = true,
    val canAddPayment: Boolean = true,
    val canManageProducts: Boolean = true,
    val canViewReports: Boolean = true,
    val active: Boolean = true
)

data class DeviceRegistration(
    val id: String = "",
    val deviceName: String = "",
    val model: String = "",
    val userUid: String = "",
    val userEmail: String = "",
    val role: String = "ADMIN",
    val lastSyncMillis: Long = 0L,
    val active: Boolean = true
)

data class ActivityLog(
    val id: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val actionType: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
)

data class BackupCheckpoint(
    val id: String = "",
    val backupLabel: String = "",
    val recordCount: Int = 0,
    val status: String = "Completed",
    val createdByUid: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
)

data class BusinessSettings(
    val businessName: String = "MBA TRADER",
    val ownerName: String = "",
    val businessPhone: String = "",
    val businessAddress: String = "",
    val businessLogoUri: String = "",
    val currencySymbol: String = "PKR ",
    val dateFormatPattern: String = "dd-MM-yyyy",
    val language: String = "English",
    val defaultDateFilter: DateFilterType = DateFilterType.MONTHLY,
    val invoicePrefix: String = "INV-",
    val purchasePrefix: String = "PUR-",
    val estimatePrefix: String = "EST-",
    val nextInvoiceSeq: Int = 1,
    val nextPurchaseSeq: Int = 1,
    val nextEstimateSeq: Int = 1,
    val defaultDiscountValue: Double = 0.0,
    val defaultDiscountType: DiscountType = DiscountType.FIXED,
    val defaultTaxPercent: Double = 0.0,
    val defaultShippingCharge: Double = 0.0,
    val defaultIncludePreviousBalance: Boolean = true,
    val defaultInvoiceNotes: String = "Thank you for your business!",
    val defaultTemplateId: String = "a4_full",
    val printMarginMm: Float = 10f,
    val stockManagementEnabled: Boolean = true,
    val negativeStockAllowed: Boolean = false,
    val autoSyncEnabled: Boolean = true,
    val notifyPendingCustomerPayments: Boolean = true,
    val notifyPendingVendorPayments: Boolean = true,
    val notifyLowStock: Boolean = true,
    val notifyFailedSync: Boolean = true,
    val notifyBackupFailure: Boolean = true,
    val paymentAccounts: List<PaymentAccount> = listOf(
        PaymentAccount("Cash", "CASH", "Main Cash Drawer", 0.0),
        PaymentAccount("Bank", "BANK", "Business Bank Account", 0.0),
        PaymentAccount("Easypaisa", "MOBILE", "Mobile Wallet", 0.0)
    ),
    val customTemplates: List<InvoiceTemplateConfig> = emptyList()
)

data class UiSizingSettings(
    val boxSizeDp: Float = 54f,      // 46f..72f for menu grid boxes
    val rowHeightDp: Float = 40f,    // 34f..56f for compact list rows
    val buttonHeightDp: Float = 34f, // 30f..44f for compact buttons
    val textSizeScale: Float = 1.0f, // 0.85f..1.35f
    val boldTextDefault: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val brandPalette: BrandPalette = BrandPalette.MBA_BLACK_GREEN,
    val fontStyle: AppFontStyle = AppFontStyle.OUTFIT
)

data class HistoricalProductSale(
    val dateMillis: Long,
    val qty: Double,
    val rate: Double,
    val variantLabel: String,
    val docNumber: String
)

// Firestore-safe workspace DTOs with @Keep and @IgnoreExtraProperties
@Keep
@IgnoreExtraProperties
data class WorkspaceDoc(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val businessName: String = "MBA TRADER",
    val memberUids: List<String> = emptyList(),
    val workerEmails: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
