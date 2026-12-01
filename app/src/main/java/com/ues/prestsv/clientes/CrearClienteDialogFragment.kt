package com.ues.prestsv.clientes

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.dataconnect.OptionalVariable
import com.hbb20.CountryCodePicker
import com.ues.prestsv.R
import com.ues.prestsv.dataconnect.CreateClienteMutation
import com.ues.prestsv.dataconnect.PrestsvConnector
import com.ues.prestsv.dataconnect.execute
import com.ues.prestsv.dataconnect.instance
import com.ues.prestsv.dataconnect.ref
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PendingClienteLocal
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.launch
import java.util.UUID

class CrearClienteDialogFragment : DialogFragment() {

    private lateinit var etNombreCompleto: TextInputEditText
    private lateinit var etDui: TextInputEditText
    private lateinit var ccp: CountryCodePicker
    private lateinit var etTelefono: TextInputEditText
    private lateinit var etDireccion: TextInputEditText
    private lateinit var actvEstado: AutoCompleteTextView
    private lateinit var btnGuardar: MaterialButton
    private lateinit var btnCancelar: MaterialButton

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private lateinit var connector: PrestsvConnector

    companion object {
        const val REQUEST_KEY = "crear_cliente_request"
        const val RESULT_KEY_EXITO = "exito"

        fun newInstance(): CrearClienteDialogFragment {
            return CrearClienteDialogFragment()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.dialog_crear_cliente, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        connector = PrestsvConnector.instance

        inicializarVistas(view)
        configurarFormatosYValidaciones()
        configurarDropdownEstado()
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
        etNombreCompleto = view.findViewById(R.id.etNombreCompleto)
        etDui = view.findViewById(R.id.etDui)
        ccp = view.findViewById(R.id.ccp)
        etTelefono = view.findViewById(R.id.etTelefono)
        etDireccion = view.findViewById(R.id.etDireccion)
        actvEstado = view.findViewById(R.id.actvEstado)
        btnGuardar = view.findViewById(R.id.btnGuardarCliente)
        btnCancelar = view.findViewById(R.id.btnCancelar)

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

    private fun configurarDropdownEstado() {
        val estados = listOf("Al día", "En mora", "Inactivo")
        val adapterEstados = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, estados)
        actvEstado.setAdapter(adapterEstados)
        actvEstado.setText(estados[0], false)
    }

    private fun configurarBotones() {
        btnCancelar.setOnClickListener { dismiss() }
        btnGuardar.setOnClickListener { guardarCliente() }
    }

    private fun guardarCliente() {
        val ctx = requireContext()
        val nombre = etNombreCompleto.text?.toString()?.trim().orEmpty()
        val dui = etDui.text?.toString()?.trim().orEmpty()
        val telefonoInput = etTelefono.text?.toString()?.trim().orEmpty()
        val direccion = etDireccion.text?.toString()?.trim().orEmpty()
        val estado = actvEstado.text?.toString()?.trim().orEmpty()

        if (nombre.isEmpty()) {
            etNombreCompleto.error = "El nombre es obligatorio"
            return
        }

        if (dui.isEmpty() || dui.length < 10) {
            etDui.error = "Ingresa un DUI válido (ej. 00000000-0)"
            return
        }

        if (telefonoInput.isEmpty() || !ccp.isValidFullNumber) {
            etTelefono.error = "Ingresa un número de teléfono válido"
            return
        }

        val telefonoCompleto = ccp.fullNumberWithPlus
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val adminIdStr = cuentaLocal?.adminId?.toString()

        if (adminIdStr.isNullOrEmpty()) {
            Toast.makeText(ctx, "Sin sesión activa de administrador", Toast.LENGTH_SHORT).show()
            return
        }

        btnGuardar.isEnabled = false

        val offlineDb = OfflineSyncDatabase.getInstance(ctx)
        val duiLimpio = dui.replace("-", "").trim()
        val todosLocales = offlineDb.obtenerSnapshotClientes() + offlineDb.obtenerClientesPendientes()

        if (todosLocales.any { it.dui.replace("-", "").trim() == duiLimpio }) {
            etDui.error = "Este DUI ya se encuentra registrado"
            btnGuardar.isEnabled = true
            return
        }

        val nuevoLocalId = UUID.randomUUID().toString()

        // 1. Guardar localmente en Room
        offlineDb.insertarClientePendiente(
            PendingClienteLocal(
                localId = nuevoLocalId,
                adminId = adminIdStr,
                nombreCompleto = nombre,
                dui = dui,
                telefono = telefonoCompleto,
                direccion = direccion.ifEmpty { null },
                estadoGeneral = estado
            )
        )

        // 2. Subida en segundo plano / inmediata
        if (SessionAndOfflineAuthManager.hayInternet(ctx)) {
            lifecycleScope.launch {
                try {
                    val adminUuid = UUID.fromString(adminIdStr)
                    val dirOpt = if (direccion.isNotBlank()) {
                        OptionalVariable.Value(direccion)
                    } else {
                        OptionalVariable.Undefined
                    }

                    val vars = CreateClienteMutation.Variables(
                        adminId = adminUuid,
                        nombreCompleto = nombre,
                        dui = dui,
                        telefono = telefonoCompleto,
                        direccion = dirOpt,
                        estadoGeneral = estado
                    )
                    val res = connector.createCliente.ref(vars).execute()
                    val cloudId = res.data.cliente_insert.id.toString()

                    offlineDb.actualizarClienteIdEnDependencias(nuevoLocalId, cloudId)
                    offlineDb.eliminarClienteSincronizado(nuevoLocalId)
                } catch (e: Exception) {
                    e.printStackTrace()
                    CloudSyncWorker.encolarSincronizacionInmediata(ctx)
                }
            }
        } else {
            CloudSyncWorker.encolarSincronizacionInmediata(ctx)
        }

        setFragmentResult(REQUEST_KEY, bundleOf(RESULT_KEY_EXITO to true))
        dismiss()
    }
}