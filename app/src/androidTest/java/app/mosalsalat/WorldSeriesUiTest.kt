package app.mosalsalat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mosalsalat.core.Season
import app.mosalsalat.core.Series
import app.mosalsalat.data.UserData
import app.mosalsalat.ui.components.SeriesFeedback
import app.mosalsalat.ui.detail.RelatedSeries
import app.mosalsalat.ui.detail.alsoKnownAs
import app.mosalsalat.ui.detail.completenessLine
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.ui.statusLabel
import app.mosalsalat.ui.theme.MosalsalatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What a series' page says about a foreign series: dubbed, its other names, a rerun, where it starts. */
@RunWith(AndroidJUnit4::class)
class WorldSeriesUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val series = Series(
        id = "sTest000002", title = "شراب التوت البري", year = 2022, countries = listOf("TR"), genres = listOf("romance"),
        status = Series.STATUS_ONGOING, audio = Series.AUDIO_DUBBED, aka = listOf("Kızılcık Şerbeti"), rerun = true,
        seasons = listOf(Season(n = 3, count = 40, first = 12), Season(n = 4, count = 30)),
    )

    private fun str(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    @Test fun thePageSaysWhatItIs() {
        val app = rule.activity.applicationContext as MosalsalatApp
        rule.setContent {
            CompositionLocalProvider(LocalContainer provides app.container) {
                MosalsalatTheme {
                    Column {
                        Text(seriesMeta(series))
                        Text(statusLabel(series))
                        Text(alsoKnownAs(series))
                        Text(completenessLine(series).orEmpty())
                        SeriesFeedback(series, UserData(), onToggleReminder = {})
                    }
                }
            }
        }
        for (text in listOf(
            str(R.string.audio_dubbed), "Kızılcık Şerbeti", str(R.string.rerun_note),
            str(R.string.first_seasons_missing, 3), str(R.string.season_starts_at_episode, 3, 12),
        )) rule.onNode(hasText(text, substring = true)).assertIsDisplayed()
        rule.onNode(hasText(str(R.string.status_rerun))).assertIsDisplayed()
    }

    @Test fun otherPartsAreOneTapAway() {
        val app = rule.activity.applicationContext as MosalsalatApp
        var opened: String? = null
        rule.setContent {
            CompositionLocalProvider(LocalContainer provides app.container) {
                MosalsalatTheme { RelatedSeries(listOf(series), onOpen = { opened = it.id }) }
            }
        }
        rule.onNode(hasText(str(R.string.row_related))).assertIsDisplayed()
        rule.onNode(hasText(series.title, substring = true)).performClick()
        rule.runOnIdle { assertEquals(series.id, opened) }
    }

    @Test fun textTabsChangeTheChoice() {
        val chosen = androidx.compose.runtime.mutableStateOf(0)
        rule.setContent {
            MosalsalatTheme { app.mosalsalat.ui.components.TextTabs(listOf("A1", "B2", "C3"), chosen.value) { chosen.value = it } }
        }
        rule.onNode(hasText("B2")).performClick()
        rule.runOnIdle { assertEquals(1, chosen.value) }
        rule.onNode(hasText("B2") and androidx.compose.ui.test.isSelected()).assertIsDisplayed()
    }
}
