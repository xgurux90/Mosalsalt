package app.mosalsalat.data

import coil3.intercept.Interceptor
import coil3.request.ImageResult

/**
 * Data saver (on mobile data by default): smaller pictures, and videos capped at 480p
 * (the phone's player is started with that limit). Picture addresses are rewritten to
 * the small sizes the image services already offer.
 */
object DataSaver {
    const val AUTO = "auto"
    const val ALWAYS = "always"
    const val OFF = "off"

    /** Max video height while saving data. */
    const val VIDEO_HEIGHT = 480

    private val tmdb = Regex("(image\\.tmdb\\.org/t/p/)(w\\d+|original)/")
    private val youtube = Regex("/(maxresdefault|sddefault|hqdefault)\\.jpg")
    private val commons = Regex("([?&]width=)\\d+")

    fun smaller(url: String): String = url
        .replace(tmdb, "$1w185/")
        .replace(youtube, "/mqdefault.jpg")
        .replace(commons, "$1240")

    private val tmdbWidths = listOf(92, 154, 185, 342, 500, 780, 1280)
    private val tmdbSize = Regex("image\\.tmdb\\.org/t/p/(w(\\d+)|original)/")

    /** The smallest TMDB picture at least [widthPx] wide (never bigger than the one asked for):
     *  a 64 dp list picture doesn't need a full poster. Other addresses are unchanged. */
    fun fitTo(url: String, widthPx: Int): String {
        if (widthPx <= 0) return url
        val m = tmdbSize.find(url) ?: return url
        val current = m.groupValues[2].toIntOrNull() ?: Int.MAX_VALUE
        val want = tmdbWidths.firstOrNull { it >= widthPx } ?: return url
        if (want >= current) return url
        return url.replaceRange(m.range, "image.tmdb.org/t/p/w$want/")
    }

    fun active(mode: String, metered: Boolean): Boolean = when (mode) {
        ALWAYS -> true
        OFF -> false
        else -> metered
    }
}

/** Coil: asks for a picture no bigger than where it is shown, and the small version while data saver is on. */
class DataSaverInterceptor(private val isOn: () -> Boolean) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed(chain.request)
        // Always: no bigger than the place it is shown in.
        val width = (chain.size.width as? coil3.size.Dimension.Pixels)?.px ?: 0
        val small = if (isOn()) DataSaver.smaller(url) else DataSaver.fitTo(url, width)
        if (small == url) return chain.proceed(chain.request)
        return chain.proceed(chain.request.newBuilder().data(small).build())
    }
}
