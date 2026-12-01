package com.ues.prestsv.pagos

import java.util.Date
import java.util.UUID

data class PrestamoActivoOption(
    val prestamoId: UUID,
    val clienteId: UUID,
    val clienteNombre: String,
    val clienteDui: String,
    val montoTotal: Double,
    val saldoPendiente: Double,
    val plazoMeses: Int,
    val cuotasPagadas: Int,
    val estado: String
) {
    val cuotaSugerida: Double
        get() = if (plazoMeses > 0) (montoTotal / plazoMeses).coerceAtMost(saldoPendiente) else saldoPendiente

    override fun toString(): String = "$clienteDui - $clienteNombre"
}

data class PagoHistorialItem(
    val id: String,
    val prestamoId: String,
    val tituloPrestamo: String = "",
    val clienteNombre: String,
    val clienteDui: String,
    val montoPagado: Double,
    val moraPagada: Double,
    val tipoPago: String,
    val fecha: Date
)

data class PrestamoHistorialGroup(
    val prestamoId: String,
    val tituloPrestamo: String,
    val montoTotal: Double,
    val cuotasTotales: Int,
    val estado: String,
    val pagos: List<PagoHistorialItem>
) {
    val totalAbonado: Double
        get() = pagos.sumOf { it.montoPagado }
}

data class ClientePagoSummary(
    val clienteDui: String,
    val clienteNombre: String,
    val totalPagadoAcumulado: Double,
    val cantidadPagosTotal: Int,
    val ultimaFecha: Date,
    val prestamosGrupos: List<PrestamoHistorialGroup>
) {
    val todosLosPagos: List<PagoHistorialItem>
        get() = prestamosGrupos.flatMap { it.pagos }
}