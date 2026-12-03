package dev.musiccli

import android.app.Application
import android.content.Context
import dev.musiccli.lyrics.LyricsRepository
import dev.musiccli.playback.PlayerHub
import dev.musiccli.radio.RadioCatalog
import dev.musiccli.ytm.AccountStore
import dev.musiccli.ytm.Catalog
import dev.musiccli.ytm.DataApi
import dev.musiccli.ytm.InnerTube
import dev.musiccli.ytm.OAuthClient
import dev.musiccli.ytm.Session
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class App : Application() {
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    }
    val accounts by lazy { AccountStore(getSharedPreferences("account", MODE_PRIVATE)) }
    val oauth by lazy { OAuthClient(http) }
    val innerTube by lazy { InnerTube(http) { (accounts.session.value as? Session.Cookies)?.jar } }
    val dataApi by lazy { DataApi(http, oauth, accounts) }
    val history by lazy { dev.musiccli.library.History(java.io.File(filesDir, "history.json")) }
    val playlists by lazy { dev.musiccli.library.PlaylistStore(java.io.File(filesDir, "playlists.json")) }
    val recommender by lazy { dev.musiccli.library.Recommender(innerTube, history) }
    val importer by lazy { dev.musiccli.library.Importer(this, http) }
    val catalog by lazy { Catalog(innerTube, dataApi, accounts, playlists, recommender) }
    val radio by lazy { RadioCatalog(http) }
    val lyrics by lazy { LyricsRepository(http, cacheDir) }
    val settings by lazy { Settings(getSharedPreferences("settings", MODE_PRIVATE)) }
    val player by lazy { PlayerHub(this) }
    val youtubeWeb by lazy { dev.musiccli.ytm.YouTubeWeb(this, http) }
    val sabr by lazy { dev.musiccli.ytm.SabrStream(http, youtubeWeb) }
    val sabrCache by lazy { dev.musiccli.playback.SabrCache(java.io.File(cacheDir, "sabr"), sabr) }
    val covers by lazy { CoverStore(this) }
    val downloads by lazy { Downloader(this, http, innerTube, sabr) }
    val updater by lazy { dev.musiccli.update.Updater(this, http, getSharedPreferences("update", MODE_PRIVATE)) }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: App
            private set

        fun get(context: Context) = context.applicationContext as App
    }
}
