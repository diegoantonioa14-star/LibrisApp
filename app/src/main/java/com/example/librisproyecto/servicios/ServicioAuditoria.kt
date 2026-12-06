package com.example.librisproyecto.servicios

import com.example.librisproyecto.modelos.EstadoSolicitud
import com.example.librisproyecto.modelos.Prestamo
import com.example.librisproyecto.modelos.TipoSolicitud
import com.example.librisproyecto.utilidades.await
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.firestore
import java.util.Date

/**
 * Resumen general de la base de datos para el administrador: libros, usuarios, solicitudes y
 * préstamos, además de los datos que conviene corregir. Solo lee; no modifica nada.
 */
class ServicioAuditoria {

    private val baseDatos = Firebase.firestore

    data class Auditoria(
        val totalLibros: Int,
        val librosDisponibles: Int,
        val librosSinIsbn: List<String>,
        val totalUsuarios: Int,
        val totalAdministradores: Int,
        val matriculasRepetidas: Int,
        val usuariosSinIndiceMatricula: Int,
        val totalSolicitudes: Int,
        /** Solicitudes pendientes por tipo, en el orden de [TipoSolicitud]. */
        val pendientesPorTipo: Map<TipoSolicitud, Int>,
        val prestamosActivos: Int,
        /** "Título — alumno" de cada préstamo con la fecha límite vencida. */
        val prestamosVencidos: List<String>,
        /** Solicitudes de préstamo pendientes cuyo libro ya no está en el catálogo. */
        val pendientesSinLibro: List<String>
    )

    suspend fun auditar(): Auditoria {
        val libros = baseDatos.collection(ServicioSolicitudes.COL_LIBROS).get().await().documents
        val usuarios = baseDatos.collection(ServicioAutenticacion.COL_USUARIOS).get().await().documents
        val matriculas = baseDatos.collection(ServicioAutenticacion.COL_MATRICULAS).get().await().documents
        val administradores = baseDatos.collection(ServicioAdministracion.COL_ADMINISTRADORES).get().await().documents
        val solicitudes = baseDatos.collection(ServicioSolicitudes.COL_SOLICITUDES).get().await().documents

        val idsLibros = libros.map { it.id }.toSet()
        val pendientes = solicitudes.filter { it.getString("estado") == EstadoSolicitud.PENDIENTE.valor }
        val prestamos = solicitudes.mapNotNull { doc -> Prestamo.desde(doc)?.let { doc to it } }
        val ahora = Date()

        return Auditoria(
            totalLibros = libros.size,
            librosDisponibles = libros.count { it.get("disponible") == true },
            librosSinIsbn = libros.filter { it.getString("isbn").isNullOrBlank() }.map(::tituloLibro),
            totalUsuarios = usuarios.size,
            totalAdministradores = administradores.size,
            matriculasRepetidas = usuarios.mapNotNull { it.getString("matricula")?.trim()?.uppercase() }
                .filter { it.isNotEmpty() }.groupingBy { it }.eachCount().count { it.value > 1 },
            usuariosSinIndiceMatricula = usuarios.count { u ->
                val m = u.getString("matricula").orEmpty().trim()
                m.isNotEmpty() && matriculas.none { it.id == m && it.getString("uid") == u.id }
            },
            totalSolicitudes = solicitudes.size,
            pendientesPorTipo = TipoSolicitud.entries.associateWith { tipo ->
                pendientes.count { it.getString("tipo") == tipo.valor }
            },
            prestamosActivos = prestamos.size,
            prestamosVencidos = prestamos.filter { (_, p) -> p.fechaLimite?.before(ahora) == true }
                .map { (doc, p) -> "${p.tituloLibro} — ${doc.getString("nombreUsuario").orEmpty().ifBlank { "Alumno" }}" },
            pendientesSinLibro = pendientes.filter {
                it.getString("tipo") == TipoSolicitud.PRESTAMO.valor && it.getString("libroId") !in idsLibros
            }.map(::tituloDeSolicitud)
        )
    }

    private fun tituloLibro(doc: DocumentSnapshot): String =
        doc.getString("titulo").orEmpty().ifBlank { doc.id }

    private fun tituloDeSolicitud(doc: DocumentSnapshot): String {
        @Suppress("UNCHECKED_CAST")
        val datos = (doc.get("datosLibro") as? Map<String, Any?>).orEmpty()
        return datos["titulo"]?.toString().orEmpty().ifBlank { doc.id }
    }
}
