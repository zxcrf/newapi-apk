package com.newapi.admin.ui.users

import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.AdminUser
import com.newapi.admin.data.model.Paged
import com.newapi.admin.ui.common.PagedViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class UserSearchMode(val label: String) { ACCOUNT("账号 / 邮箱"), REMARK("备注") }

class UsersViewModel : PagedViewModel<AdminUser>(pageSize = 30) {
    private val service = Graph.service
    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword
    private val _mode = MutableStateFlow(UserSearchMode.REMARK)
    val mode: StateFlow<UserSearchMode> = _mode
    private val _groups = MutableStateFlow<List<String>>(emptyList())
    val groups: StateFlow<List<String>> = _groups

    /** Full user list used for client-side remark search (the server only matches username/email/display name). */
    private var allUsers: List<AdminUser>? = null
    private var allUsersLoadedAt = 0L

    init {
        refresh()
        viewModelScope.launch { service.groups().getOrNull()?.let { _groups.value = it } }
    }

    override fun keyOf(item: AdminUser): Any = item.id

    override suspend fun fetch(page: Int): ApiResult<Paged<AdminUser>> {
        val k = _keyword.value.trim()
        if (k.isBlank()) return service.users(page, pageSize, sortBy = "id", sortOrder = "desc")
        return when (_mode.value) {
            UserSearchMode.ACCOUNT -> service.searchUsers(k, page, pageSize)
            UserSearchMode.REMARK -> searchByRemark(k, page)
        }
    }

    private suspend fun loadAllUsers(force: Boolean = false): ApiResult<List<AdminUser>> {
        val cached = allUsers
        if (!force && cached != null && System.currentTimeMillis() - allUsersLoadedAt < 120_000) return ApiResult.Ok(cached)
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
        allUsers = out
        allUsersLoadedAt = System.currentTimeMillis()
        return ApiResult.Ok(out)
    }

    private suspend fun searchByRemark(keyword: String, page: Int): ApiResult<Paged<AdminUser>> {
        val all = when (val r = loadAllUsers(force = page == 1)) {
            is ApiResult.Ok -> r.data
            is ApiResult.Err -> return r
        }
        val needle = keyword.lowercase()
        val hits = all.filter { u ->
            u.remark?.lowercase()?.contains(needle) == true ||
                u.display_name.lowercase().contains(needle) ||
                u.username.lowercase().contains(needle)
        }.sortedByDescending { u -> u.remark?.lowercase()?.contains(needle) == true } // remark matches first
        val from = (page - 1) * pageSize
        val slice = if (from >= hits.size) emptyList() else hits.subList(from, minOf(from + pageSize, hits.size))
        return ApiResult.Ok(Paged(items = slice, total = hits.size, page = page, page_size = pageSize))
    }

    fun setKeyword(v: String) = _keyword.update { v }
    fun setMode(m: UserSearchMode) { _mode.value = m; if (_keyword.value.isNotBlank()) refresh() }
    fun search() = refresh()

    private fun act(id: Int, action: String, onOk: (AdminUser) -> AdminUser, successMsg: String) {
        viewModelScope.launch {
            when (val r = service.manageUser(id, action)) {
                is ApiResult.Ok -> { replaceItem({ it.id == id }, onOk); Graph.notify(successMsg) }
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
                is ApiResult.Ok -> { removeItem { it.id == u.id }; Graph.notify("已删除 ${u.username}") }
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

    fun updateUser(u: AdminUser, displayName: String, group: String, quota: Long, remark: String, password: String) {
        val body = buildJsonObject {
            put("id", u.id)
            put("username", u.username)
            put("display_name", displayName.trim())
            put("group", group.trim().ifBlank { "default" })
            put("quota", quota)
            put("remark", remark.trim())
            if (password.isNotBlank()) put("password", password)
        }
        viewModelScope.launch {
            when (val r = service.updateUser(body)) {
                is ApiResult.Ok -> {
                    val fix: (AdminUser) -> AdminUser = { it.copy(display_name = displayName.trim(), group = group.trim().ifBlank { "default" }, quota = quota, remark = remark.trim()) }
                    replaceItem({ it.id == u.id }, fix); patchCache(u.id, fix); Graph.notify("已保存")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }

    fun createUser(username: String, displayName: String, password: String) {
        viewModelScope.launch {
            when (val r = service.createUser(username.trim(), displayName.trim().ifBlank { username.trim() }, password)) {
                is ApiResult.Ok -> { Graph.notify("用户已创建"); refresh(silent = true) }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
    }
}
