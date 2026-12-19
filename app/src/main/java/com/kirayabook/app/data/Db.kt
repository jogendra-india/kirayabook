package com.kirayabook.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Dao
interface KirayaDao {
    @Query("SELECT * FROM property") suspend fun properties(): List<PropertyEntity>
    @Query("SELECT * FROM room") suspend fun rooms(): List<RoomEntity>
    @Query("SELECT * FROM bed") suspend fun beds(): List<BedEntity>
    @Query("SELECT * FROM tenant") suspend fun tenants(): List<TenantEntity>
    @Query("SELECT * FROM tenancy") suspend fun tenancies(): List<TenancyEntity>
    @Query("SELECT * FROM rent_rate") suspend fun rentRates(): List<RentRateEntity>
    @Query("SELECT * FROM recurring_charge") suspend fun recurring(): List<RecurringChargeEntity>
    @Query("SELECT * FROM charge") suspend fun charges(): List<ChargeEntity>
    @Query("SELECT * FROM payment") suspend fun payments(): List<PaymentEntity>
    @Query("SELECT * FROM deposit_txn") suspend fun depositTxns(): List<DepositTxnEntity>
    @Query("SELECT * FROM meter_reading") suspend fun readings(): List<MeterReadingEntity>
    @Query("SELECT * FROM electricity_bill") suspend fun bills(): List<ElectricityBillEntity>
    @Query("SELECT * FROM settlement") suspend fun settlements(): List<SettlementEntity>
    @Query("SELECT * FROM message_log") suspend fun messages(): List<MessageLogEntity>
    @Query("SELECT * FROM photo") suspend fun photos(): List<PhotoEntity>
    @Query("SELECT * FROM expense") suspend fun expenses(): List<ExpenseEntity>

    @Query("SELECT sourceKey FROM charge WHERE tenancyId = :tenancyId AND sourceKey IS NOT NULL")
    suspend fun chargeKeys(tenancyId: String): List<String>

    @Query("SELECT receiptNo FROM payment WHERE receiptNo != ''")
    suspend fun receiptNumbers(): List<String>

    @Upsert suspend fun upsertProperty(v: PropertyEntity)
    @Upsert suspend fun upsertRooms(v: List<RoomEntity>)
    @Upsert suspend fun upsertBeds(v: List<BedEntity>)
    @Upsert suspend fun upsertTenant(v: TenantEntity)
    @Upsert suspend fun upsertTenancy(v: TenancyEntity)
    @Upsert suspend fun upsertRentRate(v: RentRateEntity)
    @Upsert suspend fun upsertRecurring(v: RecurringChargeEntity)
    @Upsert suspend fun upsertCharges(v: List<ChargeEntity>)
    @Upsert suspend fun upsertPayment(v: PaymentEntity)
    @Upsert suspend fun upsertDepositTxns(v: List<DepositTxnEntity>)
    @Upsert suspend fun upsertReadings(v: List<MeterReadingEntity>)
    @Upsert suspend fun upsertBills(v: List<ElectricityBillEntity>)
    @Upsert suspend fun upsertSettlement(v: SettlementEntity)
    @Upsert suspend fun upsertMessage(v: MessageLogEntity)

    // Bulk inserts used by restore.
    @Upsert suspend fun upsertProperties(v: List<PropertyEntity>)
    @Upsert suspend fun upsertTenants(v: List<TenantEntity>)
    @Upsert suspend fun upsertTenancies(v: List<TenancyEntity>)
    @Upsert suspend fun upsertRentRates(v: List<RentRateEntity>)
    @Upsert suspend fun upsertRecurrings(v: List<RecurringChargeEntity>)
    @Upsert suspend fun upsertPayments(v: List<PaymentEntity>)
    @Upsert suspend fun upsertSettlements(v: List<SettlementEntity>)
    @Upsert suspend fun upsertMessages(v: List<MessageLogEntity>)
    @Upsert suspend fun upsertPhotos(v: List<PhotoEntity>)
    @Upsert suspend fun upsertExpenses(v: List<ExpenseEntity>)

    @Query("DELETE FROM property") suspend fun clearProperties()
    @Query("DELETE FROM room") suspend fun clearRooms()
    @Query("DELETE FROM bed") suspend fun clearBeds()
    @Query("DELETE FROM tenant") suspend fun clearTenants()
    @Query("DELETE FROM tenancy") suspend fun clearTenancies()
    @Query("DELETE FROM rent_rate") suspend fun clearRentRates()
    @Query("DELETE FROM recurring_charge") suspend fun clearRecurring()
    @Query("DELETE FROM charge") suspend fun clearCharges()
    @Query("DELETE FROM payment") suspend fun clearPayments()
    @Query("DELETE FROM deposit_txn") suspend fun clearDepositTxns()
    @Query("DELETE FROM meter_reading") suspend fun clearReadings()
    @Query("DELETE FROM electricity_bill") suspend fun clearBills()
    @Query("DELETE FROM settlement") suspend fun clearSettlements()
    @Query("DELETE FROM message_log") suspend fun clearMessages()
    @Query("DELETE FROM photo") suspend fun clearPhotos()
    @Query("DELETE FROM expense") suspend fun clearExpenses()

    @Query("DELETE FROM charge WHERE id = :id") suspend fun deleteCharge(id: String)
    @Query("DELETE FROM payment WHERE id = :id") suspend fun deletePayment(id: String)
    @Query("DELETE FROM photo WHERE id = :id") suspend fun deletePhoto(id: String)
}

@Database(
    entities = [
        PropertyEntity::class, RoomEntity::class, BedEntity::class, TenantEntity::class, TenancyEntity::class,
        RentRateEntity::class, RecurringChargeEntity::class, ChargeEntity::class, PaymentEntity::class,
        DepositTxnEntity::class, MeterReadingEntity::class, ElectricityBillEntity::class, SettlementEntity::class,
        MessageLogEntity::class, PhotoEntity::class, ExpenseEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class KirayaDb : RoomDatabase() {
    abstract fun dao(): KirayaDao

    companion object {
        const val NAME = "kirayabook.db"

        /** v2: tenancy.bedHistory, so a room change keeps the old room's electricity share. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tenancy ADD COLUMN bedHistory TEXT")
            }
        }

        /** v3: quarterly/yearly cycles, common-area meter, photos and expenses (version 1.1 features). */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tenancy ADD COLUMN cycleMonths INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE property ADD COLUMN commonMeter INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `photo` (`id` TEXT NOT NULL, `ownerType` TEXT NOT NULL, `ownerId` TEXT NOT NULL, " +
                        "`fileName` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photo_ownerId` ON `photo` (`ownerId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `expense` (`id` TEXT NOT NULL, `propertyId` TEXT NOT NULL, `date` TEXT NOT NULL, " +
                        "`type` TEXT NOT NULL, `amount` INTEGER NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_propertyId_date` ON `expense` (`propertyId`, `date`)")
            }
        }

        fun build(context: Context, name: String = NAME): KirayaDb =
            Room.databaseBuilder(context, KirayaDb::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()

        fun inMemory(context: Context): KirayaDb =
            Room.inMemoryDatabaseBuilder(context, KirayaDb::class.java).allowMainThreadQueries().build()
    }
}
