package com.rushikesh.eva.network

import android.content.Context
import coil.Coil
import coil.ImageLoader
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object EgAuth {
    private const val PREFS = "eg_auth_prefs"
    private const val KEY_TOKEN = "api_token"

    @Volatile
    private var initialized = false

    @Volatile
    private var coilInitialized = false

    @Volatile
    var apiToken: String = ""
        private set

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val saved = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_TOKEN, "")
                .orEmpty()
                .trim()
            apiToken = saved
            initialized = true
        }
    }

    fun setToken(context: Context, token: String) {
        val clean = token.trim()
        apiToken = clean
        initialized = true
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TOKEN, clean)
            .apply()
    }

    val interceptor: Interceptor = Interceptor { chain ->
        val tok = apiToken
        val req = chain.request()
        if (tok.isNotBlank() && req.header("X-EG-Token").isNullOrBlank()) {
            chain.proceed(
                req.newBuilder()
                    .header("X-EG-Token", tok)
                    .build()
            )
        } else {
            chain.proceed(req)
        }
    }

    fun newClientBuilder(): OkHttpClient.Builder =
        OkHttpClient.Builder().addInterceptor(interceptor)

    fun initCoil(context: Context) {
        init(context)
        if (coilInitialized) return
        synchronized(this) {
            if (coilInitialized) return
            val appCtx = context.applicationContext
            val imgClient = newClientBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
            Coil.setImageLoader(
                ImageLoader.Builder(appCtx)
                    .okHttpClient(imgClient)
                    .build()
            )
            coilInitialized = true
        }
    }
}
