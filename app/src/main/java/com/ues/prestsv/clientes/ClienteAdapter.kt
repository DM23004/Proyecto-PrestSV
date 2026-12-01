package com.ues.prestsv.clientes

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ues.prestsv.R

class ClienteAdapter(
    private var clientes: List<Cliente>,
    private val onClienteClick: ((Cliente) -> Unit)? = null
) : RecyclerView.Adapter<ClienteAdapter.ClienteViewHolder>() {

    class ClienteViewHolder(view: View) : RecyclerView.ViewHolder(view) {

        val iniciales: TextView =
            view.findViewById(R.id.tvIniciales)

        val nombre: TextView =
            view.findViewById(R.id.tvNombreCliente)

        val dui: TextView =
            view.findViewById(R.id.tvDuiCliente)

        val estado: TextView =
            view.findViewById(R.id.tvEstadoCliente)
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): ClienteViewHolder {

        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_cliente, parent, false)

        return ClienteViewHolder(view)
    }

    override fun onBindViewHolder(
        holder: ClienteViewHolder,
        position: Int
    ) {

        val cliente = clientes[position]

        holder.nombre.text = cliente.nombreCompleto
        holder.dui.text = "DUI ${cliente.dui}"

        holder.iniciales.text = obtenerIniciales(cliente.nombreCompleto)

        when (cliente.estadoGeneral.lowercase()) {

            "al día",
            "al dia",
            "activo" -> {

                holder.estado.text = "Al día"
                holder.estado.setTextColor(
                    holder.itemView.context.getColor(
                        android.R.color.holo_green_dark
                    )
                )
                holder.estado.setBackgroundResource(
                    R.drawable.bg_status_success
                )
            }

            "en mora",
            "mora" -> {

                holder.estado.text = "En Mora"
                holder.estado.setTextColor(
                    holder.itemView.context.getColor(
                        android.R.color.holo_red_dark
                    )
                )
                holder.estado.setBackgroundResource(
                    R.drawable.bg_status_warning
                )
            }

            else -> {

                holder.estado.text = "Inactivo"
                holder.estado.setTextColor(
                    holder.itemView.context.getColor(
                        android.R.color.holo_blue_dark
                    )
                )
                holder.estado.setBackgroundResource(
                    R.drawable.bg_status_inactive
                )
            }
        }

        holder.itemView.setOnClickListener {
            onClienteClick?.invoke(cliente)
        }
    }

    override fun getItemCount(): Int {
        return clientes.size
    }

    fun actualizarLista(nuevaLista: List<Cliente>) {
        clientes = nuevaLista
        notifyDataSetChanged()
    }

    private fun obtenerIniciales(nombre: String): String {

        val palabras = nombre
            .trim()
            .split(" ")
            .filter { it.isNotBlank() }

        return when {
            palabras.size >= 2 ->
                "${palabras[0].first()}${palabras[1].first()}".uppercase()

            palabras.size == 1 ->
                palabras[0].take(2).uppercase()

            else -> "CL"
        }
    }
}