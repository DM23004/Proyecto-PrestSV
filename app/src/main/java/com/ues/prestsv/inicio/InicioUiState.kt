package com.ues.prestsv.inicio

import com.ues.prestsv.prestamos.ClientePrestamosGrupo

data class InicioUiState(
    val ingresosMes: Double = 0.0,
    val porcentajeComparativa: Double? = null,
    val porcentajeAlDia: Int = 0,
    val porcentajeMora: Int = 0,
    val gruposClientesPagina: List<ClientePrestamosGrupo> = emptyList(),
    val totalPrestamos: Int = 0,
    val paginaActual: Int = 1,
    val totalPaginas: Int = 1,
    val rangoInicio: Int = 0,
    val rangoFin: Int = 0,
    val isLoading: Boolean = false,
    val criterioOrden: String = "Más recientes" // Criterio actual para el ciclo directo
)