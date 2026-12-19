package com.kirayabook.app.ui

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kirayabook.app.BuildConfig
import com.kirayabook.app.MainActivity
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.BackupData
import com.kirayabook.app.share.BackupIO
import com.kirayabook.app.share.Photos
import com.kirayabook.app.data.BackupFile
import com.kirayabook.app.data.BadBackupException
import com.kirayabook.app.data.PropertyEntity
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.WrongPinException
import com.kirayabook.app.data.World
import com.kirayabook.app.data.date
import com.kirayabook.app.data.istDate
import com.kirayabook.app.data.today
import com.kirayabook.app.notify.Daily
import com.kirayabook.app.share.Pdf
import com.kirayabook.app.share.Share
import com.kirayabook.app.ui.theme.K
import com.kirayabook.rules.CycleMode
import com.kirayabook.rules.ElectricityMode
import com.kirayabook.rules.LateFeeType
import com.kirayabook.rules.MessageComposer
import com.kirayabook.rules.ReceiptNumberer
import com.kirayabook.rules.SplitMethod
import com.kirayabook.rules.Summaries
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi

// ------------------------------------------------------------------------------- S16 more tab

@Composable
fun MoreTab(world: World, s: Settings) {
    val nav = LocalContext.current.container.nav
    var privacy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp)) {
        Text(stringResource(R.string.tab_more), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (s.ownerName.isNotBlank()) Text(stringResource(R.string.namaste, s.ownerName), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        MoreItem(Icons.Filled.BarChart, stringResource(R.string.reports)) { nav.push(Screen.Reports) }
        MoreItem(Icons.AutoMirrored.Filled.ReceiptLong, stringResource(R.string.expenses)) { nav.push(Screen.Expenses) }
        MoreItem(Icons.Filled.Apartment, stringResource(R.string.properties)) { nav.push(Screen.Properties) }
        MoreItem(Icons.Filled.Settings, stringResource(R.string.settings)) { nav.push(Screen.Settings) }
        MoreItem(Icons.Filled.CloudUpload, stringResource(R.string.backup)) { nav.push(Screen.Backup) }
        MoreItem(Icons.Filled.PrivacyTip, stringResource(R.string.privacy_policy)) { privacy = true }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text(
                "KirayaBook " + BuildConfig.VERSION_NAME + " · " + stringResource(R.string.offline_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (privacy) AlertDialog(
        onDismissRequest = { privacy = false },
        title = { Text(stringResource(R.string.privacy_policy)) },
        text = { Text(stringResource(R.string.privacy_body)) },
        confirmButton = { TextButton(onClick = { privacy = false }) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
private fun MoreItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    KCard(Modifier.fillMaxWidth().padding(vertical = 5.dp), onClick = onClick) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = K.colors.teal)
            Spacer(Modifier.width(16.dp))
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
}

// ------------------------------------------------------------------------------- settings

@Composable
fun SettingsScreen(activity: MainActivity, world: World, s: Settings, property: PropertyEntity?, onLanguage: (String) -> Unit, onLockTurnedOn: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    var editUpi by remember { mutableStateOf(false) }
    if (editUpi) {
        UpiSetup(s, onDone = { editUpi = false }, onBack = { editUpi = false })
        return
    }
    var name by rememberSaveable { mutableStateOf(s.ownerName) }
    var phone by rememberSaveable { mutableStateOf(s.ownerPhone) }
    var address by rememberSaveable { mutableStateOf(s.ownerAddress) }
    var pan by rememberSaveable { mutableStateOf(s.pan) }
    var prefix by rememberSaveable { mutableStateOf(s.receiptPrefix) }
    var hour by rememberSaveable { mutableIntStateOf(s.notifyMinutes / 60) }
    var deleteAsk by remember { mutableStateOf(false) }
    val savedMsg = stringResource(R.string.saved)
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(stringResource(R.string.settings), { nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle(stringResource(R.string.language))
            ChoiceChips(listOf("en" to "English", "hi" to "हिंदी"), if (s.isHindi) "hi" else "en", { onLanguage(it) })

            SectionTitle(stringResource(R.string.owner_profile))
            TextInput(name, { name = it }, stringResource(R.string.your_name))
            TextInput(phone, { phone = it }, stringResource(R.string.phone), keyboard = KeyboardType.Phone)
            TextInput(address, { address = it }, stringResource(R.string.address), singleLine = false)
            TextInput(pan, { pan = it.uppercase().take(10) }, stringResource(R.string.pan_optional), supporting = stringResource(R.string.pan_hint))
            TextInput(prefix, { prefix = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(6) }, stringResource(R.string.receipt_prefix), supporting = stringResource(R.string.receipt_prefix_hint, ReceiptNumberer.format(prefix.ifBlank { "KB" }, today(), 1)))
            Button(onClick = {
                scope.launch {
                    c.settingsStore.setOwner(name, phone, address, pan)
                    c.settingsStore.setReceiptPrefix(prefix)
                    undo?.show(savedMsg)
                }
            }) { Text(stringResource(R.string.save)) }
            ImageSetting(stringResource(R.string.signature), stringResource(R.string.signature_hint), s.signatureFile) { f -> scope.launch { c.settingsStore.setSignature(f) } }
            ImageSetting(stringResource(R.string.logo), stringResource(R.string.logo_hint), s.logoFile) { f -> scope.launch { c.settingsStore.setLogo(f) } }

            SectionTitle(stringResource(R.string.upi_title))
            KCard(Modifier.fillMaxWidth(), onClick = { editUpi = true }) {
                Text(
                    if (s.hasUpi) s.upiVpa + " · " + s.upiPayee else stringResource(R.string.upi_not_set),
                    modifier = Modifier.padding(16.dp),
                )
            }

            SectionTitle(stringResource(R.string.messages))
            KCard(Modifier.fillMaxWidth(), onClick = { nav.push(Screen.Templates) }) {
                Text(stringResource(R.string.edit_templates), modifier = Modifier.padding(16.dp))
            }
            if (property != null) {
                SectionTitle(stringResource(R.string.rent_electricity_rules))
                KCard(Modifier.fillMaxWidth(), onClick = { nav.push(Screen.PropertyEdit(property.id)) }) {
                    Text(stringResource(R.string.rules_for, property.name), modifier = Modifier.padding(16.dp))
                }
            }

            SectionTitle(stringResource(R.string.notifications))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.morning_summary), Modifier.weight(1f))
                LabeledSwitch(s.notifyOn, { on -> scope.launch { c.settingsStore.setNotify(on, hour * 60) } }, stringResource(R.string.morning_summary))
            }
            if (s.notifyOn) Stepper(
                hour,
                { h2 ->
                    hour = h2
                    scope.launch {
                        c.settingsStore.setNotify(true, h2 * 60)
                        Daily.schedule(ctx, h2 * 60, replace = true)
                    }
                },
                6, 21, stringResource(R.string.summary_hour, hour),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.increase_reminder))
                    Text(stringResource(R.string.increase_reminder_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LabeledSwitch(s.increaseOn, { on -> scope.launch { c.settingsStore.setIncrease(on, s.increaseMonths) } }, stringResource(R.string.increase_reminder))
            }
            if (s.increaseOn) Stepper(
                s.increaseMonths, { m -> scope.launch { c.settingsStore.setIncrease(true, m) } },
                6, 24, pluralStringResource(R.plurals.increase_after, s.increaseMonths, s.increaseMonths),
            )

            SectionTitle(stringResource(R.string.security))
            if (activity.canLock()) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_lock))
                    Text(stringResource(R.string.app_lock_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LabeledSwitch(s.lockOn, { on -> scope.launch { if (on) onLockTurnedOn(); c.settingsStore.setLock(on) } }, stringResource(R.string.app_lock))
            } else Text(stringResource(R.string.app_lock_unavailable), style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sounds), Modifier.weight(1f))
                LabeledSwitch(s.chimeOn, { on -> scope.launch { c.settingsStore.setChime(on) } }, stringResource(R.string.sounds))
            }

            SectionTitle(stringResource(R.string.data))
            OutlinedButton(onClick = { nav.push(Screen.Backup) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.backup)) }
            TextButton(onClick = { deleteAsk = true }) { Text(stringResource(R.string.delete_all), color = K.colors.overdue) }
            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
    if (deleteAsk) {
        var typed by remember { mutableStateOf("") }
        val word = stringResource(R.string.delete_word)
        AlertDialog(
            onDismissRequest = { deleteAsk = false },
            title = { Text(stringResource(R.string.delete_all)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.delete_all_body, word))
                    OutlinedTextField(typed, { typed = it }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = typed.trim().equals(word, true), onClick = {
                    deleteAsk = false
                    scope.launch {
                        c.repo.deleteAll()
                        c.settingsStore.clearKeepLanguage()
                        withContext(Dispatchers.IO) { Photos.purge(ctx, emptySet()) }
                        nav.home(0)
                    }
                }) { Text(stringResource(R.string.delete), color = K.colors.overdue) }
            },
            dismissButton = { TextButton(onClick = { deleteAsk = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Signature or logo for receipts: a picture from the camera or gallery, with remove. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImageSetting(title: String, hint: String, file: String, onChange: (String) -> Unit) {
    val taker = rememberPhotoTaker(png = true) { onChange(it) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (file.isNotBlank()) Thumb(file, 56.dp, label = title)
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = taker.camera) { Text(stringResource(R.string.camera)) }
        OutlinedButton(onClick = taker.gallery) { Text(stringResource(R.string.gallery)) }
        if (file.isNotBlank()) TextButton(onClick = { onChange("") }) { Text(stringResource(R.string.remove)) }
    }
}

@Composable
fun TemplatesScreen(s: Settings) {
    val c = LocalContext.current.container
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val defEn = if (s.hasUpi) MessageComposer.REMINDER_EN else MessageComposer.REMINDER_NO_UPI_EN
    val defHi = if (s.hasUpi) MessageComposer.REMINDER_HI else MessageComposer.REMINDER_NO_UPI_HI
    var en by rememberSaveable { mutableStateOf(s.reminderEn.ifBlank { defEn }) }
    var hi by rememberSaveable { mutableStateOf(s.reminderHi.ifBlank { defHi }) }
    val saved = stringResource(R.string.saved)
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(stringResource(R.string.messages), { c.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.templates_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("{tenant_name} {period} {amount_due} {due_date} {upi_id} {payee_name} {upi_link} {owner_name}", style = MaterialTheme.typography.labelSmall)
            OutlinedTextField(en, { en = it }, label = { Text(stringResource(R.string.reminder_english)) }, modifier = Modifier.fillMaxWidth(), minLines = 5)
            OutlinedTextField(hi, { hi = it }, label = { Text(stringResource(R.string.reminder_hindi)) }, modifier = Modifier.fillMaxWidth(), minLines = 5)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    scope.launch {
                        c.settingsStore.setTemplates(if (en == defEn) "" else en, if (hi == defHi) "" else hi)
                        undo?.show(saved)
                        c.nav.pop()
                    }
                }) { Text(stringResource(R.string.save)) }
                TextButton(onClick = { en = defEn; hi = defHi }) { Text(stringResource(R.string.reset_default)) }
            }
        }
    }
}

// ------------------------------------------------------------------------------- properties

@Composable
fun PropertiesScreen(world: World, s: Settings) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.properties), { c.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            world.properties.forEach { p ->
                KCard(Modifier.fillMaxWidth(), onClick = { c.nav.push(Screen.PropertyEdit(p.id)) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(if (p.type == "PG") R.string.onb_pg else R.string.onb_rental) +
                                    " · " + stringResource(R.string.tenants_count, world.liveIn(p.id).size) +
                                    if (p.archived) " · " + stringResource(R.string.archived) else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (p.id == world.currentProperty(s.currentPropertyId)?.id) Pill(stringResource(R.string.showing), K.colors.teal)
                        else if (!p.archived) TextButton(onClick = { scope.launch { c.settingsStore.setCurrentProperty(p.id) } }) { Text(stringResource(R.string.show)) }
                    }
                }
            }
            Button(onClick = { c.nav.push(Screen.NewProperty) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_property)) }
        }
    }
}

