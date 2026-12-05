package com.example.librisproyecto.data

import com.example.librisproyecto.data.SolicitudesRepository.Companion.CAMPO_ACTIVAS
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_LIBROS
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_PRESTAMOS
import com.example.librisproyecto.data.SolicitudesRepository.Companion.COL_SOLICITUDES
import com.example.librisproyecto.data.SolicitudesRepository.Companion.ESTADO_PRESTAMO_ACTIVO
import com.example.librisproyecto.data.SolicitudesRepository.Companion.ESTADO_PRESTAMO_DEVUELTO
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Acciones administrativas sobre las solicitudes. Las reglas de Firestore solo permiten estas
 * escrituras a cuentas registradas en `administradores/{uid}` (o con el custom claim `admin`),
 * así que un usuario normal recibe PERMISSION_DENIED aunque llame a estos métodos.
 *
 * Cada acción se ejecuta en una transacción: si dos administradores actúan a la vez, o si el
 * usuario cancela mientras tanto, Firestore reintenta y la segunda operación ve el estado nuevo.
 *
 * Ciclo de estados:
 *  - Préstamo:   pendiente → aprobada (se crea el préstamo y el libro queda no disponible)
 *                aprobada → completada (cuando se confirma la devolución) | pendiente → rechazada
 *  - Devolución: pendiente → completada (préstamo devuelto, libro disponible) | rechazada
 *  - Donación:   pendiente → aprobada (se espera el libro) → completada (entra al catálogo)
 *                pendiente → completada (si el libro ya se recibió) | pendiente/aprobada → rechazada
 *  - Cancelada:  solo la asigna el propio usuario desde "pendiente"; es un estado final.
 */
class AdminSolicitudesService {

    private val db = Firebase.firestore
    private val storage = Firebase.storage

    private fun uidAdmin(): String = Firebase.auth.currentUser?.uid
        ?: throw LibrisException("Tu sesión expiró. Inicia sesión de nuevo.")

    /** true si la cuenta actual tiene permisos de administrador (lo confirma el servidor). */
    suspend fun esAdministrador(): Boolean {
        val usuario = Firebase.auth.currentUser ?: return false
        val claim = runCatching { usuario.getIdToken(false).await().claims["admin"] == true }.getOrDefault(false)
        if (claim) return true
        return db.collection(COL_ADMINISTRADORES).document(usuario.uid).get().await().exists()
    }

    // ---------------- Consultas ----------------

    fun escucharSolicitudes(
        alCambiar: (List<Solicitud>) -> Unit,
        alFallar: (Exception) -> Unit
    ): ListenerRegistration = db.collection(COL_SOLICITUDES).addSnapshotListener { snap, error ->
        if (error != null) {
            alFallar(error); return@addSnapshotListener
        }
        alCambiar(
            snap?.documents.orEmpty().mapNotNull(Solicitud::desde)
                .sortedByDescending { it.fechaCreacion?.time ?: Long.MAX_VALUE }
        )
    }

    fun escucharSolicitud(
        id: String,
        alCambiar: (Solicitud?) -> Unit,
        alFallar: (Exception) -> Unit
    ): ListenerRegistration = db.collection(COL_SOLICITUDES).document(id).addSnapshotListener { snap, error ->
        if (error != null) {
            alFallar(error); return@addSnapshotListener
        }
        alCambiar(snap?.takeIf { it.exists() }?.let(Solicitud::desde))
    }

    suspend fun obtenerUsuario(uid: String): PerfilUsuario? =
        db.collection(AuthRepository.COL_USUARIOS).document(uid).get().await()
            .takeIf { it.exists() }?.let(PerfilUsuario::desde)

    suspend fun obtenerLibro(libroId: String): Libro? =
        db.collection(COL_LIBROS).document(libroId).get().await()
            .takeIf { it.exists() }?.let(Libro::desde)

    /** Descarga una foto de donación (las reglas de Storage solo lo permiten a su dueño y a administradores). */
    suspend fun descargarFoto(ruta: String): ByteArray =
        storage.reference.child(ruta).getBytes(MAX_BYTES_FOTO).await()

    // ---------------- Préstamos ----------------

