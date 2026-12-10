package cl.pagosaldia.informe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import cl.pagosaldia.Fmt
import cl.pagosaldia.data.Cuenta
import cl.pagosaldia.data.FileStore
import cl.pagosaldia.data.Pago
import cl.pagosaldia.periodo
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

// ======================================================================
//  Estilo del informe: formato técnico, letra serif negra, títulos
//  numerados, tablas con bordes, imágenes centradas con leyenda.
// ======================================================================

private val NEGRO = Color.BLACK
private val BORDE = Color.rgb(70, 70, 70)
private val FONDO_ENCABEZADO = Color.rgb(222, 222, 222)
private val FONDO_TOTAL = Color.rgb(242, 242, 242)

private const val MAX_PAGINAS_ANEXO = 15
private const val RESOLUCION_ANEXO = 1400

private const val TAM_TABLA = 9f
private const val LINEA_TABLA = 11.7f
private const val PAD_X = 4.5f
private const val PAD_Y = 4.5f

internal fun fuente(tam: Float, negrita: Boolean = false, cursiva: Boolean = false) =
    TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = tam
        color = NEGRO
        val estilo = when {
            negrita && cursiva -> Typeface.BOLD_ITALIC
            negrita -> Typeface.BOLD
            cursiva -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        typeface = Typeface.create(Typeface.SERIF, estilo)
    }

/** Recorta el texto con "…" para que quepa en el ancho indicado. */
internal fun ajustar(t: String, p: Paint, ancho: Float): String {
    val limpio = t.replace('\n', ' ')
    if (p.measureText(limpio) <= ancho) return limpio
    val puntos = p.measureText("…")
    var fin = limpio.length
    while (fin > 0 && p.measureText(limpio, 0, fin) + puntos > ancho) fin--
    return limpio.substring(0, fin).trimEnd() + "…"
}

/** Divide el texto en líneas que caben en el ancho (corte por palabras). */
internal fun envolver(texto: String, p: Paint, ancho: Float, maxLineas: Int = Int.MAX_VALUE): List<String> {
    val palabras = texto.replace('\n', ' ').split(' ').filter { it.isNotEmpty() }
    if (palabras.isEmpty()) return listOf("")
    val lineas = ArrayList<String>()
    var actual = ""
    for (palabra in palabras) {
        val prueba = if (actual.isEmpty()) palabra else "$actual $palabra"
        if (p.measureText(prueba) <= ancho) {
            actual = prueba
        } else {
            if (actual.isNotEmpty()) lineas.add(actual)
            actual = if (p.measureText(palabra) <= ancho) palabra else ajustar(palabra, p, ancho)
        }
    }
    if (actual.isNotEmpty()) lineas.add(actual)
    if (lineas.size > maxLineas) {
        val resto = lineas.subList(maxLineas - 1, lineas.size).joinToString(" ")
        val cortadas = ArrayList(lineas.subList(0, maxLineas - 1))
        cortadas.add(ajustar("$resto …", p, ancho).let { if (it.endsWith("…")) it else "$it…" })
        return cortadas
    }
    return lineas
}

private fun fechaLarga(d: LocalDate) =
    "${d.dayOfMonth} de ${Fmt.MESES[d.monthValue - 1].lowercase(Fmt.LOCALE)} de ${d.year}"

internal enum class Alin { IZQ, CENTRO, DER }

internal class Col(
    val titulo: String,
    val ancho: Float,
    val alin: Alin = Alin.IZQ,
    val maxLineas: Int = 1,
    /** Columna de rótulos (negrita con fondo gris), para fichas. */
    val etiqueta: Boolean = false
)

internal class Fila(val valores: List<String>, val total: Boolean = false)

internal class EntradaIndice(val nivel: Int, val numero: String, val texto: String)

// ======================================================================
//  Datos ya calculados para componer el informe
// ======================================================================

