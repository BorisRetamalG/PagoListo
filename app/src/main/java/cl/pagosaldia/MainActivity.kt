package cl.pagosaldia

import android.app.Application
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import cl.pagosaldia.data.Repositorio
import cl.pagosaldia.drive.DriveSync
import cl.pagosaldia.sistema.Bloqueo
import cl.pagosaldia.ui.DialogosActualizacion
import cl.pagosaldia.ui.LocalActualizador
import cl.pagosaldia.ui.LocalRepo
import cl.pagosaldia.ui.Navegacion
import cl.pagosaldia.ui.PantallaBloqueo
import cl.pagosaldia.ui.TemaPagos
import cl.pagosaldia.ui.rememberActualizador
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class PagosApp : Application() {
    val repo: Repositorio by lazy { Repositorio(this) }

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        alcance.launch {
            runCatching { repo.limpiarHuerfanos() }
        }
        // Cada vez que cambian los datos, se programa un respaldo en Google Drive.
        alcance.launch {
            repo.cambios.drop(1).collect {
                if (repo.sesion.conectada) DriveSync.programar(this@PagosApp)
            }
        }
        if (repo.sesion.conectada) DriveSync.programarDiario(this)

        // Bloqueo: cuando la app pasa a segundo plano (se cierra o se cambia de app), queda bloqueada.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                if (!Bloqueo.debeOmitir()) repo.seguridad.bloquear()
            }

            override fun onStart(owner: LifecycleOwner) {
                Bloqueo.reiniciar()
            }
        })
    }
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = (application as PagosApp).repo
        setContent {
            TemaPagos {
                CompositionLocalProvider(LocalRepo provides repo) {
                    val actualizador = rememberActualizador()
                    CompositionLocalProvider(LocalActualizador provides actualizador) {
                        val bloqueada by repo.seguridad.bloqueada.collectAsState()
                        val versionSeguridad by repo.seguridad.cambios.collectAsState()

                        // Con bloqueo activo, Android no muestra el contenido en la lista de apps recientes.
                        LaunchedEffect(versionSeguridad) {
                            if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!repo.seguridad.activa)
                        }
                        // Busca actualizaciones una vez por apertura, ya desbloqueada.
                        LaunchedEffect(bloqueada) {
                            if (!bloqueada) actualizador.buscarAlIniciar()
                        }

                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            Box(Modifier.fillMaxSize()) {
                                Navegacion()
                                if (bloqueada) PantallaBloqueo() else DialogosActualizacion(actualizador)
                            }
                        }
                    }
                }
            }
        }
    }
}
