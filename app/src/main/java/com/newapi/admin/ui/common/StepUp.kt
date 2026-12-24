package com.newapi.admin.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject

/**
 * Step-up verification required by rc.41 for sensitive actions (managing users, revealing channel keys,
 * creating access tokens). The server issues a one-time proof for a scope plus the exact action details
 * (`context`) through `POST /api/verify`; the proof goes into `X-Security-Proof` and expires after a minute.
 *
 * The app supports the two factors it can collect in a dialog: a TOTP / backup code, or the account password
 * (accepted only when the account has neither 2FA nor a passkey).
 */
object StepUp {
    data class Prompt(
        val title: String,
        val methods: List<String>,
        val error: String?,
        val reply: CompletableDeferred<Answer?>,
    )

    data class Answer(val method: String, val secret: String)

    private val _prompt = MutableStateFlow<Prompt?>(null)
    val prompt: StateFlow<Prompt?> = _prompt

    private val supported = listOf("2fa", "password")
    private val retryable = setOf("SECURITY_VERIFICATION_FAILED", "TWOFA_CODE_INVALID")

    /** Asks the user to verify and returns a proof token for [scope] / [context]. */
    suspend fun proof(scope: String, context: JsonObject, title: String): ApiResult<String> {
        val requirements = when (val r = Graph.service.verificationMethods(scope)) {
            is ApiResult.Ok -> r.data
            is ApiResult.Err -> return r
        }
        val usable = supported.filter { m -> requirements.methods.any { it.method == m && it.available } }
        if (usable.isEmpty()) {
            val enrolled = requirements.methods.joinToString("、") { methodLabel(it.method) }
            val reason = requirements.methods.firstOrNull { it.reason.isNotBlank() && it.method in supported }?.reason
            return ApiResult.Err(
                reason ?: "此操作需要 ${enrolled.ifBlank { "安全" }} 验证，App 只支持两步验证码或账号密码。请为账号开启两步验证（2FA），或在网页端完成此操作。",
                code = "STEP_UP_UNSUPPORTED",
            )
        }
        var error: String? = null
        while (true) {
            val reply = CompletableDeferred<Answer?>()
            _prompt.value = Prompt(title, usable, error, reply)
            val answer = try {
                reply.await()
            } finally {
                _prompt.value = null
            }
            if (answer == null) return ApiResult.Err("已取消安全验证", code = CANCELLED)
            when (val r = Graph.service.verify(scope, context, answer.method, answer.secret, requirements.password_encryption_enabled)) {
                is ApiResult.Ok -> return r
                is ApiResult.Err -> if (r.code in retryable) error = r.message else return r
            }
        }
    }

    /**
     * Runs [call] without a proof first; when the server answers `SECURITY_PROOF_REQUIRED` the user verifies
     * and the call is repeated once with the proof. Servers that predate step-up never ask.
     */
    suspend fun <T> run(scope: String, context: JsonObject, title: String, call: suspend (proof: String?) -> ApiResult<T>): ApiResult<T> {
        val first = call(null)
        if (first !is ApiResult.Err || first.code != "SECURITY_PROOF_REQUIRED") return first
        return when (val p = proof(scope, context, title)) {
            is ApiResult.Ok -> call(p.data)
            is ApiResult.Err -> p
        }
    }

    const val CANCELLED = "STEP_UP_CANCELLED"

    fun methodLabel(method: String): String = when (method) {
        "2fa" -> "两步验证"
        "password" -> "账号密码"
        "passkey" -> "Passkey"
        "oauth" -> "第三方账号"
        else -> method
    }
}

/** Renders the pending [StepUp] prompt; placed once at the app root. */
@Composable
fun StepUpHost() {
    val prompt by StepUp.prompt.collectAsStateWithLifecycle()
    val p = prompt ?: return
    var method by remember(p) { mutableStateOf(p.methods.first()) }
    var secret by remember(p) { mutableStateOf("") }
    fun submit() {
        if (secret.isNotBlank()) p.reply.complete(StepUp.Answer(method, secret))
    }
    AlertDialog(
        onDismissRequest = { p.reply.complete(null) },
        title = { Text("安全验证") },
        text = {
            Column {
                Text("「${p.title}」需要验证身份，验证结果 1 分钟内有效且只能使用一次。", style = MaterialTheme.typography.bodySmall)
                if (p.methods.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    ChipRow(options = p.methods.map { it to StepUp.methodLabel(it) }, selected = method, onSelect = { method = it; secret = "" })
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = if (method == "2fa") it.filter { c -> c.isLetterOrDigit() || c == '-' }.take(16) else it },
                    label = { Text(if (method == "2fa") "6 位动态码或备用码" else "账号密码") },
                    singleLine = true,
                    visualTransformation = if (method == "password") PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (method == "2fa") KeyboardType.Ascii else KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    isError = p.error != null,
                    supportingText = if (p.error != null) { { Text(p.error) } } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { Button(onClick = { submit() }, enabled = secret.isNotBlank()) { Text("验证") } },
        dismissButton = { TextButton(onClick = { p.reply.complete(null) }) { Text("取消") } },
    )
}
