package com.kirayabook.app.ui

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.PropertyEntity
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.TenancyView
import com.kirayabook.app.data.World
import com.kirayabook.app.data.date
import com.kirayabook.app.data.electricity
import com.kirayabook.app.data.istDate
import com.kirayabook.app.data.today
import com.kirayabook.app.ui.theme.K
import com.kirayabook.rules.ElectricityMode
import com.kirayabook.rules.RowStatus
import com.kirayabook.rules.Summaries
import kotlinx.coroutines.launch
import java.time.YearMonth
import com.kirayabook.rules.RentIncrease

private enum class Filter { DUE, ALL, RECEIVED }

private fun sortRank(s: RowStatus) = when (s) {
    RowStatus.OVERDUE -> 0
    RowStatus.DUE_SOON -> 1
    RowStatus.UPCOMING -> 2
    RowStatus.PAID -> 3
    RowStatus.ADVANCE -> 4
}

/** Rooms that need this month's meter reading (S5 banner). */
fun readingsPending(world: World, p: PropertyEntity): Boolean {
    if (p.electricity != ElectricityMode.METER) return false
    val day = today()
    if (day.dayOfMonth < p.readingDay.coerceIn(1, 28)) return false
    val month = YearMonth.from(day)
    return world.roomsOf(p.id).filter { it.filled > 0 }.any { rv ->
        val last = world.lastReading(rv.room.id)
        last == null || YearMonth.from(last.readingDate.date()) != month
    }
}

