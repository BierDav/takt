package at.quickme.takt

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import at.quickme.takt.resources.*
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.painterResource

private val ink = Color(0xff231f31)
private val paper = Color(0xfff8f7fc)
private val soft = Color(0xffeae6f5)
private val lilac = Color(0xffbfaaff)
private val orange = Color(0xffff714d)
private val dim = Color(0xff615b71)
private val colors = lightColorScheme(primary = ink, background = paper, surface = paper,
    onSurface = ink, onPrimary = Color.White, outline = dim, secondary = dim)
private val gap = Arrangement.spacedBy(14.dp)
private val tight = Arrangement.spacedBy(8.dp)
private val shape = RoundedCornerShape(18.dp)

@Composable
private fun Label(value: String, size: Int = 15, color: Color = ink, bold: Boolean = false, modifier: Modifier = Modifier) {
    Text(value, modifier, color, fontSize = size.sp, lineHeight = (size * 1.32).sp,
        fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Medium,
        letterSpacing = if (size >= 24) (-0.8).sp else 0.sp)
}

@Composable
private fun Pill(title: String, bg: Color = ink, fg: Color = if (bg == ink) Color.White else ink, action: () -> Unit) {
    Button(onClick = action, colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
        shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)) {
        Label(title, 14, fg, true)
    }
}

@Composable
private fun Field(title: String, value: String, lines: Int = 1, limit: Int = 160, secret: Boolean = false, edit: (String) -> Unit) {
    OutlinedTextField(value, { edit(it.take(limit)) }, Modifier.fillMaxWidth(),
        label = { Text(title) }, shape = RoundedCornerShape(14.dp),
        minLines = lines, singleLine = lines == 1, textStyle = LocalTextStyle.current.copy(fontSize = 16.sp),
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
}

@Composable
private fun Select(label: String, selected: Boolean, click: () -> Unit) {
    Box(Modifier.clip(CircleShape).background(if (selected) ink else soft).clickable(onClick = click)
        .padding(horizontal = 15.dp, vertical = 12.dp)) {
        Label(label, 14, if (selected) Color.White else ink, selected)
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = tight) {
        Image(painterResource(Res.drawable.takt), null, Modifier.size(39.dp).clip(CircleShape).background(ink))
        Label("Takt", 25, bold = true)
    }
}

@Composable
fun Takt(actions: Actions, phone: Boolean = false, initialPage: Int = 0) {
    val type = FontFamily(Font(Res.font.manrope_medium, FontWeight.Medium), Font(Res.font.manrope_bold, FontWeight.ExtraBold))
    val b by actions.book.collectAsState()
    var page by rememberSaveable { mutableStateOf(initialPage) }
    val pages = rememberSaveableStateHolder()
    var editor by remember { mutableStateOf<Todo?>(null) }
    var tomorrow by remember { mutableStateOf(false) }
    fun newTask() { editor = Todo("", "", "", Kind.MUST, 25) }
    MaterialTheme(colorScheme = colors, typography = Typography(bodyLarge = TextStyle(fontFamily = type, fontWeight = FontWeight.Medium))) {
        CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = type, fontWeight = FontWeight.Medium)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(paper).safeDrawingPadding()) {
                val wide = maxWidth >= 810.dp
                val nav = listOf("Tag", "Liste", "Woche", "Kompass")
                Row(Modifier.fillMaxSize()) {
                    if (wide) {
                        Column(Modifier.width(198.dp).fillMaxHeight().background(soft).padding(22.dp), verticalArrangement = gap) {
                            Header()
                            Spacer(Modifier.height(28.dp))
                            nav.forEachIndexed { index, text ->
                                Box(Modifier.fillMaxWidth().clip(shape).background(if (page == index) ink else Color.Transparent)
                                    .clickable { page = index }.padding(16.dp)) {
                                    Label(text, 16, if (page == index) Color.White else ink, true)
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (actions is WebActions && actions.pairing().isBlank()) {
                                TextButton(onClick = { page = 3 }) { Label("Gerät koppeln", 14, bold = true) }
                            }
                            Label(b.sync, 12, dim)
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!wide) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Header()
                                Spacer(Modifier.weight(1f))
                                Label(b.time.dateLabel, 13, dim)
                            }
                        }
                        if (!wide && actions is WebActions) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Label(b.sync, 12, dim, modifier = Modifier.weight(1f))
                                if (actions.pairing().isBlank()) TextButton(onClick = { page = 3 }) { Label("Koppeln", 14, bold = true) }
                            }
                        }
                        pages.SaveableStateProvider(page) {
                            Column(Modifier.widthIn(max = 850.dp).weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                                .padding(horizontal = if (wide) 36.dp else 18.dp, vertical = if (wide) 30.dp else 10.dp), verticalArrangement = gap) {
                                if (wide) Label(b.time.dateLabel, 15, dim)
                                when (page) {
                                    0 -> Today(b, actions, tomorrow, { tomorrow = it }, { newTask() }, { editor = it })
                                    1 -> Inbox(b, actions, { tomorrow = false; newTask() }, { editor = it })
                                    2 -> Week(b, actions)
                                    3 -> Settings(b, actions, phone)
                                }
                                Spacer(Modifier.height(16.dp))
                            }
                        }
                        if (!wide) {
                            Row(Modifier.fillMaxWidth().background(soft).padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                                nav.forEachIndexed { index, text -> Select(text, page == index) { page = index } }
                            }
                        }
                    }
                }
            }
            editor?.let { task ->
                EditTask(task, actions, tomorrow, b.time) { editor = null }
            }
        }
    }
}

