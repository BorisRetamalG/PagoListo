package cl.pagosaldia.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import cl.pagosaldia.drive.DriveApi
import cl.pagosaldia.drive.DriveSync
import cl.pagosaldia.drive.GoogleAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import cl.pagosaldia.sistema.Bloqueo

class ConectorGoogle(val conectar: () -> Unit, val conectando: Boolean)

/**
 * Inicio de sesión con Google + permiso para guardar en Drive.
 * Google muestra el selector de cuenta y la pantalla de permisos; al aceptar,
 * se guarda la cuenta y se activa el respaldo automático.
 */
@Composable
fun rememberConectorGoogle(onConectado: () -> Unit): ConectorGoogle {
    val context = LocalContext.current
    val repo = LocalRepo.current
    val scope = rememberCoroutineScope()
    var conectando by remember { mutableStateOf(false) }
    val alConectar by rememberUpdatedState(onConectado)

    fun completar(token: String?) {
        if (token == null) {
            conectando = false
            context.aviso("Google no entregó el permiso. Intenta nuevamente.")
            return
        }
        scope.launch {
            try {
                val (email, nombre) = withContext(Dispatchers.IO) { DriveApi(token).usuario() }
                repo.sesion.iniciar(email, nombre)
                DriveSync.programarDiario(context.applicationContext)
                DriveSync.programar(context.applicationContext)
                alConectar()
            } catch (e: Exception) {
                context.aviso("No se pudo leer la cuenta: ${GoogleAuth.mensajeError(e)}")
            } finally {
                conectando = false
            }
        }
    }

    val lanzador = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            try {
                completar(GoogleAuth.resultadoDesdeIntent(context, res.data).accessToken)
            } catch (e: Exception) {
                conectando = false
                context.aviso("No se pudo completar el inicio de sesión: ${GoogleAuth.mensajeError(e)}")
            }
        } else {
            conectando = false
            context.aviso("Inicio de sesión cancelado")
        }
    }

    val conectar: () -> Unit = {
        if (!conectando) {
            conectando = true
            scope.launch {
                try {
                    val r = GoogleAuth.autorizar(context)
                    val pantalla = r.pendingIntent
                    if (r.hasResolution() && pantalla != null) {
                        Bloqueo.permitirSalida()
                        lanzador.launch(IntentSenderRequest.Builder(pantalla.intentSender).build())
                    } else {
                        completar(r.accessToken)
                    }
                } catch (e: Exception) {
                    conectando = false
                    context.aviso(GoogleAuth.mensajeError(e))
                }
            }
        }
    }

    return ConectorGoogle(conectar, conectando)
}
