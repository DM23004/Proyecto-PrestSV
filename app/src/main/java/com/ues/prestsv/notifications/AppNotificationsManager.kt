package com.ues.prestsv.notifications

import android.content.Context
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AppNotificationItem(
    val id: String,
    val titulo: String,
    val mensaje: String,
    val tipo: String, // "SEGURIDAD", "NOVEDAD", "SISTEMA"
    val accionTipo: String? = null,
    val textoAccion: String? = null,
    val fechaMillis: Long = System.currentTimeMillis(),
    val leida: Boolean = false
)

object AppNotificationsManager {

    private const val PREFS_NAME = "prestsv_app_notifications"
    const val ID_GOOGLE_SET_PASSWORD = "google_set_password"
    const val ACCION_ASIGNAR_PASSWORD_GOOGLE = "ASIGNAR_PASSWORD_GOOGLE"

    private val _notificacionesFlow = MutableStateFlow<List<AppNotificationItem>>(emptyList())
    val notificacionesFlow: StateFlow<List<AppNotificationItem>> = _notificacionesFlow.asStateFlow()

    private fun obtenerEmailActivo(context: Context): String {
        val firebaseEmail = FirebaseAuth.getInstance().currentUser?.email
        val localEmail = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(context)?.email
        return (firebaseEmail ?: localEmail ?: "invitado@prestsv.com").trim().lowercase()
    }

