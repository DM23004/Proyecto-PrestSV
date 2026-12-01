package com.ues.prestsv.inicio

import androidx.core.content.ContextCompat
import com.ues.prestsv.R
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ues.prestsv.databinding.ItemPrestamoRecienteBinding
import java.util.Locale

class PrestamosAdapter(
    private var prestamos: List<PrestamoReciente> = emptyList()
) : RecyclerView.Adapter<PrestamosAdapter.ViewHolder>() {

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
        val item = prestamos[position]
        with(holder.binding) {
            tvClienteNombre.text = item.clienteNombre
            tvFecha.text = item.fecha
            tvMonto.text = String.format(Locale.US, "$%,.2f", item.monto)

            if (item.enMora) {
                tvEstadoBadge.text = "En Mora"
                tvEstadoBadge.setTextColor(ContextCompat.getColor(root.context, R.color.ps_danger_text))
                tvEstadoBadge.setBackgroundColor(ContextCompat.getColor(root.context, R.color.ps_danger_bg))
            } else {
                tvEstadoBadge.text = "Al día"
                tvEstadoBadge.setTextColor(ContextCompat.getColor(root.context, R.color.ps_success_text))
                tvEstadoBadge.setBackgroundColor(ContextCompat.getColor(root.context, R.color.ps_success_bg))
            }
        }
    }

    override fun getItemCount(): Int = prestamos.size

    fun submitList(newList: List<PrestamoReciente>) {
        prestamos = newList
        notifyDataSetChanged()
    }
}