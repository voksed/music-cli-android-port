package dev.musiccli

import android.content.SharedPreferences
import dev.musiccli.local.SortMode
import dev.musiccli.radio.RadioStation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Visualizer modes, as `E` cycles them in the terminal player. */
enum class VisualizerMode(val label: String) { RING("Вокруг обложки"), BARS("Столбики"), OFF("Выкл") }

/** Cover modes, as `V` cycles them in the terminal player. */
enum class CoverMode(val label: String) { DISC("Диск"), SPIN3D("3D ось"), STATIC("Статика") }

/** How the cover is drawn, as `G` cycles ASCII → Pixel → HD in the terminal player. */
enum class CoverStyle(val label: String) { HD("HD"), ASCII("ASCII"), PIXEL("Pixel") }

class Settings(private val prefs: SharedPreferences) {
    private val _visualizer = MutableStateFlow(enumOr(prefs.getString("visualizer", null), VisualizerMode.RING))
    val visualizer: StateFlow<VisualizerMode> = _visualizer
    private val _cover = MutableStateFlow(enumOr(prefs.getString("cover", null), CoverMode.DISC))
    val cover: StateFlow<CoverMode> = _cover
    private val _sort = MutableStateFlow(enumOr(prefs.getString("sort", null), SortMode.ARTIST))
    val sort: StateFlow<SortMode> = _sort
    private val _style = MutableStateFlow(enumOr(prefs.getString("style", null), CoverStyle.HD))
    val style: StateFlow<CoverStyle> = _style
    private val _hands = MutableStateFlow(prefs.getBoolean("zen_hands", true))
    val zenHands: StateFlow<Boolean> = _hands
    private val _bitPerfect = MutableStateFlow(prefs.getBoolean("bit_perfect", false))
    /** Android 14+: ask for a bit-perfect mixer on a USB DAC (the WASAPI Exclusive counterpart). */
    val bitPerfect: StateFlow<Boolean> = _bitPerfect
    private val _favorites = MutableStateFlow(loadFavorites())
    val favorites: StateFlow<List<RadioStation>> = _favorites

    fun setVisualizer(mode: VisualizerMode) { _visualizer.value = mode; prefs.edit().putString("visualizer", mode.name).apply() }
    fun setCover(mode: CoverMode) { _cover.value = mode; prefs.edit().putString("cover", mode.name).apply() }
    fun setStyle(style: CoverStyle) { _style.value = style; prefs.edit().putString("style", style.name).apply() }
    fun setZenHands(on: Boolean) { _hands.value = on; prefs.edit().putBoolean("zen_hands", on).apply() }
    fun setBitPerfect(on: Boolean) { _bitPerfect.value = on; prefs.edit().putBoolean("bit_perfect", on).apply() }
    fun setSort(mode: SortMode) { _sort.value = mode; prefs.edit().putString("sort", mode.name).apply() }

    fun isFavorite(station: RadioStation) = _favorites.value.any { it.url == station.url }

    fun toggleFavorite(station: RadioStation) {
        val list = _favorites.value.toMutableList()
        if (!list.removeAll { it.url == station.url }) list += station
        _favorites.value = list
        prefs.edit().putString("radio_favorites", JSONArray(list.map {
            JSONObject().put("uuid", it.uuid).put("name", it.name).put("url", it.url).put("country", it.country)
                .put("codec", it.codec).put("bitrate", it.bitrate).put("tags", it.tags)
        }).toString()).apply()
    }

    private fun loadFavorites(): List<RadioStation> = runCatching {
        val arr = JSONArray(prefs.getString("radio_favorites", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RadioStation(o.optString("uuid"), o.getString("name"), o.getString("url"), o.optString("country"),
                o.optString("codec"), o.optInt("bitrate"), o.optString("tags"))
        }
    }.getOrDefault(emptyList())

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        name?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback
}
