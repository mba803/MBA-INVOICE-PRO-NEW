package com.example.ui.modules

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.accounting.AccountingEngine
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters

@Composable
fun ExpensesScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val sizing = LocalUiSizing.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val security by vm.securitySettings.collectAsStateWithLifecycle()
    val dateFilter by vm.dateFilter.collectAsStateWithLifecycle()
    val expenses by vm.expenses.collectAsStateWithLifecycle()

    var search by remember { mutableStateOf("") }
    var editingExpense by remember { mutableStateOf<ExpenseRecord?>(null) }
    var deleteCandidate by remember { mutableStateOf<ExpenseRecord?>(null) }

    val (startMs, endMs) = remember(dateFilter) { AccountingEngine.resolveDateRange(dateFilter) }
    val filtered = remember(expenses, search, startMs, endMs) {
        val q = search.trim().lowercase()
        expenses.filter { e ->
            e.dateMillis in startMs..endMs &&
                (q.isEmpty() || e.category.lowercase().contains(q) || e.description.lowercase().contains(q))
        }.sortedByDescending { it.dateMillis }
    }
    val totalExpenses = remember(filtered) { filtered.sumOf { it.amount } }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { CompactTopBar(title = "Expenses", onBack = onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editingExpense = ExpenseRecord() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Expense", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactSearchField(value = search, onValueChange = { search = it }, placeholder = "Search expense category or description...")
            DateFilterDropdownRow(context = context, filter = dateFilter, onFilterChange = { vm.updateDateFilter(it) })

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Expenses (${filtered.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(Formatters.money(totalExpenses, settings.currencySymbol), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 72.dp)
            ) {
                items(filtered, key = { it.id }) { exp ->
                    Surface(
                        onClick = { editingExpense = exp },
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth().heightIn(min = sizing.rowHeightDp.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(exp.category, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text(
                                    "${Formatters.date(exp.dateMillis)} • ${exp.accountName}${if (exp.description.isNotBlank()) " • ${exp.description}" else ""}",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(Formatters.money(exp.amount, settings.currencySymbol), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                            IconButton(
                                onClick = {
                                    if (security.deleteProtection) deleteCandidate = exp else vm.deleteExpense(exp.id)
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete expense", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingExpense != null) {
        val e = editingExpense!!
        var category by remember(e) { mutableStateOf(e.category) }
        var amountStr by remember(e) { mutableStateOf(if (e.amount > 0) Formatters.qty(e.amount) else "") }
        var accountName by remember(e) { mutableStateOf(e.accountName) }
        var description by remember(e) { mutableStateOf(e.description) }
        var dateMillis by remember(e) { mutableStateOf(e.dateMillis) }
        val presets = listOf("Rent", "Salaries", "Utilities", "Transport", "Packaging", "Food", "Misc")

        AlertDialog(
            onDismissRequest = { editingExpense = null },
            title = { Text(if (e.id.isBlank()) "Add Expense" else "Edit Expense", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        presets.forEach { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat, fontSize = 10.5.sp) })
                        }
                    }
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Amount *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        settings.paymentAccounts.forEach { acc ->
                            FilterChip(selected = accountName == acc.name, onClick = { accountName = acc.name }, label = { Text(acc.name, fontSize = 10.5.sp) })
                        }
                    }
                    OutlinedButton(onClick = { pickDate(context, dateMillis) { dateMillis = it } }, modifier = Modifier.fillMaxWidth()) {
                        Text("Date: ${Formatters.date(dateMillis)}")
                    }
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description / Notes") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amountStr.toDoubleOrNull() ?: 0.0
                    if (category.isNotBlank() && amt > 0) {
                        vm.saveExpense(
                            e.copy(category = category.trim(), amount = amt, accountName = accountName, dateMillis = dateMillis, description = description.trim())
                        ) { editingExpense = null }
                    }
                }) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { editingExpense = null }) { Text("Cancel") } }
        )
    }

    if (deleteCandidate != null) {
        ConfirmYesNoDialog(
            title = "Delete Expense?",
            message = "Delete ${deleteCandidate!!.category} (${Formatters.money(deleteCandidate!!.amount, settings.currencySymbol)})?",
            onConfirm = { vm.deleteExpense(deleteCandidate!!.id); deleteCandidate = null },
            onDismiss = { deleteCandidate = null }
        )
    }
}

@Composable
fun ReturnsScreen(
    vm: MainViewModel,
    preselectedTxId: String?,
    preselectedDocType: DocType?,
    onBack: () -> Unit
) {
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val returns by vm.returns.collectAsStateWithLifecycle()
    val transactions by vm.transactions.collectAsStateWithLifecycle()

    var showCreateDialog by remember(preselectedTxId) { mutableStateOf(preselectedTxId != null) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { CompactTopBar(title = "Sale & Purchase Returns", onBack = onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Icon(Icons.Default.AssignmentReturn, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New Return", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (returns.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("No returns recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(returns.sortedByDescending { it.dateMillis }, key = { it.id }) { ret ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${ret.returnNumber} • ${ret.partyName}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(
                                        "${ret.returnType.name.replace("_", " ")} on ${ret.originalDocNumber} • ${Formatters.date(ret.dateMillis)} • ${ret.settlementMode.name}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(Formatters.money(ret.totalAmount, settings.currencySymbol), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateReturnDialog(
            preselectedTxId = preselectedTxId,
            preselectedDocType = preselectedDocType,
            transactions = transactions,
            accounts = settings.paymentAccounts,
            currency = settings.currencySymbol,
            onDismiss = { showCreateDialog = false },
            onSave = { ret -> vm.saveReturn(ret) { showCreateDialog = false } }
        )
    }
}

@Composable
private fun CreateReturnDialog(
    preselectedTxId: String?,
    preselectedDocType: DocType?,
    transactions: List<BusinessTransaction>,
    accounts: List<PaymentAccount>,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (ReturnRecord) -> Unit
) {
    var returnType by remember {
        mutableStateOf(
            if (preselectedDocType == DocType.PURCHASE) ReturnType.PURCHASE_RETURN else ReturnType.SALE_RETURN
        )
    }
    val eligibleTxs = remember(transactions, returnType) {
        val targetDoc = if (returnType == ReturnType.SALE_RETURN) DocType.INVOICE else DocType.PURCHASE
        transactions.filter { it.docType == targetDoc && it.items.isNotEmpty() }.sortedByDescending { it.dateMillis }
    }
    var selectedTxId by remember(eligibleTxs, preselectedTxId) {
        mutableStateOf(preselectedTxId ?: eligibleTxs.firstOrNull()?.id ?: "")
    }
    val selectedTx = eligibleTxs.firstOrNull { it.id == selectedTxId }
    var returnedQtys by remember(selectedTx?.id) {
        mutableStateOf(selectedTx?.items?.associate { it.lineId to "0" } ?: emptyMap())
    }
    var settlementMode by remember { mutableStateOf(SettlementMode.BALANCE_ADJUST) }
    var accountName by remember { mutableStateOf(accounts.firstOrNull()?.name ?: "Cash") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Return", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = returnType == ReturnType.SALE_RETURN, onClick = { returnType = ReturnType.SALE_RETURN }, label = { Text("Sale Return", fontSize = 11.sp) })
                    FilterChip(selected = returnType == ReturnType.PURCHASE_RETURN, onClick = { returnType = ReturnType.PURCHASE_RETURN }, label = { Text("Purchase Return", fontSize = 11.sp) })
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    eligibleTxs.forEach { tx ->
                        FilterChip(selected = tx.id == selectedTxId, onClick = { selectedTxId = tx.id }, label = { Text("${tx.docNumber} (${tx.partyName})", fontSize = 10.5.sp) })
                    }
                }
                if (selectedTx != null) {
                    LazyColumn(modifier = Modifier.heightIn(max = 170.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(selectedTx.items, key = { it.lineId }) { item ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.productName, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                    Text("Billed: ${Formatters.qty(item.qty)} × ${Formatters.moneyPlain(item.rate)}", fontSize = 10.sp)
                                }
                                OutlinedTextField(
                                    value = returnedQtys[item.lineId] ?: "0",
                                    onValueChange = { v -> returnedQtys = returnedQtys + (item.lineId to v) },
                                    label = { Text("Ret Qty", fontSize = 9.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.width(80.dp)
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = settlementMode == SettlementMode.BALANCE_ADJUST, onClick = { settlementMode = SettlementMode.BALANCE_ADJUST }, label = { Text("Adjust Ledger", fontSize = 10.5.sp) })
                    FilterChip(selected = settlementMode == SettlementMode.CASH_REFUND, onClick = { settlementMode = SettlementMode.CASH_REFUND }, label = { Text("Cash Refund", fontSize = 10.5.sp) })
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Return Reason") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = selectedTx != null,
                onClick = {
                    val tx = selectedTx ?: return@Button
                    val retItems = tx.items.mapNotNull { item ->
                        val rq = (returnedQtys[item.lineId]?.toDoubleOrNull() ?: 0.0).coerceIn(0.0, item.qty)
                        if (rq <= 0.0) null
                        else ReturnLineItem(
                            productId = item.productId,
                            productName = item.productName,
                            variantId = item.variantId,
                            variantLabel = item.variantLabel,
                            returnedQty = rq,
                            rate = item.rate,
                            purchaseRate = item.purchaseRate,
                            lineTotal = AccountingEngine.round2(rq * item.rate)
                        )
                    }
                    if (retItems.isNotEmpty()) {
                        onSave(
                            ReturnRecord(
                                returnType = returnType,
                                originalTxId = tx.id,
                                originalDocNumber = tx.docNumber,
                                partyId = tx.partyId,
                                partyName = tx.partyName,
                                dateMillis = System.currentTimeMillis(),
                                items = retItems,
                                settlementMode = settlementMode,
                                accountName = accountName,
                                notes = notes.trim()
                            )
                        )
                    }
                }
            ) { Text("Save Return", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
