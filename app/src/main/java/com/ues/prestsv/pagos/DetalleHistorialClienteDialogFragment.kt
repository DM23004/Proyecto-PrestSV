package com.ues.prestsv.pagos

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.ues.prestsv.R
import java.text.NumberFormat
import java.util.Locale

class DetalleHistorialClienteDialogFragment(
    private val clienteSummary: ClientePagoSummary
) : DialogFragment() {

    private val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        dialog?.window?.setBackgroundDrawableResource(android.R.color.transparent)
        return inflater.inflate(R.layout.dialog_historial_pago_cliente, container, false)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val tvNombre = view.findViewById<TextView>(R.id.tvDialogNombreCliente)
        val tvDui = view.findViewById<TextView>(R.id.tvDialogDuiCliente)
        val tvTotal = view.findViewById<TextView>(R.id.tvDialogTotalAbonado)
        val btnCerrar = view.findViewById<ImageButton>(R.id.btnCerrarDialog)
        val recycler = view.findViewById<RecyclerView>(R.id.recyclerDetalleCliente)
        val btnExcelTodo = view.findViewById<MaterialButton>(R.id.btnExportarClienteExcel)
        val btnPdfTodo = view.findViewById<MaterialButton>(R.id.btnExportarClientePdf)

        tvNombre.text = clienteSummary.clienteNombre
        tvDui.text = "DUI: ${clienteSummary.clienteDui}"
        tvTotal.text = formatoMoneda.format(clienteSummary.totalPagadoAcumulado)

        val adapter = PrestamoGroupAdapter(
            context = requireContext(),
            clienteNombre = clienteSummary.clienteNombre,
            clienteDui = clienteSummary.clienteDui,
            grupos = clienteSummary.prestamosGrupos,
            onExportExcel = { grupo ->
                val f = ReportesExporter.exportarPrestamoCSV(requireContext(), clienteSummary.clienteNombre, clienteSummary.clienteDui, grupo)
                Toast.makeText(requireContext(), "Excel generado: $f", Toast.LENGTH_LONG).show()
            },
            onExportPdf = { grupo ->
                val f = ReportesExporter.exportarPrestamoPDF(requireContext(), clienteSummary.clienteNombre, clienteSummary.clienteDui, grupo)
                Toast.makeText(requireContext(), "PDF generado: $f", Toast.LENGTH_LONG).show()
            }
        )

        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter

        btnCerrar.setOnClickListener { dismiss() }

        btnExcelTodo.setOnClickListener {
            val f = ReportesExporter.exportarClienteCompletoCSV(requireContext(), clienteSummary)
            Toast.makeText(requireContext(), "Excel Completo descargado: $f", Toast.LENGTH_LONG).show()
        }

        btnPdfTodo.setOnClickListener {
            val f = ReportesExporter.exportarClienteCompletoPDF(requireContext(), clienteSummary)
            Toast.makeText(requireContext(), "PDF Completo descargado: $f", Toast.LENGTH_LONG).show()
        }
    }
}