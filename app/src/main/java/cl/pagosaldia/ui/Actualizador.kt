package cl.pagosaldia.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cl.pagosaldia.sistema.Actualizaciones
import com.google.android.play.core.appupdate.AppUpdateInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

val LocalActualizador = staticCompositionLocalOf<Actualizador> { error("Actualizador no disponible") }

/** Estado de la búsqueda, descarga e instalación de versiones nuevas. */
class Actualizador(
    private val context: Context,
    private val scope: CoroutineScope,
    private val lanzadorPlay: ActivityResultLauncher<IntentSenderRequest>
) {
    var versionApk by mutableStateOf<Actualizaciones.Disponible?>(null)
        private set
    var versionPlay by mutableStateOf<AppUpdateInfo?>(null)
        private set
    /** Avance de la descarga (0 a 1), o null si no se está descargando. */
    var progreso by mutableStateOf<Float?>(null)
        private set
    /** APK ya descargado, a la espera de que el usuario autorice instalar apps. */
    var apkPendiente by mutableStateOf<File?>(null)
        private set
    var buscando by mutableStateOf(false)
        private set

    private var buscadoAlIniciar = false

    val desdePlay: Boolean get() = Actualizaciones.desdePlay(context)

    fun buscarAlIniciar() {
        if (buscadoAlIniciar) return
        buscadoAlIniciar = true
        buscar(manual = false)
    }

    fun buscar(manual: Boolean) {
        if (buscando) return
        buscando = true
        scope.launch {
            try {
                when {
                    Actualizaciones.desdePlay(context) -> {
                        val info = Actualizaciones.buscarEnPlay(context)
                        if (info != null) versionPlay = info
                        else if (manual) context.aviso("Ya tienes la última versión (${Actualizaciones.versionActual})")
                    }
                    Actualizaciones.urlVersion() != null -> {
                        val nueva = Actualizaciones.buscarApk()
                        if (nueva != null) versionApk = nueva
                        else if (manual) context.aviso("Ya tienes la última versión (${Actualizaciones.versionActual})")
                    }
                    manual -> context.aviso("Esta copia de la app no tiene configurada la búsqueda de versiones (ver LEEME).")
                }
            } catch (e: Exception) {
                if (manual) context.aviso("No se pudo buscar actualizaciones: ${e.message ?: "sin conexión"}")
            } finally {
                buscando = false
            }
        }
    }

    fun descargarEInstalar() {
        val nueva = versionApk ?: return
        versionApk = null
        progreso = 0f
        scope.launch {
            try {
                val apk = Actualizaciones.descargar(context, nueva) { p ->
                    scope.launch { progreso = p }
                }
                progreso = null
                if (!Actualizaciones.instalar(context, apk)) {
                    apkPendiente = apk
                    context.aviso("Activa «Permitir de esta fuente» para PagoListo y vuelve a la app.")
                }
            } catch (e: Exception) {
                progreso = null
                context.aviso("No se pudo descargar la actualización: ${e.message ?: "error"}")
            }
        }
    }

    fun reintentarInstalacion() {
        val apk = apkPendiente ?: return
        if (Actualizaciones.instalar(context, apk)) apkPendiente = null
    }

    fun actualizarConPlay() {
        val info = versionPlay ?: return
        versionPlay = null
        Actualizaciones.actualizarConPlay(context, info, lanzadorPlay)
    }

    fun descartar() {
        versionApk = null
        versionPlay = null
        apkPendiente = null
    }
}

@Composable
fun rememberActualizador(): Actualizador {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lanzador = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    return remember { Actualizador(context, scope, lanzador) }
}

/** Avisos de versión nueva (se muestran sobre cualquier pantalla). */
@Composable
fun DialogosActualizacion(a: Actualizador) {
    val apk = a.versionApk
    val play = a.versionPlay
    val progreso = a.progreso
    val pendiente = a.apkPendiente

    when {
        progreso != null -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Descargando actualización") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth())
                    Text("${(progreso * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {}
        )

        apk != null -> AlertDialog(
            onDismissRequest = { a.descartar() },
            title = { Text("Nueva versión disponible") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("PagoListo ${apk.nombre} está lista para instalar. Tienes la versión ${Actualizaciones.versionActual}.")
                    if (apk.notas.isNotBlank()) {
                        Text(apk.notas, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "Tus cuentas, pagos y comprobantes se mantienen al actualizar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { a.descargarEInstalar() }) { Text("Descargar e instalar") } },
            dismissButton = { TextButton(onClick = { a.descartar() }) { Text("Más tarde") } }
        )

        play != null -> AlertDialog(
            onDismissRequest = { a.descartar() },
            title = { Text("Actualización disponible") },
            text = { Text("Hay una versión nueva de PagoListo en Google Play.") },
            confirmButton = { TextButton(onClick = { a.actualizarConPlay() }) { Text("Actualizar") } },
            dismissButton = { TextButton(onClick = { a.descartar() }) { Text("Más tarde") } }
        )

        pendiente != null -> AlertDialog(
            onDismissRequest = { a.descartar() },
            title = { Text("Instalar actualización") },
            text = { Text("La versión nueva ya está descargada. Si ya diste el permiso para instalar, toca «Instalar».") },
            confirmButton = { TextButton(onClick = { a.reintentarInstalacion() }) { Text("Instalar") } },
            dismissButton = { TextButton(onClick = { a.descartar() }) { Text("Cancelar") } }
        )
    }
}
