package com.kirayabook.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirayabook.app.MainActivity
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.Settings
import com.kirayabook.app.data.World
import com.kirayabook.app.share.Qr
import com.kirayabook.app.ui.theme.K
import com.kirayabook.rules.Numbering
import com.kirayabook.rules.PropertyDefaults
import com.kirayabook.rules.PropertyType
import com.kirayabook.rules.UpiLinkBuilder
import kotlinx.coroutines.launch

// ------------------------------------------------------------------------------- S1 language

@Composable
fun LanguageScreen(phoneHindi: Boolean, onPick: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🏠", fontSize = 56.sp)
        Spacer(Modifier.height(12.dp))
        Text("KirayaBook", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("भाषा चुनें · Choose language", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(32.dp))
        val first = if (phoneHindi) listOf("hi" to "हिंदी", "en" to "English") else listOf("en" to "English", "hi" to "हिंदी")
        first.forEachIndexed { i, (code, label) ->
            KCard(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                color = if (i == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                onClick = { onPick(code) },
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                )
            }
        }
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock) { Text(stringResource(R.string.unlock)) }
    }
}

// ------------------------------------------------------------------------------- root

@Composable
fun KirayaRoot(activity: MainActivity, onLanguage: (String) -> Unit, onLockTurnedOn: () -> Unit) {
    val c = LocalContext.current.container
    val worldState by c.world.collectAsStateWithLifecycle()
    val settingsState by c.settings.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val world = worldState
    val s = settingsState
    if (world == null || s == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    ProvideUndo(host, scope) {
        Box(Modifier.fillMaxSize()) {
            when {
                world.properties.isEmpty() -> Onboarding(s)
                !s.upiAsked -> UpiSetup(s, onDone = {}, onBack = null)
                else -> Main(activity, world, s, onLanguage, onLockTurnedOn)
            }
            val onTabs = c.nav.top == Screen.Main && world.properties.isNotEmpty() && s.upiAsked
            KSnackbarHost(
                host,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                    .padding(bottom = if (onTabs) 80.dp else 0.dp),
            )
        }
    }
}

@Composable
private fun Main(activity: MainActivity, world: World, s: Settings, onLanguage: (String) -> Unit, onLockTurnedOn: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val nav = c.nav
    val scope = rememberCoroutineScope()

    // The morning notification opens the reminders queue (S14).
    val open = activity.openRequest.value
    LaunchedEffect(open) {
        if (open == com.kirayabook.app.notify.Daily.OPEN_REMINDERS) {
            nav.home(0)
            nav.push(Screen.Reminders(null))
        }
        if (open != null) activity.openRequest.value = null
    }

    // Ask for notification permission once, after the first tenant (Android 13+).
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        scope.launch { c.settingsStore.setNotifAsked() }
    }
    LaunchedEffect(world.live.isNotEmpty(), s.notifAsked) {
        if (world.live.isNotEmpty() && !s.notifAsked) {
            if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else c.settingsStore.setNotifAsked()
        }
    }

    BackHandler(enabled = nav.stack.size > 1 || nav.tab != 0) {
        if (!nav.pop()) nav.tab = 0
    }

    val property = world.currentProperty(s.currentPropertyId)
    when (val top = nav.top) {
        Screen.Main -> Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (nav.tab) {
                        0 -> HomeTab(world, s, property)
                        1 -> RoomsTab(world, s, property)
                        else -> MoreTab(world, s)
                    }
                }
                NavigationBar {
                    val tabs = listOf(
                        Triple(Icons.Filled.Home, R.string.tab_kiraya, 0),
                        Triple(Icons.Filled.MeetingRoom, R.string.tab_rooms, 1),
                        Triple(Icons.Filled.MoreHoriz, R.string.tab_more, 2),
                    )
                    val tap = tick()
                    tabs.forEach { (icon, label, i) ->
                        NavigationBarItem(
                            selected = nav.tab == i,
                            onClick = { tap(); nav.tab = i },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
            }
        }
        is Screen.Tenant -> TenantScreen(world, s, top.id)
        is Screen.TenantForm -> TenantForm(world, s, top.tenancyId, top.bedId, property)
        is Screen.Room -> RoomScreen(world, s, top.id)
        is Screen.Readings -> ReadingsScreen(world, s, top.propertyId)
        is Screen.MoveOut -> MoveOutScreen(world, s, top.id)
        is Screen.Reminders -> RemindersScreen(world, s, top.propertyId)
        is Screen.Receipt -> ReceiptScreen(world, s, top.tenancyId, top.paymentId)
        Screen.Reports -> ReportsScreen(world, s, property)
        Screen.Expenses -> ExpensesScreen(world, s, property)
        Screen.Settings -> SettingsScreen(activity, world, s, property, onLanguage, onLockTurnedOn)
        Screen.Backup -> BackupScreen(s, onBack = { nav.pop() })
        Screen.Properties -> PropertiesScreen(world, s)
        is Screen.PropertyEdit -> PropertyEditScreen(world, top.id)
        Screen.NewProperty -> NewPropertyScreen(onDone = { nav.pop(); nav.home(1) }, onBack = { nav.pop() })
        Screen.Templates -> TemplatesScreen(s)
    }
}

