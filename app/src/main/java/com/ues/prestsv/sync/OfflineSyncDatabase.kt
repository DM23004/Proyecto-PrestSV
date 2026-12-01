package com.ues.prestsv.sync

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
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
// 2. INTERFACES DAO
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

    @Query("DELETE FROM pending_clientes WHERE localId = :localId")
    fun eliminarClienteSincronizado(localId: String)
}

@Dao
interface PrestamoLocalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertarPrestamoPendiente(prestamo: PendingPrestamoLocal)

    @Query("SELECT * FROM pending_prestamos WHERE adminId = :adminId")
    fun obtenerPrestamosPorAdmin(adminId: String): List<PendingPrestamoLocal>

    @Query("DELETE FROM pending_prestamos WHERE localId = :localId")
    fun eliminarPrestamoSincronizado(localId: String)
}

@Dao
interface PagoLocalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertarPagoPendiente(pago: PendingPagoLocal)

    @Query("SELECT * FROM pending_pagos WHERE adminId = :adminId")
    fun obtenerPagosPorAdmin(adminId: String): List<PendingPagoLocal>

    @Query("DELETE FROM pending_pagos WHERE localId = :localId")
    fun eliminarPagoSincronizado(localId: String)
}

// ============================================================================
// 3. BASE DE DATOS LOCAL
// ============================================================================

