package com.example.librisproyecto

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.data.AuthRepository
import com.example.librisproyecto.data.ImagenPreparada
import com.example.librisproyecto.data.ImagenUtils
import com.example.librisproyecto.data.PerfilRepository
import com.example.librisproyecto.data.PerfilUsuario
import com.example.librisproyecto.data.Validaciones
import com.example.librisproyecto.data.mensajeDeError
import com.example.librisproyecto.ui.mostrarMensaje
import com.example.librisproyecto.ui.Seccion
import com.example.librisproyecto.ui.configurarNavegacion
import com.example.librisproyecto.ui.irASeccion
import com.example.librisproyecto.ui.SelectorImagen
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Perfil del alumno: foto (guardada en el dispositivo), datos, cambio de correo/contraseña y cierre de sesión. */
class ajustes : AppCompatActivity() {

    private val auth by lazy { AuthRepository(this) }
    private val perfilRepo by lazy { PerfilRepository(this) }

    private lateinit var ivFotoPerfil: ShapeableImageView
    private lateinit var pbFoto: View
    private var perfil: PerfilUsuario? = null
    private var guardandoFoto = false
    private var tieneFoto = false

    // Cámara o galería; la imagen elegida se muestra en vista previa antes de guardarla
    private val selector = SelectorImagen(this) { uri -> prepararVistaPrevia(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ajustes)
        selector.restaurarEstado(savedInstanceState)

        val usuario = auth.usuarioActual
        if (usuario == null) {
            irAlLogin(); return
        }

        ivFotoPerfil = findViewById(R.id.ivFotoPerfil)
        pbFoto = findViewById(R.id.pbFotoPerfil)

        configurarNavegacion(Seccion.CUENTA)
        val abrirSelector = View.OnClickListener { abrirSelectorFoto() }
        ivFotoPerfil.setOnClickListener(abrirSelector)
        findViewById<View>(R.id.btnCambiarFoto).setOnClickListener(abrirSelector)
        findViewById<View>(R.id.filaCorreo).setOnClickListener { dialogoCambiarCorreo() }
        findViewById<View>(R.id.filaContrasena).setOnClickListener { dialogoCambiarContrasena() }
        findViewById<View>(R.id.btnVerHistorial).setOnClickListener {
            irASeccion(Seccion.CUENTA, Seccion.SOLICITUDES)
        }
        findViewById<View>(R.id.btnCerrarSesion).setOnClickListener { confirmarCierreSesion() }

        auth.sesion.perfilEnCache()?.let { mostrarPerfil(it) }
        cargarFotoLocal(usuario.uid)
        cargarPerfil()
    }

    private fun cargarPerfil() {
        lifecycleScope.launch {
            try {
                val usuario = auth.recargarUsuario() ?: return@launch irAlLogin()
                val actualizado = auth.sincronizarPerfil(usuario)
                mostrarPerfil(actualizado)
            } catch (e: Exception) {
                mostrarMensaje(mensajeDeError(e), error = true)
            }
        }
    }

    private fun mostrarPerfil(p: PerfilUsuario) {
        perfil = p
        val texto = { valor: String, vacio: String -> valor.ifBlank { vacio } }
        findViewById<TextView>(R.id.tvNombrePerfil).text = texto(p.nombreCompleto, "Alumno")
        findViewById<TextView>(R.id.tvNombreCompletoPerfil).text = texto(p.nombreCompleto, "Sin nombre")
        findViewById<TextView>(R.id.tvMatriculaPerfil).text = texto(p.matricula, "Sin matrícula")
        findViewById<TextView>(R.id.tvCarreraPerfil).text = texto(p.carrera, "Sin carrera")
        findViewById<TextView>(R.id.tvUniversidadPerfil).text = texto(p.universidad, "Sin universidad")
        findViewById<TextView>(R.id.tvCorreoPerfil).text = texto(auth.usuarioActual?.email ?: p.correo, "Sin correo")
    }

    // ---------------- Foto de perfil (almacenamiento local) ----------------

    private fun cargarFotoLocal(uid: String) {
        lifecycleScope.launch {
            runCatching { perfilRepo.cargarFoto(uid) }.getOrNull()?.let(::mostrarFoto)
        }
    }

