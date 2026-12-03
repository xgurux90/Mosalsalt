package app.mosalsalat.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.PersonInfo
import app.mosalsalat.ui.countryLabel
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What is known about [name] (biography, birth, ...); null until loaded, or when nothing is known. */
@Composable
fun rememberPersonInfo(name: String): PersonInfo? {
    val container = LocalContainer.current
    val info by produceState<PersonInfo?>(null, name) {
        value = runCatching { container.catalog.personInfo(name) }.getOrNull()?.takeIf { !it.isEmpty }
    }
    return info
}

/** "Born 17 May 1940 • age 86 • Egypt", or "17 May 1940 – 27 March 2005 • aged 58 • Egypt". */
@Composable
fun personFacts(info: PersonInfo): String? {
    @Suppress("DEPRECATION")
    val locale = LocalContext.current.resources.configuration.locale ?: Locale.getDefault()
    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    val born = info.born?.let { formatDate(it, locale) }
    val died = info.died?.let { formatDate(it, locale) }
    val age = info.age(today)
    val parts = buildList {
        when {
            died != null -> {
                add(stringResource(R.string.person_lifespan, born ?: "?", died))
                age?.let { add(stringResource(R.string.person_died_age, it)) }
            }
            born != null -> {
                add(stringResource(R.string.person_born, born))
                age?.let { add(stringResource(R.string.person_age, it)) }
            }
        }
        info.country?.let { add(countryLabel(it)) }
    }
    return parts.joinToString(" • ").ifBlank { null }
}

/** "1940-05-17" -> "17 May 1940" in the app's language; a year alone stays as it is. */
private fun formatDate(date: String, locale: Locale): String {
    if (date.length != 10) return date
    return runCatching {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date) ?: return date
        DateFormat.getDateInstance(DateFormat.LONG, locale).format(parsed)
    }.getOrDefault(date)
}
