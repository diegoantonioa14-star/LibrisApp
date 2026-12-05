package com.example.librisproyecto.data

import android.content.Context
import android.graphics.Bitmap
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage

/**
 * Operaciones del usuario sobre la biblioteca. Ninguna modifica libros ni préstamos:
 * todas crean una solicitud "pendiente" que debe resolver un administrador
 * (ver [AdminSolicitudesService] y firestore.rules).
 */
class SolicitudesRepository(context: Context) {

    private val auth = Firebase.auth
    private val db = Firebase.firestore
    private val storage = Firebase.storage
    private val sesion = SesionManager(context)

    private fun uidActual(): String = auth.currentUser?.uid
        ?: throw LibrisException("Tu sesión expiró. Inicia sesión de nuevo.")

    // ---------------- Catálogo ----------------

    fun escucharCatalogo(
        alCambiar: (List<Libro>) -> Unit,
        alFallar: (Exception) -> Unit
    ): ListenerRegistration = db.collection(COL_LIBROS).addSnapshotListener { snap, error ->
        if (error != null) {
            alFallar(error); return@addSnapshotListener
        }
        val libros = snap?.documents.orEmpty().map(Libro::desde)
            .sortedBy { it.titulo.lowercase() }
        alCambiar(libros)
    }

    // ---------------- Préstamos activos ----------------

    fun escucharPrestamosActivos(
        alCambiar: (List<Prestamo>) -> Unit,
        alFallar: (Exception) -> Unit
    ): ListenerRegistration {
        val uid = uidActual()
        return db.collection(COL_PRESTAMOS)
            .whereEqualTo("usuarioId", uid)
            .whereEqualTo("estado", ESTADO_PRESTAMO_ACTIVO)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    alFallar(error); return@addSnapshotListener
                }
                alCambiar(snap?.documents.orEmpty().map(Prestamo::desde).sortedBy { it.fechaLimite })
            }
    }

    // ---------------- Historial de solicitudes ----------------

    fun escucharMisSolicitudes(
        alCambiar: (List<Solicitud>) -> Unit,
        alFallar: (Exception) -> Unit
    ): ListenerRegistration {
        val uid = uidActual()
        // El filtro por usuarioId es obligatorio: las reglas rechazan cualquier otra consulta.
        return db.collection(COL_SOLICITUDES)
            .whereEqualTo("usuarioId", uid)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    alFallar(error); return@addSnapshotListener
                }
                val lista = snap?.documents.orEmpty().mapNotNull(Solicitud::desde)
                    .sortedByDescending { it.fechaCreacion?.time ?: Long.MAX_VALUE }
                alCambiar(lista)
            }
    }

    // ---------------- Crear solicitudes ----------------

    suspend fun tieneSolicitudPendiente(tipo: TipoSolicitud, libroId: String): Boolean {
        val uid = uidActual()
        return db.collection(COL_BLOQUEOS).document(idBloqueo(uid, tipo, libroId)).get().await().exists()
    }

    suspend fun solicitarPrestamo(libro: Libro): String {
        if (!libro.disponible) throw LibrisException("Este libro no está disponible en este momento.")
        return crearConBloqueo(TipoSolicitud.PRESTAMO, libro.id, null, libro.datosParaSolicitud())
    }

    suspend fun solicitarDevolucion(prestamo: Prestamo): String =
        crearConBloqueo(TipoSolicitud.DEVOLUCION, prestamo.libroId, prestamo.id, prestamo.datosLibro)

    /**
     * La solicitud y su "bloqueo" se escriben en un mismo lote. Las reglas exigen que el
     * bloqueo no exista todavía, así que el servidor impide duplicados aunque se salte la app.
     */
    private suspend fun crearConBloqueo(
        tipo: TipoSolicitud,
        libroId: String,
        prestamoId: String?,
        datosLibro: Map<String, Any?>
    ): String {
        val uid = uidActual()
        if (tieneSolicitudPendiente(tipo, libroId)) {
            throw LibrisException(
                if (tipo == TipoSolicitud.PRESTAMO) "Ya tienes una solicitud de préstamo pendiente para este libro."
                else "Ya enviaste una solicitud de devolución para este libro."
            )
        }
        val ref = db.collection(COL_SOLICITUDES).document()
        val datos = datosBase(uid, tipo) + buildMap {
            put("libroId", libroId)
            put("datosLibro", datosLibro.filterValues { it != null })
            if (prestamoId != null) put("prestamoId", prestamoId)
        }
        val bloqueo = db.collection(COL_BLOQUEOS).document(idBloqueo(uid, tipo, libroId))
        db.batch()
            .set(ref, datos)
            .set(
                bloqueo,
                mapOf("usuarioId" to uid, "solicitudId" to ref.id, "libroId" to libroId, "tipo" to tipo.valor)
            )
            .commit().await()
        return ref.id
    }

    suspend fun solicitarDonacion(donacion: DatosDonacion, foto: Bitmap?): String {
        val uid = uidActual()
        val ref = db.collection(COL_SOLICITUDES).document()
        var fotoUrl: String? = null
        if (foto != null) {
            val fotoRef = storage.reference.child("donaciones/$uid/${ref.id}.jpg")
            fotoRef.putBytes(
                ImagenUtils.comprimirJpeg(foto),
                StorageMetadata.Builder().setContentType("image/jpeg").build()
            ).await()
            fotoUrl = fotoRef.downloadUrl.await().toString()
        }
        val datosLibro = buildMap {
            put("titulo", donacion.titulo)
            put("autor", donacion.autor)
            put("isbn", Validaciones.normalizarIsbn(donacion.isbn))
            if (donacion.editorial.isNotBlank()) put("editorial", donacion.editorial)
            if (donacion.descripcion.isNotBlank()) put("descripcion", donacion.descripcion)
            if (fotoUrl != null) put("fotoUrl", fotoUrl)
        }
        ref.set(datosBase(uid, TipoSolicitud.DONACION) + mapOf("datosLibro" to datosLibro)).await()
        return ref.id
    }

    private fun datosBase(uid: String, tipo: TipoSolicitud): Map<String, Any> {
        val perfil = sesion.perfilEnCache()
        return mapOf(
            "usuarioId" to uid,
            "nombreUsuario" to perfil?.nombreCompleto.orEmpty(),
            "matricula" to perfil?.matricula.orEmpty(),
            "tipo" to tipo.valor,
            "estado" to EstadoSolicitud.PENDIENTE.valor,
            "comentarioAdministrador" to "",
            "fechaCreacion" to FieldValue.serverTimestamp(),
            "fechaActualizacion" to FieldValue.serverTimestamp()
        )
    }

    companion object {
        const val COL_LIBROS = "libros"
        const val COL_PRESTAMOS = "prestamos"
        const val COL_SOLICITUDES = "solicitudes"
        const val COL_BLOQUEOS = "solicitudesPendientes"
        const val ESTADO_PRESTAMO_ACTIVO = "activo"
        const val ESTADO_PRESTAMO_DEVUELTO = "devuelto"

        fun idBloqueo(uid: String, tipo: TipoSolicitud, libroId: String) = "${uid}_${tipo.valor}_$libroId"
    }
}
