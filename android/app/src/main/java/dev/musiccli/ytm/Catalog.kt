package dev.musiccli.ytm

/**
 * One entry point for catalog reads and edits, routed by session like `ytm::session::Session`:
 * cookies go through InnerTube as the account, OAuth through the YouTube Data API.
 */
class Catalog(val tube: InnerTube, private val data: DataApi, private val store: AccountStore) {

    val session get() = store.session.value

    fun page(target: BrowseTarget, continuation: String? = null): YtmPage {
        val viaData = session is Session.OAuth &&
            (target is BrowseTarget.Library || target is BrowseTarget.Likes || target is BrowseTarget.DataPlaylist)
        return if (viaData) data.page(target, continuation) else tube.page(target, continuation)
    }

    fun mutate(action: Mutation) = when (session) {
        is Session.OAuth -> data.mutate(action)
        is Session.Cookies -> tube.mutate(action)
        Session.Guest -> throw YtmException("Войди в аккаунт YouTube Music в настройках")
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
