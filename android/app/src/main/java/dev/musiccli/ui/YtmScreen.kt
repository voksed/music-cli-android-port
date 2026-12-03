package dev.musiccli.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.musiccli.App
import dev.musiccli.playback.QueueEntry
import dev.musiccli.ytm.BrowseTarget
import dev.musiccli.ytm.Session
import dev.musiccli.ytm.YtmItem
import dev.musiccli.ytm.YtmPage
import dev.musiccli.ytm.YtmShelf
import dev.musiccli.ytm.waveTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class YtmEntry(
    val target: BrowseTarget,
    val section: BrowseTarget,
    /** Opened from a playlist card the account may edit. */
    val editable: Boolean = false,
    val page: YtmPage? = null,
    val error: String? = null,
    val loadingMore: Int? = null,
)

class YtmViewModel : ViewModel() {
    private val catalog = App.instance.catalog
    val stack = MutableStateFlow(listOf(YtmEntry(BrowseTarget.Home, BrowseTarget.Home)))

    init { load() }

    private fun update(block: (YtmEntry) -> YtmEntry) {
        val s = stack.value
        stack.value = s.dropLast(1) + block(s.last())
    }

    fun load() {
        val target = stack.value.last().target
        update { it.copy(page = null, error = null) }
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { catalog.page(target) } }
            if (stack.value.last().target != target) return@launch
            update { e -> result.fold({ e.copy(page = it) }, { e.copy(error = it.message ?: "Ошибка загрузки") }) }
        }
    }

    fun navigate(target: BrowseTarget, editable: Boolean = false, section: BrowseTarget = stack.value.last().section) {
        stack.value = stack.value + YtmEntry(target, section, editable)
        load()
    }

    fun section(target: BrowseTarget) {
        stack.value = listOf(YtmEntry(target, target))
        load()
    }

    fun back(): Boolean {
        if (stack.value.size <= 1) return false
        stack.value = stack.value.dropLast(1)
        return true
    }

    fun search(input: String): String? {
        val target = BrowseTarget.fromInput(input).getOrElse { return it.message }
        navigate(target)
        return null
    }

    /** Appends the next part of a shelf (search results, long playlists). */
    fun more(shelfIndex: Int) {
        val entry = stack.value.last()
        val page = entry.page ?: return
        val shelf = page.shelves.getOrNull(shelfIndex) ?: return
        val token = shelf.continuation ?: return
        if (entry.loadingMore != null) return
        update { it.copy(loadingMore = shelfIndex) }
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { catalog.page(entry.target, token) } }
            if (stack.value.last().target != entry.target) return@launch
            update { e ->
                val p = e.page ?: return@update e.copy(loadingMore = null)
                val shelves = p.shelves.toMutableList()
                val old = shelves[shelfIndex]
                shelves[shelfIndex] = result.fold(
                    { next ->
                        YtmShelf(old.title, old.items + next.shelves.flatMap { it.items },
                            next.shelves.firstNotNullOfOrNull { it.continuation }?.takeIf { it != token })
                    },
                    { YtmShelf(old.title, old.items, null) },
                )
                e.copy(page = p.copy(shelves = shelves), loadingMore = null)
            }
        }
    }
}

@Composable
fun YtmScreen() {
    val vm: YtmViewModel = viewModel()
    val app = App.instance
    val stack by vm.stack.collectAsState()
    val entry = stack.last()
    val now by app.player.now.collectAsState()
    val session by app.accounts.session.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    var inputError by rememberSaveable { mutableStateOf<String?>(null) }

    // Signing in or out changes what every page shows.
    var seenSession by remember { mutableStateOf(session) }
    LaunchedEffect(session) {
        if (session != seenSession) {
            seenSession = session
            vm.section(if (session.signedIn) BrowseTarget.Library else BrowseTarget.Home)
        }
    }

    BackHandler(enabled = stack.size > 1) { vm.back() }

    Column(Modifier.fillMaxSize()) {
        SearchField(input, { input = it; inputError = null }, "Поиск или ссылка YouTube", onSubmit = {
            inputError = vm.search(input)
        })
        inputError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 20.dp)) }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (stack.size > 1) IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
            val sections = buildList {
                add("Главная" to BrowseTarget.Home)
                add("Навигатор" to BrowseTarget.Explore)
                if (session.signedIn) {
                    add("Библиотека" to BrowseTarget.Library)
                    add("Лайки" to BrowseTarget.Likes)
                }
            }
            LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sections) { (label, target) ->
                    FilterChip(selected = entry.section == target && stack.size == 1, onClick = { vm.section(target) }, label = { Text(label) })
                }
            }
            FilledTonalButton(onClick = {
                if (session is Session.Cookies) app.player.startWave(BrowseTarget.Wave)
                else {
                    val seed = now?.takeIf { it.isYtm }?.mediaId?.removePrefix("ytm:")
                        ?: entry.page?.shelves?.flatMap { it.items }?.filterIsInstance<YtmItem.Track>()?.firstOrNull()?.track?.videoId
                    if (seed != null) app.player.startWave(waveTarget(seed, null))
                    else app.player.say("Найди и включи трек: «Моя волна» продолжит его похожими")
                }
            }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Icon(Icons.Default.Waves, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Волна")
            }
        }

        val page = entry.page
        when {
            entry.error != null -> CenterMessage(entry.error) { FilledTonalButton(onClick = { vm.load() }) { Text("Повторить") } }
            page == null -> CenterMessage("Загрузка каталога…", loading = true)
            else -> PageContent(entry, page, now?.mediaId, session, vm)
        }
    }
}