    suspend fun aprobarPrestamo(solicitudId: String, comentario: String = "", diasPlazo: Int = DIAS_PLAZO) {
        val admin = uidAdmin()
        db.runTransaction { tx ->
            val solicitud = leer(tx, solicitudId, TipoSolicitud.PRESTAMO, EstadoSolicitud.PENDIENTE)
            val libroId = solicitud.getString("libroId") ?: throw LibrisException("La solicitud no tiene libro.")
            val libroRef = db.collection(COL_LIBROS).document(libroId)
            val libro = tx.get(libroRef)
            if (!libro.exists()) throw LibrisException("El libro ya no existe en el catálogo. Rechaza la solicitud.")
            // Se comprueba otra vez dentro de la transacción: dos aprobaciones simultáneas no pueden ganar ambas
            if (libro.get("disponible") != true) {
                throw LibrisException("El libro ya no está disponible: otro préstamo se aprobó antes.")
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
            tx.update(libroRef, mapOf("disponible" to false, "actualizadoEn" to FieldValue.serverTimestamp()))
            resolver(tx, solicitud, EstadoSolicitud.APROBADA, comentario, admin, mapOf("prestamoId" to prestamoRef.id))
        }.await()
    }

    // ---------------- Devoluciones ----------------

    /** El administrador confirma que recibió el libro: solo entonces vuelve a estar disponible. */
    suspend fun confirmarDevolucion(solicitudId: String, comentario: String = "") {
        val admin = uidAdmin()
        db.runTransaction { tx ->
            val solicitud = leer(tx, solicitudId, TipoSolicitud.DEVOLUCION, EstadoSolicitud.PENDIENTE)
            val prestamoId = solicitud.getString("prestamoId") ?: throw LibrisException("Falta el préstamo.")
            val libroId = solicitud.getString("libroId") ?: throw LibrisException("Falta el libro.")
            val prestamoRef = db.collection(COL_PRESTAMOS).document(prestamoId)
            val prestamo = tx.get(prestamoRef)
            if (!prestamo.exists() || prestamo.getString("estado") != ESTADO_PRESTAMO_ACTIVO) {
                throw LibrisException("El préstamo ya no está activo.")
            }
            val libroRef = db.collection(COL_LIBROS).document(libroId)
            val libro = tx.get(libroRef)
            // La solicitud de préstamo original se marca como completada al cerrar el ciclo
            val solicitudOriginal = prestamo.getString("solicitudId")
                ?.let { tx.get(db.collection(COL_SOLICITUDES).document(it)) }
                ?.takeIf { it.exists() && it.getString("estado") == EstadoSolicitud.APROBADA.valor }

            tx.update(
                prestamoRef,
                mapOf("estado" to ESTADO_PRESTAMO_DEVUELTO, "fechaDevolucion" to FieldValue.serverTimestamp())
            )
            if (libro.exists()) {
                tx.update(libroRef, mapOf("disponible" to true, "actualizadoEn" to FieldValue.serverTimestamp()))
            }
            solicitudOriginal?.let {
                tx.update(
                    it.reference,
                    mapOf(
                        "estado" to EstadoSolicitud.COMPLETADA.valor,
                        "fechaActualizacion" to FieldValue.serverTimestamp(),
                        "fechaResolucion" to FieldValue.serverTimestamp(),
                        "resueltoPor" to admin
                    )
                )
            }
            resolver(tx, solicitud, EstadoSolicitud.COMPLETADA, comentario, admin)
        }.await()
    }

    // ---------------- Donaciones ----------------

    /** Acepta la propuesta: el usuario debe entregar el libro. Todavía no entra al catálogo. */
    suspend fun aprobarDonacion(solicitudId: String, comentario: String = "") {
        val admin = uidAdmin()
        db.runTransaction { tx ->
            val solicitud = leer(tx, solicitudId, TipoSolicitud.DONACION, EstadoSolicitud.PENDIENTE)
            resolver(tx, solicitud, EstadoSolicitud.APROBADA, comentario, admin)
        }.await()
    }

    /**
     * El libro donado se recibió y se revisó: se registra en el catálogo como disponible.
     * Acepta donaciones pendientes o aprobadas.
     */
    suspend fun registrarDonacionEnCatalogo(solicitudId: String, comentario: String = "") {
        val admin = uidAdmin()
        db.runTransaction { tx ->
            val solicitud = leer(tx, solicitudId, TipoSolicitud.DONACION, null)
            val estado = EstadoSolicitud.desde(solicitud.getString("estado"))
            if (estado != EstadoSolicitud.PENDIENTE && estado != EstadoSolicitud.APROBADA) {
                throw LibrisException("Esta donación ya fue ${estado.etiqueta.lowercase()}.")
            }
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
                    "donacionId" to solicitudId,
                    "donadoPor" to solicitud.getString("usuarioId"),
                    "creadoEn" to FieldValue.serverTimestamp(),
                    "actualizadoEn" to FieldValue.serverTimestamp()
                )
            )
            resolver(tx, solicitud, EstadoSolicitud.COMPLETADA, comentario, admin, mapOf("libroId" to libroRef.id))
        }.await()
    }

    // ---------------- Rechazo ----------------

    /** Rechaza una solicitud pendiente (o una donación aprobada). El motivo es obligatorio. */
    suspend fun rechazar(solicitudId: String, motivo: String) {
        if (motivo.isBlank()) throw LibrisException("Escribe el motivo del rechazo.")
        val admin = uidAdmin()
        db.runTransaction { tx ->
            val solicitud = leer(tx, solicitudId, null, null)
            val estado = EstadoSolicitud.desde(solicitud.getString("estado"))
            val tipo = TipoSolicitud.desde(solicitud.getString("tipo"))
            val rechazable = estado == EstadoSolicitud.PENDIENTE ||
                (estado == EstadoSolicitud.APROBADA && tipo == TipoSolicitud.DONACION)
            if (!rechazable) throw LibrisException("Esta solicitud ya fue ${estado.etiqueta.lowercase()}.")
            resolver(tx, solicitud, EstadoSolicitud.RECHAZADA, motivo.trim(), admin)
        }.await()
    }

    // ---------------- Auxiliares ----------------

    private fun leer(
        tx: Transaction,
        id: String,
        tipo: TipoSolicitud?,
        estadoEsperado: EstadoSolicitud?
    ): DocumentSnapshot {
        val doc = tx.get(db.collection(COL_SOLICITUDES).document(id))
        if (!doc.exists()) throw LibrisException("La solicitud no existe.")
        if (tipo != null && doc.getString("tipo") != tipo.valor) throw LibrisException("Tipo de solicitud incorrecto.")
        val estado = EstadoSolicitud.desde(doc.getString("estado"))
        if (estado == EstadoSolicitud.CANCELADA) throw LibrisException("El usuario canceló esta solicitud.")
        if (estadoEsperado != null && estado != estadoEsperado) {
            throw LibrisException("La solicitud ya fue ${estado.etiqueta.lowercase()}.")
        }
        return doc
    }

    private fun resolver(
        tx: Transaction,
        solicitud: DocumentSnapshot,
        estado: EstadoSolicitud,
        comentario: String,
        admin: String,
        extra: Map<String, Any> = emptyMap()
    ) {
        tx.update(
            solicitud.reference,
            mapOf(
                "estado" to estado.valor,
                "comentarioAdministrador" to comentario.trim(),
                "fechaActualizacion" to FieldValue.serverTimestamp(),
                "fechaResolucion" to FieldValue.serverTimestamp(),
                "resueltoPor" to admin
            ) + extra
        )
        // Una vez atendida, el usuario ya puede volver a solicitar el mismo libro
        val tipo = TipoSolicitud.desde(solicitud.getString("tipo")) ?: return
        val clave = Solicitud.claveActiva(tipo, solicitud.getString("libroId")) ?: return
        val usuarioId = solicitud.getString("usuarioId") ?: return
        tx.update(
            db.collection(AuthRepository.COL_USUARIOS).document(usuarioId),
            FieldPath.of(CAMPO_ACTIVAS, clave), FieldValue.delete()
        )
    }

    companion object {
        const val COL_ADMINISTRADORES = "administradores"
        const val DIAS_PLAZO = 6
        private const val MAX_BYTES_FOTO = 6L * 1024 * 1024
    }
}
