package dev.musiccli.ytm

import android.net.Uri
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Port of `core::ytm::innertube` (guest mode) plus the stream resolver from `core::stream::youtube`. */
/**
 * [cookies] gives the signed-in browser session, if any: catalog calls are then made
 * as that account (library, likes, personal wave, playlist edits).
 */
class InnerTube(baseClient: OkHttpClient, private val cookies: () -> CookieJar? = { null }) {

    private val client = baseClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private val playerClient = baseClient.newBuilder()
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    /** Loads a catalog page, or the next part of one when [continuation] is given. */
    fun page(target: BrowseTarget, continuation: String? = null): YtmPage {
        if (target is BrowseTarget.Video) {
            // Resolving also warms the stream cache and gives the real title for the link.
            val details = runCatching { resolve(target.id).details }.getOrNull()
            return YtmPage(
                title = "Прямая ссылка",
                shelves = mutableListOf(YtmShelf("Видео", listOf(track(target.id,
                    details?.title ?: "YouTube · ${target.id}", details?.author ?: "YouTube Music",
                    details?.durationMs, details?.thumbnail)), null)),
            )
        }
        if (continuation?.startsWith(YT_TOKEN) == true) {
            return YtmPage(shelves = mutableListOf(youtubeSearch(null, continuation.removePrefix(YT_TOKEN))))
        }
        if (target is BrowseTarget.Search && continuation == null) return search(target.query)
        val (endpoint, payload) = when (target) {
            BrowseTarget.Home -> "browse" to JSONObject().put("browseId", "FEmusic_home")
            BrowseTarget.Explore -> "browse" to JSONObject().put("browseId", "FEmusic_explore")
            is BrowseTarget.Browse -> "browse" to JSONObject().put("browseId", target.id).apply { target.params?.let { put("params", it) } }
            is BrowseTarget.Playlist -> "browse" to JSONObject().put("browseId", "VL${target.id}")
            is BrowseTarget.Search -> "search" to JSONObject().put("query", target.query)
            is BrowseTarget.Watch -> "next" to JSONObject()
                .put("videoId", target.videoId)
                .put("isAudioOnly", true)
                .put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
                .apply {
                    target.playlistId?.let { put("playlistId", it) }
                    target.params?.let { put("params", it) }
                }
            BrowseTarget.Library -> "browse" to JSONObject().put("browseId", "FEmusic_liked_playlists")
            BrowseTarget.Likes -> "browse" to JSONObject().put("browseId", "VLLM")
            BrowseTarget.Wave -> "next" to JSONObject()
                .put("playlistId", "RDTMAK5uy_kset8DisdE7LSD4TNjEVvrKRTmG7a56sY")
                .put("isAudioOnly", true).put("enablePersistentPlaylistPanel", true)
                .put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
            is BrowseTarget.DataPlaylist -> throw YtmException.denied()
            is BrowseTarget.Video -> error("handled above")
        }
        if (target.needsAccount && cookies() == null) throw YtmException.denied()
        val root = call(endpoint, if (continuation != null) JSONObject() else payload, continuation)
        val page = YtmParser.page(endpoint, root)
        when (target) {
            BrowseTarget.Library -> page.title = "Плейлисты YouTube Music"
            BrowseTarget.Likes -> page.title = "Понравившаяся музыка YouTube Music"
            else -> {}
        }
        return page
    }

    /** The signed-in account's display name. */
    fun account(): String {
        if (cookies() == null) throw YtmException.denied()
        val root = call("account/account_menu", JSONObject(), null)
        fun find(node: Any?): String? = when (node) {
            is JSONObject -> node.optJSONObject("activeAccountHeaderRenderer")?.let { h ->
                YtmParser.text(h.opt("accountName"))
            } ?: node.keys().asSequence().firstNotNullOfOrNull { find(node.opt(it)) }
            is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { find(node.opt(it)) }
            else -> null
        }
        return find(root) ?: throw YtmException("Cookies не дают доступа к аккаунту. Войди заново")
    }

