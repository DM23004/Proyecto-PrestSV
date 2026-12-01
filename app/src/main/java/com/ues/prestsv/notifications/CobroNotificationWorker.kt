package com.ues.prestsv.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.R
import com.ues.prestsv.dashboard.DashboardActivity
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.instance
import com.ues.prestsv.dataconnect.ref
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import java.util.Calendar

class CobroNotificationWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        try {
            // 1. Verificar si las notificaciones están permitidas en el sistema
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                return Result.success()
            }

            // 2. Obtener la cuenta activa localmente (admite sesiones Online y Offline)
            val cuentaActiva = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(context)
                ?: return Result.success()

            val adminId = cuentaActiva.adminId.toString()
            val diaActual = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
            var cantidadCobros = 0

            val hayInternet = SessionAndOfflineAuthManager.hayInternet(context)

            // 3. Consultar préstamos: Cloud REST si hay red, fallback local si falla o está Offline
            if (hayInternet) {
                try {
                    val auth = FirebaseAuth.getInstance()
                    val currentUser = auth.currentUser
                    if (currentUser != null) {
                        val connector = PrestsvConnector.instance
                        val userRes = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                        val userDb = userRes.data?.users?.firstOrNull()

                        if (userDb != null) {
                            val prestamosRes = connector.getPrestamosDashboard.ref(adminId = userDb.id).execute()
                            val listaPrestamos = prestamosRes.data?.prestamos ?: emptyList()

                            cantidadCobros = listaPrestamos.count { p ->
                                p.estado.uppercase() != "FINALIZADO" &&
                                        p.saldoPendiente > 0.01 &&
                                        p.diaPagoMensual == diaActual
                            }
                        }
                    } else {
                        cantidadCobros = contarCobrosLocales(adminId, diaActual)
                    }
                } catch (_: Exception) {
                    cantidadCobros = contarCobrosLocales(adminId, diaActual)
                }
            } else {
                // Modo Offline: Consultar Room / Snapshots
                cantidadCobros = contarCobrosLocales(adminId, diaActual)
            }

            // 4. Lanzar la notificación si hay cobros programados para hoy
            if (cantidadCobros > 0) {
                mostrarNotificacionGeneral(cantidadCobros)
            }

            return Result.success()
        } catch (_: Exception) {
            return Result.failure()
        }
    }

    private fun contarCobrosLocales(adminId: String, diaActual: Int): Int {
        val dbLocal = OfflineSyncDatabase.getInstance(context)

        // Combinar préstamos en caché local y préstamos creados pendientes de subir
        val prestamosSnapshot = dbLocal.obtenerSnapshotPrestamos(adminId)
        val prestamosPendientes = dbLocal.obtenerPrestamosPendientes(adminId)

        val todosLosPrestamos = (prestamosSnapshot + prestamosPendientes).distinctBy { it.localId }

        return todosLosPrestamos.count { p ->
            p.estado.uppercase() != "FINALIZADO" &&
                    p.saldoPendiente > 0.01 &&
                    p.diaPagoMensual == diaActual
        }
    }

    private fun mostrarNotificacionGeneral(cantidadCobros: Int) {
        val channelId = "prestsv_cobros_channel"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Recordatorio de Cobros PrestSV",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notificaciones consolidadas sobre cobros programados para el día"
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }

        // Crear Intent para abrir el Dashboard al tocar la notificación
        val intent = Intent(context, DashboardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        val pendingIntent = PendingIntent.getActivity(context, 0, intent, pendingIntentFlags)

        val mensaje = if (cantidadCobros == 1) {
            "Tienes 1 préstamo pendiente de cobro programado para hoy."
        } else {
            "Tienes $cantidadCobros préstamos pendientes de cobro programados para hoy."
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_dollar_icon)
            .setContentTitle("PrestSV - Cobros del Día")
            .setContentText(mensaje)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mensaje))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        notificationManager.notify(1001, builder.build())
    }
}