/** Each beat is a quarter hour. Long marks are planned steps, muted beats are fixed calendar time. */
@Composable
private fun Timeline(b: Book, slots: List<Slot>, tomorrow: Boolean) {
    val fixed = b.days.find { it.date == if (tomorrow) b.time.tomorrow else b.time.today }?.busy.orEmpty()
    val minute = b.time.minute
    Canvas(Modifier.fillMaxWidth().height(62.dp)) {
        val w = size.width / 60f
        repeat(60) { i ->
            val start = 540 + i * 15
            val block = slots.find { it.start < start + 15 && it.end > start }
            val occupied = fixed.any { it.start < start + 15 && it.end > start }
            val past = !tomorrow && start + 15 <= minute
            val h = when { block != null -> 0.80f; occupied -> 0.55f; i % 4 == 0 -> 0.30f; else -> 0.16f } * size.height
            val color = when { past -> Color(0xff51495e); block != null -> if (block == slots.first()) orange else lilac
                occupied -> Color(0xffb4aebe); else -> Color(0xff736b82) }
            drawRoundRect(color, Offset((i + 0.18f) * w, (size.height - h) / 2), Size(w * 0.64f, h), CornerRadius(w))
        }
        if (!tomorrow && minute >= 540) {
            val x = ((minute - 540) / 900f).coerceIn(0f, 1f) * size.width
            drawCircle(Color.White, 3.dp.toPx(), Offset(x, 4.dp.toPx()))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("9", "12", "15", "18", "21", "24").forEach { Label(it, 12, Color(0xffd5cfe3)) }
    }
}

@Composable
private fun Today(b: Book, a: Actions, tomorrow: Boolean, switch: (Boolean) -> Unit, add: () -> Unit, edit: (Todo) -> Unit) {
    val slots = b.plan(tomorrow)
    val first = slots.firstOrNull()
    val focus = b.focus.takeUnless { tomorrow }
    val task = focus?.todo ?: first?.todo
    val rest = !tomorrow && b.resting
    var expanded by remember(b.mode) { mutableStateOf(b.mode != Mode.QUIET) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = tight, verticalAlignment = Alignment.CenterVertically) {
        Select("Heute", !tomorrow) { switch(false) }
        Select("Morgen", tomorrow) { switch(true) }
        Spacer(Modifier.weight(1f))
        Pill("+ Aufgabe", bg = soft, action = add)
    }
    if (b.checkStress && !tomorrow) {
        Column(Modifier.fillMaxWidth().background(soft, shape).padding(16.dp), verticalArrangement = tight) {
            Label("Dein Puls ist in Ruhe erhöht. Fühlst du dich gerade gestresst?", bold = true)
            FlowRow(horizontalArrangement = tight) {
                Pill("Ja, 5 Min. Pause") { a.stress(true) }
                Pill("Alles gut", Color.White) { a.stress(false) }
            }
        }
    }
    Column(Modifier.fillMaxWidth().background(ink, RoundedCornerShape(28.dp)).padding(22.dp), verticalArrangement = tight) {
        val remaining = ((focus?.until ?: b.recoveryUntil) - b.time.now + 59999) / 60000
        val subtitle = when {
            rest -> "Noch $remaining Min."
            focus != null -> if (remaining > 0) "Fokus · noch $remaining Min." else "Zeit ist um. Sichere deinen nächsten Schritt."
            first != null -> "${first.time}  /  ${first.duration} Min."
            else -> if (tomorrow) "Morgen" else "Heute"
        }
        Label(subtitle, 15, lilac, true)
        Label(when { rest -> "Einmal durchatmen"; task != null -> task.title; else -> "Zeit für dich" }, 31, Color.White, true)
        val note = when {
            rest -> "Steh kurz auf, trink etwas oder lass den Blick schweifen."
            task == null -> "Die restliche Zeit bleibt frei. Du kannst im Kompass dein nächstes Ziel wählen."
            task.id.startsWith("goal-") -> "Für dein Ziel „${task.finish}“"
            task.finish.isNotBlank() -> "Fertig, wenn … ${task.finish}"
            else -> "Nach dem Zeitfenster ist Schluss."
        }
        Label(note, 15, Color(0xffded8e9))
        if (focus == null) Timeline(b, slots, tomorrow)
        if (!tomorrow) {
            FlowRow(horizontalArrangement = tight, verticalArrangement = tight) {
                when {
                    rest -> Pill("Weiter", lilac) { a.pause(0) }
                    focus != null -> {
                        Pill("Geschafft", orange) { a.complete(focus.todo) }
                        Pill("Pause", lilac) { a.pause(5) }
                        Pill("Stopp", soft) { a.stop() }
                    }
                    first != null -> {
                        if (first.start <= b.time.minute) Pill("Start", orange) { a.start(first) }
                        Pill("Erledigt", lilac) { a.complete(first.todo) }
                        Pill("Später", Color(0xff494257), Color.White) { a.defer(first.todo) }
                    }
                    else -> Pill("Morgen ansehen", lilac) { switch(true) }
                }
            }
        }
    }
    if (!tomorrow && b.sleepMinutes != null) {
        val min = b.sleepMinutes
        Label("${min / 60} h ${min % 60} min Schlaf laut Health Connect. " +
            if (min < 360) "Heute höchstens 15 Minuten am Stück." else "Dein Plan ist aktuell.", 14, dim)
    }
    if (!tomorrow && !rest && focus == null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { a.stress(true) }) { Label("Ich brauche eine Pause", 14, dim) }
            Spacer(Modifier.weight(1f))
            Label("${b.wins.size} diese Woche", 13, dim)
        }
    }
    val more = if (focus == null && !rest && !tomorrow) slots.drop(1) else slots
    if (more.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(if (tomorrow) "Deine Etappen" else "Danach", 21, bold = true)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { expanded = !expanded }) { Label(if (expanded) "Ausblenden" else "Anzeigen", 14, dim) }
        }
        if (expanded) more.forEach { slot ->
            TaskLine(slot.todo, slot.time, { edit(slot.todo) }) { edit(slot.todo) }
        }
    }
    if (!tomorrow && b.habit.isNotBlank() && b.time.today < b.habitEnd) {
        b.candidates(b.time.today).find { t -> t.id.startsWith("habit-") && slots.none { it.todo.id == t.id } }?.let { habit ->
            Label("Dein Versuch", 18, bold = true)
            Label(habit.title)
            Pill("Heute gemacht", soft) { a.complete(habit) }
        }
    }
    if (tomorrow) Label("Takt verplant höchstens die Hälfte deiner freien Zeit. Wenn sich Termine ändern, rücken die Schritte mit.", 14, dim)
}

