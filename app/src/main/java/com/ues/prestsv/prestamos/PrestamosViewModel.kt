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
import kotlin.math.ceil
import java.text.SimpleDateFormat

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

                val prestamosResponse = connector.getPrestamosDashboard.ref(adminId = adminUuid).execute()
                val listaRaw = prestamosResponse.data.prestamos
                val formatoFecha = SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault())

                val listaMapeada = listaRaw.map { p ->
                    val estadoLegible = when (p.estado.uppercase()) {
                        "AL_DIA", "AL DIA" -> "Al día"
                        "EN_MORA", "EN MORA" -> "En mora"
                        "FINALIZADO" -> "Finalizado"
                        else -> p.estado
                    }

                    val fechaStr = try {
                        formatoFecha.format(p.fechaInicio.toDate())
                    } catch (_: Exception) {
                        "Reciente"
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
                        saldoPendiente = p.saldoPendiente,
                        cuotasTotales = p.plazoMeses,
                        cuotasPagadas = p.cuotasPagadas ?: 0,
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
        val filtrados = actual.prestamos.filter { item ->
            val coincideTexto = actual.textoBusqueda.isBlank() ||
                    item.clienteNombre.contains(actual.textoBusqueda, ignoreCase = true) ||
                    item.clienteDui.contains(actual.textoBusqueda, ignoreCase = true)

            val coincideEstado = actual.filtroEstado == "Todos" ||
                    item.estado.equals(actual.filtroEstado, ignoreCase = true)

            coincideTexto && coincideEstado
        }

        val totalPaginas = if (filtrados.isEmpty()) 1 else ceil(filtrados.size.toDouble() / actual.elementosPorPagina).toInt()
        val inicio = (actual.paginaActual - 1) * actual.elementosPorPagina
        val fin = (inicio + actual.elementosPorPagina).coerceAtMost(filtrados.size)
        val paginados = if (inicio < filtrados.size) filtrados.subList(inicio, fin) else emptyList()

        _uiState.update {
            it.copy(
                prestamosFiltrados = paginados,
                totalPaginas = totalPaginas
            )
        }
    }
}