package cl.pagosaldia.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun Navegacion() {
    val nav = rememberNavController()
    val repo = LocalRepo.current
    // Al instalar, la primera pantalla pide iniciar sesión con Google.
    val primera = remember { if (repo.sesion.bienvenidaVista) "inicio" else "bienvenida" }

    NavHost(navController = nav, startDestination = primera) {

        composable("bienvenida") {
            BienvenidaScreen(onContinuar = {
                nav.navigate("inicio") {
                    popUpTo("bienvenida") { inclusive = true }
                }
            })
        }

        composable("inicio") {
            InicioScreen(
                onAbrirCuenta = { id -> nav.navigate("cuenta/$id") },
                onNuevaCuenta = { nav.navigate("cuentaForm/0") },
                onInforme = { nav.navigate("informe") },
                onRespaldo = { nav.navigate("respaldo") },
                onAjustes = { nav.navigate("ajustes") }
            )
        }

        composable(
            "cuenta/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entrada ->
            val id = entrada.arguments?.getLong("id") ?: 0L
            DetalleCuentaScreen(
                cuentaId = id,
                onVolver = { nav.popBackStack() },
                onEditar = { nav.navigate("cuentaForm/$id") },
                onPago = { pagoId -> nav.navigate("pago/$id/$pagoId") }
            )
        }

        composable(
            "cuentaForm/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entrada ->
            val id = entrada.arguments?.getLong("id") ?: 0L
            FormCuentaScreen(
                cuentaId = id,
                onVolver = { nav.popBackStack() },
                onGuardada = { nuevoId ->
                    nav.popBackStack()
                    if (id == 0L) nav.navigate("cuenta/$nuevoId")
                }
            )
        }

        composable(
            "pago/{cuentaId}/{pagoId}",
            arguments = listOf(
                navArgument("cuentaId") { type = NavType.LongType },
                navArgument("pagoId") { type = NavType.LongType }
            )
        ) { entrada ->
            FormPagoScreen(
                cuentaId = entrada.arguments?.getLong("cuentaId") ?: 0L,
                pagoId = entrada.arguments?.getLong("pagoId") ?: 0L,
                onVolver = { nav.popBackStack() }
            )
        }

        composable("informe") {
            InformeScreen(onVolver = { nav.popBackStack() })
        }

        composable("ajustes") {
            AjustesScreen(
                onVolver = { nav.popBackStack() },
                onRespaldo = { nav.navigate("respaldo") }
            )
        }

        composable("respaldo") {
            RespaldoScreen(onVolver = { nav.popBackStack() })
        }
    }
}