@Composable
private fun TaskLine(t: Todo, info: String, edit: () -> Unit, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = edit).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
        Box(Modifier.width(5.dp).height(42.dp).background(when (t.kind) { Kind.MUST -> orange; Kind.GOAL -> lilac; Kind.SMALL -> dim }, CircleShape))
        Column(Modifier.weight(1f)) {
            Label(t.title, 16, bold = true)
            Label(info, 13, dim)
        }
        TextButton(onClick = action) { Label(if (t.done.isNotBlank()) "Zurück" else "Öffnen", 14, dim) }
    }
}

@Composable
private fun Inbox(b: Book, a: Actions, add: () -> Unit, edit: (Todo) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Aufgaben", 29, bold = true)
        Spacer(Modifier.weight(1f))
        Pill("+ Aufgabe", action = add)
    }
    val open = b.tasks.filter { it.done.isBlank() && !it.parked && (!it.routine || it.id.endsWith(b.time.today) || it.id.endsWith(b.time.tomorrow)) }
    if (open.isEmpty()) Label("Hier ist Platz für neue Ideen. Deine Routinen findest du im Kompass.", color = dim)
    for (t in open) TaskLine(t, "${t.kind.label} · ${t.minutes} Min." + if (t.earliest > b.time.today) " · ab morgen" else "",
        { edit(t) }, { edit(t) })
    val parked = b.tasks.filter { it.parked && !it.routine }
    if (parked.isNotEmpty()) Label("Geparkt", 20, bold = true)
    parked.forEach { TaskLine(it, "Auf Wunsch zurückholen", { edit(it) }, { edit(it) }) }
    if (b.wins.isNotEmpty()) Label("Diese Woche geschafft", 20, bold = true)
    b.wins.forEach { t -> TaskLine(t, t.done, { edit(t) }) { a.save(t.copy(done = "")) } }
}

