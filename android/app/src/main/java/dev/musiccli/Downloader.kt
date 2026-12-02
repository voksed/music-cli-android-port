package dev.musiccli

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dev.musiccli.ytm.InnerTube
import dev.musiccli.ytm.YtTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * Saves a YouTube track to Music/music-cli (the `D` key of the terminal player). Takes the
 * AAC/M4A stream, which the media library indexes as music, in 1 MiB ranges like playback.
 */
class Downloader(private val context: Context, http: OkHttpClient, private val tube: InnerTube) {
    private val client = http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** videoId → progress 0..1, while downloading. */
    private val _active = MutableStateFlow<Map<String, Float>>(emptyMap())
    val active: StateFlow<Map<String, Float>> = _active
    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages

    fun consumeMessage() { _messages.value = null }

    fun download(track: YtTrack) {
        if (track.videoId in _active.value) return
        _active.value = _active.value + (track.videoId to 0f)
        _messages.value = "Скачиваю «${track.title}»…"
        scope.launch {
            val result = runCatching { save(track) }
            result.exceptionOrNull()?.let { android.util.Log.w("Downloader", "download ${track.videoId} failed", it) }
            _active.value = _active.value - track.videoId
            _messages.value = result.fold(
                { "Скачано: Music/music-cli/$it" },
                { "Не удалось скачать «${track.title}»: ${it.message}" },
            )
        }
    }

    private fun save(track: YtTrack): String {
        val audio = tube.resolve(track.videoId, preferM4a = true)
        val name = sanitize(listOf(track.artist, track.title).filter { it.isNotBlank() && it != "YouTube Music" }.joinToString(" - ")) +
            if (audio.mime == "audio/mp4") ".m4a" else ".webm"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, audio.mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/music-cli")
                put(MediaStore.Audio.Media.TITLE, track.title)
                put(MediaStore.Audio.Media.ARTIST, track.artist)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("Нет доступа к папке Music")
            try {
                resolver.openOutputStream(uri)!!.use { fetch(audio.url, it, track.videoId) }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "music-cli").apply { mkdirs() }
            val file = File(dir, name)
            try {
                file.outputStream().use { fetch(audio.url, it, track.videoId) }
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            MediaScannerConnection.scanFile(context, arrayOf(file.path), null, null)
        }
        return name
    }

    private fun fetch(url: String, out: OutputStream, videoId: String) {
        var position = 0L
        var total = Long.MAX_VALUE
        val buffer = ByteArray(64 * 1024)
        while (position < total) {
            val end = minOf(position + CHUNK, total) - 1
            val request = Request.Builder().url(url)
                .header("User-Agent", InnerTube.PLAYER_USER_AGENT)
                .header("Range", "bytes=$position-$end")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 403 && position >= dev.musiccli.playback.PoTokenLimit.BYTES) throw dev.musiccli.playback.PoTokenLimit()
                if (response.code != 206 && response.code != 200) throw IOException("сервер ответил ${response.code}")
                response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()?.let { total = it }
                val body = response.body ?: throw IOException("пустой ответ")
                val input = body.byteStream()
                var read = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    read += n
                }
                if (read == 0L) throw IOException("поток оборвался")
                position += read
                if (response.code == 200) total = position
            }
            if (total != Long.MAX_VALUE) _active.value = _active.value + (videoId to (position.toFloat() / total))
        }
    }

    private fun sanitize(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(120).ifEmpty { "track" }

    companion object {
        private const val CHUNK = 1L shl 20
    }
}
