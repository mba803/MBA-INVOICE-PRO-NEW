package com.example.ui.navigation

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.model.BusinessTransaction
import com.example.data.model.DocType
import com.example.data.model.PartyType
import com.example.ui.billing.TemplateEditorScreen
import com.example.ui.billing.TransactionEditorScreen
import com.example.ui.home.HomeNavTab
import com.example.ui.home.HomeScreen
import com.example.ui.home.MenuRoute
import com.example.ui.home.ThreeLineMenuPanelContent
import com.example.ui.modules.*
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

@Composable
fun MbaAppNavHost(
    vm: MainViewModel,
    onLockAppNow: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val settings by vm.businessSettings.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
    val workerProfile by vm.activeWorkerProfile.collectAsStateWithLifecycle()
    val toastMsg by vm.toastMessage.collectAsStateWithLifecycle()

    var pendingPreviewTx by remember { mutableStateOf<BusinessTransaction?>(null) }

    LaunchedEffect(toastMsg) {
        if (!toastMsg.isNullOrBlank()) {
            Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
            vm.clearMessage()
        }
    }

    NavHost(
        navController = navController,
        startDestination = "home",
        modifier = Modifier.fillMaxSize()
    ) {
        composable("home") {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ThreeLineMenuPanelContent(
                        businessName = settings.businessName,
                        userEmail = vm.currentUserEmail,
                        isAdmin = isAdmin,
                        workerProfile = workerProfile,
                        syncStatus = syncStatus,
                        onSelectRoute = { route ->
                            when (route) {
                                MenuRoute.INVOICE -> navController.navigate("tx_list/INVOICE")
                                MenuRoute.SHOP -> navController.navigate("parties/CUSTOMER")
                                MenuRoute.SHOP_LEDGER -> navController.navigate("ledger/CUSTOMER")
                                MenuRoute.PRODUCTS_LIST -> navController.navigate("products")
                                MenuRoute.VENDOR_BILL -> navController.navigate("tx_list/PURCHASE")
                                MenuRoute.VENDOR_LEDGER -> navController.navigate("ledger/VENDOR")
                                MenuRoute.REPORTS -> navController.navigate("reports")
                                MenuRoute.SETTINGS -> navController.navigate("settings")
                                MenuRoute.SUMMARY -> navController.navigate("summary")
                                MenuRoute.EXPENSES -> navController.navigate("expenses")
                                MenuRoute.RETURNS -> navController.navigate("returns")
                            }
                        },
                        onSignOut = onSignOut,
                        onCloseDrawer = { scope.launch { drawerState.close() } }
                    )
                }
            ) {
                HomeScreen(
                    vm = vm,
                    onOpenMenu = { scope.launch { drawerState.open() } },
                    onOpenSettings = { navController.navigate("settings") },
                    onOpenInvoiceEditor = { txId, docType ->
                        val encodedId = Uri.encode(txId ?: "new")
                        navController.navigate("editor/${docType.name}/$encodedId/0")
                    },
                    onOpenPreview = { txId ->
                        navController.navigate("editor/INVOICE/${Uri.encode(txId)}/1")
                    },
                    onNavigateTab = { tab ->
                        when (tab) {
                            HomeNavTab.INVOICE -> navController.navigate("tx_list/INVOICE")
                            HomeNavTab.PAYMENT -> navController.navigate("payments")
                            HomeNavTab.ESTIMATE -> navController.navigate("tx_list/ESTIMATE")
                            HomeNavTab.PURCHASE -> navController.navigate("tx_list/PURCHASE")
                            HomeNavTab.REPORTS -> navController.navigate("reports")
                        }
                    },
                    onOpenReturnForTx = { txId, docType ->
                        navController.navigate("returns?txId=${Uri.encode(txId)}&docType=${docType.name}")
                    }
                )
            }
        }

        composable(
            route = "editor/{docType}/{txId}/{page}",
            arguments = listOf(
                navArgument("docType") { type = NavType.StringType },
                navArgument("txId") { type = NavType.StringType },
                navArgument("page") { type = NavType.IntType }
            )
        ) { backStack ->
            val docType = enumValues<DocType>().firstOrNull { it.name == backStack.arguments?.getString("docType") } ?: DocType.INVOICE
            val rawId = backStack.arguments?.getString("txId") ?: "new"
            val txId = if (rawId == "new") null else Uri.decode(rawId)
            val page = backStack.arguments?.getInt("page") ?: 0
            TransactionEditorScreen(
                vm = vm,
                txId = txId,
                initialDocType = docType,
                initialPage = page,
                onOpenTemplateEditor = { tplId, sample ->
                    pendingPreviewTx = sample
                    navController.navigate("template_editor/${Uri.encode(tplId)}")
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "template_editor/{tplId}",
            arguments = listOf(navArgument("tplId") { type = NavType.StringType })
        ) { backStack ->
            val tplId = Uri.decode(backStack.arguments?.getString("tplId") ?: settings.defaultTemplateId)
            TemplateEditorScreen(
                vm = vm,
                initialTemplateId = tplId,
                sampleTx = pendingPreviewTx,
                onUseTemplate = { navController.popBackStack() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "tx_list/{docType}",
            arguments = listOf(navArgument("docType") { type = NavType.StringType })
        ) { backStack ->
            val docType = enumValues<DocType>().firstOrNull { it.name == backStack.arguments?.getString("docType") } ?: DocType.INVOICE
            TransactionsListScreen(
                vm = vm,
                docType = docType,
                onCreateNew = { navController.navigate("editor/${docType.name}/new/0") },
                onEditTx = { id -> navController.navigate("editor/${docType.name}/${Uri.encode(id)}/0") },
                onPreviewTx = { id -> navController.navigate("editor/${docType.name}/${Uri.encode(id)}/1") },
                onOpenReturn = { id, dt -> navController.navigate("returns?txId=${Uri.encode(id)}&docType=${dt.name}") },
                onOpenTemplateEditor = { tplId, sample ->
                    pendingPreviewTx = sample
                    navController.navigate("template_editor/${Uri.encode(tplId)}")
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "parties/{partyType}",
            arguments = listOf(navArgument("partyType") { type = NavType.StringType })
        ) { backStack ->
            val pType = enumValues<PartyType>().firstOrNull { it.name == backStack.arguments?.getString("partyType") } ?: PartyType.CUSTOMER
            PartiesListScreen(
                vm = vm,
                initialPartyType = pType,
                onOpenLedger = { party ->
                    navController.navigate("ledger/${party.partyType.name}?partyId=${Uri.encode(party.id)}")
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "ledger/{partyType}?partyId={partyId}",
            arguments = listOf(
                navArgument("partyType") { type = NavType.StringType },
                navArgument("partyId") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { backStack ->
            val pType = enumValues<PartyType>().firstOrNull { it.name == backStack.arguments?.getString("partyType") } ?: PartyType.CUSTOMER
            val partyId = backStack.arguments?.getString("partyId")?.let { Uri.decode(it) }
            PartyLedgerScreen(
                vm = vm,
                initialPartyType = pType,
                preselectedPartyId = partyId,
                onBack = { navController.popBackStack() }
            )
        }

        composable("products") {
            ProductsListScreen(vm = vm, onBack = { navController.popBackStack() })
        }

        composable("payments") {
            PaymentsScreen(vm = vm, onBack = { navController.popBackStack() })
        }

        composable("expenses") {
            ExpensesScreen(vm = vm, onBack = { navController.popBackStack() })
        }

        composable(
            route = "returns?txId={txId}&docType={docType}",
            arguments = listOf(
                navArgument("txId") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("docType") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { backStack ->
            val txId = backStack.arguments?.getString("txId")?.let { Uri.decode(it) }
            val dt = backStack.arguments?.getString("docType")?.let { s -> enumValues<DocType>().firstOrNull { it.name == s } }
            ReturnsScreen(vm = vm, preselectedTxId = txId, preselectedDocType = dt, onBack = { navController.popBackStack() })
        }

        composable("reports") {
            ReportsScreen(vm = vm, onBack = { navController.popBackStack() })
        }

        composable("summary") {
            SummaryScreen(vm = vm, onBack = { navController.popBackStack() })
        }

        composable("settings") {
            SettingsScreen(
                vm = vm,
                onOpenTemplateEditor = {
                    pendingPreviewTx = null
                    navController.navigate("template_editor/${Uri.encode(settings.defaultTemplateId)}")
                },
                onLockAppNow = onLockAppNow,
                onSignOut = onSignOut,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
