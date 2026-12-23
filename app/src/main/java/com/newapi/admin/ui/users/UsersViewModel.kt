package com.newapi.admin.ui.users

import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.Paged
import com.newapi.admin.data.model.UserRole
import com.newapi.admin.ui.common.PagedViewModel
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class UserScope(val label: String) { ALL("全部"), DISABLED("已禁用"), NO_BALANCE("余额用尽"), ADMIN("管理员") }

enum class UserSort(val label: String) {
    NEWEST("最新注册"), LAST_LOGIN("最近登录"), USED("已用最多"), BALANCE_DESC("余额最多"), BALANCE_ASC("余额最少"), REQUESTS("请求最多"),
}

data class UserFilter(
    val keyword: String = "",
    val scope: UserScope = UserScope.ALL,
    val group: String = "",
    val sort: UserSort = UserSort.NEWEST,
) {
    val isDefault: Boolean get() = copy(keyword = keyword.trim()) == UserFilter()
}

class UsersViewModel : PagedViewModel<AdminUser>(pageSize = 30) {
    private val service = Graph.service
    private val _filter = MutableStateFlow(UserFilter())
    val filter: StateFlow<UserFilter> = _filter
    private val _groups = MutableStateFlow<List<String>>(emptyList())
    val groups: StateFlow<List<String>> = _groups

    /**
     * Full user list behind search, filters and sorting: the server cannot match remarks, so everything but the plain
     * list is evaluated on the device.
     */
    private var allUsers: List<AdminUser>? = null
    private var allUsersLoadedAt = 0L
    private var allUsersJob: Deferred<ApiResult<List<AdminUser>>>? = null
    private var searchJob: Job? = null

    init {
        refresh()
        viewModelScope.launch { service.groups().getOrNull()?.let { _groups.value = it } }
    }

    override fun keyOf(item: AdminUser): Any = item.id

    override suspend fun fetch(page: Int): ApiResult<Paged<AdminUser>> {
        val f = _filter.value
        if (f.isDefault) return service.users(page, pageSize, sortBy = "id", sortOrder = "desc")
        val all = when (val r = loadAllUsers()) {
            is ApiResult.Ok -> r.data
            is ApiResult.Err -> return r
        }
        val hits = select(all, f)
        return ApiResult.Ok(Paged(items = hits.drop((page - 1) * pageSize).take(pageSize), total = hits.size, page = page, page_size = pageSize))
    }

    /** Shared between searches, so typing another letter never restarts a download that is already running. */
    private suspend fun loadAllUsers(): ApiResult<List<AdminUser>> {
        val cached = allUsers
        if (cached != null && System.currentTimeMillis() - allUsersLoadedAt < 120_000) return ApiResult.Ok(cached)
        val running = allUsersJob?.takeIf { it.isActive } ?: viewModelScope.async { downloadAllUsers() }.also { allUsersJob = it }
        return running.await()
    }

    private suspend fun downloadAllUsers(): ApiResult<List<AdminUser>> {
        val out = mutableListOf<AdminUser>()
        var page = 1
        while (page <= 100) {
            when (val r = service.users(page, 100, sortBy = "id", sortOrder = "desc")) {
                is ApiResult.Ok -> {
                    out += r.data.items
                    if (r.data.items.isEmpty() || out.size >= r.data.total) break
                    page++
                }
                is ApiResult.Err -> return r
            }
        }
        if (page > 100) Graph.notify("用户过多，仅在最近注册的 ${out.size} 个用户中查找")
        val users = out.distinctBy { it.id }
        allUsers = users
        allUsersLoadedAt = System.currentTimeMillis()
        return ApiResult.Ok(users)
    }

    private fun select(all: List<AdminUser>, f: UserFilter): List<AdminUser> {
        val needle = f.keyword.trim()
        fun String?.hit() = this?.contains(needle, ignoreCase = true) == true
        val hits = all.filter { u ->
            (f.group.isEmpty() || u.group == f.group) &&
                when (f.scope) {
                    UserScope.ALL -> true
                    UserScope.DISABLED -> !u.isEnabled
                    UserScope.NO_BALANCE -> u.quota <= 0
                    UserScope.ADMIN -> u.role >= UserRole.ADMIN
                } &&
                (needle.isEmpty() || u.remark.hit() || u.display_name.hit() || u.username.hit() || u.email.hit() || u.id.toString() == needle.removePrefix("#"))
        }
        val sorted = when (f.sort) {
            UserSort.NEWEST -> hits.sortedByDescending { it.id }
            UserSort.LAST_LOGIN -> hits.sortedByDescending { it.last_login_at ?: 0 }
            UserSort.USED -> hits.sortedByDescending { it.used_quota }
            UserSort.BALANCE_DESC -> hits.sortedByDescending { it.quota }
            UserSort.BALANCE_ASC -> hits.sortedBy { it.quota }
            UserSort.REQUESTS -> hits.sortedByDescending { it.request_count }
        }
        return if (needle.isEmpty()) sorted else sorted.sortedByDescending { it.remark.hit() } // remark matches first
    }

