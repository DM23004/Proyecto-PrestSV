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
import com.google.firebase.auth.FirebaseAuth
import com.ues.prestsv.R
import com.ues.prestsv.sync.ClienteRequest
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.IsoDateHelper
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PendingPrestamoLocal
import com.ues.prestsv.sync.PrestamoRequest
import com.ues.prestsv.sync.PrestsvApiClient
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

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

        val ctx = requireContext()
        val offlineDb = OfflineSyncDatabase.getInstance(ctx)
        val cuentaLocal = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val currentUser = FirebaseAuth.getInstance().currentUser
        val api = PrestsvApiClient.api

        if (currentUser == null && cuentaLocal == null) {
            Toast.makeText(ctx, getString(R.string.error_sesion_no_activa), Toast.LENGTH_SHORT).show()
            dismiss()
            return
        }

        adminUuid = cuentaLocal?.adminId

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                if (SessionAndOfflineAuthManager.hayInternet(ctx) && currentUser != null) {
                    val userDb = api.getMe()
                    adminUuid = UUID.fromString(userDb.id)

                    val prestamosRemotos = api.getPrestamos()
                    val clientesConPrestamoActivoIds = prestamosRemotos
                        .filter { p ->
                            val estado = p.estado.uppercase()
                            estado != "FINALIZADO" && p.saldoPendiente > 0.0
                        }
                        .map { it.cliente.id }
                        .toSet()

                    val clientesRemotos = api.getClientes()
                    clientesDisponibles = clientesRemotos
                        .filter { cliente ->
                            val estado = cliente.estadoGeneral.uppercase()
                            val esInactivo = estado == "INACTIVO" || estado == "INHABILITADO"
                            val esMora = estado == "EN_MORA" || estado == "EN MORA"
                            val tieneCreditoActivo = cliente.id in clientesConPrestamoActivoIds

                            !esInactivo && !esMora && !tieneCreditoActivo
                        }
                        .mapNotNull { cliente ->
                            try {
                                ClienteItem(
                                    id = UUID.fromString(cliente.id),
                                    nombre = cliente.nombreCompleto,
                                    dui = cliente.dui,
                                    telefono = cliente.telefono,
                                    direccion = cliente.direccion
                                )
                            } catch (_: Exception) {
                                null
                            }
                        }
                } else {
                    // MODO OFFLINE: Cargar desde caché + clientes pendientes locales
                    val prestamosTodos = offlineDb.obtenerSnapshotPrestamos() + offlineDb.obtenerPrestamosPendientes()
                    val clientesOcupadosIds = prestamosTodos
                        .filter { it.estado.uppercase() != "FINALIZADO" && it.saldoPendiente > 0.0 }
                        .map { it.clienteId }
                        .toSet()

                    val clientesTodos = (offlineDb.obtenerSnapshotClientes() + offlineDb.obtenerClientesPendientes())
                        .distinctBy { it.localId }

                    clientesDisponibles = clientesTodos
                        .filter { c ->
                            val est = c.estadoGeneral.uppercase()
                            !est.contains("INACTIVO") && !est.contains("MORA") && c.localId !in clientesOcupadosIds
                        }
                        .mapNotNull { c ->
                            try {
                                ClienteItem(
                                    id = UUID.fromString(c.localId),
                                    nombre = c.nombreCompleto,
                                    dui = c.dui,
                                    telefono = c.telefono,
                                    direccion = c.direccion
                                )
                            } catch (_: Exception) {
                                null
                            }
                        }
                }

                val safeContext = context ?: return@launch
                val adapter = ArrayAdapter(
                    safeContext,
                    android.R.layout.simple_dropdown_item_1line,
                    clientesDisponibles
                )
                actvCliente?.setAdapter(adapter)

            } catch (_: Exception) {
                context?.let { c ->
                    Toast.makeText(c, getString(R.string.error_cargar_clientes), Toast.LENGTH_SHORT).show()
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

            val fechaInicioMillis = System.currentTimeMillis()
            val nuevoPrestamoId = UUID.randomUUID().toString()

            val guardarEnLocal = { mensaje: String ->
                offlineDb.insertarPrestamoPendiente(
                    PendingPrestamoLocal(
                        localId = nuevoPrestamoId,
                        adminId = adminId.toString(),
                        clienteId = cliente.id.toString(),
                        clienteNombre = cliente.nombre,
                        clienteDui = cliente.dui,
                        clienteTelefono = cliente.telefono,
                        montoPrestado = monto,
                        tasaInteres = tasa,
                        montoTotal = total,
                        saldoPendiente = total,
                        plazoMeses = plazo,
                        fechaInicioMillis = fechaInicioMillis,
                        diaPagoMensual = diaPago,
                        estado = "AL_DIA",
                        cuotasPagadas = 0,
                        cargoMoraFijo = 0.0
                    )
                )
                CloudSyncWorker.encolarSincronizacionInmediata(safeContext)
                Toast.makeText(safeContext, mensaje, Toast.LENGTH_LONG).show()
                onPrestamoCreadoListener?.invoke()
                if (isAdded) dismiss()
            }

            val hayInternet = SessionAndOfflineAuthManager.hayInternet(safeContext)
            val haySesionNube = FirebaseAuth.getInstance().currentUser != null

            if (!hayInternet || !haySesionNube) {
                guardarEnLocal(
                    if (!hayInternet) "Préstamo guardado en el teléfono (se subirá al conectar)"
                    else "Préstamo guardado en el teléfono (se subirá al iniciar sesión con internet)"
                )
                return@setOnClickListener
            }

            // MODO ONLINE -> API REST en EC2 con el mismo ID idempotente
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    api.putPrestamo(
                        id = nuevoPrestamoId,
                        body = PrestamoRequest(
                            clienteId = cliente.id.toString(),
                            montoPrestado = monto,
                            tasaInteres = tasa,
                            montoTotal = total,
                            saldoPendiente = total,
                            plazoMeses = plazo,
                            fechaInicio = IsoDateHelper.format(fechaInicioMillis),
                            diaPagoMensual = diaPago,
                            estado = "AL_DIA",
                            cuotasPagadas = 0,
                            cargoMoraFijo = 0.0
                        )
                    )

                    try {
                        api.putCliente(
                            id = cliente.id.toString(),
                            body = ClienteRequest(
                                nombreCompleto = cliente.nombre,
                                dui = cliente.dui,
                                telefono = cliente.telefono,
                                direccion = cliente.direccion,
                                estadoGeneral = "Al día"
                            )
                        )
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                    }

                    context?.let { c ->
                        Toast.makeText(c, getString(R.string.prestamo_registrado_exito), Toast.LENGTH_SHORT).show()
                    }
                    onPrestamoCreadoListener?.invoke()
                    if (isAdded) dismiss()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    guardarEnLocal("Sin conexión con el servidor: el préstamo se guardó en el teléfono y se subirá solo")
                }
            }
        }
    }

    companion object {
        const val TAG = "CrearPrestamoDialogFragment"
        fun newInstance() = CrearPrestamoDialogFragment()
    }
}