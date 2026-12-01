package com.ues.prestsv.pagos

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ues.prestsv.R
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

class PagosHistorialAdapter(
    private var lista: List<PagoHistorialItem> = emptyList()
) : RecyclerView.Adapter<PagosHistorialAdapter.ViewHolder>() {

    private val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("es", "ES"))
    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)

    inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val tvNombre: TextView = v.findViewById(R.id.tvPagoClienteNombre)
        val tvFechaYTipo: TextView = v.findViewById(R.id.tvPagoFechaYTipo)
        val tvMonto: TextView = v.findViewById(R.id.tvPagoMonto)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pago_historial, parent, false)
        return ViewHolder(v)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = lista[position]
        holder.tvNombre.text = item.clienteNombre
        holder.tvFechaYTipo.text = "${item.tipoPago}\n${sdf.format(item.fecha)}"
        holder.tvMonto.text = "+ ${formatoMoneda.format(item.montoPagado)}"
    }

    override fun getItemCount(): Int = lista.size

    fun actualizar(nuevaLista: List<PagoHistorialItem>) {
        lista = nuevaLista
        notifyDataSetChanged()
    }
}