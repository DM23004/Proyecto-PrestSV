package com.ues.prestsv.clientes

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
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
    private lateinit var tvPagina3: TextView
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

    // Ciclo de filtros: Todos -> Al día -> En mora -> Inactivo -> Todos
    private val estadosCiclo = listOf("Todos", "Al día", "En mora", "Inactivo")
    private var indiceFiltroActual = 0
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
        parentFragmentManager.setFragmentResultListener(
            CrearClienteDialogFragment.REQUEST_KEY,
            viewLifecycleOwner
        ) { _, bundle ->
            if (bundle.getBoolean(CrearClienteDialogFragment.RESULT_KEY_EXITO, false)) {
                cargarClientes()
                mostrarNotificacionEstilizada("Cliente registrado exitosamente")
            }
        }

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
            .setBackgroundTint(ContextCompat.getColor(requireContext(), R.color.primary))
            .setTextColor(ContextCompat.getColor(requireContext(), R.color.on_primary_text))
            .show()
    }

    private fun inicializarVistas(view: View) {
        recyclerClientes = view.findViewById(R.id.recyclerClientes)
        layoutEmptyState = view.findViewById(R.id.layoutEmptyState)
        etBuscarCliente = view.findViewById(R.id.etBuscarCliente)
        tvMostrando = view.findViewById(R.id.tvMostrando)
        tvPagina1 = view.findViewById(R.id.tvPagina1)
        tvPagina2 = view.findViewById(R.id.tvPagina2)
        tvPagina3 = view.findViewById(R.id.tvPagina3)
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

        // Filtro por ciclo directo al tocar (sin abrir menús)
        btnFiltroEstado.setOnClickListener {
            indiceFiltroActual = (indiceFiltroActual + 1) % estadosCiclo.size
            tvFiltroEstado.text = "${estadosCiclo[indiceFiltroActual]} ⇅"
            aplicarFiltros()
        }
        tvFiltroEstado.text = "Todos ⇅"
    }

    private fun aplicarFiltros() {
        val busqueda = etBuscarCliente.text?.toString()?.trim()?.lowercase().orEmpty()
        val filtroSeleccionado = estadosCiclo[indiceFiltroActual]

        clientesFiltrados = todosLosClientes.filter { cliente ->
            val estadoCliente = cliente.estadoGeneral.trim().lowercase()
            val esInactivo = estadoCliente.contains("inactivo")

            val coincideTexto = busqueda.isEmpty() ||
                    cliente.nombreCompleto.lowercase().contains(busqueda) ||
                    cliente.dui.lowercase().contains(busqueda) ||
                    cliente.telefono.lowercase().contains(busqueda)

            val coincideEstado = when (filtroSeleccionado) {
                "Al día" -> !esInactivo && (estadoCliente.contains("día") || estadoCliente.contains("dia") || estadoCliente == "activo")
                "En mora" -> !esInactivo && estadoCliente.contains("mora")
                "Inactivo" -> esInactivo
                else -> !esInactivo // En "Todos" oculta los inactivos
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

        val botonesPagina = listOf(tvPagina1, tvPagina2, tvPagina3)
        botonesPagina.forEach { boton ->
            boton.setOnClickListener {
                val paginaDestino = boton.text.toString().toIntOrNull() ?: return@setOnClickListener
                val totalPaginas = calcularTotalPaginas()
                if (paginaDestino in 1..totalPaginas && paginaDestino != paginaActual) {
                    paginaActual = paginaDestino
                    mostrarPagina()
                }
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
        val ctx = context ?: return
        val offlineDb = com.ues.prestsv.sync.OfflineSyncDatabase.getInstance(ctx)
        val cuentaLocal = com.ues.prestsv.sync.SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val usuario = auth.currentUser

        if (usuario == null && cuentaLocal == null) {
            mostrarMensaje("No hay una sesión activa.")
            return
        }

        lifecycleScope.launch {
            try {
                if (com.ues.prestsv.sync.SessionAndOfflineAuthManager.hayInternet(ctx) && usuario != null) {
                    val userResponse = connector.getUserByUid.execute(uid = usuario.uid)
                    val userData = userResponse.data?.users?.firstOrNull() ?: return@launch

                    val clientesResponse = connector.getClientesByAdmin.execute(adminId = userData.id)
                    val remotos = clientesResponse.data?.clientes ?: emptyList()

                    // Guardar snapshot para consulta offline
                    offlineDb.guardarSnapshotClientes(
                        remotos.map { c ->
                            com.ues.prestsv.sync.PendingClienteLocal(
                                localId = c.id.toString(),
                                adminId = userData.id.toString(),
                                nombreCompleto = c.nombreCompleto,
                                dui = c.dui,
                                telefono = c.telefono,
                                direccion = c.direccion,
                                estadoGeneral = c.estadoGeneral
                            )
                        }
                    )

                    val listaNube = remotos.map { clienteData ->
                        Cliente(
                            id = clienteData.id.toString(),
                            nombreCompleto = clienteData.nombreCompleto,
                            dui = clienteData.dui,
                            telefono = clienteData.telefono,
                            direccion = clienteData.direccion,
                            estadoGeneral = clienteData.estadoGeneral
                        )
                    }

                    val listaPendientes = offlineDb.obtenerClientesPendientes().map { p ->
                        Cliente(
                            id = p.localId,
                            nombreCompleto = p.nombreCompleto,
                            dui = p.dui,
                            telefono = p.telefono,
                            direccion = p.direccion,
                            estadoGeneral = p.estadoGeneral
                        )
                    }

                    todosLosClientes = (listaPendientes + listaNube).distinctBy { it.dui }
                } else {
                    // MODO OFFLINE
                    val combinados = (offlineDb.obtenerClientesPendientes() + offlineDb.obtenerSnapshotClientes())
                        .distinctBy { it.dui }
                    todosLosClientes = combinados.map { c ->
                        Cliente(
                            id = c.localId,
                            nombreCompleto = c.nombreCompleto,
                            dui = c.dui,
                            telefono = c.telefono,
                            direccion = c.direccion,
                            estadoGeneral = c.estadoGeneral
                        )
                    }
                }

                aplicarFiltros()

            } catch (e: Exception) {
                // Fallback a datos locales si cae la red a mitad de consulta
                val combinados = (offlineDb.obtenerClientesPendientes() + offlineDb.obtenerSnapshotClientes())
                    .distinctBy { it.dui }
                todosLosClientes = combinados.map { c ->
                    Cliente(
                        id = c.localId,
                        nombreCompleto = c.nombreCompleto,
                        dui = c.dui,
                        telefono = c.telefono,
                        direccion = c.direccion,
                        estadoGeneral = c.estadoGeneral
                    )
                }
                aplicarFiltros()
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

        val paginaInicio = when {
            totalPaginas <= 3 -> 1
            paginaActual <= 2 -> 1
            paginaActual >= totalPaginas - 1 -> totalPaginas - 2
            else -> paginaActual - 1
        }

        val botones = listOf(tvPagina1, tvPagina2, tvPagina3)
        botones.forEachIndexed { index, textView ->
            val numeroPagina = paginaInicio + index
            textView.text = numeroPagina.toString()

            val esActiva = (numeroPagina == paginaActual)
            val existePagina = (numeroPagina <= totalPaginas) && clientesFiltrados.isNotEmpty()

            actualizarEstiloBotonPagina(textView, esActiva, existePagina)
        }

        val puedeAnterior = paginaActual > 1
        val puedeSiguiente = paginaActual < totalPaginas

        btnAnterior.isEnabled = puedeAnterior
        btnAnterior.alpha = if (puedeAnterior) 1.0f else 0.45f

        btnSiguiente.isEnabled = puedeSiguiente
        btnSiguiente.alpha = if (puedeSiguiente) 1.0f else 0.45f
    }

    private fun actualizarEstiloBotonPagina(textView: TextView, esActivo: Boolean, habilitado: Boolean) {
        val context = requireContext()
        if (esActivo) {
            textView.setBackgroundResource(R.drawable.bg_page_active)
            textView.setTextColor(ContextCompat.getColor(context, R.color.on_primary_text))
            textView.alpha = 1.0f
            textView.isEnabled = true
        } else {
            textView.setBackgroundResource(R.drawable.bg_page_inactive)
            textView.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textView.alpha = if (habilitado) 1.0f else 0.45f
            textView.isEnabled = habilitado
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