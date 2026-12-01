package com.ues.prestsv.sync

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.ues.prestsv.pagos.PagoHistorialItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

// ============================================================================
// 1. ENTIDADES ROOM (@Entity) - DATOS MAESTROS Y TRANSACCIONALES LOCALES
// ============================================================================

@Entity(tableName = "usuarios_locales")
data class UsuarioLocalEntity(
    @PrimaryKey val email: String,
    @ColumnInfo(name = "uid") val uid: String,
    @ColumnInfo(name = "adminId") val adminId: String,
    @ColumnInfo(name = "passwordHash") val passwordHash: String,
    @ColumnInfo(name = "nombre") val nombre: String,
    @ColumnInfo(name = "rol") val rol: String
)

@Entity(tableName = "pending_clientes")
data class PendingClienteLocal(
    @PrimaryKey val localId: String,
    @ColumnInfo(name = "adminId") val adminId: String,
    @ColumnInfo(name = "nombreCompleto") val nombreCompleto: String,
    @ColumnInfo(name = "dui") val dui: String,
    @ColumnInfo(name = "telefono") val telefono: String,
    @ColumnInfo(name = "direccion") val direccion: String?,
    @ColumnInfo(name = "estadoGeneral") val estadoGeneral: String
)

@Entity(tableName = "pending_prestamos")
data class PendingPrestamoLocal(
    @PrimaryKey val localId: String,
    @ColumnInfo(name = "adminId") val adminId: String,
    @ColumnInfo(name = "clienteId") val clienteId: String,
    @ColumnInfo(name = "clienteNombre") val clienteNombre: String,
    @ColumnInfo(name = "clienteDui") val clienteDui: String,
    @ColumnInfo(name = "clienteTelefono") val clienteTelefono: String,
    @ColumnInfo(name = "montoPrestado") val montoPrestado: Double,
    @ColumnInfo(name = "tasaInteres") val tasaInteres: Double,
    @ColumnInfo(name = "montoTotal") val montoTotal: Double,
    @ColumnInfo(name = "saldoPendiente") val saldoPendiente: Double,
    @ColumnInfo(name = "plazoMeses") val plazoMeses: Int,
    @ColumnInfo(name = "fechaInicioMillis") val fechaInicioMillis: Long,
    @ColumnInfo(name = "diaPagoMensual") val diaPagoMensual: Int,
    @ColumnInfo(name = "estado") val estado: String,
    @ColumnInfo(name = "cuotasPagadas") val cuotasPagadas: Int,
    @ColumnInfo(name = "cargoMoraFijo") val cargoMoraFijo: Double
)

@Entity(tableName = "pending_pagos")
data class PendingPagoLocal(
    @PrimaryKey val localId: String,
    @ColumnInfo(name = "adminId") val adminId: String,
    @ColumnInfo(name = "prestamoId") val prestamoId: String,
    @ColumnInfo(name = "clienteId") val clienteId: String,
    @ColumnInfo(name = "clienteNombre") val clienteNombre: String,
    @ColumnInfo(name = "clienteDui") val clienteDui: String,
    @ColumnInfo(name = "montoPagado") val montoPagado: Double,
    @ColumnInfo(name = "cargoMoraPagado") val cargoMoraPagado: Double,
    @ColumnInfo(name = "tipoPago") val tipoPago: String,
    @ColumnInfo(name = "fechaPagoMillis") val fechaPagoMillis: Long,
    @ColumnInfo(name = "nuevoSaldoPrestamo") val nuevoSaldoPrestamo: Double,
    @ColumnInfo(name = "nuevasCuotasPagadas") val nuevasCuotasPagadas: Int,
    @ColumnInfo(name = "nuevoEstadoPrestamo") val nuevoEstadoPrestamo: String
)

// ============================================================================
// 2. INTERFACES DAO DE ROOM
// ============================================================================

@Dao
interface UsuarioLocalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun guardarUsuario(usuario: UsuarioLocalEntity)

    @Query("SELECT * FROM usuarios_locales WHERE email = :email LIMIT 1")
    fun obtenerPorEmail(email: String): UsuarioLocalEntity?

    @Query("SELECT * FROM usuarios_locales")
    fun obtenerTodos(): List<UsuarioLocalEntity>

    @Delete
    fun eliminarUsuario(usuario: UsuarioLocalEntity)
}

@Dao
interface ClienteLocalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertarClientePendiente(cliente: PendingClienteLocal)

    @Query("SELECT * FROM pending_clientes WHERE adminId = :adminId")
    fun obtenerClientesPorAdmin(adminId: String): List<PendingClienteLocal>

    @Query("SELECT * FROM pending_clientes")
    fun obtenerTodosClientesPendientes(): List<PendingClienteLocal>

    @Query("DELETE FROM pending_clientes WHERE localId = :localId")
    fun eliminarClienteSincronizado(localId: String)
}

