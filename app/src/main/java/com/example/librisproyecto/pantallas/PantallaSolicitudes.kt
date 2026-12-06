package com.example.librisproyecto.pantallas

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.componentes.Seccion
import com.example.librisproyecto.componentes.configurarNavegacion
import com.example.librisproyecto.componentes.mostrarCarga
import com.example.librisproyecto.componentes.mostrarMensaje
import com.example.librisproyecto.componentes.vincularTarjetaSolicitud
import com.example.librisproyecto.modelos.EstadoSolicitud
import com.example.librisproyecto.modelos.Solicitud
import com.example.librisproyecto.modelos.TipoSolicitud
import com.example.librisproyecto.servicios.ServicioSolicitudes
import com.example.librisproyecto.utilidades.mensajeDeError
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

/**
 * Historial de solicitudes del alumno; se actualiza en tiempo real cuando la biblioteca las
 * resuelve. Las solicitudes pendientes se pueden cancelar.
 */
class PantallaSolicitudes : AppCompatActivity() {

    private val servicioSolicitudes by lazy { ServicioSolicitudes(this) }
    private var escucha: ListenerRegistration? = null
    private var solicitudes: List<Solicitud> = emptyList()
    private var filtro: EstadoSolicitud? = null
    private var cargado = false
    private val cancelando = mutableSetOf<String>()

    private lateinit var contenedor: LinearLayout
    private lateinit var estadoVacio: View
    private lateinit var tvEstadoVacio: TextView
    private lateinit var progreso: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_solicitudes)

        contenedor = findViewById(R.id.contenedorHistorial)
        estadoVacio = findViewById(R.id.estadoVacioHistorial)
        tvEstadoVacio = findViewById(R.id.tvEstadoVacioHistorial)
        progreso = findViewById(R.id.pbHistorial)
        configurarNavegacion(Seccion.SOLICITUDES)

        findViewById<ChipGroup>(R.id.grupoFiltros).setOnCheckedStateChangeListener { _, ids ->
            filtro = when (ids.firstOrNull()) {
                R.id.chipPendientes -> EstadoSolicitud.PENDIENTE
                R.id.chipAprobadas -> EstadoSolicitud.APROBADA
                R.id.chipRechazadas -> EstadoSolicitud.RECHAZADA
                R.id.chipCanceladas -> EstadoSolicitud.CANCELADA
                R.id.chipCompletadas -> EstadoSolicitud.COMPLETADA
                else -> null
            }
            if (cargado) mostrarSolicitudes()
        }
    }

    override fun onStart() {
        super.onStart()
        escucha = runCatching {
            servicioSolicitudes.escucharMisSolicitudes(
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
        val vista = layoutInflater.inflate(R.layout.tarjeta_solicitud, contenedor, false)
        vincularTarjetaSolicitud(vista, solicitud, mostrarSolicitante = false)

        val boton = vista.findViewById<MaterialButton>(R.id.btnCancelarSolicitud)
        boton.visibility = if (solicitud.estado.cancelable) View.VISIBLE else View.GONE
        if (solicitud.id in cancelando) boton.mostrarCarga(true, "Cancelando…")
        boton.setOnClickListener { confirmarCancelacion(solicitud, boton) }
        return vista
    }

    private fun confirmarCancelacion(solicitud: Solicitud, boton: MaterialButton) {
        val detalle = when (solicitud.tipo) {
            TipoSolicitud.PRESTAMO -> "Ya no pedirás el préstamo de \"${solicitud.tituloLibro}\"."
            TipoSolicitud.DEVOLUCION ->
                "La biblioteca no registrará la devolución de \"${solicitud.tituloLibro}\" y el préstamo seguirá activo."
            TipoSolicitud.DONACION ->
                "Se retirará tu propuesta de donar \"${solicitud.tituloLibro}\" y se borrarán sus fotografías."
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("¿Cancelar solicitud?")
            .setMessage("$detalle Esta acción no se puede deshacer.")
            .setNegativeButton("Volver", null)
            .setPositiveButton("Cancelar solicitud") { _, _ -> cancelar(solicitud, boton) }
            .show()
    }

    private fun cancelar(solicitud: Solicitud, boton: MaterialButton) {
        if (!cancelando.add(solicitud.id)) return
        boton.mostrarCarga(true, "Cancelando…")
        lifecycleScope.launch {
            try {
                servicioSolicitudes.cancelar(solicitud)
                mostrarMensaje("Solicitud cancelada")
                // El listener en tiempo real actualiza la tarjeta con el nuevo estado
            } catch (e: Exception) {
                boton.mostrarCarga(false)
                mostrarMensaje(mensajeDeError(e), error = true)
            } finally {
                cancelando.remove(solicitud.id)
            }
        }
    }
}
