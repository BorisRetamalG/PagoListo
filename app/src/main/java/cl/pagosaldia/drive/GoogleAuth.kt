package cl.pagosaldia.drive

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.Scopes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** No hay permiso vigente: el usuario debe volver a conectar su cuenta de Google. */
class SinPermisoGoogle : Exception("Debes volver a conectar tu cuenta de Google")

/**
 * Inicio de sesión con Google + permiso de Drive, con AuthorizationClient (Google Identity Services).
 *
 * Permisos solicitados:
 *  - drive.file: la app SOLO puede ver y modificar los archivos que ella misma crea en tu Drive.
 *  - email y profile: para mostrar con qué cuenta estás conectado.
 */
object GoogleAuth {

    private val PERMISOS = listOf(
        Scope(Scopes.DRIVE_FILE),
        Scope(Scopes.EMAIL),
        Scope(Scopes.PROFILE)
    )

    private fun solicitud(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(PERMISOS)
            .build()

    /** Si el usuario aún no ha dado permiso, el resultado trae una pantalla (pendingIntent) que se debe mostrar. */
    suspend fun autorizar(context: Context): AuthorizationResult =
        Identity.getAuthorizationClient(context).authorize(solicitud()).esperar()

    fun resultadoDesdeIntent(context: Context, data: Intent?): AuthorizationResult =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(
            requireNotNull(data) { "Google no entregó respuesta" }
        )

    /** Token de acceso sin mostrar pantallas (para respaldos automáticos). */
    suspend fun tokenSilencioso(context: Context): String {
        val r = autorizar(context)
        if (r.hasResolution()) throw SinPermisoGoogle()
        return r.accessToken ?: throw SinPermisoGoogle()
    }

    fun mensajeError(e: Throwable): String {
        if (e is SinPermisoGoogle) return e.message ?: "Debes volver a conectar tu cuenta"
        if (e is ApiException) {
            return when (e.statusCode) {
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "Falta configurar el acceso a Google (proyecto de Google Cloud, ver LEEME)."
                CommonStatusCodes.NETWORK_ERROR -> "Sin conexión a internet."
                CommonStatusCodes.CANCELED -> "Inicio de sesión cancelado."
                else -> "Error de Google (código ${e.statusCode})."
            }
        }
        return e.message ?: "Error desconocido"
    }
}

/** Espera el resultado de una Task de Google Play Services dentro de una corrutina. */
suspend fun <T> Task<T>.esperar(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { resultado -> cont.resume(resultado) }
    addOnFailureListener { error -> cont.resumeWithException(error) }
    addOnCanceledListener { cont.cancel() }
}
