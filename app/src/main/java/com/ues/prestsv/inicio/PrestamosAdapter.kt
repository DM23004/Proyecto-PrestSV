package com.ues.prestsv.inicio

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.ues.prestsv.R
import com.ues.prestsv.databinding.ItemPrestamoRecienteBinding
import com.ues.prestsv.prestamos.ClientePrestamosGrupo
import java.text.NumberFormat
import java.util.Locale

class PrestamosAdapter(
    private var grupos: List<ClientePrestamosGrupo> = emptyList(),
    private val onGrupoClick: (ClientePrestamosGrupo) -> Unit = {}
) : RecyclerView.Adapter<PrestamosAdapter.ViewHolder>() {

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)

    class ViewHolder(val binding: ItemPrestamoRecienteBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemPrestamoRecienteBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val grupo = grupos[position]
        val context = holder.itemView.context

        with(holder.binding) {
            tvClienteNombre.text = grupo.clienteNombre
            tvFecha.text = if (grupo.prestamos.size == 1) {
                "1 préstamo • Cuota ${grupo.cuotasPagadasTotales} de ${grupo.cuotasTotalesAcumuladas}"
            } else {
                "${grupo.prestamos.size} préstamos • Cuotas ${grupo.cuotasPagadasTotales} de ${grupo.cuotasTotalesAcumuladas}"
            }
            tvMonto.text = formatoMoneda.format(grupo.montoTotalAcumulado)

            // Cálculo del porcentaje de progreso global del cliente
            val progreso = if (grupo.cuotasTotalesAcumuladas > 0) {
                ((grupo.cuotasPagadasTotales.toFloat() / grupo.cuotasTotalesAcumuladas) * 100).toInt()
            } else 0

            // Si tu ItemPrestamoRecienteBinding tiene la barra de progreso, la actualizamos:
            // pbProgresoPrestamo.progress = progreso

            tvEstadoBadge.text = grupo.estadoPrincipal
            when (grupo.estadoPrincipal.lowercase(Locale.ROOT)) {
                "en mora" -> {
                    tvEstadoBadge.setBackgroundResource(R.drawable.bg_status_en_mora)
                    tvEstadoBadge.setTextColor(ContextCompat.getColor(context, R.color.error_text))
                }
                "finalizado" -> {
                    tvEstadoBadge.setBackgroundResource(R.drawable.bg_status_inactivo)
                    tvEstadoBadge.setTextColor(ContextCompat.getColor(context, R.color.badge_role_text))
                }
                else -> {
                    tvEstadoBadge.setBackgroundResource(R.drawable.bg_status_al_dia)
                    tvEstadoBadge.setTextColor(ContextCompat.getColor(context, R.color.success_text))
                }
            }

            root.setOnClickListener {
                onGrupoClick(grupo)
            }
        }
    }

    override fun getItemCount(): Int = grupos.size

    fun actualizarLista(nuevaLista: List<ClientePrestamosGrupo>) {
        grupos = nuevaLista
        notifyDataSetChanged()
    }

    // Método de compatibilidad por si en InicioFragment llamas a submitList
    fun submitList(nuevaLista: List<ClientePrestamosGrupo>) {
        actualizarLista(nuevaLista)
    }
}