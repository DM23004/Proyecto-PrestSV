package com.ues.prestsv.ajustes

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import com.ues.prestsv.sync.PrestsvApiClient
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import com.ues.prestsv.sync.UpdateMeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AjustesUiState(
    val nombreAdmin: String = "Administrador PrestSV",
    val emailAdmin: String = "admin@prestsv.com",
    val modoClaroActivo: Boolean = true,
    val notificacionesActivas: Boolean = true,
    val fotoPath: String? = null,
    val fotoVersion: Int = 0,
    val isLoading: Boolean = false
)

typealias Resultado = (error: String?) -> Unit

class AjustesViewModel(app: Application) : AndroidViewModel(app) {

    private val auth = FirebaseAuth.getInstance()
    private val api = PrestsvApiClient.api

    private val _uiState = MutableStateFlow(AjustesUiState())
    val uiState: StateFlow<AjustesUiState> = _uiState.asStateFlow()

    private fun archivoFoto(uid: String) =
        File(getApplication<Application>().filesDir, "perfil_$uid.jpg")

    fun cargarPerfil() {
        val currentUser = auth.currentUser
        val ctx = getApplication<Application>()
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val prefs = ctx.getSharedPreferences("prestsv_prefs", Context.MODE_PRIVATE)

        val emailActivo = currentUser?.email ?: cuentaLocal?.email ?: "admin@prestsv.com"
        val nombreGuardado = prefs.getString("nombre_admin_local_$emailActivo", null)
        val nombreActivo = nombreGuardado
            ?: currentUser?.displayName?.takeIf { it.isNotBlank() }
            ?: cuentaLocal?.nombre
            ?: "Administrador PrestSV"
        val uidActivo = currentUser?.uid ?: cuentaLocal?.uid

        val fotoArchivo = uidActivo?.let { archivoFoto(it).takeIf { f -> f.exists() }?.absolutePath }
        val fotoRuta = fotoArchivo ?: SessionAndOfflineAuthManager.obtenerRutaFotoLocal(ctx, emailActivo)
            ?.takeIf { File(it).exists() }

        _uiState.update {
            it.copy(
                emailAdmin = emailActivo,
                nombreAdmin = nombreActivo,
                fotoPath = fotoRuta,
                fotoVersion = it.fotoVersion + 1
            )
        }

        viewModelScope.launch {
            try {
                if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                    val userDb = api.getMe()
                    if (nombreGuardado == null) {
                        _uiState.update { state ->
                            state.copy(
                                nombreAdmin = userDb.nombre.ifBlank { state.nombreAdmin },
                                emailAdmin = userDb.email.ifBlank { state.emailAdmin }
                            )
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    fun guardarFoto(uri: Uri, onResult: Resultado) {
        val ctx = getApplication<Application>()
        val currentUser = auth.currentUser
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val uid = currentUser?.uid ?: cuentaLocal?.uid ?: return onResult("No hay una sesión activa")
        val email = currentUser?.email ?: cuentaLocal?.email ?: ""

        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    copiarRedimensionada(uri, archivoFoto(uid))
                } catch (_: Exception) {
                    false
                }
            }
            if (ok) {
                val rutaFinal = archivoFoto(uid).absolutePath
                if (email.isNotBlank()) {
                    SessionAndOfflineAuthManager.guardarRutaFotoLocal(ctx, email, rutaFinal)
                }
                _uiState.update {
                    it.copy(
                        fotoPath = rutaFinal,
                        fotoVersion = it.fotoVersion + 1
                    )
                }
                onResult(null)
            } else {
                onResult("No se pudo cargar la imagen")
            }
        }
    }

    fun eliminarFoto(onResult: Resultado) {
        val ctx = getApplication<Application>()
        val currentUser = auth.currentUser
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val uid = currentUser?.uid ?: cuentaLocal?.uid ?: return onResult("No hay una sesión activa")
        val email = currentUser?.email ?: cuentaLocal?.email ?: ""

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val archivo = archivoFoto(uid)
                    if (archivo.exists()) {
                        archivo.delete()
                    }
                    val rutaGuardada = SessionAndOfflineAuthManager.obtenerRutaFotoLocal(ctx, email)
                    if (!rutaGuardada.isNullOrBlank()) {
                        val archivoExtra = File(rutaGuardada)
                        if (archivoExtra.exists()) {
                            archivoExtra.delete()
                        }
                    }
                    if (email.isNotBlank()) {
                        SessionAndOfflineAuthManager.eliminarRutaFotoLocal(ctx, email)
                    }
                } catch (_: Exception) {}
            }

            _uiState.update {
                it.copy(
                    fotoPath = null,
                    fotoVersion = it.fotoVersion + 1
                )
            }
            onResult(null)
        }
    }

    fun cambiarNombre(nuevoNombre: String, onResult: Resultado) {
        val nombre = nuevoNombre.trim()
        val ctx = getApplication<Application>()
        val currentUser = auth.currentUser
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val emailActivo = currentUser?.email ?: cuentaLocal?.email ?: "admin@prestsv.com"
        val prefs = ctx.getSharedPreferences("prestsv_prefs", Context.MODE_PRIVATE)

        if (nombre.length < 2) return onResult("El nombre debe tener al menos 2 caracteres")

        viewModelScope.launch {
            prefs.edit().putString("nombre_admin_local_$emailActivo", nombre).apply()
            _uiState.update { it.copy(nombreAdmin = nombre) }

            if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                try {
                    api.updateMe(UpdateMeRequest(nombre = nombre))
                    currentUser.updateProfile(
                        UserProfileChangeRequest.Builder().setDisplayName(nombre).build()
                    ).esperar()
                } catch (_: Exception) {}
            }

            onResult(null)
        }
    }

    fun cambiarPassword(actual: String, nueva: String, confirmacion: String, onResult: Resultado) {
        val ctx = getApplication<Application>()
        if (!SessionAndOfflineAuthManager.hayInternet(ctx)) {
            return onResult("No se puede cambiar la contraseña en Modo Offline. Conéctate a una red e inténtalo de nuevo.")
        }

        val user = auth.currentUser ?: return onResult("No hay una sesión activa en la nube")
        val email = user.email ?: return onResult("Tu cuenta no tiene correo asociado")

        if (user.providerData.none { it.providerId == EmailAuthProvider.PROVIDER_ID }) {
            return onResult("Tu cuenta no usa contraseña (inicio con proveedor externo)")
        }
        if (actual.isBlank()) return onResult("Ingresa tu contraseña actual")
        if (nueva.length < 6) return onResult("La nueva contraseña debe tener al menos 6 caracteres")
        if (nueva != confirmacion) return onResult("Las contraseñas nuevas no coinciden")
        if (nueva == actual) return onResult("La nueva contraseña debe ser distinta a la actual")

        viewModelScope.launch {
            try {
                user.reauthenticate(EmailAuthProvider.getCredential(email, actual)).esperar()
                user.updatePassword(nueva).esperar()
                onResult(null)
            } catch (e: CancellationException) {
                throw e
            } catch (_: FirebaseAuthInvalidCredentialsException) {
                onResult("La contraseña actual es incorrecta")
            } catch (_: FirebaseAuthWeakPasswordException) {
                onResult("La nueva contraseña es demasiado débil")
            } catch (_: Exception) {
                onResult("No se pudo cambiar la contraseña. Inténtalo de nuevo.")
            }
        }
    }

    fun cambiarCuentaActiva(cuenta: SessionAndOfflineAuthManager.OfflineAccount, onResult: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            auth.signOut()
            SessionAndOfflineAuthManager.cambiarCuentaActiva(ctx, cuenta)
            withContext(Dispatchers.Main) {
                onResult()
            }
        }
    }

    fun eliminarCuentaGuardada(email: String, onResult: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            SessionAndOfflineAuthManager.eliminarCuentaGuardada(ctx, email)
            withContext(Dispatchers.Main) {
                onResult()
            }
        }
    }

    private fun copiarRedimensionada(uri: Uri, destino: File, maxLado: Int = 512): Boolean {
        val resolver = getApplication<Application>().contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxLado && bounds.outHeight / (sample * 2) >= maxLado) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return false

        destino.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bitmap.recycle()
        return true
    }

    fun cerrarSesion() {
        auth.signOut()
    }

    fun establecerPasswordCuentaGoogle(nueva: String, confirmacion: String, onResult: Resultado) {
        val ctx = getApplication<Application>()
        if (!SessionAndOfflineAuthManager.hayInternet(ctx)) {
            return onResult("Para vincular una contraseña por primera vez necesitas conexión a internet.")
        }

        val user = auth.currentUser ?: return onResult("No hay una sesión activa en la nube.")
        val email = user.email ?: return onResult("Tu cuenta de Google no tiene un correo válido.")

        if (nueva.length < 8) return onResult("La contraseña debe tener al menos 8 caracteres.")
        if (!nueva.any { it.isUpperCase() } || !nueva.any { it.isLowerCase() } ||
            !nueva.any { it.isDigit() } || !nueva.any { !it.isLetterOrDigit() }
        ) {
            return onResult("Debe incluir mayúscula, minúscula, número y carácter especial.")
        }
        if (nueva != confirmacion) return onResult("Las contraseñas no coinciden.")

        viewModelScope.launch {
            try {
                val credential = EmailAuthProvider.getCredential(email, nueva)
                user.linkWithCredential(credential).esperar()
                user.reload().esperar()

                val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
                if (cuentaLocal != null) {
                    SessionAndOfflineAuthManager.guardarCuentaLocal(
                        context = ctx,
                        uid = user.uid,
                        adminId = cuentaLocal.adminId,
                        email = email,
                        passwordPlain = nueva,
                        nombre = cuentaLocal.nombre,
                        rol = cuentaLocal.rol,
                        recordarEnDispositivo = true
                    )
                }

                onResult(null)
            } catch (e: Exception) {
                onResult("Error al establecer contraseña: ${e.localizedMessage ?: "Inténtalo de nuevo."}")
            }
        }
    }
}

private suspend fun <T> Task<T>.esperar(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}