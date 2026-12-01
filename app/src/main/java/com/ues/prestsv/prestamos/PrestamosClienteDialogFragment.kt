package com.ues.prestsv.prestamos

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.ues.prestsv.R
import java.text.NumberFormat
import java.util.Locale

class PrestamosClienteDialogFragment : DialogFragment() {

    private var grupo: ClientePrestamosGrupo? = null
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
        return inflater.inflate(R.layout.dialog_prestamos_cliente, container, false)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val datosGrupo = grupo ?: run {
            dismiss()
            return
        }

        val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)

        val tvNombre = view.findViewById<TextView>(R.id.tvGrupoNombreCliente)
        val tvDui = view.findViewById<TextView>(R.id.tvGrupoDuiCliente)
        val btnCerrar = view.findViewById<ImageButton>(R.id.btnCerrarGrupoPrestamos)
        val contenedor = view.findViewById<LinearLayout>(R.id.contenedorTarjetasPrestamos)
        val tvMontoTotal = view.findViewById<TextView>(R.id.tvGrupoMontoTotal)
        val tvSaldoTotal = view.findViewById<TextView>(R.id.tvGrupoSaldoTotal)

        tvNombre.text = datosGrupo.clienteNombre
        tvDui.text = "DUI: ${datosGrupo.clienteDui}"
        tvMontoTotal.text = formatoMoneda.format(datosGrupo.montoTotalAcumulado)
        tvSaldoTotal.text = formatoMoneda.format(datosGrupo.saldoPendienteAcumulado)

        btnCerrar.setOnClickListener { dismiss() }

        contenedor.removeAllViews()

        // Construir una tarjeta desplegable por cada préstamo del cliente (Préstamo #1, #2, #3...)
        datosGrupo.prestamos.forEachIndexed { index, prestamo ->
            val cardView = crearTarjetaPrestamoExpandible(index + 1, prestamo, formatoMoneda)
            contenedor.addView(cardView)
        }
    }

    private fun crearTarjetaPrestamoExpandible(
        numero: Int,
        prestamo: PrestamoItem,
        formatoMoneda: NumberFormat
    ): View {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        fun Int.dp(): Int = (this * density).toInt()

        val card = MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 10.dp()
            }
            radius = 12.dp().toFloat()
            cardElevation = 0f
            strokeWidth = 1.dp()
            strokeColor = ContextCompat.getColor(ctx, R.color.card_stroke)
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.ps_chip))
        }

        val rootLinear = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // --- ENCABEZADO CLICKEABLE (Préstamo #1 + Badge + Monto + ▼) ---
        val headerLayout = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14.dp(), 14.dp(), 14.dp(), 14.dp())
            isClickable = true
            isFocusable = true
        }

        val infoLeftLayout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val tvTitulo = TextView(ctx).apply {
            text = "Préstamo #$numero"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
        }

        val tvBadge = TextView(ctx).apply {
            text = prestamo.estado.uppercase(Locale.ROOT)
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(8.dp(), 3.dp(), 8.dp(), 3.dp())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = 8.dp()
            }

            when (prestamo.estado.lowercase(Locale.ROOT)) {
                "en mora" -> {
                    setBackgroundResource(R.drawable.bg_status_en_mora)
                    setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
                }
                "finalizado" -> {
                    setBackgroundResource(R.drawable.bg_status_inactivo)
                    setTextColor(ContextCompat.getColor(ctx, R.color.badge_role_text))
                }
                else -> {
                    setBackgroundResource(R.drawable.bg_status_al_dia)
                    setTextColor(ContextCompat.getColor(ctx, R.color.success_text))
                }
            }
        }

        titleRow.addView(tvTitulo)
        titleRow.addView(tvBadge)

        val tvSubtitulo = TextView(ctx).apply {
            text = "Monto: ${formatoMoneda.format(prestamo.montoTotal)} • Cuota ${prestamo.cuotasPagadas} de ${prestamo.cuotasTotales}"
            textSize = 12f
            setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            setPadding(0, 3.dp(), 0, 0)
        }

        infoLeftLayout.addView(titleRow)
        infoLeftLayout.addView(tvSubtitulo)

        val tvFlecha = TextView(ctx).apply {
            text = "▼"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            setPadding(8.dp(), 0, 4.dp(), 0)
        }

        headerLayout.addView(infoLeftLayout)
        headerLayout.addView(tvFlecha)

        // --- CONTENIDO EXPANDIBLE (Detalles rápidos + Botón Gestionar) ---
        val expandableLayout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14.dp(), 0, 14.dp(), 14.dp())
            visibility = View.GONE
        }

        val divider = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1.dp()).apply {
                bottomMargin = 10.dp()
            }
            setBackgroundColor(ContextCompat.getColor(ctx, R.color.card_stroke))
        }
        expandableLayout.addView(divider)

        val cuotaEstimada = if (prestamo.cuotasTotales > 0) prestamo.montoTotal / prestamo.cuotasTotales else 0.0

        expandableLayout.addView(crearFilaDetalle("Capital Prestado:", formatoMoneda.format(prestamo.montoPrestado)))
        expandableLayout.addView(crearFilaDetalle("Saldo Pendiente:", formatoMoneda.format(prestamo.saldoPendiente)))
        expandableLayout.addView(crearFilaDetalle("Valor de Cuota:", "${formatoMoneda.format(cuotaEstimada)} / mes"))
        expandableLayout.addView(crearFilaDetalle("Día de Cobro:", "Día ${prestamo.diaPagoMensual} (Inicio: ${prestamo.fechaInicioTexto})"))

        val btnVerDetalle = MaterialButton(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                40.dp()
            ).apply {
                topMargin = 10.dp()
            }
            text = "Gestionar / Ver Detalle Completo"
            textSize = 12f
            insetTop = 0
            insetBottom = 0
            cornerRadius = 8.dp()
            setBackgroundColor(ContextCompat.getColor(ctx, R.color.primary))
            setTextColor(ContextCompat.getColor(ctx, R.color.on_primary_text))

            setOnClickListener {
                val detalleDialog = DetallePrestamoDialogFragment.newInstance(prestamo)
                detalleDialog.setOnPrestamoActualizadoListener {
                    onPrestamoActualizadoListener?.invoke()
                    dismiss()
                }
                detalleDialog.show(parentFragmentManager, DetallePrestamoDialogFragment.TAG)
            }
        }

        expandableLayout.addView(btnVerDetalle)

        headerLayout.setOnClickListener {
            val estaVisible = expandableLayout.visibility == View.VISIBLE
            expandableLayout.visibility = if (estaVisible) View.GONE else View.VISIBLE
            tvFlecha.text = if (estaVisible) "▼" else "▲"
        }

        rootLinear.addView(headerLayout)
        rootLinear.addView(expandableLayout)
        card.addView(rootLinear)

        return card
    }

    private fun crearFilaDetalle(etiqueta: String, valor: String): View {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (3 * density).toInt(), 0, (3 * density).toInt())
        }

        val tvLabel = TextView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            text = etiqueta
            textSize = 12f
            setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
        }

        val tvVal = TextView(ctx).apply {
            text = valor
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
        }

        row.addView(tvLabel)
        row.addView(tvVal)
        return row
    }

    companion object {
        const val TAG = "PrestamosClienteDialogFragment"

        fun newInstance(grupo: ClientePrestamosGrupo): PrestamosClienteDialogFragment {
            val fragment = PrestamosClienteDialogFragment()
            fragment.grupo = grupo
            return fragment
        }
    }
}