@file:OptIn(ExperimentalMaterial3Api::class)

package cl.pagosaldia.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cl.pagosaldia.data.Seguridad
import cl.pagosaldia.sistema.Actualizaciones
import cl.pagosaldia.sistema.Biometria

@Composable
fun AjustesScreen(onVolver: () -> Unit, onRespaldo: () -> Unit) {
    val repo = LocalRepo.current
    val seg = repo.seguridad
    val context = LocalContext.current
    val actualizador = LocalActualizador.current
    // Se lee para refrescar la pantalla cuando cambia la configuración de seguridad.
    val version = seg.cambios.collectAsState().value
    val biometriaDisponible = remember { Biometria.disponible(context) }

    var activando by remember { mutableStateOf(false) }
    var cambiandoClave by remember { mutableStateOf(false) }
    var verificarPara by remember { mutableStateOf<String?>(null) } // "desactivar" o "cambiar"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajustes") },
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
            // ---------- Seguridad ----------
            SeccionAjustes("Seguridad") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Bloquear al salir de la app", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Al cerrarla o cambiar de app, pedirá la clave o la huella para volver a entrar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = version >= 0 && seg.activa,
                        onCheckedChange = { activar -> if (activar) activando = true else verificarPara = "desactivar" }
                    )
                }

                if (seg.activa) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Forma de desbloqueo", style = MaterialTheme.typography.labelLarge)
                    OpcionAjuste(
                        icono = Icons.Outlined.Password,
                        texto = "Clave numérica",
                        elegida = seg.metodo == Seguridad.Metodo.CLAVE,
                        habilitada = true
                    ) { seg.cambiarMetodo(Seguridad.Metodo.CLAVE) }
                    OpcionAjuste(
                        icono = Icons.Outlined.Fingerprint,
                        texto = if (biometriaDisponible) "Huella o rostro" else "Huella o rostro (configúralo primero en el teléfono)",
                        elegida = seg.metodo == Seguridad.Metodo.BIOMETRIA,
                        habilitada = biometriaDisponible
                    ) { seg.cambiarMetodo(Seguridad.Metodo.BIOMETRIA) }
                    TextButton(onClick = { verificarPara = "cambiar" }) { Text("Cambiar clave") }
                }
            }

            // ---------- Respaldo ----------
            SeccionAjustes("Copia de seguridad") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onRespaldo)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Respaldo y Google Drive", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            repo.sesion.email ?: "Sin cuenta conectada",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null)
                }
            }

            // ---------- Actualizaciones ----------
            SeccionAjustes("Actualizaciones") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Versión ${Actualizaciones.versionActual}", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (actualizador.desdePlay) "Instalada desde Google Play: se actualiza con Play Store."
                            else "Instalada desde APK: las versiones nuevas se descargan desde GitHub.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = { actualizador.buscar(manual = true) },
                    enabled = !actualizador.buscando,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (actualizador.buscando) "Buscando…" else "Buscar actualizaciones")
                }
            }
        }
    }

    if (activando) {
        DialogoClave(
            titulo = "Activar bloqueo",
            elegirMetodo = true,
            metodoInicial = if (biometriaDisponible) Seguridad.Metodo.BIOMETRIA else Seguridad.Metodo.CLAVE,
            biometriaDisponible = biometriaDisponible,
            onListo = { clave, metodo ->
                seg.activar(clave, metodo)
                activando = false
                context.aviso("Bloqueo activado")
            },
            onCancelar = { activando = false }
        )
    }

    if (cambiandoClave) {
        DialogoClave(
            titulo = "Nueva clave",
            elegirMetodo = false,
            metodoInicial = seg.metodo,
            biometriaDisponible = biometriaDisponible,
            onListo = { clave, _ ->
                seg.activar(clave, seg.metodo)
                cambiandoClave = false
                context.aviso("Clave cambiada")
            },
            onCancelar = { cambiandoClave = false }
        )
    }

    val motivo = verificarPara
    if (motivo != null) {
        DialogoVerificarClave(
            titulo = if (motivo == "desactivar") "Desactivar bloqueo" else "Cambiar clave",
            onCorrecta = {
                verificarPara = null
                if (motivo == "desactivar") {
                    seg.desactivar()
                    context.aviso("Bloqueo desactivado")
                } else {
                    cambiandoClave = true
                }
            },
            onCancelar = { verificarPara = null }
        )
    }
}

@Composable
private fun SeccionAjustes(titulo: String, contenido: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            titulo,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp)
        )
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = contenido)
        }
    }
}

@Composable
private fun OpcionAjuste(icono: ImageVector, texto: String, elegida: Boolean, habilitada: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = habilitada, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = elegida, onClick = onClick, enabled = habilitada)
        Icon(icono, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            texto,
            style = MaterialTheme.typography.bodyMedium,
            color = if (habilitada) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