@Dao
interface PrestamoLocalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertarPrestamoPendiente(prestamo: PendingPrestamoLocal)

    @Query("SELECT * FROM pending_prestamos WHERE adminId = :adminId")
    fun obtenerPrestamosPorAdmin(adminId: String): List<PendingPrestamoLocal>

    @Query("SELECT * FROM pending_prestamos")
    fun obtenerTodosPrestamosPendientes(): List<PendingPrestamoLocal>

    @Query("UPDATE pending_prestamos SET clienteId = :newCloudClienteId WHERE clienteId = :oldLocalClienteId")
    fun actualizarClienteId(oldLocalClienteId: String, newCloudClienteId: String)

    @Query("DELETE FROM pending_prestamos WHERE localId = :localId")
    fun eliminarPrestamoSincronizado(localId: String)
}

@Dao
interface PagoLocalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertarPagoPendiente(pago: PendingPagoLocal)

    @Query("SELECT * FROM pending_pagos WHERE adminId = :adminId")
    fun obtenerPagosPorAdmin(adminId: String): List<PendingPagoLocal>

    @Query("SELECT * FROM pending_pagos")
    fun obtenerTodosPagosPendientes(): List<PendingPagoLocal>

    @Query("UPDATE pending_pagos SET clienteId = :newCloudClienteId WHERE clienteId = :oldLocalClienteId")
    fun actualizarClienteId(oldLocalClienteId: String, newCloudClienteId: String)

    @Query("UPDATE pending_pagos SET prestamoId = :nuevo WHERE prestamoId = :viejo")
    fun actualizarPrestamoId(viejo: String, nuevo: String)

    @Query("DELETE FROM pending_pagos WHERE localId = :localId")
    fun eliminarPagoSincronizado(localId: String)
}

// ============================================================================
// 3. BASE DE DATOS ROOM REAL (@Database)
// ============================================================================

