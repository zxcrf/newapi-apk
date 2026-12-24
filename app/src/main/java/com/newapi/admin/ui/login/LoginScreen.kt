@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.login

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.newapi.admin.ui.theme.StatusColors
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
fun LoginScreen(vm: LoginViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val oauthLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val error = data?.getStringExtra(OAuthWebActivity.RESULT_ERROR)
            val code = data?.getStringExtra(OAuthWebActivity.RESULT_CODE)
            val state = data?.getStringExtra(OAuthWebActivity.RESULT_STATE)
            if (!code.isNullOrBlank() && !state.isNullOrBlank()) vm.finishGitHub(code, state)
            else vm.clearError().also { com.newapi.admin.Graph.notify(error ?: "GitHub 授权未完成") }
        }
    }

    LaunchedEffect(s.oauthLaunch) {
        val launch = s.oauthLaunch ?: return@LaunchedEffect
        val host = s.baseUrl.toHttpUrlOrNull()?.host ?: ""
        vm.consumeOauthLaunch()
        oauthLauncher.launch(OAuthWebActivity.intent(context, launch.first, host, launch.second))
    }

    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("New API 管理", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("使用管理员账号登录你的网关", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))

            OutlinedTextField(
                value = s.baseUrl,
                onValueChange = vm::setBaseUrl,
                label = { Text("站点地址") },
                placeholder = { Text("https://api.example.com") },
                leadingIcon = { Icon(Icons.Default.Language, contentDescription = null) },
                trailingIcon = {
                    when {
                        s.statusChecking -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        s.status != null -> Icon(Icons.Default.Check, contentDescription = "已连接", tint = StatusColors.ok)
                        else -> TextButton(onClick = vm::checkSite) { Text("检测") }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.checkSite() }),
                modifier = Modifier.fillMaxWidth(),
            )
            val status = s.status
            if (status != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "${status.system_name.ifBlank { "new-api" }} · ${status.version.ifBlank { "未知版本" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (s.statusError != null) {
                Spacer(Modifier.height(6.dp))
                Text(s.statusError ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
            }

            Spacer(Modifier.height(16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val methods = listOf(LoginMethod.PASSWORD to "账号密码", LoginMethod.GITHUB to "GitHub", LoginMethod.PAT to "访问令牌")
                methods.forEachIndexed { index, (m, label) ->
                    SegmentedButton(
                        selected = s.method == m,
                        onClick = { vm.setMethod(m) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = methods.size),
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.height(16.dp))

            when (s.method) {
                LoginMethod.PASSWORD -> PasswordForm(s, vm)
                LoginMethod.GITHUB -> GitHubForm(s, vm)
                LoginMethod.PAT -> PatForm(s, vm)
            }

            if (s.error != null) {
                Spacer(Modifier.height(12.dp))
                Card(colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(s.error ?: "", modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (s.twoFactorFlow != null) {
        AlertDialog(
            onDismissRequest = vm::cancelTwoFactor,
            title = { Text("两步验证") },
            text = {
                Column {
                    Text("请输入验证器中的 6 位动态码或备用码。（账号如只绑定了 Passkey，App 无法完成验证，请开启两步验证或改用访问令牌）", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = s.twoFactorCode,
                        onValueChange = vm::setTwoFactorCode,
                        label = { Text("验证码") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { vm.submitTwoFactor() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = { Button(onClick = vm::submitTwoFactor, enabled = !s.busy) { Text("验证") } },
            dismissButton = { TextButton(onClick = vm::cancelTwoFactor) { Text("取消") } },
        )
    }
}

@Composable
private fun PasswordForm(s: LoginUiState, vm: LoginViewModel) {
    var showPassword by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = s.username,
        onValueChange = vm::setUsername,
        label = { Text("用户名") },
        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = s.password,
        onValueChange = vm::setPassword,
        label = { Text("密码") },
        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = { showPassword = !showPassword }) {
                Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
            }
        },
        singleLine = true,
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { vm.loginWithPassword() }),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = s.rememberPassword, onCheckedChange = vm::setRemember)
        Column {
            Text("记住密码", style = MaterialTheme.typography.bodyMedium)
            Text("会话过期后自动重新登录（密码经设备密钥加密保存）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.height(12.dp))
    Button(onClick = vm::loginWithPassword, enabled = !s.busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (s.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text("登录")
    }
}

@Composable
private fun GitHubForm(s: LoginUiState, vm: LoginViewModel) {
    val enabled = s.status?.github_oauth == true
    Text(
        if (s.status == null) "先检测站点地址，以确认站点已启用 GitHub 登录。"
        else if (enabled) "将在应用内打开 GitHub 授权页面，授权后自动完成登录。"
        else "该站点未启用 GitHub OAuth。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(12.dp))
    Button(onClick = vm::startGitHub, enabled = !s.busy && (s.status == null || enabled), modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (s.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text("使用 GitHub 登录")
    }
    if (s.status == null) {
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = vm::checkSite, modifier = Modifier.fillMaxWidth()) { Text("检测站点") }
    }
}

@Composable
private fun PatForm(s: LoginUiState, vm: LoginViewModel) {
    var show by remember { mutableStateOf(false) }
    Text(
        "粘贴 nap_ 开头的访问令牌（网页端「个人设置 → 访问令牌」，或本应用「更多 → 访问令牌」生成）。" +
            "生成时请勾选本应用所需权限：渠道、分组、日志、用户、API Key、兑换码（root 另加系统设置）的查看与编辑。" +
            "旧版 32 位令牌只在服务器升级后 30 天内可用，且无法完成管理用户等需要安全验证的操作。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = s.pat,
        onValueChange = vm::setPat,
        label = { Text("访问令牌") },
        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null) }
        },
        singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { vm.loginWithPat() }),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(12.dp))
    Button(onClick = vm::loginWithPat, enabled = !s.busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (s.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text("验证并登录")
    }
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Spacer(Modifier.width(1.dp)) }
}
