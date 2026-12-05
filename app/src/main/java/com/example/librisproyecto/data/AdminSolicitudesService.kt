package com.example.librisproyecto.data

import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_BLOQUEOS
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_LIBROS
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_PRESTAMOS
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_SOLICITUDES
import com.example.librisproyecto.data.SolicitudesRepository.Companion.ESTADO_PRESTAMO_ACTIVO
import com.example.librisproyecto.data.SolicitudesRepository.Companion.ESTADO_PRESTAMO_DEVUELTO
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.firestore
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Acciones administrativas sobre las solicitudes, listas para conectarse a una futura
 * interfaz de administración. Las reglas de Firestore solo permiten estas escrituras a
 * cuentas registradas en `administradores/{uid}` (o con el custom claim `admin`), así que
 * un usuario normal recibirá PERMISSION_DENIED aunque llame a estos métodos.
 *
 * Ciclo de estados:
 *  - Préstamo:   pendiente → aprobada (se crea el préstamo y el libro queda prestado) | rechazada
 *  - Devolución: pendiente → completada (el libro vuelve a estar disponible) | rechazada
 *  - Donación:   pendiente → aprobada (se espera el libro) → completada (entra al catálogo) | rechazada
 */
class AdminSolicitudesService {

    private val db = Firebase.firestore

    /** true si la cuenta actual tiene permisos de administrador. */
    suspend fun esAdministrador(): Boolean {
        val uid = Firebase.auth.currentUser?.uid ?: return false
        return runCatching {
            db.collection("administradores").document(uid).get().await().exists()
        }.getOrDefault(false)
    }

    suspend fun aprobarPrestamo(solicitudId: String, comentario: String = "", diasPlazo: Int = DIAS_PLAZO) {
        db.runTransaction { tx ->
            val solicitud = leerPendiente(tx, solicitudId, TipoSolicitud.PRESTAMO)
            val libroId = solicitud.getString("libroId") ?: throw LibrisException("La solicitud no tiene libro.")
            val libroRef = db.collection(COL_LIBROS).document(libroId)
            val libro = tx.get(libroRef)
            if (!libro.exists() || !Libro.desde(libro).disponible) {
                throw LibrisException("El libro ya no está disponible.")
            }
            val usuarioId = solicitud.getString("usuarioId").orEmpty()
            val prestamoRef = db.collection(COL_PRESTAMOS).document()
            val limite = Date(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(diasPlazo.toLong()))
            tx.set(
                prestamoRef,
                mapOf(
                    "usuarioId" to usuarioId,
                    "libroId" to libroId,
                    "solicitudId" to solicitudId,
                    "datosLibro" to (solicitud.get("datosLibro") ?: emptyMap<String, Any>()),
                    "fechaPrestamo" to FieldValue.serverTimestamp(),
                    "fechaLimite" to Timestamp(limite),
                    "estado" to ESTADO_PRESTAMO_ACTIVO
                )
            )
            tx.update(libroRef, mapOf("disponible" to false, "estado" to "Prestado", "actualizadoEn" to FieldValue.serverTimestamp()))
            resolver(tx, solicitud, EstadoSolicitud.APROBADA, comentario, mapOf("prestamoId" to prestamoRef.id))
        }.await()
    }

    suspend fun completarDevolucion(solicitudId: String, comentario: String = "") {
        db.runTransaction { tx ->
            val solicitud = leerPendiente(tx, solicitudId, TipoSolicitud.DEVOLUCION)
            val prestamoId = solicitud.getString("prestamoId") ?: throw LibrisException("Falta el préstamo.")
            val libroId = solicitud.getString("libroId") ?: throw LibrisException("Falta el libro.")
            tx.update(
                db.collection(COL_PRESTAMOS).document(prestamoId),
                mapOf("estado" to ESTADO_PRESTAMO_DEVUELTO, "fechaDevolucion" to FieldValue.serverTimestamp())
            )
            tx.update(
                db.collection(COL_LIBROS).document(libroId),
                mapOf("disponible" to true, "estado" to "Disponible", "actualizadoEn" to FieldValue.serverTimestamp())
            )
            resolver(tx, solicitud, EstadoSolicitud.COMPLETADA, comentario)
        }.await()
    }

