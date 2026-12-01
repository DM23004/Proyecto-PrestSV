package com.ues.prestsv.ajustes

import android.app.Application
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
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.execute
import com.ues.prestsv.dataconnect.instance
import com.ues.prestsv.dataconnect.ref
// Si al compilar marca 'execute' en rojo (mutación), presiona Alt+Enter para importarlo.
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

/** Callback: null = éxito, texto = mensaje de error para mostrar al usuario. */
typealias Resultado = (error: String?) -> Unit

class AjustesViewModel(app: Application) : AndroidViewModel(app) {

    private val auth = FirebaseAuth.getInstance()
    private val connector = PrestsvConnector.instance

    private val _uiState = MutableStateFlow(AjustesUiState())
    val uiState: StateFlow<AjustesUiState> = _uiState.asStateFlow()

    private fun archivoFoto(uid: String) =
        File(getApplication<Application>().filesDir, "perfil_$uid.jpg")

    fun cargarPerfil() {
        val currentUser = auth.currentUser ?: return
        val foto = archivoFoto(currentUser.uid).takeIf { it.exists() }?.absolutePath

        _uiState.update {
            it.copy(
                emailAdmin = currentUser.email ?: "admin@prestsv.com",
                nombreAdmin = currentUser.displayName?.takeIf { n -> n.isNotBlank() }
                    ?: "Administrador PrestSV",
                fotoPath = foto,
                fotoVersion = it.fotoVersion + 1
            )
        }

        viewModelScope.launch {
            try {
                val userRes = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                val userDb = userRes.data.users.firstOrNull()
                if (userDb != null) {
                    _uiState.update { state ->
                        state.copy(
                            nombreAdmin = userDb.nombre.ifBlank { state.nombreAdmin },
                            modoClaroActivo = userDb.preferenciaTema ?: true,
                            notificacionesActivas = userDb.notificacionesActivas ?: true
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    // ------------------------------------------------------------------
    // Nombre
    // ------------------------------------------------------------------
    fun cambiarNombre(nuevoNombre: String, onResult: Resultado) {
        val nombre = nuevoNombre.trim()
        val user = auth.currentUser ?: return onResult("No hay una sesión activa")
        if (nombre.length < 2) return onResult("El nombre debe tener al menos 2 caracteres")

        viewModelScope.launch {
            try {
                // 1) Base de datos (Data Connect)
                connector.updateMiNombre.execute(nombre = nombre)
                // 2) Perfil de Firebase Auth (para que coincida)
                user.updateProfile(
                    UserProfileChangeRequest.Builder().setDisplayName(nombre).build()
                ).esperar()

                _uiState.update { it.copy(nombreAdmin = nombre) }
                onResult(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult("No se pudo actualizar el nombre. Revisa tu conexión.")
            }
        }
    }

    // ------------------------------------------------------------------
    // Contraseña (Firebase exige reautenticar antes de cambiarla)
    // ------------------------------------------------------------------
    fun cambiarPassword(actual: String, nueva: String, confirmacion: String, onResult: Resultado) {
        val user = auth.currentUser ?: return onResult("No hay una sesión activa")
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
            } catch (e: FirebaseAuthInvalidCredentialsException) {
                onResult("La contraseña actual es incorrecta")
            } catch (e: FirebaseAuthWeakPasswordException) {
                onResult("La nueva contraseña es demasiado débil")
            } catch (e: Exception) {
                onResult("No se pudo cambiar la contraseña. Inténtalo de nuevo.")
            }
        }
    }

    // ------------------------------------------------------------------
    // Foto de perfil (guardada localmente, una por usuario)
    // ------------------------------------------------------------------
    fun guardarFoto(uri: Uri, onResult: Resultado) {
        val uid = auth.currentUser?.uid ?: return onResult("No hay una sesión activa")

        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    copiarRedimensionada(uri, archivoFoto(uid))
                } catch (e: Exception) {
                    false
                }
            }
            if (ok) {
                _uiState.update {
                    it.copy(
                        fotoPath = archivoFoto(uid).absolutePath,
                        fotoVersion = it.fotoVersion + 1
                    )
                }
                onResult(null)
            } else {
                onResult("No se pudo cargar la imagen")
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
}

/** Convierte un Task de Google en una función suspend (sin necesitar play-services coroutines). */
private suspend fun <T> Task<T>.esperar(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}