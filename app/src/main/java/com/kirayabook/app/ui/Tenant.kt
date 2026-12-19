package com.kirayabook.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.kirayabook.app.MainActivity
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.ChargeEntity
import com.kirayabook.app.data.EarlierRent
import com.kirayabook.app.data.FieldCrypto
import com.kirayabook.app.data.NewTenant
import com.kirayabook.app.data.PaymentEntity
import com.kirayabook.app.data.PropertyEntity
import com.kirayabook.app.data.Repository
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.TenancyView
import com.kirayabook.app.data.World
import com.kirayabook.app.data.chargeType
import com.kirayabook.app.data.cycle
import com.kirayabook.app.data.date
import com.kirayabook.app.data.isPg
import com.kirayabook.app.data.today
import com.kirayabook.app.share.Share
import com.kirayabook.app.ui.theme.K
import com.kirayabook.rules.ChargeType
import com.kirayabook.rules.CycleMode
import com.kirayabook.rules.PeriodCalculator
import com.kirayabook.rules.Phone
import com.kirayabook.rules.PropertyDefaults
import com.kirayabook.rules.ProRata
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.kirayabook.app.share.Photos

/** A screen that shows an ID number keeps screenshots off while it is open. */
@Composable
fun SecureWhileShown() {
    val activity = LocalContext.current as? MainActivity ?: return
    DisposableEffect(Unit) {
        activity.secureScreens.value += 1
        onDispose { activity.secureScreens.value -= 1 }
    }
}

// ------------------------------------------------------------------------------- S6 tenant

private sealed class TimelineItem(val date: LocalDate, val order: Long) {
    class C(val c: ChargeEntity) : TimelineItem(c.dueDate.date(), c.createdAt)
    class P(val p: PaymentEntity) : TimelineItem(p.paidOn.date(), p.createdAt)
}

