// Barra de navegación inferior: secciones, opción de administrador y cambio entre pantallas.
package com.example.librisproyecto.componentes

import android.app.Activity
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.example.librisproyecto.R
import com.example.librisproyecto.pantallas.PantallaCatalogo
import com.example.librisproyecto.pantallas.PantallaCuenta
import com.example.librisproyecto.pantallas.PantallaInicio
import com.example.librisproyecto.pantallas.PantallaSolicitudes
import com.example.librisproyecto.pantallas.admin.PantallaAdminSolicitudes
import com.example.librisproyecto.utilidades.AdministradorSesion
import com.google.android.material.bottomnavigation.BottomNavigationView

/** Secciones principales accesibles desde la barra de navegación inferior. */
enum class Seccion(val itemId: Int, val destino: Class<out Activity>) {
    INICIO(R.id.nav_inicio, PantallaInicio::class.java),
    CATALOGO(R.id.nav_catalogo, PantallaCatalogo::class.java),
    SOLICITUDES(R.id.nav_solicitudes, PantallaSolicitudes::class.java),
    CUENTA(R.id.nav_cuenta, PantallaCuenta::class.java),
    ADMIN(R.id.nav_admin, PantallaAdminSolicitudes::class.java);

    companion object {
        fun desde(itemId: Int): Seccion? = entries.firstOrNull { it.itemId == itemId }
    }
}

/**
 * Configura la barra inferior de una sección principal.
 *
 * La pila de pantallas se mantiene como [Inicio, sección]: desde cualquier sección, "atrás"
 * regresa a Inicio, e ir a Inicio cierra la sección abierta.
 */
fun AppCompatActivity.configurarNavegacion(actual: Seccion) {
    val nav = findViewById<BottomNavigationView>(R.id.navegacionInferior) ?: return
    actualizarOpcionAdmin()
    nav.selectedItemId = actual.itemId
    nav.setOnItemReselectedListener { }
    nav.setOnItemSelectedListener { item ->
        val destino = Seccion.desde(item.itemId) ?: return@setOnItemSelectedListener false
        if (destino != actual) irASeccion(actual, destino)
        // La selección visual la pone la pantalla de destino al abrirse
        false
    }
}

/** Muestra u oculta la pestaña de administración según el rol guardado en caché. */
fun Activity.actualizarOpcionAdmin() {
    val nav = findViewById<BottomNavigationView>(R.id.navegacionInferior) ?: return
    nav.menu.findItem(R.id.nav_admin)?.isVisible = AdministradorSesion(this).esAdministrador
}

fun Activity.irASeccion(actual: Seccion, destino: Seccion) {
    val intent = Intent(this, destino.destino)
    if (destino == Seccion.INICIO) {
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    startActivity(intent)
    if (actual != Seccion.INICIO) finish()
    @Suppress("DEPRECATION")
    overridePendingTransition(R.anim.aparecer, R.anim.desaparecer)
}
