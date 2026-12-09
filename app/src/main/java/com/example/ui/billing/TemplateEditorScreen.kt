package com.example.ui.billing

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.*
import com.example.export.PdfPrintEngine
import com.example.ui.components.CompactTopBar
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel

@Composable
fun TemplateEditorScreen(
    vm: MainViewModel,
    initialTemplateId: String,
    sampleTx: BusinessTransaction? = null,
    onUseTemplate: (String) -> Unit,
    onBack: () -> Unit
) {
    val sizing = LocalUiSizing.current
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val templates = remember(settings) { vm.allTemplates(settings) }

    var selectedId by remember { mutableStateOf(initialTemplateId) }
    var editing by remember(selectedId, templates) {
        mutableStateOf(
            templates.firstOrNull { it.id == selectedId } ?: templates.first()
        )
    }

    val previewTx = remember(sampleTx) {
        sampleTx ?: BusinessTransaction(
            id = "sample",
            docType = DocType.INVOICE,
            docNumber = "INV-0042",
            dateMillis = System.currentTimeMillis(),
            dueDateMillis = System.currentTimeMillis() + 86_400_000L * 15,
            partyName = "Ajwa Pharmacy Samarzar",
            partyAddress = "Samarzar Adyala Road",
            partyPhone = "+923345247260",
            items = listOf(
                LineItem("1", "p1", "Multani Metti 100g", "", "", 6.0, 45.0, 32.0, 270.0, 0),
                LineItem("2", "p2", "Miss Rose Makeup Fixer", "", "", 1.0, 450.0, 320.0, 450.0, 1),
                LineItem("3", "p3", "Medora Powder Small", "", "Ivory", 3.0, 210.0, 150.0, 630.0, 2),
                LineItem("4", "p4", "Jhalak Cream", "", "Original", 6.0, 250.0, 180.0, 1500.0, 3)
            ),
            subtotal = 2850.0,
            discountAmount = 50.0,
            grandTotal = 2800.0,
            includePreviousBalance = true,
            previousBalance = 4200.0,
            netPayable = 7000.0,
            paidAmount = 1000.0,
            remainingBalance = 6000.0,
            headNote = "Thank you for visiting!",
            footNote = "Goods once sold are subject to return policy."
        )
    }

    val previewBitmap: Bitmap by remember(editing, settings, previewTx) {
        derivedStateOf {
            PdfPrintEngine.renderTransactionToBitmap(
                tx = previewTx,
                settings = settings,
                template = editing,
                partyCurrentBalance = previewTx.remainingBalance,
                scale = 1.6f
            )
        }
    }

    val accentColors = listOf(
        0xFF0F6B3A, 0xFF059669, 0xFF0D9488, 0xFF1D4ED8,
        0xFF7C3AED, 0xFFB45309, 0xFFDC2626, 0xFF111827
    )

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CompactTopBar(
                title = "Invoice Template Editor",
                onBack = onBack,
                actions = {
                    TextButton(
                        onClick = {
                            val savedList = settings.customTemplates.filterNot { it.id == editing.id } + editing
                            vm.updateBusinessSettings(
                                settings.copy(
                                    defaultTemplateId = editing.id,
                                    customTemplates = savedList
                                )
                            )
                            vm.showMessage("Saved & activated ${editing.name}")
                            onUseTemplate(editing.id)
                        },
                        modifier = Modifier.testTag("use_template_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Use This Template", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Template Selector Chips (All 6 ready-made templates)
            Text("Select Template Preset", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                templates.forEach { tpl ->
                    FilterChip(
                        selected = editing.id == tpl.id,
                        onClick = { selectedId = tpl.id; editing = tpl },
                        label = { Text(tpl.name, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    )
                }
            }

            // Live Rendered Paper Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFDDE3DF), RoundedCornerShape(8.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "Live Template Preview",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 310.dp)
                        .border(1.dp, Color.Gray, RoundedCornerShape(4.dp))
                        .background(Color.White)
                )
            }

            // Paper Size Selector (incl. exact A5 Portrait 148x210mm)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editing.name,
                        onValueChange = { editing = editing.copy(name = it) },
                        label = { Text("Template Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Paper Size", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TemplatePaperSize.entries.forEach { ps ->
                            FilterChip(
                                selected = editing.paperSize == ps,
                                onClick = { editing = editing.copy(paperSize = ps) },
                                label = { Text(ps.label, fontSize = 11.sp) }
                            )
                        }
                    }

                    // Header Alignment
                    Text("Header Alignment", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("LEFT", "CENTER", "RIGHT").forEach { align ->
                            FilterChip(
                                selected = editing.headerAlign == align,
                                onClick = { editing = editing.copy(headerAlign = align) },
                                label = { Text(align, fontSize = 11.sp) }
                            )
                        }
                    }

                    // Text & Section Size Sliders
                    TemplateSlider("Header Text Size", editing.headerTextSizeSp, 10f..24f, "pt") {
                        editing = editing.copy(headerTextSizeSp = it)
                    }
                    TemplateSlider("Base Text Size", editing.baseTextSizeSp, 8f..18f, "pt") {
                        editing = editing.copy(baseTextSizeSp = it)
                    }
                    TemplateSlider("Table Text Size", editing.tableTextSizeSp, 7f..17f, "pt") {
                        editing = editing.copy(tableTextSizeSp = it)
                    }
                    TemplateSlider("Totals Text Size", editing.totalsTextSizeSp, 8f..18f, "pt") {
                        editing = editing.copy(totalsTextSizeSp = it)
                    }
                    TemplateSlider("Page Margins", editing.marginMm, 4f..20f, "mm") {
                        editing = editing.copy(marginMm = it)
                    }
                    TemplateSlider("Row Spacing", editing.rowSpacingDp, 1f..10f, "dp") {
                        editing = editing.copy(rowSpacingDp = it)
                    }
                    TemplateSlider("Header Height Scale", editing.headerHeightScale, 0.7f..1.4f, "x") {
                        editing = editing.copy(headerHeightScale = it)
                    }

                    // Style & Visibility Toggles
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ToggleChip("Bold Header", editing.boldHeader) { editing = editing.copy(boldHeader = it) }
                        ToggleChip("Italic Notes", editing.italicNotes) { editing = editing.copy(italicNotes = it) }
                        ToggleChip("Underline Total", editing.underlineTotal) { editing = editing.copy(underlineTotal = it) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ToggleChip("Borders", editing.showBorders) { editing = editing.copy(showBorders = it) }
                        ToggleChip("Show Logo", editing.showLogo) { editing = editing.copy(showLogo = it) }
                        ToggleChip("Prev Balance", editing.showPreviousBalance) { editing = editing.copy(showPreviousBalance = it) }
                    }

                    // Accent Colors
                    Text("Template Accent Color", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        accentColors.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (editing.accentColorHex == hex) 2.5.dp else 1.dp,
                                        color = if (editing.accentColorHex == hex) MaterialTheme.colorScheme.onSurface else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { editing = editing.copy(accentColorHex = hex) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val customCopy = editing.copy(
                                    id = if (editing.customCreated) editing.id else "custom_${System.currentTimeMillis()}",
                                    customCreated = true
                                )
                                val nextList = settings.customTemplates.filterNot { it.id == customCopy.id } + customCopy
                                vm.updateBusinessSettings(settings.copy(customTemplates = nextList))
                                editing = customCopy
                                vm.showMessage("Custom template saved")
                            },
                            modifier = Modifier.weight(1f).height(sizing.buttonHeightDp.dp.coerceIn(34.dp, 44.dp))
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save Custom", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                val savedList = settings.customTemplates.filterNot { it.id == editing.id } + editing
                                vm.updateBusinessSettings(
                                    settings.copy(defaultTemplateId = editing.id, customTemplates = savedList)
                                )
                                vm.showMessage("Applied ${editing.name}")
                                onUseTemplate(editing.id)
                            },
                            modifier = Modifier.weight(1f).height(sizing.buttonHeightDp.dp.coerceIn(34.dp, 44.dp))
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Use Template", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Text("${String.format("%.1f", value)} $unit", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.height(26.dp)
        )
    }
}

@Composable
private fun ToggleChip(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    FilterChip(
        selected = checked,
        onClick = { onToggle(!checked) },
        label = { Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold) }
    )
}
