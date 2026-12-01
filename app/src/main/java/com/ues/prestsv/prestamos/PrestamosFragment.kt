package com.ues.prestsv.prestamos

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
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
        viewModel.cargarPrestamos()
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
        tvMostrando = v.findViewById(R.id.tvMostrandoPrestamo)
        fabAgregar = v.findViewById(R.id.fabAgregarPrestamo)
    }

    private fun setupRecycler() {
        adapter = PrestamosAdapter(emptyList()) { prestamo ->
            val dialog = DetallePrestamoDialogFragment.newInstance(prestamo)
            dialog.setOnPrestamoActualizadoListener {
                viewModel.cargarPrestamos()
            }
            dialog.show(parentFragmentManager, DetallePrestamoDialogFragment.TAG)
        }
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter
    }

    private fun setupListeners() {
        etBuscar.doAfterTextChanged { text ->
            viewModel.buscar(text?.toString().orEmpty())
        }

        btnFiltroEstado.setOnClickListener { mostrarMenuFiltro(it) }

        btnAnterior.setOnClickListener {
            viewModel.irAPagina(viewModel.uiState.value.paginaActual - 1)
        }

        btnSiguiente.setOnClickListener {
            viewModel.irAPagina(viewModel.uiState.value.paginaActual + 1)
        }

        tvPagina1.setOnClickListener { viewModel.irAPagina(1) }
        tvPagina2.setOnClickListener { viewModel.irAPagina(2) }

        fabAgregar.setOnClickListener {
            val dialog = CrearPrestamoDialogFragment.newInstance()
            dialog.setOnPrestamoCreadoListener {
                viewModel.cargarPrestamos()
            }
            dialog.show(childFragmentManager, CrearPrestamoDialogFragment.TAG)
        }
    }

    private fun mostrarMenuFiltro(view: View) {
        val popup = PopupMenu(requireContext(), view)
        val opciones = listOf(
            getString(R.string.filtro_todos),
            getString(R.string.filtro_al_dia),
            getString(R.string.filtro_en_mora),
            getString(R.string.filtro_finalizado)
        )
        opciones.forEachIndexed { index, opcion ->
            popup.menu.add(0, index, index, opcion)
        }

        popup.setOnMenuItemClickListener { menuItem ->
            val seleccionado = opciones[menuItem.itemId]
            tvFiltroEstado.text = seleccionado
            viewModel.setFiltroEstado(seleccionado)
            true
        }
        popup.show()
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    adapter.actualizarLista(state.prestamosFiltrados)

                    if (state.prestamosFiltrados.isEmpty() && !state.isLoading) {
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
        val total = state.prestamos.size
        val inicio = if (total == 0) 0 else ((state.paginaActual - 1) * state.elementosPorPagina) + 1
        val fin = (state.paginaActual * state.elementosPorPagina).coerceAtMost(total)
        tvMostrando.text = getString(R.string.mostrando_paginacion, inicio, fin, total)

        tvPagina1.text = "1"
        tvPagina2.text = "2"
        tvPagina2.visibility = if (state.totalPaginas > 1) View.VISIBLE else View.GONE

        if (state.paginaActual == 1) {
            tvPagina1.setBackgroundResource(R.drawable.bg_page_active)
            tvPagina1.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
            tvPagina2.setBackgroundResource(R.drawable.bg_page_inactive)
            tvPagina2.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.darker_gray))
        } else {
            tvPagina2.setBackgroundResource(R.drawable.bg_page_active)
            tvPagina2.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
            tvPagina1.setBackgroundResource(R.drawable.bg_page_inactive)
            tvPagina1.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.darker_gray))
        }
    }
}