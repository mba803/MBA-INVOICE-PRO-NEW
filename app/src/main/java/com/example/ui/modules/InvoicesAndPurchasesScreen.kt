package com.example.ui.modules

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.accounting.AccountingEngine
import com.example.data.local.SavedDateFilter
import com.example.data.model.*
import com.example.export.PdfPrintEngine
import com.example.ui.components.*
import com.example.ui.home.*
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters

@Composable
fun TransactionsListScreen(
    vm: MainViewModel,
    docType: DocType,
    onCreateNew: () -> Unit,
    onEditTx: (String) -> Unit,
    onPreviewTx: (String) -> Unit,
    onOpenReturn: (String, DocType) -> Unit,
    onOpenTemplateEditor: (String, BusinessTransaction) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val sizing = LocalUiSizing.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val security by vm.securitySettings.collectAsStateWithLifecycle()
    val dateFilter by vm.dateFilter.collectAsStateWithLifecycle()
    val allTxs by vm.transactions.collectAsStateWithLifecycle()
    val allParties by vm.parties.collectAsStateWithLifecycle()

    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<DocStatus?>(null) }
    var sortDescending by remember { mutableStateOf(true) }
    var showBulkShareDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<BusinessTransaction?>(null) }
    var payCandidate by remember { mutableStateOf<BusinessTransaction?>(null) }

    val (startMs, endMs) = remember(dateFilter) { AccountingEngine.resolveDateRange(dateFilter) }
    val filtered = remember(allTxs, docType, search, statusFilter, sortDescending, startMs, endMs) {
        val q = search.trim().lowercase()
        allTxs.filter { tx ->
            tx.docType == docType &&
                tx.dateMillis in startMs..endMs &&
                (statusFilter == null || tx.status == statusFilter) &&
                (q.isEmpty() || tx.docNumber.lowercase().contains(q) || tx.partyName.lowercase().contains(q))
        }.let { list ->
            if (sortDescending) list.sortedByDescending { it.dateMillis } else list.sortedBy { it.dateMillis }
        }
    }

    val title = when (docType) {
        DocType.INVOICE -> "Invoices"
        DocType.PURCHASE -> "Vendor Bills (Purchases)"
        DocType.ESTIMATE -> "Estimates & Quotations"
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CompactTopBar(
                title = title,
                onBack = onBack,
                actions = {
                    if (docType == DocType.INVOICE) {
                        TextButton(
                            onClick = { showBulkShareDialog = true },
                            modifier = Modifier.testTag("bulk_share_button")
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Bulk PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = { sortDescending = !sortDescending }) {
                        Icon(Icons.Default.SwapVert, contentDescription = "Toggle Sort")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreateNew,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when (docType) {
                        DocType.INVOICE -> "New Invoice"
                        DocType.PURCHASE -> "New Vendor Bill"
                        DocType.ESTIMATE -> "New Estimate"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactSearchField(
                value = search,
                onValueChange = { search = it },
                placeholder = "Search number or party name..."
            )

            DateFilterDropdownRow(
                context = context,
                filter = dateFilter,
                onFilterChange = { vm.updateDateFilter(it) }
            )

            // Status filter chips + total
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text("All (${filtered.size})", fontSize = 10.sp) }
                    )
                    FilterChip(
                        selected = statusFilter == DocStatus.PAID,
                        onClick = { statusFilter = if (statusFilter == DocStatus.PAID) null else DocStatus.PAID },
                        label = { Text("Paid", fontSize = 10.sp) }
                    )
                    FilterChip(
                        selected = statusFilter == DocStatus.PENDING,
                        onClick = { statusFilter = if (statusFilter == DocStatus.PENDING) null else DocStatus.PENDING },
                        label = { Text("Pending", fontSize = 10.sp) }
                    )
                }
                Text(
                    Formatters.money(filtered.sumOf { it.grandTotal }, settings.currencySymbol),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("No records match the current filter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = 72.dp)
                ) {
                    items(filtered, key = { it.id }) { tx ->
                        var menuOpen by remember { mutableStateOf(false) }
                        Surface(
                            onClick = { onEditTx(tx.id) },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth().heightIn(min = sizing.rowHeightDp.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        tx.partyName.ifBlank { "Walk-in" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = (15f * sizing.textSizeScale).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${tx.docNumber} • ${Formatters.date(tx.dateMillis, settings.dateFormatPattern)} • Bal: ${Formatters.moneyPlain(tx.remainingBalance)}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        Formatters.money(tx.grandTotal, settings.currencySymbol),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                    StatusPill(tx.status, fontSizeSp = 8.5f)
                                }
                                Box {
                                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Options", modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        DropdownMenuItem(text = { Text("Edit") }, onClick = { menuOpen = false; onEditTx(tx.id) })
                                        DropdownMenuItem(text = { Text("Preview") }, onClick = { menuOpen = false; onPreviewTx(tx.id) })
                                        if (docType != DocType.ESTIMATE) {
                                            DropdownMenuItem(text = { Text("Add Payment") }, onClick = { menuOpen = false; payCandidate = tx })
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Mark Received") },
                                            onClick = { menuOpen = false; vm.updateTransactionStatus(tx.id, DocStatus.RECEIVED) }
                                        )
                                        if (docType != DocType.ESTIMATE) {
                                            DropdownMenuItem(
                                                text = { Text(if (docType == DocType.INVOICE) "Mark Sale Return" else "Mark Purchase Return") },
                                                onClick = { menuOpen = false; onOpenReturn(tx.id, docType) }
                                            )
                                        }
                                        DropdownMenuItem(text = { Text("Send Image") }, onClick = { menuOpen = false; shareTxAsImage(context, vm, tx, settings, allParties) })
                                        DropdownMenuItem(text = { Text("Send PDF") }, onClick = { menuOpen = false; shareTxAsPdf(context, vm, tx, settings, allParties) })
                                        DropdownMenuItem(text = { Text("Print") }, onClick = { menuOpen = false; printTx(context, vm, tx, settings, allParties) })
                                        DropdownMenuItem(
                                            text = { Text("Print Settings") },
                                            onClick = { menuOpen = false; onOpenTemplateEditor(tx.templateId, tx) }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) },
                                            onClick = {
                                                menuOpen = false
                                                if (security.deleteProtection) deleteCandidate = tx else vm.deleteTransaction(tx.id)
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
    }

    if (showBulkShareDialog) {
        BulkInvoiceShareDialog(
            invoices = allTxs.filter { it.docType == DocType.INVOICE },
            settings = settings,
            parties = allParties,
            onDismiss = { showBulkShareDialog = false }
        )
    }

    if (deleteCandidate != null) {
        ConfirmYesNoDialog(
            title = "Delete ${deleteCandidate!!.docNumber}?",
            message = "Delete this document and automatically restore stock and ledger balance?",
            onConfirm = { vm.deleteTransaction(deleteCandidate!!.id); deleteCandidate = null },
            onDismiss = { deleteCandidate = null }
        )
    }

    if (payCandidate != null) {
        QuickInvoicePaymentDialog(
            tx = payCandidate!!,
            currency = settings.currencySymbol,
            accounts = settings.paymentAccounts,
            onDismiss = { payCandidate = null },
            onSave = { amount, account ->
                val tx = payCandidate!!
                vm.savePayment(
                    PaymentRecord(
                        partyType = if (docType == DocType.PURCHASE) PartyType.VENDOR else PartyType.CUSTOMER,
                        partyId = tx.partyId,
                        partyName = tx.partyName,
                        transactionId = tx.id,
                        transactionNumber = tx.docNumber,
                        allocations = listOf(PaymentAllocation(tx.id, tx.docNumber, amount)),
                        accountName = account,
                        paymentType = PaymentType.PAYMENT,
                        amount = amount,
                        dateMillis = System.currentTimeMillis(),
                        notes = "Payment for ${tx.docNumber}"
                    )
                ) { payCandidate = null }
            }
        )
    }
}

@Composable
private fun BulkInvoiceShareDialog(
    invoices: List<BusinessTransaction>,
    settings: BusinessSettings,
    parties: List<Party>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var bulkFilter by remember { mutableStateOf(SavedDateFilter(DateFilterType.DAILY)) }
    val (s, e) = remember(bulkFilter) { AccountingEngine.resolveDateRange(bulkFilter) }
    val matched = remember(invoices, s, e) {
        invoices.filter { it.dateMillis in s..e }.sortedBy { it.dateMillis }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bulk Invoice PDF Share", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Select range to combine matching invoices into one A4 PDF:", fontSize = 12.sp)
                DateFilterDropdownRow(context = context, filter = bulkFilter, onFilterChange = { bulkFilter = it })
                Text("Matching invoices: ${matched.size} (Total ${Formatters.money(matched.sumOf { it.grandTotal }, settings.currencySymbol)})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        },
        confirmButton = {
            Button(
                enabled = matched.isNotEmpty(),
                onClick = {
                    val balMap = parties.associate { it.id to it.currentBalance }
                    val pdf = PdfPrintEngine.renderBulkInvoicesPdf(context, matched, settings, balMap, bulkFilter.filterType.label)
                    PdfPrintEngine.shareFile(context, pdf, "application/pdf", "Share Bulk Invoices PDF")
                    onDismiss()
                }
            ) {
                Text("Generate & Share PDF", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
