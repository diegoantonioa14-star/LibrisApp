package com.example.librisproyecto

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore

class activity_catalogolibros : AppCompatActivity() {

    private val db by lazy { Firebase.firestore }
    private val auth by lazy { Firebase.auth }

    private data class LibroItem(
        val titulo: String,
        val autor: String,
        val editorial: String,
        var disponible: Boolean,
        val tvTitulo: TextView?,
        val tvInfo: TextView?,
        val btnEstado: Button?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_catalogolibros)

        val btnSalir = findViewById<ImageView?>(R.id.btnSalirCatalogo)
        btnSalir?.setOnClickListener {
            finish()
        }

        val libro1 = LibroItem(
            titulo = "Harry Potter",
            autor = "J. K. Rowling",
            editorial = "Nostrafort",
            disponible = true,
            tvTitulo = findViewById(R.id.tvTituloLibro1),
            tvInfo = null,
            btnEstado = findViewById(R.id.btnEstadoLibro1)
        )

        val libro2 = LibroItem(
            titulo = "Harry Potter",
            autor = "J. K. Rowling",
            editorial = "Nostrafort",
            disponible = true,
            tvTitulo = findViewById(R.id.tvTituloLibro2),
            tvInfo = findViewById(R.id.tvInfoLibro2),
            btnEstado = findViewById(R.id.btnEstadoLibro2)
        )

        sincronizarConFirestore(libro1)
        sincronizarConFirestore(libro2)

        configurarInteraccion(findViewById(R.id.itemLibro1), libro1)
        configurarInteraccion(findViewById(R.id.itemLibro2), libro2)
    }

    private fun sincronizarConFirestore(libro: LibroItem) {
        db.collection("libros")
            .whereEqualTo("titulo", libro.titulo)
            .limit(1)
            .get()
            .addOnSuccessListener { snapshot ->
                val doc = snapshot.documents.firstOrNull()
                if (doc != null) {
                    val autorDoc = doc.getString("autor")
                    val editorialDoc = doc.getString("editorial")
                    val disponibleDoc = doc.getBoolean("disponible")
                        ?: (doc.getString("estado")?.equals("Prestado", ignoreCase = true) != true)

                    libro.disponible = disponibleDoc
                    refrescarTarjeta(libro, autorDoc, editorialDoc)
                } else {
                    refrescarTarjeta(libro, null, null)
                }
            }
            .addOnFailureListener {
                refrescarTarjeta(libro, null, null)
            }
    }

    private fun refrescarTarjeta(libro: LibroItem, autorDoc: String?, editorialDoc: String?) {
        val estadoTexto = if (libro.disponible) "Disponible" else "Prestado"
        libro.btnEstado?.text = estadoTexto

        val autorFinal = if (!autorDoc.isNullOrBlank()) autorDoc else libro.autor
        val editorialFinal = if (!editorialDoc.isNullOrBlank()) editorialDoc else libro.editorial

        libro.tvInfo?.text = "Autor:\n$autorFinal\nEditorial: $editorialFinal"
    }

    private fun configurarInteraccion(tarjeta: LinearLayout?, libro: LibroItem) {
        val abrirOpciones = {
            val opciones = arrayOf("Pedir prestado", "Ver información")
            AlertDialog.Builder(this)
                .setTitle(libro.titulo)
                .setItems(opciones) { _, which ->
                    when (which) {
                        0 -> solicitarPrestamo(libro)
                        1 -> mostrarInformacionLibro(libro)
                    }
                }
                .show()
        }

        tarjeta?.setOnClickListener { abrirOpciones() }
        libro.btnEstado?.setOnClickListener { abrirOpciones() }
    }

    private fun mostrarInformacionLibro(libro: LibroItem) {
        val disponibilidad = if (libro.disponible) "Disponible" else "Prestado"
        val mensaje = """
            Título: ${libro.titulo}
            Autor: ${libro.autor}
            Editorial: ${libro.editorial}
            Estado: $disponibilidad
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("Información del libro")
            .setMessage(mensaje)
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun solicitarPrestamo(libro: LibroItem) {
        if (!libro.disponible) {
            Toast.makeText(this, "Este libro ya está prestado", Toast.LENGTH_SHORT).show()
            return
        }

        val prefs = getSharedPreferences("LibrisSession", Context.MODE_PRIVATE)
        val uid = prefs.getString("uid", null) ?: auth.currentUser?.uid
        val nombreCompleto = prefs.getString("nombreCompleto", "") ?: ""
        val matricula = prefs.getString("matricula", "") ?: ""
        val carrera = prefs.getString("carrera", "") ?: ""
        val universidad = prefs.getString("universidad", "") ?: ""
        val correo = prefs.getString("correo", "") ?: ""

        if (uid.isNullOrBlank() && matricula.isBlank() && correo.isBlank()) {
            Toast.makeText(this, "Inicia sesión primero para pedir un libro prestado", Toast.LENGTH_LONG).show()
            return
        }

        val movimiento = hashMapOf(
            "tipo" to "Préstamo",
            "estado" to "Activo",
            "tituloLibro" to libro.titulo,
            "autor" to libro.autor,
            "editorial" to libro.editorial,
            "uid" to (uid ?: ""),
            "nombreCompleto" to nombreCompleto,
            "matricula" to matricula,
            "carrera" to carrera,
            "universidad" to universidad,
            "correo" to correo,
            "fechaRegistro" to FieldValue.serverTimestamp()
        )

        db.collection("movimientos")
            .add(movimiento)
            .addOnSuccessListener {
                libro.disponible = false
                refrescarTarjeta(libro, null, null)

                db.collection("libros")
                    .whereEqualTo("titulo", libro.titulo)
                    .limit(1)
                    .get()
                    .addOnSuccessListener { snapshot ->
                        val doc = snapshot.documents.firstOrNull()
                        if (doc != null) {
                            doc.reference.update(
                                mapOf(
                                    "estado" to "Prestado",
                                    "disponible" to false,
                                    "actualizadoEn" to FieldValue.serverTimestamp()
                                )
                            )
                        } else {
                            db.collection("libros").add(
                                hashMapOf(
                                    "titulo" to libro.titulo,
                                    "autor" to libro.autor,
                                    "editorial" to libro.editorial,
                                    "estado" to "Prestado",
                                    "disponible" to false,
                                    "creadoEn" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                    }

                Toast.makeText(this, "Préstamo registrado: ${libro.titulo}", Toast.LENGTH_LONG).show()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Error al pedir prestado: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }
}