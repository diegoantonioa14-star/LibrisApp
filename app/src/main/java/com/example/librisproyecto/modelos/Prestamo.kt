package com.example.librisproyecto.modelos

import com.google.firebase.firestore.DocumentSnapshot
import java.util.Date

/**
 * Préstamo en curso de un alumno. No tiene colección propia: es una solicitud de préstamo
 * con estado "aprobada" (colección `solicitudes`), y su `id` es el de esa solicitud.
 */
data class Prestamo(
    val id: String,
    val usuarioId: String,
    val libroId: String,
    val datosLibro: Map<String, Any?>,
    val fechaPrestamo: Date?,
    val fechaLimite: Date?
) {
    val tituloLibro: String get() = datosLibro["titulo"]?.toString().orEmpty().ifBlank { "Sin título" }
    val autorLibro: String get() = datosLibro["autor"]?.toString().orEmpty()

    companion object {
        /** Devuelve el préstamo si el documento es una solicitud de préstamo aprobada; si no, null. */
        fun desde(doc: DocumentSnapshot): Prestamo? {
            if (doc.getString("tipo") != TipoSolicitud.PRESTAMO.valor) return null
            if (doc.getString("estado") != EstadoSolicitud.APROBADA.valor) return null
            @Suppress("UNCHECKED_CAST")
            val datos = (doc.get("datosLibro") as? Map<String, Any?>).orEmpty()
            return Prestamo(
                id = doc.id,
                usuarioId = doc.getString("usuarioId").orEmpty(),
                libroId = doc.getString("libroId").orEmpty(),
                datosLibro = datos,
                fechaPrestamo = doc.getTimestamp("fechaPrestamo")?.toDate(),
                fechaLimite = doc.getTimestamp("fechaLimite")?.toDate()
            )
        }
    }
}
