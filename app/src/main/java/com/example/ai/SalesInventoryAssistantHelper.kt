package com.example.ai

import com.example.data.model.AiMemoryFact
import com.example.data.model.CashBox
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import com.example.localization.displayTitle
import java.text.DecimalFormat

internal object SalesInventoryAssistantHelper {

    suspend fun handleSaleOrPurchaseInvoice(
        isSale: Boolean,
        intent: ParsedAccountingIntent,
        repository: AccountingRepository,
        existingParties: List<Party>,
        existingBoxes: List<CashBox>,
        existingProducts: List<Product>,
        existingWarehouses: List<Warehouse>,
        defaultBox: CashBox,
        defaultWarehouse: Warehouse,
        defaultCurrencySymbol: String,
        savedMemoryFact: AiMemoryFact?,
        fmt: DecimalFormat,
        isEnglish: Boolean = false
    ): AssistantResult {
        if (intent.productItems.isEmpty()) {
            return AssistantResult(
                reply = if (isEnglish) {
                    "⚠️ Could not identify the invoice items and quantities. Example: 'Sold 5 coffee to customer Khalid at 85 ref INV-9'."
                } else {
                    "⚠️ لم أتمكن من تحديد الأصناف والكميات المطلوبة للفاتورة. مثال: 'بعت 5 قهوة عربية للعميل أحمد بسعر 85'."
                },
                isSuccess = false,
                learnedMemory = savedMemoryFact,
                actionType = if (isSale) "SALE_INVOICE" else "PURCHASE_INVOICE"
            )
        }

        val isCashFlag = intent.isCash ?: true
        val cleanedPartyName = BatchSchemaMapper.cleanNonPlaceholder(intent.partyName)
        if (!isCashFlag && cleanedPartyName == null) {
            return AssistantResult(
                reply = if (isEnglish) {
                    "⚠️ Credit invoice requires a real customer or supplier name."
                } else {
                    "⚠️ الفاتورة الآجلة تتطلب تحديد اسم العميل أو المورد الحقيقي."
                },
                isSuccess = false,
                learnedMemory = savedMemoryFact,
                actionType = if (isSale) "SALE_INVOICE" else "PURCHASE_INVOICE"
            )
        }

        val warehouse = if (!intent.warehouseName.isNullOrBlank()) {
            findBestWarehouse(intent.warehouseName, existingWarehouses)
                ?: repository.findOrCreateWarehouse(intent.warehouseName)
        } else {
            defaultWarehouse
        }

        val box = if (!intent.cashBoxName.isNullOrBlank()) {
            AccountingTaxonomy.findBestEntityMatch(intent.cashBoxName, existingBoxes, allowContainerPrefixStrip = true) { it.name }
                ?: repository.findOrCreateCashBox(intent.cashBoxName)
        } else {
            defaultBox
        }

        val party = if (cleanedPartyName != null) {
            val expectedType = if (isSale) PartyType.CUSTOMER else PartyType.SUPPLIER
            val typedParties = existingParties.filter { it.type == expectedType }
            AccountingTaxonomy.findBestEntityMatch(cleanedPartyName, typedParties) { it.name }
                ?: AccountingTaxonomy.findBestEntityMatch(cleanedPartyName, existingParties) { it.name }
                ?: repository.findOrCreateParty(cleanedPartyName, expectedType)
        } else null

        val drafts = mutableListOf<InvoiceLineDraft>()
        val autoCreatedNotes = mutableListOf<String>()
        val currentProducts = existingProducts.toMutableList()

        val effectiveTimestamp = intent.transactionDateMillis ?: System.currentTimeMillis()
        val dateLine = intent.transactionDateLabel?.let {
            if (isEnglish) "\n📅 Date: $it" else "\n📅 التاريخ المعتمد: $it"
        } ?: ""

        for (item in intent.productItems) {
            var product = findBestProduct(item.productName, currentProducts)
            if (product == null) {
                val guessedPrice = item.unitPrice ?: 0.0
                val newProd = Product(
                    name = item.productName.trim(),
                    unit = item.unit.ifBlank { if (isEnglish) "Pcs" else "حبة" },
                    costPrice = if (isSale) guessedPrice * 0.7 else guessedPrice,
                    sellingPrice = if (isSale) guessedPrice else guessedPrice * 1.25,
                    quantity = 0.0,
                    category = if (isEnglish) "General" else "عام",
                    note = if (isEnglish) "Auto-created via Mohaseb AI" else "تم إنشاؤه تلقائياً عبر محاسب AI",
                    timestamp = effectiveTimestamp
                )
                val newId = repository.addProduct(newProd, warehouse.id, timestamp = effectiveTimestamp)
                product = newProd.copy(id = newId)
                currentProducts.add(product)
                autoCreatedNotes.add(
                    if (isEnglish) "Auto-created product '${product.name}'"
                    else "تم إنشاء الصنف '${product.name}' تلقائياً"
                )
            }

            val resolvedUnitPrice = item.unitPrice
                ?: if (isSale) product.sellingPrice else product.costPrice

            drafts.add(
                InvoiceLineDraft(
                    productId = product.id,
                    productName = product.name,
                    unit = item.unit.ifBlank { product.unit },
                    quantity = item.quantity,
                    unitPrice = resolvedUnitPrice
                )
            )
        }

        val normalizedRef = ReferenceNumberUtils.normalizeReference(intent.referenceNumber)
        val mergedInvoiceNote = BatchSchemaMapper.mergeNotes(intent.extraNotes, intent.description).orEmpty()
        val invoiceWithLines = if (isSale) {
            repository.recordSaleInvoice(
                lines = drafts,
                warehouseId = warehouse.id,
                partyId = party?.id,
                cashBoxId = box.id,
                discount = intent.discount,
                paidAmount = intent.paidAmount,
                isCash = isCashFlag,
                note = mergedInvoiceNote,
                isAiGenerated = true,
                timestamp = effectiveTimestamp,
                referenceNumber = normalizedRef
            )
        } else {
            repository.recordPurchaseInvoice(
                lines = drafts,
                warehouseId = warehouse.id,
                partyId = party?.id,
                cashBoxId = box.id,
                discount = intent.discount,
                paidAmount = intent.paidAmount,
                isCash = isCashFlag,
                note = mergedInvoiceNote,
                isAiGenerated = true,
                timestamp = effectiveTimestamp,
                referenceNumber = normalizedRef
            )
        }

        val inv = invoiceWithLines.invoice
        val tx = inv.transactionId?.let {
            repository.getAllTransactionsList().firstOrNull { t -> t.id == it }
        }

        val linesText = invoiceWithLines.lines.joinToString("\n") { line ->
            "   • ${line.productName}: ${fmt.format(line.quantity)} ${line.unit} × ${fmt.format(line.unitPrice)} = ${fmt.format(line.lineTotal)} $defaultCurrencySymbol"
        }
        val autoCreatedBanner = if (autoCreatedNotes.isNotEmpty()) "\n✨ ${autoCreatedNotes.joinToString(" • ")}" else ""
        val partyLine = inv.partyName?.let {
            if (isEnglish) "\n👤 ${if (isSale) "Customer" else "Supplier"}: $it"
            else "\n👤 ${if (isSale) "العميل" else "المورد"}: $it"
        } ?: ""
        val refLine = if (inv.referenceNumber.isNotBlank()) {
            if (isEnglish) "\n📎 Paper Ref #: ${inv.referenceNumber}"
            else "\n📎 رقم المرجع الورقي: ${inv.referenceNumber}"
        } else ""
        val profitLine = if (isSale) {
            if (isEnglish) "\n📈 COGS: ${fmt.format(inv.totalCostOfGoods)} • Est. Profit: ${fmt.format(inv.estimatedProfit)} $defaultCurrencySymbol"
            else "\n📈 تكلفة البضاعة: ${fmt.format(inv.totalCostOfGoods)} • الربح التقديري: ${fmt.format(inv.estimatedProfit)} $defaultCurrencySymbol"
        } else ""

        val reply = if (isEnglish) {
            """
                ✅ Confirmed **${inv.type.displayTitle(true)} (${inv.invoiceNumber})** successfully:
                🏪 Warehouse: ${inv.warehouseName}$partyLine$refLine$dateLine
                💳 Payment Status: ${inv.paymentStatus.displayTitle(true)} (Paid: ${fmt.format(inv.paidAmount)} | Remaining: ${fmt.format(inv.remainingAmount)} $defaultCurrencySymbol)
                📦 Items:
                $linesText
                💰 Total: **${fmt.format(inv.totalAmount)} $defaultCurrencySymbol**$profitLine$autoCreatedBanner
                🧾 Accounting entry posted and stock & cash box balances updated automatically.
            """.trimIndent()
        } else {
            """
                ✅ تم اعتماد **${inv.type.titleAr} (${inv.invoiceNumber})** بنجاح:
                🏪 المخزن: ${inv.warehouseName}$partyLine$refLine$dateLine
                💳 حالة الدفع: ${inv.paymentStatus.titleAr} (مدفوع: ${fmt.format(inv.paidAmount)} | متبقي: ${fmt.format(inv.remainingAmount)} $defaultCurrencySymbol)
                📦 البنود:
                $linesText
                💰 الإجمالي: **${fmt.format(inv.totalAmount)} $defaultCurrencySymbol**$profitLine$autoCreatedBanner
                🧾 تم ترحيل القيد المحاسبي وتحديث أرصدة المخزون والصندوق تلقائياً.
            """.trimIndent()
        }

        return AssistantResult(
            reply = reply,
            executedTransaction = tx,
            partyName = inv.partyName,
            isSuccess = true,
            learnedMemory = savedMemoryFact,
            actionType = if (isSale) "SALE_INVOICE" else "PURCHASE_INVOICE"
        )
    }

