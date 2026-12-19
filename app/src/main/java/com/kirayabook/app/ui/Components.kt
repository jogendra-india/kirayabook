package com.kirayabook.app.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kirayabook.app.R
import com.kirayabook.app.ui.theme.K
import com.kirayabook.rules.RowStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Snackbar content with an optional second button (e.g. "Send receipt" beside "Undo"). */
class KVisuals(
    override val message: String,
    override val actionLabel: String?,
    val secondLabel: String? = null,
    val onSecond: (() -> Unit)? = null,
) : SnackbarVisuals {
    override val withDismissAction: Boolean get() = false
    override val duration: SnackbarDuration get() = SnackbarDuration.Indefinite
}

/** Snackbar with Undo for 5 seconds (spec: Undo over confirm, AC-UX-7). */
class UndoBar(val host: SnackbarHostState, private val scope: CoroutineScope, private val undoLabel: String) {
    fun show(
        message: String,
        action: (suspend () -> Unit)? = null,
        actionLabel: String? = null,
        secondLabel: String? = null,
        onSecond: (() -> Unit)? = null,
        millis: Long = 5_000,
    ) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val visuals = KVisuals(message, if (action != null) (actionLabel ?: undoLabel) else null, secondLabel, onSecond)
            val result = withTimeoutOrNull(millis) { host.showSnackbar(visuals) }
            if (result == null) host.currentSnackbarData?.dismiss()
            if (result == SnackbarResult.ActionPerformed) action?.invoke()
        }
    }

    /**
     * Runs work started from a snackbar button. The sheet or screen that showed the snackbar is
     * usually gone by then, and its own coroutine scope with it, so this uses the app root's.
     */
    fun launch(block: suspend () -> Unit) {
        scope.launch { block() }
    }
}

/** Draws [KVisuals] with both buttons. */
@Composable
fun KSnackbarHost(host: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(host, modifier) { data ->
        val v = data.visuals as? KVisuals
        Snackbar(
            modifier = Modifier.padding(12.dp),
            actionOnNewLine = v?.secondLabel != null,
            action = {
                Row {
                    if (v?.secondLabel != null) {
                        TextButton(onClick = { data.dismiss(); v.onSecond?.invoke() }) { Text(v.secondLabel, style = MaterialTheme.typography.labelLarge) }
                    }
                    data.visuals.actionLabel?.let { label ->
                        TextButton(onClick = { data.performAction() }) { Text(label, style = MaterialTheme.typography.labelLarge) }
                    }
                }
            },
        ) { Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium) }
    }
}

val LocalUndo = staticCompositionLocalOf<UndoBar?> { null }

@Composable
fun ProvideUndo(host: SnackbarHostState, scope: CoroutineScope, content: @Composable () -> Unit) {
    val label = stringResource(R.string.undo)
    val bar = remember(host, scope, label) { UndoBar(host, scope, label) }
    CompositionLocalProvider(LocalUndo provides bar, content = content)
}

/** True when the system "Remove animations" setting is on (AC-UX-8). */
@Composable
fun animationsOff(): Boolean {
    val ctx = LocalContext.current
    return remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

@Composable
fun tick(): () -> Unit {
    val h = LocalHapticFeedback.current
    return { h.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
}

@Composable
fun thump(): () -> Unit {
    val h = LocalHapticFeedback.current
    return { h.performHapticFeedback(HapticFeedbackType.LongPress) }
}

@Composable
fun statusColor(s: RowStatus): Color = when (s) {
    RowStatus.OVERDUE -> K.colors.overdue
    RowStatus.DUE_SOON -> K.colors.dueSoon
    RowStatus.UPCOMING -> K.colors.vacant
    RowStatus.PAID -> K.colors.received
    RowStatus.ADVANCE -> K.colors.received
}

/** Round avatar with initials, tinted by status. */
@Composable
fun Avatar(name: String, color: Color, size: Dp = 48.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.16f)).border(2.dp, color.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials(name), fontWeight = FontWeight.Bold, color = color, fontSize = (size.value * 0.36f).sp)
    }
}

