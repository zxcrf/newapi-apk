package com.newapi.admin.data.alerts

import android.content.Context
import com.newapi.admin.data.AppJson
import com.newapi.admin.data.auth.SessionStore
import com.newapi.admin.data.withSiteCopied
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

@Serializable
data class SiteAlerts(val config: AlertConfig = AlertConfig(), val state: AlertState = AlertState())

/** Alert rules and progress, kept on this device per site URL because wallet ids only mean something within a site. */
class AlertStore(context: Context, private val session: SessionStore) {
    private val prefs = context.getSharedPreferences("newapi_alerts", Context.MODE_PRIVATE)
    private val serializer = MapSerializer(String.serializer(), SiteAlerts.serializer())
    private val bySite = MutableStateFlow(load())

    /** The site that is currently signed in. */
    val site: Flow<SiteAlerts> = combine(session.state, bySite) { s, all -> all[s.baseUrl] ?: SiteAlerts() }.distinctUntilChanged()
    val current: SiteAlerts get() = bySite.value[session.current.baseUrl] ?: SiteAlerts()

    private fun load(): Map<String, SiteAlerts> =
        prefs.getString(KEY, null)?.let { runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull() } ?: emptyMap()

    fun editConfig(transform: (AlertConfig) -> AlertConfig) = edit(session.current.baseUrl) { it.copy(config = transform(it.config)) }

    /** A changed rule starts afresh, so a wallet already below its new line is reported again. */
    fun setRule(accountId: Int, rule: WalletRule) = edit(session.current.baseUrl) {
        val wallets = if (rule == WalletRule()) it.config.wallets - accountId else it.config.wallets + (accountId to rule)
        it.copy(config = it.config.copy(wallets = wallets), state = it.state.copy(low = it.state.low - accountId))
    }

    fun saveState(baseUrl: String, state: AlertState) = edit(baseUrl) { it.copy(state = state) }

    /** Gives [to] the rules and progress of [from]: the same site under another address. */
    @Synchronized
    fun copySite(from: String, to: String) = save(bySite.value.withSiteCopied(from, to))

    @Synchronized
    fun dropSite(site: String) = save(bySite.value - site)

    @Synchronized
    private fun edit(baseUrl: String, transform: (SiteAlerts) -> SiteAlerts) =
        save(bySite.value + (baseUrl to transform(bySite.value[baseUrl] ?: SiteAlerts())))

    private fun save(next: Map<String, SiteAlerts>) {
        prefs.edit().putString(KEY, AppJson.encodeToString(serializer, next)).apply()
        bySite.value = next
    }

    private companion object {
        const val KEY = "alerts_by_site"
    }
}
