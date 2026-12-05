package com.example.librisproyecto.data

import com.google.firebase.firestore.DocumentSnapshot
import java.util.Date

/** Error con un mensaje listo para mostrarse al usuario. */
open class LibrisException(mensaje: String) : Exception(mensaje)

/** Se intentó subir una imagen pero Firebase Storage no está activado en el proyecto. */
class AlmacenamientoNoDisponibleException : LibrisException(
    "No se pudieron subir las fotografías porque el almacenamiento de imágenes no está activado."
)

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

/**
 * Libro del catálogo. La disponibilidad se lee únicamente del campo booleano `disponible`.
 * El campo de texto `estado` de la versión anterior ya no se usa; un libro sin `disponible`
 * se considera no disponible hasta que se ejecute la migración (ver MantenimientoDatos).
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

/** Las tres fotografías obligatorias de una donación y su nombre de archivo en Storage. */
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

data class Prestamo(
    val id: String,
    val usuarioId: String,
    val libroId: String,
    val solicitudId: String?,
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
                solicitudId = doc.getString("solicitudId"),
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
