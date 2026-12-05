package com.example.librisproyecto.data

import com.example.librisproyecto.data.SolicitudesRepository.Companion.CAMPO_ACTIVAS
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_BLOQUEOS_LEGADO
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_LIBROS
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_SOLICITUDES
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore

/**
 * Auditoría y migración de datos de la versión anterior. Solo funciona con una cuenta de
 * administrador (las reglas rechazan estas escrituras a cualquier otra cuenta).
 *
 * Los pasos que solo agregan información ([migrarDisponibilidad], [migrarBloqueos]) son seguros
 * y se pueden repetir. Los que eliminan datos ([eliminarCampoEstado], [eliminarBloqueosLegados])
 * se negarán a ejecutarse mientras la auditoría encuentre algo sin migrar.
 */
class MantenimientoDatos {

    private val db = Firebase.firestore

    data class Auditoria(
        val totalLibros: Int,
        /** Libros sin `disponible` booleano: la app los muestra como no disponibles. */
        val librosSinBooleano: List<String>,
        /** Libros cuyo `estado` de texto contradice al booleano. */
        val librosInconsistentes: List<String>,
        /** Libros que todavía conservan el campo de texto `estado`. */
        val librosConCampoEstado: Int,
        val librosSinIsbn: List<String>,
        val bloqueosLegados: Int,
        /** Bloqueos de solicitudes todavía pendientes que aún no están en `solicitudesActivas`. */
        val bloqueosPorMigrar: Int,
        val solicitudesPendientesSinLibro: List<String>,
        val prestamosLegadosActivos: List<String>,
        val matriculasDuplicadas: Int,
        val usuariosSinIndiceMatricula: Int
    ) {
        val disponibilidadMigrada: Boolean get() = librosSinBooleano.isEmpty()
        val bloqueosMigrados: Boolean get() = bloqueosPorMigrar == 0
    }

    suspend fun auditar(): Auditoria {
        val libros = db.collection(COL_LIBROS).get().await().documents
        val solicitudes = db.collection(COL_SOLICITUDES).get().await().documents
        val bloqueos = db.collection(COL_BLOQUEOS_LEGADO).get().await().documents
        val usuarios = db.collection(AuthRepository.COL_USUARIOS).get().await().documents
        val matriculas = db.collection(AuthRepository.COL_MATRICULAS).get().await().documents
        val movimientos = db.collection(COL_MOVIMIENTOS_LEGADO).get().await().documents

        val idsLibros = libros.map { it.id }.toSet()
        val titulo = { d: DocumentSnapshot -> d.getString("titulo").orEmpty().ifBlank { d.id } }
        val solicitudesPorId = solicitudes.associateBy { it.id }

        return Auditoria(
            totalLibros = libros.size,
            librosSinBooleano = libros.filter { it.get("disponible") !is Boolean }.map(titulo),
            librosInconsistentes = libros.filter { d ->
                val bool = d.get("disponible") as? Boolean
                val texto = d.getString("estado")
                bool != null && texto != null && bool != disponibleSegunTexto(texto)
            }.map(titulo),
            librosConCampoEstado = libros.count { it.contains("estado") },
            librosSinIsbn = libros.filter { it.getString("isbn").isNullOrBlank() }.map(titulo),
            bloqueosLegados = bloqueos.size,
            bloqueosPorMigrar = bloqueos.count { b -> bloqueoPorMigrar(b, solicitudesPorId, usuarios) },
            solicitudesPendientesSinLibro = solicitudes.filter { s ->
                s.getString("estado") == EstadoSolicitud.PENDIENTE.valor &&
                    s.getString("tipo") == TipoSolicitud.PRESTAMO.valor &&
                    s.getString("libroId") !in idsLibros
            }.map { s ->
                @Suppress("UNCHECKED_CAST")
                ((s.get("datosLibro") as? Map<String, Any?>)?.get("titulo") as? String).orEmpty().ifBlank { s.id }
            },
            prestamosLegadosActivos = movimientos.filter {
                it.getString("estado").equals("Activo", ignoreCase = true)
            }.map { it.getString("tituloLibro").orEmpty().ifBlank { it.id } },
            matriculasDuplicadas = usuarios.mapNotNull { it.getString("matricula")?.trim()?.uppercase() }
                .filter { it.isNotEmpty() }.groupingBy { it }.eachCount().count { it.value > 1 },
            usuariosSinIndiceMatricula = usuarios.count { u ->
                val m = u.getString("matricula").orEmpty().trim()
                m.isNotEmpty() && matriculas.none { it.id == m && it.getString("uid") == u.id }
            }
        )
    }

