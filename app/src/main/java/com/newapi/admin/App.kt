package com.newapi.admin

import android.app.Application
import android.content.Context
import com.newapi.admin.data.FollowStore
import com.newapi.admin.data.api.ApiClient
import com.newapi.admin.data.api.NewApiService
import com.newapi.admin.data.auth.PersistentCookieJar
import com.newapi.admin.data.auth.SessionStore
import kotlinx.coroutines.flow.MutableSharedFlow

/** Tiny service locator; the app is small enough that a DI framework would only add build risk. */
object Graph {
    lateinit var store: SessionStore
        private set
    lateinit var client: ApiClient
        private set
    lateinit var service: NewApiService
        private set

    lateinit var follows: FollowStore
        private set

    /** One-line notices surfaced as snackbars by the root scaffold. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 16)

    fun notify(message: String) {
        if (message.isNotBlank()) messages.tryEmit(message)
    }

    fun init(context: Context) {
        if (::store.isInitialized) return
        store = SessionStore(context.applicationContext)
        follows = FollowStore(context.applicationContext, store)
        client = ApiClient(store, PersistentCookieJar(store))
        service = NewApiService(client, store)
    }
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}
