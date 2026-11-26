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
            answer = "إطلاقاً! صُمم «محاسبي الذكي» بلغة عربية واضحة وبسيطة، بينما يتولى النظام إنشاء القيود المزدوجة ومطابقة الصناديق والمخزون تلقائياً."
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
}
