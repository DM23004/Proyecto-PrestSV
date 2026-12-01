package com.ues.prestsv.sync

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

// ───────────── DTOs que coinciden 1:1 con server.js ─────────────

data class UserDto(
    val id: String,
    val uid: String,
    val nombre: String,
    val email: String,
    val rol: String,
    val preferenciaTema: Boolean = false,
    val notificacionesActivas: Boolean = true
)

data class RegistroRequest(val nombre: String)

data class UpdateMeRequest(
    val nombre: String? = null,
    val preferenciaTema: Boolean? = null,
    val notificacionesActivas: Boolean? = null
)

data class ClienteDto(
    val id: String,
    val nombreCompleto: String,
    val dui: String,
    val telefono: String,
    val direccion: String?,
    val estadoGeneral: String
)

data class ClienteRequest(
    val nombreCompleto: String,
    val dui: String,
    val telefono: String,
    val direccion: String?,
    val estadoGeneral: String
)

data class ClienteEmbeddedDto(
    val id: String,
    val nombreCompleto: String,
    val dui: String,
    val telefono: String
)

data class PrestamoDto(
    val id: String,
    val montoPrestado: Double,
    val tasaInteres: Double,
    val montoTotal: Double,
    val saldoPendiente: Double,
    val plazoMeses: Int,
    val fechaInicio: String,
    val diaPagoMensual: Int,
    val estado: String,
    val cuotasPagadas: Int,
    val cargoMoraFijo: Double,
    val cliente: ClienteEmbeddedDto
) {
    fun fechaInicioDate(): Date = IsoDateHelper.parse(fechaInicio)
}

data class PrestamoRequest(
    val clienteId: String,
    val montoPrestado: Double,
    val tasaInteres: Double,
    val montoTotal: Double,
    val saldoPendiente: Double,
    val plazoMeses: Int,
    val fechaInicio: String,
    val diaPagoMensual: Int,
    val estado: String,
    val cuotasPagadas: Int,
    val cargoMoraFijo: Double
)

data class PatchPrestamoRequest(
    val estado: String,
    val estadoCliente: String? = null
)

data class PatchPrestamoResponse(
    val id: String,
    val estado: String
)

data class PagoDto(
    val id: String,
    val montoPagado: Double,
    val cargoMoraPagado: Double,
    val tipoPago: String,
    val fechaPago: String
) {
    fun fechaPagoDate(): Date = IsoDateHelper.parse(fechaPago)
}

data class PagoRequest(
    val prestamoId: String,
    val montoPagado: Double,
    val cargoMoraPagado: Double,
    val tipoPago: String,
    val fechaPago: String,
    val nuevoSaldo: Double,
    val nuevasCuotasPagadas: Int,
    val nuevoEstado: String
)

data class PutPagoResponse(
    val id: String,
    val creado: Boolean
)

// ───────────── Utilidad para fechas ISO-8601 (PostgreSQL timestamptz) ─────────────

object IsoDateHelper {
    private val patterns = arrayOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX"
    )

    fun format(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(millis))
    }

    fun parse(iso: String?): Date {
        if (iso.isNullOrBlank()) return Date()
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val parsed = sdf.parse(iso)
                if (parsed != null) return parsed
            } catch (_: Exception) {}
        }
        return Date()
    }
}

// ───────────── Interfaz Retrofit (DAO Remoto REST) ─────────────

interface PrestsvApiService {

    @POST("auth/registro")
    suspend fun registrarUsuario(@Body body: RegistroRequest): UserDto

    @GET("me")
    suspend fun getMe(): UserDto

    @PATCH("me")
    suspend fun updateMe(@Body body: UpdateMeRequest): UserDto

    @GET("clientes")
    suspend fun getClientes(): List<ClienteDto>

    @GET("clientes/{id}")
    suspend fun getClienteById(@Path("id") id: String): ClienteDto

    @PUT("clientes/{id}")
    suspend fun putCliente(
        @Path("id") id: String,
        @Body body: ClienteRequest
    ): ClienteDto

    @GET("prestamos")
    suspend fun getPrestamos(): List<PrestamoDto>

    @GET("clientes/{id}/prestamos")
    suspend fun getPrestamosByCliente(@Path("id") clienteId: String): List<PrestamoDto>

    @PUT("prestamos/{id}")
    suspend fun putPrestamo(
        @Path("id") id: String,
        @Body body: PrestamoRequest
    ): PrestamoDto

    @PATCH("prestamos/{id}")
    suspend fun patchPrestamo(
        @Path("id") id: String,
        @Body body: PatchPrestamoRequest
    ): PatchPrestamoResponse

    @GET("prestamos/{id}/pagos")
    suspend fun getPagosByPrestamo(@Path("id") prestamoId: String): List<PagoDto>

    @PUT("pagos/{id}")
    suspend fun putPago(
        @Path("id") id: String,
        @Body body: PagoRequest
    ): PutPagoResponse
}

// ───────────── Singleton Cliente REST con Token Firebase Auth ─────────────

object PrestsvApiClient {
    private const val BASE_URL = "https://prestsv-api.duckdns.org/api/v1/"

    private val authInterceptor = Interceptor { chain ->
        val user = FirebaseAuth.getInstance().currentUser
        val token = if (user != null) {
            try {
                Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS).token
            } catch (_: Exception) {
                null
            }
        } else null

        val reqBuilder = chain.request().newBuilder()
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }
        chain.proceed(reqBuilder.build())
    }

    private val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val api: PrestsvApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(PrestsvApiService::class.java)
    }
}