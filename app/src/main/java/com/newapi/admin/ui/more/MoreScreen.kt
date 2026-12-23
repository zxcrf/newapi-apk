@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui.more

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.newapi.admin.ui.common.CompactTopBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.newapi.admin.BuildConfig
import com.newapi.admin.Graph
import com.newapi.admin.data.Format
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.model.UserRole
import com.newapi.admin.ui.Routes
import com.newapi.admin.ui.common.ConfirmDialog
import com.newapi.admin.ui.common.InfoChip
import com.newapi.admin.ui.common.SectionTitle
import com.newapi.admin.ui.common.WarnChip
import kotlinx.coroutines.launch

@Composable
fun MoreScreen(onNavigate: (String) -> Unit) {
    val auth by Graph.store.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmPat by remember { mutableStateOf(false) }
    var generatedPat by remember { mutableStateOf<String?>(null) }
    val user = auth.user
    val isRoot = user?.isRoot == true

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = { CompactTopBar(title = { Text("更多") }, scrollBehavior = scrollBehavior) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(user?.display_name?.ifBlank { null } ?: user?.username ?: auth.username, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("@${user?.username ?: auth.username} · ${UserRole.label(user?.role ?: 0)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.height(4.dp))
                        Text(auth.baseUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer, fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.height(6.dp))
                        Row {
                            when (auth.mode) {
                                AuthMode.SESSION -> InfoChip("会话登录" + if (auth.password.isNotBlank()) " · 自动续期" else "")
                                AuthMode.PAT -> WarnChip("访问令牌")
                                AuthMode.NONE -> {}
                            }
                            Spacer(Modifier.width(6.dp))
                            if (user != null) InfoChip("余额 ${Format.quota(user.quota)}")
                        }
                    }
                }
            }

            SectionTitle("管理", Modifier.padding(top = 12.dp))
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column {
                    MenuRow(Icons.Default.Star, "我关注的用户", "集中查看余额与使用情况") { onNavigate(Routes.FOLLOWS) }
                    HorizontalDivider()
                    MenuRow(Icons.Default.Key, "我的令牌", "当前账号的 API Key") { onNavigate(Routes.TOKENS) }
                    HorizontalDivider()
                    MenuRow(Icons.Default.CardGiftcard, "兑换码", "生成 / 管理充值兑换码") { onNavigate(Routes.REDEMPTIONS) }
                    HorizontalDivider()
                    MenuRow(Icons.Default.AttachMoney, "模型定价", "查看站点模型倍率与价格") { onNavigate(Routes.PRICING) }
                    if (isRoot) {
                        HorizontalDivider()
                        MenuRow(Icons.Default.Tune, "系统设置", "原始配置项（仅超级管理员）") { onNavigate(Routes.OPTIONS) }
                    }
                }
            }

            SectionTitle("账号", Modifier.padding(top = 12.dp))
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column {
                    MenuRow(Icons.Default.Refresh, "刷新账号信息", "重新拉取余额与角色") {
                        scope.launch {
                            when (val r = Graph.service.self()) {
                                is ApiResult.Ok -> Graph.notify("已刷新")
                                is ApiResult.Err -> Graph.notify(r.message)
                            }
                        }
                    }
                    HorizontalDivider()
                    MenuRow(Icons.Default.VpnKey, "生成系统访问令牌", "用于「访问令牌」方式登录本应用或脚本调用；会使旧令牌失效") { confirmPat = true }
                    HorizontalDivider()
                    MenuRow(Icons.Default.Logout, "退出登录", "清除本机保存的会话与密码", danger = true) { confirmLogout = true }
                }
            }

            SectionTitle("关于", Modifier.padding(top = 12.dp))
            Text(
                "New API 管理 v${BuildConfig.VERSION_NAME}\n针对 new-api v1.0.0-rc 系列的面板接口开发（Bearer 会话 + 刷新 Cookie / PAT）。\n所有数据均直接与你的站点通信，不经过任何第三方服务器。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmLogout) {
        ConfirmDialog("退出登录", "确定退出？将清除本机保存的登录会话与密码。", onConfirm = { confirmLogout = false; scope.launch { Graph.service.logout() } }, onDismiss = { confirmLogout = false }, confirmText = "退出", destructive = true)
    }
    if (confirmPat) {
        ConfirmDialog(
            "生成系统访问令牌",
            "将为当前账号生成新的系统访问令牌（PAT）。如果你在别处使用旧令牌，它将立即失效。",
            onConfirm = {
                confirmPat = false
                scope.launch {
                    when (val r = Graph.service.generateAccessToken()) {
                        is ApiResult.Ok -> generatedPat = r.data
                        is ApiResult.Err -> Graph.notify(r.message)
                    }
                }
            },
            onDismiss = { confirmPat = false },
        )
    }
    generatedPat?.let { pat ->
        AlertDialog(
            onDismissRequest = { generatedPat = null },
            title = { Text("系统访问令牌") },
            text = {
                Column {
                    Text("请立即保存，关闭后无法再次查看。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                    Text(pat, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { Button(onClick = { clipboard.setText(AnnotatedString(pat)); Graph.notify("已复制"); generatedPat = null }) { Text("复制并关闭") } },
            dismissButton = { TextButton(onClick = { generatedPat = null }) { Text("关闭") } },
        )
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
