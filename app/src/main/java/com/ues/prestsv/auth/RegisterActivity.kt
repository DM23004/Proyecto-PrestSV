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
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.execute
import com.ues.prestsv.dataconnect.instance
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.launch
import java.util.UUID

class RegisterActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var googleSignInClient: GoogleSignInClient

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

        // Configuración de Google Sign-In Client
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleSignInClient = GoogleSignIn.getClient(this, gso)

        // =====================================================
        // REFERENCIAS
        // =====================================================
        val tabLogin = findViewById<TextView>(R.id.tabLogin)
        val etNombre = findViewById<EditText>(R.id.etNombreInput)
        val etCorreo = findViewById<EditText>(R.id.etCorreoInput)
        val etContrasena = findViewById<EditText>(R.id.etContrasenaInput)
        val btnAccionPrincipal = findViewById<Button>(R.id.btnAccionPrincipal)
        val ivPasswordToggle = findViewById<ImageView>(R.id.ivPasswordToggle)
        val btnGoogle = findViewById<LinearLayout>(R.id.btnGoogle)

        // =====================================================
        // VOLVER AL LOGIN
        // =====================================================
        tabLogin.setOnClickListener {
            if (isRegistering) return@setOnClickListener

            finish()
            overridePendingTransition(0, 0)
        }

        // =====================================================
        // REGISTRO
        // =====================================================
        btnAccionPrincipal.setOnClickListener {
            if (isRegistering) return@setOnClickListener

            val nombre = etNombre.text.toString().trim()
            val email = etCorreo.text.toString().trim().lowercase()
            val password = etContrasena.text.toString()

            // =================================================
            // VALIDACIONES
            // =================================================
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

            // Validar límite máximo de 3 cuentas en almacenamiento local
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

            // =================================================
            // BLOQUEAR BOTÓN
            // =================================================
            isRegistering = true
            cambiarEstadoBoton(btnAccionPrincipal, false)

            // =================================================
            // CREAR CUENTA FIREBASE
            // =================================================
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
                        email = email,
                        boton = btnAccionPrincipal
                    )
                }
        }

        // =====================================================
        // GOOGLE SIGN-IN / REGISTRO
        // =====================================================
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

        // =====================================================
        // MOSTRAR / OCULTAR CONTRASEÑA
        // =====================================================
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

    // =========================================================
    // AUTENTICAR CON GOOGLE EN FIREBASE
    // =========================================================
    private fun autenticarConFirebaseGoogle(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val btnAccionPrincipal = findViewById<Button>(R.id.btnAccionPrincipal)

        auth.signInWithCredential(credential)
            .addOnCompleteListener(this) { task ->
                if (task.isSuccessful) {
                    val usuario = auth.currentUser
                    if (usuario != null) {
                        validarOGuardarGoogleEnDataConnect(usuario, btnAccionPrincipal)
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

    // =========================================================
    // CREAR O VALIDAR USUARIO GOOGLE EN DATA CONNECT Y LOCAL
    // =========================================================
    private fun validarOGuardarGoogleEnDataConnect(usuario: FirebaseUser, boton: Button) {
        lifecycleScope.launch {
            try {
                val connector = PrestsvConnector.instance
                val response = connector.getUserByUid.execute(uid = usuario.uid)
                val userData = response.data.users.firstOrNull()

                val adminId: UUID
                if (userData == null) {
                    val nombreGoogle = usuario.displayName?.ifBlank { null } ?: "Administrador PrestSV"
                    val emailGoogle = usuario.email ?: ""

                    connector.createUser.execute(
                        uid = usuario.uid,
                        nombre = nombreGoogle,
                        email = emailGoogle,
                        rol = "ADMIN",
                        preferenciaTema = false,
                        notificacionesActivas = true
                    )

                    val newResponse = connector.getUserByUid.execute(uid = usuario.uid)
                    val newUser = newResponse.data.users.firstOrNull()
                        ?: throw IllegalStateException("Error al sincronizar el nuevo usuario registrado.")

                    adminId = newUser.id
                } else {
                    val rol = userData.rol.trim().uppercase()
                    if (rol != "ADMIN") {
                        auth.signOut()
                        finalizarConError(boton, "No tienes permisos para acceder a este sistema.")
                        return@launch
                    }
                    adminId = userData.id
                }

                val emailFinal = usuario.email ?: ""
                val nombreFinal = usuario.displayName?.ifBlank { null } ?: userData?.nombre ?: "Administrador PrestSV"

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
                Log.e("RegisterActivity", "Error al procesar registro Google en Data Connect", e)
                auth.signOut()
                finalizarConError(
                    boton,
                    "Error al vincular cuenta de Google: ${e.localizedMessage ?: "Inténtalo nuevamente."}"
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

    // =========================================================
    // ACTUALIZAR PERFIL FIREBASE
    // =========================================================
    private fun actualizarPerfilFirebase(
        usuario: FirebaseUser,
        nombre: String,
        email: String,
        boton: Button
    ) {
        val profileUpdates = UserProfileChangeRequest.Builder()
            .setDisplayName(nombre)
            .build()

        usuario.updateProfile(profileUpdates)
            .addOnCompleteListener {
                crearUsuarioEnDataConnect(
                    usuario = usuario,
                    nombre = nombre,
                    email = email,
                    boton = boton
                )
            }
    }

    // =========================================================
    // CREAR USER EN FIREBASE DATA CONNECT (EMAIL/PASSWORD)
    // =========================================================
    private fun crearUsuarioEnDataConnect(
        usuario: FirebaseUser,
        nombre: String,
        email: String,
        boton: Button
    ) {
        val firebaseUid = usuario.uid

        lifecycleScope.launch {
            try {
                val connector = PrestsvConnector.instance

                connector.createUser.execute(
                    uid = firebaseUid,
                    nombre = nombre,
                    email = email,
                    rol = "ADMIN",
                    preferenciaTema = false,
                    notificacionesActivas = true
                )

                // Correo de verificación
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
                e.printStackTrace()
                eliminarCuentaFirebasePorError(boton)
            }
        }
    }

    // =========================================================
    // VALIDAR CONTRASEÑA
    // =========================================================
    private fun esPasswordSegura(password: String): Boolean {
        if (password.length < 8) return false

        val tieneMayuscula = password.any { it.isUpperCase() }
        val tieneMinuscula = password.any { it.isLowerCase() }
        val tieneNumero = password.any { it.isDigit() }
        val tieneEspecial = password.any { !it.isLetterOrDigit() }

        return tieneMayuscula && tieneMinuscula && tieneNumero && tieneEspecial
    }

    // =========================================================
    // ELIMINAR CUENTA FIREBASE SI DATA CONNECT FALLA
    // =========================================================
    private fun eliminarCuentaFirebasePorError(boton: Button) {
        val usuario = auth.currentUser

        if (usuario == null) {
            finalizarConError(boton, "No fue posible completar el registro.")
            return
        }

        usuario.delete()
            .addOnCompleteListener {
                auth.signOut()
                finalizarConError(boton, "No fue posible completar el registro. Inténtalo nuevamente.")
            }
    }

    // =========================================================
    // ERRORES FIREBASE AUTH
    // =========================================================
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

    // =========================================================
    // FINALIZAR CON ERROR
    // =========================================================
    private fun finalizarConError(boton: Button, mensaje: String) {
        habilitarRegistro(boton)
        Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
    }

    // =========================================================
    // HABILITAR REGISTRO
    // =========================================================
    private fun habilitarRegistro(boton: Button) {
        isRegistering = false
        cambiarEstadoBoton(boton, true)
    }

    // =========================================================
    // ESTADO BOTÓN
    // =========================================================
    private fun cambiarEstadoBoton(boton: Button, habilitado: Boolean) {
        boton.isEnabled = habilitado
        boton.alpha = if (habilitado) 1f else 0.6f
    }
}