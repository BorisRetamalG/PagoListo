package cl.pagosaldia.sistema

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Huella / reconocimiento facial del teléfono (BiometricPrompt). */
object Biometria {

    /** El teléfono tiene huella o rostro configurado. */
    fun disponible(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    /** El teléfono tiene bloqueo de pantalla (PIN, patrón, contraseña o biometría). */
    fun telefonoProtegido(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    /**
     * @param conBloqueoDelTelefono true = también acepta el PIN/patrón del teléfono (para recuperar la clave).
     */
    fun pedir(
        actividad: FragmentActivity,
        titulo: String,
        subtitulo: String,
        conBloqueoDelTelefono: Boolean,
        alExito: () -> Unit,
        alError: (String) -> Unit
    ) {
        val prompt = BiometricPrompt(
            actividad,
            ContextCompat.getMainExecutor(actividad),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    alExito()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // Cancelar o tocar "Usar clave" no es un error que haya que mostrar.
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        alError(errString.toString())
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(titulo)
            .setSubtitle(subtitulo)
            .apply {
                if (conBloqueoDelTelefono) {
                    setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                } else {
                    setAllowedAuthenticators(BIOMETRIC_WEAK)
                    setNegativeButtonText("Usar clave")
                }
            }
            .build()
        prompt.authenticate(info)
    }
}