@Composable
fun TenantScreen(world: World, s: Settings, id: String) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val h = hindi()
    val t = world.tenancy(id)
    if (t == null) {
        LaunchedEffect0 { nav.pop() }
        return
    }
    var menu by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }
    var charging by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var chargeOpen by remember { mutableStateOf<ChargeEntity?>(null) }
    var paymentOpen by remember { mutableStateOf<PaymentEntity?>(null) }
    val day = today()
    val deletedMsg = stringResource(R.string.deleted)
    val cannotDelete = stringResource(R.string.cannot_delete_paid)

    Column(Modifier.fillMaxSize()) {
        BackBar(t.name, { nav.pop() }) {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options)) }
            DropdownMenu(menu, { menu = false }) {
                val item: @Composable (Int, () -> Unit) -> Unit = { label, onClick ->
                    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { menu = false; onClick() })
                }
                item(R.string.monthly_statement) { dialog = "statement" }
                if (!t.isEnded) {
                    item(R.string.edit_details) { nav.push(Screen.TenantForm(tenancyId = t.id)) }
                    item(R.string.add_charge) { charging = true }
                    item(R.string.change_rent) { dialog = "rent" }
                    item(R.string.move_room) { dialog = "move" }
                    if (t.tenancy.noticeGivenOn == null) item(R.string.give_notice) { dialog = "notice" }
                    else item(R.string.cancel_notice) { scope.launch { c.repo.cancelNotice(t.tenancy) } }
                    item(R.string.move_out) { nav.push(Screen.MoveOut(t.id)) }
                    item(R.string.delete_tenant) {
                        if (t.payments.isNotEmpty() || t.depositPayments.isNotEmpty()) undo?.show(cannotDelete)
                        else scope.launch {
                            val cp = c.repo.checkpoint()
                            if (c.repo.deleteTenancy(t.id)) {
                                nav.pop()
                                undo?.show(deletedMsg, action = { c.repo.restore(cp) })
                            }
                        }
                    }
                } else {
                    item(R.string.delete_forever) { dialog = "forever" }
                }
            }
        }

        val items = (t.charges.map { TimelineItem.C(it) } + (t.payments + t.depositPayments).map { TimelineItem.P(it) })
            .sortedWith(compareByDescending<TimelineItem> { it.date }.thenByDescending { it.order })
        val byMonth = items.groupBy { YearMonth.from(it.date) }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { TenantHeader(t, s, onReceived = { paying = true }) }
            item {
                val docs = world.photosOf(t.tenant.id)
                val deletedPhoto = stringResource(R.string.photo_deleted)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    PhotoStrip(
                        stringResource(R.string.documents), if (docs.isEmpty()) stringResource(R.string.documents_hint) else null, docs,
                        onAdd = { f -> scope.launch { c.repo.addPhoto(Repository.PHOTO_TENANT, t.tenant.id, f) } },
                        onDelete = { p ->
                            scope.launch {
                                c.repo.deletePhoto(p)
                                undo?.show(deletedPhoto, action = { c.repo.addPhoto(p.ownerType, p.ownerId, p.fileName) })
                            }
                        },
                    )
                }
            }
            if (t.recurring.any { it.endDate == null }) item {
                SectionTitle(stringResource(R.string.monthly_extras), Modifier.padding(horizontal = 16.dp))
                t.recurring.filter { it.endDate == null }.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(chargeLabel(ChargeType.valueOf(r.type))) + (if (r.note.isNotBlank()) " · ${r.note}" else ""),
                            Modifier.weight(1f),
                        )
                        Text(rupees(r.amount) + stringResource(R.string.per_month))
                        TextButton(onClick = { scope.launch { c.repo.stopRecurring(r) } }) { Text(stringResource(R.string.stop)) }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.history), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            if (items.isEmpty()) item {
                Text(stringResource(R.string.no_history), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            byMonth.forEach { (m, list) ->
                item(key = "m$m") {
                    Text(
                        fmtMonth(m, h), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    )
                }
                items(list, key = { (if (it is TimelineItem.C) "c" + it.c.id else "p" + (it as TimelineItem.P).p.id) }) { it ->
                    when (it) {
                        is TimelineItem.C -> ChargeRow(t, it.c, day) { chargeOpen = it.c }
                        is TimelineItem.P -> PaymentRow(it.p) { paymentOpen = it.p }
                    }
                }
            }
        }
    }

    if (paying) PaymentSheet(t, s) { paying = false }
    if (charging) ChargeSheet(world, t) { charging = false }
    when (dialog) {
        "rent" -> ChangeRentDialog(t) { dialog = null }
        "notice" -> NoticeDialog(t) { dialog = null }
        "move" -> MoveDialog(world, t) { dialog = null }
        "statement" -> StatementDialog(t, s) { dialog = null }
        "forever" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.delete_forever)) },
            text = { Text(stringResource(R.string.delete_forever_body)) },
            confirmButton = {
                TextButton(onClick = { dialog = null; scope.launch {
                    c.repo.deleteEndedForever(t.id)
                    val st = c.settingsStore.get()
                    withContext(Dispatchers.IO) { Photos.purge(ctx, c.repo.referencedFiles(listOf(st.signatureFile, st.logoFile))) }
                    nav.pop()
                } }) {
                    Text(stringResource(R.string.delete), color = K.colors.overdue)
                }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    chargeOpen?.let { ch -> ChargeActions(t, ch) { chargeOpen = null } }
    paymentOpen?.let { p ->
        PaymentActions(t, p, s, onDismiss = { paymentOpen = null })
    }
}

/** LaunchedEffect(Unit) without the import noise in early returns. */
@Composable
private fun LaunchedEffect0(block: suspend () -> Unit) = androidx.compose.runtime.LaunchedEffect(Unit) { block() }

