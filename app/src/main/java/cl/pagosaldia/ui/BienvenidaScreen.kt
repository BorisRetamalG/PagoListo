package cl.pagosaldia.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cl.pagosaldia.R
import cl.pagosaldia.drive.DriveSync
import cl.pagosaldia.drive.GoogleAuth
import kotlinx.coroutines.launch

/** Primera pantalla al instalar: pide iniciar sesión con Google y el permiso de Drive. */
@Composable
fun BienvenidaScreen(onContinuar: () -> Unit) {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var respaldoEncontrado by remember { mutableStateOf<String?>(null) }
    var restaurando by remember { mutableStateOf(false) }
    var revisando by remember { mutableStateOf(false) }

    val conector = rememberConectorGoogle(onConectado = {
        // Si la app está vacía y ya existe un respaldo en Drive (por ejemplo, teléfono nuevo), se ofrece restaurarlo.
        revisando = true
        scope.launch {
            val vacia = repo.todasLasCuentas().isEmpty()
            val encontrado = if (vacia) {
                runCatching { DriveSync.buscarRespaldo(context.applicationContext) }.getOrNull()
            } else null
            revisando = false
            if (encontrado != null) respaldoEncontrado = encontrado else onContinuar()
        }
    })
    val ocupado = conector.conectando || revisando || restaurando

    Scaffold { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(32.dp))
            // El vector del ícono mide 108 unidades; se amplía para mostrar la zona visible del ícono (72).
            Box(
                Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.icono_app),
                    contentDescription = null,
                    modifier = Modifier.requiredSize(144.dp)
                )
            }
            Spacer(Modifier.height(20.dp))
            Text("PagoListo", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Registra el pago de tus cuentas y guarda el comprobante de cada una.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(28.dp))
            Ventaja(Icons.Outlined.PhotoCamera, "Foto o PDF del comprobante en cada pago")
            Ventaja(Icons.Outlined.Assessment, "Informes en PDF por meses y cuentas")
            Ventaja(Icons.Outlined.CloudDone, "Respaldo automático en tu Google Drive")

            Spacer(Modifier.height(32.dp))
            Button(
                onClick = conector.conectar,
                enabled = !ocupado,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                if (ocupado) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Outlined.AccountCircle, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text("Continuar con Google")
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Se te pedirá permiso para crear la carpeta «PagoListo» en tu Google Drive. " +
                    "La app solo puede ver los archivos que ella misma crea; no tiene acceso al resto de tu Drive.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = {
                    repo.sesion.omitida = true
                    onContinuar()
                },
                enabled = !ocupado
            ) {
                Text("Usar sin cuenta por ahora")
            }
        }
    }

    val fecha = respaldoEncontrado
    if (fecha != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Respaldo encontrado") },
            text = {
                Text("Encontramos un respaldo en tu Google Drive del $fecha. ¿Quieres recuperar tus cuentas, pagos y comprobantes?")
            },
            confirmButton = {
                TextButton(
                    enabled = !restaurando,
                    onClick = {
                        restaurando = true
                        scope.launch {
                            try {
                                val (c, p) = DriveSync.restaurar(context.applicationContext, repo)
                                context.aviso("Se recuperaron $c cuenta(s) y $p pago(s)")
                            } catch (e: Exception) {
                                context.aviso("No se pudo restaurar: ${GoogleAuth.mensajeError(e)}")
                            } finally {
                                restaurando = false
                                respaldoEncontrado = null
                                onContinuar()
                            }
                        }
                    }
                ) { Text(if (restaurando) "Restaurando…" else "Restaurar") }
            },
            dismissButton = {
                TextButton(
                    enabled = !restaurando,
                    onClick = {
                        respaldoEncontrado = null
                        onContinuar()
                    }
                ) { Text("Empezar de cero") }
            }
        )
    }
}

@Composable
private fun Ventaja(icono: ImageVector, texto: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icono, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(texto, style = MaterialTheme.typography.bodyMedium)
    }
}
