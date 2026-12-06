package com.example.librisproyecto.componentes

import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.example.librisproyecto.R
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.io.File

/**
 * Permite elegir una fotografía con la cámara o desde la galería usando los mecanismos nativos:
 *
 * - Cámara: `ActivityResultContracts.TakePicture` guarda la foto a resolución completa en un
 *   archivo temporal compartido mediante FileProvider. No requiere el permiso CAMERA porque la
 *   foto la toma la app de cámara del sistema.
 * - Galería: Photo Picker de Android (`PickVisualMedia`), sin permisos de almacenamiento.
 *
 * Debe crearse durante la inicialización de la Activity (como propiedad), porque registra los
 * contratos de resultado. El valor de [alElegir] recibe la Uri de la imagen elegida.
 */
class SelectorImagen(
    private val activity: AppCompatActivity,
    private val alElegir: (Uri) -> Unit
) {
    private var uriCamara: Uri? = null

    private val tomarFoto = activity.registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = uriCamara
        if (ok && uri != null) alElegir(uri)
    }

    private val elegirDeGaleria = activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) alElegir(uri)
    }

    /**
     * Muestra las opciones. Si [alEliminar] no es nulo se agrega "Quitar fotografía".
     */
    fun mostrarOpciones(titulo: String, alEliminar: (() -> Unit)? = null) {
        val hoja = BottomSheetDialog(activity)
        val vista = activity.layoutInflater.inflate(R.layout.hoja_selector_imagen, null)
        hoja.setContentView(vista)
        vista.findViewById<TextView>(R.id.tvTituloSelector).text = titulo
        vista.findViewById<View>(R.id.opcionCamara).setOnClickListener { hoja.dismiss(); abrirCamara() }
        vista.findViewById<View>(R.id.opcionGaleria).setOnClickListener { hoja.dismiss(); abrirGaleria() }
        vista.findViewById<View>(R.id.opcionEliminar).apply {
            visibility = if (alEliminar != null) View.VISIBLE else View.GONE
            setOnClickListener { hoja.dismiss(); alEliminar?.invoke() }
        }
        hoja.show()
    }

    fun abrirCamara() {
        try {
            val carpeta = File(activity.cacheDir, "camara").apply { mkdirs() }
            // Se borran capturas anteriores: ya se procesaron
            carpeta.listFiles()?.forEach { it.delete() }
            val archivo = File(carpeta, "foto_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.archivos", archivo)
            uriCamara = uri
            tomarFoto.launch(uri)
        } catch (e: ActivityNotFoundException) {
            activity.mostrarMensaje("No se encontró una aplicación de cámara en el dispositivo.", error = true)
        } catch (e: Exception) {
            Log.e("SelectorImagen", "No se pudo abrir la cámara", e)
            activity.mostrarMensaje("No se pudo abrir la cámara.", error = true)
        }
    }

    fun abrirGaleria() {
        try {
            elegirDeGaleria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (e: ActivityNotFoundException) {
            activity.mostrarMensaje("No se encontró una galería de fotos en el dispositivo.", error = true)
        }
    }

    /** La app de cámara puede hacer que Android recree la Activity: se conserva la Uri pendiente. */
    fun guardarEstado(estado: Bundle) {
        uriCamara?.let { estado.putParcelable(CLAVE_URI, it) }
    }

    fun restaurarEstado(estado: Bundle?) {
        @Suppress("DEPRECATION")
        uriCamara = estado?.getParcelable(CLAVE_URI)
    }

    private companion object {
        const val CLAVE_URI = "selector_imagen_uri_camara"
    }
}
