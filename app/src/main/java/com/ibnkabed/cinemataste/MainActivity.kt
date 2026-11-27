package com.ibnkabed.cinemataste

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store(this)
        val ai = AiFactory.create(applicationContext)
        setContent { CinemaTheme { App(store, ai) } }
    }
}

private val Gold = Color(0xFFF2B544)
private val Violet = Color(0xFF5B4BC4)
private val Red = Color(0xFFD64545)

@Composable
fun CinemaTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(primary = Gold, secondary = Color(0xFFB9AEF5),
        background = Color(0xFF14102B), surface = Color(0xFF14102B), surfaceContainerHighest = Color(0xFF221C45),
        surfaceContainer = Color(0xFF1B1638), surfaceVariant = Color(0xFF2B2350))
    else lightColorScheme(primary = Violet, secondary = Color(0xFF8A6D00), background = Color(0xFFF8F7FC),
        surface = Color(0xFFF8F7FC), surfaceContainerHighest = Color.White, surfaceContainer = Color(0xFFEFEDF8),
        surfaceVariant = Color(0xFFEAE6FA))
    MaterialTheme(colorScheme = scheme, content = content)
}

private enum class Tab { WATCHED, WATCHLIST, TASTE, ABOUT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(store: Store, ai: CinemaAi?) {
    var tab by remember { mutableStateOf(Tab.WATCHLIST) }
    var editing by remember { mutableStateOf<Title?>(null) }
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) }) },
        bottomBar = {
            NavigationBar {
                listOf(
                    Triple(Tab.WATCHLIST, Icons.Filled.BookmarkBorder, R.string.tab_watchlist),
                    Triple(Tab.WATCHED, Icons.Filled.Movie, R.string.tab_watched),
                    Triple(Tab.TASTE, Icons.Filled.AutoGraph, R.string.tab_taste),
                    Triple(Tab.ABOUT, Icons.Filled.Info, R.string.tab_about),
                ).forEach { (t, icon, label) ->
                    NavigationBarItem(selected = tab == t, onClick = { tab = t }, icon = { Icon(icon, null) }, label = { Text(stringResource(label)) })
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                Tab.WATCHLIST -> WatchlistScreen(store, ai, onAdd = { editing = Title(name = "", watched = false) }, onEdit = { editing = it })
                Tab.WATCHED -> WatchedScreen(store, onAdd = { editing = Title(name = "", watched = true) }, onEdit = { editing = it })
                Tab.TASTE -> TasteScreen(store, ai)
                Tab.ABOUT -> AboutScreen(store, ai)
            }
        }
    }
    editing?.let { t -> TitleDialog(t, store, onDone = { editing = null }) }
}

@Composable
fun Stars(value: Int, size: Int = 18, onChange: ((Int) -> Unit)? = null) {
    Row {
        (1..5).forEach { i ->
            Icon(if (i <= value) Icons.Filled.Star else Icons.Outlined.StarOutline, null, tint = Gold,
                modifier = Modifier.size(size.dp).then(if (onChange != null) Modifier.clickable { onChange(i) } else Modifier))
        }
    }
}

