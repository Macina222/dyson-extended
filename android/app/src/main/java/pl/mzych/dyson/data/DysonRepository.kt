package pl.mzych.dyson.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.io.File
import java.util.concurrent.TimeUnit

interface DysonApiService {
    @GET("api/now")
    suspend fun getNow(): DysonNowResponse

    @GET("api/history")
    suspend fun getHistory(@Query("hours") hours: Int): DysonHistoryResponse
}

data class CachedSnapshot(
    val now: DysonNowResponse,
    val history: DysonHistoryResponse,
    val fromCache: Boolean
)

class DysonRepository(context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val endpoints = listOf(
        "http://100.109.88.89:8000/",
        "http://xperia-5-iii:8000/"
    )

    private val services: List<DysonApiService> = endpoints.map { baseUrl ->
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(DysonApiService::class.java)
    }

    private val cacheDir = context.applicationContext.filesDir
    private val nowCacheFile = File(cacheDir, "cache_now.json")
    private fun historyCacheFile(hours: Int) = File(cacheDir, "cache_history_${hours}h.json")

    fun loadCached(hours: Int): CachedSnapshot? {
        return try {
            if (!nowCacheFile.exists()) return null
            val now = json.decodeFromString<DysonNowResponse>(nowCacheFile.readText())
            val hFile = historyCacheFile(hours)
            val history = if (hFile.exists()) {
                json.decodeFromString<DysonHistoryResponse>(hFile.readText())
            } else {
                DysonHistoryResponse(hours = hours, stepMin = 2, points = emptyList())
            }
            CachedSnapshot(now = now, history = history, fromCache = true)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchFresh(hours: Int): Result<CachedSnapshot> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (service in services) {
            try {
                val nowDeferred = async { service.getNow() }
                val historyDeferred = async { service.getHistory(hours) }
                val now = nowDeferred.await()
                val history = historyDeferred.await()

                nowCacheFile.writeText(json.encodeToString(DysonNowResponse.serializer(), now))
                historyCacheFile(hours).writeText(json.encodeToString(DysonHistoryResponse.serializer(), history))

                return@withContext Result.success(
                    CachedSnapshot(now = now, history = history, fromCache = false)
                )
            } catch (t: Throwable) {
                lastError = t
            }
        }
        Result.failure(lastError ?: IllegalStateException("Collector unreachable over Tailscale"))
    }
}