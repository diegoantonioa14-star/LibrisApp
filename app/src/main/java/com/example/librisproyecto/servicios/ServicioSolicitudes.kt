package com.example.librisproyecto.servicios

import android.content.Context
import android.util.Log
import com.example.librisproyecto.modelos.DatosDonacion
import com.example.librisproyecto.modelos.EstadoSolicitud
import com.example.librisproyecto.modelos.FotoDonacion
import com.example.librisproyecto.modelos.Libro
import com.example.librisproyecto.modelos.Prestamo
import com.example.librisproyecto.modelos.Solicitud
import com.example.librisproyecto.modelos.TipoSolicitud
import com.example.librisproyecto.utilidades.AdministradorSesion
import com.example.librisproyecto.utilidades.ErrorAlmacenamientoNoDisponible
import com.example.librisproyecto.utilidades.ErrorLibris
import com.example.librisproyecto.utilidades.Validaciones
import com.example.librisproyecto.utilidades.await
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Operaciones del usuario sobre la biblioteca. Ninguna modifica libros ni préstamos:
 * todas crean una solicitud "pendiente" en `solicitudes` que debe resolver un administrador
 * (ver [ServicioAdministracion] y firestore.rules).
 *
 * Para impedir solicitudes duplicadas, cada préstamo o devolución pendiente se anota en
 * `usuarios/{uid}.solicitudesActivas` ("{tipo}_{libroId}" → id de la solicitud) en el mismo
 * lote que crea la solicitud. Las reglas exigen que la clave no existiera antes, así que el
 * servidor rechaza duplicados aunque se modifique la app.
 */
class ServicioSolicitudes(context: Context) {

    private val autenticacionFirebase = Firebase.auth
    private val baseDatos = Firebase.firestore
    private val almacenamiento = Firebase.storage
    private val sesion = AdministradorSesion(context)

    private fun uidActual(): String = autenticacionFirebase.currentUser?.uid
        ?: throw ErrorLibris("Tu sesión expiró. Inicia sesión de nuevo.")

    // ---------------- Catálogo ----------------

    fun escucharCatalogo(
        alCambiar: (List<Libro>) -> Unit,
        alFallar: (Exception) -> Unit
    ): ListenerRegistration = baseDatos.collection(COL_LIBROS).addSnapshotListener { snap, error ->
        if (error != null) {
            alFallar(error); return@addSnapshotListener
        }
        val libros = snap?.documents.orEmpty().map(Libro::desde)
            .sortedBy { it.titulo.lowercase() }
        alCambiar(libros)
    }

    // ---------------- Préstamos activos ----------------

