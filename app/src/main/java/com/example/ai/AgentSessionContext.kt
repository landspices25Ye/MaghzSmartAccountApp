package com.example.ai

import com.example.data.model.PartyType

data class PendingClarificationState(
    val originalInput: String,
    val partialIntent: ParsedAccountingIntent,
    val promptQuestion: String
)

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
    val pinnedWarehouseName: String? = null,
    val pinnedCashBoxName: String? = null,
    val pendingClarification: PendingClarificationState? = null,
    val lastAction: String? = null
) {
    fun toPromptSummary(): String {
        val parts = mutableListOf<String>()
        val effWh = pinnedWarehouseName ?: activeWarehouseName
        val effBox = pinnedCashBoxName ?: activeCashBoxName
        if (!effWh.isNullOrBlank()) {
            parts.add(if (pinnedWarehouseName != null) "المخزن المعتمد للجلسة: $effWh" else "آخر مخزن مستخدم: $effWh")
        }
        if (!effBox.isNullOrBlank()) {
            parts.add(if (pinnedCashBoxName != null) "الصندوق المعتمد للجلسة: $effBox" else "آخر صندوق/بنك مستخدم: $effBox")
        }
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
        if (pendingClarification != null) {
            parts.add("يوجد سؤال توضيحي معلق للعملية السابقة: '${pendingClarification.originalInput}'")
        }
        return if (parts.isEmpty()) "" else "سياق الجلسة الحالي: ${parts.joinToString(" | ")}"
    }
}

object SessionContextResolver {

    private val SAME_WAREHOUSE_REFS = listOf(
        "نفس المخزن", "المخزن نفسه", "نفس المستودع", "المستودع نفسه", "بنفس المخزن", "بنفس المستودع"
    )
    private val SAME_PARTY_REFS = listOf(
        "نفس العميل", "العميل نفسه", "نفس المورد", "المورد نفسه", "نفس الزبون", "الزبون نفسه", "نفس الشخص", "نفس الطرف"
    )
    private val SAME_BOX_REFS = listOf(
        "نفس الصندوق", "الصندوق نفسه", "نفس البنك", "البنك نفسه", "نفس الخزينة", "الخزينة نفسها", "نفس الخزينه"
    )
    private val SAME_PRODUCT_REFS = listOf(
        "نفس الصنف", "الصنف نفسه", "نفس المنتج", "المنتج نفسه", "نفس البضاعة", "نفس البضاعه"
    )
    private val PRONOUN_PARTY_BOUNDARY_REGEX = Regex(
        """(?<![\p{L}])(?:له|عليه|منه|إليه|اليه|معه|لها|عليها|منها|إليها|اليها)(?![\p{L}])"""
    )
    private val PRONOUN_PARTY_PHRASES = listOf(
        "عند نفس", "اخصم له", "أخصم له", "اضف له", "أضف له", "سجل له", "سجل عليه",
        "سددت له", "سدد له", "دفعت له", "ادفع له", "اعطيته", "أعطيته",
        "قبضت منه", "استلمت منه", "حصلت منه", "بعت له", "اشتريت منه",
        "رصيده", "رصيدها", "حسابه", "حسابها", "كشف حسابه", "كشفه",
        "فواتيره", "فواتيرها", "مبيعاته", "مبيعاتها", "مشترياته", "مشترياتها",
        "حركاته", "حركته", "معاملاته", "سنداته", "مديونيته", "ديونه",
        "لهذا العميل", "لهذا المورد", "لهذا الطرف", "لهذه الجهة",
        "for him", "from him", "to him", "for her", "from her", "to her",
        "his balance", "her balance", "his statement", "his account", "his invoices",
        "same customer", "same client", "same supplier", "same vendor", "same party"
    )

