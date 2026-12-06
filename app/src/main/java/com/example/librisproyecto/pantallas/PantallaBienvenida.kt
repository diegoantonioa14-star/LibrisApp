package com.example.librisproyecto.pantallas

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.servicios.ServicioAutenticacion
import com.example.librisproyecto.utilidades.await
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pantalla de carga: anima el logotipo mientras comprueba la sesión de Firebase Auth.
 *  - Sesión válida + "Mantener sesión iniciada" → menú principal.
 *  - Sesión sin esa opción (o sin sesión) → se cierra y se muestra el login.
 */
@SuppressLint("CustomSplashScreen")
class PantallaBienvenida : AppCompatActivity() {

    private val autenticacion by lazy { ServicioAutenticacion(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_bienvenida)
        animarLogo()

        lifecycleScope.launch {
            val animacionMinima = async { delay(DURACION_MINIMA_MS) }
            val destino = decidirDestino()
            animacionMinima.await()
            startActivity(Intent(this@PantallaBienvenida, destino))
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.aparecer, R.anim.desaparecer)
            finish()
        }
    }

    private suspend fun decidirDestino(): Class<*> {
        val usuario = autenticacion.usuarioActual
        if (usuario == null) {
            autenticacion.sesion.limpiar()
            return PantallaInicioSesion::class.java
        }
        if (!autenticacion.sesion.recordarSesion) {
            autenticacion.cerrarSesion()
            return PantallaInicioSesion::class.java
        }
        // Verifica que la cuenta siga activa (si no hay red, se conserva la sesión guardada)
        val vigente = withTimeoutOrNull(TIEMPO_VERIFICACION_MS) {
            runCatching { autenticacion.recargarUsuario() }.getOrNull()
        }
        if (autenticacion.usuarioActual == null) {
            autenticacion.cerrarSesion()
            return PantallaInicioSesion::class.java
        }
        if (vigente != null) {
            runCatching { withTimeoutOrNull(TIEMPO_VERIFICACION_MS) { autenticacion.sincronizarPerfil(vigente) } }
        }
        return PantallaInicio::class.java
    }

    private fun animarLogo() {
        val logo = findViewById<View>(R.id.ivLogoSplash)
        logo.scaleX = 0.6f
        logo.scaleY = 0.6f
        logo.alpha = 0f
        logo.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(650).setInterpolator(OvershootInterpolator(1.4f)).start()

        listOf(R.id.tvMarcaSplash, R.id.tvLemaSplash).forEachIndexed { i, id ->
            val vista = findViewById<View>(id)
            vista.translationY = 24f
            vista.animate().alpha(1f).translationY(0f)
                .setStartDelay(350L + i * 120L).setDuration(450)
                .setInterpolator(DecelerateInterpolator()).start()
        }
        findViewById<View>(R.id.progresoSplash).animate().alpha(1f).setStartDelay(800).setDuration(300).start()
    }

    private companion object {
        const val DURACION_MINIMA_MS = 1300L
        const val TIEMPO_VERIFICACION_MS = 2500L
    }
}
