package com.ues.prestsv.prestamos

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.firebase.dataconnect.*
import com.ues.prestsv.R
import com.ues.prestsv.dataconnect.*
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

class DetallePrestamoDialogFragment : DialogFragment() {

    private lateinit var prestamo: PrestamoItem
    private var onPrestamoActualizadoListener: (() -> Unit)? = null

    fun setOnPrestamoActualizadoListener(listener: () -> Unit) {
        this.onPrestamoActualizadoListener = listener
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        dialog?.window?.setBackgroundDrawableResource(android.R.color.transparent)
        val themedContext = ContextThemeWrapper(
            requireContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight_Dialog
        )
        return inflater.cloneInContext(themedContext)
            .inflate(R.layout.dialog_detalle_prestamo, container, false)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (!::prestamo.isInitialized) {
            dismiss()
            return
        }

        val ctx = requireContext()

        val tvNombre = view.findViewById<TextView>(R.id.tvDetalleClienteNombre)
        val tvDui = view.findViewById<TextView>(R.id.tvDetalleClienteDui)
        val tvBadge = view.findViewById<TextView>(R.id.tvDetalleEstadoBadge)
        val tvSaldo = view.findViewById<TextView>(R.id.tvDetalleSaldoPendiente)
        val tvProgresoCuotas = view.findViewById<TextView>(R.id.tvDetalleProgresoCuotas)
        val tvValorCuota = view.findViewById<TextView>(R.id.tvDetalleValorCuota)
        val pbProgreso = view.findViewById<ProgressBar>(R.id.pbDetalleProgreso)

        val tvCapital = view.findViewById<TextView>(R.id.tvDetalleCapital)
        val tvTasa = view.findViewById<TextView>(R.id.tvDetalleTasa)
        val tvMontoTotal = view.findViewById<TextView>(R.id.tvDetalleMontoTotal)
        val tvFechas = view.findViewById<TextView>(R.id.tvDetalleFechas)

        val btnCambiarMora = view.findViewById<MaterialButton>(R.id.btnCambiarMora)
        val btnWhatsApp = view.findViewById<MaterialButton>(R.id.btnRecordatorioWhatsApp)
        val contenedorHistorial = view.findViewById<LinearLayout>(R.id.contenedorHistorialPagos)
        val tvSinPagos = view.findViewById<TextView>(R.id.tvSinPagos)
        val btnCerrar = view.findViewById<Button>(R.id.btnCerrarDetalle)

        val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)
        val cuotaMensual = if (prestamo.cuotasTotales > 0) {
            prestamo.montoTotal / prestamo.cuotasTotales
        } else 0.0

        val esFinalizado = prestamo.estado.equals("Finalizado", ignoreCase = true) || prestamo.saldoPendiente <= 0.0

        // 1. Mostrar información del préstamo y sus cuotas
        tvNombre.text = prestamo.clienteNombre
        tvDui.text = "DUI: ${prestamo.clienteDui}"
        tvSaldo.text = formatoMoneda.format(if (esFinalizado) 0.0 else prestamo.saldoPendiente)
        tvProgresoCuotas.text = "Cuota ${if (esFinalizado) prestamo.cuotasTotales else prestamo.cuotasPagadas} de${prestamo.cuotasTotales}"
        tvValorCuota.text = "Cuota: ${formatoMoneda.format(cuotaMensual)}"

        val porcentaje = if (esFinalizado) 100 else if (prestamo.cuotasTotales > 0) {
            ((prestamo.cuotasPagadas.toFloat() / prestamo.cuotasTotales) * 100).toInt()
        } else 0
        pbProgreso.progress = porcentaje.coerceIn(0, 100)

        tvCapital.text = formatoMoneda.format(prestamo.montoPrestado)
        tvTasa.text = "${prestamo.tasaInteres}%"
        tvMontoTotal.text = formatoMoneda.format(prestamo.montoTotal)
        tvFechas.text = "Día ${prestamo.diaPagoMensual} (Inicio:${prestamo.fechaInicioTexto})"

