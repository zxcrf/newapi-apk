package com.newapi.admin.data

import android.content.Context
import com.newapi.admin.data.auth.SessionStore
import com.newapi.admin.data.model.AdminUser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** The name is only a label for users that can no longer be loaded; the id is the identity. */
@Serializable
data class FollowedUser(val id: Int = 0, val username: String = "")

/** What the operator agreed with a user: once the balance drops below [floor], top up by [topUp]. Both in raw quota. */
@Serializable
data class TopUpAgreement(val floor: Long = 0, val topUp: Long = 0) {
    fun isDue(quota: Long): Boolean = quota < floor
}

/**
 * Users the admin keeps an eye on. new-api has no such concept, so the list lives on this device, one list per
 * site URL (user ids only mean something within a site). It survives logging out.
 */
class FollowStore(context: Context, private val session: SessionStore) {
    private val prefs = context.getSharedPreferences("newapi_follows", Context.MODE_PRIVATE)
    private val serializer = MapSerializer(String.serializer(), ListSerializer(FollowedUser.serializer()))
    private val bySite = MutableStateFlow(load(KEY, serializer))
    private val agreementSerializer = MapSerializer(String.serializer(), MapSerializer(Int.serializer(), TopUpAgreement.serializer()))
    private val agreementsBySite = MutableStateFlow(load(AGREEMENTS_KEY, agreementSerializer))

    /** Followed users of the site that is currently signed in, in the order they were added. */
    val followed: Flow<List<FollowedUser>> =
        combine(session.state, bySite) { s, all -> all[s.baseUrl].orEmpty() }.distinctUntilChanged()

    val current: List<FollowedUser> get() = bySite.value[session.current.baseUrl].orEmpty()

    /**
     * Top-up agreements of the followed users, by user id. Kept apart from the follow list so that unfollowing by
     * accident does not lose what was agreed: following the user again brings the agreement back.
     */
    val agreements: Flow<Map<Int, TopUpAgreement>> =
        combine(followed, session.state, agreementsBySite) { list, s, all -> ofFollowed(list, all[s.baseUrl].orEmpty()) }.distinctUntilChanged()

    val currentAgreements: Map<Int, TopUpAgreement> get() = ofFollowed(current, agreementsBySite.value[session.current.baseUrl].orEmpty())

    private fun ofFollowed(list: List<FollowedUser>, all: Map<Int, TopUpAgreement>): Map<Int, TopUpAgreement> {
        val ids = list.mapTo(HashSet()) { it.id }
        return all.filterKeys { it in ids }
    }

    private fun <T> load(key: String, serializer: KSerializer<Map<String, T>>): Map<String, T> =
        prefs.getString(key, null)?.let { runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull() } ?: emptyMap()

    fun follow(user: AdminUser) = edit { list ->
        if (list.any { it.id == user.id }) list else list + FollowedUser(user.id, user.username)
    }

    fun unfollow(id: Int) = edit { list -> list.filterNot { it.id == id } }

    /** Null removes the agreement. */
    @Synchronized
    fun setAgreement(id: Int, agreement: TopUpAgreement?) {
        val site = session.current.baseUrl
        val ofSite = agreementsBySite.value[site].orEmpty()
        saveAgreements(agreementsBySite.value + (site to if (agreement == null) ofSite - id else ofSite + (id to agreement)))
    }

    /**
     * Gives [to] the list and agreements of [from]: the same site under another address. What was kept under [to]
     * before stays behind what moves in.
     */
    @Synchronized
    fun copySite(from: String, to: String) {
        saveFollows(bySite.value.withSiteCopied(from, to) { moving, there -> (moving + there).distinctBy { it.id } })
        saveAgreements(agreementsBySite.value.withSiteCopied(from, to) { moving, there -> there + moving })
    }

    @Synchronized
    fun dropSite(site: String) {
        saveFollows(bySite.value - site)
        saveAgreements(agreementsBySite.value - site)
    }

    @Synchronized
    private fun edit(transform: (List<FollowedUser>) -> List<FollowedUser>) =
        saveFollows(bySite.value + (session.current.baseUrl to transform(current)))

    private fun saveFollows(next: Map<String, List<FollowedUser>>) {
        if (next == bySite.value) return
        prefs.edit().putString(KEY, AppJson.encodeToString(serializer, next)).apply()
        bySite.value = next
    }

    private fun saveAgreements(next: Map<String, Map<Int, TopUpAgreement>>) {
        if (next == agreementsBySite.value) return
        prefs.edit().putString(AGREEMENTS_KEY, AppJson.encodeToString(agreementSerializer, next)).apply()
        agreementsBySite.value = next
    }

    private companion object {
        const val KEY = "followed_by_site"
        const val AGREEMENTS_KEY = "agreements_by_site"
    }
}
