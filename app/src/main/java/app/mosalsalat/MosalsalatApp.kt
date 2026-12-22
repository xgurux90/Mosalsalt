package app.mosalsalat

import app.mosalsalat.ui.home.HomeWarmup
import app.mosalsalat.util.CrashLog
import app.mosalsalat.util.OldAndroidCertificates
import app.mosalsalat.data.SyncClient
import app.mosalsalat.data.SyncServer
import app.mosalsalat.data.Updater
import app.mosalsalat.data.KidsTime
import app.mosalsalat.ui.tv.isTelevision
import coil3.memory.MemoryCache
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import coil3.request.crossfade
import android.app.Application
import androidx.compose.runtime.staticCompositionLocalOf
import app.mosalsalat.data.CatalogRefreshWorker
import app.mosalsalat.data.CatalogRepository
import app.mosalsalat.data.Connectivity
import app.mosalsalat.data.DataSaver
import app.mosalsalat.data.DataSaverInterceptor
import app.mosalsalat.data.Notifications
import app.mosalsalat.data.ProfileStore
import app.mosalsalat.data.SeriesSpeed
import app.mosalsalat.data.Settings
import app.mosalsalat.data.UserDataRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class MosalsalatApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        warmFonts()
        CrashLog.install(this)
        CrashLog.watchFreezes(this)
        container = AppContainer(this)
        app.mosalsalat.ui.Labels.favouriteCountries = container.settings.homeCountries
        app.mosalsalat.ui.Labels.favouriteGenres = container.settings.favouriteGenres
        app.mosalsalat.ui.home.HomeSections.order = app.mosalsalat.ui.home.HomeSections.ordered(container.settings.homeOrder)
        app.mosalsalat.ui.home.HomeSections.hidden = container.settings.homeHidden
        container.catalog.start()
        // Not needed for the first screen: off the main thread, so start-up doesn't wait for it.
        container.scope.launch(Dispatchers.IO) {
            runCatching { Notifications.createChannel(this@MosalsalatApp) }
            runCatching { CatalogRefreshWorker.schedule(this@MosalsalatApp) }
            preconnect()
            checkSharePage()
        }
    }

    /** Whether shared links can go through the app's web page (left as it was when offline). */
    private fun checkSharePage() {
        if (!container.settings.sharePageCheckDue) return
        runCatching {
            container.http.newCall(Request.Builder().url(app.mosalsalat.util.ShareLinks.CHECK_URL).head().build())
                .execute().use { container.settings.sharePageReady = it.isSuccessful }
        }
    }

    /** Reads the app's fonts on a background thread while the app starts. The first screen needs
     *  them (the app name is in calligraphy), and Android keeps a loaded font, so the first frame
     *  finds them ready instead of reading them from the APK on the main thread. */
    private fun warmFonts() {
        Thread({
            for (id in FIRST_SCREEN_FONTS) {
                runCatching {
                    if (android.os.Build.VERSION.SDK_INT >= 26) resources.getFont(id)
                    else androidx.core.content.res.ResourcesCompat.getFont(this, id)
                }
            }
        }, "font-warmup").apply { priority = Thread.NORM_PRIORITY - 1 }.start()
    }

    /** Opens the connections to the artwork servers now (DNS + TLS, ~0.3–1 s on slow networks),
     *  so the first posters on Home don't wait for them. Tiny requests; nothing is downloaded. */
    private fun preconnect() {
        for (url in PRECONNECT) {
            runCatching {
                container.http.newCall(Request.Builder().url(url).head().build()).execute().close()
            }
        }
    }

    /** Low on memory: give back image memory (the TV's idle player is released by its screen). */
    @Suppress("DEPRECATION")   // the RUNNING_* levels still arrive before Android 14
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW && ::container.isInitialized) {
            runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
        }
    }

    /** One image loader for the app: a large disk cache so artwork doesn't reload, short fade-ins,
     *  and on TVs a lighter pixel format for posters (half the memory). */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val tv = isTelevision(this)
        // (Coil 3 keeps downloaded artwork without asking the servers' cache headers: YouTube
        // thumbnails say "cache briefly", but artwork rarely changes.)
        return ImageLoader.Builder(this)
            .crossfade(200)
            .memoryCache {
                val share = when { tv && container.settings.tvLight -> 0.12; tv -> 0.20; else -> 0.25 }
                MemoryCache.Builder().maxSizePercent(this, share).build()
            }
            .diskCache {
                DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(300L * 1024 * 1024).build()
            }
            .allowRgb565(tv)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = container.http))   // same connections and certificates as the catalog
                add(DataSaverInterceptor { container.dataSaverActive() })
            }
            .build()
    }
}

private val FIRST_SCREEN_FONTS = intArrayOf(
    R.font.ibm_plex_arabic_regular, R.font.ibm_plex_arabic_medium, R.font.aref_ruqaa_bold,
    R.font.ibm_plex_arabic_semibold, R.font.ibm_plex_arabic_bold,
)

private val PRECONNECT = listOf("https://i.ytimg.com/", "https://image.tmdb.org/")

/** Manual dependency container — the app is small enough not to need a DI framework. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = Settings(app)
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .apply { OldAndroidCertificates.apply(app, this) }
        .build()
    val catalog = CatalogRepository(app, settings, http, scope)
    val userData = UserDataRepository(app, scope)
    val profiles = ProfileStore(app, userData, catalog)

    init {
        // Older versions had one speed for everything: it stays on the series already started.
        if (settings.playbackSpeed != 1f) {
            val speed = SeriesSpeed(settings.playbackSpeed, System.currentTimeMillis())
            userData.update { d -> d.copy(speeds = d.lastWatched.keys.associateWith { speed } + d.speeds) }
            settings.playbackSpeed = 1f
        }
        // Episodes loaded at start: recently watched series (continue watching) and My List.
        catalog.wanted = {
            val d = userData.data.value
            d.lastWatched.entries.sortedByDescending { it.value.at }.take(40).map { it.key } + d.myList.keys
        }
        // A new series list: the phone's first Home rows are built before the screens get it
        // (off the main thread), so Home appears with them at once.
        if (!isTelevision(app)) {
            catalog.onNewList = { index -> HomeWarmup.warm(index, userData.data.value.disliked) }
        }
    }

    /** Phone <-> TV sync over the home network (the TV answers, the phone asks). */
    val syncServer by lazy { SyncServer(app, userData, scope) }
    val syncClient by lazy { SyncClient(app, userData) }

    /** Online or not, mobile data or not. */
    val connectivity by lazy { Connectivity(app) }

    /** Data saver: on by itself on mobile data unless set to always / off. */
    fun dataSaverActive(): Boolean =
        DataSaver.active(settings.dataSaver.value, connectivity.metered.value)

    /** Daily viewing limit for kids profiles. */
    val kidsTime by lazy { KidsTime(app) }

    /** New versions from GitHub Releases, installed from inside the app. */
    val updater by lazy { Updater(app, http) }
}

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