/** Tenants with money due now who haven't been reminded today. */
fun toRemind(world: World, propertyId: String?): List<TenancyView> {
    val day = today()
    return world.live.filter { propertyId == null || it.property.id == propertyId }
        .filter { it.due > 0 && it.rowStatus(day).let { s -> s == RowStatus.OVERDUE || s == RowStatus.DUE_SOON } }
        .filter { !it.remindedOn(day) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeTab(world: World, s: Settings, property: PropertyEntity?) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val scope = rememberCoroutineScope()
    val h = hindi()
    if (property == null) return
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today()).toString()) }
    val ym = YearMonth.parse(month)
    var filter by rememberSaveable { mutableStateOf(Filter.DUE) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var paying by remember { mutableStateOf<String?>(null) }
    var celebrate by remember { mutableStateOf(false) }
    val day = today()

    val tenants = world.liveIn(property.id)
    val summary = world.monthSummary(property.id, ym)
    val streak = remember(world) { Summaries.onTimeStreak(world.tenancies.filter { it.property.id == property.id }.map { it.alloc }, day) }

    // Celebrate once per property per month when everything due this month is received (AC-32).
    val key = property.id + ":" + YearMonth.from(day).toString().replace("-", "")
    val thisMonth = ym == YearMonth.from(day)
    LaunchedEffect(summary.allReceived, thisMonth, key) {
        if (thisMonth && summary.allReceived && key !in s.celebrated) {
            celebrate = true
            c.settingsStore.markCelebrated(key)
        }
    }

    var raising by remember { mutableStateOf<Pair<String, Long>?>(null) }
    raising?.let { (id, amt) -> world.tenancy(id)?.let { ChangeRentDialog(it, amt) { raising = null } } }

    val rows = tenants
        .filter { q -> query.isBlank() || q.name.contains(query, true) || q.placeLabel.contains(query, true) || q.tenant.phone.contains(query) }
        .filter {
            when (filter) {
                Filter.DUE -> it.due > 0
                Filter.ALL -> true
                Filter.RECEIVED -> it.due == 0L
            }
        }
        .sortedWith(compareBy({ sortRank(it.rowStatus(day)) }, { it.oldestOpen?.dueDate ?: "9" }, { it.name }))

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                HomeTopBar(world, property, searching, query, { query = it }, { searching = it; if (!it) query = "" }) { id ->
                    scope.launch { c.settingsStore.setCurrentProperty(id) }
                }
            }
            item { MonthCard(ym, summary.received, summary.expected, summary.due, summary.progress, streak, { month = ym.minusMonths(1).toString() }, { month = ym.plusMonths(1).toString() }) }

            // Banners, only when they apply.
            if (readingsPending(world, property)) item {
                Banner("⚡", stringResource(R.string.banner_readings, fmtMonth(YearMonth.from(day), h))) { nav.push(Screen.Readings(property.id)) }
            }
            val remind = toRemind(world, property.id)
            if (remind.isNotEmpty()) item {
                Banner("💬", pluralStringResource(R.plurals.banner_reminders, remind.size, remind.size)) { nav.push(Screen.Reminders(property.id)) }
            }
            val increase = if (s.increaseOn) world.increaseDue(property.id, day, s.increaseMonths, s.increaseSnoozed) else emptyList()
            increase.firstOrNull()?.let { t ->
                item(key = "increase") {
                    val suggested = RentIncrease.raised(t.currentRent, 5)
                    KCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Column(Modifier.padding(16.dp)) {
                            Text("📈 " + stringResource(R.string.increase_title, t.name), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.increase_body, fmtShort(t.lastRentChange, h), rupees(t.currentRent), rupees(suggested)),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (increase.size > 1) Text(stringResource(R.string.increase_more, increase.size - 1), style = MaterialTheme.typography.bodySmall)
                            Row {
                                TextButton(onClick = { raising = t.id to suggested }) { Text(stringResource(R.string.change_rent)) }
                                TextButton(onClick = { scope.launch { c.settingsStore.snoozeIncrease(t.increaseKey) } }) { Text(stringResource(R.string.not_now)) }
                            }
                        }
                    }
                }
            }
            val monthNo = day.year * 100 + day.monthValue
            val backupOld = s.lastExportAt == 0L || s.lastExportAt.istDate().plusDays(30).isBefore(day)
            if (world.live.isNotEmpty() && backupOld && s.backupCardDismissedMonth != monthNo) item {
                KCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.padding(16.dp)) {
                        Text("🛟 " + stringResource(R.string.backup_card_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.backup_card_body), style = MaterialTheme.typography.bodyMedium)
                        Row {
                            TextButton(onClick = { nav.push(Screen.Backup) }) { Text(stringResource(R.string.backup_now)) }
                            TextButton(onClick = { scope.launch { c.settingsStore.dismissBackupCard(monthNo) } }) { Text(stringResource(R.string.later)) }
                        }
                    }
                }
            }
            if (day.monthValue == 4 && day.dayOfMonth <= 15 && world.tenancies.any { it.payments.isNotEmpty() }) item {
                Banner("🎉", stringResource(R.string.banner_year)) { nav.push(Screen.Reports) }
            }

            if (tenants.isEmpty()) {
                item {
                    EmptyState(
                        "🏠", stringResource(R.string.empty_home_title), stringResource(R.string.empty_home_body),
                        stringResource(R.string.add_tenant), { nav.push(Screen.TenantForm()) },
                        Modifier.padding(top = 24.dp),
                    )
                }
            } else {
                item {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        ChoiceChips(
                            listOf(
                                Filter.DUE to stringResource(R.string.filter_due),
                                Filter.ALL to stringResource(R.string.filter_all),
                                Filter.RECEIVED to stringResource(R.string.filter_received),
                            ),
                            filter, { filter = it },
                        )
                    }
                }
                if (rows.isEmpty()) item {
                    Text(
                        stringResource(if (filter == Filter.DUE) R.string.nothing_due else R.string.nothing_here),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
                items(rows, key = { it.id }) { t ->
                    TenantRow(
                        t, day,
                        onOpen = { nav.push(Screen.Tenant(t.id)) },
                        onReceived = { paying = t.id },
                        onRemind = { scope.launch { Actions.remind(ctx, t, s, h) } },
                    )
                }
            }
        }

        // "+ Tenant" pulses until the first tenant is added.
        val pulse = if (tenants.isEmpty() && !animationsOff()) {
            val inf = rememberInfiniteTransition(label = "pulse")
            inf.animateFloat(1f, 1.08f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p").value
        } else 1f
        ExtendedFloatingActionButton(
            onClick = { nav.push(Screen.TenantForm()) },
            icon = { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_tenant)) },
            text = { Text(stringResource(R.string.add_tenant_short)) },
            containerColor = K.colors.marigold,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).scale(pulse),
        )
        if (celebrate) Confetti { celebrate = false }
    }

    paying?.let { id ->
        world.tenancy(id)?.let { t -> PaymentSheet(t, s) { paying = null } }
    }
}