    fun sincronizarNotificacionesDeCuenta(context: Context) {
        val email = obtenerEmailActivo(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val listaActual = cargarLista(context, email).toMutableList()
        var huboCambios = false

        // 1. Bienvenida inicial (una sola vez por cuenta)
        val keyBienvenida = "seeded_welcome_$email"
        if (!prefs.getBoolean(keyBienvenida, false)) {
            prefs.edit().putBoolean(keyBienvenida, true).apply()
            if (listaActual.none { it.id == "welcome_prestsv_v1" }) {
                listaActual.add(
                    AppNotificationItem(
                        id = "welcome_prestsv_v1",
                        titulo = "Bienvenido a PrestSV Mobile",
                        mensaje = "Aquí recibirás avisos importantes de seguridad de tu cuenta y futuras novedades o mejoras de la aplicación.",
                        tipo = "SISTEMA",
                        leida = false
                    )
                )
                huboCambios = true
            }
        }

        // 2. Sugerencia si inició con Google y aún no tiene contraseña vinculada
        val currentUser = FirebaseAuth.getInstance().currentUser
        val proveedores = currentUser?.providerData?.map { it.providerId }.orEmpty()
        val esGoogleSinPassword = GoogleAuthProvider.PROVIDER_ID in proveedores &&
                EmailAuthProvider.PROVIDER_ID !in proveedores

        val keyDescartada = "dismissed_${ID_GOOGLE_SET_PASSWORD}_$email"
        val yaDescartada = prefs.getBoolean(keyDescartada, false)

        if (esGoogleSinPassword) {
            if (!yaDescartada && listaActual.none { it.id == ID_GOOGLE_SET_PASSWORD }) {
                listaActual.add(
                    0,
                    AppNotificationItem(
                        id = ID_GOOGLE_SET_PASSWORD,
                        titulo = "Asigna una contraseña a tu cuenta",
                        mensaje = "Iniciaste sesión con Google. Te sugerimos crear una contraseña para proteger tu cuenta y poder ingresar también en Modo Offline cuando no tengas internet.",
                        tipo = "SEGURIDAD",
                        accionTipo = ACCION_ASIGNAR_PASSWORD_GOOGLE,
                        textoAccion = "Asignar contraseña",
                        leida = false
                    )
                )
                huboCambios = true
            }
        } else {
            if (listaActual.removeAll { it.id == ID_GOOGLE_SET_PASSWORD }) {
                huboCambios = true
            }
        }

        if (huboCambios) {
            guardarLista(context, email, listaActual)
        }
        _notificacionesFlow.value = ordenarLista(listaActual)
    }

    fun agregarNotificacion(
        context: Context,
        titulo: String,
        mensaje: String,
        tipo: String = "NOVEDAD",
        idPersonalizado: String = UUID.randomUUID().toString(),
        accionTipo: String? = null,
        textoAccion: String? = null
    ) {
        val email = obtenerEmailActivo(context)
        val lista = cargarLista(context, email).toMutableList()
        lista.removeAll { it.id == idPersonalizado }
        lista.add(
            0,
            AppNotificationItem(
                id = idPersonalizado,
                titulo = titulo,
                mensaje = mensaje,
                tipo = tipo,
                accionTipo = accionTipo,
                textoAccion = textoAccion,
                fechaMillis = System.currentTimeMillis(),
                leida = false
            )
        )
        guardarLista(context, email, lista)
        _notificacionesFlow.value = ordenarLista(lista)
    }

    fun publicarNovedadApp(
        context: Context,
        idNovedad: String,
        titulo: String,
        mensaje: String
    ) {
        val email = obtenerEmailActivo(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val keyEntregada = "delivered_${idNovedad}_$email"
        if (prefs.getBoolean(keyEntregada, false)) return

        prefs.edit().putBoolean(keyEntregada, true).apply()
        agregarNotificacion(
            context = context,
            titulo = titulo,
            mensaje = mensaje,
            tipo = "NOVEDAD",
            idPersonalizado = idNovedad
        )
    }

    fun marcarComoLeida(context: Context, id: String, leida: Boolean = true) {
        val email = obtenerEmailActivo(context)
        val lista = cargarLista(context, email).toMutableList()
        val index = lista.indexOfFirst { it.id == id }
        if (index != -1 && lista[index].leida != leida) {
            lista[index] = lista[index].copy(leida = leida)
            guardarLista(context, email, lista)
            _notificacionesFlow.value = ordenarLista(lista)
        }
    }

    fun marcarTodasComoLeidas(context: Context) {
        val email = obtenerEmailActivo(context)
        val lista = cargarLista(context, email).map { it.copy(leida = true) }
        guardarLista(context, email, lista)
        _notificacionesFlow.value = ordenarLista(lista)
    }

    fun eliminarNotificacion(context: Context, id: String) {
        val email = obtenerEmailActivo(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        if (id == ID_GOOGLE_SET_PASSWORD) {
            prefs.edit().putBoolean("dismissed_${ID_GOOGLE_SET_PASSWORD}_$email", true).apply()
        }

        val lista = cargarLista(context, email).toMutableList()
        if (lista.removeAll { it.id == id }) {
            guardarLista(context, email, lista)
            _notificacionesFlow.value = ordenarLista(lista)
        }
    }

    fun limpiarTodas(context: Context) {
        val email = obtenerEmailActivo(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val actuales = cargarLista(context, email)

        if (actuales.any { it.id == ID_GOOGLE_SET_PASSWORD }) {
            prefs.edit().putBoolean("dismissed_${ID_GOOGLE_SET_PASSWORD}_$email", true).apply()
        }

        guardarLista(context, email, emptyList())
        _notificacionesFlow.value = emptyList()
    }

    private fun ordenarLista(lista: List<AppNotificationItem>): List<AppNotificationItem> {
        // Primero las no leídas, y dentro de cada grupo las más recientes
        return lista.sortedWith(
            compareBy<AppNotificationItem> { it.leida }
                .thenByDescending { it.fechaMillis }
        )
    }

    private fun cargarLista(context: Context, email: String): List<AppNotificationItem> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("notifs_$email", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<AppNotificationItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    AppNotificationItem(
                        id = obj.getString("id"),
                        titulo = obj.getString("titulo"),
                        mensaje = obj.getString("mensaje"),
                        tipo = obj.optString("tipo", "SISTEMA"),
                        accionTipo = obj.optString("accionTipo").takeIf { it.isNotBlank() },
                        textoAccion = obj.optString("textoAccion").takeIf { it.isNotBlank() },
                        fechaMillis = obj.optLong("fechaMillis", System.currentTimeMillis()),
                        leida = obj.optBoolean("leida", false)
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun guardarLista(context: Context, email: String, lista: List<AppNotificationItem>) {
        val arr = JSONArray()
        lista.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("titulo", item.titulo)
                put("mensaje", item.mensaje)
                put("tipo", item.tipo)
                put("accionTipo", item.accionTipo ?: "")
                put("textoAccion", item.textoAccion ?: "")
                put("fechaMillis", item.fechaMillis)
                put("leida", item.leida)
            }
            arr.put(obj)
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("notifs_$email", arr.toString()).apply()
    }
}