package com.example.ui.home

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.accounting.AccountingEngine
import com.example.data.model.*
import com.example.export.PdfPrintEngine
import com.example.ui.components.CompactSearchField
import com.example.ui.components.ConfirmYesNoDialog
import com.example.ui.components.DateFilterDropdownRow
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters

enum class HomeNavTab(val label: String) {
    INVOICE("Invoice"),
    PAYMENT("Payment"),
    ESTIMATE("Estimate"),
    PURCHASE("Purchase"),
    REPORTS("Reports")
}

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenInvoiceEditor: (txId: String?, docType: DocType) -> Unit,
    onOpenPreview: (txId: String) -> Unit,
    onNavigateTab: (HomeNavTab) -> Unit,
    onOpenReturnForTx: (txId: String, docType: DocType) -> Unit
) {
    val context = LocalContext.current
    val sizing = LocalUiSizing.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val security by vm.securitySettings.collectAsStateWithLifecycle()
    val dateFilter by vm.dateFilter.collectAsStateWithLifecycle()
    val invoices by vm.invoices.collectAsStateWithLifecycle()
    val parties by vm.parties.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val syncProgress by vm.syncProgress.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var deleteCandidate by remember { mutableStateOf<BusinessTransaction?>(null) }
    var payCandidate by remember { mutableStateOf<BusinessTransaction?>(null) }

    val (startMillis, endMillis) = remember(dateFilter) {
        AccountingEngine.resolveDateRange(dateFilter)
    }

    val filteredInvoices = remember(invoices, searchQuery, startMillis, endMillis) {
        val q = searchQuery.trim().lowercase()
        invoices.filter { tx ->
            val inRange = tx.dateMillis in startMillis..endMillis
            val matchesQuery = if (q.isEmpty()) true else {
                tx.docNumber.lowercase().contains(q) ||
                    tx.partyName.lowercase().contains(q) ||
                    tx.headNote.lowercase().contains(q) ||
                    tx.footNote.lowercase().contains(q) ||
                    tx.items.any { it.productName.lowercase().contains(q) }
            }
            inRange && matchesQuery
        }.sortedByDescending { it.dateMillis }
    }

    val periodTotal = remember(filteredInvoices) {
        filteredInvoices.sumOf { it.grandTotal }
    }

    val periodLabel = remember(dateFilter, startMillis, endMillis) {
        when (dateFilter.filterType) {
            DateFilterType.ALL_TIME -> "All Time Total"
            DateFilterType.DAILY -> Formatters.dayMonthYear(System.currentTimeMillis())
            DateFilterType.MONTHLY -> Formatters.monthYear(System.currentTimeMillis())
            DateFilterType.YEARLY -> "Year ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)}"
            DateFilterType.CUSTOM -> "${Formatters.date(startMillis)} - ${Formatters.date(endMillis)}"
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onOpenInvoiceEditor(null, DocType.INVOICE) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .height(42.dp)
                    .testTag("create_invoice_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "CREATE INVOICE",
                    fontSize = (13f * sizing.textSizeScale).sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // FIRST ROW — Header (compact 30-34dp requested; outer touch container >= 34dp)
            HomeHeaderRow(
                syncStatus = syncStatus,
                onOpenMenu = onOpenMenu,
                onSyncClick = { vm.triggerManualSync() },
                onSettingsClick = onOpenSettings
            )

            // 4px Sync progress line from 1% to 100%, animated only when synchronization is running
            AnimatedVisibility(visible = syncStatus == SyncStatus.SYNCING) {
                val fraction = (syncProgress.coerceIn(1, 100)) / 100f
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .testTag("sync_progress_bar"),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // SECOND ROW — Horizontal Scrollable Navigation
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HomeNavTab.entries.forEach { tab ->
                        val isPrimary = tab == HomeNavTab.INVOICE
                        Surface(
                            onClick = { onNavigateTab(tab) },
                            shape = RoundedCornerShape(6.dp),
                            color = if (isPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = if (isPrimary) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .height(sizing.buttonHeightDp.dp.coerceIn(30.dp, 40.dp))
                                .testTag("nav_tab_${tab.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    color = if (isPrimary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    fontSize = (12.5f * sizing.textSizeScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // THIRD ROW — Compact Search Bar
                CompactSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search invoice #, shop name, or item...",
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "home_search_field"
                )

                // FOURTH ROW — Persistent Date Filter Dropdown
                DateFilterDropdownRow(
                    context = context,
                    filter = dateFilter,
                    onFilterChange = { vm.updateDateFilter(it) }
                )

                // FIFTH ROW — Monthly / Period Summary Bar
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = periodLabel,
                            fontSize = (13f * sizing.textSizeScale).sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = Formatters.money(periodTotal, settings.currencySymbol),
                            fontSize = (14f * sizing.textSizeScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // SIXTH ROW ONWARDS — Compact Invoice List
                if (filteredInvoices.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                imageVector = Icons.Default.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "No invoices found for this period.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { onOpenInvoiceEditor(null, DocType.INVOICE) }) {
                                Text("Tap + CREATE INVOICE to add your first bill", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        contentPadding = PaddingValues(bottom = 74.dp)
                    ) {
                        itemsIndexed(filteredInvoices, key = { _, it -> it.id }) { idx, tx ->
                            CompactHomeInvoiceRow(
                                index = idx + 1,
                                tx = tx,
                                currency = settings.currencySymbol,
                                rowHeightDp = sizing.rowHeightDp,
                                textScale = sizing.textSizeScale,
                                onClick = { onOpenInvoiceEditor(tx.id, DocType.INVOICE) },
                                onPreview = { onOpenPreview(tx.id) },
                                onAddPayment = { payCandidate = tx },
                                onMarkPaid = {
                                    val due = tx.remainingBalance.coerceAtLeast(0.0)
                                    if (due > 0.009) {
                                        vm.savePayment(
                                            PaymentRecord(
                                                partyType = PartyType.CUSTOMER,
                                                partyId = tx.partyId,
                                                partyName = tx.partyName,
                                                transactionId = tx.id,
                                                transactionNumber = tx.docNumber,
                                                allocations = listOf(PaymentAllocation(tx.id, tx.docNumber, due)),
                                                accountName = settings.paymentAccounts.firstOrNull()?.name ?: "Cash",
                                                paymentType = PaymentType.PAYMENT,
                                                amount = due,
                                                dateMillis = System.currentTimeMillis(),
                                                notes = "Marked Paid on ${tx.docNumber}"
                                            )
                                        )
                                    } else {
                                        vm.updateTransactionStatus(tx.id, DocStatus.PAID)
                                    }
                                },
                                onShareImage = {
                                    shareTxAsImage(context, vm, tx, settings, parties)
                                },
                                onSharePdf = {
                                    shareTxAsPdf(context, vm, tx, settings, parties)
                                },
                                onPrint = {
                                    printTx(context, vm, tx, settings, parties)
                                },
                                onSaleReturn = { onOpenReturnForTx(tx.id, DocType.INVOICE) },
                                onDelete = {
                                    if (security.deleteProtection) {
                                        deleteCandidate = tx
                                    } else {
                                        vm.deleteTransaction(tx.id)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (deleteCandidate != null) {
        ConfirmYesNoDialog(
            title = "Delete Invoice?",
            message = "Are you sure you want to delete ${deleteCandidate!!.docNumber} (${deleteCandidate!!.partyName})? Stock and party ledger will be restored automatically.",
            confirmLabel = "Yes, Delete",
            dismissLabel = "No",
            onConfirm = {
                vm.deleteTransaction(deleteCandidate!!.id)
                deleteCandidate = null
            },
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
                        partyType = PartyType.CUSTOMER,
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
                ) {
                    payCandidate = null
                }
            }
        )
    }
}

@Composable
private fun HomeHeaderRow(
    syncStatus: SyncStatus,
    onOpenMenu: () -> Unit,
    onSyncClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "sync_spin")
    val angle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "spin_angle"
    )

    Surface(
        color = Color(0xFF0B110D),
        contentColor = Color.White,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(34.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier.size(34.dp).testTag("menu_button")
            ) {
                Icon(Icons.Default.Menu, contentDescription = "Open menu", tint = Color.White, modifier = Modifier.size(20.dp))
            }

            Text(
                text = "MBA INVOICE PRO",
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF34D399),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Box(contentAlignment = Alignment.TopEnd) {
                IconButton(
                    onClick = onSyncClick,
                    modifier = Modifier.size(34.dp).testTag("sync_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = "Sync now",
                        tint = when (syncStatus) {
                            SyncStatus.SYNCED -> Color(0xFF34D399)
                            SyncStatus.SYNC_FAILED -> Color(0xFFF87171)
                            SyncStatus.PENDING_SYNC -> Color(0xFFFBBF24)
                            else -> Color.White
                        },
                        modifier = Modifier
                            .size(19.dp)
                            .let { if (syncStatus == SyncStatus.SYNCING) it.rotate(angle) else it }
                    )
                }
                if (syncStatus == SyncStatus.PENDING_SYNC) {
                    Box(
                        modifier = Modifier
                            .padding(5.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFBBF24))
                    )
                }
            }

            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.size(34.dp).testTag("settings_button")
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun CompactHomeInvoiceRow(
    index: Int,
    tx: BusinessTransaction,
    currency: String,
    rowHeightDp: Float,
    textScale: Float,
    onClick: () -> Unit,
    onPreview: () -> Unit,
    onAddPayment: () -> Unit,
    onMarkPaid: () -> Unit,
    onShareImage: () -> Unit,
    onSharePdf: () -> Unit,
    onPrint: () -> Unit,
    onSaleReturn: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val rowH = rowHeightDp.dp.coerceIn(38.dp, 64.dp)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = rowH)
            .testTag("home_invoice_row_${tx.docNumber}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.Center
        ) {
            // Line 1: Index + Bold Shop Name + Amount + 3-dot Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = index.toString().padStart(2, '0'),
                    fontSize = (11f * textScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Text(
                    text = tx.partyName.ifBlank { "Walk-in Client" },
                    fontSize = (20f * textScale).coerceIn(15f, 28f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = Formatters.money(tx.grandTotal, currency),
                    fontSize = (12f * textScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(28.dp).testTag("invoice_menu_${tx.docNumber}")
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Invoice actions",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("Edit") }, onClick = { menuExpanded = false; onClick() })
                        DropdownMenuItem(text = { Text("Preview") }, onClick = { menuExpanded = false; onPreview() })
                        DropdownMenuItem(text = { Text("Add Payment") }, onClick = { menuExpanded = false; onAddPayment() })
                        DropdownMenuItem(text = { Text("Mark Received / Paid") }, onClick = { menuExpanded = false; onMarkPaid() })
                        DropdownMenuItem(text = { Text("Share Image") }, onClick = { menuExpanded = false; onShareImage() })
                        DropdownMenuItem(text = { Text("Share PDF") }, onClick = { menuExpanded = false; onSharePdf() })
                        DropdownMenuItem(text = { Text("Print") }, onClick = { menuExpanded = false; onPrint() })
                        DropdownMenuItem(text = { Text("Mark Sale Return") }, onClick = { menuExpanded = false; onSaleReturn() })
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }

            // Line 2: Micro invoice number (~8-9sp) + Date on left, Status Pill on right
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${tx.docNumber}  •  ${Formatters.date(tx.dateMillis)}  •  Bal: ${Formatters.moneyPlain(tx.remainingBalance)}",
                    fontSize = (8.5f * textScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusPill(status = tx.status, fontSizeSp = 8.5f * textScale)
            }
        }
    }
}

@Composable
fun QuickInvoicePaymentDialog(
    tx: BusinessTransaction,
    currency: String,
    accounts: List<PaymentAccount>,
    onDismiss: () -> Unit,
    onSave: (Double, String) -> Unit
) {
    var amountStr by remember { mutableStateOf(Formatters.moneyPlain(tx.remainingBalance.coerceAtLeast(0.0)).replace(",", "")) }
    var selectedAccount by remember { mutableStateOf(accounts.firstOrNull()?.name ?: "Cash") }
    var customAccount by remember { mutableStateOf("") }
    var isCustom by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Payment • ${tx.docNumber}", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${tx.partyName} • Remaining: ${Formatters.money(tx.remainingBalance, currency)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text("Payment Amount") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Payment Account", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    accounts.forEach { acc ->
                        FilterChip(
                            selected = !isCustom && selectedAccount == acc.name,
                            onClick = { isCustom = false; selectedAccount = acc.name },
                            label = { Text(acc.name, fontSize = 11.sp) }
                        )
                    }
                    FilterChip(
                        selected = isCustom,
                        onClick = { isCustom = true },
                        label = { Text("+ Custom", fontSize = 11.sp) }
                    )
                }
                if (isCustom) {
                    OutlinedTextField(
                        value = customAccount,
                        onValueChange = { customAccount = it },
                        label = { Text("Custom Account Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amountStr.toDoubleOrNull() ?: 0.0
                val acc = if (isCustom && customAccount.isNotBlank()) customAccount.trim() else selectedAccount
                if (amt > 0.0) onSave(amt, acc)
            }) {
                Text("Save Payment", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

fun shareTxAsImage(
    context: Context,
    vm: MainViewModel,
    tx: BusinessTransaction,
    settings: BusinessSettings,
    parties: List<Party>
) {
    val tpl = vm.resolveTemplate(settings, tx.templateId)
    val bal = parties.firstOrNull { it.id == tx.partyId }?.currentBalance ?: tx.remainingBalance
    val bmp = PdfPrintEngine.renderTransactionToBitmap(tx, settings, tpl, bal)
    val file = PdfPrintEngine.saveBitmapToCachePng(context, bmp, tx.docNumber)
    PdfPrintEngine.shareFile(context, file, "image/png", "Share ${tx.docNumber} Image")
}

fun shareTxAsPdf(
    context: Context,
    vm: MainViewModel,
    tx: BusinessTransaction,
    settings: BusinessSettings,
    parties: List<Party>
) {
    val tpl = vm.resolveTemplate(settings, tx.templateId)
    val bal = parties.firstOrNull { it.id == tx.partyId }?.currentBalance ?: tx.remainingBalance
    val file = PdfPrintEngine.renderTransactionToPdf(context, tx, settings, tpl, bal)
    PdfPrintEngine.shareFile(context, file, "application/pdf", "Share ${tx.docNumber} PDF")
}

fun downloadTxImage(
    context: Context,
    vm: MainViewModel,
    tx: BusinessTransaction,
    settings: BusinessSettings,
    parties: List<Party>
) {
    val tpl = vm.resolveTemplate(settings, tx.templateId)
    val bal = parties.firstOrNull { it.id == tx.partyId }?.currentBalance ?: tx.remainingBalance
    val bmp = PdfPrintEngine.renderTransactionToBitmap(tx, settings, tpl, bal)
    val uri = PdfPrintEngine.saveImageToDownloads(context, bmp, tx.docNumber)
    Toast.makeText(context, if (uri != null) "Saved ${tx.docNumber}.png to Pictures/MBAInvoicePro" else "Save failed", Toast.LENGTH_SHORT).show()
}

fun downloadTxPdf(
    context: Context,
    vm: MainViewModel,
    tx: BusinessTransaction,
    settings: BusinessSettings,
    parties: List<Party>
) {
    val tpl = vm.resolveTemplate(settings, tx.templateId)
    val bal = parties.firstOrNull { it.id == tx.partyId }?.currentBalance ?: tx.remainingBalance
    val pdf = PdfPrintEngine.renderTransactionToPdf(context, tx, settings, tpl, bal)
    val uri = PdfPrintEngine.savePdfToDownloads(context, pdf, tx.docNumber)
    Toast.makeText(context, if (uri != null) "Saved ${tx.docNumber}.pdf to Documents/MBAInvoicePro" else "Save failed", Toast.LENGTH_SHORT).show()
}

fun printTx(
    context: Context,
    vm: MainViewModel,
    tx: BusinessTransaction,
    settings: BusinessSettings,
    parties: List<Party>
) {
    val tpl = vm.resolveTemplate(settings, tx.templateId)
    val bal = parties.firstOrNull { it.id == tx.partyId }?.currentBalance ?: tx.remainingBalance
    val file = PdfPrintEngine.renderTransactionToPdf(context, tx, settings, tpl, bal)
    PdfPrintEngine.printPdfFile(context, file, tx.docNumber, tpl.paperSize)
}
