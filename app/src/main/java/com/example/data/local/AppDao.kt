package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {

    // --- PARTIES ---
    @Query("SELECT * FROM parties WHERE deleted = 0 ORDER BY name ASC")
    fun observeAllParties(): Flow<List<PartyEntity>>

    @Query("SELECT * FROM parties WHERE deleted = 0")
    suspend fun getAllPartiesOnce(): List<PartyEntity>

    @Query("SELECT * FROM parties")
    suspend fun getAllPartiesIncludingDeleted(): List<PartyEntity>

    @Query("SELECT * FROM parties WHERE id = :id LIMIT 1")
    suspend fun getPartyById(id: String): PartyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParty(party: PartyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParties(parties: List<PartyEntity>)

    @Query("UPDATE parties SET currentBalance = :balance, updatedAtMillis = :updatedAt, syncPending = 1 WHERE id = :partyId")
    suspend fun updatePartyBalance(partyId: String, balance: Double, updatedAt: Long)

    // --- PRODUCTS ---
    @Query("SELECT * FROM products WHERE deleted = 0 ORDER BY name ASC")
    fun observeAllProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE deleted = 0")
    suspend fun getAllProductsOnce(): List<ProductEntity>

    @Query("SELECT * FROM products")
    suspend fun getAllProductsIncludingDeleted(): List<ProductEntity>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(products: List<ProductEntity>)

    // --- TRANSACTIONS ---
    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY dateMillis DESC, createdAtMillis DESC")
    fun observeAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deleted = 0")
    suspend fun getAllTransactionsOnce(): List<TransactionEntity>

    @Query("SELECT * FROM transactions")
    suspend fun getAllTransactionsIncludingDeleted(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND partyId = :partyId")
    suspend fun getTransactionsForParty(partyId: String): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransaction(tx: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransactions(txs: List<TransactionEntity>)

    // --- PAYMENTS ---
    @Query("SELECT * FROM payments WHERE deleted = 0 ORDER BY dateMillis DESC, createdAtMillis DESC")
    fun observeAllPayments(): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments WHERE deleted = 0")
    suspend fun getAllPaymentsOnce(): List<PaymentEntity>

    @Query("SELECT * FROM payments")
    suspend fun getAllPaymentsIncludingDeleted(): List<PaymentEntity>

    @Query("SELECT * FROM payments WHERE id = :id LIMIT 1")
    suspend fun getPaymentById(id: String): PaymentEntity?

    @Query("SELECT * FROM payments WHERE deleted = 0 AND partyId = :partyId")
    suspend fun getPaymentsForParty(partyId: String): List<PaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayment(payment: PaymentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayments(payments: List<PaymentEntity>)

    // --- RETURNS ---
    @Query("SELECT * FROM returns WHERE deleted = 0 ORDER BY dateMillis DESC, createdAtMillis DESC")
    fun observeAllReturns(): Flow<List<ReturnEntity>>

    @Query("SELECT * FROM returns WHERE deleted = 0")
    suspend fun getAllReturnsOnce(): List<ReturnEntity>

    @Query("SELECT * FROM returns")
    suspend fun getAllReturnsIncludingDeleted(): List<ReturnEntity>

    @Query("SELECT * FROM returns WHERE id = :id LIMIT 1")
    suspend fun getReturnById(id: String): ReturnEntity?

    @Query("SELECT * FROM returns WHERE deleted = 0 AND partyId = :partyId")
    suspend fun getReturnsForParty(partyId: String): List<ReturnEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReturn(ret: ReturnEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReturns(rets: List<ReturnEntity>)

    // --- EXPENSES ---
    @Query("SELECT * FROM expenses WHERE deleted = 0 ORDER BY dateMillis DESC, createdAtMillis DESC")
    fun observeAllExpenses(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE deleted = 0")
    suspend fun getAllExpensesOnce(): List<ExpenseEntity>

    @Query("SELECT * FROM expenses")
    suspend fun getAllExpensesIncludingDeleted(): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE id = :id LIMIT 1")
    suspend fun getExpenseById(id: String): ExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(expense: ExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpenses(expenses: List<ExpenseEntity>)

    // --- SUMMARY STATES ---
    @Query("SELECT * FROM summary_states WHERE summaryKey = :key LIMIT 1")
    fun observeSummaryState(key: String): Flow<SummaryStateEntity?>

    @Query("SELECT * FROM summary_states")
    suspend fun getAllSummaryStatesOnce(): List<SummaryStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSummaryState(state: SummaryStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSummaryStates(states: List<SummaryStateEntity>)

    // --- ACTIVITY LOGS ---
    @Query("SELECT * FROM activity_logs ORDER BY timestampMillis DESC LIMIT 500")
    fun observeActivityLogs(): Flow<List<ActivityLogEntity>>

    @Query("SELECT * FROM activity_logs WHERE syncPending = 1")
    suspend fun getPendingActivityLogs(): List<ActivityLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertActivityLog(log: ActivityLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertActivityLogs(logs: List<ActivityLogEntity>)

    // --- WORKERS & DEVICES & BACKUPS ---
    @Query("SELECT * FROM workers ORDER BY role ASC, email ASC")
    fun observeWorkers(): Flow<List<WorkerEntity>>

    @Query("SELECT * FROM workers")
    suspend fun getWorkersOnce(): List<WorkerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorker(worker: WorkerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkers(workers: List<WorkerEntity>)

    @Query("DELETE FROM workers WHERE id = :workerId")
    suspend fun deleteWorkerById(workerId: String)

    @Query("SELECT * FROM devices ORDER BY lastSyncMillis DESC")
    fun observeDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices")
    suspend fun getDevicesOnce(): List<DeviceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: DeviceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevices(devices: List<DeviceEntity>)

    @Query("DELETE FROM devices WHERE id = :deviceId")
    suspend fun deleteDeviceById(deviceId: String)

    @Query("SELECT * FROM backups ORDER BY timestampMillis DESC")
    fun observeBackups(): Flow<List<BackupCheckpointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBackup(backup: BackupCheckpointEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBackups(backups: List<BackupCheckpointEntity>)

    @Transaction
    suspend fun runInTransaction(block: suspend () -> Unit) {
        block()
    }

    @Query("DELETE FROM parties")
    suspend fun clearParties()

    @Query("DELETE FROM products")
    suspend fun clearProducts()

    @Query("DELETE FROM transactions")
    suspend fun clearTransactions()

    @Query("DELETE FROM payments")
    suspend fun clearPayments()

    @Query("DELETE FROM returns")
    suspend fun clearReturns()

    @Query("DELETE FROM expenses")
    suspend fun clearExpenses()

    @Query("DELETE FROM summary_states")
    suspend fun clearSummaryStates()
}