    suspend fun aprobarDonacion(solicitudId: String, comentario: String = "") {
        db.runTransaction { tx ->
            val solicitud = leerPendiente(tx, solicitudId, TipoSolicitud.DONACION)
            resolver(tx, solicitud, EstadoSolicitud.APROBADA, comentario)
        }.await()
    }

    /** Se llama cuando el libro donado se recibió físicamente: lo agrega al catálogo. */
    suspend fun completarDonacion(solicitudId: String, comentario: String = "") {
        db.runTransaction { tx ->
            val ref = db.collection(COL_SOLICITUDES).document(solicitudId)
            val solicitud = tx.get(ref)
            if (solicitud.getString("tipo") != TipoSolicitud.DONACION.valor ||
                solicitud.getString("estado") != EstadoSolicitud.APROBADA.valor
            ) throw LibrisException("Solo se pueden completar donaciones aprobadas.")

            @Suppress("UNCHECKED_CAST")
            val datos = (solicitud.get("datosLibro") as? Map<String, Any?>).orEmpty()
            val libroRef = db.collection(COL_LIBROS).document()
            tx.set(
                libroRef,
                mapOf(
                    "titulo" to datos["titulo"],
                    "autor" to datos["autor"],
                    "editorial" to (datos["editorial"] ?: ""),
                    "isbn" to (datos["isbn"] ?: ""),
                    "descripcion" to (datos["descripcion"] ?: ""),
                    "disponible" to true,
                    "estado" to "Disponible",
                    "donadoPor" to solicitud.getString("usuarioId"),
                    "creadoEn" to FieldValue.serverTimestamp()
                )
            )
            tx.update(
                ref,
                mapOf(
                    "estado" to EstadoSolicitud.COMPLETADA.valor,
                    "comentarioAdministrador" to comentario,
                    "libroId" to libroRef.id,
                    "fechaActualizacion" to FieldValue.serverTimestamp()
                )
            )
        }.await()
    }

    suspend fun rechazar(solicitudId: String, comentario: String) {
        db.runTransaction { tx ->
            val solicitud = leerPendiente(tx, solicitudId, null)
            resolver(tx, solicitud, EstadoSolicitud.RECHAZADA, comentario)
        }.await()
    }

    private fun leerPendiente(tx: Transaction, id: String, tipo: TipoSolicitud?): DocumentSnapshot {
        val doc = tx.get(db.collection(COL_SOLICITUDES).document(id))
        if (!doc.exists()) throw LibrisException("La solicitud no existe.")
        if (tipo != null && doc.getString("tipo") != tipo.valor) throw LibrisException("Tipo de solicitud incorrecto.")
        if (doc.getString("estado") != EstadoSolicitud.PENDIENTE.valor) throw LibrisException("La solicitud ya fue resuelta.")
        return doc
    }

    private fun resolver(
        tx: Transaction,
        solicitud: DocumentSnapshot,
        estado: EstadoSolicitud,
        comentario: String,
        extra: Map<String, Any> = emptyMap()
    ) {
        tx.update(
            solicitud.reference,
            mapOf(
                "estado" to estado.valor,
                "comentarioAdministrador" to comentario,
                "fechaActualizacion" to FieldValue.serverTimestamp()
            ) + extra
        )
        val tipo = TipoSolicitud.desde(solicitud.getString("tipo"))
        val libroId = solicitud.getString("libroId")
        val usuarioId = solicitud.getString("usuarioId")
        // Las donaciones no usan bloqueo; préstamos y devoluciones lo liberan al resolverse
        if (tipo != null && tipo != TipoSolicitud.DONACION && libroId != null && usuarioId != null) {
            tx.delete(db.collection(COL_BLOQUEOS).document(SolicitudesRepository.idBloqueo(usuarioId, tipo, libroId)))
        }
    }

    companion object {
        const val DIAS_PLAZO = 6
    }
}
