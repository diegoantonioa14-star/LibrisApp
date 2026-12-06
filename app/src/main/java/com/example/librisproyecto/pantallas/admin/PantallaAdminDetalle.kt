package com.example.librisproyecto.pantallas.admin

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.componentes.aplicarEstilo
import com.example.librisproyecto.componentes.aplicarEtiqueta
import com.example.librisproyecto.componentes.formatoFecha
import com.example.librisproyecto.componentes.icono
import com.example.librisproyecto.componentes.mostrarCarga
import com.example.librisproyecto.componentes.mostrarMensaje
import com.example.librisproyecto.modelos.EstadoSolicitud
import com.example.librisproyecto.modelos.FotoDonacion
import com.example.librisproyecto.modelos.Solicitud
import com.example.librisproyecto.modelos.TipoSolicitud
import com.example.librisproyecto.servicios.ServicioAdministracion
import com.example.librisproyecto.utilidades.mensajeDeError
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Revisión de una solicitud por un administrador: datos del alumno y del libro, las tres
 * fotografías de una donación y las acciones permitidas según tipo y estado.
 */
class PantallaAdminDetalle : AppCompatActivity() {

    private val servicio = ServicioAdministracion()
    private var escucha: ListenerRegistration? = null
    private var solicitud: Solicitud? = null
    private var procesando = false
    private var fotosCargadas: String? = null
    private var solicitanteCargado: String? = null

