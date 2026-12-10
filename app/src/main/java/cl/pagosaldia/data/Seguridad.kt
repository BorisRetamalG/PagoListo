package cl.pagosaldia.data

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Bloqueo de la app con clave numérica o biometría (huella/rostro).
 * La clave no se guarda: solo su huella criptográfica (PBKDF2 con sal aleatoria).
 */
class Seguridad(context: Context) {

    enum class Metodo { CLAVE, BIOMETRIA }

    sealed class Resultado {
        object Correcta : Resultado()
        object Incorrecta : Resultado()
        class Espera(val segundos: Long) : Resultado()
    }

    private val prefs = context.getSharedPreferences("seguridad", Context.MODE_PRIVATE)

    private val _cambios = MutableStateFlow(0)
    val cambios: StateFlow<Int> = _cambios.asStateFlow()

    private val _bloqueada = MutableStateFlow(prefs.getBoolean("activa", false))
    /** true mientras la pantalla de bloqueo debe mostrarse. */
    val bloqueada: StateFlow<Boolean> = _bloqueada.asStateFlow()

    /** Momento (reloj del sistema desde el arranque) hasta el que hay que esperar tras varios errores. */
    @Volatile
    private var esperaHasta = 0L

    val activa: Boolean get() = prefs.getBoolean("activa", false)

    val metodo: Metodo
        get() = if (prefs.getString("metodo", "clave") == "biometria") Metodo.BIOMETRIA else Metodo.CLAVE

    /** Cantidad de dígitos de la clave (para mostrar los puntos y validar al completar). */
    val largoClave: Int get() = prefs.getInt("largo", 4)

    private fun avisar() = _cambios.update { it + 1 }

    fun activar(clave: String, metodo: Metodo) {
        val sal = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putBoolean("activa", true)
            .putString("metodo", if (metodo == Metodo.BIOMETRIA) "biometria" else "clave")
            .putString("sal", Base64.encodeToString(sal, Base64.NO_WRAP))
            .putString("huella", Base64.encodeToString(derivar(clave, sal), Base64.NO_WRAP))
            .putInt("largo", clave.length)
            .putInt("fallos", 0)
            .apply()
        avisar()
    }

    fun cambiarMetodo(metodo: Metodo) {
        prefs.edit().putString("metodo", if (metodo == Metodo.BIOMETRIA) "biometria" else "clave").apply()
        avisar()
    }

    fun desactivar() {
        prefs.edit().clear().apply()
        _bloqueada.value = false
        avisar()
    }

    fun bloquear() {
        if (activa) _bloqueada.value = true
    }

    fun desbloquear() {
        prefs.edit().putInt("fallos", 0).apply()
        esperaHasta = 0L
        _bloqueada.value = false
    }

    /** Compara la clave ingresada. Tras 5 errores impone esperas crecientes (30 s, 60 s, … hasta 15 min). */
    fun verificar(clave: String): Resultado {
        val ahora = SystemClock.elapsedRealtime()
        if (ahora < esperaHasta) return Resultado.Espera((esperaHasta - ahora + 999) / 1000)

        val sal = prefs.getString("sal", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return Resultado.Incorrecta
        val guardada = prefs.getString("huella", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return Resultado.Incorrecta

        if (MessageDigest.isEqual(derivar(clave, sal), guardada)) {
            prefs.edit().putInt("fallos", 0).apply()
            return Resultado.Correcta
        }
        val fallos = prefs.getInt("fallos", 0) + 1
        prefs.edit().putInt("fallos", fallos).apply()
        if (fallos >= 5) {
            val segundos = minOf(30L shl minOf(fallos - 5, 5), 900L)
            esperaHasta = ahora + segundos * 1000
            return Resultado.Espera(segundos)
        }
        return Resultado.Incorrecta
    }

    private fun derivar(clave: String, sal: ByteArray): ByteArray {
        val spec = PBEKeySpec(clave.toCharArray(), sal, 20_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
