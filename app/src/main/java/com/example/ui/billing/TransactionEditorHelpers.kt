package com.example.ui.billing

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.core.content.ContextCompat
import com.example.data.model.*
import com.example.ui.components.CompactSearchField
import com.example.util.Formatters

@Composable
fun PartySelectorDialog(
    partyType: PartyType,
    parties: List<Party>,
    currency: String,
    onSelectParty: (Party) -> Unit,
    onAddNewParty: (name: String, phone: String, address: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var newAddress by remember { mutableStateOf("") }

    val label = if (partyType == PartyType.VENDOR) "Vendor" else "Client"

    val pickContactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri: Uri? ->
        if (uri != null) {
            val picked = readContactFromUri(context, uri)
            if (picked != null) {
                val existing = parties.firstOrNull {
                    it.name.equals(picked.first, ignoreCase = true) ||
                        (picked.second.isNotBlank() && it.phone == picked.second)
                }
                if (existing != null) {
                    onSelectParty(existing)
                } else {
                    newName = picked.first
                    newPhone = picked.second
                    newAddress = picked.third
                    showAddForm = true
                }
            }
        }
    }

    val contactPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            pickContactLauncher.launch(null)
        }
    }

    val filtered = remember(parties, search) {
        val q = search.trim().lowercase()
        parties.filter { it.active }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.phone.lowercase().contains(q) }
            .sortedBy { it.name.lowercase() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Select $label", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                TextButton(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                        if (granted) pickContactLauncher.launch(null)
                        else contactPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Default.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Contacts", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CompactSearchField(
                    value = search,
                    onValueChange = {
                        search = it
                        if (!showAddForm) newName = it
                    },
                    placeholder = "Search $label name or phone...",
                    testTag = "party_search_input"
                )

                if (showAddForm || (search.isNotBlank() && filtered.none { it.name.equals(search.trim(), ignoreCase = true) })) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!showAddForm) {
                                TextButton(
                                    onClick = { newName = search.trim(); showAddForm = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add This $label: \"${search.trim()}\"", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text("New $label Details", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                OutlinedTextField(
                                    value = newName,
                                    onValueChange = { newName = it },
                                    label = { Text("$label Name *") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = newPhone,
                                    onValueChange = { newPhone = it },
                                    label = { Text("Phone Number") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = newAddress,
                                    onValueChange = { newAddress = it },
                                    label = { Text("Address / Shop Location") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(onClick = { showAddForm = false }, modifier = Modifier.weight(1f)) {
                                        Text("Cancel", fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = {
                                            if (newName.isNotBlank()) {
                                                onAddNewParty(newName.trim(), newPhone.trim(), newAddress.trim())
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Save & Select", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered, key = { it.id }) { p ->
                        Surface(
                            onClick = { onSelectParty(p) },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (p.phone.isNotBlank() || p.address.isNotBlank()) {
                                        Text(
                                            listOf(p.phone, p.address).filter { it.isNotBlank() }.joinToString(" • "),
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    Formatters.money(p.currentBalance, currency),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (p.currentBalance > 0) Color(0xFFB45309) else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!showAddForm) {
                TextButton(onClick = { showAddForm = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New $label", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

fun readContactFromUri(context: Context, contactUri: Uri): Triple<String, String, String>? {
    return try {
        val resolver = context.contentResolver
        var contactId = ""
        var displayName = ""
        resolver.query(contactUri, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                contactId = c.getString(0) ?: ""
                displayName = c.getString(1) ?: ""
            }
        }
        if (displayName.isBlank() && contactId.isBlank()) return null

        var phone = ""
        if (contactId.isNotBlank()) {
            resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(contactId),
                null
            )?.use { pc ->
                if (pc.moveToFirst()) {
                    phone = pc.getString(0)?.trim() ?: ""
                }
            }
        }

        var address = ""
        if (contactId.isNotBlank()) {
            resolver.query(
                ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS),
                "${ContactsContract.CommonDataKinds.StructuredPostal.CONTACT_ID} = ?",
                arrayOf(contactId),
                null
            )?.use { ac ->
                if (ac.moveToFirst()) {
                    address = ac.getString(0)?.trim() ?: ""
                }
            }
        }
        Triple(displayName, phone, address)
    } catch (_: Exception) {
        null
    }
}

@Composable
fun InlinePaymentEntryDialog(
    title: String,
    defaultAmount: Double,
    accounts: List<PaymentAccount>,
    onDismiss: () -> Unit,
    onApply: (amount: Double, accountName: String) -> Unit
) {
    var amtText by remember { mutableStateOf(if (defaultAmount > 0) Formatters.moneyPlain(defaultAmount).replace(",", "") else "") }
    var selectedAcc by remember { mutableStateOf(accounts.firstOrNull()?.name ?: "Cash") }
    var customMode by remember { mutableStateOf(false) }
    var customAcc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amtText,
                    onValueChange = { amtText = it },
                    label = { Text("Amount") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Account", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    accounts.forEach { acc ->
                        FilterChip(
                            selected = !customMode && selectedAcc == acc.name,
                            onClick = { customMode = false; selectedAcc = acc.name },
                            label = { Text(acc.name, fontSize = 11.sp) }
                        )
                    }
                    FilterChip(
                        selected = customMode,
                        onClick = { customMode = true },
                        label = { Text("+ Custom", fontSize = 11.sp) }
                    )
                }
                if (customMode) {
                    OutlinedTextField(
                        value = customAcc,
                        onValueChange = { customAcc = it },
                        label = { Text("Custom Payment Account") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amtText.toDoubleOrNull() ?: 0.0
                val acc = if (customMode && customAcc.isNotBlank()) customAcc.trim() else selectedAcc
                if (amt >= 0.0) onApply(amt, acc)
            }) {
                Text("Apply", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
