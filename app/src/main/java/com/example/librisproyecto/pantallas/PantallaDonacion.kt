package com.example.librisproyecto.pantallas

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.componentes.SelectorImagen
import com.example.librisproyecto.componentes.aplicarEtiqueta
import com.example.librisproyecto.componentes.mostrarCarga
import com.example.librisproyecto.componentes.mostrarMensaje
import com.example.librisproyecto.modelos.DatosDonacion
import com.example.librisproyecto.modelos.FotoDonacion
import com.example.librisproyecto.servicios.ServicioSolicitudes
import com.example.librisproyecto.utilidades.ErrorAlmacenamientoNoDisponible
import com.example.librisproyecto.utilidades.ImagenPreparada
import com.example.librisproyecto.utilidades.UtilidadesImagen
import com.example.librisproyecto.utilidades.Validaciones
import com.example.librisproyecto.utilidades.mensajeDeError
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.textfield.TextInputLayout
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Formulario de solicitud de donación. Solo los datos del libro son obligatorios; las fotografías
 * (portada, contraportada e ISBN) son opcionales y se toman con la cámara o se eligen de la galería.
 * El ISBN se escribe a mano o se escanea del código de barras.
 * No agrega el libro al catálogo: solo crea una solicitud pendiente que revisa un administrador.
 */
class PantallaDonacion : AppCompatActivity() {

    private val servicioSolicitudes by lazy { ServicioSolicitudes(this) }

    private val fotos = mutableMapOf<FotoDonacion, ImagenPreparada>()
    private var fotoEnEdicion: FotoDonacion? = null
    private var enviando = false
    private lateinit var ranuras: Map<FotoDonacion, View>

    private val selector = SelectorImagen(this) { uri -> fotoEnEdicion?.let { procesarFoto(it, uri) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_donacion)
        selector.restaurarEstado(savedInstanceState)
        fotoEnEdicion = savedInstanceState?.getString(CLAVE_EN_EDICION)
            ?.let { clave -> FotoDonacion.entries.firstOrNull { it.clave == clave } }

        val tilTitulo = findViewById<TextInputLayout>(R.id.tilDonarNombre)
        val tilAutor = findViewById<TextInputLayout>(R.id.tilDonarAutor)
        val tilIsbn = findViewById<TextInputLayout>(R.id.tilDonarIsbn)
        val tilEditorial = findViewById<TextInputLayout>(R.id.tilDonarEditorial)
        val tilDescripcion = findViewById<TextInputLayout>(R.id.tilDonarDescripcion)
        val campos = listOf(tilTitulo, tilAutor, tilIsbn, tilEditorial, tilDescripcion)
        val btnDonar = findViewById<MaterialButton>(R.id.btnConfirmarDonacion)

        ranuras = mapOf(
            FotoDonacion.PORTADA to findViewById(R.id.slotPortada),
            FotoDonacion.CONTRAPORTADA to findViewById(R.id.slotContraportada),
            FotoDonacion.ISBN to findViewById(R.id.slotIsbn)
        )
        ranuras.forEach { (foto, vista) ->
            val numero = FotoDonacion.entries.indexOf(foto) + 1
            vista.findViewById<TextView>(R.id.tvEtiquetaFoto).text = "$numero. ${foto.etiqueta}"
            vista.findViewById<TextView>(R.id.tvDescripcionFoto).text = foto.descripcion
            vista.setOnClickListener { elegirFoto(foto) }
            vista.findViewById<View>(R.id.btnFoto).setOnClickListener { elegirFoto(foto) }
        }
        restaurarFotos(savedInstanceState)
        actualizarRanuras()

        campos.forEach { til -> til.editText?.setOnFocusChangeListener { _, _ -> til.error = null } }
        tilIsbn.setEndIconOnClickListener { escanearIsbn(tilIsbn) }
        findViewById<View>(R.id.btnSalirTransacciones).setOnClickListener { finish() }

        btnDonar.setOnClickListener {
            if (enviando) return@setOnClickListener
            val texto = { til: TextInputLayout -> til.editText?.text?.toString()?.trim().orEmpty() }
            campos.forEach { it.error = null }
            if (texto(tilTitulo).isEmpty()) tilTitulo.error = "Escribe el título"
            if (texto(tilAutor).isEmpty()) tilAutor.error = "Escribe el autor"
            if (texto(tilIsbn).isEmpty()) tilIsbn.error = "Escribe el ISBN"
            else if (!Validaciones.isbnValido(texto(tilIsbn))) tilIsbn.error = "ISBN no válido (revisa los dígitos)"
            campos.firstOrNull { it.error != null }?.let {
                it.editText?.requestFocus(); return@setOnClickListener
            }
            val datos = DatosDonacion(
                titulo = texto(tilTitulo),
                autor = texto(tilAutor),
                isbn = texto(tilIsbn),
                editorial = texto(tilEditorial),
                descripcion = texto(tilDescripcion)
            )
            MaterialAlertDialogBuilder(this)
                .setTitle("Confirmar donación")
                .setMessage(
                    "Se enviará la propuesta de donación de \"${datos.titulo}\" " +
                        descripcionFotos() + " para que la biblioteca la revise."
                )
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Enviar") { _, _ -> enviar(datos, btnDonar, campos) }
                .show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        selector.guardarEstado(outState)
        fotoEnEdicion?.let { outState.putString(CLAVE_EN_EDICION, it.clave) }
        // Las fotos ya comprimidas se guardan en caché para sobrevivir a la recreación de la pantalla
        fotos.forEach { (foto, imagen) -> archivoTemporal(foto).writeBytes(imagen.jpeg) }
        outState.putStringArrayList(CLAVE_FOTOS, ArrayList(fotos.keys.map { it.clave }))
    }

    /**
     * Abre el escáner de Google Play services y escribe el ISBN leído del código de barras.
     * El campo se sigue pudiendo llenar a mano si el escáner no está disponible.
     */
    private fun escanearIsbn(tilIsbn: TextInputLayout) {
        val opciones = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13)
            .build()
        GmsBarcodeScanning.getClient(this, opciones).startScan()
            .addOnSuccessListener { codigo ->
                val isbn = Validaciones.isbnDeCodigoBarras(codigo.rawValue.orEmpty())
                if (isbn == null) {
                    tilIsbn.error = "Ese código no es un ISBN. Escanea el código de barras del libro o escríbelo a mano."
                } else {
                    tilIsbn.error = null
                    tilIsbn.editText?.setText(isbn)
                    tilIsbn.editText?.setSelection(isbn.length)
                }
            }
            .addOnFailureListener {
                mostrarMensaje("No se pudo abrir el escáner. Escribe el ISBN a mano.", error = true)
            }
    }

