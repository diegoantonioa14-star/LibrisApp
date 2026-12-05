package com.example.librisproyecto.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Foto de perfil: se sube a Firebase Storage y se guarda una copia local para mostrarla al instante. */
class PerfilRepository(context: Context) {

    private val appContext = context.applicationContext
    private val db = Firebase.firestore
    private val storage = Firebase.storage
    private val sesion = SesionManager(appContext)

    private fun archivoLocal(uid: String) = File(appContext.filesDir, "perfil_$uid.jpg")

    suspend fun subirFoto(uid: String, uri: Uri): Bitmap {
        val (bitmap, bytes) = withContext(Dispatchers.IO) {
            val imagen = ImagenUtils.decodificarEscalada(appContext, uri, LADO_MAXIMO)
                ?: throw LibrisException("No se pudo leer la imagen seleccionada.")
            imagen to ImagenUtils.comprimirJpeg(imagen)
        }
        val ref = storage.reference.child("usuarios/$uid/perfil.jpg")
        val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
        ref.putBytes(bytes, metadata).await()
        val url = ref.downloadUrl.await().toString()

        db.collection(AuthRepository.COL_USUARIOS).document(uid)
            .update(mapOf("fotoUrl" to url, "fechaActualizacion" to FieldValue.serverTimestamp()))
            .await()

        withContext(Dispatchers.IO) { archivoLocal(uid).writeBytes(bytes) }
        sesion.fotoUrlEnCache = url
        sesion.perfilEnCache()?.let { sesion.guardarPerfil(it.copy(fotoUrl = url)) }
        return bitmap
    }

    /** Copia local si está al día; si no, la descarga desde Storage (p. ej., en otro dispositivo). */
    suspend fun cargarFoto(uid: String, fotoUrl: String): Bitmap? {
        val archivo = archivoLocal(uid)
        val cacheVigente = archivo.exists() && (fotoUrl.isBlank() || fotoUrl == sesion.fotoUrlEnCache)
        if (cacheVigente) {
            return withContext(Dispatchers.IO) { BitmapFactory.decodeFile(archivo.absolutePath) }
        }
        if (fotoUrl.isBlank()) return null
        val bytes = storage.getReferenceFromUrl(fotoUrl).getBytes(MAX_BYTES_DESCARGA).await()
        return withContext(Dispatchers.IO) {
            archivo.writeBytes(bytes)
            sesion.fotoUrlEnCache = fotoUrl
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    private companion object {
        const val LADO_MAXIMO = 720
        const val MAX_BYTES_DESCARGA = 5L * 1024 * 1024
    }
}

object ImagenUtils {

    fun decodificarEscalada(context: Context, uri: Uri, ladoMaximo: Int): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val fuente = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(fuente) { decoder, info, _ ->
                val escala = ladoMaximo.toFloat() / maxOf(info.size.width, info.size.height)
                if (escala < 1f) {
                    decoder.setTargetSize(
                        (info.size.width * escala).toInt().coerceAtLeast(1),
                        (info.size.height * escala).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, limites) }
            var muestra = 1
            while (maxOf(limites.outWidth, limites.outHeight) / (muestra * 2) >= ladoMaximo) muestra *= 2
            val opciones = BitmapFactory.Options().apply { inSampleSize = muestra }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opciones) }
        }
    }

    fun comprimirJpeg(bitmap: Bitmap, calidad: Int = 85): ByteArray =
        ByteArrayOutputStream().use { salida ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, calidad, salida)
            salida.toByteArray()
        }
}
