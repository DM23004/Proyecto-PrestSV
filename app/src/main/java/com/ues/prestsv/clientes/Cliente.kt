package com.ues.prestsv.clientes

data class Cliente(
    val id: String,
    val nombreCompleto: String,
    val dui: String,
    val telefono: String,
    val direccion: String?,
    val estadoGeneral: String,
    val saldoAFavor: Double = 0.0
)