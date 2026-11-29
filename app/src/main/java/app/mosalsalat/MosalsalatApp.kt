package app.mosalsalat

import android.app.Application
import androidx.compose.runtime.staticCompositionLocalOf
import app.mosalsalat.data.CatalogRefreshWorker
import app.mosalsalat.data.CatalogRepository
import app.mosalsalat.data.Notifications
import app.mosalsalat.data.ProfileStore
import app.mosalsalat.data.Settings
import app.mosalsalat.data.UserDataRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class MosalsalatApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannel(this)
        CatalogRefreshWorker.schedule(this)
        container.catalog.start()
    }
}

/** Manual dependency container — the app is small enough not to need a DI framework. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = Settings(app)
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()
    val catalog = CatalogRepository(app, settings, http, scope)
    val userData = UserDataRepository(app, scope)
    val profiles = ProfileStore(app, userData)
}

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
