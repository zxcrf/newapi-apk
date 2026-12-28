@file:OptIn(ExperimentalLayoutApi::class)

package com.newapi.admin.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiClient
import com.newapi.admin.data.auth.AuthMode
import com.newapi.admin.data.auth.SiteMoveResult
import com.newapi.admin.ui.common.HSpace
import com.newapi.admin.ui.common.VSpace
import com.newapi.admin.ui.theme.StatusColors
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Lets the signed-in site be reached under another of its addresses. It opens and works without the present
 * address answering, because a dead address is the usual reason to come here.
 */
@Composable
fun SiteAddressDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val auth = remember { Graph.store.current }
    val others = remember { Graph.site.others }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val credential = if (auth.mode == AuthMode.PAT) "访问令牌" else "登录会话"
    // What the address will be read as, so that the user confirms the host the credential really goes to.
    val target = ApiClient.normalizeBaseUrl(input)
    val targetUrl = target.toHttpUrlOrNull()
    val ready = targetUrl != null && target != auth.baseUrl

    fun submit() {
        if (!ready || busy) return
        busy = true
        error = null
        scope.launch {
            // Switching rebuilds the screens under this dialog, which must not stop the switch half way.
            val result = withContext(NonCancellable) {
                Graph.site.moveTo(target).also { if (it is SiteMoveResult.Moved) Graph.notify("已切换到 ${it.address}") }
            }
            busy = false
            when (result) {
                is SiteMoveResult.Moved -> onDismiss()
                is SiteMoveResult.Failed -> error = result.message
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("更换服务端地址") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "换到同一个站点的另一个地址。登录、关注的用户、充值约定和预警设置都保留，不用重新填$credential。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VSpace(12)
                Text("当前地址", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(auth.baseUrl, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                VSpace(12)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; error = null },
                    label = { Text("新地址") },
                    placeholder = { Text("https://api.example.com") },
                    singleLine = true,
                    enabled = !busy,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (others.isNotEmpty()) {
                    VSpace(8)
                    Text("用过的地址", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { address ->
                            AssistChip(onClick = { input = address; error = null }, enabled = !busy, label = { Text(address.substringAfter("://")) })
                        }
                    }
                }
                val failure = error
                when {
                    failure != null -> {
                        VSpace(8)
                        Text("$failure。地址没有更改，仍在使用当前地址。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    ready -> {
                        VSpace(8)
                        Text(
                            "${credential}会发到 $target 验证，确认是同一个账号后才切换，否则保留当前地址。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (targetUrl?.isHttps == false) {
                            Text("这个地址没有加密（http），${credential}会以明文传输。", style = MaterialTheme.typography.bodySmall, color = StatusColors.warn)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = ::submit, enabled = ready && !busy) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    HSpace(8)
                }
                Text(if (busy) "验证中" else "验证并切换")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } },
    )
}
