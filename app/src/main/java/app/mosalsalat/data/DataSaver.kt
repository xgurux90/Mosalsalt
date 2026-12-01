package app.mosalsalat.data

import coil.intercept.Interceptor
import coil.request.ImageResult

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

    fun active(mode: String, metered: Boolean): Boolean = when (mode) {
        ALWAYS -> true
        OFF -> false
        else -> metered
    }
}

/** Coil: asks for the small version of a picture while data saver is on. */
class DataSaverInterceptor(private val isOn: () -> Boolean) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String
        if (url == null || !isOn()) return chain.proceed(chain.request)
        val small = DataSaver.smaller(url)
        if (small == url) return chain.proceed(chain.request)
        return chain.proceed(chain.request.newBuilder().data(small).build())
    }
}
