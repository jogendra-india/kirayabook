package com.kirayabook.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.UUID

/*
 * Room tables (spec: Data model). Conventions:
 * - id is a UUID string, so records can sync in version 2.
 * - createdAt / updatedAt are epoch millis (UTC); deletedAt marks a soft delete.
 * - Money is a Long in paise. Dates without time are ISO yyyy-MM-dd strings.
 * - Enums are stored as text (their names from the :rules module).
 */

fun newId(): String = UUID.randomUUID().toString()
fun now(): Long = System.currentTimeMillis()

@Serializable
@Entity(tableName = "property")
data class PropertyEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val type: String,
    val address: String = "",
    val city: String = "",
    val cycleMode: String,
    val dueDay: Int,
    val graceDays: Int,
    val lateFeeType: String = "NONE",
    val lateFeeAmount: Long = 0,
    val lateFeeCap: Long = 0,
    val electricityMode: String,
    val electricityRatePerUnit: Long = 800,
    val electricityFixedAmount: Long = 0,
    val electricitySplit: String = "BY_DAYS",
    val readingDay: Int = 1,
    val archived: Boolean = false,
    /** A shared meter for stairs, lights and the motor, split among everyone (version 1.1). */
    @ColumnInfo(defaultValue = "0") val commonMeter: Boolean = false,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "room", indices = [Index("propertyId")])
data class RoomEntity(
    @PrimaryKey val id: String = newId(),
    val propertyId: String,
    val name: String,
    val floor: String? = null,
    /** Per room for RENTAL, per bed for PG. */
    val defaultRent: Long,
    val sortOrder: Int = 0,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "bed", indices = [Index("roomId")])
data class BedEntity(
    @PrimaryKey val id: String = newId(),
    val roomId: String,
    val label: String,
    val sortOrder: Int = 0,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "tenant")
data class TenantEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val phone: String,
    val phone2: String? = null,
    val idType: String? = null,
    /** Encrypted with a key in Android Keystore (see FieldCrypto). */
    val idNumberEnc: String? = null,
    val emergencyName: String? = null,
    val emergencyPhone: String? = null,
    val notes: String? = null,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "tenancy", indices = [Index("tenantId"), Index("bedId", "status"), Index("propertyId")])
data class TenancyEntity(
    @PrimaryKey val id: String = newId(),
    val tenantId: String,
    val bedId: String,
    val propertyId: String,
    val startDate: String,
    val endDate: String? = null,
    val noticeGivenOn: String? = null,
    val noticeDays: Int = 30,
    val cycleMode: String,
    val dueDay: Int,
    /** ACTIVE, NOTICE or ENDED. */
    val status: String = "ACTIVE",
    val depositAgreed: Long = 0,
    /** Periods that start before this date are not charged ("All paid till now"). */
    val chargeFrom: String? = null,
    val firstMonthFull: Boolean = false,
    val firstMonthAmount: Long? = null,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
    /**
     * Beds held before the current one, oldest first, as "bedId|from|to" joined by ";"
     * (dates inclusive). Lets an electricity bill count a tenant who changed rooms mid-period.
     */
    val bedHistory: String? = null,
    /** Rent cycle in months: 1 monthly, 3 quarterly, 6 half-yearly, 12 yearly. Rent stays per month. */
    @ColumnInfo(defaultValue = "1") val cycleMonths: Int = 1,
)

/** One stretch of a tenancy on one bed; [end] is null while it goes on. */
data class BedStay(val bedId: String, val start: LocalDate, val end: LocalDate?)

/** Every bed this tenancy has held, with dates, the current bed last. */
fun TenancyEntity.bedStays(): List<BedStay> {
    val past = bedHistory.orEmpty().split(";").filter { it.isNotBlank() }.mapNotNull { part ->
        val bits = part.split("|")
        if (bits.size != 3) null else runCatching { BedStay(bits[0], LocalDate.parse(bits[1]), LocalDate.parse(bits[2])) }.getOrNull()
    }
    val currentStart = past.lastOrNull()?.end?.plusDays(1) ?: LocalDate.parse(startDate)
    return past + BedStay(bedId, currentStart, endDate?.let { LocalDate.parse(it) })
}

@Serializable
@Entity(tableName = "rent_rate", indices = [Index("tenancyId")])
data class RentRateEntity(
    @PrimaryKey val id: String = newId(),
    val tenancyId: String,
    val amount: Long,
    val effectiveFrom: String,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "recurring_charge", indices = [Index("tenancyId")])
