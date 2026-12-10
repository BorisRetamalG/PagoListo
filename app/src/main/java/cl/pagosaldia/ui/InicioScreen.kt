@file:OptIn(ExperimentalMaterial3Api::class)

package cl.pagosaldia.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cl.pagosaldia.Fmt
import cl.pagosaldia.data.CuentaResumen

@Composable
fun InicioScreen(
    onAbrirCuenta: (Long) -> Unit,
    onNuevaCuenta: () -> Unit,
    onInforme: () -> Unit,
    onRespaldo: () -> Unit,
    onAjustes: () -> Unit
) {
    val repo = LocalRepo.current
    val cambios by repo.cambios.collectAsState()
    val lista by produceState<List<CuentaResumen>?>(initialValue = null, cambios) {
        value = repo.cuentasResumen()
    }
    var busqueda by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mis cuentas", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = onInforme) {
                        Icon(Icons.Outlined.Assessment, contentDescription = "Generar informe")
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Más opciones")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Respaldo y Google Drive") },
                                leadingIcon = { Icon(Icons.Outlined.Backup, contentDescription = null) },
                                onClick = {
                                    menu = false
                                    onRespaldo()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ajustes") },
                                leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                onClick = {
                                    menu = false
                                    onAjustes()
                                }
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNuevaCuenta,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Nueva cuenta") }
            )
        }
    ) { pad ->
        val l = lista
        when {
            l == null -> Box(Modifier.fillMaxSize().padding(pad))

            l.isEmpty() -> Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                EstadoVacio(
                    icono = Icons.Outlined.Receipt,
                    titulo = "Aún no tienes cuentas",
                    texto = "Agrega tu primera cuenta (luz, agua, gas, internet…) para empezar a registrar sus pagos."
                )
            }

            else -> {
                val q = busqueda.trim()
                val filtrada = if (q.isEmpty()) l else l.filter { r ->
                    listOf(r.cuenta.tipo, r.cuenta.empresa, r.cuenta.numeroCliente, r.cuenta.titular)
                        .any { it.contains(q, ignoreCase = true) }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(pad),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (l.size > 4) {
                        item {
                            OutlinedTextField(
                                value = busqueda,
                                onValueChange = { busqueda = it },
                                placeholder = { Text("Buscar por empresa, tipo, N° o titular") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                trailingIcon = if (busqueda.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { busqueda = "" }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda")
                                        }
                                    }
                                } else null,
                                singleLine = true,
                                shape = RoundedCornerShape(28.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                            )
                        }
                    }
                    item {
                        Text(
                            if (q.isEmpty()) "${l.size} ${if (l.size == 1) "cuenta" else "cuentas"}"
                            else "${filtrada.size} resultado(s)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(filtrada, key = { it.cuenta.id }) { r ->
                        TarjetaCuenta(r, onClick = { onAbrirCuenta(r.cuenta.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TarjetaCuenta(r: CuentaResumen, onClick: () -> Unit) {
    val c = r.cuenta
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconoTipo(c.tipo)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    c.tipo.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 0.8.sp,
                    maxLines = 1
                )
                Text(
                    c.empresa,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "N° ${c.numeroCliente} · ${c.titular}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                val u = r.ultimoPago
                if (u != null) {
                    Text(Fmt.monto(u.monto), style = MaterialTheme.typography.titleSmall)
                    Text(
                        Fmt.mesCorto(u.periodo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "Sin pagos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
