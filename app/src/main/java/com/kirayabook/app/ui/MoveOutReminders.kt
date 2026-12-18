package com.kirayabook.app.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.MoveOutPlanner
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.World
import com.kirayabook.app.data.date
import com.kirayabook.app.data.today
import com.kirayabook.app.share.Share
import com.kirayabook.app.ui.theme.K
import com.kirayabook.rules.Deduction
import com.kirayabook.rules.Phone
import com.kirayabook.rules.SettlementCalculator
import kotlinx.coroutines.launch

// ------------------------------------------------------------------------------- S13 move out

private class DedRow(reason: String = "", amount: String = "") {
    var reason by mutableStateOf(reason)
    var amount by mutableStateOf(amount)
}

@Composable
fun MoveOutScreen(world: World, s: Settings, id: String) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val h = hindi()
    val t = world.tenancy(id)
    if (t == null || t.isEnded) {
        androidx.compose.runtime.LaunchedEffect(Unit) { nav.pop() }
        return
    }
    var leaving by rememberSaveable { mutableStateOf((t.leavingDate ?: today()).toString()) }
    var prorate by rememberSaveable { mutableStateOf(SettlementCalculator.defaultProrate(t.cycle)) }
    var shortfallEdited by rememberSaveable { mutableStateOf(false) }
    var shortfall by rememberSaveable { mutableStateOf("") }
    val deds = remember { mutableStateListOf<DedRow>() }
    var refundMode by rememberSaveable { mutableStateOf("CASH") }
    var confirm by remember { mutableStateOf(false) }
    val leaveDate = leaving.date()
    val suggested = MoveOutPlanner.suggestedShortfall(t, leaveDate)
    val shortP = if (shortfallEdited) parseAmount(shortfall) ?: 0 else suggested
    val plan = MoveOutPlanner.plan(
        t, leaveDate, prorate, shortP,
        deds.mapNotNull { d -> parseAmount(d.amount)?.let { Deduction(d.reason.ifBlank { "-" }, it) } },
    )
    val movedMsg = stringResource(R.string.moved_out_done, t.name)
    val shareLabel = stringResource(R.string.share_statement)

    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(stringResource(R.string.move_out) + " · " + t.name, { nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DateField(stringResource(R.string.leaving_date) + " *", leaveDate, { leaving = it.toString() })
            t.tenancy.noticeGivenOn?.let {
                Text(stringResource(R.string.notice_given_line, fmtDate(it.date(), h), t.tenancy.noticeDays), style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.prorate_last), Modifier.weight(1f))
                LabeledSwitch(prorate, { prorate = it }, stringResource(R.string.prorate_last))
            }
            KCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AmountLine(stringResource(R.string.pdf_final_rent), rupees(plan.finalRent), note = fmtPeriod(plan.lastPeriod.start, plan.lastPeriod.end, h))
                    AmountLine(stringResource(R.string.dues_before_deposit), rupees(maxOf(0, plan.dues)))
                    if (plan.dues < 0) AmountLine(stringResource(R.string.advance_paid), rupees(-plan.dues), color = K.colors.advance)
                    AmountLine(stringResource(R.string.pdf_deposit_held), rupees(plan.depositHeld))
                    if (plan.depositToDues > 0) AmountLine(stringResource(R.string.pdf_deposit_to_dues), "− " + rupees(plan.depositToDues))
                    if (plan.deductionsTotal > 0) AmountLine(stringResource(R.string.deductions), "− " + rupees(plan.deductionsTotal))
                }
            }
            MoneyField(
                if (shortfallEdited) shortfall else amountText(suggested),
                { shortfall = it; shortfallEdited = true },
                stringResource(R.string.pdf_shortfall),
            )
            SectionTitle(stringResource(R.string.deductions))
            deds.forEachIndexed { i, d ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(d.reason, { d.reason = it }, label = { Text(stringResource(R.string.reason)) }, singleLine = true, modifier = Modifier.weight(1.4f))
                    OutlinedTextField(
                        d.amount, { v -> d.amount = v.filter { it.isDigit() }.take(8) }, label = { Text("₹") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { deds.removeAt(i) }) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
                }
            }
            TextButton(onClick = { deds.add(DedRow()) }) { Icon(Icons.Filled.Add, null); Text(stringResource(R.string.add_deduction)) }

            // The result in one large line.
            val (line, color) = when {
                plan.owes > 0 -> stringResource(R.string.tenant_owes, t.name, rupees(plan.owes)) to K.colors.overdue
                plan.refund > 0 -> stringResource(R.string.refund_to, rupees(plan.refund), t.name) to K.colors.received
                else -> stringResource(R.string.all_settled) to K.colors.received
            }
            KCard(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(line, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.padding(18.dp))
            }
            if (plan.refund > 0) ChoiceChips(listOf("CASH", "UPI", "BANK").map { it to stringResource(modeLabel(it)) }, refundMode, { refundMode = it })
            OutlinedButton(onClick = { scope.launch { Actions.shareSettlement(ctx, t, plan, s, h) } }, modifier = Modifier.fillMaxWidth()) {
                Text(shareLabel)
            }
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = { confirm = true },
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp).height(56.dp),
        ) { Text(stringResource(if (plan.refund > 0) R.string.record_refund_move_out else R.string.confirm_move_out)) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.confirm_move_out)) },
        text = { Text(stringResource(R.string.confirm_move_out_body, t.name, fmtDate(leaveDate, h))) },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                scope.launch {
                    val cp = c.repo.checkpoint()
                    c.repo.moveOut(t, plan, refundMode)
                    nav.pop()
                    undo?.show(
                        movedMsg, action = { c.repo.restore(cp) },
                        secondLabel = shareLabel,
                        onSecond = { undo?.launch { Actions.shareSettlement(ctx, t, plan, s, h) } },
                        millis = 8_000,
                    )
                }
            }) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------------------- S14 reminders

