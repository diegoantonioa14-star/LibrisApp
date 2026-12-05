package com.example.librisproyecto

import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.librisproyecto.data.EstadoSolicitud
import com.example.librisproyecto.data.Solicitud
import com.example.librisproyecto.data.SolicitudesRepository
import com.example.librisproyecto.data.TipoSolicitud
import com.example.librisproyecto.data.mensajeDeError
import com.example.librisproyecto.ui.aplicarEstilo
import com.example.librisproyecto.ui.formatoFecha
import com.example.librisproyecto.ui.mostrarMensaje
import com.google.android.material.chip.ChipGroup
import com.google.firebase.firestore.ListenerRegistration

/** Historial de solicitudes del alumno; se actualiza en tiempo real cuando la biblioteca las resuelve. */
class historial : AppCompatActivity() {

    private val repo by lazy { SolicitudesRepository(this) }
    private var escucha: ListenerRegistration? = null
    private var solicitudes: List<Solicitud> = emptyList()
    private var filtro: EstadoSolicitud? = null
    private var cargado = false

    private lateinit var contenedor: LinearLayout
    private lateinit var estadoVacio: View
    private lateinit var tvEstadoVacio: TextView
    private lateinit var progreso: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_historial)

        contenedor = findViewById(R.id.contenedorHistorial)
        estadoVacio = findViewById(R.id.estadoVacioHistorial)
        tvEstadoVacio = findViewById(R.id.tvEstadoVacioHistorial)
        progreso = findViewById(R.id.pbHistorial)

        findViewById<View>(R.id.btnSalirHistorial).setOnClickListener { finish() }
        findViewById<ChipGroup>(R.id.grupoFiltros).setOnCheckedStateChangeListener { _, ids ->
            filtro = when (ids.firstOrNull()) {
                R.id.chipPendientes -> EstadoSolicitud.PENDIENTE
                R.id.chipAprobadas -> EstadoSolicitud.APROBADA
                R.id.chipRechazadas -> EstadoSolicitud.RECHAZADA
                R.id.chipCompletadas -> EstadoSolicitud.COMPLETADA
                else -> null
            }
            if (cargado) mostrarSolicitudes()
        }
    }

    override fun onStart() {
        super.onStart()
        escucha = runCatching {
            repo.escucharMisSolicitudes(
                alCambiar = { lista ->
                    solicitudes = lista
                    cargado = true
                    progreso.visibility = View.GONE
                    mostrarSolicitudes()
                },
                alFallar = { e ->
                    progreso.visibility = View.GONE
                    tvEstadoVacio.text = mensajeDeError(e)
                    estadoVacio.visibility = View.VISIBLE
                }
            )
        }.onFailure {
            progreso.visibility = View.GONE
            mostrarMensaje(mensajeDeError(it), error = true)
        }.getOrNull()
    }

    override fun onStop() {
        super.onStop()
        escucha?.remove()
        escucha = null
    }

    private fun mostrarSolicitudes() {
        val visibles = filtro?.let { f -> solicitudes.filter { it.estado == f } } ?: solicitudes
        contenedor.removeAllViews()
        if (visibles.isEmpty()) {
            tvEstadoVacio.text = if (solicitudes.isEmpty()) {
                "Aún no has enviado solicitudes.\nPide un libro desde el catálogo o propón una donación."
            } else {
                "No tienes solicitudes con estado \"${filtro?.etiqueta?.lowercase()}\"."
            }
            estadoVacio.visibility = View.VISIBLE
        } else {
            estadoVacio.visibility = View.GONE
            visibles.forEach { contenedor.addView(crearTarjeta(it)) }
        }
    }

    private fun crearTarjeta(solicitud: Solicitud): View {
        val vista = layoutInflater.inflate(R.layout.item_solicitud, contenedor, false)

        vista.findViewById<ImageView>(R.id.ivTipoSolicitud).setImageResource(
            when (solicitud.tipo) {
                TipoSolicitud.PRESTAMO -> R.drawable.ic_book
                TipoSolicitud.DEVOLUCION -> R.drawable.ic_undo
                TipoSolicitud.DONACION -> R.drawable.ic_heart
            }
        )
        vista.findViewById<TextView>(R.id.tvTipoSolicitud).text = "Solicitud de ${solicitud.tipo.etiqueta.lowercase()}"
        vista.findViewById<TextView>(R.id.tvEstadoSolicitud).apply {
            text = solicitud.estado.etiqueta
            aplicarEstilo(solicitud.estado)
        }
        vista.findViewById<TextView>(R.id.tvLibroSolicitud).text = solicitud.tituloLibro
        vista.findViewById<TextView>(R.id.tvDetalleSolicitud).text = listOf(
            solicitud.autorLibro,
            solicitud.isbnLibro.takeIf { it.isNotBlank() }?.let { "ISBN $it" }.orEmpty()
        ).filter { it.isNotBlank() }.joinToString(" · ")

        vista.findViewById<TextView>(R.id.tvFechaSolicitud).text = buildString {
            append("Enviada el ").append(formatoFecha(solicitud.fechaCreacion))
            if (solicitud.estado.resuelta && solicitud.fechaActualizacion != null) {
                append("\nActualizada el ").append(formatoFecha(solicitud.fechaActualizacion))
            }
        }

        if (solicitud.comentarioAdministrador.isNotBlank()) {
            vista.findViewById<View>(R.id.bloqueComentario).visibility = View.VISIBLE
            vista.findViewById<TextView>(R.id.tvComentarioSolicitud).text = solicitud.comentarioAdministrador
        }
        return vista
    }
}