    /** Searches while typing, once the user pauses for a moment. */
    fun setKeyword(v: String) {
        _filter.update { it.copy(keyword = v) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch { delay(350); refresh() }
    }

    fun search() { searchJob?.cancel(); refresh() }
    fun setScope(v: UserScope) { _filter.update { it.copy(scope = v) }; search() }
    fun setGroup(v: String) { _filter.update { it.copy(group = v) }; search() }
    fun setSort(v: UserSort) { _filter.update { it.copy(sort = v) }; search() }

    /** Pull-to-refresh: also drops the cached full list. */
    fun reload() { allUsersLoadedAt = 0; refresh(silent = true) }

    private fun act(id: Int, action: String, onOk: (AdminUser) -> AdminUser, successMsg: String) {
        viewModelScope.launch {
            when (val r = service.manageUser(id, action)) {
                is ApiResult.Ok -> { replaceItem({ it.id == id }, onOk); patchCache(id, onOk); Graph.notify(successMsg) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun toggleEnabled(u: AdminUser) {
        if (u.isEnabled) act(u.id, "disable", { it.copy(status = 2) }, "已禁用 ${u.username}")
        else act(u.id, "enable", { it.copy(status = 1) }, "已启用 ${u.username}")
    }

    fun promote(u: AdminUser) = act(u.id, "promote", { it.copy(role = 10) }, "${u.username} 已设为管理员")
    fun demote(u: AdminUser) = act(u.id, "demote", { it.copy(role = 1) }, "${u.username} 已降为普通用户")

    fun delete(u: AdminUser) {
        viewModelScope.launch {
            when (val r = service.manageUser(u.id, "delete")) {
                is ApiResult.Ok -> { removeItem { it.id == u.id }; allUsers = allUsers?.filterNot { it.id == u.id }; Graph.notify("已删除 ${u.username}") }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun adjustQuota(u: AdminUser, mode: String, value: Long) {
        viewModelScope.launch {
            when (val r = service.adjustUserQuota(u.id, mode, value)) {
                is ApiResult.Ok -> {
                    val newQuota = when (mode) { "add" -> u.quota + value; "subtract" -> u.quota - value; else -> value }
                    replaceItem({ it.id == u.id }) { it.copy(quota = newQuota) }
                    patchCache(u.id) { it.copy(quota = newQuota) }
                    Graph.notify("已${when (mode) { "add" -> "充值"; "subtract" -> "扣减"; else -> "设置" }}，${u.username} 当前余额 ${com.newapi.admin.data.Format.quota(newQuota)}")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    private fun patchCache(id: Int, transform: (AdminUser) -> AdminUser) {
        allUsers = allUsers?.map { if (it.id == id) transform(it) else it }
    }

    fun updateUser(u: AdminUser, displayName: String, group: String, remark: String, password: String) {
        viewModelScope.launch {
            // The edit endpoint takes the balance along with the profile. Send the live value rather than the one the
            // list was loaded with, otherwise saving a profile could hand back quota the user has spent since.
            val quota = when (val r = service.user(u.id)) {
                is ApiResult.Ok -> r.data.quota
                is ApiResult.Err -> { Graph.notify("保存失败：${r.message}"); return@launch }
            }
            val body = buildJsonObject {
                put("id", u.id)
                put("username", u.username)
                put("display_name", displayName.trim())
                put("group", group.ifBlank { "default" })
                put("quota", quota)
                put("remark", remark.trim())
                if (password.isNotBlank()) put("password", password)
            }
            when (val r = service.updateUser(body)) {
                is ApiResult.Ok -> {
                    val fix: (AdminUser) -> AdminUser = { it.copy(display_name = displayName.trim(), group = group.ifBlank { "default" }, quota = quota, remark = remark.trim()) }
                    replaceItem({ it.id == u.id }, fix); patchCache(u.id, fix); Graph.notify("已保存 ${u.username}")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun createUser(username: String, displayName: String, password: String) {
        viewModelScope.launch {
            when (val r = service.createUser(username.trim(), displayName.trim().ifBlank { username.trim() }, password)) {
                is ApiResult.Ok -> { Graph.notify("用户已创建"); reload() }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }
}