    /** Port of `MusicApi::mutate`: likes and playlist edits as the signed-in account. */
    fun mutate(action: Mutation) {
        if (cookies() == null) throw YtmException.denied()
        val (endpoint, payload) = when (action) {
            is Mutation.Create -> "playlist/create" to JSONObject().put("title", action.title).put("description", "").put("privacyStatus", "PRIVATE")
            is Mutation.Add -> {
                val pl = action.playlist as? BrowseTarget.Playlist ?: throw YtmException.denied()
                "browse/edit_playlist" to JSONObject().put("playlistId", pl.id).put("actions", JSONArray().put(JSONObject()
                    .put("action", "ACTION_ADD_VIDEO").put("addedVideoId", action.videoId).put("dedupeOption", "DEDUPE_OPTION_SKIP")))
            }
            is Mutation.Remove -> {
                val pl = action.playlist as? BrowseTarget.Playlist ?: throw YtmException.denied()
                val occurrence = action.occurrence as? Occurrence.Music ?: throw YtmException.denied()
                "browse/edit_playlist" to JSONObject().put("playlistId", pl.id).put("actions", JSONArray().put(JSONObject()
                    .put("action", "ACTION_REMOVE_VIDEO").put("removedVideoId", action.videoId).put("setVideoId", occurrence.key)))
            }
            is Mutation.Rate -> (if (action.liked) "like/like" else "like/removelike") to
                JSONObject().put("target", JSONObject().put("videoId", action.videoId))
        }
        val response = call(endpoint, payload, null)
        if (response.has("error") || response.opt("status") == "STATUS_FAILED") throw YtmException("YouTube Music отклонил изменение")
        val ok = (endpoint == "playlist/create" && response.opt("playlistId") is String) ||
            response.opt("status") == "STATUS_SUCCEEDED" ||
            (endpoint.startsWith("like/") && (response.has("actions") || response.has("responseContext")))
        if (!ok) throw YtmException("YouTube Music не подтвердил изменение. Обнови раздел и проверь")
    }

    /**
     * YouTube Music search, topped up with plain YouTube results when it finds no tracks:
     * where YouTube Music is not offered, guests only get channels, playlists and podcasts.
     */
    private fun search(query: String): YtmPage {
        val music = runCatching { YtmParser.page("search", call("search", JSONObject().put("query", query), null)) }
        val page = music.getOrNull()
        if (page != null && page.shelves.any { s -> s.items.any { it is YtmItem.Track } }) return page
        val videos = runCatching { youtubeSearch(query, null) }.getOrNull()
        if (videos == null || videos.items.isEmpty()) return page ?: throw music.exceptionOrNull()!!
        return (page ?: YtmPage(title = "Результаты поиска")).apply { shelves.add(0, videos) }
    }

    /** Videos from www.youtube.com search; the shelf's continuation is marked to come back here. */
    private fun youtubeSearch(query: String?, token: String?): YtmShelf {
        val payload = if (token != null) JSONObject().put("continuation", token)
        else JSONObject().put("query", query).put("params", "EgIQAQ%3D%3D")
        val root = youtube("search", payload)
        val items = mutableListOf<YtmItem>()
        var next: String? = null
        fun scan(node: Any?) {
            when (node) {
                is JSONArray -> for (i in 0 until node.length()) scan(node.opt(i))
                is JSONObject -> {
                    node.optJSONObject("videoRenderer")?.let { v -> videoItem(v)?.let(items::add); return }
                    (node.ptr("/continuationItemRenderer/continuationEndpoint/continuationCommand/token") as? String)?.let { next = it; return }
                    for (key in node.keys()) scan(node.opt(key))
                }
            }
        }
        scan(root.opt("contents"))
        scan(root.opt("onResponseReceivedCommands"))
        return YtmShelf("YouTube", items.distinctBy { (it as YtmItem.Track).track.videoId }, next?.let { YT_TOKEN + it })
    }

    private fun videoItem(v: JSONObject): YtmItem? {
        val id = (v.opt("videoId") as? String)?.takeIf(::validVideoId) ?: return null
        val title = YtmParser.text(v.opt("title")) ?: return null
        val author = YtmParser.text(v.ptr("/longBylineText/runs/0/text") ?: v.ptr("/ownerText/runs/0/text"))
            ?.removeSuffix(" - Topic") ?: "YouTube"
        // No length means a live stream: skip it, it has no direct audio file.
        val duration = YtmParser.text(v.opt("lengthText"))?.let(YtmParser::durationMs) ?: return null
        return track(id, title, author, duration, "https://i.ytimg.com/vi/$id/hqdefault.jpg", null)
    }

