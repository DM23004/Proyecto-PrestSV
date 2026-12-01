package com.ues.prestsv.ajustes

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.ues.prestsv.R
import com.ues.prestsv.auth.LoginActivity
import com.ues.prestsv.dashboard.DashboardActivity
import com.ues.prestsv.notifications.AppNotificationItem
import com.ues.prestsv.notifications.AppNotificationsManager
import com.ues.prestsv.notifications.CobroNotificationWorker
import com.ues.prestsv.sync.ApiConnectionState
import com.ues.prestsv.sync.ApiStatus
import com.ues.prestsv.sync.CloudSyncWorker
import com.ues.prestsv.sync.OfflineSyncDatabase
import com.ues.prestsv.sync.PrestsvApiClient
import com.ues.prestsv.sync.SessionAndOfflineAuthManager
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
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
    private lateinit var btnCentroNotificaciones: View
    private lateinit var tvSubtextoCentroNotif: TextView
    private lateinit var tvBadgeContadorNotif: TextView
    private lateinit var btnCambiarPassword: View
    private lateinit var tvTituloPassword: TextView
    private lateinit var btnCambiarCuenta: View
    private lateinit var btnCerrarSesion: View

    private lateinit var prefs: SharedPreferences

    private var fotoMostrada = -1
    private var esperandoAjustesNotificaciones = false

    private var dialogUbicacion: androidx.appcompat.app.AlertDialog? = null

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
        prefs.edit { putBoolean(PREF_NOTIF, isChecked) }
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

        AppNotificationsManager.sincronizarNotificacionesDeCuenta(requireContext())

        viewLifecycleOwner.lifecycleScope.launch {
            AppNotificationsManager.notificacionesFlow.collectLatest { lista ->
                actualizarBadgeNotificacionesApp(lista)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            combine(
                OfflineSyncDatabase.pendientesCountFlow,
                PrestsvApiClient.estadoApi
            ) { pendientes, estadoApi ->
                Pair(pendientes, estadoApi)
            }.collectLatest { (pendientes, estadoApi) ->
                actualizarEstadoSincronizacionUI(pendientes, estadoApi)
            }
        }
    }

    private fun actualizarBadgeNotificacionesApp(lista: List<AppNotificationItem>) {
        val ctx = context ?: return
        val noLeidas = lista.count { !it.leida }
        val total = lista.size

        when {
            noLeidas > 0 -> {
                tvBadgeContadorNotif.visibility = View.VISIBLE
                tvBadgeContadorNotif.text = noLeidas.toString()
                tvBadgeContadorNotif.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvBadgeContadorNotif.setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
                tvSubtextoCentroNotif.text = if (noLeidas == 1) {
                    getString(R.string.ajustes_notif_sin_leer_una)
                } else {
                    getString(R.string.ajustes_notif_sin_leer_varias, noLeidas)
                }
            }
            total > 0 -> {
                tvBadgeContadorNotif.visibility = View.VISIBLE
                tvBadgeContadorNotif.text = total.toString()
                tvBadgeContadorNotif.setBackgroundResource(R.drawable.bg_chip)
                tvBadgeContadorNotif.setTextColor(ContextCompat.getColor(ctx, R.color.badge_role_text))
                tvSubtextoCentroNotif.text = getString(R.string.ajustes_notif_todas_leidas, total)
            }
            else -> {
                tvBadgeContadorNotif.visibility = View.GONE
                tvSubtextoCentroNotif.text = getString(R.string.ajustes_notif_sin_pendientes)
            }
        }
    }

    private fun actualizarEstadoSincronizacionUI(pendientes: Int, estadoApi: ApiConnectionState) {
        val viewRoot = view ?: return
        val tvSync = viewRoot.findViewById<TextView>(R.id.tvEstadoSincronizacionFooter) ?: return
        val tvSubtextoPassword = viewRoot.findViewById<TextView>(R.id.tvSubtextoPassword)
        val ctx = context ?: return
        val hayNet = SessionAndOfflineAuthManager.hayInternet(ctx)

        btnCambiarPassword.isEnabled = hayNet
        btnCambiarPassword.alpha = if (hayNet) 1.0f else 0.45f
        tvSubtextoPassword?.visibility = if (hayNet) View.GONE else View.VISIBLE

        when {
            !hayNet || estadoApi.status == ApiStatus.SIN_INTERNET -> {
                tvSync.text = getString(R.string.ajustes_sync_offline)
                tvSync.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvSync.setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
            }
            estadoApi.status == ApiStatus.ERROR_API -> {
                tvSync.text = getString(R.string.ajustes_sync_error_api)
                tvSync.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvSync.setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
            }
            estadoApi.status == ApiStatus.VERIFICANDO -> {
                tvSync.text = getString(R.string.ajustes_sync_verificando)
                tvSync.setBackgroundResource(R.drawable.bg_chip)
                tvSync.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            }
            pendientes > 0 -> {
                tvSync.text = getString(R.string.ajustes_sync_sincronizando, pendientes)
                tvSync.setBackgroundResource(R.drawable.bg_status_inactivo)
                tvSync.setTextColor(ContextCompat.getColor(ctx, R.color.badge_role_text))
            }
            else -> {
                tvSync.text = getString(R.string.ajustes_sync_en_linea)
                tvSync.setBackgroundResource(R.drawable.bg_status_al_dia)
                tvSync.setTextColor(ContextCompat.getColor(ctx, R.color.success_text))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        actualizarTextoOpcionPassword()
        context?.let { ctx ->
            AppNotificationsManager.sincronizarNotificacionesDeCuenta(ctx)
            viewLifecycleOwner.lifecycleScope.launch {
                PrestsvApiClient.verificarConexionApi(ctx)
            }
        }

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
        btnCentroNotificaciones = v.findViewById(R.id.btnCentroNotificaciones)
        tvSubtextoCentroNotif = v.findViewById(R.id.tvSubtextoCentroNotif)
        tvBadgeContadorNotif = v.findViewById(R.id.tvBadgeContadorNotif)
        btnCambiarPassword = v.findViewById(R.id.btnCambiarPassword)
        tvTituloPassword = v.findViewById(R.id.tvTituloPassword)
        btnCambiarCuenta = v.findViewById(R.id.btnCambiarCuenta)
        btnCerrarSesion = v.findViewById(R.id.btnCerrarSesion)

        actualizarTextoOpcionPassword()
        actualizarTextoTema(prefs.getString("modo_tema", "sistema") ?: "sistema")
        switchNotificaciones.isChecked =
            prefs.getBoolean(PREF_NOTIF, false) && notificacionesPermitidas()
    }

    private fun actualizarTextoOpcionPassword() {
        val currentUser = FirebaseAuth.getInstance().currentUser
        val proveedores = currentUser?.providerData?.map { it.providerId }.orEmpty()
        val esGoogleSinPassword = GoogleAuthProvider.PROVIDER_ID in proveedores &&
                EmailAuthProvider.PROVIDER_ID !in proveedores

        tvTituloPassword.text = if (esGoogleSinPassword) {
            "Asignar contraseña"
        } else {
            "Cambiar contraseña"
        }
    }

    private fun setupListeners() {
        btnSelectorTema.setOnClickListener { mostrarDialogoSeleccionTema() }
        switchNotificaciones.setOnCheckedChangeListener(notifListener)
        btnCentroNotificaciones.setOnClickListener { mostrarDialogoNotificacionesApp() }

        imgFotoPerfil.setOnClickListener { elegirFoto() }
        view?.findViewById<View>(R.id.btnCambiarFoto)?.setOnClickListener { elegirFoto() }
        btnEditarNombre.setOnClickListener { mostrarDialogoNombre() }

        btnCambiarPassword.setOnClickListener {
            if (!SessionAndOfflineAuthManager.hayInternet(requireContext())) {
                toast("El cambio o asignación de contraseña requiere conexión a internet.")
                return@setOnClickListener
            }

            val currentUser = FirebaseAuth.getInstance().currentUser
            val tienePasswordRegistrada = currentUser?.providerData?.any {
                it.providerId == EmailAuthProvider.PROVIDER_ID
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

        view?.findViewById<View>(R.id.btnUbicacionInstalaciones)?.setOnClickListener {
            mostrarDialogoUbicacionInstalaciones()
        }
    }

    private fun mostrarDialogoNotificacionesApp() {
        val ctx = requireContext()
        AppNotificationsManager.sincronizarNotificacionesDeCuenta(ctx)

        val viewDialog = layoutInflater.inflate(
            R.layout.dialog_notificaciones_app,
            view as? ViewGroup,
            false
        )
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setView(viewDialog)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val scrollView = viewDialog.findViewById<View>(R.id.scrollNotificacionesApp)
        val container = viewDialog.findViewById<LinearLayout>(R.id.containerNotificacionesApp)
        val layoutVacio = viewDialog.findViewById<View>(R.id.layoutSinNotificaciones)
        val layoutAccionesRapidas = viewDialog.findViewById<View>(R.id.layoutAccionesRapidasNotif)
        val tvBadgeEstadoModal = viewDialog.findViewById<TextView>(R.id.tvBadgeEstadoModalNotif)
        val btnMarcarTodas = viewDialog.findViewById<TextView>(R.id.btnMarcarTodasLeidas)
        val btnLimpiar = viewDialog.findViewById<TextView>(R.id.btnLimpiarNotificaciones)
        val btnCerrar = viewDialog.findViewById<MaterialButton>(R.id.btnCerrarNotificaciones)

        val expandidos = mutableSetOf<String>()

        fun renderizarLista() {
            TransitionManager.beginDelayedTransition(container)
            container.removeAllViews()
            val lista = AppNotificationsManager.notificacionesFlow.value
            val noLeidas = lista.count { !it.leida }

            if (noLeidas > 0) {
                tvBadgeEstadoModal.text = if (noLeidas == 1) {
                    getString(R.string.notif_badge_una_nueva)
                } else {
                    getString(R.string.notif_badge_varias_nuevas, noLeidas)
                }
                tvBadgeEstadoModal.setBackgroundResource(R.drawable.bg_status_en_mora)
                tvBadgeEstadoModal.setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
                btnMarcarTodas.visibility = View.VISIBLE
            } else {
                tvBadgeEstadoModal.text = getString(R.string.notif_badge_al_dia)
                tvBadgeEstadoModal.setBackgroundResource(R.drawable.bg_status_al_dia)
                tvBadgeEstadoModal.setTextColor(ContextCompat.getColor(ctx, R.color.success_text))
                btnMarcarTodas.visibility = View.INVISIBLE
            }

            if (lista.isEmpty()) {
                scrollView.visibility = View.GONE
                layoutVacio.visibility = View.VISIBLE
                layoutAccionesRapidas.visibility = View.INVISIBLE
                return
            }

            scrollView.visibility = View.VISIBLE
            layoutVacio.visibility = View.GONE
            layoutAccionesRapidas.visibility = View.VISIBLE

            lista.forEach { item ->
                val itemView = layoutInflater.inflate(R.layout.item_notificacion_app, container, false)
                val card = itemView.findViewById<MaterialCardView>(R.id.cardNotificacionItem)
                val puntoNoLeida = itemView.findViewById<View>(R.id.viewPuntoNoLeida)
                val tvTipo = itemView.findViewById<TextView>(R.id.tvTipoNotif)
                val tvFecha = itemView.findViewById<TextView>(R.id.tvFechaNotif)
                val tvExpandir = itemView.findViewById<TextView>(R.id.tvExpandirIndicator)
                val tvTitulo = itemView.findViewById<TextView>(R.id.tvTituloNotif)
                val tvMensaje = itemView.findViewById<TextView>(R.id.tvMensajeNotif)
                val layoutExpandido = itemView.findViewById<View>(R.id.layoutExpandidoNotif)
                val btnAccion = itemView.findViewById<MaterialButton>(R.id.btnAccionNotif)
                val btnToggleLeida = itemView.findViewById<TextView>(R.id.btnToggleLeidaNotif)
                val btnEliminar = itemView.findViewById<TextView>(R.id.btnEliminarNotif)

                val estaExpandida = item.id in expandidos

                if (!item.leida) {
                    puntoNoLeida.visibility = View.VISIBLE
                    card.strokeColor = ContextCompat.getColor(ctx, R.color.primary)
                    card.strokeWidth = (1.5f * resources.displayMetrics.density).toInt()
                    tvTitulo.setTypeface(null, Typeface.BOLD)
                    btnToggleLeida.text = getString(R.string.notif_marcar_leida)
                } else {
                    puntoNoLeida.visibility = View.GONE
                    card.strokeColor = ContextCompat.getColor(ctx, R.color.card_stroke)
                    card.strokeWidth = (1f * resources.displayMetrics.density).toInt()
                    tvTitulo.setTypeface(null, Typeface.NORMAL)
                    btnToggleLeida.text = getString(R.string.notif_marcar_no_leida)
                }

                tvTipo.text = item.tipo
                when (item.tipo) {
                    "SEGURIDAD" -> {
                        tvTipo.setBackgroundResource(R.drawable.bg_status_en_mora)
                        tvTipo.setTextColor(ContextCompat.getColor(ctx, R.color.error_text))
                    }
                    "NOVEDAD" -> {
                        tvTipo.setBackgroundResource(R.drawable.bg_status_al_dia)
                        tvTipo.setTextColor(ContextCompat.getColor(ctx, R.color.success_text))
                    }
                    else -> {
                        tvTipo.setBackgroundResource(R.drawable.bg_chip)
                        tvTipo.setTextColor(ContextCompat.getColor(ctx, R.color.badge_role_text))
                    }
                }

                tvFecha.text = DateUtils.getRelativeTimeSpanString(
                    item.fechaMillis,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS
                )
                tvTitulo.text = item.titulo
                tvMensaje.text = item.mensaje

                if (estaExpandida) {
                    tvMensaje.visibility = View.VISIBLE
                    layoutExpandido.visibility = View.VISIBLE
                    tvExpandir.text = "⌃"
                } else {
                    tvMensaje.visibility = View.GONE
                    layoutExpandido.visibility = View.GONE
                    tvExpandir.text = "⌄"
                }

                if (!item.accionTipo.isNullOrBlank()) {
                    btnAccion.visibility = View.VISIBLE
                    btnAccion.text = item.textoAccion ?: getString(R.string.notif_accion_revisar)
                    btnAccion.setOnClickListener {
                        AppNotificationsManager.marcarComoLeida(ctx, item.id, true)
                        dialog.dismiss()
                        if (item.accionTipo == AppNotificationsManager.ACCION_ASIGNAR_PASSWORD_GOOGLE) {
                            if (!SessionAndOfflineAuthManager.hayInternet(ctx)) {
                                toast("Conéctate a internet para asignar una contraseña a tu cuenta.")
                            } else {
                                mostrarDialogoCrearPasswordGoogle()
                            }
                        }
                    }
                } else {
                    btnAccion.visibility = View.GONE
                }

                card.setOnClickListener {
                    if (item.id in expandidos) {
                        expandidos.remove(item.id)
                    } else {
                        expandidos.add(item.id)
                    }
                    renderizarLista()
                }

                btnToggleLeida.setOnClickListener {
                    AppNotificationsManager.marcarComoLeida(ctx, item.id, !item.leida)
                    renderizarLista()
                }

                btnEliminar.setOnClickListener {
                    expandidos.remove(item.id)
                    AppNotificationsManager.eliminarNotificacion(ctx, item.id)
                    renderizarLista()
                }

                container.addView(itemView)
            }
        }

        renderizarLista()

        btnMarcarTodas.setOnClickListener {
            AppNotificationsManager.marcarTodasComoLeidas(ctx)
            renderizarLista()
            toast("Todas marcadas como leídas")
        }

        btnLimpiar.setOnClickListener {
            expandidos.clear()
            AppNotificationsManager.limpiarTodas(ctx)
            renderizarLista()
            toast("Notificaciones eliminadas")
        }

        btnCerrar.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun verificarEstadoApiRest() {
        val ctx = context ?: return
        val offlineDb = OfflineSyncDatabase.getInstance(ctx)
        val pendientes = offlineDb.contarTotalPendientes()
        val hayNet = SessionAndOfflineAuthManager.hayInternet(ctx)

        if (!hayNet) {
            PrestsvApiClient.marcarSinInternet()
            toast("Modo Offline activo: operando con base local Room ($pendientes pendiente(s))")
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val estado = PrestsvApiClient.verificarConexionApi(ctx, force = true)
            if (estado.status == ApiStatus.ONLINE) {
                if (pendientes > 0) {
                    CloudSyncWorker.encolarSincronizacionInmediata(ctx)
                    toast("${estado.mensaje} · Sincronizando $pendientes registro(s)...")
                } else {
                    toast("${estado.mensaje} · Base de datos sincronizada")
                }
            } else {
                Toast.makeText(
                    ctx,
                    "${estado.mensaje} · Respaldo local Room activo.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun mostrarDialogoCambiarCuenta() {
        val ctx = requireContext()
        val cuentasGuardadas = SessionAndOfflineAuthManager.obtenerListaCuentasGuardadas(ctx)
        val cuentaActiva = SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(ctx)
        val hayNet = SessionAndOfflineAuthManager.hayInternet(ctx)
        val limiteAlcanzado = cuentasGuardadas.size >= 3

        val bottomSheetDialog = BottomSheetDialog(ctx)
        val viewDialog = layoutInflater.inflate(
            R.layout.dialog_cambiar_cuenta,
            view as? ViewGroup,
            false
        )
        bottomSheetDialog.setContentView(viewDialog)

        val tvContador = viewDialog.findViewById<TextView>(R.id.tvContadorCuentasDialog)
        val containerCuentas = viewDialog.findViewById<LinearLayout>(R.id.containerCuentas)
        val btnAgregar = viewDialog.findViewById<View>(R.id.btnAgregarCuentaDialog)
        val tvTituloAgregar = viewDialog.findViewById<TextView>(R.id.tvTituloAgregarCuenta)
        val tvSubtextoAgregar = viewDialog.findViewById<TextView>(R.id.tvSubtextoAgregarCuenta)
        val tvBadgeReqInternet = viewDialog.findViewById<TextView>(R.id.tvBadgeReqInternet)

        tvContador.text = getString(R.string.cuentas_contador, cuentasGuardadas.size, 3)

        val colorPrimary = ContextCompat.getColor(ctx, R.color.primary)
        val colorStrokeDefault = ContextCompat.getColor(ctx, R.color.card_stroke)

        cuentasGuardadas.forEach { cuenta ->
            val itemCuentaView = layoutInflater.inflate(R.layout.item_cuenta_guardada, containerCuentas, false)
            val cardCuenta = itemCuentaView.findViewById<MaterialCardView>(R.id.cardCuentaItem)
            val tvNombre = itemCuentaView.findViewById<TextView>(R.id.tvNombreCuentaItem)
            val tvEmail = itemCuentaView.findViewById<TextView>(R.id.tvEmailCuentaItem)
            val badgeActiva = itemCuentaView.findViewById<TextView>(R.id.badgeCuentaActiva)
            val tvChevron = itemCuentaView.findViewById<TextView>(R.id.tvChevronCuentaItem)
            val imgAvatar = itemCuentaView.findViewById<ShapeableImageView>(R.id.imgAvatarCuenta)

            tvNombre.text = cuenta.nombre
            tvEmail.text = cuenta.email

            val esActiva = cuenta.email.equals(cuentaActiva?.email, ignoreCase = true)
            if (esActiva) {
                cardCuenta.strokeColor = colorPrimary
                badgeActiva.visibility = View.VISIBLE
                tvChevron.visibility = View.GONE
            } else {
                cardCuenta.strokeColor = colorStrokeDefault
                badgeActiva.visibility = View.GONE
                tvChevron.visibility = View.VISIBLE
            }

            val fotoPath = SessionAndOfflineAuthManager.obtenerRutaFotoLocal(ctx, cuenta.email)
            val bitmap = fotoPath?.let { BitmapFactory.decodeFile(it) }
            if (bitmap != null) {
                imgAvatar.scaleType = ImageView.ScaleType.CENTER_CROP
                imgAvatar.imageTintList = null
                imgAvatar.setImageBitmap(bitmap)
            } else {
                imgAvatar.scaleType = ImageView.ScaleType.CENTER
                imgAvatar.setImageResource(R.drawable.ic_user_avatar)
                imgAvatar.imageTintList = ColorStateList.valueOf(colorPrimary)
            }

            cardCuenta.setOnClickListener {
                bottomSheetDialog.dismiss()
                if (esActiva) {
                    toast("Ya estás usando esta cuenta")
                    return@setOnClickListener
                }
                viewModel.cambiarCuentaActiva(cuenta) {
                    toast("Cuenta cambiada a ${cuenta.nombre}")
                    val intent = Intent(ctx, DashboardActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                }
            }

            containerCuentas.addView(itemCuentaView)
        }

        when {
            limiteAlcanzado -> {
                tvTituloAgregar.text = getString(R.string.cuentas_limite_titulo)
                tvSubtextoAgregar.text = getString(R.string.cuentas_limite_subtitulo)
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
        val dialogView = layoutInflater.inflate(
            R.layout.dialog_seleccionar_tema,
            view as? ViewGroup,
            false
        )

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
            prefs.edit { putString("modo_tema", nuevoModo) }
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
            "claro" -> getString(R.string.tema_claro)
            "oscuro" -> getString(R.string.tema_oscuro)
            else -> getString(R.string.tema_sistema)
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
            imgFotoPerfil.scaleType = ImageView.ScaleType.CENTER_CROP
            imgFotoPerfil.imageTintList = null
            imgFotoPerfil.setImageBitmap(bitmap)
        } else {
            imgFotoPerfil.scaleType = ImageView.ScaleType.CENTER
            imgFotoPerfil.setImageResource(R.drawable.ic_user_avatar)
            imgFotoPerfil.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), R.color.primary)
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

        val dialogView = layoutInflater.inflate(
            R.layout.dialog_opciones_foto,
            view as? ViewGroup,
            false
        )
        val imgPreview = dialogView.findViewById<ShapeableImageView>(R.id.imgPreviewFotoDialog)
        val cardCambiar = dialogView.findViewById<View>(R.id.cardOpcionCambiarFoto)
        val cardEliminar = dialogView.findViewById<View>(R.id.cardOpcionEliminarFoto)
        val btnCancelar = dialogView.findViewById<View>(R.id.btnCancelarOpcionesFoto)

        BitmapFactory.decodeFile(rutaActual)?.let { bmp ->
            imgPreview.scaleType = ImageView.ScaleType.CENTER_CROP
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
        val dialogView = layoutInflater.inflate(
            R.layout.dialog_editar_nombre,
            view as? ViewGroup,
            false
        )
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
        val dialogView = layoutInflater.inflate(
            R.layout.dialog_cambiar_password,
            view as? ViewGroup,
            false
        )
        val etActual = dialogView.findViewById<TextInputEditText>(R.id.etPasswordActual)
        val etNueva = dialogView.findViewById<TextInputEditText>(R.id.etPasswordNueva)
        val etConfirmar = dialogView.findViewById<TextInputEditText>(R.id.etPasswordConfirmar)
        val tvError = dialogView.findViewById<TextView>(R.id.tvErrorPassword)
        val btnCancelar = dialogView.findViewById<MaterialButton>(R.id.btnCancelarPassword)
        val btnGuardar = dialogView.findViewById<MaterialButton>(R.id.btnGuardarPassword)

        btnGuardar.text = getString(R.string.password_btn_cambiar)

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
        val dialogView = layoutInflater.inflate(
            R.layout.dialog_cambiar_password,
            view as? ViewGroup,
            false
        )
        val tvTitulo = dialogView.findViewById<TextView>(R.id.tvTituloDialogPassword)
        val tvSubtitulo = dialogView.findViewById<TextView>(R.id.tvSubtituloDialogPassword)
        val tilActual = dialogView.findViewById<TextInputLayout>(R.id.tilPasswordActual)
        val etActual = dialogView.findViewById<TextInputEditText>(R.id.etPasswordActual)
        val etNueva = dialogView.findViewById<TextInputEditText>(R.id.etPasswordNueva)
        val etConfirmar = dialogView.findViewById<TextInputEditText>(R.id.etPasswordConfirmar)
        val tvError = dialogView.findViewById<TextView>(R.id.tvErrorPassword)
        val btnCancelar = dialogView.findViewById<MaterialButton>(R.id.btnCancelarPassword)
        val btnGuardar = dialogView.findViewById<MaterialButton>(R.id.btnGuardarPassword)

        tvTitulo.text = getString(R.string.password_offline_titulo)
        tvSubtitulo.text = getString(R.string.password_offline_subtitulo)
        tilActual.visibility = View.GONE
        etActual.setText(R.string.google_auth_dummy_password)
        btnGuardar.text = getString(R.string.password_offline_btn_crear)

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
                    actualizarTextoOpcionPassword()
                    context?.let { AppNotificationsManager.sincronizarNotificacionesDeCuenta(it) }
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

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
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
        prefs.edit { putBoolean(PREF_NOTIF, valor) }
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

    private fun mostrarDialogoUbicacionInstalaciones() {
        if (dialogUbicacion?.isShowing == true) return

        val ctx = context ?: return
        val dialogView = layoutInflater.inflate(
            R.layout.dialog_ubicacion_instalaciones,
            view as? ViewGroup,
            false
        )

        val mapView = dialogView.findViewById<com.google.android.gms.maps.MapView>(R.id.mapViewInstalaciones)
        val btnCerrar = dialogView.findViewById<MaterialButton>(R.id.btnCerrarMapa)
        val btnComoLlegar = dialogView.findViewById<MaterialButton>(R.id.btnAbrirGoogleMapsExterno)

        // Coordenadas de referencia: Paseo General Escalón, San Salvador
        val latitud = 13.7013
        val longitud = -89.2244
        val ubicacionOficina = com.google.android.gms.maps.model.LatLng(latitud, longitud)

        mapView.onCreate(null)
        mapView.onResume()
        mapView.getMapAsync { googleMap ->
            googleMap.uiSettings.isZoomControlsEnabled = true
            googleMap.addMarker(
                com.google.android.gms.maps.model.MarkerOptions()
                    .position(ubicacionOficina)
                    .title("PrestSV - Oficina Central")
                    .snippet("Paseo General Escalón #3550")
            )?.showInfoWindow()
            googleMap.moveCamera(
                com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(ubicacionOficina, 16f)
            )
        }

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setView(dialogView)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        dialog.setOnDismissListener {
            mapView.onPause()
            mapView.onDestroy()
            dialogUbicacion = null
        }

        btnCerrar.setOnClickListener { dialog.dismiss() }

        btnComoLlegar.setOnClickListener {
            val geoUri = Uri.parse("geo:$latitud,$longitud?q=$latitud,$longitud(PrestSV+Oficina+Central)")
            val mapIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                setPackage("com.google.android.apps.maps")
            }
            if (mapIntent.resolveActivity(ctx.packageManager) != null) {
                startActivity(mapIntent)
            } else {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.google.com/maps/search/?api=1&query=$latitud,$longitud")
                    )
                )
            }
        }

        dialogUbicacion = dialog
        dialog.show()
    }

    private fun toast(mensaje: String) {
        context?.let { Toast.makeText(it, mensaje, Toast.LENGTH_SHORT).show() }
    }

    private companion object {
        const val PREF_NOTIF = "notificaciones_activas"
    }

    override fun onDestroyView() {
        dialogUbicacion?.dismiss()
        dialogUbicacion = null
        super.onDestroyView()
    }
}