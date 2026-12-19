package com.kirayabook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.PropertyEntity
import com.kirayabook.app.data.ReadingInput
import com.kirayabook.app.data.Repository
import com.kirayabook.app.data.RoomView
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.World
import com.kirayabook.app.data.date
import com.kirayabook.app.data.electricity
import com.kirayabook.app.data.isPg
import com.kirayabook.app.data.today
import com.kirayabook.app.ui.theme.K
import com.kirayabook.rules.ElectricityMode
import com.kirayabook.rules.ElectricitySplitter
import com.kirayabook.rules.MeterChange
import com.kirayabook.rules.UnitsResult
import kotlinx.coroutines.launch
import java.math.BigDecimal
import androidx.compose.material.icons.filled.PhotoCamera
import com.kirayabook.app.data.commonMeterId

/** "8.5" rupees per unit to paise. */
fun ratePaise(text: String): Long? =
    text.trim().toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }?.multiply(BigDecimal(100))?.toLong()

fun rateText(paise: Long): String = BigDecimal(paise).divide(BigDecimal(100)).stripTrailingZeros().toPlainString()

// ------------------------------------------------------------------------------- S10 rooms tab

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomsTab(world: World, s: Settings, property: PropertyEntity?) {
    val nav = LocalContext.current.container.nav
    if (property == null) return
    val rooms = world.roomsOf(property.id)
    var adding by remember { mutableStateOf(false) }
    val beds = rooms.sumOf { it.beds.size }
    val filled = rooms.sumOf { it.filled }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp),
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.statusBarsPadding().padding(8.dp)) {
                    Text(property.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(if (property.isPg) R.string.beds_filled else R.string.rooms_filled, filled, beds),
                        style = MaterialTheme.typography.titleMedium, color = K.colors.teal,
                    )
                    if (property.electricity == ElectricityMode.METER && rooms.isNotEmpty()) {
                        FilledTonalButton(onClick = { nav.push(Screen.Readings(property.id)) }, modifier = Modifier.padding(top = 8.dp)) {
                            Icon(Icons.Filled.Bolt, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.enter_readings))
                        }
                    }
                }
            }
            items(rooms, key = { it.room.id }) { rv -> RoomCard(rv, property) { nav.push(Screen.Room(rv.room.id)) } }
        }
        ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { Icon(Icons.Filled.Add, stringResource(R.string.add_room)) },
            text = { Text(stringResource(R.string.add_room)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
    if (adding) RoomDialog(property, null) { adding = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomCard(rv: RoomView, p: PropertyEntity, onClick: () -> Unit) {
    KCard(Modifier.padding(6.dp).fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rv.room.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (rv.anyOverdue) Box(Modifier.size(10.dp).clip(CircleShape).background(K.colors.overdue))
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rv.beds.forEach { b ->
                    Box(
                        Modifier.size(14.dp).clip(CircleShape)
                            .background(if (rv.occupants.containsKey(b.id)) K.colors.teal else K.colors.vacant),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            val first = rv.occupants.values.firstOrNull()
            Text(
                if (p.isPg) stringResource(R.string.per_bed, rupees(rv.room.defaultRent))
                else first?.name ?: stringResource(R.string.vacant),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
            if (!p.isPg) Text(rupees(first?.currentRent ?: rv.room.defaultRent), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RoomDialog(p: PropertyEntity, existing: com.kirayabook.app.data.RoomEntity?, onDismiss: () -> Unit) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var floor by remember { mutableStateOf(existing?.floor ?: "") }
    var rent by remember { mutableStateOf(existing?.let { amountText(it.defaultRent) } ?: "") }
    var beds by remember { mutableIntStateOf(2) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.add_room else R.string.edit_room)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextInput(name, { name = it }, stringResource(R.string.room_name) + " *")
                TextInput(floor, { floor = it }, stringResource(R.string.floor))
                MoneyField(rent, { rent = it }, stringResource(if (p.isPg) R.string.usual_rent_bed else R.string.usual_rent_room))
                if (existing == null && p.isPg) Stepper(beds, { beds = it }, 1, 8, stringResource(R.string.beds_per_room))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) return@TextButton
                val r = parseAmount(rent) ?: 0
                scope.launch {
                    if (existing == null) c.repo.addRoom(p, name, r, beds, floor)
                    else c.repo.updateRoom(existing.copy(name = name.trim(), floor = floor.ifBlank { null }, defaultRent = r))
                    onDismiss()
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------------------- S11 room

@Composable
fun RoomScreen(world: World, s: Settings, id: String) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val h = hindi()
    val room = world.room(id)
    val p = room?.let { world.property(it.propertyId) }
    if (room == null || p == null) {
        androidx.compose.runtime.LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val rv = world.roomsOf(p.id).firstOrNull { it.room.id == id } ?: return
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf<String?>(null) }
    val notEmpty = stringResource(R.string.room_not_empty)
    val deleted = stringResource(R.string.deleted)
    val day = today()
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.room) + " " + room.name, { nav.pop() }) {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options)) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.edit_room)) }, onClick = { menu = false; editing = true })
                if (p.isPg) DropdownMenuItem(text = { Text(stringResource(R.string.add_bed)) }, onClick = { menu = false; scope.launch { c.repo.addBed(room.id) } })
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_room)) },
                    onClick = {
                        menu = false
                        scope.launch {
                            val cp = c.repo.checkpoint()
                            if (c.repo.removeRoom(room.id)) {
                                nav.pop()
                                undo?.show(deleted, action = { c.repo.restore(cp) })
                            } else undo?.show(notEmpty)
                        }
                    },
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                KCard(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        room.floor?.let { Text(stringResource(R.string.floor) + ": " + it) }
                        Text(stringResource(if (p.isPg) R.string.per_bed else R.string.per_room, rupees(room.defaultRent)), style = MaterialTheme.typography.titleMedium)
                        if (p.electricity == ElectricityMode.METER) {
                            val last = world.lastReading(room.id)
                            Text(
                                if (last == null) stringResource(R.string.no_reading_yet)
                                else stringResource(R.string.last_reading, Repository.formatUnits(last.value), fmtDate(last.readingDate.date(), h)),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { nav.push(Screen.Readings(p.id)) }) { Text(stringResource(R.string.enter_reading)) }
                        }
                    }
                }
            }
            items(rv.beds, key = { it.id }) { b ->
                val t = rv.occupants[b.id]
                if (t != null) {
                    Column {
                        if (p.isPg) Text(stringResource(R.string.bed) + " " + b.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
                        TenantRow(
                            t, day,
                            onOpen = { nav.push(Screen.Tenant(t.id)) },
                            onReceived = { paying = t.id },
                            onRemind = { scope.launch { Actions.remind(ctx, t, s, h) } },
                        )
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        KCard(Modifier.weight(1f), color = MaterialTheme.colorScheme.surfaceVariant, onClick = { nav.push(Screen.TenantForm(bedId = b.id)) }) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (p.isPg) Text(stringResource(R.string.bed) + " " + b.label + " · ", style = MaterialTheme.typography.titleMedium)
                                Icon(Icons.Filled.Add, null, tint = K.colors.teal)
                                Text(stringResource(R.string.add_tenant), color = K.colors.teal, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        if (p.isPg && rv.beds.size > 1) {
                            IconButton(onClick = { scope.launch { c.repo.removeBed(b.id) } }) {
                                Icon(Icons.Filled.Delete, stringResource(R.string.remove_bed))
                            }
                        }
                    }
                }
            }
            val past = world.tenancies.filter { it.isEnded && it.room?.id == room.id }
            if (past.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.past_tenants), Modifier.padding(16.dp)) }
                items(past, key = { "past" + it.id }) { t ->
                    Text(
                        t.name + " · " + fmtShort(t.startDate, h) + " – " + (t.tenancy.endDate?.let { fmtShort(it.date(), h) } ?: ""),
                        Modifier.fillMaxWidth().clickable { nav.push(Screen.Tenant(t.id)) }.padding(horizontal = 20.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (editing) RoomDialog(p, room) { editing = false }
    paying?.let { pid -> world.tenancy(pid)?.let { PaymentSheet(it, s) { paying = null } } }
}

// ------------------------------------------------------------------------------- S12 readings

@Composable
fun ReadingsScreen(world: World, s: Settings, propertyId: String) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val undo = LocalUndo.current
    val scope = rememberCoroutineScope()
    val h = hindi()
    val p = world.property(propertyId) ?: return
    val rooms = world.roomsOf(p.id)
    val roomWord = stringResource(R.string.room)
    // One row per room meter, plus the shared common-area meter when the property has one.
    val meters = rooms.map { MeterRow(it.room.id, roomWord + " " + it.room.name, it.occupants.size) } +
        (if (p.commonMeter) listOf(MeterRow(commonMeterId(p.id), stringResource(R.string.common_area), rooms.sumOf { it.occupants.size })) else emptyList())
    val meterPhotos = remember { mutableStateMapOf<String, String>() }
    var photoFor by rememberSaveable { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    val taker = rememberPhotoTaker { name -> photoFor?.let { meterPhotos[it] = name }; photoFor = null }
    val photoLabel = stringResource(R.string.meter_photo)
    var date by rememberSaveable { mutableStateOf(today().toString()) }
    var rate by rememberSaveable { mutableStateOf(rateText(p.electricityRatePerUnit)) }
    var fixed by rememberSaveable { mutableStateOf(amountText(p.electricityFixedAmount)) }
    val values = remember { mutableStateMapOf<String, String>() }
    val changed = remember { mutableStateMapOf<String, Pair<String, String>>() }
    var tooLow by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val rateP = ratePaise(rate) ?: 0
    val fixedP = parseAmount(fixed) ?: 0
    val savedFmt = stringResource(R.string.bills_created)
    val nothing = stringResource(R.string.enter_one_reading)

    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(stringResource(R.string.readings_title), { nav.pop() })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DateField(stringResource(R.string.reading_date), date.date(), { date = it.toString() }, max = today())
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            rate, { rate = it.filter { ch -> ch.isDigit() || ch == '.' }.take(6) },
                            label = { Text(stringResource(R.string.rate_per_unit)) }, prefix = { Text("₹ ") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        MoneyField(fixed, { fixed = it }, stringResource(R.string.fixed_charge), Modifier.weight(1f))
                    }
                    Text(stringResource(R.string.readings_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(meters, key = { it.id }) { rv ->
                val last = world.lastReading(rv.id)
                val text = values[rv.id] ?: ""
                val cur = text.toDoubleOrNull()
                val ch = changed[rv.id]
                val change = ch?.let { (a, b) -> val x = a.toDoubleOrNull(); val y = b.toDoubleOrNull(); if (x != null && y != null) MeterChange(x, y) else null }
                val units = if (cur != null && last != null) ElectricitySplitter.units(last.value, cur, change) else null
                Column(Modifier.padding(vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rv.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (last == null) stringResource(R.string.first_reading_note)
                                else stringResource(R.string.previous_reading, Repository.formatUnits(last.value), fmtShort(last.readingDate.date(), h)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedTextField(
                            text, { v -> values[rv.id] = v.filter { it.isDigit() || it == '.' }.take(9); tooLow = null },
                            label = { Text(stringResource(R.string.current_reading)) }, singleLine = true,
                            isError = tooLow == rv.id || units is UnitsResult.LowerThanPrevious,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                            modifier = Modifier.width(150.dp),
                        )
                    }
                    when (units) {
                        is UnitsResult.Ok -> {
                            val total = ElectricitySplitter.total(units.units, rateP, fixedP)
                            val n = rv.occupants
                            Text(
                                stringResource(R.string.units_amount, Repository.formatUnits(units.units), rupees(total)) +
                                    if (n == 0) " · " + stringResource(R.string.owner_pays) else if (n > 1) " · " + stringResource(R.string.split_among, n) else "",
                                style = MaterialTheme.typography.bodyMedium, color = K.colors.teal,
                            )
                        }
                        UnitsResult.LowerThanPrevious -> Text(stringResource(R.string.err_reading_low), color = K.colors.overdue, style = MaterialTheme.typography.bodySmall)
                        null -> {}
                    }
                    val shot = meterPhotos[rv.id]
                    if (shot != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Thumb(shot, 48.dp, Modifier.clickable(onClickLabel = photoLabel) { viewing = rv.id }, label = photoLabel)
                        Text(photoLabel, style = MaterialTheme.typography.bodySmall)
                    } else TextButton(onClick = { photoFor = rv.id; taker.camera() }) {
                        Icon(Icons.Filled.PhotoCamera, null, Modifier.padding(end = 6.dp)); Text(photoLabel)
                    }
                    if (last != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.meter_changed), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        LabeledSwitch(ch != null, { on -> if (on) changed[rv.id] = "" to "0" else changed.remove(rv.id) }, stringResource(R.string.meter_changed))
                    }
                    if (ch != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            ch.first, { v -> changed[rv.id] = v.filter { it.isDigit() || it == '.' } to ch.second },
                            label = { Text(stringResource(R.string.old_meter_final)) }, singleLine = true, modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        OutlinedTextField(
                            ch.second, { v -> changed[rv.id] = ch.first to v.filter { it.isDigit() || it == '.' } },
                            label = { Text(stringResource(R.string.new_meter_start)) }, singleLine = true, modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        Button(
            enabled = !busy,
            onClick = {
                val inputs = meters.mapNotNull { rv ->
                    val v = values[rv.id]?.toDoubleOrNull() ?: return@mapNotNull null
                    val ch = changed[rv.id]?.let { (a, b) ->
                        val x = a.toDoubleOrNull(); val y = b.toDoubleOrNull(); if (x != null && y != null) MeterChange(x, y) else null
                    }
                    ReadingInput(rv.id, v, ch, meterPhotos[rv.id])
                }
                if (inputs.isEmpty()) { undo?.show(nothing); return@Button }
                busy = true
                scope.launch {
                    if (rateP != p.electricityRatePerUnit || fixedP != p.electricityFixedAmount) {
                        c.repo.updateProperty(p.copy(electricityRatePerUnit = rateP, electricityFixedAmount = fixedP))
                    }
                    val cp = c.repo.checkpoint()
                    when (val r = c.repo.saveReadings(p, date.date(), rateP, fixedP, inputs)) {
                        is Repository.ReadingsResult.TooLow -> { tooLow = r.roomId; busy = false }
                        is Repository.ReadingsResult.Saved -> {
                            nav.pop()
                            undo?.show(String.format(savedFmt, r.bills, r.charges), action = { c.repo.restore(cp) })
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(56.dp),
        ) { Text(stringResource(R.string.create_bills), style = MaterialTheme.typography.titleMedium) }
    }
    viewing?.let { id -> meterPhotos[id]?.let { name -> PhotoViewer(name, { viewing = null }) { meterPhotos.remove(id); viewing = null } } }
}

private data class MeterRow(val id: String, val label: String, val occupants: Int)
