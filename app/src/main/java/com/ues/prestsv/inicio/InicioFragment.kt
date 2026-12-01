package com.ues.prestsv.inicio

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.ues.prestsv.R
import com.ues.prestsv.databinding.FragmentInicioBinding
import com.ues.prestsv.prestamos.PrestamosAdapter
import com.ues.prestsv.prestamos.PrestamosClienteDialogFragment
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class InicioFragment : Fragment() {

    private var _binding: FragmentInicioBinding? = null
    private val binding get() = _binding!!

    private val viewModel: InicioViewModel by viewModels()
    private lateinit var prestamosAdapter: PrestamosAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInicioBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val formatoFecha = SimpleDateFormat("dd 'de' MMMM, yyyy", Locale("es", "ES"))
        binding.tvFechaHeader.text = formatoFecha.format(Date()).replaceFirstChar { it.uppercase() }

        setupRecyclerView()
        setupFiltroOrdenDirecto()
        setupPaginacionListeners()
        setupObservers()

        viewModel.cargarDatosDashboard()
    }

    private fun setupRecyclerView() {
        // Reutiliza el adaptador agrupado de clientes de Préstamos
        prestamosAdapter = PrestamosAdapter(emptyList()) { grupoCliente ->
            val dialog = PrestamosClienteDialogFragment.newInstance(grupoCliente)
            dialog.setOnPrestamoActualizadoListener {
                viewModel.cargarDatosDashboard()
            }
            dialog.show(parentFragmentManager, PrestamosClienteDialogFragment.TAG)
        }
        binding.rvPrestamosRecientes.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = prestamosAdapter
        }
    }

    private fun setupFiltroOrdenDirecto() {
        // Al tocar el botón cambia directamente de criterio sin abrir menús flotantes
        binding.btnFiltroOrden.setOnClickListener {
            viewModel.ciclarOrden()
        }
    }

    private fun setupPaginacionListeners() {
        binding.btnPaginaAnterior.setOnClickListener {
            val state = viewModel.uiState.value ?: return@setOnClickListener
            if (state.paginaActual > 1) {
                viewModel.cambiarPagina(state.paginaActual - 1)
            }
        }

        binding.btnPaginaSiguiente.setOnClickListener {
            val state = viewModel.uiState.value ?: return@setOnClickListener
            if (state.paginaActual < state.totalPaginas) {
                viewModel.cambiarPagina(state.paginaActual + 1)
            }
        }

        val botonesPagina = listOf(binding.tvPaginaActual, binding.btnPagina2, binding.btnPagina3)
        botonesPagina.forEach { boton ->
            boton.setOnClickListener {
                val paginaDestino = boton.text.toString().toIntOrNull() ?: return@setOnClickListener
                val state = viewModel.uiState.value ?: return@setOnClickListener
                if (paginaDestino in 1..state.totalPaginas && paginaDestino != state.paginaActual) {
                    viewModel.cambiarPagina(paginaDestino)
                }
            }
        }
    }

    private fun setupObservers() {
        viewModel.uiState.observe(viewLifecycleOwner) { state ->
            renderState(state)
        }
    }

    private fun renderState(state: InicioUiState) {
        binding.tvIngresosMes.text = String.format(Locale.US, "$%,.2f", state.ingresosMes)
        binding.tvPorcentajeAlDia.text = "● ${state.porcentajeAlDia}% Al día"
        binding.tvPorcentajeMora.text = "● ${state.porcentajeMora}% En Mora"

        binding.donutChart.setPorcentajes(
            alDia = state.porcentajeAlDia.toFloat(),
            mora = state.porcentajeMora.toFloat()
        )

        // Actualizar texto del botón de orden con la flecha
        binding.btnFiltroOrden.text = "${state.criterioOrden} ⇅"

        if (state.totalPrestamos == 0) {
            binding.rvPrestamosRecientes.visibility = View.GONE
            binding.layoutPaginacion.visibility = View.GONE
            binding.layoutEmptyState.visibility = View.VISIBLE
        } else {
            binding.rvPrestamosRecientes.visibility = View.VISIBLE
            binding.layoutPaginacion.visibility = View.VISIBLE
            binding.layoutEmptyState.visibility = View.GONE

            prestamosAdapter.actualizarLista(state.gruposClientesPagina)

            binding.tvRangoPaginacion.text =
                "Mostrando ${state.rangoInicio} - ${state.rangoFin} de ${state.totalPrestamos}"

            actualizarBotonesPaginacion(state.paginaActual, state.totalPaginas)
        }
    }

    private fun actualizarBotonesPaginacion(paginaActual: Int, totalPaginas: Int) {
        val paginaInicio = when {
            totalPaginas <= 3 -> 1
            paginaActual <= 2 -> 1
            paginaActual >= totalPaginas - 1 -> totalPaginas - 2
            else -> paginaActual - 1
        }

        val botones = listOf(binding.tvPaginaActual, binding.btnPagina2, binding.btnPagina3)

        botones.forEachIndexed { index, textView ->
            val numeroPagina = paginaInicio + index
            textView.text = numeroPagina.toString()

            val esActiva = (numeroPagina == paginaActual)
            val existePagina = (numeroPagina <= totalPaginas)

            aplicarEstiloBotonPagina(textView, esActiva, existePagina)
        }

        val puedeAnterior = paginaActual > 1
        val puedeSiguiente = paginaActual < totalPaginas

        binding.btnPaginaAnterior.isEnabled = puedeAnterior
        binding.btnPaginaAnterior.alpha = if (puedeAnterior) 1.0f else 0.5f

        binding.btnPaginaSiguiente.isEnabled = puedeSiguiente
        binding.btnPaginaSiguiente.alpha = if (puedeSiguiente) 1.0f else 0.5f
    }

    private fun aplicarEstiloBotonPagina(boton: TextView, esActiva: Boolean, habilitado: Boolean) {
        val context = requireContext()
        if (esActiva) {
            boton.setBackgroundResource(R.drawable.bg_page_active)
            boton.setTextColor(ContextCompat.getColor(context, R.color.on_primary_text))
            boton.alpha = 1.0f
            boton.isEnabled = true
        } else {
            boton.setBackgroundResource(R.drawable.bg_page_inactive)
            boton.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            boton.alpha = if (habilitado) 1.0f else 0.45f
            boton.isEnabled = habilitado
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onResume() {
        super.onResume()
        viewModel.cargarDatosDashboard()
    }
}