    /**
     * The YouTube mix (`RD<videoId>`) around [videoId]: the "Моя волна" source where the
     * YouTube Music radio stays empty for guests. Asking again from the last track extends it.
     */
    fun youtubeMix(videoId: String, playlistId: String): List<YtmItem.Track> {
        val root = youtube("next", JSONObject().put("videoId", videoId).put("playlistId", playlistId))
        val contents = root.ptr("/contents/twoColumnWatchNextResults/playlist/playlist/contents") as? JSONArray ?: return emptyList()
        return YtmParser.cards(contents).filterIsInstance<YtmItem.Track>()
            .map { it.copy(track = it.track.copy(artist = it.track.artist.removeSuffix(" - Topic"))) }
    }

    private fun youtube(endpoint: String, payload: JSONObject): JSONObject {
        payload.put("context", JSONObject().put("client", JSONObject()
            .put("clientName", "WEB").put("clientVersion", YT_WEB_VERSION).put("hl", "en")
            .apply { visitorData?.let { put("visitorData", it) } }))
        val request = Request.Builder().url("https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", YT_WEB_VERSION)
            .post(payload.toString().toRequestBody(JSON))
            .build()
        try {
            client.newCall(request).execute().use { return JSONObject(it.body?.string().orEmpty()) }
        } catch (e: IOException) {
            throw YtmException("Нет связи с YouTube")
        } catch (e: org.json.JSONException) {
            throw YtmException.schema()
        }
    }

    @Volatile private var visitorData: String? = null

    /**
     * A guest visitor id. Without one the ANDROID_VR player answers "Sign in to confirm
     * you're not a bot" from many networks; yt-dlp sends it for the same reason.
     */
    internal fun visitor(): String? {
        visitorData?.let { return it }
        return runCatching { call("browse", JSONObject().put("browseId", "FEmusic_home"), null) }.getOrNull()
            .let { visitorData }
    }