    private fun mostrarFoto(bitmap: Bitmap) {
        tieneFoto = true
        ivFotoPerfil.setImageBitmap(bitmap)
    }

    private fun mostrarAvatarPredeterminado() {
        tieneFoto = false
        ivFotoPerfil.setImageResource(R.drawable.ic_avatar_inset)
    }

    private fun abrirSelectorFoto() {
        if (guardandoFoto) return
        selector.mostrarOpciones(
            titulo = "Foto de perfil",
            alEliminar = if (tieneFoto) ({ confirmarEliminarFoto() }) else null
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        selector.guardarEstado(outState)
    }

    /** Decodifica, corrige orientación y comprime la imagen; luego pide confirmación. */
    private fun prepararVistaPrevia(uri: Uri) {
        guardandoFoto = true
        pbFoto.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val imagen = withContext(Dispatchers.Default) {
                    ImagenUtils.preparar(this@ajustes, uri, PerfilRepository.LADO_MAXIMO)
                }
                pbFoto.visibility = View.GONE
                guardandoFoto = false
                confirmarFoto(imagen)
            } catch (e: Exception) {
                pbFoto.visibility = View.GONE
                guardandoFoto = false
                mostrarMensaje(mensajeDeError(e), error = true)
            }
        }
    }

    private fun confirmarFoto(imagen: ImagenPreparada) {
        val vista = layoutInflater.inflate(R.layout.dialog_vista_previa_perfil, null)
        vista.findViewById<ShapeableImageView>(R.id.ivVistaPrevia).setImageBitmap(imagen.bitmap)
        MaterialAlertDialogBuilder(this)
            .setTitle("¿Usar esta foto?")
            .setView(vista)
            .setNegativeButton("Cancelar", null)
            .setNeutralButton("Elegir otra") { _, _ -> abrirSelectorFoto() }
            .setPositiveButton("Usar foto") { _, _ -> guardarFoto(imagen) }
            .show()
    }

    private fun guardarFoto(imagen: ImagenPreparada) {
        val uid = auth.usuarioActual?.uid ?: return irAlLogin()
        guardandoFoto = true
        lifecycleScope.launch {
            try {
                perfilRepo.guardarFoto(uid, imagen)
                mostrarFoto(imagen.bitmap)
                mostrarMensaje("Foto de perfil actualizada")
            } catch (e: Exception) {
                mostrarMensaje("No se pudo guardar la foto en el dispositivo. Revisa el espacio disponible.", error = true)
            } finally {
                guardandoFoto = false
            }
        }
    }

    private fun confirmarEliminarFoto() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Quitar foto de perfil")
            .setMessage("Se mostrará de nuevo el avatar predeterminado.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Quitar") { _, _ ->
                val uid = auth.usuarioActual?.uid ?: return@setPositiveButton irAlLogin()
                lifecycleScope.launch {
                    runCatching { perfilRepo.eliminarFoto(uid) }
                        .onSuccess { mostrarAvatarPredeterminado(); mostrarMensaje("Foto de perfil eliminada") }
                        .onFailure { mostrarMensaje("No se pudo eliminar la foto.", error = true) }
                }
            }
            .show()
    }

    // ---------------- Cambiar correo ----------------

    private fun dialogoCambiarCorreo() {
        val vista = layoutInflater.inflate(R.layout.dialog_cambiar_correo, null)
        val tilCorreo = vista.findViewById<TextInputLayout>(R.id.tilNuevoCorreo)
        val etCorreo = vista.findViewById<TextInputEditText>(R.id.etNuevoCorreo)
        val tilContrasena = vista.findViewById<TextInputLayout>(R.id.tilContrasenaActualCorreo)
        val etContrasena = vista.findViewById<TextInputEditText>(R.id.etContrasenaActualCorreo)

        mostrarDialogoConValidacion("Cambiar correo", vista, "Enviar enlace") { dialogo ->
            val correo = etCorreo.text?.toString()?.trim().orEmpty()
            val contrasena = etContrasena.text?.toString().orEmpty()
            tilCorreo.error = if (Validaciones.esCorreo(correo)) null else "Escribe un correo válido"
            tilContrasena.error = if (contrasena.isNotEmpty()) null else "Escribe tu contraseña actual"
            if (tilCorreo.error != null || tilContrasena.error != null) return@mostrarDialogoConValidacion

            bloquearDialogo(dialogo, true)
            lifecycleScope.launch {
                try {
                    auth.cambiarCorreo(correo, contrasena)
                    dialogo.dismiss()
                    MaterialAlertDialogBuilder(this@ajustes)
                        .setIcon(R.drawable.ic_email)
                        .setTitle("Revisa tu correo")
                        .setMessage(
                            "Enviamos un enlace de verificación a $correo. Tu correo se actualizará " +
                                "cuando abras ese enlace; después vuelve a esta pantalla para verlo reflejado."
                        )
                        .setPositiveButton("Entendido", null)
                        .show()
                } catch (e: Exception) {
                    bloquearDialogo(dialogo, false)
                    val mensaje = mensajeDeError(e)
                    if (mensaje.contains("correo", true)) tilCorreo.error = mensaje else tilContrasena.error = mensaje
                }
            }
        }
    }

    // ---------------- Cambiar contraseña ----------------

    private fun dialogoCambiarContrasena() {
        val vista = layoutInflater.inflate(R.layout.dialog_cambiar_contrasena, null)
        val tilActual = vista.findViewById<TextInputLayout>(R.id.tilContrasenaActual)
        val tilNueva = vista.findViewById<TextInputLayout>(R.id.tilNuevaContrasena)
        val tilConfirmar = vista.findViewById<TextInputLayout>(R.id.tilConfirmarContrasena)
        val texto = { til: TextInputLayout -> til.editText?.text?.toString().orEmpty() }

        mostrarDialogoConValidacion("Cambiar contraseña", vista, "Guardar") { dialogo ->
            val actual = texto(tilActual)
            val nueva = texto(tilNueva)
            tilActual.error = if (actual.isNotEmpty()) null else "Escribe tu contraseña actual"
            tilNueva.error = when {
                !Validaciones.contrasenaValida(nueva) -> "Mínimo 6 caracteres"
                nueva == actual -> "Debe ser diferente a la actual"
                else -> null
            }
            tilConfirmar.error = if (texto(tilConfirmar) == nueva) null else "Las contraseñas no coinciden"
            if (listOf(tilActual, tilNueva, tilConfirmar).any { it.error != null }) return@mostrarDialogoConValidacion

            bloquearDialogo(dialogo, true)
            lifecycleScope.launch {
                try {
                    auth.cambiarContrasena(actual, nueva)
                    dialogo.dismiss()
                    mostrarMensaje("Contraseña actualizada correctamente")
                } catch (e: Exception) {
                    bloquearDialogo(dialogo, false)
                    val mensaje = mensajeDeError(e)
                    if (mensaje.contains("débil", true)) tilNueva.error = mensaje else tilActual.error = mensaje
                }
            }
        }
    }

    /** Diálogo que no se cierra al pulsar el botón principal hasta que la validación pasa. */
    private fun mostrarDialogoConValidacion(
        titulo: String,
        vista: View,
        textoAccion: String,
        alConfirmar: (AlertDialog) -> Unit
    ) {
        val dialogo = MaterialAlertDialogBuilder(this)
            .setTitle(titulo)
            .setView(vista)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton(textoAccion, null)
            .create()
        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { alConfirmar(dialogo) }
        }
        dialogo.show()
    }

    private fun bloquearDialogo(dialogo: AlertDialog, bloqueado: Boolean) {
        dialogo.setCancelable(!bloqueado)
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            if (bloqueado) {
                if (tag == null) tag = text
                text = "Procesando…"
            } else {
                (tag as? CharSequence)?.let { text = it }
                tag = null
            }
            isEnabled = !bloqueado
        }
        dialogo.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = !bloqueado
    }

    // ---------------- Cerrar sesión ----------------

    private fun confirmarCierreSesion() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Cerrar sesión")
            .setMessage("¿Quieres cerrar tu sesión en este dispositivo?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Cerrar sesión") { _, _ ->
                auth.cerrarSesion()
                irAlLogin()
            }
            .show()
    }

    private fun irAlLogin() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
