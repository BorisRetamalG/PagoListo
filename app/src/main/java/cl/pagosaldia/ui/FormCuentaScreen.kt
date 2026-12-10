@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package cl.pagosaldia.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import cl.pagosaldia.data.Cuenta
import cl.pagosaldia.data.OTRO
import cl.pagosaldia.data.TIPOS_CUENTA
import kotlinx.coroutines.launch

@Composable
fun FormCuentaScreen(cuentaId: Long, onVolver: () -> Unit, onGuardada: (Long) -> Unit) {
    val repo = LocalRepo.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    var cargado by rememberSaveable { mutableStateOf(cuentaId == 0L) }
    var tipo by rememberSaveable { mutableStateOf("") }
    var tipoOtro by rememberSaveable { mutableStateOf("") }
    var empresa by rememberSaveable { mutableStateOf("") }
    var numero by rememberSaveable { mutableStateOf("") }
    var titular by rememberSaveable { mutableStateOf("") }
    var notas by rememberSaveable { mutableStateOf("") }
    var creadaEn by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var intentado by rememberSaveable { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }

    LaunchedEffect(cuentaId) {
        if (!cargado) {
            repo.cuenta(cuentaId)?.let { c ->
                if (c.tipo in TIPOS_CUENTA && c.tipo != OTRO) {
                    tipo = c.tipo
                } else {
                    tipo = OTRO
                    tipoOtro = c.tipo
                }
                empresa = c.empresa
                numero = c.numeroCliente
                titular = c.titular
                notas = c.notas
                creadaEn = c.creadaEn
            }
            cargado = true
        }
    }

    val tipoFinal = if (tipo == OTRO) tipoOtro.trim() else tipo

    fun guardar() {
        intentado = true
        if (tipoFinal.isBlank() || empresa.isBlank() || numero.isBlank() || titular.isBlank()) return
        guardando = true
        scope.launch {
            try {
                val id = repo.guardarCuenta(
                    Cuenta(
                        id = cuentaId,
                        tipo = tipoFinal,
                        empresa = empresa.trim(),
                        numeroCliente = numero.trim(),
                        titular = titular.trim(),
                        notas = notas.trim(),
                        creadaEn = creadaEn
                    )
                )
                onGuardada(id)
            } catch (e: Exception) {
                guardando = false
                context.aviso("No se pudo guardar: ${e.message ?: "error desconocido"}")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (cuentaId == 0L) "Nueva cuenta" else "Editar cuenta") },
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
                .consumeWindowInsets(pad)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Tipo de cuenta", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                TIPOS_CUENTA.forEach { t ->
                    val elegido = tipo == t
                    FilterChip(
                        selected = elegido,
                        onClick = { tipo = t },
                        label = { Text(t) },
                        leadingIcon = if (elegido) {
                            { Icon(iconoParaTipo(t), contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else null
                    )
                }
            }
            if (intentado && tipo.isBlank()) {
                Text(
                    "Selecciona el tipo de cuenta",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (tipo == OTRO) {
                Campo(
                    etiqueta = "¿Qué tipo de cuenta es?",
                    valor = tipoOtro,
                    onCambio = { tipoOtro = it },
                    error = intentado && tipoOtro.isBlank(),
                    ejemplo = "Ej: Colegio, Contribuciones, Estacionamiento"
                )
            }

            Spacer(Modifier.height(2.dp))
            Campo(
                etiqueta = "Empresa a la que se paga",
                valor = empresa,
                onCambio = { empresa = it },
                error = intentado && empresa.isBlank(),
                ejemplo = "Ej: CGE, Essbio, Metrogas",
                teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)
            )
            Campo(
                etiqueta = "Número de cliente",
                valor = numero,
                onCambio = { numero = it },
                error = intentado && numero.isBlank(),
                ejemplo = "Tal como aparece en la boleta",
                teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next)
            )
            Campo(
                etiqueta = "A nombre de (titular)",
                valor = titular,
                onCambio = { titular = it },
                error = intentado && titular.isBlank(),
                ejemplo = "Nombre del titular de la cuenta",
                teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)
            )
            Campo(
                etiqueta = "Notas (opcional)",
                valor = notas,
                onCambio = { notas = it },
                ejemplo = "Dirección del servicio, día de vencimiento, etc.",
                unaLinea = false,
                teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            )

            Button(
                onClick = { guardar() },
                enabled = !guardando,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (cuentaId == 0L) "Crear cuenta" else "Guardar cambios")
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
