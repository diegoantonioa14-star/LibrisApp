package com.example.librisproyecto.componentes

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.librisproyecto.R
import com.example.librisproyecto.modelos.EstadoSolicitud
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicatorSpec
import com.google.android.material.progressindicator.IndeterminateDrawable
import com.google.android.material.snackbar.Snackbar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * Componentes visuales reutilizados por todas las pantallas: mensajes, botones con carga,
 * animación de éxito, formato de fechas y etiquetas de estado.
 */

fun Context.dp(valor: Int): Int = (valor * resources.displayMetrics.density).toInt()

fun Context.color(res: Int): Int = ContextCompat.getColor(this, res)

/**
 * Muestra un indicador de carga dentro del botón y lo desactiva para evitar envíos repetidos.
 */
fun MaterialButton.mostrarCarga(cargando: Boolean, textoCarga: String = "Procesando…") {
    if (cargando) {
        if (getTag(R.id.tag_texto_original) == null) {
            setTag(R.id.tag_texto_original, text)
            setTag(R.id.tag_icono_original, icon)
        }
        val spec = CircularProgressIndicatorSpec(context, null, 0,
            com.google.android.material.R.style.Widget_Material3_CircularProgressIndicator_ExtraSmall
        ).apply { indicatorColors = intArrayOf(currentTextColor) }
        icon = IndeterminateDrawable.createCircularDrawable(context, spec)
        text = textoCarga
        isEnabled = false
    } else {
        (getTag(R.id.tag_texto_original) as? CharSequence)?.let { text = it }
        icon = getTag(R.id.tag_icono_original) as? android.graphics.drawable.Drawable
        setTag(R.id.tag_texto_original, null)
        setTag(R.id.tag_icono_original, null)
        isEnabled = true
    }
}

fun Activity.mostrarMensaje(texto: String, error: Boolean = false) {
    val raiz = findViewById<View>(android.R.id.content)
    Snackbar.make(raiz, texto, if (error) Snackbar.LENGTH_LONG else Snackbar.LENGTH_SHORT).apply {
        if (error) {
            setBackgroundTint(color(R.color.libris_error))
            setTextColor(color(R.color.white))
        } else {
            setBackgroundTint(color(R.color.libris_text))
        }
        setTextMaxLines(4)
    }.show()
}

/** Pequeña animación de entrada (desvanecido + desplazamiento) para listas y tarjetas. */
fun View.animarEntrada(retraso: Long = 0L) {
    alpha = 0f
    translationY = context.dp(16).toFloat()
    animate().alpha(1f).translationY(0f)
        .setStartDelay(retraso)
        .setDuration(320)
        .setInterpolator(DecelerateInterpolator())
        .start()
}

/**
 * Overlay de éxito (layout vista_exito.xml): aparece, el círculo con la palomita "rebota" y,
 * al terminar, ejecuta [alTerminar].
 */
fun Activity.mostrarExito(titulo: String, mensaje: String, alTerminar: () -> Unit) {
    val overlay = findViewById<View>(R.id.overlayExito) ?: return alTerminar()
    val circulo = overlay.findViewById<View>(R.id.circuloExito)
    val tvTitulo = overlay.findViewById<TextView>(R.id.tvTituloExito)
    val tvMensaje = overlay.findViewById<TextView>(R.id.tvMensajeExito)
    tvTitulo.text = titulo
    tvMensaje.text = mensaje

    overlay.alpha = 0f
    overlay.visibility = View.VISIBLE
    circulo.scaleX = 0.3f
    circulo.scaleY = 0.3f
    listOf(tvTitulo, tvMensaje).forEach { it.alpha = 0f; it.translationY = dp(12).toFloat() }

    overlay.animate().alpha(1f).setDuration(220).start()
    circulo.animate().scaleX(1f).scaleY(1f).setStartDelay(120).setDuration(520)
        .setInterpolator(OvershootInterpolator(2.2f)).start()
    tvTitulo.animate().alpha(1f).translationY(0f).setStartDelay(300).setDuration(300).start()
    tvMensaje.animate().alpha(1f).translationY(0f).setStartDelay(380).setDuration(300)
        .withEndAction { overlay.postDelayed({ alTerminar() }, 900) }
        .start()
}

fun formatoFecha(fecha: Date?, patron: String = "d MMM yyyy, HH:mm"): String =
    fecha?.let { SimpleDateFormat(patron, Locale.forLanguageTag("es-MX")).format(it) } ?: "Pendiente"

/** Colores de etiqueta para cada estado de solicitud. */
fun TextView.aplicarEstilo(estado: EstadoSolicitud) {
    val (fondo, texto) = when (estado) {
        EstadoSolicitud.PENDIENTE -> R.color.libris_warning_container to R.color.libris_warning
        EstadoSolicitud.APROBADA -> R.color.libris_success_container to R.color.libris_success
        EstadoSolicitud.RECHAZADA -> R.color.libris_error_container to R.color.libris_error
        EstadoSolicitud.COMPLETADA -> R.color.libris_info_container to R.color.libris_info
        EstadoSolicitud.CANCELADA -> R.color.libris_surface_variant to R.color.libris_text_secondary
    }
    aplicarEtiqueta(fondo, texto)
}

fun TextView.aplicarEtiqueta(fondoRes: Int, textoRes: Int) {
    setBackgroundResource(R.drawable.bg_tag)
    backgroundTintList = ColorStateList.valueOf(context.color(fondoRes))
    setTextColor(context.color(textoRes))
}
