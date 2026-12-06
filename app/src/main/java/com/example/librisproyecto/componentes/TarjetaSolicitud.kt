// Tarjeta que muestra una solicitud (tipo, libro, estado y fechas) en las listas del alumno y del administrador.
package com.example.librisproyecto.componentes

import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.example.librisproyecto.R
import com.example.librisproyecto.modelos.EstadoSolicitud
import com.example.librisproyecto.modelos.Solicitud
import com.example.librisproyecto.modelos.TipoSolicitud

/** Icono representativo de cada tipo de solicitud. */
val TipoSolicitud.icono: Int
    get() = when (this) {
        TipoSolicitud.PRESTAMO -> R.drawable.ic_book
        TipoSolicitud.DEVOLUCION -> R.drawable.ic_undo
        TipoSolicitud.DONACION -> R.drawable.ic_heart
    }

/**
 * Rellena una tarjeta tarjeta_solicitud.xml. Lo usan el historial del alumno y el panel de
 * administración ([mostrarSolicitante] = true añade nombre y matrícula de quien la envió).
 */
fun vincularTarjetaSolicitud(vista: View, solicitud: Solicitud, mostrarSolicitante: Boolean) {
    vista.findViewById<ImageView>(R.id.ivTipoSolicitud).setImageResource(solicitud.tipo.icono)
    vista.findViewById<TextView>(R.id.tvTipoSolicitud).text =
        "Solicitud de ${solicitud.tipo.etiqueta.lowercase()}"
    vista.findViewById<TextView>(R.id.tvEstadoSolicitud).apply {
        text = solicitud.estado.etiqueta
        aplicarEstilo(solicitud.estado)
    }
    vista.findViewById<TextView>(R.id.tvLibroSolicitud).text = solicitud.tituloLibro
    vista.findViewById<TextView>(R.id.tvDetalleSolicitud).text = listOf(
        solicitud.autorLibro,
        solicitud.isbnLibro.takeIf { it.isNotBlank() }?.let { "ISBN $it" }.orEmpty()
    ).filter { it.isNotBlank() }.joinToString(" · ")

    vista.findViewById<TextView>(R.id.tvSolicitanteSolicitud).apply {
        visibility = if (mostrarSolicitante) View.VISIBLE else View.GONE
        text = listOf(solicitud.nombreUsuario.ifBlank { "Usuario sin nombre" }, solicitud.matricula)
            .filter { it.isNotBlank() }.joinToString(" · ")
    }

    vista.findViewById<TextView>(R.id.tvFechaSolicitud).text = buildString {
        append("Enviada el ").append(formatoFecha(solicitud.fechaCreacion))
        when {
            solicitud.estado == EstadoSolicitud.CANCELADA && solicitud.fechaCancelacion != null ->
                append("\nCancelada el ").append(formatoFecha(solicitud.fechaCancelacion))
            solicitud.estado.resuelta && solicitud.fechaActualizacion != null ->
                append("\nActualizada el ").append(formatoFecha(solicitud.fechaActualizacion))
        }
    }

    val bloque = vista.findViewById<View>(R.id.bloqueComentario)
    if (solicitud.comentarioAdministrador.isNotBlank()) {
        bloque.visibility = View.VISIBLE
        vista.findViewById<TextView>(R.id.tvComentarioSolicitud).text = solicitud.comentarioAdministrador
    } else {
        bloque.visibility = View.GONE
    }
}
