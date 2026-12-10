package cl.pagosaldia

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formatos usados en toda la app (Chile: $12.345, fechas dd-MM-yyyy). */
object Fmt {
    val LOCALE: Locale = Locale.forLanguageTag("es-CL")

    val MESES = listOf(
        "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
        "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
    )

    private val fechaFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy")

    private fun simbolos() = DecimalFormatSymbols(LOCALE).apply {
        groupingSeparator = '.'
        decimalSeparator = ','
    }

    fun monto(v: Double): String {
        val patron = if (v % 1.0 == 0.0) "#,##0" else "#,##0.00"
        return "\$" + DecimalFormat(patron, simbolos()).format(v)
    }

    /** Monto sin separador de miles, para editar o exportar (ej: 15000 o 15000,50). */
    fun montoPlano(v: Double): String =
        if (v % 1.0 == 0.0) v.toLong().toString()
        else DecimalFormat("0.00", simbolos()).format(v)

    /** Acepta "15000", "15.000", "15.000,5". El punto se toma como separador de miles. */
    fun parseMonto(s: String): Double? {
        val t = s.trim().replace(" ", "")
        if (t.isEmpty()) return null
        return t.replace(".", "").replace(",", ".").toDoubleOrNull()
    }

    fun fecha(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(fechaFmt)

    fun mes(periodo: Int): String = "${MESES[(periodo % 100) - 1]} ${periodo / 100}"

    fun mesCorto(periodo: Int): String = "${MESES[(periodo % 100) - 1].take(3)} ${periodo / 100}"

    fun ym(periodo: Int): YearMonth = YearMonth.of(periodo / 100, periodo % 100)
}

/** Período como entero AAAAMM (ej: 202612). */
fun YearMonth.periodo(): Int = year * 100 + monthValue
