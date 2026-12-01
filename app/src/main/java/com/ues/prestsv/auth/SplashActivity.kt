package com.ues.prestsv.auth

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.dashboard.DashboardActivity
import com.ues.prestsv.sync.SessionAndOfflineAuthManager

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("prestsv_prefs", Context.MODE_PRIVATE)
        when (prefs.getString("modo_tema", "sistema")) {
            "claro" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            "oscuro" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }

        super.onCreate(savedInstanceState)

        val auth = FirebaseAuth.getInstance()
        val recordar = SessionAndOfflineAuthManager.isRecordarActivo(this)
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(this)

        // Redirigir directamente al Dashboard si está activado "Recordar credenciales"
        // y existe una sesión activa en Firebase o una cuenta local persistida
        val sesionValida = recordar && (auth.currentUser != null || cuentaLocal != null)

        val intent = if (sesionValida || SessionAndOfflineAuthManager.isSessionActiveInRam) {
            SessionAndOfflineAuthManager.isSessionActiveInRam = true
            Intent(this, DashboardActivity::class.java)
        } else {
            if (!recordar) {
                auth.signOut()
            }
            Intent(this, LoginActivity::class.java)
        }

        startActivity(intent)
        finish()
    }
}