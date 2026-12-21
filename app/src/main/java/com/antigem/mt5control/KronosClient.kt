package com.antigem.mt5control

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class KronosForecastBar(
    val t: Long,
    val o: Double,
    val h: Double,
    val l: Double,
    val c: Double,
    val v: Double,
)

data class KronosBandPoint(
    val t: Long,
    val lo: Double,
    val hi: Double,
)

data class KronosForecastResult(
    val symbol: String,
    val timeframe: String,
    val predLen: Int,
    val forecast: List<KronosForecastBar>,
    val band: List<KronosBandPoint>,
    val lastClose: Double,
    val expectedChangePct: Double,
    val bias: String,
    val confidence: Double,
    val model: String,
    val generatedAt: Long,
)

class KronosException(message: String) : Exception(message)

/** Thin OkHttp client for the Render-hosted Kronos forecast service. */
object KronosClient {
    private const val JSON_MEDIA = "application/json; charset=utf-8"
    private val mediaType = JSON_MEDIA.toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(150, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(155, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    suspend fun fetchForecast(
        context: Context,
        symbol: String,
        timeframe: String,
        bars: List<OhlcBar>,
        predLen: Int = 24,
        sampleCount: Int = 3,
        paths: Int = 3,
        temperature: Double = 1.0,
        topP: Double = 0.9,
    ): Result<KronosForecastResult> = withContext(Dispatchers.IO) {
        try {
            val cleanBars = bars.filter {
                it.t > 0L && it.o > 0.0 && it.h > 0.0 && it.l > 0.0 && it.c > 0.0 &&
                    it.o.isFinite() && it.h.isFinite() && it.l.isFinite() && it.c.isFinite()
            }.takeLast(512)
            if (cleanBars.size < 32) {
                return@withContext Result.failure(KronosException("Need at least 32 bars for a Kronos forecast"))
            }
            val body = JSONObject()
            body.put("symbol", symbol)
            body.put("timeframe", timeframe)
            val arr = JSONArray()
            for (b in cleanBars) {
                val o = JSONObject()
                o.put("t", b.t)
                o.put("o", b.o)
                o.put("h", b.h)
                o.put("l", b.l)
                o.put("c", b.c)
                o.put("v", b.v.toDouble())
                arr.put(o)
            }
            body.put("bars", arr)
            body.put("pred_len", predLen.coerceIn(1, 120))
            body.put("sample_count", sampleCount.coerceIn(1, 8))
            body.put("paths", paths.coerceIn(0, 5))
            body.put("T", temperature.coerceIn(0.1, 2.0))
            body.put("top_p", topP.coerceIn(0.1, 1.0))

            val token = KronosConfig.kronosToken(context)
            val reqBuilder = Request.Builder()
                .url(KronosConfig.forecastUrl(context))
                .post(body.toString().toRequestBody(mediaType))
                .header("Accept", "application/json")
            if (token.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $token")
                reqBuilder.header("X-API-Key", token)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = try {
                    if (text.isBlank()) null else JSONObject(text)
                } catch (_: Exception) {
                    null
                }
                if (!resp.isSuccessful) {
                    val code = json?.optString("error", "").orEmpty()
                    val detail = json?.optString("detail", "").orEmpty()
                    val message = when {
                        resp.code == 503 || code == "model_loading" ->
                            "Kronos is loading the model — try again in a moment"
                        resp.code == 401 -> "Kronos token missing or rejected"
                        resp.code == 400 -> detail.takeIf { it.isNotBlank() } ?: "Invalid Kronos request"
                        resp.code == 500 -> "Kronos inference failed"
                        else -> "Kronos service error (HTTP ${resp.code})"
                    }
                    return@withContext Result.failure(KronosException(message))
                }
                if (json == null) {
                    return@withContext Result.failure(KronosException("Kronos returned an unreadable response"))
                }
                val forecastList = mutableListOf<KronosForecastBar>()
                val fArr = json.optJSONArray("forecast")
                if (fArr != null) {
                    for (i in 0 until fArr.length()) {
                        val o = fArr.optJSONObject(i) ?: continue
                        forecastList.add(
                            KronosForecastBar(
                                t = o.optLong("t", 0L),
                                o = o.optDouble("o", Double.NaN),
                                h = o.optDouble("h", Double.NaN),
                                l = o.optDouble("l", Double.NaN),
                                c = o.optDouble("c", Double.NaN),
                                v = o.optDouble("v", 0.0),
                            )
                        )
                    }
                }
                val bandList = mutableListOf<KronosBandPoint>()
                val bArr = json.optJSONArray("band")
                if (bArr != null) {
                    for (i in 0 until bArr.length()) {
                        val o = bArr.optJSONObject(i) ?: continue
                        bandList.add(
                            KronosBandPoint(
                                t = o.optLong("t", 0L),
                                lo = o.optDouble("lo", Double.NaN),
                                hi = o.optDouble("hi", Double.NaN),
                            )
                        )
                    }
                }
                if (forecastList.isEmpty()) {
                    return@withContext Result.failure(KronosException("Kronos returned no forecast bars"))
                }
                val result = KronosForecastResult(
                    symbol = json.optString("symbol", symbol),
                    timeframe = json.optString("timeframe", timeframe),
                    predLen = json.optInt("pred_len", forecastList.size),
                    forecast = forecastList,
                    band = bandList,
                    lastClose = json.optDouble("last_close", 0.0),
                    expectedChangePct = json.optDouble("expected_change_pct", 0.0),
                    bias = json.optString("bias", "neutral").lowercase(),
                    confidence = json.optDouble("confidence", 0.0).coerceIn(0.0, 1.0),
                    model = json.optString("model", ""),
                    generatedAt = json.optLong("generated_at", System.currentTimeMillis()),
                )
                Result.success(result)
            }
        } catch (e: IOException) {
            Result.failure(KronosException("Could not reach Kronos forecast service"))
        } catch (e: Exception) {
            Result.failure(KronosException(e.message?.takeIf { it.isNotBlank() } ?: "Kronos request failed"))
        }
    }

    /** Non-blocking GET /health for the Agent API settings card. */
    suspend fun checkHealth(context: Context): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val token = KronosConfig.kronosToken(context)
            val reqBuilder = Request.Builder()
                .url(KronosConfig.healthUrl(context))
                .get()
                .header("Accept", "application/json")
            if (token.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $token")
                reqBuilder.header("X-API-Key", token)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = try {
                    if (text.isBlank()) null else JSONObject(text)
                } catch (_: Exception) {
                    null
                }
                if (!resp.isSuccessful || json == null) {
                    return@withContext Result.failure(
                        KronosException(
                            if (resp.code == 503) "Kronos service unavailable" else "Kronos health check failed (HTTP ${resp.code})"
                        )
                    )
                }
                Result.success(json)
            }
        } catch (e: Exception) {
            Result.failure(KronosException("Could not reach Kronos forecast service"))
        }
    }
}
