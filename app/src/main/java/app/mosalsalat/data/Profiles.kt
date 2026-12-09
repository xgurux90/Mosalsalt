package app.mosalsalat.data

import android.content.Context
import androidx.core.content.edit
import app.mosalsalat.core.Series
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A viewer on the TV. Each profile has its own My List and progress. */
@Serializable
data class Profile(
    val id: String,
    val name: String,
    /** Index into [Profile.AVATARS]. */
    val avatar: Int = 0,
    /** Kids profile: cartoons and children's programmes only. */
    val kids: Boolean = false,
    /** Kids profile: only these series (chosen by a parent); null = every title for children. */
    val allowed: List<String>? = null,
) {
    /** What this profile may see; null = everything. */
    fun sees(series: Series): Boolean = when {
        !kids -> true
        allowed != null -> series.id in allowed
        else -> series.isForKids()
    }

    val emoji: String get() = AVATARS[avatar.mod(AVATARS.size)]
    val isMain: Boolean get() = id == MAIN_PROFILE

    companion object {
        val AVATARS = listOf("😀", "🦁", "🐱", "🚀", "🌙", "⭐", "🎬", "🧸", "🦋", "⚽")
        val COLORS = listOf(0xFFE2A63B, 0xFF3BB3A9, 0xFF8E6BD8, 0xFFE0645A, 0xFF4F8EDC, 0xFF6DBA5B)
    }
}

/** True for titles a kids profile may see. */
fun Series.isForKids(): Boolean =
    kind == Series.KIND_CARTOON || "kidsshow" in genres || "kids" in genres || "animation" in genres

/** The open profile, for checks outside the screens' state (what a kids profile may see). */
object CurrentProfile {
    @Volatile var value: Profile = Profile(MAIN_PROFILE, "")
    fun sees(series: Series): Boolean = value.sees(series)
}

class ProfileStore(context: Context, private val userData: UserDataRepository, private val catalog: CatalogRepository) {
    private val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Profile.serializer())

    private val _profiles = MutableStateFlow(load())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    private val _current = MutableStateFlow(
        _profiles.value.firstOrNull { it.id == prefs.getString("current", MAIN_PROFILE) } ?: _profiles.value.first(),
    )
    val current: StateFlow<Profile> = _current.asStateFlow()

    private fun setCurrent(p: Profile) {
        _current.value = p
        CurrentProfile.value = p
    }

    init {
        CurrentProfile.value = _current.value
        userData.switchTo(_current.value.id)
        catalog.setProfile(_current.value)
    }

    private fun load(): List<Profile> {
        val saved = runCatching {
            json.decodeFromString(serializer, prefs.getString("list", "[]") ?: "[]")
        }.getOrDefault(emptyList())
        return if (saved.none { it.isMain }) listOf(Profile(MAIN_PROFILE, "")) + saved else saved
    }

    private fun save(list: List<Profile>) {
        _profiles.value = list
        prefs.edit { putString("list", json.encodeToString(serializer, list)) }
    }

    fun select(id: String) {
        val p = _profiles.value.firstOrNull { it.id == id } ?: return
        userData.switchTo(p.id)
        catalog.setProfile(p)
        setCurrent(p)
        prefs.edit { putString("current", p.id) }
    }

    fun add(name: String, avatar: Int, kids: Boolean): Profile {
        val p = Profile("p" + System.currentTimeMillis().toString(36), name.trim().take(20), avatar, kids)
        save(_profiles.value + p)
        return p
    }

    /** A parent chooses exactly which series a kids profile sees (null: every title for children). */
    fun setAllowed(id: String, allowed: Collection<String>?) {
        val list = _profiles.value.map { if (it.id == id) it.copy(allowed = allowed?.distinct()) else it }
        save(list)
        list.firstOrNull { it.id == _current.value.id }?.let { cur ->
            setCurrent(cur)
            catalog.setProfile(cur)
        }
    }

    fun remove(id: String) {
        if (id == MAIN_PROFILE) return
        if (_current.value.id == id) select(MAIN_PROFILE)
        save(_profiles.value.filter { it.id != id })
        userData.deleteProfileData(id)
    }
}
