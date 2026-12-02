package dev.musiccli.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import dev.musiccli.App
import dev.musiccli.CoverMode
import dev.musiccli.CoverStyle
import dev.musiccli.VisualizerMode
import dev.musiccli.lyrics.LyricsState
import dev.musiccli.lyrics.activeIndex
import dev.musiccli.playback.NowPlaying
import dev.musiccli.playback.PlaybackEvents
import dev.musiccli.playback.Spectrum
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private enum class PlayerView { COVER, LYRICS, QUEUE, ZEN }

@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val hub = App.instance.player
    val now by hub.now.collectAsState()
    val playing by hub.playing.collectAsState()
    val progress by hub.progress.collectAsState()
    val icy by PlaybackEvents.icyTitle.collectAsState()
    val n = now ?: return
    Column(Modifier.fillMaxWidth().background(Surface).clickable(onClick = onOpen)) {
        if (!n.isRadio && progress.durationMs > 0) {
            LinearProgressIndicator(
                progress = { (progress.positionMs.toFloat() / progress.durationMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp), color = Accent, trackColor = SurfaceHigh, drawStopIndicator = {},
            )
        }
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(n.artwork, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (n.isRadio) icy ?: n.title else n.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(if (n.isRadio && icy != null) n.title else n.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted,
                    style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = hub::toggle) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Пауза / пуск") }
            IconButton(onClick = hub::next) { Icon(Icons.Default.SkipNext, "Следующий") }
        }
    }
}

@Composable
fun PlayerScreen(onClose: () -> Unit) {
    val app = App.instance
    val hub = app.player
    val now by hub.now.collectAsState()
    val playing by hub.playing.collectAsState()
    val buffering by hub.buffering.collectAsState()
    val icy by PlaybackEvents.icyTitle.collectAsState()
    val error by PlaybackEvents.error.collectAsState()
    var view by rememberSaveable { mutableStateOf(PlayerView.COVER) }
    val n = now ?: run {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    // Drawn above the Scaffold, so it sets its own content colour for text and icons.
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF13201C), Background, Background)))
            .statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, "Свернуть") }
            Text(
                when { n.isRadio -> "Интернет-радио"; n.isYtm -> "YouTube Music"; else -> "Локальная музыка" },
                color = Muted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
            )
            VisualMenu()
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (view) {
                PlayerView.COVER -> CoverWithVisualizer(n, playing)
                PlayerView.LYRICS -> LyricsView()
                PlayerView.QUEUE -> QueueView()
                PlayerView.ZEN -> ZenView(n, playing)
            }
        }

        Text(if (n.isRadio) icy ?: n.title else n.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (n.isRadio && icy != null) n.title else listOf(n.artist, n.album).filter { it.isNotBlank() }.joinToString(" · "),
            color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(8.dp))

        if (n.isRadio) {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (playing) Color(0xFFFF5370) else Muted))
                Spacer(Modifier.width(8.dp))
                Text("В ЭФИРЕ", color = Muted, style = MaterialTheme.typography.labelMedium)
            }
        } else SeekBar()

        Controls(playing, buffering, n.isRadio)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            ToggleIcon(Icons.Default.Lyrics, "Текст", view == PlayerView.LYRICS, enabled = !n.isRadio) {
                view = if (view == PlayerView.LYRICS) PlayerView.COVER else PlayerView.LYRICS
            }
            ToggleIcon(Icons.Default.SelfImprovement, "Zen", view == PlayerView.ZEN) {
                view = if (view == PlayerView.ZEN) PlayerView.COVER else PlayerView.ZEN
            }
            if (n.isYtm) {
                val id = n.mediaId.removePrefix("ytm:")
                TrackMenu(dev.musiccli.ytm.YtTrack(id, n.title, n.artist, n.durationMs.takeIf { it > 0 }, n.artwork))
            }
            ToggleIcon(Icons.AutoMirrored.Filled.QueueMusic, "Очередь", view == PlayerView.QUEUE) {
                view = if (view == PlayerView.QUEUE) PlayerView.COVER else PlayerView.QUEUE
            }
        }
    }
    }
}

@Composable
private fun ToggleIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val tint by animateColorAsState(if (active) Accent else MaterialTheme.colorScheme.onBackground, label = "tint")
    IconButton(onClick = onClick, enabled = enabled) { Icon(icon, label, tint = if (enabled) tint else Muted.copy(alpha = 0.4f)) }
}

