package com.ues.prestsv.dashboard

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.ues.prestsv.R
import com.ues.prestsv.ajustes.AjustesFragment
import com.ues.prestsv.clientes.ClientesFragment
import com.ues.prestsv.inicio.InicioFragment
import com.ues.prestsv.pagos.PagosFragment
import com.ues.prestsv.prestamos.PrestamosFragment
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DashboardActivity : AppCompatActivity() {

    private var connectivityManager: ConnectivityManager? = null
    private lateinit var tvEstadoConexionGlobal: TextView
    private val onlineFlow = MutableStateFlow(false)

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            super.onAvailable(network)
            onlineFlow.value = true
            // Al volver la red se intenta subir lo pendiente
            CloudSyncWorker.encolarSincronizacionInmediata(applicationContext)
        }

        override fun onLost(network: Network) {
            super.onLost(network)
            onlineFlow.value = SessionAndOfflineAuthManager.hayInternet(applicationContext)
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
        setContentView(R.layout.activity_dashboard)

        tvEstadoConexionGlobal = findViewById(R.id.tvEstadoConexionGlobal)
        onlineFlow.value = SessionAndOfflineAuthManager.hayInternet(this)

        val offlineDb = OfflineSyncDatabase.getInstance(this)
        offlineDb.actualizarContadorFlow()

        lifecycleScope.launch {
            combine(onlineFlow, OfflineSyncDatabase.pendientesCountFlow) { isOnline, pendientes ->
                Pair(isOnline, pendientes)
            }.collect { (isOnline, pendientes) ->
                actualizarBadgeConexion(isOnline, pendientes)
            }
        }

        tvEstadoConexionGlobal.setOnClickListener {
            val conectado = SessionAndOfflineAuthManager.hayInternet(this)
            onlineFlow.value = conectado
            val pendientes = offlineDb.contarTotalPendientes()
            if (conectado && pendientes > 0) {
                CloudSyncWorker.encolarSincronizacionInmediata(this)
                Toast.makeText(this, "Sincronizando $pendientes registro(s) con la nube...", Toast.LENGTH_SHORT).show()
            } else if (conectado) {
                Toast.makeText(this, "Conectado y sincronizado con Firebase Cloud", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Modo Offline activo ($pendientes pendiente(s) en local)", Toast.LENGTH_SHORT).show()
            }
        }

        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        try {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {}

        // Sincronización inicial al abrir la app
        CloudSyncWorker.encolarSincronizacionInmediata(this)

        val bottomNavigation = findViewById<BottomNavigationView>(R.id.bottomNavigation)

        if (savedInstanceState == null) {
            cambiarFragmento(InicioFragment())
        }

        bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_inicio -> {
                    cambiarFragmento(InicioFragment())
                    true
                }
                R.id.nav_clientes -> {
                    cambiarFragmento(ClientesFragment())
                    true
                }
                R.id.nav_prestamos -> {
                    cambiarFragmento(PrestamosFragment())
                    true
                }
                R.id.nav_pagos -> {
                    cambiarFragmento(PagosFragment())
                    true
                }
                R.id.nav_ajustes -> {
                    cambiarFragmento(AjustesFragment())
                    true
                }
                else -> false
            }
        }
    }

    /** Solo pinta el badge. Ya no encola trabajo aquí (evita el ciclo de re-encolado). */
    private fun actualizarBadgeConexion(isOnline: Boolean, pendientes: Int) {
        when {
            isOnline && pendientes == 0 -> {
                tvEstadoConexionGlobal.text = "● Sincronizado"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_al_dia)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.success_text))
            }
            isOnline && pendientes > 0 -> {
                tvEstadoConexionGlobal.text = "↻ Subiendo ($pendientes)"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_inactivo)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.badge_role_text))
            }
            !isOnline && pendientes > 0 -> {
                tvEstadoConexionGlobal.text = "● Offline ($pendientes local)"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.error_text))
            }
            else -> {
                tvEstadoConexionGlobal.text = "● Modo Offline"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.error_text))
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {}
    }

    private fun cambiarFragmento(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }
}