package com.example.ui.modules

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.PreferencesManager
import com.example.data.model.*
import com.example.ui.components.CompactTopBar
import com.example.ui.theme.LocalUiSizing
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onOpenTemplateEditor: () -> Unit,
    onLockAppNow: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sizing by vm.uiSizing.collectAsStateWithLifecycle()
    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val security by vm.securitySettings.collectAsStateWithLifecycle()
    val workers by vm.workers.collectAsStateWithLifecycle()
    val devices by vm.devices.collectAsStateWithLifecycle()
    val activityLogs by vm.activityLogs.collectAsStateWithLifecycle()
    val backups by vm.backups.collectAsStateWithLifecycle()
    val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val lastSyncMillis by vm.lastSyncMillis.collectAsStateWithLifecycle()
    val lastBackupMillis by vm.lastBackupMillis.collectAsStateWithLifecycle()
    val lastBackupStatus by vm.lastBackupStatus.collectAsStateWithLifecycle()
    val products by vm.products.collectAsStateWithLifecycle()
    val parties by vm.parties.collectAsStateWithLifecycle()

    var expandedCategory by remember { mutableStateOf("A") }
    var showPinDialog by remember { mutableStateOf(false) }
    var showAddWorkerDialog by remember { mutableStateOf(false) }
    var showAddAccountDialog by remember { mutableStateOf(false) }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.updateBusinessSettings(settings.copy(businessLogoUri = uri.toString()))
    }

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Toast.makeText(context, if (granted) "Notification alerts enabled" else "Notification permission denied", Toast.LENGTH_SHORT).show()
    }

    val jsonExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val json = vm.repo.exportFullBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                vm.showMessage("Full JSON backup exported")
            }
        }
    }

    val jsonImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                vm.repo.restoreFromBackupJson(json).fold(
                    onSuccess = { count -> vm.showMessage("Restored $count records") },
                    onFailure = { vm.showMessage("Restore failed: ${it.localizedMessage}") }
                )
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { CompactTopBar(title = "Settings", onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // A. GENERAL SETTINGS
            SettingsSectionCard("A", "A. General Business Settings", expandedCategory == "A", { expandedCategory = if (expandedCategory == "A") "" else "A" }) {
                var bizName by remember(settings.businessName) { mutableStateOf(settings.businessName) }
                var ownerName by remember(settings.ownerName) { mutableStateOf(settings.ownerName) }
                var phone by remember(settings.businessPhone) { mutableStateOf(settings.businessPhone) }
                var address by remember(settings.businessAddress) { mutableStateOf(settings.businessAddress) }
                var currency by remember(settings.currencySymbol) { mutableStateOf(settings.currencySymbol) }

                OutlinedTextField(value = bizName, onValueChange = { bizName = it }, label = { Text("Business Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ownerName, onValueChange = { ownerName = it }, label = { Text("Owner Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Business Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Business Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = currency, onValueChange = { currency = it }, label = { Text("Currency Symbol") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f).height(50.dp)
                    ) { Text(if (settings.businessLogoUri.isBlank()) "Pick Logo" else "Change Logo", fontSize = 11.5.sp) }
                }

                Text("Date Format", fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("dd-MM-yyyy", "yyyy-MM-dd", "MM/dd/yyyy").forEach { fmt ->
                        FilterChip(selected = settings.dateFormatPattern == fmt, onClick = { vm.updateBusinessSettings(settings.copy(dateFormatPattern = fmt)) }, label = { Text(fmt, fontSize = 10.sp) })
                    }
                }
                Button(
                    onClick = {
                        vm.updateBusinessSettings(settings.copy(businessName = bizName.trim(), ownerName = ownerName.trim(), businessPhone = phone.trim(), businessAddress = address.trim(), currencySymbol = currency))
                        vm.showMessage("General settings saved")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save General Settings", fontWeight = FontWeight.Bold) }
            }

            // B. APPEARANCE & SIZING SETTINGS (Separate Box, Row, Button, Text Size + Light/Dark + Themes + Bold)
            SettingsSectionCard("B", "B. Appearance, Themes & Sizing", expandedCategory == "B", { expandedCategory = if (expandedCategory == "B") "" else "B" }) {
                Text("Theme Mode", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppThemeMode.entries.forEach { m ->
                        FilterChip(
                            selected = sizing.themeMode == m,
                            onClick = { vm.updateUiSizing(sizing.copy(themeMode = m)) },
                            label = { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                        )
                    }
                }

                Text("Color Theme Palette", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BrandPalette.entries.forEach { p ->
                        FilterChip(
                            selected = sizing.brandPalette == p,
                            onClick = { vm.updateUiSizing(sizing.copy(brandPalette = p)) },
                            label = { Text(p.label, fontSize = 10.5.sp) }
                        )
                    }
                }

                Text("Font Family", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppFontStyle.entries.forEach { f ->
                        FilterChip(
                            selected = sizing.fontStyle == f,
                            onClick = { vm.updateUiSizing(sizing.copy(fontStyle = f)) },
                            label = { Text(f.label, fontSize = 10.5.sp) }
                        )
                    }
                }

                SizingSlider("Box Size (Menu Grid)", sizing.boxSizeDp, 46f..72f, "dp") {
                    vm.updateUiSizing(sizing.copy(boxSizeDp = it))
                }
                SizingSlider("Row Height (Lists)", sizing.rowHeightDp, 34f..56f, "dp") {
                    vm.updateUiSizing(sizing.copy(rowHeightDp = it))
                }
                SizingSlider("Button Height", sizing.buttonHeightDp, 30f..44f, "dp") {
                    vm.updateUiSizing(sizing.copy(buttonHeightDp = it))
                }
                SizingSlider("Text Size Scale", sizing.textSizeScale, 0.85f..1.35f, "x") {
                    vm.updateUiSizing(sizing.copy(textSizeScale = it))
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Slightly Bold Text Globally", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Switch(checked = sizing.boldTextDefault, onCheckedChange = { vm.updateUiSizing(sizing.copy(boldTextDefault = it)) })
                }
            }

            // C. INVOICE & PURCHASE SETTINGS + TEMPLATE EDITOR
            SettingsSectionCard("C", "C. Invoice, Purchase & Templates", expandedCategory == "C", { expandedCategory = if (expandedCategory == "C") "" else "C" }) {
                var invPrefix by remember(settings.invoicePrefix) { mutableStateOf(settings.invoicePrefix) }
                var purPrefix by remember(settings.purchasePrefix) { mutableStateOf(settings.purchasePrefix) }
                var estPrefix by remember(settings.estimatePrefix) { mutableStateOf(settings.estimatePrefix) }
                var defNotes by remember(settings.defaultInvoiceNotes) { mutableStateOf(settings.defaultInvoiceNotes) }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = invPrefix, onValueChange = { invPrefix = it }, label = { Text("Inv Prefix") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = purPrefix, onValueChange = { purPrefix = it }, label = { Text("Pur Prefix") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = estPrefix, onValueChange = { estPrefix = it }, label = { Text("Est Prefix") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = defNotes, onValueChange = { defNotes = it }, label = { Text("Default Invoice Notes") }, modifier = Modifier.fillMaxWidth())

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Include Previous Balance by Default", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Switch(checked = settings.defaultIncludePreviousBalance, onCheckedChange = { vm.updateBusinessSettings(settings.copy(defaultIncludePreviousBalance = it)) })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onOpenTemplateEditor, modifier = Modifier.weight(1f).testTag("open_template_editor_button")) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Template Editor", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            vm.updateBusinessSettings(settings.copy(invoicePrefix = invPrefix, purchasePrefix = purPrefix, estimatePrefix = estPrefix, defaultInvoiceNotes = defNotes))
                            vm.showMessage("Invoice numbering & defaults saved")
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save Prefixes", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            // D. PAYMENT ACCOUNTS
            SettingsSectionCard("D", "D. Payment Accounts (${settings.paymentAccounts.size})", expandedCategory == "D", { expandedCategory = if (expandedCategory == "D") "" else "D" }) {
                settings.paymentAccounts.forEach { acc ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${acc.name} (${acc.type}) • ${acc.details}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (acc.name != "Cash") {
                            IconButton(
                                onClick = {
                                    vm.updateBusinessSettings(settings.copy(paymentAccounts = settings.paymentAccounts.filterNot { it.name == acc.name }))
                                },
                                modifier = Modifier.size(26.dp)
                            ) { Icon(Icons.Default.Close, contentDescription = "Remove account", modifier = Modifier.size(15.dp)) }
                        }
                    }
                }
                OutlinedButton(onClick = { showAddAccountDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Payment Account", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            // E. INVENTORY & STOCK SETTINGS
            SettingsSectionCard("E", "E. Inventory & Stock Control", expandedCategory == "E", { expandedCategory = if (expandedCategory == "E") "" else "E" }) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Enable Stock Tracking", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = settings.stockManagementEnabled, onCheckedChange = { vm.updateBusinessSettings(settings.copy(stockManagementEnabled = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Allow Negative Stock", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = settings.negativeStockAllowed, onCheckedChange = { vm.updateBusinessSettings(settings.copy(negativeStockAllowed = it)) })
                }
                val lowStockCount = products.count { it.active && it.stockQty <= it.minStockQty }
                val totalStockVal = products.filter { it.active }.sumOf { it.stockQty * it.purchaseRate }
                Text("Active Products: ${products.count { it.active }} | Low Stock: $lowStockCount | Valuation: ${Formatters.money(totalStockVal, settings.currencySymbol)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }

            // F. SECURITY & PRIVACY
            SettingsSectionCard("F", "F. Security, PIN & Fingerprint", expandedCategory == "F", { expandedCategory = if (expandedCategory == "F") "" else "F" }) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Require PIN Lock", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(
                        checked = security.pinEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) showPinDialog = true else vm.updateSecuritySettings(security.copy(pinEnabled = false, pinHash = ""))
                        }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Fingerprint / Biometric Unlock", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = security.fingerprintEnabled, onCheckedChange = { vm.updateSecuritySettings(security.copy(fingerprintEnabled = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Delete Yes/No Protection", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = security.deleteProtection, onCheckedChange = { vm.updateSecuritySettings(security.copy(deleteProtection = it)) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showPinDialog = true }, modifier = Modifier.weight(1f)) {
                        Text(if (security.pinEnabled) "Change PIN" else "Set PIN", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        enabled = security.pinEnabled || security.fingerprintEnabled,
                        onClick = onLockAppNow,
                        modifier = Modifier.weight(1f)
                    ) { Text("Lock App Now", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            // G. USER MANAGEMENT & 4-DEVICE SYNC
            SettingsSectionCard("G", "G. Users (1 Admin + 3 Workers) & Sync", expandedCategory == "G", { expandedCategory = if (expandedCategory == "G") "" else "G" }) {
                Text("Role: ${if (isAdmin) "Admin Owner" else "Worker"} • Status: ${syncStatus.label}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                Text("Last Sync: ${Formatters.dateTime(lastSyncMillis)}", fontSize = 11.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto Cloud Sync", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = settings.autoSyncEnabled, onCheckedChange = { vm.updateBusinessSettings(settings.copy(autoSyncEnabled = it)) })
                }
                Button(onClick = { vm.triggerManualSync() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Now", fontWeight = FontWeight.Bold)
                }

                Text("Workers (${workers.size}/3)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                workers.forEach { w ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${w.displayName.ifBlank { w.email }} (${w.email})", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("Inv:${w.canCreateInvoice} Pur:${w.canCreatePurchase} Rep:${w.canViewReports}", fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isAdmin) {
                            IconButton(onClick = { vm.removeWorker(w) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove worker", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                if (isAdmin && workers.size < 3) {
                    OutlinedButton(onClick = { showAddWorkerDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("+ Invite Worker (${3 - workers.size} slots left)", fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                    }
                }

                Text("Connected Devices (${devices.size}/4)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                devices.forEach { d ->
                    Text("• ${d.deviceName} (${d.role}) — ${Formatters.dateTime(d.lastSyncMillis)}", fontSize = 10.5.sp)
                }
                Text("Recent Activity (${activityLogs.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                activityLogs.take(5).forEach { log ->
                    Text("• ${log.actorName}: ${log.summary}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onSignOut, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("Sign Out", fontWeight = FontWeight.Bold)
                }
            }

            // H. OFFLINE MODE
            SettingsSectionCard("H", "H. Offline-First Storage", expandedCategory == "H", { expandedCategory = if (expandedCategory == "H") "" else "H" }) {
                Text("All invoices, bills, ledgers, stock, and summaries work 100% offline via encrypted local Room storage and automatically synchronize to Cloud Firestore once online.", fontSize = 11.5.sp)
            }

            // I. BACKUP & RESTORE (CLOUD + JSON EXPORT/IMPORT)
            SettingsSectionCard("I", "I. Backup & Restore", expandedCategory == "I", { expandedCategory = if (expandedCategory == "I") "" else "I" }) {
                Text("Last Backup: ${Formatters.dateTime(lastBackupMillis)} ($lastBackupStatus)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.createCloudBackup("Manual Checkpoint") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Cloud Backup", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { jsonExportLauncher.launch("MBA_Invoice_Pro_Backup_${Formatters.dayKey(System.currentTimeMillis())}.json") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Export JSON", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                }
                OutlinedButton(
                    onClick = { jsonImportLauncher.launch(arrayOf("application/json", "text/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Restore from JSON Backup File", fontWeight = FontWeight.Bold, fontSize = 11.5.sp) }
                backups.take(4).forEach { b ->
                    Text("• ${Formatters.dateTime(b.timestampMillis)} — ${b.backupLabel} (${b.recordCount} records)", fontSize = 10.sp)
                }
            }

            // J. NOTIFICATIONS
            SettingsSectionCard("J", "J. Notifications & Alerts", expandedCategory == "J", { expandedCategory = if (expandedCategory == "J") "" else "J" }) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Pending Customer Payments", fontSize = 12.sp)
                    Switch(checked = settings.notifyPendingCustomerPayments, onCheckedChange = { vm.updateBusinessSettings(settings.copy(notifyPendingCustomerPayments = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Pending Vendor Payments", fontSize = 12.sp)
                    Switch(checked = settings.notifyPendingVendorPayments, onCheckedChange = { vm.updateBusinessSettings(settings.copy(notifyPendingVendorPayments = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Low Stock Alerts", fontSize = 12.sp)
                    Switch(checked = settings.notifyLowStock, onCheckedChange = { vm.updateBusinessSettings(settings.copy(notifyLowStock = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Failed Sync / Backup Alerts", fontSize = 12.sp)
                    Switch(checked = settings.notifyFailedSync, onCheckedChange = { vm.updateBusinessSettings(settings.copy(notifyFailedSync = it, notifyBackupFailure = it)) })
                }
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val custDue = parties.count { it.partyType == PartyType.CUSTOMER && it.currentBalance > 0 }
                            val lowCount = products.count { it.active && it.stockQty <= it.minStockQty }
                            vm.showMessage("Alerts: $custDue customers due, $lowCount low-stock items")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Check Active Alerts Now", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            }
        }
    }

    if (showPinDialog) {
        var newPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Set App Security PIN", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 8) newPin = it },
                    label = { Text("Enter 4-8 digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newPin.length >= 4) {
                        vm.updateSecuritySettings(security.copy(pinEnabled = true, pinHash = PreferencesManager.hashPin(newPin)))
                        showPinDialog = false
                        vm.showMessage("PIN Lock enabled")
                    }
                }) { Text("Save PIN", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddWorkerDialog) {
        var email by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var canInv by remember { mutableStateOf(true) }
        var canPur by remember { mutableStateOf(true) }
        var canDel by remember { mutableStateOf(false) }
        var canRep by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAddWorkerDialog = false },
            title = { Text("Invite Worker (Max 3)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Worker Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Google Email *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(canInv, { canInv = it }); Text("Create Invoices", fontSize = 12.sp) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(canPur, { canPur = it }); Text("Create Purchases", fontSize = 12.sp) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(canRep, { canRep = it }); Text("View Reports", fontSize = 12.sp) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(canDel, { canDel = it }); Text("Allow Delete", fontSize = 12.sp) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (email.contains("@")) {
                        vm.addWorker(
                            WorkerAccount(
                                email = email.trim().lowercase(),
                                displayName = name.trim(),
                                canCreateInvoice = canInv,
                                canCreatePurchase = canPur,
                                canViewReports = canRep,
                                canDeleteInvoice = canDel
                            )
                        )
                        showAddWorkerDialog = false
                    }
                }) { Text("Invite", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAddWorkerDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddAccountDialog) {
        var accName by remember { mutableStateOf("") }
        var accDetails by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddAccountDialog = false },
            title = { Text("Add Payment Account", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = accName, onValueChange = { accName = it }, label = { Text("Account Name (e.g. JazzCash)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = accDetails, onValueChange = { accDetails = it }, label = { Text("Account Number / Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (accName.isNotBlank()) {
                        vm.updateBusinessSettings(
                            settings.copy(paymentAccounts = settings.paymentAccounts + PaymentAccount(accName.trim(), "CUSTOM", accDetails.trim()))
                        )
                        showAddAccountDialog = false
                    }
                }) { Text("Add", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAddAccountDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    tag: String,
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth().testTag("settings_section_$tag")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onToggle, modifier = Modifier.size(28.dp)) {
                    Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = "Toggle section")
                }
            }
            if (expanded) {
                HorizontalDivider(thickness = 0.5.dp)
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
            }
        }
    }
}

@Composable
private fun SizingSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String, onChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Text("${String.format("%.2f", value)} $unit", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range, modifier = Modifier.height(26.dp))
    }
}
