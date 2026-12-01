package com.ues.prestsv.dashboard

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.ues.prestsv.R
import com.ues.prestsv.ajustes.AjustesFragment
import com.ues.prestsv.clientes.ClientesFragment
import com.ues.prestsv.inicio.InicioFragment
import com.ues.prestsv.prestamos.PrestamosFragment
import com.ues.prestsv.pagos.PagosFragment

class DashboardActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        val bottomNavigation = findViewById<BottomNavigationView>(R.id.bottomNavigation)

        // Cargar el fragmento de Inicio por defecto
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

    private fun cambiarFragmento(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }
}