    private fun restaurarFotos(estado: Bundle?) {
        val claves = estado?.getStringArrayList(CLAVE_FOTOS) ?: return
        FotoDonacion.entries.filter { it.clave in claves }.forEach { foto ->
            val archivo = archivoTemporal(foto)
            if (archivo.exists()) {
                val bytes = archivo.readBytes()
                val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap != null) fotos[foto] = ImagenPreparada(bitmap, bytes)
            }
        }
    }

    private fun archivoTemporal(foto: FotoDonacion) =
        File(File(cacheDir, "donacion").apply { mkdirs() }, foto.archivo)

    private fun elegirFoto(foto: FotoDonacion) {
        if (enviando) return
        fotoEnEdicion = foto
        selector.mostrarOpciones(
            titulo = "Foto: ${foto.etiqueta.lowercase()}",
            alEliminar = if (fotos.containsKey(foto)) ({ quitarFoto(foto) }) else null
        )
    }

    private fun procesarFoto(foto: FotoDonacion, uri: Uri) {
        val boton = ranuras.getValue(foto).findViewById<MaterialButton>(R.id.btnFoto)
        boton.mostrarCarga(true, "Leyendo…")
        lifecycleScope.launch {
            try {
                val imagen = withContext(Dispatchers.Default) {
                    UtilidadesImagen.preparar(this@PantallaDonacion, uri, LADO_MAXIMO_FOTO)
                }
                fotos[foto] = imagen
                boton.mostrarCarga(false)
                actualizarRanuras()
            } catch (e: Exception) {
                boton.mostrarCarga(false)
                mostrarMensaje(mensajeDeError(e), error = true)
            }
        }
    }

    private fun quitarFoto(foto: FotoDonacion) {
        fotos.remove(foto)
        archivoTemporal(foto).delete()
        actualizarRanuras()
    }

    private fun actualizarRanuras() {
        ranuras.forEach { (foto, vista) ->
            val imagen = fotos[foto]
            val iv = vista.findViewById<ShapeableImageView>(R.id.ivFoto)
            val estado = vista.findViewById<TextView>(R.id.tvEstadoFoto)
            val boton = vista.findViewById<MaterialButton>(R.id.btnFoto)
            vista.findViewById<ImageView>(R.id.ivCheckFoto).visibility =
                if (imagen != null) View.VISIBLE else View.GONE
            if (imagen != null) {
                iv.setImageBitmap(imagen.bitmap)
                iv.contentDescription = "Fotografía de ${foto.etiqueta.lowercase()} agregada"
                estado.text = "Agregada"
                estado.aplicarEtiqueta(R.color.libris_success_container, R.color.libris_success)
                boton.text = "Cambiar"
            } else {
                iv.setImageResource(R.drawable.ic_camera_inset)
                iv.contentDescription = "Sin fotografía de ${foto.etiqueta.lowercase()}"
                estado.text = "Opcional"
                estado.aplicarEtiqueta(R.color.libris_surface_variant, R.color.libris_text_secondary)
                boton.text = "Agregar"
            }
        }
        val contador = findViewById<TextView>(R.id.tvContadorFotos)
        contador.text = "${fotos.size} de ${FotoDonacion.entries.size}"
        if (fotos.isNotEmpty()) {
            contador.aplicarEtiqueta(R.color.libris_success_container, R.color.libris_success)
        } else {
            contador.aplicarEtiqueta(R.color.libris_primary_container, R.color.libris_on_primary_container)
        }
    }

    private fun descripcionFotos(): String = when (fotos.size) {
        0 -> "sin fotografías"
        1 -> "con 1 fotografía"
        else -> "con ${fotos.size} fotografías"
    }

    private fun enviar(
        datos: DatosDonacion,
        boton: MaterialButton,
        campos: List<TextInputLayout>,
        conFotos: Boolean = true
    ) {
        enviando = true
        val adjuntas = if (conFotos) fotos.mapValues { it.value.jpeg } else emptyMap()
        boton.mostrarCarga(true, if (adjuntas.isEmpty()) "Enviando…" else "Subiendo fotografías…")
        lifecycleScope.launch {
            try {
                servicioSolicitudes.solicitarDonacion(datos, adjuntas) { subidas, total ->
                    boton.text = if (subidas < total) "Subiendo fotografías ($subidas de $total)…" else "Enviando…"
                }
                campos.forEach { (it.editText as? EditText)?.text?.clear() }
                FotoDonacion.entries.forEach { archivoTemporal(it).delete() }
                fotos.clear()
                actualizarRanuras()
                MaterialAlertDialogBuilder(this@PantallaDonacion)
                    .setIcon(R.drawable.ic_check)
                    .setTitle("¡Gracias por tu donación!")
                    .setMessage("Tu solicitud quedó pendiente. Puedes seguir su estado en \"Solicitudes\".")
                    .setPositiveButton("Entendido", null)
                    .show()
            } catch (e: ErrorAlmacenamientoNoDisponible) {
                ofrecerEnvioSinFotos(datos, boton, campos)
            } catch (e: Exception) {
                mostrarMensaje(mensajeDeError(e), error = true)
            } finally {
                enviando = false
                boton.mostrarCarga(false)
            }
        }
    }


    /** Storage no está activado: la donación puede enviarse igual, solo con los datos del libro. */
    private fun ofrecerEnvioSinFotos(datos: DatosDonacion, boton: MaterialButton, campos: List<TextInputLayout>) {
        MaterialAlertDialogBuilder(this)
            .setTitle("No se pudieron subir las fotografías")
            .setMessage(
                "El almacenamiento de imágenes de la biblioteca no está disponible. " +
                    "Puedes enviar la donación solo con los datos del libro; las fotos no se enviarán."
            )
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Enviar sin fotos") { _, _ -> enviar(datos, boton, campos, conFotos = false) }
            .show()
    }
    private companion object {
        const val LADO_MAXIMO_FOTO = 1600
        const val CLAVE_EN_EDICION = "foto_en_edicion"
        const val CLAVE_FOTOS = "fotos_agregadas"
    }
}
