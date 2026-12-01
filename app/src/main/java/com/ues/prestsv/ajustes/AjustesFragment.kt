package com.ues.prestsv.ajustes

import android.Manifest
import android.content.Context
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
import android.widget.LinearLayout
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
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.ues.prestsv.R
import com.ues.prestsv.auth.LoginActivity
import com.ues.prestsv.notifications.CobroNotificationWorker
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PrestsvApiClient
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

        viewLifecycleOwner.lifecycleScope.launch {
            OfflineSyncDatabase.pendientesCountFlow.collectLatest { pendientes ->
                actualizarEstadoSincronizacionUI(pendientes)
            }
        }
    }

    private fun actualizarEstadoSincronizacionUI(pendientes: Int) {
        val viewRoot = view ?: return
        val tvSync = viewRoot.findViewById<TextView>(R.id.tvEstadoSincronizacionFooter) ?: return
        val tvSubtextoPassword = viewRoot.findViewById<TextView>(R.id.tvSubtextoPassword)
        val ctx = context ?: return
        val hayNet = SessionAndOfflineAuthManager.hayInternet(ctx)

        btnCambiarPassword.isEnabled = hayNet
        btnCambiarPassword.alpha = if (hayNet) 1.0f else 0.45f
        tvSubtextoPassword?.visibility = if (hayNet) View.GONE else View.VISIBLE

        when {
            !hayNet -> {
                tvSync.text = "● Modo Offline (Sin conexión)"
                tvSync.setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
            }
            pendientes > 0 -> {
                tvSync.text = "↻ Sincronizando $pendientes registro(s)..."
                tvSync.setTextColor(ContextCompat.getColor(ctx, R.color.badge_role_text))
            }
            else -> {
                tvSync.text = "● Sincronizado Cloud API REST - En Línea"
                tvSync.setTextColor(ContextCompat.getColor(ctx, R.color.success_text))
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

        btnCambiarPassword.setOnClickListener {
            if (!SessionAndOfflineAuthManager.hayInternet(requireContext())) {
                toast("El cambio o asignación de contraseña requiere conexión a internet.")
                return@setOnClickListener
            }

            val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            val tienePasswordRegistrada = currentUser?.providerData?.any {
                it.providerId == com.google.firebase.auth.EmailAuthProvider.PROVIDER_ID
            } == true

            if (!tienePasswordRegistrada && currentUser != null) {
                mostrarDialogoCrearPasswordGoogle()
            } else {
                mostrarDialogoPassword()
            }
        }

        btnCambiarCuenta.setOnClickListener { mostrarDialogoCambiarCuenta() }
        btnCerrarSesion.setOnClickListener { cerrarSesionYRedirigir() }

        view?.findViewById<TextView>(R.id.tvEstadoSincronizacionFooter)?.setOnClickListener {
            verificarEstadoApiRest()
        }
    }

    private fun verificarEstadoApiRest() {
        val ctx = context ?: return
        val offlineDb = OfflineSyncDatabase.getInstance(ctx)
        val pendientes = offlineDb.contarTotalPendientes()
        val hayNet = SessionAndOfflineAuthManager.hayInternet(ctx)

        if (!hayNet) {
            toast("Modo Offline activo: operando con base local Room ($pendientes pendiente(s))")
            return
        }

        if (pendientes > 0) {
            CloudSyncWorker.encolarSincronizacionInmediata(ctx)
            toast("Sincronizando $pendientes registro(s) con API REST en AWS EC2...")
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val inicio = System.currentTimeMillis()
            val ok = withContext(Dispatchers.IO) {
                try {
                    PrestsvApiClient.api.getMe()
                    true
                } catch (_: Exception) {
                    false
                }
            }
            val latencia = (System.currentTimeMillis() - inicio).coerceAtLeast(1L)
            if (ok) {
                toast("API REST AWS EC2 operativa (${latencia} ms) · Base de datos sincronizada")
            } else {
                toast("Conectado a internet · Respaldo local Room activo")
            }
        }
    }

    private fun mostrarDialogoCambiarCuenta() {
        val ctx = requireContext()
        val cuentasGuardadas = SessionAndOfflineAuthManager.obtenerListaCuentasGuardadas(ctx)
        val cuentaActiva = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val hayNet = SessionAndOfflineAuthManager.hayInternet(ctx)
        val limiteAlcanzado = cuentasGuardadas.size >= 3

        val bottomSheetDialog = com.google.android.material.bottomsheet.BottomSheetDialog(ctx)
        val viewDialog = layoutInflater.inflate(R.layout.dialog_cambiar_cuenta, null)
        bottomSheetDialog.setContentView(viewDialog)

        val tvContador = viewDialog.findViewById<TextView>(R.id.tvContadorCuentasDialog)
        val containerCuentas = viewDialog.findViewById<LinearLayout>(R.id.containerCuentas)
        val btnAgregar = viewDialog.findViewById<View>(R.id.btnAgregarCuentaDialog)
        val tvTituloAgregar = viewDialog.findViewById<TextView>(R.id.tvTituloAgregarCuenta)
        val tvSubtextoAgregar = viewDialog.findViewById<TextView>(R.id.tvSubtextoAgregarCuenta)
        val tvBadgeReqInternet = viewDialog.findViewById<TextView>(R.id.tvBadgeReqInternet)

        tvContador.text = "${cuentasGuardadas.size} / 3"

        cuentasGuardadas.forEach { cuenta ->
            val itemCuentaView = layoutInflater.inflate(R.layout.item_cuenta_guardada, containerCuentas, false)
            val tvNombre = itemCuentaView.findViewById<TextView>(R.id.tvNombreCuentaItem)
            val tvEmail = itemCuentaView.findViewById<TextView>(R.id.tvEmailCuentaItem)
            val badgeActiva = itemCuentaView.findViewById<TextView>(R.id.badgeCuentaActiva)
            val imgAvatar = itemCuentaView.findViewById<ShapeableImageView>(R.id.imgAvatarCuenta)

            tvNombre.text = cuenta.nombre
            tvEmail.text = cuenta.email

            val esActiva = cuenta.email.equals(cuentaActiva?.email, ignoreCase = true)
            if (esActiva) {
                badgeActiva.visibility = View.VISIBLE
            }

            val fotoPath = SessionAndOfflineAuthManager.obtenerRutaFotoLocal(ctx, cuenta.email)
            val bitmap = fotoPath?.let { BitmapFactory.decodeFile(it) }
            if (bitmap != null) {
                imgAvatar.imageTintList = null
                imgAvatar.setImageBitmap(bitmap)
            }

            itemCuentaView.setOnClickListener {
                bottomSheetDialog.dismiss()
                if (esActiva) {
                    toast("Ya estás usando esta cuenta")
                    return@setOnClickListener
                }
                viewModel.cambiarCuentaActiva(cuenta) {
                    toast("Cuenta cambiada a ${cuenta.nombre}")
                    val intent = Intent(ctx, com.ues.prestsv.dashboard.DashboardActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                }
            }

            containerCuentas.addView(itemCuentaView)
        }

        when {
            limiteAlcanzado -> {
                tvTituloAgregar.text = "Límite máximo alcanzado"
                tvSubtextoAgregar.text = "No puedes registrar más de 3 cuentas en este dispositivo"
                btnAgregar.alpha = 0.5f
                tvBadgeReqInternet.visibility = View.GONE
            }
            !hayNet -> {
                tvBadgeReqInternet.visibility = View.VISIBLE
                btnAgregar.alpha = 0.7f
            }
            else -> {
                tvBadgeReqInternet.visibility = View.GONE
                btnAgregar.alpha = 1.0f
            }
        }

        btnAgregar.setOnClickListener {
            if (limiteAlcanzado) {
                toast("Has alcanzado el límite máximo de 3 cuentas.")
                return@setOnClickListener
            }
            if (!hayNet) {
                toast("Para agregar una nueva cuenta debes conectarte a internet.")
                return@setOnClickListener
            }
            bottomSheetDialog.dismiss()
            cerrarSesionYRedirigir()
        }

        bottomSheetDialog.show()
    }

    private fun mostrarDialogoSeleccionTema() {
        val ctx = requireContext()
        val dialogView = layoutInflater.inflate(R.layout.dialog_seleccionar_tema, null)

        val cardSistema = dialogView.findViewById<MaterialCardView>(R.id.cardTemaSistema)
        val cardClaro = dialogView.findViewById<MaterialCardView>(R.id.cardTemaClaro)
        val cardOscuro = dialogView.findViewById<MaterialCardView>(R.id.cardTemaOscuro)

        val badgeSistema = dialogView.findViewById<View>(R.id.badgeCheckSistema)
        val badgeClaro = dialogView.findViewById<View>(R.id.badgeCheckClaro)
        val badgeOscuro = dialogView.findViewById<View>(R.id.badgeCheckOscuro)
        val btnCancelar = dialogView.findViewById<View>(R.id.btnCancelarTema)

        val modoActual = prefs.getString("modo_tema", "sistema") ?: "sistema"
        val colorPrimary = ContextCompat.getColor(ctx, R.color.primary)

        when (modoActual) {
            "claro" -> {
                badgeClaro.visibility = View.VISIBLE
                cardClaro.strokeColor = colorPrimary
            }
            "oscuro" -> {
                badgeOscuro.visibility = View.VISIBLE
                cardOscuro.strokeColor = colorPrimary
            }
            else -> {
                badgeSistema.visibility = View.VISIBLE
                cardSistema.strokeColor = colorPrimary
            }
        }

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setView(dialogView)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val seleccionar = { nuevoModo: String ->
            prefs.edit().putString("modo_tema", nuevoModo).apply()
            actualizarTextoTema(nuevoModo)
            dialog.dismiss()
            aplicarTema(nuevoModo)
        }

        cardSistema.setOnClickListener { seleccionar("sistema") }
        cardClaro.setOnClickListener { seleccionar("claro") }
        cardOscuro.setOnClickListener { seleccionar("oscuro") }
        btnCancelar.setOnClickListener { dialog.dismiss() }

        dialog.show()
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
        val rutaActual = viewModel.uiState.value.fotoPath
        if (rutaActual.isNullOrBlank()) {
            seleccionarFoto.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
            return
        }

        val dialogView = layoutInflater.inflate(R.layout.dialog_opciones_foto, null)
        val imgPreview = dialogView.findViewById<ShapeableImageView>(R.id.imgPreviewFotoDialog)
        val cardCambiar = dialogView.findViewById<View>(R.id.cardOpcionCambiarFoto)
        val cardEliminar = dialogView.findViewById<View>(R.id.cardOpcionEliminarFoto)
        val btnCancelar = dialogView.findViewById<View>(R.id.btnCancelarOpcionesFoto)

        BitmapFactory.decodeFile(rutaActual)?.let { bmp ->
            imgPreview.imageTintList = null
            imgPreview.setImageBitmap(bmp)
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        cardCambiar.setOnClickListener {
            dialog.dismiss()
            seleccionarFoto.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        cardEliminar.setOnClickListener {
            dialog.dismiss()
            viewModel.eliminarFoto { error ->
                toast(error ?: "Foto de perfil eliminada")
            }
        }

        btnCancelar.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun mostrarDialogoNombre() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_editar_nombre, null)
        val til = dialogView.findViewById<TextInputLayout>(R.id.tilNombre)
        val et = dialogView.findViewById<TextInputEditText>(R.id.etNombre)
        val btnCancelar = dialogView.findViewById<MaterialButton>(R.id.btnCancelarNombre)
        val btnGuardar = dialogView.findViewById<MaterialButton>(R.id.btnGuardarNombre)

        et.setText(tvNombreAdmin.text)
        et.setSelection(et.text?.length ?: 0)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnCancelar.setOnClickListener { dialog.dismiss() }

        btnGuardar.setOnClickListener {
            til.error = null
            btnGuardar.isEnabled = false
            val nuevoNombreText = et.text?.toString().orEmpty()
            viewModel.cambiarNombre(nuevoNombreText) { error ->
                if (error == null) {
                    dialog.dismiss()
                    val msg = if (SessionAndOfflineAuthManager.hayInternet(requireContext())) {
                        "Nombre actualizado"
                    } else {
                        "Nombre actualizado en tu dispositivo"
                    }
                    toast(msg)
                } else {
                    til.error = error
                    btnGuardar.isEnabled = true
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
        val btnCancelar = dialogView.findViewById<MaterialButton>(R.id.btnCancelarPassword)
        val btnGuardar = dialogView.findViewById<MaterialButton>(R.id.btnGuardarPassword)

        btnGuardar.text = "Cambiar"

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnCancelar.setOnClickListener { dialog.dismiss() }

        btnGuardar.setOnClickListener {
            tvError.visibility = View.GONE
            btnGuardar.isEnabled = false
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
                    btnGuardar.isEnabled = true
                }
            }
        }

        dialog.show()
    }

    private fun mostrarDialogoCrearPasswordGoogle() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_cambiar_password, null)
        val tvTitulo = dialogView.findViewById<TextView>(R.id.tvTituloDialogPassword)
        val tvSubtitulo = dialogView.findViewById<TextView>(R.id.tvSubtituloDialogPassword)
        val tilActual = dialogView.findViewById<TextInputLayout>(R.id.tilPasswordActual)
        val etActual = dialogView.findViewById<TextInputEditText>(R.id.etPasswordActual)
        val etNueva = dialogView.findViewById<TextInputEditText>(R.id.etPasswordNueva)
        val etConfirmar = dialogView.findViewById<TextInputEditText>(R.id.etPasswordConfirmar)
        val tvError = dialogView.findViewById<TextView>(R.id.tvErrorPassword)
        val btnCancelar = dialogView.findViewById<MaterialButton>(R.id.btnCancelarPassword)
        val btnGuardar = dialogView.findViewById<MaterialButton>(R.id.btnGuardarPassword)

        tvTitulo.text = "Contraseña Offline"
        tvSubtitulo.text = "Asigna una clave para entrar sin internet"
        tilActual.visibility = View.GONE
        etActual.setText("GoogleAuthNoPasswordReq")
        btnGuardar.text = "Crear Clave"

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnCancelar.setOnClickListener { dialog.dismiss() }

        btnGuardar.setOnClickListener {
            tvError.visibility = View.GONE
            btnGuardar.isEnabled = false
            viewModel.establecerPasswordCuentaGoogle(
                etNueva.text?.toString().orEmpty(),
                etConfirmar.text?.toString().orEmpty()
            ) { error ->
                if (error == null) {
                    dialog.dismiss()
                    toast("¡Contraseña creada! Ahora puedes usarla para entrar en Modo Offline.")
                } else {
                    tvError.text = error
                    tvError.visibility = View.VISIBLE
                    btnGuardar.isEnabled = true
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