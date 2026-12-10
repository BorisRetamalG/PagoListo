package cl.pagosaldia.drive

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cl.pagosaldia.PagosApp
import cl.pagosaldia.data.Repositorio
import cl.pagosaldia.data.Respaldo
import cl.pagosaldia.data.Sesion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Respaldo en Google Drive. Estructura en "Mi unidad":
 *
 *   PagoListo/
 *     pagos_al_dia_datos.json   ← datos actuales (cuentas y pagos)
 *     Comprobantes/             ← cada foto o PDF (se suben solo los nuevos)
 *     Informes/                 ← informes que el usuario guarda en Drive
 *     Historial/                ← copia diaria de los datos (últimos 30 días)
 */
object DriveSync {

    private const val CARPETA_APP = "PagoListo"
    private const val NOMBRE_DATOS = "pagos_al_dia_datos.json"
    private const val TRABAJO_CAMBIOS = "respaldo_drive_cambios"
    private const val TRABAJO_DIARIO = "respaldo_drive_diario"
    private const val DIAS_HISTORIAL = 30

    private val candado = Mutex()

    private fun conRed() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Programa un respaldo poco después de un cambio (si hay varios cambios seguidos, se agrupan). */
    fun programar(context: Context) {
        val trabajo = OneTimeWorkRequestBuilder<TrabajoRespaldo>()
            .setConstraints(conRed())
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(TRABAJO_CAMBIOS, ExistingWorkPolicy.REPLACE, trabajo)
    }

    /** Respaldo de seguridad una vez al día. */
    fun programarDiario(context: Context) {
        val trabajo = PeriodicWorkRequestBuilder<TrabajoRespaldo>(1, TimeUnit.DAYS)
            .setConstraints(conRed())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(TRABAJO_DIARIO, ExistingPeriodicWorkPolicy.KEEP, trabajo)
    }

    fun cancelarTodo(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(TRABAJO_CAMBIOS)
        WorkManager.getInstance(context).cancelUniqueWork(TRABAJO_DIARIO)
    }

    private class Carpetas(val raiz: String, val comprobantes: String, val informes: String, val historial: String)

    private fun consultaCarpeta(nombre: String, padre: String) =
        "name = '$nombre' and mimeType = '${DriveApi.MIME_CARPETA}' and '$padre' in parents and trashed = false"

    private fun buscarRaiz(api: DriveApi): String? =
        api.buscar(consultaCarpeta(CARPETA_APP, "root")).firstOrNull()?.id

    private fun carpetas(api: DriveApi, s: Sesion): Carpetas {
        val guardada = s.carpetaRaiz?.takeIf { api.existe(it) }
        val raiz = guardada ?: (buscarRaiz(api) ?: api.crearCarpeta(CARPETA_APP, null))
        if (raiz != s.carpetaRaiz) {
            s.carpetaRaiz = raiz
            s.carpetaComprobantes = null
            s.carpetaInformes = null
            s.carpetaHistorial = null
        }
        fun sub(nombre: String, actual: String?, guardar: (String) -> Unit): String {
            actual?.takeIf { api.existe(it) }?.let { return it }
            val id = api.buscar(consultaCarpeta(nombre, raiz)).firstOrNull()?.id ?: api.crearCarpeta(nombre, raiz)
            guardar(id)
            return id
        }
        return Carpetas(
            raiz = raiz,
            comprobantes = sub("Comprobantes", s.carpetaComprobantes) { s.carpetaComprobantes = it },
            informes = sub("Informes", s.carpetaInformes) { s.carpetaInformes = it },
            historial = sub("Historial", s.carpetaHistorial) { s.carpetaHistorial = it }
        )
    }

    private fun mimeDe(nombre: String) = if (nombre.endsWith(".pdf")) "application/pdf" else "image/jpeg"

    /** Sube a Drive los comprobantes nuevos y la versión actual de los datos. */
    suspend fun respaldar(context: Context, repo: Repositorio) = candado.withLock {
        withContext(Dispatchers.IO) {
            val api = DriveApi(GoogleAuth.tokenSilencioso(context))
            val c = carpetas(api, repo.sesion)
            val cuentas = repo.todasLasCuentas()
            val pagos = repo.todosLosPagos()

            // 1) Comprobantes que aún no están en Drive
            val enDrive = api.buscar("'${c.comprobantes}' in parents and trashed = false").map { it.nombre }.toHashSet()
            pagos.mapNotNull { it.archivo }.distinct()
                .filter { it !in enDrive }
                .forEach { nombre ->
                    val f = repo.archivos.file(nombre)
                    if (f.exists()) api.subir(f, nombre, mimeDe(nombre), c.comprobantes)
                }

            // 2) Datos actuales (se sube el nuevo y luego se borra el anterior)
            val tmp = File(context.cacheDir, NOMBRE_DATOS)
            tmp.writeText(Respaldo.aJson(cuentas, pagos), Charsets.UTF_8)
            try {
                val anteriores = api.buscar("name = '$NOMBRE_DATOS' and '${c.raiz}' in parents and trashed = false")
                api.subir(tmp, NOMBRE_DATOS, "application/json", c.raiz)
                anteriores.forEach { runCatching { api.borrar(it.id) } }

                // 3) Copia del día en el historial
                val nombreDia = "datos_${LocalDate.now()}.json"
                val historial = api.buscar("'${c.historial}' in parents and trashed = false")
                historial.filter { it.nombre == nombreDia }.forEach { runCatching { api.borrar(it.id) } }
                api.subir(tmp, nombreDia, "application/json", c.historial)
                historial.filter { it.nombre != nombreDia }
                    .sortedByDescending { it.nombre }
                    .drop(DIAS_HISTORIAL - 1)
                    .forEach { runCatching { api.borrar(it.id) } }
            } finally {
                tmp.delete()
            }

            repo.sesion.ultimoRespaldo = System.currentTimeMillis()
            repo.sesion.estadoDrive = null
        }
    }

