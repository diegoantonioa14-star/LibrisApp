package com.example.librisproyecto

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.EditText
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.data.DatosDonacion
import com.example.librisproyecto.data.SolicitudesRepository
import com.example.librisproyecto.data.Validaciones
import com.example.librisproyecto.data.mensajeDeError
import com.example.librisproyecto.ui.mostrarCarga
import com.example.librisproyecto.ui.mostrarMensaje
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

/** Formulario de solicitud de donación: no agrega el libro al catálogo, solo crea una solicitud pendiente. */
class transacciones : AppCompatActivity() {

    private val repo by lazy { SolicitudesRepository(this) }

    private lateinit var ivFotoLibro: ShapeableImageView
    private var fotoBitmap: Bitmap? = null

    private val tomarFotoLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
            if (resultado.resultCode == RESULT_OK) {
                @Suppress("DEPRECATION")
                val foto = resultado.data?.extras?.get("data") as? Bitmap
                if (foto != null) {
                    fotoBitmap = foto
                    ivFotoLibro.setImageBitmap(foto)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_transacciones)

        ivFotoLibro = findViewById(R.id.ivFotoLibro)
        val tilTitulo = findViewById<TextInputLayout>(R.id.tilDonarNombre)
        val tilAutor = findViewById<TextInputLayout>(R.id.tilDonarAutor)
        val tilIsbn = findViewById<TextInputLayout>(R.id.tilDonarIsbn)
        val tilEditorial = findViewById<TextInputLayout>(R.id.tilDonarEditorial)
        val tilDescripcion = findViewById<TextInputLayout>(R.id.tilDonarDescripcion)
        val campos = listOf(tilTitulo, tilAutor, tilIsbn, tilEditorial, tilDescripcion)
        val btnDonar = findViewById<MaterialButton>(R.id.btnConfirmarDonacion)

        campos.forEach { til -> til.editText?.setOnFocusChangeListener { _, _ -> til.error = null } }
        findViewById<View>(R.id.btnSalirTransacciones).setOnClickListener { finish() }
        findViewById<View>(R.id.btnTomarFoto).setOnClickListener {
            try {
                tomarFotoLauncher.launch(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
            } catch (e: ActivityNotFoundException) {
                mostrarMensaje("No se encontró una aplicación de cámara en el dispositivo.", error = true)
            }
        }

        btnDonar.setOnClickListener {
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
                .setMessage("Se enviará la propuesta de donación de \"${datos.titulo}\" para que la biblioteca la revise.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Enviar") { _, _ -> enviar(datos, btnDonar, campos) }
                .show()
        }
    }

    private fun enviar(datos: DatosDonacion, boton: MaterialButton, campos: List<TextInputLayout>) {
        boton.mostrarCarga(true, if (fotoBitmap != null) "Subiendo foto…" else "Enviando…")
        lifecycleScope.launch {
            try {
                repo.solicitarDonacion(datos, fotoBitmap)
                campos.forEach { (it.editText as? EditText)?.text?.clear() }
                fotoBitmap = null
                ivFotoLibro.setImageResource(R.drawable.ic_camera_inset)
                MaterialAlertDialogBuilder(this@transacciones)
                    .setIcon(R.drawable.ic_check)
                    .setTitle("¡Gracias por tu donación!")
                    .setMessage("Tu solicitud quedó pendiente. Puedes seguir su estado en \"Mis solicitudes\".")
                    .setPositiveButton("Entendido", null)
                    .show()
            } catch (e: Exception) {
                mostrarMensaje(mensajeDeError(e), error = true)
            } finally {
                boton.mostrarCarga(false)
            }
        }
    }
}
