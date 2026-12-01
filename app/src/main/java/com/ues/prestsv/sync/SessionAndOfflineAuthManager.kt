package com.ues.prestsv.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.security.MessageDigest
import java.util.UUID

object SessionAndOfflineAuthManager {

    private const val PREFS_AUTH = "prestsv_offline_auth"
    private const val KEY_ACTIVE_EMAIL = "active_email"
    private const val KEY_ACTIVE_UID = "active_uid"
    private const val KEY_ACTIVE_ADMIN_UUID = "active_admin_uuid"
    private const val KEY_ACTIVE_NOMBRE = "active_nombre"
    private const val KEY_ACTIVE_ROL = "active_rol"
    private const val KEY_LAST_SAVED_EMAIL = "last_saved_email"
    private const val KEY_REMEMBER_CHECKED = "remember_credentials_checked"

    var isSessionActiveInRam: Boolean = false

    data class OfflineAccount(
        val uid: String,
        val adminId: UUID,
        val email: String,
        val nombre: String,
        val rol: String
    )

    fun hayInternet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun obtenerListaCuentasGuardadas(context: Context): List<OfflineAccount> {
        val db = OfflineSyncDatabase.getInstance(context)
        val usuarios = db.usuarioDao().obtenerTodos()
        return usuarios.mapNotNull { u ->
            try {
                OfflineAccount(
                    uid = u.uid,
                    adminId = UUID.fromString(u.adminId),
                    email = u.email,
                    nombre = u.nombre,
                    rol = u.rol
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    fun obtenerCantidadCuentasGuardadas(context: Context): Int {
        return obtenerListaCuentasGuardadas(context).size
    }

    fun cambiarCuentaActiva(context: Context, cuenta: OfflineAccount) {
        val prefs = context.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_ACTIVE_UID, cuenta.uid)
            .putString(KEY_ACTIVE_ADMIN_UUID, cuenta.adminId.toString())
            .putString(KEY_ACTIVE_EMAIL, cuenta.email)
            .putString(KEY_ACTIVE_NOMBRE, cuenta.nombre)
            .putString(KEY_ACTIVE_ROL, cuenta.rol)
            .putString(KEY_LAST_SAVED_EMAIL, cuenta.email)
            .apply()

        isSessionActiveInRam = true
        OfflineSyncDatabase.getInstance(context).actualizarContadorFlow()
    }

    fun eliminarCuentaGuardada(context: Context, email: String) {
        val db = OfflineSyncDatabase.getInstance(context)
        val usuario = db.usuarioDao().obtenerPorEmail(email.trim().lowercase())
        if (usuario != null) {
            db.usuarioDao().eliminarUsuario(usuario)
        }
        db.actualizarContadorFlow()
    }

    fun guardarCuentaLocal(
        context: Context,
        uid: String,
        adminId: UUID,
        email: String,
        passwordPlain: String,
        nombre: String,
        rol: String,
        recordarEnDispositivo: Boolean = true
    ) {
        val emailLimpio = email.trim().lowercase()
        val prefs = context.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_ACTIVE_UID, uid)
            .putString(KEY_ACTIVE_ADMIN_UUID, adminId.toString())
            .putString(KEY_ACTIVE_EMAIL, emailLimpio)
            .putString(KEY_ACTIVE_NOMBRE, nombre)
            .putString(KEY_ACTIVE_ROL, rol)
            .putBoolean(KEY_REMEMBER_CHECKED, recordarEnDispositivo)

        if (recordarEnDispositivo) {
            editor.putString(KEY_LAST_SAVED_EMAIL, emailLimpio)
            OfflineSyncDatabase.getInstance(context).usuarioDao().guardarUsuario(
                UsuarioLocalEntity(
                    email = emailLimpio,
                    uid = uid,
                    adminId = adminId.toString(),
                    passwordHash = sha256(passwordPlain),
                    nombre = nombre,
                    rol = rol
                )
            )
        } else {
            editor.remove(KEY_LAST_SAVED_EMAIL)
        }
        editor.apply()

        OfflineSyncDatabase.getInstance(context).actualizarContadorFlow()
    }

    fun obtenerUltimoCorreo(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_SAVED_EMAIL, "") ?: ""
    }

    fun recordarCredencialesActivo(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_REMEMBER_CHECKED, true)
    }

    fun isRecordarActivo(context: Context): Boolean = recordarCredencialesActivo(context)

    fun validarLoginOffline(context: Context, email: String, passwordPlain: String): OfflineAccount? {
        val emailLimpio = email.trim().lowercase()
        val db = OfflineSyncDatabase.getInstance(context)
        val userLocal = db.usuarioDao().obtenerPorEmail(emailLimpio) ?: return null

        if (userLocal.passwordHash == sha256(passwordPlain)) {
            return try {
                val adminUuid = UUID.fromString(userLocal.adminId)
                val cuenta = OfflineAccount(
                    uid = userLocal.uid,
                    adminId = adminUuid,
                    email = userLocal.email,
                    nombre = userLocal.nombre,
                    rol = userLocal.rol
                )
                cambiarCuentaActiva(context, cuenta)
                cuenta
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    fun obtenerCuentaLocalActiva(context: Context): OfflineAccount? {
        val prefs = context.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE)
        val savedUid = prefs.getString(KEY_ACTIVE_UID, null) ?: return null
        val savedAdminIdStr = prefs.getString(KEY_ACTIVE_ADMIN_UUID, null) ?: return null
        val savedEmail = prefs.getString(KEY_ACTIVE_EMAIL, null) ?: return null
        val savedNombre = prefs.getString(KEY_ACTIVE_NOMBRE, "Administrador PrestSV") ?: "Administrador PrestSV"
        val savedRol = prefs.getString(KEY_ACTIVE_ROL, "ADMIN") ?: "ADMIN"

        return try {
            OfflineAccount(
                uid = savedUid,
                adminId = UUID.fromString(savedAdminIdStr),
                email = savedEmail,
                nombre = savedNombre,
                rol = savedRol
            )
        } catch (_: Exception) {
            null
        }
    }

    fun limpiarDatosLocalesAlCerrarSesion(context: Context) {
        isSessionActiveInRam = false
        try {
            OfflineSyncDatabase.getInstance(context).actualizarContadorFlow()
        } catch (_: Exception) {}
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun guardarRutaFotoLocal(context: Context, email: String, rutaFoto: String) {
        val prefs = context.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE)
        prefs.edit().putString("foto_perfil_${email.trim().lowercase()}", rutaFoto).apply()
    }

    fun obtenerRutaFotoLocal(context: Context, email: String): String? {
        val prefs = context.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE)
        return prefs.getString("foto_perfil_${email.trim().lowercase()}", null)
    }
}