internal class Plan(val d: GeneradorInforme.Datos, archivos: FileStore) {
    val cuentas: List<Cuenta> = d.cuentas
    val cuentasPorId: Map<Long, Cuenta> = cuentas.associateBy { it.id }
    val porCuenta: Map<Long, List<Pago>> = d.pagos.groupBy { it.cuentaId }
        .mapValues { (_, l) -> l.sortedWith(compareBy<Pago>({ it.fechaPago }, { it.id })) }
    val pagosOrdenados: List<Pago> = cuentas.flatMap { porCuenta[it.id].orEmpty() }
    val meses: Int = ChronoUnit.MONTHS.between(d.desde, d.hasta).toInt() + 1
    val totalGeneral: Double = d.pagos.sumOf { it.monto }
    val conComprobante: Int = d.pagos.count { it.archivo != null }
    val periodoTexto = "${Fmt.mes(d.desde.periodo())} – ${Fmt.mes(d.hasta.periodo())}"
    val emision: String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"))

    val anexos: List<Pago> =
        if (!d.incluirAnexos) emptyList()
        else pagosOrdenados.filter { p -> p.archivo?.let { archivos.file(it).exists() } == true }

    val numeroAnexo: Map<Long, String> = anexos.mapIndexed { i, p -> p.id to "4.${i + 1}" }.toMap()

    /** Cuántas páginas ocupa cada anexo (un PDF de varias páginas usa una página por cada una). */
    val paginasAnexo: Map<Long, Int> = anexos.associate { p ->
        val n = if (p.archivoTipo == FileStore.TIPO_PDF) {
            try {
                archivos.conPdf(archivos.file(p.archivo ?: "")) { r -> r.pageCount.coerceIn(1, MAX_PAGINAS_ANEXO) }
            } catch (e: Exception) {
                1
            }
        } else 1
        p.id to n
    }

    val indice: List<EntradaIndice> = buildList {
        add(EntradaIndice(1, "1", "Antecedentes del informe"))
        add(EntradaIndice(1, "2", "Resumen general"))
        add(EntradaIndice(2, "2.1", "Totales por cuenta"))
        add(EntradaIndice(2, "2.2", "Totales por mes"))
        add(EntradaIndice(1, "3", "Detalle de pagos por cuenta"))
        cuentas.forEachIndexed { i, c -> add(EntradaIndice(2, "3.${i + 1}", "${c.tipo} — ${c.empresa}")) }
        if (anexos.isNotEmpty()) {
            add(EntradaIndice(1, "4", "Anexos: comprobantes de pago"))
            anexos.forEachIndexed { i, p ->
                val c = cuentasPorId[p.cuentaId]
                add(EntradaIndice(2, "4.${i + 1}", "${c?.tipo ?: ""} — ${c?.empresa ?: ""}, ${Fmt.mes(p.periodo)}"))
            }
        }
    }
}

// ======================================================================
//  Maquetador: dibuja las páginas A4
// ======================================================================

