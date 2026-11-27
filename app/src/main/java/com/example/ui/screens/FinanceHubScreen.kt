package com.example.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.data.model.Party
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.components.common.ModernSegmentedTabBar
import com.example.ui.components.common.SegmentedTabItem
import com.example.ui.viewmodel.AccountingViewModel

@Composable
fun FinanceHubScreen(
    viewModel: AccountingViewModel,
    initialTab: Int = 0,
    preselectedParty: Party? = null,
    onOpenStatement: (Party) -> Unit,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 3)) }

    LaunchedEffect(initialTab) {
        selectedTab = initialTab.coerceIn(0, 3)
    }

    val tabs = remember(isEnglish) {
        listOf(
            SegmentedTabItem(title = AppStrings.tr(isEnglish, "الحركات", "Transactions"), testTag = "finance_tab_transactions"),
            SegmentedTabItem(title = AppStrings.tr(isEnglish, "الأطراف", "Parties"), testTag = "finance_tab_parties"),
            SegmentedTabItem(title = AppStrings.tr(isEnglish, "الصناديق", "Cash Boxes"), testTag = "finance_tab_cashboxes"),
            SegmentedTabItem(title = AppStrings.tr(isEnglish, "التقارير", "Reports"), testTag = "finance_tab_reports")
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        ModernSegmentedTabBar(
            tabs = tabs,
            selectedIndex = selectedTab,
            onTabSelected = { selectedTab = it }
        )

        Crossfade(
            targetState = selectedTab,
            animationSpec = tween(150),
            label = "finance_tab_crossfade",
            modifier = Modifier.weight(1f)
        ) { tab ->
            when (tab) {
                0 -> TransactionsScreen(viewModel = viewModel)
                1 -> PartiesScreen(
                    viewModel = viewModel,
                    onOpenStatement = { party ->
                        onOpenStatement(party)
                        selectedTab = 3
                    }
                )
                2 -> CashBoxesScreen(viewModel = viewModel)
                else -> ReportsScreen(
                    viewModel = viewModel,
                    preselectedParty = preselectedParty
                )
            }
        }
    }
}