    private fun call(endpoint: String, payload: JSONObject, continuation: String?): JSONObject {
        payload.put("context", JSONObject().put("client", JSONObject()
            .put("clientName", "WEB_REMIX").put("clientVersion", WEB_VERSION).put("hl", "en")
            .apply { visitorData?.let { put("visitorData", it) } }))
        val url = Uri.parse("$ORIGIN/youtubei/v1/$endpoint").buildUpon()
            .appendQueryParameter("prettyPrint", "false")
            .apply { continuation?.let { appendQueryParameter("continuation", it).appendQueryParameter("ctoken", it) } }
            .build().toString()
        val request = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0")
            .header("Origin", ORIGIN)
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", WEB_VERSION)
            .apply { cookies()?.headers()?.forEach { (k, v) -> header(k, v) } }
            .post(payload.toString().toRequestBody(JSON))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401 || response.code == 403) throw YtmException.denied()
                if (!response.isSuccessful && body.isEmpty()) throw YtmException("Каталог YouTube Music: ошибка ${response.code}")
                val root = JSONObject(body)
                (root.ptr("/responseContext/visitorData") as? String)?.takeIf { it.isNotBlank() }?.let { visitorData = it }
                return root
            }
        } catch (e: IOException) {
            throw YtmException("Нет связи с YouTube Music")
        } catch (e: org.json.JSONException) {
            throw YtmException.schema()
        }
    }

    data class Details(val title: String?, val author: String?, val durationMs: Long?, val thumbnail: String?)

    data class DirectAudio(
        val url: String,
        val mime: String,
        val durationMs: Long,
        val expiresAtMs: Long,
        val details: Details? = null,
    )

    private val cache = object : LinkedHashMap<String, DirectAudio>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DirectAudio>?) = size > 256
    }

    fun invalidate(videoId: String) = synchronized(cache) { cache.remove(videoId) }

    /** Direct audio URL via the ANDROID_VR player client: no signature cipher, so no yt-dlp is needed. */
    fun resolve(videoId: String, preferM4a: Boolean = false): DirectAudio {
        val now = System.currentTimeMillis()
        if (!preferM4a) synchronized(cache) { cache[videoId]?.takeIf { it.expiresAtMs - URL_MARGIN_MS > now }?.let { return it } }
        val visitor = visitor()
        val payload = JSONObject()
            .put("videoId", videoId)
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", "ANDROID_VR").put("clientVersion", PLAYER_VERSION)
                .put("deviceMake", "Oculus").put("deviceModel", "Quest 3").put("androidSdkVersion", 32)
                .put("osName", "Android").put("osVersion", "12L").put("hl", "en")
                .apply { visitor?.let { put("visitorData", it) } }))
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", PLAYER_USER_AGENT)
            .header("X-YouTube-Client-Name", "28")
            .header("X-YouTube-Client-Version", PLAYER_VERSION)
            .apply { visitor?.let { header("X-Goog-Visitor-Id", it) } }
            .post(payload.toString().toRequestBody(JSON))
            .build()
        val root = try {
            playerClient.newCall(request).execute().use { JSONObject(it.body?.string().orEmpty()) }
        } catch (e: Exception) {
            throw IOException("Не удалось получить поток YouTube: ${e.message}", e)
        }
        val audio = directAudio(root, preferM4a)?.copy(details = Details(
            title = root.ptr("/videoDetails/title") as? String,
            author = (root.ptr("/videoDetails/author") as? String)?.removeSuffix(" - Topic"),
            durationMs = (root.ptr("/videoDetails/lengthSeconds") as? String)?.toLongOrNull()?.times(1000),
            thumbnail = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
        )) ?: throw IOException(
            (root.ptr("/playabilityStatus/reason") as? String)?.let { "YouTube: $it" } ?: "YouTube не отдал аудиопоток"
        )
        if (!preferM4a) synchronized(cache) { cache[videoId] = audio }
        return audio
    }

    companion object {
        const val ORIGIN = "https://music.youtube.com"
        private const val WEB_VERSION = "1.20261125.01.00"
        private const val PLAYER_VERSION = "1.65.10"
        private const val YT_WEB_VERSION = "2.20261201.00.00"
        private const val YT_TOKEN = "yt:"
        const val PLAYER_USER_AGENT =
            "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private val JSON = "application/json".toMediaType()
        private const val DEFAULT_TTL_MS = 15 * 60 * 1000L
        private const val URL_MARGIN_MS = 60 * 1000L

        /** Best playable audio-only format: highest bitrate, Opus/WebM preferred on ties. */
        fun directAudio(root: JSONObject, preferM4a: Boolean = false): DirectAudio? {
            if (root.ptr("/playabilityStatus/status") != "OK") return null
            val formats = root.ptr("/streamingData/adaptiveFormats") as? JSONArray ?: return null
            fun positive(v: Any?): Long? = when (v) {
                is Number -> v.toLong()
                is String -> v.toLongOrNull()
                else -> null
            }?.takeIf { it > 0 }
            var best: Triple<Long, Boolean, DirectAudio>? = null
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType")
                val webm = when {
                    mime.startsWith("audio/webm;") && mime.contains("opus") -> true
                    mime.startsWith("audio/mp4;") && mime.contains("mp4a") -> false
                    else -> continue
                }
                val url = f.optString("url").takeIf { it.startsWith("https://") } ?: continue
                positive(f.opt("contentLength")) ?: continue
                val duration = positive(f.opt("approxDurationMs")) ?: continue
                val bitrate = positive(f.opt("bitrate")) ?: continue
                val expire = Regex("[?&]expire=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()?.times(1000)
                    ?: (System.currentTimeMillis() + DEFAULT_TTL_MS)
                val candidate = Triple(bitrate, webm, DirectAudio(url, if (webm) "audio/webm" else "audio/mp4", duration, expire))
                val b = best
                val better = when {
                    b == null -> true
                    preferM4a && webm != b.second -> !webm
                    else -> bitrate > b.first || (bitrate == b.first && webm && !b.second)
                }
                if (better) best = candidate
            }
            return best?.third
        }
    }
}
