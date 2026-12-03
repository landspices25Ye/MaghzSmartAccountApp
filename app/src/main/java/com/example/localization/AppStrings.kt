package com.example.localization

import androidx.compose.runtime.compositionLocalOf
import com.example.ai.ChatReportKind
import com.example.data.model.AccountCategory
import com.example.data.model.InventoryMovementType
import com.example.data.model.InvoiceType
import com.example.data.model.PartyType
import com.example.data.model.PaymentStatus
import com.example.data.model.TransactionType
import com.example.domain.AnomalySeverity
import com.example.ui.Screen
import com.example.ui.components.reports.ReportSortOrder
import com.example.ui.theme.AppThemeMode

val LocalAppLanguage = compositionLocalOf { AppLanguage.ARABIC }
val LocalIsEnglish = compositionLocalOf { false }

fun TransactionType.displayTitle(isEnglish: Boolean): String = if (!isEnglish) titleAr else when (this) {
    TransactionType.CUSTOMER_RECEIPT -> "Customer Receipt Voucher"
    TransactionType.SUPPLIER_PAYMENT -> "Supplier Payment Voucher"
    TransactionType.CUSTOMER_NEW_DEBIT -> "Opening Balance"
    TransactionType.SUPPLIER_NEW_CREDIT -> "Supplier Payable Credit"
    TransactionType.EXPENSE -> "Expense Voucher"
    TransactionType.INCOME -> "Cash Income Voucher"
    TransactionType.TRANSFER -> "Cash Box Transfer"
    TransactionType.SETTLEMENT -> "Account Settlement"
    TransactionType.PRODUCT_SALE -> "Sales Invoice"
    TransactionType.PRODUCT_PURCHASE -> "Purchase Invoice"
}

fun InvoiceType.displayTitle(isEnglish: Boolean): String = if (!isEnglish) titleAr else when (this) {
    InvoiceType.SALE -> "Sales Invoice"
    InvoiceType.PURCHASE -> "Purchase Invoice"
    InvoiceType.SALE_RETURN -> "Sales Return"
    InvoiceType.PURCHASE_RETURN -> "Purchase Return"
}

fun PaymentStatus.displayTitle(isEnglish: Boolean): String = if (!isEnglish) titleAr else when (this) {
    PaymentStatus.CASH -> "Paid in Full (Cash)"
    PaymentStatus.CREDIT -> "On Credit"
    PaymentStatus.PARTIAL -> "Partially Paid"
}

fun PartyType.displayTitle(isEnglish: Boolean): String = when (this) {
    PartyType.CUSTOMER -> if (isEnglish) "Customer" else "عميل"
    PartyType.SUPPLIER -> if (isEnglish) "Supplier" else "مورد"
}

fun InventoryMovementType.displayTitle(isEnglish: Boolean): String = if (!isEnglish) titleAr else when (this) {
    InventoryMovementType.SALE -> "Sales (Stock Out)"
    InventoryMovementType.PURCHASE -> "Purchase (Stock In)"
    InventoryMovementType.ADJUSTMENT_ADD -> "Stock Surplus Adjustment"
    InventoryMovementType.ADJUSTMENT_SUBTRACT -> "Stock Deficit / Damage"
    InventoryMovementType.RETURN_CUSTOMER -> "Customer Sales Return"
    InventoryMovementType.RETURN_SUPPLIER -> "Supplier Purchase Return"
    InventoryMovementType.TRANSFER_OUT -> "Warehouse Transfer Out"
    InventoryMovementType.TRANSFER_IN -> "Warehouse Transfer In"
}

fun AccountCategory.displayTitle(isEnglish: Boolean): String = if (!isEnglish) titleAr else when (this) {
    AccountCategory.ASSET -> "Assets"
    AccountCategory.LIABILITY -> "Liabilities"
    AccountCategory.EQUITY -> "Equity"
    AccountCategory.REVENUE -> "Revenue"
    AccountCategory.EXPENSE -> "Operating Expenses"
}

fun AnomalySeverity.displayTitle(isEnglish: Boolean): String = if (!isEnglish) titleAr else when (this) {
    AnomalySeverity.HIGH -> "Critical / High"
    AnomalySeverity.MEDIUM -> "Medium"
    AnomalySeverity.LOW -> "Low Warning"
}

