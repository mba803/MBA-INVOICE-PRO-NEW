package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SyncStatus
import com.example.data.model.WorkerAccount
import com.example.ui.theme.LocalUiSizing

enum class MenuRoute {
    INVOICE,
    SHOP,
    SHOP_LEDGER,
    PRODUCTS_LIST,
    VENDOR_BILL,
    VENDOR_LEDGER,
    REPORTS,
    SETTINGS,
    SUMMARY,
    EXPENSES,
    RETURNS
}

private data class MenuBoxItem(
    val route: MenuRoute,
    val label: String,
    val icon: ImageVector,
    val bgTint: Color
)

@Composable
fun ThreeLineMenuPanelContent(
    businessName: String,
    userEmail: String,
    isAdmin: Boolean,
    workerProfile: WorkerAccount?,
    syncStatus: SyncStatus,
    onSelectRoute: (MenuRoute) -> Unit,
    onSignOut: () -> Unit,
    onCloseDrawer: () -> Unit
) {
    val sizing = LocalUiSizing.current
    val boxSize = sizing.boxSizeDp.dp.coerceIn(48.dp, 72.dp)

    val boxes = listOf(
        MenuBoxItem(MenuRoute.INVOICE, "Invoice", Icons.Default.ReceiptLong, Color(0xFFE7F7EE)),
        MenuBoxItem(MenuRoute.SHOP, "Shop", Icons.Default.Storefront, Color(0xFFE0F2FE)),
        MenuBoxItem(MenuRoute.SHOP_LEDGER, "Shop Ledger", Icons.Default.MenuBook, Color(0xFFFEF3C7)),
        MenuBoxItem(MenuRoute.PRODUCTS_LIST, "Products List", Icons.Default.Inventory2, Color(0xFFEDE9FE)),
        MenuBoxItem(MenuRoute.VENDOR_BILL, "Vendor Bill", Icons.Default.ShoppingBag, Color(0xFFFCE7F3)),
        MenuBoxItem(MenuRoute.VENDOR_LEDGER, "Vendor Ledger", Icons.Default.AccountBalanceWallet, Color(0xFFFFEDD5)),
        MenuBoxItem(MenuRoute.REPORTS, "Reports", Icons.Default.Assessment, Color(0xFFD1FAE5)),
        MenuBoxItem(MenuRoute.SETTINGS, "Settings", Icons.Default.Settings, Color(0xFFE2E8F0)),
        MenuBoxItem(MenuRoute.SUMMARY, "Summary", Icons.Default.Summarize, Color(0xFFDCFCE7))
    )

    ModalDrawerSheet(
        modifier = Modifier.fillMaxWidth(0.74f),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact Brand Header
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF0E1D14),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = businessName.ifBlank { "MBA INVOICE PRO" },
                            color = Color(0xFF34D399),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = (14f * sizing.textSizeScale).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${if (isAdmin) "Admin" else "Worker"} • $userEmail",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = (10f * sizing.textSizeScale).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Sync: ${syncStatus.label}",
                            color = Color(0xFF6EE7B7),
                            fontSize = (9.5f * sizing.textSizeScale).sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(onClick = onCloseDrawer, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Menu", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // 9 Compact Menu Grid Boxes (50-60px compact targets)
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(boxes) { item ->
                    val allowed = isAdmin || when (item.route) {
                        MenuRoute.REPORTS -> workerProfile?.canViewReports ?: true
                        MenuRoute.PRODUCTS_LIST -> workerProfile?.canManageProducts ?: true
                        else -> true
                    }
                    Surface(
                        onClick = {
                            onCloseDrawer()
                            onSelectRoute(item.route)
                        },
                        enabled = allowed,
                        shape = RoundedCornerShape(8.dp),
                        color = if (allowed) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = boxSize + 18.dp)
                            .testTag("menu_box_${item.route.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(boxSize * 0.56f)
                                    .background(item.bgTint, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = Color(0xFF0F5132),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.label,
                                fontSize = (10.5f * sizing.textSizeScale).sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                lineHeight = 12.sp,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Extra Accounting Modules Row: Expenses & Returns
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onCloseDrawer()
                        onSelectRoute(MenuRoute.EXPENSES)
                    },
                    modifier = Modifier.weight(1f).height(sizing.buttonHeightDp.dp.coerceIn(32.dp, 42.dp)),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Expenses", fontSize = (11f * sizing.textSizeScale).sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        onCloseDrawer()
                        onSelectRoute(MenuRoute.RETURNS)
                    },
                    modifier = Modifier.weight(1f).height(sizing.buttonHeightDp.dp.coerceIn(32.dp, 42.dp)),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Icon(Icons.Default.AssignmentReturn, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Returns", fontSize = (11f * sizing.textSizeScale).sp, fontWeight = FontWeight.Bold)
                }
            }

            // Sign Out
            TextButton(
                onClick = {
                    onCloseDrawer()
                    onSignOut()
                },
                modifier = Modifier.fillMaxWidth().height(36.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Sign Out", fontWeight = FontWeight.Bold, fontSize = (12f * sizing.textSizeScale).sp)
            }
        }
    }
}
