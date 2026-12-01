package com.ues.prestsv.prestamos

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.ues.prestsv.R
import kotlinx.coroutines.launch

class PrestamosFragment : Fragment() {

    private val viewModel: PrestamosViewModel by viewModels()
    private lateinit var adapter: PrestamosAdapter

    private lateinit var etBuscar: EditText
    private lateinit var recycler: RecyclerView
    private lateinit var layoutEmpty: LinearLayout
    private lateinit var btnFiltroEstado: LinearLayout
    private lateinit var tvFiltroEstado: TextView
    private lateinit var btnAnterior: TextView
    private lateinit var btnSiguiente: TextView
    private lateinit var tvPagina1: TextView
    private lateinit var tvPagina2: TextView
    private lateinit var tvPagina3: TextView
    private lateinit var tvMostrando: TextView
    private lateinit var fabAgregar: FloatingActionButton

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_prestamos, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initViews(view)
        setupRecycler()
        setupListeners()
        observeState()
    }

    override fun onResume() {
        super.onResume()
        viewModel.cargarPrestamos(silencioso = true)
    }

    private fun initViews(v: View) {
        etBuscar = v.findViewById(R.id.etBuscarPrestamo)
        recycler = v.findViewById(R.id.recyclerPrestamos)
        layoutEmpty = v.findViewById(R.id.layoutEmptyStatePrestamos)
        btnFiltroEstado = v.findViewById(R.id.btnFiltroEstadoPrestamo)
        tvFiltroEstado = v.findViewById(R.id.tvFiltroEstadoPrestamo)
        btnAnterior = v.findViewById(R.id.btnAnteriorPrestamo)
        btnSiguiente = v.findViewById(R.id.btnSiguientePrestamo)
        tvPagina1 = v.findViewById(R.id.tvPagina1Prestamo)
        tvPagina2 = v.findViewById(R.id.tvPagina2Prestamo)
        tvPagina3 = v.findViewById(R.id.tvPagina3Prestamo)
        tvMostrando = v.findViewById(R.id.tvMostrandoPrestamo)
        fabAgregar = v.findViewById(R.id.fabAgregarPrestamo)
    }

    private fun setupRecycler() {
        adapter = PrestamosAdapter(emptyList()) { grupoCliente ->
            val dialog = PrestamosClienteDialogFragment.newInstance(grupoCliente)
            dialog.setOnPrestamoActualizadoListener {
                viewModel.cargarPrestamos(silencioso = true)
            }
            dialog.show(parentFragmentManager, PrestamosClienteDialogFragment.TAG)
        }
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter
    }

    private fun setupListeners() {
        etBuscar.doAfterTextChanged { text ->
            viewModel.buscar(text?.toString().orEmpty())
        }

        btnFiltroEstado.setOnClickListener { cambiarFiltroEstado() }

        btnAnterior.setOnClickListener {
            val currentState = viewModel.uiState.value
            if (currentState.paginaActual > 1) {
                viewModel.irAPagina(currentState.paginaActual - 1)
            }
        }

        btnSiguiente.setOnClickListener {
            val currentState = viewModel.uiState.value
            if (currentState.paginaActual < currentState.totalPaginas) {
                viewModel.irAPagina(currentState.paginaActual + 1)
            }
        }

        val botonesPagina = listOf(tvPagina1, tvPagina2, tvPagina3)
        botonesPagina.forEach { boton ->
            boton.setOnClickListener {
                val paginaDestino = boton.text.toString().toIntOrNull() ?: return@setOnClickListener
                val totalPaginas = viewModel.uiState.value.totalPaginas
                if (paginaDestino in 1..totalPaginas) {
                    viewModel.irAPagina(paginaDestino)
                }
            }
        }

        fabAgregar.setOnClickListener {
            val dialog = CrearPrestamoDialogFragment.newInstance()
            dialog.setOnPrestamoCreadoListener {
                viewModel.cargarPrestamos(silencioso = true)
            }
            dialog.show(childFragmentManager, CrearPrestamoDialogFragment.TAG)
        }
    }

    private fun cambiarFiltroEstado() {
        val estados = listOf(
            getString(R.string.filtro_todos),
            getString(R.string.filtro_al_dia),
            getString(R.string.filtro_en_mora),
            getString(R.string.filtro_finalizado)
        )
        val actual = viewModel.uiState.value.filtroEstado
        val indiceActual = estados.indexOfFirst { it.equals(actual, ignoreCase = true) }.coerceAtLeast(0)
        val siguiente = estados[(indiceActual + 1) % estados.size]

        tvFiltroEstado.text = siguiente
        viewModel.setFiltroEstado(siguiente)
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    if (!isAdded || context == null) return@collect
                    tvFiltroEstado.text = state.filtroEstado
                    adapter.actualizarLista(state.gruposFiltrados)

                    if (state.gruposFiltrados.isEmpty() && !state.isLoading) {
                        layoutEmpty.visibility = View.VISIBLE
                        recycler.visibility = View.GONE
                    } else {
                        layoutEmpty.visibility = View.GONE
                        recycler.visibility = View.VISIBLE
                    }

                    actualizarPaginacion(state)
                }
            }
        }
    }

    private fun actualizarPaginacion(state: PrestamosUiState) {
        if (!isAdded || context == null) return
        val total = state.gruposClientesTotal
        val inicio = if (total == 0) 0 else ((state.paginaActual - 1) * state.elementosPorPagina) + 1
        val fin = (state.paginaActual * state.elementosPorPagina).coerceAtMost(total)
        tvMostrando.text = getString(R.string.mostrando_paginacion, inicio, fin, total)

        val totalPaginas = state.totalPaginas.coerceAtLeast(1)
        val paginaActual = state.paginaActual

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
            val existePagina = (numeroPagina <= totalPaginas) && total > 0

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
        val ctx = context ?: return
        if (esActivo) {
            textView.setBackgroundResource(R.drawable.bg_page_active)
            textView.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary_text))
            textView.alpha = 1.0f
            textView.isEnabled = true
        } else {
            textView.setBackgroundResource(R.drawable.bg_page_inactive)
            textView.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            textView.alpha = if (habilitado) 1.0f else 0.45f
            textView.isEnabled = habilitado
        }
    }
}