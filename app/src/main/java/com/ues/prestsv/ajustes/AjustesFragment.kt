package com.ues.prestsv.ajustes

import android.Manifest
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.ues.prestsv.R
import com.ues.prestsv.auth.LoginActivity
import com.ues.prestsv.notifications.CobroNotificationWorker
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class AjustesFragment : Fragment() {

    private val viewModel: AjustesViewModel by viewModels()

    private lateinit var imgFotoPerfil: ShapeableImageView
    private lateinit var tvNombreAdmin: TextView
    private lateinit var tvEmailAdmin: TextView
    private lateinit var btnEditarNombre: View
    private lateinit var btnSelectorTema: View
    private lateinit var tvTemaActual: TextView
    private lateinit var switchNotificaciones: SwitchMaterial
    private lateinit var btnCambiarPassword: View
    private lateinit var btnCambiarCuenta: View
    private lateinit var btnCerrarSesion: View

    private lateinit var prefs: SharedPreferences

    private var fotoMostrada = -1
    private var esperandoAjustesNotificaciones = false

    private val seleccionarFoto =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                viewModel.guardarFoto(uri) { error -> toast(error ?: "Foto actualizada") }
            }
        }

    private val pedirPermisoNotificaciones =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
            if (concedido) {
                programarWorkerCobroDiario()
            } else {
                marcarSwitchNotificaciones(false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                ) {
                    mostrarDialogoAbrirAjustes()
                } else {
                    toast("Permiso de notificaciones denegado")
                }
            }
        }

    private val notifListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        prefs.edit().putBoolean(PREF_NOTIF, isChecked).apply()
        if (isChecked) activarNotificaciones() else cancelarNotificacionesCobro()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_ajustes, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = requireContext().getSharedPreferences("prestsv_prefs", Context.MODE_PRIVATE)
        fotoMostrada = -1

        initViews(view)
        setupListeners()
        observeViewModel()
        viewModel.cargarPerfil()

        // Sincronización en tiempo real del indicador inferior basado en la cola de Room y la red
        viewLifecycleOwner.lifecycleScope.launch {
            com.ues.prestsv.sync.OfflineSyncDatabase.pendientesCountFlow.collectLatest { pendientes ->
                actualizarEstadoSincronizacionUI(pendientes)
            }
        }
    }

    private fun actualizarEstadoSincronizacionUI(pendientes: Int) {
        val viewRoot = view ?: return
        val tvSync = viewRoot.findViewById<TextView>(R.id.tvEstadoSincronizacionFooter) ?: return
        val hayNet = SessionAndOfflineAuthManager.hayInternet(requireContext())

        when {
            !hayNet -> {
                tvSync.text = "● Modo Offline (Sin conexión)"
                tvSync.setTextColor(ContextCompat.getColor(requireContext(), R.color.error_text))
            }
            pendientes > 0 -> {
                tvSync.text = "↻ Sincronizando $pendientes registro(s)..."
                tvSync.setTextColor(ContextCompat.getColor(requireContext(), R.color.badge_role_text))
            }
            else -> {
                tvSync.text = "● Sincronizado Cloud API REST - En Línea"
                tvSync.setTextColor(ContextCompat.getColor(requireContext(), R.color.success_text))
            }
        }
    }


    override fun onResume() {
        super.onResume()
        val quiere = prefs.getBoolean(PREF_NOTIF, false)
        val permitido = notificacionesPermitidas()

        if (esperandoAjustesNotificaciones) {
            esperandoAjustesNotificaciones = false
            if (permitido) {
                marcarSwitchNotificaciones(true)
                programarWorkerCobroDiario()
                return
            }
        }
        if (quiere && !permitido) {
            marcarSwitchNotificaciones(false)
            cancelarNotificacionesCobro(silencioso = true)
        }
    }

    private fun initViews(v: View) {
        imgFotoPerfil = v.findViewById(R.id.imgFotoPerfil)
        tvNombreAdmin = v.findViewById(R.id.tvNombreAdmin)
        tvEmailAdmin = v.findViewById(R.id.tvEmailAdmin)
        btnEditarNombre = v.findViewById(R.id.btnEditarNombre)
        btnSelectorTema = v.findViewById(R.id.btnSelectorTema)
        tvTemaActual = v.findViewById(R.id.tvTemaActual)
        switchNotificaciones = v.findViewById(R.id.switchNotificaciones)
        btnCambiarPassword = v.findViewById(R.id.btnCambiarPassword)
        btnCambiarCuenta = v.findViewById(R.id.btnCambiarCuenta)
        btnCerrarSesion = v.findViewById(R.id.btnCerrarSesion)

        actualizarTextoTema(prefs.getString("modo_tema", "sistema") ?: "sistema")
        switchNotificaciones.isChecked =
            prefs.getBoolean(PREF_NOTIF, false) && notificacionesPermitidas()
    }

    private fun setupListeners() {
        btnSelectorTema.setOnClickListener { mostrarDialogoSeleccionTema() }
        switchNotificaciones.setOnCheckedChangeListener(notifListener)

        imgFotoPerfil.setOnClickListener { elegirFoto() }
        view?.findViewById<View>(R.id.btnCambiarFoto)?.setOnClickListener { elegirFoto() }
        btnEditarNombre.setOnClickListener { mostrarDialogoNombre() }
        btnCambiarPassword.setOnClickListener { mostrarDialogoPassword() }
        btnCambiarCuenta.setOnClickListener { cerrarSesionYRedirigir() }
        btnCerrarSesion.setOnClickListener { cerrarSesionYRedirigir() }
    }

    private fun mostrarDialogoSeleccionTema() {
        val opciones = arrayOf("Predeterminado del sistema", "Modo Claro", "Modo Oscuro")
        val modoActual = prefs.getString("modo_tema", "sistema")
        val seleccionInicial = when (modoActual) {
            "claro" -> 1
            "oscuro" -> 2
            else -> 0
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Seleccionar Tema")
            .setSingleChoiceItems(opciones, seleccionInicial) { dialog, which ->
                val nuevoModo = when (which) {
                    1 -> "claro"
                    2 -> "oscuro"
                    else -> "sistema"
                }
                prefs.edit().putString("modo_tema", nuevoModo).apply()
                actualizarTextoTema(nuevoModo)
                aplicarTema(nuevoModo)
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun actualizarTextoTema(modo: String) {
        tvTemaActual.text = when (modo) {
            "claro" -> "Modo Claro"
            "oscuro" -> "Modo Oscuro"
            else -> "Predeterminado del sistema"
        }
    }

    private fun aplicarTema(modo: String) {
        when (modo) {
            "claro" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            "oscuro" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collectLatest { state ->
                tvNombreAdmin.text = state.nombreAdmin
                tvEmailAdmin.text = state.emailAdmin
                mostrarFoto(state)
            }
        }
    }

    private fun mostrarFoto(state: AjustesUiState) {
        if (state.fotoVersion == fotoMostrada) return
        fotoMostrada = state.fotoVersion

        val bitmap = state.fotoPath?.let { BitmapFactory.decodeFile(it) }
        if (bitmap != null) {
            imgFotoPerfil.imageTintList = null
            imgFotoPerfil.setImageBitmap(bitmap)
        } else {
            imgFotoPerfil.setImageResource(android.R.drawable.ic_menu_myplaces)
            imgFotoPerfil.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), R.color.ps_text_secondary)
            )
        }
    }

    private fun elegirFoto() {
        seleccionarFoto.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun mostrarDialogoNombre() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_editar_nombre, null)
        val til = dialogView.findViewById<TextInputLayout>(R.id.tilNombre)
        val et = dialogView.findViewById<TextInputEditText>(R.id.etNombre)
        et.setText(tvNombreAdmin.text)
        et.setSelection(et.text?.length ?: 0)

        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.Theme_PrestSV_Dialog)
            .setView(dialogView)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar", null)
            .create()

        dialog.setOnShowListener {
            val btn = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            btn.setOnClickListener {
                til.error = null
                btn.isEnabled = false
                viewModel.cambiarNombre(et.text?.toString().orEmpty()) { error ->
                    if (error == null) {
                        dialog.dismiss()
                        toast("Nombre actualizado")
                    } else {
                        til.error = error
                        btn.isEnabled = true
                    }
                }
            }
        }
        dialog.show()
    }

    private fun mostrarDialogoPassword() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_cambiar_password, null)
        val etActual = dialogView.findViewById<TextInputEditText>(R.id.etPasswordActual)
        val etNueva = dialogView.findViewById<TextInputEditText>(R.id.etPasswordNueva)
        val etConfirmar = dialogView.findViewById<TextInputEditText>(R.id.etPasswordConfirmar)
        val tvError = dialogView.findViewById<TextView>(R.id.tvErrorPassword)

        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.Theme_PrestSV_Dialog)
            .setView(dialogView)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Cambiar", null)
            .create()

        dialog.setOnShowListener {
            val btn = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            btn.setOnClickListener {
                tvError.visibility = View.GONE
                btn.isEnabled = false
                viewModel.cambiarPassword(
                    etActual.text?.toString().orEmpty(),
                    etNueva.text?.toString().orEmpty(),
                    etConfirmar.text?.toString().orEmpty()
                ) { error ->
                    if (error == null) {
                        dialog.dismiss()
                        toast("Contraseña actualizada")
                    } else {
                        tvError.text = error
                        tvError.visibility = View.VISIBLE
                        btn.isEnabled = true
                    }
                }
            }
        }
        dialog.show()
    }

    private fun notificacionesPermitidas(): Boolean =
        NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()

    private fun activarNotificaciones() {
        if (notificacionesPermitidas()) {
            programarWorkerCobroDiario()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permiso = Manifest.permission.POST_NOTIFICATIONS
            if (shouldShowRequestPermissionRationale(permiso)) {
                mostrarExplicacionPermiso()
            } else {
                pedirPermisoNotificaciones.launch(permiso)
            }
        } else {
            marcarSwitchNotificaciones(false)
            mostrarDialogoAbrirAjustes()
        }
    }

    private fun mostrarExplicacionPermiso() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Permitir notificaciones")
            .setMessage("Necesitamos tu permiso para avisarte cada día cuando tengas cobros programados.")
            .setPositiveButton("Continuar") { _, _ ->
                pedirPermisoNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            .setNegativeButton("Ahora no") { _, _ -> marcarSwitchNotificaciones(false) }
            .setOnCancelListener { marcarSwitchNotificaciones(false) }
            .show()
    }

    private fun mostrarDialogoAbrirAjustes() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Notificaciones bloqueadas")
            .setMessage("Las notificaciones de PrestSV están bloqueadas. Actívalas en los ajustes del sistema para recibir los recordatorios de cobro.")
            .setPositiveButton("Abrir ajustes") { _, _ ->
                esperandoAjustesNotificaciones = true
                startActivity(intentAjustesNotificaciones())
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun intentAjustesNotificaciones(): Intent {
        val pkg = requireContext().packageName
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
        }
    }

    private fun marcarSwitchNotificaciones(valor: Boolean) {
        switchNotificaciones.setOnCheckedChangeListener(null)
        switchNotificaciones.isChecked = valor
        prefs.edit().putBoolean(PREF_NOTIF, valor).apply()
        switchNotificaciones.setOnCheckedChangeListener(notifListener)
    }

    private fun programarWorkerCobroDiario() {
        val workRequest = PeriodicWorkRequestBuilder<CobroNotificationWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(requireContext()).enqueueUniquePeriodicWork(
            "CobroDiarioWorker",
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
        toast("Notificaciones diarias de cobro activadas")
    }

    private fun cancelarNotificacionesCobro(silencioso: Boolean = false) {
        WorkManager.getInstance(requireContext()).cancelUniqueWork("CobroDiarioWorker")
        if (!silencioso) toast("Notificaciones de cobro desactivadas")
    }

    private fun cerrarSesionYRedirigir() {
        viewModel.cerrarSesion()
        SessionAndOfflineAuthManager.limpiarDatosLocalesAlCerrarSesion(requireContext())
        SessionAndOfflineAuthManager.isSessionActiveInRam = false

        val intent = Intent(requireContext(), LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
    }

    private fun toast(mensaje: String) {
        context?.let { Toast.makeText(it, mensaje, Toast.LENGTH_SHORT).show() }
    }

    private companion object {
        const val PREF_NOTIF = "notificaciones_activas"
    }
}