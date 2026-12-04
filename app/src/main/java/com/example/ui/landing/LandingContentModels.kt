package com.example.ui.landing

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.graphics.vector.ImageVector

enum class LandingDestination {
    DASHBOARD,
    AI_CHAT,
    VOICE_ENTRY
}

data class LandingDemoScenario(
    val id: String,
    val chipLabel: String,
    val voiceCommand: String,
    val operationType: String,
    val partyOrCategory: String,
    val cashBoxOrWarehouse: String,
    val amountDisplay: String,
    val debitLine: String,
    val creditLine: String,
    val instantImpact: String,
    val isPositive: Boolean
)

data class LandingMetricItem(
    val value: String,
    val label: String,
    val accentLabel: String
)

data class LandingBentoFeature(
    val id: String,
    val badge: String,
    val title: String,
    val description: String,
    val highlights: List<String>,
    val icon: ImageVector,
    val isWide: Boolean = false
)

data class LandingSecurityFeature(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

data class LandingStepItem(
    val stepNumber: String,
    val title: String,
    val description: String
)

data class LandingFaqItem(
    val id: String,
    val question: String,
    val answer: String
)

data class LandingReleaseNote(
    val versionTag: String,
    val title: String,
    val summary: String,
    val isCurrent: Boolean = false
)

object LandingContentRepository {

    val impactMetrics = listOf(
        LandingMetricItem("10x", "سرعة التسجيل", "بالصوت والذكاء"),
        LandingMetricItem("100%", "توازن القيد المزدوج", "تدقيق تلقائي"),
        LandingMetricItem("PDF & XLS", "تقارير احترافية", "تصدير بضغطة زر"),
        LandingMetricItem("AES-256", "تشفير وخصوصية", "تخزين محلي آمن")
    )

    val demoScenarios = listOf(
        LandingDemoScenario(
            id = "sale_cash",
            chipLabel = "فاتورة بيع كاش",
            voiceCommand = "بعت 5 أجهزة لابتوب لشركة النور بـ 12,500 كاش",
            operationType = "فاتورة مبيعات نقدية + خصم مخزني",
            partyOrCategory = "العميل: شركة النور للتجارة",
            cashBoxOrWarehouse = "الصندوق الرئيسي • المستودع العام",
            amountDisplay = "+ 12,500",
            debitLine = "مدين: الصندوق الرئيسي (12,500)",
            creditLine = "دائن: إيرادات المبيعات (12,500)",
            instantImpact = "تم خصم 5 وحدات من المخزون واحتساب مجمل الربح تلقائياً",
            isPositive = true
        ),
        LandingDemoScenario(
            id = "expense_rent",
            chipLabel = "مصروف تشغيلي",
            voiceCommand = "دفعت إيجار المكتب 3,000 من الصندوق الرئيسي",
            operationType = "سند صرف مصروفات",
            partyOrCategory = "البند: الإيجارات والمقرات",
            cashBoxOrWarehouse = "الصندوق الرئيسي",
            amountDisplay = "- 3,000",
            debitLine = "مدين: مصروف الإيجار (3,000)",
            creditLine = "دائن: الصندوق الرئيسي (3,000)",
            instantImpact = "تم تحديث الميزانية الشهرية لبند الإيجارات وإرسال تنبيه الحد المسموح",
            isPositive = false
        ),
        LandingDemoScenario(
            id = "customer_receipt",
            chipLabel = "تحصيل مديونية",
            voiceCommand = "استلمت دفعة 4,500 من العميل أحمد وسجلتها في البنك",
            operationType = "سند قبض عميل",
            partyOrCategory = "العميل: أحمد محمود",
            cashBoxOrWarehouse = "الحساب البنكي التجاري",
            amountDisplay = "+ 4,500",
            debitLine = "مدين: الحساب البنكي التجاري (4,500)",
            creditLine = "دائن: ذمم العملاء - أحمد (4,500)",
            instantImpact = "تم تخفيض رصيد العميل وتحديث كشف الحساب الفوري",
            isPositive = true
        )
    )

    val bentoFeatures = listOf(
        LandingBentoFeature(
            id = "ai_voice",
            badge = "الذكاء الاصطناعي • Gemini",
            title = "تحدث بالعامية أو الفصحى.. والباقي علينا",
            description = "مساعد محاسبي يفهم الأوامر الصوتية والنصية المتعددة في جملة واحدة، مع ذاكرة ذكية تتعلم قواعد عملك وتكتشف التعارضات قبل الحفظ.",
            highlights = listOf("أوامر صوتية فورية", "معالجة دفعات متعددة", "تدقيق ذاتي ذكي"),
            icon = Icons.Default.Mic,
            isWide = true
        ),
        LandingBentoFeature(
            id = "cash_double_entry",
            badge = "دقة مالية",
            title = "صناديق متعددة وقيد مزدوج آلي",
            description = "إدارة الصناديق النقدية والبنكية، التحويل بينها، الجرد والمطابقة، مع إنشاء قيود يومية متوازنة 100% خلف الكواليس.",
            highlights = listOf("عملات متعددة", "مطابقة وجرد فوري"),
            icon = Icons.Default.AccountBalanceWallet
        ),
        LandingBentoFeature(
            id = "sales_inventory",
            badge = "التجارة والمخزون",
            title = "مبيعات ومشتريات ومستودعات متكاملة",
            description = "فواتير احترافية، متابعة الكميات عبر عدة مستودعات، التحويل المخزني، وحساب تكلفة البضاعة ومجمل الربح لحظياً.",
            highlights = listOf("تتبع حركات الأصناف", "حساب صافي الربح"),
            icon = Icons.Default.Inventory2
        ),
        LandingBentoFeature(
            id = "reports_export",
            badge = "التقارير والتحليلات",
            title = "قوائم مالية ورسوم بيانية وتصدير فوري",
            description = "قائمة الدخل، الميزانية العمومية، وكشوف حسابات العملاء والموردين مع رسوم تفاعلية وتصدير أنيق إلى PDF و Excel.",
            highlights = listOf("PDF و Excel بضغطة", "رسوم تدفق نقدي"),
            icon = Icons.Default.Assessment
        ),
        LandingBentoFeature(
            id = "budgets_alerts",
            badge = "التخطيط والالتزام",
            title = "ميزانيات تقديرية وتنبيهات ذكية",
            description = "ضع سقفاً لكل بند مصروفات، راقب مدة كفاية السيولة (Cash Runway)، واستلم تذكيرات دورية للتحصيل والسداد.",
            highlights = listOf("تذكيرات مجدولة", "مؤشر الصحة المالية"),
            icon = Icons.Default.NotificationsActive
        )
    )

    val traditionalPainPoints = listOf(
        "ضياع الفواتير الورقية وصعوبة البحث عن عملية قديمة",
        "أخطاء الجمع اليدوي وعدم تطابق رصيد الصندوق الفعلي",
        "إضاعة ساعات طويلة في إعداد كشوف حسابات العملاء يدوياً",
        "برامج محاسبية معقدة تحتاج متخصصاً لفهم المدين والدائن"
    )

    val smartAccountantWins = listOf(
        "تسجيل صوتي أو نصي خلال 3 ثوانٍ مع أرشفة فورية وبحث ذكي",
        "محرك قيد مزدوج وتدقيق داخلي يمنع الأخطاء والتعارضات تلقائياً",
        "كشوف حسابات وتقارير PDF و Excel جاهزة للمشاركة بلمسة واحدة",
        "مصمم لغير المحاسبين بواجهة عربية حديثة ومساعد Gemini الذكي"
    )

    val securityFeatures = listOf(
        LandingSecurityFeature(
            title = "تخزين محلي خاص بك 100%",
            subtitle = "تُحفظ دفاترك وبياناتك في قاعدة بيانات آمنة على جهازك لتعمل بسرعة فائقة حتى بدون إنترنت.",
            icon = Icons.Default.Shield
        ),
        LandingSecurityFeature(
            title = "قفل البصمة والتعرف على الوجه",
            subtitle = "حماية بيومترية فورية عند فتح التطبيق أو العودة من الخلفية لضمان سرية أرقامك المالية.",
            icon = Icons.Default.Fingerprint
        ),
        LandingSecurityFeature(
            title = "نسخ احتياطي مشفّر بـ AES-256",
            subtitle = "جدولة تلقائية للنسخ الاحتياطي وتصدير واستعادة آمنة محمية بكلمة مرور قوية.",
            icon = Icons.Default.Backup
        )
    )

    val quickStartSteps = listOf(
        LandingStepItem(
            stepNumber = "01",
            title = "اضبط صندوقك وعملتك",
            description = "أنشئ الصندوق الرئيسي أو البنك واختر عملتك الافتراضية خلال ثوانٍ."
        ),
        LandingStepItem(
            stepNumber = "02",
            title = "تحدث أو اكتب عملياتك",
            description = "استخدم الميكروفون أو المحادثة الذكية لتسجيل الفواتير والمصروفات والديون دفعة واحدة."
        ),
        LandingStepItem(
            stepNumber = "03",
            title = "راقب أرباحك وصدّر تقاريرك",
            description = "تابع مؤشر الصحة المالية، التدفق النقدي، وصدّر تقارير PDF و Excel فوراً."
        )
    )

    val faqItems = listOf(
        LandingFaqItem(
            id = "faq_experience",
            question = "هل أحتاج خبرة محاسبية لاستخدام التطبيق؟",
            answer = "إطلاقاً! صُمم «محاسب AI» بلغة عربية واضحة وبسيطة، بينما يتولى النظام إنشاء القيود المزدوجة ومطابقة الصناديق والمخزون تلقائياً."
        ),
        LandingFaqItem(
            id = "faq_offline",
            question = "هل يعمل التطبيق بدون اتصال بالإنترنت؟",
            answer = "نعم، جميع عملياتك اليومية، الصناديق، الفواتير، المخزون، والتقارير تعمل محلياً بكفاءة كاملة بدون إنترنت، مع محرك معالجة لغة محلي ذكي بجانب دعم Gemini."
        ),
        LandingFaqItem(
            id = "faq_security",
            question = "كيف أضمن عدم فقدان بياناتي المالية؟",
            answer = "يوفر التطبيق نظام نسخ احتياطي محلي مشفّر بتقنية AES-256 مع إمكانية الجدولة التلقائية، بالإضافة إلى قفل البصمة والوجه."
        ),
        LandingFaqItem(
            id = "faq_multi",
            question = "هل يدعم تعدد العملات والمستودعات؟",
            answer = "نعم، يمكنك إدارة عدة صناديق بعملات مختلفة مع أسعار الصرف، بالإضافة إلى تتبع المخزون والتحويل بين عدة مستودعات بسهولة."
        )
    )

    private val impactMetricsEn = listOf(
        LandingMetricItem("10x", "Faster Entry", "Voice & AI Powered"),
        LandingMetricItem("100%", "Double-Entry Balance", "Automated Audit"),
        LandingMetricItem("PDF & XLS", "Pro Reports", "One-Tap Export"),
        LandingMetricItem("AES-256", "Encrypted & Private", "Secure Local Storage")
    )

    private val demoScenariosEn = listOf(
        LandingDemoScenario(
            id = "sale_cash",
            chipLabel = "Cash Sales Invoice",
            voiceCommand = "Sold 5 laptops to Al-Noor Co for 12,500 cash",
            operationType = "Cash Sales Invoice + Stock Deduction",
            partyOrCategory = "Customer: Al-Noor Trading Co.",
            cashBoxOrWarehouse = "Main Cash Box • Main Warehouse",
            amountDisplay = "+ 12,500",
            debitLine = "Debit: Main Cash Box (12,500)",
            creditLine = "Credit: Sales Revenue (12,500)",
            instantImpact = "Deducted 5 units from inventory and calculated gross profit automatically",
            isPositive = true
        ),
        LandingDemoScenario(
            id = "expense_rent",
            chipLabel = "Operating Expense",
            voiceCommand = "Paid office rent 3,000 from Main Cash Box",
            operationType = "Expense Payment Voucher",
            partyOrCategory = "Category: Office Rent & Facilities",
            cashBoxOrWarehouse = "Main Cash Box",
            amountDisplay = "- 3,000",
            debitLine = "Debit: Rent Expense (3,000)",
            creditLine = "Credit: Main Cash Box (3,000)",
            instantImpact = "Updated monthly rent budget tracker and checked spending threshold",
            isPositive = false
        ),
        LandingDemoScenario(
            id = "customer_receipt",
            chipLabel = "Debt Collection",
            voiceCommand = "Received payment 4,500 from Ahmed to Bank Account",
            operationType = "Customer Receipt Voucher",
            partyOrCategory = "Customer: Ahmed Mahmoud",
            cashBoxOrWarehouse = "Business Bank Account",
            amountDisplay = "+ 4,500",
            debitLine = "Debit: Business Bank Account (4,500)",
            creditLine = "Credit: Accounts Receivable - Ahmed (4,500)",
            instantImpact = "Reduced customer balance and updated live account statement",
            isPositive = true
        )
    )

    private val bentoFeaturesEn = listOf(
        LandingBentoFeature(
            id = "ai_voice",
            badge = "AI Engine • Gemini",
            title = "Speak naturally in Arabic or English.. we handle the books",
            description = "An accounting assistant that understands voice and multi-item text commands in one sentence, learns your business rules, and catches conflicts before saving.",
            highlights = listOf("Instant Voice Entry", "Batch Processing", "Smart Self-Audit"),
            icon = Icons.Default.Mic,
            isWide = true
        ),
        LandingBentoFeature(
            id = "cash_double_entry",
            badge = "Financial Accuracy",
            title = "Multi-Cash Boxes & Automated Double-Entry",
            description = "Manage cash registers and bank accounts, transfer funds, reconcile balances, and generate 100% balanced journal entries behind the scenes.",
            highlights = listOf("Multi-Currency", "Instant Reconciliation"),
            icon = Icons.Default.AccountBalanceWallet
        ),
        LandingBentoFeature(
            id = "sales_inventory",
            badge = "Trade & Stock",
            title = "Integrated Sales, Purchases & Warehouses",
            description = "Professional invoices with paper Ref #, multi-warehouse stock tracking, stock transfers, and real-time cost & profit calculation.",
            highlights = listOf("Stock Movement Logs", "Real-Time Profit"),
            icon = Icons.Default.Inventory2
        ),
        LandingBentoFeature(
            id = "reports_export",
            badge = "Reports & Analytics",
            title = "Financial Statements, Charts & Instant Export",
            description = "Income statement, balance sheet, vouchers register, and customer/supplier statements with interactive charts and crisp PDF & Excel exports.",
            highlights = listOf("1-Tap PDF & Excel", "Cash Flow Charts"),
            icon = Icons.Default.Assessment
        ),
        LandingBentoFeature(
            id = "budgets_alerts",
            badge = "Planning & Alerts",
            title = "Expense Budgets & Smart Reminders",
            description = "Set limits per expense category, monitor your Cash Runway, and receive scheduled collection and payment reminders.",
            highlights = listOf("Scheduled Reminders", "Financial Health Score"),
            icon = Icons.Default.NotificationsActive
        )
    )

    private val traditionalPainPointsEn = listOf(
        "Lost paper vouchers and painful searches for old transactions",
        "Manual calculation errors and cash register mismatches",
        "Hours wasted preparing customer statements manually",
        "Complex legacy software requiring an accountant for debits & credits"
    )

    private val smartAccountantWinsEn = listOf(
        "3-second voice or text logging with instant archiving and paper Ref # search",
        "Double-entry engine and internal audit preventing conflicts automatically",
        "Share-ready customer statements, voucher registers, PDF & Excel in one tap",
        "Built for business owners in Arabic & English with Gemini AI assistance"
    )

    private val securityFeaturesEn = listOf(
        LandingSecurityFeature(
            title = "100% Private Local Storage",
            subtitle = "Your ledgers stay on your device in an ultra-fast database that works seamlessly even offline.",
            icon = Icons.Default.Shield
        ),
        LandingSecurityFeature(
            title = "Biometric Fingerprint & Face Lock",
            subtitle = "Instant biometric protection on launch and resume so your financial numbers stay private.",
            icon = Icons.Default.Fingerprint
        ),
        LandingSecurityFeature(
            title = "AES-256 Encrypted Backups",
            subtitle = "Automated scheduled backups plus passphrase-protected export and restore.",
            icon = Icons.Default.Backup
        )
    )

    private val quickStartStepsEn = listOf(
        LandingStepItem(
            stepNumber = "01",
            title = "Set Your Cash Box & Currency",
            description = "Create your main cash register or bank account and pick your base currency in seconds."
        ),
        LandingStepItem(
            stepNumber = "02",
            title = "Speak or Type Transactions",
            description = "Use your microphone or AI chat to log invoices, vouchers, expenses, and debts in one go."
        ),
        LandingStepItem(
            stepNumber = "03",
            title = "Track Profit & Export Reports",
            description = "Monitor your Financial Health score, cash flow, and export PDF & Excel reports anytime."
        )
    )

    private val faqItemsEn = listOf(
        LandingFaqItem(
            id = "faq_experience",
            question = "Do I need an accounting background to use this app?",
            answer = "Not at all! Mohaseb AI is designed in clear everyday language (Arabic & English) while handling double-entry bookkeeping, cash reconciliation, and stock math automatically."
        ),
        LandingFaqItem(
            id = "faq_offline",
            question = "Does it work without an internet connection?",
            answer = "Yes! All daily entries, cash boxes, invoices, warehouses, vouchers, and reports run locally offline with a built-in local parser alongside optional Gemini AI."
        ),
        LandingFaqItem(
            id = "faq_security",
            question = "How is my financial data kept safe?",
            answer = "The app includes AES-256 encrypted local backups with scheduled automation, plus biometric fingerprint and face lock."
        ),
        LandingFaqItem(
            id = "faq_multi",
            question = "Does it support multiple currencies and warehouses?",
            answer = "Yes, you can manage cash boxes in different currencies with exchange rates, track stock across multiple warehouses, and log paper reference numbers."
        )
    )

    fun impactMetrics(isEnglish: Boolean): List<LandingMetricItem> =
        if (isEnglish) impactMetricsEn else impactMetrics

    fun demoScenarios(isEnglish: Boolean): List<LandingDemoScenario> =
        if (isEnglish) demoScenariosEn else demoScenarios

    fun bentoFeatures(isEnglish: Boolean): List<LandingBentoFeature> =
        if (isEnglish) bentoFeaturesEn else bentoFeatures

    fun traditionalPainPoints(isEnglish: Boolean): List<String> =
        if (isEnglish) traditionalPainPointsEn else traditionalPainPoints

    fun smartAccountantWins(isEnglish: Boolean): List<String> =
        if (isEnglish) smartAccountantWinsEn else smartAccountantWins

    fun securityFeatures(isEnglish: Boolean): List<LandingSecurityFeature> =
        if (isEnglish) securityFeaturesEn else securityFeatures

    fun quickStartSteps(isEnglish: Boolean): List<LandingStepItem> =
        if (isEnglish) quickStartStepsEn else quickStartSteps

    private val releaseHistoryAr = listOf(
        LandingReleaseNote(
            versionTag = "v0.4.0",
            title = "الهوية الجديدة محاسب AI وترقية الوكيل الذكي",
            summary = "تحديث الاسم والأيقونة إلى محاسب AI، ترقية معالج الدفعات السياقي وفهم العامية، وتوقيع حزم APK / AAB تلقائياً.",
            isCurrent = true
        ),
        LandingReleaseNote(
            versionTag = "v0.3.2",
            title = "الإصدارات التلقائية وصفحة المطور والأذونات",
            summary = "إضافة صفحة من نحن، الفحص التلقائي لتحديثات GitHub، وضبط الريال اليمني وإذن الميكروفون الذكي."
        ),
        LandingReleaseNote(
            versionTag = "v0.3.0",
            title = "المحرك المحاسبي المزدوج والمستودعات",
            summary = "القيد المزدوج الآلي، تعدد الصناديق والعملات، إدارة المخزون والفواتير، وتصدير تقارير PDF و Excel."
        )
    )

    private val releaseHistoryEn = listOf(
        LandingReleaseNote(
            versionTag = "v0.4.0",
            title = "Mohaseb AI Rebrand & Smart Agent Upgrade",
            summary = "New Mohaseb AI identity & icon, contextual multi-command batch engine, Arabic/English NLP, and automated APK/AAB releases.",
            isCurrent = true
        ),
        LandingReleaseNote(
            versionTag = "v0.3.2",
            title = "Auto Releases, Developer Hub & Permissions",
            summary = "Added About Us & Developer screen, automatic GitHub release check, YER defaults, and smart microphone permission flow."
        ),
        LandingReleaseNote(
            versionTag = "v0.3.0",
            title = "Double-Entry Engine & Multi-Warehouse",
            summary = "Automated double-entry bookkeeping, multi-currency cash boxes, inventory invoices, and pro PDF & Excel exports."
        )
    )

    fun faqItems(isEnglish: Boolean): List<LandingFaqItem> =
        if (isEnglish) faqItemsEn else faqItems

    fun releaseHistory(isEnglish: Boolean): List<LandingReleaseNote> =
        if (isEnglish) releaseHistoryEn else releaseHistoryAr
}
