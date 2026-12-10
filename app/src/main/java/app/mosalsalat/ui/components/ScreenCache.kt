package app.mosalsalat.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import app.mosalsalat.core.CatalogIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Results of catalog-wide work (Home rows, similar series, ...) kept across page changes.
 * A page that is left loses everything it remembered, so without this going Back to Home
 * went through all 8,000+ series again, on the main thread, before the first frame.
 *
 * Keys start with a name for the call site; the rest are what the result depends on
 * (never a long list of series: its hash would walk every episode). A new catalog
 * empties the cache.
 */
object ScreenCache {
    private const val MAX = 96
    private val map = object : LinkedHashMap<List<Any?>, Any?>(MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<Any?>, Any?>) = size > MAX
    }
    private var listKey: Any? = null

    /** A catalog index stands for its series list: loading more episodes doesn't redo the work. */
    private fun normalise(keys: List<Any?>): List<Any?> = keys.map { if (it is CatalogIndex) ListKey(it.listKey) else it }

    private data class ListKey(val key: Any)

    private fun checkIndex(keys: List<Any?>) {
        val key = (keys.firstOrNull { it is ListKey } as ListKey?)?.key ?: return
        if (key != listKey) { map.clear(); listKey = key }
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> get(rawKeys: List<Any?>, compute: () -> T): T {
        val keys = normalise(rawKeys)
        synchronized(this) {
            checkIndex(keys)
            if (map.containsKey(keys)) return map[keys] as T
        }
        val value = compute()
        synchronized(this) {
            map[keys] = value
        }
        return value
    }

    /** The result for exactly [rawKeys], if it was worked out already. */
    @Suppress("UNCHECKED_CAST")
    fun <T> peek(rawKeys: List<Any?>): T? = synchronized(this) {
        val keys = normalise(rawKeys)
        checkIndex(keys)
        map[keys] as T?
    }

    fun clear() = synchronized(this) { map.clear(); listKey = null }
}

/** Like `remember(keys) { compute() }`, but kept when the page is left and opened again. */
@Composable
fun <T> rememberCached(vararg keys: Any?, compute: () -> T): T {
    val list = keys.toList()
    return remember(*keys) { ScreenCache.get(list, compute) }
}

/**
 * Worked out away from the main thread: until it's ready the page shows [initial] (unless it
 * was worked out before), so opening a page never waits for it.
 */
@Composable
fun <T> rememberCachedAsync(initial: T, vararg keys: Any?, compute: () -> T): State<T> {
    val list = keys.toList()
    val start = remember(*keys) { ScreenCache.peek<T>(list) ?: initial }
    return produceState(start, *keys) {
        value = withContext(Dispatchers.Default) { ScreenCache.get(list, compute) }
    }
}