@Composable
private fun TenantHeader(t: TenancyView, s: Settings, onReceived: () -> Unit) {
    val ctx = LocalContext.current
    val nav = ctx.container.nav
    val scope = rememberCoroutineScope()
    val h = hindi()
    val day = today()
    KCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(t.name, statusColor(t.rowStatus(day)), 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.placeLabel + " · " + t.property.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.clickable { Share.dial(ctx, t.tenant.phone) }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Phone, contentDescription = stringResource(R.string.call), tint = K.colors.teal, modifier = Modifier.padding(end = 4.dp))
                        Text(Phone.pretty(t.tenant.phone), style = MaterialTheme.typography.bodyLarge, color = K.colors.teal)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            val (big, color) = when {
                t.due > 0 -> stringResource(R.string.amount_due, rupees(t.due)) to statusColor(t.rowStatus(day))
                t.advance > 0 -> stringResource(R.string.advance_amount, rupees(t.advance)) to K.colors.advance
                else -> stringResource(R.string.all_clear) to K.colors.received
            }
            Text(big, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = color)
            Text(
                stringResource(R.string.rent_line, rupees(t.currentRent), Actions.dueRule(ctx, t)),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (t.tenancy.depositAgreed > 0 || t.depositHeld > 0) {
                val agreed = t.tenancy.depositAgreed
                val held = t.depositHeld
                val (line, lineColor) = when {
                    t.isEnded || held >= agreed -> stringResource(R.string.deposit_held, rupees(held)) to MaterialTheme.colorScheme.onSurfaceVariant
                    held == 0L -> stringResource(R.string.deposit_not_received, rupees(agreed)) to K.colors.dueSoon
                    else -> stringResource(R.string.deposit_part, rupees(held), rupees(agreed - held)) to K.colors.dueSoon
                }
                Text(line, style = MaterialTheme.typography.bodyMedium, color = lineColor)
            }
            t.leavingDate?.let { if (!t.isEnded) Pill(stringResource(R.string.leaving_on, fmtDate(it, h)), K.colors.dueSoon, Modifier.padding(top = 6.dp)) }
            if (t.isEnded) Pill(stringResource(R.string.moved_out), MaterialTheme.colorScheme.outline, Modifier.padding(top = 6.dp))
            t.tenant.idType?.let { type ->
                Text(
                    "$type: " + FieldCrypto.mask(FieldCrypto.decrypt(t.tenant.idNumberEnc)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            val receivedLabel = stringResource(R.string.received_btn)
            val remindLabel = stringResource(R.string.remind)
            val receiptLabel = stringResource(R.string.receipt)
            ActionRow(
                buildList {
                    add(KAction(Icons.Filled.Payments, receivedLabel, KAction.Kind.PRIMARY, onReceived))
                    if (t.due > 0) add(KAction(Icons.AutoMirrored.Filled.Send, remindLabel, KAction.Kind.TONAL) { scope.launch { Actions.remind(ctx, t, s, h) } })
                    t.lastPayment?.let { p -> add(KAction(Icons.AutoMirrored.Filled.ReceiptLong, receiptLabel, KAction.Kind.OUTLINED) { nav.push(Screen.Receipt(t.id, p.id)) }) }
                },
                Modifier.testTag("tenant_actions"),
            )
            if (t.tenant.phone2 != null && t.due > 0) {
                TextButton(onClick = { scope.launch { Actions.remind(ctx, t, s, h, toSecond = true) } }) {
                    Text(stringResource(R.string.also_remind_parent))
                }
            }
        }
    }
}

@Composable
private fun ChargeRow(t: TenancyView, ch: ChargeEntity, day: LocalDate, onClick: () -> Unit) {
    val h = hindi()
    val st0 = t.alloc.state(ch.id)
    val type = ch.chargeType
    val label = when {
        ch.note == Repository.EARLIER_DUES -> stringResource(R.string.earlier_dues)
        ch.note == Repository.ADVANCE_RETURNED -> stringResource(R.string.advance_returned)
        else -> stringResource(chargeLabel(type))
    }
    val sub = when {
        type == ChargeType.RENT || type == ChargeType.ELECTRICITY -> fmtPeriod(ch.periodStart.date(), ch.periodEnd.date(), h) +
            (if (ch.note.isNotBlank() && type == ChargeType.ELECTRICITY) " · ${electricityNote(ch.note)}" else "")
        ch.note.isNotBlank() && ch.note != Repository.EARLIER_DUES && ch.note != Repository.ADVANCE_RETURNED -> ch.note
        else -> fmtDate(ch.dueDate.date(), h)
    }
    val (status, color) = when {
        ch.waived -> stringResource(R.string.waived) to MaterialTheme.colorScheme.outline
        st0 == null -> "" to MaterialTheme.colorScheme.onSurface
        else -> chargeStatus(st0.open, st0.paid, ch, day)
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                rupees(ch.amount), style = MaterialTheme.typography.titleMedium,
                textDecoration = if (ch.waived) TextDecoration.LineThrough else null,
            )
            if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.labelMedium, color = color)
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun chargeStatus(open: Long, paid: Long, ch: ChargeEntity, day: LocalDate): Pair<String, androidx.compose.ui.graphics.Color> {
    val h = hindi()
    return when {
        open <= 0 -> stringResource(R.string.paid) to K.colors.received
        paid > 0 -> stringResource(R.string.part_paid, rupees(open)) to K.colors.dueSoon
        ch.dueDate.date() < day -> stringResource(R.string.overdue) to K.colors.overdue
        else -> stringResource(R.string.due_short, fmtShort(ch.dueDate.date(), h)) to K.colors.dueSoon
    }
}

@Composable
private fun PaymentRow(p: PaymentEntity, onClick: () -> Unit) {
    val h = hindi()
    val label = when {
        p.purpose == "DEPOSIT" -> stringResource(R.string.deposit_received)
        p.note == Repository.FROM_DEPOSIT -> stringResource(R.string.from_deposit)
        else -> stringResource(R.string.payment_received)
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = K.colors.received)
            Text(
                fmtDate(p.paidOn.date(), h) + " · " + stringResource(modeLabel(p.mode)) + (if (p.receiptNo.isNotBlank()) " · ${p.receiptNo}" else ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("+ " + rupees(p.amount), style = MaterialTheme.typography.titleMedium, color = K.colors.received)
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChargeActions(t: TenancyView, ch: ChargeEntity, onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf(amountText(ch.amount)) }
    val msg = stringResource(R.string.saved)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(chargeLabel(ch.chargeType)), style = MaterialTheme.typography.titleLarge)
            MoneyField(amount, { amount = it }, stringResource(R.string.amount))
            Button(
                onClick = {
                    val a = parseAmount(amount) ?: return@Button
                    scope.launch {
                        val cp = c.repo.checkpoint()
                        c.repo.updateCharge(ch.copy(amount = a))
                        onDismiss()
                        undo?.show(msg, action = { c.repo.restore(cp) })
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.save)) }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val cp = c.repo.checkpoint()
                        c.repo.setWaived(ch, !ch.waived)
                        onDismiss()
                        undo?.show(msg, action = { c.repo.restore(cp) })
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (ch.waived) R.string.unwaive else R.string.waive)) }
            if (ch.sourceKey == null || ch.electricityBillId != null) {
                TextButton(
                    onClick = {
                        scope.launch {
                            val cp = c.repo.checkpoint()
                            c.repo.deleteCharge(ch)
                            onDismiss()
                            undo?.show(msg, action = { c.repo.restore(cp) })
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.delete), color = K.colors.overdue) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentActions(t: TenancyView, p: PaymentEntity, s: Settings, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val h = hindi()
    val msg = stringResource(R.string.deleted)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(rupees(p.amount) + " · " + fmtDate(p.paidOn.date(), h), style = MaterialTheme.typography.titleLarge)
            if (p.receiptNo.isNotBlank()) {
                Button(onClick = { onDismiss(); c.nav.push(Screen.Receipt(t.id, p.id)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.see_receipt))
                }
                OutlinedButton(onClick = { scope.launch { Actions.sendReceipt(ctx, t, p, s, h); onDismiss() } }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.send_receipt))
                }
            }
            TextButton(
                onClick = {
                    scope.launch {
                        val cp = c.repo.checkpoint()
                        c.repo.deletePayment(p)
                        onDismiss()
                        undo?.show(msg, action = { c.repo.restore(cp) })
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.delete_payment), color = K.colors.overdue) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun ChangeRentDialog(t: TenancyView, suggested: Long? = null, onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf(amountText(suggested ?: t.currentRent)) }
    val next = remember { PeriodCalculator.periodContaining(t.startDate, t.cycle, t.tenancy.dueDay, today(), t.cycleMonths).end.plusDays(1) }
    var from by remember { mutableStateOf(next) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_rent)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MoneyField(amount, { amount = it }, stringResource(R.string.new_rent))
                DateField(stringResource(R.string.from_date), from, { from = it })
                Text(stringResource(R.string.change_rent_note), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = parseAmount(amount) ?: return@TextButton
                if (a <= 0) return@TextButton
                scope.launch { c.repo.changeRent(t.id, a, from); onDismiss() }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Pick a month and share that month's statement PDF (version 1.1). */
@Composable
private fun StatementDialog(t: TenancyView, s: Settings, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val undo = LocalUndo.current
    val h = hindi()
    val failed = stringResource(R.string.receipt_failed)
    var month by remember { mutableStateOf(YearMonth.from(today())) }
    val first = YearMonth.from(t.startDate)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.monthly_statement)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = month > first, onClick = { month = month.minusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_month))
                    }
                    Text(fmtMonth(month, h), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                    IconButton(enabled = month < YearMonth.from(today()), onClick = { month = month.plusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_month))
                    }
                }
                val st = remember(month, t) { Actions.statement(ctx, t, month, h) }
                Text(stringResource(R.string.statement_summary, rupees(st.charged), rupees(st.paid)), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch { if (!Actions.shareStatement(ctx, t, month, s, h, toWhatsApp = true)) undo?.show(failed) }
                onDismiss()
            }) { Text(stringResource(R.string.send_whatsapp)) }
        },
        dismissButton = {
            TextButton(onClick = {
                scope.launch { if (!Actions.shareStatement(ctx, t, month, s, h, toWhatsApp = false)) undo?.show(failed) }
                onDismiss()
            }) { Text(stringResource(R.string.share)) }
        },
    )
}