// ------------------------------------------------------------------------------- S2 / S3 onboarding

@Composable
private fun Onboarding(s: Settings) {
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var restore by rememberSaveable { mutableStateOf(false) }
    when {
        restore -> BackupScreen(s, onBack = { restore = false })
        type == null -> Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.onb_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.onb_sub), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            TypeCard("🏘️", stringResource(R.string.onb_rental), stringResource(R.string.onb_rental_sub)) { type = PropertyType.RENTAL.name }
            Spacer(Modifier.height(16.dp))
            TypeCard("🛏️", stringResource(R.string.onb_pg), stringResource(R.string.onb_pg_sub)) { type = PropertyType.PG.name }
            Spacer(Modifier.height(32.dp))
            TextButton(onClick = { restore = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.onb_restore))
            }
        }
        else -> PropertySetup(PropertyType.valueOf(type!!), onBack = { type = null }, onDone = {})
    }
}

@Composable
private fun TypeCard(emoji: String, title: String, sub: String, onClick: () -> Unit) {
    KCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 44.sp)
            Spacer(Modifier.size(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** S3: name, rooms, beds, rent, numbering; "Create rooms" builds them all at once. */
@Composable
fun PropertySetup(type: PropertyType, onBack: () -> Unit, onDone: (String) -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val scope = rememberCoroutineScope()
    val isPg = type == PropertyType.PG
    val defaultName = stringResource(if (isPg) R.string.default_pg_name else R.string.default_house_name)
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var city by rememberSaveable { mutableStateOf("") }
    var rooms by rememberSaveable { mutableIntStateOf(if (isPg) 5 else 4) }
    var beds by rememberSaveable { mutableIntStateOf(PropertyDefaults.of(type).bedsPerRoom) }
    var rent by rememberSaveable { mutableStateOf("") }
    var numbering by rememberSaveable { mutableStateOf(Numbering.HUNDREDS.name) }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val rentPaise = parseAmount(rent)
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(stringResource(R.string.setup_title), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TextInput(name, { name = it }, stringResource(R.string.property_name) + " *")
            TextInput(city, { city = it }, stringResource(R.string.city))
            Stepper(rooms, { rooms = it }, 1, 100, stringResource(R.string.number_of_rooms) + " *")
            if (isPg) Stepper(beds, { beds = it }, 1, 8, stringResource(R.string.beds_per_room))
            MoneyField(
                rent, { rent = it },
                stringResource(if (isPg) R.string.usual_rent_bed else R.string.usual_rent_room) + " *",
                error = if (tried && (rentPaise == null || rentPaise <= 0)) stringResource(R.string.err_amount) else null,
            )
            Text(stringResource(R.string.room_numbering), style = MaterialTheme.typography.labelLarge)
            ChoiceChips(
                listOf(Numbering.HUNDREDS.name to "101, 102…", Numbering.PLAIN.name to "1, 2, 3…", Numbering.LETTERS.name to "A, B, C…"),
                numbering, { numbering = it },
            )
            Text(stringResource(R.string.setup_rents_differ), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val total = if (isPg) rooms * beds else rooms
            Text(
                ctx.resources.getQuantityString(if (isPg) R.plurals.will_create_beds else R.plurals.will_create_rooms, total, rooms, total),
                style = MaterialTheme.typography.bodyMedium, color = K.colors.teal,
            )
            Spacer(Modifier.height(8.dp))
        }
        Button(
            enabled = !busy,
            onClick = {
                tried = true
                val r = rentPaise
                if (r == null || r <= 0 || name.isBlank()) return@Button
                busy = true
                scope.launch {
                    val id = c.repo.createProperty(name, type, city, rooms, beds, r, Numbering.valueOf(numbering))
                    c.settingsStore.setCurrentProperty(id)
                    busy = false
                    onDone(id)
                }
            },
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp).height(56.dp),
        ) { Text(stringResource(R.string.create_rooms), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
fun NewPropertyScreen(onDone: () -> Unit, onBack: () -> Unit) {
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    if (type == null) {
        Column(Modifier.fillMaxSize()) {
            BackBar(stringResource(R.string.add_property), onBack)
            Column(Modifier.padding(20.dp)) {
                TypeCard("🏘️", stringResource(R.string.onb_rental), stringResource(R.string.onb_rental_sub)) { type = PropertyType.RENTAL.name }
                Spacer(Modifier.height(16.dp))
                TypeCard("🛏️", stringResource(R.string.onb_pg), stringResource(R.string.onb_pg_sub)) { type = PropertyType.PG.name }
            }
        }
    } else {
        PropertySetup(PropertyType.valueOf(type!!), onBack = { type = null }, onDone = { onDone() })
    }
}

// ------------------------------------------------------------------------------- S4 UPI

@Composable
fun UpiSetup(s: Settings, onDone: () -> Unit, onBack: (() -> Unit)?) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var vpa by rememberSaveable { mutableStateOf(s.upiVpa) }
    var payee by rememberSaveable { mutableStateOf(s.upiPayee.ifBlank { s.ownerName }) }
    var tried by remember { mutableStateOf(false) }
    val valid = UpiLinkBuilder.isValidVpa(vpa)
    Column(Modifier.fillMaxSize().imePadding()) {
        if (onBack != null) BackBar(stringResource(R.string.upi_title), onBack)
        else Spacer(Modifier.statusBarsPadding().height(24.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (onBack == null) Text(stringResource(R.string.upi_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.upi_sub), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextInput(
                vpa, { vpa = it.trim() }, stringResource(R.string.upi_id),
                error = if (tried && !valid) stringResource(R.string.err_upi) else null,
                supporting = stringResource(R.string.upi_example),
            )
            TextInput(payee, { payee = it }, stringResource(R.string.upi_name))
            if (valid) {
                val bmp = remember(vpa, payee) { Qr.matrix(UpiLinkBuilder.link(vpa, payee, null, ""), 480).asImageBitmap() }
                KCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.upi_preview), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(8.dp))
                        Image(bmp, contentDescription = stringResource(R.string.upi_preview), modifier = Modifier.size(180.dp))
                        Text(payee.ifBlank { vpa }, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        Column(Modifier.navigationBarsPadding().padding(20.dp)) {
            Button(
                onClick = {
                    tried = true
                    if (!valid) return@Button
                    scope.launch {
                        c.settingsStore.setUpi(vpa, payee)
                        if (s.ownerName.isBlank() && payee.isNotBlank()) c.settingsStore.setOwner(payee, s.ownerPhone, s.ownerAddress, s.pan)
                        onDone()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(R.string.save)) }
            if (onBack == null) {
                TextButton(onClick = { scope.launch { c.settingsStore.setUpiAsked(); onDone() } }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.skip_for_now))
                }
            }
        }
    }
}

