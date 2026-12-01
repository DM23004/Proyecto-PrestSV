package com.ues.prestsv.clientes

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.dataconnect.OptionalVariable
import com.hbb20.CountryCodePicker
import com.ues.prestsv.R
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.UpdateClienteMutation
import com.ues.prestsv.dataconnect.execute
import com.ues.prestsv.dataconnect.instance
import com.ues.prestsv.dataconnect.ref
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PendingClienteLocal
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.launch
import java.util.UUID

class EditarClienteDialogFragment : DialogFragment() {

    private lateinit var tvIniciales: TextView
    private lateinit var etNombreCompleto: TextInputEditText
    private lateinit var etDui: TextInputEditText
    private lateinit var ccp: CountryCodePicker
    private lateinit var etTelefono: TextInputEditText
    private lateinit var etDireccion: TextInputEditText
    private lateinit var actvEstado: AutoCompleteTextView
    private lateinit var btnGuardar: MaterialButton
    private lateinit var btnInactivar: MaterialButton

    private lateinit var connector: PrestsvConnector

    private var clienteId: String = ""
    private var duiOriginal: String = ""
    private var estadoOriginal: String = ""
    private var tienePrestamoActivo: Boolean = false

    companion object {
        const val REQUEST_KEY = "editar_cliente_request"
        const val RESULT_KEY_ACTUALIZADO = "actualizado"

        private const val ARG_ID = "arg_id"
        private const val ARG_NOMBRE = "arg_nombre"
        private const val ARG_DUI = "arg_dui"
        private const val ARG_TELEFONO = "arg_telefono"
        private const val ARG_DIRECCION = "arg_direccion"
        private const val ARG_ESTADO = "arg_estado"

        fun newInstance(cliente: Cliente): EditarClienteDialogFragment {
            val fragment = EditarClienteDialogFragment()
            fragment.arguments = bundleOf(
                ARG_ID to cliente.id,
                ARG_NOMBRE to cliente.nombreCompleto,
                ARG_DUI to cliente.dui,
                ARG_TELEFONO to cliente.telefono,
                ARG_DIRECCION to cliente.direccion,
                ARG_ESTADO to cliente.estadoGeneral
            )
            return fragment
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.dialog_editar_cliente, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        connector = PrestsvConnector.instance

        inicializarVistas(view)
        cargarDatosExistentes()
        configurarFormatosYValidaciones()
        verificarPrestamosRelacionados()
        configurarBotones()
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog?.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    private fun inicializarVistas(view: View) {
        tvIniciales = view.findViewById(R.id.tvInicialesEditar)
        etNombreCompleto = view.findViewById(R.id.etNombreCompleto)
        etDui = view.findViewById(R.id.etDui)
        ccp = view.findViewById(R.id.ccp)
        etTelefono = view.findViewById(R.id.etTelefono)
        etDireccion = view.findViewById(R.id.etDireccion)
        actvEstado = view.findViewById(R.id.actvEstado)
        btnGuardar = view.findViewById(R.id.btnGuardarCambios)
        btnInactivar = view.findViewById(R.id.btnEliminarCliente)

        val textColor = ContextCompat.getColor(requireContext(), R.color.text_primary)
        val surfaceColor = ContextCompat.getColor(requireContext(), R.color.surface)
        ccp.changeDefaultLanguage(CountryCodePicker.Language.SPANISH)
        ccp.contentColor = textColor
        ccp.setArrowColor(textColor)
        ccp.setDialogBackgroundColor(surfaceColor)
        ccp.setDialogTextColor(textColor)
        ccp.setDialogSearchEditTextTintColor(textColor)

        ccp.registerCarrierNumberEditText(etTelefono)
    }

    private fun cargarDatosExistentes() {
        arguments?.let { args ->
            clienteId = args.getString(ARG_ID, "")
            val nombre = args.getString(ARG_NOMBRE, "")
            duiOriginal = args.getString(ARG_DUI, "")
            val telefono = args.getString(ARG_TELEFONO, "")
            val direccion = args.getString(ARG_DIRECCION, "")
            estadoOriginal = args.getString(ARG_ESTADO, "Al día")

            tvIniciales.text = obtenerIniciales(nombre)
            etNombreCompleto.setText(nombre)
            etDui.setText(duiOriginal)

            if (direccion.isNotBlank() && !direccion.equals("null", ignoreCase = true)) {
                etDireccion.setText(direccion)
            } else {
                etDireccion.setText("")
            }

            if (telefono.isNotBlank()) {
                ccp.fullNumber = telefono
            }

            actvEstado.setText(estadoOriginal, false)
        }
    }

    private fun verificarPrestamosRelacionados() {
        if (clienteId.isBlank()) return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val ctx = context ?: return@launch
                val offlineDb = OfflineSyncDatabase.getInstance(ctx)
                val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
                val adminIdStr = cuentaLocal?.adminId?.toString()

                val prestamosLocales = (offlineDb.obtenerSnapshotPrestamos(adminIdStr) + offlineDb.obtenerPrestamosPendientes(adminIdStr))
                    .filter { it.clienteId == clienteId || it.clienteDui.replace("-", "").trim() == duiOriginal.replace("-", "").trim() }

                var tieneActivos = prestamosLocales.any { p ->
                    p.estado.uppercase() != "FINALIZADO" && p.saldoPendiente > 0.0
                }

                if (!tieneActivos && SessionAndOfflineAuthManager.hayInternet(ctx)) {
                    try {
                        val uuid = UUID.fromString(clienteId)
                        val response = connector.getPrestamosByCliente.ref(clienteId = uuid).execute()
                        val prestamos = response.data.prestamos
                        tieneActivos = prestamos.any { p ->
                            p.estado.uppercase() != "FINALIZADO" && p.saldoPendiente > 0.0
                        }
                    } catch (_: Exception) {}
                }

                tienePrestamoActivo = tieneActivos
                configurarDropdownEstado()
            } catch (_: Exception) {
                configurarDropdownEstado()
            }
        }
    }

