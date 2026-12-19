package com.kirayabook.app.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kirayabook.app.R
import com.kirayabook.app.data.ExpenseEntity
import com.kirayabook.app.data.PhotoEntity
import com.kirayabook.app.data.PropertyEntity
import com.kirayabook.app.data.Repository
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.World
import com.kirayabook.app.data.date
import com.kirayabook.app.share.Share
import com.kirayabook.rules.Csv
import com.kirayabook.rules.ExpenseType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import com.kirayabook.app.data.today
import com.kirayabook.app.container
import com.kirayabook.app.data.newId
import com.kirayabook.app.ui.theme.K

fun expenseLabel(type: String): Int = when (runCatching { ExpenseType.valueOf(type) }.getOrDefault(ExpenseType.OTHER)) {
    ExpenseType.REPAIR -> R.string.exp_repair
    ExpenseType.ELECTRICITY_BILL -> R.string.exp_electricity
    ExpenseType.WATER -> R.string.exp_water
    ExpenseType.MAINTENANCE -> R.string.exp_maintenance
    ExpenseType.SALARY -> R.string.exp_salary
    ExpenseType.TAX -> R.string.exp_tax
    ExpenseType.LOAN -> R.string.exp_loan
    ExpenseType.OTHER -> R.string.exp_other
}

// ------------------------------------------------------------------------------- expenses (v1.1)

@Composable
fun ExpensesScreen(world: World, s: Settings, property: PropertyEntity?) {
    val ctx = LocalContext.current
    val c = ctx.container
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val h = hindi()
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today()).toString()) }
    var editing by remember { mutableStateOf<ExpenseEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    val ym = YearMonth.parse(month)
    val pid = property?.id
    val list = world.expensesOf(pid, ym)
    val profit = world.profit(pid, ym)
    val deleted = stringResource(R.string.expense_deleted)
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.expenses), { c.nav.pop() })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = ym.minusMonths(1).toString() }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_month)) }
                    Text(fmtMonth(ym, h), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { month = ym.plusMonths(1).toString() }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_month)) }
                }
            }
            item {
                KCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        AmountLine(stringResource(R.string.report_received), rupees(profit.received), color = K.colors.received)
                        AmountLine(stringResource(R.string.total_spent), rupees(profit.spent), color = K.colors.overdue)
                        AmountLine(stringResource(R.string.profit), rupees(profit.profit), strong = true)
                    }
                }
            }
            if (list.isEmpty()) item {
                EmptyState("🧾", stringResource(R.string.no_expenses), stringResource(R.string.no_expenses_body), null, {})
            }
            items(list, key = { it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().clickable { editing = e }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(expenseLabel(e.type)), style = MaterialTheme.typography.titleMedium)
                        Text(
                            fmtShort(e.date.date(), h) + if (e.note.isNotBlank()) " · " + e.note else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(rupees(e.amount), style = MaterialTheme.typography.titleMedium)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        Button(
            enabled = property != null,
            onClick = { adding = true },
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(56.dp),
        ) { Text(stringResource(R.string.add_expense), style = MaterialTheme.typography.titleMedium) }
    }
    if (adding && property != null) ExpenseSheet(world, null, property.id, ym) { adding = false }
    editing?.let { e ->
        ExpenseSheet(world, e, e.propertyId, ym, onDelete = {
            editing = null
            scope.launch {
                c.repo.deleteExpense(e)
                undo?.show(deleted, action = { c.repo.saveExpense(e.copy(deletedAt = null)) })
            }
        }) { editing = null }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseSheet(world: World, e: ExpenseEntity?, propertyId: String, month: YearMonth, onDelete: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val undo = LocalUndo.current
    val start = e?.date?.date() ?: today().let { if (YearMonth.from(it) == month) it else month.atEndOfMonth().coerceAtMost(it) }
    var date by rememberSaveable { mutableStateOf(start.toString()) }
    var type by rememberSaveable { mutableStateOf(e?.type ?: ExpenseType.REPAIR.name) }
    var amount by rememberSaveable { mutableStateOf(e?.amount?.let { amountText(it) } ?: "") }
    var note by rememberSaveable { mutableStateOf(e?.note ?: "") }
    // The new expense's id, so a bill photo taken before saving is tied to it.
    val id = rememberSaveable { e?.id ?: newId() }
    var err by remember { mutableStateOf<String?>(null) }
    val needAmount = stringResource(R.string.err_amount)
    val saved = stringResource(R.string.saved)
    val photoDeleted = stringResource(R.string.photo_deleted)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(if (e == null) R.string.add_expense else R.string.edit_expense), style = MaterialTheme.typography.titleLarge)
            MoneyField(amount, { amount = it; err = null }, stringResource(R.string.amount), error = err)
            ChoiceChips(ExpenseType.entries.map { it.name to stringResource(expenseLabel(it.name)) }, type, { type = it })
            DateField(stringResource(R.string.date), date.date(), { date = it.toString() }, max = today())
            TextInput(note, { note = it.take(120) }, stringResource(R.string.note))
            PhotoStrip(
                stringResource(R.string.bill_photo), null, world.photosOf(id),
                onAdd = { f -> scope.launch { c.repo.addPhoto(Repository.PHOTO_EXPENSE, id, f) } },
                onDelete = { p: PhotoEntity -> scope.launch { c.repo.deletePhoto(p); undo?.show(photoDeleted, action = { c.repo.addPhoto(p.ownerType, p.ownerId, p.fileName) }) } },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {
                    val a = parseAmount(amount)
                    if (a == null || a <= 0) { err = needAmount; return@Button }
                    scope.launch {
                        c.repo.saveExpense(
                            (e ?: ExpenseEntity(id = id, propertyId = propertyId, date = date, type = type, amount = a))
                                .copy(date = date, type = type, amount = a, note = note.trim()),
                        )
                        undo?.show(saved)
                        onDismiss()
                    }
                }, modifier = Modifier.weight(1f).height(52.dp)) { Text(stringResource(R.string.save)) }
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = K.colors.overdue) }
            }
        }
    }
}

