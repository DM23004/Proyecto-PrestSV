package com.ues.prestsv.clientes

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.R
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.execute
import com.ues.prestsv.dataconnect.instance
import kotlinx.coroutines.launch

class ClientesFragment : Fragment() {

    private lateinit var recyclerClientes: RecyclerView
    private lateinit var layoutEmptyState: View
    private lateinit var etBuscarCliente: EditText

    private lateinit var tvMostrando: TextView
    private lateinit var tvPagina1: TextView
    private lateinit var tvPagina2: TextView
    private lateinit var btnAnterior: TextView
    private lateinit var btnSiguiente: TextView
    private lateinit var fabAgregar: FloatingActionButton

    private lateinit var btnFiltroEstado: View
    private lateinit var tvFiltroEstado: TextView

    private lateinit var adapter: ClienteAdapter

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private lateinit var connector: PrestsvConnector

    private var todosLosClientes = emptyList<Cliente>()
    private var clientesFiltrados = emptyList<Cliente>()

    private var estadoFiltroSeleccionado = "Todos"
    private var paginaActual = 1

    companion object {
        private const val CLIENTES_POR_PAGINA = 10
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_clientes, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        connector = PrestsvConnector.instance

        inicializarVistas(view)
        configurarRecycler()
        configurarBusquedaYFiltros()
        configurarPaginacion()
        configurarBotones()
        escucharResultadosDialogos()
        cargarClientes()
    }

    private fun escucharResultadosDialogos() {
        // Escuchar cuando se crea un cliente
        parentFragmentManager.setFragmentResultListener(
            CrearClienteDialogFragment.REQUEST_KEY,
            viewLifecycleOwner
        ) { _, bundle ->
            if (bundle.getBoolean(CrearClienteDialogFragment.RESULT_KEY_EXITO, false)) {
                cargarClientes()
                mostrarNotificacionEstilizada("Cliente registrado exitosamente")
            }
        }

        // Escuchar cuando se edita o inactiva un cliente
        parentFragmentManager.setFragmentResultListener(
            EditarClienteDialogFragment.REQUEST_KEY,
            viewLifecycleOwner
        ) { _, bundle ->
            if (bundle.getBoolean(EditarClienteDialogFragment.RESULT_KEY_ACTUALIZADO, false)) {
                cargarClientes()
                val mensaje = bundle.getString("MENSAJE_CONFIRMACION", "Cliente actualizado exitosamente")
                mostrarNotificacionEstilizada(mensaje)
            }
        }
    }

    private fun mostrarNotificacionEstilizada(mensaje: String) {
        val vistaRaiz = view ?: return

        Snackbar.make(vistaRaiz, mensaje, Snackbar.LENGTH_LONG)
            .setAnchorView(fabAgregar)
            .setBackgroundTint(ContextCompat.getColor(requireContext(), R.color.black))
            .setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
            .show()
    }

    private fun inicializarVistas(view: View) {
        recyclerClientes = view.findViewById(R.id.recyclerClientes)
        layoutEmptyState = view.findViewById(R.id.layoutEmptyState)
        etBuscarCliente = view.findViewById(R.id.etBuscarCliente)
        tvMostrando = view.findViewById(R.id.tvMostrando)
        tvPagina1 = view.findViewById(R.id.tvPagina1)
        tvPagina2 = view.findViewById(R.id.tvPagina2)
        btnAnterior = view.findViewById(R.id.btnAnterior)
        btnSiguiente = view.findViewById(R.id.btnSiguiente)
        fabAgregar = view.findViewById(R.id.fabAgregar)

        btnFiltroEstado = view.findViewById(R.id.btnFiltroEstado)
        tvFiltroEstado = view.findViewById(R.id.tvFiltroEstado)
    }

    private fun configurarRecycler() {
        adapter = ClienteAdapter(emptyList()) { cliente ->
            mostrarDetalleClienteDialog(cliente)
        }

        recyclerClientes.layoutManager = LinearLayoutManager(requireContext())
        recyclerClientes.adapter = adapter
    }

    private fun configurarBusquedaYFiltros() {
        etBuscarCliente.doAfterTextChanged {
            aplicarFiltros()
        }

        btnFiltroEstado.setOnClickListener { view ->
            mostrarMenuFiltroEstado(view)
        }
    }

    private fun mostrarMenuFiltroEstado(view: View) {
        val popup = PopupMenu(requireContext(), view)
        popup.menu.add("Todos")
        popup.menu.add("Al día")
        popup.menu.add("En mora")
        popup.menu.add("Inactivo")

        popup.setOnMenuItemClickListener { item ->
            estadoFiltroSeleccionado = item.title.toString()
            tvFiltroEstado.text = estadoFiltroSeleccionado
            aplicarFiltros()
            true
        }
        popup.show()
    }