    private fun configurarDropdownEstado() {
        if (tienePrestamoActivo) {
            actvEstado.isEnabled = false
            btnInactivar.visibility = View.GONE
        } else {
            actvEstado.isEnabled = true
            val estadosPermitidos = listOf("Al día", "Inactivo")
            val adapterEstados = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, estadosPermitidos)
            actvEstado.setAdapter(adapterEstados)

            val estadoLimpio = estadoOriginal.trim().lowercase()
            if (estadoLimpio.contains("inactivo")) {
                btnInactivar.visibility = View.GONE
            } else {
                btnInactivar.visibility = View.VISIBLE
            }
        }
    }

    private fun configurarFormatosYValidaciones() {
        etDui.addTextChangedListener(object : TextWatcher {
            private var isFormatting = false

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(s: Editable?) {
                if (isFormatting || s == null) return
                isFormatting = true

                val digitsOnly = s.toString().replace("-", "").filter { it.isDigit() }
                val formatted = when {
                    digitsOnly.length > 8 -> "${digitsOnly.substring(0, 8)}-${digitsOnly.substring(8, minOf(9, digitsOnly.length))}"
                    else -> digitsOnly
                }

                s.replace(0, s.length, formatted)
                isFormatting = false
            }
        })
    }

    private fun configurarBotones() {
        btnGuardar.setOnClickListener { procesarGuardado(nuevoEstado = null) }
        btnInactivar.setOnClickListener { confirmarInactivacion() }
    }

    private fun confirmarInactivacion() {
        if (tienePrestamoActivo) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Acción no permitida")
                .setMessage("No se puede inactivar un cliente que posee un préstamo activo o en mora.")
                .setPositiveButton("Entendido", null)
                .show()
            return
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.confirmar_inactivacion_titulo)
            .setMessage(R.string.confirmar_inactivacion_mensaje)
            .setPositiveButton(R.string.inactivar_cliente) { dialog, _ ->
                dialog.dismiss()
                procesarGuardado(nuevoEstado = "Inactivo")
            }
            .setNegativeButton(R.string.cancelar, null)
            .show()
    }

    private fun procesarGuardado(nuevoEstado: String?) {
        val ctx = requireContext()
        val nombre = etNombreCompleto.text?.toString()?.trim().orEmpty()
        val dui = etDui.text?.toString()?.trim().orEmpty()
        val telefonoInput = etTelefono.text?.toString()?.trim().orEmpty()
        val direccion = etDireccion.text?.toString()?.trim().orEmpty()
        val estado = nuevoEstado ?: actvEstado.text?.toString()?.trim().orEmpty()

        if (nombre.isEmpty()) {
            etNombreCompleto.error = "El nombre es obligatorio"
            return
        }

        if (dui.isEmpty() || dui.length < 10) {
            etDui.error = "Ingresa un DUI válido"
            return
        }

        if (telefonoInput.isEmpty() || !ccp.isValidFullNumber) {
            etTelefono.error = "Teléfono inválido"
            return
        }

        if (tienePrestamoActivo && estado.equals("Inactivo", ignoreCase = true)) {
            Toast.makeText(ctx, "No se puede inactivar un cliente con préstamos vigentes", Toast.LENGTH_LONG).show()
            return
        }

        val telefonoCompleto = ccp.fullNumberWithPlus
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val adminIdStr = cuentaLocal?.adminId?.toString().orEmpty()

        btnGuardar.isEnabled = false
        btnInactivar.isEnabled = false

        // Guardar cambios localmente en la cola de sincronización
        val offlineDb = OfflineSyncDatabase.getInstance(ctx)
        offlineDb.insertarClientePendiente(
            PendingClienteLocal(
                localId = clienteId,
                adminId = adminIdStr,
                nombreCompleto = nombre,
                dui = dui,
                telefono = telefonoCompleto,
                direccion = direccion.ifEmpty { null },
                estadoGeneral = estado
            )
        )

        // Intento de envío en línea
        if (SessionAndOfflineAuthManager.hayInternet(ctx)) {
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val variables = UpdateClienteMutation.Variables(
                        id = UUID.fromString(clienteId),
                        nombreCompleto = nombre,
                        dui = dui,
                        telefono = telefonoCompleto,
                        direccion = OptionalVariable.Value(direccion.ifEmpty { null }),
                        estadoGeneral = estado
                    )
                    connector.updateCliente.ref(variables).execute()
                    offlineDb.eliminarClienteSincronizado(clienteId)
                } catch (e: Exception) {
                    e.printStackTrace()
                    CloudSyncWorker.encolarSincronizacionInmediata(ctx)
                }
            }
        } else {
            CloudSyncWorker.encolarSincronizacionInmediata(ctx)
        }

        val mensaje = if (nuevoEstado == "Inactivo") "Cliente inactivado correctamente" else "Cliente actualizado correctamente"
        setFragmentResult(
            REQUEST_KEY,
            bundleOf(
                RESULT_KEY_ACTUALIZADO to true,
                "MENSAJE_CONFIRMACION" to mensaje
            )
        )
        dismiss()
    }

    private fun obtenerIniciales(nombre: String): String {
        val palabras = nombre.trim().split(" ").filter { it.isNotBlank() }
        return when {
            palabras.size >= 2 -> "${palabras[0].first()}${palabras[1].first()}".uppercase()
            palabras.size == 1 -> palabras[0].take(2).uppercase()
            else -> "CL"
        }
    }
}