/** CSV of a financial year's payments and expenses, for a CA or Excel (version 1.1). */
object CsvExport {
    fun year(ctx: Context, world: World, propertyId: String?, months: List<YearMonth>, label: String): File {
        val from = months.first().atDay(1)
        val to = months.last().atEndOfMonth()
        fun inRange(d: LocalDate) = !d.isBefore(from) && !d.isAfter(to)
        val rows = ArrayList<List<String>>()
        world.tenancies.filter { propertyId == null || it.property.id == propertyId }.forEach { t ->
            (t.payments + t.depositPayments).filter { inRange(it.paidOn.date()) }.forEach { p ->
                rows += listOf(
                    p.paidOn, ctx.getString(if (p.purpose == "DEPOSIT") R.string.type_deposit else R.string.ch_rent), t.name, t.placeLabel,
                    ctx.getString(modeLabel(p.mode)), p.receiptNo, Csv.rupees(p.amount), "",
                )
            }
        }
        world.expensesOf(propertyId).filter { inRange(it.date.date()) }.forEach { e ->
            rows += listOf(e.date, ctx.getString(expenseLabel(e.type)), e.note, world.property(e.propertyId)?.name ?: "", "", "", "", Csv.rupees(e.amount))
        }
        rows.sortBy { it[0] }
        val header = listOf(
            ctx.getString(R.string.date), ctx.getString(R.string.csv_type), ctx.getString(R.string.csv_name), ctx.getString(R.string.csv_place),
            ctx.getString(R.string.csv_mode), ctx.getString(R.string.csv_receipt), ctx.getString(R.string.csv_in), ctx.getString(R.string.csv_out),
        )
        val f = File(Share.shareDir(ctx), "KirayaBook-$label.csv".replace('/', '-'))
        f.writeText(Csv.table(header, rows, numberCols = setOf(6, 7)))
        return f
    }

    suspend fun share(ctx: Context, world: World, propertyId: String?, months: List<YearMonth>, label: String) {
        val f = runCatching { withContext(Dispatchers.IO) { year(ctx, world, propertyId, months, label) } }.getOrNull() ?: return
        Share.shareFile(ctx, f, "text/csv", ctx.getString(R.string.csv_share_text, label), false)
    }
}
