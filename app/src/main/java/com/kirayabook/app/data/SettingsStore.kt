package com.kirayabook.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Owner profile and simple flags. The spec's single-row OwnerProfile table lives here in
 * DataStore instead, because nothing else joins to it (see README).
 */
data class Settings(
    val languageChosen: Boolean = false,
    /** "en" or "hi". Mirrors the per-app locale so background work can use the right language. */
    val lang: String = "",
    val ownerName: String = "",
    val ownerPhone: String = "",
    val ownerAddress: String = "",
    val pan: String = "",
    val upiVpa: String = "",
    val upiPayee: String = "",
    val upiAsked: Boolean = false,
    val receiptPrefix: String = "KB",
    /** Minutes after midnight for the morning summary, default 9:00. */
    val notifyMinutes: Int = 9 * 60,
    val notifyOn: Boolean = true,
    val notifAsked: Boolean = false,
    val lockOn: Boolean = false,
    val chimeOn: Boolean = false,
    val lastExportAt: Long = 0,
    val backupCardDismissedMonth: Int = 0,
    val currentPropertyId: String = "",
    /** "propertyId:yyyyMM" keys whose celebration has played (AC-32). */
    val celebrated: Set<String> = emptySet(),
    /** One-time cards already shown ("first_receipt", "wa_tip", ...). */
    val seenTips: Set<String> = emptySet(),
    val reminderEn: String = "",
    val reminderHi: String = "",
    /** File names in files/photos for the receipt signature and logo; blank when not set. */
    val signatureFile: String = "",
    val logoFile: String = "",
    /** Rent increase reminder (version 1.1): on by default, after 11 months without a change. */
    val increaseOn: Boolean = true,
    val increaseMonths: Int = 11,
    /** "tenancyId:lastChangeDate" keys the owner said "Not now" to. */
    val increaseSnoozed: Set<String> = emptySet(),
) {
    val isHindi: Boolean get() = lang == "hi"
    val hasUpi: Boolean get() = upiVpa.isNotBlank()
}

/**
 * Tests pass their own [store] so each test gets a fresh file; the app uses the one shared
 * DataStore for "settings".
 */
class SettingsStore(context: Context, private val store: DataStore<Preferences> = context.store) {
    private object K {
        val languageChosen = booleanPreferencesKey("language_chosen")
        val lang = stringPreferencesKey("lang")
        val ownerName = stringPreferencesKey("owner_name")
        val ownerPhone = stringPreferencesKey("owner_phone")
        val ownerAddress = stringPreferencesKey("owner_address")
        val pan = stringPreferencesKey("pan")
        val upiVpa = stringPreferencesKey("upi_vpa")
        val upiPayee = stringPreferencesKey("upi_payee")
        val upiAsked = booleanPreferencesKey("upi_asked")
        val receiptPrefix = stringPreferencesKey("receipt_prefix")
        val notifyMinutes = intPreferencesKey("notify_minutes")
        val notifyOn = booleanPreferencesKey("notify_on")
        val notifAsked = booleanPreferencesKey("notif_asked")
        val lockOn = booleanPreferencesKey("lock_on")
        val chimeOn = booleanPreferencesKey("chime_on")
        val lastExportAt = longPreferencesKey("last_export_at")
        val backupCardDismissedMonth = intPreferencesKey("backup_card_month")
        val currentPropertyId = stringPreferencesKey("current_property")
        val celebrated = stringSetPreferencesKey("celebrated")
        val seenTips = stringSetPreferencesKey("seen_tips")
        val reminderEn = stringPreferencesKey("reminder_en")
        val reminderHi = stringPreferencesKey("reminder_hi")
        val signatureFile = stringPreferencesKey("signature_file")
        val logoFile = stringPreferencesKey("logo_file")
        val increaseOn = booleanPreferencesKey("increase_on")
        val increaseMonths = intPreferencesKey("increase_months")
        val increaseSnoozed = stringSetPreferencesKey("increase_snoozed")
    }

    val flow: Flow<Settings> = store.data.map { p ->
        Settings(
            languageChosen = p[K.languageChosen] ?: false,
            lang = p[K.lang] ?: "",
            ownerName = p[K.ownerName] ?: "",
            ownerPhone = p[K.ownerPhone] ?: "",
            ownerAddress = p[K.ownerAddress] ?: "",
            pan = p[K.pan] ?: "",
            upiVpa = p[K.upiVpa] ?: "",
            upiPayee = p[K.upiPayee] ?: "",
            upiAsked = p[K.upiAsked] ?: false,
            receiptPrefix = p[K.receiptPrefix] ?: "KB",
            notifyMinutes = p[K.notifyMinutes] ?: (9 * 60),
            notifyOn = p[K.notifyOn] ?: true,
            notifAsked = p[K.notifAsked] ?: false,
            lockOn = p[K.lockOn] ?: false,
            chimeOn = p[K.chimeOn] ?: false,
            lastExportAt = p[K.lastExportAt] ?: 0,
            backupCardDismissedMonth = p[K.backupCardDismissedMonth] ?: 0,
            currentPropertyId = p[K.currentPropertyId] ?: "",
            celebrated = p[K.celebrated] ?: emptySet(),
            seenTips = p[K.seenTips] ?: emptySet(),
            reminderEn = p[K.reminderEn] ?: "",
            reminderHi = p[K.reminderHi] ?: "",
            signatureFile = p[K.signatureFile] ?: "",
            logoFile = p[K.logoFile] ?: "",
            increaseOn = p[K.increaseOn] ?: true,
            increaseMonths = p[K.increaseMonths] ?: 11,
            increaseSnoozed = p[K.increaseSnoozed] ?: emptySet(),
        )
    }

