// Preparación de imágenes antes de guardarlas o subirlas: corrige la orientación, reduce el tamaño y comprime a JPEG.
package com.example.librisproyecto.utilidades

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream

/** Imagen lista para subir: JPEG reducido y su vista previa. */
class ImagenPreparada(val bitmap: Bitmap, val jpeg: ByteArray)

/**
 * Lectura y compresión de fotografías elegidas en la galería o tomadas con la cámara.
 *
 * - Acepta cualquier formato que Android sepa decodificar (JPEG, PNG, WebP, HEIC en Android 9+).
 * - Reduce la imagen a [ladoMaximo] píxeles por lado antes de cargarla completa en memoria.
 * - Corrige la orientación EXIF (las fotos de cámara suelen guardarse giradas).
 * - Comprime a JPEG bajando la calidad hasta quedar por debajo de [bytesMaximos].
 */
object UtilidadesImagen {

    private const val TAG = "UtilidadesImagen"

    fun preparar(
        context: Context,
        uri: Uri,
        ladoMaximo: Int,
        bytesMaximos: Int = 1_500_000
    ): ImagenPreparada {
        val bitmap = try {
            decodificarEscalada(context, uri, ladoMaximo)
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo decodificar $uri", e)
            null
        } ?: throw ErrorLibris("No se pudo leer la imagen. Elige una foto en formato JPG, PNG o HEIC.")

        var calidad = 88
        var jpeg = comprimirJpeg(bitmap, calidad)
        while (jpeg.size > bytesMaximos && calidad > 50) {
            calidad -= 8
            jpeg = comprimirJpeg(bitmap, calidad)
        }
        return ImagenPreparada(bitmap, jpeg)
    }

    fun decodificarEscalada(context: Context, uri: Uri, ladoMaximo: Int): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder ya aplica la orientación EXIF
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
            val resolver = context.contentResolver
            val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, limites) }
            if (limites.outWidth <= 0 || limites.outHeight <= 0) return null
            var muestra = 1
            while (maxOf(limites.outWidth, limites.outHeight) / (muestra * 2) >= ladoMaximo) muestra *= 2
            val opciones = BitmapFactory.Options().apply { inSampleSize = muestra }
            val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opciones) }
                ?: return null
            val rotacion = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
            val escalada = escalarSiHaceFalta(bitmap, ladoMaximo)
            if (rotacion == 0) escalada
            else Bitmap.createBitmap(
                escalada, 0, 0, escalada.width, escalada.height,
                Matrix().apply { postRotate(rotacion.toFloat()) }, true
            )
        }
    }

    private fun escalarSiHaceFalta(bitmap: Bitmap, ladoMaximo: Int): Bitmap {
        val lado = maxOf(bitmap.width, bitmap.height)
        if (lado <= ladoMaximo) return bitmap
        val escala = ladoMaximo.toFloat() / lado
        return Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * escala).toInt(), (bitmap.height * escala).toInt(), true
        )
    }

    fun comprimirJpeg(bitmap: Bitmap, calidad: Int = 85): ByteArray =
        ByteArrayOutputStream().use { salida ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, calidad, salida)
            salida.toByteArray()
        }
}
