package com.example.librisproyecto.modelos

import com.google.firebase.firestore.DocumentSnapshot

/** Datos del alumno: su perfil guardado en Firestore y los datos del formulario de registro. */

data class PerfilUsuario(
    val uid: String,
    val nombre: String,
    val apellido: String,
    val nombreCompleto: String,
    val matricula: String,
    val carrera: String,
    val universidad: String,
    val correo: String,
    val fotoUrl: String
) {
    val primerNombre: String
        get() = nombreCompleto.trim().split(" ").firstOrNull().orEmpty()

    companion object {
        fun desde(doc: DocumentSnapshot): PerfilUsuario {
            val nombre = doc.getString("nombre").orEmpty().trim()
            val apellido = doc.getString("apellido").orEmpty().trim()
            val completo = doc.getString("nombreCompleto")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "$nombre $apellido".trim()
            return PerfilUsuario(
                uid = doc.getString("uid") ?: doc.id,
                nombre = nombre,
                apellido = apellido,
                nombreCompleto = completo,
                matricula = doc.getString("matricula").orEmpty().trim(),
                carrera = doc.getString("carrera").orEmpty().trim(),
                universidad = doc.getString("universidad").orEmpty().trim(),
                correo = doc.getString("correo").orEmpty().trim(),
                fotoUrl = doc.getString("fotoUrl").orEmpty()
            )
        }
    }
}

data class DatosRegistro(
    val nombre: String,
    val apellido: String,
    val matricula: String,
    val carrera: String,
    val universidad: String,
    val correo: String,
    val contrasena: String
)