@Composable
private fun EditTask(t: Todo, a: Actions, tomorrow: Boolean, time: Moment, close: () -> Unit) {
    var title by remember { mutableStateOf(t.title) }
    var finish by remember { mutableStateOf(t.finish) }
    var kind by remember { mutableStateOf(t.kind) }
    var minutes by remember { mutableStateOf(t.minutes) }
    var later by remember { mutableStateOf(if (t.id == "") tomorrow else t.earliest > time.today) }
    Dialog(onDismissRequest = close) {
        Column(Modifier.background(paper, shape).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = tight) {
            Label(if (t.id == "") "Neue Aufgabe" else "Aufgabe", 24, bold = true)
            Field("Was steht an?", title) { title = it }
            Field("Fertig, wenn …", finish, 2, 300) { finish = it }
            FlowRow(horizontalArrangement = tight, verticalArrangement = tight) {
                Kind.entries.forEach { k -> Select(k.label, kind == k) { kind = k } }
            }
            Label("$minutes Minuten", bold = true)
            Slider(minutes.toFloat(), { minutes = it.toInt().coerceIn(1, 90) }, valueRange = 1f..90f)
            if (!t.routine) Row(horizontalArrangement = tight) {
                Select("Heute", !later) { later = false }
                Select("Ab morgen", later) { later = true }
            }
            FlowRow(horizontalArrangement = tight, verticalArrangement = tight) {
                if (title.isNotBlank()) Pill("Speichern") {
                    if (t.id.isBlank()) a.add(title, finish, kind, minutes, later)
                    else a.save(t.copy(title = title, finish = finish, kind = kind, minutes = minutes,
                        earliest = if (later) time.tomorrow else time.today, parked = false))
                    close()
                }
                if (t.id.isNotBlank() && t.done.isEmpty()) {
                    Pill("Erledigt", lilac) { a.complete(t); close() }
                    if (!t.parked) Pill("Parken", soft) { a.save(t.copy(parked = true)); close() }
                }
                TextButton(onClick = close) { Label("Abbrechen") }
            }
        }
    }
}

@Composable
private fun Evidence(mode: Mode) {
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().background(soft, shape).padding(18.dp), verticalArrangement = tight) {
        Label(mode.label, 19, bold = true)
        Label(mode.effect)
        Label(mode.evidence, 14, dim)
        TextButton(onClick = { uri.openUri("https://doi.org/" + mode.doi) }) { Label("Studie lesen", 14, bold = true) }
    }
}

