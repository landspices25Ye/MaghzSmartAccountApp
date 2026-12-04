package com.example.domain

import com.example.ai.AccountingTaxonomy
import com.example.ai.ParsedAccountingIntent
import com.example.ai.SalesInventoryAssistantHelper
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import java.text.DecimalFormat

/**
 * Simulates cumulative inventory stocks and cashbox balances sequentially across a batch
 * to detect real shortfalls, missing prices, overdrafts, and auto-created entities BEFORE execution.
 */
object BatchConflictAnalyzer {

    private val fmt = DecimalFormat("#,##0.##")

    private fun whKey(name: String): String = AccountingTaxonomy.normalizeEntityKey(name, stripContainerPrefix = true)
    private fun boxKey(name: String): String = AccountingTaxonomy.normalizeEntityKey(name, stripContainerPrefix = true)
    private fun prodKey(name: String): String = AccountingTaxonomy.stripArabicAlPrefix(AccountingTaxonomy.normalizeEntityKey(name))

    fun analyze(
        items: List<BatchCommandItem>,
        products: List<Product>,
        warehouses: List<Warehouse>,
        warehouseStocks: List<WarehouseStock>,
        cashBoxes: List<CashBox>,
        parties: List<Party>,
        defaultCurrencySymbol: String = "ر.ي"
    ): List<BatchCommandItem> {
        val simProducts = products.toMutableList()
        val simWarehouses = warehouses.toMutableList()
        val simParties = parties.toMutableList()
        val simBoxes = cashBoxes.toMutableList()

        // Track virtual warehouse stock keyed by canonical (warehouseKey, productKey)
        val whIdToName = warehouses.associate { it.id to it.name }
        val prodIdToName = products.associate { it.id to it.name }
        val simStock = mutableMapOf<Pair<String, String>, Double>()
        for (ws in warehouseStocks) {
            val wName = whIdToName[ws.warehouseId]?.let { whKey(it) } ?: continue
            val pName = prodIdToName[ws.productId]?.let { prodKey(it) } ?: continue
            simStock[wName to pName] = (simStock[wName to pName] ?: 0.0) + ws.quantity
        }
        val defaultWhName = (warehouses.firstOrNull { it.isDefault }?.name ?: warehouses.firstOrNull()?.name ?: "المخزن الرئيسي")
        // Ensure products with no WarehouseStock rows still reflect their total quantity in default warehouse
        for (p in products) {
            val hasRow = warehouseStocks.any { it.productId == p.id }
            if (!hasRow && p.quantity != 0.0) {
                simStock[whKey(defaultWhName) to prodKey(p.name)] = p.quantity
            }
        }

        val simCash = mutableMapOf<String, Double>()
        for (b in cashBoxes) {
            simCash[boxKey(b.name)] = b.balance
        }
        val defaultBoxName = cashBoxes.firstOrNull { it.isDefault }?.name ?: cashBoxes.firstOrNull()?.name ?: "الصندوق الرئيسي"

        var virtualIdCounter = -1L

        return items.map { item ->
            if (!item.isSelected) {
                return@map item.copy(warnings = emptyList())
            }
            val intent = item.parsedIntent
            if (intent == null) {
                return@map item.copy(
                    warnings = listOf(
                        BatchCommandWarning(
                            message = "تعذر تحليل هذا السطر تلقائياً — يرجى تعديله وتوضيح العملية",
                            severity = ConflictSeverity.CRITICAL,
                            code = "UNPARSED"
                        )
                    )
                )
            }

            val warnings = mutableListOf<BatchCommandWarning>()

            fun resolveOrSimulateWarehouse(name: String?): String {
                val clean = name?.trim().takeIf { !it.isNullOrBlank() } ?: defaultWhName
                val matched = SalesInventoryAssistantHelper.findBestWarehouse(clean, simWarehouses)
                if (matched != null) return matched.name
                warnings.add(
                    BatchCommandWarning(
                        message = "سيُنشأ مخزن جديد باسم '$clean' تلقائياً",
                        severity = ConflictSeverity.INFO,
                        code = "AUTO_WAREHOUSE"
                    )
                )
                simWarehouses.add(Warehouse(id = virtualIdCounter--, name = clean))
                return clean
            }

            fun resolveOrSimulateCashBox(name: String?): String {
                val clean = name?.trim().takeIf { !it.isNullOrBlank() } ?: defaultBoxName
                val matched = AccountingTaxonomy.findBestEntityMatch(
                    query = clean,
                    candidates = simBoxes,
                    allowContainerPrefixStrip = true
                ) { it.name }
                if (matched != null) return matched.name
                warnings.add(
                    BatchCommandWarning(
                        message = "سيُنشأ صندوق جديد باسم '$clean' تلقائياً",
                        severity = ConflictSeverity.INFO,
                        code = "AUTO_CASHBOX"
                    )
                )
                simBoxes.add(CashBox(id = virtualIdCounter--, name = clean, balance = 0.0))
                simCash[boxKey(clean)] = 0.0
                return clean
            }

            fun checkPartyAutoCreate(partyName: String?, isSupplier: Boolean) {
                val clean = partyName?.trim() ?: return
                if (clean.isBlank()) return
                val matched = AccountingTaxonomy.findStrictEntityMatch(
                    query = clean,
                    candidates = simParties,
                    relaxAlPrefix = true
                ) { it.name }
                if (matched == null) {
                    warnings.add(
                        BatchCommandWarning(
                            message = "سيُنشأ ${if (isSupplier) "مورد" else "عميل"} جديد باسم '$clean' تلقائياً",
                            severity = ConflictSeverity.INFO,
                            code = "AUTO_PARTY"
                        )
                    )
                    simParties.add(
                        Party(
                            id = virtualIdCounter--,
                            name = clean,
                            type = if (isSupplier) com.example.data.model.PartyType.SUPPLIER else com.example.data.model.PartyType.CUSTOMER
                        )
                    )
                }
            }

            when (intent.action) {
                "CHAT", "QUESTION" -> {
                    warnings.add(
                        BatchCommandWarning(
                            message = "الأمر غير محدد كعملية مالية أو مخزنية واضحة — قد يحتاج لصياغة أوضح",
                            severity = ConflictSeverity.WARNING,
                            code = "AMBIGUOUS"
                        )
                    )
                }

                "SALE_INVOICE" -> {
                    if (intent.productItems.isEmpty()) {
                        warnings.add(BatchCommandWarning("لم يتم تحديد أصناف في فاتورة المبيعات", ConflictSeverity.CRITICAL, "MISSING_ITEMS"))
                    } else {
                        val whName = resolveOrSimulateWarehouse(intent.warehouseName)
                        checkPartyAutoCreate(intent.partyName, isSupplier = false)
                        val boxName = resolveOrSimulateCashBox(intent.cashBoxName)

                        var computedTotal = 0.0
                        for (line in intent.productItems) {
                            if (line.quantity <= 0.0) {
                                warnings.add(BatchCommandWarning("الكمية غير صالحة للصنف '${line.productName}'", ConflictSeverity.CRITICAL, "INVALID_QTY"))
                                continue
                            }
                            var prod = SalesInventoryAssistantHelper.findBestProduct(line.productName, simProducts)
                            if (prod == null) {
                                warnings.add(BatchCommandWarning("سيُنشأ الصنف '${line.productName}' تلقائياً", ConflictSeverity.INFO, "AUTO_PRODUCT"))
                                val pPrice = line.unitPrice ?: 0.0
                                prod = Product(id = virtualIdCounter--, name = line.productName, unit = line.unit.ifBlank { "حبة" }, sellingPrice = pPrice, costPrice = pPrice * 0.7)
                                simProducts.add(prod)
                            }
                            val effectivePrice = line.unitPrice ?: prod.sellingPrice
                            if (effectivePrice <= 0.0) {
                                warnings.add(BatchCommandWarning("سعر بيع الصنف '${prod.name}' يساوي 0 $defaultCurrencySymbol", ConflictSeverity.WARNING, "ZERO_PRICE"))
                            }
                            computedTotal += line.quantity * effectivePrice

                            val stockKey = whKey(whName) to prodKey(prod.name)
                            val available = simStock[stockKey] ?: 0.0
                            if (available < line.quantity) {
                                warnings.add(
                                    BatchCommandWarning(
                                        message = "نقص مخزني في [$whName] لـ '${prod.name}': متوفر ${fmt.format(available)} والمطلوب ${fmt.format(line.quantity)}",
                                        severity = ConflictSeverity.WARNING,
                                        code = "STOCK_SHORTFALL"
                                    )
                                )
                            }
                            simStock[stockKey] = available - line.quantity
                        }

                        val net = (computedTotal - intent.discount).coerceAtLeast(0.0)
                        val paid = intent.paidAmount ?: if (intent.isCash != false) net else 0.0
                        if (paid > 0.0) {
                            val bKey = boxKey(boxName)
                            simCash[bKey] = (simCash[bKey] ?: 0.0) + paid
                        }
                    }
                }

                "PURCHASE_INVOICE" -> {
                    if (intent.productItems.isEmpty()) {
                        warnings.add(BatchCommandWarning("لم يتم تحديد أصناف في فاتورة المشتريات", ConflictSeverity.CRITICAL, "MISSING_ITEMS"))
                    } else {
                        val whName = resolveOrSimulateWarehouse(intent.warehouseName)
                        checkPartyAutoCreate(intent.partyName, isSupplier = true)
                        val boxName = resolveOrSimulateCashBox(intent.cashBoxName)

                        var computedTotal = 0.0
                        for (line in intent.productItems) {
                            if (line.quantity <= 0.0) {
                                warnings.add(BatchCommandWarning("الكمية غير صالحة للصنف '${line.productName}'", ConflictSeverity.CRITICAL, "INVALID_QTY"))
                                continue
                            }
                            var prod = SalesInventoryAssistantHelper.findBestProduct(line.productName, simProducts)
                            if (prod == null) {
                                warnings.add(BatchCommandWarning("سيُنشأ الصنف '${line.productName}' تلقائياً", ConflictSeverity.INFO, "AUTO_PRODUCT"))
                                val pCost = line.unitPrice ?: 0.0
                                prod = Product(id = virtualIdCounter--, name = line.productName, unit = line.unit.ifBlank { "حبة" }, costPrice = pCost, sellingPrice = pCost * 1.25)
                                simProducts.add(prod)
                            }
                            val effectiveCost = line.unitPrice ?: prod.costPrice
                            if (effectiveCost <= 0.0) {
                                warnings.add(BatchCommandWarning("تكلفة شراء '${prod.name}' تساوي 0 $defaultCurrencySymbol", ConflictSeverity.WARNING, "ZERO_PRICE"))
                            }
                            computedTotal += line.quantity * effectiveCost

                            val stockKey = whKey(whName) to prodKey(prod.name)
                            simStock[stockKey] = (simStock[stockKey] ?: 0.0) + line.quantity
                        }

                        val net = (computedTotal - intent.discount).coerceAtLeast(0.0)
                        val paid = intent.paidAmount ?: if (intent.isCash != false) net else 0.0
                        if (paid > 0.0) {
                            val bKey = boxKey(boxName)
                            val newBal = (simCash[bKey] ?: 0.0) - paid
                            simCash[bKey] = newBal
                            if (newBal < -0.001) {
                                warnings.add(
                                    BatchCommandWarning(
                                        message = "سينخفض رصيد [$boxName] إلى ${fmt.format(newBal)} $defaultCurrencySymbol (سحب على المكشوف)",
                                        severity = ConflictSeverity.WARNING,
                                        code = "CASH_OVERDRAFT"
                                    )
                                )
                            }
                        }
                    }
                }

                "WAREHOUSE_TRANSFER" -> {
                    val line = intent.productItems.firstOrNull()
                    if (line == null || line.productName.isBlank()) {
                        warnings.add(BatchCommandWarning("يرجى تحديد الصنف المطلوب للتحويل المخزني", ConflictSeverity.CRITICAL, "MISSING_ITEMS"))
                    } else {
                        val srcWh = resolveOrSimulateWarehouse(intent.warehouseName)
                        val dstWh = resolveOrSimulateWarehouse(intent.targetWarehouseName)
                        if (whKey(srcWh) == whKey(dstWh)) {
                            warnings.add(BatchCommandWarning("المخزن المصدر والمستلم متطابقان ($srcWh)", ConflictSeverity.CRITICAL, "SAME_WAREHOUSE"))
                        } else {
                            val prod = SalesInventoryAssistantHelper.findBestProduct(line.productName, simProducts)
                            if (prod == null) {
                                warnings.add(BatchCommandWarning("الصنف '${line.productName}' غير موجود في النظام حالياً", ConflictSeverity.WARNING, "MISSING_PRODUCT"))
                            } else {
                                val srcKey = whKey(srcWh) to prodKey(prod.name)
                                val dstKey = whKey(dstWh) to prodKey(prod.name)
                                val available = simStock[srcKey] ?: 0.0
                                if (available < line.quantity) {
                                    warnings.add(
                                        BatchCommandWarning(
                                            message = "نقص رصيد '${prod.name}' في [$srcWh]: متوفر ${fmt.format(available)} والمطلوب ${fmt.format(line.quantity)}",
                                            severity = ConflictSeverity.WARNING,
                                            code = "STOCK_SHORTFALL"
                                        )
                                    )
                                }
                                simStock[srcKey] = available - line.quantity
                                simStock[dstKey] = (simStock[dstKey] ?: 0.0) + line.quantity
                            }
                        }
                    }
                }

                "ADJUST_STOCK" -> {
                    val line = intent.productItems.firstOrNull()
                    val prodName = line?.productName ?: intent.newName ?: ""
                    if (prodName.isBlank()) {
                        warnings.add(BatchCommandWarning("يرجى تحديد الصنف المراد جرده", ConflictSeverity.CRITICAL, "MISSING_PRODUCT"))
                    } else {
                        val whName = resolveOrSimulateWarehouse(intent.warehouseName)
                        val prod = SalesInventoryAssistantHelper.findBestProduct(prodName, simProducts)
                        if (prod != null) {
                            val newQty = line?.quantity ?: intent.amount
                            simStock[whKey(whName) to prodKey(prod.name)] = newQty
                        } else {
                            warnings.add(BatchCommandWarning("الصنف '$prodName' غير مسجل في قاعدة البيانات", ConflictSeverity.WARNING, "MISSING_PRODUCT"))
                        }
                    }
                }

                "MANAGE_ENTITY" -> {
                    when (intent.entityOperation?.uppercase()) {
                        "ADD_PRODUCT", "NEW_PRODUCT" -> {
                            val pName = intent.newName ?: intent.productItems.firstOrNull()?.productName ?: ""
                            if (pName.isNotBlank()) {
                                val whName = resolveOrSimulateWarehouse(intent.warehouseName)
                                val qty = intent.initialQuantity
                                simProducts.add(
                                    Product(
                                        id = virtualIdCounter--,
                                        name = pName,
                                        unit = intent.productUnit ?: "حبة",
                                        costPrice = intent.costPrice ?: 0.0,
                                        sellingPrice = intent.sellingPrice ?: intent.amount,
                                        quantity = qty
                                    )
                                )
                                simStock[whKey(whName) to prodKey(pName)] = qty
                            }
                        }
                        "ADD_WAREHOUSE", "NEW_WAREHOUSE" -> {
                            val whName = intent.warehouseName ?: intent.newName ?: ""
                            if (whName.isNotBlank() && SalesInventoryAssistantHelper.findBestWarehouse(whName, simWarehouses) == null) {
                                simWarehouses.add(Warehouse(id = virtualIdCounter--, name = whName))
                            }
                        }
                        "ADD_PARTY", "ADD_CUSTOMER", "ADD_SUPPLIER" -> {
                            val pName = intent.partyName ?: ""
                            if (pName.isNotBlank() && simParties.none { AccountingTaxonomy.normalizedEquals(it.name, pName, relaxAlPrefix = true) }) {
                                simParties.add(Party(id = virtualIdCounter--, name = pName, type = intent.partyType ?: com.example.data.model.PartyType.CUSTOMER))
                            }
                        }
                        "ADD_CASH_BOX", "ADD_BANK" -> {
                            val bName = intent.cashBoxName ?: ""
                            if (bName.isNotBlank() && simBoxes.none { boxKey(it.name) == boxKey(bName) }) {
                                simBoxes.add(CashBox(id = virtualIdCounter--, name = bName, balance = intent.amount))
                                simCash[boxKey(bName)] = intent.amount
                            }
                        }
                        "TRANSFER_CASH", "TRANSFER" -> {
                            if (intent.amount <= 0.0) {
                                warnings.add(BatchCommandWarning("مبلغ التحويل النقدي مفقود أو صفر", ConflictSeverity.CRITICAL, "INVALID_AMOUNT"))
                            } else {
                                val src = resolveOrSimulateCashBox(intent.cashBoxName)
                                val dst = resolveOrSimulateCashBox(intent.targetCashBoxName)
                                val srcKey = boxKey(src)
                                val dstKey = boxKey(dst)
                                val newSrc = (simCash[srcKey] ?: 0.0) - intent.amount
                                simCash[srcKey] = newSrc
                                simCash[dstKey] = (simCash[dstKey] ?: 0.0) + intent.amount
                                if (newSrc < -0.001) {
                                    warnings.add(BatchCommandWarning("قد ينكشف رصيد [$src] بعد التحويل (${fmt.format(newSrc)})", ConflictSeverity.WARNING, "CASH_OVERDRAFT"))
                                }
                            }
                        }
                    }
                }

                "TRANSACTION" -> {
                    if (intent.amount <= 0.0) {
                        warnings.add(BatchCommandWarning("المبلغ مفقود أو يساوي صفر", ConflictSeverity.CRITICAL, "INVALID_AMOUNT"))
                    } else {
                        val boxName = resolveOrSimulateCashBox(intent.cashBoxName)
                        val bKey = boxKey(boxName)
                        val isSupplierOp = intent.transactionType == TransactionType.SUPPLIER_PAYMENT || intent.transactionType == TransactionType.SUPPLIER_NEW_CREDIT
                        checkPartyAutoCreate(intent.partyName, isSupplier = isSupplierOp)

                        when (intent.transactionType) {
                            TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME -> {
                                simCash[bKey] = (simCash[bKey] ?: 0.0) + intent.amount
                            }
                            TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> {
                                val newBal = (simCash[bKey] ?: 0.0) - intent.amount
                                simCash[bKey] = newBal
                                if (newBal < -0.001) {
                                    warnings.add(
                                        BatchCommandWarning(
                                            message = "سينخفض رصيد [$boxName] إلى ${fmt.format(newBal)} $defaultCurrencySymbol",
                                            severity = ConflictSeverity.WARNING,
                                            code = "CASH_OVERDRAFT"
                                        )
                                    )
                                }
                            }
                            TransactionType.TRANSFER -> {
                                val dst = resolveOrSimulateCashBox(intent.targetCashBoxName)
                                val dstKey = boxKey(dst)
                                val newSrc = (simCash[bKey] ?: 0.0) - intent.amount
                                simCash[bKey] = newSrc
                                simCash[dstKey] = (simCash[dstKey] ?: 0.0) + intent.amount
                                if (newSrc < -0.001) {
                                    warnings.add(BatchCommandWarning("سينخفض رصيد [$boxName] إلى ${fmt.format(newSrc)}", ConflictSeverity.WARNING, "CASH_OVERDRAFT"))
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }

            item.copy(warnings = warnings.distinctBy { "${it.code}:${it.message}" })
        }
    }
}