        // Configurar estado visual con colores adaptados a Modo Claro y Oscuro
        tvBadge.text = if (esFinalizado) "Finalizado" else prestamo.estado
        when {
            esFinalizado -> {
                tvBadge.setBackgroundResource(R.drawable.bg_status_inactivo)
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.badge_role_text))
                btnCambiarMora.isEnabled = false
                btnCambiarMora.text = "Crédito Finalizado"
            }
            prestamo.estado.equals("en mora", ignoreCase = true) -> {
                tvBadge.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
                btnCambiarMora.text = "Quitar Mora (Al día)"
            }
            else -> {
                tvBadge.setBackgroundResource(R.drawable.bg_status_al_dia)
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.success_text))
                btnCambiarMora.text = "Marcar en Mora"
            }
        }

        val connector = PrestsvConnector.instance
        val prestamoUuid = UUID.fromString(prestamo.id)
        val clienteUuid = UUID.fromString(prestamo.clienteId)

        // 2. Cargar Historial de Cuotas Abonadas
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val res = connector.getHistorialPagos.ref(prestamoId = prestamoUuid).execute()
                val pagos = res.data.pagos
                contenedorHistorial.removeAllViews()

                if (pagos.isEmpty()) {
                    tvSinPagos.visibility = View.VISIBLE
                } else {
                    tvSinPagos.visibility = View.GONE
                    val sdf = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault())

                    pagos.forEach { pago ->
                        val fila = LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(8, 12, 8, 12)
                        }

                        val fechaStr = try {
                            sdf.format(pago.fechaPago.toDate())
                        } catch (_: Exception) {
                            "Fecha registrada"
                        }

                        val esExcedente = pago.tipoPago.contains("Sobrante", ignoreCase = true) ||
                                pago.tipoPago.contains("Excedente", ignoreCase = true)

                        val tvInfoPago = TextView(ctx).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                0,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                1f
                            )
                            text = "${pago.tipoPago}\n$fechaStr"
                            textSize = 12f
                            setTextColor(
                                ContextCompat.getColor(
                                    ctx,
                                    if (esExcedente) R.color.primary else R.color.text_secondary
                                )
                            )
                        }

                        val tvMontoPago = TextView(ctx).apply {
                            text = "+ ${formatoMoneda.format(pago.montoPagado)}"
                            textSize = 13f
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(ContextCompat.getColor(ctx, R.color.success_text))
                        }

                        fila.addView(tvInfoPago)
                        fila.addView(tvMontoPago)
                        contenedorHistorial.addView(fila)
                    }
                }
            } catch (_: Exception) {
                tvSinPagos.text = "No se pudo cargar el historial de cuotas."
            }
        }

        // 3. Recordatorio por WhatsApp
        btnWhatsApp.setOnClickListener {
            val telefonoLimpio = prestamo.clienteTelefono.replace("[^0-9+]".toRegex(), "")
            val mensaje = "Hola ${prestamo.clienteNombre}, te saludamos de *PrestSV*. " +
                    "Te recordamos tu crédito con cuota de *${formatoMoneda.format(cuotaMensual)}* " +
                    "(Día de pago: ${prestamo.diaPagoMensual} de cada mes). " +
                    "Saldo pendiente actual: *${formatoMoneda.format(if (esFinalizado) 0.0 else prestamo.saldoPendiente)}*."

            try {
                val url = "https://api.whatsapp.com/send?phone=$telefonoLimpio&text=${URLEncoder.encode(mensaje, "UTF-8")}"
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: Exception) {
                Toast.makeText(ctx, "No se pudo abrir WhatsApp", Toast.LENGTH_SHORT).show()
            }
        }

        // 4. Alternar Estado (Al día <-> En mora)
        btnCambiarMora.setOnClickListener {
            val pasaraAMora = !prestamo.estado.equals("En mora", ignoreCase = true)
            val nuevoEstadoPrestamo = if (pasaraAMora) "EN_MORA" else "AL_DIA"
            val nuevoEstadoCliente = if (pasaraAMora) "En mora" else "Al día"

            btnCambiarMora.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val varsPrestamo = ActualizarSaldoPrestamoMutation.Variables(
                        id = prestamoUuid,
                        saldoPendiente = prestamo.saldoPendiente,
                        cuotasPagadas = prestamo.cuotasPagadas,
                        estado = nuevoEstadoPrestamo
                    )
                    connector.actualizarSaldoPrestamo.ref(varsPrestamo).execute()

                    val clienteRes = connector.getClienteById.ref(clienteId = clienteUuid).execute()
                    val clienteDb = clienteRes.data.clientes.firstOrNull()
                    if (clienteDb != null) {
                        val varsCliente = UpdateClienteMutation.Variables(
                            id = clienteUuid,
                            nombreCompleto = clienteDb.nombreCompleto,
                            dui = clienteDb.dui,
                            telefono = clienteDb.telefono,
                            direccion = OptionalVariable.Value(clienteDb.direccion),
                            estadoGeneral = nuevoEstadoCliente
                        )
                        connector.updateCliente.ref(varsCliente).execute()
                    }

                    Toast.makeText(ctx, "Estado actualizado a $nuevoEstadoCliente", Toast.LENGTH_SHORT).show()
                    onPrestamoActualizadoListener?.invoke()
                    dismiss()
                } catch (_: Exception) {
                    btnCambiarMora.isEnabled = true
                    Toast.makeText(ctx, "Error al cambiar estado", Toast.LENGTH_SHORT).show()
                }
            }
        }

        btnCerrar.setOnClickListener { dismiss() }
    }

    companion object {
        const val TAG = "DetallePrestamoDialogFragment"

        fun newInstance(prestamo: PrestamoItem): DetallePrestamoDialogFragment {
            val fragment = DetallePrestamoDialogFragment()
            fragment.prestamo = prestamo
            return fragment
        }
    }
}