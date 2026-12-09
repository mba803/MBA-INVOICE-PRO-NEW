package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "mba_invoice_pro_prefs")

data class SavedDateFilter(
    val filterType: DateFilterType = DateFilterType.MONTHLY,
    val customStartMillis: Long = 0L,
    val customEndMillis: Long = 0L
)

data class SecuritySettingsState(
    val pinEnabled: Boolean = false,
    val pinHash: String = "",
    val fingerprintEnabled: Boolean = false,
    val autoLockMinutes: Int = 5,
    val deleteProtection: Boolean = true,
    val sensitiveActionConfirm: Boolean = true
)

class PreferencesManager(private val context: Context) {

    private object Keys {
        val DATE_FILTER_TYPE = stringPreferencesKey("date_filter_type")
        val CUSTOM_START_MILLIS = longPreferencesKey("custom_start_millis")
        val CUSTOM_END_MILLIS = longPreferencesKey("custom_end_millis")

        val BOX_SIZE_DP = floatPreferencesKey("ui_box_size_dp")
        val ROW_HEIGHT_DP = floatPreferencesKey("ui_row_height_dp")
        val BUTTON_HEIGHT_DP = floatPreferencesKey("ui_button_height_dp")
        val TEXT_SIZE_SCALE = floatPreferencesKey("ui_text_size_scale")
        val BOLD_TEXT_DEFAULT = booleanPreferencesKey("ui_bold_text_default")
        val THEME_MODE = stringPreferencesKey("ui_theme_mode")
        val BRAND_PALETTE = stringPreferencesKey("ui_brand_palette")
        val FONT_STYLE = stringPreferencesKey("ui_font_style")

        val BUSINESS_SETTINGS_JSON = stringPreferencesKey("business_settings_json")

        val PIN_ENABLED = booleanPreferencesKey("sec_pin_enabled")
        val PIN_HASH = stringPreferencesKey("sec_pin_hash")
        val FINGERPRINT_ENABLED = booleanPreferencesKey("sec_fingerprint_enabled")
        val AUTO_LOCK_MINUTES = intPreferencesKey("sec_auto_lock_minutes")
        val DELETE_PROTECTION = booleanPreferencesKey("sec_delete_protection")
        val SENSITIVE_CONFIRM = booleanPreferencesKey("sec_sensitive_confirm")

        val ACTIVE_WORKSPACE_ID = stringPreferencesKey("sync_active_workspace_id")
        val DEVICE_ID = stringPreferencesKey("sync_device_id")
        val LAST_SYNC_MILLIS = longPreferencesKey("sync_last_millis")
        val LAST_BACKUP_MILLIS = longPreferencesKey("backup_last_millis")
        val LAST_BACKUP_STATUS = stringPreferencesKey("backup_last_status")
    }

    val savedDateFilter: Flow<SavedDateFilter> = context.dataStore.data.map { prefs ->
        val typeName = prefs[Keys.DATE_FILTER_TYPE] ?: DateFilterType.MONTHLY.name
        val type = enumValues<DateFilterType>().firstOrNull { it.name == typeName } ?: DateFilterType.MONTHLY
        SavedDateFilter(
            filterType = type,
            customStartMillis = prefs[Keys.CUSTOM_START_MILLIS] ?: 0L,
            customEndMillis = prefs[Keys.CUSTOM_END_MILLIS] ?: 0L
        )
    }

    val uiSizingSettings: Flow<UiSizingSettings> = context.dataStore.data.map { prefs ->
        UiSizingSettings(
            boxSizeDp = prefs[Keys.BOX_SIZE_DP] ?: 54f,
            rowHeightDp = prefs[Keys.ROW_HEIGHT_DP] ?: 40f,
            buttonHeightDp = prefs[Keys.BUTTON_HEIGHT_DP] ?: 34f,
            textSizeScale = prefs[Keys.TEXT_SIZE_SCALE] ?: 1.0f,
            boldTextDefault = prefs[Keys.BOLD_TEXT_DEFAULT] ?: true,
            themeMode = enumValues<AppThemeMode>().firstOrNull { it.name == prefs[Keys.THEME_MODE] }
                ?: AppThemeMode.LIGHT,
            brandPalette = enumValues<BrandPalette>().firstOrNull { it.name == prefs[Keys.BRAND_PALETTE] }
                ?: BrandPalette.MBA_BLACK_GREEN,
            fontStyle = enumValues<AppFontStyle>().firstOrNull { it.name == prefs[Keys.FONT_STYLE] }
                ?: AppFontStyle.OUTFIT
        )
    }

