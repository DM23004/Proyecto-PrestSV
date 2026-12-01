package com.ues.prestsv.prestamos

import java.util.UUID

data class PrestamoItem(
    val id: String,
    val clienteId: String,
    val clienteNombre: String,
    val clienteDui: String,
    val clienteTelefono: String = "",
    val montoPrestado: Double,
    val tasaInteres: Double = 0.0,
    val montoTotal: Double,
    val saldoPendiente: Double,
    val cuotasTotales: Int,
    val cuotasPagadas: Int,
    val diaPagoMensual: Int = 15,
    val fechaInicioTexto: String = "",
    val estado: String // "Al día", "En mora", "Finalizado"
)

data class ClientePrestamosGrupo(
    val clienteId: String,
    val clienteNombre: String,
    val clienteDui: String,
    val clienteTelefono: String,
    val prestamos: List<PrestamoItem>,
    val montoTotalAcumulado: Double,
    val saldoPendienteAcumulado: Double,
    val cuotasPagadasTotales: Int,
    val cuotasTotalesAcumuladas: Int,
    val estadoPrincipal: String
)

data class PrestamosUiState(
    val isLoading: Boolean = false,
    val adminId: UUID? = null,
    val prestamos: List<PrestamoItem> = emptyList(),
    val gruposClientesTotal: Int = 0,
    val gruposFiltrados: List<ClientePrestamosGrupo> = emptyList(),
    val paginaActual: Int = 1,
    val elementosPorPagina: Int = 10,
    val totalPaginas: Int = 1,
    val filtroEstado: String = "Todos",
    val textoBusqueda: String = "",
    val error: String? = null
)