data class RecurringChargeEntity(
    @PrimaryKey val id: String = newId(),
    val tenancyId: String,
    val type: String,
    val amount: Long,
    val note: String = "",
    val startDate: String,
    val endDate: String? = null,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(
    tableName = "charge",
    indices = [Index("tenancyId", "dueDate"), Index(value = ["sourceKey"], unique = true)],
)
data class ChargeEntity(
    @PrimaryKey val id: String = newId(),
    val tenancyId: String,
    val type: String,
    val amount: Long,
    val periodStart: String,
    val periodEnd: String,
    val dueDate: String,
    val note: String = "",
    /** AUTO or MANUAL. */
    val source: String = "MANUAL",
    /** Unique for generated charges, so generation is idempotent. Null for manual ones. */
    val sourceKey: String? = null,
    val waived: Boolean = false,
    val electricityBillId: String? = null,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "payment", indices = [Index("tenancyId", "paidOn")])
data class PaymentEntity(
    @PrimaryKey val id: String = newId(),
    val tenancyId: String,
    val amount: Long,
    val paidOn: String,
    /** UPI, CASH, BANK, CHEQUE, OTHER. */
    val mode: String = "UPI",
    val reference: String = "",
    val note: String = "",
    /** DUES or DEPOSIT. */
    val purpose: String = "DUES",
    val receiptNo: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "deposit_txn", indices = [Index("tenancyId")])
data class DepositTxnEntity(
    @PrimaryKey val id: String = newId(),
    val tenancyId: String,
    /** DEDUCT, REFUND or ADJUST_TO_DUES. */
    val type: String,
    val amount: Long,
    val date: String,
    val reason: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

/** One meter per room in the MVP, so readings point at the room. */
@Serializable
@Entity(tableName = "meter_reading", indices = [Index("roomId", "readingDate")])
data class MeterReadingEntity(
    @PrimaryKey val id: String = newId(),
    val roomId: String,
    val readingDate: String,
    val value: Double,
    /** True for the first reading of a new meter (after "Meter changed?"). */
    val isReset: Boolean = false,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "electricity_bill", indices = [Index("roomId")])
data class ElectricityBillEntity(
    @PrimaryKey val id: String = newId(),
    val roomId: String,
    val periodStart: String,
    val periodEnd: String,
    val prevValue: Double,
    val currValue: Double,
    val units: Double,
    val rate: Long,
    val fixedAmount: Long,
    val total: Long,
    /** True when nobody stayed in the period, so the owner pays. */
    val ownerPays: Boolean = false,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "settlement", indices = [Index("tenancyId")])
data class SettlementEntity(
    @PrimaryKey val id: String = newId(),
    val tenancyId: String,
    val leavingDate: String,
    val finalRent: Long,
    val shortfall: Long,
    val dues: Long,
    val deductionsTotal: Long,
    val depositHeld: Long,
    /** Positive = refund, negative = tenant owes. */
    val resultAmount: Long,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "message_log", indices = [Index("tenancyId")])
data class MessageLogEntity(
    @PrimaryKey val id: String = newId(),
    val tenancyId: String,
    /** REMINDER, RECEIPT, WELCOME, SETTLEMENT. */
    val kind: String,
    /** WHATSAPP, SMS, SHARE. */
    val channel: String,
    val sentAt: Long = now(),
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

/**
 * A photo kept in app-private storage (files/photos), never the gallery: an ID or document photo
 * (ownerType TENANT), a meter photo (READING) or a bill (EXPENSE).
 */
@Serializable
@Entity(tableName = "photo", indices = [Index("ownerId")])
data class PhotoEntity(
    @PrimaryKey val id: String = newId(),
    val ownerType: String,
    val ownerId: String,
    /** File name inside files/photos. */
    val fileName: String,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

/** Money the owner spent on a property (version 1.1: expenses and profit). */
@Serializable
@Entity(tableName = "expense", indices = [Index("propertyId", "date")])
data class ExpenseEntity(
    @PrimaryKey val id: String = newId(),
    val propertyId: String,
    val date: String,
    /** An ExpenseType name from the :rules module. */
    val type: String,
    val amount: Long,
    val note: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    val deletedAt: Long? = null,
)

/** Readings of a property's common-area meter use this id in place of a room id. */
fun commonMeterId(propertyId: String) = "common:$propertyId"
fun isCommonMeter(roomId: String) = roomId.startsWith("common:")
