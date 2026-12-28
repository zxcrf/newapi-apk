package com.newapi.admin.ui.users

import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.Paged
import com.newapi.admin.data.model.UserRole
import com.newapi.admin.data.ops.RiskFocus
import com.newapi.admin.data.ops.UserRisk
import com.newapi.admin.data.ops.UserRisks
import com.newapi.admin.data.ops.UserUsage
import com.newapi.admin.ui.common.PagedViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.newapi.admin.ui.common.StepUp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class UserScope(val label: String) { ALL("全部"), DISABLED("已禁用"), NO_BALANCE("余额用尽"), ADMIN("管理员") }

enum class UserSort(val label: String) {
    /** The default: whoever is spending today comes first. Falls back to the newest where the site keeps no usage. */
    TODAY("今日消费最多"), NEWEST("最新注册"), LAST_LOGIN("最近登录"), USED("已用最多"), BALANCE_DESC("余额最多"), BALANCE_ASC("余额最少"), REQUESTS("请求最多"),
}

data class UserFilter(
    val keyword: String = "",
    val scope: UserScope = UserScope.ALL,
    val group: String = "",
    val sort: UserSort = UserSort.TODAY,
    /** Set by a tap on an alert: only the users that alert is about, worst first instead of by [sort]. */
    val risk: RiskFocus? = null,
) {
    val isDefault: Boolean get() = copy(keyword = keyword.trim()) == UserFilter()
}

/** A filter another screen wants applied when the users tab opens: the alert the operator tapped on the overview. */
object UserFilterRequest {
    val pending = MutableStateFlow<UserFilter?>(null)
}

class UsersViewModel : PagedViewModel<AdminUser>(pageSize = 30) {
    private val service = Graph.service
    private val _filter = MutableStateFlow(UserFilter())
    val filter: StateFlow<UserFilter> = _filter
    private val _groups = MutableStateFlow<List<String>>(emptyList())
    val groups: StateFlow<List<String>> = _groups

    /** What each user spent lately, by user name; null where the site keeps no such data. */
    private val _usage = MutableStateFlow<Map<String, UserUsage>?>(null)
    val usage: StateFlow<Map<String, UserUsage>?> = _usage

    /** Users in debt, running dry or spending unusually much, found without anyone having to follow them. */
    private val _risks = MutableStateFlow<List<UserRisk>>(emptyList())
    val risks: StateFlow<List<UserRisk>> = _risks

    private var searchJob: Job? = null
    private var forceReload = false
    private var truncationTold = false

    init {
        refresh()
        viewModelScope.launch { service.groups().getOrNull()?.let { _groups.value = it } }
    }

    override fun keyOf(item: AdminUser): Any = item.id

    /**
     * Search, filters and sorting run on the device over the whole user list: the server cannot match remarks and
     * knows nothing of today's spending. Only a site without usage data gets the plain server-paged list.
     */
    override suspend fun fetch(page: Int): ApiResult<Paged<AdminUser>> {
        val f = _filter.value
        val force = page == 1 && forceReload.also { forceReload = false }
        val usage = if (page == 1) Graph.ops.usage(force)?.byUser.also { _usage.value = it } else _usage.value
        if (f.isDefault && usage == null) return service.users(page, pageSize, sortBy = "id", sortOrder = "desc")
        val all = when (val r = Graph.ops.allUsers(force)) {
            is ApiResult.Ok -> r.data
            is ApiResult.Err -> return r
        }
        if (Graph.ops.usersTruncated && !truncationTold) {
            truncationTold = true
            Graph.notify("用户过多，仅在最近注册的 ${all.size} 个用户中查找")
        }
        if (f.risk != null) {
            // The alert's own list, from the figures read just now, so the rows are the ones it counted.
            val risks = Graph.ops.risks() ?: return ApiResult.Err("站点没有按用户记录用量，无法判断哪些用户${f.risk.label}")
            _risks.value = risks
            val wanted = UserRisks.select(risks, f.risk).map { it.user }
            val hits = select(wanted, f, usage.orEmpty(), keepOrder = true)
            return ApiResult.Ok(Paged(items = hits.drop((page - 1) * pageSize).take(pageSize), total = hits.size, page = page, page_size = pageSize))
        }
        if (page == 1) refreshRisks()
        val hits = select(all, f, usage.orEmpty())
        return ApiResult.Ok(Paged(items = hits.drop((page - 1) * pageSize).take(pageSize), total = hits.size, page = page, page_size = pageSize))
    }

    /** Cheap once the user list and the usage are cached, so it also runs after a top-up to drop the user from the list. */
    private fun refreshRisks() {
        viewModelScope.launch { Graph.ops.risks()?.let { _risks.value = it } }
    }

