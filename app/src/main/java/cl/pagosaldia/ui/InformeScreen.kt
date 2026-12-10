@file:OptIn(ExperimentalMaterial3Api::class)

package cl.pagosaldia.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cl.pagosaldia.Fmt
import cl.pagosaldia.data.Cuenta
import cl.pagosaldia.data.Pago
import cl.pagosaldia.drive.DriveSync
import cl.pagosaldia.drive.GoogleAuth
import cl.pagosaldia.informe.GeneradorInforme
import cl.pagosaldia.periodo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.YearMonth
import cl.pagosaldia.sistema.Bloqueo

private const val MIME_PDF = "application/pdf"
private const val MIME_CSV = "text/csv"

@Composable
fun InformeScreen(onVolver: () -> Unit) {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cambios by repo.cambios.collectAsState()
    val cuentas by produceState<List<Cuenta>?>(initialValue = null, cambios) { value = repo.todasLasCuentas() }

    var meses by rememberSaveable { mutableIntStateOf(12) }
    var hasta by rememberSaveable { mutableIntStateOf(YearMonth.now().periodo()) }
    // null = todas las cuentas seleccionadas
    var seleccionGuardada by rememberSaveable { mutableStateOf<LongArray?>(null) }
    var anexos by rememberSaveable { mutableStateOf(true) }
    var generando by remember { mutableStateOf(false) }
    var resultado by remember { mutableStateOf<File?>(null) }
    var mimeResultado by remember { mutableStateOf(MIME_PDF) }
    var subiendo by remember { mutableStateOf(false) }

    val lista = cuentas.orEmpty()
    val seleccion: Set<Long> = seleccionGuardada?.toSet() ?: lista.map { it.id }.toSet()
    val hastaYm = Fmt.ym(hasta)
    val desdeYm = hastaYm.minusMonths((meses - 1).toLong())
    val desdeDia = desdeYm.atDay(1).toEpochDay()
    val hastaDia = hastaYm.atEndOfMonth().toEpochDay()

    val pagos by produceState(initialValue = emptyList<Pago>(), seleccion, desdeDia, hastaDia, cambios) {
        value = repo.pagosEntre(seleccion, desdeDia, hastaDia)
    }

    fun alternar(id: Long) {
        val s = seleccion.toMutableSet()
        if (!s.add(id)) s.remove(id)
        seleccionGuardada = s.toLongArray()
        resultado = null
    }

    fun generar(mime: String) {
        val elegidas = lista.filter { it.id in seleccion }
        if (elegidas.isEmpty()) {
            context.aviso("Selecciona al menos una cuenta")
            return
        }
        generando = true
        resultado = null
        scope.launch {
            try {
                val datosPagos = repo.pagosEntre(elegidas.map { it.id }, desdeDia, hastaDia)
                val datos = GeneradorInforme.Datos(
                    cuentas = elegidas,
                    pagos = datosPagos,
                    desde = desdeYm,
                    hasta = hastaYm,
                    incluirAnexos = anexos,
                    emitidoPor = repo.sesion.descripcion
                )
                val gen = GeneradorInforme(context.applicationContext, repo.archivos)
                resultado = withContext(Dispatchers.IO) {
                    if (mime == MIME_PDF) gen.pdf(datos) else gen.csv(datos)
                }
                mimeResultado = mime
            } catch (e: Exception) {
                context.aviso("No se pudo generar el informe: ${e.message ?: "error desconocido"}")
            } finally {
                generando = false
            }
        }
    }

    fun subirADrive(f: File) {
        subiendo = true
        scope.launch {
            try {
                DriveSync.subirInforme(context.applicationContext, repo, f, mimeResultado)
                context.aviso("Informe guardado en Drive › PagoListo › Informes")
            } catch (e: Exception) {
                context.aviso("No se pudo subir a Drive: ${GoogleAuth.mensajeError(e)}")
            } finally {
                subiendo = false
            }
        }
    }

    fun copiarA(destino: Uri?) {
        val f = resultado ?: return
        if (destino == null) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(destino)?.use { salida ->
                        f.inputStream().use { it.copyTo(salida) }
                    } ?: throw IOException("sin acceso al destino")
                }
                context.aviso("Informe guardado")
            } catch (e: Exception) {
                context.aviso("No se pudo guardar el informe")
            }
        }
    }

    val guardarPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_PDF)) { copiarA(it) }
    val guardarCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_CSV)) { copiarA(it) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Informe de pagos") },
                navigationIcon = {
                    IconButton(onClick = onVolver) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { pad ->
        if (cuentas != null && lista.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                EstadoVacio(
                    icono = Icons.Outlined.Description,
                    titulo = "No hay cuentas",
                    texto = "Primero agrega cuentas y registra pagos para poder generar informes."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // ----- Período -----
                item {
                    Seccion("Período") {
                        Text(
                            "Cantidad de meses",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(1, 3, 6, 12, 24).forEach { n ->
                                FilterChip(
                                    selected = meses == n,
                                    onClick = { meses = n; resultado = null },
                                    label = { Text(if (n == 1) "1 mes" else "$n meses") }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { if (meses > 1) { meses--; resultado = null } }) {
                                Icon(Icons.Filled.Remove, contentDescription = "Menos meses")
                            }
                            Text(
                                if (meses == 1) "1 mes" else "$meses meses",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.width(96.dp),
                                maxLines = 1
                            )
                            IconButton(onClick = { if (meses < 240) { meses++; resultado = null } }) {
                                Icon(Icons.Filled.Add, contentDescription = "Más meses")
                            }
                        }
                        SelectorMes("Hasta el mes", hasta, { hasta = it; resultado = null })
                        Text(
                            "Incluye pagos realizados desde el 1 de ${Fmt.mes(desdeYm.periodo())} hasta el fin de ${Fmt.mes(hasta)}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // ----- Cuentas -----
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text(
                            "Cuentas (${seleccion.size} de ${lista.size})",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { seleccionGuardada = null; resultado = null }) { Text("Todas") }
                        TextButton(onClick = { seleccionGuardada = LongArray(0); resultado = null }) { Text("Ninguna") }
                    }
                }
                items(lista, key = { it.id }) { c ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { alternar(c.id) }
                    ) {
                        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = c.id in seleccion, onCheckedChange = { alternar(c.id) })
                            IconoTipo(c.tipo, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${c.tipo} · ${c.empresa}",
                                    style = MaterialTheme.typography.bodyLarge,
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
                        }
                    }
                }

                // ----- Opciones y resumen -----
                item {
                    Seccion("Contenido") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Adjuntar comprobantes", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Agrega al final del PDF las fotos y PDF de respaldo de cada pago.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = anexos, onCheckedChange = { anexos = it; resultado = null })
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val sinRespaldo = pagos.count { it.archivo == null }
                        Row {
                            Column(Modifier.weight(1f)) {
                                Text("Pagos encontrados", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${pagos.size}", style = MaterialTheme.typography.titleLarge)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Total pagado", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(Fmt.monto(pagos.sumOf { it.monto }), style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        if (sinRespaldo > 0) {
                            Text(
                                "$sinRespaldo pago(s) sin comprobante adjunto.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }

                // ----- Botones -----
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { generar(MIME_PDF) },
                            enabled = !generando,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Generar informe PDF")
                        }
                        OutlinedButton(
                            onClick = { generar(MIME_CSV) },
                            enabled = !generando,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Exportar a Excel (CSV)")
                        }
                        if (generando) {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                    }
                }

                // ----- Resultado -----
                val f = resultado
                if (f != null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Informe listo", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(f.name, style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { repo.archivos.abrirArchivo(context, f, mimeResultado) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) { Text("Abrir") }
                                    FilledTonalButton(
                                        onClick = { repo.archivos.compartirArchivo(context, f, mimeResultado, "Compartir informe") },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) { Text("Compartir") }
                                }
                                Text("Guardar una copia:", style = MaterialTheme.typography.labelMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            try {
                                                Bloqueo.permitirSalida()
                                                if (mimeResultado == MIME_PDF) guardarPdf.launch(f.name) else guardarCsv.launch(f.name)
                                            } catch (e: ActivityNotFoundException) {
                                                context.aviso("No se puede guardar en este dispositivo")
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) { Text("En el teléfono") }
                                    if (repo.sesion.conectada) {
                                        FilledTonalButton(
                                            onClick = { subirADrive(f) },
                                            enabled = !subiendo,
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 4.dp)
                                        ) { Text(if (subiendo) "Subiendo…" else "En Drive") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Seccion(titulo: String, contenido: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            contenido()
        }
    }
}
