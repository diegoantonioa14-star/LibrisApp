package com.example.librisproyecto

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore

class registrodenuevacuenta : AppCompatActivity() {

    private val auth by lazy { Firebase.auth }
    private val db by lazy { Firebase.firestore }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_registrodenuevacuenta)

        val etNombre = findViewById<EditText>(R.id.etNombreReg)
        val etApellido = findViewById<EditText>(R.id.etApellidoReg)
        val etMatricula = findViewById<EditText>(R.id.etMatriculaReg)
        val etCarrera = findViewById<EditText>(R.id.etCarreraReg)
        val etUniversidad = findViewById<EditText>(R.id.etUniversidadReg)
        val etCorreo = findViewById<EditText>(R.id.etCorreoReg)
        val etContrasena = findViewById<EditText>(R.id.etContrasenaReg)
        val btnRegistrarse = findViewById<Button>(R.id.btnRegistrarse)

        btnRegistrarse?.setOnClickListener {
            val nombre = etNombre?.text?.toString()?.trim() ?: ""
            val apellido = etApellido?.text?.toString()?.trim() ?: ""
            val matricula = etMatricula?.text?.toString()?.trim() ?: ""
            val carrera = etCarrera?.text?.toString()?.trim() ?: ""
            val universidad = etUniversidad?.text?.toString()?.trim() ?: ""
            val correo = etCorreo?.text?.toString()?.trim() ?: ""
            val pass = etContrasena?.text?.toString() ?: ""

            if (
                nombre.isEmpty() ||
                apellido.isEmpty() ||
                matricula.isEmpty() ||
                carrera.isEmpty() ||
                universidad.isEmpty() ||
                correo.isEmpty() ||
                pass.isEmpty()
            ) {
                Toast.makeText(this, "Por favor completa todos los campos", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (pass.length < 6) {
                Toast.makeText(this, "La contraseña debe tener al menos 6 caracteres", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnRegistrarse.isEnabled = false

            auth.createUserWithEmailAndPassword(correo, pass)
                .addOnSuccessListener { authResult ->
                    val uid = authResult.user?.uid
                    if (uid == null) {
                        btnRegistrarse.isEnabled = true
                        Toast.makeText(this, "No se pudo obtener el identificador del usuario", Toast.LENGTH_LONG).show()
                        return@addOnSuccessListener
                    }

                    val usuarioData = hashMapOf(
                        "uid" to uid,
                        "nombre" to nombre,
                        "apellido" to apellido,
                        "nombreCompleto" to "$nombre $apellido",
                        "matricula" to matricula,
                        "carrera" to carrera,
                        "universidad" to universidad,
                        "correo" to correo,
                        "fechaRegistro" to FieldValue.serverTimestamp()
                    )

                    db.collection("usuarios")
                        .document(uid)
                        .set(usuarioData)
                        .addOnSuccessListener {
                            btnRegistrarse.isEnabled = true
                            Toast.makeText(this, "Registro exitoso", Toast.LENGTH_SHORT).show()
                            finish()
                        }
                        .addOnFailureListener { e ->
                            btnRegistrarse.isEnabled = true
                            Toast.makeText(this, "Cuenta creada, pero falló guardar perfil: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                }
                .addOnFailureListener { e ->
                    btnRegistrarse.isEnabled = true
                    Toast.makeText(this, "Error al registrarse: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }
    }
}