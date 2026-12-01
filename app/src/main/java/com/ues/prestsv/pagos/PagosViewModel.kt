package com.ues.prestsv.pagos

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.dataconnect.*
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PendingPagoLocal
import com.ues.prestsv.sync.PendingPrestamoLocal
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

class PagosViewModel(app: Application) : AndroidViewModel(app) {

    private val connector = PrestsvConnector.instance
    private val auth = FirebaseAuth.getInstance()
    private val offlineDb = OfflineSyncDatabase.getInstance(app)

    private val _uiState = MutableStateFlow(PagosUiState())
    val uiState: StateFlow<PagosUiState> = _uiState.asStateFlow()

    private var adminUuid: UUID? = null
    private var yaCargoInicialmente = false

    init {
        viewModelScope.launch {
            OfflineSyncDatabase.pendientesCountFlow.collectLatest {
                cargarDatos(silencioso = true)
            }
        }
        cargarDatos(silencioso = false)
    }

    fun cargarDatos(silencioso: Boolean = false) {
        val ctx = getApplication<Application>()
        val currentUser = auth.currentUser
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)

        if (currentUser == null && cuentaLocal == null) {
            _uiState.update { it.copy(error = "No hay usuario autenticado", isLoading = false) }
            return
        }

        // Si es carga silenciosa o ya tenemos datos renderizados, NO mostramos la pantalla de carga
        val tieneDatosEnMemoria = _uiState.value.resumenClientes.isNotEmpty()
        if (!silencioso && !tieneDatosEnMemoria) {
            _uiState.update { it.copy(isLoading = true, error = null) }
        }

        viewModelScope.launch(Dispatchers.IO) {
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

                // 1. CARGA INMEDIATA DESDE CACHÉ LOCAL (0ms)
                val prestamosCache = offlineDb.obtenerSnapshotPrestamos(adminIdStr) + offlineDb.prestamoDao().obtenerPrestamosPorAdmin(adminIdStr)
                val pagosCache = offlineDb.obtenerSnapshotPagos(adminIdStr).toMutableList()
                val pagosLocalesPendientes = offlineDb.pagoDao().obtenerPagosPorAdmin(adminIdStr).sortedBy { it.fechaPagoMillis }

                var listaPrestamosRaw = prestamosCache.map { p ->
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

                // Emitir inmediatamente si hay datos de caché guardados
                if (!yaCargoInicialmente && listaPrestamosRaw.isNotEmpty()) {
                    actualizarUiConDatos(adminIdStr, listaPrestamosRaw, pagosCache, pagosLocalesPendientes)
                    yaCargoInicialmente = true
                }

                // 2. ACTUALIZACIÓN SILENCIOSA DE RED (EN SEGUNDO PLANO)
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

                        if (remotos.isNotEmpty()) {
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
                        }

                        val prestamoTituloMap = mutableMapOf<String, String>()
                        listaPrestamosRaw.groupBy { it.cliente.dui }.forEach { (_, prestamosCliente) ->
                            prestamosCliente.sortedBy { it.fechaInicio.toDate() }.forEachIndexed { index, p ->
                                prestamoTituloMap[p.id.toString()] = "Préstamo #${index + 1}"
                            }
                        }

                        // Carga PARALELA con async para optimizar velocidad de red
                        val jobs = remotos.map { p ->
                            async {
                                try {
                                    val pagosRes = connector.getHistorialPagos.ref(prestamoId = p.id).execute()
                                    val listaPagos = pagosRes.data?.pagos ?: emptyList()
                                    val tituloP = prestamoTituloMap[p.id.toString()] ?: "Préstamo"

                                    listaPagos.map { pago ->
                                        val fechaDate = try { pago.fechaPago.toDate() } catch (_: Exception) { Date() }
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
                                    }
                                } catch (_: Exception) {
                                    emptyList()
                                }
                            }
                        }

                        val pagosRemotosNuevos = jobs.awaitAll().flatten()

                        if (pagosRemotosNuevos.isNotEmpty()) {
                            pagosCache.clear()
                            pagosCache.addAll(pagosRemotosNuevos)
                            offlineDb.guardarSnapshotPagos(adminIdStr, pagosRemotosNuevos)
                        }
                    } catch (_: Exception) {}
                }

                // Renderizado final consolidado
                actualizarUiConDatos(adminIdStr, listaPrestamosRaw, pagosCache, pagosLocalesPendientes)
                yaCargoInicialmente = true

            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.localizedMessage) }
            }
        }
    }

    private fun actualizarUiConDatos(
        adminIdStr: String,
        listaPrestamosRaw: List<GetPrestamosDashboardQuery.Data.PrestamosItem>,
        pagosBase: List<PagoHistorialItem>,
        pagosLocalesPendientes: List<PendingPagoLocal>
    ) {
        val pagosList = pagosBase.toMutableList()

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

        for (pLocal in pagosLocalesPendientes) {
            val yaEnNube = pagosList.any { r ->
                r.prestamoId == pLocal.prestamoId &&
                        abs(r.montoPagado - pLocal.montoPagado) < 0.01 &&
                        r.tipoPago.equals(pLocal.tipoPago, ignoreCase = true) &&
                        abs(r.fecha.time - pLocal.fechaPagoMillis) < 2000L
            }
            if (yaEnNube) continue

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
    }

    fun procesarPago(seleccion: PrestamoActivoOption, monto: Double, mora: Double) {
        val adminUuidLocal = adminUuid ?: return
        val adminIdStr = adminUuidLocal.toString()
        val ctx = getApplication<Application>()

        _uiState.update { it.copy(isLoading = true, pagoExitoso = false) }

        val saldoActual = redondear2(seleccion.saldoPendiente)
        val montoR = redondear2(monto)

        val nuevaCuotaNum = seleccion.cuotasPagadas + 1
        val nuevoSaldo = redondear2((saldoActual - montoR).coerceAtLeast(0.0))

        val esExcedente = montoR > saldoActual
        val excedente = if (esExcedente) redondear2(montoR - saldoActual) else 0.0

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

        val pagoPendiente = PendingPagoLocal(
            localId = UUID.randomUUID().toString(),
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

        offlineDb.pagoDao().insertarPagoPendiente(pagoPendiente)
        CloudSyncWorker.encolarSincronizacionInmediata(ctx)

        _uiState.update { it.copy(isLoading = false, pagoExitoso = true) }
        cargarDatos(silencioso = true)
    }

    fun resetPagoExitoso() {
        _uiState.update { it.copy(pagoExitoso = false) }
    }

    private fun redondear2(valor: Double): Double = Math.round(valor * 100.0) / 100.0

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