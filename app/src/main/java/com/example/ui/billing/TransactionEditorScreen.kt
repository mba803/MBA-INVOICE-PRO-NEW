package com.example.ui.billing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.accounting.AccountingEngine
import com.example.data.model.*
import com.example.export.PdfPrintEngine
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.ConfirmYesNoDialog
import com.example.ui.components.StatusPill
import com.example.ui.components.pickDate
import com.example.ui.home.downloadTxImage
import com.example.ui.home.downloadTxPdf
import com.example.ui.home.printTx
import com.example.ui.home.shareTxAsImage
import com.example.ui.home.shareTxAsPdf
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters
import kotlinx.coroutines.launch
import java.util.UUID

private enum class EditorAccordion {
    CLIENT, ADD_ITEM, DISCOUNT_TAX, PREVIOUS_BALANCE, PAYMENTS, NOTES
}

@Composable
fun TransactionEditorScreen(
    vm: MainViewModel,
    txId: String?,
    initialDocType: DocType,
    initialPage: Int = 0,
    onOpenTemplateEditor: (templateId: String, previewTx: BusinessTransaction) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sizing = LocalUiSizing.current

    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val security by vm.securitySettings.collectAsStateWithLifecycle()
    val allTransactions by vm.transactions.collectAsStateWithLifecycle()
    val allPayments by vm.payments.collectAsStateWithLifecycle()
    val allParties by vm.parties.collectAsStateWithLifecycle()
    val allProducts by vm.products.collectAsStateWithLifecycle()

    val existingTx = remember(txId, allTransactions) {
        txId?.let { id -> allTransactions.firstOrNull { it.id == id } }
    }
    val activeDocType = existingTx?.docType ?: initialDocType
    val isPurchase = activeDocType == DocType.PURCHASE
    val partyTypeNeeded = if (isPurchase) PartyType.VENDOR else PartyType.CUSTOMER
    val relevantParties = remember(allParties, partyTypeNeeded) {
        allParties.filter { it.partyType == partyTypeNeeded }
    }

    // Core form states
    var docNumber by remember(existingTx) { mutableStateOf(existingTx?.docNumber ?: "") }
    var dateMillis by remember(existingTx) { mutableStateOf(existingTx?.dateMillis ?: System.currentTimeMillis()) }
    var dueDateMillis by remember(existingTx) { mutableStateOf(existingTx?.dueDateMillis ?: System.currentTimeMillis()) }
    var selectedParty by remember(existingTx, relevantParties) {
        mutableStateOf(existingTx?.partyId?.let { pid -> relevantParties.firstOrNull { it.id == pid } })
    }
    var partyPreviousBalance by remember { mutableStateOf(existingTx?.previousBalance ?: 0.0) }

    var lineItems by remember(existingTx) { mutableStateOf(existingTx?.items ?: emptyList()) }
    var discountType by remember(existingTx) { mutableStateOf(existingTx?.discountType ?: settings.defaultDiscountType) }
    var discountValueStr by remember(existingTx) {
        mutableStateOf(
            (existingTx?.discountValue ?: settings.defaultDiscountValue).let {
                if (it == 0.0) "" else Formatters.qty(it)
            }
        )
    }
    var taxPercentStr by remember(existingTx) {
        mutableStateOf(
            (existingTx?.taxPercent ?: settings.defaultTaxPercent).let {
                if (it == 0.0) "" else Formatters.qty(it)
            }
        )
    }
    var shippingStr by remember(existingTx) {
        mutableStateOf(
            (existingTx?.shippingCharge ?: settings.defaultShippingCharge).let {
                if (it == 0.0) "" else Formatters.qty(it)
            }
        )
    }
    var includePrevBal by remember(existingTx) {
        mutableStateOf(existingTx?.includePreviousBalance ?: settings.defaultIncludePreviousBalance)
    }
    var pendingInitialPayAmount by remember { mutableStateOf(0.0) }
    var pendingInitialPayAccount by remember { mutableStateOf(settings.paymentAccounts.firstOrNull()?.name ?: "Cash") }
    var headNote by remember(existingTx) { mutableStateOf(existingTx?.headNote ?: "") }
    var footNote by remember(existingTx) { mutableStateOf(existingTx?.footNote ?: settings.defaultInvoiceNotes) }
    var selectedTemplateId by remember(existingTx, settings.defaultTemplateId) {
        mutableStateOf(existingTx?.templateId ?: settings.defaultTemplateId)
    }

    // Generate next unique doc number if creating new
    LaunchedEffect(existingTx?.id, activeDocType) {
        if (existingTx == null && docNumber.isBlank()) {
            docNumber = vm.repo.generateNextDocNumber(activeDocType)
        }
    }

    // Update live previous balance whenever party changes
    LaunchedEffect(selectedParty?.id, existingTx?.id) {
        val p = selectedParty
        partyPreviousBalance = if (p != null) {
            vm.repo.getPartyPreviousBalanceExcluding(p.id, existingTx?.id)
        } else 0.0
    }

    // UI Control States
    val pagerState = rememberPagerState(initialPage = initialPage) { 2 }
    var expandedSection by remember { mutableStateOf(EditorAccordion.ADD_ITEM) }
    var showPartyDialog by remember { mutableStateOf(false) }
    var showScannerDialog by remember { mutableStateOf(false) }
    var showAddPaymentDialog by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showTemplatePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var editingLineItem by remember { mutableStateOf<LineItem?>(null) }

    // Add Item controls
    var productSearch by remember { mutableStateOf("") }
    var selectedProduct by remember { mutableStateOf<Product?>(null) }
    var selectedVariant by remember { mutableStateOf<ProductVariant?>(null) }
    var qtyText by remember { mutableStateOf("00") }
    var rateText by remember { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }

    val existingPaid = remember(existingTx?.id, allPayments) {
        existingTx?.let { AccountingEngine.calculatePaidAmountForTransaction(it.id, allPayments) } ?: 0.0
    }

    val totals = remember(
        lineItems, discountType, discountValueStr, taxPercentStr, shippingStr,
        includePrevBal, partyPreviousBalance, existingPaid, pendingInitialPayAmount, activeDocType
    ) {
        AccountingEngine.calculateTransactionTotals(
            docType = activeDocType,
            items = lineItems,
            discountType = discountType,
            discountValue = discountValueStr.toDoubleOrNull() ?: 0.0,
            taxPercent = taxPercentStr.toDoubleOrNull() ?: 0.0,
            shippingCharge = shippingStr.toDoubleOrNull() ?: 0.0,
            includePreviousBalance = includePrevBal,
            previousBalance = partyPreviousBalance,
            paidAmount = existingPaid + pendingInitialPayAmount,
            explicitStatus = existingTx?.status?.takeIf { it == DocStatus.RECEIVED || it == DocStatus.RETURNED }
        )
    }

    fun buildCurrentDraft(): BusinessTransaction {
        return BusinessTransaction(
            id = existingTx?.id ?: "",
            docType = activeDocType,
            docNumber = docNumber,
            dateMillis = dateMillis,
            dueDateMillis = dueDateMillis,
            partyId = selectedParty?.id ?: existingTx?.partyId ?: "",
            partyName = selectedParty?.name ?: existingTx?.partyName ?: "Walk-in Client",
            partyPhone = selectedParty?.phone ?: existingTx?.partyPhone ?: "",
            partyAddress = selectedParty?.address ?: existingTx?.partyAddress ?: "",
            items = lineItems.mapIndexed { idx, item -> item.copy(sortOrder = idx) },
            subtotal = totals.subtotal,
            discountType = discountType,
            discountValue = discountValueStr.toDoubleOrNull() ?: 0.0,
            discountAmount = totals.discountAmount,
            taxPercent = taxPercentStr.toDoubleOrNull() ?: 0.0,
            taxAmount = totals.taxAmount,
            shippingCharge = shippingStr.toDoubleOrNull() ?: 0.0,
            includePreviousBalance = includePrevBal,
            previousBalance = partyPreviousBalance,
            grandTotal = totals.grandTotal,
            netPayable = totals.netPayable,
            paidAmount = AccountingEngine.round2(existingPaid + pendingInitialPayAmount),
            remainingBalance = totals.remainingBalance,
            status = totals.status,
            headNote = headNote,
            footNote = footNote,
            templateId = selectedTemplateId,
            createdAtMillis = existingTx?.createdAtMillis ?: System.currentTimeMillis()
        )
    }

    fun selectProductForEntry(product: Product, variant: ProductVariant? = null) {
        selectedProduct = product
        val chosenVar = variant ?: product.variants.firstOrNull()
        selectedVariant = chosenVar
        productSearch = product.name
        val autoRate = when {
            isPurchase && chosenVar != null -> chosenVar.purchaseRate
            isPurchase -> product.purchaseRate
            chosenVar != null && product.variantType.allowsPerVariantRate -> chosenVar.saleRate
            else -> product.saleRate
        }
        rateText = if (autoRate > 0) Formatters.qty(autoRate) else "0"
        qtyText = "00"
    }

    fun addCurrentProductLine() {
        val prod = selectedProduct
        val name = prod?.name ?: productSearch.trim()
        if (name.isBlank()) {
            vm.showMessage("Enter or select a product first")
            return
        }
        val parsedQty = qtyText.toDoubleOrNull() ?: 0.0
        val effectiveQty = if (parsedQty <= 0.0) 1.0 else parsedQty
        val parsedRate = rateText.toDoubleOrNull() ?: 0.0
        val purchaseCost = when {
            isPurchase -> parsedRate
            selectedVariant != null && selectedVariant!!.purchaseRate > 0 -> selectedVariant!!.purchaseRate
            prod != null -> prod.purchaseRate
            else -> 0.0
        }
        val newLine = LineItem(
            lineId = UUID.randomUUID().toString().take(8),
            productId = prod?.id ?: "",
            productName = name,
            variantId = selectedVariant?.id ?: "",
            variantLabel = selectedVariant?.label ?: "",
            qty = AccountingEngine.round2(effectiveQty),
            rate = AccountingEngine.round2(parsedRate),
            purchaseRate = purchaseCost,
            lineTotal = AccountingEngine.round2(effectiveQty * parsedRate),
            sortOrder = lineItems.size
        )
        lineItems = lineItems + newLine
        selectedProduct = null
        selectedVariant = null
        productSearch = ""
        qtyText = "00"
        rateText = ""
        searchFocusRequester.requestFocus()
    }

    BackHandler {
        if (pagerState.currentPage == 1) {
            scope.launch { pagerState.animateScrollToPage(0) }
        } else {
            onBack()
        }
    }

    val formTabTitle = when (activeDocType) {
        DocType.INVOICE -> "Invoice Form"
        DocType.PURCHASE -> "Purchase Form"
        DocType.ESTIMATE -> "Estimate Form"
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        TabRow(
                            selectedTabIndex = pagerState.currentPage,
                            containerColor = Color.Transparent,
                            modifier = Modifier.weight(1f),
                            divider = {}
                        ) {
                            Tab(
                                selected = pagerState.currentPage == 0,
                                onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                                text = {
                                    Text(
                                        formTabTitle,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            )
                            Tab(
                                selected = pagerState.currentPage == 1,
                                onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                                text = {
                                    Text(
                                        "Preview",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                        IconButton(onClick = { showMoreMenu = true }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options")
                        }
                    }
                }
            }
        },
        bottomBar = {
            // Bottom 4-button compact Action Bar (Save / Share / Print / More)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = {
                            val draft = buildCurrentDraft()
                            vm.saveTransaction(draft, pendingInitialPayAmount, pendingInitialPayAccount) {
                                pendingInitialPayAmount = 0.0
                                onBack()
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f).height(42.dp).testTag("save_transaction_button")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(if (existingTx != null) "Update" else "Save", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = { showShareSheet = true },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Share", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = { printTx(context, vm, buildCurrentDraft(), settings, allParties) },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Print", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showMoreMenu = true },
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth().height(42.dp).testTag("editor_more_button")
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Menu, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("More", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Save & New", fontWeight = FontWeight.Bold) },
                                onClick = {
                                    showMoreMenu = false
                                    val draft = buildCurrentDraft()
                                    vm.saveTransaction(draft, pendingInitialPayAmount, pendingInitialPayAccount) {
                                        scope.launch {
                                            docNumber = vm.repo.generateNextDocNumber(activeDocType)
                                            selectedParty = null
                                            partyPreviousBalance = 0.0
                                            lineItems = emptyList()
                                            pendingInitialPayAmount = 0.0
                                            discountValueStr = ""
                                            headNote = ""
                                        }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Download Image (PNG)") },
                                onClick = { showMoreMenu = false; downloadTxImage(context, vm, buildCurrentDraft(), settings, allParties) }
                            )
                            DropdownMenuItem(
                                text = { Text("Download PDF") },
                                onClick = { showMoreMenu = false; downloadTxPdf(context, vm, buildCurrentDraft(), settings, allParties) }
                            )
                            DropdownMenuItem(
                                text = { Text("Change Template") },
                                onClick = { showMoreMenu = false; showTemplatePicker = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Customize Template") },
                                onClick = { showMoreMenu = false; onOpenTemplateEditor(selectedTemplateId, buildCurrentDraft()) }
                            )
                            if (existingTx != null) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) },
                                    onClick = {
                                        showMoreMenu = false
                                        if (security.deleteProtection) showDeleteConfirm = true
                                        else { vm.deleteTransaction(existingTx.id); onBack() }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().padding(padding)
        ) { page ->
            if (page == 0) {
                // PAGE 0 — TRANSACTION FORM
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Header Strip: Doc# + Selected Client Chip + Calendar Date Picker
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = docNumber.ifBlank { "NEW" },
                            fontSize = (15f * sizing.textSizeScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            onClick = { showPartyDialog = true },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.weight(1f).height(30.dp).testTag("select_client_chip")
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                                Text(
                                    text = selectedParty?.name ?: if (isPurchase) "Select Vendor *" else "Select Client *",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            onClick = { pickDate(context, dateMillis) { dateMillis = it } },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.CalendarToday, contentDescription = "Pick date", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(Formatters.date(dateMillis, settings.dateFormatPattern), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Accordion 1 — Client / Vendor Section (Auto-minimized when selected!)
                    AccordionHeaderBar(
                        title = if (isPurchase) "Vendor Name *" else "Client Name *",
                        trailingText = selectedParty?.let { "${it.name} (Change Client)" } ?: "Tap to select",
                        expanded = expandedSection == EditorAccordion.CLIENT,
                        onToggle = {
                            expandedSection = if (expandedSection == EditorAccordion.CLIENT) EditorAccordion.ADD_ITEM else EditorAccordion.CLIENT
                        }
                    )
                    if (expandedSection == EditorAccordion.CLIENT) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        selectedParty?.name ?: "No party selected",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    if (selectedParty != null) {
                                        Text(
                                            "${selectedParty!!.phone} • Bal: ${Formatters.money(partyPreviousBalance, settings.currencySymbol)}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = { showPartyDialog = true },
                                    modifier = Modifier.height(32.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text(if (selectedParty == null) "Choose" else "Change Client", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Added Items List (Exact Addition Order + Drag-and-Drop & Move Up/Down + Remove)
                    if (lineItems.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column {
                                lineItems.forEachIndexed { idx, item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { editingLineItem = item }
                                            .pointerInput(lineItems) {
                                                detectDragGesturesAfterLongPress { _, dragAmount ->
                                                    if (dragAmount.y > 18f && idx < lineItems.lastIndex) {
                                                        val mutable = lineItems.toMutableList()
                                                        val moving = mutable.removeAt(idx)
                                                        mutable.add(idx + 1, moving)
                                                        lineItems = mutable
                                                    } else if (dragAmount.y < -18f && idx > 0) {
                                                        val mutable = lineItems.toMutableList()
                                                        val moving = mutable.removeAt(idx)
                                                        mutable.add(idx - 1, moving)
                                                        lineItems = mutable
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.DragIndicator,
                                            contentDescription = "Reorder item",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                            Text(
                                                text = if (item.variantLabel.isNotBlank()) "${item.productName} (${item.variantLabel})" else item.productName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${Formatters.qty(item.qty)} Units × ${Formatters.money(item.rate, settings.currencySymbol)}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = Formatters.money(item.lineTotal, settings.currencySymbol),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(end = 6.dp)
                                        )
                                        if (lineItems.size > 1 && idx > 0) {
                                            IconButton(
                                                onClick = {
                                                    val m = lineItems.toMutableList()
                                                    val it = m.removeAt(idx)
                                                    m.add(idx - 1, it)
                                                    lineItems = m
                                                },
                                                modifier = Modifier.size(22.dp)
                                            ) {
                                                Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(14.dp))
                                            }
                                        }
                                        IconButton(
                                            onClick = { lineItems = lineItems.filterNot { it.lineId == item.lineId } },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Cancel, contentDescription = "Remove", modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                    if (idx < lineItems.lastIndex) HorizontalDivider(thickness = 0.5.dp)
                                }
                            }
                        }
                    }

                    // Accordion 2 — Add Item Section (Green Header + Scan + Subtotal)
                    Surface(
                        onClick = {
                            expandedSection = if (expandedSection == EditorAccordion.ADD_ITEM) EditorAccordion.DISCOUNT_TAX else EditorAccordion.ADD_ITEM
                        },
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.ShoppingCart, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text("Add Item *", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Surface(
                                    onClick = { showScannerDialog = true },
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xFF0B110D),
                                    modifier = Modifier.testTag("scan_barcode_button")
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan", tint = Color.White, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Scan", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Text(
                                text = "(+) ${Formatters.money(totals.subtotal, settings.currencySymbol)}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    if (expandedSection == EditorAccordion.ADD_ITEM) {
                        val matchingProducts = remember(productSearch, allProducts) {
                            val q = productSearch.trim().lowercase()
                            if (q.isEmpty() || selectedProduct?.name?.equals(productSearch, ignoreCase = true) == true) emptyList()
                            else allProducts.filter { p ->
                                p.active && (
                                    p.name.lowercase().contains(q) ||
                                        p.code.lowercase().contains(q) ||
                                        p.variants.any { it.label.lowercase().contains(q) }
                                    )
                            }.take(6)
                        }

                        val historyRecords = remember(selectedProduct?.id, selectedParty?.id, allTransactions, activeDocType) {
                            val pid = selectedProduct?.id ?: return@remember emptyList()
                            AccountingEngine.getProductPartyHistory(
                                transactions = allTransactions,
                                docType = if (isPurchase) DocType.PURCHASE else DocType.INVOICE,
                                partyId = selectedParty?.id ?: "",
                                productId = pid,
                                limit = 2
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                // Product Search Suggestions (3-4 scrollable suggestions right above/in panel)
                                if (matchingProducts.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                    ) {
                                        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 148.dp)) {
                                            items(matchingProducts, key = { it.id }) { prod ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { selectProductForEntry(prod) }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(prod.name, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                                        Text(
                                                            "${if (prod.code.isNotBlank()) "${prod.code} • " else ""}Stock: ${Formatters.qty(prod.stockQty)}",
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    Text(
                                                        Formatters.money(if (isPurchase) prod.purchaseRate else prod.saleRate, settings.currencySymbol),
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.5.sp,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                HorizontalDivider(thickness = 0.5.dp)
                                            }
                                        }
                                    }
                                }

                                // Product Search Field + Qty/Rate + Right-side Green + Add Item button
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        OutlinedTextField(
                                            value = productSearch,
                                            onValueChange = {
                                                productSearch = it
                                                if (selectedProduct != null && !selectedProduct!!.name.equals(it, ignoreCase = true)) {
                                                    selectedProduct = null
                                                    selectedVariant = null
                                                }
                                            },
                                            placeholder = { Text("Search product name, code, or variant...", fontSize = 12.sp) },
                                            singleLine = true,
                                            trailingIcon = {
                                                if (productSearch.isNotEmpty()) {
                                                    IconButton(
                                                        onClick = { productSearch = ""; selectedProduct = null; selectedVariant = null; qtyText = "00"; rateText = "" },
                                                        modifier = Modifier.size(22.dp)
                                                    ) {
                                                        Icon(Icons.Default.Cancel, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(searchFocusRequester)
                                                .testTag("product_search_input")
                                        )

                                        // Variant Pill Selector when product has variants
                                        if (selectedProduct != null && selectedProduct!!.variantType != VariantType.NONE && selectedProduct!!.variants.isNotEmpty()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                selectedProduct!!.variants.forEach { v ->
                                                    FilterChip(
                                                        selected = selectedVariant?.id == v.id,
                                                        onClick = {
                                                            selectedVariant = v
                                                            val r = when {
                                                                isPurchase -> v.purchaseRate
                                                                selectedProduct!!.variantType.allowsPerVariantRate -> v.saleRate
                                                                else -> selectedProduct!!.saleRate
                                                            }
                                                            rateText = Formatters.qty(r)
                                                        },
                                                        label = { Text("${v.label} (${Formatters.qty(v.stockQty)})", fontSize = 10.sp) }
                                                    )
                                                }
                                            }
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                            OutlinedTextField(
                                                value = qtyText,
                                                onValueChange = { input ->
                                                    qtyText = if (qtyText == "00" && input.startsWith("00") && input.length > 2) {
                                                        input.removePrefix("00")
                                                    } else input
                                                },
                                                label = { Text("Qty", fontSize = 11.sp) },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                                singleLine = true,
                                                modifier = Modifier.weight(1f).testTag("item_qty_input")
                                            )
                                            OutlinedTextField(
                                                value = rateText,
                                                onValueChange = { rateText = it },
                                                label = { Text("Rate", fontSize = 11.sp) },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                                keyboardActions = KeyboardActions(onDone = { addCurrentProductLine() }),
                                                singleLine = true,
                                                modifier = Modifier.weight(1f).testTag("item_rate_input")
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = { addCurrentProductLine() },
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                        modifier = Modifier.width(86.dp).height(94.dp).testTag("add_item_confirm_button")
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.height(4.dp))
                                            Text("Add Item", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                // Last 2 historical sales/purchase records (~8-9px compact green/muted)
                                if (historyRecords.isNotEmpty()) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                                        historyRecords.forEach { rec ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                Text(
                                                    text = "(${Formatters.date(rec.dateMillis)})",
                                                    fontSize = 9.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${Formatters.qty(rec.qty)} pcs",
                                                    fontSize = 9.sp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = Formatters.moneyPlain(rec.rate),
                                                    fontSize = 9.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Accordion 3 — Discount & Taxes
                    AccordionHeaderBar(
                        title = "Discount & Taxes",
                        trailingText = if (totals.discountAmount > 0 || totals.taxAmount > 0 || (shippingStr.toDoubleOrNull() ?: 0.0) > 0)
                            "Disc: ${Formatters.moneyPlain(totals.discountAmount)} | Tax: ${Formatters.moneyPlain(totals.taxAmount)}"
                        else "None",
                        expanded = expandedSection == EditorAccordion.DISCOUNT_TAX,
                        onToggle = {
                            expandedSection = if (expandedSection == EditorAccordion.DISCOUNT_TAX) EditorAccordion.PAYMENTS else EditorAccordion.DISCOUNT_TAX
                        }
                    )
                    if (expandedSection == EditorAccordion.DISCOUNT_TAX) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(
                                        selected = discountType == DiscountType.FIXED,
                                        onClick = { discountType = DiscountType.FIXED },
                                        label = { Text("Fixed (${settings.currencySymbol.trim()})", fontSize = 11.sp) }
                                    )
                                    FilterChip(
                                        selected = discountType == DiscountType.PERCENT,
                                        onClick = { discountType = DiscountType.PERCENT },
                                        label = { Text("Percent (%)", fontSize = 11.sp) }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = discountValueStr,
                                        onValueChange = { discountValueStr = it },
                                        label = { Text(if (discountType == DiscountType.PERCENT) "Discount %" else "Discount Amt") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = taxPercentStr,
                                        onValueChange = { taxPercentStr = it },
                                        label = { Text("Tax %") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = shippingStr,
                                        onValueChange = { shippingStr = it },
                                        label = { Text("Shipping") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // Dark Total & Previous Balance Bars (Matching attached reference screenshot)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFF1E292B),
                        contentColor = Color.White
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Total (Grand Total)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(Formatters.money(totals.grandTotal, settings.currencySymbol), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                    }

                    if (activeDocType != DocType.ESTIMATE) {
                        Surface(
                            onClick = {
                                expandedSection = if (expandedSection == EditorAccordion.PREVIOUS_BALANCE) EditorAccordion.PAYMENTS else EditorAccordion.PREVIOUS_BALANCE
                            },
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF1E292B),
                            contentColor = Color.White
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = includePrevBal,
                                        onCheckedChange = { includePrevBal = it },
                                        colors = CheckboxDefaults.colors(checkedColor = Color(0xFF34D399), uncheckedColor = Color.White)
                                    )
                                    Text("Previous Balance", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                Text(Formatters.money(partyPreviousBalance, settings.currencySymbol), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }

                    // Payments Accordion Bar
                    AccordionHeaderBar(
                        title = "Payments",
                        trailingText = "${totals.status.name} • Paid: ${Formatters.moneyPlain(existingPaid + pendingInitialPayAmount)}",
                        expanded = expandedSection == EditorAccordion.PAYMENTS,
                        onToggle = {
                            expandedSection = if (expandedSection == EditorAccordion.PAYMENTS) EditorAccordion.NOTES else EditorAccordion.PAYMENTS
                        }
                    )
                    if (expandedSection == EditorAccordion.PAYMENTS && activeDocType != DocType.ESTIMATE) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Paid: ${Formatters.money(existingPaid + pendingInitialPayAmount, settings.currencySymbol)} ($pendingInitialPayAccount)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    StatusPill(totals.status, fontSizeSp = 9.5f)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { showAddPaymentDialog = true },
                                        modifier = Modifier.weight(1f).height(34.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("+ Add Payment", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            pendingInitialPayAmount = (totals.netPayable - existingPaid).coerceAtLeast(0.0)
                                        },
                                        modifier = Modifier.weight(1f).height(34.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Full Paid", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Invoice Balance Soft Green Summary Bar
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(if (isPurchase) "Bill Balance" else "Invoice Balance", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text(
                                Formatters.money(totals.remainingBalance, settings.currencySymbol),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Accordion 6 — Notes
                    AccordionHeaderBar(
                        title = "+ Head Note & Foot Note",
                        trailingText = if (headNote.isNotBlank() || footNote.isNotBlank()) "Added" else "",
                        expanded = expandedSection == EditorAccordion.NOTES,
                        onToggle = {
                            expandedSection = if (expandedSection == EditorAccordion.NOTES) EditorAccordion.ADD_ITEM else EditorAccordion.NOTES
                        }
                    )
                    if (expandedSection == EditorAccordion.NOTES) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = headNote,
                                onValueChange = { headNote = it },
                                label = { Text("Head Note") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = footNote,
                                onValueChange = { footNote = it },
                                label = { Text("Foot Note") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                // PAGE 1 — LIVE WYSIWYG PREVIEW TAB
                val draft = buildCurrentDraft()
                val tpl = vm.resolveTemplate(settings, selectedTemplateId)
                val templates = remember(settings) { vm.allTemplates(settings) }
                val bmp = remember(draft, settings, tpl, partyPreviousBalance) {
                    PdfPrintEngine.renderTransactionToBitmap(
                        tx = draft,
                        settings = settings,
                        template = tpl,
                        partyCurrentBalance = selectedParty?.currentBalance ?: draft.remainingBalance,
                        scale = 2.0f
                    )
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    // Quick Template Switcher + Customize Button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        templates.forEach { t ->
                            FilterChip(
                                selected = selectedTemplateId == t.id,
                                onClick = { selectedTemplateId = t.id },
                                label = { Text(t.name, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            )
                        }
                        AssistChip(
                            onClick = { onOpenTemplateEditor(selectedTemplateId, draft) },
                            label = { Text("Customize", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(Color(0xFFCFD6D2))
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Printable Document Preview",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color.Gray)
                                .background(Color.White)
                        )
                    }
                }
            }
        }
    }

    if (showPartyDialog) {
        PartySelectorDialog(
            partyType = partyTypeNeeded,
            parties = relevantParties,
            currency = settings.currencySymbol,
            onSelectParty = {
                selectedParty = it
                showPartyDialog = false
                if (expandedSection == EditorAccordion.CLIENT) expandedSection = EditorAccordion.ADD_ITEM
            },
            onAddNewParty = { name, phone, address ->
                vm.saveParty(
                    Party(partyType = partyTypeNeeded, name = name, phone = phone, address = address)
                ) { saved ->
                    selectedParty = saved
                    showPartyDialog = false
                }
            },
            onDismiss = { showPartyDialog = false }
        )
    }

    if (showScannerDialog) {
        BarcodeScannerDialog(
            onBarcodeScanned = { scanned ->
                showScannerDialog = false
                val match = allProducts.firstOrNull {
                    it.code.equals(scanned, ignoreCase = true) ||
                        it.name.equals(scanned, ignoreCase = true)
                }
                if (match != null) {
                    selectProductForEntry(match)
                    qtyText = "1"
                    addCurrentProductLine()
                    vm.showMessage("Added ${match.name}")
                } else {
                    productSearch = scanned
                    vm.showMessage("Code \"$scanned\" filled in search")
                }
            },
            onDismiss = { showScannerDialog = false }
        )
    }

    if (showAddPaymentDialog) {
        InlinePaymentEntryDialog(
            title = "Add Payment to ${docNumber.ifBlank { "Bill" }}",
            defaultAmount = totals.remainingBalance,
            accounts = settings.paymentAccounts,
            onDismiss = { showAddPaymentDialog = false },
            onApply = { amt, acc ->
                showAddPaymentDialog = false
                if (existingTx != null && selectedParty != null && amt > 0.0) {
                    vm.savePayment(
                        PaymentRecord(
                            partyType = partyTypeNeeded,
                            partyId = selectedParty!!.id,
                            partyName = selectedParty!!.name,
                            transactionId = existingTx.id,
                            transactionNumber = existingTx.docNumber,
                            allocations = listOf(PaymentAllocation(existingTx.id, existingTx.docNumber, amt)),
                            accountName = acc,
                            paymentType = PaymentType.PAYMENT,
                            amount = amt,
                            dateMillis = System.currentTimeMillis(),
                            notes = "Payment on ${existingTx.docNumber}"
                        )
                    )
                } else {
                    pendingInitialPayAmount = amt
                    pendingInitialPayAccount = acc
                }
            }
        )
    }

    if (showShareSheet) {
        AlertDialog(
            onDismissRequest = { showShareSheet = false },
            title = { Text("Share / Export ${docNumber}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showShareSheet = false; shareTxAsImage(context, vm, buildCurrentDraft(), settings, allParties) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send / Share as Image (PNG)", fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { showShareSheet = false; shareTxAsPdf(context, vm, buildCurrentDraft(), settings, allParties) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send / Share as PDF", fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { showShareSheet = false; downloadTxImage(context, vm, buildCurrentDraft(), settings, allParties) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Download Image") }
                    OutlinedButton(
                        onClick = { showShareSheet = false; downloadTxPdf(context, vm, buildCurrentDraft(), settings, allParties) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Download PDF") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showShareSheet = false }) { Text("Close") } }
        )
    }

    if (showTemplatePicker) {
        val templates = vm.allTemplates(settings)
        AlertDialog(
            onDismissRequest = { showTemplatePicker = false },
            title = { Text("Choose Invoice Template", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    templates.forEach { t ->
                        Surface(
                            onClick = { selectedTemplateId = t.id; showTemplatePicker = false },
                            shape = RoundedCornerShape(6.dp),
                            color = if (selectedTemplateId == t.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(t.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(t.paperSize.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTemplatePicker = false }) { Text("Done") } }
        )
    }

    if (editingLineItem != null) {
        val li = editingLineItem!!
        var eQty by remember(li) { mutableStateOf(Formatters.qty(li.qty)) }
        var eRate by remember(li) { mutableStateOf(Formatters.qty(li.rate)) }
        AlertDialog(
            onDismissRequest = { editingLineItem = null },
            title = { Text("Edit ${li.productName}", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = eQty,
                        onValueChange = { eQty = it },
                        label = { Text("Quantity") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    OutlinedTextField(
                        value = eRate,
                        onValueChange = { eRate = it },
                        label = { Text("Rate") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val q = (eQty.toDoubleOrNull() ?: li.qty).coerceAtLeast(0.01)
                    val r = (eRate.toDoubleOrNull() ?: li.rate).coerceAtLeast(0.0)
                    lineItems = lineItems.map {
                        if (it.lineId == li.lineId) it.copy(qty = q, rate = r, lineTotal = AccountingEngine.round2(q * r))
                        else it
                    }
                    editingLineItem = null
                }) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { editingLineItem = null }) { Text("Cancel") } }
        )
    }

    if (showDeleteConfirm && existingTx != null) {
        ConfirmYesNoDialog(
            title = "Delete ${existingTx.docNumber}?",
            message = "This will delete the record and restore stock & party balance. Continue?",
            onConfirm = {
                showDeleteConfirm = false
                vm.deleteTransaction(existingTx.id)
                onBack()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun AccordionHeaderBar(
    title: String,
    trailingText: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (trailingText.isNotBlank()) {
                    Text(
                        trailingText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
