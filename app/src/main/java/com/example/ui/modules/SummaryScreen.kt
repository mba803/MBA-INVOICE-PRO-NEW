package com.example.ui.modules

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.ui.components.CompactSearchField
import com.example.ui.components.CustomDateRangeDialog
import com.example.ui.components.normalizeDayEnd
import com.example.ui.components.normalizeDayStart
import com.example.ui.components.pickDate
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters
import kotlinx.coroutines.launch

@Composable
fun SummaryScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sizing = LocalUiSizing.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val transactions by vm.transactions.collectAsStateWithLifecycle()
    val products by vm.products.collectAsStateWithLifecycle()

    // Daily / Monthly / Custom Period Filter local to Summary screen
    var filterMode by remember { mutableStateOf(DateFilterType.DAILY) }
    var anchorMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var customStart by remember { mutableStateOf(normalizeDayStart(System.currentTimeMillis())) }
    var customEnd by remember { mutableStateOf(normalizeDayEnd(System.currentTimeMillis())) }
    var showCustomDialog by remember { mutableStateOf(false) }

    val (startMs, endMs) = remember(filterMode, anchorMillis, customStart, customEnd) {
        when (filterMode) {
            DateFilterType.DAILY -> normalizeDayStart(anchorMillis) to normalizeDayEnd(anchorMillis)
            DateFilterType.MONTHLY -> AccountingEngine.resolveDateRange(SavedDateFilter(DateFilterType.MONTHLY), anchorMillis)
            DateFilterType.CUSTOM -> minOf(customStart, customEnd) to maxOf(customStart, customEnd)
            else -> AccountingEngine.resolveDateRange(SavedDateFilter(filterMode), anchorMillis)
        }
    }

    val summaryKey = remember(filterMode, startMs, endMs) {
        when (filterMode) {
            DateFilterType.DAILY -> "DAY_${Formatters.dayKey(startMs)}"
            DateFilterType.MONTHLY -> "MONTH_${Formatters.dayKey(startMs).take(7)}"
            else -> "CUSTOM_${Formatters.dayKey(startMs)}_${Formatters.dayKey(endMs)}"
        }
    }

    val periodLabel = remember(filterMode, startMs, endMs) {
        when (filterMode) {
            DateFilterType.DAILY -> "Daily: ${Formatters.dayMonthYear(startMs)}"
            DateFilterType.MONTHLY -> "Monthly: ${Formatters.monthYear(startMs)}"
            else -> "Custom: ${Formatters.date(startMs)} → ${Formatters.date(endMs)}"
        }
    }

    val savedSummaryState by remember(summaryKey) { vm.observeSummaryState(summaryKey) }
        .collectAsStateWithLifecycle(initialValue = null)

    var hiddenKeys by remember(savedSummaryState, summaryKey) {
        mutableStateOf(savedSummaryState?.hiddenKeys ?: emptySet())
    }
    var highlights by remember(savedSummaryState, summaryKey) {
        mutableStateOf(savedSummaryState?.highlights ?: emptyMap())
    }
    var undoStack by remember { mutableStateOf<List<Map<String, Long>>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<Map<String, Long>>>(emptyList()) }

    val effectiveSummaryState = remember(summaryKey, hiddenKeys, highlights) {
        SummaryState(summaryKey = summaryKey, hiddenKeys = hiddenKeys, highlights = highlights)
    }

    val allRows = remember(transactions, products, effectiveSummaryState, startMs, endMs) {
        AccountingEngine.buildSummaryRows(
            transactions = transactions,
            products = products,
            summaryState = effectiveSummaryState,
            startMillis = startMs,
            endMillis = endMs,
            includeHidden = true
        )
    }
    val visibleRows = remember(allRows) { allRows.filter { !it.hidden } }

    var searchQuery by remember { mutableStateOf("") }
    var selectedSwatchArgb by remember { mutableStateOf(0xFFFDE68A) } // Bright Pastel Yellow default
    var showEditSearch by remember { mutableStateOf(false) }
    var showSendDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    val colorSwatches = listOf(
        "Yellow" to 0xFFFDE68A,
        "Rose" to 0xFFFCA5A5,
        "Sky" to 0xFF93C5FD,
        "Mint" to 0xFF6EE7B7,
        "Lime" to 0xFFBEF264,
        "Lavender" to 0xFFD8B4FE,
        "Peach" to 0xFFFDBA74,
        "Clear" to 0L
    )

    val pagerState = rememberPagerState { 2 }
    BackHandler {
        if (pagerState.currentPage == 1) scope.launch { pagerState.animateScrollToPage(0) } else onBack()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Summary & Combined Bill", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Highlight products & export Summary PDF / Image", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TabRow(selectedTabIndex = pagerState.currentPage) {
                        Tab(
                            selected = pagerState.currentPage == 0,
                            onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                            text = { Text("Summary", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                        )
                        Tab(
                            selected = pagerState.currentPage == 1,
                            onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                            text = { Text("Summary Edit", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                        )
                    }
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)) {
                Row(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            vm.saveSummaryState(summaryKey, hiddenKeys, highlights)
                            vm.showMessage("Summary saved")
                        },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f).height(42.dp).testTag("summary_save_button")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Save", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = { showSendDialog = true },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Send", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val pdf = PdfPrintEngine.renderSummaryPdf(context, "Combined Summary", periodLabel, visibleRows, settings)
                            PdfPrintEngine.printPdfFile(context, pdf, "Summary_${Formatters.dayKey(startMs)}", TemplatePaperSize.A4_FULL)
                        },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Print", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showMoreMenu = true },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth().height(42.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.MoreHoriz, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("More", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Download Image (PNG)") },
                                onClick = {
                                    showMoreMenu = false
                                    val bmp = PdfPrintEngine.renderSummaryBitmap("Combined Summary", periodLabel, visibleRows, settings)
                                    val uri = PdfPrintEngine.saveImageToDownloads(context, bmp, "Summary_${Formatters.dayKey(startMs)}")
                                    Toast.makeText(context, if (uri != null) "Saved PNG" else "Save failed", Toast.LENGTH_SHORT).show()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Download PDF (A4)") },
                                onClick = {
                                    showMoreMenu = false
                                    val pdf = PdfPrintEngine.renderSummaryPdf(context, "Combined Summary", periodLabel, visibleRows, settings)
                                    val uri = PdfPrintEngine.savePdfToDownloads(context, pdf, "Summary_${Formatters.dayKey(startMs)}")
                                    Toast.makeText(context, if (uri != null) "Saved PDF" else "Save failed", Toast.LENGTH_SHORT).show()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Restore All Hidden Products") },
                                onClick = {
                                    showMoreMenu = false
                                    hiddenKeys = emptySet()
                                    vm.saveSummaryState(summaryKey, emptySet(), highlights)
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Period Banner + Change Date Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(periodLabel, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = filterMode == DateFilterType.DAILY, onClick = { filterMode = DateFilterType.DAILY }, label = { Text("Daily", fontSize = 10.sp) })
                        FilterChip(selected = filterMode == DateFilterType.MONTHLY, onClick = { filterMode = DateFilterType.MONTHLY }, label = { Text("Monthly", fontSize = 10.sp) })
                        FilterChip(selected = filterMode == DateFilterType.CUSTOM, onClick = { showCustomDialog = true }, label = { Text("Custom", fontSize = 10.sp) })
                    }
                }
                Surface(
                    onClick = {
                        if (filterMode == DateFilterType.CUSTOM) showCustomDialog = true
                        else pickDate(context, anchorMillis) { anchorMillis = it }
                    },
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Text("Change Date", modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }

            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth().weight(1f)) { page ->
                val displayRows = remember(allRows, searchQuery, page) {
                    val base = if (page == 0) allRows.filter { !it.hidden } else allRows.filter { !it.hidden }
                    val q = searchQuery.trim().lowercase()
                    if (q.isEmpty()) base else base.filter { it.productName.lowercase().contains(q) || it.variantLabel.lowercase().contains(q) }
                }

                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (page == 0) {
                        // TAB 1 — SUMMARY (Checkbox Hiding Strictly Isolated from Invoices/Stock)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Visible: ${visibleRows.size} | Hidden: ${hiddenKeys.size}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    onClick = {
                                        hiddenKeys = emptySet()
                                        vm.saveSummaryState(summaryKey, emptySet(), highlights)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp)
                                ) { Text("Restore All", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                TextButton(
                                    onClick = {
                                        val nextHidden = allRows.map { it.key }.toSet()
                                        hiddenKeys = nextHidden
                                        vm.saveSummaryState(summaryKey, nextHidden, highlights)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp)
                                ) { Text("Hide All", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                    } else {
                        // TAB 2 — SUMMARY EDIT (Highlight Color Swatches + Undo/Redo + Search)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    "${highlights.size} highlighted",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    enabled = undoStack.isNotEmpty(),
                                    onClick = {
                                        val prev = undoStack.lastOrNull() ?: return@IconButton
                                        redoStack = redoStack + highlights
                                        undoStack = undoStack.dropLast(1)
                                        highlights = prev
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo") }
                                IconButton(
                                    enabled = redoStack.isNotEmpty(),
                                    onClick = {
                                        val next = redoStack.lastOrNull() ?: return@IconButton
                                        undoStack = undoStack + highlights
                                        redoStack = redoStack.dropLast(1)
                                        highlights = next
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo") }
                                IconButton(onClick = { showEditSearch = !showEditSearch }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Search, contentDescription = "Search summary")
                                }
                            }
                        }

                        if (showEditSearch) {
                            CompactSearchField(value = searchQuery, onValueChange = { searchQuery = it }, placeholder = "Filter summary items...")
                        }

                        // Color Swatch Strip (Sample + 7 Colors + Clear)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (selectedSwatchArgb != 0L) Color(selectedSwatchArgb) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text("Sample", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            colorSwatches.forEach { (_, argb) ->
                                val selected = selectedSwatchArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(if (argb == 0L) Color.White else Color(argb))
                                        .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.Black else Color.Gray, CircleShape)
                                        .clickable { selectedSwatchArgb = argb },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (argb == 0L) Icon(Icons.Default.Close, contentDescription = "Clear highlight", modifier = Modifier.size(14.dp))
                                    else if (selected) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.Black)
                                }
                            }
                        }
                    }

                    // Green Table Header Bar
                    Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (page == 0) Spacer(Modifier.width(28.dp))
                            Text("Product Name", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, modifier = Modifier.weight(1.6f))
                            Text("Qty", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, modifier = Modifier.weight(0.6f))
                            Text("P.Rate", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, modifier = Modifier.weight(0.75f))
                            Text("Amount", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, modifier = Modifier.weight(0.85f))
                        }
                    }

                    if (displayRows.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("No products in this summary period.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(displayRows, key = { it.key }) { row ->
                                val bgColor = row.highlightColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.surface
                                Surface(
                                    onClick = {
                                        if (page == 1) {
                                            undoStack = undoStack + highlights
                                            redoStack = emptyList()
                                            highlights = if (selectedSwatchArgb == 0L || highlights[row.key] == selectedSwatchArgb) {
                                                highlights - row.key
                                            } else {
                                                highlights + (row.key to selectedSwatchArgb)
                                            }
                                            vm.saveSummaryState(summaryKey, hiddenKeys, highlights)
                                        }
                                    },
                                    shape = RoundedCornerShape(4.dp),
                                    color = bgColor,
                                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = sizing.rowHeightDp.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (page == 0) {
                                            Checkbox(
                                                checked = !row.hidden,
                                                onCheckedChange = { checked ->
                                                    val nextHidden = if (checked) hiddenKeys - row.key else hiddenKeys + row.key
                                                    hiddenKeys = nextHidden
                                                    vm.saveSummaryState(summaryKey, nextHidden, highlights)
                                                },
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1.6f).padding(end = 4.dp)) {
                                            Text(row.productName, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFF0B0F0D), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (row.variantLabel.isNotBlank()) {
                                                Text(row.variantLabel, fontSize = 9.5.sp, color = Color(0xFF28332C))
                                            }
                                        }
                                        Text(Formatters.qty(row.combinedQty), fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = Color(0xFF0B0F0D), modifier = Modifier.weight(0.6f))
                                        Text(Formatters.moneyPlain(row.purchaseRate), fontSize = 11.sp, color = Color(0xFF0B0F0D), modifier = Modifier.weight(0.75f))
                                        Text(Formatters.moneyPlain(row.totalPurchaseAmount), fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = Color(0xFF0F6B3A), modifier = Modifier.weight(0.85f))
                                    }
                                }
                            }
                        }
                    }

                    // Bottom totals footer
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Qty: ${Formatters.qty(displayRows.sumOf { it.combinedQty })}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Purchase Value: ${Formatters.money(displayRows.sumOf { it.totalPurchaseAmount }, settings.currencySymbol)}", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    if (showCustomDialog) {
        CustomDateRangeDialog(
            context = context,
            initialStart = customStart,
            initialEnd = customEnd,
            onDismiss = { showCustomDialog = false },
            onApply = { s, e ->
                customStart = s
                customEnd = e
                filterMode = DateFilterType.CUSTOM
                showCustomDialog = false
            }
        )
    }

    if (showSendDialog) {
        AlertDialog(
            onDismissRequest = { showSendDialog = false },
            title = { Text("Send Summary", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            showSendDialog = false
                            val bmp = PdfPrintEngine.renderSummaryBitmap("Combined Summary", periodLabel, visibleRows, settings)
                            val f = PdfPrintEngine.saveBitmapToCachePng(context, bmp, "Summary")
                            PdfPrintEngine.shareFile(context, f, "image/png", "Share Summary Image")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send as Image (PNG)", fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = {
                            showSendDialog = false
                            val pdf = PdfPrintEngine.renderSummaryPdf(context, "Combined Summary", periodLabel, visibleRows, settings)
                            PdfPrintEngine.shareFile(context, pdf, "application/pdf", "Share Summary PDF")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send as PDF (A4)", fontWeight = FontWeight.Bold) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showSendDialog = false }) { Text("Close") } }
        )
    }
}
