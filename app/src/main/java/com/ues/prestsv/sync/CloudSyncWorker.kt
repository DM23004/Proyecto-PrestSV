package com.ues.prestsv.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.dataconnect.OptionalVariable
import com.ues.prestsv.dataconnect.*
import java.util.Date
import java.util.UUID
import kotlin.math.abs

class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!SessionAndOfflineAuthManager.hayInternet(applicationContext)) {
            return Result.retry()
        }

        val currentUser = FirebaseAuth.getInstance().currentUser ?: return Result.success()
        val db = OfflineSyncDatabase.getInstance(applicationContext)
        val connector = PrestsvConnector.instance

        return try {
            val userRes = connector.getUserByUid.ref(uid = currentUser.uid).execute()
            val userDb = userRes.data.users.firstOrNull() ?: return Result.success()
            val adminUuid = userDb.id
            val adminStr = adminUuid.toString()

            var fallos: Int
            var pasadas = 0

            do {
                fallos = sincronizarUnaPasada(db, connector, adminUuid, adminStr)
                pasadas++
            } while (fallos == 0 && db.contarTotalPendientes() > 0 && pasadas < MAX_PASADAS)

            db.actualizarContadorFlow()
            if (fallos > 0) Result.retry() else Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error general de sincronización", e)
            Result.retry()
        }
    }

    private suspend fun sincronizarUnaPasada(
        db: OfflineSyncDatabase,
        connector: PrestsvConnector,
        adminUuid: UUID,
        adminStr: String
    ): Int {
        var fallos = 0

        // ───────────── 1. CLIENTES ─────────────
        val clientesPend = db.obtenerClientesPendientes(null).filter {
            it.adminId.equals(adminStr, ignoreCase = true)
        }

        if (clientesPend.isNotEmpty()) {
            val clientesRemotos = try {
                connector.getClientesByAdmin.ref(adminId = adminUuid).execute().data.clientes
            } catch (e: Exception) {
                Log.e(TAG, "No se pudo leer clientes remotos", e)
                return clientesPend.size
            }

            for (c in clientesPend) {
                try {
                    val duiLimpio = c.dui.replace("-", "").trim()
                    val existente = clientesRemotos.firstOrNull {
                        it.dui.replace("-", "").trim() == duiLimpio
                    }

                    val dirOpt = if (!c.direccion.isNullOrBlank()) {
                        OptionalVariable.Value(c.direccion)
                    } else {
                        OptionalVariable.Undefined
                    }

                    val cloudId = if (existente != null) {
                        try {
                            val updateVars = UpdateClienteMutation.Variables(
                                id = existente.id,
                                nombreCompleto = c.nombreCompleto,
                                dui = c.dui,
                                telefono = c.telefono,
                                direccion = dirOpt,
                                estadoGeneral = c.estadoGeneral
                            )
                            connector.updateCliente.ref(updateVars).execute()
                        } catch (e: Exception) {
                            Log.w(TAG, "No se pudo actualizar cliente ${existente.id}, se asociará ID remoto", e)
                        }
                        existente.id.toString()
                    } else {
                        val createVars = CreateClienteMutation.Variables(
                            adminId = adminUuid,
                            nombreCompleto = c.nombreCompleto,
                            dui = c.dui,
                            telefono = c.telefono,
                            direccion = dirOpt,
                            estadoGeneral = c.estadoGeneral
                        )
                        connector.createCliente.ref(createVars).execute().data.cliente_insert.id.toString()
                    }

                    db.actualizarClienteIdEnDependencias(c.localId, cloudId)
                    db.eliminarClienteSincronizado(c.localId)
                } catch (e: Exception) {
                    fallos++
                    Log.e(TAG, "Fallo subiendo cliente ${c.localId}: ${e.message}", e)
                }
            }
        }

        // ───────────── 2. PRÉSTAMOS ─────────────
        val prestamosPend = db.obtenerPrestamosPendientes(null).filter {
            it.adminId.equals(adminStr, ignoreCase = true)
        }

        if (prestamosPend.isNotEmpty()) {
            val prestamosRemotos = try {
                connector.getPrestamosDashboard.ref(adminId = adminUuid).execute().data.prestamos
            } catch (e: Exception) {
                Log.e(TAG, "No se pudo leer préstamos remotos", e)
                return fallos + prestamosPend.size
            }

            for (p in prestamosPend) {
                try {
                    val existente = prestamosRemotos.firstOrNull { r ->
                        r.cliente.id.toString() == p.clienteId &&
                                abs(r.montoPrestado - p.montoPrestado) < 0.01 &&
                                r.plazoMeses == p.plazoMeses &&
                                abs(r.fechaInicio.toDate().time - p.fechaInicioMillis) < TOLERANCIA_MS
                    }

                    val cloudId = existente?.id?.toString() ?: run {
                        val vars = CreatePrestamoMutation.Variables(
                            adminId = adminUuid,
                            clienteId = UUID.fromString(p.clienteId),
                            montoPrestado = p.montoPrestado,
                            tasaInteres = p.tasaInteres,
                            montoTotal = p.montoTotal,
                            saldoPendiente = p.saldoPendiente,
                            plazoMeses = p.plazoMeses,
                            fechaInicio = Timestamp(Date(p.fechaInicioMillis)),
                            diaPagoMensual = p.diaPagoMensual,
                            estado = p.estado,
                            cuotasPagadas = OptionalVariable.Value(p.cuotasPagadas),
                            cargoMoraFijo = OptionalVariable.Value(p.cargoMoraFijo)
                        )
                        connector.createPrestamo.ref(vars).execute().data.prestamo_insert.id.toString()
                    }

                    db.actualizarPrestamoIdEnPagos(p.localId, cloudId)
                    db.eliminarPrestamoSincronizado(p.localId)
                } catch (e: Exception) {
                    fallos++
                    Log.e(TAG, "Fallo subiendo préstamo ${p.localId}: ${e.message}", e)
                }
            }
        }

        // ───────────── 3. PAGOS ─────────────
        val pagosPend = db.obtenerPagosPendientes(null).filter {
            it.adminId.equals(adminStr, ignoreCase = true)
        }.sortedBy { it.fechaPagoMillis }

        if (pagosPend.isNotEmpty()) {
            val idsPrestamosRemotos = try {
                connector.getPrestamosDashboard.ref(adminId = adminUuid).execute()
                    .data.prestamos.map { it.id.toString() }.toSet()
            } catch (e: Exception) {
                Log.e(TAG, "No se pudo leer préstamos para validar pagos", e)
                return fallos + pagosPend.size
            }

            for (pago in pagosPend) {
                try {
                    if (pago.prestamoId !in idsPrestamosRemotos) {
                        val sigueEnCola = db.obtenerPrestamosPendientes(adminStr)
                            .any { it.localId == pago.prestamoId }
                        if (sigueEnCola) continue
                        Log.w(TAG, "Pago huérfano ${pago.localId}: eliminando de la cola local")
                        db.eliminarPagoSincronizado(pago.localId)
                        continue
                    }

                    val prestamoUuid = UUID.fromString(pago.prestamoId)

                    val historialRemoto = connector.getHistorialPagos
                        .ref(prestamoId = prestamoUuid).execute().data.pagos

                    val yaSubido = historialRemoto.any { r ->
                        abs(r.montoPagado - pago.montoPagado) < 0.01 &&
                                r.tipoPago.equals(pago.tipoPago, ignoreCase = true) &&
                                abs(r.fechaPago.toDate().time - pago.fechaPagoMillis) < TOLERANCIA_MS
                    }

                    if (!yaSubido) {
                        connector.registrarPago.ref(
                            RegistrarPagoMutation.Variables(
                                adminId = adminUuid,
                                prestamoId = prestamoUuid,
                                clienteId = UUID.fromString(pago.clienteId),
                                montoPagado = pago.montoPagado,
                                cargoMoraPagado = OptionalVariable.Value(pago.cargoMoraPagado),
                                tipoPago = pago.tipoPago,
                                fechaPago = Timestamp(Date(pago.fechaPagoMillis))
                            )
                        ).execute()
                    }

                    connector.actualizarSaldoPrestamo.ref(
                        ActualizarSaldoPrestamoMutation.Variables(
                            id = prestamoUuid,
                            saldoPendiente = pago.nuevoSaldoPrestamo,
                            cuotasPagadas = pago.nuevasCuotasPagadas.coerceAtLeast(0),
                            estado = pago.nuevoEstadoPrestamo
                        )
                    ).execute()

                    db.eliminarPagoSincronizado(pago.localId)
                } catch (e: Exception) {
                    fallos++
                    Log.e(TAG, "Fallo subiendo pago ${pago.localId}: ${e.message}", e)
                }
            }
        }

        return fallos
    }

    companion object {
        private const val TAG = "CloudSync"
        private const val TOLERANCIA_MS = 2000L
        private const val MAX_PASADAS = 3

        fun encolarSincronizacionInmediata(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val req = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "PrestSV_CloudSync",
                ExistingWorkPolicy.KEEP,
                req
            )
        }
    }
}