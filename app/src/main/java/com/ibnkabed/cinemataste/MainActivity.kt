package com.ibnkabed.cinemataste

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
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
fun isAr() = LocalConfiguration.current.locales[0].language == "ar"

@Composable
fun tr(en: String, ar: String) = if (isAr()) ar else en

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

private enum class Tab { HOME, LISTS, DISCOVER, WATCHED, MORE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(store: Store, ai: CinemaAi?) {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var editing by remember { mutableStateOf<Title?>(null) }
    var detail by remember { mutableStateOf<Title?>(null) }
    val open: (Title) -> Unit = { detail = it }
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) }) },
        bottomBar = {
            NavigationBar {
                listOf(
                    Triple(Tab.HOME, Icons.Filled.Home, tr("Home", "الرئيسية")),
                    Triple(Tab.LISTS, Icons.Filled.BookmarkBorder, tr("My lists", "قوائمي")),
                    Triple(Tab.DISCOVER, Icons.Filled.Search, tr("Discover", "اكتشف")),
                    Triple(Tab.WATCHED, Icons.Filled.Movie, tr("Watched", "شاهدته")),
                    Triple(Tab.MORE, Icons.Filled.Menu, tr("More", "المزيد")),
                ).forEach { (t, icon, label) ->
                    NavigationBarItem(selected = tab == t, onClick = { tab = t; detail = null }, icon = { Icon(icon, null) }, label = { Text(label, maxLines = 1) })
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val d = detail
            if (d != null) TitleDetail(store.titles.firstOrNull { it.id == d.id } ?: d, store, ai, onBack = { detail = null }, onEdit = { editing = it })
            else when (tab) {
                Tab.HOME -> HomeScreen(store, open) { tab = it }
                Tab.LISTS -> ListsScreen(store, ai, open) { editing = Title(name = "", shelf = Shelf.WATCHLIST) }
                Tab.DISCOVER -> DiscoverScreen(store, open)
                Tab.WATCHED -> WatchedScreen(store, open) { editing = Title(name = "", shelf = Shelf.WATCHED) }
                Tab.MORE -> MoreScreen(store, ai)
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
fun ScoreBadge(score: Int, size: Int = 46) {
    val c = when { score >= 70 -> Color(0xFF2E9D63); score >= 45 -> Gold; else -> Red }
    Box(Modifier.size(size.dp).background(c.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
        Text("$score", color = c, fontWeight = FontWeight.Bold, fontSize = (size / 3).sp)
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
fun Poster(t: Title, w: Int, h: Int) {
    Box(Modifier.size(w.dp, h.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (t.poster.isNotBlank()) AsyncImage(t.poster, t.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(if (t.series) Icons.Filled.Tv else Icons.Filled.Movie, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun TitleRow(t: Title, score: Int?, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Poster(t, 54, 80)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.name + (t.year?.let { " ($it)" } ?: ""), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text((if (t.series) tr("Series", "مسلسل") else tr("Film", "فيلم")) + (if (t.genres.isNotEmpty()) " · " + t.genres.take(3).joinToString() else ""),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.watched) Stars(t.rating, 14)
                    t.score?.let { Text("TMDb ${"%.1f".format(it)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (t.inLibrary) Text("  💾", fontSize = 12.sp)
                    if (t.newSeason) Text("  " + tr("New season", "موسم جديد"), fontSize = 11.sp, color = Color(0xFF2E9D63), fontWeight = FontWeight.SemiBold)
                }
            }
            score?.let { ScoreBadge(it) }
        }
    }
}

@Composable
fun SectionTitle(text: String, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); action?.invoke()
    }
}

@Composable
private fun HomeScreen(store: Store, open: (Title) -> Unit, go: (Tab) -> Unit) {
    val p = store.profile()
    val queue = store.shelf(Shelf.QUEUE).sortedByDescending { store.score(it, p) }
    val candidates = store.shelf(Shelf.WATCHLIST).sortedByDescending { store.score(it, p) }
    val seasons = store.titles.filter { it.newSeason }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(tr("Tonight", "الليلة"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(tr("What fits you, from your own ratings", "ما يناسبك، من تقييماتك أنت"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(tr("Watched", "شاهدته") to store.shelf(Shelf.WATCHED).size, tr("To watch", "للمشاهدة") to queue.size,
                    tr("Considering", "قيد النظر") to candidates.size).forEach { (l, n) ->
                    Card(Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(12.dp)) { Text("$n", fontSize = 22.sp, fontWeight = FontWeight.Bold); Text(l, fontSize = 12.sp) }
                    }
                }
            }
        }
        item { SectionTitle(tr("Next to watch", "التالي للمشاهدة")) { TextButton(onClick = { go(Tab.LISTS) }) { Text(tr("Lists", "القوائم")) } } }
        if (queue.isEmpty() && candidates.isEmpty()) item { Text(tr("Add titles from Discover or your lists.", "أضف أعمالًا من اكتشف أو قوائمك."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items((queue + candidates).take(4), key = { "q" + it.id }) { t -> TitleRow(t, store.score(t, p)) { open(t) } }
        if (seasons.isNotEmpty()) {
            item { SectionTitle(tr("New seasons you haven't watched", "مواسم جديدة لم تشاهدها")) }
            items(seasons, key = { "s" + it.id }) { t -> TitleRow(t, null) { open(t) } }
        }
        val loved = p.loved.take(6)
        if (loved.isNotEmpty()) {
            item { SectionTitle(tr("You loved", "أحببته")) { TextButton(onClick = { go(Tab.WATCHED) }) { Text(tr("All", "الكل")) } } }
            item { LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(loved, key = { "l" + it.id }) { t -> Column(Modifier.width(96.dp).clickable { open(t) }) { Poster(t, 96, 140); Text(t.name, fontSize = 12.sp, maxLines = 2) } } } }
        }
    }
}

@Composable
private fun ListsScreen(store: Store, ai: CinemaAi?, open: (Title) -> Unit, onAdd: () -> Unit) {
    var which by remember { mutableStateOf(Shelf.QUEUE) }
    val p = store.profile()
    val scope = rememberCoroutineScope()
    var mood by remember { mutableStateOf("") }
    var pick by remember { mutableStateOf<AiText?>(null) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.ai_failed)
    val lang = Locale.getDefault().language
    val list = store.shelf(which).sortedByDescending { store.score(it, p) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(which == Shelf.QUEUE, { which = Shelf.QUEUE }, label = { Text(tr("To watch", "قائمة المشاهدة") + " (${store.shelf(Shelf.QUEUE).size})") })
                FilterChip(which == Shelf.WATCHLIST, { which = Shelf.WATCHLIST }, label = { Text("Watchlist (${store.shelf(Shelf.WATCHLIST).size})") })
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onAdd) { Icon(Icons.Filled.Add, null) }
            }
            Text(if (which == Shelf.QUEUE) tr("Titles you accepted, ranked by fit.", "ما قبلته للمشاهدة، مرتبًا بالتطابق.")
                 else tr("Candidates: measure the fit, then accept or archive.", "مرشّحات: قِس التطابق ثم اقبل أو أرشف."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ai != null && which == Shelf.QUEUE && list.isNotEmpty()) item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.tonight), fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(mood, { mood = it }, label = { Text(stringResource(R.string.mood)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(enabled = !picking, onClick = {
                        picking = true; error = null
                        scope.launch {
                            try { pick = ai.tonight(mood, list.map { it to store.score(it, p) }, p, lang) } catch (e: Exception) { error = failed + "\n" + (e.message ?: "") }
                            picking = false
                        }
                    }) { Icon(Icons.Filled.AutoAwesome, null); Spacer(Modifier.width(6.dp)); Text(if (picking) stringResource(R.string.thinking) else stringResource(R.string.pick)) }
                    pick?.let { SourceLine(it.onDevice); Text(it.text) }
                }
            }
        }
        error?.let { item { Text(it, color = Red) } }
        if (list.isEmpty()) item { Text(tr("Nothing here yet.", "لا شيء هنا بعد."), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 20.dp)) }
        items(list, key = { it.id }) { t -> TitleRow(t, store.score(t, p)) { open(t) } }
    }
}

@Composable
private fun DiscoverScreen(store: Store, open: (Title) -> Unit) {
    val ar = isAr()
    val key = store.settings.value.tmdbKey
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Title>>(emptyList()) }
    var trending by remember { mutableStateOf<List<Title>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val p = store.profile()
    LaunchedEffect(key) { if (key.isNotBlank()) runCatching { trending = Catalog.trending(key, ar) }.onFailure { error = it.message } }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (key.isBlank()) item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Text(tr("Add your free TMDb API key in More → Settings to search titles with posters and see what's new. You can still add titles by hand.",
                    "أضف مفتاح TMDb المجاني من المزيد ← الإعدادات لتبحث عن الأعمال بملصقاتها وترى الجديد. ويمكنك الإضافة يدويًا."), Modifier.padding(16.dp))
            }
        } else {
            item {
                OutlinedTextField(query, { query = it }, label = { Text(tr("Search films and series", "ابحث عن فيلم أو مسلسل")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), trailingIcon = {
                        IconButton(onClick = { busy = true; error = null; scope.launch { runCatching { results = Catalog.search(key, query, ar) }.onFailure { error = it.message }; busy = false } }) { Icon(Icons.Filled.Search, null) }
                    })
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            error?.let { item { Text(it, color = Red) } }
            items(results, key = { "r${it.series}${it.tmdbId}" }) { t -> val known = store.byTmdb(t.tmdbId, t.series); TitleRow(known ?: t, store.score(known ?: t, p)) { open(known ?: t) } }
            if (results.isEmpty() && trending.isNotEmpty()) {
                item { SectionTitle(tr("New this week", "الأعمال الجديدة")) }
                items(trending.sortedByDescending { store.ruleScore(it, p) }, key = { "t${it.series}${it.tmdbId}" }) { t ->
                    val known = store.byTmdb(t.tmdbId, t.series); TitleRow(known ?: t, store.score(known ?: t, p)) { open(known ?: t) }
                }
            }
        }
    }
}

@Composable
private fun WatchedScreen(store: Store, open: (Title) -> Unit, onAdd: () -> Unit) {
    var which by remember { mutableStateOf(0) }
    val list = when (which) { 0 -> store.shelf(Shelf.WATCHED); 1 -> store.titles.filter { it.series && it.shelf == Shelf.WATCHED }; else -> store.shelf(Shelf.ARCHIVE) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(which == 0, { which = 0 }, label = { Text(tr("Watched", "شاهدته")) })
                FilterChip(which == 1, { which = 1 }, label = { Text(tr("Series", "المسلسلات")) })
                FilterChip(which == 2, { which = 2 }, label = { Text(tr("Archive", "الأرشيف")) })
                Spacer(Modifier.weight(1f)); IconButton(onClick = onAdd) { Icon(Icons.Filled.Add, null) }
            }
        }
        if (list.isEmpty()) item { Text(stringResource(R.string.watched_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.id }) { t -> TitleRow(t, null) { open(t) } }
    }
}

@Composable
private fun lensName(l: Lens) = stringResource(when (l) {
    Lens.STORY -> R.string.lens_story; Lens.CHARACTERS -> R.string.lens_characters; Lens.PACE -> R.string.lens_pace
    Lens.ATMOSPHERE -> R.string.lens_atmosphere; Lens.ENDING -> R.string.lens_ending
})

@Composable
private fun TitleDetail(t: Title, store: Store, ai: CinemaAi?, onBack: () -> Unit, onEdit: (Title) -> Unit) {
    BackHandler(onBack = onBack)
    val ar = isAr()
    val scope = rememberCoroutineScope()
    val p = store.profile()
    val saved = store.titles.any { it.id == t.id }
    var fit by remember(t.id) { mutableStateOf<Fit?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.ai_failed)
    val key = store.settings.value.tmdbKey
    LaunchedEffect(t.id) {
        if (key.isNotBlank() && t.tmdbId != null && (t.genres.isEmpty() || (t.series && t.seasons == 0))) runCatching {
            val full = Catalog.details(key, t, ar); if (saved) store.update(full)
        }
    }
    fun moveTo(s: Shelf) { val n = t.copy(shelf = s, added = LocalDate.now()); store.upsert(n); if (s == Shelf.WATCHED && n.rating == 0) onEdit(n) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, null) }; Text(tr("Title", "العمل"), fontWeight = FontWeight.SemiBold) }
        Row {
            Poster(t, 110, 160); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text((t.year?.toString() ?: "") + " · " + (if (t.series) tr("Series", "مسلسل") else tr("Film", "فيلم")), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (t.genres.isNotEmpty()) Text(t.genres.joinToString(), fontSize = 13.sp)
                t.score?.let { Text("TMDb ${"%.1f".format(it)}/10", fontSize = 13.sp) }
                if (t.inLibrary) Text("💾 " + tr("In your library", "في مكتبتك"), fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) { ScoreBadge(store.score(t, p), 40); Spacer(Modifier.width(6.dp)); Text(if (t.fit != null) tr("Model fit", "تطابق النموذج") else stringResource(R.string.fit_rule), fontSize = 11.sp) }
            }
        }
        if (t.synopsis.isNotBlank()) Text(t.synopsis)
        if (t.series && t.seasons > 0) {
            Text((if (ar) "المواسم: شاهدت ${t.seasonsWatched} من ${t.seasons}" else "Seasons: watched ${t.seasonsWatched} of ${t.seasons}"), fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = t.seasonsWatched > 0, onClick = { store.upsert(t.copy(seasonsWatched = t.seasonsWatched - 1)) }) { Text("−") }
                OutlinedButton(enabled = t.seasonsWatched < t.seasons, onClick = { store.upsert(t.copy(seasonsWatched = t.seasonsWatched + 1)) }) { Text("+") }
            }
        }
        if (ai != null && !t.watched) {
            Button(enabled = !busy, onClick = {
                busy = true; error = null
                scope.launch {
                    try {
                        val f = ai.fit(t, p, Locale.getDefault().language); fit = f
                        store.upsert(t.copy(fit = f.score, lensFit = f.lenses))
                    } catch (e: Exception) { error = failed + "\n" + (e.message ?: "") }
                    busy = false
                }
            }) { Icon(Icons.Filled.AutoAwesome, null); Spacer(Modifier.width(6.dp)); Text(if (busy) stringResource(R.string.thinking) else tr("Measure the fit (5 lenses)", "قِس مدى القابلية (العدسات الخمس)")) }
            error?.let { Text(it, color = Red) }
        }
        val lensFit = fit?.lenses?.takeIf { it.isNotEmpty() } ?: t.lensFit
        if (lensFit.isNotEmpty()) Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fit?.let { SourceLine(it.onDevice) }
                Lens.entries.forEach { l -> lensFit[l]?.let { v -> AffinityBar(lensName(l), v / 50.0 - 1) } }
                fit?.reasons?.forEach { Text("• $it", fontSize = 13.sp) }
                fit?.risk?.takeIf { it.isNotBlank() }?.let { Text("${stringResource(R.string.risk)} $it", fontSize = 13.sp, color = Red) }
            }
        }
        Text(tr("Move to", "انقل إلى"), fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf(Shelf.QUEUE to tr("To watch", "قائمة المشاهدة"), Shelf.WATCHLIST to "Watchlist", Shelf.WATCHED to tr("Watched", "شاهدته"), Shelf.ARCHIVE to tr("Archive", "الأرشيف"))
                .forEach { (s, l) -> FilterChip(saved && t.shelf == s, { moveTo(s) }, label = { Text(l) }) }
        }
        if (saved) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onEdit(t) }) { Text(tr("Edit", "تعديل")) }
            TextButton(onClick = { store.remove(t); onBack() }) { Text(stringResource(R.string.delete), color = Red) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TitleDialog(start: Title, store: Store, onDone: () -> Unit) {
    val existing = store.titles.any { it.id == start.id }
    val watched = start.shelf == Shelf.WATCHED
    var name by remember { mutableStateOf(start.name) }
    var year by remember { mutableStateOf(start.year?.toString() ?: "") }
    var series by remember { mutableStateOf(start.series) }
    var rating by remember { mutableStateOf(start.rating) }
    val lenses = remember { mutableStateMapOf<Lens, Int>().apply { putAll(start.lenses) } }
    val genres = remember { mutableStateListOf<String>().apply { addAll(start.genres) } }
    var synopsis by remember { mutableStateOf(start.synopsis) }
    var note by remember { mutableStateOf(start.note) }
    AlertDialog(onDismissRequest = onDone,
        title = { Text(stringResource(if (watched) R.string.add_watched else R.string.add_watchlist)) },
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
                if (watched) {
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
                if (!watched) OutlinedTextField(synopsis, { synopsis = it }, label = { Text(stringResource(R.string.synopsis)) }, minLines = 3)
                else OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.note)) }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (!watched || rating > 0), onClick = {
                store.upsert(start.copy(name = name.trim(), year = year.toIntOrNull(), series = series, rating = rating,
                    lenses = lenses.toMap(), genres = genres.toList(), synopsis = synopsis.trim(), note = note.trim()))
                onDone()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) } })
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
private fun MoreScreen(store: Store, ai: CinemaAi?) {
    var page by remember { mutableStateOf("") }
    BackHandler(enabled = page.isNotEmpty()) { page = "" }
    when (page) {
        "taste" -> TasteScreen(store, ai)
        "settings" -> SettingsScreen(store)
        "about" -> AboutScreen(store, ai)
        else -> Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("More", "المزيد"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            listOf(Triple("taste", Icons.Filled.AutoGraph, tr("My taste", "ذائقتي")),
                Triple("settings", Icons.Filled.Settings, tr("Settings: TMDb and Jellyfin library", "الإعدادات: TMDb ومكتبة Jellyfin")),
                Triple("about", Icons.Filled.Info, tr("About and data", "عن التطبيق والبيانات"))).forEach { (k, icon, label) ->
                Card(Modifier.fillMaxWidth().clickable { page = k }, shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(14.dp)); Text(label, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(store: Store) {
    var s by remember { mutableStateOf(store.settings.value) }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    val ar = isAr()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Settings", "الإعدادات"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("TMDb", fontWeight = FontWeight.SemiBold)
        Text(tr("A free API key from themoviedb.org (Settings → API) adds search, posters and what's new. It stays on this phone.",
            "مفتاح مجاني من themoviedb.org (الإعدادات ← API) يضيف البحث والملصقات والجديد، ويبقى على هذا الجوال."), fontSize = 13.sp)
        OutlinedTextField(s.tmdbKey, { s = s.copy(tmdbKey = it.trim()) }, label = { Text("TMDb API key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(tr("My library (Jellyfin, optional)", "مكتبتي (Jellyfin، اختياري)"), fontWeight = FontWeight.SemiBold)
        OutlinedTextField(s.jellyfinUrl, { s = s.copy(jellyfinUrl = it.trim()) }, label = { Text(tr("Server address (http://…:8096)", "عنوان الخادم (http://…:8096)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(s.jellyfinKey, { s = s.copy(jellyfinKey = it.trim()) }, label = { Text("Jellyfin API key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { store.setSettings(s); status = if (ar) "حُفظ" else "Saved" }) { Text(tr("Save", "حفظ")) }
            if (s.jellyfinUrl.isNotBlank() && s.jellyfinKey.isNotBlank()) OutlinedButton(onClick = {
                store.setSettings(s)
                scope.launch {
                    runCatching { Catalog.jellyfinTmdbIds(s.jellyfinUrl, s.jellyfinKey) }.onSuccess { ids ->
                        store.titles.toList().forEach { t -> val inLib = t.tmdbId != null && t.tmdbId in ids; if (inLib != t.inLibrary) store.update(t.copy(inLibrary = inLib)) }
                        status = (if (ar) "مكتبتك فيها " else "Your library has ") + ids.size + (if (ar) " عملًا" else " titles")
                    }.onFailure { status = it.message }
                }
            }) { Text(tr("Sync library 💾", "زامن المكتبة 💾")) }
        }
        status?.let { Text(it) }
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
            portrait?.let { Card(shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(16.dp)) { SourceLine(it.onDevice); Spacer(Modifier.height(6.dp)); Text(it.text) } } }
        }
        Text(stringResource(R.string.genre_affinity), fontWeight = FontWeight.SemiBold)
        p.genre.entries.sortedByDescending { it.value }.forEach { AffinityBar(it.key, it.value) }
        if (p.lens.isNotEmpty()) {
            Text(stringResource(R.string.lens_affinity), fontWeight = FontWeight.SemiBold)
            p.lens.entries.sortedByDescending { it.value }.forEach { AffinityBar(lensName(it.key), it.value) }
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
            Card(shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(16.dp)) { Text(stringResource(R.string.ai_status), fontWeight = FontWeight.SemiBold); Text(status ?: "…") } }
        }
        OutlinedButton(onClick = { save.launch("cinema-taste-${LocalDate.now()}.json") }) { Text(stringResource(R.string.export)) }
        OutlinedButton(onClick = { load.launch(arrayOf("application/json")) }) { Text(stringResource(R.string.import_data)) }
        TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.clear_all), color = Red) }
        Text("Copyright (c) 2026 IbnKabed · ${BuildConfig.VERSION_NAME} · " + tr("Film data from TMDb when you add your key.", "بيانات الأفلام من TMDb عند إضافة مفتاحك."),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, text = { Text(stringResource(R.string.clear_confirm)) },
        confirmButton = { TextButton(onClick = { store.clear(); confirm = false }) { Text(stringResource(R.string.delete), color = Red) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } })
}
