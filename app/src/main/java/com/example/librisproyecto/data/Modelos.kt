package com.example.librisproyecto.data

import com.google.firebase.firestore.DocumentSnapshot
import java.util.Date

/** Error con un mensaje listo para mostrarse al usuario. */
class LibrisException(mensaje: String) : Exception(mensaje)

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
            // Compatibilidad con documentos antiguos que solo tenían el campo "estado"
            disponible = doc.getBoolean("disponible")
                ?: !doc.getString("estado").equals("Prestado", ignoreCase = true)
        )
    }
}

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
    COMPLETADA("completada", "Completada");

    val resuelta: Boolean get() = this != PENDIENTE

    companion object {
        fun desde(valor: String?): EstadoSolicitud =
            entries.firstOrNull { it.valor == valor } ?: PENDIENTE
    }
}

data class Solicitud(
    val id: String,
    val usuarioId: String,
    val tipo: TipoSolicitud,
    val estado: EstadoSolicitud,
    val libroId: String?,
    val prestamoId: String?,
    val datosLibro: Map<String, Any?>,
    val comentarioAdministrador: String,
    val fechaCreacion: Date?,
    val fechaActualizacion: Date?
) {
    val tituloLibro: String get() = datosLibro["titulo"]?.toString().orEmpty().ifBlank { "Sin título" }
    val autorLibro: String get() = datosLibro["autor"]?.toString().orEmpty()
    val isbnLibro: String get() = datosLibro["isbn"]?.toString().orEmpty()

    companion object {
        fun desde(doc: DocumentSnapshot): Solicitud? {
            val tipo = TipoSolicitud.desde(doc.getString("tipo")) ?: return null
            @Suppress("UNCHECKED_CAST")
            val datos = (doc.get("datosLibro") as? Map<String, Any?>).orEmpty()
            return Solicitud(
                id = doc.id,
                usuarioId = doc.getString("usuarioId").orEmpty(),
                tipo = tipo,
                estado = EstadoSolicitud.desde(doc.getString("estado")),
                libroId = doc.getString("libroId"),
                prestamoId = doc.getString("prestamoId"),
                datosLibro = datos,
                comentarioAdministrador = doc.getString("comentarioAdministrador").orEmpty(),
                fechaCreacion = doc.getTimestamp("fechaCreacion")?.toDate(),
                fechaActualizacion = doc.getTimestamp("fechaActualizacion")?.toDate()
            )
        }
    }
}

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
        fun desde(doc: DocumentSnapshot): Prestamo {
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

data class DatosDonacion(
    val titulo: String,
    val autor: String,
    val isbn: String,
    val editorial: String,
    val descripcion: String
)

data class DatosRegistro(
    val nombre: String,
    val apellido: String,
    val matricula: String,
    val carrera: String,
    val universidad: String,
    val correo: String,
    val contrasena: String
)
