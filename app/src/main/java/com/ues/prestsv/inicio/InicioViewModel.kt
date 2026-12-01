package com.ues.prestsv.inicio

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.dataconnect.*
import com.ues.prestsv.dataconnect.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.ceil

class InicioViewModel : ViewModel() {

    private val _uiState = MutableLiveData<InicioUiState>()
    val uiState: LiveData<InicioUiState> get() = _uiState

    private val auth = FirebaseAuth.getInstance()
    private val connector = PrestsvConnector.instance

    private var todosLosPrestamos: MutableList<PrestamoReciente> = mutableListOf()
    private var paginaActual = 1
    private val itemsPorPagina = 10
    private var ordenActual = "Más recientes"

    private val formatoFecha = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("es", "ES"))

    fun cargarDatosDashboard() {
        val currentUser = auth.currentUser ?: return
        _uiState.value = (_uiState.value ?: InicioUiState()).copy(isLoading = true)

        viewModelScope.launch {
            try {
                // 1. Obtener el UUID del administrador
                val userQuery = connector.getUserByUid.ref(uid = currentUser.uid).execute()
                val usuarioDb = userQuery.data.users.firstOrNull()

                if (usuarioDb == null) {
                    _uiState.value = InicioUiState(isLoading = false)
                    return@launch
                }

                // 2. Consultar los préstamos en Data Connect
                val prestamosResponse = connector.getPrestamosDashboard.ref(adminId = usuarioDb.id).execute()
                val listaPrestamos = prestamosResponse.data.prestamos

                var totalIngresos = 0.0
                var conteoAlDia = 0
                var conteoMora = 0
                todosLosPrestamos.clear()

                for (p in listaPrestamos) {
                    val monto = p.montoTotal
                    val estadoUpper = p.estado.trim().uppercase()
                    val esMora = estadoUpper == "EN_MORA" || estadoUpper == "EN MORA"

                    totalIngresos += monto
                    if (esMora) conteoMora++ else conteoAlDia++

                    val fechaTexto = try {
                        formatoFecha.format(p.fechaInicio.toDate())
                    } catch (_: Exception) {
                        "Reciente"
                    }

                    todosLosPrestamos.add(
                        PrestamoReciente(
                            id = p.id.toString(),
                            clienteNombre = p.cliente.nombreCompleto,
                            fecha = fechaTexto,
                            monto = monto,
                            enMora = esMora
                        )
                    )
                }

                val total = conteoAlDia + conteoMora
                val pctAlDia = if (total > 0) (conteoAlDia * 100) / total else 0
                val pctMora = if (total > 0) (conteoMora * 100) / total else 0

                ordenarYActualizarPagina(
                    ingresos = totalIngresos,
                    pctAlDia = pctAlDia,
                    pctMora = pctMora
                )

            } catch (_: Exception) {
                _uiState.value = InicioUiState(
                    ingresosMes = 0.0,
                    porcentajeAlDia = 0,
                    porcentajeMora = 0,
                    isLoading = false
                )
            }
        }
    }

    fun cambiarPagina(nuevaPagina: Int) {
        val totalPaginas = ceil(todosLosPrestamos.size.toDouble() / itemsPorPagina).toInt().coerceAtLeast(1)
        if (nuevaPagina in 1..totalPaginas) {
            paginaActual = nuevaPagina
            actualizarEstadoPaginado()
        }
    }

    fun aplicarOrden(criterio: String) {
        ordenActual = criterio
        when (criterio) {
            "Más recientes" -> todosLosPrestamos.reverse()
            "Más antiguos" -> todosLosPrestamos.sortBy { it.fecha }
            "Mayor monto" -> todosLosPrestamos.sortByDescending { it.monto }
        }
        paginaActual = 1
        actualizarEstadoPaginado()
    }

    private fun ordenarYActualizarPagina(ingresos: Double, pctAlDia: Int, pctMora: Int) {
        aplicarOrden(ordenActual)
        val estadoPrevio = _uiState.value ?: InicioUiState()
        _uiState.value = estadoPrevio.copy(
            ingresosMes = ingresos,
            porcentajeAlDia = pctAlDia,
            porcentajeMora = pctMora,
            isLoading = false
        )
    }

    private fun actualizarEstadoPaginado() {
        val total = todosLosPrestamos.size
        val totalPaginas = ceil(total.toDouble() / itemsPorPagina).toInt().coerceAtLeast(1)

        val inicio = (paginaActual - 1) * itemsPorPagina
        val fin = (inicio + itemsPorPagina).coerceAtMost(total)

        val sublista = if (total > 0 && inicio < total) {
            todosLosPrestamos.subList(inicio, fin)
        } else {
            emptyList()
        }

        val estadoActual = _uiState.value ?: InicioUiState()
        _uiState.value = estadoActual.copy(
            prestamosRecientesPagina = sublista,
            totalPrestamos = total,
            paginaActual = paginaActual,
            totalPaginas = totalPaginas,
            rangoInicio = if (total > 0) inicio + 1 else 0,
            rangoFin = fin
        )
    }
}