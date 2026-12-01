package com.ues.prestsv.pagos

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.sync.ClienteEmbeddedDto
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.IsoDateHelper
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PendingPagoLocal
import com.ues.prestsv.sync.PendingPrestamoLocal
import com.ues.prestsv.sync.PrestamoDto
import com.ues.prestsv.sync.PrestsvApiClient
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

    private val api = PrestsvApiClient.api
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
                            val userDb = api.getMe()
                            adminUuidLocal = UUID.fromString(userDb.id)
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
                val prestamosCache = (offlineDb.obtenerSnapshotPrestamos(adminIdStr) +
                        offlineDb.prestamoDao().obtenerPrestamosPorAdmin(adminIdStr))
                    .distinctBy { it.localId }
                val pagosCache = offlineDb.obtenerSnapshotPagos(adminIdStr).toMutableList()
                val pagosLocalesPendientes = offlineDb.pagoDao().obtenerPagosPorAdmin(adminIdStr).sortedBy { it.fechaPagoMillis }

                var listaPrestamosRaw = prestamosCache.map { p ->
                    PrestamoDto(
                        id = p.localId,
                        montoPrestado = p.montoPrestado,
                        tasaInteres = p.tasaInteres,
                        montoTotal = p.montoTotal,
                        saldoPendiente = p.saldoPendiente,
                        plazoMeses = p.plazoMeses,
                        fechaInicio = IsoDateHelper.format(p.fechaInicioMillis),
                        diaPagoMensual = p.diaPagoMensual,
                        estado = p.estado,
                        cuotasPagadas = p.cuotasPagadas,
                        cargoMoraFijo = p.cargoMoraFijo,
                        cliente = ClienteEmbeddedDto(
                            id = p.clienteId,
                            nombreCompleto = p.clienteNombre,
                            dui = p.clienteDui,
                            telefono = p.clienteTelefono
                        )
                    )
                }

                if (!yaCargoInicialmente && listaPrestamosRaw.isNotEmpty()) {
                    actualizarUiConDatos(listaPrestamosRaw, pagosCache, pagosLocalesPendientes)
                    yaCargoInicialmente = true
                }

                // 2. ACTUALIZACIÓN SILENCIOSA DESDE API REST EN EC2
                if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                    try {
                        val clientesRemotos = api.getClientes()
                        val clientesInactivosIds = clientesRemotos
                            .filter { it.estadoGeneral.trim().equals("Inactivo", ignoreCase = true) }
                            .map { it.id }
                            .toSet()

                        val remotos = api.getPrestamos().filter { p ->
                            p.cliente.id !in clientesInactivosIds
                        }

                        if (remotos.isNotEmpty()) {
                            listaPrestamosRaw = remotos

                            val snapshotPrestamos = remotos.map { p ->
                                val fechaMillis = try { p.fechaInicioDate().time } catch (_: Exception) { System.currentTimeMillis() }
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
                        }

                        val prestamoTituloMap = mutableMapOf<String, String>()
                        listaPrestamosRaw.groupBy { it.cliente.dui }.forEach { (_, prestamosCliente) ->
                            prestamosCliente.sortedBy { it.fechaInicioDate() }.forEachIndexed { index, p ->
                                prestamoTituloMap[p.id] = "Préstamo #${index + 1}"
                            }
                        }

                        val jobs = remotos.map { p ->
                            async {
                                try {
                                    val listaPagos = api.getPagosByPrestamo(p.id)
                                    val tituloP = prestamoTituloMap[p.id] ?: "Préstamo"

                                    listaPagos.map { pago ->
                                        PagoHistorialItem(
                                            id = pago.id,
                                            prestamoId = p.id,
                                            tituloPrestamo = tituloP,
                                            clienteNombre = p.cliente.nombreCompleto,
                                            clienteDui = p.cliente.dui,
                                            montoPagado = pago.montoPagado,
                                            moraPagada = pago.cargoMoraPagado,
                                            tipoPago = pago.tipoPago,
                                            fecha = pago.fechaPagoDate()
                                        )
                                    }
                                } catch (_: Exception) {
                                    emptyList()
                                }
                            }
                        }

                        val pagosRemotosNuevos = jobs.awaitAll().flatten()

                        if (pagosRemotosNuevos.isNotEmpty() || remotos.isEmpty()) {
                            pagosCache.clear()
                            pagosCache.addAll(pagosRemotosNuevos)
                            offlineDb.guardarSnapshotPagos(adminIdStr, pagosRemotosNuevos)
                        }
                    } catch (_: Exception) {}
                }

                actualizarUiConDatos(listaPrestamosRaw, pagosCache, pagosLocalesPendientes)
                yaCargoInicialmente = true

            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.localizedMessage) }
            }
        }
    }

    private fun actualizarUiConDatos(
        listaPrestamosRaw: List<PrestamoDto>,
        pagosBase: List<PagoHistorialItem>,
        pagosLocalesPendientes: List<PendingPagoLocal>
    ) {
        val pagosList = pagosBase.toMutableList()

        val saldoEfectivoMap = mutableMapOf<String, Double>()
        val cuotasEfectivasMap = mutableMapOf<String, Int>()
        val estadoEfectivoMap = mutableMapOf<String, String>()

        listaPrestamosRaw.forEach { p ->
            saldoEfectivoMap[p.id] = p.saldoPendiente
            cuotasEfectivasMap[p.id] = p.cuotasPagadas
            estadoEfectivoMap[p.id] = p.estado
        }

        pagosLocalesPendientes.forEach { pLocal ->
            saldoEfectivoMap[pLocal.prestamoId] = pLocal.nuevoSaldoPrestamo
            cuotasEfectivasMap[pLocal.prestamoId] = pLocal.nuevasCuotasPagadas
            estadoEfectivoMap[pLocal.prestamoId] = pLocal.nuevoEstadoPrestamo
        }

        val activos = listaPrestamosRaw
            .filter { p ->
                val est = estadoEfectivoMap[p.id] ?: p.estado
                val saldo = saldoEfectivoMap[p.id] ?: p.saldoPendiente
                est.uppercase() != "FINALIZADO" && saldo > 0.01
            }
            .mapNotNull { p ->
                try {
                    val saldo = saldoEfectivoMap[p.id] ?: p.saldoPendiente
                    val cuotas = cuotasEfectivasMap[p.id] ?: p.cuotasPagadas
                    val estRaw = estadoEfectivoMap[p.id] ?: p.estado
                    val estLegible = formatearEstadoLegible(estRaw, saldo)
                    PrestamoActivoOption(
                        prestamoId = UUID.fromString(p.id),
                        clienteId = UUID.fromString(p.cliente.id),
                        clienteNombre = p.cliente.nombreCompleto,
                        clienteDui = p.cliente.dui,
                        montoTotal = p.montoTotal,
                        saldoPendiente = saldo,
                        plazoMeses = p.plazoMeses,
                        cuotasPagadas = cuotas,
                        estado = estLegible
                    )
                } catch (_: Exception) {
                    null
                }
            }

        val prestamoTituloMap = mutableMapOf<String, String>()
        listaPrestamosRaw.groupBy { it.cliente.dui }.forEach { (_, prestamosCliente) ->
            prestamosCliente.sortedBy { it.fechaInicioDate() }.forEachIndexed { index, p ->
                prestamoTituloMap[p.id] = "Préstamo #${index + 1}"
            }
        }

        val prestamoInfoMap = listaPrestamosRaw.associate { p ->
            val titulo = prestamoTituloMap[p.id] ?: "Préstamo"
            val estEfectivo = estadoEfectivoMap[p.id] ?: p.estado
            val saldoEfectivo = saldoEfectivoMap[p.id] ?: p.saldoPendiente
            val estadoLegible = formatearEstadoLegible(estEfectivo, saldoEfectivo)
            p.id to Quadruple(p.montoTotal, p.plazoMeses, estadoLegible, titulo)
        }

        for (pLocal in pagosLocalesPendientes) {
            val yaEnNube = pagosList.any { r ->
                r.id == pLocal.localId || (
                        r.prestamoId == pLocal.prestamoId &&
                                abs(r.montoPagado - pLocal.montoPagado) < 0.01 &&
                                r.tipoPago.equals(pLocal.tipoPago, ignoreCase = true) &&
                                abs(r.fecha.time - pLocal.fechaPagoMillis) < 2000L
                        )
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
                historialPagos = pagosList.sortedByDescending { p -> p.fecha },
                resumenClientes = resumen
            )
        }
    }

    fun procesarPago(seleccion: PrestamoActivoOption, monto: Double, mora: Double) {
        val ctx = getApplication<Application>()
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val adminUuidLocal = adminUuid ?: cuentaLocal?.adminId ?: return
        val adminIdStr = adminUuidLocal.toString()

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

        offlineDb.insertarPagoPendiente(pagoPendiente)
        CloudSyncWorker.encolarSincronizacionInmediata(ctx)

        _uiState.update { it.copy(isLoading = false, pagoExitoso = true) }
        cargarDatos(silencioso = true)
    }

    fun resetPagoExitoso() {
        _uiState.update { it.copy(pagoExitoso = false) }
    }

    private fun redondear2(valor: Double): Double = Math.round(valor * 100.0) / 100.0

    private fun formatearEstadoLegible(estadoRaw: String, saldo: Double = 1.0): String {
        val limpio = estadoRaw.trim().uppercase()
        return when {
            limpio == "FINALIZADO" || saldo <= 0.01 -> "Finalizado"
            limpio == "EN_MORA" || limpio == "EN MORA" -> "En mora"
            limpio == "AL_DIA" || limpio == "AL DIA" -> "Al día"
            else -> estadoRaw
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
                    val estado = info?.third ?: "Finalizado"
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