    suspend fun handleWarehouseTransfer(
        intent: ParsedAccountingIntent,
        repository: AccountingRepository,
        existingProducts: List<Product>,
        existingWarehouses: List<Warehouse>,
        defaultWarehouse: Warehouse,
        savedMemoryFact: AiMemoryFact?,
        fmt: DecimalFormat
    ): AssistantResult {
        val item = intent.productItems.firstOrNull()
        if (item == null || item.productName.isBlank()) {
            return AssistantResult(
                reply = "⚠️ يرجى تحديد الصنف والكمية المراد تحويلها بين المخازن. مثال: 'حول 5 قهوة من المخزن الرئيسي إلى مخزن جدة'.",
                isSuccess = false,
                learnedMemory = savedMemoryFact,
                actionType = "WAREHOUSE_TRANSFER"
            )
        }

        val product = findBestProduct(item.productName, existingProducts)
            ?: return AssistantResult(
                reply = "⚠️ لم يتم العثور على الصنف '${item.productName}' في قائمة المنتجات لتنفيذ التحويل.",
                isSuccess = false,
                learnedMemory = savedMemoryFact,
                actionType = "WAREHOUSE_TRANSFER"
            )

        val fromWh = if (!intent.warehouseName.isNullOrBlank()) {
            findBestWarehouse(intent.warehouseName, existingWarehouses)
                ?: repository.findOrCreateWarehouse(intent.warehouseName)
        } else defaultWarehouse

        val targetName = intent.targetWarehouseName?.trim().orEmpty()
        if (targetName.isBlank()) {
            return AssistantResult(
                reply = "⚠️ يرجى تحديد اسم المخزن المستلم للتحويل.",
                isSuccess = false,
                learnedMemory = savedMemoryFact,
                actionType = "WAREHOUSE_TRANSFER"
            )
        }

        val toWh = findBestWarehouse(targetName, existingWarehouses)
            ?: repository.findOrCreateWarehouse(targetName)

        if (fromWh.id == toWh.id) {
            return AssistantResult(
                reply = "⚠️ المخزن المصدر والمخزن المستلم متطابقان (${fromWh.name}).",
                isSuccess = false,
                learnedMemory = savedMemoryFact,
                actionType = "WAREHOUSE_TRANSFER"
            )
        }

        val effectiveTimestamp = intent.transactionDateMillis ?: System.currentTimeMillis()
        val dateLine = intent.transactionDateLabel?.let { "\n📅 التاريخ: $it" } ?: ""
        val transferNote = BatchSchemaMapper.mergeNotes(intent.extraNotes, intent.description).orEmpty()
        val (outStock, inStock) = repository.transferStockBetweenWarehouses(
            productId = product.id,
            fromWarehouseId = fromWh.id,
            toWarehouseId = toWh.id,
            quantity = item.quantity,
            note = transferNote,
            timestamp = effectiveTimestamp
        )

        val reply = """
            🔄 تم تنفيذ **التحويل المخزني** بنجاح:
            📦 الصنف: **${product.name}** (${fmt.format(item.quantity)} ${product.unit})
            📤 من: ${fromWh.name} (الرصيد الجديد: ${fmt.format(outStock.quantity)})
            📥 إلى: ${toWh.name} (الرصيد الجديد: ${fmt.format(inStock.quantity)})$dateLine
        """.trimIndent()

        return AssistantResult(
            reply = reply,
            isSuccess = true,
            learnedMemory = savedMemoryFact,
            actionType = "WAREHOUSE_TRANSFER"
        )
    }

