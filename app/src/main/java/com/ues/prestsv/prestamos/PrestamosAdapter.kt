package com.ues.prestsv.prestamos

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.ues.prestsv.R
import java.text.NumberFormat
import java.util.Locale

class PrestamosAdapter(
    private var lista: List<PrestamoItem>,
    private val onItemClick: (PrestamoItem) -> Unit
) : RecyclerView.Adapter<PrestamosAdapter.PrestamoViewHolder>() {

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)

    inner class PrestamoViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvNombre: TextView = view.findViewById(R.id.tvItemClienteNombre)
        val tvMonto: TextView = view.findViewById(R.id.tvItemMonto)
        val tvCuotas: TextView = view.findViewById(R.id.tvItemCuotasInfo)
        val tvBadge: TextView = view.findViewById(R.id.tvItemEstadoBadge)
        val pbProgreso: ProgressBar = view.findViewById(R.id.pbProgresoPrestamo)

        fun bind(prestamo: PrestamoItem) {
            tvNombre.text = prestamo.clienteNombre
            tvMonto.text = formatoMoneda.format(prestamo.montoTotal)
            tvCuotas.text = itemView.context.getString(
                R.string.cuota_info,
                prestamo.cuotasPagadas,
                prestamo.cuotasTotales
            )

            val progreso = if (prestamo.cuotasTotales > 0) {
                ((prestamo.cuotasPagadas.toFloat() / prestamo.cuotasTotales) * 100).toInt()
            } else 0
            pbProgreso.progress = progreso

            tvBadge.text = prestamo.estado
            when (prestamo.estado.lowercase(Locale.ROOT)) {
                "en mora" -> {
                    tvBadge.setBackgroundResource(R.drawable.bg_status_en_mora)
                    tvBadge.setTextColor(ContextCompat.getColor(itemView.context, android.R.color.holo_red_dark))
                }
                "finalizado" -> {
                    tvBadge.setBackgroundResource(R.drawable.bg_status_inactivo)
                    tvBadge.setTextColor(ContextCompat.getColor(itemView.context, android.R.color.darker_gray))
                }
                else -> {
                    tvBadge.setBackgroundResource(R.drawable.bg_status_al_dia)
                    tvBadge.setTextColor(ContextCompat.getColor(itemView.context, android.R.color.holo_green_dark))
                }
            }

            itemView.setOnClickListener { onItemClick(prestamo) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PrestamoViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_prestamo, parent, false)
        return PrestamoViewHolder(view)
    }

    override fun onBindViewHolder(holder: PrestamoViewHolder, position: Int) {
        holder.bind(lista[position])
    }

    override fun getItemCount(): Int = lista.size

    fun actualizarLista(nuevaLista: List<PrestamoItem>) {
        lista = nuevaLista
        notifyDataSetChanged()
    }
}