package dev.musiccli.ytm

import dev.musiccli.library.PlaylistStore
import dev.musiccli.library.Recommender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

/**
 * One entry point for catalog reads and edits, routed by session like `ytm::session::Session`:
 * cookies go through InnerTube as the account, OAuth through the YouTube Data API.
 */
class Catalog(
    val tube: InnerTube,
    private val data: DataApi,
    private val store: AccountStore,
    private val playlists: PlaylistStore,
    private val recommender: Recommender,
) {

    val session get() = store.session.value

    fun page(target: BrowseTarget, continuation: String? = null): YtmPage {
        when (target) {
            BrowseTarget.Mine -> return minePage()
            is BrowseTarget.LocalList -> return localPage(target.id)
            BrowseTarget.Home -> if (continuation == null) return homePage()
            else -> {}
        }
        val viaData = session is Session.OAuth &&
            (target is BrowseTarget.Library || target is BrowseTarget.Likes || target is BrowseTarget.DataPlaylist)
        return if (viaData) data.page(target, continuation) else tube.page(target, continuation)
    }

    /** Recommendations from what was played, on top of the catalog's own home. */
    private fun homePage(): YtmPage = runBlocking(Dispatchers.IO) {
        val recs = async { runCatching { recommender.shelves() }.getOrDefault(emptyList()) }
        val base = async { runCatching { tube.page(BrowseTarget.Home) } }
        val shelves = recs.await()
        val page = base.await().getOrElse { e -> if (shelves.isEmpty()) throw e else YtmPage() }
        page.shelves.addAll(0, shelves)
        page
    }

    private fun minePage(): YtmPage {
        val lists = playlists.all.value
        val items = lists.map { pl ->
            YtmItem.Collection(pl.name,
                listOfNotNull("${pl.tracks.size} ${plural(pl.tracks.size)}", pl.source?.let { "из $it" }).joinToString(" · "),
                pl.tracks.firstOrNull()?.thumbnail, BrowseTarget.LocalList(pl.id), editable = true)
        }
        return YtmPage(title = "Мои плейлисты", shelves = if (items.isEmpty()) mutableListOf() else mutableListOf(YtmShelf("На телефоне", items, null)))
    }

    private fun localPage(id: String): YtmPage {
        val pl = playlists.get(id) ?: throw YtmException("Плейлист удалён")
        val shelves = mutableListOf<YtmShelf>()
        if (pl.tracks.isNotEmpty()) shelves += YtmShelf("Треки",
            pl.tracks.map { YtmItem.Track(it, null, Occurrence.Local(it.videoId)) }, null)
        return YtmPage(title = pl.name, shelves = shelves)
    }

    fun mutate(action: Mutation) {
        // The phone's own playlists need no account.
        val local = when (action) {
            is Mutation.Add -> action.playlist as? BrowseTarget.LocalList
            is Mutation.Remove -> action.playlist as? BrowseTarget.LocalList
            else -> null
        }
        if (local != null) {
            when (action) {
                is Mutation.Add -> if (!playlists.add(local.id, action.track ?: throw YtmException("Нет данных трека")))
                    throw YtmException("Этот трек уже в плейлисте")
                is Mutation.Remove -> playlists.remove(local.id, action.videoId)
                else -> {}
            }
            return
        }
        remoteMutate(action)
    }

    private fun remoteMutate(action: Mutation) = when (session) {
        is Session.OAuth -> data.mutate(action)
        is Session.Cookies -> tube.mutate(action)
        Session.Guest -> throw YtmException("Войди в аккаунт YouTube Music в настройках")
    }

    private fun plural(n: Int) = when {
        n % 10 == 1 && n % 100 != 11 -> "трек"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "трека"
        else -> "треков"
    }

    /** The account's own playlists, for "Добавить в плейлист". */
    fun editablePlaylists(): List<YtmItem.Collection> {
        val out = mutableListOf<YtmItem.Collection>()
        var token: String? = null
        repeat(5) {
            val page = page(BrowseTarget.Library, token)
            page.shelves.flatMap { it.items }.filterIsInstance<YtmItem.Collection>()
                .filter { it.editable && out.none { o -> o.target == it.target } }.forEach(out::add)
            token = page.shelves.firstNotNullOfOrNull { it.continuation } ?: return out
        }
        return out
    }
}
