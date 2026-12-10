package cl.pagosaldia.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Datos de la cuenta de Google conectada y del estado del respaldo en Drive. */
class Sesion(context: Context) {

    private val prefs = context.getSharedPreferences("sesion", Context.MODE_PRIVATE)

    private val _cambios = MutableStateFlow(0)
    /** Cambia cada vez que se modifica la sesión, para refrescar la interfaz. */
    val cambios: StateFlow<Int> = _cambios.asStateFlow()

    private fun texto(clave: String): String? = prefs.getString(clave, null)

    private fun guardar(clave: String, valor: String?) {
        prefs.edit().putString(clave, valor).apply()
        _cambios.update { it + 1 }
    }

    var email: String?
        get() = texto("email")
        set(v) = guardar("email", v)

    var nombre: String?
        get() = texto("nombre")
        set(v) = guardar("nombre", v)

    /** El usuario eligió usar la app sin cuenta de Google (puede conectarla después). */
    var omitida: Boolean
        get() = prefs.getBoolean("omitida", false)
        set(v) {
            prefs.edit().putBoolean("omitida", v).apply()
            _cambios.update { it + 1 }
        }

    var carpetaRaiz: String?
        get() = texto("carpeta_raiz")
        set(v) = guardar("carpeta_raiz", v)

    var carpetaComprobantes: String?
        get() = texto("carpeta_comprobantes")
        set(v) = guardar("carpeta_comprobantes", v)

    var carpetaInformes: String?
        get() = texto("carpeta_informes")
        set(v) = guardar("carpeta_informes", v)

    var carpetaHistorial: String?
        get() = texto("carpeta_historial")
        set(v) = guardar("carpeta_historial", v)

    /** Mensaje de problema del último respaldo (null si todo está bien). */
    var estadoDrive: String?
        get() = texto("estado_drive")
        set(v) = guardar("estado_drive", v)

    var ultimoRespaldo: Long
        get() = prefs.getLong("ultimo_respaldo", 0L)
        set(v) {
            prefs.edit().putLong("ultimo_respaldo", v).apply()
            _cambios.update { it + 1 }
        }

    val conectada: Boolean get() = email != null

    /** Ya pasó por la pantalla de bienvenida (conectó su cuenta o eligió seguir sin ella). */
    val bienvenidaVista: Boolean get() = conectada || omitida

    /** Texto para el informe: "Nombre (correo)". */
    val descripcion: String?
        get() {
            val e = email ?: return null
            val n = nombre
            return if (n.isNullOrBlank()) e else "$n ($e)"
        }

    fun iniciar(email: String, nombre: String?) {
        prefs.edit()
            .putString("email", email)
            .putString("nombre", nombre)
            .putBoolean("omitida", false)
            .remove("estado_drive")
            .apply()
        _cambios.update { it + 1 }
    }

    /** Desconecta la cuenta en esta app (los archivos en Drive se conservan). */
    fun cerrar() {
        prefs.edit().clear().putBoolean("omitida", true).apply()
        _cambios.update { it + 1 }
    }
}
