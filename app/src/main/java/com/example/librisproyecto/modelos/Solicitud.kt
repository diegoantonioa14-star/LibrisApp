package com.example.librisproyecto.modelos

import com.google.firebase.firestore.DocumentSnapshot
import java.util.Date

/** Solicitudes de préstamo, devolución o donación (colección `solicitudes`), con su tipo y estado. */

enum class TipoSolicitud(val valor: String, val etiqueta: String) {
    PRESTAMO("prestamo", "Préstamo"),
    DEVOLUCION("devolucion", "Devolución"),
    DONACION("donacion", "Donación");

    companion object {
        fun desde(valor: String?): TipoSolicitud? = entries.firstOrNull { it.valor == valor }
    }
}

enum class EstadoSolicitud(val valor: String, val etiqueta: String) {
    PENDIENTE("pendiente", "Pendiente"),
    APROBADA("aprobada", "Aprobada"),
    RECHAZADA("rechazada", "Rechazada"),
    CANCELADA("cancelada", "Cancelada"),
    COMPLETADA("completada", "Completada");

    /** Ya la atendió un administrador o la canceló el usuario. */
    val resuelta: Boolean get() = this != PENDIENTE

    /** El usuario solo puede cancelar mientras nadie la ha revisado. */
    val cancelable: Boolean get() = this == PENDIENTE

    companion object {
        fun desde(valor: String?): EstadoSolicitud =
            entries.firstOrNull { it.valor == valor } ?: PENDIENTE
    }
}

data class Solicitud(
    val id: String,
    val usuarioId: String,
    val nombreUsuario: String,
    val matricula: String,
    val tipo: TipoSolicitud,
    val estado: EstadoSolicitud,
    val libroId: String?,
    val prestamoId: String?,
    val datosLibro: Map<String, Any?>,
    /** Rutas de Storage de las fotos de una donación, por clave de [FotoDonacion]. */
    val fotos: Map<String, String>,
    val comentarioAdministrador: String,
    val fechaCreacion: Date?,
    val fechaActualizacion: Date?,
    val fechaCancelacion: Date?,
    val fechaResolucion: Date?
) {
    val tituloLibro: String get() = datosLibro["titulo"]?.toString().orEmpty().ifBlank { "Sin título" }
    val autorLibro: String get() = datosLibro["autor"]?.toString().orEmpty()
    val isbnLibro: String get() = datosLibro["isbn"]?.toString().orEmpty()
    val editorialLibro: String get() = datosLibro["editorial"]?.toString().orEmpty()
    val descripcionLibro: String get() = datosLibro["descripcion"]?.toString().orEmpty()

    /** Clave en usuarios/{uid}.solicitudesActivas que impide duplicar esta solicitud. */
    val claveActiva: String? get() = claveActiva(tipo, libroId)

    companion object {
        fun claveActiva(tipo: TipoSolicitud, libroId: String?): String? =
            if (tipo == TipoSolicitud.DONACION || libroId.isNullOrBlank()) null else "${tipo.valor}_$libroId"

        fun desde(doc: DocumentSnapshot): Solicitud? {
            val tipo = TipoSolicitud.desde(doc.getString("tipo")) ?: return null
            @Suppress("UNCHECKED_CAST")
            val datos = (doc.get("datosLibro") as? Map<String, Any?>).orEmpty()
            @Suppress("UNCHECKED_CAST")
            val fotos = (doc.get("fotos") as? Map<String, Any?>).orEmpty()
                .mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
            return Solicitud(
                id = doc.id,
                usuarioId = doc.getString("usuarioId").orEmpty(),
                nombreUsuario = doc.getString("nombreUsuario").orEmpty(),
                matricula = doc.getString("matricula").orEmpty(),
                tipo = tipo,
                estado = EstadoSolicitud.desde(doc.getString("estado")),
                libroId = doc.getString("libroId"),
                prestamoId = doc.getString("prestamoId"),
                datosLibro = datos,
                fotos = fotos,
                comentarioAdministrador = doc.getString("comentarioAdministrador").orEmpty(),
                fechaCreacion = doc.getTimestamp("fechaCreacion")?.toDate(),
                fechaActualizacion = doc.getTimestamp("fechaActualizacion")?.toDate(),
                fechaCancelacion = doc.getTimestamp("fechaCancelacion")?.toDate(),
                fechaResolucion = doc.getTimestamp("fechaResolucion")?.toDate()
            )
        }
    }
}