@Database(
    entities = [
        UsuarioLocalEntity::class,
        PendingClienteLocal::class,
        PendingPrestamoLocal::class,
        PendingPagoLocal::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppRoomDatabase : RoomDatabase() {
    abstract fun usuarioDao(): UsuarioLocalDao
    abstract fun clienteDao(): ClienteLocalDao
    abstract fun prestamoDao(): PrestamoLocalDao
    abstract fun pagoDao(): PagoLocalDao
}

// ============================================================================
// 4. REPOSITORIO / FACHADA LOCAL COMPATIBLE CON TODA LA APP
// ============================================================================

class OfflineSyncDatabase private constructor(private val appContext: Context) {

    private val roomDb: AppRoomDatabase = Room.databaseBuilder(
        appContext,
        AppRoomDatabase::class.java,
        "prestsv_room_offline_v3.db"
    )
        .allowMainThreadQueries()
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

    companion object {
        @Volatile
        private var INSTANCE: OfflineSyncDatabase? = null

        private val _pendientesCountFlow = MutableStateFlow(0)
        val pendientesCountFlow: StateFlow<Int> = _pendientesCountFlow.asStateFlow()

        fun getInstance(context: Context): OfflineSyncDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: OfflineSyncDatabase(context.applicationContext).also {
                    INSTANCE = it
                    it.actualizarContadorFlow()
                }
            }
        }
    }

    fun usuarioDao(): UsuarioLocalDao = roomDb.usuarioDao()
    fun clienteDao(): ClienteLocalDao = roomDb.clienteDao()
    fun prestamoDao(): PrestamoLocalDao = roomDb.prestamoDao()
    fun pagoDao(): PagoLocalDao = roomDb.pagoDao()

    private fun adminActivoStr(): String? =
        SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(appContext)?.adminId?.toString()

    fun actualizarContadorFlow() {
        _pendientesCountFlow.value = contarTotalPendientes()
    }

    // --- Usuarios ---
    fun guardarUsuario(usuario: UsuarioLocalEntity) {
        roomDb.usuarioDao().guardarUsuario(
            usuario.copy(email = usuario.email.trim().lowercase())
        )
    }

    fun obtenerPorEmail(email: String): UsuarioLocalEntity? =
        roomDb.usuarioDao().obtenerPorEmail(email.trim().lowercase())

    fun obtenerTodos(): List<UsuarioLocalEntity> =
        roomDb.usuarioDao().obtenerTodos()

    fun eliminarUsuario(usuario: UsuarioLocalEntity) {
        roomDb.usuarioDao().eliminarUsuario(usuario.copy(email = usuario.email.trim().lowercase()))
    }

    // --- Clientes Pendientes ---
    fun insertarClientePendiente(cliente: PendingClienteLocal) {
        roomDb.clienteDao().insertarClientePendiente(cliente)
        actualizarContadorFlow()
    }

    fun obtenerClientesPorAdmin(adminId: String): List<PendingClienteLocal> =
        roomDb.clienteDao().obtenerClientesPorAdmin(adminId)

    fun obtenerClientesPendientes(adminIdFiltro: String? = adminActivoStr()): List<PendingClienteLocal> {
        return if (adminIdFiltro != null) {
            roomDb.clienteDao().obtenerClientesPorAdmin(adminIdFiltro)
        } else {
            roomDb.clienteDao().obtenerTodosClientesPendientes()
        }
    }

    fun eliminarClienteSincronizado(localId: String) {
        roomDb.clienteDao().eliminarClienteSincronizado(localId)
        actualizarContadorFlow()
    }

    fun actualizarClienteIdEnDependencias(oldLocalClienteId: String, newCloudClienteId: String) {
        if (oldLocalClienteId == newCloudClienteId) return
        roomDb.prestamoDao().actualizarClienteId(oldLocalClienteId, newCloudClienteId)
        roomDb.pagoDao().actualizarClienteId(oldLocalClienteId, newCloudClienteId)
    }

    // --- Préstamos Pendientes ---
    fun insertarPrestamoPendiente(prestamo: PendingPrestamoLocal) {
        roomDb.prestamoDao().insertarPrestamoPendiente(prestamo)
        actualizarContadorFlow()
    }

    fun obtenerPrestamosPorAdmin(adminId: String): List<PendingPrestamoLocal> =
        roomDb.prestamoDao().obtenerPrestamosPorAdmin(adminId)

    fun obtenerPrestamosPendientes(adminIdFiltro: String? = adminActivoStr()): List<PendingPrestamoLocal> {
        return if (adminIdFiltro != null) {
            roomDb.prestamoDao().obtenerPrestamosPorAdmin(adminIdFiltro)
        } else {
            roomDb.prestamoDao().obtenerTodosPrestamosPendientes()
        }
    }

    fun eliminarPrestamoSincronizado(localId: String) {
        roomDb.prestamoDao().eliminarPrestamoSincronizado(localId)
        actualizarContadorFlow()
    }

    // --- Pagos Pendientes ---
    fun insertarPagoPendiente(pago: PendingPagoLocal) {
        roomDb.pagoDao().insertarPagoPendiente(pago)
        actualizarContadorFlow()
    }

    fun obtenerPagosPorAdmin(adminId: String): List<PendingPagoLocal> =
        roomDb.pagoDao().obtenerPagosPorAdmin(adminId)

    fun obtenerPagosPendientes(adminIdFiltro: String? = adminActivoStr()): List<PendingPagoLocal> {
        return if (adminIdFiltro != null) {
            roomDb.pagoDao().obtenerPagosPorAdmin(adminIdFiltro)
        } else {
            roomDb.pagoDao().obtenerTodosPagosPendientes()
        }
    }

    fun eliminarPagoSincronizado(localId: String) {
        roomDb.pagoDao().eliminarPagoSincronizado(localId)
        actualizarContadorFlow()
    }

    fun actualizarPrestamoIdEnPagos(viejo: String, nuevo: String) {
        if (viejo == nuevo) return
        roomDb.pagoDao().actualizarPrestamoId(viejo, nuevo)
    }

    fun contarTotalPendientes(): Int {
        val adminActual = adminActivoStr() ?: return 0
        return obtenerClientesPendientes(adminActual).size +
                obtenerPrestamosPendientes(adminActual).size +
                obtenerPagosPendientes(adminActual).size
    }

    // =========================================================================
    // CACHÉ AISLADO POR ADMIN_ID (Para lecturas cuando estés Offline)
    // =========================================================================
    private val cachePrefs by lazy {
        appContext.getSharedPreferences("prestsv_cloud_snapshot", Context.MODE_PRIVATE)
    }

    fun guardarSnapshotClientes(clientes: List<PendingClienteLocal>) {
        val adminId = clientes.firstOrNull()?.adminId ?: adminActivoStr() ?: return
        val arr = JSONArray()
        clientes.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.localId)
                    put("adminId", c.adminId)
                    put("nombreCompleto", c.nombreCompleto)
                    put("dui", c.dui)
                    put("telefono", c.telefono)
                    put("direccion", c.direccion ?: "")
                    put("estadoGeneral", c.estadoGeneral)
                }
            )
        }
        cachePrefs.edit().putString("snapshot_clientes_$adminId", arr.toString()).apply()
    }

    fun obtenerSnapshotClientes(adminIdFiltro: String? = adminActivoStr()): List<PendingClienteLocal> {
        val adminId = adminIdFiltro ?: return emptyList()
        val raw = cachePrefs.getString("snapshot_clientes_$adminId", null) ?: return emptyList()
        val lista = mutableListOf<PendingClienteLocal>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                lista.add(
                    PendingClienteLocal(
                        localId = o.getString("id"),
                        adminId = o.optString("adminId", adminId),
                        nombreCompleto = o.getString("nombreCompleto"),
                        dui = o.getString("dui"),
                        telefono = o.getString("telefono"),
                        direccion = o.optString("direccion", "").ifEmpty { null },
                        estadoGeneral = o.getString("estadoGeneral")
                    )
                )
            }
        } catch (_: Exception) {}
        return lista
    }

    fun guardarSnapshotPrestamos(prestamos: List<PendingPrestamoLocal>) {
        val adminId = prestamos.firstOrNull()?.adminId ?: adminActivoStr() ?: return
        val arr = JSONArray()
        prestamos.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.localId)
                    put("adminId", p.adminId)
                    put("clienteId", p.clienteId)
                    put("clienteNombre", p.clienteNombre)
                    put("clienteDui", p.clienteDui)
                    put("clienteTelefono", p.clienteTelefono)
                    put("montoPrestado", p.montoPrestado)
                    put("tasaInteres", p.tasaInteres)
                    put("montoTotal", p.montoTotal)
                    put("saldoPendiente", p.saldoPendiente)
                    put("plazoMeses", p.plazoMeses)
                    put("fechaInicioMillis", p.fechaInicioMillis)
                    put("diaPagoMensual", p.diaPagoMensual)
                    put("estado", p.estado)
                    put("cuotasPagadas", p.cuotasPagadas)
                    put("cargoMoraFijo", p.cargoMoraFijo)
                }
            )
        }
        cachePrefs.edit().putString("snapshot_prestamos_$adminId", arr.toString()).apply()
    }

    fun obtenerSnapshotPrestamos(adminIdFiltro: String? = adminActivoStr()): List<PendingPrestamoLocal> {
        val adminId = adminIdFiltro ?: return emptyList()
        val raw = cachePrefs.getString("snapshot_prestamos_$adminId", null) ?: return emptyList()
        val lista = mutableListOf<PendingPrestamoLocal>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                lista.add(
                    PendingPrestamoLocal(
                        localId = o.getString("id"),
                        adminId = o.optString("adminId", adminId),
                        clienteId = o.getString("clienteId"),
                        clienteNombre = o.getString("clienteNombre"),
                        clienteDui = o.getString("clienteDui"),
                        clienteTelefono = o.optString("clienteTelefono", ""),
                        montoPrestado = o.getDouble("montoPrestado"),
                        tasaInteres = o.getDouble("tasaInteres"),
                        montoTotal = o.getDouble("montoTotal"),
                        saldoPendiente = o.getDouble("saldoPendiente"),
                        plazoMeses = o.getInt("plazoMeses"),
                        fechaInicioMillis = o.getLong("fechaInicioMillis"),
                        diaPagoMensual = o.getInt("diaPagoMensual"),
                        estado = o.getString("estado"),
                        cuotasPagadas = o.getInt("cuotasPagadas"),
                        cargoMoraFijo = o.optDouble("cargoMoraFijo", 0.0)
                    )
                )
            }
        } catch (_: Exception) {}
        return lista
    }

    fun guardarSnapshotPagos(adminId: String, pagos: List<PagoHistorialItem>) {
        val arr = JSONArray()
        pagos.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("prestamoId", p.prestamoId)
                    put("tituloPrestamo", p.tituloPrestamo)
                    put("clienteNombre", p.clienteNombre)
                    put("clienteDui", p.clienteDui)
                    put("montoPagado", p.montoPagado)
                    put("moraPagada", p.moraPagada)
                    put("tipoPago", p.tipoPago)
                    put("fechaMillis", p.fecha.time)
                }
            )
        }
        cachePrefs.edit().putString("snapshot_pagos_$adminId", arr.toString()).apply()
    }

    fun obtenerSnapshotPagos(adminIdFiltro: String? = adminActivoStr()): List<PagoHistorialItem> {
        val adminId = adminIdFiltro ?: return emptyList()
        val raw = cachePrefs.getString("snapshot_pagos_$adminId", null) ?: return emptyList()
        val lista = mutableListOf<PagoHistorialItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                lista.add(
                    PagoHistorialItem(
                        id = o.getString("id"),
                        prestamoId = o.getString("prestamoId"),
                        tituloPrestamo = o.getString("tituloPrestamo"),
                        clienteNombre = o.getString("clienteNombre"),
                        clienteDui = o.getString("clienteDui"),
                        montoPagado = o.getDouble("montoPagado"),
                        moraPagada = o.getDouble("moraPagada"),
                        tipoPago = o.getString("tipoPago"),
                        fecha = Date(o.getLong("fechaMillis"))
                    )
                )
            }
        } catch (_: Exception) {}
        return lista
    }

}