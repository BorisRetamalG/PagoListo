package cl.pagosaldia.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cl.pagosaldia.Fmt
import cl.pagosaldia.data.FileStore
import cl.pagosaldia.data.Repositorio
import cl.pagosaldia.periodo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val LocalRepo = staticCompositionLocalOf<Repositorio> { error("Repositorio no disponible") }

fun Context.aviso(mensaje: String) = Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()

fun iconoParaTipo(tipo: String): ImageVector {
    val t = tipo.lowercase()
    return when {
        "electric" in t || "luz" in t -> Icons.Outlined.Bolt
        "agua" in t -> Icons.Outlined.WaterDrop
        "gas" in t -> Icons.Outlined.LocalFireDepartment
        "internet" in t || "wifi" in t -> Icons.Outlined.Wifi
        "telef" in t || "celular" in t || "móvil" in t -> Icons.Outlined.PhoneAndroid
        "tv" in t || "cable" in t -> Icons.Outlined.Tv
        "arriendo" in t -> Icons.Outlined.Home
        "dividendo" in t || "crédito" in t || "credito" in t || "banco" in t -> Icons.Outlined.AccountBalance
        "gastos comunes" in t || "condominio" in t -> Icons.Outlined.Apartment
        "tarjeta" in t -> Icons.Outlined.CreditCard
        "seguro" in t -> Icons.Outlined.Shield
        "contrib" in t || "impuesto" in t -> Icons.Outlined.RequestQuote
        else -> Icons.Outlined.Receipt
    }
}

@Composable
fun IconoTipo(tipo: String, tamano: Dp = 44.dp) {
    Box(
        Modifier
            .size(tamano)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            iconoParaTipo(tipo),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(tamano * 0.5f)
        )
    }
}

@Composable
fun Campo(
    etiqueta: String,
    valor: String,
    onCambio: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    mensajeError: String = "Este dato es obligatorio",
    ejemplo: String? = null,
    unaLinea: Boolean = true,
    teclado: KeyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        imeAction = ImeAction.Next
    ),
    prefijo: String? = null
) {
    OutlinedTextField(
        value = valor,
        onValueChange = onCambio,
        label = { Text(etiqueta) },
        placeholder = if (ejemplo != null) {
            { Text(ejemplo) }
        } else null,
        prefix = if (prefijo != null) {
            { Text(prefijo) }
        } else null,
        isError = error,
        supportingText = if (error) {
            { Text(mensajeError) }
        } else null,
        singleLine = unaLinea,
        minLines = if (unaLinea) 1 else 3,
        keyboardOptions = teclado,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    )
}

/** Selector de mes con flechas: ‹ Noviembre 2026 › */
@Composable
fun SelectorMes(etiqueta: String, periodo: Int, onCambio: (Int) -> Unit, modifier: Modifier = Modifier) {
    val ym = Fmt.ym(periodo)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onCambio(ym.minusMonths(1).periodo()) }) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "Mes anterior")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Fmt.mes(periodo), style = MaterialTheme.typography.titleMedium)
            }
            IconButton(onClick = { onCambio(ym.plusMonths(1).periodo()) }) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "Mes siguiente")
            }
        }
    }
}

/** Vista previa del comprobante (imagen o primera página del PDF). */
@Composable
fun Miniatura(nombre: String, tipo: String, modifier: Modifier = Modifier) {
    val repo = LocalRepo.current
    val imagen by produceState<ImageBitmap?>(initialValue = null, nombre) {
        value = withContext(Dispatchers.IO) { repo.archivos.miniatura(nombre, tipo, 900)?.asImageBitmap() }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        val img = imagen
        if (img != null) {
            Image(bitmap = img, contentDescription = "Comprobante", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                if (tipo == FileStore.TIPO_PDF) Icons.Outlined.PictureAsPdf else Icons.Outlined.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
        }
        if (tipo == FileStore.TIPO_PDF) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Text(
                    "PDF",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun Confirmar(
    titulo: String,
    texto: String,
    botonSi: String,
    onSi: () -> Unit,
    onNo: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(titulo) },
        text = { Text(texto) },
        confirmButton = { TextButton(onClick = onSi) { Text(botonSi, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onNo) { Text("Cancelar") } }
    )
}

@Composable
fun EstadoVacio(icono: ImageVector, titulo: String, texto: String, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icono, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(titulo, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            texto,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
