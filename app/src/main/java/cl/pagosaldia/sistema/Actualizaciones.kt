package cl.pagosaldia.sistema

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.core.content.FileProvider
import cl.pagosaldia.BuildConfig
import cl.pagosaldia.drive.esperar
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Dos formas de actualizar:
 *  - Instalada desde Google Play → aviso y actualización con Google Play (In-App Updates).
 *  - Instalada desde un APK → consulta version.json (publicado por GitHub Actions),
 *    descarga el APK nuevo y abre el instalador de Android.
 */
object Actualizaciones {

    private const val PAQUETE_PLAY = "com.android.vending"

    class Disponible(val codigo: Int, val nombre: String, val urlApk: String, val notas: String)

    val versionActual: String get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    fun origen(ctx: Context): String? = try {
        if (Build.VERSION.SDK_INT >= 30) {
            ctx.packageManager.getInstallSourceInfo(ctx.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.getInstallerPackageName(ctx.packageName)
        }
    } catch (e: Exception) {
        null
    }

    fun desdePlay(ctx: Context): Boolean = origen(ctx) == PAQUETE_PLAY

    /** Dirección de version.json, o null si esta copia no la tiene configurada. */
    fun urlVersion(): String? = BuildConfig.URL_ACTUALIZACIONES.takeIf { it.startsWith("https://") }

    // ---------- APK ----------

    suspend fun buscarApk(): Disponible? = withContext(Dispatchers.IO) {
        val url = urlVersion() ?: return@withContext null
        val con = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            val codigo = con.responseCode
            if (codigo == 404) return@withContext null // aún no hay versiones publicadas
            if (codigo !in 200..299) throw IOException("el servidor respondió $codigo")
            val json = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
            val codigoNuevo = json.getInt("versionCode")
            if (codigoNuevo <= BuildConfig.VERSION_CODE) null
            else Disponible(
                codigo = codigoNuevo,
                nombre = json.optString("versionName", codigoNuevo.toString()),
                urlApk = json.getString("apk"),
                notas = json.optString("notas", "")
            )
        } finally {
            con.disconnect()
        }
    }

    suspend fun descargar(ctx: Context, d: Disponible, progreso: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val carpeta = File(ctx.cacheDir, "actualizaciones").apply {
            deleteRecursively()
            mkdirs()
        }
        val destino = File(carpeta, "PagoListo-${d.nombre}.apk")
        val con = (URL(d.urlApk).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            if (con.responseCode !in 200..299) throw IOException("no se pudo descargar (código ${con.responseCode})")
            val total = con.contentLengthLong
            var leidos = 0L
            var ultimo = -1
            con.inputStream.use { entrada ->
                FileOutputStream(destino).use { salida ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = entrada.read(buffer)
                        if (n < 0) break
                        salida.write(buffer, 0, n)
                        leidos += n
                        if (total > 0) {
                            val pct = (leidos * 100 / total).toInt()
                            if (pct != ultimo) {
                                ultimo = pct
                                progreso(pct / 100f)
                            }
                        }
                    }
                }
            }
        } finally {
            con.disconnect()
        }
        destino
    }

    /** Abre el instalador de Android. Devuelve false si primero hay que dar el permiso de instalar apps. */
    fun instalar(ctx: Context, apk: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            Bloqueo.permitirSalida()
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        Bloqueo.permitirSalida()
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }

    // ---------- Google Play ----------

    suspend fun buscarEnPlay(ctx: Context): AppUpdateInfo? {
        val info = AppUpdateManagerFactory.create(ctx).appUpdateInfo.esperar()
        return if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) info else null
    }

    fun actualizarConPlay(ctx: Context, info: AppUpdateInfo, lanzador: ActivityResultLauncher<IntentSenderRequest>) {
        if (info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
            Bloqueo.permitirSalida()
            AppUpdateManagerFactory.create(ctx).startUpdateFlowForResult(
                info, lanzador, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
            )
        } else {
            abrirFichaPlay(ctx)
        }
    }

    fun abrirFichaPlay(ctx: Context) {
        Bloqueo.permitirSalida()
        val id = ctx.packageName
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
