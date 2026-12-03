package com.example.ai

import com.example.data.model.PartyType

/**
 * Stateful session context carried across multi-turn chat conversations
 * and sequentially across lines/blocks in batch execution.
 */
data class AgentSessionContext(
    val activeWarehouseName: String? = null,
    val activeCashBoxName: String? = null,
    val activePartyName: String? = null,
    val activePartyType: PartyType? = null,
    val activeProductName: String? = null,
    val activeIsCash: Boolean? = null,
    val activeCurrency: String? = null,
    val lastAction: String? = null
) {
    fun toPromptSummary(): String {
        val parts = mutableListOf<String>()
        if (!activeWarehouseName.isNullOrBlank()) parts.add("آخر مخزن مستخدم: $activeWarehouseName")
        if (!activeCashBoxName.isNullOrBlank()) parts.add("آخر صندوق/بنك مستخدم: $activeCashBoxName")
        if (!activePartyName.isNullOrBlank()) {
            val role = when (activePartyType) {
                PartyType.SUPPLIER -> "مورد"
                PartyType.CUSTOMER -> "عميل"
                null -> "طرف"
            }
            parts.add("آخر $role مذكور: $activePartyName")
        }
        if (!activeProductName.isNullOrBlank()) parts.add("آخر صنف مذكور: $activeProductName")
        if (activeIsCash != null) parts.add("آخر طريقة دفع: ${if (activeIsCash) "نقدي" else "آجل"}")
        return if (parts.isEmpty()) "" else "سياق الجلسة الحالي: ${parts.joinToString(" | ")}"
    }
}

object SessionContextResolver {

    private val SAME_WAREHOUSE_REFS = listOf(
        "نفس المخزن", "المخزن نفسه", "نفس المستودع", "المستودع نفسه", "بنفس المخزن", "منه"
    )
    private val SAME_PARTY_REFS = listOf(
        "نفس العميل", "العميل نفسه", "نفس المورد", "المورد نفسه", "نفس الزبون", "الزبون نفسه", "نفس الشخص", "نفس الطرف"
    )
    private val SAME_BOX_REFS = listOf(
        "نفس الصندوق", "الصندوق نفسه", "نفس البنك", "البنك نفسه", "نفس الخزينة", "الخزينة نفسها"
    )
    private val SAME_PRODUCT_REFS = listOf(
        "نفس الصنف", "الصنف نفسه", "نفس المنتج", "المنتج نفسه", "نفس البضاعة"
    )
    private val PRONOUN_PARTY_MARKERS = listOf(
        " له ", " عليه ", " منه ", " إليه ", " اليه ", "عند نفس", "اخصم له", "أضف له", "سجل له", "عليه"
    )

    /**
     * Rewrites explicit Arabic context/anaphora markers ("نفس العميل", "نفس المخزن", etc.)
     * using the live session context before NLP parsing.
     */
    fun expandContextualReferences(rawInput: String, context: AgentSessionContext): String {
        var expanded = rawInput
        if (!context.activeWarehouseName.isNullOrBlank()) {
            val wh = context.activeWarehouseName
            val prefixedWh = if (wh.startsWith("ال")) "ل$wh" else "لـ$wh"
            expanded = expanded
                .replace("لنفس المخزن", prefixedWh)
                .replace("لنفس المستودع", prefixedWh)
                .replace("للمخزن نفسه", prefixedWh)
                .replace("في نفس المخزن", "في $wh")
                .replace("من نفس المخزن", "من $wh")
                .replace("من المخزن نفسه", "من $wh")
                .replace("بالمخزن نفسه", "في $wh")
            for (ref in SAME_WAREHOUSE_REFS) {
                if (ref != "منه" && expanded.contains(ref)) {
                    expanded = expanded.replace(ref, wh)
                }
            }
        }
        if (!context.activePartyName.isNullOrBlank()) {
            val party = context.activePartyName
            val isSupplier = context.activePartyType == PartyType.SUPPLIER
            val toParty = if (isSupplier) "للمورد $party" else "للعميل $party"
            val fromParty = if (isSupplier) "من المورد $party" else "من العميل $party"
            val onParty = if (isSupplier) "على المورد $party" else "على العميل $party"
            val bareParty = if (isSupplier) "المورد $party" else "العميل $party"

            expanded = expanded
                .replace("لنفس العميل", "للعميل $party")
                .replace("للعميل نفسه", "للعميل $party")
                .replace("لنفس الزبون", "للعميل $party")
                .replace("للزبون نفسه", "للعميل $party")
                .replace("من الزبون نفسه", "من العميل $party")
                .replace("من نفس الزبون", "من العميل $party")
                .replace("على نفس الزبون", "على العميل $party")
                .replace("على الزبون نفسه", "على العميل $party")
                .replace("لنفس المورد", "للمورد $party")
                .replace("للمورد نفسه", "للمورد $party")
                .replace("لنفس الطرف", toParty)
                .replace("لنفس الشخص", toParty)
                .replace("من نفس العميل", "من العميل $party")
                .replace("من نفس المورد", "من المورد $party")
                .replace("من نفس الطرف", fromParty)
                .replace("على نفس العميل", "على العميل $party")
                .replace("على نفس المورد", "على المورد $party")
                .replace("على نفس الطرف", onParty)

            for (ref in SAME_PARTY_REFS) {
                if (expanded.contains(ref)) {
                    expanded = expanded.replace(ref, bareParty)
                }
            }
        }
        if (!context.activeCashBoxName.isNullOrBlank()) {
            val box = context.activeCashBoxName
            expanded = expanded
                .replace("من نفس الصندوق", "من صندوق $box")
                .replace("في نفس الصندوق", "في صندوق $box")
                .replace("لنفس الصندوق", "إلى صندوق $box")
                .replace("من نفس البنك", "من بنك $box")
            for (ref in SAME_BOX_REFS) {
                if (expanded.contains(ref)) {
                    expanded = expanded.replace(ref, box)
                }
            }
        }
        if (!context.activeProductName.isNullOrBlank()) {
            for (ref in SAME_PRODUCT_REFS) {
                if (expanded.contains(ref)) {
                    expanded = expanded.replace(ref, context.activeProductName)
                }
            }
        }
        return expanded
    }

