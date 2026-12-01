package com.ues.prestsv.prestamos

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PendingClienteLocal
import com.ues.prestsv.sync.PendingPrestamoLocal
import com.ues.prestsv.sync.PrestsvApiClient
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil

class PrestamosViewModel(app: Application) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(PrestamosUiState())
    val uiState: StateFlow<PrestamosUiState> = _uiState.asStateFlow()

    private val auth = FirebaseAuth.getInstance()
    private val api = PrestsvApiClient.api
    private val offlineDb = OfflineSyncDatabase.getInstance(app)

    private var yaCargoInicialmente = false

    init {
        viewModelScope.launch {
            OfflineSyncDatabase.pendientesCountFlow.collectLatest {
                cargarPrestamos(silencioso = true)
            }
        }
        cargarPrestamos(silencioso = false)
    }

    fun cargarPrestamos(silencioso: Boolean = false) {
        val ctx = getApplication<Application>()
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val currentUser = auth.currentUser

        if (currentUser == null && cuentaLocal == null) {
            _uiState.update { it.copy(error = "No hay usuario autenticado", isLoading = false) }
            return
        }

        val tieneDatosEnMemoria = _uiState.value.prestamos.isNotEmpty()
        if (!silencioso && !tieneDatosEnMemoria) {
            _uiState.update { it.copy(isLoading = true, error = null) }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                var adminUuid = _uiState.value.adminId
                var adminIdStr = adminUuid?.toString() ?: cuentaLocal?.adminId?.toString()

                // 1. CARGA INMEDIATA DESDE CACHÉ LOCAL (0 ms)
                if (!yaCargoInicialmente && adminIdStr != null) {
                    cargarDesdeLocalInternal(adminIdStr)
                    yaCargoInicialmente = true
                }

                if (adminUuid == null) {
                    if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                        try {
                            val usuarioDb = api.getMe()
                            adminUuid = UUID.fromString(usuarioDb.id)
                        } catch (_: Exception) {}
                    }
                    if (adminUuid == null) {
                        adminUuid = cuentaLocal?.adminId
                    }
                    if (adminUuid == null) {
                        _uiState.update { it.copy(isLoading = false, error = "Usuario no registrado en la base de datos") }
                        return@launch
                    }
                    _uiState.update { it.copy(adminId = adminUuid) }
                }

                adminIdStr = adminUuid.toString()

                // 2. ACTUALIZACIÓN SILENCIOSA DESDE API REST EN EC2
                if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                    try {
                        val clientesRemotos = api.getClientes()
                        offlineDb.guardarSnapshotClientes(
                            clientesRemotos.map { c ->
                                PendingClienteLocal(
                                    localId = c.id,
                                    adminId = adminIdStr,
                                    nombreCompleto = c.nombreCompleto,
                                    dui = c.dui,
                                    telefono = c.telefono,
                                    direccion = c.direccion,
                                    estadoGeneral = c.estadoGeneral
                                )
                            }
                        )

                        val clientesInactivosIds = clientesRemotos
                            .filter { it.estadoGeneral.trim().equals("Inactivo", ignoreCase = true) }
                            .map { it.id }
                            .toSet()

                        val prestamosRemotos = api.getPrestamos()

                        val snapshotPrestamos = prestamosRemotos.map { p ->
                            val fechaMillis = try {
                                p.fechaInicioDate().time
                            } catch (_: Exception) {
                                System.currentTimeMillis()
                            }
                            PendingPrestamoLocal(
                                localId = p.id,
                                adminId = adminIdStr,
                                clienteId = p.cliente.id,
                                clienteNombre = p.cliente.nombreCompleto,
                                clienteDui = p.cliente.dui,
                                clienteTelefono = p.cliente.telefono,
                                montoPrestado = p.montoPrestado,
                                tasaInteres = p.tasaInteres,
                                montoTotal = p.montoTotal,
                                saldoPendiente = p.saldoPendiente,
                                plazoMeses = p.plazoMeses,
                                fechaInicioMillis = fechaMillis,
                                diaPagoMensual = p.diaPagoMensual,
                                estado = p.estado,
                                cuotasPagadas = p.cuotasPagadas,
                                cargoMoraFijo = p.cargoMoraFijo
                            )
                        }
                        offlineDb.guardarSnapshotPrestamos(snapshotPrestamos)

                        val pendientes = offlineDb.prestamoDao().obtenerPrestamosPorAdmin(adminIdStr)
                        val todosCombinados = (pendientes + snapshotPrestamos)
                            .distinctBy { it.localId }
                            .filter { it.clienteId !in clientesInactivosIds }

                        procesarYMapearPrestamos(todosCombinados, adminIdStr)
                        yaCargoInicialmente = true
                        return@launch
                    } catch (_: Exception) {}
                }

                // Fallback local si falla la red o está offline
                if (adminIdStr != null) {
                    cargarDesdeLocalInternal(adminIdStr)
                }

            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.localizedMessage ?: "Error al cargar préstamos")
                }
            }
        }
    }

    private fun cargarDesdeLocalInternal(adminIdStr: String) {
        val clientesLocales = offlineDb.clienteDao().obtenerClientesPorAdmin(adminIdStr) +
                offlineDb.obtenerSnapshotClientes(adminIdStr)
        val inactivosIds = clientesLocales
            .filter { it.estadoGeneral.trim().equals("Inactivo", ignoreCase = true) }
            .map { it.localId }
            .toSet()

        val prestamosLocales = (offlineDb.prestamoDao().obtenerPrestamosPorAdmin(adminIdStr) +
                offlineDb.obtenerSnapshotPrestamos(adminIdStr))
            .distinctBy { it.localId }
            .filter { it.clienteId !in inactivosIds }

        procesarYMapearPrestamos(prestamosLocales, adminIdStr)
    }

    private fun procesarYMapearPrestamos(
        listaRaw: List<PendingPrestamoLocal>,
        adminIdStr: String
    ) {
        val pagosPendientesPorPrestamo = offlineDb.pagoDao()
            .obtenerPagosPorAdmin(adminIdStr)
            .groupBy { it.prestamoId }

        val formatoFecha = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

        val listaMapeada = listaRaw.map { p ->
            val ultimoPagoLocal = pagosPendientesPorPrestamo[p.localId]?.maxByOrNull { it.fechaPagoMillis }
            val estadoEfectivo = ultimoPagoLocal?.nuevoEstadoPrestamo ?: p.estado
            val saldoEfectivo = ultimoPagoLocal?.nuevoSaldoPrestamo ?: p.saldoPendiente
            val cuotasEfectivas = ultimoPagoLocal?.nuevasCuotasPagadas ?: p.cuotasPagadas

            val estadoUpper = estadoEfectivo.trim().uppercase()
            val esFinalizado = estadoUpper == "FINALIZADO" || saldoEfectivo <= 0.01

            val estadoLegible = when {
                esFinalizado -> "Finalizado"
                estadoUpper == "AL_DIA" || estadoUpper == "AL DIA" -> "Al día"
                estadoUpper == "EN_MORA" || estadoUpper == "EN MORA" -> "En mora"
                else -> estadoEfectivo
            }

            val fechaStr = try {
                formatoFecha.format(Date(p.fechaInicioMillis))
            } catch (_: Exception) {
                "Reciente"
            }

            val cuotasPagadasReales = if (esFinalizado) {
                p.plazoMeses
            } else {
                cuotasEfectivas.coerceAtMost(p.plazoMeses)
            }

            PrestamoItem(
                id = p.localId,
                clienteId = p.clienteId,
                clienteNombre = p.clienteNombre,
                clienteDui = p.clienteDui,
                clienteTelefono = p.clienteTelefono,
                montoPrestado = p.montoPrestado,
                tasaInteres = p.tasaInteres,
                montoTotal = p.montoTotal,
                saldoPendiente = if (esFinalizado) 0.0 else saldoEfectivo.coerceAtLeast(0.0),
                cuotasTotales = p.plazoMeses,
                cuotasPagadas = cuotasPagadasReales,
                diaPagoMensual = p.diaPagoMensual,
                fechaInicioTexto = fechaStr,
                estado = estadoLegible
            )
        }

        _uiState.update { it.copy(prestamos = listaMapeada, isLoading = false) }
        aplicarFiltrosYPaginacion()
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

        val prestamosFiltrados = actual.prestamos.filter { item ->
            val coincideTexto = actual.textoBusqueda.isBlank() ||
                    item.clienteNombre.contains(actual.textoBusqueda, ignoreCase = true) ||
                    item.clienteDui.contains(actual.textoBusqueda, ignoreCase = true)

            val coincideEstado = actual.filtroEstado == "Todos" ||
                    item.estado.equals(actual.filtroEstado, ignoreCase = true)

            coincideTexto && coincideEstado
        }

        val grupos = prestamosFiltrados
            .groupBy { it.clienteId }
            .map { (clienteId, listaCliente) ->
                val primero = listaCliente.first()

                val estadoPrioritario = when {
                    listaCliente.any { it.estado.equals("En mora", true) } -> "En mora"
                    listaCliente.any { it.estado.equals("Al día", true) } -> "Al día"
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