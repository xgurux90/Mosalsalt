package app.mosalsalat

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import app.mosalsalat.ui.AppRoot
import app.mosalsalat.ui.theme.MosalsalatTheme

class MainActivity : AppCompatActivity() {

    private var openSeriesId by mutableStateOf<String?>(null)
    private var openMyList by mutableStateOf(false)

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

        setContent {
            MosalsalatTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    AppRoot(openSeriesId, openMyList) {
                        openSeriesId = null
                        openMyList = false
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
        openMyList = intent.getBooleanExtra(EXTRA_OPEN_MY_LIST, false)
    }

    override fun onStop() {
        super.onStop()
        (application as MosalsalatApp).container.userData.flush()
    }

    companion object {
        const val EXTRA_SERIES_ID = "series_id"
        const val EXTRA_OPEN_MY_LIST = "open_my_list"
    }
}
