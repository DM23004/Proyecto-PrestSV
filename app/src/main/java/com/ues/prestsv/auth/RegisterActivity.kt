@file:Suppress("DEPRECATION")

package com.ues.prestsv.auth

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.ues.prestsv.R
import com.ues.prestsv.dashboard.DashboardActivity
import com.ues.prestsv.sync.ApiConnectionState
import com.ues.prestsv.sync.ApiStatus
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.PrestsvApiClient
import com.ues.prestsv.sync.RegistroRequest
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.util.UUID

class RegisterActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var googleSignInClient: GoogleSignInClient
    private lateinit var tvEstadoApiRegister: TextView

    private var isPasswordVisible = false
    private var isRegistering = false

    private val googleSignInLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account?.idToken
                if (idToken != null) {
                    autenticarConFirebaseGoogle(idToken)
                } else {
                    finalizarConError(
                        findViewById(R.id.btnAccionPrincipal),
                        "No se pudo obtener el token de Google."
                    )
                }
            } catch (e: ApiException) {
                Log.e("RegisterActivity", "Error en Google Sign-In: ${e.statusCode}", e)
                finalizarConError(
                    findViewById(R.id.btnAccionPrincipal),
                    "Error al registrarse con Google (${e.statusCode})."
                )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        auth = FirebaseAuth.getInstance()

        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleSignInClient = GoogleSignIn.getClient(this, gso)

        val tabLogin = findViewById<TextView>(R.id.tabLogin)
        val etNombre = findViewById<EditText>(R.id.etNombreInput)
        val etCorreo = findViewById<EditText>(R.id.etCorreoInput)
        val etContrasena = findViewById<EditText>(R.id.etContrasenaInput)
        val btnAccionPrincipal = findViewById<Button>(R.id.btnAccionPrincipal)
        val ivPasswordToggle = findViewById<ImageView>(R.id.ivPasswordToggle)
        val btnGoogle = findViewById<LinearLayout>(R.id.btnGoogle)
        tvEstadoApiRegister = findViewById(R.id.tvEstadoApiRegister)

        observarEstadoApi()

        tvEstadoApiRegister.setOnClickListener {
            lifecycleScope.launch {
                val estado = PrestsvApiClient.verificarConexionApi(this@RegisterActivity, force = true)
                Toast.makeText(this@RegisterActivity, estado.mensaje, Toast.LENGTH_LONG).show()
            }
        }

        tabLogin.setOnClickListener {
            if (isRegistering) return@setOnClickListener
            finish()
            overridePendingTransition(0, 0)
        }

        btnAccionPrincipal.setOnClickListener {
            if (isRegistering) return@setOnClickListener

            val nombre = etNombre.text.toString().trim()
            val email = etCorreo.text.toString().trim().lowercase()
            val password = etContrasena.text.toString()

            if (nombre.isEmpty()) {
                etNombre.error = "Ingresa tu nombre"
                etNombre.requestFocus()
                return@setOnClickListener
            }

            if (nombre.length < 3) {
                etNombre.error = "El nombre es demasiado corto"
                etNombre.requestFocus()
                return@setOnClickListener
            }

            if (email.isEmpty()) {
                etCorreo.error = "Ingresa tu correo"
                etCorreo.requestFocus()
                return@setOnClickListener
            }

            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                etCorreo.error = "Ingresa un correo válido"
                etCorreo.requestFocus()
                return@setOnClickListener
            }

            if (!esPasswordSegura(password)) {
                Toast.makeText(
                    this,
                    "La contraseña debe tener al menos 8 caracteres, una mayúscula, una minúscula, un número y un carácter especial.",
                    Toast.LENGTH_LONG
                ).show()
                etContrasena.requestFocus()
                return@setOnClickListener
            }

            val cuentasGuardadas = SessionAndOfflineAuthManager.obtenerListaCuentasGuardadas(this)
            val yaExisteEnDispositivo = cuentasGuardadas.any { it.email.equals(email, ignoreCase = true) }

            if (!yaExisteEnDispositivo && cuentasGuardadas.size >= 3) {
                Toast.makeText(
                    this,
                    "Límite alcanzado: Este dispositivo ya tiene 3 cuentas guardadas.",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            if (!SessionAndOfflineAuthManager.hayInternet(this)) {
                Toast.makeText(this, "Se requiere conexión a internet para crear una cuenta.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            isRegistering = true
            cambiarEstadoBoton(btnAccionPrincipal, false)

            auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(this) { task ->
                    if (!task.isSuccessful) {
                        habilitarRegistro(btnAccionPrincipal)
                        mostrarErrorRegistro(task.exception)
                        return@addOnCompleteListener
                    }

                    val usuario = auth.currentUser
                    if (usuario == null) {
                        finalizarConError(btnAccionPrincipal, "No fue posible obtener la cuenta creada.")
                        return@addOnCompleteListener
                    }

                    actualizarPerfilFirebase(
                        usuario = usuario,
                        nombre = nombre,
                        boton = btnAccionPrincipal
                    )
                }
        }

        btnGoogle.setOnClickListener {
            if (isRegistering) return@setOnClickListener

            if (!SessionAndOfflineAuthManager.hayInternet(this)) {
                Toast.makeText(this, "El registro con Google requiere conexión a internet.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val cuentasGuardadas = SessionAndOfflineAuthManager.obtenerListaCuentasGuardadas(this)
            if (cuentasGuardadas.size >= 3) {
                Toast.makeText(this, "Límite alcanzado: Este dispositivo ya tiene 3 cuentas guardadas.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            isRegistering = true
            cambiarEstadoBoton(btnAccionPrincipal, false)
            googleSignInClient.signOut().addOnCompleteListener {
                val signInIntent = googleSignInClient.signInIntent
                googleSignInLauncher.launch(signInIntent)
            }
        }

        ivPasswordToggle.setOnClickListener {
            isPasswordVisible = !isPasswordVisible

            if (isPasswordVisible) {
                etContrasena.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                etContrasena.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            etContrasena.setSelection(etContrasena.text.length)
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            PrestsvApiClient.verificarConexionApi(this@RegisterActivity)
        }
    }

    private fun observarEstadoApi() {
        lifecycleScope.launch {
            PrestsvApiClient.estadoApi.collectLatest { estado ->
                actualizarBadgeApi(estado)
            }
        }
    }

    private fun actualizarBadgeApi(estado: ApiConnectionState) {
        when (estado.status) {
            ApiStatus.VERIFICANDO -> {
                tvEstadoApiRegister.text = "↻ Verificando servidor API..."
                tvEstadoApiRegister.setBackgroundResource(R.drawable.bg_chip)
                tvEstadoApiRegister.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            }
            ApiStatus.ONLINE -> {
                tvEstadoApiRegister.text = "● Sincronizado vía API REST - En Línea"
                tvEstadoApiRegister.setBackgroundResource(R.drawable.bg_status_al_dia)
                tvEstadoApiRegister.setTextColor(ContextCompat.getColor(this, R.color.success_text))
            }
            ApiStatus.ERROR_API -> {
                tvEstadoApiRegister.text = "● Servidor API no disponible (Sin respuesta)"
                tvEstadoApiRegister.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvEstadoApiRegister.setTextColor(ContextCompat.getColor(this, R.color.error_text))
            }
            ApiStatus.SIN_INTERNET -> {
                tvEstadoApiRegister.text = "● Sin conexión a internet"
                tvEstadoApiRegister.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvEstadoApiRegister.setTextColor(ContextCompat.getColor(this, R.color.error_text))
            }
        }
    }

    private fun autenticarConFirebaseGoogle(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val btnAccionPrincipal = findViewById<Button>(R.id.btnAccionPrincipal)

        auth.signInWithCredential(credential)
            .addOnCompleteListener(this) { task ->
                if (task.isSuccessful) {
                    val usuario = auth.currentUser
                    if (usuario != null) {
                        validarOGuardarGoogleEnApiRest(usuario, btnAccionPrincipal)
                    } else {
                        finalizarConError(btnAccionPrincipal, "No se pudo obtener la cuenta de usuario.")
                    }
                } else {
                    finalizarConError(
                        btnAccionPrincipal,
                        "Error al autenticar con Firebase: ${task.exception?.localizedMessage}"
                    )
                }
            }
    }

    private fun validarOGuardarGoogleEnApiRest(usuario: FirebaseUser, boton: Button) {
        lifecycleScope.launch {
            try {
                val api = PrestsvApiClient.api
                val nombreGoogle = usuario.displayName?.ifBlank { null } ?: "Administrador PrestSV"

                val userData = try {
                    api.getMe()
                } catch (e: HttpException) {
                    if (e.code() == 403 || e.code() == 404) {
                        api.registrarUsuario(RegistroRequest(nombre = nombreGoogle))
                    } else {
                        throw e
                    }
                }

                val rol = userData.rol.trim().uppercase()
                if (rol != "ADMIN") {
                    auth.signOut()
                    finalizarConError(boton, "No tienes permisos para acceder a este sistema.")
                    return@launch
                }

                val adminId = UUID.fromString(userData.id)
                val emailFinal = usuario.email ?: userData.email
                val nombreFinal = usuario.displayName?.ifBlank { null } ?: userData.nombre

                SessionAndOfflineAuthManager.guardarCuentaLocal(
                    context = this@RegisterActivity,
                    uid = usuario.uid,
                    adminId = adminId,
                    email = emailFinal,
                    passwordPlain = "",
                    nombre = nombreFinal,
                    rol = "ADMIN",
                    recordarEnDispositivo = true
                )

                SessionAndOfflineAuthManager.isSessionActiveInRam = true
                CloudSyncWorker.encolarSincronizacionInmediata(this@RegisterActivity)

                habilitarRegistro(boton)
                abrirDashboard()

            } catch (e: Exception) {
                Log.e("RegisterActivity", "Error al procesar registro Google en API REST", e)
                auth.signOut()
                finalizarConError(
                    boton,
                    PrestsvApiClient.obtenerMensajeErrorAmigable(e)
                )
            }
        }
    }

    private fun abrirDashboard() {
        val intent = Intent(this, DashboardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private fun actualizarPerfilFirebase(
        usuario: FirebaseUser,
        nombre: String,
        boton: Button
    ) {
        val profileUpdates = UserProfileChangeRequest.Builder()
            .setDisplayName(nombre)
            .build()

        usuario.updateProfile(profileUpdates)
            .addOnCompleteListener {
                crearUsuarioEnApiRest(
                    usuario = usuario,
                    nombre = nombre,
                    boton = boton
                )
            }
    }

    private fun crearUsuarioEnApiRest(
        usuario: FirebaseUser,
        nombre: String,
        boton: Button
    ) {
        lifecycleScope.launch {
            try {
                PrestsvApiClient.api.registrarUsuario(RegistroRequest(nombre = nombre))

                usuario.sendEmailVerification()
                    .addOnCompleteListener { verificationTask ->
                        habilitarRegistro(boton)

                        if (verificationTask.isSuccessful) {
                            Toast.makeText(
                                this@RegisterActivity,
                                "Cuenta creada. Revisa tu correo para verificarla.",
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            Toast.makeText(
                                this@RegisterActivity,
                                "Cuenta creada, pero no se pudo enviar el correo de verificación.",
                                Toast.LENGTH_LONG
                            ).show()
                        }

                        auth.signOut()
                        finish()
                        overridePendingTransition(0, 0)
                    }

            } catch (e: Exception) {
                Log.e("RegisterActivity", "Error registrando usuario en API REST", e)
                eliminarCuentaFirebasePorError(boton, PrestsvApiClient.obtenerMensajeErrorAmigable(e))
            }
        }
    }

    private fun esPasswordSegura(password: String): Boolean {
        if (password.length < 8) return false

        val tieneMayuscula = password.any { it.isUpperCase() }
        val tieneMinuscula = password.any { it.isLowerCase() }
        val tieneNumero = password.any { it.isDigit() }
        val tieneEspecial = password.any { !it.isLetterOrDigit() }

        return tieneMayuscula && tieneMinuscula && tieneNumero && tieneEspecial
    }

    private fun eliminarCuentaFirebasePorError(boton: Button, detalleError: String) {
        val usuario = auth.currentUser

        if (usuario == null) {
            finalizarConError(boton, "No fue posible completar el registro: $detalleError")
            return
        }

        usuario.delete()
            .addOnCompleteListener {
                auth.signOut()
                finalizarConError(boton, "No se pudo completar el registro: $detalleError")
            }
    }

    private fun mostrarErrorRegistro(exception: Exception?) {
        val mensaje = when (exception) {
            is FirebaseAuthUserCollisionException ->
                "El correo ingresado ya se encuentra registrado."

            is FirebaseAuthWeakPasswordException ->
                "La contraseña es demasiado débil."

            is FirebaseAuthInvalidCredentialsException ->
                "Los datos proporcionados no son válidos."

            else ->
                "No se pudo crear la cuenta. Verifica los datos e inténtalo nuevamente."
        }

        Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
    }

    private fun finalizarConError(boton: Button, mensaje: String) {
        habilitarRegistro(boton)
        Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
    }

    private fun habilitarRegistro(boton: Button) {
        isRegistering = false
        cambiarEstadoBoton(boton, true)
    }

    private fun cambiarEstadoBoton(boton: Button, habilitado: Boolean) {
        boton.isEnabled = habilitado
        boton.alpha = if (habilitado) 1f else 0.6f
    }
}