@Composable
private fun HomeTopBar(
    world: World,
    property: PropertyEntity,
    searching: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onSearching: (Boolean) -> Unit,
    onSwitch: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searching) {
            OutlinedTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onSearching(false) }) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
        } else {
            var open by remember { mutableStateOf(false) }
            val many = world.activeProperties.size > 1
            Box(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (many) open = true }, contentPadding = PaddingValues(0.dp)) {
                        Text(
                            property.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (many) Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.switch_property))
                    }
                }
                DropdownMenu(open, { open = false }) {
                    world.activeProperties.forEach { p ->
                        DropdownMenuItem(text = { Text(p.name) }, onClick = { open = false; onSwitch(p.id) })
                    }
                }
            }
            IconButton(onClick = { onSearching(true) }) { Icon(Icons.Filled.Search, stringResource(R.string.search)) }
        }
    }
}

@Composable
private fun MonthCard(
    ym: YearMonth, received: Long, expected: Long, due: Long, progress: Float, streak: Int,
    onPrev: () -> Unit, onNext: () -> Unit,
) {
    val h = hindi()
    KCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_month)) }
                Text(fmtMonth(ym, h), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_month)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(progress) {
                    Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(20.dp))
                Column {
                    Text(stringResource(R.string.received), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    CountingAmount(received, MaterialTheme.typography.headlineMedium, color = K.colors.received)
                    Text(stringResource(R.string.of_amount, rupees(expected)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    if (due > 0) {
                        Text(
                            stringResource(R.string.amount_due, rupees(due)), style = MaterialTheme.typography.titleMedium,
                            color = if (ym < YearMonth.from(today())) K.colors.overdue else K.colors.dueSoon,
                        )
                    } else if (expected > 0) {
                        Text("✓ " + stringResource(R.string.all_received), style = MaterialTheme.typography.titleMedium, color = K.colors.received)
                    }
                }
            }
            if (streak >= 2) {
                Spacer(Modifier.height(8.dp))
                Pill("🔥 " + pluralStringResource(R.plurals.streak, streak, streak), K.colors.marigold)
            }
        }
    }
}

