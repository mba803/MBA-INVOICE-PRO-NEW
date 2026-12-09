package com.example.ui.modules

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.export.CsvExportEngine
import com.example.export.PdfPrintEngine
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.CompactSearchField
import com.example.ui.components.CompactTopBar
import com.example.ui.components.ConfirmYesNoDialog
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun ProductsListScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sizing = LocalUiSizing.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val security by vm.securitySettings.collectAsStateWithLifecycle()
    val products by vm.products.collectAsStateWithLifecycle()
    val transactions by vm.transactions.collectAsStateWithLifecycle()

    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var showInactive by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var stockAdjustProduct by remember { mutableStateOf<Product?>(null) }
    var historyProduct by remember { mutableStateOf<Product?>(null) }
    var deleteCandidate by remember { mutableStateOf<Product?>(null) }
    var showListScanner by remember { mutableStateOf(false) }

    val categories = remember(products) {
        listOf("All") + products.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
    }

    val filtered = remember(products, search, selectedCategory, showInactive) {
        val q = search.trim().lowercase()
        products.filter { p ->
            (showInactive || p.active) &&
                (selectedCategory == "All" || p.category == selectedCategory) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.code.lowercase().contains(q) || p.variants.any { it.label.lowercase().contains(q) })
        }.sortedBy { it.name.lowercase() }
    }

    // CSV Import Launcher (no storage permission needed via SAF OpenDocument)
    val csvImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                val parsed = CsvExportEngine.parseProductsCsv(text)
                parsed.forEach { p -> vm.repo.saveProduct(p) }
                Toast.makeText(context, "Imported ${parsed.size} products from CSV", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CompactTopBar(
                title = "Products List (${filtered.size})",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showListScanner = true }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan barcode")
                    }
                    IconButton(onClick = { csvImportLauncher.launch(arrayOf("text/*", "application/vnd.ms-excel")) }) {
                        Icon(Icons.Default.UploadFile, contentDescription = "Import CSV")
                    }
                    IconButton(onClick = {
                        val file = CsvExportEngine.exportProductsCsv(context, filtered)
                        PdfPrintEngine.shareFile(context, file, "text/csv", "Export Products CSV")
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "Export CSV")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editingProduct = Product() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(40.dp).testTag("add_product_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Product", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactSearchField(
                value = search,
                onValueChange = { search = it },
                placeholder = "Search product name, barcode, or variant..."
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold) }
                    )
                }
                FilterChip(
                    selected = showInactive,
                    onClick = { showInactive = !showInactive },
                    label = { Text("Show Inactive", fontSize = 10.5.sp) }
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 72.dp)
            ) {
                items(filtered, key = { it.id }) { prod ->
                    var menuOpen by remember { mutableStateOf(false) }
                    val isLowStock = settings.stockManagementEnabled && prod.stockQty <= prod.minStockQty
                    Surface(
                        onClick = { editingProduct = prod },
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.8.dp, if (isLowStock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth().heightIn(min = sizing.rowHeightDp.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (prod.imageUri.isNotBlank()) {
                                AsyncImage(
                                    model = prod.imageUri,
                                    contentDescription = prod.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(6.dp))
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${prod.name}${if (!prod.active) " (Inactive)" else ""}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        if (prod.code.isNotBlank()) append("${prod.code} • ")
                                        if (prod.variantType != VariantType.NONE) append("${prod.variantType.displayName} (${prod.variants.size}) • ")
                                        append("Sale: ${Formatters.moneyPlain(prod.saleRate)} | Pur: ${Formatters.moneyPlain(prod.purchaseRate)}")
                                    },
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "Qty: ${Formatters.qty(prod.stockQty)}",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.5.sp,
                                    color = if (isLowStock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                                if (isLowStock) Text("Low Stock", fontSize = 8.5.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Product options", modifier = Modifier.size(16.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(text = { Text("Edit Product") }, onClick = { menuOpen = false; editingProduct = prod })
                                    DropdownMenuItem(text = { Text("Adjust Stock") }, onClick = { menuOpen = false; stockAdjustProduct = prod })
                                    DropdownMenuItem(text = { Text("Sales/Purchase History") }, onClick = { menuOpen = false; historyProduct = prod })
                                    DropdownMenuItem(
                                        text = { Text(if (prod.active) "Mark Inactive" else "Mark Active") },
                                        onClick = { menuOpen = false; vm.saveProduct(prod.copy(active = !prod.active)) }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) },
                                        onClick = {
                                            menuOpen = false
                                            if (security.deleteProtection) deleteCandidate = prod else vm.deleteProduct(prod.id)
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

    if (showListScanner) {
        BarcodeScannerDialog(
            onBarcodeScanned = { code ->
                showListScanner = false
                search = code
            },
            onDismiss = { showListScanner = false }
        )
    }

    if (editingProduct != null) {
        AddEditProductDialog(
            initial = editingProduct!!,
            onDismiss = { editingProduct = null },
            onSave = { p -> vm.saveProduct(p) { editingProduct = null } }
        )
    }

    if (stockAdjustProduct != null) {
        val sp = stockAdjustProduct!!
        var selectedVariantId by remember { mutableStateOf(sp.variants.firstOrNull()?.id ?: "") }
        var deltaText by remember { mutableStateOf("0") }
        var reason by remember { mutableStateOf("Manual Stock Count") }
        AlertDialog(
            onDismissRequest = { stockAdjustProduct = null },
            title = { Text("Adjust Stock • ${sp.name}", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (sp.variants.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            sp.variants.forEach { v ->
                                FilterChip(
                                    selected = selectedVariantId == v.id,
                                    onClick = { selectedVariantId = v.id },
                                    label = { Text("${v.label} (${Formatters.qty(v.stockQty)})", fontSize = 10.5.sp) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = deltaText,
                        onValueChange = { deltaText = it },
                        label = { Text("Adjustment (+/- Qty, e.g. 10 or -2)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val d = deltaText.toDoubleOrNull() ?: 0.0
                    if (d != 0.0) vm.adjustStock(sp.id, selectedVariantId, d, reason)
                    stockAdjustProduct = null
                }) { Text("Apply", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { stockAdjustProduct = null }) { Text("Cancel") } }
        )
    }

    if (historyProduct != null) {
        val hp = historyProduct!!
        val lines = transactions.flatMap { tx ->
            tx.items.filter { it.productId == hp.id }.map { item -> Triple(tx, item, tx.dateMillis) }
        }.sortedByDescending { it.third }
        AlertDialog(
            onDismissRequest = { historyProduct = null },
            title = { Text("${hp.name} • History", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (lines.isEmpty()) item { Text("No sales or purchase records yet.") }
                    items(lines) { (tx, line, _) ->
                        Text(
                            "${tx.docType.name} ${tx.docNumber} (${Formatters.date(tx.dateMillis)}) • ${tx.partyName}: ${Formatters.qty(line.qty)} × ${Formatters.moneyPlain(line.rate)}",
                            fontSize = 11.sp
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyProduct = null }) { Text("Close") } }
        )
    }

    if (deleteCandidate != null) {
        ConfirmYesNoDialog(
            title = "Delete Product?",
            message = "Delete \"${deleteCandidate!!.name}\"? Existing invoices keep their line history.",
            onConfirm = { vm.deleteProduct(deleteCandidate!!.id); deleteCandidate = null },
            onDismiss = { deleteCandidate = null }
        )
    }
}

@Composable
private fun AddEditProductDialog(
    initial: Product,
    onDismiss: () -> Unit,
    onSave: (Product) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var code by remember { mutableStateOf(initial.code) }
    var category by remember { mutableStateOf(initial.category) }
    var imageUri by remember { mutableStateOf(initial.imageUri) }
    var saleRate by remember { mutableStateOf(if (initial.saleRate == 0.0) "" else Formatters.qty(initial.saleRate)) }
    var purchaseRate by remember { mutableStateOf(if (initial.purchaseRate == 0.0) "" else Formatters.qty(initial.purchaseRate)) }
    var stockQty by remember { mutableStateOf(if (initial.stockQty == 0.0) "0" else Formatters.qty(initial.stockQty)) }
    var minStock by remember { mutableStateOf(Formatters.qty(initial.minStockQty)) }
    var variantType by remember { mutableStateOf(initial.variantType) }
    var variants by remember { mutableStateOf(initial.variants) }
    var showBarcodeScanner by remember { mutableStateOf(false) }

    // New variant input fields (STRICT single VariantType rule enforced!)
    var newVarLabel by remember { mutableStateOf("") }
    var newVarSale by remember { mutableStateOf("") }
    var newVarPurchase by remember { mutableStateOf("") }
    var newVarStock by remember { mutableStateOf("0") }

    // Android Photo Picker (Zero permissions required - Google Play compliant)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) imageUri = uri.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Add Product" else "Edit ${initial.name}", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (imageUri.isNotBlank()) {
                        AsyncImage(
                            model = imageUri,
                            contentDescription = "Product image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(6.dp))
                        )
                    }
                    OutlinedButton(
                        onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f).height(34.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (imageUri.isBlank()) "Pick Image" else "Change Image", fontSize = 11.sp)
                    }
                }

                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Product Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("product_name_input"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Code / Barcode") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showBarcodeScanner = true }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan product barcode")
                    }
                }
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = saleRate, onValueChange = { saleRate = it }, label = { Text("Sale Rate") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = purchaseRate, onValueChange = { purchaseRate = it }, label = { Text("Purchase Rate") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (variantType == VariantType.NONE) {
                        OutlinedTextField(value = stockQty, onValueChange = { stockQty = it }, label = { Text("Opening Stock") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = minStock, onValueChange = { minStock = it }, label = { Text("Low Stock Alert") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }

                // STRICT SINGLE VARIANT TYPE SELECTOR
                Text("Variant Type (Strictly One Per Product)", fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    VariantType.entries.forEach { vt ->
                        FilterChip(
                            selected = variantType == vt,
                            onClick = {
                                if (variantType != vt) {
                                    variantType = vt
                                    if (vt == VariantType.NONE) variants = emptyList()
                                }
                            },
                            label = { Text(vt.displayName, fontSize = 10.sp) }
                        )
                    }
                }

                if (variantType != VariantType.NONE) {
                    Text(
                        if (variantType.allowsPerVariantRate) "Per-option rates & stock allowed (${variantType.displayName})"
                        else "Shared main rate applies; per-option stock tracked (${variantType.displayName})",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    variants.forEach { v ->
                        Row(
                            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${v.label} • Sale ${v.saleRate} | Pur ${v.purchaseRate} | Qty ${v.stockQty}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            IconButton(onClick = { variants = variants.filterNot { it.id == v.id } }, modifier = Modifier.size(22.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remove variant", modifier = Modifier.size(14.dp))
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = newVarLabel, onValueChange = { newVarLabel = it }, label = { Text("Option (e.g. L/500ml)") }, singleLine = true, modifier = Modifier.weight(1.2f))
                        if (variantType.allowsPerVariantRate) {
                            OutlinedTextField(value = newVarSale, onValueChange = { newVarSale = it }, label = { Text("Sale") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(0.8f))
                            OutlinedTextField(value = newVarPurchase, onValueChange = { newVarPurchase = it }, label = { Text("Pur") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(0.8f))
                        }
                        OutlinedTextField(value = newVarStock, onValueChange = { newVarStock = it }, label = { Text("Qty") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(0.7f))
                        IconButton(
                            onClick = {
                                if (newVarLabel.isNotBlank()) {
                                    val baseSale = saleRate.toDoubleOrNull() ?: 0.0
                                    val basePur = purchaseRate.toDoubleOrNull() ?: 0.0
                                    variants = variants + ProductVariant(
                                        id = "var_${UUID.randomUUID().toString().take(8)}",
                                        label = newVarLabel.trim(),
                                        saleRate = if (variantType.allowsPerVariantRate) (newVarSale.toDoubleOrNull() ?: baseSale) else baseSale,
                                        purchaseRate = if (variantType.allowsPerVariantRate) (newVarPurchase.toDoubleOrNull() ?: basePur) else basePur,
                                        stockQty = newVarStock.toDoubleOrNull() ?: 0.0
                                    )
                                    newVarLabel = ""; newVarSale = ""; newVarPurchase = ""; newVarStock = "0"
                                }
                            }
                        ) { Icon(Icons.Default.AddCircle, contentDescription = "Add variant", tint = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isNotBlank()) {
                    val baseSale = saleRate.toDoubleOrNull() ?: 0.0
                    val basePur = purchaseRate.toDoubleOrNull() ?: 0.0
                    val normalizedVariants = if (variantType == VariantType.NONE) emptyList() else variants.map { v ->
                        if (variantType.allowsPerVariantRate) v
                        else v.copy(saleRate = baseSale, purchaseRate = basePur)
                    }
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            code = code.trim(),
                            category = category.trim(),
                            imageUri = imageUri,
                            saleRate = baseSale,
                            purchaseRate = basePur,
                            stockQty = if (variantType == VariantType.NONE) (stockQty.toDoubleOrNull() ?: 0.0) else normalizedVariants.sumOf { it.stockQty },
                            minStockQty = minStock.toDoubleOrNull() ?: 5.0,
                            variantType = variantType,
                            variants = normalizedVariants
                        )
                    )
                }
            }) { Text("Save Product", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            onBarcodeScanned = { scanned -> showBarcodeScanner = false; code = scanned },
            onDismiss = { showBarcodeScanner = false }
        )
    }
}
