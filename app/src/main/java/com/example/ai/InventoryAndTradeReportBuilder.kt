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
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.repository.AccountingRepository
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object InventoryAndTradeReportBuilder {

    private const val MAX_STORED_TABLE_ROWS = 500
    private val fmt = DecimalFormat("#,##0.##")
    private val dateTimeFmt = SimpleDateFormat("yy/MM/dd HH:mm", Locale.ENGLISH)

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
        currencySymbol: String
    ): ChatReportExecutionResult {
        val allMovements = repository.getAllMovementsList()
        val prodMap = products.associateBy { it.id }
        val partyMap = parties.associateBy { it.id }
        val whMap = warehouses.associateBy { it.id }

        val matchedWh = resolveWarehouseFilter(intent, rawInput, warehouses)
        val matchedProd = resolveProductFilter(intent, rawInput, products)
        val matchedParty = resolvePartyFilter(intent, rawInput, parties)

        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()
        val transfersOnly = lower.contains("تحويل") || lower.contains("نقل")
        val adjustmentsOnly = lower.contains("تسوية") || lower.contains("فائض") || lower.contains("عجز") || lower.contains("تلف")
        val returnsOnly = lower.contains("مرتجع")
        val inboundOnly = !transfersOnly && (lower.contains("الوارد") || lower.contains("توريد") || lower.contains("إدخال") || lower.contains("ادخال"))
        val outboundOnly = !transfersOnly && (lower.contains("الصادر") || lower.contains("منصرف") || lower.contains("صرف مخزني"))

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
                ChatReportBreakdownItem(
                    label = mType.titleAr,
                    amountFormatted = "${fmt.format(qSum)} وحدة (${fmt.format(vSum)} $currencySymbol)",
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
                    category = "حركة المخزون"
                )
            }

        val rows = filtered.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, mv ->
            val unit = prodMap[mv.productId]?.unit ?: "حبة"
            val whPath = when (mv.type) {
                InventoryMovementType.TRANSFER_OUT ->
                    "${mv.warehouseName.ifBlank { whMap[mv.warehouseId]?.name ?: "-" }} ← ${mv.targetWarehouseName ?: "-"}"
                InventoryMovementType.TRANSFER_IN ->
                    "${mv.targetWarehouseName ?: "-"} ← ${mv.warehouseName.ifBlank { whMap[mv.warehouseId]?.name ?: "-" }}"
                else -> mv.warehouseName.ifBlank { whMap[mv.warehouseId]?.name ?: "المخزن الرئيسي" }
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
                    mv.type.titleAr,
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
        val topMoved = filtered.groupBy { it.productName }.maxByOrNull { e -> e.value.sumOf { it.quantity } }
        if (topMoved != null) {
            val totQ = topMoved.value.sumOf { it.quantity }
            highlights.add("أكثر الأصناف حركة: ${topMoved.key} بإجمالي ${fmt.format(totQ)} وحدة (${topMoved.value.size} حركة)")
        }
        if (transfersCount > 0) {
            highlights.add("التحويلات المخزنية المسجلة بين المستودعات: $transfersCount قيد حركة")
        }
        if (matchedProd != null) {
            highlights.add("الرصيد الفعلي المتبقي حالياً من [${matchedProd.name}]: ${fmt.format(matchedProd.quantity)} ${matchedProd.unit}")
        } else if (filtered.isEmpty()) {
            highlights.add("ℹ️ لا توجد حركات مخزنية مطابقة للنطاق أو الفلاتر المحددة حالياً.")
        }

        val title = buildString {
            append("تقرير حركة المخزون")
            matchedProd?.let { append(" — صنف [${it.name}]") }
            matchedWh?.let { append(" — [${it.name}]") }
            matchedParty?.let { append(" — [${it.name}]") }
        }
        val dateLabel = dateRange.label ?: "كافة الفترات"
        val columns = listOf("#", "التاريخ", "الصنف", "نوع الحركة", "الكمية", "الوحدة", "السعر", "القيمة", "المخزن / المسار", "الطرف / البيان")
        val totalsRow = listOf(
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

        val payload = ChatReportPayload(
            kind = ChatReportKind.INVENTORY_MOVEMENTS,
            title = title,
            subtitle = "${filtered.size} حركة مخزنية • ${filtered.map { it.productId }.distinct().size} صنف نشط",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("إجمالي الوارد للمخازن", "+${fmt.format(qtyIn)} وحدة", "${fmt.format(valIn)} $currencySymbol", ReportMetricTone.INCOME),
                ChatReportKpi("إجمالي الصادر والمنصرف", "-${fmt.format(qtyOut)} وحدة", "${fmt.format(valOut)} $currencySymbol", ReportMetricTone.EXPENSE),
                ChatReportKpi("صافي التغير المخزني", "${if (netQty >= 0) "+" else ""}${fmt.format(netQty)} وحدة", "${filtered.size} عملية", if (netQty >= 0) ReportMetricTone.PRIMARY else ReportMetricTone.WARNING),
                ChatReportKpi("التحويلات بين المخازن", "$transfersCount", "في ${warehouses.size} مخازن", ReportMetricTone.INFO)
            ),
            highlights = highlights,
            breakdownTitle = "توزيع الحركات المخزنية حسب النوع",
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
            visualSeriesTitle = "حركة الأصناف (الوارد مقابل الصادر)",
            visualPrimaryLabel = "الوارد (+)",
            visualSecondaryLabel = "الصادر (-)",
            visualUnitLabel = "وحدة",
            visualSeries = visualSeries
        )

        val reply = buildString {
            append("📦 **$title ($dateLabel):**\n")
            append("🟢 إجمالي الوارد: **+${fmt.format(qtyIn)} وحدة** (${fmt.format(valIn)} $currencySymbol)\n")
            append("🔴 إجمالي الصادر: **-${fmt.format(qtyOut)} وحدة** (${fmt.format(valOut)} $currencySymbol)\n")
            append("⚖️ صافي الحركة: **${if (netQty >= 0) "+" else ""}${fmt.format(netQty)} وحدة** (${filtered.size} حركة)\n")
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
        currencySymbol: String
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
        val partyTypeFilter = intent.filterPartyTypeOnly ?: when {
            matchedParty != null -> matchedParty.type
            (lower.contains("عملاء") || lower.contains("عميل")) && !(lower.contains("مورد") || lower.contains("موردين")) -> PartyType.CUSTOMER
            (lower.contains("موردين") || lower.contains("مورد")) && !(lower.contains("عميل") || lower.contains("عملاء")) -> PartyType.SUPPLIER
            else -> null
        }

        val tradeLines = buildUnifiedTradeLines(allMovements, allInvoices, allLines, prodMap, partyMap, whMap)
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
        val breakdown = filtered.groupBy { Triple(it.productName, it.partyName, it.partyRole) }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.totalValue } }
            .take(8)
            .map { (key, list) ->
                val vSum = list.sumOf { it.totalValue }
                val qSum = list.sumOf { it.quantity }
                val roleLabel = if (key.third == PartyType.CUSTOMER) "عميل" else "مورد"
                ChatReportBreakdownItem(
                    label = "${key.first} ↔ ${key.second} ($roleLabel • ${fmt.format(qSum)} وحدة)",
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
                        category = "تعامل الأطراف"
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
                        category = "حركة الأصناف"
                    )
                }
        }

        val rows = filtered.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, line ->
            val roleStr = if (line.partyRole == PartyType.CUSTOMER) "عميل" else "مورد"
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
            highlights.add("أكثر عميل شراءً: ${topCustomer.key} (${fmt.format(q)} وحدة بقيمة ${fmt.format(v)} $currencySymbol)")
        }
        val topSupplier = filtered.filter { it.partyRole == PartyType.SUPPLIER && !it.isReturn }
            .groupBy { it.partyName }
            .maxByOrNull { e -> e.value.sumOf { it.totalValue } }
        if (topSupplier != null) {
            val q = topSupplier.value.sumOf { it.quantity }
            val v = topSupplier.value.sumOf { it.totalValue }
            highlights.add("أكبر مورد توريداً: ${topSupplier.key} (${fmt.format(q)} وحدة بقيمة ${fmt.format(v)} $currencySymbol)")
        }
        if (returnsVal > 0.001) {
            highlights.add("⚠️ قيمة المرتجعات المسجلة ضمن النطاق: ${fmt.format(returnsVal)} $currencySymbol")
        }
        if (filtered.isEmpty()) {
            highlights.add("ℹ️ لا توجد حركات أصناف مسجلة مع العملاء أو الموردين ضمن الفلاتر الحالية.")
        }

        val title = buildString {
            append("تقرير حركة الأصناف")
            when {
                matchedProd != null && matchedParty != null -> append(": [${matchedProd.name}] مع [${matchedParty.name}]")
                matchedProd != null -> append(": [${matchedProd.name}] مع العملاء والموردين")
                matchedParty != null -> append(" مع ${if (matchedParty.type == PartyType.CUSTOMER) "العميل" else "المورد"} [${matchedParty.name}]")
                partyTypeFilter == PartyType.CUSTOMER -> append(" مع العملاء")
                partyTypeFilter == PartyType.SUPPLIER -> append(" مع الموردين")
                else -> append(" مع الموردين والعملاء")
            }
        }
        val dateLabel = dateRange.label ?: "كافة الفترات"
        val columns = listOf("#", "التاريخ", "الصنف", "الطرف", "الفئة", "الحركة", "الكمية", "الوحدة", "السعر", "الإجمالي", "المخزن")
        val totalsRow = listOf(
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

        val payload = ChatReportPayload(
            kind = ChatReportKind.PRODUCT_PARTY_MOVEMENTS,
            title = title,
            subtitle = "${filtered.size} بند حركة • $distinctProductsCount صنف • $distinctPartiesCount طرف",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("مسحوبات/مبيعات العملاء", "${fmt.format(customerVal)} $currencySymbol", "${fmt.format(customerQty)} وحدة", ReportMetricTone.INCOME),
                ChatReportKpi("توريدات/مشتريات الموردين", "${fmt.format(supplierVal)} $currencySymbol", "${fmt.format(supplierQty)} وحدة", ReportMetricTone.INFO),
                ChatReportKpi("صافي الفرق التجاري", "${fmt.format(customerVal - supplierVal)} $currencySymbol", "مبيعات - مشتريات", if (customerVal >= supplierVal) ReportMetricTone.PRIMARY else ReportMetricTone.WARNING),
                ChatReportKpi("نطاق التغطية", "$distinctProductsCount صنف", "$distinctPartiesCount عميل/مورد", ReportMetricTone.PRIMARY)
            ),
            highlights = highlights,
            breakdownTitle = "أكبر تداولات الأصناف مع الأطراف",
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
            visualSeriesTitle = if (matchedProd != null) "تداول [${matchedProd.name}] حسب العميل والمورد" else "مبيعات العملاء مقابل مشتريات الموردين حسب الصنف",
            visualPrimaryLabel = "مبيعات للعملاء",
            visualSecondaryLabel = "مشتريات من الموردين",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries
        )

        val reply = buildString {
            append("🔄 **$title ($dateLabel):**\n")
            append("🟢 مسحوبات العملاء: **${fmt.format(customerQty)} وحدة** بقيمة **${fmt.format(customerVal)} $currencySymbol**\n")
            append("🔵 توريدات الموردين: **${fmt.format(supplierQty)} وحدة** بقيمة **${fmt.format(supplierVal)} $currencySymbol**\n")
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
        currencySymbol: String
    ): ChatReportExecutionResult {
        val allInvoices = repository.getAllInvoicesList()
        val allLines = repository.getAllInvoiceLinesList()
        val linesByInv = allLines.groupBy { it.invoiceId }

        val matchedParty = resolvePartyFilter(intent, rawInput, parties)
        val matchedWh = resolveWarehouseFilter(intent, rawInput, warehouses)
        val matchedProd = resolveProductFilter(intent, rawInput, products)

        val lower = ArabicDateParser.normalizeDigits(rawInput).lowercase()
        val wantsSalesOnly = (lower.contains("مبيعات") || lower.contains("بيع")) && !(lower.contains("مشتريات") || lower.contains("شراء"))
        val wantsPurchasesOnly = (lower.contains("مشتريات") || lower.contains("شراء") || lower.contains("توريد")) && !(lower.contains("مبيعات") || lower.contains("بيع"))
        val wantsCreditOnly = lower.contains("آجل") || lower.contains("اجل") || lower.contains("متبقي") || lower.contains("غير مدفوعة")
        val wantsCashOnly = !wantsCreditOnly && (lower.contains("نقدي") || lower.contains("نقدية") || lower.contains("كاش"))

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
            inDate && inParty && inWh && inProd && inTradeType && inPayment
        }.sortedByDescending { it.timestamp }

        val salesInvs = scopedInvoices.filter { it.type == InvoiceType.SALE }
        val purchaseInvs = scopedInvoices.filter { it.type == InvoiceType.PURCHASE }
        val salesTotal = salesInvs.sumOf { it.totalAmount }
        val purchasesTotal = purchaseInvs.sumOf { it.totalAmount }
        val paidTotal = scopedInvoices.sumOf { it.paidAmount }
        val remainingTotal = scopedInvoices.sumOf { it.remainingAmount }
        val discountsTotal = scopedInvoices.sumOf { it.discount }
        val estimatedProfit = salesInvs.sumOf { it.estimatedProfit }

        val scopedInvIds = scopedInvoices.map { it.id }.toSet()
        val invTypeMap = scopedInvoices.associate { it.id to it.type }
        val scopedLines = allLines.filter { it.invoiceId in scopedInvIds }

        val totalTradeVolume = (salesTotal + purchasesTotal).coerceAtLeast(1.0)
        val groupedByProduct = scopedLines.groupBy { it.productName }
            .entries
            .sortedByDescending { e -> e.value.sumOf { it.lineTotal } }

        val breakdown = groupedByProduct.take(6).map { (prodName, pLines) ->
            val sumVal = pLines.sumOf { it.lineTotal }
            val sumQty = pLines.sumOf { it.quantity }
            ChatReportBreakdownItem(
                label = "$prodName (${fmt.format(sumQty)} وحدة)",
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
                category = "حجم الفواتير"
            )
        }

        val rows = scopedInvoices.take(MAX_STORED_TABLE_ROWS).mapIndexed { idx, inv ->
            val invLines = linesByInv[inv.id].orEmpty()
            val itemsSummary = invLines.joinToString("، ") { "${fmt.format(it.quantity)} ${it.productName}" }.ifBlank { "-" }
            ChatReportTableRow(
                cells = listOf(
                    "${idx + 1}",
                    inv.invoiceNumber,
                    dateTimeFmt.format(Date(inv.timestamp)),
                    inv.type.titleAr,
                    inv.partyName ?: "نقدي",
                    inv.warehouseName,
                    itemsSummary,
                    "${fmt.format(inv.totalAmount)} $currencySymbol",
                    "${fmt.format(inv.paidAmount)} $currencySymbol",
                    "${fmt.format(inv.remainingAmount)} $currencySymbol",
                    inv.paymentStatus.titleAr
                ),
                transactionId = inv.transactionId,
                tone = when {
                    inv.remainingAmount > 0.01 -> ReportMetricTone.WARNING
                    inv.type == InvoiceType.SALE -> ReportMetricTone.INCOME
                    else -> ReportMetricTone.INFO
                }
            )
        }

        val highlights = mutableListOf<String>()
        highlights.add("المحصل/المدفوع فعلياً: ${fmt.format(paidTotal)} $currencySymbol | المتبقي الآجل: ${fmt.format(remainingTotal)} $currencySymbol")
        if (discountsTotal > 0.01) highlights.add("إجمالي الخصومات الممنوحة/المكتسبة: ${fmt.format(discountsTotal)} $currencySymbol")
        if (salesInvs.isNotEmpty()) highlights.add("مجمل ربح فواتير المبيعات: ${fmt.format(estimatedProfit)} $currencySymbol")
        if (scopedInvoices.isEmpty()) highlights.add("ℹ️ لا توجد فواتير مطابقة للفلاتر المحددة في هذه الفترة.")

        val title = when {
            wantsSalesOnly -> "تقرير فواتير المبيعات التفصيلي"
            wantsPurchasesOnly -> "تقرير فواتير المشتريات التفصيلي"
            else -> "تقرير المبيعات والمشتريات التفصيلي"
        } + (matchedParty?.let { " — [${it.name}]" } ?: "") + (matchedWh?.let { " — [${it.name}]" } ?: "")

        val dateLabel = dateRange.label ?: "كافة الفترات"
        val columns = listOf("#", "رقم الفاتورة", "التاريخ", "النوع", "الطرف", "المخزن", "الأصناف", "الإجمالي", "المدفوع", "المتبقي", "الحالة")
        val totalsRow = listOf(
            "الإجمالي",
            "${scopedInvoices.size} فاتورة",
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

        val payload = ChatReportPayload(
            kind = ChatReportKind.SALES_PURCHASES_DETAILED,
            title = title,
            subtitle = "${salesInvs.size} مبيعات • ${purchaseInvs.size} مشتريات • ${scopedLines.size} بند أصناف",
            dateRangeLabel = dateLabel,
            currencySymbol = currencySymbol,
            kpis = listOf(
                ChatReportKpi("إجمالي المبيعات", "${fmt.format(salesTotal)} $currencySymbol", "${salesInvs.size} فاتورة", ReportMetricTone.INCOME),
                ChatReportKpi("إجمالي المشتريات", "${fmt.format(purchasesTotal)} $currencySymbol", "${purchaseInvs.size} فاتورة", ReportMetricTone.INFO),
                ChatReportKpi("المدفوع والمحصل", "${fmt.format(paidTotal)} $currencySymbol", "متبقي: ${fmt.format(remainingTotal)}", if (remainingTotal > 0.01) ReportMetricTone.WARNING else ReportMetricTone.PRIMARY),
                ChatReportKpi("مجمل ربح المبيعات", "${fmt.format(estimatedProfit)} $currencySymbol", "خصومات: ${fmt.format(discountsTotal)}", ReportMetricTone.PRIMARY)
            ),
            highlights = highlights,
            breakdownTitle = "تداول الأصناف في الفواتير",
            breakdown = breakdown,
            columns = columns,
            rows = rows,
            totalsRow = totalsRow,
            totalRowCount = scopedInvoices.size,
            partyId = matchedParty?.id,
            partyName = matchedParty?.name,
            warehouseName = matchedWh?.name,
            productName = matchedProd?.name,
            startTimestamp = dateRange.startMillis,
            endTimestamp = dateRange.endMillis,
            totalIn = salesTotal,
            totalOut = purchasesTotal,
            netBalance = salesTotal - purchasesTotal,
            visualSeriesTitle = "المبيعات مقابل المشتريات حسب الصنف",
            visualPrimaryLabel = "المبيعات",
            visualSecondaryLabel = "المشتريات",
            visualUnitLabel = currencySymbol,
            visualSeries = visualSeries
        )

        val reply = buildString {
            append("🛍️ **$title ($dateLabel):**\n")
            append("🟢 إجمالي المبيعات (${salesInvs.size} فاتورة): **${fmt.format(salesTotal)} $currencySymbol**\n")
            append("🔵 إجمالي المشتريات (${purchaseInvs.size} فاتورة): **${fmt.format(purchasesTotal)} $currencySymbol**\n")
            append("💳 المدفوع: **${fmt.format(paidTotal)} $currencySymbol** | الآجل المتبقي: **${fmt.format(remainingTotal)} $currencySymbol**\n")
            if (salesInvs.isNotEmpty()) append("💹 مجمل ربح المبيعات: **${fmt.format(estimatedProfit)} $currencySymbol**")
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
        whMap: Map<Long, Warehouse>
    ): List<ProductPartyTradeLine> {
        val result = mutableListOf<ProductPartyTradeLine>()
        val coveredInvoiceIds = mutableSetOf<Long>()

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
                ?: if (role == PartyType.SUPPLIER) "مورد نقدي" else "عميل نقدي"
            val unit = prodMap[mv.productId]?.unit ?: "حبة"
            val whName = mv.warehouseName.ifBlank { whMap[mv.warehouseId]?.name ?: "المخزن الرئيسي" }

            result.add(
                ProductPartyTradeLine(
                    timestamp = mv.timestamp,
                    productId = mv.productId,
                    productName = mv.productName,
                    unit = unit,
                    partyId = mv.partyId,
                    partyName = pName,
                    partyRole = role,
                    movementLabel = mv.type.titleAr,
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
                ?: if (role == PartyType.SUPPLIER) "مورد نقدي" else "عميل نقدي"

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
                        movementLabel = inv.type.titleAr,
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
