package com.ues.prestsv.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException

object SyncStatus {
    private val _motivo = MutableStateFlow<String?>(null)
    val motivo: StateFlow<String?> = _motivo.asStateFlow()

    fun set(texto: String?) {
        _motivo.value = texto
    }
}

private object SyncGate {
    val corriendo = AtomicBoolean(false)
    val otraPasada = AtomicBoolean(false)
}

class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private var ultimoError: String? = null
    private var bloqueadoPorSesion = false

    override suspend fun doWork(): Result {
        if (!SyncGate.corriendo.compareAndSet(false, true)) {
            return Result.retry()
        }
        return try {
            val resultado = ejecutar()
            val db = OfflineSyncDatabase.getInstance(applicationContext)
            if (resultado == Result.success() &&
                !bloqueadoPorSesion &&
                SyncGate.otraPasada.get() &&
                db.contarTotalPendientes() > 0
            ) {
                Result.retry()
            } else {
                resultado
            }
        } finally {
            SyncGate.corriendo.set(false)
        }
    }

    private suspend fun ejecutar(): Result {
        val ctx = applicationContext
        val db = OfflineSyncDatabase.getInstance(ctx)

        if (db.contarTotalPendientes() == 0) {
            SyncStatus.set(null)
            db.actualizarContadorFlow()
            return Result.success()
        }

        if (!SessionAndOfflineAuthManager.hayInternet(ctx)) {
            PrestsvApiClient.marcarSinInternet()
            SyncStatus.set("Sin conexión a internet validada")
            return Result.retry()
        }

        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null) {
            bloqueadoPorSesion = true
            SyncStatus.set("No hay sesión de la nube. Inicia sesión con internet para subir los pendientes.")
            Log.w(TAG, "Pendientes sin subir: FirebaseAuth.currentUser es null (sesión local/offline)")
            return Result.success()
        }

        val api = PrestsvApiClient.api

        return try {
            val userDb = try {
                api.getMe()
            } catch (e: retrofit2.HttpException) {
                if (e.code() == 403 || e.code() == 404) {
                    val nombreFallback = currentUser.displayName?.takeIf { it.isNotBlank() }
                        ?: SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)?.nombre
                        ?: "Administrador"
                    api.registrarUsuario(RegistroRequest(nombre = nombreFallback))
                } else {
                    throw e
                }
            }

            val adminUuid = UUID.fromString(userDb.id)
            val adminStr = userDb.id

            val cuentaActiva = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
            val cuentaNoCoincide = cuentaActiva != null && cuentaActiva.adminId != adminUuid

            var pasadas = 0
            var fallos: Int
            var huboProgreso: Boolean
            do {
                SyncGate.otraPasada.set(false)
                val antes = db.contarTotalPendientes()
                fallos = sincronizarUnaPasada(db, api, adminStr)
                val despues = db.contarTotalPendientes()
                huboProgreso = despues < antes
                pasadas++
            } while (fallos == 0 && db.contarTotalPendientes() > 0 &&
                (huboProgreso || SyncGate.otraPasada.get()) && pasadas < MAX_PASADAS
            )

            db.actualizarContadorFlow()
            val quedan = db.contarTotalPendientes()

            when {
                quedan == 0 -> {
                    SyncStatus.set(null)
                    Result.success()
                }
                fallos > 0 -> {
                    SyncStatus.set(ultimoError ?: "Error al sincronizar con el servidor API")
                    Result.retry()
                }
                cuentaNoCoincide -> {
                    bloqueadoPorSesion = true
                    SyncStatus.set("La cuenta activa del teléfono no coincide con la sesión de la nube.")
                    Result.success()
                }
                else -> {
                    SyncStatus.set("Quedan $quedan registro(s) esperando a otros datos; se reintentará.")
                    Result.retry()
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Error general de sincronización con API REST", e)
            SyncStatus.set(PrestsvApiClient.obtenerMensajeErrorAmigable(e))
            Result.retry()
        }
    }

    private fun registrarError(e: Exception, contexto: String) {
        if (e is CancellationException) throw e
        ultimoError = "Al $contexto: ${PrestsvApiClient.obtenerMensajeErrorAmigable(e)}"
        Log.e(TAG, "Fallo $contexto", e)
    }

    private suspend fun sincronizarUnaPasada(
        db: OfflineSyncDatabase,
        api: PrestsvApiService,
        adminStr: String
    ): Int {
        var fallos = 0

        // ───────────── 1. CLIENTES ─────────────
        val clientesPend = db.obtenerClientesPendientes(null).filter {
            it.adminId.equals(adminStr, ignoreCase = true)
        }

        for (c in clientesPend) {
            try {
                val res = api.putCliente(
                    id = c.localId,
                    body = ClienteRequest(
                        nombreCompleto = c.nombreCompleto,
                        dui = c.dui,
                        telefono = c.telefono,
                        direccion = c.direccion?.takeIf { it.isNotBlank() },
                        estadoGeneral = c.estadoGeneral
                    )
                )
                db.actualizarClienteIdEnDependencias(c.localId, res.id)
                db.eliminarClienteSincronizado(c.localId)
            } catch (e: Exception) {
                fallos++
                registrarError(e, "subir cliente ${c.nombreCompleto}")
            }
        }

        // ───────────── 2. PRÉSTAMOS ─────────────
        val prestamosPend = db.obtenerPrestamosPendientes(null).filter {
            it.adminId.equals(adminStr, ignoreCase = true)
        }

        for (p in prestamosPend) {
            try {
                val res = api.putPrestamo(
                    id = p.localId,
                    body = PrestamoRequest(
                        clienteId = p.clienteId,
                        montoPrestado = p.montoPrestado,
                        tasaInteres = p.tasaInteres,
                        montoTotal = p.montoTotal,
                        saldoPendiente = p.saldoPendiente,
                        plazoMeses = p.plazoMeses,
                        fechaInicio = IsoDateHelper.format(p.fechaInicioMillis),
                        diaPagoMensual = p.diaPagoMensual,
                        estado = p.estado,
                        cuotasPagadas = p.cuotasPagadas,
                        cargoMoraFijo = p.cargoMoraFijo
                    )
                )
                db.actualizarPrestamoIdEnPagos(p.localId, res.id)
                db.eliminarPrestamoSincronizado(p.localId)
            } catch (e: Exception) {
                fallos++
                registrarError(e, "subir préstamo de ${p.clienteNombre}")
            }
        }

        // ───────────── 3. PAGOS ─────────────
        val pagosPend = db.obtenerPagosPendientes(null).filter {
            it.adminId.equals(adminStr, ignoreCase = true)
        }.sortedBy { it.fechaPagoMillis }

        if (pagosPend.isNotEmpty()) {
            val idsPrestamosEnCola = db.obtenerPrestamosPendientes(null).map { it.localId }.toSet()

            for (pago in pagosPend) {
                try {
                    if (pago.prestamoId in idsPrestamosEnCola) continue

                    api.putPago(
                        id = pago.localId,
                        body = PagoRequest(
                            prestamoId = pago.prestamoId,
                            montoPagado = pago.montoPagado,
                            cargoMoraPagado = pago.cargoMoraPagado,
                            tipoPago = pago.tipoPago,
                            fechaPago = IsoDateHelper.format(pago.fechaPagoMillis),
                            nuevoSaldo = pago.nuevoSaldoPrestamo,
                            nuevasCuotasPagadas = pago.nuevasCuotasPagadas.coerceAtLeast(0),
                            nuevoEstado = pago.nuevoEstadoPrestamo
                        )
                    )
                    db.eliminarPagoSincronizado(pago.localId)
                } catch (e: Exception) {
                    fallos++
                    registrarError(e, "subir pago ${pago.tipoPago}")
                }
            }
        }

        return fallos
    }

    companion object {
        private const val TAG = "CloudSync"
        private const val MAX_PASADAS = 3
        private const val NOMBRE_TRABAJO = "PrestSV_CloudSync"

        fun encolarSincronizacionInmediata(context: Context) {
            if (SyncGate.corriendo.get()) {
                SyncGate.otraPasada.set(true)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val req = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                NOMBRE_TRABAJO,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}