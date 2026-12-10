@file:OptIn(ExperimentalMaterial3Api::class)

package cl.pagosaldia.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cl.pagosaldia.data.Respaldo
import cl.pagosaldia.drive.DriveSync
import cl.pagosaldia.drive.GoogleAuth
import cl.pagosaldia.drive.SinPermisoGoogle
import cl.pagosaldia.drive.textoUltimoRespaldo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import cl.pagosaldia.sistema.Bloqueo

@Composable
fun RespaldoScreen(onVolver: () -> Unit) {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val respaldo = remember { Respaldo(context.applicationContext, repo) }
    // Se lee para que la pantalla se actualice cuando cambia la sesión.
    val versionSesion = repo.sesion.cambios.collectAsState().value

    var trabajando by remember { mutableStateOf(false) }
    var archivoCreado by remember { mutableStateOf<File?>(null) }
    var porRestaurar by rememberSaveable { mutableStateOf<Uri?>(null) }
    var confirmarDrive by remember { mutableStateOf(false) }
    var confirmarDesconectar by remember { mutableStateOf(false) }

    val conector = rememberConectorGoogle(onConectado = { context.aviso("Cuenta conectada. El respaldo en Drive quedó activado.") })

    val guardar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { destino ->
        val f = archivoCreado
        if (destino != null && f != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(destino)?.use { salida ->
                            f.inputStream().use { it.copyTo(salida) }
                        } ?: throw IOException("sin acceso")
                    }
                    context.aviso("Respaldo guardado")
                } catch (e: Exception) {
                    context.aviso("No se pudo guardar el respaldo")
                }
            }
        }
    }

    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) porRestaurar = uri
    }

    fun crear(despues: (File) -> Unit) {
        trabajando = true
        scope.launch {
            try {
                val f = respaldo.crear()
                archivoCreado = f
                despues(f)
            } catch (e: Exception) {
                context.aviso("No se pudo crear el respaldo: ${e.message ?: "error desconocido"}")
            } finally {
                trabajando = false
            }
        }
    }

    fun respaldarEnDrive() {
        trabajando = true
        scope.launch {
            try {
                DriveSync.respaldar(context.applicationContext, repo)
                context.aviso("Respaldo en Google Drive completado")
            } catch (e: SinPermisoGoogle) {
                context.aviso("Google pide confirmar el permiso nuevamente")
                conector.conectar()
            } catch (e: Exception) {
                context.aviso("No se pudo respaldar: ${GoogleAuth.mensajeError(e)}")
            } finally {
                trabajando = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Respaldo y Google Drive") },
                navigationIcon = {
                    IconButton(onClick = onVolver) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ---------- Google Drive ----------
            Tarjeta {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("Google Drive", style = MaterialTheme.typography.titleMedium)
                }
                if (versionSesion >= 0 && repo.sesion.conectada) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            repo.sesion.nombre?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                            Text(
                                repo.sesion.email ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        "Tus datos y comprobantes se respaldan automáticamente en la carpeta «PagoListo» de tu Drive " +
                            "cada vez que registras o modificas algo, y además una vez al día.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(textoUltimoRespaldo(repo.sesion.ultimoRespaldo), style = MaterialTheme.typography.labelLarge)
                    repo.sesion.estadoDrive?.let { problema ->
                        Text(problema, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = { respaldarEnDrive() },
                        enabled = !trabajando,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Respaldar ahora")
                    }
                    OutlinedButton(
                        onClick = { confirmarDrive = true },
                        enabled = !trabajando,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Restaurar desde Drive")
                    }
                    TextButton(onClick = { confirmarDesconectar = true }, enabled = !trabajando) {
                        Text("Desconectar cuenta")
                    }
                } else {
                    Text(
                        "Conecta tu cuenta de Google para respaldar automáticamente tus datos y comprobantes en tu Drive.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = conector.conectar,
                        enabled = !trabajando && !conector.conectando,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Conectar con Google")
                    }
                }
            }

            // ---------- Archivo local ----------
            Tarjeta {
                Text("Respaldo en archivo", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Genera un archivo .zip con todos los datos y comprobantes, para guardarlo donde quieras.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        crear { f ->
                            try {
                                Bloqueo.permitirSalida()
                                guardar.launch(f.name)
                            } catch (e: ActivityNotFoundException) {
                                context.aviso("No se puede guardar en este dispositivo")
                            }
                        }
                    },
                    enabled = !trabajando,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Backup, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Guardar respaldo en el teléfono")
                }
                OutlinedButton(
                    onClick = { crear { f -> repo.archivos.compartirArchivo(context, f, "application/zip", "Enviar respaldo") } },
                    enabled = !trabajando,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Enviar por correo, WhatsApp…")
                }
                OutlinedButton(
                    onClick = {
                        try {
                            Bloqueo.permitirSalida()
                            abrir.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        } catch (e: ActivityNotFoundException) {
                            context.aviso("No se encontró un selector de archivos")
                        }
                    },
                    enabled = !trabajando,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Restaurar desde un archivo")
                }
            }

            if (trabajando) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }

    val uri = porRestaurar
    if (uri != null) {
        Confirmar(
            titulo = "¿Restaurar respaldo?",
            texto = "Se borrarán todas las cuentas, pagos y comprobantes actuales y se reemplazarán por los del archivo.",
            botonSi = "Restaurar",
            onSi = {
                porRestaurar = null
                trabajando = true
                scope.launch {
                    try {
                        val (c, p) = respaldo.restaurar(uri)
                        context.aviso("Respaldo restaurado: $c cuenta(s) y $p pago(s)")
                    } catch (e: Exception) {
                        context.aviso("No se pudo restaurar: ${e.message ?: "archivo no válido"}")
                    } finally {
                        trabajando = false
                    }
                }
            },
            onNo = { porRestaurar = null }
        )
    }

    if (confirmarDrive) {
        Confirmar(
            titulo = "¿Restaurar desde Google Drive?",
            texto = "Se reemplazarán los datos de este teléfono por el último respaldo guardado en tu Drive.",
            botonSi = "Restaurar",
            onSi = {
                confirmarDrive = false
                trabajando = true
                scope.launch {
                    try {
                        val (c, p) = DriveSync.restaurar(context.applicationContext, repo)
                        context.aviso("Se recuperaron $c cuenta(s) y $p pago(s)")
                    } catch (e: Exception) {
                        context.aviso("No se pudo restaurar: ${GoogleAuth.mensajeError(e)}")
                    } finally {
                        trabajando = false
                    }
                }
            },
            onNo = { confirmarDrive = false }
        )
    }

    if (confirmarDesconectar) {
        Confirmar(
            titulo = "¿Desconectar la cuenta de Google?",
            texto = "Se detendrá el respaldo automático. Los archivos que ya están en tu Drive no se borran, " +
                "y tus datos en este teléfono se mantienen.",
            botonSi = "Desconectar",
            onSi = {
                confirmarDesconectar = false
                DriveSync.cancelarTodo(context.applicationContext)
                repo.sesion.cerrar()
            },
            onNo = { confirmarDesconectar = false }
        )
    }
}

@Composable
private fun Tarjeta(contenido: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = contenido)
    }
}
