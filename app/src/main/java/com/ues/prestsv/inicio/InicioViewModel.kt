package com.ues.prestsv.inicio

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.dataconnect.*
import com.ues.prestsv.dataconnect.*
import com.ues.prestsv.prestamos.ClientePrestamosGrupo
import com.ues.prestsv.prestamos.PrestamoItem
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.ceil

class InicioViewModel : ViewModel() {

    private val _uiState = MutableLiveData<InicioUiState>()
    val uiState: LiveData<InicioUiState> get() = _uiState

    private val auth = FirebaseAuth.getInstance()
    private val connector = PrestsvConnector.instance

    private var todosLosPrestamosRaw: MutableList<PrestamoItem> = mutableListOf()
    private var paginaActual = 1
    private val itemsPorPagina = 10
    private var ordenActual = "Más recientes"

    private val formatoFecha = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("es", "ES"))

    fun cargarDatosDashboard() {
        val currentUser = auth.currentUser ?: return
        _uiState.value = (_uiState.value ?: InicioUiState()).copy(isLoading = true)

        viewModelScope.launch {
            try {
                val userQuery = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                val usuarioDb = userQuery.data.users.firstOrNull()

                if (usuarioDb == null) {
                    _uiState.value = InicioUiState(isLoading = false)
                    return@launch
                }

                // 1. Obtener IDs de clientes inactivos para ocultarlos también en Inicio
                val clientesRes = connector.getClientesByAdmin.ref(adminId = usuarioDb.id).execute()
                val clientesInactivosIds = clientesRes.data.clientes
                    .filter { it.estadoGeneral.trim().equals("Inactivo", ignoreCase = true) }
                    .map { it.id }
                    .toSet()

                // 2. Consultar los préstamos filtrando clientes inactivos
                val prestamosResponse = connector.getPrestamosDashboard.ref(adminId = usuarioDb.id).execute()
                val listaPrestamos = prestamosResponse.data.prestamos.filter { p ->
                    p.cliente.id !in clientesInactivosIds
                }

                var totalIngresos = 0.0
                var conteoAlDia = 0
                var conteoMora = 0
                todosLosPrestamosRaw.clear()

                for (p in listaPrestamos) {
                    val monto = p.montoTotal
                    val estadoUpper = p.estado.trim().uppercase()
                    val esMora = estadoUpper == "EN_MORA" || estadoUpper == "EN MORA"

                    totalIngresos += monto
                    if (esMora) conteoMora++ else conteoAlDia++

                    val fechaTexto = try {
                        formatoFecha.format(p.fechaInicio.toDate())
                    } catch (_: Exception) {
                        "Reciente"
                    }

                    val estadoLegible = when (estadoUpper) {
                        "AL_DIA", "AL DIA" -> "Al día"
                        "EN_MORA", "EN MORA" -> "En mora"
                        "FINALIZADO" -> "Finalizado"
                        else -> p.estado
                    }

                    val cuotasPagadasReales = if (estadoLegible == "Finalizado") {
                        p.plazoMeses
                    } else {
                        p.cuotasPagadas ?: 0
                    }

                    todosLosPrestamosRaw.add(
                        PrestamoItem(
                            id = p.id.toString(),
                            clienteId = p.cliente.id.toString(),
                            clienteNombre = p.cliente.nombreCompleto,
                            clienteDui = p.cliente.dui,
                            clienteTelefono = p.cliente.telefono,
                            montoPrestado = p.montoPrestado,
                            tasaInteres = p.tasaInteres,
                            montoTotal = monto,
                            saldoPendiente = if (estadoLegible == "Finalizado") 0.0 else p.saldoPendiente,
                            cuotasTotales = p.plazoMeses,
                            cuotasPagadas = cuotasPagadasReales,
                            diaPagoMensual = p.diaPagoMensual,
                            fechaInicioTexto = fechaTexto,
                            estado = estadoLegible
                        )
                    )
                }

                val total = conteoAlDia + conteoMora
                val pctAlDia = if (total > 0) (conteoAlDia * 100) / total else 0
                val pctMora = if (total > 0) (conteoMora * 100) / total else 0

                val estadoPrevio = _uiState.value ?: InicioUiState()
                _uiState.value = estadoPrevio.copy(
                    ingresosMes = totalIngresos,
                    porcentajeAlDia = pctAlDia,
                    porcentajeMora = pctMora,
                    isLoading = false
                )

                actualizarEstadoPaginado()

            } catch (_: Exception) {
                _uiState.value = InicioUiState(
                    ingresosMes = 0.0,
                    porcentajeAlDia = 0,
                    porcentajeMora = 0,
                    isLoading = false
                )
            }
        }
    }

    fun ciclarOrden() {
        ordenActual = when (ordenActual) {
            "Más recientes" -> "Más antiguos"
            "Más antiguos" -> "Mayor monto"
            else -> "Más recientes"
        }
        paginaActual = 1
        actualizarEstadoPaginado()
    }

    fun cambiarPagina(nuevaPagina: Int) {
        val grupos = agruparPrestamosPorCliente()
        val totalPaginas = ceil(grupos.size.toDouble() / itemsPorPagina).toInt().coerceAtLeast(1)
        if (nuevaPagina in 1..totalPaginas) {
            paginaActual = nuevaPagina
            actualizarEstadoPaginado()
        }
    }

    private fun agruparPrestamosPorCliente(): List<ClientePrestamosGrupo> {
        val grupos = todosLosPrestamosRaw
            .groupBy { it.clienteId }
            .map { (_, listaCliente) ->
                val primero = listaCliente.first()
                val estadoPrioritario = when {
                    listaCliente.any { it.estado.equals("En mora", true) } -> "En mora"
                    listaCliente.any { it.estado.equals("Al día", true) } -> "Al día"
                    else -> "Finalizado"
                }

                ClientePrestamosGrupo(
                    clienteId = primero.clienteId,
                    clienteNombre = primero.clienteNombre,
                    clienteDui = primero.clienteDui,
                    clienteTelefono = primero.clienteTelefono,
                    prestamos = listaCliente,
                    montoTotalAcumulado = listaCliente.sumOf { it.montoTotal },
                    saldoPendienteAcumulado = listaCliente.sumOf { it.saldoPendiente },
                    cuotasPagadasTotales = listaCliente.sumOf { it.cuotasPagadas },
                    cuotasTotalesAcumuladas = listaCliente.sumOf { it.cuotasTotales },
                    estadoPrincipal = estadoPrioritario
                )
            }

        return when (ordenActual) {
            "Más antiguos" -> grupos.sortedBy { it.prestamos.minOfOrNull { p -> p.fechaInicioTexto } }
            "Mayor monto" -> grupos.sortedByDescending { it.montoTotalAcumulado }
            else -> grupos.sortedByDescending { it.prestamos.maxOfOrNull { p -> p.fechaInicioTexto } }
        }
    }

    private fun actualizarEstadoPaginado() {
        val gruposOrdenados = agruparPrestamosPorCliente()
        val totalGrupos = gruposOrdenados.size
        val totalPaginas = ceil(totalGrupos.toDouble() / itemsPorPagina).toInt().coerceAtLeast(1)

        val inicio = (paginaActual - 1) * itemsPorPagina
        val fin = (inicio + itemsPorPagina).coerceAtMost(totalGrupos)

        val sublista = if (totalGrupos > 0 && inicio < totalGrupos) {
            gruposOrdenados.subList(inicio, fin)
        } else {
            emptyList()
        }

        val estadoActual = _uiState.value ?: InicioUiState()
        _uiState.value = estadoActual.copy(
            gruposClientesPagina = sublista,
            totalPrestamos = totalGrupos,
            paginaActual = paginaActual,
            totalPaginas = totalPaginas,
            rangoInicio = if (totalGrupos > 0) inicio + 1 else 0,
            rangoFin = fin,
            criterioOrden = ordenActual
        )
    }
}