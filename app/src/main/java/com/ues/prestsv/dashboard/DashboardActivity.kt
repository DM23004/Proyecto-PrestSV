package com.ues.prestsv.dashboard

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.R
import com.ues.prestsv.ajustes.AjustesFragment
import com.ues.prestsv.auth.LoginActivity
import com.ues.prestsv.clientes.ClientesFragment
import com.ues.prestsv.inicio.InicioFragment
import com.ues.prestsv.notifications.AppNotificationsManager
import com.ues.prestsv.pagos.PagosFragment
import com.ues.prestsv.prestamos.PrestamosFragment
import com.ues.prestsv.sync.ApiConnectionState
import com.ues.prestsv.sync.ApiStatus
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PrestsvApiClient
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import com.ues.prestsv.sync.SyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DashboardActivity : AppCompatActivity() {

    private var connectivityManager: ConnectivityManager? = null
    private lateinit var tvEstadoConexionGlobal: TextView
    private val onlineFlow = MutableStateFlow(false)
    private val sesionNubeFlow = MutableStateFlow(false)

    private val authListener = FirebaseAuth.AuthStateListener { auth ->
        val habiaSesion = sesionNubeFlow.value
        sesionNubeFlow.value = auth.currentUser != null
        if (!habiaSesion && auth.currentUser != null) {
            AppNotificationsManager.sincronizarNotificacionesDeCuenta(applicationContext)
            CloudSyncWorker.encolarSincronizacionInmediata(applicationContext)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            super.onCapabilitiesChanged(network, caps)
            val validada = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val estabaOnline = onlineFlow.value
            onlineFlow.value = validada
            if (validada && !estabaOnline) {
                lifecycleScope.launch {
                    PrestsvApiClient.verificarConexionApi(applicationContext, force = true)
                }
                CloudSyncWorker.encolarSincronizacionInmediata(applicationContext)
            } else if (!validada) {
                PrestsvApiClient.marcarSinInternet()
            }
        }

        override fun onLost(network: Network) {
            super.onLost(network)
            val tieneNet = SessionAndOfflineAuthManager.hayInternet(applicationContext)
            onlineFlow.value = tieneNet
            if (!tieneNet) {
                PrestsvApiClient.marcarSinInternet()
            }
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
        val bottomNavigation = findViewById<BottomNavigationView>(R.id.bottomNavigation)
        onlineFlow.value = SessionAndOfflineAuthManager.hayInternet(this)

        val offlineDb = OfflineSyncDatabase.getInstance(this)
        offlineDb.actualizarContadorFlow()

        AppNotificationsManager.sincronizarNotificacionesDeCuenta(this)

        lifecycleScope.launch {
            AppNotificationsManager.notificacionesFlow.collect { lista ->
                val noLeidas = lista.count { !it.leida }
                actualizarBadgeAjustes(bottomNavigation, noLeidas)
            }
        }

        sesionNubeFlow.value = FirebaseAuth.getInstance().currentUser != null
        FirebaseAuth.getInstance().addAuthStateListener(authListener)

        lifecycleScope.launch {
            combine(
                onlineFlow,
                OfflineSyncDatabase.pendientesCountFlow,
                sesionNubeFlow,
                PrestsvApiClient.estadoApi
            ) { isOnline, pendientes, haySesion, estadoApi ->
                Quadruple(isOnline, pendientes, haySesion, estadoApi)
            }.collect { (isOnline, pendientes, haySesion, estadoApi) ->
                actualizarBadgeConexion(isOnline, pendientes, haySesion, estadoApi)
            }
        }

        tvEstadoConexionGlobal.setOnClickListener {
            val conectado = SessionAndOfflineAuthManager.hayInternet(this)
            onlineFlow.value = conectado
            val pendientes = offlineDb.contarTotalPendientes()

            if (!conectado) {
                PrestsvApiClient.marcarSinInternet()
                Toast.makeText(
                    this,
                    "Modo Offline activo ($pendientes pendiente(s) en base local Room)",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            lifecycleScope.launch {
                val estadoActual = PrestsvApiClient.verificarConexionApi(this@DashboardActivity, force = true)
                when {
                    estadoActual.status == ApiStatus.ERROR_API -> {
                        val extraPendientes = if (pendientes > 0) " ($pendientes pendiente(s) guardados localmente)" else ""
                        Toast.makeText(
                            this@DashboardActivity,
                            "${estadoActual.mensaje}$extraPendientes",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    pendientes == 0 -> {
                        Toast.makeText(
                            this@DashboardActivity,
                            "${estadoActual.mensaje} · Base de datos sincronizada",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    FirebaseAuth.getInstance().currentUser == null -> {
                        mostrarDialogoSesionRequerida(pendientes)
                    }
                    else -> {
                        CloudSyncWorker.encolarSincronizacionInmediata(this@DashboardActivity)
                        val motivo = SyncStatus.motivo.value
                        val extra = if (motivo != null) "\nÚltimo problema: $motivo" else ""
                        Toast.makeText(
                            this@DashboardActivity,
                            "Sincronizando $pendientes registro(s) con API REST (AWS EC2)...$extra",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        try {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {}

        lifecycleScope.launch {
            PrestsvApiClient.verificarConexionApi(this@DashboardActivity)
        }
        CloudSyncWorker.encolarSincronizacionInmediata(this)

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

    private fun actualizarBadgeAjustes(bottomNav: BottomNavigationView, noLeidas: Int) {
        if (noLeidas > 0) {
            val badge = bottomNav.getOrCreateBadge(R.id.nav_ajustes)
            badge.isVisible = true
            badge.number = noLeidas
            badge.backgroundColor = ContextCompat.getColor(this, R.color.error_text)
            badge.badgeTextColor = Color.WHITE
        } else {
            bottomNav.removeBadge(R.id.nav_ajustes)
        }
    }

    private fun actualizarBadgeConexion(
        isOnline: Boolean,
        pendientes: Int,
        haySesion: Boolean,
        estadoApi: ApiConnectionState
    ) {
        when {
            !isOnline || estadoApi.status == ApiStatus.SIN_INTERNET -> {
                tvEstadoConexionGlobal.text = if (pendientes > 0) "● Offline ($pendientes local)" else "● Modo Offline"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.error_text))
            }
            estadoApi.status == ApiStatus.ERROR_API -> {
                tvEstadoConexionGlobal.text = if (pendientes > 0) "● API caída ($pendientes local)" else "● API sin respuesta"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.error_text))
            }
            pendientes > 0 && !haySesion -> {
                tvEstadoConexionGlobal.text = "⚠ Inicia sesión ($pendientes)"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.error_text))
            }
            pendientes > 0 -> {
                tvEstadoConexionGlobal.text = "↻ Subiendo ($pendientes)"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_inactivo)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.badge_role_text))
            }
            else -> {
                tvEstadoConexionGlobal.text = "● Sincronizado"
                tvEstadoConexionGlobal.setBackgroundResource(R.drawable.bg_status_al_dia)
                tvEstadoConexionGlobal.setTextColor(ContextCompat.getColor(this, R.color.success_text))
            }
        }
    }

    private fun mostrarDialogoSesionRequerida(pendientes: Int) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Inicia sesión para sincronizar")
            .setMessage(
                "Tienes $pendientes registro(s) guardados en este teléfono. " +
                        "Para subirlos al servidor AWS EC2 necesitas iniciar sesión con internet. " +
                        "No se perderá nada."
            )
            .setPositiveButton("Iniciar sesión") { _, _ ->
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
            .setNegativeButton("Después", null)
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        FirebaseAuth.getInstance().removeAuthStateListener(authListener)
        try {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {}
    }

    private fun cambiarFragmento(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}