/** An amount that counts up to its new value in 400 ms (spec: Satisfying feedback). */
@Composable
fun CountingAmount(paise: Long, style: androidx.compose.ui.text.TextStyle, color: Color = MaterialTheme.colorScheme.onSurface, modifier: Modifier = Modifier) {
    val off = animationsOff()
    val anim = remember { Animatable(paise.toFloat()) }
    LaunchedEffect(paise) {
        if (off) anim.snapTo(paise.toFloat()) else anim.animateTo(paise.toFloat(), tween(400, easing = LinearEasing))
    }
    val shown = if (anim.isRunning) (anim.value.toLong() / 100) * 100 else paise
    Text(rupees(shown), style = style.copy(fontFeatureSettings = "tnum"), color = color, modifier = modifier, maxLines = 1)
}

/** The month progress ring: teal fill over a grey track, animated (spec S5). */
@Composable
fun ProgressRing(progress: Float, size: Dp = 112.dp, stroke: Dp = 12.dp, content: @Composable () -> Unit = {}) {
    val off = animationsOff()
    val anim = remember { Animatable(0f) }
    LaunchedEffect(progress) {
        if (off) anim.snapTo(progress) else anim.animateTo(progress, tween(550))
    }
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fill = MaterialTheme.colorScheme.primary
    val done = K.colors.received
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = stroke.toPx()
            val tl = Offset(s / 2, s / 2)
            val sz = Size(this.size.width - s, this.size.height - s)
            drawArc(track, 0f, 360f, false, style = Stroke(s), topLeft = tl, size = sz)
            drawArc(if (anim.value >= 0.999f) done else fill, -90f, 360f * anim.value, false, style = Stroke(s, cap = StrokeCap.Round), topLeft = tl, size = sz)
        }
        content()
    }
}

private data class Piece(val angle: Float, val speed: Float, val color: Color, val spin: Float, val w: Float)

/** A one-time confetti burst; tap to skip. Nothing plays when animations are off. */
@Composable
fun Confetti(onDone: () -> Unit) {
    val off = animationsOff()
    if (off) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    val colors = listOf(K.colors.marigold, K.colors.teal, K.colors.received, Color(0xFFEC4899), Color(0xFF6366F1))
    val pieces = remember { List(70) { Piece(Random.nextFloat() * 360f, 0.5f + Random.nextFloat(), colors[it % colors.size], Random.nextFloat() * 720f, 8f + Random.nextFloat() * 8f) } }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(1100, easing = LinearEasing))
        onDone()
    }
    Canvas(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { onDone() }) {
        val cx = size.width / 2
        val cy = size.height * 0.28f
        val v = t.value
        pieces.forEach { p ->
            val r = Math.toRadians(p.angle.toDouble())
            val dist = p.speed * v * size.minDimension * 0.6f
            val x = cx + (cos(r) * dist).toFloat()
            val y = cy + (sin(r) * dist).toFloat() + v * v * size.height * 0.35f
            rotate(p.spin * v, pivot = Offset(x, y)) {
                drawRect(p.color.copy(alpha = 1f - v * 0.6f), topLeft = Offset(x, y), size = Size(p.w, p.w * 0.5f))
            }
        }
    }
}

@Composable
fun KCard(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surface, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = color, shadowElevation = 1.dp, content = content)
    } else {
        Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = color, shadowElevation = 1.dp, content = content)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

/** Label on the left, amount on the right. */
@Composable
fun AmountLine(label: String, amount: String, modifier: Modifier = Modifier, note: String? = null, strong: Boolean = false, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(amount, style = (if (strong) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium).copy(fontFeatureSettings = "tnum"), color = color)
    }
}

/** Whole-rupee field with a number pad (spec: money fields). */
@Composable
fun MoneyField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    imeAction: ImeAction = ImeAction.Done,
    onIme: () -> Unit = {},
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(9)) },
        label = { Text(label) },
        prefix = { Text("₹ ") },
        singleLine = true,
        isError = error != null,
        supportingText = if (error != null) ({ Text(error) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onIme() }),
        textStyle = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    error: String? = null,
    singleLine: Boolean = true,
    supporting: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val msg = error ?: supporting
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        trailingIcon = trailing,
        singleLine = singleLine,
        isError = error != null,
        supportingText = if (msg != null) ({ Text(msg) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier.fillMaxWidth(),
    )
}