@Composable
private fun Week(b: Book, a: Actions) {
    val week = b.time.monday
    val current = b.reviews.firstOrNull { it.week == week }
    var proud by rememberSaveable(week) { mutableStateOf(current?.proud.orEmpty()) }
    var cost by rememberSaveable(week) { mutableStateOf(current?.cost.orEmpty()) }
    var change by rememberSaveable(week) { mutableStateOf(current?.change.orEmpty()) }
    var explicit by remember(week, current) { mutableStateOf(if (current != null) b.mode else null) }
    val before = current?.before ?: b.mode
    val next = explicit ?: adapt(change, b.mode)
    Label("Das hast du geschafft", 29, bold = true)
    Label("Seit Montag, ${week.takeLast(2)}.${week.substring(5, 7)}.   ·   ${b.wins.size} erledigt", 14, dim)
    if (b.wins.isEmpty()) Label("Was lief gut, auch wenn es auf keiner Liste stand?")
    b.wins.groupBy { it.title }.forEach { (text, wins) ->
        Row(horizontalArrangement = tight) {
            Label(if (wins.size > 1) "${wins.size} ×" else "✓", color = Color(0xff675396), bold = true)
            Label(text, bold = true)
        }
    }
    if (b.compass.values.isNotBlank()) {
        Label("Wo hast du deine Werte gelebt?", 16, bold = true)
        Label(b.compass.values, 15, dim)
    }
    Field("Worauf bin ich stolz?", proud, 3, 3000) { proud = it }
    Field("Was hat Kraft gekostet?", cost, 3, 3000) { cost = it }
    Field("Was wünsche ich mir nächste Woche?", change, 3, 3000) { change = it; explicit = null }
    Label("Dein nächster Versuch", 22, bold = true)
    Label("Nur dein Wunsch im letzten Feld beeinflusst die Ansicht. Zum Beispiel „kürzere Blöcke“ oder „früher schlafen“. Du kannst auch direkt wählen.", 14, dim)
    FlowRow(horizontalArrangement = tight, verticalArrangement = tight) {
        Mode.entries.forEach { mode -> Select(mode.label, mode == next) { explicit = mode } }
    }
    Evidence(next)
    val dirty = current == null || current.proud != proud || current.cost != cost || current.change != change || b.mode != next
    if (dirty && (proud + cost + change).isNotBlank()) {
        Pill(if (next == b.mode) "Woche speichern" else "Speichern und anpassen") {
            a.review(Review(week, proud, cost, change, before, next))
            explicit = next
        }
    } else if (current != null) {
        Label("Gespeichert · ${b.mode.label}", 14, dim)
    }
    if (current != null && !current.reversed && current.before != current.after) {
        Pill("Anpassung rückgängig", soft) { a.review(current.copy(reversed = true)); explicit = before }
    }
    HorizontalDivider()
    Label("Eine Gewohnheit testen", 22, bold = true)
    val active = b.habit.isNotBlank() && b.time.today < b.habitEnd
    val count = b.tasks.count { it.id.startsWith("habit-") && it.title == b.habit && it.done.isNotBlank() && it.done >= b.habitStart && it.done < b.habitEnd }
    if (b.habit.isNotBlank()) {
        Label(b.habit, bold = true)
        Label("$count von 14 Tagen · Auswertung am ${b.habitEnd}", 14, dim)
        if (active) b.candidates(b.time.today).find { it.id == "habit-${b.time.today}" }?.let { task ->
            Pill("Heute gemacht") { a.complete(task) }
        }
        FlowRow(horizontalArrangement = tight) {
            if (!active) Pill("Noch 14 Tage") { a.habit(b.habit) }
            Pill("Beenden", soft) { a.habit("") }
        }
    } else {
        var title by remember(b.suggestion) { mutableStateOf(b.suggestion) }
        Field("Nach welchem Anlass mache ich was?", title, 2) { title = it }
        Label("14 Tage sind ein Test. In einer Übersicht mit 20 Studien lagen die berichteten Medianwerte für Gewohnheitsbildung bei 59 bis 66 Tagen.", 14, dim)
        val uri = LocalUriHandler.current
        FlowRow(horizontalArrangement = tight) {
            if (title.isNotBlank()) Pill("14 Tage testen") { a.habit(title.trim()) }
            TextButton(onClick = { uri.openUri("https://doi.org/10.3390/healthcare12232488") }) { Label("Studie lesen", 14) }
        }
    }
    b.reviews.filterNot { it.week == week }.forEach { row ->
        HorizontalDivider()
        Label("Woche ab ${row.week}", 18, bold = true)
        listOf(row.proud, row.cost, row.change).filter { it.isNotBlank() }.forEach { Label(it) }
        Label(if (row.reversed) "Zurückgenommen" else row.after.label, 14, dim)
    }
}

