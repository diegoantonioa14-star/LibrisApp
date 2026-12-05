package com.example.librisproyecto

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.data.AuthRepository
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
class SplashActivity : AppCompatActivity() {

    private val auth by lazy { AuthRepository(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        animarLogo()

        lifecycleScope.launch {
            val animacionMinima = async { delay(DURACION_MINIMA_MS) }
            val destino = decidirDestino()
            animacionMinima.await()
            startActivity(Intent(this@SplashActivity, destino))
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.aparecer, R.anim.desaparecer)
            finish()
        }
    }

    private suspend fun decidirDestino(): Class<*> {
        val usuario = auth.usuarioActual
        if (usuario == null) {
            auth.sesion.limpiar()
            return MainActivity::class.java
        }
        if (!auth.sesion.recordarSesion) {
            auth.cerrarSesion()
            return MainActivity::class.java
        }
        // Verifica que la cuenta siga activa (si no hay red, se conserva la sesión guardada)
        val vigente = withTimeoutOrNull(TIEMPO_VERIFICACION_MS) {
            runCatching { auth.recargarUsuario() }.getOrNull()
        }
        if (auth.usuarioActual == null) {
            auth.cerrarSesion()
            return MainActivity::class.java
        }
        if (vigente != null) {
            runCatching { withTimeoutOrNull(TIEMPO_VERIFICACION_MS) { auth.sincronizarPerfil(vigente) } }
        }
        return menu::class.java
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