@Composable
fun RemindersScreen(world: World, s: Settings, propertyId: String?) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val scope = rememberCoroutineScope()
    val h = hindi()
    val day = today()
    // The list is fixed when the screen opens, so it doesn't jump while sending.
    val ids = remember {
        world.live.filter { (propertyId == null || it.property.id == propertyId) && it.due > 0 }
            .sortedWith(compareBy({ it.rowStatus(day).ordinal }, { it.name })).map { it.id }
    }
    val checked = remember { mutableStateListOf<String>().apply { addAll(ids) } }
    val parents = remember { mutableStateListOf<String>() }
    val sent = remember { mutableStateListOf<String>() }
    val hasWa = remember { Share.hasWhatsApp(ctx) }
    val queue = ids.filter { it in checked }
    val next = queue.firstOrNull { it !in sent }
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.reminders_title), { nav.pop() })
        if (ids.isEmpty()) {
            EmptyState("🎉", stringResource(R.string.no_dues_title), stringResource(R.string.no_dues_body), null, {}, Modifier.padding(top = 40.dp))
            return@Column
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.sent_progress, sent.count { it in queue }, queue.size), style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(
                progress = { if (queue.isEmpty()) 0f else sent.count { it in queue }.toFloat() / queue.size },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                color = K.colors.teal,
            )
            if (!hasWa) Text(stringResource(R.string.no_whatsapp_sms), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(ids, key = { it }) { tid ->
                val t = world.tenancy(tid) ?: return@items
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    LabeledCheckbox(tid in checked, { on -> if (on) checked.add(tid) else checked.remove(tid) }, t.name)
                    Column(Modifier.weight(1f)) {
                        Text(t.name + " · " + t.placeLabel, style = MaterialTheme.typography.titleMedium)
                        val (line, color) = statusLine(t, day)
                        Text(line, color = color, style = MaterialTheme.typography.bodyMedium)
                        if (t.tenant.phone2 != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LabeledCheckbox(tid in parents, { on -> if (on) parents.add(tid) else parents.remove(tid) }, stringResource(R.string.also_parent, Phone.pretty(t.tenant.phone2)))
                                Text(stringResource(R.string.also_parent, Phone.pretty(t.tenant.phone2)), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    when {
                        tid in sent -> Text("✓ " + stringResource(R.string.sent), color = K.colors.received)
                        t.remindedOn(day) -> Text(stringResource(R.string.reminded_today), style = MaterialTheme.typography.labelSmall)
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        next?.let { nid -> world.tenancy(nid) }?.let { t ->
            KCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(Actions.reminderText(t, s, h), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp), maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
        }
        Button(
            enabled = next != null,
            onClick = {
                val t = next?.let { world.tenancy(it) } ?: return@Button
                scope.launch {
                    val ok = Actions.remind(ctx, t, s, h)
                    if (t.id in parents) Actions.remind(ctx, t, s, h, toSecond = true)
                    if (ok) sent.add(t.id)
                }
            },
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(56.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, null)
            Spacer(Modifier.width(8.dp))
            val name = next?.let { world.tenancy(it)?.name }
            Text(
                when {
                    name == null -> stringResource(R.string.all_sent)
                    sent.isEmpty() -> stringResource(R.string.send_whatsapp_to, name)
                    else -> stringResource(R.string.send_next_to, name)
                },
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}
