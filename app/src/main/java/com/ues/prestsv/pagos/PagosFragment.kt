package com.ues.prestsv.pagos

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.textfield.TextInputEditText
import com.ues.prestsv.R
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

class PagosFragment : Fragment() {

    private val viewModel: PagosViewModel by viewModels()

    // Vistas principales
    private lateinit var fabRegistrarPago: FloatingActionButton
    private lateinit var etBuscarHistorialPagos: TextInputEditText
    private lateinit var btnOrdenPagos: TextView
    private lateinit var recyclerPagos: RecyclerView
    private lateinit var layoutEmptyStatePagos: View
    private lateinit var tvEmptyPagos: TextView
    private lateinit var tvMostrandoPagos: TextView
    private lateinit var btnAnterior: TextView
    private lateinit var btnSiguiente: TextView
    private lateinit var tvPagina1: TextView
    private lateinit var tvPagina2: TextView
    private lateinit var tvPagina3: TextView
    private lateinit var btnExportarExcel: MaterialButton
    private lateinit var btnExportarPdf: MaterialButton

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)
    private var todosLosResumenes = listOf<ClientePagoSummary>()
    private var todosLosPagosGlobales = listOf<PagoHistorialItem>()

    // Estado del filtro y paginación
    private var textoBusqueda = ""
    private var paginaActual = 1
    private val itemsPorPagina = 6
    private var masRecientesPrimero = true

    private lateinit var clienteAdapter: PagosClienteAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_pagos, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initViews(view)
        setupRecycler()
        setupListeners()
        observeViewModel()
        viewModel.cargarDatos()
    }

    override fun onResume() {
        super.onResume()
        viewModel.cargarDatos(silencioso = true)
    }

    private fun initViews(v: View) {
        fabRegistrarPago = v.findViewById(R.id.fabRegistrarPago)
        etBuscarHistorialPagos = v.findViewById(R.id.etBuscarHistorialPagos)
        btnOrdenPagos = v.findViewById(R.id.btnOrdenPagos)
        recyclerPagos = v.findViewById(R.id.recyclerHistorialPagos)
        layoutEmptyStatePagos = v.findViewById(R.id.layoutEmptyStatePagos)
        tvEmptyPagos = v.findViewById(R.id.tvEmptyPagos)
        tvMostrandoPagos = v.findViewById(R.id.tvMostrandoPagos)
        btnAnterior = v.findViewById(R.id.btnPagosAnterior)
        btnSiguiente = v.findViewById(R.id.btnPagosSiguiente)
        tvPagina1 = v.findViewById(R.id.tvPagosPagina1)
        tvPagina2 = v.findViewById(R.id.tvPagosPagina2)
        tvPagina3 = v.findViewById(R.id.tvPagosPagina3)
        btnExportarExcel = v.findViewById(R.id.btnExportarExcel)
        btnExportarPdf = v.findViewById(R.id.btnExportarPdf)
    }

    private fun setupRecycler() {
        clienteAdapter = PagosClienteAdapter { clienteSummary ->
            DetalleHistorialClienteDialogFragment(clienteSummary)
                .show(childFragmentManager, "DetalleHistorialCliente")
        }
        recyclerPagos.layoutManager = LinearLayoutManager(requireContext())
        recyclerPagos.adapter = clienteAdapter
    }

    private fun setupListeners() {
        // Abrir emergente para registrar pago
        fabRegistrarPago.setOnClickListener {
            mostrarDialogoRegistrarPago()
        }

        // Buscador en tiempo real por DUI o Nombre
        etBuscarHistorialPagos.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                textoBusqueda = s?.toString()?.trim() ?: ""
                paginaActual = 1
                mostrarPaginaActual()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Alternar ordenamiento por fecha
        btnOrdenPagos.setOnClickListener {
            masRecientesPrimero = !masRecientesPrimero
            btnOrdenPagos.text = if (masRecientesPrimero) "Más recientes ⇅" else "Más antiguos ⇅"
            mostrarPaginaActual()
        }

        // Controles de Paginación (<, 1, 2, 3, >)
        btnAnterior.setOnClickListener {
            if (paginaActual > 1) {
                paginaActual--
                mostrarPaginaActual()
            }
        }

        btnSiguiente.setOnClickListener {
            val totalPaginas = calcularTotalPaginas()
            if (paginaActual < totalPaginas) {
                paginaActual++
                mostrarPaginaActual()
            }
        }

        val botonesPagina = listOf(tvPagina1, tvPagina2, tvPagina3)
        botonesPagina.forEach { boton ->
            boton.setOnClickListener {
                val paginaDestino = boton.text.toString().toIntOrNull() ?: return@setOnClickListener
                val totalPaginas = calcularTotalPaginas()
                if (paginaDestino in 1..totalPaginas && paginaDestino != paginaActual) {
                    paginaActual = paginaDestino
                    mostrarPaginaActual()
                }
            }
        }

        // Exportaciones generales
        btnExportarExcel.setOnClickListener {
            if (todosLosPagosGlobales.isEmpty()) {
                Toast.makeText(requireContext(), "No hay pagos para exportar", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            try {
                val fileName = ReportesExporter.exportarCSV(requireContext(), todosLosPagosGlobales)
                Toast.makeText(requireContext(), "Excel general guardado en Descargas: $fileName", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error al exportar Excel: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }

        btnExportarPdf.setOnClickListener {
            if (todosLosPagosGlobales.isEmpty()) {
                Toast.makeText(requireContext(), "No hay pagos para exportar", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            try {
                val fileName = ReportesExporter.exportarPDF(requireContext(), todosLosPagosGlobales)
                Toast.makeText(requireContext(), "PDF general guardado en Descargas: $fileName", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error al generar PDF: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun mostrarDialogoRegistrarPago() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_registrar_pago, null)
        val dialog = AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val actvClientePago = dialogView.findViewById<AutoCompleteTextView>(R.id.actvClientePago)
        val tvPagoInfoCuota = dialogView.findViewById<TextView>(R.id.tvPagoInfoCuota)
        val tvPagoInfoSaldo = dialogView.findViewById<TextView>(R.id.tvPagoInfoSaldo)
        val etMontoPago = dialogView.findViewById<TextInputEditText>(R.id.etMontoPago)
        val etCargoMoraPago = dialogView.findViewById<TextInputEditText>(R.id.etCargoMoraPago)
        val tvPagoTotal = dialogView.findViewById<TextView>(R.id.tvPagoTotal)
        val btnCancelarPago = dialogView.findViewById<Button>(R.id.btnCancelarPago)
        val btnProcesarPago = dialogView.findViewById<Button>(R.id.btnProcesarPago)

        var prestamoSeleccionado: PrestamoActivoOption? = null

        val adapterDropdown = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_dropdown_item_1line,
            viewModel.uiState.value.prestamosActivos
        )
        actvClientePago.setAdapter(adapterDropdown)

        fun calcularTotal() {
            val monto = etMontoPago.text?.toString()?.toDoubleOrNull() ?: 0.0
            val mora = etCargoMoraPago.text?.toString()?.toDoubleOrNull() ?: 0.0
            val total = monto + mora
            tvPagoTotal.text = formatoMoneda.format(total)
        }

        actvClientePago.setOnItemClickListener { parent, _, position, _ ->
            val seleccionado = parent.getItemAtPosition(position) as? PrestamoActivoOption
            prestamoSeleccionado = seleccionado
            if (seleccionado != null) {
                val proxCuota = seleccionado.cuotasPagadas + 1
                tvPagoInfoCuota.text = "Cuota $proxCuota de ${seleccionado.plazoMeses}"
                tvPagoInfoSaldo.text = formatoMoneda.format(seleccionado.saldoPendiente)
                etMontoPago.setText(String.format(Locale.US, "%.2f", seleccionado.cuotaSugerida))
                calcularTotal()
            }
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                calcularTotal()
            }
            override fun afterTextChanged(s: Editable?) {}
        }

        etMontoPago.addTextChangedListener(watcher)
        etCargoMoraPago.addTextChangedListener(watcher)

        btnCancelarPago.setOnClickListener {
            dialog.dismiss()
        }

        btnProcesarPago.setOnClickListener {
            val seleccion = prestamoSeleccionado
            val monto = etMontoPago.text?.toString()?.toDoubleOrNull()
            val mora = etCargoMoraPago.text?.toString()?.toDoubleOrNull() ?: 0.0

            if (seleccion == null) {
                Toast.makeText(requireContext(), "Selecciona un cliente con préstamo activo", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (monto == null || monto <= 0.0) {
                etMontoPago.error = "Ingresa un monto válido"
                return@setOnClickListener
            }

            if (monto > seleccion.saldoPendiente) {
                dialog.dismiss()
                mostrarDialogoPagoExceso(seleccion, monto, mora)
            } else {
                dialog.dismiss()
                viewModel.procesarPago(seleccion, monto, mora)
            }
        }

        dialog.show()
    }

    private fun mostrarDialogoPagoExceso(seleccion: PrestamoActivoOption, monto: Double, mora: Double) {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_confirmar_exceso, null)
        val dialog = AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val tvExcesoMonto = dialogView.findViewById<TextView>(R.id.tvExcesoMonto)
        val tvExcesoSaldo = dialogView.findViewById<TextView>(R.id.tvExcesoSaldo)
        val tvExcesoSobrante = dialogView.findViewById<TextView>(R.id.tvExcesoSobrante)
        val btnExcesoCorregir = dialogView.findViewById<Button>(R.id.btnExcesoCorregir)
        val btnExcesoConfirmar = dialogView.findViewById<Button>(R.id.btnExcesoConfirmar)

        val excedente = monto - seleccion.saldoPendiente
        tvExcesoMonto.text = formatoMoneda.format(monto)
        tvExcesoSaldo.text = formatoMoneda.format(seleccion.saldoPendiente)
        tvExcesoSobrante.text = formatoMoneda.format(excedente)

        btnExcesoCorregir.setOnClickListener {
            dialog.dismiss()
            mostrarDialogoRegistrarPago()
        }

        btnExcesoConfirmar.setOnClickListener {
            dialog.dismiss()
            viewModel.procesarPago(seleccion, monto, mora)
        }

        dialog.show()
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collectLatest { state ->
                state.error?.let { err ->
                    Toast.makeText(requireContext(), err, Toast.LENGTH_LONG).show()
                }

                if (state.pagoExitoso) {
                    Toast.makeText(requireContext(), "Pago procesado exitosamente", Toast.LENGTH_SHORT).show()
                    viewModel.resetPagoExitoso()
                }

                todosLosPagosGlobales = state.historialPagos
                todosLosResumenes = state.resumenClientes
                mostrarPaginaActual()
            }
        }
    }

    private fun obtenerListaFiltradaYOrdenada(): List<ClientePagoSummary> {
        val filtrada = if (textoBusqueda.isEmpty()) {
            todosLosResumenes
        } else {
            todosLosResumenes.filter { summary ->
                summary.clienteNombre.contains(textoBusqueda, ignoreCase = true) ||
                        summary.clienteDui.contains(textoBusqueda, ignoreCase = true)
            }
        }

        return if (masRecientesPrimero) {
            filtrada.sortedByDescending { it.ultimaFecha }
        } else {
            filtrada.sortedBy { it.ultimaFecha }
        }
    }

    private fun calcularTotalPaginas(): Int {
        val total = obtenerListaFiltradaYOrdenada().size
        return if (total == 0) 1 else (total + itemsPorPagina - 1) / itemsPorPagina
    }

    private fun mostrarPaginaActual() {
        if (!isAdded || context == null) return
        val listaActual = obtenerListaFiltradaYOrdenada()
        val total = listaActual.size
        val totalPaginas = calcularTotalPaginas()

        val inicio = (paginaActual - 1) * itemsPorPagina
        val fin = (inicio + itemsPorPagina).coerceAtMost(total)

        val sublista = if (inicio < total) listaActual.subList(inicio, fin) else emptyList()
        clienteAdapter.actualizar(sublista)

        if (total == 0) {
            recyclerPagos.visibility = View.GONE
            layoutEmptyStatePagos.visibility = View.VISIBLE
            tvMostrandoPagos.text = "Mostrando 0 - 0 de 0"
        } else {
            recyclerPagos.visibility = View.VISIBLE
            layoutEmptyStatePagos.visibility = View.GONE
            tvMostrandoPagos.text = "Mostrando ${inicio + 1} - $fin de $total"
        }

        // Ajuste dinámico de los botones numéricos (Ventana deslizante de 3 botones)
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