@Composable
private fun Settings(b: Book, a: Actions, phone: Boolean) {
    var values by remember(b.compass) { mutableStateOf(b.compass.values) }
    var goal by remember(b.compass) { mutableStateOf(b.compass.goal) }
    var step by remember(b.compass) { mutableStateOf(b.compass.step) }
    var more by remember(b.compass) { mutableStateOf(b.compass.more) }
    var yoga by remember(b.compass) { mutableStateOf(b.compass.yoga) }
    var stop by remember(b.compass) { mutableStateOf(b.compass.stop) }
    if (a is WebActions) {
        Pairing(b, a)
        HorizontalDivider()
    }
    Label("Dein Kompass", 29, bold = true)
    Field("Was ist mir wichtig?", values, 3, 500) { values = it }
    Field("Mein Ziel", goal, 2) { goal = it }
    Field("Täglicher Schritt dafür", step, 2) { step = it }
    more.forEachIndexed { index, aim ->
        HorizontalDivider()
        Field("Ziel ${index + 2}", aim.title, 2) { title ->
            more = more.toMutableList().also { it[index] = aim.copy(title = title) }
        }
        Field("Täglicher Schritt dafür", aim.step, 2) { next ->
            more = more.toMutableList().also { it[index] = aim.copy(step = next) }
        }
        TextButton(onClick = { more = more.filterIndexed { i, _ -> i != index } }) { Label("Ziel entfernen", 14) }
    }
    if (more.size < 2) Pill("+ Weiteres Ziel", soft) { more = more + Aim() }
    if (more.isNotEmpty()) Label("Die Ziele wechseln sich tageweise ab. Ein Ziel pro Tag reicht.", 14, dim)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Yoga zum Tagesabschluss", modifier = Modifier.weight(1f))
        Switch(checked = yoga, onCheckedChange = { yoga = it })
    }
    Label("Feierabend um ${clock(stop)}", bold = true)
    Slider(stop.toFloat(), { stop = (it.toInt() / 15) * 15 }, valueRange = 1080f..1425f, steps = 22)
    val edited = Compass(values, goal, step, yoga, stop, more)
    if (edited != b.compass) Pill("Kompass speichern") { a.save(edited) }
    Evidence(b.mode)
    if (phone) {
        Label("Deine Daten", 21, bold = true)
        Label("Takt liest belegte Zeiten und abgeschlossene Schlafphasen. Erhöhter Puls bei wenig Bewegung löst höchstens eine Nachfrage aus. Einzelwerte bleiben hier.", 14, dim)
        if (b.sensors.isNotBlank()) Label(b.sensors, 14)
        Pill("Zugriff einrichten", soft) { a.permissions() }
    }
    if (a is WebActions) {
        when (b.sensors) {
            "granted" -> Label("Fokus-Mitteilungen sind für den offenen Tab aktiviert.", 14, dim)
            "denied" -> Label("Dein Browser blockiert Mitteilungen für diese Seite.", 14, dim)
            "default" -> Pill("Fokus-Mitteilungen erlauben", soft) { a.permissions() }
        }
    } else {
        if (!phone) Pill("Mitteilungen erlauben", soft) { a.permissions() }
        Pairing(b, a)
    }
}

@Composable
private fun Pairing(b: Book, a: Actions) {
    Label("Geräte verbinden", 21, bold = true)
    Label(b.sync, bold = true)
    var code by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(show) { if (show) { kotlinx.coroutines.delay(60_000); show = false } }
    if (a.pairing().isBlank() || b.sync.contains("ungültig")) {
        if (a is WebActions) {
            Label("Öffne am Mac oder Handy den Kompass und wähle „Code anzeigen“. Der Code gilt hier für diesen Tab. Deine lokalen Einträge bleiben getrennt.", 14, dim)
        } else Label("Trage den privaten Code deines Macs ein. Aufgaben und Rückblicke werden vor dem Senden verschlüsselt.", 14, dim)
        Field("Kopplungscode", code, secret = true) { code = it }
        if (code.isNotBlank()) Pill("Verbinden") { a.connect(code); code = "" }
    } else if (a is WebActions) {
        Label("Dein persönlicher Plan ist in diesem Tab geöffnet. Änderungen werden vor dem Senden verschlüsselt.", 14, dim)
        Pill("Verbindung trennen", soft) { a.disconnect() }
    } else {
        Label("Wer den Code hat, kann deine Einträge lesen und ändern. Nur auf deinen Geräten verwenden.", 14, dim)
        Pill(if (show) "Ausblenden" else "Code anzeigen", soft) { show = !show }
        if (show) androidx.compose.foundation.text.selection.SelectionContainer { Label(a.pairing()) }
    }
}
