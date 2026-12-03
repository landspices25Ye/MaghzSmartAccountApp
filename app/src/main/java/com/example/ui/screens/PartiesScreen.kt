package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TransactionType
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.components.AddPartyDialog
import com.example.ui.components.AddTransactionDialog
import com.example.ui.components.EditPartyDialog
import com.example.ui.components.common.ModernSearchFilterBar
import com.example.ui.components.common.ModernSegmentedTabBar
import com.example.ui.components.common.SegmentedTabItem
import com.example.ui.components.parties.PartyCardItem
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import java.text.DecimalFormat
import kotlin.math.abs

@Composable
fun PartiesScreen(
    viewModel: AccountingViewModel,
    onOpenStatement: (Party) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { AppStrings.tr(isEnglish, "ر.ي", "YER") } ?: AppStrings.tr(isEnglish, "ر.ي", "YER")

    var selectedTabIndex by remember { mutableIntStateOf(0) } // 0: Customers, 1: Suppliers
    var searchQuery by remember { mutableStateOf("") }
    var balanceFilter by remember { mutableStateOf("ALL") } // ALL, NON_ZERO, SETTLED
    var isFilterExpanded by remember { mutableStateOf(false) }

    var showAddPartyDialog by remember { mutableStateOf(false) }
    var partyToEdit by remember { mutableStateOf<Party?>(null) }
    var partyForTransaction by remember { mutableStateOf<Party?>(null) }
    var showTxDialog by remember { mutableStateOf(false) }

    val customersCount = remember(parties) { parties.count { it.type == PartyType.CUSTOMER } }
    val suppliersCount = remember(parties) { parties.count { it.type == PartyType.SUPPLIER } }

    val currentType = if (selectedTabIndex == 0) PartyType.CUSTOMER else PartyType.SUPPLIER
    val filteredParties = remember(parties, selectedTabIndex, searchQuery, balanceFilter) {
        parties.filter { it.type == currentType }
            .filter {
                searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true) || it.phone.contains(searchQuery)
            }
            .filter {
                when (balanceFilter) {
                    "NON_ZERO" -> abs(it.balance) > 0.01
                    "SETTLED" -> abs(it.balance) <= 0.01
                    else -> true
                }
            }
    }

    val totalBalance = remember(filteredParties) {
        filteredParties.sumOf { it.balance }
    }

    val formatter = remember { DecimalFormat("#,##0.##") }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddPartyDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_party_fab")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = if (currentType == PartyType.CUSTOMER) AppStrings.tr(isEnglish, "إضافة عميل", "Add Customer") else AppStrings.tr(isEnglish, "إضافة مورد", "Add Supplier")
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            ModernSegmentedTabBar(
                tabs = listOf(
                    SegmentedTabItem(
                        title = AppStrings.tr(isEnglish, "العملاء", "Customers"),
                        icon = Icons.Default.Person,
                        badgeCount = customersCount,
                        testTag = "parties_tab_customers"
                    ),
                    SegmentedTabItem(
                        title = AppStrings.tr(isEnglish, "الموردين", "Suppliers"),
                        icon = Icons.Default.Store,
                        badgeCount = suppliersCount,
                        testTag = "parties_tab_suppliers"
                    )
                ),
                selectedIndex = selectedTabIndex,
                onTabSelected = { selectedTabIndex = it }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModernSearchFilterBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = AppStrings.tr(isEnglish, "بحث بالاسم أو رقم الهاتف...", "Search by name or phone..."),
                    searchTestTag = "parties_search_input",
                    showFilterButton = true,
                    activeFilterCount = if (balanceFilter != "ALL") 1 else 0,
                    isFilterExpanded = isFilterExpanded,
                    onFilterClick = { isFilterExpanded = !isFilterExpanded }
                )

                AnimatedVisibility(visible = isFilterExpanded || balanceFilter != "ALL") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = balanceFilter == "ALL",
                                    onClick = { balanceFilter = "ALL" },
                                    label = { Text(AppStrings.tr(isEnglish, "الكل", "All"), fontSize = 11.sp) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = balanceFilter == "NON_ZERO",
                                    onClick = { balanceFilter = if (balanceFilter == "NON_ZERO") "ALL" else "NON_ZERO" },
                                    label = { Text(AppStrings.tr(isEnglish, "لديهم رصيد", "With Balance"), fontSize = 11.sp) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = balanceFilter == "SETTLED",
                                    onClick = { balanceFilter = if (balanceFilter == "SETTLED") "ALL" else "SETTLED" },
                                    label = { Text(AppStrings.tr(isEnglish, "خالص (0)", "Settled (0)"), fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Summary Header Banner inside LazyColumn so list gets full viewport space
                    item(key = "parties_summary_banner") {
                        val accentColor = if (currentType == PartyType.CUSTOMER) PrimaryGreen else MoneyDebtBlue
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
                            colors = CardDefaults.cardColors(
                                containerColor = accentColor.copy(alpha = 0.08f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = if (currentType == PartyType.CUSTOMER) AppStrings.tr(isEnglish, "إجمالي ديون العملاء المستحقة لنا", "Total Customer Receivables") else AppStrings.tr(isEnglish, "إجمالي التزامات الموردين المستحقة علينا", "Total Supplier Payables"),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${formatter.format(totalBalance)} $currencySymbol",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 18.sp,
                                        color = if (currentType == PartyType.CUSTOMER) MoneyIncomeGreen else MoneyExpenseRed
                                    )
                                }

                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = "${filteredParties.size} ${AppStrings.tr(isEnglish, "جهة", "parties")}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (filteredParties.isEmpty()) {
                        item(key = "empty_parties_state") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 24.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.People,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                        modifier = Modifier.size(52.dp)
                                    )
                                    Text(
                                        text = if (searchQuery.isNotBlank() || balanceFilter != "ALL") {
                                            AppStrings.tr(isEnglish, "لم يتم العثور على نتائج مطابقة", "No matching results found")
                                        } else if (currentType == PartyType.CUSTOMER) {
                                            AppStrings.tr(isEnglish, "لا يوجد عملاء مضافين بعد", "No customers added yet")
                                        } else {
                                            AppStrings.tr(isEnglish, "لا يوجد موردين مضافين بعد", "No suppliers added yet")
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = AppStrings.tr(isEnglish, "اضغط على زر (+) في الأسفل لإضافة طرف جديد", "Tap (+) below to add a new party"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredParties, key = { it.id }) { party ->
                            PartyCardItem(
                                party = party,
                                currencySymbol = currencySymbol,
                                onOpenStatement = onOpenStatement,
                                onEdit = { partyToEdit = it },
                                onDelete = { viewModel.deleteParty(it) },
                                onQuickPayment = {
                                    partyForTransaction = it
                                    showTxDialog = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Dialogs
    if (showAddPartyDialog) {
        AddPartyDialog(
            initialType = currentType,
            currencySymbol = currencySymbol,
            onDismiss = { showAddPartyDialog = false },
            onConfirm = { name, type, phone, balance, notes ->
                viewModel.addParty(name, type, phone, balance, notes)
                showAddPartyDialog = false
            }
        )
    }

    partyToEdit?.let { party ->
        EditPartyDialog(
            party = party,
            onDismiss = { partyToEdit = null },
            onConfirm = { newName, newPhone, newNotes, adjBalance ->
                viewModel.updateParty(party, newName, newPhone, newNotes, adjBalance)
                partyToEdit = null
            }
        )
    }

    if (showTxDialog && partyForTransaction != null) {
        val targetParty = partyForTransaction!!
        val isCustomer = targetParty.type == PartyType.CUSTOMER
        val txType = if (isCustomer) TransactionType.CUSTOMER_RECEIPT else TransactionType.SUPPLIER_PAYMENT
        AddTransactionDialog(
            viewModel = viewModel,
            initialType = txType,
            initialPartyId = targetParty.id,
            onDismiss = {
                showTxDialog = false
                partyForTransaction = null
            }
        )
    }
}