    /** Préstamos en curso: las solicitudes de préstamo aprobadas del usuario. */
    fun escucharPrestamosActivos(
        alCambiar: (List<Prestamo>) -> Unit,
        alFallar: (Exception) -> Unit
    ): ListenerRegistration {
        val uid = uidActual()
        // Se filtra solo por usuarioId (lo exigen las reglas); el tipo y el estado se filtran aquí.
        return baseDatos.collection(COL_SOLICITUDES)
            .whereEqualTo("usuarioId", uid)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    alFallar(error); return@addSnapshotListener
                }
                alCambiar(snap?.documents.orEmpty().mapNotNull(Prestamo::desde).sortedBy { it.fechaLimite })
            }
    }

    // ---------------- Historial de solicitudes ----------------

    fun escucharMisSolicitudes(
        alCambiar: (List<Solicitud>) -> Unit,
        alFallar: (Exception) -> Unit
    ): ListenerRegistration {
        val uid = uidActual()
        // El filtro por usuarioId es obligatorio: las reglas rechazan cualquier otra consulta.
        return baseDatos.collection(COL_SOLICITUDES)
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
        val clave = Solicitud.claveActiva(tipo, libroId) ?: return false
        val usuario = baseDatos.collection(ServicioAutenticacion.COL_USUARIOS).document(uid).get().await()
        @Suppress("UNCHECKED_CAST")
        val activas = (usuario.get(CAMPO_ACTIVAS) as? Map<String, Any?>).orEmpty()
        return activas.containsKey(clave)
    }

    suspend fun solicitarPrestamo(libro: Libro): String {
        if (!libro.disponible) throw ErrorLibris("Este libro no está disponible en este momento.")
        return crearConClaveActiva(TipoSolicitud.PRESTAMO, libro.id, null, libro.datosParaSolicitud())
    }

    suspend fun solicitarDevolucion(prestamo: Prestamo): String =
        crearConClaveActiva(TipoSolicitud.DEVOLUCION, prestamo.libroId, prestamo.id, prestamo.datosLibro)

    private suspend fun crearConClaveActiva(
        tipo: TipoSolicitud,
        libroId: String,
        prestamoId: String?,
        datosLibro: Map<String, Any?>
    ): String {
        val uid = uidActual()
        if (tieneSolicitudPendiente(tipo, libroId)) {
            throw ErrorLibris(
                if (tipo == TipoSolicitud.PRESTAMO) "Ya tienes una solicitud de préstamo pendiente para este libro."
                else "Ya enviaste una solicitud de devolución para este libro."
            )
        }
        val ref = baseDatos.collection(COL_SOLICITUDES).document()
        val datos = datosBase(uid, tipo) + buildMap {
            put("libroId", libroId)
            put("datosLibro", datosLibro.filterValues { it != null })
            if (prestamoId != null) put("prestamoId", prestamoId)
        }
        val clave = Solicitud.claveActiva(tipo, libroId)!!
        baseDatos.batch()
            .set(ref, datos)
            .update(
                baseDatos.collection(ServicioAutenticacion.COL_USUARIOS).document(uid),
                FieldPath.of(CAMPO_ACTIVAS, clave), ref.id
            )
            .commit().await()
        return ref.id
    }

    /**
     * Crea la solicitud de donación. Las fotografías son opcionales: sin fotos no se usa
     * Firebase Storage en absoluto. Si se adjuntan, se suben primero a
     * `donaciones/{uid}/{solicitudId}/` y la solicitud guarda sus rutas; si algo falla, se borran
     * las ya subidas para no dejar archivos huérfanos.
     *
     * @throws ErrorAlmacenamientoNoDisponible si hay fotos pero Storage no está activado.
     */
    suspend fun solicitarDonacion(
        donacion: DatosDonacion,
        fotos: Map<FotoDonacion, ByteArray> = emptyMap(),
        alAvanzar: (subidas: Int, total: Int) -> Unit = { _, _ -> }
    ): String {
        val uid = uidActual()
        val ref = baseDatos.collection(COL_SOLICITUDES).document()
        val rutas = fotos.keys.associateWith { FotoDonacion.ruta(uid, ref.id, it) }
        val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()

        try {
            var subidas = 0
            coroutineScope {
                rutas.map { (foto, ruta) ->
                    async {
                        almacenamiento.reference.child(ruta).putBytes(fotos.getValue(foto), metadata).await()
                        synchronized(this@ServicioSolicitudes) { subidas++ }
                        alAvanzar(subidas, rutas.size)
                    }
                }.awaitAll()
            }

            val datosLibro = buildMap {
                put("titulo", donacion.titulo)
                put("autor", donacion.autor)
                put("isbn", Validaciones.normalizarIsbn(donacion.isbn))
                if (donacion.editorial.isNotBlank()) put("editorial", donacion.editorial)
                if (donacion.descripcion.isNotBlank()) put("descripcion", donacion.descripcion)
            }
            val datos = datosBase(uid, TipoSolicitud.DONACION) + buildMap {
                put("datosLibro", datosLibro)
                if (rutas.isNotEmpty()) put("fotos", rutas.mapKeys { it.key.clave })
            }
            ref.set(datos).await()
            return ref.id
        } catch (e: Exception) {
            rutas.values.forEach { ruta ->
                runCatching { almacenamiento.reference.child(ruta).delete().await() }
            }
            if (e is StorageException) {
                Log.e(TAG, "Fallo al subir fotos de donación (código ${e.errorCode})", e)
                throw traducirErrorDeSubida(e)
            }
            throw e
        }
    }

    // ---------------- Cancelar ----------------

    /**
     * Cancela una solicitud propia que sigue pendiente. El cambio de estado y la liberación de
     * la clave activa se guardan juntos; las reglas verifican ambos en el servidor.
     */
    suspend fun cancelar(solicitud: Solicitud) {
        val uid = uidActual()
        if (solicitud.usuarioId != uid) throw ErrorLibris("Solo puedes cancelar tus propias solicitudes.")
        if (!solicitud.estado.cancelable) {
            throw ErrorLibris("Esta solicitud ya fue ${solicitud.estado.etiqueta.lowercase()} y no se puede cancelar.")
        }
        val ref = baseDatos.collection(COL_SOLICITUDES).document(solicitud.id)
        val lote = baseDatos.batch().update(
            ref,
            mapOf(
                "estado" to EstadoSolicitud.CANCELADA.valor,
                "fechaCancelacion" to FieldValue.serverTimestamp(),
                "fechaActualizacion" to FieldValue.serverTimestamp()
            )
        )
        solicitud.claveActiva?.let { clave ->
            lote.update(
                baseDatos.collection(ServicioAutenticacion.COL_USUARIOS).document(uid),
                FieldPath.of(CAMPO_ACTIVAS, clave), FieldValue.delete()
            )
        }
        lote.commit().await()

        // Las fotos de una donación cancelada ya no se necesitan
        solicitud.fotos.values.forEach { ruta ->
            runCatching { almacenamiento.reference.child(ruta).delete().await() }
                .onFailure { Log.w(TAG, "No se pudo borrar $ruta", it) }
        }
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
        private const val TAG = "Solicitudes"
        const val COL_LIBROS = "libros"
        const val COL_SOLICITUDES = "solicitudes"
        const val CAMPO_ACTIVAS = "solicitudesActivas"

        /**
         * Cuando el bucket de Storage no existe, el servidor responde 404 y el SDK lo reporta
         * como "objeto no encontrado".
         */
        private fun traducirErrorDeSubida(e: StorageException): Exception = when (e.errorCode) {
            StorageException.ERROR_OBJECT_NOT_FOUND,
            StorageException.ERROR_BUCKET_NOT_FOUND,
            StorageException.ERROR_PROJECT_NOT_FOUND -> ErrorAlmacenamientoNoDisponible()
            else -> e
        }
    }
}
