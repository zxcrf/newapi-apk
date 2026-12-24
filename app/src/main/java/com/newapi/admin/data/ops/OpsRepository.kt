package com.newapi.admin.data.ops

import com.newapi.admin.data.Format
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.auth.SessionStore
import com.newapi.admin.data.model.AdminUser
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/** Usage per user name for the last week, or null when the site keeps no such data. */
class UsageSnapshot(val byUser: Map<String, UserUsage>, val todayStart: Long, val at: Long)

/**
 * Data several screens need for the same question, "which customers need me today": the whole user list and what each
 * user spent lately. Both are expensive, so they are fetched once and shared for a few minutes.
 */
class OpsRepository(private val service: NewApiService, private val session: SessionStore) {
    private class Cached<T>(val site: String, val at: Long, val value: T)

    private val usersLock = Mutex()
    private val usageLock = Mutex()
    @Volatile private var users: Cached<List<AdminUser>>? = null
    @Volatile private var usage: Cached<UsageSnapshot?>? = null

    /** True when the last download stopped at the page limit, so the list holds only the newest users. */
    @Volatile var usersTruncated = false
        private set

    private fun <T> Cached<T>?.fresh(maxAgeMs: Long): Cached<T>? =
        this?.takeIf { it.site == session.current.baseUrl && System.currentTimeMillis() - it.at < maxAgeMs }

    /** Every user of the site, newest first. One caller downloads; the others wait for the same result. */
    suspend fun allUsers(force: Boolean = false): ApiResult<List<AdminUser>> {
        if (!force) users.fresh(USERS_TTL)?.let { return ApiResult.Ok(it.value) }
        val asked = System.currentTimeMillis()
        return usersLock.withLock {
            users.fresh(USERS_TTL)?.takeIf { !force || it.at >= asked }?.let { return@withLock ApiResult.Ok(it.value) }
            val site = session.current.baseUrl
            val out = mutableListOf<AdminUser>()
            var page = 1
            while (page <= MAX_PAGES) {
                when (val r = service.users(page, 100, sortBy = "id", sortOrder = "desc")) {
                    is ApiResult.Ok -> {
                        out += r.data.items
                        if (r.data.items.isEmpty() || out.size >= r.data.total) break
                        page++
                    }
                    is ApiResult.Err -> return@withLock r
                }
            }
            usersTruncated = page > MAX_PAGES
            val list = out.distinctBy { it.id }
            users = Cached(site, System.currentTimeMillis(), list)
            ApiResult.Ok(list)
        }
    }

    fun patchUser(id: Int, transform: (AdminUser) -> AdminUser) {
        users = users?.let { c -> Cached(c.site, c.at, c.value.map { if (it.id == id) transform(it) else it }) }
    }

    fun dropUser(id: Int) {
        users = users?.let { c -> Cached(c.site, c.at, c.value.filterNot { it.id == id }) }
    }

    /** Null when the site does not keep per-user usage (data dashboard off) or it cannot be read. */
    suspend fun usage(force: Boolean = false): UsageSnapshot? {
        if (!force) usage.fresh(USAGE_TTL)?.let { return it.value }
        val asked = System.currentTimeMillis()
        return usageLock.withLock {
            usage.fresh(USAGE_TTL)?.takeIf { !force || it.at >= asked }?.let { return@withLock it.value }
            val site = session.current.baseUrl
            val now = System.currentTimeMillis() / 1000
            val todayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
            val rows = service.usageByUser(UserRisks.windowStart(todayStart), now + 60).getOrNull()
            val snapshot = rows?.let { UsageSnapshot(UserRisks.usage(it, todayStart), todayStart, now) }
            // A failure is remembered only briefly, so that a hiccup does not hide the numbers for minutes.
            usage = Cached(site, if (snapshot == null) System.currentTimeMillis() - USAGE_TTL + 20_000 else System.currentTimeMillis(), snapshot)
            snapshot
        }
    }

    /** Null when either half is unavailable: "no risky users" must not be claimed without having looked. */
    suspend fun risks(force: Boolean = false): List<UserRisk>? {
        val snapshot = usage(force) ?: return null
        val all = allUsers(force).getOrNull() ?: return null
        return UserRisks.evaluate(all, snapshot.byUser, snapshot.todayStart, System.currentTimeMillis() / 1000, Format.quotaPerUnit)
    }

    private companion object {
        const val USERS_TTL = 180_000L
        const val USAGE_TTL = 120_000L
        const val MAX_PAGES = 100
    }
}