    suspend fun get(): Settings = flow.first()

    suspend fun setLanguage(lang: String) = store.edit { it[K.languageChosen] = true; it[K.lang] = lang }
    suspend fun setUpi(vpa: String, payee: String) = store.edit {
        it[K.upiVpa] = vpa.trim(); it[K.upiPayee] = payee.trim(); it[K.upiAsked] = true
    }
    suspend fun setUpiAsked() = store.edit { it[K.upiAsked] = true }
    suspend fun setOwner(name: String, phone: String, address: String, pan: String) = store.edit {
        it[K.ownerName] = name.trim(); it[K.ownerPhone] = phone.trim(); it[K.ownerAddress] = address.trim(); it[K.pan] = pan.trim().uppercase()
    }
    suspend fun setReceiptPrefix(v: String) = store.edit { it[K.receiptPrefix] = v.trim().uppercase().ifBlank { "KB" } }
    suspend fun setNotify(on: Boolean, minutes: Int) = store.edit { it[K.notifyOn] = on; it[K.notifyMinutes] = minutes }
    suspend fun setNotifAsked() = store.edit { it[K.notifAsked] = true }
    suspend fun setLock(on: Boolean) = store.edit { it[K.lockOn] = on }
    suspend fun setChime(on: Boolean) = store.edit { it[K.chimeOn] = on }
    suspend fun setLastExport(at: Long) = store.edit { it[K.lastExportAt] = at }
    suspend fun dismissBackupCard(month: Int) = store.edit { it[K.backupCardDismissedMonth] = month }
    suspend fun setCurrentProperty(id: String) = store.edit { it[K.currentPropertyId] = id }
    suspend fun markCelebrated(key: String) = store.edit { it[K.celebrated] = (it[K.celebrated] ?: emptySet()) + key }
    suspend fun markTip(key: String) = store.edit { it[K.seenTips] = (it[K.seenTips] ?: emptySet()) + key }
    suspend fun setTemplates(en: String, hi: String) = store.edit { it[K.reminderEn] = en; it[K.reminderHi] = hi }

    suspend fun setSignature(file: String) = store.edit { it[K.signatureFile] = file }
    suspend fun setLogo(file: String) = store.edit { it[K.logoFile] = file }
    suspend fun setIncrease(on: Boolean, months: Int) = store.edit { it[K.increaseOn] = on; it[K.increaseMonths] = months.coerceIn(6, 24) }
    suspend fun snoozeIncrease(key: String) = store.edit { it[K.increaseSnoozed] = (it[K.increaseSnoozed] ?: emptySet()) + key }

    fun ownerBackup(s: Settings) = OwnerBackup(
        name = s.ownerName, phone = s.ownerPhone, address = s.ownerAddress, pan = s.pan, upiVpa = s.upiVpa,
        upiPayee = s.upiPayee, receiptPrefix = s.receiptPrefix, reminderEn = s.reminderEn, reminderHi = s.reminderHi,
        signatureFile = s.signatureFile, logoFile = s.logoFile,
    )

    /** Restore: the owner profile from a backup replaces what is on this phone (blank values are kept out). */
    suspend fun restoreOwner(o: OwnerBackup) = store.edit {
        it[K.ownerName] = o.name; it[K.ownerPhone] = o.phone; it[K.ownerAddress] = o.address; it[K.pan] = o.pan
        it[K.upiVpa] = o.upiVpa; it[K.upiPayee] = o.upiPayee; it[K.upiAsked] = true
        it[K.receiptPrefix] = o.receiptPrefix.ifBlank { "KB" }
        it[K.reminderEn] = o.reminderEn; it[K.reminderHi] = o.reminderHi
        it[K.signatureFile] = o.signatureFile; it[K.logoFile] = o.logoFile
    }

    /** "Delete all data" keeps only the language, so the next screen is still readable. */
    suspend fun clearKeepLanguage() = store.edit {
        val lang = it[K.lang]
        it.clear()
        if (lang != null) { it[K.lang] = lang; it[K.languageChosen] = true }
    }
}