    /**
     * Rewrites explicit Arabic & English context/anaphora markers ("نفس العميل", "رصيده", "same warehouse", etc.)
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
                .replace("من نفس المستودع", "من $wh")
                .replace("من المخزن نفسه", "من $wh")
                .replace("بالمخزن نفسه", "في $wh")
                .replace(Regex("""\b(?:in|from|at|into|to)\s+the\s+same\s+warehouse\b""", RegexOption.IGNORE_CASE)) { m ->
                    val prep = m.value.substringBefore(" ")
                    "$prep $wh"
                }
                .replace(Regex("""\bsame\s+warehouse\b""", RegexOption.IGNORE_CASE), wh)
            for (ref in SAME_WAREHOUSE_REFS) {
                if (expanded.contains(ref)) {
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
                .replace("لهذا العميل", "للعميل $party")
                .replace("لهذا المورد", "للمورد $party")
                .replace("لهذا الطرف", toParty)
                .replace("من نفس العميل", "من العميل $party")
                .replace("من نفس المورد", "من المورد $party")
                .replace("من نفس الطرف", fromParty)
                .replace("على نفس العميل", "على العميل $party")
                .replace("على نفس المورد", "على المورد $party")
                .replace("على نفس الطرف", onParty)
                // Possessive Arabic party forms
                .replace("كشف حسابه", "كشف حساب $bareParty")
                .replace("كشف حسابها", "كشف حساب $bareParty")
                .replace(Regex("""(?<![\p{L}])كشفه(?![\p{L}])"""), "كشف حساب $bareParty")
                .replace(Regex("""(?<![\p{L}])حسابه(?![\p{L}])"""), "كشف حساب $bareParty")
                .replace(Regex("""(?<![\p{L}])حسابها(?![\p{L}])"""), "كشف حساب $bareParty")
                .replace(Regex("""(?<![\p{L}])رصيده(?![\p{L}])"""), "رصيد $bareParty")
                .replace(Regex("""(?<![\p{L}])رصيدها(?![\p{L}])"""), "رصيد $bareParty")
                .replace(Regex("""(?<![\p{L}])فواتيره(?![\p{L}])"""), "فواتير $bareParty")
                .replace(Regex("""(?<![\p{L}])فواتيرها(?![\p{L}])"""), "فواتير $bareParty")
                .replace(Regex("""(?<![\p{L}])مبيعاته(?![\p{L}])"""), "مبيعات $bareParty")
                .replace(Regex("""(?<![\p{L}])مبيعاتها(?![\p{L}])"""), "مبيعات $bareParty")
                .replace(Regex("""(?<![\p{L}])مشترياته(?![\p{L}])"""), "مشتريات $bareParty")
                .replace(Regex("""(?<![\p{L}])مشترياتها(?![\p{L}])"""), "مشتريات $bareParty")
                .replace(Regex("""(?<![\p{L}])حركاته(?![\p{L}])"""), "حركات $bareParty")
                .replace(Regex("""(?<![\p{L}])حركته(?![\p{L}])"""), "حركات $bareParty")
                .replace(Regex("""(?<![\p{L}])معاملاته(?![\p{L}])"""), "معاملات $bareParty")
                .replace(Regex("""(?<![\p{L}])سنداته(?![\p{L}])"""), "سندات $bareParty")
                .replace(Regex("""(?<![\p{L}])ديونه(?![\p{L}])"""), "ديون $bareParty")
                .replace(Regex("""(?<![\p{L}])مديونيته(?![\p{L}])"""), "مديونية $bareParty")
                // English possessives & anaphora
                .replace(Regex("""\b(?:his|her)\s+statement\b""", RegexOption.IGNORE_CASE), "statement for $party")
                .replace(Regex("""\b(?:his|her)\s+account\b""", RegexOption.IGNORE_CASE), "account for $party")
                .replace(Regex("""\b(?:his|her)\s+balance\b""", RegexOption.IGNORE_CASE), "balance for $party")
                .replace(Regex("""\b(?:his|her)\s+invoices\b""", RegexOption.IGNORE_CASE), "invoices for $party")
                .replace(Regex("""\bfor\s+(?:the\s+)?same\s+(?:customer|client)\b""", RegexOption.IGNORE_CASE), "for customer $party")
                .replace(Regex("""\b(?:for|from)\s+(?:the\s+)?same\s+(?:supplier|vendor)\b""", RegexOption.IGNORE_CASE)) { m ->
                    val prep = m.value.substringBefore(" ")
                    "$prep supplier $party"
                }
                .replace(Regex("""\bfor\s+(?:him|her)\b""", RegexOption.IGNORE_CASE), "for $party")
                .replace(Regex("""\bfrom\s+(?:him|her)\b""", RegexOption.IGNORE_CASE), "from $party")
                .replace(Regex("""\bto\s+(?:him|her)\b""", RegexOption.IGNORE_CASE), "to $party")
                .replace(Regex("""\bthe\s+same\s+(?:customer|client|supplier|vendor|party)\b""", RegexOption.IGNORE_CASE), bareParty)
                .replace(Regex("""\bsame\s+(?:customer|client|supplier|vendor|party)\b""", RegexOption.IGNORE_CASE), bareParty)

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
                .replace(Regex("""\bfrom\s+(?:the\s+)?same\s+(?:cash\s*box|box|bank)\b""", RegexOption.IGNORE_CASE), "from $box")
                .replace(Regex("""\bsame\s+(?:cash\s*box|box|bank)\b""", RegexOption.IGNORE_CASE), box)
            for (ref in SAME_BOX_REFS) {
                if (expanded.contains(ref)) {
                    expanded = expanded.replace(ref, box)
                }
            }
        }
        if (!context.activeProductName.isNullOrBlank()) {
            val prod = context.activeProductName
            expanded = expanded
                .replace(Regex("""(?<![\p{L}])سعره(?![\p{L}])"""), "سعر $prod")
                .replace(Regex("""(?<![\p{L}])كميته(?![\p{L}])"""), "كمية $prod")
                .replace(Regex("""\bthe\s+same\s+(?:product|item)\b""", RegexOption.IGNORE_CASE), prod)
                .replace(Regex("""\bsame\s+(?:product|item)\b""", RegexOption.IGNORE_CASE), prod)
            for (ref in SAME_PRODUCT_REFS) {
                if (expanded.contains(ref)) {
                    expanded = expanded.replace(ref, prod)
                }
            }
        }
        return expanded
    }

    /**
     * Applies inferred context onto a parsed intent when the utterance uses pronouns
     * (e.g. "سجل عليه 200", "كم رصيده") or omits a context entity tracked/pinned in the session.
     */
    fun applyContextFallback(
        intent: ParsedAccountingIntent,
        rawInput: String,
        context: AgentSessionContext
    ): ParsedAccountingIntent {
        val padded = " ${rawInput.trim()} "
        val normRaw = AccountingTaxonomy.normalizeForMatching(rawInput)
        val isWarehouseTransfer = intent.action == "WAREHOUSE_TRANSFER"
        val mentionsTargetWarehousePronoun = isWarehouseTransfer && (
            padded.contains(" له ") || padded.contains(" إليه ") || padded.contains(" اليه ") ||
                padded.contains(" لنفس المخزن ") || padded.contains(" لنفس المستودع ") ||
                normRaw.contains("to him") || normRaw.contains("to same warehouse")
            )

        val resolvedTargetWh = if (mentionsTargetWarehousePronoun &&
            intent.targetWarehouseName.isNullOrBlank() &&
            !context.activeWarehouseName.isNullOrBlank() &&
            !AccountingTaxonomy.normalizedEquals(context.activeWarehouseName, intent.warehouseName)
        ) {
            context.activeWarehouseName
        } else {
            intent.targetWarehouseName
        }

        val mentionsPartyPronoun = !isWarehouseTransfer && (
            PRONOUN_PARTY_BOUNDARY_REGEX.containsMatchIn(rawInput) ||
                PRONOUN_PARTY_PHRASES.any { normRaw.contains(AccountingTaxonomy.normalizeForMatching(it)) } ||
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

        val effectiveCashBox = when {
            intent.isCashBoxExplicit && !intent.cashBoxName.isNullOrBlank() -> intent.cashBoxName
            !context.pinnedCashBoxName.isNullOrBlank() -> context.pinnedCashBoxName
            !intent.cashBoxName.isNullOrBlank() -> intent.cashBoxName
            else -> context.activeCashBoxName
        }

        val effectiveWarehouse = when {
            intent.isWarehouseExplicit && !intent.warehouseName.isNullOrBlank() -> intent.warehouseName
            !context.pinnedWarehouseName.isNullOrBlank() -> context.pinnedWarehouseName
            !intent.warehouseName.isNullOrBlank() -> intent.warehouseName
            else -> context.activeWarehouseName
        }

        return intent.copy(
            partyName = resolvedPartyName,
            partyType = resolvedPartyType,
            cashBoxName = effectiveCashBox,
            warehouseName = effectiveWarehouse,
            targetWarehouseName = resolvedTargetWh
        )
    }

    fun updateContext(
        current: AgentSessionContext,
        intent: ParsedAccountingIntent,
        resolvedPartyName: String? = null
    ): AgentSessionContext {
        if (intent.action == "QUESTION") {
            return current.copy(lastAction = intent.action)
        }
        if (intent.action in listOf("REPORT", "AUDIT", "FINANCIAL_STATEMENTS", "TRIAL_BALANCE", "INVENTORY_QUERY", "QUERY", "ADVICE")) {
            val reportParty = resolvedPartyName?.takeIf { it.isNotBlank() }
                ?: intent.partyName?.takeIf { it.isNotBlank() }
            val reportProd = intent.productItems.firstOrNull()?.productName?.takeIf { it.isNotBlank() }
            return current.copy(
                activePartyName = reportParty ?: current.activePartyName,
                activeProductName = reportProd ?: current.activeProductName,
                activeWarehouseName = intent.warehouseName?.takeIf { it.isNotBlank() && intent.isWarehouseExplicit }
                    ?: current.activeWarehouseName,
                lastAction = intent.action
            )
        }

        val nextPinnedWh = when (intent.entityOperation) {
            "PIN_SESSION_WAREHOUSE", "SET_DEFAULT_WAREHOUSE" ->
                intent.warehouseName?.takeIf { it.isNotBlank() } ?: current.pinnedWarehouseName
            "UNPIN_SESSION_CONTEXT" -> null
            else -> current.pinnedWarehouseName
        }
        val nextPinnedBox = when (intent.entityOperation) {
            "PIN_SESSION_CASH_BOX", "SET_DEFAULT_CASH_BOX" ->
                intent.cashBoxName?.takeIf { it.isNotBlank() } ?: current.pinnedCashBoxName
            "UNPIN_SESSION_CONTEXT" -> null
            else -> current.pinnedCashBoxName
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
            pinnedWarehouseName = nextPinnedWh,
            pinnedCashBoxName = nextPinnedBox,
            pendingClarification = null,
            lastAction = intent.action.takeIf { it.isNotBlank() } ?: current.lastAction
        )
    }
}
