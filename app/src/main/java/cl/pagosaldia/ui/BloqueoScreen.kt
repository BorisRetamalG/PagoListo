package cl.pagosaldia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import cl.pagosaldia.R
import cl.pagosaldia.data.Seguridad
import cl.pagosaldia.sistema.Biometria
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pantalla que cubre la app hasta ingresar la clave o validar la huella/rostro. */
@Composable
fun PantallaBloqueo() {
    val repo = LocalRepo.current
    val seg = repo.seguridad
    val context = LocalContext.current
    val actividad = context as? FragmentActivity
    val scope = rememberCoroutineScope()

    var clave by remember { mutableStateOf("") }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var verificando by remember { mutableStateOf(false) }
    val largo = seg.largoClave
    val conBiometria = seg.metodo == Seguridad.Metodo.BIOMETRIA && Biometria.disponible(context)

    fun pedirBiometria() {
        actividad ?: return
        Biometria.pedir(
            actividad,
            titulo = "Desbloquear PagoListo",
            subtitulo = "Usa tu huella o tu rostro",
            conBloqueoDelTelefono = false,
            alExito = { seg.desbloquear() },
            alError = { mensaje = it }
        )
    }

    fun comprobar(ingresada: String) {
        verificando = true
        scope.launch {
            val r = withContext(Dispatchers.Default) { seg.verificar(ingresada) }
            verificando = false
            when (r) {
                is Seguridad.Resultado.Correcta -> seg.desbloquear()
                is Seguridad.Resultado.Incorrecta -> {
                    mensaje = "Clave incorrecta"
                    clave = ""
                }
                is Seguridad.Resultado.Espera -> {
                    mensaje = "Demasiados intentos. Espera ${r.segundos} segundos."
                    clave = ""
                }
            }
            Unit
        }
    }

    fun recuperar() {
        if (actividad == null) return
        if (!Biometria.telefonoProtegido(context)) {
            mensaje = "Tu teléfono no tiene bloqueo de pantalla. Para recuperar el acceso, reinstala la app y " +
                "restaura tu respaldo de Google Drive."
            return
        }
        Biometria.pedir(
            actividad,
            titulo = "Verifica que eres el dueño",
            subtitulo = "Usa el bloqueo de pantalla de tu teléfono",
            conBloqueoDelTelefono = true,
            alExito = {
                seg.desactivar()
                context.aviso("Se quitó el bloqueo de PagoListo. Puedes configurar una clave nueva en Ajustes.")
            },
            alError = { mensaje = it }
        )
    }

    LaunchedEffect(Unit) {
        if (conBiometria) pedirBiometria()
    }

    // Atrás en la pantalla de bloqueo envía la app al fondo (no la desbloquea).
    BackHandler { actividad?.moveTaskToBack(true) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(painterResource(R.drawable.icono_app), contentDescription = null, modifier = Modifier.requiredSize(108.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("PagoListo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (conBiometria) "Usa tu huella o ingresa tu clave" else "Ingresa tu clave",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(28.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(largo) { i ->
                    val lleno = i < clave.length
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (lleno) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                mensaje ?: " ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                minLines = 2
            )
            Spacer(Modifier.height(14.dp))

            TecladoNumerico(
                habilitado = !verificando,
                onDigito = { d ->
                    if (clave.length < largo) {
                        clave += d
                        mensaje = null
                        if (clave.length == largo) comprobar(clave)
                    }
                },
                onBorrar = { if (clave.isNotEmpty()) clave = clave.dropLast(1) },
                onBiometria = if (conBiometria) ({ pedirBiometria() }) else null
            )
            Spacer(Modifier.height(18.dp))
            TextButton(onClick = { recuperar() }) { Text("¿Olvidaste tu clave?") }
        }
    }
}

@Composable
private fun TecladoNumerico(
    habilitado: Boolean,
    onDigito: (String) -> Unit,
    onBorrar: () -> Unit,
    onBiometria: (() -> Unit)?
) {
    val filas = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        filas.forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                fila.forEach { d -> Tecla(habilitado, { onDigito(d) }) { Text(d, style = MaterialTheme.typography.headlineSmall) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            if (onBiometria != null) {
                Tecla(habilitado, onBiometria, transparente = true) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = "Usar huella o rostro", modifier = Modifier.size(30.dp))
                }
            } else {
                Spacer(Modifier.size(72.dp))
            }
            Tecla(habilitado, { onDigito("0") }) { Text("0", style = MaterialTheme.typography.headlineSmall) }
            Tecla(habilitado, onBorrar, transparente = true) {
                Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = "Borrar")
            }
        }
    }
}

