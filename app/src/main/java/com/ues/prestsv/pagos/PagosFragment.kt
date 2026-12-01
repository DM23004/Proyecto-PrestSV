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
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.ues.prestsv.R
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil

class PagosFragment : Fragment() {

    private val viewModel: PagosViewModel by viewModels()

    private lateinit var headerRegistrarIngreso: View
    private lateinit var tvExpandRegistrarIngreso: TextView
    private lateinit var layoutExpandRegistrarContent: View

    private lateinit var actvClientePago: AutoCompleteTextView
    private lateinit var tvInfoCredito: TextView
    private lateinit var etMontoPago: TextInputEditText
    private lateinit var etCargoMora: TextInputEditText
    private lateinit var btnProcesarPago: Button

    private lateinit var etBuscarHistorialPagos: TextInputEditText
    private lateinit var btnOrdenPagos: TextView
    private lateinit var recyclerPagos: RecyclerView
    private lateinit var tvEmptyPagos: TextView
    private lateinit var tvMostrandoPagos: TextView
    private lateinit var btnAnterior: TextView
    private lateinit var btnSiguiente: TextView
    private lateinit var tvPaginaActual: TextView
    private lateinit var btnExportarExcel: MaterialButton
    private lateinit var btnExportarPdf: MaterialButton

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)
    private var prestamoSeleccionado: PrestamoActivoOption? = null

    private var todosLosResumenes = listOf<ClientePagoSummary>()
    private var todosLosPagosGlobales = listOf<PagoHistorialItem>()

    private var registrarIngresoExpandido = true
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
        viewModel.cargarDatos()
    }

    private fun initViews(v: View) {
        headerRegistrarIngreso = v.findViewById(R.id.headerRegistrarIngreso)
        tvExpandRegistrarIngreso = v.findViewById(R.id.tvExpandRegistrarIngreso)
        layoutExpandRegistrarContent = v.findViewById(R.id.layoutExpandRegistrarContent)

        actvClientePago = v.findViewById(R.id.actvClientePago)
        tvInfoCredito = v.findViewById(R.id.tvInfoCreditoSeleccionado)
        etMontoPago = v.findViewById(R.id.etMontoPago)
        etCargoMora = v.findViewById(R.id.etCargoMoraPago)
        btnProcesarPago = v.findViewById(R.id.btnProcesarPago)

        etBuscarHistorialPagos = v.findViewById(R.id.etBuscarHistorialPagos)
        btnOrdenPagos = v.findViewById(R.id.btnOrdenPagos)
        recyclerPagos = v.findViewById(R.id.recyclerHistorialPagos)
        tvEmptyPagos = v.findViewById(R.id.tvEmptyPagos)
        tvMostrandoPagos = v.findViewById(R.id.tvMostrandoPagos)
        btnAnterior = v.findViewById(R.id.btnPagosAnterior)
        btnSiguiente = v.findViewById(R.id.btnPagosSiguiente)
        tvPaginaActual = v.findViewById(R.id.tvPagosPaginaActual)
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
        // Evento para replegar/desplegar tarjeta de Registrar Ingreso
        headerRegistrarIngreso.setOnClickListener {
            registrarIngresoExpandido = !registrarIngresoExpandido
            layoutExpandRegistrarContent.visibility = if (registrarIngresoExpandido) View.VISIBLE else View.GONE
            tvExpandRegistrarIngreso.text = if (registrarIngresoExpandido) "▲" else "▼"
        }

        actvClientePago.setOnItemClickListener { parent, _, position, _ ->
            val seleccionado = parent.getItemAtPosition(position) as? PrestamoActivoOption
            prestamoSeleccionado = seleccionado
            if (seleccionado != null) {
                val proxCuota = seleccionado.cuotasPagadas + 1
                tvInfoCredito.text = "Cuota $proxCuota de ${seleccionado.plazoMeses}\nSaldo: ${formatoMoneda.format(seleccionado.saldoPendiente)}"
                etMontoPago.setText(String.format(Locale.US, "%.2f", seleccionado.cuotaSugerida))
            }
        }

        btnProcesarPago.setOnClickListener {
            val seleccion = prestamoSeleccionado
            val monto = etMontoPago.text?.toString()?.toDoubleOrNull()
            val mora = etCargoMora.text?.toString()?.toDoubleOrNull() ?: 0.0

            if (seleccion == null) {
                Toast.makeText(requireContext(), "Selecciona un cliente con préstamo activo", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (monto == null || monto <= 0.0) {
                etMontoPago.error = "Ingresa un monto válido"
                return@setOnClickListener
            }

            // Validación de Pago en Exceso
            if (monto > seleccion.saldoPendiente) {
                val excedente = monto - seleccion.saldoPendiente
                val montoTxt = formatoMoneda.format(monto)
                val saldoTxt = formatoMoneda.format(seleccion.saldoPendiente)
                val excedenteTxt = formatoMoneda.format(excedente)

                MaterialAlertDialogBuilder(requireContext(), R.style.Theme_PrestSV_Dialog)
                    .setTitle("Confirmar Pago en Exceso")
                    .setMessage(
                        "El monto ingresado ($montoTxt) supera el saldo pendiente ($saldoTxt) del crédito.\n\n" +
                                "• Excedente / Sobrante: $excedenteTxt\n" +
                                "• Estado del Crédito: Se marcará como FINALIZADO.\n\n" +
                                "¿Deseas procesar este pago y devolver o registrar el sobrante de $excedenteTxt al cliente?"
                    )
                    .setPositiveButton("Procesar Pago") { _, _ ->
                        viewModel.procesarPago(seleccion, monto, mora)
                    }
                    .setNegativeButton("Corregir Monto", null)
                    .show()
            } else {
                viewModel.procesarPago(seleccion, monto, mora)
            }
        }

        // Buscador dinámico por DUI o Nombre para el Historial de Pagos
        etBuscarHistorialPagos.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                textoBusqueda = s?.toString()?.trim() ?: ""
                paginaActual = 1
                mostrarPaginaActual()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnOrdenPagos.setOnClickListener {
            masRecientesPrimero = !masRecientesPrimero
            btnOrdenPagos.text = if (masRecientesPrimero) "Más recientes ⇅" else "Más antiguos ⇅"
            mostrarPaginaActual()
        }

        btnAnterior.setOnClickListener {
            if (paginaActual > 1) {
                paginaActual--
                mostrarPaginaActual()
            }
        }

        btnSiguiente.setOnClickListener {
            val listaFiltrada = obtenerListaFiltradaYOrdenada()
            val totalPaginas = ceil(listaFiltrada.size.toDouble() / itemsPorPagina).toInt().coerceAtLeast(1)
            if (paginaActual < totalPaginas) {
                paginaActual++
                mostrarPaginaActual()
            }
        }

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

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collectLatest { state ->
                btnProcesarPago.isEnabled = !state.isLoading

                state.error?.let { err ->
                    Toast.makeText(requireContext(), err, Toast.LENGTH_LONG).show()
                }

                if (state.pagoExitoso) {
                    Toast.makeText(requireContext(), "Pago procesado exitosamente", Toast.LENGTH_SHORT).show()
                    limpiarFormulario()
                }

                if (isAdded) {
                    val adapterDropdown = ArrayAdapter(
                        requireContext(),
                        android.R.layout.simple_dropdown_item_1line,
                        state.prestamosActivos
                    )
                    actvClientePago.setAdapter(adapterDropdown)
                }

                todosLosPagosGlobales = state.historialPagos
                todosLosResumenes = state.resumenClientes
                mostrarPaginaActual()
            }
        }
    }

    private fun limpiarFormulario() {
        actvClientePago.setText("", false)
        prestamoSeleccionado = null
        etMontoPago.setText("")
        etCargoMora.setText("0.00")
        tvInfoCredito.text = "Selecciona un cliente para autocompletar su cuota"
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

    private fun mostrarPaginaActual() {
        if (!isAdded) return
        val listaActual = obtenerListaFiltradaYOrdenada()
        val total = listaActual.size
        val inicio = (paginaActual - 1) * itemsPorPagina
        val fin = (inicio + itemsPorPagina).coerceAtMost(total)

        val sublista = if (inicio < total) listaActual.subList(inicio, fin) else emptyList()
        clienteAdapter.actualizar(sublista)

        if (total == 0) {
            recyclerPagos.visibility = View.GONE
            tvEmptyPagos.visibility = View.VISIBLE
            tvMostrandoPagos.text = "Mostrando 0 - 0 de 0"
        } else {
            recyclerPagos.visibility = View.VISIBLE
            tvEmptyPagos.visibility = View.GONE
            tvMostrandoPagos.text = "Mostrando ${inicio + 1} - $fin de $total"
        }

        tvPaginaActual.text = paginaActual.toString()
    }
}