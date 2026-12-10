package cl.pagosaldia.drive

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class DriveException(val codigo: Int, detalle: String) :
    IOException("Google Drive respondió $codigo: ${detalle.take(200)}")

/**
 * Cliente mínimo de la API REST de Google Drive v3 (sin librerías adicionales).
 * Debe usarse fuera del hilo principal.
 */
class DriveApi(private val token: String) {

    companion object {
        const val MIME_CARPETA = "application/vnd.google-apps.folder"
        private const val BASE = "https://www.googleapis.com/drive/v3"
        private const val SUBIDA = "https://www.googleapis.com/upload/drive/v3"
    }

    class Archivo(val id: String, val nombre: String, val modificado: String?)

    private fun cod(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun conexion(url: String, metodo: String = "GET"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = metodo
            setRequestProperty("Authorization", "Bearer $token")
            connectTimeout = 20_000
            readTimeout = 60_000
        }

    private fun respuesta(con: HttpURLConnection): String {
        try {
            val codigo = con.responseCode
            val flujo = if (codigo in 200..299) con.inputStream else con.errorStream
            val texto = flujo?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (codigo !in 200..299) throw DriveException(codigo, texto)
            return texto
        } finally {
            con.disconnect()
        }
    }

    private fun enviarJson(con: HttpURLConnection, cuerpo: JSONObject) {
        con.doOutput = true
        con.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        con.outputStream.use { it.write(cuerpo.toString().toByteArray(Charsets.UTF_8)) }
    }

    /** Correo y nombre de la cuenta conectada. */
    fun usuario(): Pair<String, String?> {
        val json = JSONObject(respuesta(conexion("https://www.googleapis.com/oauth2/v3/userinfo")))
        val email = json.optString("email").ifBlank { throw IOException("Google no entregó el correo de la cuenta") }
        val nombre = json.optString("name").ifBlank { null }
        return email to nombre
    }

    /** Busca archivos con una consulta de Drive (ej: "name = 'x' and trashed = false"). */
    fun buscar(consulta: String): List<Archivo> {
        val lista = ArrayList<Archivo>()
        var pagina: String? = null
        do {
            val url = StringBuilder("$BASE/files?spaces=drive&pageSize=1000")
                .append("&q=").append(cod(consulta))
                .append("&fields=").append(cod("nextPageToken,files(id,name,modifiedTime)"))
            if (pagina != null) url.append("&pageToken=").append(cod(pagina))
            val json = JSONObject(respuesta(conexion(url.toString())))
            val arr: JSONArray = json.optJSONArray("files") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                lista.add(Archivo(o.getString("id"), o.getString("name"), o.optString("modifiedTime").ifBlank { null }))
            }
            pagina = json.optString("nextPageToken").ifBlank { null }
        } while (pagina != null)
        return lista
    }

    /** true si el archivo/carpeta existe y no está en la papelera. */
    fun existe(id: String): Boolean = try {
        val json = JSONObject(respuesta(conexion("$BASE/files/${cod(id)}?fields=id,trashed")))
        !json.optBoolean("trashed", false)
    } catch (e: DriveException) {
        if (e.codigo == 404) false else throw e
    }

    fun crearCarpeta(nombre: String, padre: String?): String {
        val con = conexion("$BASE/files?fields=id", "POST")
        enviarJson(con, JSONObject().apply {
            put("name", nombre)
            put("mimeType", MIME_CARPETA)
            if (padre != null) put("parents", JSONArray().put(padre))
        })
        return JSONObject(respuesta(con)).getString("id")
    }

    /** Sube un archivo nuevo (subida reanudable: sirve para archivos grandes). Devuelve su id. */
    fun subir(f: File, nombre: String, mime: String, padre: String): String {
        val inicio = conexion("$SUBIDA/files?uploadType=resumable&fields=id", "POST")
        inicio.setRequestProperty("X-Upload-Content-Type", mime)
        inicio.setRequestProperty("X-Upload-Content-Length", f.length().toString())
        enviarJson(inicio, JSONObject().apply {
            put("name", nombre)
            put("parents", JSONArray().put(padre))
        })
        val destino: String = try {
            val codigo = inicio.responseCode
            if (codigo !in 200..299) {
                val error = inicio.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                throw DriveException(codigo, error)
            }
            inicio.getHeaderField("Location") ?: throw IOException("Drive no entregó la dirección de subida")
        } finally {
            inicio.disconnect()
        }

        val put = (URL(destino).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            setRequestProperty("Content-Type", mime)
            setFixedLengthStreamingMode(f.length())
            connectTimeout = 20_000
            readTimeout = 180_000
        }
        f.inputStream().use { entrada -> put.outputStream.use { salida -> entrada.copyTo(salida) } }
        return JSONObject(respuesta(put)).getString("id")
    }

    fun descargar(id: String, destino: File) {
        val con = conexion("$BASE/files/${cod(id)}?alt=media")
        try {
            val codigo = con.responseCode
            if (codigo !in 200..299) {
                val error = con.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                throw DriveException(codigo, error)
            }
            con.inputStream.use { entrada -> FileOutputStream(destino).use { entrada.copyTo(it) } }
        } finally {
            con.disconnect()
        }
    }

    fun borrar(id: String) {
        respuesta(conexion("$BASE/files/${cod(id)}", "DELETE"))
    }
}