@Composable
fun PropertyEditScreen(world: World, id: String) {
    val c = LocalContext.current.container
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val p = world.property(id) ?: return
    var name by rememberSaveable { mutableStateOf(p.name) }
    var city by rememberSaveable { mutableStateOf(p.city) }
    var address by rememberSaveable { mutableStateOf(p.address) }
    var cycle by rememberSaveable { mutableStateOf(p.cycleMode) }
    var dueDay by rememberSaveable { mutableIntStateOf(p.dueDay) }
    var grace by rememberSaveable { mutableIntStateOf(p.graceDays) }
    var lateType by rememberSaveable { mutableStateOf(p.lateFeeType) }
    var lateAmount by rememberSaveable { mutableStateOf(amountText(p.lateFeeAmount)) }
    var lateCap by rememberSaveable { mutableStateOf(amountText(p.lateFeeCap)) }
    var elec by rememberSaveable { mutableStateOf(p.electricityMode) }
    var rate by rememberSaveable { mutableStateOf(rateText(p.electricityRatePerUnit)) }
    var fixed by rememberSaveable { mutableStateOf(amountText(p.electricityFixedAmount)) }
    var split by rememberSaveable { mutableStateOf(p.electricitySplit) }
    var readingDay by rememberSaveable { mutableIntStateOf(p.readingDay) }
    var common by rememberSaveable { mutableStateOf(p.commonMeter) }
    var archived by rememberSaveable { mutableStateOf(p.archived) }
    val saved = stringResource(R.string.saved)
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(p.name, { c.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextInput(name, { name = it }, stringResource(R.string.property_name))
            TextInput(city, { city = it }, stringResource(R.string.city))
            TextInput(address, { address = it }, stringResource(R.string.address))
            SectionTitle(stringResource(R.string.rent_rules))
            ChoiceChips(
                listOf(CycleMode.FIXED_DATE.name to stringResource(R.string.cycle_fixed), CycleMode.JOINING_DATE.name to stringResource(R.string.cycle_joining)),
                cycle, { cycle = it },
            )
            Text(stringResource(R.string.cycle_new_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (cycle == CycleMode.FIXED_DATE.name) Stepper(dueDay, { dueDay = it }, 1, 28, stringResource(R.string.due_rule_fixed, dueDay))
            Stepper(grace, { grace = it }, 0, 15, stringResource(R.string.grace_days, grace))
            Text(stringResource(R.string.late_fee), style = MaterialTheme.typography.labelLarge)
            ChoiceChips(
                listOf(
                    LateFeeType.NONE.name to stringResource(R.string.late_none),
                    LateFeeType.FLAT.name to stringResource(R.string.late_flat),
                    LateFeeType.PER_DAY.name to stringResource(R.string.late_per_day),
                ),
                lateType, { lateType = it },
            )
            if (lateType != LateFeeType.NONE.name) {
                MoneyField(lateAmount, { lateAmount = it }, stringResource(if (lateType == LateFeeType.FLAT.name) R.string.late_amount else R.string.late_amount_day))
                if (lateType == LateFeeType.PER_DAY.name) MoneyField(lateCap, { lateCap = it }, stringResource(R.string.late_cap))
            }
            SectionTitle(stringResource(R.string.electricity))
            ChoiceChips(
                listOf(
                    ElectricityMode.INCLUDED.name to stringResource(R.string.elec_included),
                    ElectricityMode.FIXED.name to stringResource(R.string.elec_fixed),
                    ElectricityMode.METER.name to stringResource(R.string.elec_meter),
                ),
                elec, { elec = it },
            )
            if (elec == ElectricityMode.FIXED.name) MoneyField(fixed, { fixed = it }, stringResource(R.string.elec_fixed_amount))
            if (elec == ElectricityMode.METER.name) {
                OutlinedTextField(
                    rate, { rate = it.filter { ch -> ch.isDigit() || ch == '.' }.take(6) },
                    label = { Text(stringResource(R.string.rate_per_unit)) }, prefix = { Text("₹ ") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                MoneyField(fixed, { fixed = it }, stringResource(R.string.fixed_charge))
                ChoiceChips(
                    listOf(SplitMethod.BY_DAYS.name to stringResource(R.string.split_days), SplitMethod.EQUAL.name to stringResource(R.string.split_equal)),
                    split, { split = it },
                )
                Stepper(readingDay, { readingDay = it }, 1, 28, stringResource(R.string.reading_day, readingDay))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.common_meter))
                        Text(stringResource(R.string.common_meter_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LabeledSwitch(common, { common = it }, stringResource(R.string.common_meter))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.archive_property), Modifier.weight(1f))
                LabeledSwitch(archived, { archived = it }, stringResource(R.string.archive_property))
            }
            Button(
                onClick = {
                    scope.launch {
                        c.repo.updateProperty(
                            p.copy(
                                name = name.trim().ifBlank { p.name }, city = city.trim(), address = address.trim(),
                                cycleMode = cycle, dueDay = dueDay, graceDays = grace,
                                lateFeeType = lateType, lateFeeAmount = parseAmount(lateAmount) ?: 0, lateFeeCap = parseAmount(lateCap) ?: 0,
                                electricityMode = elec, electricityRatePerUnit = ratePaise(rate) ?: p.electricityRatePerUnit,
                                electricityFixedAmount = parseAmount(fixed) ?: 0, electricitySplit = split, readingDay = readingDay,
                                commonMeter = common && elec == ElectricityMode.METER.name,
                                archived = archived && world.liveIn(p.id).isEmpty(),
                            ),
                        )
                        undo?.show(saved)
                        c.nav.pop()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(stringResource(R.string.save)) }
            if (archived && world.liveIn(p.id).isNotEmpty()) Text(stringResource(R.string.archive_needs_empty), color = K.colors.overdue, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }
    }
}

// ------------------------------------------------------------------------------- S17 backup

@Composable
private fun PinDialog(title: String, twice: Boolean, error: String?, onDismiss: () -> Unit, onPin: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    val ok = BackupFile.isValidPin(pin) && (!twice || pin == pin2)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (twice) R.string.pin_set_help else R.string.pin_enter_help), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    pin, { pin = it.filter { ch -> ch.isDigit() }.take(6) }, label = { Text(stringResource(R.string.pin)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null, supportingText = if (error != null) ({ Text(error) }) else null,
                )
                if (twice) OutlinedTextField(
                    pin2, { pin2 = it.filter { ch -> ch.isDigit() }.take(6) }, label = { Text(stringResource(R.string.pin_again)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onPin(pin) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun BackupScreen(s: Settings, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val h = hindi()
    var exportPin by remember { mutableStateOf<String?>(null) }
    var askExport by remember { mutableStateOf<String?>(null) } // "save" or "share"
    var restoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var confirmData by remember { mutableStateOf<BackupData?>(null) }
    var restorePin by remember { mutableStateOf("") }
    val savedMsg = stringResource(R.string.backup_saved)
    val restoredMsg = stringResource(R.string.restored)
    val wrongPin = stringResource(R.string.wrong_pin)
    val badFile = stringResource(R.string.bad_backup)
    val fileName = "KirayaBook_" + today().format(DateTimeFormatter.BASIC_ISO_DATE) + ".kbk"

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pin = exportPin ?: return@rememberLauncherForActivityResult
        exportPin = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.Default) { BackupFile.encode(BackupIO.full(ctx, c), pin) }
            withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }
            c.settingsStore.setLastExport(System.currentTimeMillis())
            undo?.show(savedMsg)
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            restoreBytes = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            if (restoreBytes == null) undo?.show(badFile)
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.backup), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                if (s.lastExportAt == 0L) stringResource(R.string.never_backed_up)
                else stringResource(R.string.last_backup, fmtDate(s.lastExportAt.istDate(), h)),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.backup_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { askExport = "save" }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.export_backup)) }
            OutlinedButton(onClick = { askExport = "share" }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.share_backup)) }
            HorizontalDivider()
            Text(stringResource(R.string.restore_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { open.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.restore_from_file)) }
        }
    }

    askExport?.let { how ->
        PinDialog(stringResource(R.string.set_backup_pin), twice = true, error = null, onDismiss = { askExport = null }) { pin ->
            askExport = null
            if (how == "save") {
                exportPin = pin
                create.launch(fileName)
            } else scope.launch {
                val bytes = withContext(Dispatchers.Default) { BackupFile.encode(BackupIO.full(ctx, c), pin) }
                val f = withContext(Dispatchers.IO) { File(Share.shareDir(ctx), fileName).apply { writeBytes(bytes) } }
                if (Share.shareFile(ctx, f, "application/octet-stream", fileName, false) != null) {
                    c.settingsStore.setLastExport(System.currentTimeMillis())
                }
            }
        }
    }
    restoreBytes?.let { bytes ->
        PinDialog(stringResource(R.string.enter_backup_pin), twice = false, error = pinError, onDismiss = { restoreBytes = null; pinError = null }) { pin ->
            scope.launch {
                try {
                    val data = withContext(Dispatchers.Default) { BackupFile.decode(bytes, pin) }
                    restorePin = pin
                    pinError = null
                    restoreBytes = null
                    confirmData = data
                } catch (e: WrongPinException) {
                    pinError = wrongPin
                } catch (e: BadBackupException) {
                    restoreBytes = null
                    undo?.show(badFile)
                }
            }
        }
    }
    confirmData?.let { data ->
        AlertDialog(
            onDismissRequest = { confirmData = null },
            title = { Text(stringResource(R.string.restore_q)) },
            text = {
                Text(
                    stringResource(
                        R.string.restore_body, data.tenancies.count { it.deletedAt == null && it.status != "ENDED" },
                        fmtDate(if (data.exportedAt > 0) data.exportedAt.istDate() else today(), h),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmData = null
                    scope.launch {
                        // Keep a copy of what is on the phone now, in case the wrong file was picked.
                        withContext(Dispatchers.IO) {
                            val current = BackupIO.full(ctx, c)
                            if (current.rowCount > 0) {
                                val dir = File(ctx.filesDir, "backups").apply { mkdirs() }
                                File(dir, "before_restore.kbk").writeBytes(BackupFile.encode(current, restorePin))
                            }
                        }
                        withContext(Dispatchers.IO) { BackupIO.restore(ctx, c, data) }
                        c.repo.refresh()
                        c.settingsStore.setUpiAsked()
                        c.nav.home(0)
                        undo?.show(restoredMsg)
                    }
                }) { Text(stringResource(R.string.restore)) }
            },
            dismissButton = { TextButton(onClick = { confirmData = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ------------------------------------------------------------------------------- S15 reports

@Composable
fun ReportsScreen(world: World, s: Settings, property: PropertyEntity?) {
    val ctx = LocalContext.current
    val c = ctx.container
    val scope = rememberCoroutineScope()
    val h = hindi()
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today()).toString()) }
    var fyAnchor by rememberSaveable { mutableStateOf(today().toString()) }
    val ym = YearMonth.parse(month)
    val props = world.activeProperties
    val anchor = fyAnchor.date()
    val fyMonths = Summaries.financialYearMonths(anchor)
    val fyLabel = ReceiptNumberer.financialYear(anchor)
    val pid = property?.id
    val perMonth = fyMonths.map { m -> m to world.monthSummary(pid, m).collected }
    val total = perMonth.sumOf { it.second }
    val spent = fyMonths.map { m -> m to world.expensesOf(pid, m).sumOf { it.amount } }
    val totalSpent = spent.sumOf { it.second }
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.reports), { c.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Month view
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = ym.minusMonths(1).toString() }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_month)) }
                Text(fmtMonth(ym, h), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { month = ym.plusMonths(1).toString() }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_month)) }
            }
            props.forEach { p ->
                val m = world.monthSummary(p.id, ym)
                KCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        AmountLine(stringResource(R.string.report_charged), rupees(m.expected))
                        AmountLine(stringResource(R.string.report_received), rupees(m.received), color = K.colors.received)
                        AmountLine(stringResource(R.string.report_due), rupees(m.due), color = if (m.due > 0) K.colors.dueSoon else MaterialTheme.colorScheme.onSurface)
                        AmountLine(stringResource(R.string.report_collected), rupees(m.collected), strong = true)
                        val pr = world.profit(p.id, ym)
                        if (pr.spent > 0) {
                            AmountLine(stringResource(R.string.total_spent), rupees(pr.spent), color = K.colors.overdue)
                            AmountLine(stringResource(R.string.profit), rupees(pr.profit), strong = true)
                        }
                    }
                }
            }

            // Year view (financial year)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { fyAnchor = anchor.minusYears(1).toString() }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_year)) }
                Text(stringResource(R.string.fy_title, fyLabel), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { fyAnchor = anchor.plusYears(1).toString() }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_year)) }
            }
            Text(
                (property?.name ?: "") + " · " + stringResource(R.string.year_total, rupees(total)),
                style = MaterialTheme.typography.titleMedium, color = K.colors.received,
            )
            if (totalSpent > 0) Text(
                stringResource(R.string.total_spent) + " " + rupees(totalSpent) + " · " + stringResource(R.string.profit) + " " + rupees(total - totalSpent),
                style = MaterialTheme.typography.bodyMedium,
            )
            val max = perMonth.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1L
            // Small phone or large font: when 12 month names don't fit under the bars, name
            // every other month instead of cutting each name.
            val labelStyle = MaterialTheme.typography.labelSmall
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            val widest = perMonth.maxOfOrNull { (m, _) -> measurer.measure(fmtMonthShort(m, h).take(3), labelStyle, softWrap = false).size.width } ?: 0
            val density = LocalDensity.current
            val screen = LocalConfiguration.current.screenWidthDp
            val column = with(density) { ((screen - 32 - 11 * 4) / 12f).dp.toPx() }
            val everyOther = widest > column
            Row(Modifier.fillMaxWidth().height(160.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                perMonth.forEachIndexed { i, (m, v) ->
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth().fillMaxHeight((v.toFloat() / max).coerceIn(0.02f, 1f) * 0.85f)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (v > 0) K.colors.teal else K.colors.vacant),
                        )
                        val label = if (everyOther && i % 2 == 1) "" else fmtMonthShort(m, h).take(3)
                        Text(label, style = labelStyle, maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true))
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val f = runCatching { withContext(Dispatchers.IO) { Pdf.yearSummary(ctx, fyLabel, perMonth, total, property?.name ?: "", s, spent) } }.getOrNull() ?: return@launch
                        Share.shareFile(ctx, f, "application/pdf", ctx.getString(R.string.pdf_year_title) + " " + fyLabel, false)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.share_year_pdf)) }
            OutlinedButton(
                onClick = { scope.launch { CsvExport.share(ctx, world, pid, fyMonths, fyLabel) } },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.export_csv)) }
            TextButton(onClick = { c.nav.push(Screen.Expenses) }) { Text(stringResource(R.string.expenses)) }

            val past = world.pastWithDues
            if (past.isNotEmpty()) {
                SectionTitle(stringResource(R.string.past_with_dues))
                past.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clickable { c.nav.push(Screen.Tenant(t.id)) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(t.name + " · " + t.placeLabel, Modifier.weight(1f))
                        Text(rupees(t.due), color = K.colors.overdue)
                    }
                }
            }
            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }
    }
}

