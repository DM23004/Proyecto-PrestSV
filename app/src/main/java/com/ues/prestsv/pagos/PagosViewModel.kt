package com.ues.prestsv.pagos

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.dataconnect.OptionalVariable
import com.ues.prestsv.dataconnect.*
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PendingPagoLocal
import com.ues.prestsv.sync.PendingPrestamoLocal
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale
import java.util.UUID

class PagosViewModel(app: Application) : AndroidViewModel(app) {

    private val connector = PrestsvConnector.instance
    private val auth = FirebaseAuth.getInstance()
    private val offlineDb = OfflineSyncDatabase.getInstance(app)

    private val _uiState = MutableStateFlow(PagosUiState())
    val uiState: StateFlow<PagosUiState> = _uiState.asStateFlow()

    private var adminUuid: UUID? = null

    init {
        viewModelScope.launch {
            OfflineSyncDatabase.pendientesCountFlow.collectLatest {
                cargarDatos()
            }
        }
        cargarDatos()
    }

    fun cargarDatos() {
        val ctx = getApplication<Application>()
        val currentUser = auth.currentUser
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)

        if (currentUser == null && cuentaLocal == null) {
            _uiState.update { it.copy(error = "No hay usuario autenticado", isLoading = false) }
            return
        }

        _uiState.update { it.copy(isLoading = true, error = null) }

