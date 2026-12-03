package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.AccountCategory
import com.example.data.model.AiChatMessageEntity
import com.example.data.model.AiChatSessionEntity
import com.example.data.model.AiMemoryFact
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.InventoryMovement
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineItem
import com.example.data.model.JournalEntry
import com.example.data.model.JournalLineItem
import com.example.data.model.Party
import com.example.data.model.Product
import com.example.data.model.ReportTemplate
import com.example.data.model.TransactionRecord
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        CashBox::class,
        Party::class,
        TransactionRecord::class,
        ReportTemplate::class,
        AppCurrency::class,
        ExpenseCategory::class,
        AiMemoryFact::class,
        AiChatSessionEntity::class,
        AiChatMessageEntity::class,
        JournalEntry::class,
        JournalLineItem::class,
        Product::class,
        InventoryMovement::class,
        Warehouse::class,
        WarehouseStock::class,
        Invoice::class,
        InvoiceLineItem::class
    ],
    version = 10,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cashBoxDao(): CashBoxDao
    abstract fun partyDao(): PartyDao
    abstract fun transactionDao(): TransactionDao
    abstract fun reportTemplateDao(): ReportTemplateDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun expenseCategoryDao(): ExpenseCategoryDao
    abstract fun aiMemoryDao(): AiMemoryDao
    abstract fun aiChatSessionDao(): AiChatSessionDao
    abstract fun aiChatMessageDao(): AiChatMessageDao
    abstract fun journalEntryDao(): JournalEntryDao
    abstract fun productDao(): ProductDao
    abstract fun inventoryMovementDao(): InventoryMovementDao
    abstract fun warehouseDao(): WarehouseDao
    abstract fun warehouseStockDao(): WarehouseStockDao
    abstract fun invoiceDao(): InvoiceDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN invoiceId INTEGER")
                db.execSQL("ALTER TABLE inventory_movements ADD COLUMN warehouseId INTEGER")
                db.execSQL("ALTER TABLE inventory_movements ADD COLUMN warehouseName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE inventory_movements ADD COLUMN targetWarehouseId INTEGER")
                db.execSQL("ALTER TABLE inventory_movements ADD COLUMN targetWarehouseName TEXT")
                db.execSQL("ALTER TABLE inventory_movements ADD COLUMN invoiceId INTEGER")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `warehouses` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `location` TEXT NOT NULL,
                        `managerName` TEXT NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `warehouse_stocks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `warehouseId` INTEGER NOT NULL,
                        `productId` INTEGER NOT NULL,
                        `quantity` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_warehouse_stocks_warehouseId_productId` ON `warehouse_stocks` (`warehouseId`, `productId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_warehouse_stocks_productId` ON `warehouse_stocks` (`productId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `invoices` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `invoiceNumber` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `partyId` INTEGER,
                        `partyName` TEXT,
                        `warehouseId` INTEGER NOT NULL,
                        `warehouseName` TEXT NOT NULL,
                        `cashBoxId` INTEGER,
                        `subtotal` REAL NOT NULL,
                        `discount` REAL NOT NULL,
                        `totalAmount` REAL NOT NULL,
                        `paidAmount` REAL NOT NULL,
                        `remainingAmount` REAL NOT NULL,
                        `paymentStatus` TEXT NOT NULL,
                        `totalCostOfGoods` REAL NOT NULL,
                        `transactionId` INTEGER,
                        `note` TEXT NOT NULL,
                        `isAiGenerated` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_invoices_invoiceNumber` ON `invoices` (`invoiceNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_invoices_transactionId` ON `invoices` (`transactionId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `invoice_line_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `invoiceId` INTEGER NOT NULL,
                        `productId` INTEGER NOT NULL,
                        `productName` TEXT NOT NULL,
                        `unit` TEXT NOT NULL,
                        `quantity` REAL NOT NULL,
                        `unitPrice` REAL NOT NULL,
                        `costPriceAtTime` REAL NOT NULL,
                        `lineTotal` REAL NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_invoice_line_items_invoiceId` ON `invoice_line_items` (`invoiceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_invoice_line_items_productId` ON `invoice_line_items` (`productId`)")

                val now = System.currentTimeMillis()
                db.execSQL(
                    "INSERT INTO warehouses (name, location, managerName, isDefault, note, createdAt) VALUES ('المخزن الرئيسي', 'المقر الرئيسي', '', 1, 'المستودع الافتراضي الأساسي', $now)"
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO warehouse_stocks (warehouseId, productId, quantity, updatedAt)
                    SELECT (SELECT id FROM warehouses WHERE isDefault = 1 LIMIT 1), id, quantity, $now FROM products
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_chat_sessions` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `lastMessagePreview` TEXT NOT NULL,
                        `messageCount` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `ai_chat_messages` ADD COLUMN `sessionId` TEXT NOT NULL DEFAULT 'legacy_default'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_messages_sessionId` ON `ai_chat_messages` (`sessionId`)")

                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `ai_chat_sessions` (`id`, `title`, `lastMessagePreview`, `messageCount`, `createdAt`, `updatedAt`, `isPinned`)
                    SELECT
                        'legacy_default',
                        COALESCE(
                            (SELECT SUBSTR(TRIM(text), 1, 36) FROM `ai_chat_messages` WHERE isUser = 1 ORDER BY timestamp ASC LIMIT 1),
                            'المحادثة السابقة'
                        ),
                        COALESCE(
                            (SELECT SUBSTR(TRIM(text), 1, 80) FROM `ai_chat_messages` ORDER BY timestamp DESC LIMIT 1),
                            ''
                        ),
                        (SELECT COUNT(*) FROM `ai_chat_messages`),
                        (SELECT MIN(timestamp) FROM `ai_chat_messages`),
                        (SELECT MAX(timestamp) FROM `ai_chat_messages`),
                        0
                    WHERE EXISTS (SELECT 1 FROM `ai_chat_messages`)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `referenceNumber` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `invoices` ADD COLUMN `referenceNumber` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_referenceNumber` ON `transactions` (`referenceNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_invoices_referenceNumber` ON `invoices` (`referenceNumber`)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "smart_accountant.db"
                )
                    .addMigrations(MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                val database = getInstance(context)
                                database.cashBoxDao().insert(
                                    CashBox(
                                        name = "الصندوق الرئيسي",
                                        balance = 0.0,
                                        isDefault = true,
                                        note = "الصندوق النقدي الأساسي"
                                    )
                                )

                                val defaultWarehouseId = database.warehouseDao().insert(
                                    Warehouse(
                                        name = "المخزن الرئيسي",
                                        location = "المقر الرئيسي",
                                        isDefault = true,
                                        note = "المستودع الافتراضي الأساسي"
                                    )
                                )

                                // Seed Currencies
                                val defaultCurrencies = listOf(
                                    AppCurrency(code = "YER", name = "ريال يمني", symbol = "ر.ي", isDefault = true),
                                    AppCurrency(code = "SAR", name = "ريال سعودي", symbol = "ر.س", isDefault = false),
                                    AppCurrency(code = "USD", name = "دولار أمريكي", symbol = "$", isDefault = false),
                                    AppCurrency(code = "EGP", name = "جنيه مصري", symbol = "ج.م", isDefault = false),
                                    AppCurrency(code = "AED", name = "درهم إماراتي", symbol = "د.إ", isDefault = false),
                                    AppCurrency(code = "KWD", name = "دينار كويتي", symbol = "د.ك", isDefault = false),
                                    AppCurrency(code = "QAR", name = "ريال قطري", symbol = "ر.ق", isDefault = false),
                                    AppCurrency(code = "OMR", name = "ريال عماني", symbol = "ر.ع", isDefault = false),
                                    AppCurrency(code = "EUR", name = "يورو", symbol = "€", isDefault = false)
                                )
                                defaultCurrencies.forEach { database.currencyDao().insert(it) }

                                // Seed Expense Categories
                                val defaultCategories = listOf(
                                    ExpenseCategory(name = "إيجار", iconTag = "home", note = "إيجار محلات وسكن ومستودعات"),
                                    ExpenseCategory(name = "فواتير ومرافق", iconTag = "bolt", note = "كهرباء ومياه وإنترنت وهاتف"),
                                    ExpenseCategory(name = "رواتب وأجور", iconTag = "badge", note = "رواتب العمال والموظفين والحوافز"),
                                    ExpenseCategory(name = "نقل ومواصلات وبنزين", iconTag = "car", note = "وقود ومواصلات وشحن بضائع وتاكسي"),
                                    ExpenseCategory(name = "صيانة وتشغيل", iconTag = "build", note = "صيانة أجهزة ومعدات ومرافق"),
                                    ExpenseCategory(name = "ضيافة وبوفيه ومأكولات", iconTag = "coffee", note = "شاي وقهوة وضيافة عملاء ووجبات"),
                                    ExpenseCategory(name = "بضاعة ومشتريات", iconTag = "shopping", note = "مشتريات بضاعة ومواد خام ومستلزمات"),
                                    ExpenseCategory(name = "تسويق وإعلانات", iconTag = "campaign", note = "دعاية وإعلان وحملات تسويقية"),
                                    ExpenseCategory(name = "نثرية ومصروفات عامة", iconTag = "receipt", note = "مصروفات عامة ومتنوعة", isDefault = true)
                                )
                                defaultCategories.forEach { database.expenseCategoryDao().insert(it) }

                                // Seed common report templates
                                database.reportTemplateDao().insert(
                                    ReportTemplate(
                                        name = "تقرير ديون العملاء (ما لي)",
                                        datePreset = "ALL",
                                        accountScope = "CUSTOMERS_ALL",
                                        transactionTypes = "CUSTOMER_RECEIPT,CUSTOMER_NEW_DEBIT,PRODUCT_SALE"
                                    )
                                )
                                database.reportTemplateDao().insert(
                                    ReportTemplate(
                                        name = "تقرير التزامات الموردين (ما علي)",
                                        datePreset = "ALL",
                                        accountScope = "SUPPLIERS_ALL",
                                        transactionTypes = "SUPPLIER_PAYMENT,SUPPLIER_NEW_CREDIT,PRODUCT_PURCHASE"
                                    )
                                )
                                database.reportTemplateDao().insert(
                                    ReportTemplate(
                                        name = "المصروفات الشهرية",
                                        datePreset = "THIS_MONTH",
                                        accountScope = "ALL",
                                        transactionTypes = "EXPENSE"
                                    )
                                )
                                database.reportTemplateDao().insert(
                                    ReportTemplate(
                                        name = "حركة المقبوضات النقدية الأسبوعية",
                                        datePreset = "THIS_WEEK",
                                        accountScope = "CASH_ALL",
                                        transactionTypes = "CUSTOMER_RECEIPT,INCOME,PRODUCT_SALE"
                                    )
                                )

                                // Seed Initial Sample Products + Stock in Default Warehouse
                                val initialProducts = listOf(
                                    Product(
                                        name = "قهوة عربية مختصة",
                                        sku = "PRD-101",
                                        unit = "كرتون",
                                        costPrice = 50.0,
                                        sellingPrice = 85.0,
                                        quantity = 24.0,
                                        minAlertQuantity = 5.0,
                                        category = "مواد غذائية",
                                        note = "بُن يمني خولاني محمص درجة أولى"
                                    ),
                                    Product(
                                        name = "هيل أخضر جامبو فاخر",
                                        sku = "PRD-102",
                                        unit = "كيلو",
                                        costPrice = 85.0,
                                        sellingPrice = 130.0,
                                        quantity = 15.0,
                                        minAlertQuantity = 3.0,
                                        category = "توابل وبهارات",
                                        note = "هيل حب جامبو رقم 1"
                                    ),
                                    Product(
                                        name = "زعفران إيراني سوبر نقيل",
                                        sku = "PRD-103",
                                        unit = "علبة",
                                        costPrice = 28.0,
                                        sellingPrice = 45.0,
                                        quantity = 30.0,
                                        minAlertQuantity = 5.0,
                                        category = "توابل وبهارات",
                                        note = "زعفران نقي عالي الجودة"
                                    )
                                )
                                initialProducts.forEach { product ->
                                    val productId = database.productDao().insert(product)
                                    database.warehouseStockDao().upsert(
                                        WarehouseStock(
                                            warehouseId = defaultWarehouseId,
                                            productId = productId,
                                            quantity = product.quantity
                                        )
                                    )
                                }
                            }
                        }
                    }).build()
                INSTANCE = instance
                instance
            }
        }

        fun closeAndResetInstance() {
            synchronized(this) {
                try {
                    INSTANCE?.close()
                } catch (_: Exception) {
                }
                INSTANCE = null
            }
        }
    }
}
