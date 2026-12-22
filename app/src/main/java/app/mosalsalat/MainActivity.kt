package app.mosalsalat

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import android.app.PictureInPictureParams
import androidx.annotation.RequiresApi
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.util.Log
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.CompositionLocalProvider
import app.mosalsalat.data.Settings
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.lifecycleScope
import app.mosalsalat.ui.AppRoot
import app.mosalsalat.ui.tv.TvRoot
import app.mosalsalat.ui.tv.isTelevision
import app.mosalsalat.widget.ContinueWidget
import kotlinx.coroutines.launch
import app.mosalsalat.ui.theme.MosalsalatTheme

class MainActivity : AppCompatActivity() {

    private var openSeriesId by mutableStateOf<String?>(null)
    private var openPerson by mutableStateOf<String?>(null)
    private var openMyList by mutableStateOf(false)
    private var openPlay by mutableStateOf<Pair<String, String>?>(null)
    /** App icon shortcuts: Search, or the episode to continue. */
    private var openSearch by mutableStateOf(false)
    /** Words typed or said in the TV's own search (opened in the app's search). */
    private var searchQuery by mutableStateOf<String?>(null)
    private var openContinue by mutableStateOf(false)
    private var inPip by mutableStateOf(false)
    private var pipAllowed = false

    /** Where the video is on screen: the picture-in-picture window grows out of it smoothly. */
    private var pipSource: android.graphics.Rect? = null

    fun setPipSource(rect: android.graphics.Rect) {
        if (rect == pipSource) return
        pipSource = rect
        if (pipAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { setPictureInPictureParams(pipParams(autoEnter = true)) }
        }
    }