    /** Paso seguro: agrega `disponible` (booleano) a los libros que solo tienen `estado`. */
    suspend fun migrarDisponibilidad(): Int {
        val pendientes = db.collection(COL_LIBROS).get().await().documents
            .filter { it.get("disponible") !is Boolean }
        pendientes.chunked(LOTE).forEach { grupo ->
            val lote = db.batch()
            grupo.forEach { libro ->
                lote.update(
                    libro.reference,
                    mapOf(
                        "disponible" to disponibleSegunTexto(libro.getString("estado")),
                        "actualizadoEn" to FieldValue.serverTimestamp()
                    )
                )
            }
            lote.commit().await()
        }
        return pendientes.size
    }

    /**
     * Paso seguro: copia cada bloqueo de `solicitudesPendientes` cuya solicitud siga pendiente a
     * `usuarios/{uid}.solicitudesActivas`. No borra nada.
     */
    suspend fun migrarBloqueos(): Int {
        val solicitudes = db.collection(COL_SOLICITUDES).get().await().documents.associateBy { it.id }
        val usuarios = db.collection(AuthRepository.COL_USUARIOS).get().await().documents
        val porMigrar = db.collection(COL_BLOQUEOS_LEGADO).get().await().documents
            .filter { bloqueoPorMigrar(it, solicitudes, usuarios) }
        porMigrar.chunked(LOTE).forEach { grupo ->
            val lote = db.batch()
            grupo.forEach { b ->
                val tipo = TipoSolicitud.desde(b.getString("tipo")) ?: return@forEach
                val clave = Solicitud.claveActiva(tipo, b.getString("libroId")) ?: return@forEach
                lote.update(
                    db.collection(AuthRepository.COL_USUARIOS).document(b.getString("usuarioId").orEmpty()),
                    FieldPath.of(CAMPO_ACTIVAS, clave), b.getString("solicitudId")
                )
            }
            lote.commit().await()
        }
        return porMigrar.size
    }

    /** Paso destructivo: elimina el campo de texto `estado` de los libros. */
    suspend fun eliminarCampoEstado(): Int {
        if (!auditar().disponibilidadMigrada) {
            throw LibrisException("Primero migra la disponibilidad: hay libros sin el campo booleano.")
        }
        val conEstado = db.collection(COL_LIBROS).get().await().documents.filter { it.contains("estado") }
        conEstado.chunked(LOTE).forEach { grupo ->
            val lote = db.batch()
            grupo.forEach { lote.update(it.reference, mapOf("estado" to FieldValue.delete())) }
            lote.commit().await()
        }
        return conEstado.size
    }

    /** Paso destructivo: borra la colección `solicitudesPendientes` una vez migrada. */
    suspend fun eliminarBloqueosLegados(): Int {
        if (!auditar().bloqueosMigrados) {
            throw LibrisException("Primero migra los bloqueos pendientes a las cuentas de usuario.")
        }
        val bloqueos = db.collection(COL_BLOQUEOS_LEGADO).get().await().documents
        bloqueos.chunked(LOTE).forEach { grupo ->
            val lote = db.batch()
            grupo.forEach { lote.delete(it.reference) }
            lote.commit().await()
        }
        return bloqueos.size
    }

    private fun bloqueoPorMigrar(
        bloqueo: DocumentSnapshot,
        solicitudes: Map<String, DocumentSnapshot>,
        usuarios: List<DocumentSnapshot>
    ): Boolean {
        val solicitud = solicitudes[bloqueo.getString("solicitudId")] ?: return false
        if (solicitud.getString("estado") != EstadoSolicitud.PENDIENTE.valor) return false
        val tipo = TipoSolicitud.desde(bloqueo.getString("tipo")) ?: return false
        val clave = Solicitud.claveActiva(tipo, bloqueo.getString("libroId")) ?: return false
        val usuario = usuarios.firstOrNull { it.id == bloqueo.getString("usuarioId") } ?: return false
        @Suppress("UNCHECKED_CAST")
        val activas = (usuario.get(CAMPO_ACTIVAS) as? Map<String, Any?>).orEmpty()
        return activas[clave] != solicitud.id
    }

    companion object {
        const val COL_MOVIMIENTOS_LEGADO = "movimientos"
        private const val LOTE = 400

        /** Equivalencia usada en la versión anterior: "Prestado" = no disponible. */
        fun disponibleSegunTexto(estado: String?): Boolean =
            !estado.orEmpty().trim().equals("Prestado", ignoreCase = true)
    }
}