    val businessSettings: Flow<BusinessSettings> = context.dataStore.data.map { prefs ->
        parseBusinessSettings(prefs[Keys.BUSINESS_SETTINGS_JSON])
    }

    val securitySettings: Flow<SecuritySettingsState> = context.dataStore.data.map { prefs ->
        SecuritySettingsState(
            pinEnabled = prefs[Keys.PIN_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            fingerprintEnabled = prefs[Keys.FINGERPRINT_ENABLED] ?: false,
            autoLockMinutes = prefs[Keys.AUTO_LOCK_MINUTES] ?: 5,
            deleteProtection = prefs[Keys.DELETE_PROTECTION] ?: true,
            sensitiveActionConfirm = prefs[Keys.SENSITIVE_CONFIRM] ?: true
        )
    }

    val activeWorkspaceId: Flow<String> = context.dataStore.data.map { it[Keys.ACTIVE_WORKSPACE_ID] ?: "" }
    val lastSyncMillis: Flow<Long> = context.dataStore.data.map { it[Keys.LAST_SYNC_MILLIS] ?: 0L }
    val lastBackupMillis: Flow<Long> = context.dataStore.data.map { it[Keys.LAST_BACKUP_MILLIS] ?: 0L }
    val lastBackupStatus: Flow<String> = context.dataStore.data.map { it[Keys.LAST_BACKUP_STATUS] ?: "Not backed up yet" }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.dataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return existing
        val created = "dev_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        context.dataStore.edit { it[Keys.DEVICE_ID] = created }
        return created
    }