internal class Maquetador(
    private val doc: PdfDocument,
    private val plan: Plan,
    private val archivos: FileStore,
    /** En la primera pasada no se cargan imágenes: solo se cuentan páginas. */
    private val dibujarImagenes: Boolean,
    private val totalPaginas: Int,
    private val paginasIndice: Map<String, Int>
) {
    private val anchoPag = 595f
    private val altoPag = 842f
    private val izq = 56f
    private val der = 539f
    private val ancho = der - izq          // 483 pt de ancho útil
    private val arriba = 70f
    private val abajo = altoPag - 62f

    var pagina = 0
        private set
    val secciones = HashMap<String, Int>()

    private var actual: PdfDocument.Page? = null
    private lateinit var c: Canvas
    private var y = arriba

    // Fuentes (serif, negras)
    private val fTituloDoc = fuente(21f, negrita = true)
    private val fSubDoc = fuente(11.5f)
    private val fH1 = fuente(14.5f, negrita = true)
    private val fH2 = fuente(12f, negrita = true)
    private val fTexto = fuente(10.5f)
    private val fCursiva = fuente(10f, cursiva = true)
    private val fTabla = fuente(TAM_TABLA)
    private val fTablaNegrita = fuente(TAM_TABLA, negrita = true)
    private val fMarco = fuente(8f)
    private val fIndice1 = fuente(10.5f, negrita = true)
    private val fIndice2 = fuente(10f)
    private val fLeyenda = fuente(9.5f, cursiva = true)

    private val trazoFino = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BORDE; style = Paint.Style.STROKE; strokeWidth = 0.5f }
    private val trazoTitulo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NEGRO; style = Paint.Style.STROKE; strokeWidth = 1.1f }
    private val trazoGrueso = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NEGRO; style = Paint.Style.STROKE; strokeWidth = 2f }
    private val rellenoEncabezado = Paint().apply { color = FONDO_ENCABEZADO; style = Paint.Style.FILL }
    private val rellenoTotal = Paint().apply { color = FONDO_TOTAL; style = Paint.Style.FILL }
    private val pinturaImagen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun componer() {
        portada()
        seccionAntecedentes()
        seccionResumen()
        seccionDetalle()
        if (plan.anexos.isNotEmpty()) seccionAnexos()
        cerrarPagina()
    }

    // ---------------- Páginas ----------------

    private fun nuevaPagina() {
        cerrarPagina()
        pagina++
        val p = doc.startPage(PdfDocument.PageInfo.Builder(anchoPag.toInt(), altoPag.toInt(), pagina).create())
        actual = p
        c = p.canvas
        y = arriba
        if (pagina > 1) {
            // Encabezado de página
            c.drawText("Informe de pagos de cuentas", izq, 42f, fMarco)
            val t = "Período: ${plan.periodoTexto}"
            c.drawText(t, der - fMarco.measureText(t), 42f, fMarco)
            c.drawLine(izq, 48f, der, 48f, trazoFino)
        }
    }

    private fun cerrarPagina() {
        val p = actual ?: return
        val base = altoPag - 36f
        c.drawLine(izq, base - 11f, der, base - 11f, trazoFino)
        c.drawText("PagoListo  ·  Emitido el ${plan.emision}", izq, base, fMarco)
        val t = if (totalPaginas > 0) "Página $pagina de $totalPaginas" else "Página $pagina"
        c.drawText(t, der - fMarco.measureText(t), base, fMarco)
        doc.finishPage(p)
        actual = null
    }

    /** Si no queda espacio para [alto], pasa a una página nueva. Devuelve true si hubo salto. */
    private fun espacio(alto: Float): Boolean {
        if (actual == null || y + alto > abajo) {
            nuevaPagina()
            return true
        }
        return false
    }

    private fun centrado(texto: String, f: TextPaint, base: Float) {
        c.drawText(texto, (anchoPag - f.measureText(texto)) / 2f, base, f)
    }

    // ---------------- Títulos y texto ----------------

    /** Título de primer nivel: "1.  ANTECEDENTES DEL INFORME", con línea inferior. */
    private fun titulo1(numero: String, texto: String, paginaNueva: Boolean) {
        if (paginaNueva) nuevaPagina() else {
            y += 20f
            espacio(80f)
        }
        secciones[numero] = pagina
        y += fH1.textSize
        c.drawText("$numero.   ${texto.uppercase(Fmt.LOCALE)}", izq, y, fH1)
        y += 7f
        c.drawLine(izq, y, der, y, trazoTitulo)
        y += 14f
    }

    /** Título de segundo nivel: "2.1   Totales por cuenta". */
    private fun titulo2(numero: String, texto: String, minimoDespues: Float = 70f) {
        y += 12f
        espacio(fH2.textSize + minimoDespues)
        secciones[numero] = pagina
        y += fH2.textSize
        c.drawText(ajustar("$numero   $texto", fH2, ancho), izq, y, fH2)
        y += 9f
    }

    private fun parrafo(texto: String, f: TextPaint = fTexto) {
        val alto = f.textSize * 1.5f
        envolver(texto, f, ancho).forEach { linea ->
            espacio(alto)
            y += alto
            c.drawText(linea, izq, y, f)
        }
        y += 8f
    }

    // ---------------- Tablas ----------------

    private fun fuenteCelda(col: Col, fila: Fila, esEncabezado: Boolean) =
        if (esEncabezado || fila.total || col.etiqueta) fTablaNegrita else fTabla

    private fun lineasFila(cols: List<Col>, fila: Fila, esEncabezado: Boolean): List<List<String>> =
        cols.mapIndexed { i, col ->
            envolver(
                fila.valores.getOrElse(i) { "" },
                fuenteCelda(col, fila, esEncabezado),
                col.ancho - 2 * PAD_X,
                if (esEncabezado) 2 else col.maxLineas
            )
        }

    private fun altoFila(lineas: List<List<String>>): Float {
        val n = lineas.maxOf { it.size }.coerceAtLeast(1)
        return 2 * PAD_Y + TAM_TABLA + (n - 1) * LINEA_TABLA
    }

    private fun dibujarFila(cols: List<Col>, fila: Fila, esEncabezado: Boolean, lineas: List<List<String>>, alto: Float) {
        var x = izq
        cols.forEachIndexed { i, col ->
            val celda = RectF(x, y, x + col.ancho, y + alto)
            val relleno = when {
                esEncabezado -> rellenoEncabezado
                fila.total || col.etiqueta -> rellenoTotal
                else -> null
            }
            relleno?.let { c.drawRect(celda, it) }
            c.drawRect(celda, trazoFino)
            val f = fuenteCelda(col, fila, esEncabezado)
            val alin = if (esEncabezado) Alin.CENTRO else col.alin
            lineas[i].forEachIndexed { k, linea ->
                val w = f.measureText(linea)
                val tx = when (alin) {
                    Alin.IZQ -> x + PAD_X
                    Alin.CENTRO -> x + (col.ancho - w) / 2f
                    Alin.DER -> x + col.ancho - PAD_X - w
                }
                c.drawText(linea, tx, y + PAD_Y + TAM_TABLA * 0.82f + k * LINEA_TABLA, f)
            }
            x += col.ancho
        }
        y += alto
    }

    /** Tabla con bordes. El encabezado se repite si la tabla continúa en otra página. */
    private fun tabla(cols: List<Col>, filas: List<Fila>, conEncabezado: Boolean = true) {
        val encabezado = Fila(cols.map { it.titulo })
        val lineasEnc = if (conEncabezado) lineasFila(cols, encabezado, true) else emptyList()
        val altoEnc = if (conEncabezado) altoFila(lineasEnc) else 0f
        var primera = true
        for (fila in filas) {
            val lineas = lineasFila(cols, fila, false)
            val alto = altoFila(lineas)
            // La primera fila se ubica junto al encabezado y con espacio para al menos 2 filas más,
            // para que una tabla no empiece al final de una página con una sola fila.
            val salto = espacio(alto + if (primera) altoEnc + 2 * (2 * PAD_Y + TAM_TABLA) else 0f)
            if (conEncabezado && (primera || salto)) dibujarFila(cols, encabezado, true, lineasEnc, altoEnc)
            dibujarFila(cols, fila, false, lineas, alto)
            primera = false
        }
        y += 10f
    }

    // ---------------- Portada e índice ----------------

    private fun portada() {
        nuevaPagina()
        c.drawLine(izq, 78f, der, 78f, trazoGrueso)
        y = 116f
        centrado("INFORME DE PAGOS DE CUENTAS", fTituloDoc, y)
        y += 22f
        centrado("Registro de pagos y comprobantes de respaldo", fSubDoc, y)
        y += 18f
        centrado("Período informado: ${plan.periodoTexto}", fSubDoc, y)
        y += 18f
        plan.d.emitidoPor?.let {
            centrado("Emitido por: $it", fSubDoc, y)
            y += 18f
        }
        c.drawLine(izq, y, der, y, trazoGrueso)
        y += 30f

        // Índice
        y += fH1.textSize
        c.drawText("ÍNDICE", izq, y, fH1)
        y += 7f
        c.drawLine(izq, y, der, y, trazoTitulo)
        y += 6f
        val punto = fIndice2.measureText(" .")
        plan.indice.forEach { e ->
            val f = if (e.nivel == 1) fIndice1 else fIndice2
            val alto = if (e.nivel == 1) 22f else 16f
            espacio(alto)
            y += alto
            val sangria = if (e.nivel == 1) 0f else 22f
            val numPag = paginasIndice[e.numero]?.toString() ?: ""
            val anchoNum = fIndice2.measureText("000")
            val etiqueta = if (e.nivel == 1) "${e.numero}.   ${e.texto.uppercase(Fmt.LOCALE)}" else "${e.numero}   ${e.texto}"
            val texto = ajustar(etiqueta, f, ancho - sangria - anchoNum - 24f)
            c.drawText(texto, izq + sangria, y, f)
            if (numPag.isNotEmpty()) c.drawText(numPag, der - f.measureText(numPag), y, f)
            val x1 = izq + sangria + f.measureText(texto) + 4f
            val x2 = der - anchoNum - 4f
            val n = ((x2 - x1) / punto).toInt()
            if (n > 0) c.drawText(" .".repeat(n), x1, y, fIndice2)
        }
    }

    // ---------------- 1. Antecedentes ----------------

    private fun seccionAntecedentes() {
        titulo1("1", "Antecedentes del informe", paginaNueva = true)
        val d = plan.d
        val desde = fechaLarga(d.desde.atDay(1))
        val hasta = fechaLarga(d.hasta.atEndOfMonth())
        val anexosTxt = if (plan.anexos.isNotEmpty())
            " Los comprobantes de respaldo de cada pago se adjuntan en la sección 4 (Anexos)." else ""
        parrafo(
            "El presente informe resume los pagos de cuentas registrados en la aplicación PagoListo cuya " +
                "fecha de pago se encuentra entre el $desde y el $hasta. Los montos se expresan en pesos chilenos (CLP)." +
                anexosTxt
        )
        val filas = mutableListOf(
            Fila(listOf("Período informado", "${Fmt.mes(d.desde.periodo())} a ${Fmt.mes(d.hasta.periodo())}")),
            Fila(listOf("Cantidad de meses", plan.meses.toString())),
            Fila(listOf("Criterio de selección", "Pagos con fecha de pago dentro del período")),
            Fila(listOf("Cuentas incluidas", plan.cuentas.size.toString())),
            Fila(listOf("Pagos registrados", d.pagos.size.toString())),
            Fila(listOf("Pagos con comprobante", "${plan.conComprobante} de ${d.pagos.size}")),
            Fila(listOf("Monto total pagado", Fmt.monto(plan.totalGeneral))),
            Fila(listOf("Fecha de emisión", plan.emision))
        )
        d.emitidoPor?.let { filas.add(Fila(listOf("Emitido por", it))) }
        tabla(listOf(Col("", 170f, etiqueta = true), Col("", ancho - 170f, maxLineas = 3)), filas, conEncabezado = false)
    }

    // ---------------- 2. Resumen ----------------

    private fun seccionResumen() {
        titulo1("2", "Resumen general", paginaNueva = false)

        titulo2("2.1", "Totales por cuenta")
        val cols = listOf(
            Col("N°", 26f, Alin.CENTRO),
            Col("Tipo", 72f),
            Col("Empresa", 98f, maxLineas = 2),
            Col("N° cliente", 76f),
            Col("Titular", 96f, maxLineas = 2),
            Col("Pagos", 40f, Alin.CENTRO),
            Col("Total pagado", ancho - 408f, Alin.DER)
        )
        val filas = plan.cuentas.mapIndexed { i, cta ->
            val ps = plan.porCuenta[cta.id].orEmpty()
            Fila(listOf("${i + 1}", cta.tipo, cta.empresa, cta.numeroCliente, cta.titular, "${ps.size}", Fmt.monto(ps.sumOf { it.monto })))
        } + Fila(listOf("", "TOTAL", "", "", "", "${plan.d.pagos.size}", Fmt.monto(plan.totalGeneral)), total = true)
        tabla(cols, filas)

        titulo2("2.2", "Totales por mes")
        val colsMes = listOf(
            Col("N°", 30f, Alin.CENTRO),
            Col("Mes (según fecha de pago)", 200f),
            Col("Cantidad de pagos", 110f, Alin.CENTRO),
            Col("Total pagado", ancho - 340f, Alin.DER)
        )
        val porMes = plan.d.pagos.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.fechaPago)) }
        val meses = generateSequence(plan.d.desde) { it.plusMonths(1) }.takeWhile { !it.isAfter(plan.d.hasta) }.toList()
        val filasMes = meses.mapIndexed { i, ym ->
            val ps = porMes[ym].orEmpty()
            Fila(listOf("${i + 1}", Fmt.mes(ym.periodo()), "${ps.size}", Fmt.monto(ps.sumOf { it.monto })))
        } + Fila(listOf("", "TOTAL", "${plan.d.pagos.size}", Fmt.monto(plan.totalGeneral)), total = true)
        tabla(colsMes, filasMes)
    }

    // ---------------- 3. Detalle ----------------

    private fun seccionDetalle() {
        titulo1("3", "Detalle de pagos por cuenta", paginaNueva = false)
        val cols = listOf(
            Col("N°", 26f, Alin.CENTRO),
            Col("Mes de la boleta", 88f),
            Col("Fecha de pago", 68f, Alin.CENTRO),
            Col("Monto", 74f, Alin.DER),
            Col("Respaldo", 62f, Alin.CENTRO),
            Col("Observación", ancho - 318f, maxLineas = 3)
        )
        plan.cuentas.forEachIndexed { i, cta ->
            val ps = plan.porCuenta[cta.id].orEmpty()
            titulo2("3.${i + 1}", "${cta.tipo} — ${cta.empresa}", minimoDespues = 150f)
            val anchoEtq = 86f
            val anchoVal = (ancho - 2 * anchoEtq) / 2f
            tabla(
                listOf(Col("", anchoEtq, etiqueta = true), Col("", anchoVal), Col("", anchoEtq, etiqueta = true), Col("", anchoVal)),
                listOf(
                    Fila(listOf("N° de cliente", cta.numeroCliente, "Titular", cta.titular)),
                    Fila(listOf("Pagos", "${ps.size}", "Total pagado", Fmt.monto(ps.sumOf { it.monto })))
                ),
                conEncabezado = false
            )
            if (ps.isEmpty()) {
                parrafo("No se registran pagos de esta cuenta en el período informado.", fCursiva)
            } else {
                val filas = ps.mapIndexed { k, p ->
                    val respaldo = when {
                        p.archivo == null -> "No"
                        plan.numeroAnexo[p.id] != null -> "Anexo ${plan.numeroAnexo[p.id]}"
                        else -> "Sí"
                    }
                    Fila(listOf("${k + 1}", Fmt.mes(p.periodo), Fmt.fecha(p.fechaPago), Fmt.monto(p.monto), respaldo, p.observacion))
                } + Fila(listOf("", "SUBTOTAL", "", Fmt.monto(ps.sumOf { it.monto }), "", ""), total = true)
                tabla(cols, filas)
            }
        }
    }

    // ---------------- 4. Anexos ----------------

    private fun seccionAnexos() {
        titulo1("4", "Anexos: comprobantes de pago", paginaNueva = true)
        parrafo(
            "A continuación se adjuntan los comprobantes registrados como respaldo de cada pago, " +
                "en el mismo orden del detalle de la sección 3. Cada comprobante se presenta en una página."
        )
        val cols = listOf(
            Col("Anexo", 44f, Alin.CENTRO),
            Col("Cuenta", 150f, maxLineas = 2),
            Col("Mes de la boleta", 90f),
            Col("Fecha de pago", 66f, Alin.CENTRO),
            Col("Monto", ancho - 410f, Alin.DER),
            Col("Archivo", 60f, Alin.CENTRO)
        )
        val filas = plan.anexos.map { p ->
            val cta = plan.cuentasPorId[p.cuentaId]
            Fila(
                listOf(
                    plan.numeroAnexo[p.id] ?: "",
                    "${cta?.tipo ?: ""} — ${cta?.empresa ?: ""}",
                    Fmt.mes(p.periodo),
                    Fmt.fecha(p.fechaPago),
                    Fmt.monto(p.monto),
                    if (p.archivoTipo == FileStore.TIPO_PDF) "PDF" else "Imagen"
                )
            )
        }
        tabla(cols, filas)

        plan.anexos.forEachIndexed { i, p ->
            val cta = plan.cuentasPorId[p.cuentaId] ?: return@forEachIndexed
            val numero = "4.${i + 1}"
            val total = plan.paginasAnexo[p.id] ?: 1
            for (k in 0 until total) {
                val bmp = if (dibujarImagenes) cargarImagen(p, k) else null
                paginaAnexo(numero, i + 1, cta, p, k, total, bmp)
                bmp?.recycle()
            }
        }
    }

    private fun cargarImagen(p: Pago, indice: Int): Bitmap? = try {
        val f = archivos.file(p.archivo ?: "")
        if (p.archivoTipo == FileStore.TIPO_PDF) archivos.conPdf(f) { r -> archivos.renderPagina(r, indice, RESOLUCION_ANEXO) }
        else archivos.cargarImagen(f, RESOLUCION_ANEXO)
    } catch (e: Exception) {
        null
    }

    private fun paginaAnexo(numero: String, figura: Int, cta: Cuenta, p: Pago, k: Int, total: Int, bmp: Bitmap?) {
        nuevaPagina()
        if (k == 0) secciones[numero] = pagina
        val sufijo = if (total > 1) " (página ${k + 1} de $total)" else ""
        y += fH2.textSize
        c.drawText(ajustar("$numero   Comprobante: ${cta.tipo} — ${cta.empresa}$sufijo", fH2, ancho), izq, y, fH2)
        y += 10f
        val anchoEtq = 92f
        val anchoVal = (ancho - 2 * anchoEtq) / 2f
        tabla(
            listOf(Col("", anchoEtq, etiqueta = true), Col("", anchoVal), Col("", anchoEtq, etiqueta = true), Col("", anchoVal)),
            listOf(
                Fila(listOf("Mes de la boleta", Fmt.mes(p.periodo), "Fecha de pago", Fmt.fecha(p.fechaPago))),
                Fila(listOf("N° de cliente", cta.numeroCliente, "Monto pagado", Fmt.monto(p.monto)))
            ),
            conEncabezado = false
        )

        val leyenda = "Figura $figura. Comprobante de pago — ${cta.tipo}, ${cta.empresa}, ${Fmt.mes(p.periodo)}$sufijo."
        val altoLeyenda = 26f
        val areaArriba = y + 6f
        val areaAbajo = abajo - altoLeyenda

        if (bmp == null) {
            if (dibujarImagenes) {
                val medio = (areaArriba + areaAbajo) / 2f
                centrado("No fue posible incluir la imagen de este comprobante.", fCursiva, medio)
            }
            return
        }

        // Imagen centrada horizontal y verticalmente, con borde fino y leyenda debajo.
        val anchoDisp = ancho
        val altoDisp = areaAbajo - areaArriba
        val escala = minOf(anchoDisp / bmp.width, altoDisp / bmp.height)
        val w = bmp.width * escala
        val h = bmp.height * escala
        val izqImg = izq + (anchoDisp - w) / 2f
        val arribaImg = areaArriba + (altoDisp - h) / 2f
        val destino = RectF(izqImg, arribaImg, izqImg + w, arribaImg + h)
        c.drawBitmap(bmp, null, destino, pinturaImagen)
        c.drawRect(destino, trazoFino)
        val lineas = envolver(leyenda, fLeyenda, ancho, 2)
        var base = destino.bottom + 15f
        lineas.forEach {
            centrado(it, fLeyenda, base)
            base += 12f
        }
    }
}