@Composable
private fun VisualMenu() {
    val settings = App.instance.settings
    val vis by settings.visualizer.collectAsState()
    val cover by settings.cover.collectAsState()
    val style by settings.style.collectAsState()
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.GraphicEq, "Вид") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text("Визуализатор", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            VisualizerMode.entries.forEach { m ->
                DropdownMenuItem(text = { Text((if (m == vis) "● " else "   ") + m.label) }, onClick = { settings.setVisualizer(m) })
            }
            Text("Обложка", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            CoverMode.entries.forEach { m ->
                DropdownMenuItem(text = { Text((if (m == cover) "● " else "   ") + m.label) }, onClick = { settings.setCover(m) })
            }
            Text("Стиль", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            CoverStyle.entries.forEach { m ->
                DropdownMenuItem(text = { Text((if (m == style) "● " else "   ") + m.label) }, onClick = { settings.setStyle(m) })
            }
        }
    }
}

@Composable
private fun SeekBar() {
    val hub = App.instance.player
    val progress by hub.progress.collectAsState()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = progress.durationMs.coerceAtLeast(1)
    val value = dragging ?: (progress.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    Slider(
        value = value,
        onValueChange = { dragging = it },
        onValueChangeFinished = { dragging?.let { hub.seekTo((it * duration).toLong()) }; dragging = null },
        colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = SurfaceHigh),
    )
    Row(Modifier.fillMaxWidth()) {
        Text(formatTime(((dragging ?: value) * duration).toLong()), color = Muted, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.weight(1f))
        Text(formatTime(progress.durationMs), color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Controls(playing: Boolean, buffering: Boolean, live: Boolean) {
    val hub = App.instance.player
    val shuffle by hub.shuffle.collectAsState()
    val repeat by hub.repeat.collectAsState()
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        ToggleIcon(Icons.Default.Shuffle, "Перемешать", shuffle, enabled = !live, onClick = hub::toggleShuffle)
        IconButton(onClick = hub::previous, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipPrevious, "Предыдущий", Modifier.size(36.dp)) }
        FilledIconButton(onClick = hub::toggle, modifier = Modifier.size(72.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Accent, contentColor = Color(0xFF00382A))) {
            if (buffering) CircularProgressIndicator(Modifier.size(28.dp), color = Color(0xFF00382A), strokeWidth = 3.dp)
            else Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Пауза / пуск", Modifier.size(40.dp))
        }
        IconButton(onClick = hub::next, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, "Следующий", Modifier.size(36.dp)) }
        ToggleIcon(if (repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Повтор",
            repeat != Player.REPEAT_MODE_OFF, onClick = hub::cycleRepeat)
    }
}

@Composable
private fun spinAngle(key: Any, playing: Boolean, mode: CoverMode): Float {
    // The disc turns at 33⅓ rpm, the 3D card slower; both hold their angle when paused.
    var angle by remember(key) { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, mode) {
        if (!playing || mode == CoverMode.STATIC) return@LaunchedEffect
        val speed = if (mode == CoverMode.DISC) 200f else 60f
        var last = 0L
        while (true) withFrameNanos { t ->
            if (last != 0L) angle = (angle + (t - last) / 1e9f * speed) % 360f
            last = t
        }
    }
    return if (mode == CoverMode.STATIC) 0f else angle
}

@Composable
private fun CoverWithVisualizer(n: NowPlaying, playing: Boolean) {
    val settings = App.instance.settings
    val vis by settings.visualizer.collectAsState()
    val coverMode by settings.cover.collectAsState()
    val style by settings.style.collectAsState()
    val levels by Spectrum.levels.collectAsState()
    val angle = spinAngle(n.mediaId, playing, coverMode)

    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = true), contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        val ring = vis == VisualizerMode.RING
        val coverSide = if (ring) side * 0.68f else side * 0.88f
        if (vis == VisualizerMode.RING) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val r0 = coverSide.toPx() / 2 + 6.dp.toPx()
                val maxLen = size.minDimension / 2 - r0
                val count = Spectrum.BANDS * 2
                val stroke = (2 * PI * r0 / count * 0.55).toFloat()
                for (i in 0 until count) {
                    // Mirror the bands so lows meet at the top and highs at the bottom.
                    val band = if (i < Spectrum.BANDS) i else count - 1 - i
                    val level = levels[band]
                    val a = -PI / 2 + 2 * PI * i / count
                    val len = 3.dp.toPx() + level * maxLen
                    val start = Offset(c.x + (r0 * cos(a)).toFloat(), c.y + (r0 * sin(a)).toFloat())
                    val end = Offset(c.x + ((r0 + len) * cos(a)).toFloat(), c.y + ((r0 + len) * sin(a)).toFloat())
                    drawLine(lerp(Accent, Accent2, band.toFloat() / Spectrum.BANDS).copy(alpha = 0.35f + 0.65f * level),
                        start, end, strokeWidth = stroke, cap = StrokeCap.Round)
                }
            }
        }
        CoverArt(n.artwork, style, coverMode, angle, coverSide)
        if (vis == VisualizerMode.BARS) {
            Canvas(Modifier.fillMaxWidth().fillMaxHeight(0.22f).align(Alignment.BottomCenter)) {
                val w = size.width / Spectrum.BANDS
                for (i in 0 until Spectrum.BANDS) {
                    val h = (0.04f + levels[i] * 0.96f) * size.height
                    drawRect(
                        Brush.verticalGradient(listOf(Accent2, Accent), startY = size.height - h, endY = size.height),
                        topLeft = Offset(i * w + w * 0.15f, size.height - h),
                        size = androidx.compose.ui.geometry.Size(w * 0.7f, h),
                        alpha = 0.85f,
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsView() {
    val hub = App.instance.player
    val state by hub.lyrics.collectAsState()
    val progress by hub.progress.collectAsState()
    when (val s = state) {
        LyricsState.Loading -> CenterMessage("Ищу текст…", loading = true)
        LyricsState.Instrumental -> CenterMessage("♪ Инструментал ♪")
        LyricsState.Unavailable -> CenterMessage("Текст не найден")
        is LyricsState.Plain -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 24.dp)) {
            items(s.lines.size) { i -> Text(s.lines[i], fontSize = 18.sp, modifier = Modifier.padding(vertical = 4.dp)) }
            item { Text("Источник: ${s.source}", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 16.dp)) }
        }
        is LyricsState.Synced -> {
            val active = activeIndex(s.lines, progress.positionMs)
            val list = rememberLazyListState()
            LaunchedEffect(active) { active?.let { list.animateScrollToItem((it - 2).coerceAtLeast(0)) } }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 24.dp)) {
                items(s.lines.size) { i ->
                    val line = s.lines[i]
                    val isActive = i == active
                    val color by animateColorAsState(
                        when { isActive -> Accent; active != null && i < active -> Muted; else -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f) },
                        label = "lyric",
                    )
                    Text(
                        line.text.ifBlank { "♪" },
                        color = color,
                        fontSize = if (isActive) 24.sp else 19.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth().clickable { hub.seekTo(line.timeMs) }.padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueView() {
    val hub = App.instance.player
    val queue by hub.queue.collectAsState()
    val index by hub.index.collectAsState()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (index - 2).coerceAtLeast(0))
    if (queue.isEmpty()) { CenterMessage("Очередь пуста"); return }
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        items(queue.size) { i ->
            val m = queue[i].mediaMetadata
            TrackRow(m.title?.toString() ?: "", m.artist?.toString() ?: "", m.artworkUri, active = i == index) { hub.skipTo(i) }
        }
    }
}

/**
 * Zen: the cover alone in the middle, the two hands reaching for it from the sides (`H`),
 * and the current lyric line under it, as in `zen_view.rs`.
 */
@Composable
private fun ZenView(n: NowPlaying, playing: Boolean) {
    val app = App.instance
    val hands by app.settings.zenHands.collectAsState()
    val coverMode by app.settings.cover.collectAsState()
    val style by app.settings.style.collectAsState()
    val lyrics by app.player.lyrics.collectAsState()
    val progress by app.player.progress.collectAsState()
    val angle = spinAngle(n.mediaId, playing, coverMode)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val full = maxWidth
            val coverSide = if (hands) full * 0.5f else full * 0.8f
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hands) androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(dev.musiccli.R.drawable.hand_left), null,
                    Modifier.width((full - coverSide) / 2).aspectRatio(390f / 183f),
                )
                CoverArt(n.artwork, style, coverMode, angle, coverSide)
                if (hands) androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(dev.musiccli.R.drawable.hand_right), null,
                    Modifier.width((full - coverSide) / 2).aspectRatio(420f / 183f),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        val s = lyrics
        if (s is LyricsState.Synced) {
            val i = activeIndex(s.lines, progress.positionMs)
            Text(i?.let { s.lines[it].text.ifBlank { "♪" } } ?: "♪", color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, maxLines = 2)
            Text(s.lines.getOrNull((i ?: -1) + 1)?.text ?: "", color = Muted, fontSize = 17.sp, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}
