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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.accounting.AccountingEngine
import com.example.data.model.*
import com.example.export.PdfPrintEngine
import com.example.ui.components.*
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters

@Composable
fun PaymentsScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val sizing = LocalUiSizing.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val security by vm.securitySettings.collectAsStateWithLifecycle()
    val dateFilter by vm.dateFilter.collectAsStateWithLifecycle()
    val payments by vm.payments.collectAsStateWithLifecycle()
    val parties by vm.parties.collectAsStateWithLifecycle()
    val transactions by vm.transactions.collectAsStateWithLifecycle()

    var search by remember { mutableStateOf("") }
    var filterPartyType by remember { mutableStateOf<PartyType?>(null) }
    var editingPayment by remember { mutableStateOf<PaymentRecord?>(null) }
    var deleteCandidate by remember { mutableStateOf<PaymentRecord?>(null) }

    val (startMs, endMs) = remember(dateFilter) { AccountingEngine.resolveDateRange(dateFilter) }
    val filtered = remember(payments, search, filterPartyType, startMs, endMs) {
        val q = search.trim().lowercase()
        payments.filter { p ->
            p.dateMillis in startMs..endMs &&
                (filterPartyType == null || p.partyType == filterPartyType) &&
                (q.isEmpty() || p.partyName.lowercase().contains(q) || p.accountName.lowercase().contains(q) || p.transactionNumber.lowercase().contains(q))
        }.sortedByDescending { it.dateMillis }
    }

    val customerTotal = remember(filtered) {
        filtered.filter { it.partyType == PartyType.CUSTOMER && it.paymentType != PaymentType.REFUND }.sumOf { it.amount }
    }
    val vendorTotal = remember(filtered) {
        filtered.filter { it.partyType == PartyType.VENDOR && it.paymentType != PaymentType.REFUND }.sumOf { it.amount }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CompactTopBar(title = "Payments & Receipts", onBack = onBack)
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editingPayment = PaymentRecord() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(40.dp).testTag("add_payment_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Payment", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactSearchField(value = search, onValueChange = { search = it }, placeholder = "Search customer/vendor, account, or ref...")
            DateFilterDropdownRow(context = context, filter = dateFilter, onFilterChange = { vm.updateDateFilter(it) })

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = filterPartyType == null, onClick = { filterPartyType = null }, label = { Text("All", fontSize = 10.5.sp) })
                FilterChip(selected = filterPartyType == PartyType.CUSTOMER, onClick = { filterPartyType = PartyType.CUSTOMER }, label = { Text("Received (${Formatters.moneyPlain(customerTotal)})", fontSize = 10.5.sp) })
                FilterChip(selected = filterPartyType == PartyType.VENDOR, onClick = { filterPartyType = PartyType.VENDOR }, label = { Text("Paid Out (${Formatters.moneyPlain(vendorTotal)})", fontSize = 10.5.sp) })
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 72.dp)
            ) {
                items(filtered, key = { it.id }) { p ->
                    var menuOpen by remember { mutableStateOf(false) }
                    Surface(
                        onClick = { editingPayment = p },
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
                                Text(p.partyName.ifBlank { "Party" }, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${p.paymentType.name} • ${p.accountName} • ${Formatters.date(p.dateMillis)}${if (p.transactionNumber.isNotBlank()) " • ${p.transactionNumber}" else ""}",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                Formatters.money(p.amount, settings.currencySymbol),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = if (p.paymentType == PaymentType.REFUND) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                            Box {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Payment options", modifier = Modifier.size(16.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(text = { Text("Edit") }, onClick = { menuOpen = false; editingPayment = p })
                                    DropdownMenuItem(
                                        text = { Text("Share Receipt Image") },
                                        onClick = {
                                            menuOpen = false
                                            val rows = listOf(listOf(Formatters.date(p.dateMillis), p.partyName, p.paymentType.name, p.accountName, Formatters.money(p.amount, settings.currencySymbol)))
                                            val bmp = PdfPrintEngine.renderTableReportBitmap("Payment Receipt", p.notes.ifBlank { p.transactionNumber }, listOf("Date", "Party", "Type", "Account", "Amount"), rows, settings)
                                            val f = PdfPrintEngine.saveBitmapToCachePng(context, bmp, "Receipt")
                                            PdfPrintEngine.shareFile(context, f, "image/png", "Share Payment Receipt")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share Receipt PDF") },
                                        onClick = {
                                            menuOpen = false
                                            val rows = listOf(listOf(Formatters.date(p.dateMillis), p.partyName, p.paymentType.name, p.accountName, Formatters.money(p.amount, settings.currencySymbol)))
                                            val pdf = PdfPrintEngine.renderTableReportPdf(context, "Payment Receipt", p.notes.ifBlank { p.transactionNumber }, listOf("Date", "Party", "Type", "Account", "Amount"), rows, settings)
                                            PdfPrintEngine.shareFile(context, pdf, "application/pdf", "Share Payment Receipt PDF")
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) },
                                        onClick = {
                                            menuOpen = false
                                            if (security.deleteProtection) deleteCandidate = p else vm.deletePayment(p.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingPayment != null) {
        AddEditPaymentDialog(
            initial = editingPayment!!,
            parties = parties,
            transactions = transactions,
            accounts = settings.paymentAccounts,
            currency = settings.currencySymbol,
            onDismiss = { editingPayment = null },
            onSave = { rec -> vm.savePayment(rec) { editingPayment = null } }
        )
    }

    if (deleteCandidate != null) {
        ConfirmYesNoDialog(
            title = "Delete Payment?",
            message = "Delete ${Formatters.money(deleteCandidate!!.amount, settings.currencySymbol)} for ${deleteCandidate!!.partyName}? Invoice paid state and party balance will update automatically.",
            onConfirm = { vm.deletePayment(deleteCandidate!!.id); deleteCandidate = null },
            onDismiss = { deleteCandidate = null }
        )
    }
}

@Composable
private fun AddEditPaymentDialog(
    initial: PaymentRecord,
    parties: List<Party>,
    transactions: List<BusinessTransaction>,
    accounts: List<PaymentAccount>,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (PaymentRecord) -> Unit
) {
    val context = LocalContext.current
    var partyType by remember { mutableStateOf(initial.partyType) }
    val typedParties = remember(parties, partyType) { parties.filter { it.partyType == partyType && it.active } }
    var selectedPartyId by remember(initial, typedParties) { mutableStateOf(initial.partyId.ifBlank { typedParties.firstOrNull()?.id ?: "" }) }
    val party = typedParties.firstOrNull { it.id == selectedPartyId }

    val openTxs = remember(transactions, selectedPartyId, partyType) {
        val doc = if (partyType == PartyType.CUSTOMER) DocType.INVOICE else DocType.PURCHASE
        transactions.filter { it.partyId == selectedPartyId && it.docType == doc && it.remainingBalance > 0.01 }
            .sortedBy { it.dateMillis }
    }

    var paymentType by remember { mutableStateOf(initial.paymentType) }
    var amountStr by remember { mutableStateOf(if (initial.amount > 0) Formatters.qty(initial.amount) else "") }
    var selectedAccount by remember { mutableStateOf(initial.accountName.ifBlank { accounts.firstOrNull()?.name ?: "Cash" }) }
    var customAcc by remember { mutableStateOf("") }
    var isCustomAcc by remember { mutableStateOf(false) }
    var dateMillis by remember { mutableStateOf(initial.dateMillis) }
    var notes by remember { mutableStateOf(initial.notes) }
    var autoAllocate by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Record Payment" else "Edit Payment", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = partyType == PartyType.CUSTOMER, onClick = { partyType = PartyType.CUSTOMER; selectedPartyId = parties.firstOrNull { it.partyType == PartyType.CUSTOMER }?.id ?: "" }, label = { Text("Customer", fontSize = 11.sp) })
                    FilterChip(selected = partyType == PartyType.VENDOR, onClick = { partyType = PartyType.VENDOR; selectedPartyId = parties.firstOrNull { it.partyType == PartyType.VENDOR }?.id ?: "" }, label = { Text("Vendor", fontSize = 11.sp) })
                }

                // Party quick chips
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    typedParties.forEach { p ->
                        FilterChip(selected = p.id == selectedPartyId, onClick = { selectedPartyId = p.id }, label = { Text("${p.name} (${Formatters.moneyPlain(p.currentBalance)})", fontSize = 10.5.sp) })
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PaymentType.entries.forEach { pt ->
                        FilterChip(selected = paymentType == pt, onClick = { paymentType = pt }, label = { Text(pt.name, fontSize = 10.sp) })
                    }
                }

                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text("Amount ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    accounts.forEach { a ->
                        FilterChip(selected = !isCustomAcc && selectedAccount == a.name, onClick = { isCustomAcc = false; selectedAccount = a.name }, label = { Text(a.name, fontSize = 10.5.sp) })
                    }
                    FilterChip(selected = isCustomAcc, onClick = { isCustomAcc = true }, label = { Text("+ Custom", fontSize = 10.5.sp) })
                }
                if (isCustomAcc) {
                    OutlinedTextField(value = customAcc, onValueChange = { customAcc = it }, label = { Text("Custom Account") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { pickDate(context, dateMillis) { dateMillis = it } }, modifier = Modifier.height(34.dp)) {
                        Text("Date: ${Formatters.date(dateMillis)}", fontSize = 11.sp)
                    }
                    if (openTxs.isNotEmpty() && paymentType == PaymentType.PAYMENT) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = autoAllocate, onCheckedChange = { autoAllocate = it })
                            Text("Auto-adjust bills (${openTxs.size})", fontSize = 10.sp)
                        }
                    }
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amountStr.toDoubleOrNull() ?: 0.0
                if (party != null && amt > 0.0) {
                    val allocs = mutableListOf<PaymentAllocation>()
                    if (autoAllocate && paymentType == PaymentType.PAYMENT && openTxs.isNotEmpty()) {
                        var rem = amt
                        for (tx in openTxs) {
                            if (rem <= 0.009) break
                            val applyAmt = minOf(rem, tx.remainingBalance)
                            allocs += PaymentAllocation(tx.id, tx.docNumber, AccountingEngine.round2(applyAmt))
                            rem -= applyAmt
                        }
                    }
                    val acc = if (isCustomAcc && customAcc.isNotBlank()) customAcc.trim() else selectedAccount
                    onSave(
                        initial.copy(
                            partyType = partyType,
                            partyId = party.id,
                            partyName = party.name,
                            transactionId = allocs.firstOrNull()?.transactionId ?: initial.transactionId,
                            transactionNumber = if (allocs.size == 1) allocs.first().docNumber else if (allocs.size > 1) "${allocs.size} bills" else "",
                            allocations = allocs,
                            accountName = acc,
                            paymentType = paymentType,
                            amount = amt,
                            dateMillis = dateMillis,
                            notes = notes.trim()
                        )
                    )
                }
            }) { Text("Save Payment", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
