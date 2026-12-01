package com.ues.prestsv.pagos

data class PagosUiState(
    val isLoading: Boolean = false,
    val prestamosActivos: List<PrestamoActivoOption> = emptyList(),
    val historialPagos: List<PagoHistorialItem> = emptyList(),
    val resumenClientes: List<ClientePagoSummary> = emptyList(),
    val error: String? = null,
    val pagoExitoso: Boolean = false
)