// ======================================================================
//  API pública
// ======================================================================

class GeneradorInforme(private val context: Context, private val archivos: FileStore) {

    class Datos(
        val cuentas: List<Cuenta>,
        val pagos: List<Pago>,
        val desde: YearMonth,
        val hasta: YearMonth,
        val incluirAnexos: Boolean,
        /** Nombre y correo de la cuenta de Google conectada, si hay. */
        val emitidoPor: String? = null
    )

    private fun carpeta() = File(context.cacheDir, "informes").also { it.mkdirs() }

    private fun nombreBase() =
        "Informe_pagos_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm"))

    /**
     * Genera el PDF en dos pasadas: la primera calcula en qué página queda cada sección
     * (para el índice y el "Página X de Y"); la segunda dibuja el documento final.
     */
    fun pdf(d: Datos): File {
        val plan = Plan(d, archivos)

        val (totalPaginas, secciones) = run {
            val borrador = PdfDocument()
            try {
                val m = Maquetador(borrador, plan, archivos, dibujarImagenes = false, totalPaginas = 0, paginasIndice = emptyMap())
                m.componer()
                m.pagina to HashMap(m.secciones)
            } finally {
                borrador.close()
            }
        }

        val doc = PdfDocument()
        try {
            Maquetador(doc, plan, archivos, dibujarImagenes = true, totalPaginas = totalPaginas, paginasIndice = secciones).componer()
            val salida = File(carpeta(), nombreBase() + ".pdf")
            FileOutputStream(salida).use { doc.writeTo(it) }
            return salida
        } finally {
            doc.close()
        }
    }

    // ================= CSV (Excel) =================

    fun csv(d: Datos): File {
        val porCuenta = d.pagos.groupBy { it.cuentaId }
            .mapValues { (_, l) -> l.sortedWith(compareBy<Pago>({ it.fechaPago }, { it.id })) }
        val salida = File(carpeta(), nombreBase() + ".csv")
        fun q(s: String) = "\"" + s.replace("\"", "\"\"").replace('\n', ' ') + "\""
        salida.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("﻿") // para que Excel reconozca tildes y ñ
            w.write(
                listOf(
                    "Tipo", "Empresa", "N° cliente", "A nombre de", "Fecha de pago",
                    "Mes de la boleta", "Monto", "Comprobante", "Observación"
                ).joinToString(";") { q(it) }
            )
            w.write("\r\n")
            d.cuentas.forEach { c ->
                porCuenta[c.id].orEmpty().forEach { p ->
                    w.write(
                        listOf(
                            q(c.tipo), q(c.empresa), q(c.numeroCliente), q(c.titular),
                            Fmt.fecha(p.fechaPago), q(Fmt.mes(p.periodo)), Fmt.montoPlano(p.monto),
                            if (p.archivo != null) "Sí" else "No", q(p.observacion)
                        ).joinToString(";")
                    )
                    w.write("\r\n")
                }
            }
        }
        return salida
    }
}