    suspend fun handleAdjustStock(
        intent: ParsedAccountingIntent,
        repository: AccountingRepository,
        existingProducts: List<Product>,
        existingWarehouses: List<Warehouse>,
        defaultWarehouse: Warehouse,
        savedMemoryFact: AiMemoryFact?,
        fmt: DecimalFormat
    ): AssistantResult {
        val item = intent.productItems.firstOrNull()
        val prodName = item?.productName ?: intent.newName ?: ""
        val product = findBestProduct(prodName, existingProducts)
            ?: return AssistantResult(
                reply = "⚠️ لم أجد الصنف '$prodName' لإجراء التسوية الجردية.",
                isSuccess = false,
                learnedMemory = savedMemoryFact,
                actionType = "ADJUST_STOCK"
            )

        val warehouse = if (!intent.warehouseName.isNullOrBlank()) {
            findBestWarehouse(intent.warehouseName, existingWarehouses)
                ?: repository.findOrCreateWarehouse(intent.warehouseName)
        } else defaultWarehouse

        if (intent.hasExplicitQuantityOrAmount == false) {
            return AssistantResult(
                reply = "⚠️ الكمية الفعلية للجرد مفقودة. يرجى تحديد العدد الفعلي للصنف.",
                isSuccess = false,
                learnedMemory = savedMemoryFact,
                actionType = "ADJUST_STOCK"
            )
        }

        val effectiveTimestamp = intent.transactionDateMillis ?: System.currentTimeMillis()
        val dateBadge = intent.transactionDateLabel?.let { " (بتاريخ $it)" } ?: ""
        val newQty = item?.quantity ?: intent.amount
        val adjustNote = BatchSchemaMapper.mergeNotes(intent.extraNotes) ?: "تسوية جرد فعلي عبر محاسب AI"
        val updated = repository.adjustProductStock(
            productId = product.id,
            newPhysicalQuantity = newQty,
            note = adjustNote,
            warehouseId = warehouse.id,
            timestamp = effectiveTimestamp
        )

        return AssistantResult(
            reply = "✅ تمت تسوية جرد الصنف **${product.name}** في **${warehouse.name}**$dateBadge ليصبح الرصيد الفعلي: ${fmt.format(newQty)} ${product.unit} (الإجمالي بكل المخازن: ${fmt.format(updated?.quantity ?: newQty)}).",
            isSuccess = true,
            learnedMemory = savedMemoryFact,
            actionType = "ADJUST_STOCK"
        )
    }

