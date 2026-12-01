package com.ues.prestsv.pagos

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.ues.prestsv.R
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

class PrestamoGroupAdapter(
    private val context: Context,
    private val clienteNombre: String,
    private val clienteDui: String,
    private val grupos: List<PrestamoHistorialGroup>,
    private val onExportExcel: (PrestamoHistorialGroup) -> Unit,
    private val onExportPdf: (PrestamoHistorialGroup) -> Unit
) : RecyclerView.Adapter<PrestamoGroupAdapter.ViewHolder>() {

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)
    private val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("es", "ES"))

    // Mantiene el registro de los elementos expandidos (el primer préstamo expandido por defecto)
    private val expandedPositions = mutableSetOf<Int>().apply { add(0) }

    inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val headerPrestamo: LinearLayout = v.findViewById(R.id.headerPrestamo)
        val tvTitulo: TextView = v.findViewById(R.id.tvCardTituloPrestamo)
        val tvSubtitulo: TextView = v.findViewById(R.id.tvCardSubtituloPrestamo)
        val tvBadge: TextView = v.findViewById(R.id.tvCardEstadoBadge)
        val tvExpandIndicator: TextView = v.findViewById(R.id.tvExpandIndicator)
        val layoutExpandableContent: LinearLayout = v.findViewById(R.id.layoutExpandableContent)
        val containerCuotas: LinearLayout = v.findViewById(R.id.containerCuotas)
        val btnExcel: MaterialButton = v.findViewById(R.id.btnExportarPrestamoExcel)
        val btnPdf: MaterialButton = v.findViewById(R.id.btnExportarPrestamoPdf)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_prestamo_historial_card, parent, false)
        return ViewHolder(v)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val grupo = grupos[position]
        val isExpanded = expandedPositions.contains(position)

        holder.tvTitulo.text = grupo.tituloPrestamo
        holder.tvSubtitulo.text = "Monto: ${formatoMoneda.format(grupo.montoTotal)} • ${grupo.pagos.size} cuota(s)"

        val estadoNormalizado = when (grupo.estado.trim().uppercase(Locale.ROOT)) {
            "EN_MORA", "EN MORA" -> "En mora"
            "FINALIZADO" -> "Finalizado"
            "AL_DIA", "AL DIA", "AL DÍA" -> "Al día"
            else -> grupo.estado
        }

        holder.tvBadge.text = estadoNormalizado
        when (estadoNormalizado.lowercase(Locale.ROOT)) {
            "en mora" -> {
                holder.tvBadge.setBackgroundResource(R.drawable.bg_status_en_mora)
                holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.error_text))
            }
            "finalizado" -> {
                holder.tvBadge.setBackgroundResource(R.drawable.bg_status_inactivo)
                holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.badge_role_text))
            }
            else -> {
                holder.tvBadge.setBackgroundResource(R.drawable.bg_status_al_dia)
                holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.success_text))
            }
        }

        // Control visual del estado expandido/colapsado
        holder.layoutExpandableContent.visibility = if (isExpanded) View.VISIBLE else View.GONE
        holder.tvExpandIndicator.text = if (isExpanded) "▲" else "▼"

        // Evento de clic en el encabezado para alternar apertura y cierre
        holder.headerPrestamo.setOnClickListener {
            val adapterPos = holder.bindingAdapterPosition
            if (adapterPos != RecyclerView.NO_POSITION) {
                if (expandedPositions.contains(adapterPos)) {
                    expandedPositions.remove(adapterPos)
                } else {
                    expandedPositions.add(adapterPos)
                }
                notifyItemChanged(adapterPos)
            }
        }

        // Renderizar únicamente si está abierto para optimizar rendimiento
        if (isExpanded) {
            holder.containerCuotas.removeAllViews()
            val inflater = LayoutInflater.from(context)

            for (pago in grupo.pagos) {
                val itemView = inflater.inflate(R.layout.item_pago_historial, holder.containerCuotas, false)
                val tvNombre = itemView.findViewById<TextView>(R.id.tvPagoClienteNombre)
                val tvFechaTipo = itemView.findViewById<TextView>(R.id.tvPagoFechaYTipo)
                val tvMonto = itemView.findViewById<TextView>(R.id.tvPagoMonto)

                tvNombre.text = pago.clienteNombre
                tvFechaTipo.text = "${pago.tipoPago}\n${sdf.format(pago.fecha)}"
                tvMonto.text = "+ ${formatoMoneda.format(pago.montoPagado)}"

                holder.containerCuotas.addView(itemView)
            }
        }

        holder.btnExcel.setOnClickListener { onExportExcel(grupo) }
        holder.btnPdf.setOnClickListener { onExportPdf(grupo) }
    }

    override fun getItemCount(): Int = grupos.size
}