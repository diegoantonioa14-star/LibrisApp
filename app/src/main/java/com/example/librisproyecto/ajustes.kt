package com.example.librisproyecto

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.firestore
import java.io.File
import java.io.FileOutputStream

class ajustes : AppCompatActivity() {

    private val auth by lazy { Firebase.auth }
    private val db by lazy { Firebase.firestore }

    private lateinit var ivFotoPerfil: ImageView
    private lateinit var tvNombreEstudiante: TextView
    private lateinit var tvMatriculaEstudiante: TextView
    private lateinit var tvCarreraEstudiante: TextView

    // Selector de imagen desde la galería
    private val seleccionarFotoLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                guardarYMostrarFoto(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ajustes)

        val btnSalir = findViewById<ImageView?>(R.id.btnSalirAjustes)
        val btnHistorial = findViewById<Button>(R.id.btnVerHistorial)
        val btnCerrarSesion = findViewById<Button>(R.id.btnCerrarSesion)

        ivFotoPerfil = findViewById(R.id.ivFotoPerfil)
        tvNombreEstudiante = findViewById(R.id.tvNombrePerfil)
        tvMatriculaEstudiante = findViewById(R.id.tvMatriculaPerfil)
        tvCarreraEstudiante = findViewById(R.id.tvCarreraPerfil)

        cargarDatosAlumno()
        cargarFotoGuardada()

        // Al tocar el recuadro de foto, abre la galería para elegir imagen personalizada
        ivFotoPerfil.setOnClickListener {
            seleccionarFotoLauncher.launch("image/*")
        }

        btnSalir?.setOnClickListener {
            finish()
        }

        btnHistorial.setOnClickListener {
            val intent = Intent(this, historial::class.java)
            startActivity(intent)
        }

        btnCerrarSesion.setOnClickListener {
            val prefs = getSharedPreferences("LibrisSession", Context.MODE_PRIVATE)
            prefs.edit().clear().apply()
            auth.signOut()

            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }
    }

    private fun obtenerIdentificadorCuenta(): String {
        val prefs = getSharedPreferences("LibrisSession", Context.MODE_PRIVATE)
        val uid = prefs.getString("uid", null)?.trim().orEmpty()
        val matricula = prefs.getString("matricula", null)?.trim().orEmpty()
        return when {
            uid.isNotEmpty() -> uid
            matricula.isNotEmpty() -> matricula
            !auth.currentUser?.uid.isNullOrBlank() -> auth.currentUser!!.uid
            else -> "invitado"
        }
    }

    private fun cargarDatosAlumno() {
        val prefs = getSharedPreferences("LibrisSession", Context.MODE_PRIVATE)
        val uidSesion = prefs.getString("uid", null)?.trim().orEmpty().ifEmpty {
            auth.currentUser?.uid.orEmpty()
        }
        val nombreSesion = prefs.getString("nombreCompleto", "")?.trim().orEmpty()
        val matriculaSesion = prefs.getString("matricula", "")?.trim().orEmpty()
        val carreraSesion = prefs.getString("carrera", "")?.trim().orEmpty()
        val correoSesion = prefs.getString("correo", "")?.trim().orEmpty()

        if (uidSesion.isEmpty() && matriculaSesion.isEmpty() && correoSesion.isEmpty()) {
            tvNombreEstudiante.text = "Invitado"
            tvMatriculaEstudiante.text = "Sin sesión"
            tvCarreraEstudiante.text = "Sin carrera"
            return
        }

        // Muestra de inmediato lo que ya tenemos guardado en la sesión local
        if (nombreSesion.isNotEmpty()) tvNombreEstudiante.text = nombreSesion
        if (matriculaSesion.isNotEmpty()) tvMatriculaEstudiante.text = matriculaSesion
        if (carreraSesion.isNotEmpty()) tvCarreraEstudiante.text = carreraSesion

        // Sincroniza desde Cloud Firestore para asegurar datos actualizados de esa cuenta
        if (uidSesion.isNotEmpty()) {
            db.collection("usuarios")
                .document(uidSesion)
                .get()
                .addOnSuccessListener { doc ->
                    if (doc != null && doc.exists()) {
                        aplicarYGuardarDatosDocumento(doc, uidSesion)
                    } else if (matriculaSesion.isNotEmpty()) {
                        buscarPorMatricula(matriculaSesion)
                    }
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Error al cargar perfil: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        } else if (matriculaSesion.isNotEmpty()) {
            buscarPorMatricula(matriculaSesion)
        }
    }

    private fun buscarPorMatricula(matricula: String) {
        db.collection("usuarios")
            .whereEqualTo("matricula", matricula)
            .limit(1)
            .get()
            .addOnSuccessListener { snapshot ->
                val doc = snapshot.documents.firstOrNull()
                if (doc != null) {
                    aplicarYGuardarDatosDocumento(doc, doc.getString("uid") ?: doc.id)
                }
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Error al cargar perfil: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun aplicarYGuardarDatosDocumento(doc: DocumentSnapshot, uidFinal: String) {
        val nombreCompleto = doc.getString("nombreCompleto")?.trim()
            ?: "${doc.getString("nombre") ?: ""} ${doc.getString("apellido") ?: ""}".trim()
        val matricula = doc.getString("matricula")?.trim().orEmpty()
        val carrera = doc.getString("carrera")?.trim().orEmpty()
        val universidad = doc.getString("universidad")?.trim().orEmpty()
        val correo = doc.getString("correo")?.trim().orEmpty()

        tvNombreEstudiante.text = nombreCompleto.ifEmpty { "Alumno" }
        tvMatriculaEstudiante.text = matricula.ifEmpty { "Sin matrícula" }
        tvCarreraEstudiante.text = carrera.ifEmpty { "Sin carrera" }

        val prefs = getSharedPreferences("LibrisSession", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("uid", uidFinal)
            .putString("nombreCompleto", nombreCompleto)
            .putString("matricula", matricula)
            .putString("carrera", carrera)
            .putString("universidad", universidad)
            .putString("correo", correo)
            .apply()
    }

    private fun obtenerArchivoFoto(): File {
        val idCuenta = obtenerIdentificadorCuenta()
        return File(filesDir, "perfil_$idCuenta.jpg")
    }

    private fun cargarFotoGuardada() {
        val archivo = obtenerArchivoFoto()
        if (archivo.exists()) {
            val bitmap = BitmapFactory.decodeFile(archivo.absolutePath)
            if (bitmap != null) {
                runOnUiThread {
                    ivFotoPerfil.setPadding(0, 0, 0, 0)
                    ivFotoPerfil.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun guardarYMostrarFoto(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                val bitmap = BitmapFactory.decodeStream(inputStream)
                if (bitmap != null) {
                    FileOutputStream(obtenerArchivoFoto()).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    runOnUiThread {
                        ivFotoPerfil.setPadding(0, 0, 0, 0)
                        ivFotoPerfil.setImageBitmap(bitmap)
                        Toast.makeText(this, "Foto de perfil actualizada", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } catch (e: Exception) {
            runOnUiThread {
                Toast.makeText(this, "No se pudo cargar la imagen: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}