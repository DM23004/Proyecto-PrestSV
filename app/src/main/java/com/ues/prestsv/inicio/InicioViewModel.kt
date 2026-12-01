package com.ues.prestsv.inicio

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.dataconnect.*
import com.ues.prestsv.prestamos.ClientePrestamosGrupo
import com.ues.prestsv.prestamos.PrestamoItem
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PendingClienteLocal
import com.ues.prestsv.sync.PendingPrestamoLocal
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

class InicioViewModel(app: Application) : AndroidViewModel(app) {

    private val _uiState = MutableLiveData<InicioUiState>()
    val uiState: LiveData<InicioUiState> get() = _uiState

    private val auth = FirebaseAuth.getInstance()
    private val connector = PrestsvConnector.instance
    private val offlineDb = OfflineSyncDatabase.getInstance(app)

    private var todosLosPrestamosRaw: MutableList<PrestamoItem> = mutableListOf()
    private var paginaActual = 1
    private val itemsPorPagina = 10
    private var ordenActual = "Más recientes"
    private var yaCargoInicialmente = false

    private val formatoFecha = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("es", "ES"))

    init {
        viewModelScope.launch {
            OfflineSyncDatabase.pendientesCountFlow.collectLatest {
                cargarDatosDashboard(silencioso = true)
            }
        }
        cargarDatosDashboard(silencioso = false)
    }

    fun cargarDatosDashboard(silencioso: Boolean = false) {
        val ctx = getApplication<Application>()
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val currentUser = auth.currentUser

        if (currentUser == null && cuentaLocal == null) {
            _uiState.postValue(InicioUiState(isLoading = false))
            return
        }

        val tieneDatosEnMemoria = _uiState.value?.gruposClientesPagina?.isNotEmpty() == true
        if (!silencioso && !tieneDatosEnMemoria) {
            _uiState.postValue((_uiState.value ?: InicioUiState()).copy(isLoading = true))
        }

        viewModelScope.launch(Dispatchers.IO) {
            val adminIdStr = cuentaLocal?.adminId?.toString() ?: currentUser?.uid

            // 1. CARGA INMEDIATA DESDE CACHÉ LOCAL (0ms)
            if (!yaCargoInicialmente && adminIdStr != null) {
                cargarDesdeLocalInternal(adminIdStr)
                yaCargoInicialmente = true
            }

            // 2. ACTUALIZACIÓN EN SEGUNDO PLANO DE LA NUBE
            try {
                if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                    val userQuery = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                    val usuarioDb = userQuery.data.users.firstOrNull()

                    if (usuarioDb != null) {
                        val activeAdminIdStr = usuarioDb.id.toString()

                        // Clientes
                        val clientesRes = connector.getClientesByAdmin.ref(adminId = usuarioDb.id).execute()
                        val clientesRemotos = clientesRes.data.clientes

                        offlineDb.guardarSnapshotClientes(
                            clientesRemotos.map { c ->
                                PendingClienteLocal(
                                    localId = c.id.toString(),
                                    adminId = activeAdminIdStr,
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
                            .map { it.id.toString() }
                            .toSet()

                        // Préstamos
                        val prestamosResponse = connector.getPrestamosDashboard.ref(adminId = usuarioDb.id).execute()
                        val prestamosRemotos = prestamosResponse.data.prestamos

                        val snapshotPrestamos = prestamosRemotos.map { p ->
                            val fechaMillis = try {
                                p.fechaInicio.toDate().time
                            } catch (_: Exception) {
                                System.currentTimeMillis()
                            }
                            PendingPrestamoLocal(
                                localId = p.id.toString(),
                                adminId = activeAdminIdStr,
                                clienteId = p.cliente.id.toString(),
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
                                cuotasPagadas = p.cuotasPagadas ?: 0,
                                cargoMoraFijo = p.cargoMoraFijo ?: 0.0
                            )
                        }
                        offlineDb.guardarSnapshotPrestamos(snapshotPrestamos)

                        val pendientesPrestamos = offlineDb.prestamoDao().obtenerPrestamosPorAdmin(activeAdminIdStr)
                        val todosCombinados = (pendientesPrestamos + snapshotPrestamos)
                            .distinctBy { it.localId }
                            .filter { it.clienteId !in clientesInactivosIds }

                        procesarYRenderizarPrestamos(todosCombinados, activeAdminIdStr)
                        yaCargoInicialmente = true
                        return@launch
                    }
                }
            } catch (_: Exception) {}

            // Fallback a local si no hay internet o falla la red
            if (adminIdStr != null) {
                cargarDesdeLocalInternal(adminIdStr)
            }
        }
    }

    private fun cargarDesdeLocalInternal(adminIdStr: String) {
        val clientesLocales = (offlineDb.clienteDao().obtenerClientesPorAdmin(adminIdStr) +
                offlineDb.obtenerSnapshotClientes(adminIdStr)).distinctBy { it.dui }

        val inactivosIds = clientesLocales
            .filter { it.estadoGeneral.trim().equals("Inactivo", ignoreCase = true) }
            .map { it.localId }
            .toSet()

        val prestamosLocales = (offlineDb.prestamoDao().obtenerPrestamosPorAdmin(adminIdStr) +
                offlineDb.obtenerSnapshotPrestamos(adminIdStr))
            .distinctBy { it.localId }
            .filter { it.clienteId !in inactivosIds }

        procesarYRenderizarPrestamos(prestamosLocales, adminIdStr)
    }

    private fun procesarYRenderizarPrestamos(
        listaPrestamos: List<PendingPrestamoLocal>,
        adminIdStr: String
    ) {
        val pagosPendientesPorPrestamo = offlineDb.pagoDao()
            .obtenerPagosPorAdmin(adminIdStr)
            .groupBy { it.prestamoId }

        var totalIngresos = 0.0
        var conteoAlDia = 0
        var conteoMora = 0
        val nuevosPrestamosRaw = mutableListOf<PrestamoItem>()

        for (p in listaPrestamos) {
            val ultimoPagoLocal = pagosPendientesPorPrestamo[p.localId]?.maxByOrNull { it.fechaPagoMillis }
            val estadoEfectivo = ultimoPagoLocal?.nuevoEstadoPrestamo ?: p.estado
            val saldoEfectivo = ultimoPagoLocal?.nuevoSaldoPrestamo ?: p.saldoPendiente
            val cuotasEfectivas = ultimoPagoLocal?.nuevasCuotasPagadas ?: p.cuotasPagadas

            val monto = p.montoTotal
            val estadoUpper = estadoEfectivo.trim().uppercase()
            val esFinalizado = estadoUpper == "FINALIZADO" || saldoEfectivo <= 0.01
            val esMora = !esFinalizado && (estadoUpper == "EN_MORA" || estadoUpper == "EN MORA")

            totalIngresos += monto
            if (esMora) {
                conteoMora++
            } else {
                conteoAlDia++
            }

            val fechaTexto = try {
                formatoFecha.format(Date(p.fechaInicioMillis))
            } catch (_: Exception) {
                "Reciente"
            }

            val estadoLegible = when {
                esFinalizado -> "Finalizado"
                esMora -> "En mora"
                else -> "Al día"
            }

            val cuotasPagadasReales = if (esFinalizado) p.plazoMeses else cuotasEfectivas

            nuevosPrestamosRaw.add(
                PrestamoItem(
                    id = p.localId,
                    clienteId = p.clienteId,
                    clienteNombre = p.clienteNombre,
                    clienteDui = p.clienteDui,
                    clienteTelefono = p.clienteTelefono,
                    montoPrestado = p.montoPrestado,
                    tasaInteres = p.tasaInteres,
                    montoTotal = monto,
                    saldoPendiente = if (esFinalizado) 0.0 else saldoEfectivo,
                    cuotasTotales = p.plazoMeses,
                    cuotasPagadas = cuotasPagadasReales,
                    diaPagoMensual = p.diaPagoMensual,
                    fechaInicioTexto = fechaTexto,
                    estado = estadoLegible
                )
            )
        }

        todosLosPrestamosRaw = nuevosPrestamosRaw

        val total = conteoAlDia + conteoMora
        val pctAlDia = if (total > 0) (conteoAlDia * 100) / total else 0
        val pctMora = if (total > 0) (conteoMora * 100) / total else 0

        // Consolidación de datos de paginación y emisión única de estado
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

        val estadoPrevio = _uiState.value ?: InicioUiState()
        _uiState.postValue(
            estadoPrevio.copy(
                ingresosMes = totalIngresos,
                porcentajeAlDia = pctAlDia,
                porcentajeMora = pctMora,
                gruposClientesPagina = sublista,
                totalPrestamos = totalGrupos,
                paginaActual = paginaActual,
                totalPaginas = totalPaginas,
                rangoInicio = if (totalGrupos > 0) inicio + 1 else 0,
                rangoFin = fin,
                criterioOrden = ordenActual,
                isLoading = false
            )
        )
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
        _uiState.postValue(
            estadoActual.copy(
                gruposClientesPagina = sublista,
                totalPrestamos = totalGrupos,
                paginaActual = paginaActual,
                totalPaginas = totalPaginas,
                rangoInicio = if (totalGrupos > 0) inicio + 1 else 0,
                rangoFin = fin,
                criterioOrden = ordenActual
            )
        )
    }
}