package app.mosalsalat.ui.components

import app.mosalsalat.ui.zeroDigit
import app.mosalsalat.ui.currentLocale
import app.mosalsalat.ui.compactCount
import app.mosalsalat.ui.CountUnit
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.mosalsalat.R
import app.mosalsalat.core.Airs
import java.text.DateFormat
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** A Monday at 00:00 UTC, to turn the catalog's UTC weekday + time into local ones. */
private const val REFERENCE_MONDAY = 1_767_571_200L   // 2026-01-05

/**
 * "Mon, Thu · about 9:00 PM" in the phone's time zone and language,
 * or "Daily · about 9:00 PM".
 */
@Composable
fun airsLabel(airs: Airs): String {
    val locale = Locale.getDefault()
    val names = DateFormatSymbols.getInstance(locale).shortWeekdays
    val cal = Calendar.getInstance()
    val localDays = airs.days.map { d ->
        cal.timeInMillis = (REFERENCE_MONDAY + d * 86_400L + airs.h * 3_600L + airs.m * 60L) * 1000
        cal.get(Calendar.DAY_OF_WEEK)
    }.distinct()
    cal.timeInMillis = (REFERENCE_MONDAY + airs.h * 3_600L + airs.m * 60L) * 1000
    val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(cal.timeInMillis))
    // Saturday first (the week as it is usually written in the region).
    val order = listOf(Calendar.SATURDAY, Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY,
        Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)
    val days = if (airs.daily) stringResource(R.string.airs_daily)
    else order.filter { it in localDays }.joinToString("، ".takeIf { locale.language == "ar" } ?: ", ") { names[it] }
    return stringResource(R.string.airs_label, days, time)
}

/** 1,234,567 views → "1.2M" / "1.2 مليون" style short numbers. */
@Composable
fun shortCount(n: Long): String {
    val (text, unit) = compactCount(n, zeroDigit(currentLocale()))
    return when (unit) {
        CountUnit.ONE -> text
        CountUnit.THOUSAND -> stringResource(R.string.count_thousands, text)
        CountUnit.MILLION -> stringResource(R.string.count_millions, text)
        CountUnit.BILLION -> stringResource(R.string.count_billions, text)
    }
}
