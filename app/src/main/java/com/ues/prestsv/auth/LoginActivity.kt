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
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.ues.prestsv.R
import com.ues.prestsv.dashboard.DashboardActivity
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.execute
import com.ues.prestsv.dataconnect.instance
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth

    private var isPasswordVisible = false
    private var isLoggingIn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Respetar barra de estado, barra de navegación y teclado
        val rootLogin = findViewById<android.view.View>(R.id.main)
        val pl = rootLogin.paddingLeft; val pt = rootLogin.paddingTop
        val pr = rootLogin.paddingRight; val pb = rootLogin.paddingBottom
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(rootLogin) { v, insets ->
            val b = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.ime()
            )
            v.setPadding(pl + b.left, pt + b.top, pr + b.right, pb + b.bottom)
            insets
        }

        auth = FirebaseAuth.getInstance()

        // =====================================================
        // REFERENCIAS
        // =====================================================
        val tabRegister = findViewById<TextView>(R.id.tabRegister)
        val etCorreo = findViewById<EditText>(R.id.etCorreoInput)
        val etContrasena = findViewById<EditText>(R.id.etContrasenaInput)
        val btnAccionPrincipal = findViewById<Button>(R.id.btnAccionPrincipal)
        val ivPasswordToggle = findViewById<ImageView>(R.id.ivPasswordToggle)
        val btnGoogle = findViewById<LinearLayout>(R.id.btnGoogle)

        // =====================================================
        // IR A REGISTRO
        // =====================================================
        tabRegister.setOnClickListener {
            if (isLoggingIn) return@setOnClickListener

            startActivity(Intent(this, RegisterActivity::class.java))
            overridePendingTransition(0, 0)
        }

        // =====================================================
        // INICIAR SESIÓN
        // =====================================================
        btnAccionPrincipal.setOnClickListener {
            if (isLoggingIn) return@setOnClickListener

            val email = etCorreo.text.toString().trim().lowercase()
            val password = etContrasena.text.toString()

            // =================================================
            // VALIDACIONES
            // =================================================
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

            // =================================================
            // BLOQUEAR BOTÓN
            // =================================================
            isLoggingIn = true
            cambiarEstadoBoton(btnAccionPrincipal, false)

            // =================================================
            // FIREBASE AUTHENTICATION
            // =================================================
            auth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(this) { task ->
                    if (!task.isSuccessful) {
                        habilitarLogin(btnAccionPrincipal)
                        mostrarErrorLogin(task.exception)
                        return@addOnCompleteListener
                    }

                    val usuario = auth.currentUser
                    if (usuario == null) {
                        finalizarLoginConError(btnAccionPrincipal, "No se pudo obtener la sesión.")
                        return@addOnCompleteListener
                    }

                    // Se permite ingresar sin requerir verificación por correo
                    usuario.reload().addOnCompleteListener {
                        val usuarioActual = auth.currentUser ?: usuario
                        validarUsuarioEnDataConnect(usuarioActual, btnAccionPrincipal)
                    }
                }
        }

        // =====================================================
        // GOOGLE
        // =====================================================
        btnGoogle.setOnClickListener {
            Toast.makeText(this, "Inicio de sesión con Google próximamente.", Toast.LENGTH_SHORT).show()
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
    // VALIDAR USER EN DATA CONNECT
    // =========================================================
    private fun validarUsuarioEnDataConnect(
        usuario: FirebaseUser,
        boton: Button
    ) {
        lifecycleScope.launch {
            try {
                val connector = PrestsvConnector.instance
                val response = connector.getUserByUid.execute(uid = usuario.uid)
                val userData = response.data?.users?.firstOrNull()

                if (userData == null) {
                    auth.signOut()
                    finalizarLoginConError(boton, "La cuenta no está registrada en Data Connect.")
                    return@launch
                }

                // Validar rol de manera segura
                val rol = userData.rol.trim().uppercase()
                if (rol != "ADMIN") {
                    auth.signOut()
                    finalizarLoginConError(boton, "No tienes permisos para acceder a este sistema.")
                    return@launch
                }

                habilitarLogin(boton)
                abrirDashboard(usuario)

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

    // =========================================================
    // ABRIR DASHBOARD
    // =========================================================
    private fun abrirDashboard(usuario: FirebaseUser) {
        val intent = Intent(this, DashboardActivity::class.java)
        startActivity(intent)
        finish()
    }

    // =========================================================
    // ERROR DE LOGIN
    // =========================================================
    private fun mostrarErrorLogin(exception: Exception?) {
        val detalle = exception?.localizedMessage ?: "Verifica tus credenciales."
        Toast.makeText(
            this,
            "Error de inicio de sesión: $detalle",
            Toast.LENGTH_LONG
        ).show()
    }

    // =========================================================
    // HABILITAR LOGIN
    // =========================================================
    private fun habilitarLogin(boton: Button) {
        isLoggingIn = false
        cambiarEstadoBoton(boton, true)
    }

    // =========================================================
    // ERROR Y HABILITAR LOGIN
    // =========================================================
    private fun finalizarLoginConError(boton: Button, mensaje: String) {
        habilitarLogin(boton)
        Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
    }

    // =========================================================
    // ESTADO DEL BOTÓN
    // =========================================================
    private fun cambiarEstadoBoton(boton: Button, habilitado: Boolean) {
        boton.isEnabled = habilitado
        boton.alpha = if (habilitado) 1f else 0.6f
    }

    // =========================================================
    // SESIÓN YA EXISTENTE
    // =========================================================
    override fun onStart() {
        super.onStart()

        val usuario = auth.currentUser ?: return
        val boton = findViewById<Button>(R.id.btnAccionPrincipal)

        validarUsuarioEnDataConnect(usuario, boton)
    }
}