@Composable
fun ScoreBadge(score: Int) {
    val c = when { score >= 70 -> Color(0xFF2E9D63); score >= 45 -> Gold; else -> Red }
    Box(Modifier.size(46.dp).background(c.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
        Text("$score", color = c, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
fun SourceLine(onDevice: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (onDevice) Icons.Filled.PhoneAndroid else Icons.Filled.Cloud, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(4.dp))
        Text(stringResource(if (onDevice) R.string.on_device else R.string.in_cloud), fontSize = 11.sp,
            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun WatchlistScreen(store: Store, ai: CinemaAi?, onAdd: () -> Unit, onEdit: (Title) -> Unit) {
    val profile = store.profile()
    val fits = remember { mutableStateMapOf<String, Fit>() }
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.ai_failed)
    var error by remember { mutableStateOf<String?>(null) }
    var mood by remember { mutableStateOf("") }
    var pick by remember { mutableStateOf<AiText?>(null) }
    var picking by remember { mutableStateOf(false) }
    val lang = Locale.getDefault().language
    val list = store.watchlist.map { it to (fits[it.id]?.score ?: store.ruleScore(it, profile)) }.sortedByDescending { it.second }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Button(onClick = onAdd) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.add_watchlist)) }
        }
        if (ai != null && list.isNotEmpty()) item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.tonight), fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(mood, { mood = it }, label = { Text(stringResource(R.string.mood)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(enabled = !picking, onClick = {
                        picking = true; error = null
                        scope.launch {
                            try { pick = ai.tonight(mood, list, profile, lang) } catch (e: Exception) { error = failed + "\n" + (e.message ?: "") }
                            picking = false
                        }
                    }) { Icon(Icons.Filled.AutoAwesome, null); Spacer(Modifier.width(6.dp)); Text(if (picking) stringResource(R.string.thinking) else stringResource(R.string.pick)) }
                    pick?.let { SourceLine(it.onDevice); Text(it.text) }
                }
            }
        }
        error?.let { item { Text(it, color = Red) } }
        if (list.isEmpty()) item {
            Text(stringResource(R.string.watchlist_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp))
        }
        items(list, key = { it.first.id }) { (t, score) ->
            val f = fits[t.id]
            Card(Modifier.fillMaxWidth().clickable { onEdit(t) }, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name + (t.year?.let { " ($it)" } ?: ""), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text((if (t.series) stringResource(R.string.series) else stringResource(R.string.film)) +
                                (if (t.genres.isNotEmpty()) " · " + t.genres.joinToString() else ""), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        ScoreBadge(score)
                    }
                    if (t.synopsis.isNotBlank()) Text(t.synopsis, maxLines = 3, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (f == null) Text(stringResource(R.string.fit_rule), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else {
                        SourceLine(f.onDevice)
                        f.reasons.forEach { Text("• $it", fontSize = 13.sp) }
                        if (f.risk.isNotBlank()) Text("${stringResource(R.string.risk)} ${f.risk}", fontSize = 13.sp, color = Red)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ai != null) OutlinedButton(enabled = busy[t.id] != true, onClick = {
                            busy[t.id] = true; error = null
                            scope.launch {
                                try { fits[t.id] = ai.fit(t, profile, lang) } catch (e: Exception) { error = failed + "\n" + (e.message ?: "") }
                                busy[t.id] = false
                            }
                        }) { Text(if (busy[t.id] == true) stringResource(R.string.thinking) else stringResource(R.string.ask_fit)) }
                        TextButton(onClick = { onEdit(t.copy(watched = true, rating = 0, added = LocalDate.now())) }) { Text(stringResource(R.string.mark_watched)) }
                    }
                }
            }
        }
    }
}

@Composable
fun WatchedScreen(store: Store, onAdd: () -> Unit, onEdit: (Title) -> Unit) {
    val list = store.watched
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Button(onClick = onAdd) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.add_watched)) } }
        if (list.isEmpty()) item { Text(stringResource(R.string.watched_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp)) }
        items(list, key = { it.id }) { t ->
            Card(Modifier.fillMaxWidth().clickable { onEdit(t) }, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.name + (t.year?.let { " ($it)" } ?: ""), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Stars(t.rating)
                    }
                    if (t.genres.isNotEmpty()) Text(t.genres.joinToString(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (t.note.isNotBlank()) Text("“${t.note}”", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun lensName(l: Lens) = stringResource(when (l) {
    Lens.STORY -> R.string.lens_story; Lens.CHARACTERS -> R.string.lens_characters; Lens.PACE -> R.string.lens_pace
    Lens.ATMOSPHERE -> R.string.lens_atmosphere; Lens.ENDING -> R.string.lens_ending
})

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TitleDialog(start: Title, store: Store, onDone: () -> Unit) {
    val existing = store.titles.any { it.id == start.id }
    var name by remember { mutableStateOf(start.name) }
    var year by remember { mutableStateOf(start.year?.toString() ?: "") }
    var series by remember { mutableStateOf(start.series) }
    var rating by remember { mutableStateOf(start.rating) }
    val lenses = remember { mutableStateMapOf<Lens, Int>().apply { putAll(start.lenses) } }
    val genres = remember { mutableStateListOf<String>().apply { addAll(start.genres) } }
    var synopsis by remember { mutableStateOf(start.synopsis) }
    var note by remember { mutableStateOf(start.note) }
    AlertDialog(onDismissRequest = onDone,
        title = { Text(stringResource(if (start.watched) R.string.add_watched else R.string.add_watchlist)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text(stringResource(R.string.year)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(110.dp))
                    Spacer(Modifier.width(8.dp))
                    FilterChip(!series, { series = false }, label = { Text(stringResource(R.string.film)) })
                    Spacer(Modifier.width(6.dp))
                    FilterChip(series, { series = true }, label = { Text(stringResource(R.string.series)) })
                }
                if (start.watched) {
                    Text(stringResource(R.string.rating), fontWeight = FontWeight.Medium)
                    Stars(rating, 32) { rating = it }
                    Text(stringResource(R.string.lenses), fontWeight = FontWeight.Medium)
                    Lens.entries.forEach { l ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(lensName(l), Modifier.width(96.dp), fontSize = 13.sp)
                            Stars(lenses[l] ?: 0, 22) { v -> if (lenses[l] == v) lenses.remove(l) else lenses[l] = v }
                        }
                    }
                }
                Text(stringResource(R.string.genres), fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GENRES.forEach { g -> FilterChip(g in genres, { if (g in genres) genres.remove(g) else genres.add(g) }, label = { Text(g, fontSize = 12.sp) }) }
                }
                if (!start.watched) OutlinedTextField(synopsis, { synopsis = it }, label = { Text(stringResource(R.string.synopsis)) }, minLines = 3)
                else OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.note)) }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (!start.watched || rating > 0), onClick = {
                val t = start.copy(name = name.trim(), year = year.toIntOrNull(), series = series, rating = rating,
                    lenses = lenses.toMap(), genres = genres.toList(), synopsis = synopsis.trim(), note = note.trim())
                if (existing) store.update(t) else store.add(t)
                onDone()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (existing) TextButton(onClick = { store.remove(start); onDone() }) { Text(stringResource(R.string.delete), color = Red) }
                TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) }
            }
        })
}

