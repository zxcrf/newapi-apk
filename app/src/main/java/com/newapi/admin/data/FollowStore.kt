package com.newapi.admin.data

import android.content.Context
import com.newapi.admin.data.auth.SessionStore
import com.newapi.admin.data.model.AdminUser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** The name is only a label for users that can no longer be loaded; the id is the identity. */
@Serializable
data class FollowedUser(val id: Int = 0, val username: String = "")

/**
 * Users the admin keeps an eye on. new-api has no such concept, so the list lives on this device, one list per
 * site URL (user ids only mean something within a site). It survives logging out.
 */
class FollowStore(context: Context, private val session: SessionStore) {
    private val prefs = context.getSharedPreferences("newapi_follows", Context.MODE_PRIVATE)
    private val serializer = MapSerializer(String.serializer(), ListSerializer(FollowedUser.serializer()))
    private val bySite = MutableStateFlow(load())

    /** Followed users of the site that is currently signed in, in the order they were added. */
    val followed: Flow<List<FollowedUser>> =
        combine(session.state, bySite) { s, all -> all[s.baseUrl].orEmpty() }.distinctUntilChanged()

    val current: List<FollowedUser> get() = bySite.value[session.current.baseUrl].orEmpty()

    private fun load(): Map<String, List<FollowedUser>> =
        prefs.getString(KEY, null)?.let { runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull() } ?: emptyMap()

    fun follow(user: AdminUser) = edit { list ->
        if (list.any { it.id == user.id }) list else list + FollowedUser(user.id, user.username)
    }

    fun unfollow(id: Int) = edit { list -> list.filterNot { it.id == id } }

    @Synchronized
    private fun edit(transform: (List<FollowedUser>) -> List<FollowedUser>) {
        val next = bySite.value + (session.current.baseUrl to transform(current))
        prefs.edit().putString(KEY, AppJson.encodeToString(serializer, next)).apply()
        bySite.value = next
    }

    private companion object {
        const val KEY = "followed_by_site"
    }
}
