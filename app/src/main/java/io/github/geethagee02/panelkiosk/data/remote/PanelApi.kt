package io.github.geethagee02.panelkiosk.data.remote

import io.github.geethagee02.panelkiosk.domain.PanelEvent
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

/** Retrofit client for the Node API in /api (port 8794). */
interface PanelApi {
    @POST("events")
    suspend fun postEvent(@Body event: EventDto): Response<Unit>

    @GET("status")
    suspend fun status(): StatusDto

    companion object {
        fun create(baseUrl: String): PanelApi {
            val http = OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(http)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(PanelApi::class.java)
        }
    }
}

data class EventDto(
    val clientId: String,
    val machineId: String,
    val type: String,
    val message: String,
    val severity: Int,
    val createdAt: Long,
)

data class StatusDto(
    val ok: Boolean,
    val events: Int,
    val openAlarms: Int,
    val lastEventAt: Long?,
)

fun PanelEvent.toDto() = EventDto(
    clientId = clientId,
    machineId = machineId,
    type = type.name.lowercase(),
    message = message,
    severity = severity,
    createdAt = createdAt,
)
