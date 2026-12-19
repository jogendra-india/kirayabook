package com.kirayabook.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * ID numbers are encrypted at rest with an AES-GCM key kept in Android Keystore (AC-37).
 * Where Keystore is missing (unit tests), values are stored base64 with a "p:" mark.
 */
object FieldCrypto {
    private const val ALIAS = "kirayabook_field_key"
    private const val PREFIX = "k1:"

    private fun key(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }.getOrNull()

    fun encrypt(plain: String?): String? {
        if (plain.isNullOrBlank()) return null
        val k = key() ?: return "p:" + Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, k)
        val out = c.iv + c.doFinal(plain.toByteArray())
        return PREFIX + Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(stored: String?): String? {
        if (stored.isNullOrBlank()) return null
        return runCatching {
            when {
                stored.startsWith("p:") -> String(Base64.decode(stored.drop(2), Base64.NO_WRAP))
                stored.startsWith(PREFIX) -> {
                    val all = Base64.decode(stored.drop(PREFIX.length), Base64.NO_WRAP)
                    val c = Cipher.getInstance("AES/GCM/NoPadding")
                    c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, 12))
                    String(c.doFinal(all, 12, all.size - 12))
                }
                else -> stored
            }
        }.getOrNull()
    }

    /** "XXXX XXXX 1234" style: everything but the last 4 characters hidden. */
    fun mask(plain: String?): String {
        if (plain.isNullOrBlank()) return ""
        val clean = plain.filter { !it.isWhitespace() }
        if (clean.length <= 4) return clean
        val hidden = "X".repeat(clean.length - 4).chunked(4).joinToString(" ")
        return "$hidden ${clean.takeLast(4)}"
    }
}

/** The owner's own details from Settings, so a new phone gets them back from the backup. */
@Serializable
data class OwnerBackup(
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val pan: String = "",
    val upiVpa: String = "",
    val upiPayee: String = "",
    val receiptPrefix: String = "KB",
    val reminderEn: String = "",
    val reminderHi: String = "",
    val signatureFile: String = "",
    val logoFile: String = "",
)

/**
 * Every table in one object (spec: manual backup file), plus the owner profile and the photo
 * files themselves (file name to Base64 JPEG), so a restore on a new phone brings them back.
 */
@Serializable
data class BackupData(
    val app: String = "kirayabook",
    val schemaVersion: Int = 2,
    val exportedAt: Long = 0,
    val properties: List<PropertyEntity> = emptyList(),
    val rooms: List<RoomEntity> = emptyList(),
    val beds: List<BedEntity> = emptyList(),
    val tenants: List<TenantEntity> = emptyList(),
    val tenancies: List<TenancyEntity> = emptyList(),
    val rentRates: List<RentRateEntity> = emptyList(),
    val recurring: List<RecurringChargeEntity> = emptyList(),
    val charges: List<ChargeEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val depositTxns: List<DepositTxnEntity> = emptyList(),
    val readings: List<MeterReadingEntity> = emptyList(),
    val bills: List<ElectricityBillEntity> = emptyList(),
    val settlements: List<SettlementEntity> = emptyList(),
    val messages: List<MessageLogEntity> = emptyList(),
    val photos: List<PhotoEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val owner: OwnerBackup? = null,
    val photoFiles: Map<String, String> = emptyMap(),
) {
    val rowCount: Int
        get() = properties.size + rooms.size + beds.size + tenants.size + tenancies.size + rentRates.size +
            recurring.size + charges.size + payments.size + depositTxns.size + readings.size + bills.size +
            settlements.size + messages.size + photos.size + expenses.size
}

class WrongPinException : Exception("wrong pin")
class BadBackupException(msg: String) : Exception(msg)

/**
 * The .kbk file: "KBK1" + salt (16) + IV (12) + AES-GCM ciphertext of gzipped JSON.
 * The key comes from the owner's 6-digit backup PIN with PBKDF2 (100,000 rounds).
 * ID numbers inside are re-encrypted with the backup key only (they are decrypted from
 * Keystore first, because the Keystore key never leaves the phone).
 */
object BackupFile {
    private val MAGIC = "KBK1".toByteArray()
    private const val ROUNDS = 100_000
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun keyFor(pin: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ROUNDS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun encode(data: BackupData, pin: String): ByteArray {
        val plain = json.encodeToString(BackupData.serializer(), data).toByteArray()
        val gz = ByteArrayOutputStream().also { bos -> GZIPOutputStream(bos).use { it.write(plain) } }.toByteArray()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, keyFor(pin, salt), GCMParameterSpec(128, iv))
        return MAGIC + salt + iv + c.doFinal(gz)
    }

    fun decode(bytes: ByteArray, pin: String): BackupData {
        if (bytes.size < 4 + 16 + 12 + 16 || !bytes.copyOfRange(0, 4).contentEquals(MAGIC)) throw BadBackupException("not a KirayaBook backup")
        val salt = bytes.copyOfRange(4, 20)
        val iv = bytes.copyOfRange(20, 32)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, keyFor(pin, salt), GCMParameterSpec(128, iv))
        val gz = try {
            c.doFinal(bytes, 32, bytes.size - 32)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw WrongPinException()
        }
        val plain = GZIPInputStream(ByteArrayInputStream(gz)).use { it.readBytes() }
        val data = json.decodeFromString(BackupData.serializer(), String(plain))
        if (data.app != "kirayabook") throw BadBackupException("not a KirayaBook backup")
        return data
    }

    fun isValidPin(pin: String) = pin.length == 6 && pin.all { it.isDigit() }
}
