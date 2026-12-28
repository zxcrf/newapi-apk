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
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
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
    var confirmLogout by remember { mutableStateOf(false) }
    var changeAddress by remember { mutableStateOf(false) }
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
                        Row(Modifier.clickable(onClickLabel = "更换服务端地址") { changeAddress = true }, verticalAlignment = Alignment.CenterVertically) {
                            Text(auth.baseUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row {
                            when (auth.mode) {
                                AuthMode.SESSION -> InfoChip("会话登录" + if (auth.password.isNotBlank()) " · 自动续期" else "")
                                AuthMode.PAT -> WarnChip(if (auth.pat.startsWith("nap_")) "访问令牌" else "旧版访问令牌")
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
                        MenuRow(Icons.Default.AccountBalanceWallet, "上游对账", "上游余额、账单核对与余额预警") { onNavigate(Routes.UPSTREAM) }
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
                    MenuRow(Icons.Default.SwapHoriz, "更换服务端地址", "域名不稳定时换到站点的另一个地址，不用重新登录") { changeAddress = true }
                    HorizontalDivider()
                    MenuRow(Icons.Default.VpnKey, "访问令牌", "生成 / 吊销 nap_ 访问令牌，用于访问令牌登录或脚本调用") { onNavigate(Routes.ACCESS_TOKENS) }
                    HorizontalDivider()
                    MenuRow(Icons.Default.Logout, "退出登录", "清除本机保存的会话与密码", danger = true) { confirmLogout = true }
                }
            }

            SectionTitle("关于", Modifier.padding(top = 12.dp))
            Text(
                "New API 管理 v${BuildConfig.VERSION_NAME}\n适配 new-api v1.0.0-rc.41 及 tokengo 二开（Bearer 会话 + 刷新 Cookie / nap_ 访问令牌，敏感操作需安全验证）。\n所有数据均直接与你的站点通信，不经过任何第三方服务器。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (changeAddress) SiteAddressDialog(onDismiss = { changeAddress = false })
    if (confirmLogout) {
        ConfirmDialog("退出登录", "确定退出？将清除本机保存的登录会话与密码。", onConfirm = { confirmLogout = false; scope.launch { Graph.service.logout() } }, onDismiss = { confirmLogout = false }, confirmText = "退出", destructive = true)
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