@Composable
fun AffinityBar(label: String, value: Double) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.width(110.dp), fontSize = 13.sp)
        val frac = ((value + 1) / 2).toFloat().coerceIn(0.03f, 1f)
        Box(Modifier.weight(1f).height(10.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(if (value >= 0) MaterialTheme.colorScheme.primary else Red, RoundedCornerShape(5.dp)))
        }
    }
}

@Composable
fun TasteScreen(store: Store, ai: CinemaAi?) {
    val p = store.profile()
    val scope = rememberCoroutineScope()
    var portrait by remember { mutableStateOf<AiText?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.ai_failed)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (p.genre.isEmpty() && p.lens.isEmpty()) { Text(stringResource(R.string.taste_empty)); return@Column }
        if (ai != null) {
            Button(enabled = !busy, onClick = {
                busy = true; error = null
                scope.launch {
                    try { portrait = ai.portrait(p, Locale.getDefault().language) } catch (e: Exception) { error = failed + "\n" + (e.message ?: "") }
                    busy = false
                }
            }) { Icon(Icons.Filled.AutoAwesome, null); Spacer(Modifier.width(6.dp)); Text(if (busy) stringResource(R.string.thinking) else stringResource(R.string.portrait)) }
            error?.let { Text(it, color = Red) }
            portrait?.let {
                Card(shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(16.dp)) { SourceLine(it.onDevice); Spacer(Modifier.height(6.dp)); Text(it.text) } }
            }
        }
        Text(stringResource(R.string.genre_affinity), fontWeight = FontWeight.SemiBold)
        p.genre.entries.sortedByDescending { it.value }.forEach { AffinityBar(it.key, it.value) }
        if (p.lens.isNotEmpty()) {
            Text(stringResource(R.string.lens_affinity), fontWeight = FontWeight.SemiBold)
            p.lens.entries.sortedByDescending { it.value }.forEach { AffinityBar(lensName(it.key), it.value) }
        }
        if (p.loved.isNotEmpty()) {
            Text(stringResource(R.string.loved), fontWeight = FontWeight.SemiBold)
            p.loved.take(8).forEach { Text("• ${it.name}" + (it.year?.let { y -> " ($y)" } ?: "")) }
        }
    }
}

@Composable
fun AboutScreen(store: Store, ai: CinemaAi?) {
    val context = LocalContext.current
    var status by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(ai) { status = ai?.status() }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { o -> o.write(store.exportJson().toByteArray()) } }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { runCatching { context.contentResolver.openInputStream(it)?.use { i -> store.importJson(i.readBytes().decodeToString()) } } }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.about_text))
        if (ai != null) {
            Text(stringResource(R.string.about_text_ai))
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp)) { Text(stringResource(R.string.ai_status), fontWeight = FontWeight.SemiBold); Text(status ?: "…") }
            }
        }
        OutlinedButton(onClick = { save.launch("cinema-taste-${LocalDate.now()}.json") }) { Text(stringResource(R.string.export)) }
        OutlinedButton(onClick = { load.launch(arrayOf("application/json")) }) { Text(stringResource(R.string.import_data)) }
        TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.clear_all), color = Red) }
        Text("Copyright (c) 2026 IbnKabed · ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, text = { Text(stringResource(R.string.clear_confirm)) },
        confirmButton = { TextButton(onClick = { store.clear(); confirm = false }) { Text(stringResource(R.string.delete), color = Red) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } })
}