    suspend fun saveDateFilter(filter: SavedDateFilter) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DATE_FILTER_TYPE] = filter.filterType.name
            prefs[Keys.CUSTOM_START_MILLIS] = filter.customStartMillis
            prefs[Keys.CUSTOM_END_MILLIS] = filter.customEndMillis
        }
    }

    suspend fun saveUiSizing(settings: UiSizingSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BOX_SIZE_DP] = settings.boxSizeDp.coerceIn(44f, 80f)
            prefs[Keys.ROW_HEIGHT_DP] = settings.rowHeightDp.coerceIn(32f, 64f)
            prefs[Keys.BUTTON_HEIGHT_DP] = settings.buttonHeightDp.coerceIn(30f, 48f)
            prefs[Keys.TEXT_SIZE_SCALE] = settings.textSizeScale.coerceIn(0.8f, 1.4f)
            prefs[Keys.BOLD_TEXT_DEFAULT] = settings.boldTextDefault
            prefs[Keys.THEME_MODE] = settings.themeMode.name
            prefs[Keys.BRAND_PALETTE] = settings.brandPalette.name
            prefs[Keys.FONT_STYLE] = settings.fontStyle.name
        }
    }

    suspend fun saveBusinessSettings(settings: BusinessSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BUSINESS_SETTINGS_JSON] = serializeBusinessSettings(settings)
        }
    }

    suspend fun getBusinessSettingsOnce(): BusinessSettings = businessSettings.first()

    suspend fun saveSecuritySettings(state: SecuritySettingsState) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PIN_ENABLED] = state.pinEnabled
            prefs[Keys.PIN_HASH] = state.pinHash
            prefs[Keys.FINGERPRINT_ENABLED] = state.fingerprintEnabled
            prefs[Keys.AUTO_LOCK_MINUTES] = state.autoLockMinutes
            prefs[Keys.DELETE_PROTECTION] = state.deleteProtection
            prefs[Keys.SENSITIVE_CONFIRM] = state.sensitiveActionConfirm
        }
    }

    suspend fun setActiveWorkspaceId(workspaceId: String) {
        context.dataStore.edit { it[Keys.ACTIVE_WORKSPACE_ID] = workspaceId }
    }

    suspend fun setLastSyncMillis(millis: Long) {
        context.dataStore.edit { it[Keys.LAST_SYNC_MILLIS] = millis }
    }

    suspend fun setBackupMeta(millis: Long, status: String) {
        context.dataStore.edit {
            it[Keys.LAST_BACKUP_MILLIS] = millis
            it[Keys.LAST_BACKUP_STATUS] = status
        }
    }

    companion object {
        fun hashPin(pin: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun serializeBusinessSettings(s: BusinessSettings): String {
            val obj = JSONObject().apply {
                put("businessName", s.businessName)
                put("ownerName", s.ownerName)
                put("businessPhone", s.businessPhone)
                put("businessAddress", s.businessAddress)
                put("businessLogoUri", s.businessLogoUri)
                put("currencySymbol", s.currencySymbol)
                put("dateFormatPattern", s.dateFormatPattern)
                put("language", s.language)
                put("defaultDateFilter", s.defaultDateFilter.name)
                put("invoicePrefix", s.invoicePrefix)
                put("purchasePrefix", s.purchasePrefix)
                put("estimatePrefix", s.estimatePrefix)
                put("nextInvoiceSeq", s.nextInvoiceSeq)
                put("nextPurchaseSeq", s.nextPurchaseSeq)
                put("nextEstimateSeq", s.nextEstimateSeq)
                put("defaultDiscountValue", s.defaultDiscountValue)
                put("defaultDiscountType", s.defaultDiscountType.name)
                put("defaultTaxPercent", s.defaultTaxPercent)
                put("defaultShippingCharge", s.defaultShippingCharge)
                put("defaultIncludePreviousBalance", s.defaultIncludePreviousBalance)
                put("defaultInvoiceNotes", s.defaultInvoiceNotes)
                put("defaultTemplateId", s.defaultTemplateId)
                put("printMarginMm", s.printMarginMm.toDouble())
                put("stockManagementEnabled", s.stockManagementEnabled)
                put("negativeStockAllowed", s.negativeStockAllowed)
                put("autoSyncEnabled", s.autoSyncEnabled)
                put("notifyPendingCustomerPayments", s.notifyPendingCustomerPayments)
                put("notifyPendingVendorPayments", s.notifyPendingVendorPayments)
                put("notifyLowStock", s.notifyLowStock)
                put("notifyFailedSync", s.notifyFailedSync)
                put("notifyBackupFailure", s.notifyBackupFailure)
                put("paymentAccounts", JSONArray().apply {
                    s.paymentAccounts.forEach { acc ->
                        put(JSONObject().apply {
                            put("name", acc.name)
                            put("type", acc.type)
                            put("details", acc.details)
                            put("openingBalance", acc.openingBalance)
                        })
                    }
                })
                put("customTemplates", JSONArray().apply {
                    s.customTemplates.forEach { tpl ->
                        put(JSONObject().apply {
                            put("id", tpl.id)
                            put("name", tpl.name)
                            put("paperSize", tpl.paperSize.name)
                            put("baseTextSizeSp", tpl.baseTextSizeSp.toDouble())
                            put("headerTextSizeSp", tpl.headerTextSizeSp.toDouble())
                            put("tableTextSizeSp", tpl.tableTextSizeSp.toDouble())
                            put("totalsTextSizeSp", tpl.totalsTextSizeSp.toDouble())
                            put("boldHeader", tpl.boldHeader)
                            put("italicNotes", tpl.italicNotes)
                            put("underlineTotal", tpl.underlineTotal)
                            put("showBorders", tpl.showBorders)
                            put("showLogo", tpl.showLogo)
                            put("showPreviousBalance", tpl.showPreviousBalance)
                            put("showNotes", tpl.showNotes)
                            put("headerAlign", tpl.headerAlign)
                            put("marginMm", tpl.marginMm.toDouble())
                            put("rowSpacingDp", tpl.rowSpacingDp.toDouble())
                            put("headerHeightScale", tpl.headerHeightScale.toDouble())
                            put("tableScale", tpl.tableScale.toDouble())
                            put("accentColorHex", tpl.accentColorHex)
                            put("customCreated", tpl.customCreated)
                        })
                    }
                })
            }
            return obj.toString()
        }

        fun parseBusinessSettings(json: String?): BusinessSettings {
            if (json.isNullOrBlank()) return BusinessSettings()
            return try {
                val o = JSONObject(json)
                val accArr = o.optJSONArray("paymentAccounts")
                val accounts = if (accArr != null) {
                    (0 until accArr.length()).map { i ->
                        val a = accArr.getJSONObject(i)
                        PaymentAccount(
                            name = a.optString("name", "Cash"),
                            type = a.optString("type", "CASH"),
                            details = a.optString("details", ""),
                            openingBalance = a.optDouble("openingBalance", 0.0)
                        )
                    }
                } else BusinessSettings().paymentAccounts

                val tplArr = o.optJSONArray("customTemplates")
                val templates = if (tplArr != null) {
                    (0 until tplArr.length()).map { i ->
                        val t = tplArr.getJSONObject(i)
                        InvoiceTemplateConfig(
                            id = t.optString("id", "custom_template"),
                            name = t.optString("name", "Custom Template"),
                            paperSize = enumValues<TemplatePaperSize>().firstOrNull {
                                it.name == t.optString("paperSize")
                            } ?: TemplatePaperSize.A4_FULL,
                            baseTextSizeSp = t.optDouble("baseTextSizeSp", 11.0).toFloat(),
                            headerTextSizeSp = t.optDouble("headerTextSizeSp", 16.0).toFloat(),
                            tableTextSizeSp = t.optDouble("tableTextSizeSp", 10.0).toFloat(),
                            totalsTextSizeSp = t.optDouble("totalsTextSizeSp", 11.0).toFloat(),
                            boldHeader = t.optBoolean("boldHeader", true),
                            italicNotes = t.optBoolean("italicNotes", false),
                            underlineTotal = t.optBoolean("underlineTotal", false),
                            showBorders = t.optBoolean("showBorders", true),
                            showLogo = t.optBoolean("showLogo", true),
                            showPreviousBalance = t.optBoolean("showPreviousBalance", true),
                            showNotes = t.optBoolean("showNotes", true),
                            headerAlign = t.optString("headerAlign", "CENTER"),
                            marginMm = t.optDouble("marginMm", 10.0).toFloat(),
                            rowSpacingDp = t.optDouble("rowSpacingDp", 4.0).toFloat(),
                            headerHeightScale = t.optDouble("headerHeightScale", 1.0).toFloat(),
                            tableScale = t.optDouble("tableScale", 1.0).toFloat(),
                            accentColorHex = t.optLong("accentColorHex", 0xFF0F6B3A),
                            customCreated = t.optBoolean("customCreated", true)
                        )
                    }
                } else emptyList()

                BusinessSettings(
                    businessName = o.optString("businessName", "MBA TRADER"),
                    ownerName = o.optString("ownerName", ""),
                    businessPhone = o.optString("businessPhone", ""),
                    businessAddress = o.optString("businessAddress", ""),
                    businessLogoUri = o.optString("businessLogoUri", ""),
                    currencySymbol = o.optString("currencySymbol", "PKR "),
                    dateFormatPattern = o.optString("dateFormatPattern", "dd-MM-yyyy"),
                    language = o.optString("language", "English"),
                    defaultDateFilter = enumValues<DateFilterType>().firstOrNull {
                        it.name == o.optString("defaultDateFilter")
                    } ?: DateFilterType.MONTHLY,
                    invoicePrefix = o.optString("invoicePrefix", "INV-"),
                    purchasePrefix = o.optString("purchasePrefix", "PUR-"),
                    estimatePrefix = o.optString("estimatePrefix", "EST-"),
                    nextInvoiceSeq = o.optInt("nextInvoiceSeq", 1),
                    nextPurchaseSeq = o.optInt("nextPurchaseSeq", 1),
                    nextEstimateSeq = o.optInt("nextEstimateSeq", 1),
                    defaultDiscountValue = o.optDouble("defaultDiscountValue", 0.0),
                    defaultDiscountType = enumValues<DiscountType>().firstOrNull {
                        it.name == o.optString("defaultDiscountType")
                    } ?: DiscountType.FIXED,
                    defaultTaxPercent = o.optDouble("defaultTaxPercent", 0.0),
                    defaultShippingCharge = o.optDouble("defaultShippingCharge", 0.0),
                    defaultIncludePreviousBalance = o.optBoolean("defaultIncludePreviousBalance", true),
                    defaultInvoiceNotes = o.optString("defaultInvoiceNotes", "Thank you for your business!"),
                    defaultTemplateId = o.optString("defaultTemplateId", "a4_full"),
                    printMarginMm = o.optDouble("printMarginMm", 10.0).toFloat(),
                    stockManagementEnabled = o.optBoolean("stockManagementEnabled", true),
                    negativeStockAllowed = o.optBoolean("negativeStockAllowed", false),
                    autoSyncEnabled = o.optBoolean("autoSyncEnabled", true),
                    notifyPendingCustomerPayments = o.optBoolean("notifyPendingCustomerPayments", true),
                    notifyPendingVendorPayments = o.optBoolean("notifyPendingVendorPayments", true),
                    notifyLowStock = o.optBoolean("notifyLowStock", true),
                    notifyFailedSync = o.optBoolean("notifyFailedSync", true),
                    notifyBackupFailure = o.optBoolean("notifyBackupFailure", true),
                    paymentAccounts = accounts,
                    customTemplates = templates
                )
            } catch (_: Exception) {
                BusinessSettings()
            }
        }
    }
}
