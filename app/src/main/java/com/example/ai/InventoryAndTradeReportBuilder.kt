package com.example.ai

import com.example.data.model.InventoryMovement
import com.example.data.model.InventoryMovementType
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentStatus
import com.example.data.model.Product
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import com.example.localization.displayTitle
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object InventoryAndTradeReportBuilder {

    private const val MAX_STORED_TABLE_ROWS = 500
    private val fmtThreadLocal = ThreadLocal.withInitial { DecimalFormat("#,##0.##") }
    private val dateTimeFmtThreadLocal = ThreadLocal.withInitial { SimpleDateFormat("yy/MM/dd HH:mm", Locale.ENGLISH) }
    private val fmt: DecimalFormat get() = fmtThreadLocal.get()!!
    private val dateTimeFmt: SimpleDateFormat get() = dateTimeFmtThreadLocal.get()!!

    private data class ProductPartyTradeLine(
        val timestamp: Long,
        val productId: Long,
        val productName: String,
        val unit: String,
        val partyId: Long?,
        val partyName: String,
        val partyRole: PartyType,
        val movementLabel: String,
        val isInboundFromSupplier: Boolean,
        val isReturn: Boolean,
        val quantity: Double,
        val unitPrice: Double,
        val totalValue: Double,
        val warehouseName: String,
        val warehouseId: Long?,
        val transactionId: Long?
    )

    suspend fun buildInventoryMovementsReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        products: List<Product>,
        warehouses: List<Warehouse>,
        currencySymbol: String,
        isEnglish: Boolean = false
    ): ChatReportExecutionResult {
        val allMovements = repository.getAllMovementsList()
        val prodMap = products.associateBy { it.id }
        val partyMap = parties.associateBy { it.id }
        val whMap = warehouses.associateBy { it.id }

        val matchedWh = resolveWarehouseFilter(intent, rawInput, warehouses)
        val matchedProd = resolveProductFilter(intent, rawInput, products)
        val matchedParty = resolvePartyFilter(intent, rawInput, parties)

        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()
        val transfersOnly = lower.contains("تحويل") || lower.contains("نقل") || lower.contains("transfer")
        val adjustmentsOnly = lower.contains("تسوية") || lower.contains("فائض") || lower.contains("عجز") || lower.contains("تلف") || lower.contains("adjust")
        val returnsOnly = lower.contains("مرتجع") || lower.contains("return")
        val inboundOnly = !transfersOnly && (lower.contains("الوارد") || lower.contains("توريد") || lower.contains("إدخال") || lower.contains("ادخال") || lower.contains("inbound"))
        val outboundOnly = !transfersOnly && (lower.contains("الصادر") || lower.contains("منصرف") || lower.contains("صرف مخزني") || lower.contains("outbound"))

        val filtered = allMovements.filter { mv ->
            val inDate = (dateRange.startMillis == null || mv.timestamp >= dateRange.startMillis) &&
                (dateRange.endMillis == null || mv.timestamp <= dateRange.endMillis)
            val inWh = matchedWh == null || mv.warehouseId == matchedWh.id || mv.targetWarehouseId == matchedWh.id
            val inProd = matchedProd == null || mv.productId == matchedProd.id
            val inParty = matchedParty == null || mv.partyId == matchedParty.id
            val inType = when {
                transfersOnly -> mv.type == InventoryMovementType.TRANSFER_IN || mv.type == InventoryMovementType.TRANSFER_OUT
                adjustmentsOnly -> mv.type == InventoryMovementType.ADJUSTMENT_ADD || mv.type == InventoryMovementType.ADJUSTMENT_SUBTRACT
                returnsOnly -> mv.type == InventoryMovementType.RETURN_CUSTOMER || mv.type == InventoryMovementType.RETURN_SUPPLIER
                inboundOnly -> mv.type.isPositive
                outboundOnly -> !mv.type.isPositive
                else -> true
            }
            inDate && inWh && inProd && inParty && inType
        }.sortedByDescending { it.timestamp }

        val qtyIn = filtered.filter { it.type.isPositive }.sumOf { it.quantity }
        val qtyOut = filtered.filter { !it.type.isPositive }.sumOf { it.quantity }
        val netQty = qtyIn - qtyOut
        val valIn = filtered.filter { it.type.isPositive }.sumOf { it.totalPrice }
        val valOut = filtered.filter { !it.type.isPositive }.sumOf { it.totalPrice }
        val transfersCount = filtered.count { it.type == InventoryMovementType.TRANSFER_IN || it.type == InventoryMovementType.TRANSFER_OUT }

        val typeTotalsVolume = filtered.sumOf { it.quantity }.coerceAtLeast(1.0)
        val breakdown = filtered.groupBy { it.type }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.quantity } }
            .map { (mType, list) ->
                val qSum = list.sumOf { it.quantity }
                val vSum = list.sumOf { it.totalPrice }
                val unitLbl = if (isEnglish) "units" else "وحدة"
                ChatReportBreakdownItem(
                    label = mType.displayTitle(isEnglish),
                    amountFormatted = "${fmt.format(qSum)} $unitLbl (${fmt.format(vSum)} $currencySymbol)",
                    amountValue = qSum,
                    count = list.size,
                    sharePercent = (qSum / typeTotalsVolume) * 100.0,
                    isWarning = !mType.isPositive
                )
            }

        val visualSeries = filtered.groupBy { it.productName }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.quantity } }
            .take(8)
            .map { (prodName, list) ->
                ChatReportVisualSeriesPoint(
                    label = prodName,
                    primaryValue = list.filter { it.type.isPositive }.sumOf { it.quantity },
                    secondaryValue = list.filter { !it.type.isPositive }.sumOf { it.quantity },
                    category = if (isEnglish) "Stock Movements" else "حركة المخزون"
                )
            }

        val defaultWhFallback = if (isEnglish) "Main Warehouse" else "المخزن الرئيسي"
        val rows = filtered.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, mv ->
            val unit = prodMap[mv.productId]?.unit ?: if (isEnglish) "pcs" else "حبة"
            val whPath = when (mv.type) {
                InventoryMovementType.TRANSFER_OUT ->
                    "${mv.warehouseName.ifBlank { whMap[mv.warehouseId]?.name ?: "-" }} -> ${mv.targetWarehouseName ?: "-"}"
                InventoryMovementType.TRANSFER_IN ->
                    "${mv.targetWarehouseName ?: "-"} -> ${mv.warehouseName.ifBlank { whMap[mv.warehouseId]?.name ?: "-" }}"
                else -> mv.warehouseName.ifBlank { whMap[mv.warehouseId]?.name ?: defaultWhFallback }
            }
            val partyOrNote = mv.partyName
                ?: mv.partyId?.let { partyMap[it]?.name }
                ?: mv.note.ifBlank { "-" }
            val qtyPrefix = if (mv.type.isPositive) "+" else "-"
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    dateTimeFmt.format(Date(mv.timestamp)),
                    mv.productName,
                    mv.type.displayTitle(isEnglish),
                    "$qtyPrefix${fmt.format(mv.quantity)}",
                    unit,
                    "${fmt.format(mv.unitPrice)} $currencySymbol",
                    "${fmt.format(mv.totalPrice)} $currencySymbol",
                    whPath,
                    partyOrNote
                ),
                transactionId = mv.transactionId,
                tone = when {
                    mv.type == InventoryMovementType.TRANSFER_IN || mv.type == InventoryMovementType.TRANSFER_OUT -> ReportMetricTone.INFO
                    mv.type.isPositive -> ReportMetricTone.INCOME
                    else -> ReportMetricTone.EXPENSE
                }
            )
        }

        val highlights = mutableListOf<String>()
        if (matchedProd != null) {
            val allStocks = if (matchedWh != null) repository.getAllWarehouseStocksList() else emptyList()
            val currentOnHand = if (matchedWh != null) {
                allStocks.firstOrNull { it.warehouseId == matchedWh.id && it.productId == matchedProd.id }?.quantity ?: 0.0
            } else {
                matchedProd.quantity
            }
            if (dateRange.startMillis != null) {
                val netAfterStart = allMovements.filter { mv ->
                    mv.productId == matchedProd.id &&
                        mv.timestamp >= dateRange.startMillis &&
                        (matchedWh == null || mv.warehouseId == matchedWh.id)
                }.sumOf { mv ->
                    if (mv.type.isPositive) mv.quantity else -mv.quantity
                }
                val openingQty = currentOnHand - netAfterStart
                val closingQty = openingQty + netQty
                highlights.add(
                    if (isEnglish) "Stock Card [${matchedProd.name}]: Opening ${fmt.format(openingQty)} → In +${fmt.format(qtyIn)} / Out -${fmt.format(qtyOut)} → Closing ${fmt.format(closingQty)} ${matchedProd.unit}"
                    else "بطاقة الصنف [${matchedProd.name}]: رصيد أول الفترة ${fmt.format(openingQty)} ← وارد +${fmt.format(qtyIn)} / صادر -${fmt.format(qtyOut)} ← رصيد نهاية الفترة ${fmt.format(closingQty)} ${matchedProd.unit}"
                )
            }
            highlights.add(
                if (isEnglish) "Current on-hand balance for [${matchedProd.name}]: ${fmt.format(currentOnHand)} ${matchedProd.unit}"
                else "الرصيد الفعلي المتبقي حالياً من [${matchedProd.name}]: ${fmt.format(currentOnHand)} ${matchedProd.unit}"
            )
        }
        val topMoved = filtered.groupBy { it.productName }.maxByOrNull { e -> e.value.sumOf { it.quantity } }
        if (topMoved != null) {
            val totQ = topMoved.value.sumOf { it.quantity }
            highlights.add(
                if (isEnglish) "Most moved item: ${topMoved.key} (${fmt.format(totQ)} units across ${topMoved.value.size} movements)"
                else "أكثر الأصناف حركة: ${topMoved.key} بإجمالي ${fmt.format(totQ)} وحدة (${topMoved.value.size} حركة)"
            )
        }
        if (transfersCount > 0) {
            highlights.add(
                if (isEnglish) "Inter-warehouse transfers recorded: $transfersCount entries"
                else "التحويلات المخزنية المسجلة بين المستودعات: $transfersCount قيد حركة"
            )
        }
        if (filtered.isEmpty()) {
            highlights.add(
                if (isEnglish) "ℹ️ No stock movements match the selected range or filters."
                else "ℹ️ لا توجد حركات مخزنية مطابقة للنطاق أو الفلاتر المحددة حالياً."
            )
        }

        val title = buildString {
            append(if (isEnglish) "Inventory Movements Report" else "تقرير حركة المخزون")
            matchedProd?.let { append(if (isEnglish) " — [${it.name}]" else " — صنف [${it.name}]") }
            matchedWh?.let { append(" — [${it.name}]") }
            matchedParty?.let { append(" — [${it.name}]") }
        }
        val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
        val columns = if (isEnglish) {
            listOf("#", "Date", "Product", "Movement Type", "Qty", "Unit", "Price", "Value", "Warehouse / Path", "Party / Note")
        } else {
            listOf("#", "التاريخ", "الصنف", "نوع الحركة", "الكمية", "الوحدة", "السعر", "القيمة", "المخزن / المسار", "الطرف / البيان")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${filtered.size} moves",
                "${filtered.map { it.productId }.distinct().size} items",
                "Net Qty",
                "${if (netQty >= 0) "+" else ""}${fmt.format(netQty)}",
                "units",
                "-",
                "${fmt.format(valIn + valOut)} $currencySymbol",
                matchedWh?.name ?: "${warehouses.size} warehouses",
                "In: +${fmt.format(qtyIn)} | Out: -${fmt.format(qtyOut)}"
            )
        } else {
            listOf(
                "الإجمالي",
                "${filtered.size} حركة",
                "${filtered.map { it.productId }.distinct().size} صنف",
                "صافي الكمية",
                "${if (netQty >= 0) "+" else ""}${fmt.format(netQty)}",
                "وحدة",
                "-",
                "${fmt.format(valIn + valOut)} $currencySymbol",
                matchedWh?.name ?: "${warehouses.size} مخزن",
                "وارد: +${fmt.format(qtyIn)} | صادر: -${fmt.format(qtyOut)}"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.INVENTORY_MOVEMENTS,
            title = title,
            subtitle = if (isEnglish) {
                "${filtered.size} movements • ${filtered.map { it.productId }.distinct().size} active items"
            } else {
                "${filtered.size} حركة مخزنية • ${filtered.map { it.productId }.distinct().size} صنف نشط"
            },
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Total Stock In", "+${fmt.format(qtyIn)} units", "${fmt.format(valIn)} $currencySymbol", ReportMetricTone.INCOME),
                    ChatReportKpi("Total Stock Out", "-${fmt.format(qtyOut)} units", "${fmt.format(valOut)} $currencySymbol", ReportMetricTone.EXPENSE),
                    ChatReportKpi("Net Stock Change", "${if (netQty >= 0) "+" else ""}${fmt.format(netQty)} units", "${filtered.size} ops", if (netQty >= 0) ReportMetricTone.PRIMARY else ReportMetricTone.WARNING),
                    ChatReportKpi("Warehouse Transfers", "$transfersCount", "Across ${warehouses.size} warehouses", ReportMetricTone.INFO)
                )
            } else {
                listOf(
                    ChatReportKpi("إجمالي الوارد للمخازن", "+${fmt.format(qtyIn)} وحدة", "${fmt.format(valIn)} $currencySymbol", ReportMetricTone.INCOME),
                    ChatReportKpi("إجمالي الصادر والمنصرف", "-${fmt.format(qtyOut)} وحدة", "${fmt.format(valOut)} $currencySymbol", ReportMetricTone.EXPENSE),
                    ChatReportKpi("صافي التغير المخزني", "${if (netQty >= 0) "+" else ""}${fmt.format(netQty)} وحدة", "${filtered.size} عملية", if (netQty >= 0) ReportMetricTone.PRIMARY else ReportMetricTone.WARNING),
                    ChatReportKpi("التحويلات بين المخازن", "$transfersCount", "في ${warehouses.size} مخازن", ReportMetricTone.INFO)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Stock Movements by Type" else "توزيع الحركات المخزنية حسب النوع",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = filtered.size,
            partyId = matchedParty?.id,
            partyName = matchedParty?.name,
            warehouseName = matchedWh?.name,
            productName = matchedProd?.name,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = qtyIn,
            totalOut = qtyOut,
            netBalance = netQty,
            visualSeriesTitle = if (isEnglish) "Item Movements (In vs Out)" else "حركة الأصناف (الوارد مقابل الصادر)",
            visualPrimaryLabel = if (isEnglish) "Stock In (+)" else "الوارد (+)",
            visualSecondaryLabel = if (isEnglish) "Stock Out (-)" else "الصادر (-)",
            visualUnitLabel = if (isEnglish) "units" else "وحدة",
            visualSeries = visualSeries
        )

        val reply = buildString {
            append("📦 **$title ($dateLabel):**\n")
            if (isEnglish) {
                append("🟢 Total Stock In: **+${fmt.format(qtyIn)} units** (${fmt.format(valIn)} $currencySymbol)\n")
                append("🔴 Total Stock Out: **-${fmt.format(qtyOut)} units** (${fmt.format(valOut)} $currencySymbol)\n")
                append("⚖️ Net Movement: **${if (netQty >= 0) "+" else ""}${fmt.format(netQty)} units** (${filtered.size} moves)\n")
            } else {
                append("🟢 إجمالي الوارد: **+${fmt.format(qtyIn)} وحدة** (${fmt.format(valIn)} $currencySymbol)\n")
                append("🔴 إجمالي الصادر: **-${fmt.format(qtyOut)} وحدة** (${fmt.format(valOut)} $currencySymbol)\n")
                append("⚖️ صافي الحركة: **${if (netQty >= 0) "+" else ""}${fmt.format(netQty)} وحدة** (${filtered.size} حركة)\n")
            }
            if (highlights.isNotEmpty()) append("\n📌 ${highlights.joinToString("\n📌 ")}")
        }

        return ChatReportExecutionResult(
            payload = payload,
            replyText = reply,
            isSuccess = true,
            resolvedPartyName = matchedParty?.name
        )
    }

    suspend fun buildProductPartyMovementsReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        products: List<Product>,
        warehouses: List<Warehouse>,
        currencySymbol: String,
        isEnglish: Boolean = false
    ): ChatReportExecutionResult {
        val allMovements = repository.getAllMovementsList()
        val allInvoices = repository.getAllInvoicesList()
        val allLines = repository.getAllInvoiceLinesList()

        val prodMap = products.associateBy { it.id }
        val partyMap = parties.associateBy { it.id }
        val whMap = warehouses.associateBy { it.id }

        val matchedProd = resolveProductFilter(intent, rawInput, products)
        val matchedParty = resolvePartyFilter(intent, rawInput, parties)
        val matchedWh = resolveWarehouseFilter(intent, rawInput, warehouses)

        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()
        val hasCustomerKw = lower.contains("عملاء") || lower.contains("عميل") || lower.contains("customer")
        val hasSupplierKw = lower.contains("موردين") || lower.contains("مورد") || lower.contains("supplier")
        val partyTypeFilter = intent.filterPartyTypeOnly ?: when {
            matchedParty != null -> matchedParty.type
            hasCustomerKw && !hasSupplierKw -> PartyType.CUSTOMER
            hasSupplierKw && !hasCustomerKw -> PartyType.SUPPLIER
            else -> null
        }

        val tradeLines = buildUnifiedTradeLines(allMovements, allInvoices, allLines, prodMap, partyMap, whMap, isEnglish)
        val filtered = tradeLines.filter { line ->
            val inDate = (dateRange.startMillis == null || line.timestamp >= dateRange.startMillis) &&
                (dateRange.endMillis == null || line.timestamp <= dateRange.endMillis)
            val inProd = matchedProd == null || line.productId == matchedProd.id
            val inParty = matchedParty == null || line.partyId == matchedParty.id
            val inRole = partyTypeFilter == null || line.partyRole == partyTypeFilter
            val inWh = matchedWh == null || line.warehouseId == matchedWh.id || line.warehouseName.equals(matchedWh.name, ignoreCase = true)
            inDate && inProd && inParty && inRole && inWh
        }.sortedByDescending { it.timestamp }

        val customerQty = filtered.filter { !it.isInboundFromSupplier && !it.isReturn }.sumOf { it.quantity }
        val customerVal = filtered.filter { !it.isInboundFromSupplier && !it.isReturn }.sumOf { it.totalValue }
        val supplierQty = filtered.filter { it.isInboundFromSupplier && !it.isReturn }.sumOf { it.quantity }
        val supplierVal = filtered.filter { it.isInboundFromSupplier && !it.isReturn }.sumOf { it.totalValue }
        val returnsVal = filtered.filter { it.isReturn }.sumOf { it.totalValue }

        val distinctPartiesCount = filtered.map { it.partyName }.distinct().size
        val distinctProductsCount = filtered.map { it.productId }.distinct().size

        val totalVolume = filtered.sumOf { it.totalValue }.coerceAtLeast(1.0)
        val unitWord = if (isEnglish) "units" else "وحدة"
        val breakdown = filtered.groupBy { Triple(it.productName, it.partyName, it.partyRole) }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.totalValue } }
            .take(8)
            .map { (key, list) ->
                val vSum = list.sumOf { it.totalValue }
                val qSum = list.sumOf { it.quantity }
                val roleLabel = key.third.displayTitle(isEnglish)
                ChatReportBreakdownItem(
                    label = "${key.first} ↔ ${key.second} ($roleLabel • ${fmt.format(qSum)} $unitWord)",
                    amountFormatted = "${fmt.format(vSum)} $currencySymbol",
                    amountValue = vSum,
                    count = list.size,
                    sharePercent = (vSum / totalVolume) * 100.0,
                    isWarning = key.third == PartyType.SUPPLIER
                )
            }

        val visualSeries = if (matchedProd != null) {
            filtered.groupBy { it.partyName }
                .entries
                .sortedByDescending { e -> e.value.sumOf { it.totalValue } }
                .take(8)
                .map { (pName, list) ->
                    ChatReportVisualSeriesPoint(
                        label = pName,
                        primaryValue = list.filter { !it.isInboundFromSupplier && !it.isReturn }.sumOf { it.totalValue },
                        secondaryValue = list.filter { it.isInboundFromSupplier && !it.isReturn }.sumOf { it.totalValue },
                        category = if (isEnglish) "Party Trade" else "تعامل الأطراف"
                    )
                }
        } else {
            filtered.groupBy { it.productName }
                .entries
                .sortedByDescending { e -> e.value.sumOf { it.totalValue } }
                .take(8)
                .map { (prodName, list) ->
                    ChatReportVisualSeriesPoint(
                        label = prodName,
                        primaryValue = list.filter { !it.isInboundFromSupplier && !it.isReturn }.sumOf { it.totalValue },
                        secondaryValue = list.filter { it.isInboundFromSupplier && !it.isReturn }.sumOf { it.totalValue },
                        category = if (isEnglish) "Product Trade" else "حركة الأصناف"
                    )
                }
        }

        val rows = filtered.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, line ->
            val roleStr = line.partyRole.displayTitle(isEnglish)
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    dateTimeFmt.format(Date(line.timestamp)),
                    line.productName,
                    line.partyName,
                    roleStr,
                    line.movementLabel,
                    fmt.format(line.quantity),
                    line.unit,
                    "${fmt.format(line.unitPrice)} $currencySymbol",
                    "${fmt.format(line.totalValue)} $currencySymbol",
                    line.warehouseName
                ),
                transactionId = line.transactionId,
                tone = when {
                    line.isReturn -> ReportMetricTone.WARNING
                    !line.isInboundFromSupplier -> ReportMetricTone.INCOME
                    else -> ReportMetricTone.INFO
                }
            )
        }

        val highlights = mutableListOf<String>()
        val topCustomer = filtered.filter { it.partyRole == PartyType.CUSTOMER && !it.isReturn }
            .groupBy { it.partyName }
            .maxByOrNull { e -> e.value.sumOf { it.totalValue } }
        if (topCustomer != null) {
            val q = topCustomer.value.sumOf { it.quantity }
            val v = topCustomer.value.sumOf { it.totalValue }
            highlights.add(
                if (isEnglish) "Top purchasing customer: ${topCustomer.key} (${fmt.format(q)} units, ${fmt.format(v)} $currencySymbol)"
                else "أكثر عميل شراءً: ${topCustomer.key} (${fmt.format(q)} وحدة بقيمة ${fmt.format(v)} $currencySymbol)"
            )
        }
        val topSupplier = filtered.filter { it.partyRole == PartyType.SUPPLIER && !it.isReturn }
            .groupBy { it.partyName }
            .maxByOrNull { e -> e.value.sumOf { it.totalValue } }
        if (topSupplier != null) {
            val q = topSupplier.value.sumOf { it.quantity }
            val v = topSupplier.value.sumOf { it.totalValue }
            highlights.add(
                if (isEnglish) "Top supplying vendor: ${topSupplier.key} (${fmt.format(q)} units, ${fmt.format(v)} $currencySymbol)"
                else "أكبر مورد توريداً: ${topSupplier.key} (${fmt.format(q)} وحدة بقيمة ${fmt.format(v)} $currencySymbol)"
            )
        }
        if (returnsVal > 0.001) {
            highlights.add(
                if (isEnglish) "⚠️ Returns value within period: ${fmt.format(returnsVal)} $currencySymbol"
                else "⚠️ قيمة المرتجعات المسجلة ضمن النطاق: ${fmt.format(returnsVal)} $currencySymbol"
            )
        }
        if (filtered.isEmpty()) {
            highlights.add(
                if (isEnglish) "ℹ️ No product trade records found with customers or suppliers for the active filters."
                else "ℹ️ لا توجد حركات أصناف مسجلة مع العملاء أو الموردين ضمن الفلاتر الحالية."
            )
        }

        val title = buildString {
            append(if (isEnglish) "Product Trade by Party" else "تقرير حركة الأصناف")
            when {
                matchedProd != null && matchedParty != null ->
                    append(if (isEnglish) ": [${matchedProd.name}] with [${matchedParty.name}]" else ": [${matchedProd.name}] مع [${matchedParty.name}]")
                matchedProd != null ->
                    append(if (isEnglish) ": [${matchedProd.name}] with Customers & Suppliers" else ": [${matchedProd.name}] مع العملاء والموردين")
                matchedParty != null ->
                    append(if (isEnglish) " with ${matchedParty.type.displayTitle(true)} [${matchedParty.name}]" else " مع ${if (matchedParty.type == PartyType.CUSTOMER) "العميل" else "المورد"} [${matchedParty.name}]")
                partyTypeFilter == PartyType.CUSTOMER -> append(if (isEnglish) " with Customers" else " مع العملاء")
                partyTypeFilter == PartyType.SUPPLIER -> append(if (isEnglish) " with Suppliers" else " مع الموردين")
                else -> append(if (isEnglish) " (Customers & Suppliers)" else " مع الموردين والعملاء")
            }
        }
        val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
        val columns = if (isEnglish) {
            listOf("#", "Date", "Product", "Party", "Role", "Movement", "Qty", "Unit", "Price", "Total", "Warehouse")
        } else {
            listOf("#", "التاريخ", "الصنف", "الطرف", "الفئة", "الحركة", "الكمية", "الوحدة", "السعر", "الإجمالي", "المخزن")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${filtered.size} rows",
                "$distinctProductsCount items",
                "$distinctPartiesCount parties",
                "-",
                "Net Trade",
                "${fmt.format(customerQty + supplierQty)} units",
                "-",
                "-",
                "${fmt.format(customerVal + supplierVal)} $currencySymbol",
                matchedWh?.name ?: "All Warehouses"
            )
        } else {
            listOf(
                "الإجمالي",
                "${filtered.size} سجل",
                "$distinctProductsCount صنف",
                "$distinctPartiesCount طرف",
                "-",
                "صافي التداول",
                "${fmt.format(customerQty + supplierQty)} وحدة",
                "-",
                "-",
                "${fmt.format(customerVal + supplierVal)} $currencySymbol",
                matchedWh?.name ?: "كل المخازن"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.PRODUCT_PARTY_MOVEMENTS,
            title = title,
            subtitle = if (isEnglish) {
                "${filtered.size} lines • $distinctProductsCount items • $distinctPartiesCount parties"
            } else {
                "${filtered.size} بند حركة • $distinctProductsCount صنف • $distinctPartiesCount طرف"
            },
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Customer Sales", "${fmt.format(customerVal)} $currencySymbol", "${fmt.format(customerQty)} units", ReportMetricTone.INCOME),
                    ChatReportKpi("Supplier Purchases", "${fmt.format(supplierVal)} $currencySymbol", "${fmt.format(supplierQty)} units", ReportMetricTone.INFO),
                    ChatReportKpi("Net Trade Spread", "${fmt.format(customerVal - supplierVal)} $currencySymbol", "Sales - Purchases", if (customerVal >= supplierVal) ReportMetricTone.PRIMARY else ReportMetricTone.WARNING),
                    ChatReportKpi("Coverage", "$distinctProductsCount items", "$distinctPartiesCount parties", ReportMetricTone.PRIMARY)
                )
            } else {
                listOf(
                    ChatReportKpi("مسحوبات/مبيعات العملاء", "${fmt.format(customerVal)} $currencySymbol", "${fmt.format(customerQty)} وحدة", ReportMetricTone.INCOME),
                    ChatReportKpi("توريدات/مشتريات الموردين", "${fmt.format(supplierVal)} $currencySymbol", "${fmt.format(supplierQty)} وحدة", ReportMetricTone.INFO),
                    ChatReportKpi("صافي الفرق التجاري", "${fmt.format(customerVal - supplierVal)} $currencySymbol", "مبيعات - مشتريات", if (customerVal >= supplierVal) ReportMetricTone.PRIMARY else ReportMetricTone.WARNING),
                    ChatReportKpi("نطاق التغطية", "$distinctProductsCount صنف", "$distinctPartiesCount عميل/مورد", ReportMetricTone.PRIMARY)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Top Product Trade Pairs" else "أكبر تداولات الأصناف مع الأطراف",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = filtered.size,
            partyId = matchedParty?.id,
            partyName = matchedParty?.name,
            warehouseName = matchedWh?.name,
            productName = matchedProd?.name,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = customerVal,
            totalOut = supplierVal,
            netBalance = customerVal - supplierVal,
            visualSeriesTitle = if (isEnglish) {
                if (matchedProd != null) "[${matchedProd.name}] by Party" else "Sales vs Purchases by Product"
            } else {
                if (matchedProd != null) "تداول [${matchedProd.name}] حسب العميل والمورد" else "مبيعات العملاء مقابل مشتريات الموردين حسب الصنف"
            },
            visualPrimaryLabel = if (isEnglish) "Customer Sales" else "مبيعات للعملاء",
            visualSecondaryLabel = if (isEnglish) "Supplier Purchases" else "مشتريات من الموردين",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries
        )

        val reply = buildString {
            append("🔄 **$title ($dateLabel):**\n")
            if (isEnglish) {
                append("🟢 Customer Sales: **${fmt.format(customerQty)} units** (${fmt.format(customerVal)} $currencySymbol)\n")
                append("🔵 Supplier Purchases: **${fmt.format(supplierQty)} units** (${fmt.format(supplierVal)} $currencySymbol)\n")
            } else {
                append("🟢 مسحوبات العملاء: **${fmt.format(customerQty)} وحدة** بقيمة **${fmt.format(customerVal)} $currencySymbol**\n")
                append("🔵 توريدات الموردين: **${fmt.format(supplierQty)} وحدة** بقيمة **${fmt.format(supplierVal)} $currencySymbol**\n")
            }
            if (highlights.isNotEmpty()) append("\n📌 ${highlights.joinToString("\n📌 ")}")
        }

        return ChatReportExecutionResult(
            payload = payload,
            replyText = reply,
            isSuccess = true,
            resolvedPartyName = matchedParty?.name
        )
    }

    suspend fun buildDetailedSalesPurchasesReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        products: List<Product>,
        warehouses: List<Warehouse>,
        currencySymbol: String,
        isEnglish: Boolean = false
    ): ChatReportExecutionResult {
        val allInvoices = repository.getAllInvoicesList()
        val allLines = repository.getAllInvoiceLinesList()
        val linesByInv = allLines.groupBy { it.invoiceId }

        val matchedParty = resolvePartyFilter(intent, rawInput, parties)
        val matchedWh = resolveWarehouseFilter(intent, rawInput, warehouses)
        val matchedProd = resolveProductFilter(intent, rawInput, products)

        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()
        val detectedDir = intent.tradeDirectionFilter?.uppercase()?.takeIf { it == "SALE" || it == "PURCHASE" }
        val hasSalesKw = detectedDir == "SALE" || lower.contains("مبيعات") || lower.contains("بيع") || lower.contains("sales") || lower.contains("sale")
        val hasPurchasesKw = detectedDir == "PURCHASE" || lower.contains("مشتريات") || lower.contains("شراء") || lower.contains("توريد") || lower.contains("purchase")
        val wantsSalesOnly = detectedDir == "SALE" || (hasSalesKw && !hasPurchasesKw)
        val wantsPurchasesOnly = detectedDir == "PURCHASE" || (hasPurchasesKw && !hasSalesKw)
        val wantsCreditOnly = lower.contains("آجل") || lower.contains("اجل") || lower.contains("متبقي") ||
            lower.contains("غير مدفوعة") || lower.contains("credit") || lower.contains("unpaid")
        val wantsCashOnly = !wantsCreditOnly && (lower.contains("نقدي") || lower.contains("نقدية") || lower.contains("كاش") || lower.contains("cash"))

        val invoiceFilterRaw = intent.invoiceNumberFilter?.takeIf { it.isNotBlank() }
            ?: AccountingTaxonomy.extractInvoiceNumbers(rawInput)
        val invoiceTokens = invoiceFilterRaw?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()

        val refFilter = intent.referenceFilter?.takeIf { it.isNotBlank() } ?: ReferenceNumberUtils.extractReferenceNumber(rawInput)
        val refOnly = intent.hasReferenceOnly || ReferenceNumberUtils.hasReferenceOnlyKeyword(lower)
        val sortBy = intent.sortBy ?: ReferenceNumberUtils.detectReferenceSortOrder(lower)

        val scopedInvoices = allInvoices.filter { inv ->
            val inDate = (dateRange.startMillis == null || inv.timestamp >= dateRange.startMillis) &&
                (dateRange.endMillis == null || inv.timestamp <= dateRange.endMillis)
            val inParty = matchedParty == null || inv.partyId == matchedParty.id
            val inWh = matchedWh == null || inv.warehouseId == matchedWh.id
            val invLines = linesByInv[inv.id].orEmpty()
            val inProd = matchedProd == null || invLines.any { it.productId == matchedProd.id }
            val inTradeType = when {
                wantsSalesOnly -> inv.type == InvoiceType.SALE || inv.type == InvoiceType.SALE_RETURN
                wantsPurchasesOnly -> inv.type == InvoiceType.PURCHASE || inv.type == InvoiceType.PURCHASE_RETURN
                else -> true
            }
            val inPayment = when {
                wantsCreditOnly -> inv.paymentStatus == PaymentStatus.CREDIT || inv.paymentStatus == PaymentStatus.PARTIAL || inv.remainingAmount > 0.01
                wantsCashOnly -> inv.paymentStatus == PaymentStatus.CASH
                else -> true
            }
            val inRef = (!refOnly || inv.referenceNumber.isNotBlank()) &&
                ReferenceNumberUtils.matchesReferenceFilter(inv.referenceNumber, refFilter)
            val inInvNum = if (invoiceTokens.isEmpty()) true else {
                invoiceTokens.any { token ->
                    inv.invoiceNumber.equals(token, ignoreCase = true) ||
                        inv.invoiceNumber.endsWith("-$token", ignoreCase = true) ||
                        inv.invoiceNumber.contains(token, ignoreCase = true)
                }
            }
            inDate && inParty && inWh && inProd && inTradeType && inPayment && inRef && inInvNum
        }

        val sortedInvoices = when (sortBy?.uppercase()) {
            "REFERENCE_ASC" -> scopedInvoices.sortedWith { a, b ->
                val cmp = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = true)
                if (cmp != 0) cmp else b.timestamp.compareTo(a.timestamp)
            }
            "REFERENCE_DESC" -> scopedInvoices.sortedWith { a, b ->
                val cmp = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = false)
                if (cmp != 0) cmp else b.timestamp.compareTo(a.timestamp)
            }
            "HIGHEST" -> scopedInvoices.sortedByDescending { it.totalAmount }
            "OLDEST" -> scopedInvoices.sortedBy { it.timestamp }
            else -> scopedInvoices.sortedByDescending { it.timestamp }
        }

        val salesInvs = sortedInvoices.filter { it.type == InvoiceType.SALE }
        val purchaseInvs = sortedInvoices.filter { it.type == InvoiceType.PURCHASE }
        val salesTotal = salesInvs.sumOf { it.totalAmount }
        val purchasesTotal = purchaseInvs.sumOf { it.totalAmount }
        val paidTotal = sortedInvoices.sumOf { it.paidAmount }
        val remainingTotal = sortedInvoices.sumOf { it.remainingAmount }
        val discountsTotal = sortedInvoices.sumOf { it.discount }
        val estimatedProfit = salesInvs.sumOf { it.estimatedProfit }

        val scopedInvIds = sortedInvoices.map { it.id }.toSet()
        val invTypeMap = sortedInvoices.associate { it.id to it.type }
        val scopedLines = allLines.filter { it.invoiceId in scopedInvIds }

        val totalTradeVolume = (salesTotal + purchasesTotal).coerceAtLeast(1.0)
        val groupedByProduct = scopedLines.groupBy { it.productName }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.lineTotal } }

        val unitWord = if (isEnglish) "units" else "وحدة"
        val breakdown = groupedByProduct.take(6).map { (prodName, pLines) ->
            val sumVal = pLines.sumOf { it.lineTotal }
            val sumQty = pLines.sumOf { it.quantity }
            ChatReportBreakdownItem(
                label = "$prodName (${fmt.format(sumQty)} $unitWord)",
                amountFormatted = "${fmt.format(sumVal)} $currencySymbol",
                amountValue = sumVal,
                count = pLines.size,
                sharePercent = (sumVal / totalTradeVolume) * 100.0
            )
        }

        val visualSeries = groupedByProduct.take(8).map { (prodName, pLines) ->
            val sVal = pLines.filter { invTypeMap[it.invoiceId] == InvoiceType.SALE }.sumOf { it.lineTotal }
            val pVal = pLines.filter { invTypeMap[it.invoiceId] == InvoiceType.PURCHASE }.sumOf { it.lineTotal }
            ChatReportVisualSeriesPoint(
                label = prodName,
                primaryValue = sVal,
                secondaryValue = pVal,
                category = if (isEnglish) "Invoice Volume" else "حجم الفواتير"
            )
        }

        val rows = sortedInvoices.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, inv ->
            val invLines = linesByInv[inv.id].orEmpty()
            val sep = if (isEnglish) ", " else "، "
            val itemsSummary = invLines.joinToString(sep) { "${fmt.format(it.quantity)} ${it.productName}" }.ifBlank { "-" }
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    inv.invoiceNumber,
                    inv.referenceNumber.ifBlank { "-" },
                    dateTimeFmt.format(Date(inv.timestamp)),
                    inv.type.displayTitle(isEnglish),
                    inv.partyName ?: if (isEnglish) "Cash" else "نقدي",
                    inv.warehouseName,
                    itemsSummary,
                    "${fmt.format(inv.totalAmount)} $currencySymbol",
                    "${fmt.format(inv.paidAmount)} $currencySymbol",
                    "${fmt.format(inv.remainingAmount)} $currencySymbol",
                    inv.paymentStatus.displayTitle(isEnglish)
                ),
                transactionId = inv.transactionId,
                tone = when {
                    inv.remainingAmount > 0.01 -> ReportMetricTone.WARNING
                    inv.type == InvoiceType.SALE -> ReportMetricTone.INCOME
                    else -> ReportMetricTone.INFO
                }
            )
        }

        val refCount = sortedInvoices.count { it.referenceNumber.isNotBlank() }
        val highlights = mutableListOf<String>()
        if (matchedProd != null) {
            val prodLines = scopedLines.filter { it.productId == matchedProd.id }
            val prodSaleQty = prodLines.filter { invTypeMap[it.invoiceId] == InvoiceType.SALE }.sumOf { it.quantity }
            val prodSaleVal = prodLines.filter { invTypeMap[it.invoiceId] == InvoiceType.SALE }.sumOf { it.lineTotal }
            val prodPurchQty = prodLines.filter { invTypeMap[it.invoiceId] == InvoiceType.PURCHASE }.sumOf { it.quantity }
            val prodPurchVal = prodLines.filter { invTypeMap[it.invoiceId] == InvoiceType.PURCHASE }.sumOf { it.lineTotal }
            if (prodSaleQty > 0.0 || wantsSalesOnly) {
                val avgP = if (prodSaleQty > 0.0) prodSaleVal / prodSaleQty else 0.0
                highlights.add(
                    if (isEnglish) "Item Sales [${matchedProd.name}]: ${fmt.format(prodSaleQty)} ${matchedProd.unit} • Value: ${fmt.format(prodSaleVal)} $currencySymbol (Avg ${fmt.format(avgP)})"
                    else "مبيعات الصنف [${matchedProd.name}]: ${fmt.format(prodSaleQty)} ${matchedProd.unit} • القيمة: ${fmt.format(prodSaleVal)} $currencySymbol (متوسط السعر ${fmt.format(avgP)})"
                )
            }
            if (prodPurchQty > 0.0 || wantsPurchasesOnly) {
                val avgC = if (prodPurchQty > 0.0) prodPurchVal / prodPurchQty else 0.0
                highlights.add(
                    if (isEnglish) "Item Purchases [${matchedProd.name}]: ${fmt.format(prodPurchQty)} ${matchedProd.unit} • Cost: ${fmt.format(prodPurchVal)} $currencySymbol (Avg ${fmt.format(avgC)})"
                    else "مشتريات الصنف [${matchedProd.name}]: ${fmt.format(prodPurchQty)} ${matchedProd.unit} • القيمة: ${fmt.format(prodPurchVal)} $currencySymbol (متوسط التكلفة ${fmt.format(avgC)})"
                )
            }
        }
        if (sortedInvoices.size == 1) {
            val singleInv = sortedInvoices.first()
            val sLines = linesByInv[singleInv.id].orEmpty()
            if (sLines.isNotEmpty()) {
                val sep = if (isEnglish) " | " else " | "
                val lineDetails = sLines.joinToString(sep) {
                    "${it.productName} (${fmt.format(it.quantity)} ${it.unit} × ${fmt.format(it.unitPrice)} = ${fmt.format(it.lineTotal)} $currencySymbol)"
                }
                highlights.add(
                    if (isEnglish) "Invoice [${singleInv.invoiceNumber}] Line Items: $lineDetails"
                    else "بنود الفاتورة [${singleInv.invoiceNumber}]: $lineDetails"
                )
            }
        }
        highlights.add(
            if (isEnglish) "Collected/Paid: ${fmt.format(paidTotal)} $currencySymbol | Credit Remaining: ${fmt.format(remainingTotal)} $currencySymbol"
            else "المحصل/المدفوع فعلياً: ${fmt.format(paidTotal)} $currencySymbol | المتبقي الآجل: ${fmt.format(remainingTotal)} $currencySymbol"
        )
        if (refCount > 0 || refFilter != null || refOnly) {
            highlights.add(
                if (isEnglish) "Paper-referenced invoices: $refCount of ${sortedInvoices.size}"
                else "الفواتير الموثقة برقم مرجع ورقي: $refCount من أصل ${sortedInvoices.size}"
            )
        }
        if (discountsTotal > 0.01) {
            highlights.add(
                if (isEnglish) "Total Discounts: ${fmt.format(discountsTotal)} $currencySymbol"
                else "إجمالي الخصومات الممنوحة/المكتسبة: ${fmt.format(discountsTotal)} $currencySymbol"
            )
        }
        if (salesInvs.isNotEmpty()) {
            highlights.add(
                if (isEnglish) "Sales Gross Profit: ${fmt.format(estimatedProfit)} $currencySymbol"
                else "مجمل ربح فواتير المبيعات: ${fmt.format(estimatedProfit)} $currencySymbol"
            )
        }
        if (sortedInvoices.isEmpty()) {
            highlights.add(
                if (isEnglish) "ℹ️ No invoices match the selected filters in this period."
                else "ℹ️ لا توجد فواتير مطابقة للفلاتر المحددة في هذه الفترة."
            )
        }

        val title = when {
            wantsSalesOnly -> if (isEnglish) "Detailed Sales Invoices Report" else "تقرير فواتير المبيعات التفصيلي"
            wantsPurchasesOnly -> if (isEnglish) "Detailed Purchase Invoices Report" else "تقرير فواتير المشتريات التفصيلي"
            else -> if (isEnglish) "Detailed Sales & Purchases Report" else "تقرير المبيعات والمشتريات التفصيلي"
        } + (matchedProd?.let { " — [${it.name}]" } ?: "") +
            (matchedParty?.let { " — [${it.name}]" } ?: "") +
            (matchedWh?.let { " — [${it.name}]" } ?: "") +
            (invoiceFilterRaw?.let { " — [$it]" } ?: "")

        val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
        val columns = if (isEnglish) {
            listOf("#", "Invoice #", "Ref #", "Date", "Type", "Party", "Warehouse", "Items", "Total", "Paid", "Remaining", "Status")
        } else {
            listOf("#", "رقم الفاتورة", "المرجع", "التاريخ", "النوع", "الطرف", "المخزن", "الأصناف", "الإجمالي", "المدفوع", "المتبقي", "الحالة")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${sortedInvoices.size} inv",
                "$refCount ref",
                "-",
                "${salesInvs.size}S / ${purchaseInvs.size}P",
                "-",
                "-",
                "${scopedLines.size} lines",
                "${fmt.format(salesTotal + purchasesTotal)} $currencySymbol",
                "${fmt.format(paidTotal)} $currencySymbol",
                "${fmt.format(remainingTotal)} $currencySymbol",
                "Profit: ${fmt.format(estimatedProfit)}"
            )
        } else {
            listOf(
                "الإجمالي",
                "${sortedInvoices.size} فاتورة",
                "$refCount مرجع",
                "-",
                "${salesInvs.size} بيع / ${purchaseInvs.size} شراء",
                "-",
                "-",
                "${scopedLines.size} بند",
                "${fmt.format(salesTotal + purchasesTotal)} $currencySymbol",
                "${fmt.format(paidTotal)} $currencySymbol",
                "${fmt.format(remainingTotal)} $currencySymbol",
                "ربح: ${fmt.format(estimatedProfit)}"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.SALES_PURCHASES_DETAILED,
            title = title,
            subtitle = if (isEnglish) {
                "${salesInvs.size} sales • ${purchaseInvs.size} purchases • ${scopedLines.size} lines"
            } else {
                "${salesInvs.size} مبيعات • ${purchaseInvs.size} مشتريات • ${scopedLines.size} بند أصناف"
            },
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Total Sales", "${fmt.format(salesTotal)} $currencySymbol", "${salesInvs.size} invoices", ReportMetricTone.INCOME),
                    ChatReportKpi("Total Purchases", "${fmt.format(purchasesTotal)} $currencySymbol", "${purchaseInvs.size} invoices", ReportMetricTone.INFO),
                    ChatReportKpi("Paid & Collected", "${fmt.format(paidTotal)} $currencySymbol", "Remaining: ${fmt.format(remainingTotal)}", if (remainingTotal > 0.01) ReportMetricTone.WARNING else ReportMetricTone.PRIMARY),
                    ChatReportKpi("Sales Gross Profit", "${fmt.format(estimatedProfit)} $currencySymbol", "Discounts: ${fmt.format(discountsTotal)}", ReportMetricTone.PRIMARY)
                )
            } else {
                listOf(
                    ChatReportKpi("إجمالي المبيعات", "${fmt.format(salesTotal)} $currencySymbol", "${salesInvs.size} فاتورة", ReportMetricTone.INCOME),
                    ChatReportKpi("إجمالي المشتريات", "${fmt.format(purchasesTotal)} $currencySymbol", "${purchaseInvs.size} فاتورة", ReportMetricTone.INFO),
                    ChatReportKpi("المدفوع والمحصل", "${fmt.format(paidTotal)} $currencySymbol", "متبقي: ${fmt.format(remainingTotal)}", if (remainingTotal > 0.01) ReportMetricTone.WARNING else ReportMetricTone.PRIMARY),
                    ChatReportKpi("مجمل ربح المبيعات", "${fmt.format(estimatedProfit)} $currencySymbol", "خصومات: ${fmt.format(discountsTotal)}", ReportMetricTone.PRIMARY)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Product Volume in Invoices" else "تداول الأصناف في الفواتير",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = sortedInvoices.size,
            partyId = matchedParty?.id,
            partyName = matchedParty?.name,
            warehouseName = matchedWh?.name,
            productName = matchedProd?.name,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = salesTotal,
            totalOut = purchasesTotal,
            netBalance = salesTotal - purchasesTotal,
            visualSeriesTitle = if (isEnglish) "Sales vs Purchases by Product" else "المبيعات مقابل المشتريات حسب الصنف",
            visualPrimaryLabel = if (isEnglish) "Sales" else "المبيعات",
            visualSecondaryLabel = if (isEnglish) "Purchases" else "المشتريات",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries,
            referenceFilter = refFilter,
            hasReferenceOnly = refOnly,
            sortBy = sortBy,
            invoiceNumberFilter = invoiceFilterRaw
        )

        val reply = buildString {
            append("🛍️ **$title ($dateLabel):**\n")
            if (isEnglish) {
                append("🟢 Total Sales (${salesInvs.size} invoices): **${fmt.format(salesTotal)} $currencySymbol**\n")
                append("🔵 Total Purchases (${purchaseInvs.size} invoices): **${fmt.format(purchasesTotal)} $currencySymbol**\n")
                append("💳 Paid: **${fmt.format(paidTotal)} $currencySymbol** | Credit Remaining: **${fmt.format(remainingTotal)} $currencySymbol**\n")
                if (salesInvs.isNotEmpty()) append("💹 Sales Gross Profit: **${fmt.format(estimatedProfit)} $currencySymbol**")
            } else {
                append("🟢 إجمالي المبيعات (${salesInvs.size} فاتورة): **${fmt.format(salesTotal)} $currencySymbol**\n")
                append("🔵 إجمالي المشتريات (${purchaseInvs.size} فاتورة): **${fmt.format(purchasesTotal)} $currencySymbol**\n")
                append("💳 المدفوع: **${fmt.format(paidTotal)} $currencySymbol** | الآجل المتبقي: **${fmt.format(remainingTotal)} $currencySymbol**\n")
                if (salesInvs.isNotEmpty()) append("💹 مجمل ربح المبيعات: **${fmt.format(estimatedProfit)} $currencySymbol**")
            }
        }

        return ChatReportExecutionResult(
            payload = payload,
            replyText = reply,
            isSuccess = true,
            resolvedPartyName = matchedParty?.name
        )
    }

    suspend fun buildSmartAnalyticsReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        dateRange: ExtractedDateRange,
        repository: AccountingRepository,
        parties: List<Party>,
        boxes: List<com.example.data.model.CashBox>,
        products: List<Product>,
        warehouses: List<Warehouse>,
        currencySymbol: String,
        isEnglish: Boolean = false
    ): ChatReportExecutionResult {
        val allInvoices = repository.getAllInvoicesList()
        val allLines = repository.getAllInvoiceLinesList()
        val allTx = repository.getAllTransactionsList()

        val matchedWh = resolveWarehouseFilter(intent, rawInput, warehouses)
        val matchedParty = resolvePartyFilter(intent, rawInput, parties)
        val matchedProd = resolveProductFilter(intent, rawInput, products)

        val scopedInvoices = allInvoices.filter { inv ->
            (dateRange.startMillis == null || inv.timestamp >= dateRange.startMillis) &&
                (dateRange.endMillis == null || inv.timestamp <= dateRange.endMillis) &&
                (matchedWh == null || inv.warehouseId == matchedWh.id) &&
                (matchedParty == null || inv.partyId == matchedParty.id)
        }
        val scopedInvIds = scopedInvoices.map { it.id }.toSet()
        val invMap = scopedInvoices.associateBy { it.id }
        val scopedLines = allLines.filter { line ->
            line.invoiceId in scopedInvIds && (matchedProd == null || line.productId == matchedProd.id)
        }
        val scopedTx = allTx.filter { tx ->
            (dateRange.startMillis == null || tx.timestamp >= dateRange.startMillis) &&
                (dateRange.endMillis == null || tx.timestamp <= dateRange.endMillis) &&
                (matchedParty == null || tx.partyId == matchedParty.id)
        }

        val salesInvs = scopedInvoices.filter { it.type == InvoiceType.SALE }
        val purchInvs = scopedInvoices.filter { it.type == InvoiceType.PURCHASE }
        val salesTotal = salesInvs.sumOf { it.totalAmount }
        val salesPaid = salesInvs.sumOf { it.paidAmount }
        val purchasesTotal = purchInvs.sumOf { it.totalAmount }
        val grossProfit = salesInvs.sumOf { it.estimatedProfit }
        val expensesTotal = scopedTx.filter { it.type == com.example.data.model.TransactionType.EXPENSE }.sumOf { it.amount }
        val netOperatingProfit = grossProfit - expensesTotal
        val grossMarginPct = if (salesTotal > 0.001) (grossProfit / salesTotal) * 100.0 else 0.0
        val collectionRatePct = if (salesTotal > 0.001) (salesPaid / salesTotal) * 100.0 else 100.0

        val totalCash = boxes.sumOf { it.balance }
        val totalReceivables = parties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
        val totalPayables = parties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }

        val prodMap = products.associateBy { it.id }
        data class ProductMetric(
            val productName: String,
            val unit: String,
            val soldQty: Double,
            val salesRevenue: Double,
            val estimatedCogs: Double,
            val profit: Double,
            val marginPct: Double,
            val onHandQty: Double
        )

        val saleLinesByProd = scopedLines
            .filter { invMap[it.invoiceId]?.type == InvoiceType.SALE }
            .groupBy { it.productId }

        val productMetrics = saleLinesByProd.map { (prodId, lines) ->
            val p = prodMap[prodId]
            val pName = p?.name ?: lines.firstOrNull()?.productName ?: "-"
            val unit = p?.unit ?: lines.firstOrNull()?.unit ?: "-"
            val qty = lines.sumOf { it.quantity }
            val rev = lines.sumOf { it.lineTotal }
            val unitCost = p?.costPrice ?: 0.0
            val cogs = unitCost * qty
            val prof = (rev - cogs)
            val mPct = if (rev > 0.001) (prof / rev) * 100.0 else 0.0
            ProductMetric(pName, unit, qty, rev, cogs, prof, mPct, p?.quantity ?: 0.0)
        }.sortedByDescending { it.profit }

        val topCustomer = salesInvs.filter { !it.partyName.isNullOrBlank() }
            .groupBy { it.partyName!! }
            .entries
            .maxByOrNull { e -> e.value.sumOf { it.totalAmount } }
        val topSupplier = purchInvs.filter { !it.partyName.isNullOrBlank() }
            .groupBy { it.partyName!! }
            .entries
            .maxByOrNull { e -> e.value.sumOf { it.totalAmount } }
        val lowStockItems = products.filter { it.isLowStock || it.isOutOfStock }

        val highlights = mutableListOf<String>()
        productMetrics.firstOrNull()?.let { best ->
            highlights.add(
                if (isEnglish) "Most Profitable Product: ${best.productName} (Profit ${fmt.format(best.profit)} $currencySymbol, Margin ${fmt.format(best.marginPct)}%)"
                else "الأعلى ربحية: ${best.productName} بصافي مجمل ربح ${fmt.format(best.profit)} $currencySymbol (هامش ${fmt.format(best.marginPct)}%)"
            )
        }
        topCustomer?.let { (name, invs) ->
            highlights.add(
                if (isEnglish) "Top Customer: $name (${fmt.format(invs.sumOf { it.totalAmount })} $currencySymbol across ${invs.size} invoices)"
                else "أفضل عميل مبيعات: $name بإجمالي ${fmt.format(invs.sumOf { it.totalAmount })} $currencySymbol (${invs.size} فاتورة)"
            )
        }
        topSupplier?.let { (name, invs) ->
            highlights.add(
                if (isEnglish) "Top Supplier: $name (${fmt.format(invs.sumOf { it.totalAmount })} $currencySymbol across ${invs.size} invoices)"
                else "أكبر مورد توريداً: $name بإجمالي ${fmt.format(invs.sumOf { it.totalAmount })} $currencySymbol (${invs.size} فاتورة)"
            )
        }
        highlights.add(
            if (isEnglish) "Collection Rate: ${fmt.format(collectionRatePct)}% (${fmt.format(salesPaid)} of ${fmt.format(salesTotal)} $currencySymbol) • Cash: ${fmt.format(totalCash)} $currencySymbol"
            else "معدل تحصيل المبيعات: ${fmt.format(collectionRatePct)}% (${fmt.format(salesPaid)} من ${fmt.format(salesTotal)} $currencySymbol) • السيولة الحالية: ${fmt.format(totalCash)} $currencySymbol"
        )
        if (lowStockItems.isNotEmpty()) {
            highlights.add(
                if (isEnglish) "⚠️ Inventory Alert: ${lowStockItems.size} items at low or zero stock (${lowStockItems.take(3).joinToString(", ") { it.name }})"
                else "⚠️ تنبيه مخزني: ${lowStockItems.size} صنف قارب على النفاد (${lowStockItems.take(3).joinToString("، ") { it.name }})"
            )
        }

        val totalProfitBase = productMetrics.sumOf { it.profit.coerceAtLeast(0.0) }.coerceAtLeast(1.0)
        val breakdown = productMetrics.take(6).map { m ->
            ChatReportBreakdownItem(
                label = "${m.productName} (${fmt.format(m.soldQty)} ${m.unit} • ${fmt.format(m.marginPct)}%)",
                amountFormatted = "${fmt.format(m.profit)} $currencySymbol",
                amountValue = m.profit,
                count = 1,
                sharePercent = (m.profit.coerceAtLeast(0.0) / totalProfitBase) * 100.0,
                isWarning = m.profit < 0.0
            )
        }

        val visualSeries = productMetrics.take(8).map { m ->
            ChatReportVisualSeriesPoint(
                label = m.productName,
                primaryValue = m.salesRevenue,
                secondaryValue = m.profit,
                category = if (isEnglish) "Product Performance" else "أداء وربحية الأصناف"
            )
        }

        val rows = productMetrics.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, m ->
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    m.productName,
                    "${fmt.format(m.soldQty)} ${m.unit}",
                    "${fmt.format(m.salesRevenue)} $currencySymbol",
                    "${fmt.format(m.estimatedCogs)} $currencySymbol",
                    "${fmt.format(m.profit)} $currencySymbol",
                    "${fmt.format(m.marginPct)}%",
                    "${fmt.format(m.onHandQty)} ${m.unit}"
                ),
                tone = when {
                    m.profit < 0.0 -> ReportMetricTone.EXPENSE
                    m.marginPct >= 25.0 -> ReportMetricTone.INCOME
                    else -> ReportMetricTone.PRIMARY
                }
            )
        }

        val dateLabel = dateRange.label ?: if (isEnglish) "All Periods" else "كافة الفترات"
        val title = buildString {
            append(if (isEnglish) "Smart Executive Financial & Trade Analytics" else "التقرير التحليلي الذكي ومؤشرات الأداء")
            matchedProd?.let { append(" — [${it.name}]") }
            matchedParty?.let { append(" — [${it.name}]") }
            matchedWh?.let { append(" — [${it.name}]") }
        }

        val columns = if (isEnglish) {
            listOf("#", "Product", "Sold Qty", "Revenue", "COGS", "Gross Profit", "Margin %", "On Hand")
        } else {
            listOf("#", "الصنف", "الكمية المباعة", "إجمالي المبيعات", "التكلفة", "مجمل الربح", "الهامش %", "الرصيد المتاح")
        }
        val totalsRow = if (isEnglish) {
            listOf(
                "Total",
                "${productMetrics.size} items",
                fmt.format(productMetrics.sumOf { it.soldQty }),
                "${fmt.format(salesTotal)} $currencySymbol",
                "${fmt.format(productMetrics.sumOf { it.estimatedCogs })} $currencySymbol",
                "${fmt.format(grossProfit)} $currencySymbol",
                "${fmt.format(grossMarginPct)}%",
                "Net Op: ${fmt.format(netOperatingProfit)}"
            )
        } else {
            listOf(
                "الإجمالي",
                "${productMetrics.size} صنف",
                fmt.format(productMetrics.sumOf { it.soldQty }),
                "${fmt.format(salesTotal)} $currencySymbol",
                "${fmt.format(productMetrics.sumOf { it.estimatedCogs })} $currencySymbol",
                "${fmt.format(grossProfit)} $currencySymbol",
                "${fmt.format(grossMarginPct)}%",
                "صافي التشغيل: ${fmt.format(netOperatingProfit)}"
            )
        }

        val payload = ChatReportPayload(
            kind = ChatReportKind.SMART_ANALYTICS,
            title = title,
            subtitle = if (isEnglish) {
                "${salesInvs.size} sales • ${purchInvs.size} purchases • Collection ${fmt.format(collectionRatePct)}%"
            } else {
                "${salesInvs.size} فاتورة بيع • ${purchInvs.size} فاتورة شراء • نسبة التحصيل ${fmt.format(collectionRatePct)}%"
            },
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = if (isEnglish) {
                listOf(
                    ChatReportKpi("Sales & Gross Margin", "${fmt.format(salesTotal)} $currencySymbol", "Margin: ${fmt.format(grossMarginPct)}%", ReportMetricTone.INCOME),
                    ChatReportKpi("Net Operating Profit", "${fmt.format(netOperatingProfit)} $currencySymbol", "Gross ${fmt.format(grossProfit)} - Exp ${fmt.format(expensesTotal)}", if (netOperatingProfit >= 0) ReportMetricTone.PRIMARY else ReportMetricTone.EXPENSE),
                    ChatReportKpi("Collection Rate", "${fmt.format(collectionRatePct)}%", "Receivables: ${fmt.format(totalReceivables)}", if (collectionRatePct >= 75.0) ReportMetricTone.INCOME else ReportMetricTone.WARNING),
                    ChatReportKpi("Cash vs Payables", "${fmt.format(totalCash)} $currencySymbol", "Payables: ${fmt.format(totalPayables)}", ReportMetricTone.INFO)
                )
            } else {
                listOf(
                    ChatReportKpi("المبيعات وهامش الربح", "${fmt.format(salesTotal)} $currencySymbol", "الهامش: ${fmt.format(grossMarginPct)}%", ReportMetricTone.INCOME),
                    ChatReportKpi("صافي الربح التشغيلي", "${fmt.format(netOperatingProfit)} $currencySymbol", "مجمل ${fmt.format(grossProfit)} - مصاريف ${fmt.format(expensesTotal)}", if (netOperatingProfit >= 0) ReportMetricTone.PRIMARY else ReportMetricTone.EXPENSE),
                    ChatReportKpi("معدل التحصيل والذمم", "${fmt.format(collectionRatePct)}%", "ذمم العملاء: ${fmt.format(totalReceivables)}", if (collectionRatePct >= 75.0) ReportMetricTone.INCOME else ReportMetricTone.WARNING),
                    ChatReportKpi("السيولة مقابل الالتزامات", "${fmt.format(totalCash)} $currencySymbol", "مستحقات الموردين: ${fmt.format(totalPayables)}", ReportMetricTone.INFO)
                )
            },
            highlights = highlights,
            breakdownTitle = if (isEnglish) "Profit Contribution by Product" else "مساهمة الأصناف في الربحية",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = productMetrics.size,
            partyId = matchedParty?.id,
            partyName = matchedParty?.name,
            warehouseName = matchedWh?.name,
            productName = matchedProd?.name,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = salesTotal,
            totalOut = purchasesTotal + expensesTotal,
            netBalance = netOperatingProfit,
            totalReceivables = totalReceivables,
            totalPayables = totalPayables,
            visualSeriesTitle = if (isEnglish) "Product Revenue vs Gross Profit" else "مبيعات الأصناف مقابل الربح",
            visualPrimaryLabel = if (isEnglish) "Sales Revenue" else "المبيعات",
            visualSecondaryLabel = if (isEnglish) "Gross Profit" else "الربح",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries
        )

        val reply = buildString {
            append("🧠 **$title ($dateLabel):**\n")
            if (isEnglish) {
                append("📈 Sales: **${fmt.format(salesTotal)} $currencySymbol** • Gross Profit: **${fmt.format(grossProfit)} $currencySymbol** (${fmt.format(grossMarginPct)}%)\n")
                append("💼 Net Operating Profit: **${fmt.format(netOperatingProfit)} $currencySymbol** • Collection Rate: **${fmt.format(collectionRatePct)}%**\n")
            } else {
                append("📈 المبيعات: **${fmt.format(salesTotal)} $currencySymbol** • مجمل الربح: **${fmt.format(grossProfit)} $currencySymbol** (${fmt.format(grossMarginPct)}%)\n")
                append("💼 صافي الربح التشغيلي: **${fmt.format(netOperatingProfit)} $currencySymbol** • معدل التحصيل: **${fmt.format(collectionRatePct)}%**\n")
            }
            if (highlights.isNotEmpty()) append("\n📌 ${highlights.joinToString("\n📌 ")}")
        }

        return ChatReportExecutionResult(
            payload = payload,
            replyText = reply,
            isSuccess = true,
            resolvedPartyName = matchedParty?.name
        )
    }

    private fun buildUnifiedTradeLines(
        movements: List<InventoryMovement>,
        invoices: List<Invoice>,
        invoiceLines: List<InvoiceLineItem>,
        prodMap: Map<Long, Product>,
        partyMap: Map<Long, Party>,
        whMap: Map<Long, Warehouse>,
        isEnglish: Boolean = false
    ): List<ProductPartyTradeLine> {
        val result = mutableListOf<ProductPartyTradeLine>()
        val coveredInvoiceIds = mutableSetOf<Long>()
        val cashCustomer = if (isEnglish) "Cash Customer" else "عميل نقدي"
        val cashSupplier = if (isEnglish) "Cash Supplier" else "مورد نقدي"
        val defaultWh = if (isEnglish) "Main Warehouse" else "المخزن الرئيسي"
        val defaultUnit = if (isEnglish) "pcs" else "حبة"

        for (mv in movements) {
            val isTradeType = mv.type in listOf(
                InventoryMovementType.SALE,
                InventoryMovementType.PURCHASE,
                InventoryMovementType.RETURN_CUSTOMER,
                InventoryMovementType.RETURN_SUPPLIER
            )
            if (!isTradeType) continue

            mv.invoiceId?.let { coveredInvoiceIds.add(it) }
            val party = mv.partyId?.let { partyMap[it] }
            val isSupplierFlow = mv.type == InventoryMovementType.PURCHASE || mv.type == InventoryMovementType.RETURN_SUPPLIER
            val isRet = mv.type == InventoryMovementType.RETURN_CUSTOMER || mv.type == InventoryMovementType.RETURN_SUPPLIER
            val role = party?.type ?: if (isSupplierFlow) PartyType.SUPPLIER else PartyType.CUSTOMER
            val pName = mv.partyName?.takeIf { it.isNotBlank() }
                ?: party?.name
                ?: if (role == PartyType.SUPPLIER) cashSupplier else cashCustomer
            val unit = prodMap[mv.productId]?.unit ?: defaultUnit
            val whName = mv.warehouseName.ifBlank { whMap[mv.warehouseId]?.name ?: defaultWh }

            result.add(
                ProductPartyTradeLine(
                    timestamp = mv.timestamp,
                    productId = mv.productId,
                    productName = mv.productName,
                    unit = unit,
                    partyId = mv.partyId,
                    partyName = pName,
                    partyRole = role,
                    movementLabel = mv.type.displayTitle(isEnglish),
                    isInboundFromSupplier = isSupplierFlow,
                    isReturn = isRet,
                    quantity = mv.quantity,
                    unitPrice = mv.unitPrice,
                    totalValue = mv.totalPrice,
                    warehouseName = whName,
                    warehouseId = mv.warehouseId,
                    transactionId = mv.transactionId
                )
            )
        }

        val linesByInv = invoiceLines.groupBy { it.invoiceId }
        for (inv in invoices) {
            if (inv.id in coveredInvoiceIds) continue
            val isSupplierFlow = inv.type == InvoiceType.PURCHASE || inv.type == InvoiceType.PURCHASE_RETURN
            val isRet = inv.type == InvoiceType.SALE_RETURN || inv.type == InvoiceType.PURCHASE_RETURN
            val party = inv.partyId?.let { partyMap[it] }
            val role = party?.type ?: if (isSupplierFlow) PartyType.SUPPLIER else PartyType.CUSTOMER
            val pName = inv.partyName?.takeIf { it.isNotBlank() }
                ?: party?.name
                ?: if (role == PartyType.SUPPLIER) cashSupplier else cashCustomer

            for (line in linesByInv[inv.id].orEmpty()) {
                result.add(
                    ProductPartyTradeLine(
                        timestamp = inv.timestamp,
                        productId = line.productId,
                        productName = line.productName,
                        unit = line.unit,
                        partyId = inv.partyId,
                        partyName = pName,
                        partyRole = role,
                        movementLabel = inv.type.displayTitle(isEnglish),
                        isInboundFromSupplier = isSupplierFlow,
                        isReturn = isRet,
                        quantity = line.quantity,
                        unitPrice = line.unitPrice,
                        totalValue = line.lineTotal,
                        warehouseName = inv.warehouseName,
                        warehouseId = inv.warehouseId,
                        transactionId = inv.transactionId
                    )
                )
            }
        }
        return result
    }

    private fun resolveWarehouseFilter(
        intent: ParsedAccountingIntent,
        rawInput: String,
        warehouses: List<Warehouse>
    ): Warehouse? {
        val candidate = intent.warehouseName?.takeIf { it.isNotBlank() }
        candidate?.let { SalesInventoryAssistantHelper.findBestWarehouse(it, warehouses) }?.let { return it }
        val lower = rawInput.lowercase()
        return warehouses.sortedByDescending { it.name.length }.firstOrNull { lower.contains(it.name.lowercase()) }
    }

    private fun resolveProductFilter(
        intent: ParsedAccountingIntent,
        rawInput: String,
        products: List<Product>
    ): Product? {
        val candidate = intent.productItems.firstOrNull()?.productName?.takeIf { it.isNotBlank() }
        candidate?.let { SalesInventoryAssistantHelper.findBestProduct(it, products) }?.let { return it }
        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()
        return products.sortedByDescending { it.name.length }.firstOrNull { lower.contains(it.name.lowercase()) }
    }

    private fun resolvePartyFilter(
        intent: ParsedAccountingIntent,
        rawInput: String,
        parties: List<Party>
    ): Party? {
        val candidate = intent.partyName?.takeIf { it.isNotBlank() }
        candidate?.let { ChatReportEngine.findMatchingParty(it, parties) }?.let { return it }
        return ChatReportEngine.findMatchingParty(rawInput, parties)
    }
}
