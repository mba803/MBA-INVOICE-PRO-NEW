package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.accounting.AccountingEngine
import com.example.data.local.PreferencesManager
import com.example.data.local.SavedDateFilter
import com.example.data.local.SecuritySettingsState
import com.example.data.model.*
import com.example.data.repository.BusinessRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(
    val repo: BusinessRepository,
    val currentUserId: String,
    val currentUserEmail: String,
    val currentUserName: String
) : ViewModel() {

    private val prefs: PreferencesManager = repo.prefs

    val parties: StateFlow<List<Party>> = repo.partiesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<Party>> = parties
        .map { list -> list.filter { it.partyType == PartyType.CUSTOMER } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vendors: StateFlow<List<Party>> = parties
        .map { list -> list.filter { it.partyType == PartyType.VENDOR } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val products: StateFlow<List<Product>> = repo.productsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<BusinessTransaction>> = repo.transactionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val invoices: StateFlow<List<BusinessTransaction>> = transactions
        .map { list -> list.filter { it.docType == DocType.INVOICE } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val estimates: StateFlow<List<BusinessTransaction>> = transactions
        .map { list -> list.filter { it.docType == DocType.ESTIMATE } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchases: StateFlow<List<BusinessTransaction>> = transactions
        .map { list -> list.filter { it.docType == DocType.PURCHASE } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val payments: StateFlow<List<PaymentRecord>> = repo.paymentsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val returns: StateFlow<List<ReturnRecord>> = repo.returnsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<ExpenseRecord>> = repo.expensesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activityLogs: StateFlow<List<ActivityLog>> = repo.activityLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val workers: StateFlow<List<WorkerAccount>> = repo.workersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val devices: StateFlow<List<DeviceRegistration>> = repo.devicesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val backups: StateFlow<List<BackupCheckpoint>> = repo.backupsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dateFilter: StateFlow<SavedDateFilter> = prefs.savedDateFilter
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SavedDateFilter())

    val uiSizing: StateFlow<UiSizingSettings> = prefs.uiSizingSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiSizingSettings())

    val businessSettings: StateFlow<BusinessSettings> = prefs.businessSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BusinessSettings())

    val securitySettings: StateFlow<SecuritySettingsState> = prefs.securitySettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SecuritySettingsState())

    val activeWorkspaceId: StateFlow<String> = prefs.activeWorkspaceId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), currentUserId)

    val lastSyncMillis: StateFlow<Long> = prefs.lastSyncMillis
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val lastBackupMillis: StateFlow<Long> = prefs.lastBackupMillis
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val lastBackupStatus: StateFlow<String> = prefs.lastBackupStatus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Not backed up")

    val syncStatus: StateFlow<SyncStatus> = repo.syncStatus
    val syncProgress: StateFlow<Int> = repo.syncProgress
    val lastSyncMessage: StateFlow<String> = repo.lastSyncMessage

    val activeWorkerProfile: StateFlow<WorkerAccount?> = combine(workers, activeWorkspaceId) { list, wsId ->
        if (wsId.isBlank() || wsId == currentUserId) null
        else list.firstOrNull {
            it.uid == currentUserId || it.email.equals(currentUserEmail, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val isAdmin: StateFlow<Boolean> = activeWorkerProfile
        .map { it == null || it.role == "ADMIN" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    init {
        // Initial non-blocking cloud sync if autoSyncEnabled
        viewModelScope.launch {
            val s = prefs.getBusinessSettingsOnce()
            if (s.autoSyncEnabled) {
                repo.syncWithCloud()
            }
        }
    }

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    fun clearMessage() {
        _toastMessage.value = null
    }

    fun updateDateFilter(filter: SavedDateFilter) {
        viewModelScope.launch { prefs.saveDateFilter(filter) }
    }

    fun updateUiSizing(settings: UiSizingSettings) {
        viewModelScope.launch { prefs.saveUiSizing(settings) }
    }

    fun updateBusinessSettings(settings: BusinessSettings) {
        viewModelScope.launch { prefs.saveBusinessSettings(settings) }
    }

    fun updateSecuritySettings(state: SecuritySettingsState) {
        viewModelScope.launch { prefs.saveSecuritySettings(state) }
    }

    fun triggerManualSync() {
        viewModelScope.launch {
            val res = repo.syncWithCloud()
            res.fold(
                onSuccess = { showMessage("Synced: ↑${it.pushedCount} ↓${it.pulledCount}") },
                onFailure = { showMessage("Sync failed: ${it.localizedMessage ?: "Offline"}") }
            )
        }
    }

    fun saveParty(party: Party, onDone: (Party) -> Unit = {}) {
        viewModelScope.launch {
            repo.saveParty(party).fold(
                onSuccess = {
                    showMessage("${party.partyType.name.lowercase().replaceFirstChar { c -> c.uppercase() }} saved")
                    onDone(it)
                },
                onFailure = { showMessage(it.localizedMessage ?: "Failed to save") }
            )
        }
    }

    fun togglePartyActive(partyId: String, active: Boolean) {
        viewModelScope.launch {
            repo.setPartyActive(partyId, active).onFailure { showMessage(it.localizedMessage ?: "Error") }
        }
    }

    fun saveProduct(product: Product, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveProduct(product).fold(
                onSuccess = {
                    showMessage("Product saved")
                    onDone()
                },
                onFailure = { showMessage(it.localizedMessage ?: "Failed to save product") }
            )
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            repo.deleteProduct(productId).fold(
                onSuccess = { showMessage("Product deleted") },
                onFailure = { showMessage(it.localizedMessage ?: "Delete failed") }
            )
        }
    }

    fun adjustStock(productId: String, variantId: String, deltaQty: Double, reason: String) {
        viewModelScope.launch {
            repo.adjustProductStock(productId, variantId, deltaQty, reason).fold(
                onSuccess = { showMessage("Stock updated") },
                onFailure = { showMessage(it.localizedMessage ?: "Stock update failed") }
            )
        }
    }

    fun saveTransaction(
        tx: BusinessTransaction,
        initialPayment: Double = 0.0,
        paymentAccount: String = "Cash",
        onSaved: (BusinessTransaction) -> Unit = {}
    ) {
        viewModelScope.launch {
            repo.saveTransaction(tx, initialPayment, paymentAccount).fold(
                onSuccess = {
                    showMessage("${it.docNumber} saved")
                    onSaved(it)
                },
                onFailure = { showMessage(it.localizedMessage ?: "Save failed") }
            )
        }
    }

    fun updateTransactionStatus(txId: String, status: DocStatus) {
        viewModelScope.launch {
            repo.updateTransactionStatus(txId, status).fold(
                onSuccess = { showMessage("Marked ${status.name}") },
                onFailure = { showMessage(it.localizedMessage ?: "Update failed") }
            )
        }
    }

    fun deleteTransaction(txId: String) {
        viewModelScope.launch {
            repo.deleteTransaction(txId).fold(
                onSuccess = { showMessage("Record deleted safely") },
                onFailure = { showMessage(it.localizedMessage ?: "Delete failed") }
            )
        }
    }

    fun savePayment(payment: PaymentRecord, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            repo.savePayment(payment).fold(
                onSuccess = {
                    showMessage("Payment saved")
                    onSaved()
                },
                onFailure = { showMessage(it.localizedMessage ?: "Payment failed") }
            )
        }
    }

    fun deletePayment(paymentId: String) {
        viewModelScope.launch {
            repo.deletePayment(paymentId).fold(
                onSuccess = { showMessage("Payment deleted & ledger updated") },
                onFailure = { showMessage(it.localizedMessage ?: "Delete failed") }
            )
        }
    }

    fun saveReturn(ret: ReturnRecord, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveReturn(ret).fold(
                onSuccess = {
                    showMessage("${it.returnNumber} saved")
                    onSaved()
                },
                onFailure = { showMessage(it.localizedMessage ?: "Return failed") }
            )
        }
    }

    fun saveExpense(expense: ExpenseRecord, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveExpense(expense).fold(
                onSuccess = {
                    showMessage("Expense saved")
                    onSaved()
                },
                onFailure = { showMessage(it.localizedMessage ?: "Expense save failed") }
            )
        }
    }

    fun deleteExpense(expenseId: String) {
        viewModelScope.launch {
            repo.deleteExpense(expenseId).fold(
                onSuccess = { showMessage("Expense deleted") },
                onFailure = { showMessage(it.localizedMessage ?: "Delete failed") }
            )
        }
    }

    fun observeSummaryState(key: String): Flow<SummaryState?> = repo.observeSummaryState(key)

    fun saveSummaryState(summaryKey: String, hiddenKeys: Set<String>, highlights: Map<String, Long>) {
        viewModelScope.launch {
            repo.updateSummaryState(summaryKey, hiddenKeys, highlights)
        }
    }

    fun addWorker(worker: WorkerAccount) {
        viewModelScope.launch {
            repo.addWorker(worker).fold(
                onSuccess = { showMessage("Worker ${worker.email} saved") },
                onFailure = { showMessage(it.localizedMessage ?: "Failed to add worker") }
            )
        }
    }

    fun removeWorker(worker: WorkerAccount) {
        viewModelScope.launch {
            repo.removeWorker(worker).fold(
                onSuccess = { showMessage("Worker removed") },
                onFailure = { showMessage(it.localizedMessage ?: "Failed to remove worker") }
            )
        }
    }

    fun createCloudBackup(label: String) {
        viewModelScope.launch {
            repo.createCloudBackup(label).fold(
                onSuccess = { showMessage("Cloud backup completed (${it.recordCount} records)") },
                onFailure = { showMessage("Backup failed: ${it.localizedMessage ?: "Error"}") }
            )
        }
    }

    fun allTemplates(settings: BusinessSettings): List<InvoiceTemplateConfig> {
        val defaults = com.example.data.local.EntityMappers.defaultTemplates()
        val merged = defaults.associateBy { it.id }.toMutableMap()
        settings.customTemplates.forEach { merged[it.id] = it }
        return merged.values.toList()
    }

    fun resolveTemplate(settings: BusinessSettings, templateId: String): InvoiceTemplateConfig {
        val all = allTemplates(settings)
        return all.firstOrNull { it.id == templateId }
            ?: all.firstOrNull { it.id == settings.defaultTemplateId }
            ?: all.first()
    }

    fun getPartyBalance(partyId: String): Double {
        return parties.value.firstOrNull { it.id == partyId }?.currentBalance ?: 0.0
    }

    fun filterByDateRange(dateMillis: Long, filter: SavedDateFilter): Boolean {
        val (start, end) = AccountingEngine.resolveDateRange(filter)
        return dateMillis in start..end
    }
}
