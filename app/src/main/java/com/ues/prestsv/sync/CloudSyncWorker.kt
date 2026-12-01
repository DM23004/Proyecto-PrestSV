package com.ues.prestsv.sync

import android.content.Context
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

        val auth = FirebaseAuth.getInstance()
        val currentUser = auth.currentUser ?: return Result.success()

        val db = OfflineSyncDatabase.getInstance(applicationContext)
        val connector = PrestsvConnector.instance

        try {
            val userRes = connector.getUserByUid.ref(uid = currentUser.uid).execute()
            val userDb = userRes.data.users.firstOrNull() ?: return Result.success()
            val currentAdminUuid = userDb.id
            val currentAdminIdStr = currentAdminUuid.toString()

            // 1. Clientes pendientes
            val clientesRemotos = try {
                connector.getClientesByAdmin.ref(adminId = currentAdminUuid).execute().data.clientes
            } catch (_: Exception) {
                emptyList()
            }

            for (c in db.obtenerClientesPendientes(currentAdminIdStr)) {
                try {
                    val duiLimpio = c.dui.replace("-", "").trim()
                    val yaExisteEnNube = clientesRemotos.firstOrNull {
                        it.dui.replace("-", "").trim() == duiLimpio
                    }

                    if (yaExisteEnNube != null) {
                        db.actualizarClienteIdEnDependencias(c.localId, yaExisteEnNube.id.toString())
                        db.eliminarClienteSincronizado(c.localId)
                        continue
                    }

                    val vars = CreateClienteMutation.Variables(
                        adminId = currentAdminUuid,
                        nombreCompleto = c.nombreCompleto,
                        dui = c.dui,
                        telefono = c.telefono,
                        direccion = OptionalVariable.Value(c.direccion),
                        estadoGeneral = c.estadoGeneral
                    )
                    val insertRes = connector.createCliente.ref(vars).execute()
                    val nuevoCloudId = insertRes.data.cliente_insert.id.toString()

                    db.actualizarClienteIdEnDependencias(c.localId, nuevoCloudId)
                    db.eliminarClienteSincronizado(c.localId)
                } catch (_: Exception) {}
            }

            // 2. Préstamos pendientes
            val prestamosRemotosRes = try {
                connector.getPrestamosDashboard.ref(adminId = currentAdminUuid).execute().data.prestamos
            } catch (_: Exception) {
                emptyList()
            }

            for (p in db.obtenerPrestamosPendientes(currentAdminIdStr)) {
                try {
                    val yaExistePrestamo = prestamosRemotosRes.any { remoto ->
                        remoto.cliente.id.toString() == p.clienteId &&
                                abs(remoto.montoPrestado - p.montoPrestado) < 0.01 &&
                                remoto.plazoMeses == p.plazoMeses
                    }

                    if (yaExistePrestamo) {
                        db.eliminarPrestamoSincronizado(p.localId)
                        continue
                    }

                    val vars = CreatePrestamoMutation.Variables(
                        adminId = currentAdminUuid,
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
                    connector.createPrestamo.ref(vars).execute()
                    db.eliminarPrestamoSincronizado(p.localId)
                } catch (_: Exception) {}
            }

            // 3. Pagos pendientes
            for (pago in db.obtenerPagosPendientes(currentAdminIdStr)) {
                try {
                    val prestamoUuid = UUID.fromString(pago.prestamoId)

                    val historialRemoto = try {
                        connector.getHistorialPagos.ref(prestamoId = prestamoUuid).execute().data.pagos
                    } catch (_: Exception) {
                        emptyList()
                    }

                    val pagoDuplicado = historialRemoto.any { remoto ->
                        abs(remoto.montoPagado - pago.montoPagado) < 0.01 &&
                                remoto.tipoPago.equals(pago.tipoPago, ignoreCase = true)
                    }

                    if (pagoDuplicado) {
                        db.eliminarPagoSincronizado(pago.localId)
                        continue
                    }

                    val varsPago = RegistrarPagoMutation.Variables(
                        adminId = currentAdminUuid,
                        prestamoId = prestamoUuid,
                        clienteId = UUID.fromString(pago.clienteId),
                        montoPagado = pago.montoPagado,
                        cargoMoraPagado = OptionalVariable.Value(pago.cargoMoraPagado),
                        tipoPago = pago.tipoPago,
                        fechaPago = Timestamp(Date(pago.fechaPagoMillis))
                    )
                    connector.registrarPago.ref(varsPago).execute()

                    val varsActualizar = ActualizarSaldoPrestamoMutation.Variables(
                        id = prestamoUuid,
                        saldoPendiente = pago.nuevoSaldoPrestamo,
                        cuotasPagadas = if (pago.nuevasCuotasPagadas < 0) 0 else pago.nuevasCuotasPagadas,
                        estado = pago.nuevoEstadoPrestamo
                    )
                    connector.actualizarSaldoPrestamo.ref(varsActualizar).execute()

                    // Eliminar pago de la cola local inmediatamente tras éxito
                    db.eliminarPagoSincronizado(pago.localId)
                } catch (_: Exception) {}
            }

            db.actualizarContadorFlow()
            return Result.success()
        } catch (_: Exception) {
            return Result.retry()
        }
    }

    companion object {
        fun encolarSincronizacionInmediata(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val req = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "PrestSV_CloudSync",
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}