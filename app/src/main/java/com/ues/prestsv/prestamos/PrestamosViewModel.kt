package com.ues.prestsv.prestamos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.dataconnect.*
import com.ues.prestsv.dataconnect.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.ceil

class PrestamosViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(PrestamosUiState())
    val uiState: StateFlow<PrestamosUiState> = _uiState.asStateFlow()

    private val auth = FirebaseAuth.getInstance()
    private val connector = PrestsvConnector.instance

    init {
        cargarPrestamos()
    }

    fun cargarPrestamos() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            _uiState.update { it.copy(error = "No hay usuario autenticado", isLoading = false) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                var adminUuid = _uiState.value.adminId
                if (adminUuid == null) {
                    val userQuery = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                    val usuarioDb = userQuery.data.users.firstOrNull()

                    if (usuarioDb == null) {
                        _uiState.update {
                            it.copy(isLoading = false, error = "Usuario no registrado en la base de datos")
                        }
                        return@launch
                    }
                    adminUuid = usuarioDb.id
                    _uiState.update { it.copy(adminId = adminUuid) }
                }

                // 1. Obtener IDs de clientes inactivos para ocultar todos sus registros
                val clientesRes = connector.getClientesByAdmin.ref(adminId = adminUuid).execute()
                val clientesInactivosIds = clientesRes.data.clientes
                    .filter { it.estadoGeneral.trim().equals("Inactivo", ignoreCase = true) }
                    .map { it.id }
                    .toSet()

                // 2. Obtener préstamos filtrando los clientes inactivos
                val prestamosResponse = connector.getPrestamosDashboard.ref(adminId = adminUuid).execute()
                val listaRaw = prestamosResponse.data.prestamos.filter { p ->
                    p.cliente.id !in clientesInactivosIds
                }

                val formatoFecha = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

                val listaMapeada = listaRaw.map { p ->
                    val estadoUpper = p.estado.trim().uppercase()
                    val esFinalizado = estadoUpper == "FINALIZADO" || p.saldoPendiente <= 0.01

                    val estadoLegible = when {
                        esFinalizado -> "Finalizado"
                        estadoUpper == "AL_DIA" || estadoUpper == "AL DIA" -> "Al día"
                        estadoUpper == "EN_MORA" || estadoUpper == "EN MORA" -> "En mora"
                        else -> p.estado
                    }

                    val fechaStr = try {
                        formatoFecha.format(p.fechaInicio.toDate())
                    } catch (_: Exception) {
                        "Reciente"
                    }

                    val cuotasPagadasReales = if (esFinalizado) {
                        p.plazoMeses
                    } else {
                        (p.cuotasPagadas ?: 0).coerceAtMost(p.plazoMeses)
                    }

                    PrestamoItem(
                        id = p.id.toString(),
                        clienteId = p.cliente.id.toString(),
                        clienteNombre = p.cliente.nombreCompleto,
                        clienteDui = p.cliente.dui,
                        clienteTelefono = p.cliente.telefono,
                        montoPrestado = p.montoPrestado,
                        tasaInteres = p.tasaInteres,
                        montoTotal = p.montoTotal,
                        saldoPendiente = if (esFinalizado) 0.0 else p.saldoPendiente.coerceAtLeast(0.0),
                        cuotasTotales = p.plazoMeses,
                        cuotasPagadas = cuotasPagadasReales,
                        diaPagoMensual = p.diaPagoMensual,
                        fechaInicioTexto = fechaStr,
                        estado = estadoLegible
                    )
                }

                _uiState.update { it.copy(prestamos = listaMapeada, isLoading = false) }
                aplicarFiltrosYPaginacion()

            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.localizedMessage ?: "Error al cargar préstamos")
                }
            }
        }
    }

    fun buscar(query: String) {
        _uiState.update { it.copy(textoBusqueda = query, paginaActual = 1) }
        aplicarFiltrosYPaginacion()
    }

    fun setFiltroEstado(estado: String) {
        _uiState.update { it.copy(filtroEstado = estado, paginaActual = 1) }
        aplicarFiltrosYPaginacion()
    }

    fun irAPagina(pagina: Int) {
        val total = _uiState.value.totalPaginas
        if (pagina in 1..total) {
            _uiState.update { it.copy(paginaActual = pagina) }
            aplicarFiltrosYPaginacion()
        }
    }

    private fun aplicarFiltrosYPaginacion() {
        val actual = _uiState.value

        // 1. Filtrar préstamos individuales según búsqueda y estado
        val prestamosFiltrados = actual.prestamos.filter { item ->
            val coincideTexto = actual.textoBusqueda.isBlank() ||
                    item.clienteNombre.contains(actual.textoBusqueda, ignoreCase = true) ||
                    item.clienteDui.contains(actual.textoBusqueda, ignoreCase = true)

            val coincideEstado = actual.filtroEstado == "Todos" ||
                    item.estado.equals(actual.filtroEstado, ignoreCase = true)

            coincideTexto && coincideEstado
        }

        // 2. Agrupar préstamos por clienteId para mostrar 1 sola fila por persona
        val grupos = prestamosFiltrados
            .groupBy { it.clienteId }
            .map { (clienteId, listaCliente) ->
                val primero = listaCliente.first()

                // Prioridad de estado del cliente: En mora > Al día > Finalizado
                val estadoPrioritario = when {
                    listaCliente.any { it.estado.equals("En mora", ignoreCase = true) } -> "En mora"
                    listaCliente.any { it.estado.equals("Al día", ignoreCase = true) } -> "Al día"
                    else -> "Finalizado"
                }

                ClientePrestamosGrupo(
                    clienteId = clienteId,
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

        val totalPaginas = if (grupos.isEmpty()) 1 else ceil(grupos.size.toDouble() / actual.elementosPorPagina).toInt()
        val paginaSegura = actual.paginaActual.coerceIn(1, totalPaginas)

        val inicio = (paginaSegura - 1) * actual.elementosPorPagina
        val fin = (inicio + actual.elementosPorPagina).coerceAtMost(grupos.size)
        val paginados = if (inicio < grupos.size && inicio >= 0) grupos.subList(inicio, fin) else emptyList()

        _uiState.update {
            it.copy(
                paginaActual = paginaSegura,
                gruposClientesTotal = grupos.size,
                gruposFiltrados = paginados,
                totalPaginas = totalPaginas
            )
        }
    }
}