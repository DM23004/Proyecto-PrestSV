package com.ues.prestsv.prestamos

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.dataconnect.*
import com.ues.prestsv.R
import com.ues.prestsv.dataconnect.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

class CrearPrestamoDialogFragment : DialogFragment() {

    data class ClienteItem(
        val id: UUID,
        val nombre: String,
        val dui: String,
        val telefono: String,
        val direccion: String?
    ) {
        override fun toString(): String = "$dui - $nombre"
    }

    private var onPrestamoCreadoListener: (() -> Unit)? = null

    fun setOnPrestamoCreadoListener(listener: () -> Unit) {
        this.onPrestamoCreadoListener = listener
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        dialog?.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val themedContext = ContextThemeWrapper(
            requireContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight_Dialog
        )
        val localInflater = inflater.cloneInContext(themedContext)
        return localInflater.inflate(R.layout.dialog_crear_prestamo, container, false)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val actvCliente = view.findViewById<AutoCompleteTextView>(R.id.actvCliente)
        val etMonto = view.findViewById<TextInputEditText>(R.id.etMontoPrestado)
        val etTasa = view.findViewById<TextInputEditText>(R.id.etTasaInteres)
        val etPlazo = view.findViewById<TextInputEditText>(R.id.etPlazoMeses)
        val etDiaPago = view.findViewById<TextInputEditText>(R.id.etDiaPago)
        val tvCalculoTotal = view.findViewById<TextView>(R.id.tvCalculoTotal)
        val tvCalculoCuota = view.findViewById<TextView>(R.id.tvCalculoCuota)
        val btnCancelar = view.findViewById<Button>(R.id.btnCancelarPrestamo)
        val btnGuardar = view.findViewById<Button>(R.id.btnGuardarPrestamo)

        val formatoMoneda = NumberFormat.getCurrencyInstance(Locale.US)
        var clientesDisponibles = listOf<ClienteItem>()
        var clienteSeleccionado: ClienteItem? = null
        var adminUuid: UUID? = null

        val connector = PrestsvConnector.instance
        val currentUser = FirebaseAuth.getInstance().currentUser

        if (currentUser == null) {
            context?.let {
                Toast.makeText(it, getString(R.string.error_sesion_no_activa), Toast.LENGTH_SHORT).show()
            }
            dismiss()
            return
        }

        // Carga de clientes: excluye inactivos, clientes "En mora" o con préstamos vigentes
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val userRes = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                val userDb = userRes.data.users.firstOrNull() ?: return@launch
                adminUuid = userDb.id

                // 1. Obtener clientes que ya tienen algún préstamo activo (no finalizado)
                val prestamosRes = connector.getPrestamosDashboard.ref(adminId = userDb.id).execute()
                val clientesConPrestamoActivoIds = prestamosRes.data.prestamos
                    .filter { p ->
                        val estado = p.estado.uppercase()
                        estado != "FINALIZADO" && p.saldoPendiente > 0.0
                    }
                    .map { it.cliente.id }
                    .toSet()

                // 2. Filtrar únicamente clientes habilitados, que no estén en mora ni tengan créditos pendientes
                val clientesRes = connector.getClientesByAdmin.ref(adminId = userDb.id).execute()
                clientesDisponibles = clientesRes.data.clientes
                    .filter { cliente ->
                        val estado = cliente.estadoGeneral.uppercase()
                        val esInactivo = estado == "INACTIVO" || estado == "INHABILITADO"
                        val esMora = estado == "EN_MORA" || estado == "EN MORA"
                        val tieneCreditoActivo = cliente.id in clientesConPrestamoActivoIds

                        !esInactivo && !esMora && !tieneCreditoActivo
                    }
                    .map { cliente ->
                        ClienteItem(
                            id = cliente.id,
                            nombre = cliente.nombreCompleto,
                            dui = cliente.dui,
                            telefono = cliente.telefono,
                            direccion = cliente.direccion
                        )
                    }

                val safeContext = context ?: return@launch
                val adapter = ArrayAdapter(
                    safeContext,
                    android.R.layout.simple_dropdown_item_1line,
                    clientesDisponibles
                )
                actvCliente?.setAdapter(adapter)

                if (clientesDisponibles.isEmpty()) {
                    Toast.makeText(
                        safeContext,
                        getString(R.string.sin_clientes_activos),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: Exception) {
                context?.let { ctx ->
                    Toast.makeText(ctx, getString(R.string.error_cargar_clientes), Toast.LENGTH_SHORT).show()
                }
            }
        }

        actvCliente?.setOnItemClickListener { parent, _, position, _ ->
            clienteSeleccionado = parent.getItemAtPosition(position) as? ClienteItem
        }

        val recalcular = {
            val monto = etMonto?.text.toString().toDoubleOrNull() ?: 0.0
            val tasa = etTasa?.text.toString().toDoubleOrNull() ?: 0.0
            val plazo = etPlazo?.text.toString().toIntOrNull() ?: 1

            val total = monto + (monto * (tasa / 100.0))
            val cuota = if (plazo > 0) total / plazo else 0.0

            tvCalculoTotal?.text = formatoMoneda.format(total)
            tvCalculoCuota?.text = getString(R.string.cuota_por_mes, formatoMoneda.format(cuota))
        }

        etMonto?.doAfterTextChanged { recalcular() }
        etTasa?.doAfterTextChanged { recalcular() }
        etPlazo?.doAfterTextChanged { recalcular() }

        btnCancelar?.setOnClickListener { dismiss() }

        btnGuardar?.setOnClickListener {
            val safeContext = context ?: return@setOnClickListener
            val cliente = clienteSeleccionado
            val adminId = adminUuid
            val monto = etMonto?.text.toString().toDoubleOrNull()
            val tasa = etTasa?.text.toString().toDoubleOrNull() ?: 0.0
            val plazo = etPlazo?.text.toString().toIntOrNull()
            val diaPago = etDiaPago?.text.toString().toIntOrNull()

            if (adminId == null) {
                Toast.makeText(safeContext, getString(R.string.error_sesion_admin), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (cliente == null) {
                Toast.makeText(safeContext, getString(R.string.error_seleccionar_cliente), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (monto == null || monto <= 0.0) {
                etMonto?.error = getString(R.string.error_monto_invalido)
                return@setOnClickListener
            }
            if (plazo == null || plazo <= 0) {
                etPlazo?.error = getString(R.string.error_plazo_invalido)
                return@setOnClickListener
            }
            if (diaPago == null || diaPago !in 1..31) {
                etDiaPago?.error = getString(R.string.error_dia_pago_invalido)
                return@setOnClickListener
            }

            val total = monto + (monto * (tasa / 100.0))
            btnGuardar.isEnabled = false

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    // 1. Crear el préstamo en la BD con estado inicial "AL_DIA"
                    val variablesPrestamo = CreatePrestamoMutation.Variables(
                        adminId = adminId,
                        clienteId = cliente.id,
                        montoPrestado = monto,
                        tasaInteres = tasa,
                        montoTotal = total,
                        saldoPendiente = total,
                        plazoMeses = plazo,
                        fechaInicio = Timestamp.now(),
                        diaPagoMensual = diaPago,
                        estado = "AL_DIA",
                        cuotasPagadas = OptionalVariable.Value(0),
                        cargoMoraFijo = OptionalVariable.Value(0.0)
                    )

                    connector.createPrestamo.ref(variablesPrestamo).execute()

                    // 2. Asegurar que el estado general del cliente se mantenga "Al día"
                    try {
                        val variablesCliente = UpdateClienteMutation.Variables(
                            id = cliente.id,
                            nombreCompleto = cliente.nombre,
                            dui = cliente.dui,
                            telefono = cliente.telefono,
                            direccion = OptionalVariable.Value(cliente.direccion),
                            estadoGeneral = "Al día"
                        )
                        connector.updateCliente.ref(variablesCliente).execute()
                    } catch (_: Exception) {
                        // Ignorar fallo secundario de actualización
                    }

                    context?.let { ctx ->
                        Toast.makeText(ctx, getString(R.string.prestamo_registrado_exito), Toast.LENGTH_SHORT).show()
                    }
                    onPrestamoCreadoListener?.invoke()
                    dismiss()
                } catch (e: Exception) {
                    btnGuardar.isEnabled = true
                    context?.let { ctx ->
                        Toast.makeText(ctx, e.localizedMessage ?: getString(R.string.error_al_registrar), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    companion object {
        const val TAG = "CrearPrestamoDialogFragment"
        fun newInstance() = CrearPrestamoDialogFragment()
    }
}