fun ReportSortOrder.displayTitle(isEnglish: Boolean): String = if (!isEnglish) titleAr else when (this) {
    ReportSortOrder.NEWEST -> "Newest First"
    ReportSortOrder.OLDEST -> "Oldest First"
    ReportSortOrder.HIGHEST_AMOUNT -> "Highest Amount"
    ReportSortOrder.REFERENCE_ASC -> "Paper Ref (A→Z / 1→9)"
    ReportSortOrder.REFERENCE_DESC -> "Paper Ref (Z→A / 9→1)"
}

fun Screen.displayTitle(isEnglish: Boolean): String = if (!isEnglish) title else when (this) {
    Screen.DASHBOARD -> "Smart Accountant"
    Screen.SALES_PURCHASES -> "Sales & Purchases"
    Screen.WAREHOUSES -> "Warehouses & Stock"
    Screen.FINANCE -> "Accounts & Reports"
    Screen.AI_CHAT -> "Smart AI Accountant"
}

fun Screen.displayNavLabel(isEnglish: Boolean): String = if (!isEnglish) navLabel else when (this) {
    Screen.DASHBOARD -> "Home"
    Screen.SALES_PURCHASES -> "Trade"
    Screen.WAREHOUSES -> "Stock"
    Screen.FINANCE -> "Finance"
    Screen.AI_CHAT -> "AI"
}

fun AppThemeMode.displayTitle(isEnglish: Boolean): String = if (!isEnglish) title else when (this) {
    AppThemeMode.SYSTEM -> "Follow System Theme"
    AppThemeMode.LIGHT -> "Bright Light Mode"
    AppThemeMode.DARK -> "Comfortable Dark Mode"
}

fun ChatReportKind.displayTitle(isEnglish: Boolean): String = if (!isEnglish) titleAr else when (this) {
    ChatReportKind.EXECUTIVE_DAILY -> "Executive Daily Summary"
    ChatReportKind.PERIOD_SUMMARY -> "Periodic Financial Report"
    ChatReportKind.PARTY_STATEMENT -> "Account Statement"
    ChatReportKind.PARTIES_TRIAL_BALANCE -> "Receivables & Payables Trial Balance"
    ChatReportKind.CASHBOX_STATEMENT -> "Cash Boxes & Liquidity Report"
    ChatReportKind.EXPENSE_ANALYSIS -> "Expense & Budget Analysis"
    ChatReportKind.PROFIT_AND_LOSS -> "Profit & Loss Statement"
    ChatReportKind.SALES_PURCHASES_DETAILED -> "Detailed Sales & Purchases Report"
    ChatReportKind.INVENTORY_VALUATION -> "Inventory Valuation Report"
    ChatReportKind.INVENTORY_MOVEMENTS -> "Stock & Warehouse Movements"
    ChatReportKind.PRODUCT_PARTY_MOVEMENTS -> "Product Trade by Party"
    ChatReportKind.TRIAL_BALANCE_AUDIT -> "General Trial Balance & Audit"
    ChatReportKind.VOUCHERS_REPORT -> "Vouchers & Receipts Register"
    ChatReportKind.SMART_ANALYTICS -> "Smart Financial & Trade Analytics"
    ChatReportKind.CUSTOM_LEDGER -> "Custom Ledger Report"
}

object AppStrings {
    fun tr(isEnglish: Boolean, ar: String, en: String): String = if (isEnglish) en else ar

    fun referenceLabel(isEnglish: Boolean): String =
        if (isEnglish) "Paper Reference No. (Optional)" else "رقم المرجع الورقي (اختياري)"

    fun referencePlaceholder(isEnglish: Boolean): String =
        if (isEnglish) "e.g., INV-105 or Book #12" else "مثال: 105 أو دفتر-12"

    fun referenceHelper(isEnglish: Boolean): String =
        if (isEnglish) "Used to sort and search from your paper voucher/invoice book" else "يُستخدم للفرز والبحث السريع حسب المستندات والدفاتر الورقية"

    fun referenceColumnHeader(isEnglish: Boolean): String =
        if (isEnglish) "Ref #" else "المرجع"

    fun referenceLongColumnHeader(isEnglish: Boolean): String =
        if (isEnglish) "Paper Ref #" else "رقم المرجع"
}