@Composable
private fun NoticeDialog(t: TenancyView, onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val h = hindi()
    var given by remember { mutableStateOf(today()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.give_notice)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(stringResource(R.string.notice_given_on), given, { given = it }, max = today())
                Text(
                    stringResource(R.string.notice_leaving, fmtDate(given.plusDays(t.tenancy.noticeDays.toLong()), h)),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        },
        confirmButton = { TextButton(onClick = { scope.launch { c.repo.giveNotice(t.tenancy, given); onDismiss() } }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MoveDialog(world: World, t: TenancyView, onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val beds = world.activeProperties.flatMap { p -> world.emptyBeds(p.id).map { Triple(p, it.first, it.second) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_room)) },
        text = {
            if (beds.isEmpty()) Text(stringResource(R.string.no_empty_beds))
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                beds.forEach { (p, r, b) ->
                    val label = (if (world.activeProperties.size > 1) p.name + " · " else "") + r.name + if (p.isPg) " · " + b.label else ""
                    Text(
                        label,
                        Modifier.fillMaxWidth().clickable { scope.launch { c.repo.moveTo(t.tenancy, b.id); onDismiss() } }.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------------------- S9 charge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChargeSheet(world: World, t: TenancyView, onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    var type by rememberSaveable { mutableStateOf(ChargeType.MAINTENANCE.name) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today().toString()) }
    var repeat by rememberSaveable { mutableStateOf(false) }
    var scopeOf by rememberSaveable { mutableStateOf("ONE") }
    var tried by remember { mutableStateOf(false) }
    val msg = stringResource(R.string.charge_added)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.add_charge), style = MaterialTheme.typography.titleLarge)
            ChoiceChips(
                listOf(ChargeType.MAINTENANCE, ChargeType.FOOD, ChargeType.WATER, ChargeType.ELECTRICITY, ChargeType.REPAIR, ChargeType.OTHER)
                    .map { it.name to stringResource(chargeLabel(it)) },
                type, { type = it },
            )
            val p = parseAmount(amount)
            MoneyField(amount, { amount = it }, stringResource(R.string.amount) + " *", error = if (tried && (p == null || p <= 0)) stringResource(R.string.err_amount) else null)
            TextInput(note, { note = it }, stringResource(R.string.note))
            DateField(stringResource(R.string.date), date.date(), { date = it.toString() })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.repeat_monthly), Modifier.weight(1f))
                LabeledSwitch(repeat, { repeat = it }, stringResource(R.string.repeat_monthly))
            }
            Text(stringResource(R.string.apply_to), style = MaterialTheme.typography.labelLarge)
            ChoiceChips(
                listOf(
                    "ONE" to stringResource(R.string.apply_this),
                    "ROOM" to stringResource(R.string.apply_room),
                    "ALL" to stringResource(R.string.apply_property),
                ),
                scopeOf, { scopeOf = it },
            )
            Button(
                onClick = {
                    tried = true
                    val a = p ?: return@Button
                    if (a <= 0) return@Button
                    val ids = when (scopeOf) {
                        "ROOM" -> world.liveIn(t.property.id).filter { it.room?.id == t.room?.id }.map { it.id }
                        "ALL" -> world.liveIn(t.property.id).map { it.id }
                        else -> listOf(t.id)
                    }.ifEmpty { listOf(t.id) }
                    scope.launch {
                        val cp = c.repo.checkpoint()
                        c.repo.addCharge(ids, ChargeType.valueOf(type), a, note, date.date(), repeat)
                        onDismiss()
                        undo?.show(msg, action = { c.repo.restore(cp) })
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(stringResource(R.string.save)) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ------------------------------------------------------------------------------- S7 tenant form

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TenantForm(world: World, s: Settings, tenancyId: String?, bedId: String?, current: PropertyEntity?) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val scope = rememberCoroutineScope()
    val h = hindi()
    val editing = tenancyId?.let { world.tenancy(it) }
    if (editing != null) SecureWhileShown()

    var name by rememberSaveable { mutableStateOf(editing?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(editing?.tenant?.phone ?: "") }
    var bed by rememberSaveable { mutableStateOf(editing?.tenancy?.bedId ?: bedId) }
    val bedInfo = world.beds.firstOrNull { it.id == bed }
    val roomInfo = bedInfo?.let { b -> world.rooms.firstOrNull { it.id == b.roomId } }
    val prop = roomInfo?.let { world.property(it.propertyId) } ?: current
    var rent by rememberSaveable { mutableStateOf(editing?.let { amountText(it.currentRent) } ?: roomInfo?.let { amountText(it.defaultRent) } ?: "") }
    var moveIn by rememberSaveable { mutableStateOf(editing?.tenancy?.startDate ?: today().toString()) }
    var more by rememberSaveable { mutableStateOf(editing != null) }
    val defaults = prop?.let { PropertyDefaults.of(com.kirayabook.rules.PropertyType.valueOf(it.type)) }
    var deposit by rememberSaveable { mutableStateOf(editing?.let { amountText(it.tenancy.depositAgreed) } ?: "") }
    var depositTouched by rememberSaveable { mutableStateOf(editing != null) }
    var depositNow by rememberSaveable { mutableStateOf(false) }
    var depositMode by rememberSaveable { mutableStateOf("CASH") }
    var dueDay by rememberSaveable { mutableStateOf((editing?.tenancy?.dueDay ?: prop?.dueDay ?: 5).toString()) }
    var notice by rememberSaveable { mutableStateOf((editing?.tenancy?.noticeDays ?: defaults?.noticeDays ?: 30).toString()) }
    var phone2 by rememberSaveable { mutableStateOf(editing?.tenant?.phone2 ?: "") }
    var idType by rememberSaveable { mutableStateOf(editing?.tenant?.idType ?: "") }
    var idNumber by rememberSaveable { mutableStateOf(editing?.tenant?.idNumberEnc?.let { FieldCrypto.decrypt(it) } ?: "") }
    var emergencyName by rememberSaveable { mutableStateOf(editing?.tenant?.emergencyName ?: "") }
    var emergencyPhone by rememberSaveable { mutableStateOf(editing?.tenant?.emergencyPhone ?: "") }
    var notes by rememberSaveable { mutableStateOf(editing?.tenant?.notes ?: "") }
    var fullFirst by rememberSaveable { mutableStateOf(false) }
    var earlier by rememberSaveable { mutableStateOf(EarlierRent.ALL_PAID.name) }
    var earlierAmount by rememberSaveable { mutableStateOf("") }
    var cycleMonths by rememberSaveable { mutableStateOf(editing?.cycleMonths ?: 1) }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var welcomeFor by remember { mutableStateOf<String?>(null) }
    var bedPicker by remember { mutableStateOf(false) }

    val rentPaise = parseAmount(rent)
    // Pre-fill the rent and deposit from the room when a bed is picked.
    androidx.compose.runtime.LaunchedEffect(bed) {
        if (editing == null && roomInfo != null) {
            rent = amountText(roomInfo.defaultRent)
            if (!depositTouched) deposit = if ((defaults?.depositMonths ?: 0) > 0) amountText(roomInfo.defaultRent * defaults!!.depositMonths) else ""
        }
    }

    val moveInDate = moveIn.date()
    val mode = prop?.cycle ?: CycleMode.FIXED_DATE
    val due = dueDay.toIntOrNull()?.coerceIn(1, 28) ?: 5
    val period = PeriodCalculator.periodContaining(moveInDate, mode, if (mode == CycleMode.FIXED_DATE) due else moveInDate.dayOfMonth, maxOf(today(), moveInDate), cycleMonths)
    val isOld = editing == null && period.start > moveInDate
    val partFirst = editing == null && !isOld && ProRata.firstMonthIsPart(mode, moveInDate)

    val phoneOk = Phone.isValid(phone)
    val errRequired = stringResource(R.string.err_required)
    val pickContact = rememberContactPicker { n, p ->
        phone = Phone.tenDigits(p) ?: p.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' }.take(16)
        if (name.isBlank()) name = n.trim()
    }
    val pickEmergency = rememberContactPicker { n, p ->
        emergencyPhone = Phone.tenDigits(p) ?: p
        if (emergencyName.isBlank()) emergencyName = n.trim()
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(stringResource(if (editing != null) R.string.edit_tenant else R.string.add_tenant), { nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextInput(name, { name = it }, stringResource(R.string.name) + " *", error = if (tried && name.isBlank()) errRequired else null)
            TextInput(
                phone, { phone = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' }.take(16) }, stringResource(R.string.phone) + " *",
                keyboard = KeyboardType.Phone, error = if (tried && !phoneOk) stringResource(R.string.err_phone) else null,
                supporting = stringResource(R.string.phone_hint),
                trailing = { ContactButton(pickContact) },
            )
            if (editing == null) {
                // Room and bed picker: only empty beds.
                Box {
                    OutlinedButton(onClick = { bedPicker = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text(
                            if (roomInfo != null) stringResource(R.string.room) + ": " + roomInfo.name + (if (prop?.isPg == true && bedInfo != null) " · " + bedInfo.label else "")
                            else stringResource(R.string.pick_room) + " *",
                            color = if (tried && bed == null) K.colors.overdue else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    DropdownMenu(bedPicker, { bedPicker = false }) {
                        val props = world.activeProperties
                        val empty = props.flatMap { p -> world.emptyBeds(p.id).map { Triple(p, it.first, it.second) } }
                        if (empty.isEmpty()) DropdownMenuItem(text = { Text(stringResource(R.string.no_empty_beds)) }, onClick = { bedPicker = false })
                        empty.forEach { (p, r, b) ->
                            DropdownMenuItem(
                                text = { Text((if (props.size > 1) p.name + " · " else "") + r.name + if (p.isPg) " · " + b.label else "") },
                                onClick = { bed = b.id; bedPicker = false },
                            )
                        }
                    }
                }
                MoneyField(rent, { rent = it }, stringResource(R.string.rent_per_month) + " *", error = if (tried && (rentPaise == null || rentPaise <= 0)) stringResource(R.string.err_amount) else null)
                DateField(stringResource(R.string.move_in_date) + " *", moveInDate, { moveIn = it.toString() })

                if (isOld) {
                    KCard(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.earlier_rent_q, fmtDate(period.start, h)), style = MaterialTheme.typography.bodyLarge)
                            ChoiceChips(
                                listOf(EarlierRent.ALL_PAID.name to stringResource(R.string.earlier_all_paid), EarlierRent.SOME_DUE.name to stringResource(R.string.earlier_some_due)),
                                earlier, { earlier = it },
                            )
                            if (earlier == EarlierRent.SOME_DUE.name) MoneyField(earlierAmount, { earlierAmount = it }, stringResource(R.string.earlier_amount))
                        }
                    }
                }
                if (partFirst && rentPaise != null && rentPaise > 0) {
                    val days = moveInDate.lengthOfMonth() - moveInDate.dayOfMonth + 1
                    KCard(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                if (fullFirst) stringResource(R.string.first_month_full, rupees(rentPaise))
                                else stringResource(R.string.first_month_part, rupees(ProRata.firstMonthFixed(rentPaise, moveInDate)), days),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.charge_full_month), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                LabeledSwitch(fullFirst, { fullFirst = it }, stringResource(R.string.charge_full_month))
                            }
                        }
                    }
                }
            }

            TextButton(onClick = { more = !more }) {
                Text(stringResource(R.string.more_details))
                Icon(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
            }
            if (more) {
                if (editing == null) {
                    MoneyField(deposit, { deposit = it; depositTouched = true }, stringResource(R.string.deposit_amount))
                    if ((parseAmount(deposit) ?: 0) > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.deposit_received_now), Modifier.weight(1f))
                        LabeledSwitch(depositNow, { depositNow = it }, stringResource(R.string.deposit_received_now))
                    }
                    if ((parseAmount(deposit) ?: 0) > 0 && depositNow) ChoiceChips(
                        listOf("UPI" to stringResource(R.string.mode_upi), "CASH" to stringResource(R.string.mode_cash), "BANK" to stringResource(R.string.mode_bank)),
                        depositMode, { depositMode = it },
                    )
                    if (mode == CycleMode.FIXED_DATE) {
                        TextInput(
                            dueDay, { dueDay = it.filter { ch -> ch.isDigit() }.take(2) }, stringResource(R.string.rent_due_day),
                            keyboard = KeyboardType.Number, supporting = stringResource(R.string.due_rule_fixed, due),
                        )
                    } else {
                        Text(stringResource(R.string.due_rule_joining, moveInDate.dayOfMonth), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(stringResource(R.string.rent_cycle), style = MaterialTheme.typography.labelLarge)
                    ChoiceChips(
                        listOf(1 to R.string.cycle_monthly, 3 to R.string.cycle_quarterly, 6 to R.string.cycle_half_yearly, 12 to R.string.cycle_yearly)
                            .map { (n, l) -> n.toString() to stringResource(l) },
                        cycleMonths.toString(), { cycleMonths = it.toInt() },
                    )
                    if (cycleMonths > 1 && rentPaise != null && rentPaise > 0) Text(
                        stringResource(R.string.cycle_amount_line, rupees(rentPaise * cycleMonths), cycleMonths),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    MoneyField(deposit, { deposit = it }, stringResource(R.string.deposit_amount))
                }
                TextInput(notice, { notice = it.filter { ch -> ch.isDigit() }.take(3) }, stringResource(R.string.notice_days), keyboard = KeyboardType.Number)
                TextInput(phone2, { phone2 = it }, stringResource(R.string.second_phone), keyboard = KeyboardType.Phone, supporting = stringResource(R.string.second_phone_hint))
                Text(stringResource(R.string.id_type), style = MaterialTheme.typography.labelLarge)
                ChoiceChips(
                    listOf("Aadhaar", "PAN", "DL", "Voter ID", "Other").map { it to it },
                    idType, { idType = if (idType == it) "" else it },
                )
                if (idType.isNotBlank()) TextInput(idNumber, { idNumber = it }, stringResource(R.string.id_number), supporting = stringResource(R.string.id_number_hint))
                TextInput(emergencyName, { emergencyName = it }, stringResource(R.string.emergency_name))
                TextInput(
                    emergencyPhone, { emergencyPhone = it }, stringResource(R.string.emergency_phone), keyboard = KeyboardType.Phone,
                    trailing = { ContactButton(pickEmergency) },
                )
                TextInput(notes, { notes = it }, stringResource(R.string.notes), singleLine = false)
            }
            Spacer(Modifier.height(8.dp))
        }
        Button(
            enabled = !busy,
            onClick = {
                tried = true
                if (name.isBlank() || !phoneOk) return@Button
                val dep = parseAmount(deposit) ?: 0
                if (editing != null) {
                    busy = true
                    scope.launch {
                        c.repo.updateTenant(
                            editing.tenant.copy(
                                name = name.trim(), phone = phone.trim(), phone2 = phone2.ifBlank { null },
                                idType = idType.ifBlank { null }, emergencyName = emergencyName.ifBlank { null },
                                emergencyPhone = emergencyPhone.ifBlank { null }, notes = notes.ifBlank { null },
                            ),
                            idNumber.ifBlank { null },
                            editing.tenancy.copy(noticeDays = notice.toIntOrNull() ?: 30, depositAgreed = dep),
                        )
                        nav.pop()
                    }
                    return@Button
                }
                val b = bed ?: return@Button
                val r = rentPaise ?: return@Button
                if (r <= 0) return@Button
                busy = true
                scope.launch {
                    val id = c.repo.addTenant(
                        NewTenant(
                            name = name, phone = phone, bedId = b, rent = r, moveIn = moveInDate,
                            deposit = dep, depositReceivedNow = depositNow && dep > 0, depositMode = depositMode,
                            dueDay = if (mode == CycleMode.FIXED_DATE) due else null,
                            noticeDays = notice.toIntOrNull() ?: 30,
                            phone2 = phone2, idType = idType, idNumber = idNumber.ifBlank { null },
                            emergencyName = emergencyName, emergencyPhone = emergencyPhone, notes = notes,
                            firstMonthFull = fullFirst,
                            earlier = EarlierRent.valueOf(earlier),
                            earlierAmount = if (isOld) parseAmount(earlierAmount) ?: 0 else 0,
                            cycleMonths = cycleMonths,
                        ),
                        s.receiptPrefix,
                    )
                    busy = false
                    welcomeFor = id
                }
            },
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp).height(56.dp),
        ) { Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium) }
    }

    welcomeFor?.let { id ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val done = { welcomeFor = null; nav.replace(Screen.Tenant(id)) }
        ModalBottomSheet(onDismissRequest = done, sheetState = sheet) {
            Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("🎉 " + stringResource(R.string.tenant_added, name.trim()), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.welcome_q), style = MaterialTheme.typography.bodyLarge)
                Button(
                    onClick = {
                        scope.launch {
                            c.repo.load().tenancy(id)?.let { Actions.welcome(ctx, it, s, h) }
                            done()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(stringResource(R.string.send_welcome)) }
                TextButton(onClick = done, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.later)) }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