/** A row of single-choice chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val tap = tick()
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (v, label) ->
            FilterChip(
                selected = v == selected,
                onClick = { tap(); onSelect(v) },
                label = { Text(label, style = MaterialTheme.typography.labelLarge) },
                leadingIcon = if (v == selected) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

/** A tappable field that opens a date picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, date: LocalDate, onChange: (LocalDate) -> Unit, modifier: Modifier = Modifier, max: LocalDate? = null) {
    var open by remember { mutableStateOf(false) }
    val hi = hindi()
    Surface(
        onClick = { open = true },
        shape = MaterialTheme.shapes.extraSmall,
        color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(fmtDate(date, hi), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        onChange(if (max != null && d > max) max else d)
                    }
                    open = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state = state) }
    }
}

/** − value + stepper for small counts. */
@Composable
fun Stepper(value: Int, onChange: (Int) -> Unit, min: Int, max: Int, label: String, modifier: Modifier = Modifier) {
    val tap = tick()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        androidx.compose.material3.FilledTonalIconButton(onClick = { tap(); onChange((value - 1).coerceAtLeast(min)) }, enabled = value > min, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Remove, stringResource(R.string.decrease))
        }
        Text("$value", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.width(56.dp))
        androidx.compose.material3.FilledTonalIconButton(onClick = { tap(); onChange((value + 1).coerceAtMost(max)) }, enabled = value < max, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Add, stringResource(R.string.increase))
        }
    }
}

/** Top bar with a back arrow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(title: String, onBack: () -> Unit, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

/** A small pill with text, e.g. "Sent today" or "Leaving 31 Jan". */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(MaterialTheme.shapes.small).background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

/** Empty-state card with a big emoji illustration, a line and one action. */
@Composable
fun EmptyState(emoji: String, title: String, body: String?, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).semantics { contentDescription = "" },
            contentAlignment = Alignment.Center,
        ) { Text(emoji, fontSize = 56.sp) }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
        if (body != null) {
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        }
        if (action != null) {
            androidx.compose.material3.Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp).heightIn(min = 52.dp)) {
                Text(action, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

// ------------------------------------------------------------------------------- action buttons

/** One button in an [ActionRow]. */
data class KAction(val icon: ImageVector, val label: String, val kind: Kind, val onClick: () -> Unit) {
    enum class Kind { PRIMARY, TONAL, OUTLINED }
}

/**
 * Two to four buttons side by side that never squeeze their labels. Wide enough: icon and label
 * on one line. Narrower (small phone, large font): icon above a one-line label. Narrower still:
 * one full-width button per row. Labels are never broken inside a word.
 */
@Composable
fun ActionRow(actions: List<KAction>, modifier: Modifier = Modifier) {
    if (actions.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = 8.dp
        val each = (maxWidth - gap * (actions.size - 1)) / actions.size
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val longest = actions.maxOf { it.label.length }
        // Rough width a label needs at this font size: ~8.5dp per character at 14sp.
        val labelNeeds = (longest * 8.5f * scale).dp
        val mode = when {
            each >= labelNeeds + 18.dp + 6.dp + 32.dp -> 0 // icon + label in a row
            each >= labelNeeds + 12.dp -> 1 // icon above label
            else -> 2 // one per row
        }
        val button: @Composable (KAction, Modifier) -> Unit = { a, m ->
            val shape = if (mode == 1) RoundedCornerShape(16.dp) else ButtonDefaults.shape
            val pad = if (mode == 1) PaddingValues(horizontal = 6.dp, vertical = 8.dp) else ButtonDefaults.ContentPadding
            val content: @Composable RowScope.() -> Unit = {
                if (mode == 1) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(a.icon, null, Modifier.size(20.dp))
                        Text(a.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Icon(a.icon, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(a.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            val mm = m.heightIn(min = 48.dp)
            when (a.kind) {
                KAction.Kind.PRIMARY -> Button(a.onClick, mm, shape = shape, contentPadding = pad, content = content)
                KAction.Kind.TONAL -> FilledTonalButton(a.onClick, mm, shape = shape, contentPadding = pad, content = content)
                KAction.Kind.OUTLINED -> OutlinedButton(a.onClick, mm, shape = shape, contentPadding = pad, content = content)
            }
        }
        if (mode == 2) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) { actions.forEach { button(it, Modifier.fillMaxWidth()) } }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) { actions.forEach { button(it, Modifier.weight(1f)) } }
        }
    }
}

/** A switch that says what it turns on, so screen readers read [label] (AC-UX-3). */
@Composable
fun LabeledSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String) {
    androidx.compose.material3.Switch(checked, onCheckedChange, Modifier.semantics { contentDescription = label })
}

/** A checkbox that says what it ticks (AC-UX-3). */
@Composable
fun LabeledCheckbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String) {
    androidx.compose.material3.Checkbox(checked, onCheckedChange, Modifier.semantics { contentDescription = label })
}
