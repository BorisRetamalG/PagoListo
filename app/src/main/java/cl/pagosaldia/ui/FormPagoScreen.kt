@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package cl.pagosaldia.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cl.pagosaldia.Fmt
import cl.pagosaldia.data.Cuenta
import cl.pagosaldia.data.Pago
import cl.pagosaldia.periodo
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import cl.pagosaldia.sistema.Bloqueo

private const val MS_DIA = 86_400_000L

@Composable
fun FormPagoScreen(cuentaId: Long, pagoId: Long, onVolver: () -> Unit) {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val esNuevo = pagoId == 0L

    val cuenta by produceState<Cuenta?>(initialValue = null, cuentaId) { value = repo.cuenta(cuentaId) }
    val pagosCuenta by produceState(initialValue = emptyList<Pago>(), cuentaId) { value = repo.pagos(cuentaId) }

    var cargado by rememberSaveable { mutableStateOf(false) }
    var fechaPago by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var periodo by rememberSaveable { mutableIntStateOf(YearMonth.now().periodo()) }
    var montoTxt by rememberSaveable { mutableStateOf("") }
    var obs by rememberSaveable { mutableStateOf("") }
    var archivo by rememberSaveable { mutableStateOf<String?>(null) }
    var archivoTipo by rememberSaveable { mutableStateOf<String?>(null) }
    var archivoOriginal by rememberSaveable { mutableStateOf<String?>(null) }
    var fotoTemporal by rememberSaveable { mutableStateOf<String?>(null) }
    var intentado by rememberSaveable { mutableStateOf(false) }
    var procesando by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    var verCalendario by remember { mutableStateOf(false) }
    var confirmarBorrar by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!cargado) {
            if (!esNuevo) {
                repo.pago(pagoId)?.let { p ->
                    fechaPago = p.fechaPago
                    periodo = p.periodo
                    montoTxt = Fmt.montoPlano(p.monto)
                    obs = p.observacion
                    archivo = p.archivo
                    archivoTipo = p.archivoTipo
                    archivoOriginal = p.archivo
                }
            } else {
                // Sugerir el mes siguiente al último pago registrado de esta cuenta.
                val ultimo = repo.pagos(cuentaId).maxByOrNull { it.periodo }
                if (ultimo != null) {
                    val siguiente = Fmt.ym(ultimo.periodo).plusMonths(1)
                    if (!siguiente.isAfter(YearMonth.now().plusMonths(1))) periodo = siguiente.periodo()
                }
            }
            cargado = true
        }
    }

    // ----- Manejo del comprobante -----

    fun aplicarArchivo(importar: suspend () -> Pair<String, String>) {
        scope.launch {
            procesando = true
            try {
                val (nombre, tipo) = importar()
                val anterior = archivo
                // Si se reemplaza un archivo recién adjuntado (aún no guardado), se borra.
                if (anterior != null && anterior != archivoOriginal) repo.archivos.borrar(anterior)
                archivo = nombre
                archivoTipo = tipo
            } catch (e: Exception) {
                context.aviso("No se pudo adjuntar: ${e.message ?: "error desconocido"}")
            } finally {
                procesando = false
            }
        }
    }

    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val ruta = fotoTemporal
        fotoTemporal = null
        if (ok && ruta != null) {
            aplicarArchivo { repo.archivos.importarFoto(File(ruta)) }
        } else if (ruta != null) {
            File(ruta).delete()
        }
    }

    val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) aplicarArchivo { repo.archivos.importar(uri) }
    }

    fun salir() {
        val a = archivo
        if (a != null && a != archivoOriginal) repo.archivos.borrar(a)
        onVolver()
    }

    BackHandler { salir() }

    val montoValor = Fmt.parseMonto(montoTxt)
    val montoInvalido = montoValor == null || montoValor <= 0.0
    val duplicado = pagosCuenta.any { it.periodo == periodo && it.id != pagoId }

    fun guardar() {
        intentado = true
        val monto = montoValor
        if (monto == null || monto <= 0.0) return
        guardando = true
        scope.launch {
            try {
                repo.guardarPago(
                    Pago(
                        id = pagoId,
                        cuentaId = cuentaId,
                        fechaPago = fechaPago,
                        periodo = periodo,
                        monto = monto,
                        observacion = obs.trim(),
                        archivo = archivo,
                        archivoTipo = archivoTipo
                    )
                )
                val original = archivoOriginal
                if (original != null && original != archivo) repo.archivos.borrar(original)
                context.aviso(if (esNuevo) "Pago registrado" else "Pago actualizado")
                onVolver()
            } catch (e: Exception) {
                guardando = false
                context.aviso("No se pudo guardar: ${e.message ?: "error desconocido"}")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (esNuevo) "Registrar pago" else "Editar pago")
                        cuenta?.let {
                            Text(
                                "${it.tipo} · ${it.empresa}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { salir() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    if (!esNuevo) {
                        IconButton(onClick = { confirmarBorrar = true }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Eliminar pago")
                        }
                    }
                }
            )
        }
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .consumeWindowInsets(pad)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SelectorMes("Mes de la boleta", periodo, { periodo = it })
                if (duplicado) {
                    Text(
                        "Ya hay un pago registrado para ${Fmt.mes(periodo)} en esta cuenta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            // Fecha de pago (abre calendario)
            Box {
                OutlinedTextField(
                    value = Fmt.fecha(fechaPago),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Fecha de pago") },
                    trailingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable { verCalendario = true }
                )
            }

            Campo(
                etiqueta = "Monto pagado",
                valor = montoTxt,
                onCambio = { nuevo -> montoTxt = nuevo.filter { it.isDigit() || it == ',' || it == '.' } },
                error = intentado && montoInvalido,
                mensajeError = "Ingresa el monto pagado",
                ejemplo = "0",
                prefijo = "\$ ",
                teclado = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)
            )

            // ----- Comprobante -----
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Comprobante de pago", style = MaterialTheme.typography.titleSmall)
                val a = archivo
                val t = archivoTipo
                if (a != null && t != null) {
                    Miniatura(
                        a, t,
                        Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clickable { repo.archivos.abrirComprobante(context, a, t) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { repo.archivos.abrirComprobante(context, a, t) }) {
                            Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ver")
                        }
                        OutlinedButton(onClick = {
                            if (a != archivoOriginal) repo.archivos.borrar(a)
                            archivo = null
                            archivoTipo = null
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Quitar")
                        }
                    }
                    Text(
                        "Para reemplazarlo, adjunta otro:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "Adjunta una foto de la boleta o el comprobante en PDF como respaldo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (procesando) LinearProgressIndicator(Modifier.fillMaxWidth())

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonAdjuntar("Cámara", Icons.Outlined.PhotoCamera, Modifier.weight(1f), !procesando) {
                        try {
                            val (f, uri) = repo.archivos.nuevoArchivoCamara()
                            fotoTemporal = f.absolutePath
                            Bloqueo.permitirSalida()
                            camara.launch(uri)
                        } catch (e: ActivityNotFoundException) {
                            context.aviso("No se encontró una aplicación de cámara")
                        }
                    }
                    BotonAdjuntar("Galería", Icons.Outlined.Image, Modifier.weight(1f), !procesando) {
                        try {
                            Bloqueo.permitirSalida()
                            selector.launch(arrayOf("image/*"))
                        } catch (e: ActivityNotFoundException) {
                            context.aviso("No se encontró un selector de archivos")
                        }
                    }
                    BotonAdjuntar("PDF", Icons.Outlined.PictureAsPdf, Modifier.weight(1f), !procesando) {
                        try {
                            Bloqueo.permitirSalida()
                            selector.launch(arrayOf("application/pdf"))
                        } catch (e: ActivityNotFoundException) {
                            context.aviso("No se encontró un selector de archivos")
                        }
                    }
                }
            }

            Campo(
                etiqueta = "Observación (opcional)",
                valor = obs,
                onCambio = { obs = it },
                ejemplo = "Ej: pagado por app del banco, N° de operación…",
                unaLinea = false,
                teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            )

            Button(
                onClick = { guardar() },
                enabled = !guardando && !procesando,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (esNuevo) "Guardar pago" else "Guardar cambios")
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (verCalendario) {
        val estado = rememberDatePickerState(initialSelectedDateMillis = fechaPago * MS_DIA)
        DatePickerDialog(
            onDismissRequest = { verCalendario = false },
            confirmButton = {
                TextButton(onClick = {
                    estado.selectedDateMillis?.let { fechaPago = Math.floorDiv(it, MS_DIA) }
                    verCalendario = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { verCalendario = false }) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = estado)
        }
    }

    if (confirmarBorrar) {
        Confirmar(
            titulo = "¿Eliminar este pago?",
            texto = "Se eliminará el registro de ${Fmt.mes(periodo)} y su comprobante. Esta acción no se puede deshacer.",
            botonSi = "Eliminar",
            onSi = {
                confirmarBorrar = false
                scope.launch {
                    val a = archivo
                    if (a != null && a != archivoOriginal) repo.archivos.borrar(a)
                    repo.eliminarPago(pagoId)
                    context.aviso("Pago eliminado")
                    onVolver()
                }
            },
            onNo = { confirmarBorrar = false }
        )
    }
}

@Composable
private fun BotonAdjuntar(
    texto: String,
    icono: ImageVector,
    modifier: Modifier,
    habilitado: Boolean,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = habilitado,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icono, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(texto, style = MaterialTheme.typography.labelMedium)
        }
    }
}
