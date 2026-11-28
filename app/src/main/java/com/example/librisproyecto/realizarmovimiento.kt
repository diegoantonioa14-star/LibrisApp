package com.example.librisproyecto

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore

class activity_realizarmovimiento : AppCompatActivity() {

    private val db by lazy { Firebase.firestore }
    private val auth by lazy { Firebase.auth }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_realizarmovimiento)

        val btnSalir = findViewById<ImageView?>(R.id.btnSalirMovimiento)
        val etNombre = findViewById<EditText>(R.id.etNombreLibro)
        val etAutor = findViewById<EditText>(R.id.etAutorLibro)
        val etEditorial = findViewById<EditText>(R.id.etEditorialLibro)
        val btnPrestar = findViewById<Button>(R.id.btnPedirPrestado)
        val btnDevolver = findViewById<Button>(R.id.btnDevolverLibro)

        btnSalir?.setOnClickListener {
            finish()
        }

        btnPrestar.setOnClickListener {
            procesarMovimiento("Préstamo", etNombre, etAutor, etEditorial, btnPrestar, btnDevolver)
        }

        btnDevolver.setOnClickListener {
            procesarMovimiento("Devolución", etNombre, etAutor, etEditorial, btnPrestar, btnDevolver)
        }
    }

    private fun procesarMovimiento(
        tipo: String,
        etNombre: EditText,
        etAutor: EditText,
        etEditorial: EditText,
        btnPrestar: Button,
        btnDevolver: Button
    ) {
        val nombre = etNombre.text.toString().trim()
        val autor = etAutor.text.toString().trim()
        val editorial = etEditorial.text.toString().trim()

        if (nombre.isEmpty() || autor.isEmpty() || editorial.isEmpty()) {
            Toast.makeText(this, "Por favor completa todos los datos del libro", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(this, "No se encontró una sesión activa. Inicia sesión de nuevo.", Toast.LENGTH_LONG).show()
            return
        }

        btnPrestar.isEnabled = false
        btnDevolver.isEnabled = false

        val movimientoData = hashMapOf(
            "tipo" to tipo, // "Préstamo" o "Devolución"
            "estado" to if (tipo == "Préstamo") "Activo" else "Devuelto",
            "tituloLibro" to nombre,
            "autor" to autor,
            "editorial" to editorial,
            "uid" to (uid ?: ""),
            "nombreCompleto" to nombreCompleto,
            "matricula" to matricula,
            "carrera" to carrera,
            "universidad" to universidad,
            "correo" to correo,
            "fechaRegistro" to FieldValue.serverTimestamp()
        )

        db.collection("movimientos")
            .add(movimientoData)
            .addOnSuccessListener { docRef ->
                actualizarDisponibilidadLibro(
                    titulo = nombre,
                    autor = autor,
                    editorial = editorial,
                    esPrestamo = tipo == "Préstamo"
                )

                btnPrestar.isEnabled = true
                btnDevolver.isEnabled = true

                Toast.makeText(
                    this,
                    "$tipo registrado (${docRef.id.take(6)}): $nombre",
                    Toast.LENGTH_LONG
                ).show()

                etNombre.text.clear()
                etAutor.text.clear()
                etEditorial.text.clear()
            }
            .addOnFailureListener { e ->
                btnPrestar.isEnabled = true
                btnDevolver.isEnabled = true
                Toast.makeText(
                    this,
                    "Error al guardar movimiento: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun actualizarDisponibilidadLibro(
        titulo: String,
        autor: String,
        editorial: String,
        esPrestamo: Boolean
    ) {
        val nuevoEstado = if (esPrestamo) "Prestado" else "Disponible"
        val disponible = !esPrestamo

        db.collection("libros")
            .whereEqualTo("titulo", titulo)
            .limit(1)
            .get()
            .addOnSuccessListener { snapshot ->
                val docLibro = snapshot.documents.firstOrNull()
                if (docLibro != null) {
                    docLibro.reference.update(
                        mapOf(
                            "estado" to nuevoEstado,
                            "disponible" to disponible,
                            "actualizadoEn" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    // Si el libro aún no existía en 'libros', lo crea para reflejar su estado
                    val libroNuevo = hashMapOf(
                        "titulo" to titulo,
                        "autor" to autor,
                        "editorial" to editorial,
                        "estado" to nuevoEstado,
                        "disponible" to disponible,
                        "creadoEn" to FieldValue.serverTimestamp()
                    )
                    db.collection("libros").add(libroNuevo)
                }
            }
    }
}