@Composable
fun Banner(emoji: String, text: String, onClick: () -> Unit) {
    KCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.tertiaryContainer, onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

/** One line of the status shown under the name on every list. */
@Composable
fun statusLine(t: TenancyView, day: java.time.LocalDate): Pair<String, androidx.compose.ui.graphics.Color> {
    val h = hindi()
    val st = t.rowStatus(day)
    val leaving = t.leavingDate
    return when {
        t.isEnded -> stringResource(R.string.moved_out) to MaterialTheme.colorScheme.onSurfaceVariant
        t.due > 0 -> {
            val dueOn = t.oldestOpen?.dueDate?.date()
            val text = if (st == RowStatus.OVERDUE && dueOn != null) stringResource(R.string.due_since, rupees(t.due), fmtShort(dueOn, h))
            else if (dueOn != null) stringResource(R.string.due_on, rupees(t.due), fmtShort(dueOn, h))
            else stringResource(R.string.amount_due, rupees(t.due))
            text to statusColor(st)
        }
        t.advance > 0 -> stringResource(R.string.advance_amount, rupees(t.advance)) to K.colors.advance
        leaving != null -> stringResource(R.string.leaving_on, fmtShort(leaving, h)) to K.colors.dueSoon
        else -> stringResource(R.string.paid) to K.colors.received
    }
}

@Composable
fun TenantRow(t: TenancyView, day: java.time.LocalDate, onOpen: () -> Unit, onReceived: () -> Unit, onRemind: () -> Unit) {
    val st = t.rowStatus(day)
    val (line, color) = statusLine(t, day)
    KCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), onClick = onOpen) {
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(statusColor(st)))
            Box(Modifier.padding(12.dp).weight(1f)) {
                // Small phone or large font: the buttons go under the name so it keeps its width.
                // (Screen width, not BoxWithConstraints: this row is measured for its intrinsic height.)
                val inner = LocalConfiguration.current.screenWidthDp - 61
                val compact = inner < 300 * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val buttons: @Composable () -> Unit = {
                    if (t.due > 0) {
                        IconButton(onClick = onRemind) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.remind_whatsapp), tint = K.colors.teal)
                        }
                    }
                    FilledTonalButton(onClick = onReceived, contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Text(stringResource(R.string.received_btn), maxLines = 1, softWrap = false)
                    }
                }
                val info: @Composable (Modifier) -> Unit = { m ->
                    Column(m) {
                        Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.placeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(line, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.SemiBold)
                        if (t.remindedOn(day)) Text("✓ " + stringResource(R.string.reminded_today), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (compact) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(t.name, statusColor(st), 40.dp)
                            Spacer(Modifier.width(10.dp))
                            info(Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { buttons() }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(t.name, statusColor(st), 44.dp)
                        Spacer(Modifier.width(12.dp))
                        info(Modifier.weight(1f))
                        buttons()
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------- S8 payment

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentSheet(t: TenancyView, s: Settings, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val h = hindi()
    val done = thump()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var amount by rememberSaveable { mutableStateOf(amountText(t.due)) }
    var mode by rememberSaveable { mutableStateOf("UPI") }
    var reference by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today().toString()) }
    var purpose by rememberSaveable { mutableStateOf("DUES") }
    var tried by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val depositPending = (t.tenancy.depositAgreed - t.depositHeld).coerceAtLeast(0)
    val paise = parseAmount(amount)
    val savedMsg = stringResource(R.string.payment_saved)
    val sendLabel = stringResource(R.string.send_receipt)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.payment_from, t.name), style = MaterialTheme.typography.titleLarge)
            Text(t.placeLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyField(
                amount, { amount = it }, stringResource(R.string.amount) + " *",
                error = if (tried && (paise == null || paise <= 0)) stringResource(R.string.err_amount) else null,
            )
            val rent = t.currentRent
            val quick = buildList {
                if (purpose == "DUES") {
                    if (t.due > 0) add(t.due to stringResource(R.string.full_due, rupees(t.due)))
                    if (rent > 0 && rent != t.due) add(rent to stringResource(R.string.rent_only, rupees(rent)))
                } else if (depositPending > 0) {
                    add(depositPending to stringResource(R.string.deposit_held, rupees(depositPending)))
                }
            }
            if (quick.isNotEmpty()) ChoiceChips(quick, paise ?: -1L, { amount = amountText(it) })
            ChoiceChips(
                listOf("UPI", "CASH", "BANK", "CHEQUE").map { it to stringResource(modeLabel(it)) },
                mode, { mode = it },
            )
            if (mode != "CASH") TextInput(reference, { reference = it }, stringResource(R.string.reference))
            DateField(stringResource(R.string.date), date.date(), { date = it.toString() }, max = today())
            TextInput(note, { note = it }, stringResource(R.string.note))
            ChoiceChips(
                listOf("DUES" to stringResource(R.string.type_dues), "DEPOSIT" to stringResource(R.string.type_deposit)),
                purpose,
                { new ->
                    if (new != purpose) {
                        // Switching what the money is for switches the suggested amount too.
                        if (new == "DEPOSIT" && depositPending > 0 && paise == t.due) amount = amountText(depositPending)
                        if (new == "DUES" && paise == depositPending && t.due > 0) amount = amountText(t.due)
                    }
                    purpose = new
                },
            )
            if (paise != null && paise > t.due && purpose == "DUES" && t.due >= 0) {
                Text(
                    stringResource(R.string.extra_goes_advance, rupees(paise - t.due)),
                    style = MaterialTheme.typography.bodySmall, color = K.colors.advance,
                )
            }
            Button(
                onClick = {
                    tried = true
                    val p = paise ?: return@Button
                    if (p <= 0 || saving) return@Button
                    saving = true
                    scope.launch {
                        val cp = c.repo.checkpoint()
                        val pay = c.repo.recordPayment(t.id, p, date.date(), mode, reference, note, purpose, s.receiptPrefix)
                        done()
                        sheet.hide()
                        onDismiss()
                        undo?.show(
                            "$savedMsg · ${rupees(p)}",
                            action = { c.repo.restore(cp) },
                            secondLabel = sendLabel,
                            onSecond = {
                                undo?.launch {
                                    val fresh = c.repo.load().tenancy(t.id) ?: return@launch
                                    Actions.sendReceipt(ctx, fresh, pay, s, h)
                                }
                            },
                            millis = 8_000,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(12.dp))
        }
    }
}