    /**
     * Applies inferred context onto a parsed intent when the utterance uses pronouns
     * (e.g. "سجل عليه 200") or omits a context entity explicitly tracked from the prior turn.
     */
    fun applyContextFallback(
        intent: ParsedAccountingIntent,
        rawInput: String,
        context: AgentSessionContext
    ): ParsedAccountingIntent {
        val padded = " $rawInput "
        val isWarehouseTransfer = intent.action == "WAREHOUSE_TRANSFER"
        val mentionsTargetWarehousePronoun = isWarehouseTransfer && (
            padded.contains(" له ") || padded.contains(" إليه ") || padded.contains(" اليه ") ||
                padded.contains(" لنفس المخزن ") || padded.contains(" لنفس المستودع ")
            )

        val resolvedTargetWh = if (mentionsTargetWarehousePronoun &&
            intent.targetWarehouseName.isNullOrBlank() &&
            !context.activeWarehouseName.isNullOrBlank() &&
            !context.activeWarehouseName.equals(intent.warehouseName, ignoreCase = true)
        ) {
            context.activeWarehouseName
        } else {
            intent.targetWarehouseName
        }

        val mentionsPartyPronoun = !isWarehouseTransfer && (
            PRONOUN_PARTY_MARKERS.any { padded.contains(it) } ||
                rawInput.trim().startsWith("واخصم له") ||
                rawInput.trim().startsWith("وسجل له") ||
                rawInput.trim().startsWith("وسجل عليه")
            )

        val resolvedPartyName = when {
            !intent.partyName.isNullOrBlank() -> intent.partyName
            mentionsPartyPronoun && !context.activePartyName.isNullOrBlank() -> context.activePartyName
            else -> intent.partyName
        }
        val resolvedPartyType = intent.partyType ?: if (resolvedPartyName == context.activePartyName) context.activePartyType else null

        val isReportOrQuery = intent.action in listOf(
            "REPORT", "AUDIT", "FINANCIAL_STATEMENTS", "TRIAL_BALANCE",
            "INVENTORY_QUERY", "QUERY", "ADVICE", "CHAT", "QUESTION"
        )
        if (isReportOrQuery) {
            return intent.copy(
                partyName = resolvedPartyName,
                partyType = resolvedPartyType,
                targetWarehouseName = resolvedTargetWh
            )
        }

        return intent.copy(
            partyName = resolvedPartyName,
            partyType = resolvedPartyType,
            cashBoxName = intent.cashBoxName ?: context.activeCashBoxName,
            warehouseName = intent.warehouseName ?: context.activeWarehouseName,
            targetWarehouseName = resolvedTargetWh
        )
    }

    fun updateContext(
        current: AgentSessionContext,
        intent: ParsedAccountingIntent,
        resolvedPartyName: String? = null
    ): AgentSessionContext {
        if (intent.action in listOf("REPORT", "AUDIT", "FINANCIAL_STATEMENTS", "TRIAL_BALANCE", "INVENTORY_QUERY", "QUERY", "ADVICE")) {
            val reportParty = resolvedPartyName?.takeIf { it.isNotBlank() }
            return if (reportParty != null) {
                current.copy(activePartyName = reportParty, lastAction = intent.action)
            } else {
                current.copy(lastAction = intent.action)
            }
        }
        val nextParty = resolvedPartyName?.takeIf { it.isNotBlank() } ?: intent.partyName?.takeIf { it.isNotBlank() }
        val nextProd = intent.productItems.firstOrNull()?.productName?.takeIf { it.isNotBlank() }
            ?: intent.newName?.takeIf { it.isNotBlank() && (intent.entityOperation?.contains("PRODUCT") == true) }
        return current.copy(
            activeWarehouseName = intent.targetWarehouseName?.takeIf { it.isNotBlank() }
                ?: intent.warehouseName?.takeIf { it.isNotBlank() }
                ?: current.activeWarehouseName,
            activeCashBoxName = intent.targetCashBoxName?.takeIf { it.isNotBlank() }
                ?: intent.cashBoxName?.takeIf { it.isNotBlank() }
                ?: current.activeCashBoxName,
            activePartyName = nextParty ?: current.activePartyName,
            activePartyType = intent.partyType ?: if (nextParty != null) current.activePartyType else current.activePartyType,
            activeProductName = nextProd ?: current.activeProductName,
            activeIsCash = intent.isCash ?: current.activeIsCash,
            activeCurrency = intent.currency.takeIf { it.isNotBlank() } ?: current.activeCurrency,
            lastAction = intent.action.takeIf { it.isNotBlank() } ?: current.lastAction
        )
    }
}
