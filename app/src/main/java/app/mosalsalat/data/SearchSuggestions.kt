package app.mosalsalat.data

import android.app.SearchManager
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.BaseColumns
import app.mosalsalat.MosalsalatApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lets the TV's own search (and Google Assistant on Android TV) find series in the app:
 * typing or saying a title there lists matching series from Mosalsalat; choosing one
 * opens its page here. Only the system's search may read it (GLOBAL_SEARCH permission).
 */
class SearchSuggestions : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val cursor = MatrixCursor(COLUMNS)
        val query = (selectionArgs?.firstOrNull() ?: uri.lastPathSegment?.takeIf { it != SearchManager.SUGGEST_URI_PATH_QUERY })
            ?.trim().orEmpty()
        if (query.isEmpty()) return cursor
        val container = (context?.applicationContext as? MosalsalatApp)?.container ?: return cursor
        val index = runBlocking {
            withTimeoutOrNull(3_000) { container.catalog.state.first { it.index != null } }?.index
        } ?: return cursor
        val limit = uri.getQueryParameter(SearchManager.SUGGEST_PARAMETER_LIMIT)?.toIntOrNull() ?: 20
        index.search.search(query, limit = limit).series.take(limit).forEachIndexed { i, hit ->
            val s = hit.series
            cursor.addRow(arrayOf<Any?>(
                i,
                s.title,
                listOfNotNull(s.titleEn, s.year?.toString()).joinToString(" · ").ifEmpty { null },
                s.poster ?: s.backdrop ?: s.thumb,
                "video/mp4",
                0,
                s.year,
                s.id,
            ))
        }
        return cursor
    }

    override fun getType(uri: Uri): String = SearchManager.SUGGEST_MIME_TYPE
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    private companion object {
        val COLUMNS = arrayOf(
            BaseColumns._ID,
            SearchManager.SUGGEST_COLUMN_TEXT_1,
            SearchManager.SUGGEST_COLUMN_TEXT_2,
            SearchManager.SUGGEST_COLUMN_RESULT_CARD_IMAGE,
            SearchManager.SUGGEST_COLUMN_CONTENT_TYPE,
            SearchManager.SUGGEST_COLUMN_IS_LIVE,
            SearchManager.SUGGEST_COLUMN_PRODUCTION_YEAR,
            SearchManager.SUGGEST_COLUMN_INTENT_DATA_ID,
        )
    }
}
