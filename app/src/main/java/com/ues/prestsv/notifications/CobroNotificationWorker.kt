package com.ues.prestsv.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.R
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.instance
import com.ues.prestsv.dataconnect.ref
import java.util.Calendar

class CobroNotificationWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        try {
            val auth = FirebaseAuth.getInstance()
            val currentUser = auth.currentUser ?: return Result.success()

            val connector = PrestsvConnector.instance
            val userRes = connector.getUserByUid.ref(uid = currentUser.uid).execute()
            val userDb = userRes.data?.users?.firstOrNull() ?: return Result.success()

            val prestamosRes = connector.getPrestamosDashboard.ref(adminId = userDb.id).execute()
            val listaPrestamos = prestamosRes.data?.prestamos ?: emptyList()

            val diaActual = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)

            val cobrosHoy = listaPrestamos.filter { p ->
                p.estado.uppercase() != "FINALIZADO" && p.saldoPendiente > 0.01 && p.diaPagoMensual == diaActual
            }

            if (cobrosHoy.isNotEmpty()) {
                mostrarNotificacionGeneral(cobrosHoy.size)
            }

            return Result.success()
        } catch (_: Exception) {
            return Result.failure()
        }
    }

    private fun mostrarNotificacionGeneral(cantidadCobros: Int) {
        val channelId = "prestsv_cobros_channel"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Recordatorio de Cobros PrestSV",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notificaciones consolidadas sobre cobros programados para el día"
            }
            notificationManager.createNotificationChannel(channel)
        }

        val mensaje = "Tienes $cantidadCobros préstamo(s) pendiente(s) de cobro programados para hoy."

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_dollar_icon) // Usamos el dólar corporativo de la app
            .setContentTitle("PrestSV - Cobros del Día")
            .setContentText(mensaje)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mensaje))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)

        notificationManager.notify(1001, builder.build())
    }
}