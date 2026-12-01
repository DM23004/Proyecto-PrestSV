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
    private var lista: List<ClientePrestamosGrupo>,
    private val onItemClick: (ClientePrestamosGrupo) -> Unit
) : RecyclerView.Adapter<PrestamosAdapter.PrestamoViewHolder>() {

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)

    inner class PrestamoViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvNombre: TextView = view.findViewById(R.id.tvItemClienteNombre)
        val tvDui: TextView = view.findViewById(R.id.tvItemDui)
        val tvMonto: TextView = view.findViewById(R.id.tvItemMonto)
        val tvCuotas: TextView = view.findViewById(R.id.tvItemCuotasInfo)
        val tvBadge: TextView = view.findViewById(R.id.tvItemEstadoBadge)
        val pbProgreso: ProgressBar = view.findViewById(R.id.pbProgresoPrestamo)

        fun bind(grupo: ClientePrestamosGrupo) {
            val ctx = itemView.context
            tvNombre.text = grupo.clienteNombre
            tvDui.text = "DUI: ${grupo.clienteDui}"
            tvMonto.text = formatoMoneda.format(grupo.montoTotalAcumulado)

            // Si tiene más de 1 préstamo lo indica claramente
            val cantidad = grupo.prestamos.size
            tvCuotas.text = if (cantidad == 1) {
                "1 préstamo • Cuota ${grupo.cuotasPagadasTotales} de ${grupo.cuotasTotalesAcumuladas}"
            } else {
                "$cantidad préstamos • Cuotas ${grupo.cuotasPagadasTotales} de ${grupo.cuotasTotalesAcumuladas}"
            }

            val progreso = if (grupo.cuotasTotalesAcumuladas > 0) {
                ((grupo.cuotasPagadasTotales.toFloat() / grupo.cuotasTotalesAcumuladas) * 100).toInt()
            } else 0
            pbProgreso.progress = progreso

            tvBadge.text = grupo.estadoPrincipal
            when (grupo.estadoPrincipal.lowercase(Locale.ROOT)) {
                "en mora" -> {
                    tvBadge.setBackgroundResource(R.drawable.bg_status_en_mora)
                    tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
                }
                "finalizado" -> {
                    tvBadge.setBackgroundResource(R.drawable.bg_status_inactivo)
                    tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.badge_role_text))
                }
                else -> {
                    tvBadge.setBackgroundResource(R.drawable.bg_status_al_dia)
                    tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.success_text))
                }
            }

            itemView.setOnClickListener { onItemClick(grupo) }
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

    fun actualizarLista(nuevaLista: List<ClientePrestamosGrupo>) {
        lista = nuevaLista
        notifyDataSetChanged()
    }
}