    /** Fecha del respaldo existente en Drive (texto), o null si no hay. */
    suspend fun buscarRespaldo(context: Context): String? = withContext(Dispatchers.IO) {
        val api = DriveApi(GoogleAuth.tokenSilencioso(context))
        val raiz = buscarRaiz(api) ?: return@withContext null
        val datos = api.buscar("name = '$NOMBRE_DATOS' and '$raiz' in parents and trashed = false")
            .maxByOrNull { it.modificado ?: "" } ?: return@withContext null
        datos.modificado?.let {
            runCatching {
                Instant.parse(it).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("dd-MM-yyyy 'a las' HH:mm"))
            }.getOrNull()
        } ?: "fecha desconocida"
    }

    /** Reemplaza los datos del teléfono por los del respaldo en Drive. Devuelve (cuentas, pagos). */
    suspend fun restaurar(context: Context, repo: Repositorio): Pair<Int, Int> = candado.withLock {
        val temporal = File(context.cacheDir, "restaurar_drive")
        val comprobantes = File(temporal, "comprobantes")
        val (cuentas, pagos) = withContext(Dispatchers.IO) {
            val api = DriveApi(GoogleAuth.tokenSilencioso(context))
            val raiz = buscarRaiz(api) ?: throw IOException("No hay respaldos en tu Google Drive")
            val datos = api.buscar("name = '$NOMBRE_DATOS' and '$raiz' in parents and trashed = false")
                .maxByOrNull { it.modificado ?: "" } ?: throw IOException("No hay respaldos en tu Google Drive")

            temporal.deleteRecursively()
            comprobantes.mkdirs()
            val json = File(temporal, "datos.json")
            api.descargar(datos.id, json)
            val resultado = Respaldo.desdeJson(json.readText(Charsets.UTF_8))

            val carpetaComp = api.buscar(consultaCarpeta("Comprobantes", raiz)).firstOrNull()?.id
            if (carpetaComp != null) {
                val enDrive = api.buscar("'$carpetaComp' in parents and trashed = false").associateBy { it.nombre }
                resultado.second.mapNotNull { it.archivo }.distinct().forEach { nombre ->
                    enDrive[nombre]?.let { api.descargar(it.id, File(comprobantes, File(nombre).name)) }
                }
            }
            resultado
        }
        Respaldo.aplicar(repo, cuentas, pagos, comprobantes)
        withContext(Dispatchers.IO) { temporal.deleteRecursively() }
        repo.sesion.estadoDrive = null
        cuentas.size to pagos.size
    }

    /** Guarda un informe en la carpeta "PagoListo/Informes" de Drive. */
    suspend fun subirInforme(context: Context, repo: Repositorio, f: File, mime: String) = withContext(Dispatchers.IO) {
        val api = DriveApi(GoogleAuth.tokenSilencioso(context))
        val c = carpetas(api, repo.sesion)
        api.subir(f, f.name, mime, c.informes)
        Unit
    }
}

/** Trabajo en segundo plano que ejecuta el respaldo en Drive. */
class TrabajoRespaldo(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {

    override suspend fun doWork(): Result {
        val repo = (applicationContext as PagosApp).repo
        if (!repo.sesion.conectada) return Result.success()
        return try {
            DriveSync.respaldar(applicationContext, repo)
            Result.success()
        } catch (e: SinPermisoGoogle) {
            repo.sesion.estadoDrive = "Debes volver a conectar tu cuenta de Google para seguir respaldando."
            Result.failure()
        } catch (e: Exception) {
            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                repo.sesion.estadoDrive = "El último respaldo falló: ${GoogleAuth.mensajeError(e)}"
                Result.failure()
            }
        }
    }
}

/** Para mostrar en pantalla cuándo fue el último respaldo. */
fun textoUltimoRespaldo(ms: Long): String =
    if (ms <= 0L) "Aún no se ha respaldado"
    else "Último respaldo: " + Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"))