    /** The player screen allows picture-in-picture while it is open. */
    fun setPipAllowed(allowed: Boolean) {
        pipAllowed = allowed
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setPictureInPictureParams(pipParams(autoEnter = allowed))
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipParams(autoEnter: Boolean): PictureInPictureParams {
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        pipSource?.let { b.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(true)
        return b.build()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android 12+ enters automatically (setAutoEnterEnabled); older versions need this.
        if (pipAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            runCatching { enterPictureInPictureMode(pipParams(autoEnter = false)) }
        }
    }

    /**
     * Last-resort guard for a Compose focus bug on some TVs: moving with the remote onto a
     * list card that was just removed throws "Pin should not be called on an already
     * disposed item" (crash report from 1.0.56). The cards guard against it themselves
     * (SafePinning); this keeps the app open if it comes from anywhere else. Only that
     * error is caught.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        try {
            super.dispatchKeyEvent(event)
        } catch (e: IllegalStateException) {
            if (e.message?.contains("already disposed item") != true) throw e
            Log.w("MainActivity", "ignored a focus move onto a removed item", e)
            true
        }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as MosalsalatApp).container

        // The app speaks Arabic by default; English can be chosen in Settings.
        if (!container.settings.localeInitialized) {
            container.settings.localeInitialized = true
            if (AppCompatDelegate.getApplicationLocales().isEmpty) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar"))
            }
        }

        enableEdgeToEdge()
        if (savedInstanceState == null) readIntent(intent)

        val television = isTelevision(this)
        setContent {
            val chosen by container.settings.theme.collectAsStateWithLifecycle()
            // The TV always uses a dark look; the light theme is for phones.
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val theme = when {
                television && (chosen == Settings.THEME_PAPER || chosen == Settings.THEME_AUTO) -> Settings.THEME_VELVET
                chosen == Settings.THEME_AUTO -> if (systemDark) Settings.THEME_VELVET else Settings.THEME_PAPER
                else -> chosen
            }
            LaunchedEffect(theme) {
                val light = app.mosalsalat.ui.theme.isLightTheme(theme)
                enableEdgeToEdge(
                    statusBarStyle = if (light) SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    else SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                    navigationBarStyle = if (light) SystemBarStyle.light(0xE6F7F4EF.toInt(), 0x801B1B1B.toInt())
                    else SystemBarStyle.dark(0x801B1B1B.toInt()),
                )
            }
            // Text size from Settings, on top of the system's font size.
            val textScale by container.settings.textScale.collectAsStateWithLifecycle()
            val density = LocalDensity.current
            // The next start opens in this theme's colour (Android 12+; before that always Velvet's).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LaunchedEffect(theme, chosen) {
                splashScreen.setSplashScreenTheme(
                    when (if (television) theme else chosen) {
                        Settings.THEME_MAJLIS -> R.style.Start_Majlis
                        Settings.THEME_PAPER -> R.style.Start_Paper
                        Settings.THEME_BLACK -> R.style.Start_Black
                        Settings.THEME_DYNAMIC -> R.style.Start_Dynamic
                        Settings.THEME_AUTO -> R.style.Start_Auto
                        else -> R.style.Start_Velvet
                    },
                )
            }
            MosalsalatTheme(theme) {
                // What shows behind the app for a moment (turning the phone, resizing) matches too.
                val page = androidx.compose.material3.MaterialTheme.colorScheme.background
                LaunchedEffect(page) { window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(page.toArgb())) }
                CompositionLocalProvider(
                    LocalContainer provides container,
                    LocalPipMode provides inPip,
                    LocalDensity provides Density(density.density, density.fontScale * textScale),
                ) {
                    if (television) {
                        TvRoot(openPlay, openSeriesId, if (openSearch) searchQuery.orEmpty() else null, openPerson) {
                            openPlay = null
                            openSeriesId = null
                            openPerson = null
                            openSearch = false
                            searchQuery = null
                        }
                    } else {
                        AppRoot(openSeriesId, openMyList, openPlay, openSearch, openContinue) {
                            openSeriesId = null
                            openMyList = false
                            openPlay = null
                            openSearch = false
                            openContinue = false
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        intent ?: return
        openSeriesId = intent.getStringExtra(EXTRA_SERIES_ID)
        openPerson = intent.getStringExtra(EXTRA_PERSON)
        openMyList = intent.getBooleanExtra(EXTRA_OPEN_MY_LIST, false)
        val playSeries = intent.getStringExtra(EXTRA_PLAY_SERIES)
        val playVideo = intent.getStringExtra(EXTRA_PLAY_VIDEO)
        // "Play" on a notification: the button doesn't put the notification away by itself.
        intent.getStringExtra(EXTRA_NOTIFICATION)?.let {
            androidx.core.app.NotificationManagerCompat.from(this).cancel(it, app.mosalsalat.data.Notifications.NOTIFICATION_ID)
        }
        openPlay = if (playSeries != null && playVideo != null) playSeries to playVideo else null
        when (intent.action) {
            Intent.ACTION_SEARCH -> {
                searchQuery = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
                openSearch = true
            }
            Intent.ACTION_VIEW -> app.mosalsalat.util.ShareLinks.seriesId(intent.data)?.let { openSeriesId = it }
            ACTION_SEARCH -> openSearch = true
            ACTION_MY_LIST -> openMyList = true
            ACTION_CONTINUE -> openContinue = true
        }
    }

    private var lastSyncAttempt = 0L

    override fun onStart() {
        super.onStart()
        val container = (application as MosalsalatApp).container
        if (isTelevision(this)) {
            container.syncServer.start()
        } else if (container.syncClient.pairedTvName != null &&
            System.currentTimeMillis() - lastSyncAttempt > 60_000
        ) {
            // Phone: pick up what was watched on the TV.
            lastSyncAttempt = System.currentTimeMillis()
            container.scope.launch { container.syncClient.sync() }
        }
    }

    override fun onStop() {
        super.onStop()
        val container = (application as MosalsalatApp).container
        // (The TV keeps answering in the background while the app stays in memory.)
        if (!isTelevision(this) && container.syncClient.pairedTvName != null) {
            // Phone: hand what was just watched to the TV.
            container.scope.launch { container.syncClient.sync() }
        }
        container.userData.flush()
        // Refresh the home-screen widget with the latest progress.
        lifecycleScope.launch { runCatching { ContinueWidget().updateAll(this@MainActivity) } }
    }

    companion object {
        const val ACTION_SEARCH = "app.mosalsalat.action.SEARCH"
        const val ACTION_MY_LIST = "app.mosalsalat.action.MY_LIST"
        const val ACTION_CONTINUE = "app.mosalsalat.action.CONTINUE"
        const val EXTRA_SERIES_ID = "series_id"
        /** An actor's or director's page (TV; used by the big-text test). */
        const val EXTRA_PERSON = "person"
        const val EXTRA_OPEN_MY_LIST = "open_my_list"
        const val EXTRA_PLAY_SERIES = "play_series"
        const val EXTRA_PLAY_VIDEO = "play_video"
        /** Tag of the notification whose "Play" button opened this. */
        const val EXTRA_NOTIFICATION = "notification"
    }
}

/** True while the app is shown as a picture-in-picture window. */
val LocalPipMode = staticCompositionLocalOf { false }
