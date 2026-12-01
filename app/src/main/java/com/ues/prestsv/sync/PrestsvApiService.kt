package com.ues.prestsv.sync

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException

// ───────────── Estado global de conexión con la API REST ─────────────

enum class ApiStatus {
    VERIFICANDO,
    ONLINE,
    ERROR_API,
    SIN_INTERNET
}

data class ApiConnectionState(
    val status: ApiStatus = ApiStatus.VERIFICANDO,
    val mensaje: String = "Verificando conexión con API REST...",
    val latenciaMs: Long? = null
)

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

// ───────────── Singleton Cliente REST con Token Firebase Auth y Monitor de Salud ─────────────

object PrestsvApiClient {
    private const val BASE_URL = "https://prestsv-api.duckdns.org/api/v1/"

    private val _estadoApi = MutableStateFlow(ApiConnectionState())
    val estadoApi: StateFlow<ApiConnectionState> = _estadoApi.asStateFlow()

    private val verificandoEnCurso = AtomicBoolean(false)
    @Volatile
    private var ultimaVerificacionMillis: Long = 0L

    fun marcarApiOnline(latenciaMs: Long? = null) {
        ultimaVerificacionMillis = System.currentTimeMillis()
        _estadoApi.value = ApiConnectionState(
            status = ApiStatus.ONLINE,
            mensaje = if (latenciaMs != null) {
                "API REST AWS EC2 operativa (${latenciaMs} ms)"
            } else {
                "Conectado y sincronizado con API REST (AWS EC2)"
            },
            latenciaMs = latenciaMs
        )
    }

    fun marcarApiConFallo(motivo: String) {
        ultimaVerificacionMillis = System.currentTimeMillis()
        _estadoApi.value = ApiConnectionState(
            status = ApiStatus.ERROR_API,
            mensaje = motivo,
            latenciaMs = null
        )
    }

    fun marcarSinInternet() {
        _estadoApi.value = ApiConnectionState(
            status = ApiStatus.SIN_INTERNET,
            mensaje = "Sin conexión a internet. Verifica tu Wi-Fi o datos móviles.",
            latenciaMs = null
        )
    }

    fun obtenerMensajeErrorAmigable(error: Throwable?): String {
        return when (error) {
            is SocketTimeoutException ->
                "El servidor API (AWS EC2) no responde. Se agotó el tiempo de espera; verifica si la instancia está encendida."
            is ConnectException ->
                "No se pudo conectar con el servidor API. Es posible que el servicio esté detenido o reiniciando."
            is SocketException ->
                "Se interrumpió la conexión con el servidor API. Inténtalo de nuevo en unos segundos."
            is UnknownHostException ->
                "No se pudo resolver el dominio del servidor. Verifica tu conexión a internet."
            is SSLException ->
                "Error de certificado seguro (SSL/HTTPS) al conectar con el servidor."
            is HttpException -> when (error.code()) {
                401, 403 -> "Sesión no autorizada o sin permisos para acceder al servidor."
                404 -> "Recurso no encontrado en el servidor API."
                502, 503, 504 -> "El servidor API está temporalmente fuera de servicio (Error ${error.code()})."
                in 500..599 -> "Error interno en el servidor API (Código ${error.code()})."
                else -> "Error del servidor (HTTP ${error.code()})."
            }
            is IOException ->
                "Error de red al comunicarse con el servidor API. Inténtalo nuevamente."
            else ->
                "No se pudo completar la comunicación con el servidor. Inténtalo nuevamente."
        }
    }

    private val statusTrackerInterceptor = Interceptor { chain ->
        val inicio = System.currentTimeMillis()
        try {
            val response = chain.proceed(chain.request())
            val latencia = (System.currentTimeMillis() - inicio).coerceAtLeast(1L)
            if (response.code in 200..499) {
                marcarApiOnline(latencia)
            } else if (response.code >= 500) {
                marcarApiConFallo("El servidor API está fuera de servicio (HTTP ${response.code}).")
            }
            response
        } catch (e: IOException) {
            marcarApiConFallo(obtenerMensajeErrorAmigable(e))
            throw e
        }
    }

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
            .addInterceptor(statusTrackerInterceptor)
            .addInterceptor(logging)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val pingClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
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

    /**
     * Comprueba si el servidor API en EC2 responde realmente.
     * Un código HTTP 200..499 (incluyendo 401 en Login/Registro) confirma que EC2 y Node.js están activos.
     */
    suspend fun verificarConexionApi(context: Context, force: Boolean = false): ApiConnectionState {
        if (!SessionAndOfflineAuthManager.hayInternet(context)) {
            marcarSinInternet()
            return _estadoApi.value
        }

        val ahora = System.currentTimeMillis()
        if (!force && (ahora - ultimaVerificacionMillis) < 8_000L && _estadoApi.value.status != ApiStatus.VERIFICANDO) {
            return _estadoApi.value
        }

        if (!verificandoEnCurso.compareAndSet(false, true)) {
            return _estadoApi.value
        }

        if (force || _estadoApi.value.status == ApiStatus.VERIFICANDO) {
            _estadoApi.value = ApiConnectionState(
                status = ApiStatus.VERIFICANDO,
                mensaje = "Verificando conexión con API REST..."
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                val inicio = System.currentTimeMillis()
                val req = Request.Builder()
                    .url("${BASE_URL}me")
                    .get()
                    .build()

                pingClient.newCall(req).execute().use { resp ->
                    val latencia = (System.currentTimeMillis() - inicio).coerceAtLeast(1L)
                    if (resp.code in 200..499) {
                        marcarApiOnline(latencia)
                    } else {
                        marcarApiConFallo("El servidor API respondió con error HTTP ${resp.code}.")
                    }
                }
            } catch (e: Exception) {
                marcarApiConFallo(obtenerMensajeErrorAmigable(e))
            } finally {
                verificandoEnCurso.set(false)
            }
            _estadoApi.value
        }
    }
}