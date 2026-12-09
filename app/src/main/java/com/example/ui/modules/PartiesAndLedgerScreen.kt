package com.example.ui.modules

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.accounting.AccountingEngine
import com.example.data.model.*
import com.example.export.PdfPrintEngine
import com.example.ui.billing.readContactFromUri
import com.example.ui.components.CompactSearchField
import com.example.ui.components.CompactTopBar
import com.example.ui.components.DateFilterDropdownRow
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters

@Composable
fun PartiesListScreen(
    vm: MainViewModel,
    initialPartyType: PartyType,
    onOpenLedger: (Party) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val sizing = LocalUiSizing.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val allParties by vm.parties.collectAsStateWithLifecycle()
    val allTransactions by vm.transactions.collectAsStateWithLifecycle()
    val allPayments by vm.payments.collectAsStateWithLifecycle()

    var partyType by remember(initialPartyType) { mutableStateOf(initialPartyType) }
    var search by remember { mutableStateOf("") }
    var showInactive by remember { mutableStateOf(false) }
    var editingParty by remember { mutableStateOf<Party?>(null) }
    var viewingHistoryParty by remember { mutableStateOf<Party?>(null) }

    val filtered = remember(allParties, partyType, search, showInactive) {
        val q = search.trim().lowercase()
        allParties.filter { p ->
            p.partyType == partyType &&
                (showInactive || p.active) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.phone.lowercase().contains(q))
        }.sortedBy { it.name.lowercase() }
    }

    val totalBalance = remember(filtered) { filtered.sumOf { it.currentBalance } }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CompactTopBar(
                title = if (partyType == PartyType.CUSTOMER) "Shop (Customers)" else "Vendors",
                onBack = onBack,
                actions = {
                    FilterChip(
                        selected = showInactive,
                        onClick = { showInactive = !showInactive },
                        label = { Text("Inactive", fontSize = 10.sp) }
                    )
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editingParty = Party(partyType = partyType) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (partyType == PartyType.CUSTOMER) "Add Shop" else "Add Vendor", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = partyType == PartyType.CUSTOMER,
                    onClick = { partyType = PartyType.CUSTOMER },
                    label = { Text("Customers", fontWeight = FontWeight.Bold, fontSize = 11.5.sp) }
                )
                FilterChip(
                    selected = partyType == PartyType.VENDOR,
                    onClick = { partyType = PartyType.VENDOR },
                    label = { Text("Vendors", fontWeight = FontWeight.Bold, fontSize = 11.5.sp) }
                )
                Spacer(Modifier.weight(1f))
                Text(
                    Formatters.money(totalBalance, settings.currencySymbol),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            CompactSearchField(
                value = search,
                onValueChange = { search = it },
                placeholder = "Search name or phone..."
            )

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 72.dp)
            ) {
                items(filtered, key = { it.id }) { party ->
                    var menuOpen by remember { mutableStateOf(false) }
                    Surface(
                        onClick = { onOpenLedger(party) },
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
                                Text(
                                    "${party.name}${if (!party.active) " (Inactive)" else ""}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    listOf(party.phone, party.address).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "No phone/address" },
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    Formatters.money(party.currentBalance, settings.currencySymbol),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.5.sp,
                                    color = if (party.currentBalance > 0) Color(0xFFB45309) else MaterialTheme.colorScheme.primary
                                )
                                Text("Balance", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Party actions", modifier = Modifier.size(16.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(text = { Text("Open Ledger") }, onClick = { menuOpen = false; onOpenLedger(party) })
                                    DropdownMenuItem(text = { Text("Edit Details") }, onClick = { menuOpen = false; editingParty = party })
                                    DropdownMenuItem(text = { Text("Invoices & Payments") }, onClick = { menuOpen = false; viewingHistoryParty = party })
                                    DropdownMenuItem(
                                        text = { Text(if (party.active) "Mark Inactive" else "Mark Active") },
                                        onClick = { menuOpen = false; vm.togglePartyActive(party.id, !party.active) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingParty != null) {
        AddEditPartyDialog(
            initial = editingParty!!,
            onDismiss = { editingParty = null },
            onSave = { updated ->
                vm.saveParty(updated) { editingParty = null }
            }
        )
    }

    if (viewingHistoryParty != null) {
        val hp = viewingHistoryParty!!
        val partyTxs = allTransactions.filter { it.partyId == hp.id }
        val partyPays = allPayments.filter { it.partyId == hp.id }
        AlertDialog(
            onDismissRequest = { viewingHistoryParty = null },
            title = { Text("${hp.name} • History", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item { Text("Bills (${partyTxs.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    items(partyTxs) { t ->
                        Text("${t.docNumber} • ${Formatters.date(t.dateMillis)} • ${Formatters.money(t.grandTotal, settings.currencySymbol)} (${t.status.name})", fontSize = 11.sp)
                    }
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("Payments (${partyPays.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    items(partyPays) { p ->
                        Text("${p.paymentType.name} • ${Formatters.date(p.dateMillis)} • ${Formatters.money(p.amount, settings.currencySymbol)} [${p.accountName}]", fontSize = 11.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { viewingHistoryParty = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun AddEditPartyDialog(
    initial: Party,
    onDismiss: () -> Unit,
    onSave: (Party) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var phone by remember { mutableStateOf(initial.phone) }
    var address by remember { mutableStateOf(initial.address) }
    var openingBal by remember { mutableStateOf(if (initial.openingBalance == 0.0) "0" else Formatters.qty(initial.openingBalance)) }
    var notes by remember { mutableStateOf(initial.notes) }

    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            readContactFromUri(context, uri)?.let { (n, p, a) ->
                if (n.isNotBlank()) name = n
                if (p.isNotBlank()) phone = p
                if (a.isNotBlank()) address = a
            }
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) contactPicker.launch(null)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (initial.id.isBlank()) "New ${initial.partyType.name.lowercase().replaceFirstChar { it.uppercase() }}" else "Edit ${initial.name}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                TextButton(onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                    if (granted) contactPicker.launch(null) else permLauncher.launch(Manifest.permission.READ_CONTACTS)
                }) {
                    Icon(Icons.Default.Contacts, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Contacts", fontSize = 11.sp)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = openingBal, onValueChange = { openingBal = it }, label = { Text("Opening Balance") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isNotBlank()) {
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            phone = phone.trim(),
                            address = address.trim(),
                            openingBalance = openingBal.toDoubleOrNull() ?: 0.0,
                            notes = notes.trim()
                        )
                    )
                }
            }) { Text("Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PartyLedgerScreen(
    vm: MainViewModel,
    initialPartyType: PartyType,
    preselectedPartyId: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val dateFilter by vm.dateFilter.collectAsStateWithLifecycle()
    val allParties by vm.parties.collectAsStateWithLifecycle()
    val allTransactions by vm.transactions.collectAsStateWithLifecycle()
    val allPayments by vm.payments.collectAsStateWithLifecycle()
    val allReturns by vm.returns.collectAsStateWithLifecycle()

    val typedParties = remember(allParties, initialPartyType) {
        allParties.filter { it.partyType == initialPartyType }.sortedBy { it.name.lowercase() }
    }
    var selectedPartyId by remember(preselectedPartyId, typedParties) {
        mutableStateOf(preselectedPartyId ?: typedParties.firstOrNull()?.id ?: "")
    }
    val party = remember(selectedPartyId, typedParties) {
        typedParties.firstOrNull { it.id == selectedPartyId }
    }

    val (startMs, endMs) = remember(dateFilter) { AccountingEngine.resolveDateRange(dateFilter) }
    val entries = remember(party, allTransactions, allPayments, allReturns, startMs, endMs) {
        if (party == null) emptyList()
        else AccountingEngine.buildPartyLedger(party, allTransactions, allPayments, allReturns, startMs, endMs)
    }

    val headers = listOf("Date", "Ref", "Type", "Debit", "Credit", "Balance")
    val tableRows = remember(entries, settings.dateFormatPattern) {
        entries.map { e ->
            listOf(
                Formatters.date(e.dateMillis, settings.dateFormatPattern),
                e.reference,
                e.entryType,
                Formatters.moneyPlain(e.debit),
                Formatters.moneyPlain(e.credit),
                Formatters.moneyPlain(e.runningBalance)
            )
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CompactTopBar(
                title = if (initialPartyType == PartyType.CUSTOMER) "Shop Ledger" else "Vendor Ledger",
                onBack = onBack,
                actions = {
                    IconButton(onClick = {
                        if (party != null) {
                            val bmp = PdfPrintEngine.renderTableReportBitmap("${party.name} Ledger", "Balance: ${Formatters.money(party.currentBalance, settings.currencySymbol)}", headers, tableRows, settings)
                            val f = PdfPrintEngine.saveBitmapToCachePng(context, bmp, "${party.name}_Ledger")
                            PdfPrintEngine.shareFile(context, f, "image/png", "Share Ledger Image")
                        }
                    }) { Icon(Icons.Default.Image, contentDescription = "Share Ledger Image") }
                    IconButton(onClick = {
                        if (party != null) {
                            val pdf = PdfPrintEngine.renderTableReportPdf(context, "${party.name} Ledger", "Balance: ${Formatters.money(party.currentBalance, settings.currencySymbol)}", headers, tableRows, settings)
                            PdfPrintEngine.shareFile(context, pdf, "application/pdf", "Share Ledger PDF")
                        }
                    }) { Icon(Icons.Default.PictureAsPdf, contentDescription = "Share Ledger PDF") }
                    IconButton(onClick = {
                        if (party != null) {
                            val pdf = PdfPrintEngine.renderTableReportPdf(context, "${party.name} Ledger", "Balance: ${Formatters.money(party.currentBalance, settings.currencySymbol)}", headers, tableRows, settings)
                            PdfPrintEngine.printPdfFile(context, pdf, "${party.name}_Ledger", TemplatePaperSize.A4_FULL)
                        } else {
                            Toast.makeText(context, "Select a party first", Toast.LENGTH_SHORT).show()
                        }
                    }) { Icon(Icons.Default.Print, contentDescription = "Print Ledger") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                typedParties.forEach { p ->
                    FilterChip(
                        selected = p.id == selectedPartyId,
                        onClick = { selectedPartyId = p.id },
                        label = { Text(p.name, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    )
                }
            }

            DateFilterDropdownRow(context = context, filter = dateFilter, onFilterChange = { vm.updateDateFilter(it) })

            if (party != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(party.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Opening: ${Formatters.money(party.openingBalance, settings.currencySymbol)}", fontSize = 10.5.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Current Balance", fontSize = 10.sp)
                            Text(Formatters.money(party.currentBalance, settings.currencySymbol), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            // Table Header
            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp)) {
                    Text("Date / Ref", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.weight(1.3f))
                    Text("Debit", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.weight(0.8f))
                    Text("Credit", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.weight(0.8f))
                    Text("Balance", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.weight(0.9f))
                }
            }

            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(entries, key = { it.id }) { e ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1.3f)) {
                                Text(e.reference, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${Formatters.date(e.dateMillis)} • ${e.entryType}", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(if (e.debit > 0) Formatters.moneyPlain(e.debit) else "-", fontSize = 10.5.sp, modifier = Modifier.weight(0.8f))
                            Text(if (e.credit > 0) Formatters.moneyPlain(e.credit) else "-", fontSize = 10.5.sp, modifier = Modifier.weight(0.8f))
                            Text(Formatters.moneyPlain(e.runningBalance), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(0.9f))
                        }
                    }
                }
            }
        }
    }
}