    suspend fun handleInventoryQuery(
        intent: ParsedAccountingIntent,
        repository: AccountingRepository,
        existingProducts: List<Product>,
        existingWarehouses: List<Warehouse>,
        existingWarehouseStocks: List<WarehouseStock>,
        defaultCurrencySymbol: String,
        savedMemoryFact: AiMemoryFact?,
        fmt: DecimalFormat
    ): AssistantResult {
        val invoices = repository.getAllInvoicesList()
        val totalSales = invoices.filter { it.type == InvoiceType.SALE }.sumOf { it.totalAmount }
        val totalPurchases = invoices.filter { it.type == InvoiceType.PURCHASE }.sumOf { it.totalAmount }
        val totalCogs = invoices.filter { it.type == InvoiceType.SALE }.sumOf { it.totalCostOfGoods }
        val stockCostValue = existingProducts.sumOf { it.totalCostValue }
        val lowStock = existingProducts.filter { it.isLowStock || it.isOutOfStock }

        val targetProdName = intent.productItems.firstOrNull()?.productName
        if (!targetProdName.isNullOrBlank()) {
            val matched = findBestProduct(targetProdName, existingProducts)
            if (matched != null) {
                val whMap = existingWarehouses.associateBy { it.id }
                val breakdown = existingWarehouseStocks.filter { it.productId == matched.id }
                    .joinToString("\n") { ws ->
                        "   • ${whMap[ws.warehouseId]?.name ?: "مخزن"}: ${fmt.format(ws.quantity)} ${matched.unit}"
                    }.ifBlank { "   • المخزن الرئيسي: ${fmt.format(matched.quantity)} ${matched.unit}" }

                return AssistantResult(
                    reply = """
                        📦 **بطاقة صنف: ${matched.name}**
                        • إجمالي الرصيد المتوفر: ${fmt.format(matched.quantity)} ${matched.unit}
                        • سعر التكلفة: ${fmt.format(matched.costPrice)} $defaultCurrencySymbol | سعر البيع: ${fmt.format(matched.sellingPrice)} $defaultCurrencySymbol
                        🏪 التوزيع حسب المخازن:
                        $breakdown
                    """.trimIndent(),
                    isSuccess = true,
                    learnedMemory = savedMemoryFact,
                    actionType = "INVENTORY_QUERY"
                )
            }
        }

        val whSummary = existingWarehouses.joinToString("\n") { wh ->
            val qtyInWh = existingWarehouseStocks.filter { it.warehouseId == wh.id }.sumOf { it.quantity }
            val defaultTag = if (wh.isDefault) " (افتراضي)" else ""
            "   • ${wh.name}$defaultTag: ${fmt.format(qtyInWh)} وحدة"
        }

        val lowStockText = if (lowStock.isNotEmpty()) {
            "\n⚠️ أصناف منخفضة/نافدة (${lowStock.size}): " + lowStock.joinToString("، ") { "${it.name} (${fmt.format(it.quantity)})" }
        } else {
            "\n✅ جميع الأصناف بمستويات مخزون آمنة."
        }

        val reply = """
            📊 **ملخص المبيعات والمشتريات والمخازن:**
            🟢 إجمالي المبيعات (${invoices.count { it.type == InvoiceType.SALE }} فاتورة): ${fmt.format(totalSales)} $defaultCurrencySymbol
            🔵 إجمالي المشتريات (${invoices.count { it.type == InvoiceType.PURCHASE }} فاتورة): ${fmt.format(totalPurchases)} $defaultCurrencySymbol
            📈 مجمل ربح المبيعات: ${fmt.format(totalSales - totalCogs)} $defaultCurrencySymbol
            📦 قيمة المخزون بسعر التكلفة (${existingProducts.size} صنف): ${fmt.format(stockCostValue)} $defaultCurrencySymbol

            🏪 **المخازن (${existingWarehouses.size}):**
            $whSummary$lowStockText
        """.trimIndent()

        return AssistantResult(
            reply = reply,
            isSuccess = true,
            learnedMemory = savedMemoryFact,
            actionType = "INVENTORY_QUERY"
        )
    }

