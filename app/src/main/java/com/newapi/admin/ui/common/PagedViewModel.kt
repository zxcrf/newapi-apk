package com.newapi.admin.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newapi.admin.Graph
import com.newapi.admin.data.api.ApiResult
import com.newapi.admin.data.model.Paged
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ListUiState<T>(
    val items: List<T> = emptyList(),
    val page: Int = 1,
    val total: Int = 0,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val initialized: Boolean = false,
) {
    val hasMore: Boolean get() = items.size < total
}

/** Shared paging behaviour: pull-to-refresh, infinite scroll, in-place item updates. */
abstract class PagedViewModel<T>(val pageSize: Int = 20) : ViewModel() {
    private val _state = MutableStateFlow(ListUiState<T>())
    val state: StateFlow<ListUiState<T>> = _state
    private var job: Job? = null

    protected abstract suspend fun fetch(page: Int): ApiResult<Paged<T>>

    /**
     * Stable identity used to de-duplicate pages. Lists such as logs grow at the top while the user pages,
     * so page N+1 can repeat rows already shown; feeding duplicates to LazyColumn keys crashes the app.
     */
    protected abstract fun keyOf(item: T): Any

    private fun merge(existing: List<T>, incoming: List<T>): List<T> {
        val seen = HashSet<Any>(existing.size + incoming.size)
        val out = ArrayList<T>(existing.size + incoming.size)
        for (item in existing) if (seen.add(keyOf(item))) out.add(item)
        for (item in incoming) if (seen.add(keyOf(item))) out.add(item)
        return out
    }

    fun refresh(silent: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = !silent && it.items.isEmpty(), refreshing = silent || it.items.isNotEmpty(), loadingMore = false, error = null) }
            when (val r = fetch(1)) {
                is ApiResult.Ok -> _state.update {
                    it.copy(items = merge(emptyList(), r.data.items), page = 1, total = r.data.total, loading = false, refreshing = false, error = null, initialized = true)
                }
                is ApiResult.Err -> _state.update {
                    if (it.items.isEmpty()) it.copy(loading = false, refreshing = false, error = r.message, initialized = true)
                    else { Graph.notify(r.message); it.copy(loading = false, refreshing = false, initialized = true) }
                }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.refreshing || s.loadingMore || !s.hasMore) return
        job = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            val next = s.page + 1
            when (val r = fetch(next)) {
                is ApiResult.Ok -> _state.update {
                    it.copy(items = merge(it.items, r.data.items), page = next, total = r.data.total, loadingMore = false)
                }
                is ApiResult.Err -> { Graph.notify(r.message); _state.update { it.copy(loadingMore = false) } }
            }
        }
    }

    fun ensureLoaded() {
        if (!_state.value.initialized && !_state.value.loading) refresh()
    }

    protected fun replaceItem(predicate: (T) -> Boolean, transform: (T) -> T) {
        _state.update { s -> s.copy(items = s.items.map { if (predicate(it)) transform(it) else it }) }
    }

    protected fun removeItem(predicate: (T) -> Boolean) {
        _state.update { s -> s.copy(items = s.items.filterNot(predicate), total = (s.total - 1).coerceAtLeast(0)) }
    }
}
