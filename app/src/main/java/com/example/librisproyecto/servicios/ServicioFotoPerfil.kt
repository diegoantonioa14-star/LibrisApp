package com.example.librisproyecto.servicios

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.librisproyecto.utilidades.ImagenPreparada
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Foto de perfil guardada solo en el dispositivo, sin Firebase Storage ni Firestore.
 *
 * La imagen ya procesada (JPEG de máximo [LADO_MAXIMO] px, ver [UtilidadesImagen]) se guarda en el
 * almacenamiento interno privado de la app: `files/fotos_perfil/{uid}.jpg`. La ruta se deriva del
 * UID, así que no hace falta guardarla aparte y sobrevive al cierre de sesión: si el mismo
 * usuario vuelve a entrar en este teléfono, recupera su foto; otro usuario no la ve.
 *
 * Limitaciones: la foto no se sincroniza con otros dispositivos y se pierde si se desinstala la
 * app o se borran sus datos.
 */
class ServicioFotoPerfil(context: Context) {

    private val contexto = context.applicationContext
    private val carpeta get() = File(contexto.filesDir, CARPETA)

    private fun archivo(uid: String) = File(carpeta, "$uid.jpg")

    /** Escribe primero en un temporal y luego lo renombra: nunca queda una foto a medias. */
    suspend fun guardarFoto(uid: String, imagen: ImagenPreparada) = withContext(Dispatchers.IO) {
        carpeta.mkdirs()
        val destino = archivo(uid)
        val temporal = File(carpeta, "$uid.jpg.tmp")
        temporal.writeBytes(imagen.jpeg)
        if (!temporal.renameTo(destino)) {
            temporal.copyTo(destino, overwrite = true)
            temporal.delete()
        }
    }

    suspend fun cargarFoto(uid: String): Bitmap? = withContext(Dispatchers.IO) {
        migrarCopiaAnterior(uid)
        val archivo = archivo(uid)
        if (archivo.exists()) BitmapFactory.decodeFile(archivo.absolutePath) else null
    }

    suspend fun eliminarFoto(uid: String) = withContext(Dispatchers.IO) {
        archivo(uid).delete()
        Unit
    }

    /** La versión anterior guardaba una copia en `files/perfil_{uid}.jpg`; se mueve si existe. */
    private fun migrarCopiaAnterior(uid: String) {
        val anterior = File(contexto.filesDir, "perfil_$uid.jpg")
        if (anterior.exists() && !archivo(uid).exists()) {
            carpeta.mkdirs()
            anterior.renameTo(archivo(uid))
        }
    }

    companion object {
        const val LADO_MAXIMO = 720
        private const val CARPETA = "fotos_perfil"
    }
}
