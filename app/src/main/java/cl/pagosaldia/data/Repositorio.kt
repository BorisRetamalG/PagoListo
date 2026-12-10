package cl.pagosaldia.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

private class BaseDatos(context: Context) : SQLiteOpenHelper(context, "pagos.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE cuentas(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                tipo TEXT NOT NULL,
                empresa TEXT NOT NULL,
                numero_cliente TEXT NOT NULL,
                titular TEXT NOT NULL,
                notas TEXT NOT NULL DEFAULT '',
                creada_en INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE pagos(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                cuenta_id INTEGER NOT NULL REFERENCES cuentas(id) ON DELETE CASCADE,
                fecha_pago INTEGER NOT NULL,
                periodo INTEGER NOT NULL,
                monto REAL NOT NULL,
                observacion TEXT NOT NULL DEFAULT '',
                archivo TEXT,
                archivo_tipo TEXT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_pagos_cuenta ON pagos(cuenta_id, fecha_pago)")
        db.execSQL("CREATE INDEX idx_pagos_fecha ON pagos(fecha_pago)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Versión 1: sin migraciones todavía.
    }
}

/** Acceso a los datos. Sin límite de cuentas ni de pagos (SQLite local). */
class Repositorio(context: Context) {

    private val appContext = context.applicationContext
    private val helper = BaseDatos(appContext)
    val archivos = FileStore(appContext)
    val sesion = Sesion(appContext)
    val seguridad = Seguridad(appContext)

    private val _cambios = MutableStateFlow(0)
    /** Cambia cada vez que se modifica algo, para que las pantallas recarguen. */
    val cambios: StateFlow<Int> = _cambios.asStateFlow()

    private fun notificar() = _cambios.update { it + 1 }

    private val db: SQLiteDatabase get() = helper.writableDatabase

    private suspend fun <T> io(bloque: () -> T): T = withContext(Dispatchers.IO) { bloque() }

    // ---------- Cuentas ----------

    suspend fun cuentasResumen(): List<CuentaResumen> = io {
        val cuentas = leerCuentas()
        cuentas.map { c ->
            val args = arrayOf(c.id.toString())
            val ultimo = db.rawQuery(
                "SELECT * FROM pagos WHERE cuenta_id=? ORDER BY fecha_pago DESC, id DESC LIMIT 1", args
            ).use { cur -> if (cur.moveToFirst()) cur.aPago() else null }
            val cantidad = DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM pagos WHERE cuenta_id=?", args)
            CuentaResumen(c, ultimo, cantidad.toInt())
        }
    }

    suspend fun todasLasCuentas(): List<Cuenta> = io { leerCuentas() }

    private fun leerCuentas(): List<Cuenta> =
        db.rawQuery(
            "SELECT * FROM cuentas ORDER BY tipo COLLATE NOCASE, empresa COLLATE NOCASE, id", null
        ).use { cur ->
            val lista = ArrayList<Cuenta>()
            while (cur.moveToNext()) lista.add(cur.aCuenta())
            lista
        }

    suspend fun cuenta(id: Long): Cuenta? = io {
        db.rawQuery("SELECT * FROM cuentas WHERE id=?", arrayOf(id.toString()))
            .use { cur -> if (cur.moveToFirst()) cur.aCuenta() else null }
    }

    suspend fun guardarCuenta(c: Cuenta): Long {
        val id = io {
            val v = ContentValues().apply {
                put("tipo", c.tipo)
                put("empresa", c.empresa)
                put("numero_cliente", c.numeroCliente)
                put("titular", c.titular)
                put("notas", c.notas)
                put("creada_en", c.creadaEn)
            }
            if (c.id == 0L) {
                db.insertOrThrow("cuentas", null, v)
            } else {
                db.update("cuentas", v, "id=?", arrayOf(c.id.toString()))
                c.id
            }
        }
        notificar()
        return id
    }

    /** Elimina la cuenta, todos sus pagos y sus comprobantes. */
    suspend fun eliminarCuenta(id: Long) {
        io {
            val archivosCuenta = ArrayList<String>()
            db.rawQuery(
                "SELECT archivo FROM pagos WHERE cuenta_id=? AND archivo IS NOT NULL", arrayOf(id.toString())
            ).use { cur -> while (cur.moveToNext()) archivosCuenta.add(cur.getString(0)) }
            db.delete("pagos", "cuenta_id=?", arrayOf(id.toString()))
            db.delete("cuentas", "id=?", arrayOf(id.toString()))
            archivosCuenta.forEach { archivos.borrar(it) }
        }
        notificar()
    }

    // ---------- Pagos ----------

    suspend fun pagos(cuentaId: Long): List<Pago> = io {
        leerPagos(
            "SELECT * FROM pagos WHERE cuenta_id=? ORDER BY fecha_pago DESC, id DESC",
            arrayOf(cuentaId.toString())
        )
    }

    suspend fun pago(id: Long): Pago? = io {
        db.rawQuery("SELECT * FROM pagos WHERE id=?", arrayOf(id.toString()))
            .use { cur -> if (cur.moveToFirst()) cur.aPago() else null }
    }

    /** Pagos de las cuentas indicadas cuya fecha de pago está entre ambos días (inclusive). */
    suspend fun pagosEntre(cuentaIds: Collection<Long>, desdeDia: Long, hastaDia: Long): List<Pago> {
        if (cuentaIds.isEmpty()) return emptyList()
        return io {
            leerPagos(
                "SELECT * FROM pagos WHERE fecha_pago BETWEEN ? AND ? AND cuenta_id IN (" +
                    cuentaIds.joinToString(",") + ") ORDER BY cuenta_id, fecha_pago, id",
                arrayOf(desdeDia.toString(), hastaDia.toString())
            )
        }
    }

    suspend fun todosLosPagos(): List<Pago> = io { leerPagos("SELECT * FROM pagos ORDER BY id", null) }

    private fun leerPagos(sql: String, args: Array<String>?): List<Pago> =
        db.rawQuery(sql, args).use { cur ->
            val lista = ArrayList<Pago>()
            while (cur.moveToNext()) lista.add(cur.aPago())
            lista
        }

    suspend fun guardarPago(p: Pago): Long {
        val id = io {
            val v = ContentValues().apply {
                put("cuenta_id", p.cuentaId)
                put("fecha_pago", p.fechaPago)
                put("periodo", p.periodo)
                put("monto", p.monto)
                put("observacion", p.observacion)
                if (p.archivo != null) put("archivo", p.archivo) else putNull("archivo")
                if (p.archivoTipo != null) put("archivo_tipo", p.archivoTipo) else putNull("archivo_tipo")
            }
            if (p.id == 0L) {
                db.insertOrThrow("pagos", null, v)
            } else {
                db.update("pagos", v, "id=?", arrayOf(p.id.toString()))
                p.id
            }
        }
        notificar()
        return id
    }

    suspend fun eliminarPago(id: Long) {
        io {
            val archivo = db.rawQuery("SELECT archivo FROM pagos WHERE id=?", arrayOf(id.toString()))
                .use { cur -> if (cur.moveToFirst() && !cur.isNull(0)) cur.getString(0) else null }
            db.delete("pagos", "id=?", arrayOf(id.toString()))
            archivo?.let { archivos.borrar(it) }
        }
        notificar()
    }

    // ---------- Respaldo ----------

    /** Reemplaza todos los datos (se usa al restaurar un respaldo). */
    suspend fun reemplazarTodo(cuentas: List<Cuenta>, pagos: List<Pago>) {
        io {
            val d = db
            d.beginTransaction()
            try {
                d.delete("pagos", null, null)
                d.delete("cuentas", null, null)
                cuentas.forEach { c ->
                    d.insertOrThrow("cuentas", null, ContentValues().apply {
                        put("id", c.id)
                        put("tipo", c.tipo)
                        put("empresa", c.empresa)
                        put("numero_cliente", c.numeroCliente)
                        put("titular", c.titular)
                        put("notas", c.notas)
                        put("creada_en", c.creadaEn)
                    })
                }
                pagos.forEach { p ->
                    d.insertOrThrow("pagos", null, ContentValues().apply {
                        put("id", p.id)
                        put("cuenta_id", p.cuentaId)
                        put("fecha_pago", p.fechaPago)
                        put("periodo", p.periodo)
                        put("monto", p.monto)
                        put("observacion", p.observacion)
                        if (p.archivo != null) put("archivo", p.archivo) else putNull("archivo")
                        if (p.archivoTipo != null) put("archivo_tipo", p.archivoTipo) else putNull("archivo_tipo")
                    })
                }
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
        }
        notificar()
    }

    /** Borra comprobantes que quedaron sin pago asociado (por ejemplo, si se canceló un formulario). */
    suspend fun limpiarHuerfanos() = io {
        val usados = HashSet<String>()
        db.rawQuery("SELECT archivo FROM pagos WHERE archivo IS NOT NULL", null)
            .use { cur -> while (cur.moveToNext()) usados.add(cur.getString(0)) }
        val limite = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
        archivos.dir.listFiles()?.forEach { f ->
            if (f.name !in usados && f.lastModified() < limite) f.delete()
        }
        listOf("camara", "informes", "respaldos").forEach { sub ->
            File(appContext.cacheDir, sub).listFiles()?.forEach { f ->
                if (f.lastModified() < limite) f.delete()
            }
        }
    }
}

private fun Cursor.col(nombre: String) = getColumnIndexOrThrow(nombre)
private fun Cursor.texto(nombre: String): String = getString(col(nombre)) ?: ""
private fun Cursor.textoONulo(nombre: String): String? = col(nombre).let { if (isNull(it)) null else getString(it) }

private fun Cursor.aCuenta() = Cuenta(
    id = getLong(col("id")),
    tipo = texto("tipo"),
    empresa = texto("empresa"),
    numeroCliente = texto("numero_cliente"),
    titular = texto("titular"),
    notas = texto("notas"),
    creadaEn = getLong(col("creada_en"))
)

private fun Cursor.aPago() = Pago(
    id = getLong(col("id")),
    cuentaId = getLong(col("cuenta_id")),
    fechaPago = getLong(col("fecha_pago")),
    periodo = getInt(col("periodo")),
    monto = getDouble(col("monto")),
    observacion = texto("observacion"),
    archivo = textoONulo("archivo"),
    archivoTipo = textoONulo("archivo_tipo")
)