        viewModelScope.launch {
            try {
                var adminUuidLocal = adminUuid
                val adminIdStr: String

                if (adminUuidLocal == null) {
                    if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                        try {
                            val userRes = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                            val userDb = userRes.data?.users?.firstOrNull()
                            if (userDb != null) {
                                adminUuidLocal = userDb.id
                            }
                        } catch (_: Exception) {}
                    }
                    if (adminUuidLocal == null) {
                        adminUuidLocal = cuentaLocal?.adminId
                    }
                    if (adminUuidLocal == null) {
                        _uiState.update { it.copy(isLoading = false, error = "Usuario no registrado en la base de datos") }
                        return@launch
                    }
                    adminUuid = adminUuidLocal
                }

                adminIdStr = adminUuidLocal.toString()

                var listaPrestamosRaw = listOf<GetPrestamosDashboardQuery.Data.PrestamosItem>()
                val pagosList = mutableListOf<PagoHistorialItem>()

                // 1. CARGA ONLINE
                if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                    try {
                        val clientesRes = connector.getClientesByAdmin.ref(adminId = adminUuidLocal).execute()
                        val clientesInactivosIds = clientesRes.data?.clientes
                            ?.filter { it.estadoGeneral.trim().equals("Inactivo", ignoreCase = true) }
                            ?.map { it.id }
                            ?.toSet() ?: emptySet()

                        val prestamosRes = connector.getPrestamosDashboard.ref(adminId = adminUuidLocal).execute()
                        val remotos = prestamosRes.data?.prestamos?.filter { p ->
                            p.cliente.id !in clientesInactivosIds
                        } ?: emptyList()

                        listaPrestamosRaw = remotos

                        val snapshotPrestamos = remotos.map { p ->
                            val fechaMillis = try { p.fechaInicio.toDate().time } catch (_: Exception) { System.currentTimeMillis() }
                            PendingPrestamoLocal(
                                localId = p.id.toString(),
                                adminId = adminIdStr,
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
                    } catch (_: Exception) {}
                }

                // 2. FALLBACK A OFFLINE SI NO HAY RED
                if (listaPrestamosRaw.isEmpty()) {
                    val snapshotP = offlineDb.obtenerSnapshotPrestamos(adminIdStr) + offlineDb.prestamoDao().obtenerPrestamosPorAdmin(adminIdStr)
                    listaPrestamosRaw = snapshotP.map { p ->
                        GetPrestamosDashboardQuery.Data.PrestamosItem(
                            id = UUID.fromString(p.localId),
                            montoPrestado = p.montoPrestado,
                            tasaInteres = p.tasaInteres,
                            montoTotal = p.montoTotal,
                            saldoPendiente = p.saldoPendiente,
                            plazoMeses = p.plazoMeses,
                            fechaInicio = Timestamp(Date(p.fechaInicioMillis)),
                            diaPagoMensual = p.diaPagoMensual,
                            estado = p.estado,
                            cuotasPagadas = p.cuotasPagadas,
                            cargoMoraFijo = p.cargoMoraFijo,
                            cliente = GetPrestamosDashboardQuery.Data.PrestamosItem.Cliente(
                                id = UUID.fromString(p.clienteId),
                                nombreCompleto = p.clienteNombre,
                                dui = p.clienteDui,
                                telefono = p.clienteTelefono
                            )
                        )
                    }
                }

                val pagosLocalesPendientes = offlineDb.pagoDao().obtenerPagosPorAdmin(adminIdStr)
                val saldoEfectivoMap = mutableMapOf<String, Double>()
                val cuotasEfectivasMap = mutableMapOf<String, Int>()
                val estadoEfectivoMap = mutableMapOf<String, String>()

                listaPrestamosRaw.forEach { p ->
                    saldoEfectivoMap[p.id.toString()] = p.saldoPendiente
                    cuotasEfectivasMap[p.id.toString()] = p.cuotasPagadas ?: 0
                    estadoEfectivoMap[p.id.toString()] = p.estado
                }

                pagosLocalesPendientes.forEach { pLocal ->
                    saldoEfectivoMap[pLocal.prestamoId] = pLocal.nuevoSaldoPrestamo
                    cuotasEfectivasMap[pLocal.prestamoId] = pLocal.nuevasCuotasPagadas
                    estadoEfectivoMap[pLocal.prestamoId] = pLocal.nuevoEstadoPrestamo
                }

                val activos = listaPrestamosRaw
                    .filter { p ->
                        val est = estadoEfectivoMap[p.id.toString()] ?: p.estado
                        val saldo = saldoEfectivoMap[p.id.toString()] ?: p.saldoPendiente
                        est.uppercase() != "FINALIZADO" && saldo > 0.01
                    }
                    .map { p ->
                        val saldo = saldoEfectivoMap[p.id.toString()] ?: p.saldoPendiente
                        val cuotas = cuotasEfectivasMap[p.id.toString()] ?: (p.cuotasPagadas ?: 0)
                        val est = estadoEfectivoMap[p.id.toString()] ?: p.estado
                        PrestamoActivoOption(
                            prestamoId = p.id,
                            clienteId = p.cliente.id,
                            clienteNombre = p.cliente.nombreCompleto,
                            clienteDui = p.cliente.dui,
                            montoTotal = p.montoTotal,
                            saldoPendiente = saldo,
                            plazoMeses = p.plazoMeses,
                            cuotasPagadas = cuotas,
                            estado = est
                        )
                    }

                val prestamoTituloMap = mutableMapOf<String, String>()
                listaPrestamosRaw.groupBy { it.cliente.dui }.forEach { (_, prestamosCliente) ->
                    prestamosCliente.sortedBy { it.fechaInicio.toDate() }.forEachIndexed { index, p ->
                        prestamoTituloMap[p.id.toString()] = "Préstamo #${index + 1}"
                    }
                }

                val prestamoInfoMap = listaPrestamosRaw.associate { p ->
                    val titulo = prestamoTituloMap[p.id.toString()] ?: "Préstamo"
                    p.id.toString() to Quadruple(p.montoTotal, p.plazoMeses, p.estado, titulo)
                }

                // Cargar historial remoto de pagos
                for (p in listaPrestamosRaw) {
                    try {
                        val pagosRes = connector.getHistorialPagos.ref(prestamoId = p.id).execute()
                        val listaPagos = pagosRes.data?.pagos ?: emptyList()
                        val tituloP = prestamoTituloMap[p.id.toString()] ?: "Préstamo"

                        for (pago in listaPagos) {
                            val fechaDate = try { pago.fechaPago.toDate() } catch (_: Exception) { Date() }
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

                // Añadir pagos locales pendientes para que se muestren en el diálogo de detalle incluso sin internet
                for (pLocal in pagosLocalesPendientes) {
                    val tituloP = prestamoTituloMap[pLocal.prestamoId] ?: "Préstamo"
                    pagosList.add(
                        PagoHistorialItem(
                            id = pLocal.localId,
                            prestamoId = pLocal.prestamoId,
                            tituloPrestamo = tituloP,
                            clienteNombre = pLocal.clienteNombre,
                            clienteDui = pLocal.clienteDui,
                            montoPagado = pLocal.montoPagado,
                            moraPagada = pLocal.cargoMoraPagado,
                            tipoPago = pLocal.tipoPago,
                            fecha = Date(pLocal.fechaPagoMillis)
                        )
                    )
                }

                val resumen = obtenerResumenClientes(pagosList, prestamoInfoMap)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        prestamosActivos = activos,
                        historialPagos = pagosList.sortedByDescending { it.fecha },
                        resumenClientes = resumen
                    )
                }

            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.localizedMessage) }
            }
        }
    }

    fun procesarPago(seleccion: PrestamoActivoOption, monto: Double, mora: Double) {
        val adminUuidLocal = adminUuid ?: return
        val adminIdStr = adminUuidLocal.toString()
        val ctx = getApplication<Application>()

        _uiState.update { it.copy(isLoading = true, pagoExitoso = false) }

        val nuevaCuotaNum = seleccion.cuotasPagadas + 1
        val nuevoSaldo = (seleccion.saldoPendiente - monto).coerceAtLeast(0.0)

        val esExcedente = monto > seleccion.saldoPendiente
        val excedente = if (esExcedente) monto - seleccion.saldoPendiente else 0.0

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

        val localPagoId = UUID.randomUUID().toString()
        val pagoPendiente = PendingPagoLocal(
            localId = localPagoId,
            adminId = adminIdStr,
            prestamoId = seleccion.prestamoId.toString(),
            clienteId = seleccion.clienteId.toString(),
            clienteNombre = seleccion.clienteNombre,
            clienteDui = seleccion.clienteDui,
            montoPagado = monto + mora,
            cargoMoraPagado = mora,
            tipoPago = detalleTipoPago,
            fechaPagoMillis = System.currentTimeMillis(),
            nuevoSaldoPrestamo = saldoFinal,
            nuevasCuotasPagadas = cuotasFinales,
            nuevoEstadoPrestamo = nuevoEstadoPrestamo
        )

        // Registrar siempre en Room para actualización instantánea en UI
        offlineDb.pagoDao().insertarPagoPendiente(pagoPendiente)

        // MODO OFFLINE
        if (!SessionAndOfflineAuthManager.hayInternet(ctx)) {
            CloudSyncWorker.encolarSincronizacionInmediata(ctx)
            _uiState.update { it.copy(isLoading = false, pagoExitoso = true) }
            cargarDatos()
            return
        }

        // MODO ONLINE
        viewModelScope.launch {
            try {
                val varsPago = RegistrarPagoMutation.Variables(
                    adminId = adminUuidLocal,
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

                // Borrar de pendientes locales porque ya subió con éxito
                offlineDb.pagoDao().eliminarPagoSincronizado(localPagoId)
                CloudSyncWorker.encolarSincronizacionInmediata(getApplication())

                _uiState.update { it.copy(pagoExitoso = true) }
                cargarDatos()

            } catch (e: Exception) {
                CloudSyncWorker.encolarSincronizacionInmediata(ctx)
                _uiState.update { it.copy(isLoading = false, pagoExitoso = true) }
                cargarDatos()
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