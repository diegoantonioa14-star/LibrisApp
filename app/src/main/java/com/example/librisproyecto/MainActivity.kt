package com.example.librisproyecto

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.firestore

class MainActivity : AppCompatActivity() {

    private val db by lazy { Firebase.firestore }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val etNombre = findViewById<EditText?>(R.id.etNombre)
        val etMatriculaLogin = findViewById<EditText?>(R.id.etMatriculaLogin)
        val btnIngresar = findViewById<Button?>(R.id.btnIngresar)
        val tvIrRegistro = findViewById<TextView?>(R.id.tvIrRegistro)

        btnIngresar?.setOnClickListener {
            val nombreIngresado = etNombre?.text?.toString()?.trim() ?: ""
            val identificador = etMatriculaLogin?.text?.toString()?.trim() ?: ""

            if (nombreIngresado.isEmpty() || identificador.isEmpty()) {
                Toast.makeText(
                    this,
                    "Ingresa tu nombre completo y tu matrícula o correo",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            btnIngresar.isEnabled = false

            val consulta = if (Patterns.EMAIL_ADDRESS.matcher(identificador).matches()) {
                db.collection("usuarios")
                    .whereEqualTo("correo", identificador)
                    .limit(1)
            } else {
                db.collection("usuarios")
                    .whereEqualTo("matricula", identificador)
                    .limit(1)
            }

            consulta.get()
                .addOnSuccessListener { snapshot ->
                    btnIngresar.isEnabled = true
                    val doc = snapshot.documents.firstOrNull()

                    if (doc == null) {
                        Toast.makeText(
                            this,
                            "No se encontró ninguna cuenta con esa matrícula o correo",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@addOnSuccessListener
                    }

                    if (!coincideNombreCompleto(doc, nombreIngresado)) {
                        Toast.makeText(
                            this,
                            "El nombre completo no coincide con la cuenta",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@addOnSuccessListener
                    }

                    guardarSesionLocal(doc)

                    val intent = Intent(this, menu::class.java)
                    startActivity(intent)
                }
                .addOnFailureListener { e ->
                    btnIngresar.isEnabled = true
                    Toast.makeText(
                        this,
                        "Error al verificar datos: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
        }

        tvIrRegistro?.setOnClickListener {
            val intent = Intent(this, registrodenuevacuenta::class.java)
            startActivity(intent)
        }
    }

    private fun coincideNombreCompleto(doc: DocumentSnapshot, nombreIngresado: String): Boolean {
        val nombreCompleto = doc.getString("nombreCompleto")
            ?: "${doc.getString("nombre") ?: ""} ${doc.getString("apellido") ?: ""}".trim()

        val ingresadoLimpio = nombreIngresado.replace("\\s+".toRegex(), " ").lowercase()
        val guardadoLimpio = nombreCompleto.replace("\\s+".toRegex(), " ").lowercase()

        return guardadoLimpio.isNotEmpty() && guardadoLimpio == ingresadoLimpio
    }

    private fun guardarSesionLocal(doc: DocumentSnapshot) {
        val prefs = getSharedPreferences("LibrisSession", Context.MODE_PRIVATE)
        val nombreCompleto = doc.getString("nombreCompleto")
            ?: "${doc.getString("nombre") ?: ""} ${doc.getString("apellido") ?: ""}".trim()

        prefs.edit()
            .putString("uid", doc.getString("uid") ?: doc.id)
            .putString("nombreCompleto", nombreCompleto)
            .putString("matricula", doc.getString("matricula") ?: "")
            .putString("carrera", doc.getString("carrera") ?: "")
            .putString("universidad", doc.getString("universidad") ?: "")
            .putString("correo", doc.getString("correo") ?: "")
            .apply()
    }
}