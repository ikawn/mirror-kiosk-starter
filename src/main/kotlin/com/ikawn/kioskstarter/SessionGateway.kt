package com.ikawn.kioskstarter

import com.ikawn.mirror.MirrorSessionProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

// Only the demo operator's single-use code crosses this boundary.
// Never send it to a URL supplied by a shopper or a redirect.
internal object SessionGateway {
    private val http = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(25, TimeUnit.SECONDS).build()

    fun provider(ticket: String) = MirrorSessionProvider { id, model ->
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("model", model.apiName).toString()
            val request = Request.Builder().url(BuildConfig.SESSION_ENDPOINT)
                .header("Authorization", "Bearer $ticket")
                .header("Idempotency-Key", id.toString())
                .post(body.toRequestBody("application/json".toMediaType())).build()
            http.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Session unavailable" }
                response.body?.string() ?: error("Missing session")
            }
        }
    }
}