    suspend fun handleProductOrWarehouseEntityOp(
        op: String,
        intent: ParsedAccountingIntent,
        repository: AccountingRepository,
        existingProducts: List<Product>,
        existingWarehouses: List<Warehouse>,
        defaultWarehouse: Warehouse,
        defaultCurrencySymbol: String,
        savedMemoryFact: AiMemoryFact?,
        fmt: DecimalFormat
    ): AssistantResult? {
        return when (op) {
            "ADD_WAREHOUSE" -> {
                val whName = BatchSchemaMapper.cleanNonPlaceholder(intent.warehouseName)
                    ?: BatchSchemaMapper.cleanNonPlaceholder(intent.newName)
                if (whName == null) {
                    return AssistantResult(
                        reply = "⚠️ اسم المخزن مطلوب ولا يمكن إنشاء مخزن بدون اسم حقيقي.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
                val existing = AccountingTaxonomy.findStrictEntityMatch(whName, existingWarehouses) { it.name }
                if (existing != null) {
                    return AssistantResult(
                        reply = "⚠️ المخزن '${existing.name}' مسجل بالفعل في النظام.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
                val preservedNote = BatchSchemaMapper.mergeNotes(intent.extraNotes).orEmpty()
                val whLoc = intent.warehouseLocation?.trim()?.takeIf { it.isNotBlank() }.orEmpty()
                val whManager = intent.warehouseManager?.trim()?.takeIf { it.isNotBlank() }.orEmpty()
                val newWh = Warehouse(
                    name = whName,
                    location = whLoc,
                    managerName = whManager,
                    isDefault = false,
                    note = preservedNote
                )
                repository.addWarehouse(newWh)
                val details = listOfNotNull(
                    whLoc.takeIf { it.isNotBlank() }?.let { "الموقع: $it" },
                    whManager.takeIf { it.isNotBlank() }?.let { "المدير: $it" },
                    preservedNote.takeIf { it.isNotBlank() }?.let { "ملاحظات: $it" }
                ).joinToString(" • ")
                val suffix = if (details.isNotBlank()) " ($details)" else ""
                AssistantResult(
                    reply = "✅ تم إنشاء المخزن الجديد **$whName**$suffix بنجاح.",
                    isSuccess = true,
                    learnedMemory = savedMemoryFact,
                    actionType = "MANAGE_ENTITY"
                )
            }
            "SET_DEFAULT_WAREHOUSE" -> {
                val whName = intent.warehouseName?.trim().orEmpty()
                val matched = findBestWarehouse(whName, existingWarehouses)
                if (matched != null) {
                    repository.setDefaultWarehouse(matched.id)
                    AssistantResult(
                        reply = "✅ تم تعيين **${matched.name}** كمخزن افتراضي للعمليات والفواتير بنجاح.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                } else {
                    AssistantResult(
                        reply = "⚠️ لم أجد مخزناً باسم '$whName'.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
            }
            "DELETE_WAREHOUSE" -> {
                val whName = intent.warehouseName?.trim().orEmpty()
                val matched = findBestWarehouse(whName, existingWarehouses)
                if (matched == null) {
                    return AssistantResult(
                        reply = "⚠️ لم أجد مخزناً باسم '$whName' لحذفه.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
                if (matched.isDefault && existingWarehouses.size <= 1) {
                    return AssistantResult(
                        reply = "⚠️ لا يمكن حذف المخزن الافتراضي الوحيد في النظام.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
                repository.deleteWarehouse(matched)
                AssistantResult(
                    reply = "🗑️ تم حذف المخزن **${matched.name}** بنجاح.",
                    isSuccess = true,
                    learnedMemory = savedMemoryFact,
                    actionType = "MANAGE_ENTITY"
                )
            }
            "ADD_PRODUCT" -> {
                val pName = BatchSchemaMapper.cleanNonPlaceholder(intent.newName)
                    ?: BatchSchemaMapper.cleanNonPlaceholder(intent.productItems.firstOrNull()?.productName)
                if (pName == null) {
                    return AssistantResult(
                        reply = "⚠️ اسم الصنف مطلوب ولا يمكن إنشاء صنف باسم وهمي.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
                val existing = AccountingTaxonomy.findStrictEntityMatch(pName, existingProducts) { it.name }
                if (existing != null) {
                    return AssistantResult(
                        reply = "⚠️ الصنف '${existing.name}' مسجل بالفعل برصيد ${fmt.format(existing.quantity)} ${existing.unit}.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
                val wh = if (!intent.warehouseName.isNullOrBlank()) {
                    findBestWarehouse(intent.warehouseName, existingWarehouses)
                        ?: repository.findOrCreateWarehouse(intent.warehouseName)
                } else defaultWarehouse

                val effectiveTimestamp = intent.transactionDateMillis ?: System.currentTimeMillis()
                val dateBadge = intent.transactionDateLabel?.let { " بتاريخ $it" } ?: ""
                val sellPrice = intent.sellingPrice ?: intent.amount.takeIf { it > 0 } ?: 0.0
                val costP = intent.costPrice ?: (sellPrice * 0.7)
                val preservedNote = BatchSchemaMapper.mergeNotes(intent.extraNotes).orEmpty()
                val prod = Product(
                    name = pName,
                    sku = intent.productSku?.trim().orEmpty(),
                    unit = intent.productUnit?.ifBlank { null } ?: "حبة",
                    costPrice = costP,
                    sellingPrice = sellPrice,
                    quantity = intent.initialQuantity,
                    minAlertQuantity = intent.minAlertQuantity ?: 5.0,
                    category = intent.category.ifBlank { "عام" },
                    note = preservedNote,
                    timestamp = effectiveTimestamp
                )
                repository.addProduct(prod, wh.id, timestamp = effectiveTimestamp)
                val skuBadge = if (prod.sku.isNotBlank()) " • كود: ${prod.sku}" else ""
                val noteBadge = if (preservedNote.isNotBlank()) "\n📝 ملاحظات: $preservedNote" else ""
                AssistantResult(
                    reply = "✅ تم إضافة الصنف الجديد **$pName** (${prod.unit}$skuBadge) بسعر بيع ${fmt.format(sellPrice)} $defaultCurrencySymbol وكمية ${fmt.format(intent.initialQuantity)} في **${wh.name}**$dateBadge.$noteBadge",
                    isSuccess = true,
                    learnedMemory = savedMemoryFact,
                    actionType = "MANAGE_ENTITY"
                )
            }
            "UPDATE_PRODUCT" -> {
                val pName = intent.productItems.firstOrNull()?.productName?.trim()?.ifBlank { null }
                    ?: intent.partyName?.trim()?.ifBlank { null }
                    ?: intent.newName?.trim().orEmpty()
                val matched = findBestProduct(pName, existingProducts)
                    ?: return AssistantResult(
                        reply = "⚠️ لم أجد صنفاً باسم '$pName' لتعديل بياناته.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                val mergedNote = BatchSchemaMapper.mergeNotes(matched.note, intent.extraNotes) ?: matched.note
                val updatedProd = matched.copy(
                    name = intent.newName?.trim()?.ifBlank { null }?.takeUnless { AccountingTaxonomy.normalizedEquals(it, matched.name) } ?: matched.name,
                    sku = intent.productSku?.trim()?.ifBlank { null } ?: matched.sku,
                    sellingPrice = intent.sellingPrice?.takeIf { it > 0 } ?: matched.sellingPrice,
                    costPrice = intent.costPrice?.takeIf { it > 0 } ?: matched.costPrice,
                    unit = intent.productUnit?.ifBlank { null } ?: matched.unit,
                    minAlertQuantity = intent.minAlertQuantity ?: matched.minAlertQuantity,
                    category = intent.category.ifBlank { matched.category },
                    note = mergedNote
                )
                repository.updateProduct(updatedProd)
                AssistantResult(
                    reply = "✅ تم تحديث الصنف **${updatedProd.name}** (سعر البيع: ${fmt.format(updatedProd.sellingPrice)} $defaultCurrencySymbol | التكلفة: ${fmt.format(updatedProd.costPrice)} $defaultCurrencySymbol).",
                    isSuccess = true,
                    learnedMemory = savedMemoryFact,
                    actionType = "MANAGE_ENTITY"
                )
            }
            "UPDATE_WAREHOUSE" -> {
                val whName = intent.warehouseName?.trim().orEmpty()
                val matched = findBestWarehouse(whName, existingWarehouses)
                    ?: return AssistantResult(
                        reply = "⚠️ لم أجد مخزناً باسم '$whName' لتعديل بياناته.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                val mergedNote = BatchSchemaMapper.mergeNotes(matched.note, intent.extraNotes) ?: matched.note
                val updatedWh = matched.copy(
                    name = intent.newName?.trim()?.ifBlank { null } ?: matched.name,
                    location = intent.warehouseLocation?.trim()?.ifBlank { null } ?: matched.location,
                    managerName = intent.warehouseManager?.trim()?.ifBlank { null } ?: matched.managerName,
                    note = mergedNote
                )
                repository.updateWarehouse(updatedWh)
                AssistantResult(
                    reply = "✅ تم تحديث اسم/بيانات المخزن إلى **${updatedWh.name}**.",
                    isSuccess = true,
                    learnedMemory = savedMemoryFact,
                    actionType = "MANAGE_ENTITY"
                )
            }
            "DELETE_PRODUCT" -> {
                val pName = intent.newName?.trim() ?: intent.productItems.firstOrNull()?.productName ?: ""
                val matched = findBestProduct(pName, existingProducts)
                if (matched != null) {
                    repository.deleteProduct(matched)
                    AssistantResult(
                        reply = "🗑️ تم حذف الصنف **${matched.name}** من المخزون بنجاح.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                } else {
                    AssistantResult(
                        reply = "⚠️ لم أجد صنفاً باسم '$pName' لحذفه.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
            }
            else -> null
        }
    }

    fun findBestProduct(query: String, products: List<Product>): Product? {
        val clean = query.trim()
        if (clean.isBlank()) return null
        products.firstOrNull {
            AccountingTaxonomy.normalizedEquals(it.name, clean, relaxAlPrefix = true) ||
                it.sku.equals(clean, ignoreCase = true)
        }?.let { return it }
        return AccountingTaxonomy.findBestEntityMatch(clean, products) { it.name }
    }

    fun findBestWarehouse(query: String, warehouses: List<Warehouse>): Warehouse? {
        val clean = query.trim()
        if (clean.isBlank()) return null
        return AccountingTaxonomy.findBestEntityMatch(
            query = clean,
            candidates = warehouses,
            allowContainerPrefixStrip = true
        ) { it.name }
    }
}
