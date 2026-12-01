@file:Suppress("DEPRECATION")

package com.ues.prestsv.auth

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.util.Patterns
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.ues.prestsv.R
import com.ues.prestsv.dashboard.DashboardActivity
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.execute
import com.ues.prestsv.dataconnect.instance
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.launch
import java.util.UUID

class LoginActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var googleSignInClient: GoogleSignInClient

    private var isPasswordVisible = false
    private var isLoggingIn = false

    private val googleSignInLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account?.idToken
                if (idToken != null) {
                    autenticarConFirebaseGoogle(idToken)
                } else {
                    finalizarLoginConError(
                        findViewById(R.id.btnAccionPrincipal),
                        "No se pudo obtener el token de Google."
                    )
                }
            } catch (e: ApiException) {
                Log.e("LoginActivity", "Error en Google Sign-In: ${e.statusCode}", e)
                finalizarLoginConError(
                    findViewById(R.id.btnAccionPrincipal),
                    "Error al iniciar sesión con Google (${e.statusCode})."
                )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("prestsv_prefs", Context.MODE_PRIVATE)
        when (prefs.getString("modo_tema", "sistema")) {
            "claro" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            "oscuro" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }

        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        auth = FirebaseAuth.getInstance()

        // Configuración de Google Sign-In Client
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleSignInClient = GoogleSignIn.getClient(this, gso)

        val tabRegister = findViewById<TextView>(R.id.tabRegister)
        val etCorreo = findViewById<EditText>(R.id.etCorreoInput)
        val etContrasena = findViewById<EditText>(R.id.etContrasenaInput)
        val cbRecordar = findViewById<CheckBox?>(R.id.cbRecordarCredenciales)
        val btnAccionPrincipal = findViewById<Button>(R.id.btnAccionPrincipal)
        val ivPasswordToggle = findViewById<ImageView>(R.id.ivPasswordToggle)
        val btnGoogle = findViewById<LinearLayout>(R.id.btnGoogle)

        cbRecordar?.isChecked = SessionAndOfflineAuthManager.recordarCredencialesActivo(this)
        val ultimoCorreo = SessionAndOfflineAuthManager.obtenerUltimoCorreo(this)
        if (ultimoCorreo.isNotEmpty()) {
            etCorreo.setText(ultimoCorreo)
            etContrasena.requestFocus()
        }

        tabRegister.setOnClickListener {
            if (isLoggingIn) return@setOnClickListener
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        btnAccionPrincipal.setOnClickListener {
            if (isLoggingIn) return@setOnClickListener

            val email = etCorreo.text.toString().trim().lowercase()
            val password = etContrasena.text.toString()
            val recordar = cbRecordar?.isChecked ?: true

            if (email.isEmpty()) {
                etCorreo.error = "Ingresa tu correo electrónico"
                etCorreo.requestFocus()
                return@setOnClickListener
            }

            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                etCorreo.error = "Ingresa un correo válido"
                etCorreo.requestFocus()
                return@setOnClickListener
            }

            if (password.isEmpty()) {
                etContrasena.error = "Ingresa tu contraseña"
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

            isLoggingIn = true
            cambiarEstadoBoton(btnAccionPrincipal, false)

            // 1. MODO OFFLINE -> Validar contra la tabla Room `usuarios_locales`
            if (!SessionAndOfflineAuthManager.hayInternet(this)) {
                val cuentaLocal = SessionAndOfflineAuthManager.validarLoginOffline(this, email, password)
                if (cuentaLocal != null) {
                    SessionAndOfflineAuthManager.isSessionActiveInRam = true
                    habilitarLogin(btnAccionPrincipal)
                    Toast.makeText(this, "Ingreso en Modo Local (${cuentaLocal.nombre})", Toast.LENGTH_SHORT).show()
                    abrirDashboard()
                } else {
                    finalizarLoginConError(
                        btnAccionPrincipal,
                        "Sin internet: esta cuenta no está guardada localmente o la contraseña es incorrecta."
                    )
                }
                return@setOnClickListener
            }

            // 2. MODO ONLINE -> Autenticar en Firebase Auth y respaldar en Room
            auth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(this) { task ->
                    if (!task.isSuccessful) {
                        val cuentaLocal = SessionAndOfflineAuthManager.validarLoginOffline(this, email, password)
                        if (cuentaLocal != null && !SessionAndOfflineAuthManager.hayInternet(this)) {
                            SessionAndOfflineAuthManager.isSessionActiveInRam = true
                            habilitarLogin(btnAccionPrincipal)
                            abrirDashboard()
                            return@addOnCompleteListener
                        }
                        habilitarLogin(btnAccionPrincipal)
                        mostrarErrorLogin(task.exception)
                        return@addOnCompleteListener
                    }

                    val usuario = auth.currentUser
                    if (usuario == null) {
                        finalizarLoginConError(btnAccionPrincipal, "No se pudo obtener la sesión.")
                        return@addOnCompleteListener
                    }

                    usuario.reload().addOnCompleteListener {
                        val usuarioActual = auth.currentUser ?: usuario
                        validarUsuarioEnDataConnect(usuarioActual, password, recordar, btnAccionPrincipal)
                    }
                }
        }

        btnGoogle.setOnClickListener {
            if (isLoggingIn) return@setOnClickListener

            if (!SessionAndOfflineAuthManager.hayInternet(this)) {
                Toast.makeText(this, "El inicio de sesión con Google requiere conexión a internet.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val cuentasGuardadas = SessionAndOfflineAuthManager.obtenerListaCuentasGuardadas(this)
            if (cuentasGuardadas.size >= 3) {
                Toast.makeText(this, "Límite alcanzado: Este dispositivo ya tiene 3 cuentas guardadas.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            isLoggingIn = true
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
                        finalizarLoginConError(btnAccionPrincipal, "No se pudo obtener la cuenta de usuario.")
                    }
                } else {
                    finalizarLoginConError(
                        btnAccionPrincipal,
                        "Error al autenticar con Firebase: ${task.exception?.localizedMessage}"
                    )
                }
            }
    }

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

                    // Llamada que coincide exactamente con los parámetros definidos en `mutations.gql`
                    connector.createUser.execute(
                        uid = usuario.uid,
                        nombre = nombreGoogle,
                        email = emailGoogle,
                        rol = "ADMIN",
                        preferenciaTema = false,
                        notificacionesActivas = true
                    )

                    // Consultar nuevamente para obtener el ID UUID generado por la base de datos de Data Connect
                    val newResponse = connector.getUserByUid.execute(uid = usuario.uid)
                    val newUser = newResponse.data.users.firstOrNull()
                        ?: throw IllegalStateException("Error al sincronizar el nuevo usuario registrado.")

                    adminId = newUser.id
                } else {
                    val rol = userData.rol.trim().uppercase()
                    if (rol != "ADMIN") {
                        auth.signOut()
                        finalizarLoginConError(boton, "No tienes permisos para acceder a este sistema.")
                        return@launch
                    }
                    adminId = userData.id
                }

                val emailFinal = usuario.email ?: ""
                val nombreFinal = usuario.displayName?.ifBlank { null } ?: userData?.nombre ?: "Administrador PrestSV"

                SessionAndOfflineAuthManager.guardarCuentaLocal(
                    context = this@LoginActivity,
                    uid = usuario.uid,
                    adminId = adminId,
                    email = emailFinal,
                    passwordPlain = "",
                    nombre = nombreFinal,
                    rol = "ADMIN",
                    recordarEnDispositivo = true
                )

                SessionAndOfflineAuthManager.isSessionActiveInRam = true
                CloudSyncWorker.encolarSincronizacionInmediata(this@LoginActivity)

                habilitarLogin(boton)
                abrirDashboard()

            } catch (e: Exception) {
                Log.e("LoginActivity", "Error al procesar cuenta Google en Data Connect", e)
                auth.signOut()
                finalizarLoginConError(
                    boton,
                    "Error al vincular cuenta de Google: ${e.localizedMessage ?: "Inténtalo nuevamente."}"
                )
            }
        }
    }

    private fun validarUsuarioEnDataConnect(
        usuario: FirebaseUser,
        passwordPlain: String,
        recordar: Boolean,
        boton: Button
    ) {
        lifecycleScope.launch {
            try {
                val connector = PrestsvConnector.instance
                val response = connector.getUserByUid.execute(uid = usuario.uid)
                val userData = response.data.users.firstOrNull()

                if (userData == null) {
                    auth.signOut()
                    finalizarLoginConError(boton, "La cuenta no está registrada en Data Connect.")
                    return@launch
                }

                val rol = userData.rol.trim().uppercase()
                if (rol != "ADMIN") {
                    auth.signOut()
                    finalizarLoginConError(boton, "No tienes permisos para acceder a este sistema.")
                    return@launch
                }

                SessionAndOfflineAuthManager.guardarCuentaLocal(
                    context = this@LoginActivity,
                    uid = usuario.uid,
                    adminId = userData.id,
                    email = userData.email,
                    passwordPlain = passwordPlain,
                    nombre = userData.nombre,
                    rol = rol,
                    recordarEnDispositivo = recordar
                )

                SessionAndOfflineAuthManager.isSessionActiveInRam = true
                CloudSyncWorker.encolarSincronizacionInmediata(this@LoginActivity)

                habilitarLogin(boton)
                abrirDashboard()

            } catch (e: Exception) {
                Log.e("LoginActivity", "Error al consultar Data Connect", e)
                auth.signOut()
                finalizarLoginConError(
                    boton,
                    "Error al validar en Data Connect: ${e.localizedMessage ?: "Inténtalo nuevamente."}"
                )
            }
        }
    }

    private fun abrirDashboard() {
        val intent = Intent(this, DashboardActivity::class.java)
        startActivity(intent)
        finish()
    }

    private fun mostrarErrorLogin(exception: Exception?) {
        val detalle = exception?.localizedMessage ?: "Verifica tus credenciales."
        Toast.makeText(this, "Error de inicio de sesión: $detalle", Toast.LENGTH_LONG).show()
    }

    private fun habilitarLogin(boton: Button) {
        isLoggingIn = false
        cambiarEstadoBoton(boton, true)
    }

    private fun finalizarLoginConError(boton: Button, mensaje: String) {
        habilitarLogin(boton)
        Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
    }

    private fun cambiarEstadoBoton(boton: Button, habilitado: Boolean) {
        boton.isEnabled = habilitado
        boton.alpha = if (habilitado) 1f else 0.6f
    }
}