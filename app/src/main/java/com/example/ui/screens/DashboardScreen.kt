package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.InvoiceType
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.ui.components.AddTransactionDialog
import com.example.ui.components.AiMemoryDialog
import com.example.ui.components.BatchCommandsDialog
import com.example.ui.components.BudgetsDialog
import com.example.ui.components.DailyOverviewSection
import com.example.ui.components.ReconcileCashBoxDialog
import com.example.ui.components.TransactionDetailsDialog
import com.example.ui.components.TransferCashDialog
import com.example.ui.components.VoiceTransactionDialog
import com.example.ui.components.commerce.CreateInvoiceDialog
import com.example.ui.components.dashboard.BudgetOverviewSection
import com.example.ui.components.dashboard.DashboardHeroBanner
import com.example.ui.components.dashboard.DashboardSummaryCards
import com.example.ui.components.dashboard.FinancialHealthCard
import com.example.ui.components.dashboard.FinancialInsightsCard
import com.example.ui.components.dashboard.QuickActionsGrid
import com.example.ui.components.dashboard.RecentTransactionsSection
import com.example.ui.components.inventory.WarehouseTransferDialog
import com.example.ui.viewmodel.AccountingViewModel

@Composable
fun DashboardScreen(
    viewModel: AccountingViewModel,
    onNavigateToAi: () -> Unit,
    onNavigateToParties: () -> Unit,
    onNavigateToCashBoxes: () -> Unit,
    onNavigateToTransactions: () -> Unit,
    onNavigateToSales: () -> Unit = {},
    onNavigateToPurchases: () -> Unit = {},
    onNavigateToWarehouses: () -> Unit = {}
) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val financialHealth by viewModel.financialHealth.collectAsStateWithLifecycle()
    val cashRunway by viewModel.cashRunway.collectAsStateWithLifecycle()
    val smartTip by viewModel.smartFinancialTip.collectAsStateWithLifecycle()
    val recentTransactions by viewModel.recentTransactions.collectAsStateWithLifecycle()
    val allTransactions by viewModel.transactions.collectAsStateWithLifecycle()
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val expenseCategories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val activeMemoriesCount by viewModel.activeMemoriesCount.collectAsStateWithLifecycle()

    val totalSalesRevenue by viewModel.totalSalesRevenue.collectAsStateWithLifecycle()
    val totalSalesGrossProfit by viewModel.totalSalesGrossProfit.collectAsStateWithLifecycle()
    val totalPurchasesAmount by viewModel.totalPurchasesAmount.collectAsStateWithLifecycle()
    val totalInventoryCostValue by viewModel.totalInventoryCostValue.collectAsStateWithLifecycle()
    val warehouses by viewModel.warehouses.collectAsStateWithLifecycle()
    val warehouseStocks by viewModel.warehouseStocks.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()

    val dashContext = androidx.compose.ui.platform.LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var showMicPermissionDialog by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showBudgetsDialog by remember { mutableStateOf(false) }
    var showReconcileDialog by remember { mutableStateOf(false) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var invoiceDialogType by remember { mutableStateOf<InvoiceType?>(null) }
    var showWarehouseTransferDialog by remember { mutableStateOf(false) }
    var dialogInitialType by remember { mutableStateOf(TransactionType.CUSTOMER_RECEIPT) }
    var selectedTxForDetails by remember { mutableStateOf<TransactionRecord?>(null) }
    var txToEdit by remember { mutableStateOf<TransactionRecord?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DashboardHeroBanner(
                activeMemoriesCount = activeMemoriesCount,
                onNavigateToAi = onNavigateToAi,
                onVoiceClick = {
                    if (com.example.ui.components.hasMicrophonePermission(dashContext)) {
                        showVoiceDialog = true
                    } else {
                        showMicPermissionDialog = true
                    }
                },
                onMemoryClick = { showMemoryDialog = true }
            )
        }

        item {
            DashboardSummaryCards(
                summary = summary,
                totalSalesRevenue = totalSalesRevenue,
                totalSalesGrossProfit = totalSalesGrossProfit,
                totalPurchasesAmount = totalPurchasesAmount,
                totalInventoryCostValue = totalInventoryCostValue,
                warehousesCount = warehouses.size,
                productsCount = products.size,
                onNavigateToCashBoxes = onNavigateToCashBoxes,
                onNavigateToParties = onNavigateToParties,
                onNavigateToSales = onNavigateToSales,
                onNavigateToPurchases = onNavigateToPurchases,
                onNavigateToWarehouses = onNavigateToWarehouses
            )
        }

        item {
            FinancialHealthCard(financialHealth = financialHealth)
        }

        item {
            FinancialInsightsCard(
                cashRunway = cashRunway,
                smartTip = smartTip,
                currencySymbol = summary.currencySymbol
            )
        }

        item {
            DailyOverviewSection(
                transactions = allTransactions,
                currencySymbol = summary.currencySymbol
            )
        }

        item {
            QuickActionsGrid(
                onActionClick = { type ->
                    dialogInitialType = type
                    showAddDialog = true
                },
                onSaleInvoiceClick = { invoiceDialogType = InvoiceType.SALE },
                onPurchaseInvoiceClick = { invoiceDialogType = InvoiceType.PURCHASE },
                onWarehouseTransferClick = { showWarehouseTransferDialog = true },
                onTransferClick = { showTransferDialog = true },
                onVoiceClick = { showVoiceDialog = true },
                onReconcileClick = { showReconcileDialog = true },
                onAuditClick = onNavigateToAi,
                onBatchCommandsClick = { showBatchDialog = true }
            )
        }

        item {
            BudgetOverviewSection(
                expenseCategories = expenseCategories,
                allTransactions = allTransactions,
                currencySymbol = summary.currencySymbol,
                onOpenBudgetsDialog = { showBudgetsDialog = true }
            )
        }

        item {
            RecentTransactionsSection(
                recentTransactions = recentTransactions,
                parties = parties,
                cashBoxes = cashBoxes,
                defaultCurrencySymbol = summary.currencySymbol,
                onNavigateToTransactions = onNavigateToTransactions,
                onDeleteTransaction = { tx -> viewModel.deleteTransaction(tx) },
                onEditTransaction = { tx -> selectedTxForDetails = null; txToEdit = tx },
                onTransactionClick = { tx -> selectedTxForDetails = tx }
            )
        }
    }

    selectedTxForDetails?.let { tx ->
        val party = parties.firstOrNull { it.id == tx.partyId }
        val box = cashBoxes.firstOrNull { it.id == tx.cashBoxId }
        TransactionDetailsDialog(
            transaction = tx,
            party = party,
            cashBox = box,
            currencySymbol = summary.currencySymbol,
            onEdit = { txToEdit = tx },
            onDelete = { viewModel.deleteTransaction(tx) },
            onDismiss = { selectedTxForDetails = null }
        )
    }

    txToEdit?.let { editingTx ->
        com.example.ui.components.EditTransactionDialog(
            viewModel = viewModel,
            transaction = editingTx,
            onDismiss = { txToEdit = null }
        )
    }

    invoiceDialogType?.let { type ->
        CreateInvoiceDialog(
            invoiceType = type,
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            parties = parties,
            cashBoxes = cashBoxes,
            currencySymbol = summary.currencySymbol,
            onDismiss = { invoiceDialogType = null },
            onConfirm = { lines, warehouseId, partyId, cashBoxId, discount, paidAmount, isCash, note, ref ->
                if (type == InvoiceType.SALE) {
                    viewModel.createSaleInvoice(lines, warehouseId, partyId, cashBoxId, discount, paidAmount, isCash, note, referenceNumber = ref)
                } else {
                    viewModel.createPurchaseInvoice(lines, warehouseId, partyId, cashBoxId, discount, paidAmount, isCash, note, referenceNumber = ref)
                }
                invoiceDialogType = null
            }
        )
    }

    if (showWarehouseTransferDialog) {
        WarehouseTransferDialog(
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            onDismiss = { showWarehouseTransferDialog = false },
            onConfirm = { prodId, fromId, toId, qty, note ->
                viewModel.transferWarehouseStock(prodId, fromId, toId, qty, note)
                showWarehouseTransferDialog = false
            }
        )
    }

    if (showAddDialog) {
        AddTransactionDialog(
            viewModel = viewModel,
            initialType = dialogInitialType,
            onDismiss = { showAddDialog = false }
        )
    }

    if (showVoiceDialog) {
        VoiceTransactionDialog(
            viewModel = viewModel,
            onDismiss = { showVoiceDialog = false }
        )
    }

    if (showMicPermissionDialog) {
        com.example.ui.components.MicrophonePermissionDialog(
            onDismiss = { showMicPermissionDialog = false },
            onPermissionGranted = { showVoiceDialog = true }
        )
    }

    if (showTransferDialog) {
        TransferCashDialog(
            viewModel = viewModel,
            onDismiss = { showTransferDialog = false }
        )
    }

    if (showMemoryDialog) {
        AiMemoryDialog(
            viewModel = viewModel,
            onDismiss = { showMemoryDialog = false }
        )
    }

    if (showBudgetsDialog) {
        BudgetsDialog(
            viewModel = viewModel,
            onDismiss = { showBudgetsDialog = false }
        )
    }

    if (showReconcileDialog) {
        ReconcileCashBoxDialog(
            cashBoxes = cashBoxes,
            defaultCurrencySymbol = summary.currencySymbol,
            onDismiss = { showReconcileDialog = false },
            onConfirm = { boxId, amount, note ->
                viewModel.reconcileCashBox(boxId, amount, note)
                showReconcileDialog = false
            }
        )
    }

    if (showBatchDialog) {
        BatchCommandsDialog(
            viewModel = viewModel,
            onDismiss = { showBatchDialog = false }
        )
    }
}
