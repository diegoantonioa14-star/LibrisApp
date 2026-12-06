package com.example.librisproyecto.modelos

/** Datos que el alumno llena para proponer una donación y sus fotografías opcionales. */

/** Las tres fotografías opcionales de una donación y su nombre de archivo en Storage. */
enum class FotoDonacion(val clave: String, val etiqueta: String, val descripcion: String) {
    PORTADA("portada", "Portada", "Frente del libro"),
    CONTRAPORTADA("contraportada", "Contraportada", "Parte trasera"),
    ISBN("isbn", "ISBN", "Código ISBN legible");

    val archivo: String get() = "$clave.jpg"

    companion object {
        /** Ruta en Storage: donaciones/{usuarioId}/{solicitudId}/{archivo}. */
        fun ruta(usuarioId: String, solicitudId: String, foto: FotoDonacion) =
            "donaciones/$usuarioId/$solicitudId/${foto.archivo}"
    }
}

data class DatosDonacion(
    val titulo: String,
    val autor: String,
    val isbn: String,
    val editorial: String,
    val descripcion: String
)
