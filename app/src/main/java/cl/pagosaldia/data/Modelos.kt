package cl.pagosaldia.data

data class Cuenta(
    val id: Long = 0,
    val tipo: String,
    val empresa: String,
    val numeroCliente: String,
    val titular: String,
    val notas: String = "",
    val creadaEn: Long = System.currentTimeMillis()
)

data class Pago(
    val id: Long = 0,
    val cuentaId: Long,
    /** Fecha en que se pagó, como LocalDate.toEpochDay(). */
    val fechaPago: Long,
    /** Mes al que corresponde la boleta, como AAAAMM. */
    val periodo: Int,
    val monto: Double,
    val observacion: String = "",
    /** Nombre del archivo de respaldo guardado en el almacenamiento interno de la app. */
    val archivo: String? = null,
    /** FileStore.TIPO_IMAGEN o FileStore.TIPO_PDF. */
    val archivoTipo: String? = null
)

data class CuentaResumen(
    val cuenta: Cuenta,
    val ultimoPago: Pago?,
    val cantidadPagos: Int
)

const val OTRO = "Otro"

val TIPOS_CUENTA = listOf(
    "Electricidad", "Agua", "Gas", "Internet", "Telefonía", "TV / Cable",
    "Arriendo", "Dividendo", "Gastos comunes", "Crédito", "Tarjeta", "Seguro", OTRO
)
