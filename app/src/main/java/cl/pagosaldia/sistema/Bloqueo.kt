package cl.pagosaldia.sistema

import android.os.SystemClock

/**
 * Evita bloquear la app cuando ella misma abre otra pantalla del sistema
 * (cámara, selector de archivos, compartir, permisos de Google, instalador).
 * La excepción dura unos segundos y se anula en cuanto la app vuelve al frente.
 */
object Bloqueo {
    @Volatile
    private var omitirHasta = 0L

    fun permitirSalida() {
        omitirHasta = SystemClock.elapsedRealtime() + 15_000L
    }

    fun debeOmitir(): Boolean = SystemClock.elapsedRealtime() < omitirHasta

    fun reiniciar() {
        omitirHasta = 0L
    }
}
