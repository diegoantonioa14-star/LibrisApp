package com.example.librisproyecto.pantallas

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.componentes.animarEntrada
import com.example.librisproyecto.componentes.aplicarEtiqueta
import com.example.librisproyecto.componentes.formatoFecha
import com.example.librisproyecto.componentes.mostrarCarga
import com.example.librisproyecto.componentes.mostrarMensaje
import com.example.librisproyecto.modelos.Prestamo
import com.example.librisproyecto.modelos.TipoSolicitud
import com.example.librisproyecto.servicios.ServicioSolicitudes
import com.example.librisproyecto.utilidades.RecordatoriosPrestamo
import com.example.librisproyecto.utilidades.Validaciones
import com.example.librisproyecto.utilidades.mensajeDeError
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

/**
 * Préstamos activos del alumno (sus solicitudes de préstamo aprobadas por la biblioteca)
 * y solicitudes de devolución. El préstamo se pide desde el catálogo.
 */
class PantallaPrestamos : AppCompatActivity() {

    private val servicioSolicitudes by lazy { ServicioSolicitudes(this) }
    private var escucha: ListenerRegistration? = null
    private var primeraCarga = true

    private lateinit var contenedor: LinearLayout
    private lateinit var estadoVacio: View
    private lateinit var progreso: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_prestamos)

        contenedor = findViewById(R.id.contenedorPrestamos)
        estadoVacio = findViewById(R.id.estadoVacioPrestamos)
        progreso = findViewById(R.id.pbPrestamos)

        findViewById<View>(R.id.btnSalirMovimiento).setOnClickListener { finish() }
        findViewById<View>(R.id.btnIrCatalogo).setOnClickListener {
            startActivity(Intent(this, PantallaCatalogo::class.java))
        }
    }

    override fun onStart() {
        super.onStart()
        escucha = runCatching {
            servicioSolicitudes.escucharPrestamosActivos(
                alCambiar = { prestamos ->
                    progreso.visibility = View.GONE
                    mostrarPrestamos(prestamos)
                    RecordatoriosPrestamo.verificar(this, prestamos)
                },
                alFallar = { e ->
                    progreso.visibility = View.GONE
                    findViewById<TextView>(R.id.tvEstadoVacioPrestamos).text = mensajeDeError(e)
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

    private fun mostrarPrestamos(prestamos: List<Prestamo>) {
        contenedor.removeAllViews()
        estadoVacio.visibility = if (prestamos.isEmpty()) View.VISIBLE else View.GONE
        prestamos.forEachIndexed { i, prestamo ->
            val tarjeta = crearTarjeta(prestamo)
            contenedor.addView(tarjeta)
            if (primeraCarga) tarjeta.animarEntrada(i * 60L)
        }
        primeraCarga = false
    }

    private fun crearTarjeta(prestamo: Prestamo): View {
        val vista = layoutInflater.inflate(R.layout.tarjeta_prestamo, contenedor, false)
        vista.findViewById<TextView>(R.id.tvTituloPrestamo).text = prestamo.tituloLibro
        vista.findViewById<TextView>(R.id.tvAutorPrestamo).text =
            "${prestamo.autorLibro.ifBlank { "Autor desconocido" }} · Prestado el ${formatoFecha(prestamo.fechaPrestamo, "d MMM yyyy")}"

        val vence = vista.findViewById<TextView>(R.id.tvVencePrestamo)
        val limite = prestamo.fechaLimite
        if (limite == null) {
            vence.text = "Sin fecha límite"
            vence.aplicarEtiqueta(R.color.libris_surface_variant, R.color.libris_text_secondary)
        } else {
            val dias = Validaciones.diasRestantes(limite)
            vence.text = when {
                dias < 0 -> "Vencido hace ${-dias} día(s)"
                dias == 0L -> "Vence hoy"
                dias == 1L -> "Vence mañana"
                else -> "Vence en $dias días · ${formatoFecha(limite, "d MMM")}"
            }
            when {
                dias < 0 -> vence.aplicarEtiqueta(R.color.libris_error_container, R.color.libris_error)
                dias <= 2 -> vence.aplicarEtiqueta(R.color.libris_warning_container, R.color.libris_warning)
                else -> vence.aplicarEtiqueta(R.color.libris_success_container, R.color.libris_success)
            }
        }

        val boton = vista.findViewById<MaterialButton>(R.id.btnSolicitarDevolucion)
        boton.setOnClickListener { confirmarDevolucion(prestamo, boton) }
        // Si ya hay una devolución pendiente, el botón se desactiva
        lifecycleScope.launch {
            val pendiente = runCatching {
                servicioSolicitudes.tieneSolicitudPendiente(TipoSolicitud.DEVOLUCION, prestamo.libroId)
            }.getOrDefault(false)
            if (pendiente) marcarDevolucionPendiente(boton)
        }
        return vista
    }

    private fun marcarDevolucionPendiente(boton: MaterialButton) {
        boton.isEnabled = false
        boton.text = "Devolución pendiente de confirmar"
        boton.icon = null
    }

    private fun confirmarDevolucion(prestamo: Prestamo, boton: MaterialButton) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Solicitar devolución")
            .setMessage(
                "Entrega \"${prestamo.tituloLibro}\" en la biblioteca. El libro se marcará como devuelto " +
                    "cuando un administrador confirme que lo recibió."
            )
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Enviar solicitud") { _, _ ->
                boton.mostrarCarga(true, "Enviando…")
                lifecycleScope.launch {
                    try {
                        servicioSolicitudes.solicitarDevolucion(prestamo)
                        boton.mostrarCarga(false)
                        marcarDevolucionPendiente(boton)
                        mostrarMensaje("Solicitud de devolución enviada")
                    } catch (e: Exception) {
                        boton.mostrarCarga(false)
                        mostrarMensaje(mensajeDeError(e), error = true)
                    }
                }
            }
            .show()
    }
}