@Composable
private fun Tecla(
    habilitado: Boolean,
    onClick: () -> Unit,
    transparente: Boolean = false,
    contenido: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = habilitado,
        shape = CircleShape,
        color = if (transparente) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.size(72.dp)
    ) {
        Box(contentAlignment = Alignment.Center) { contenido() }
    }
}

/** Diálogo para crear o cambiar la clave (y elegir clave o biometría). */
@Composable
fun DialogoClave(
    titulo: String,
    elegirMetodo: Boolean,
    metodoInicial: Seguridad.Metodo,
    biometriaDisponible: Boolean,
    onListo: (clave: String, metodo: Seguridad.Metodo) -> Unit,
    onCancelar: () -> Unit
) {
    var clave by remember { mutableStateOf("") }
    var repetir by remember { mutableStateOf("") }
    var metodo by remember { mutableStateOf(metodoInicial) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (elegirMetodo) {
                    Text("¿Cómo quieres desbloquear la app?", style = MaterialTheme.typography.labelLarge)
                    OpcionMetodo("Clave numérica", metodo == Seguridad.Metodo.CLAVE, true) { metodo = Seguridad.Metodo.CLAVE }
                    OpcionMetodo(
                        if (biometriaDisponible) "Huella o rostro (con la clave como respaldo)"
                        else "Huella o rostro (no configurado en este teléfono)",
                        metodo == Seguridad.Metodo.BIOMETRIA,
                        biometriaDisponible
                    ) { metodo = Seguridad.Metodo.BIOMETRIA }
                }
                Text(
                    if (metodo == Seguridad.Metodo.BIOMETRIA) "Crea también una clave de respaldo de 4 a 8 dígitos:"
                    else "Clave de 4 a 8 dígitos:",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = clave,
                    onValueChange = { v -> clave = v.filter { it.isDigit() }.take(8); error = null },
                    label = { Text("Clave") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = repetir,
                    onValueChange = { v -> repetir = v.filter { it.isDigit() }.take(8); error = null },
                    label = { Text("Repite la clave") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    clave.length < 4 -> "La clave debe tener al menos 4 dígitos"
                    clave != repetir -> "Las claves no coinciden"
                    else -> null
                }
                if (error == null) onListo(clave, metodo)
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}

@Composable
private fun OpcionMetodo(texto: String, elegido: Boolean, habilitado: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = elegido, onClick = onClick, enabled = habilitado)
        Text(
            texto,
            style = MaterialTheme.typography.bodyMedium,
            color = if (habilitado) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Pide la clave actual (para desactivar el bloqueo o cambiar la clave). */
@Composable
fun DialogoVerificarClave(titulo: String, onCorrecta: () -> Unit, onCancelar: () -> Unit) {
    val seg = LocalRepo.current.seguridad
    val scope = rememberCoroutineScope()
    var clave by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = clave,
                    onValueChange = { v -> clave = v.filter { it.isDigit() }.take(8); error = null },
                    label = { Text("Clave actual") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    when (val r = withContext(Dispatchers.Default) { seg.verificar(clave) }) {
                        is Seguridad.Resultado.Correcta -> onCorrecta()
                        is Seguridad.Resultado.Incorrecta -> {
                            error = "Clave incorrecta"
                        }
                        is Seguridad.Resultado.Espera -> {
                            error = "Demasiados intentos. Espera ${r.segundos} segundos."
                        }
                    }
                    Unit
                }
            }) { Text("Continuar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}