    private fun aplicarFiltros() {
        val busqueda = etBuscarCliente.text?.toString()?.trim()?.lowercase().orEmpty()

        clientesFiltrados = todosLosClientes.filter { cliente ->
            val estadoCliente = cliente.estadoGeneral.lowercase()

            val coincideTexto = busqueda.isEmpty() ||
                    cliente.nombreCompleto.lowercase().contains(busqueda) ||
                    cliente.dui.lowercase().contains(busqueda) ||
                    cliente.telefono.lowercase().contains(busqueda)

            val coincideEstado = when (estadoFiltroSeleccionado) {
                "Al día" -> estadoCliente.contains("día") || estadoCliente.contains("dia")
                "En mora" -> estadoCliente.contains("mora")
                "Inactivo" -> estadoCliente.contains("inactivo")
                else -> !estadoCliente.contains("inactivo")
            }

            coincideTexto && coincideEstado
        }

        paginaActual = 1
        mostrarPagina()
    }

    private fun configurarPaginacion() {
        btnAnterior.setOnClickListener {
            if (paginaActual > 1) {
                paginaActual--
                mostrarPagina()
            }
        }

        btnSiguiente.setOnClickListener {
            val totalPaginas = calcularTotalPaginas()
            if (paginaActual < totalPaginas) {
                paginaActual++
                mostrarPagina()
            }
        }

        tvPagina1.setOnClickListener {
            if (paginaActual != 1) {
                paginaActual = 1
                mostrarPagina()
            }
        }

        tvPagina2.setOnClickListener {
            val totalPaginas = calcularTotalPaginas()
            if (totalPaginas >= 2 && paginaActual != 2) {
                paginaActual = 2
                mostrarPagina()
            }
        }
    }

    private fun configurarBotones() {
        fabAgregar.setOnClickListener {
            val dialog = CrearClienteDialogFragment.newInstance()
            dialog.show(parentFragmentManager, "CrearClienteDialog")
        }
    }

    private fun cargarClientes() {
        val usuario = auth.currentUser

        if (usuario == null) {
            mostrarMensaje("No hay una sesión activa.")
            return
        }

        lifecycleScope.launch {
            try {
                val userResponse = connector.getUserByUid.execute(uid = usuario.uid)
                val userData = userResponse.data?.users?.firstOrNull()

                if (userData == null) {
                    mostrarMensaje("No se encontró tu usuario en el sistema.")
                    return@launch
                }

                val clientesResponse = connector.getClientesByAdmin.execute(adminId = userData.id)

                todosLosClientes = clientesResponse.data?.clientes?.map { clienteData ->
                    Cliente(
                        id = clienteData.id.toString(),
                        nombreCompleto = clienteData.nombreCompleto,
                        dui = clienteData.dui,
                        telefono = clienteData.telefono,
                        direccion = clienteData.direccion,
                        estadoGeneral = clienteData.estadoGeneral
                    )
                } ?: emptyList()

                aplicarFiltros()

            } catch (e: Exception) {
                e.printStackTrace()
                mostrarMensaje("No fue posible cargar los clientes.")
            }
        }
    }

    private fun mostrarPagina() {
        val inicio = (paginaActual - 1) * CLIENTES_POR_PAGINA
        val fin = minOf(inicio + CLIENTES_POR_PAGINA, clientesFiltrados.size)

        val clientesPagina = if (inicio < clientesFiltrados.size) {
            clientesFiltrados.subList(inicio, fin)
        } else {
            emptyList()
        }

        adapter.actualizarLista(clientesPagina)

        if (clientesFiltrados.isEmpty()) {
            recyclerClientes.visibility = View.GONE
            layoutEmptyState.visibility = View.VISIBLE
        } else {
            recyclerClientes.visibility = View.VISIBLE
            layoutEmptyState.visibility = View.GONE
        }

        val totalPaginas = calcularTotalPaginas()

        tvMostrando.text = if (clientesFiltrados.isEmpty()) {
            "Mostrando 0 - 0 de 0"
        } else {
            "Mostrando ${inicio + 1} - $fin de ${clientesFiltrados.size}"
        }

        btnAnterior.alpha = if (paginaActual > 1) 1f else 0.4f
        btnSiguiente.alpha = if (paginaActual < totalPaginas) 1f else 0.4f

        tvPagina2.visibility = if (totalPaginas >= 2) View.VISIBLE else View.GONE

        actualizarEstiloBotonPagina(tvPagina1, paginaActual == 1)
        actualizarEstiloBotonPagina(tvPagina2, paginaActual == 2)
    }

    private fun actualizarEstiloBotonPagina(textView: TextView, esActivo: Boolean) {
        val context = requireContext()
        if (esActivo) {
            textView.setBackgroundResource(R.drawable.bg_page_active)
            textView.setTextColor(ContextCompat.getColor(context, R.color.ps_on_primary))
        } else {
            textView.setBackgroundResource(R.drawable.bg_page_inactive)
            textView.setTextColor(ContextCompat.getColor(context, R.color.ps_text_primary))
        }
    }

    private fun calcularTotalPaginas(): Int {
        return if (clientesFiltrados.isEmpty()) {
            1
        } else {
            (clientesFiltrados.size + CLIENTES_POR_PAGINA - 1) / CLIENTES_POR_PAGINA
        }
    }

    private fun mostrarDetalleClienteDialog(cliente: Cliente) {
        val dialog = EditarClienteDialogFragment.newInstance(cliente)
        dialog.show(parentFragmentManager, "EditarClienteDialog")
    }

    private fun mostrarMensaje(mensaje: String) {
        if (!isAdded) return
        Toast.makeText(requireContext(), mensaje, Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        cargarClientes()
    }
}