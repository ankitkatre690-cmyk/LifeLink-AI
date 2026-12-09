package com.resq.sos.data

import android.content.Context
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.resq.sos.BuildConfig
import com.resq.sos.core.Prefs
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit

/**
 * Retrofit is rebuilt when the backend URL changes (the URL is user editable so a
 * demo can point at a laptop on the same Wi-Fi).
 */
object ApiClient {

    private const val TIMEOUT_SECONDS = 20L

    @Volatile
    private var cached: Pair<String, ResqApi>? = null

    fun api(context: Context): ResqApi {
        val raw = Prefs(context).baseUrl.trim()
        val base = (if (raw.endsWith("/")) raw else "$raw/")
        cached?.let { (cachedBase, api) -> if (cachedBase == base) return api }

        val client = OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .apply {
                if (BuildConfig.DEBUG) {
                    addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
                }
            }
            .build()

        val api = Retrofit.Builder()
            .baseUrl(base)
            .client(client)
            .addConverterFactory(Wire.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ResqApi::class.java)

        cached = base to api
        return api
    }
}
