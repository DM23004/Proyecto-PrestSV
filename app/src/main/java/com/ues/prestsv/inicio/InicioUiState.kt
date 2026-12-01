package com.ues.prestsv.inicio

data class PrestamoReciente(
    val id: String,
    val clienteNombre: String,
    val fecha: String,
    val monto: Double,
    val enMora: Boolean
)

data class InicioUiState(
    val ingresosMes: Double = 0.0,
    val porcentajeComparativa: Double? = null,
    val porcentajeAlDia: Int = 0,
    val porcentajeMora: Int = 0,
    val prestamosRecientesPagina: List<PrestamoReciente> = emptyList(),
    val totalPrestamos: Int = 0,
    val paginaActual: Int = 1,
    val totalPaginas: Int = 1,
    val rangoInicio: Int = 0,
    val rangoFin: Int = 0,
    val isLoading: Boolean = false
)