// ------------------------------------------------------------------------------- S19 receipt

@Composable
fun ReceiptScreen(world: World, s: Settings, tenancyId: String, paymentId: String) {
    val ctx = LocalContext.current
    val c = ctx.container
    val scope = rememberCoroutineScope()
    val h = hindi()
    val undo = LocalUndo.current
    val t = world.tenancy(tenancyId)
    val p = t?.let { (it.payments + it.depositPayments).firstOrNull { x -> x.id == paymentId } }
    var file by remember { mutableStateOf<File?>(null) }
    var page by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    val savedMsg = stringResource(R.string.receipt_saved)
    LaunchedEffect(tenancyId, paymentId, p?.updatedAt) {
        if (t == null || p == null) return@LaunchedEffect
        // A failed PDF (full storage, broken font) shows a message instead of closing the app.
        val f = runCatching { Actions.receiptFile(ctx, t, p, s) }.getOrNull()
        failed = f == null
        if (f == null) return@LaunchedEffect
        file = f
        page = withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { r ->
                        r.openPage(0).use { pg ->
                            val bmp = Bitmap.createBitmap(pg.width * 2, pg.height * 2, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            }.getOrNull()
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val f = file ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } } }
            undo?.show(savedMsg)
        }
    }
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.receipt) + (p?.receiptNo?.let { " $it" } ?: ""), { c.nav.pop() })
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            val bmp = page
            if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = stringResource(R.string.receipt), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            else Text(stringResource(if (failed) R.string.receipt_failed else R.string.loading), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        if (t != null && p != null) Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { scope.launch { Actions.sendReceipt(ctx, t, p, s, h, toWhatsApp = true) } }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(stringResource(R.string.share_whatsapp))
            }
            val shareOther = stringResource(R.string.share_other)
            val saveLabel = stringResource(R.string.save_to_phone)
            ActionRow(
                listOf(
                    KAction(Icons.Filled.Share, shareOther, KAction.Kind.OUTLINED) { scope.launch { Actions.sendReceipt(ctx, t, p, s, h, toWhatsApp = false) } },
                    KAction(Icons.Filled.Download, saveLabel, KAction.Kind.OUTLINED) { file?.let { save.launch(it.name) } },
                ),
            )
            if (t.tenant.phone2 != null) TextButton(onClick = {
                scope.launch {
                    val f = file ?: runCatching { Actions.receiptFile(ctx, t, p, s) }.getOrNull() ?: return@launch
                    Share.shareFile(ctx, f, "application/pdf", Actions.receiptText(t, p, s, h), true, t.tenant.phone2)
                }
            }) { Text(stringResource(R.string.also_send_parent)) }
        }
    }
}
