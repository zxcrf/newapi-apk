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

class UsersViewModel : PagedViewModel<AdminUser>(pageSize = 30) {
    private val service = Graph.service
    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword
    private val _groups = MutableStateFlow<List<String>>(emptyList())
    val groups: StateFlow<List<String>> = _groups

    init {
        refresh()
        viewModelScope.launch { service.groups().getOrNull()?.let { _groups.value = it } }
    }

    override suspend fun fetch(page: Int): ApiResult<Paged<AdminUser>> {
        val k = _keyword.value.trim()
        return if (k.isBlank()) service.users(page, pageSize, sortBy = "id", sortOrder = "desc") else service.searchUsers(k, page, pageSize)
    }

    fun setKeyword(v: String) = _keyword.update { v }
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
                    Graph.notify("额度已更新")
                }
                is ApiResult.Err -> Graph.notify(r.message)
            }
        }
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
                is ApiResult.Ok -> { replaceItem({ it.id == u.id }) { it.copy(display_name = displayName.trim(), group = group.trim().ifBlank { "default" }, quota = quota, remark = remark.trim()) }; Graph.notify("已保存") }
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
