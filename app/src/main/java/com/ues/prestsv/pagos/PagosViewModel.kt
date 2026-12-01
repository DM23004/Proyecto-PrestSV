package com.ues.prestsv.pagos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.dataconnect.OptionalVariable
import com.ues.prestsv.dataconnect.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale
import java.util.UUID

class PagosViewModel : ViewModel() {

    private val connector = PrestsvConnector.instance
    private val auth = FirebaseAuth.getInstance()

    private val _uiState = MutableStateFlow(PagosUiState())
    val uiState: StateFlow<PagosUiState> = _uiState.asStateFlow()

    private var adminUuid: UUID? = null

    fun cargarDatos() {
        val currentUser = auth.currentUser ?: return
        _uiState.update { it.copy(isLoading = true, error = null) }

        viewModelScope.launch {
            try {
                val userRes = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                val userDb = userRes.data?.users?.firstOrNull() ?: return@launch
                adminUuid = userDb.id

                // 1. Obtener IDs de clientes inactivos para ocultar sus registros
                val clientesRes = connector.getClientesByAdmin.ref(adminId = userDb.id).execute()
                val clientesInactivosIds = clientesRes.data?.clientes
                    ?.filter { it.estadoGeneral.trim().equals("Inactivo", ignoreCase = true) }
                    ?.map { it.id }
                    ?.toSet() ?: emptySet()

                // 2. Obtener préstamos excluyendo los de clientes inactivos
                val prestamosRes = connector.getPrestamosDashboard.ref(adminId = userDb.id).execute()
                val listaPrestamos = prestamosRes.data?.prestamos?.filter { p ->
                    p.cliente.id !in clientesInactivosIds
                } ?: emptyList()

                val activos = listaPrestamos
                    .filter { p -> p.estado.uppercase() != "FINALIZADO" && p.saldoPendiente > 0.01 }
                    .map { p ->
                        PrestamoActivoOption(
                            prestamoId = p.id,
                            clienteId = p.cliente.id,
                            clienteNombre = p.cliente.nombreCompleto,
                            clienteDui = p.cliente.dui,
                            montoTotal = p.montoTotal,
                            saldoPendiente = p.saldoPendiente,
                            plazoMeses = p.plazoMeses,
                            cuotasPagadas = p.cuotasPagadas ?: 0,
                            estado = p.estado
                        )
                    }

                // Generar etiquetas correlativas de préstamos por cliente ("Préstamo #1", "Préstamo #2")
                val prestamoTituloMap = mutableMapOf<String, String>()
                listaPrestamos.groupBy { it.cliente.dui }.forEach { (_, prestamosCliente) ->
                    prestamosCliente.sortedBy { it.fechaInicio.toDate() }.forEachIndexed { index, p ->
                        prestamoTituloMap[p.id.toString()] = "Préstamo #${index + 1}"
                    }
                }

                val prestamoInfoMap = listaPrestamos.associate { p ->
                    val titulo = prestamoTituloMap[p.id.toString()] ?: "Préstamo"
                    p.id.toString() to Quadruple(p.montoTotal, p.plazoMeses, p.estado, titulo)
                }

                val pagosList = mutableListOf<PagoHistorialItem>()
                for (p in listaPrestamos) {
                    try {
                        val pagosRes = connector.getHistorialPagos.ref(prestamoId = p.id).execute()
                        val listaPagos = pagosRes.data?.pagos ?: emptyList()
                        val tituloP = prestamoTituloMap[p.id.toString()] ?: "Préstamo"

                        for (pago in listaPagos) {
                            val fechaDate = try {
                                pago.fechaPago.toDate()
                            } catch (_: Exception) {
                                Date()
                            }
                            pagosList.add(
                                PagoHistorialItem(
                                    id = pago.id.toString(),
                                    prestamoId = p.id.toString(),
                                    tituloPrestamo = tituloP,
                                    clienteNombre = p.cliente.nombreCompleto,
                                    clienteDui = p.cliente.dui,
                                    montoPagado = pago.montoPagado,
                                    moraPagada = pago.cargoMoraPagado ?: 0.0,
                                    tipoPago = pago.tipoPago,
                                    fecha = fechaDate
                                )
                            )
                        }
                    } catch (_: Exception) {}
                }

                val resumen = obtenerResumenClientes(pagosList, prestamoInfoMap)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        prestamosActivos = activos,
                        historialPagos = pagosList,
                        resumenClientes = resumen
                    )
                }

            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.localizedMessage) }
            }
        }
    }

    fun procesarPago(seleccion: PrestamoActivoOption, monto: Double, mora: Double) {
        val adminId = adminUuid ?: return
        _uiState.update { it.copy(isLoading = true, pagoExitoso = false) }

        viewModelScope.launch {
            try {
                val nuevaCuotaNum = seleccion.cuotasPagadas + 1
                val nuevoSaldo = (seleccion.saldoPendiente - monto).coerceAtLeast(0.0)

                // Detección de pago en exceso
                val esExcedente = monto > seleccion.saldoPendiente
                val excedente = if (esExcedente) monto - seleccion.saldoPendiente else 0.0

                // Determinar si el préstamo debe finalizarse
                val nuevoEstadoPrestamo = if (nuevaCuotaNum >= seleccion.plazoMeses || nuevoSaldo <= 0.01 || esExcedente) {
                    "FINALIZADO"
                } else {
                    "AL_DIA"
                }

                val cuotasFinales = if (nuevoEstadoPrestamo == "FINALIZADO") seleccion.plazoMeses else nuevaCuotaNum
                val saldoFinal = if (nuevoEstadoPrestamo == "FINALIZADO") 0.0 else nuevoSaldo

                val detalleTipoPago = when {
                    esExcedente -> String.format(Locale.US, "Cuota %d (Finalizado - Sobrante: $%.2f)", cuotasFinales, excedente)
                    mora > 0 -> "Cuota $cuotasFinales + Mora"
                    else -> "Cuota $cuotasFinales"
                }

                val varsPago = RegistrarPagoMutation.Variables(
                    adminId = adminId,
                    prestamoId = seleccion.prestamoId,
                    clienteId = seleccion.clienteId,
                    montoPagado = monto + mora,
                    cargoMoraPagado = OptionalVariable.Value(mora),
                    tipoPago = detalleTipoPago,
                    fechaPago = Timestamp.now()
                )
                connector.registrarPago.ref(varsPago).execute()

                val varsActualizar = ActualizarSaldoPrestamoMutation.Variables(
                    id = seleccion.prestamoId,
                    saldoPendiente = saldoFinal,
                    cuotasPagadas = cuotasFinales,
                    estado = nuevoEstadoPrestamo
                )
                connector.actualizarSaldoPrestamo.ref(varsActualizar).execute()

                try {
                    val clienteRes = connector.getClienteById.ref(clienteId = seleccion.clienteId).execute()
                    val clienteDb = clienteRes.data?.clientes?.firstOrNull()
                    if (clienteDb != null) {
                        val varsCliente = UpdateClienteMutation.Variables(
                            id = seleccion.clienteId,
                            nombreCompleto = clienteDb.nombreCompleto,
                            dui = clienteDb.dui,
                            telefono = clienteDb.telefono,
                            direccion = OptionalVariable.Value(clienteDb.direccion),
                            estadoGeneral = "Al día"
                        )
                        connector.updateCliente.ref(varsCliente).execute()
                    }
                } catch (_: Exception) {}

                _uiState.update { it.copy(pagoExitoso = true) }
                cargarDatos()

            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.localizedMessage ?: "Error al procesar el pago") }
            }
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun obtenerResumenClientes(
        pagos: List<PagoHistorialItem>,
        prestamoInfoMap: Map<String, Quadruple<Double, Int, String, String>>
    ): List<ClientePagoSummary> {
        return pagos.groupBy { it.clienteDui }.map { (dui, listaDePagos) ->
            val clienteNombre = listaDePagos.firstOrNull()?.clienteNombre ?: "Cliente"
            val totalAcumulado = listaDePagos.sumOf { it.montoPagado }
            val ultimaFecha = listaDePagos.maxOf { it.fecha }

            val gruposPrestamos = listaDePagos.groupBy { it.prestamoId }
                .entries.map { entry ->
                    val pId = entry.key
                    val pagosDelPrestamo = entry.value.sortedBy { it.fecha }
                    val info = prestamoInfoMap[pId]
                    val montoTotal = info?.first ?: 0.0
                    val plazo = info?.second ?: pagosDelPrestamo.size
                    val estado = info?.third ?: "FINALIZADO"
                    val tituloP = info?.fourth ?: "Préstamo"

                    PrestamoHistorialGroup(
                        prestamoId = pId,
                        tituloPrestamo = tituloP,
                        montoTotal = montoTotal,
                        cuotasTotales = plazo,
                        estado = estado,
                        pagos = pagosDelPrestamo
                    )
                }.sortedBy {
                    it.tituloPrestamo.substringAfter("#").toIntOrNull() ?: Int.MAX_VALUE
                }

            ClientePagoSummary(
                clienteDui = dui,
                clienteNombre = clienteNombre,
                totalPagadoAcumulado = totalAcumulado,
                cantidadPagosTotal = listaDePagos.size,
                ultimaFecha = ultimaFecha,
                prestamosGrupos = gruposPrestamos
            )
        }
    }
}