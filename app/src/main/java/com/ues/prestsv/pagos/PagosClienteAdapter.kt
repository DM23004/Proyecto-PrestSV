package com.ues.prestsv.pagos

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ues.prestsv.R
import java.text.NumberFormat
import java.util.Locale

class PagosClienteAdapter(
    private var lista: List<ClientePagoSummary> = emptyList(),
    private val onItemClick: (ClientePagoSummary) -> Unit
) : RecyclerView.Adapter<PagosClienteAdapter.ViewHolder>() {

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)

    inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val tvNombre: TextView = v.findViewById(R.id.tvSummaryClienteNombre)
        val tvSubtitulo: TextView = v.findViewById(R.id.tvSummaryClienteSubtitulo)
        val tvTotal: TextView = v.findViewById(R.id.tvSummaryTotalPagado)

        init {
            v.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onItemClick(lista[pos])
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pago_cliente_resumen, parent, false)
        return ViewHolder(v)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = lista[position]
        holder.tvNombre.text = item.clienteNombre
        holder.tvSubtitulo.text = "DUI: ${item.clienteDui} • ${item.cantidadPagosTotal} pago(s) registrado(s)"
        holder.tvTotal.text = formatoMoneda.format(item.totalPagadoAcumulado)
    }

    override fun getItemCount(): Int = lista.size

    fun actualizar(nuevaLista: List<ClientePagoSummary>) {
        lista = nuevaLista
        notifyDataSetChanged()
    }
}