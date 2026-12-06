package com.example.librisproyecto.pantallas

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.componentes.Seccion
import com.example.librisproyecto.componentes.aplicarEtiqueta
import com.example.librisproyecto.componentes.configurarNavegacion
import com.example.librisproyecto.componentes.mostrarCarga
import com.example.librisproyecto.componentes.mostrarMensaje
import com.example.librisproyecto.modelos.Libro
import com.example.librisproyecto.modelos.TipoSolicitud
import com.example.librisproyecto.servicios.ServicioSolicitudes
import com.example.librisproyecto.utilidades.mensajeDeError
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

/** Catálogo en tiempo real desde la colección `libros`; desde aquí se solicitan préstamos. */
class PantallaCatalogo : AppCompatActivity() {

    private val servicioSolicitudes by lazy { ServicioSolicitudes(this) }
    private var escucha: ListenerRegistration? = null
    private var libros: List<Libro> = emptyList()
    private var filtro = ""

    private lateinit var contenedor: LinearLayout
    private lateinit var tvResumen: TextView
    private lateinit var estadoVacio: View
    private lateinit var tvEstadoVacio: TextView
    private lateinit var progreso: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_catalogo)

        contenedor = findViewById(R.id.contenedorLibrosCatalogo)
        tvResumen = findViewById(R.id.tvResumenCatalogo)
        estadoVacio = findViewById(R.id.estadoVacioCatalogo)
        tvEstadoVacio = findViewById(R.id.tvEstadoVacioCatalogo)
        progreso = findViewById(R.id.pbCatalogo)
        configurarNavegacion(Seccion.CATALOGO)

        findViewById<TextView>(R.id.etBuscarLibro).doAfterTextChanged {
            filtro = it?.toString().orEmpty().trim()
            mostrarLibros()
        }
    }

    override fun onStart() {
        super.onStart()
        escucha = runCatching {
            servicioSolicitudes.escucharCatalogo(
                alCambiar = { lista ->
                    libros = lista
                    progreso.visibility = View.GONE
                    mostrarLibros()
                },
                alFallar = { e ->
                    progreso.visibility = View.GONE
                    tvResumen.text = "No se pudo cargar"
                    mostrarVacio(mensajeDeError(e))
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

    private fun mostrarLibros() {
        val visibles = if (filtro.isBlank()) libros else libros.filter { libro ->
            listOf(libro.titulo, libro.autor, libro.isbn, libro.editorial)
                .any { it.contains(filtro, ignoreCase = true) }
        }
        val disponibles = libros.count { it.disponible }
        tvResumen.text = if (filtro.isBlank()) "${libros.size} libros · $disponibles disponibles"
        else "${visibles.size} resultados"

        contenedor.removeAllViews()
        when {
            libros.isEmpty() -> mostrarVacio("Aún no hay libros en el catálogo.")
            visibles.isEmpty() -> mostrarVacio("No encontramos libros que coincidan con \"$filtro\".")
            else -> {
                estadoVacio.visibility = View.GONE
                visibles.forEach { contenedor.addView(crearTarjeta(it)) }
            }
        }
    }

    private fun mostrarVacio(mensaje: String) {
        tvEstadoVacio.text = mensaje
        estadoVacio.visibility = View.VISIBLE
    }

    private fun crearTarjeta(libro: Libro): View {
        val tarjeta = layoutInflater.inflate(R.layout.tarjeta_libro, contenedor, false)
        tarjeta.findViewById<TextView>(R.id.tvTituloLibro).text = libro.titulo
        tarjeta.findViewById<TextView>(R.id.tvInfoLibro).text =
            listOf(libro.autor, libro.editorial).filter { it.isNotBlank() }.joinToString(" · ")
        aplicarDisponibilidad(tarjeta.findViewById(R.id.tvEstadoLibro), libro.disponible)
        tarjeta.setOnClickListener { mostrarDetalle(libro) }
        return tarjeta
    }

    private fun aplicarDisponibilidad(etiqueta: TextView, disponible: Boolean) {
        etiqueta.text = if (disponible) "Disponible" else "Prestado"
        if (disponible) etiqueta.aplicarEtiqueta(R.color.libris_success_container, R.color.libris_success)
        else etiqueta.aplicarEtiqueta(R.color.libris_warning_container, R.color.libris_warning)
    }

    private fun mostrarDetalle(libro: Libro) {
        val hoja = BottomSheetDialog(this)
        val vista = layoutInflater.inflate(R.layout.hoja_libro, null)
        hoja.setContentView(vista)

        vista.findViewById<TextView>(R.id.tvTituloDetalle).text = libro.titulo
        vista.findViewById<TextView>(R.id.tvAutorDetalle).text = libro.autor
        aplicarDisponibilidad(vista.findViewById(R.id.tvEstadoDetalle), libro.disponible)
        vista.findViewById<TextView>(R.id.tvDatosDetalle).text = buildString {
            append("Editorial: ").append(libro.editorial.ifBlank { "No especificada" })
            append("\nISBN: ").append(libro.isbn.ifBlank { "No registrado" })
        }
        vista.findViewById<TextView>(R.id.tvDescripcionDetalle).apply {
            text = libro.descripcion
            visibility = if (libro.descripcion.isBlank()) View.GONE else View.VISIBLE
        }
        val aviso = vista.findViewById<TextView>(R.id.tvAvisoDetalle)
        val boton = vista.findViewById<MaterialButton>(R.id.btnSolicitarPrestamo)

        if (!libro.disponible) {
            boton.isEnabled = false
            boton.text = "No disponible por ahora"
            aviso.text = "Este libro está prestado. Vuelve a consultarlo más tarde."
        } else {
            // Comprueba si ya existe una solicitud pendiente para no permitir duplicados
            boton.mostrarCarga(true, "Comprobando…")
            lifecycleScope.launch {
                val pendiente = runCatching { servicioSolicitudes.tieneSolicitudPendiente(TipoSolicitud.PRESTAMO, libro.id) }
                    .getOrDefault(false)
                boton.mostrarCarga(false)
                if (pendiente) {
                    boton.isEnabled = false
                    boton.text = "Solicitud pendiente"
                    aviso.text = "Ya solicitaste este libro. Consulta su estado en \"Mis solicitudes\"."
                }
            }
        }

        boton.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Confirmar solicitud")
                .setMessage("¿Quieres solicitar el préstamo de \"${libro.titulo}\"? La biblioteca revisará tu solicitud.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Solicitar") { _, _ -> enviarSolicitud(libro, boton, aviso, hoja) }
                .show()
        }
        hoja.show()
    }

    private fun enviarSolicitud(libro: Libro, boton: MaterialButton, aviso: TextView, hoja: BottomSheetDialog) {
        boton.mostrarCarga(true, "Enviando solicitud…")
        hoja.setCancelable(false)
        lifecycleScope.launch {
            try {
                servicioSolicitudes.solicitarPrestamo(libro)
                hoja.dismiss()
                MaterialAlertDialogBuilder(this@PantallaCatalogo)
                    .setIcon(R.drawable.ic_check)
                    .setTitle("Solicitud enviada")
                    .setMessage("Tu solicitud de préstamo de \"${libro.titulo}\" quedó pendiente de aprobación.")
                    .setPositiveButton("Entendido", null)
                    .show()
            } catch (e: Exception) {
                hoja.setCancelable(true)
                boton.mostrarCarga(false)
                aviso.text = mensajeDeError(e)
            }
        }
    }
}
