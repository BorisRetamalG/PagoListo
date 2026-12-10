@file:OptIn(ExperimentalMaterial3Api::class)

package cl.pagosaldia.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cl.pagosaldia.Fmt
import cl.pagosaldia.data.Cuenta
import cl.pagosaldia.data.FileStore
import cl.pagosaldia.data.Pago
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun DetalleCuentaScreen(
    cuentaId: Long,
    onVolver: () -> Unit,
    onEditar: () -> Unit,
    onPago: (Long) -> Unit
) {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cambios by repo.cambios.collectAsState()
    val cuenta by produceState<Cuenta?>(initialValue = null, cambios) { value = repo.cuenta(cuentaId) }
    val pagos by produceState(initialValue = emptyList<Pago>(), cambios) { value = repo.pagos(cuentaId) }
    var confirmar by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onVolver) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = onEditar) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Editar cuenta")
                    }
                    IconButton(onClick = { confirmar = true }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Eliminar cuenta")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onPago(0L) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Registrar pago") }
            )
        }
    ) { pad ->
        val c = cuenta
        if (c == null) {
            Box(Modifier.fillMaxSize().padding(pad))
        } else {
            val porAnio = pagos.groupBy { LocalDate.ofEpochDay(it.fechaPago).year }
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { CabeceraCuenta(c, pagos) }

                item {
                    Text(
                        "Historial de pagos",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
                    )
                }

                if (pagos.isEmpty()) {
                    item {
                        Text(
                            "Aún no hay pagos registrados. Toca «Registrar pago» para agregar el primero.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                porAnio.forEach { (anio, lista) ->
                    item(key = "anio-$anio") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, start = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "$anio",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Total ${Fmt.monto(lista.sumOf { it.monto })}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(lista, key = { it.id }) { p ->
                        FilaPago(
                            p,
                            onClick = { onPago(p.id) },
                            onVer = {
                                val a = p.archivo
                                val t = p.archivoTipo
                                if (a != null && t != null) repo.archivos.abrirComprobante(context, a, t)
                            }
                        )
                    }
                }
            }
        }
    }

    if (confirmar) {
        Confirmar(
            titulo = "¿Eliminar esta cuenta?",
            texto = "Se eliminarán la cuenta, sus ${pagos.size} pago(s) registrados y todos sus comprobantes. Esta acción no se puede deshacer.",
            botonSi = "Eliminar",
            onSi = {
                confirmar = false
                scope.launch {
                    repo.eliminarCuenta(cuentaId)
                    context.aviso("Cuenta eliminada")
                    onVolver()
                }
            },
            onNo = { confirmar = false }
        )
    }
}

@Composable
private fun CabeceraCuenta(c: Cuenta, pagos: List<Pago>) {
    val desde12 = YearMonth.now().minusMonths(11).atDay(1).toEpochDay()
    val total12 = pagos.filter { it.fechaPago >= desde12 }.sumOf { it.monto }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconoTipo(c.tipo, 52.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(c.tipo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(c.empresa, style = MaterialTheme.typography.headlineSmall)
                }
            }
            Spacer(Modifier.height(16.dp))
            Dato("N° de cliente", c.numeroCliente)
            Dato("A nombre de", c.titular)
            if (c.notas.isNotBlank()) Dato("Notas", c.notas)
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row {
                Estadistica("Pagos registrados", pagos.size.toString(), Modifier.weight(1f))
                Estadistica("Últimos 12 meses", Fmt.monto(total12), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Dato(etiqueta: String, valor: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(
            etiqueta,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(118.dp)
        )
        SelectionContainer(Modifier.weight(1f)) {
            Text(valor, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Estadistica(etiqueta: String, valor: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun FilaPago(p: Pago, onClick: () -> Unit, onVer: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(Fmt.mes(p.periodo), style = MaterialTheme.typography.titleSmall)
                val extra = if (p.observacion.isNotBlank()) " · ${p.observacion}" else ""
                Text(
                    "Pagado el ${Fmt.fecha(p.fechaPago)}$extra",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(Fmt.monto(p.monto), style = MaterialTheme.typography.titleMedium)
            if (p.archivo != null) {
                IconButton(onClick = onVer) {
                    Icon(
                        if (p.archivoTipo == FileStore.TIPO_PDF) Icons.Outlined.PictureAsPdf else Icons.Outlined.Image,
                        contentDescription = "Ver comprobante",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Spacer(Modifier.width(48.dp))
            }
        }
    }
}