    private fun select(all: List<AdminUser>, f: UserFilter, usage: Map<String, UserUsage>, keepOrder: Boolean = false): List<AdminUser> {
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
        val sorted = if (keepOrder) hits else when (f.sort) {
            UserSort.TODAY -> UserRisks.byTodaySpend(hits, usage)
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
    fun setRisk(v: RiskFocus?) { _filter.update { it.copy(risk = v) }; search() }

    /** Shows what an alert is about. Anything typed or picked before would hide some of it, so it is dropped. */
    fun apply(request: UserFilter) {
        searchJob?.cancel()
        _filter.value = request
        refresh()
    }

    /** Pull-to-refresh: also drops the cached full list. */
    fun reload() { forceReload = true; refresh(silent = true) }

    private fun notifyError(r: ApiResult.Err) {
        if (r.code != StepUp.CANCELLED) Graph.notify(r.message)
    }

    /** Status and role changes need an `admin.user.manage` proof bound to the user and the action (rc.41). */
    private fun act(u: AdminUser, action: String, title: String, onOk: (AdminUser) -> AdminUser, successMsg: String) {
        viewModelScope.launch {
            val context = buildJsonObject { put("user_id", u.id); put("action", action) }
            when (val r = StepUp.run("admin.user.manage", context, "$title ${u.username}") { proof -> service.manageUser(u.id, action, proof) }) {
                is ApiResult.Ok -> { replaceItem({ it.id == u.id }, onOk); patchCache(u.id, onOk); Graph.notify(successMsg) }
                is ApiResult.Err -> notifyError(r)
            }
        }
    }

    fun toggleEnabled(u: AdminUser) {
        if (u.isEnabled) act(u, "disable", "禁用", { it.copy(status = 2) }, "已禁用 ${u.username}")
        else act(u, "enable", "启用", { it.copy(status = 1) }, "已启用 ${u.username}")
    }

    fun promote(u: AdminUser) = act(u, "promote", "提升为管理员", { it.copy(role = 10) }, "${u.username} 已设为管理员")
    fun demote(u: AdminUser) = act(u, "demote", "降为普通用户", { it.copy(role = 1) }, "${u.username} 已降为普通用户")

    fun delete(u: AdminUser) {
        viewModelScope.launch {
            val context = buildJsonObject { put("user_id", u.id) }
            when (val r = StepUp.run("admin.user.delete", context, "删除 ${u.username}") { proof -> service.manageUser(u.id, "delete", proof) }) {
                is ApiResult.Ok -> { removeItem { it.id == u.id }; Graph.ops.dropUser(u.id); refreshRisks(); Graph.notify("已删除 ${u.username}") }
                is ApiResult.Err -> notifyError(r)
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
        Graph.ops.patchUser(id, transform)
        refreshRisks()
    }

    /**
     * `PUT /api/user/` ignores `quota`; balances only change through [adjustQuota].
     * A password reset needs an `admin.user.update` proof (rc.41); plain profile edits do not.
     */
    fun updateUser(u: AdminUser, displayName: String, group: String, remark: String, password: String) {
        val newGroup = group.trim().ifBlank { "default" }
        val body = buildJsonObject {
            put("id", u.id)
            put("username", u.username)
            put("display_name", displayName.trim())
            put("group", newGroup)
            put("remark", remark.trim())
            if (password.isNotBlank()) put("password", password)
        }
        viewModelScope.launch {
            val context = buildJsonObject { put("user_id", u.id) }
            when (val r = StepUp.run("admin.user.update", context, "重置 ${u.username} 的密码") { proof -> service.updateUser(body, proof) }) {
                is ApiResult.Ok -> {
                    val fix: (AdminUser) -> AdminUser = { it.copy(display_name = displayName.trim(), group = newGroup, remark = remark.trim()) }
                    replaceItem({ it.id == u.id }, fix); patchCache(u.id, fix)
                    Graph.notify("已保存 ${u.username}")
                }
                is ApiResult.Err -> notifyError(r)
            }
        }
    }

    /** Creating an administrator needs an `admin.user.create` proof (rc.41). */
    fun createUser(username: String, displayName: String, password: String, role: Int) {
        viewModelScope.launch {
            val context = buildJsonObject { put("role", role) }
            val r = StepUp.run("admin.user.create", context, "创建管理员 ${username.trim()}") { proof ->
                service.createUser(username.trim(), displayName.trim().ifBlank { username.trim() }, password, role, proof)
            }
            when (r) {
                is ApiResult.Ok -> { Graph.notify("用户已创建"); reload() }
                is ApiResult.Err -> notifyError(r)
            }
        }
    }
}