class OfflineSyncDatabase private constructor(private val appContext: Context) :
    SQLiteOpenHelper(appContext, "prestsv_room_offline.db", null, 2),
    UsuarioLocalDao,
    ClienteLocalDao,
    PrestamoLocalDao,
    PagoLocalDao {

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

    fun usuarioDao(): UsuarioLocalDao = this
    fun clienteDao(): ClienteLocalDao = this
    fun prestamoDao(): PrestamoLocalDao = this
    fun pagoDao(): PagoLocalDao = this

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS usuarios_locales (
                email TEXT PRIMARY KEY,
                uid TEXT NOT NULL,
                adminId TEXT NOT NULL,
                passwordHash TEXT NOT NULL,
                nombre TEXT NOT NULL,
                rol TEXT NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pending_clientes (
                localId TEXT PRIMARY KEY,
                adminId TEXT NOT NULL,
                nombreCompleto TEXT NOT NULL,
                dui TEXT NOT NULL,
                telefono TEXT NOT NULL,
                direccion TEXT,
                estadoGeneral TEXT NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pending_prestamos (
                localId TEXT PRIMARY KEY,
                adminId TEXT NOT NULL,
                clienteId TEXT NOT NULL,
                clienteNombre TEXT NOT NULL,
                clienteDui TEXT NOT NULL,
                clienteTelefono TEXT NOT NULL,
                montoPrestado REAL NOT NULL,
                tasaInteres REAL NOT NULL,
                montoTotal REAL NOT NULL,
                saldoPendiente REAL NOT NULL,
                plazoMeses INTEGER NOT NULL,
                fechaInicioMillis INTEGER NOT NULL,
                diaPagoMensual INTEGER NOT NULL,
                estado TEXT NOT NULL,
                cuotasPagadas INTEGER NOT NULL,
                cargoMoraFijo REAL NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pending_pagos (
                localId TEXT PRIMARY KEY,
                adminId TEXT NOT NULL,
                prestamoId TEXT NOT NULL,
                clienteId TEXT NOT NULL,
                clienteNombre TEXT NOT NULL,
                clienteDui TEXT NOT NULL,
                montoPagado REAL NOT NULL,
                cargoMoraPagado REAL NOT NULL,
                tipoPago TEXT NOT NULL,
                fechaPagoMillis INTEGER NOT NULL,
                nuevoSaldoPrestamo REAL NOT NULL,
                nuevasCuotasPagadas INTEGER NOT NULL,
                nuevoEstadoPrestamo TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    private fun adminActivoStr(): String? =
        SessionAndOfflineAuthManager.obtenerCuentaLocalActiva(appContext)?.adminId?.toString()

    fun actualizarContadorFlow() {
        _pendientesCountFlow.value = contarTotalPendientes()
    }

    override fun guardarUsuario(usuario: UsuarioLocalEntity) {
        val cv = ContentValues().apply {
            put("email", usuario.email.trim().lowercase())
            put("uid", usuario.uid)
            put("adminId", usuario.adminId)
            put("passwordHash", usuario.passwordHash)
            put("nombre", usuario.nombre)
            put("rol", usuario.rol)
        }
        writableDatabase.insertWithOnConflict("usuarios_locales", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun obtenerPorEmail(email: String): UsuarioLocalEntity? {
        val limpio = email.trim().lowercase()
        readableDatabase.rawQuery(
            "SELECT * FROM usuarios_locales WHERE email = ? LIMIT 1",
            arrayOf(limpio)
        ).use { c ->
            if (c.moveToFirst()) {
                return UsuarioLocalEntity(
                    email = c.getString(c.getColumnIndexOrThrow("email")),
                    uid = c.getString(c.getColumnIndexOrThrow("uid")),
                    adminId = c.getString(c.getColumnIndexOrThrow("adminId")),
                    passwordHash = c.getString(c.getColumnIndexOrThrow("passwordHash")),
                    nombre = c.getString(c.getColumnIndexOrThrow("nombre")),
                    rol = c.getString(c.getColumnIndexOrThrow("rol"))
                )
            }
        }
        return null
    }

    override fun obtenerTodos(): List<UsuarioLocalEntity> {
        val lista = mutableListOf<UsuarioLocalEntity>()
        readableDatabase.rawQuery("SELECT * FROM usuarios_locales", null).use { c ->
            while (c.moveToNext()) {
                lista.add(
                    UsuarioLocalEntity(
                        email = c.getString(c.getColumnIndexOrThrow("email")),
                        uid = c.getString(c.getColumnIndexOrThrow("uid")),
                        adminId = c.getString(c.getColumnIndexOrThrow("adminId")),
                        passwordHash = c.getString(c.getColumnIndexOrThrow("passwordHash")),
                        nombre = c.getString(c.getColumnIndexOrThrow("nombre")),
                        rol = c.getString(c.getColumnIndexOrThrow("rol"))
                    )
                )
            }
        }
        return lista
    }

    override fun eliminarUsuario(usuario: UsuarioLocalEntity) {
        writableDatabase.delete("usuarios_locales", "email = ?", arrayOf(usuario.email.trim().lowercase()))
    }

    override fun insertarClientePendiente(cliente: PendingClienteLocal) {
        val cv = ContentValues().apply {
            put("localId", cliente.localId)
            put("adminId", cliente.adminId)
            put("nombreCompleto", cliente.nombreCompleto)
            put("dui", cliente.dui)
            put("telefono", cliente.telefono)
            put("direccion", cliente.direccion)
            put("estadoGeneral", cliente.estadoGeneral)
        }
        writableDatabase.insertWithOnConflict("pending_clientes", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        actualizarContadorFlow()
    }

    override fun obtenerClientesPorAdmin(adminId: String): List<PendingClienteLocal> =
        obtenerClientesPendientes(adminId)

    fun obtenerClientesPendientes(adminIdFiltro: String? = adminActivoStr()): List<PendingClienteLocal> {
        val lista = mutableListOf<PendingClienteLocal>()
        val query = if (adminIdFiltro != null) {
            readableDatabase.rawQuery("SELECT * FROM pending_clientes WHERE adminId = ?", arrayOf(adminIdFiltro))
        } else {
            readableDatabase.rawQuery("SELECT * FROM pending_clientes", null)
        }
        query.use { c ->
            while (c.moveToNext()) {
                lista.add(
                    PendingClienteLocal(
                        localId = c.getString(c.getColumnIndexOrThrow("localId")),
                        adminId = c.getString(c.getColumnIndexOrThrow("adminId")),
                        nombreCompleto = c.getString(c.getColumnIndexOrThrow("nombreCompleto")),
                        dui = c.getString(c.getColumnIndexOrThrow("dui")),
                        telefono = c.getString(c.getColumnIndexOrThrow("telefono")),
                        direccion = c.getString(c.getColumnIndexOrThrow("direccion")),
                        estadoGeneral = c.getString(c.getColumnIndexOrThrow("estadoGeneral"))
                    )
                )
            }
        }
        return lista
    }

    override fun eliminarClienteSincronizado(localId: String) {
        writableDatabase.delete("pending_clientes", "localId = ?", arrayOf(localId))
        actualizarContadorFlow()
    }

    fun actualizarClienteIdEnDependencias(oldLocalClienteId: String, newCloudClienteId: String) {
        val cvPrestamo = ContentValues().apply { put("clienteId", newCloudClienteId) }
        writableDatabase.update("pending_prestamos", cvPrestamo, "clienteId = ?", arrayOf(oldLocalClienteId))

        val cvPago = ContentValues().apply { put("clienteId", newCloudClienteId) }
        writableDatabase.update("pending_pagos", cvPago, "clienteId = ?", arrayOf(oldLocalClienteId))
    }

    override fun insertarPrestamoPendiente(prestamo: PendingPrestamoLocal) {
        val cv = ContentValues().apply {
            put("localId", prestamo.localId)
            put("adminId", prestamo.adminId)
            put("clienteId", prestamo.clienteId)
            put("clienteNombre", prestamo.clienteNombre)
            put("clienteDui", prestamo.clienteDui)
            put("clienteTelefono", prestamo.clienteTelefono)
            put("montoPrestado", prestamo.montoPrestado)
            put("tasaInteres", prestamo.tasaInteres)
            put("montoTotal", prestamo.montoTotal)
            put("saldoPendiente", prestamo.saldoPendiente)
            put("plazoMeses", prestamo.plazoMeses)
            put("fechaInicioMillis", prestamo.fechaInicioMillis)
            put("diaPagoMensual", prestamo.diaPagoMensual)
            put("estado", prestamo.estado)
            put("cuotasPagadas", prestamo.cuotasPagadas)
            put("cargoMoraFijo", prestamo.cargoMoraFijo)
        }
        writableDatabase.insertWithOnConflict("pending_prestamos", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        actualizarContadorFlow()
    }

    override fun obtenerPrestamosPorAdmin(adminId: String): List<PendingPrestamoLocal> =
        obtenerPrestamosPendientes(adminId)

    fun obtenerPrestamosPendientes(adminIdFiltro: String? = adminActivoStr()): List<PendingPrestamoLocal> {
        val lista = mutableListOf<PendingPrestamoLocal>()
        val query = if (adminIdFiltro != null) {
            readableDatabase.rawQuery("SELECT * FROM pending_prestamos WHERE adminId = ?", arrayOf(adminIdFiltro))
        } else {
            readableDatabase.rawQuery("SELECT * FROM pending_prestamos", null)
        }
        query.use { c ->
            while (c.moveToNext()) {
                lista.add(
                    PendingPrestamoLocal(
                        localId = c.getString(c.getColumnIndexOrThrow("localId")),
                        adminId = c.getString(c.getColumnIndexOrThrow("adminId")),
                        clienteId = c.getString(c.getColumnIndexOrThrow("clienteId")),
                        clienteNombre = c.getString(c.getColumnIndexOrThrow("clienteNombre")),
                        clienteDui = c.getString(c.getColumnIndexOrThrow("clienteDui")),
                        clienteTelefono = c.getString(c.getColumnIndexOrThrow("clienteTelefono")),
                        montoPrestado = c.getDouble(c.getColumnIndexOrThrow("montoPrestado")),
                        tasaInteres = c.getDouble(c.getColumnIndexOrThrow("tasaInteres")),
                        montoTotal = c.getDouble(c.getColumnIndexOrThrow("montoTotal")),
                        saldoPendiente = c.getDouble(c.getColumnIndexOrThrow("saldoPendiente")),
                        plazoMeses = c.getInt(c.getColumnIndexOrThrow("plazoMeses")),
                        fechaInicioMillis = c.getLong(c.getColumnIndexOrThrow("fechaInicioMillis")),
                        diaPagoMensual = c.getInt(c.getColumnIndexOrThrow("diaPagoMensual")),
                        estado = c.getString(c.getColumnIndexOrThrow("estado")),
                        cuotasPagadas = c.getInt(c.getColumnIndexOrThrow("cuotasPagadas")),
                        cargoMoraFijo = c.getDouble(c.getColumnIndexOrThrow("cargoMoraFijo"))
                    )
                )
            }
        }
        return lista
    }

    override fun eliminarPrestamoSincronizado(localId: String) {
        writableDatabase.delete("pending_prestamos", "localId = ?", arrayOf(localId))
        actualizarContadorFlow()
    }

    override fun insertarPagoPendiente(pago: PendingPagoLocal) {
        val cv = ContentValues().apply {
            put("localId", pago.localId)
            put("adminId", pago.adminId)
            put("prestamoId", pago.prestamoId)
            put("clienteId", pago.clienteId)
            put("clienteNombre", pago.clienteNombre)
            put("clienteDui", pago.clienteDui)
            put("montoPagado", pago.montoPagado)
            put("cargoMoraPagado", pago.cargoMoraPagado)
            put("tipoPago", pago.tipoPago)
            put("fechaPagoMillis", pago.fechaPagoMillis)
            put("nuevoSaldoPrestamo", pago.nuevoSaldoPrestamo)
            put("nuevasCuotasPagadas", pago.nuevasCuotasPagadas)
            put("nuevoEstadoPrestamo", pago.nuevoEstadoPrestamo)
        }
        writableDatabase.insertWithOnConflict("pending_pagos", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        actualizarContadorFlow()
    }

    override fun obtenerPagosPorAdmin(adminId: String): List<PendingPagoLocal> =
        obtenerPagosPendientes(adminId)

    fun obtenerPagosPendientes(adminIdFiltro: String? = adminActivoStr()): List<PendingPagoLocal> {
        val lista = mutableListOf<PendingPagoLocal>()
        val query = if (adminIdFiltro != null) {
            readableDatabase.rawQuery("SELECT * FROM pending_pagos WHERE adminId = ?", arrayOf(adminIdFiltro))
        } else {
            readableDatabase.rawQuery("SELECT * FROM pending_pagos", null)
        }
        query.use { c ->
            while (c.moveToNext()) {
                lista.add(
                    PendingPagoLocal(
                        localId = c.getString(c.getColumnIndexOrThrow("localId")),
                        adminId = c.getString(c.getColumnIndexOrThrow("adminId")),
                        prestamoId = c.getString(c.getColumnIndexOrThrow("prestamoId")),
                        clienteId = c.getString(c.getColumnIndexOrThrow("clienteId")),
                        clienteNombre = c.getString(c.getColumnIndexOrThrow("clienteNombre")),
                        clienteDui = c.getString(c.getColumnIndexOrThrow("clienteDui")),
                        montoPagado = c.getDouble(c.getColumnIndexOrThrow("montoPagado")),
                        cargoMoraPagado = c.getDouble(c.getColumnIndexOrThrow("cargoMoraPagado")),
                        tipoPago = c.getString(c.getColumnIndexOrThrow("tipoPago")),
                        fechaPagoMillis = c.getLong(c.getColumnIndexOrThrow("fechaPagoMillis")),
                        nuevoSaldoPrestamo = c.getDouble(c.getColumnIndexOrThrow("nuevoSaldoPrestamo")),
                        nuevasCuotasPagadas = c.getInt(c.getColumnIndexOrThrow("nuevasCuotasPagadas")),
                        nuevoEstadoPrestamo = c.getString(c.getColumnIndexOrThrow("nuevoEstadoPrestamo"))
                    )
                )
            }
        }
        return lista
    }

    override fun eliminarPagoSincronizado(localId: String) {
        writableDatabase.delete("pending_pagos", "localId = ?", arrayOf(localId))
        actualizarContadorFlow()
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

    fun actualizarPrestamoIdEnPagos(viejo: String, nuevo: String) {
        val cv = ContentValues().apply { put("prestamoId", nuevo) }
        writableDatabase.update("pending_pagos", cv, "prestamoId = ?", arrayOf(viejo))
    }
}