@Composable
private fun PageContent(entry: YtmEntry, page: YtmPage, nowId: String?, session: Session, vm: YtmViewModel) {
    val app = App.instance
    var creating by remember { mutableStateOf(false) }
    if (creating) CreatePlaylistDialog(onDismiss = { creating = false }, onCreated = { vm.load() })
    val allTracks = page.shelves.flatMap { it.items }.filterIsInstance<YtmItem.Track>()
    val coversVersion by app.covers.version.collectAsState()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (page.title.isNotBlank()) item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(page.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                // A collection page plays as a whole, like "Играть папку".
                if (allTracks.size > 1 && entry.target !is BrowseTarget.Search) {
                    IconButton(onClick = { app.player.play(allTracks.shuffled().map { QueueEntry.ytm(it.track) }) }) {
                        Icon(Icons.Default.Shuffle, "Перемешать")
                    }
                    IconButton(onClick = { app.player.play(allTracks.map { QueueEntry.ytm(it.track) }) }) {
                        Icon(Icons.Default.PlayArrow, "Играть всё")
                    }
                }
            }
        }
        if (entry.target == BrowseTarget.Library && session.writable) item {
            OutlinedButton(onClick = { creating = true }, modifier = Modifier.padding(horizontal = 16.dp)) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Новый плейлист")
            }
        }
        if (page.moods.isNotEmpty()) item {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(page.moods) { mood -> AssistChip(onClick = { vm.navigate(mood.target) }, label = { Text(mood.label) }) }
            }
        }
        page.shelves.forEachIndexed { shelfIndex, shelf ->
            val collections = shelf.items.count { it is YtmItem.Collection } > shelf.items.size / 2
            item(key = "h$shelfIndex") {
                Text(shelf.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp))
            }
            if (collections && entry.target != BrowseTarget.Library) {
                item(key = "r$shelfIndex") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(shelf.items.size) { i -> Card(shelf.items[i]) { onItem(shelf.items, i, vm) } }
                    }
                }
            } else {
                items(shelf.items.size, key = { "s$shelfIndex-$it" }) { i ->
                    when (val item = shelf.items[i]) {
                        is YtmItem.Track -> TrackRow(item.title, item.subtitle,
                            app.covers.find("ytm:" + item.track.videoId)?.also { coversVersion } ?: item.thumbnail,
                            item.track.durationMs?.let(::formatTime), active = nowId == "ytm:${item.track.videoId}",
                            extra = {
                                TrackMenu(item.track, item.radio,
                                    playlist = entry.target.takeIf { entry.editable },
                                    occurrence = item.occurrence, onRemoved = { vm.load() })
                            }) { app.player.playYtm(shelf.items, i) }
                        is YtmItem.Collection -> TrackRow(item.title, item.subtitle, item.thumbnail,
                            trailing = if (item.editable) "мой" else null) { vm.navigate(item.target, item.editable) }
                    }
                }
            }
            if (shelf.continuation != null) item(key = "m$shelfIndex") {
                LaunchedEffect(shelf.items.size) { if (!collections) vm.more(shelfIndex) }
                TextButton(onClick = { vm.more(shelfIndex) }, enabled = entry.loadingMore == null,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(if (entry.loadingMore == shelfIndex) "Загрузка…" else "Ещё")
                }
            }
        }
    }
}

private fun onItem(items: List<YtmItem>, index: Int, vm: YtmViewModel) {
    when (val item = items[index]) {
        is YtmItem.Track -> App.instance.player.playYtm(items, index)
        is YtmItem.Collection -> vm.navigate(item.target, item.editable)
    }
}

@Composable
private fun Card(item: YtmItem, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).clickable(onClick = onClick)) {
        Artwork(item.thumbnail, 140.dp)
        Spacer(Modifier.height(6.dp))
        Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text(item.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}
