package cl.pagosaldia.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import cl.pagosaldia.sistema.Bloqueo

/**
 * Guarda los comprobantes (fotos o PDF) dentro del almacenamiento privado de la app,
 * de modo que no se pierden aunque se borre la foto original de la galería.
 */
class FileStore(private val context: Context) {

    companion object {
        const val TIPO_IMAGEN = "imagen"
        const val TIPO_PDF = "pdf"
        private const val LADO_MAX = 2000
    }

    val dir: File get() = File(context.filesDir, "comprobantes").also { it.mkdirs() }

    fun file(nombre: String) = File(dir, nombre)

    fun uri(f: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)

    fun borrar(nombre: String) {
        file(nombre).delete()
    }

    private fun nuevoNombre(ext: String) =
        "comp_${System.currentTimeMillis()}_${(1000..9999).random()}.$ext"

    // ---------- Importar ----------

    /** Archivo temporal donde la app de cámara dejará la foto. */
    fun nuevoArchivoCamara(): Pair<File, Uri> {
        val carpeta = File(context.cacheDir, "camara").also { it.mkdirs() }
        val f = File(carpeta, "foto_${System.currentTimeMillis()}.jpg")
        return f to uri(f)
    }

    suspend fun importarFoto(f: File): Pair<String, String> = withContext(Dispatchers.IO) {
        try {
            if (!f.exists() || f.length() == 0L) throw IOException("No se recibió la foto")
            guardarImagen { FileInputStream(f) }
        } finally {
            f.delete()
        }
    }

    /** Importa una imagen o un PDF elegido por el usuario. Devuelve (nombre, tipo). */
    suspend fun importar(origen: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val mime = cr.getType(origen).orEmpty()
        val esPdf = mime == "application/pdf" || cr.openInputStream(origen)?.use { s ->
            val b = ByteArray(4)
            s.read(b) == 4 && String(b, Charsets.US_ASCII) == "%PDF"
        } == true

        if (esPdf) {
            val nombre = nuevoNombre("pdf")
            cr.openInputStream(origen)?.use { entrada ->
                FileOutputStream(file(nombre)).use { salida -> entrada.copyTo(salida) }
            } ?: throw IOException("No se pudo leer el archivo")
            nombre to TIPO_PDF
        } else {
            guardarImagen { cr.openInputStream(origen) ?: throw IOException("No se pudo leer la imagen") }
        }
    }

    /** Reduce la imagen a un tamaño razonable, corrige la rotación y la guarda como JPEG. */
    private fun guardarImagen(abrir: () -> InputStream): Pair<String, String> {
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        abrir().use { BitmapFactory.decodeStream(it, null, limites) }
        if (limites.outWidth <= 0 || limites.outHeight <= 0) {
            throw IOException("El archivo no es una imagen ni un PDF válido")
        }
        val opciones = BitmapFactory.Options().apply {
            inSampleSize = muestra(limites.outWidth, limites.outHeight, LADO_MAX)
        }
        val original = abrir().use { BitmapFactory.decodeStream(it, null, opciones) }
            ?: throw IOException("No se pudo leer la imagen")

        val rotacion = try {
            abrir().use { ExifInterface(it).rotationDegrees }
        } catch (e: Exception) {
            0
        }

        val escala = minOf(1f, LADO_MAX.toFloat() / maxOf(original.width, original.height))
        val m = Matrix()
        if (escala < 1f) m.postScale(escala, escala)
        if (rotacion != 0) m.postRotate(rotacion.toFloat())
        var resultado = if (m.isIdentity) original
        else Bitmap.createBitmap(original, 0, 0, original.width, original.height, m, true)

        if (resultado.hasAlpha()) {
            // JPEG no tiene transparencia: se pone fondo blanco para que no quede negro.
            val opaco = Bitmap.createBitmap(resultado.width, resultado.height, Bitmap.Config.ARGB_8888)
            Canvas(opaco).apply {
                drawColor(Color.WHITE)
                drawBitmap(resultado, 0f, 0f, null)
            }
            if (resultado !== original) resultado.recycle()
            resultado = opaco
        }

        val nombre = nuevoNombre("jpg")
        FileOutputStream(file(nombre)).use { resultado.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        if (resultado !== original) original.recycle()
        resultado.recycle()
        return nombre to TIPO_IMAGEN
    }

    private fun muestra(ancho: Int, alto: Int, max: Int): Int {
        var s = 1
        while (maxOf(ancho, alto) / (s * 2) >= max) s *= 2
        return s
    }

    // ---------- Mostrar ----------

    /** Imagen pequeña para mostrar en pantalla (primera página si es PDF). */
    fun miniatura(nombre: String, tipo: String, max: Int): Bitmap? = try {
        val f = file(nombre)
        when {
            !f.exists() -> null
            tipo == TIPO_PDF -> conPdf(f) { r -> renderPagina(r, 0, max) }
            else -> cargarImagen(f, max)
        }
    } catch (e: Exception) {
        null
    }

    fun cargarImagen(f: File, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) return null
        val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply {
            inSampleSize = muestra(o.outWidth, o.outHeight, max)
        }) ?: return null
        val escala = max.toFloat() / maxOf(bmp.width, bmp.height)
        if (escala >= 1f) return bmp
        val chica = Bitmap.createScaledBitmap(
            bmp, (bmp.width * escala).toInt().coerceAtLeast(1), (bmp.height * escala).toInt().coerceAtLeast(1), true
        )
        if (chica !== bmp) bmp.recycle()
        return chica
    }

    fun <T> conPdf(f: File, bloque: (PdfRenderer) -> T): T {
        val pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try {
            PdfRenderer(pfd)
        } catch (e: Exception) {
            pfd.close()
            throw e
        }
        try {
            return bloque(renderer)
        } finally {
            renderer.close()
        }
    }

    fun renderPagina(r: PdfRenderer, indice: Int, max: Int): Bitmap? {
        if (indice >= r.pageCount) return null
        val pagina = r.openPage(indice)
        try {
            val escala = max.toFloat() / maxOf(pagina.width, pagina.height)
            val bmp = Bitmap.createBitmap(
                (pagina.width * escala).toInt().coerceAtLeast(1),
                (pagina.height * escala).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            bmp.eraseColor(Color.WHITE)
            pagina.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bmp
        } finally {
            pagina.close()
        }
    }

    // ---------- Abrir / compartir ----------

    fun abrirComprobante(ctx: Context, nombre: String, tipo: String) =
        abrirArchivo(ctx, file(nombre), if (tipo == TIPO_PDF) "application/pdf" else "image/jpeg")

    fun abrirArchivo(ctx: Context, f: File, mime: String) {
        if (!f.exists()) {
            Toast.makeText(ctx, "El archivo ya no existe", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri(f), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            Bloqueo.permitirSalida()
            ctx.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "No hay una aplicación instalada para abrir este archivo", Toast.LENGTH_LONG).show()
        }
    }

    fun compartirArchivo(ctx: Context, f: File, mime: String, titulo: String) {
        val u = uri(f)
        val intent = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, u)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(f.name, u)
        try {
            Bloqueo.permitirSalida()
            ctx.startActivity(Intent.createChooser(intent, titulo))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "No hay aplicaciones para compartir", Toast.LENGTH_LONG).show()
        }
    }
}
