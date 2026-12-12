package com.huiguang.mindmap.ai

import com.huiguang.mindmap.ui.theme.GlassTokens
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The only network call P6-1 makes: download the (future) model manifest and
 * hand the body to [ModelCatalog.parseManifest]. Everything is best-effort —
 * no network, 404, HTML error page, slow mirror all end up as `null`, which the
 * model page renders as the built-in list.
 */
object ModelFetch {
    private val client = OkHttpClient.Builder()
        .connectTimeout(GlassTokens.ModelTimeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(GlassTokens.ModelTimeoutSeconds, TimeUnit.SECONDS)
        .build()

    fun text(url: String): String? = try {
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    } catch (_: Exception) {
        null
    }
}