    private lateinit var tilComentario: TextInputLayout
    private lateinit var btnPrincipal: MaterialButton
    private lateinit var btnSecundaria: MaterialButton
    private lateinit var btnRechazar: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_admin_detalle)

        tilComentario = findViewById(R.id.tilComentarioAdmin)
        btnPrincipal = findViewById(R.id.btnAccionPrincipal)
        btnSecundaria = findViewById(R.id.btnAccionSecundaria)
        btnRechazar = findViewById(R.id.btnRechazar)
        findViewById<View>(R.id.btnVolverDetalle).setOnClickListener { finish() }
        btnRechazar.setOnClickListener { confirmarRechazo() }

        if (intent.getStringExtra(EXTRA_ID).isNullOrBlank()) finish()
    }

    override fun onStart() {
        super.onStart()
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        escucha = servicio.escucharSolicitud(
            id,
            alCambiar = { s ->
                if (s == null) {
                    mostrarMensaje("La solicitud ya no existe.", error = true); finish()
                } else mostrar(s)
            },
            alFallar = { e -> mostrarMensaje(mensajeDeError(e), error = true) }
        )
    }

    override fun onStop() {
        super.onStop()
        escucha?.remove()
        escucha = null
    }

    private fun mostrar(s: Solicitud) {
        solicitud = s
        findViewById<View>(R.id.contenidoDetalle).visibility = View.VISIBLE
        findViewById<ImageView>(R.id.ivTipoDetalle).setImageResource(s.tipo.icono)
        findViewById<TextView>(R.id.tvTipoDetalle).text = "Solicitud de ${s.tipo.etiqueta.lowercase()}"
        findViewById<TextView>(R.id.tvEstadoDetalleSolicitud).apply {
            text = s.estado.etiqueta
            aplicarEstilo(s.estado)
        }
        findViewById<TextView>(R.id.tvFechasDetalle).text = buildString {
            append("Enviada el ").append(formatoFecha(s.fechaCreacion))
            s.fechaCancelacion?.let { append("\nCancelada el ").append(formatoFecha(it)) }
            s.fechaResolucion?.let { append("\nResuelta el ").append(formatoFecha(it)) }
        }

        findViewById<TextView>(R.id.tvLibroTituloDetalle).text = s.tituloLibro
        findViewById<TextView>(R.id.tvLibroDatosDetalle).text = buildString {
            append("Autor: ").append(s.autorLibro.ifBlank { "No indicado" })
            if (s.editorialLibro.isNotBlank()) append("\nEditorial: ").append(s.editorialLibro)
            append("\nISBN: ").append(s.isbnLibro.ifBlank { "No indicado" })
            if (s.descripcionLibro.isNotBlank()) append("\n\n").append(s.descripcionLibro)
        }

        findViewById<View>(R.id.bloqueComentarioDetalle).visibility =
            if (s.comentarioAdministrador.isNotBlank()) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.tvComentarioDetalle).text = s.comentarioAdministrador

        if (solicitanteCargado != s.usuarioId) cargarSolicitante(s)
        if (s.tipo == TipoSolicitud.PRESTAMO && s.estado == EstadoSolicitud.PENDIENTE) cargarDisponibilidad(s)
        else findViewById<View>(R.id.tvDisponibilidadDetalle).visibility = View.GONE
        if (s.tipo == TipoSolicitud.DONACION && fotosCargadas != s.id) cargarFotos(s)

        configurarAcciones(s)
    }

    private fun cargarSolicitante(s: Solicitud) {
        solicitanteCargado = s.usuarioId
        findViewById<TextView>(R.id.tvSolicitanteNombre).text = s.nombreUsuario.ifBlank { "Usuario" }
        findViewById<TextView>(R.id.tvSolicitanteDatos).text = "Matrícula: ${s.matricula.ifBlank { "—" }}"
        lifecycleScope.launch {
            val perfil = runCatching { servicio.obtenerUsuario(s.usuarioId) }.getOrNull() ?: return@launch
            findViewById<TextView>(R.id.tvSolicitanteNombre).text = perfil.nombreCompleto.ifBlank { s.nombreUsuario }
            findViewById<TextView>(R.id.tvSolicitanteDatos).text = listOf(
                "Matrícula: ${perfil.matricula.ifBlank { "—" }}",
                "Correo: ${perfil.correo.ifBlank { "—" }}",
                listOf(perfil.carrera, perfil.universidad).filter { it.isNotBlank() }.joinToString(" · ")
            ).filter { it.isNotBlank() }.joinToString("\n")
        }
    }

    private fun cargarDisponibilidad(s: Solicitud) {
        val etiqueta = findViewById<TextView>(R.id.tvDisponibilidadDetalle)
        val libroId = s.libroId ?: return
        lifecycleScope.launch {
            val libro = runCatching { servicio.obtenerLibro(libroId) }.getOrNull()
            etiqueta.visibility = View.VISIBLE
            when {
                libro == null -> {
                    etiqueta.text = "El libro ya no existe en el catálogo"
                    etiqueta.aplicarEtiqueta(R.color.libris_error_container, R.color.libris_error)
                }
                libro.disponible -> {
                    etiqueta.text = "Disponible ahora"
                    etiqueta.aplicarEtiqueta(R.color.libris_success_container, R.color.libris_success)
                }
                else -> {
                    etiqueta.text = "Prestado actualmente"
                    etiqueta.aplicarEtiqueta(R.color.libris_warning_container, R.color.libris_warning)
                }
            }
        }
    }

    private fun cargarFotos(s: Solicitud) {
        fotosCargadas = s.id
        val bloque = findViewById<View>(R.id.bloqueFotosDetalle)
        val fila = findViewById<LinearLayout>(R.id.filaFotosDetalle)
        fila.removeAllViews()
        val aviso = when {
            // Las fotografías son opcionales
            s.fotos.isEmpty() -> "El alumno envió esta donación sin fotografías."
            s.estado == EstadoSolicitud.CANCELADA -> "El alumno canceló la donación; sus fotografías se borraron."
            else -> null
        }
        if (aviso != null) {
            bloque.visibility = View.VISIBLE
            fila.addView(TextView(this).apply {
                text = aviso
                setTextAppearance(R.style.Libris_Text_Caption)
            })
            return
        }
        bloque.visibility = View.VISIBLE
        FotoDonacion.entries.forEach { foto ->
            val vista = layoutInflater.inflate(R.layout.tarjeta_foto_detalle, fila, false)
            vista.findViewById<TextView>(R.id.tvEtiquetaFotoDetalle).text = foto.etiqueta
            fila.addView(vista)
            val ruta = s.fotos[foto.clave]
            val iv = vista.findViewById<ShapeableImageView>(R.id.ivFotoDetalle)
            val pb = vista.findViewById<View>(R.id.pbFotoDetalle)
            val error = vista.findViewById<TextView>(R.id.tvErrorFotoDetalle)
            iv.contentDescription = "Fotografía: ${foto.etiqueta}"
            if (ruta == null) {
                pb.visibility = View.GONE
                error.text = "Sin foto"
                error.visibility = View.VISIBLE
                return@forEach
            }
            lifecycleScope.launch {
                try {
                    val bytes = servicio.descargarFoto(ruta)
                    val bitmap = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                    iv.setImageBitmap(bitmap)
                    iv.setOnClickListener { ampliar(foto.etiqueta, bitmap) }
                } catch (e: Exception) {
                    error.text = "No se pudo cargar"
                    error.visibility = View.VISIBLE
                } finally {
                    pb.visibility = View.GONE
                }
            }
        }
    }

    private fun ampliar(titulo: String, bitmap: Bitmap) {
        val iv = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            contentDescription = titulo
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(titulo)
            .setView(iv)
            .setPositiveButton("Cerrar", null)
            .show()
    }

    // ---------------- Acciones ----------------

    private fun configurarAcciones(s: Solicitud) {
        val acciones = findViewById<View>(R.id.bloqueAcciones)
        val sinAcciones = findViewById<TextView>(R.id.tvSinAcciones)
        btnSecundaria.visibility = View.GONE

        val disponible = when {
            s.estado == EstadoSolicitud.PENDIENTE -> true
            s.estado == EstadoSolicitud.APROBADA && s.tipo == TipoSolicitud.DONACION -> true
            else -> false
        }
        if (!disponible) {
            acciones.visibility = View.GONE
            sinAcciones.visibility = View.VISIBLE
            sinAcciones.text = when {
                s.estado == EstadoSolicitud.CANCELADA -> "El alumno canceló esta solicitud; ya no se puede aprobar."
                s.estado == EstadoSolicitud.APROBADA && s.tipo == TipoSolicitud.PRESTAMO ->
                    "Préstamo en curso. Se completará cuando confirmes su devolución."
                else -> "Esta solicitud ya fue ${s.estado.etiqueta.lowercase()}; no admite más acciones."
            }
            return
        }
        acciones.visibility = View.VISIBLE
        sinAcciones.visibility = View.GONE

        val libro = "\"${s.tituloLibro}\""
        val mensajeRegistro = "Se agregará $libro al catálogo como disponible y la donación quedará completada."
        when {
            s.tipo == TipoSolicitud.PRESTAMO -> asignarAccion(
                btnPrincipal, "Aprobar préstamo",
                "Se registrará el préstamo de $libro por ${ServicioAdministracion.DIAS_PLAZO} días " +
                    "y el libro quedará como no disponible."
            ) { servicio.aprobarPrestamo(s.id, comentario()) }

            s.tipo == TipoSolicitud.DEVOLUCION -> asignarAccion(
                btnPrincipal, "Confirmar devolución",
                "Confirma que recibiste $libro. El préstamo se cerrará y el libro volverá a estar disponible."
            ) { servicio.confirmarDevolucion(s.id, comentario()) }

            // Donación pendiente: se aprueba, o se registra directamente si el libro ya se recibió.
            s.estado == EstadoSolicitud.PENDIENTE -> {
                asignarAccion(
                    btnPrincipal, "Aprobar donación",
                    "El alumno deberá entregar $libro en la biblioteca. El libro entrará al catálogo cuando lo registres."
                ) { servicio.aprobarDonacion(s.id, comentario()) }
                asignarAccion(
                    btnSecundaria, "Registrar en el catálogo", mensajeRegistro,
                    textoBoton = "Ya lo recibí: registrar en el catálogo"
                ) { servicio.registrarDonacionEnCatalogo(s.id, comentario()) }
                btnSecundaria.visibility = View.VISIBLE
            }

            // Donación aprobada: solo falta registrarla cuando llegue el libro.
            else -> asignarAccion(btnPrincipal, "Registrar en el catálogo", mensajeRegistro) {
                servicio.registrarDonacionEnCatalogo(s.id, comentario())
            }
        }
    }

    /** Pone el texto del botón y le asigna una acción que se ejecuta después de confirmar. */
    private fun asignarAccion(
        boton: MaterialButton,
        titulo: String,
        mensaje: String,
        textoBoton: String = titulo,
        accion: suspend () -> Unit
    ) {
        boton.text = textoBoton
        boton.setOnClickListener { confirmar(titulo, mensaje, boton, accion) }
    }

    private fun comentario(): String = tilComentario.editText?.text?.toString()?.trim().orEmpty()

    private fun confirmar(titulo: String, mensaje: String, boton: MaterialButton, accion: suspend () -> Unit) {
        if (procesando) return
        MaterialAlertDialogBuilder(this)
            .setTitle(titulo)
            .setMessage(mensaje)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Confirmar") { _, _ -> ejecutar(boton, accion) }
            .show()
    }

    private fun confirmarRechazo() {
        val s = solicitud ?: return
        if (procesando) return
        tilComentario.error = null
        if (comentario().isBlank()) {
            tilComentario.error = "Escribe el motivo del rechazo"
            tilComentario.requestFocus()
            return
        }
        confirmar(
            "Rechazar solicitud",
            "El alumno verá este motivo:\n\n\"${comentario()}\"",
            btnRechazar
        ) { servicio.rechazar(s.id, comentario()) }
    }

    private fun ejecutar(boton: MaterialButton, accion: suspend () -> Unit) {
        procesando = true
        listOf(btnPrincipal, btnSecundaria, btnRechazar).forEach { it.isEnabled = false }
        boton.mostrarCarga(true)
        lifecycleScope.launch {
            try {
                accion()
                tilComentario.editText?.text?.clear()
                mostrarMensaje("Solicitud actualizada")
            } catch (e: Exception) {
                mostrarMensaje(mensajeDeError(e), error = true)
            } finally {
                procesando = false
                boton.mostrarCarga(false)
                listOf(btnPrincipal, btnSecundaria, btnRechazar).forEach { it.isEnabled = true }
            }
        }
    }

    companion object {
        const val EXTRA_ID = "solicitud_id"
    }
}
