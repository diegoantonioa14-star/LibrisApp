package com.example.librisproyecto.modelos

import com.google.firebase.firestore.DocumentSnapshot

/**
 * Libro del catálogo. La disponibilidad se lee únicamente del campo booleano `disponible`.
 * Si un libro no tiene `disponible`, se considera no disponible.
 */
data class Libro(
    val id: String,
    val titulo: String,
    val autor: String,
    val editorial: String,
    val isbn: String,
    val descripcion: String,
    val disponible: Boolean
) {
    /** Copia de los datos del libro que se guarda dentro de una solicitud. */
    fun datosParaSolicitud(): Map<String, Any> = buildMap {
        put("titulo", titulo)
        put("autor", autor)
        if (editorial.isNotBlank()) put("editorial", editorial)
        if (isbn.isNotBlank()) put("isbn", isbn)
    }

    companion object {
        fun desde(doc: DocumentSnapshot): Libro = Libro(
            id = doc.id,
            titulo = doc.getString("titulo").orEmpty().ifBlank { "Sin título" },
            autor = doc.getString("autor").orEmpty().ifBlank { "Autor desconocido" },
            editorial = doc.getString("editorial").orEmpty(),
            isbn = doc.getString("isbn").orEmpty(),
            descripcion = doc.getString("descripcion").orEmpty(),
            disponible = doc.get("disponible") as? Boolean ?: false
        )
    }
}
