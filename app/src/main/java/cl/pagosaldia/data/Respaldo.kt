package cl.pagosaldia.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Respaldo local en un archivo .zip: datos.json + carpeta comprobantes/.
 * El mismo formato de datos (JSON) se usa para el respaldo en Google Drive.
 */
class Respaldo(private val context: Context, private val repo: Repositorio) {

    companion object {

        fun aJson(cuentas: List<Cuenta>, pagos: List<Pago>): String = JSONObject().apply {
            put("app", "PagosAlDia")
            put("version", 1)
            put("creado", System.currentTimeMillis())
            put("cuentas", JSONArray().apply {
                cuentas.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("tipo", c.tipo)
                        put("empresa", c.empresa)
                        put("numeroCliente", c.numeroCliente)
                        put("titular", c.titular)
                        put("notas", c.notas)
                        put("creadaEn", c.creadaEn)
                    })
                }
            })
            put("pagos", JSONArray().apply {
                pagos.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("cuentaId", p.cuentaId)
                        put("fechaPago", p.fechaPago)
                        put("periodo", p.periodo)
                        put("monto", p.monto)
                        put("observacion", p.observacion)
                        put("archivo", p.archivo ?: JSONObject.NULL)
                        put("archivoTipo", p.archivoTipo ?: JSONObject.NULL)
                    })
                }
            })
        }.toString(2)

        fun desdeJson(texto: String): Pair<List<Cuenta>, List<Pago>> {
            val raiz = JSONObject(texto)
            if (raiz.optString("app") != "PagosAlDia") throw IOException("El archivo no es un respaldo de PagoListo")
            val ca = raiz.getJSONArray("cuentas")
            val cuentas = (0 until ca.length()).map { i ->
                val o = ca.getJSONObject(i)
                Cuenta(
                    id = o.getLong("id"),
                    tipo = o.getString("tipo"),
                    empresa = o.getString("empresa"),
                    numeroCliente = o.getString("numeroCliente"),
                    titular = o.getString("titular"),
                    notas = o.optString("notas", ""),
                    creadaEn = o.optLong("creadaEn", System.currentTimeMillis())
                )
            }
            val pa = raiz.getJSONArray("pagos")
            val pagos = (0 until pa.length()).map { i ->
                val o = pa.getJSONObject(i)
                Pago(
                    id = o.getLong("id"),
                    cuentaId = o.getLong("cuentaId"),
                    fechaPago = o.getLong("fechaPago"),
                    periodo = o.getInt("periodo"),
                    monto = o.getDouble("monto"),
                    observacion = o.optString("observacion", ""),
                    archivo = if (o.isNull("archivo")) null else o.getString("archivo"),
                    archivoTipo = if (o.isNull("archivoTipo")) null else o.getString("archivoTipo")
                )
            }
            return cuentas to pagos
        }

        /** Reemplaza todos los datos y comprobantes locales por los indicados. */
        suspend fun aplicar(repo: Repositorio, cuentas: List<Cuenta>, pagos: List<Pago>, carpetaComprobantes: File) {
            repo.reemplazarTodo(cuentas, pagos)
            withContext(Dispatchers.IO) {
                repo.archivos.dir.listFiles()?.forEach { it.delete() }
                carpetaComprobantes.listFiles()?.forEach { it.copyTo(repo.archivos.file(it.name), overwrite = true) }
            }
        }
    }

    suspend fun crear(): File {
        val cuentas = repo.todasLasCuentas()
        val pagos = repo.todosLosPagos()
        return withContext(Dispatchers.IO) {
            val json = aJson(cuentas, pagos)
            val carpeta = File(context.cacheDir, "respaldos").also { it.mkdirs() }
            val salida = File(carpeta, "Respaldo_PagoListo_${LocalDate.now()}.zip")
            ZipOutputStream(FileOutputStream(salida)).use { zip ->
                zip.putNextEntry(ZipEntry("datos.json"))
                zip.write(json.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                pagos.mapNotNull { it.archivo }.distinct().forEach { nombre ->
                    val f = repo.archivos.file(nombre)
                    if (f.exists()) {
                        zip.putNextEntry(ZipEntry("comprobantes/$nombre"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            salida
        }
    }

    /** Reemplaza todos los datos actuales por los del respaldo .zip. Devuelve (cuentas, pagos). */
    suspend fun restaurar(origen: Uri): Pair<Int, Int> {
        val temporal = File(context.cacheDir, "restaurar")
        val (cuentas, pagos) = withContext(Dispatchers.IO) {
            temporal.deleteRecursively()
            temporal.mkdirs()
            var json: String? = null
            context.contentResolver.openInputStream(origen)?.use { entrada ->
                ZipInputStream(entrada).use { zip ->
                    var e = zip.nextEntry
                    while (e != null) {
                        if (!e.isDirectory) {
                            if (e.name == "datos.json") {
                                json = zip.readBytes().toString(Charsets.UTF_8)
                            } else if (e.name.startsWith("comprobantes/")) {
                                // Solo el nombre base: evita rutas maliciosas dentro del zip.
                                val nombre = File(e.name).name
                                if (nombre.isNotBlank()) {
                                    FileOutputStream(File(temporal, nombre)).use { zip.copyTo(it) }
                                }
                            }
                        }
                        zip.closeEntry()
                        e = zip.nextEntry
                    }
                }
            } ?: throw IOException("No se pudo abrir el archivo")
            desdeJson(json ?: throw IOException("El archivo no es un respaldo de PagoListo"))
        }
        aplicar(repo, cuentas, pagos, temporal)
        withContext(Dispatchers.IO) { temporal.deleteRecursively() }
        return cuentas.size to pagos.size
    }
}
