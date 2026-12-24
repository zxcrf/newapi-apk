package com.newapi.admin.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.api.ApiClient
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.api.LoginOutcome
import com.newapi.admin.data.model.SystemStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LoginMethod { PASSWORD, GITHUB, PAT }

data class LoginUiState(
    val baseUrl: String = "",
    val username: String = "",
    val password: String = "",
    val pat: String = "",
    val rememberPassword: Boolean = true,
    val method: LoginMethod = LoginMethod.PASSWORD,
    val busy: Boolean = false,
    val error: String? = null,
    val status: SystemStatus? = null,
    val statusChecking: Boolean = false,
    val statusError: String? = null,
    /** Non-null while a 2FA code is required to finish a password login. */
    val twoFactorFlow: String? = null,
    val twoFactorCode: String = "",
    /** Set when GitHub OAuth should be started: (authorize URL, state). */
    val oauthLaunch: Pair<String, String>? = null,
)

class LoginViewModel : ViewModel() {
    private val service = Graph.service
    private val _state = MutableStateFlow(
        LoginUiState(
            baseUrl = Graph.store.current.baseUrl,
            username = Graph.store.current.username,
        )
    )
    val state: StateFlow<LoginUiState> = _state

    init {
        if (_state.value.baseUrl.isNotBlank()) checkSite()
    }

    fun setBaseUrl(v: String) = _state.update { it.copy(baseUrl = v, status = null, statusError = null) }
    fun setUsername(v: String) = _state.update { it.copy(username = v) }
    fun setPassword(v: String) = _state.update { it.copy(password = v) }
    fun setPat(v: String) = _state.update { it.copy(pat = v) }
    fun setRemember(v: Boolean) = _state.update { it.copy(rememberPassword = v) }
    fun setMethod(m: LoginMethod) = _state.update { it.copy(method = m, error = null) }
    fun setTwoFactorCode(v: String) = _state.update { it.copy(twoFactorCode = v.filter { c -> c.isLetterOrDigit() }.take(10)) }
    fun cancelTwoFactor() = _state.update { it.copy(twoFactorFlow = null, twoFactorCode = "") }
    fun clearError() = _state.update { it.copy(error = null) }
    fun consumeOauthLaunch() = _state.update { it.copy(oauthLaunch = null) }

    private fun normalizedUrl(): String = ApiClient.normalizeBaseUrl(_state.value.baseUrl)

    /** Probes `/api/status` so we can show the site name and know whether GitHub login is available. */
    fun checkSite() {
        val url = normalizedUrl()
        if (url.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(statusChecking = true, statusError = null) }
            when (val r = service.status(url)) {
                is ApiResult.Ok -> _state.update { it.copy(status = r.data, statusChecking = false, baseUrl = url) }
                is ApiResult.Err -> _state.update { it.copy(status = null, statusChecking = false, statusError = r.message) }
            }
        }
    }

    fun loginWithPassword() {
        val s = _state.value
        val url = normalizedUrl()
        if (url.isBlank()) return fail("请输入站点地址")
        if (s.username.isBlank() || s.password.isBlank()) return fail("请输入用户名和密码")
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            handleOutcome(url, service.login(url, s.username, s.password))
        }
    }

    fun submitTwoFactor() {
        val s = _state.value
        val flow = s.twoFactorFlow ?: return
        if (s.twoFactorCode.isBlank()) return fail("请输入验证码")
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            handleOutcome(normalizedUrl(), service.login2fa(normalizedUrl(), flow, s.twoFactorCode))
        }
    }

    fun loginWithPat() {
        val s = _state.value
        val url = normalizedUrl()
        if (url.isBlank()) return fail("请输入站点地址")
        if (s.pat.isBlank()) return fail("请输入访问令牌")
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            when (val r = service.probePat(url, s.pat.trim())) {
                is ApiResult.Ok -> {
                    if (!s.pat.trim().startsWith("nap_")) Graph.notify("这是旧版访问令牌：服务器升级 30 天后停用，且不能做安全验证，建议换成 nap_ 令牌")
                    if (!r.data.isAdmin) {
                        _state.update { it.copy(busy = false, error = "该账号不是管理员 (role=${r.data.role})，管理功能将不可用") }
                    }
                    afterSiteKnown(url)
                    service.completePatLogin(url, s.pat.trim(), r.data)
                    _state.update { it.copy(busy = false) }
                }
                is ApiResult.Err -> _state.update { it.copy(busy = false, error = r.message) }
            }
        }
    }

    /** Step 1 of GitHub OAuth: create a state and hand the authorize URL to the UI (opened in a WebView). */
    fun startGitHub() {
        val url = normalizedUrl()
        if (url.isBlank()) return fail("请输入站点地址")
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            val status = _state.value.status ?: service.status(url).getOrNull()
            if (status == null) return@launch failAsync("无法获取站点状态")
            if (!status.github_oauth || status.github_client_id.isBlank()) return@launch failAsync("该站点未启用 GitHub 登录")
            when (val r = service.oauthState(url, "github")) {
                is ApiResult.Ok -> {
                    val authorize = "https://github.com/login/oauth/authorize?client_id=${status.github_client_id}&state=${r.data}&scope=user:email"
                    _state.update { it.copy(busy = false, status = status, oauthLaunch = authorize to r.data) }
                }
                is ApiResult.Err -> failAsync(r.message)
            }
        }
    }

    /** Step 2: the WebView intercepted the site callback and gave us code+state. */
    fun finishGitHub(code: String, state: String) {
        val url = normalizedUrl()
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            handleOutcome(url, service.oauthCallback(url, "github", code, state), rememberPassword = false)
        }
    }

    private suspend fun handleOutcome(url: String, outcome: LoginOutcome, rememberPassword: Boolean = _state.value.rememberPassword) {
        when (outcome) {
            is LoginOutcome.Success -> {
                val user = outcome.bundle.user
                afterSiteKnown(url)
                service.completeLogin(url, outcome.bundle, if (rememberPassword) _state.value.password else null)
                if (user != null && !user.isAdmin) Graph.notify("提示：当前账号不是管理员，渠道/用户等管理页面将无权访问")
                _state.update { it.copy(busy = false, twoFactorFlow = null, twoFactorCode = "", password = if (rememberPassword) it.password else "") }
            }
            is LoginOutcome.TwoFactorRequired -> _state.update { it.copy(busy = false, twoFactorFlow = outcome.flowToken, twoFactorCode = "") }
            is LoginOutcome.Failure -> _state.update { it.copy(busy = false, error = outcome.message) }
        }
    }

    private suspend fun afterSiteKnown(url: String) {
        val status = _state.value.status ?: service.status(url).getOrNull()
        if (status != null) Format.applyStatus(status)
    }

    private fun fail(msg: String) = _state.update { it.copy(error = msg, busy = false) }
    private fun failAsync(msg: String) = _state.update { it.copy(error = msg, busy = false) }
}
