package com.huiguang.mindmap.ai

import com.huiguang.mindmap.ui.theme.GlassTokens
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object ModelConnectivity {
    private val client = OkHttpClient.Builder()
        .connectTimeout(GlassTokens.ModelTimeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(GlassTokens.ModelTimeoutSeconds, TimeUnit.SECONDS)
        .writeTimeout(GlassTokens.ModelTimeoutSeconds, TimeUnit.SECONDS)
        .build()

    /** Performs HEAD only and never reads the response body. */
    fun headStatus(url: String): String = try {
        val request = Request.Builder().url(url).head().build()
        client.newCall(request).execute().use { response -> response.code.toString() }
    } catch (_: Exception) {
        "ERR"
    }
}
