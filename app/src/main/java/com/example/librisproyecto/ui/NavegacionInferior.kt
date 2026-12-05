package com.example.librisproyecto.ui

import android.app.Activity
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.example.librisproyecto.R
import com.example.librisproyecto.activity_catalogolibros
import com.example.librisproyecto.admin.AdminSolicitudesActivity
import com.example.librisproyecto.ajustes
import com.example.librisproyecto.data.SesionManager
import com.example.librisproyecto.historial
import com.example.librisproyecto.menu
import com.google.android.material.bottomnavigation.BottomNavigationView

/** Secciones principales accesibles desde la barra de navegación inferior. */
enum class Seccion(val itemId: Int, val destino: Class<out Activity>) {
    INICIO(R.id.nav_inicio, menu::class.java),
    CATALOGO(R.id.nav_catalogo, activity_catalogolibros::class.java),
    SOLICITUDES(R.id.nav_solicitudes, historial::class.java),
    CUENTA(R.id.nav_cuenta, ajustes::class.java),
    ADMIN(R.id.nav_admin, AdminSolicitudesActivity::class.java);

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
    nav.menu.findItem(R.id.nav_admin)?.isVisible = SesionManager(this).esAdministrador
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
