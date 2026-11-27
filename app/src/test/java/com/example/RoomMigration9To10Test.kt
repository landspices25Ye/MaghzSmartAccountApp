package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Invoice
import com.example.data.model.InvoiceType
import com.example.data.model.PaymentStatus
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomMigration9To10Test {

    private lateinit var context: Context
    private val testDbName = "migration_9_to_10_test.db"

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(testDbName)
    }

    @After
    fun tearDown() {
        AppDatabase.closeAndResetInstance()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun migration9To10_addsReferenceNumberColumnsAndIndices_whilePreservingRows() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null) // in-memory SQLite DB starting at v9
                .callback(object : SupportSQLiteOpenHelper.Callback(9) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `transactions` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `type` TEXT NOT NULL,
                                `amount` REAL NOT NULL,
                                `cashBoxId` INTEGER,
                                `targetCashBoxId` INTEGER,
                                `partyId` INTEGER,
                                `category` TEXT NOT NULL,
                                `currency` TEXT NOT NULL,
                                `description` TEXT NOT NULL,
                                `invoiceId` INTEGER,
                                `timestamp` INTEGER NOT NULL,
                                `isAiGenerated` INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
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
                            INSERT INTO `transactions` (`id`, `type`, `amount`, `cashBoxId`, `targetCashBoxId`, `partyId`, `category`, `currency`, `description`, `invoiceId`, `timestamp`, `isAiGenerated`)
                            VALUES (41, 'CUSTOMER_RECEIPT', 850.0, 1, NULL, 7, '', 'ر.س', 'سند قبض قديم', NULL, 1760000000000, 0)
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO `invoices` (`id`, `invoiceNumber`, `type`, `partyId`, `partyName`, `warehouseId`, `warehouseName`, `cashBoxId`, `subtotal`, `discount`, `totalAmount`, `paidAmount`, `remainingAmount`, `paymentStatus`, `totalCostOfGoods`, `transactionId`, `note`, `isAiGenerated`, `timestamp`)
                            VALUES (9, 'SL-1009', 'SALE', 7, 'عميل قديم', 1, 'المخزن الرئيسي', 1, 500.0, 0.0, 500.0, 500.0, 0.0, 'CASH', 300.0, 41, 'ملاحظة قديمة', 0, 1760000000000)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )

        val db = helper.writableDatabase
        AppDatabase.MIGRATION_9_10.migrate(db)

        // Verify transaction row survived with empty string referenceNumber
        db.query("SELECT id, amount, description, referenceNumber FROM transactions WHERE id = 41").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(41L, c.getLong(0))
            assertEquals(850.0, c.getDouble(1), 0.001)
            assertEquals("سند قبض قديم", c.getString(2))
            assertEquals("", c.getString(3))
        }

        // Verify invoice row survived with empty string referenceNumber
        db.query("SELECT id, invoiceNumber, totalAmount, referenceNumber FROM invoices WHERE id = 9").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(9L, c.getLong(0))
            assertEquals("SL-1009", c.getString(1))
            assertEquals(500.0, c.getDouble(2), 0.001)
            assertEquals("", c.getString(3))
        }

        // Verify referenceNumber indices exist
        val txIndices = mutableListOf<String>()
        db.query("PRAGMA index_list(`transactions`)").use { c ->
            while (c.moveToNext()) txIndices.add(c.getString(c.getColumnIndexOrThrow("name")))
        }
        assertTrue(txIndices.contains("index_transactions_referenceNumber"))

        val invIndices = mutableListOf<String>()
        db.query("PRAGMA index_list(`invoices`)").use { c ->
            while (c.moveToNext()) invIndices.add(c.getString(c.getColumnIndexOrThrow("name")))
        }
        assertTrue(invIndices.contains("index_invoices_referenceNumber"))

        helper.close()
    }

    @Test
    fun roomOpenWithMigration9To10_validatesSchemaAndAllowsReferenceQueries() = runBlocking {
        // Step 1: Create initial Room DB at v10 so all 17 tables & room_master_table exist
        val seedDb = Room.databaseBuilder(context, AppDatabase::class.java, testDbName)
            .allowMainThreadQueries()
            .build()
        seedDb.openHelper.writableDatabase
        seedDb.close()

        // Step 2: Downgrade `transactions` and `invoices` to v9 schema + set PRAGMA user_version = 9
        val dbFile = context.getDatabasePath(testDbName)
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE IF EXISTS `transactions`")
            raw.execSQL("DROP TABLE IF EXISTS `invoices`")
            raw.execSQL(
                """
                CREATE TABLE `transactions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `type` TEXT NOT NULL,
                    `amount` REAL NOT NULL,
                    `cashBoxId` INTEGER,
                    `targetCashBoxId` INTEGER,
                    `partyId` INTEGER,
                    `category` TEXT NOT NULL,
                    `currency` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `invoiceId` INTEGER,
                    `timestamp` INTEGER NOT NULL,
                    `isAiGenerated` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            raw.execSQL(
                """
                CREATE TABLE `invoices` (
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
            raw.execSQL("CREATE INDEX `index_invoices_invoiceNumber` ON `invoices` (`invoiceNumber`)")
            raw.execSQL("CREATE INDEX `index_invoices_transactionId` ON `invoices` (`transactionId`)")
            raw.execSQL(
                """
                INSERT INTO `transactions` (`id`, `type`, `amount`, `cashBoxId`, `targetCashBoxId`, `partyId`, `category`, `currency`, `description`, `invoiceId`, `timestamp`, `isAiGenerated`)
                VALUES (100, 'EXPENSE', 225.0, 1, NULL, NULL, 'مصاريف', 'ر.س', 'مصروف قبل الترقية', NULL, 1760000001000, 0)
                """.trimIndent()
            )
            raw.execSQL(
                """
                INSERT INTO `invoices` (`id`, `invoiceNumber`, `type`, `partyId`, `partyName`, `warehouseId`, `warehouseName`, `cashBoxId`, `subtotal`, `discount`, `totalAmount`, `paidAmount`, `remainingAmount`, `paymentStatus`, `totalCostOfGoods`, `transactionId`, `note`, `isAiGenerated`, `timestamp`)
                VALUES (55, 'SL-1055', 'SALE', NULL, NULL, 1, 'المخزن الرئيسي', 1, 900.0, 0.0, 900.0, 900.0, 0.0, 'CASH', 500.0, NULL, 'فاتورة قبل الترقية', 0, 1760000001000)
                """.trimIndent()
            )
            raw.version = 9
        }

        // Step 3: Re-open through Room with MIGRATION_9_10 (triggers Room's schema validation)
        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, testDbName)
            .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10)
            .allowMainThreadQueries()
            .build()

        val oldTx = migratedDb.transactionDao().getTransactionById(100L)!!
        assertEquals(225.0, oldTx.amount, 0.001)
        assertEquals("", oldTx.referenceNumber)

        val oldInvoice = migratedDb.invoiceDao().getInvoiceWithLinesById(55L)!!.invoice
        assertEquals("SL-1055", oldInvoice.invoiceNumber)
        assertEquals("", oldInvoice.referenceNumber)

        // Verify post-migration insert/read with paper reference numbers
        val newTxId = migratedDb.transactionDao().insert(
            TransactionRecord(
                type = TransactionType.CUSTOMER_RECEIPT,
                amount = 400.0,
                description = "سند بعد الترقية",
                referenceNumber = "RV-2026-9"
            )
        )
        val newInvId = migratedDb.invoiceDao().insertInvoice(
            Invoice(
                invoiceNumber = "SL-1056",
                type = InvoiceType.SALE,
                warehouseId = 1L,
                warehouseName = "المخزن الرئيسي",
                totalAmount = 600.0,
                paidAmount = 600.0,
                paymentStatus = PaymentStatus.CASH,
                transactionId = newTxId,
                referenceNumber = "BK-105"
            )
        )
        assertEquals("RV-2026-9", migratedDb.transactionDao().getTransactionById(newTxId)!!.referenceNumber)
        assertEquals("BK-105", migratedDb.invoiceDao().getInvoiceWithLinesById(newInvId)!!.invoice.referenceNumber)

        migratedDb.close()
    }
}
