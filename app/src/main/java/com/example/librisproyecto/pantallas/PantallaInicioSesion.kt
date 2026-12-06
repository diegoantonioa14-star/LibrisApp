package com.example.librisproyecto.pantallas

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.componentes.animarEntrada
import com.example.librisproyecto.componentes.mostrarCarga
import com.example.librisproyecto.componentes.mostrarExito
import com.example.librisproyecto.componentes.mostrarMensaje
import com.example.librisproyecto.servicios.ServicioAutenticacion
import com.example.librisproyecto.utilidades.Validaciones
import com.example.librisproyecto.utilidades.mensajeDeError
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

/** Inicio de sesión con matrícula o correo y contraseña (Firebase Authentication). */
class PantallaInicioSesion : AppCompatActivity() {

    private val autenticacion by lazy { ServicioAutenticacion(this) }

    private lateinit var tilIdentificador: TextInputLayout
    private lateinit var tilContrasena: TextInputLayout
    private lateinit var etIdentificador: TextInputEditText
    private lateinit var etContrasena: TextInputEditText
    private lateinit var cbRecordar: MaterialCheckBox
    private lateinit var btnIngresar: MaterialButton

    // Evita lanzar dos inicios de sesión o dos transiciones al pulsar repetidamente
    private var ingresando = false

    private val abrirRegistro =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
            val correo = resultado.data?.getStringExtra(PantallaRegistro.EXTRA_CORREO)
            if (resultado.resultCode == RESULT_OK && !correo.isNullOrBlank()) {
                etIdentificador.setText(correo)
                etContrasena.requestFocus()
                mostrarMensaje("Cuenta creada. Inicia sesión con tu contraseña.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_inicio_sesion)

        tilIdentificador = findViewById(R.id.tilIdentificador)
        tilContrasena = findViewById(R.id.tilContrasena)
        etIdentificador = findViewById(R.id.etMatriculaLogin)
        etContrasena = findViewById(R.id.etContrasenaLogin)
        cbRecordar = findViewById(R.id.cbRecordarSesion)
        btnIngresar = findViewById(R.id.btnIngresar)

        if (savedInstanceState == null) animarPantalla()

        btnIngresar.setOnClickListener { intentarIngresar() }
        etContrasena.setOnEditorActionListener { _, accion, _ ->
            if (accion == EditorInfo.IME_ACTION_DONE) { intentarIngresar(); true } else false
        }
        etIdentificador.setOnFocusChangeListener { _, _ -> tilIdentificador.error = null }
        etContrasena.setOnFocusChangeListener { _, _ -> tilContrasena.error = null }

        findViewById<TextView>(R.id.tvOlvideContrasena).setOnClickListener { recuperarContrasena() }
        findViewById<TextView>(R.id.tvIrRegistro).setOnClickListener {
            abrirRegistro.launch(Intent(this, PantallaRegistro::class.java))
        }
    }

    private fun animarPantalla() {
        val logo = findViewById<View>(R.id.contenedorLogo)
        logo.scaleX = 0.85f
        logo.scaleY = 0.85f
        logo.alpha = 0f
        logo.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(500).start()
        findViewById<View>(R.id.tilIdentificador).animarEntrada(120)
        findViewById<View>(R.id.tilContrasena).animarEntrada(180)
        btnIngresar.animarEntrada(240)
    }

    private fun intentarIngresar() {
        if (ingresando) return
        val identificador = etIdentificador.text?.toString()?.trim().orEmpty()
        val contrasena = etContrasena.text?.toString().orEmpty()
        tilIdentificador.error = null
        tilContrasena.error = null

        var valido = true
        if (identificador.isEmpty()) {
            tilIdentificador.error = "Escribe tu matrícula o tu correo"
            valido = false
        } else if (!Validaciones.esCorreo(identificador) && !Validaciones.esMatricula(identificador)) {
            tilIdentificador.error = "Formato de matrícula o correo no válido"
            valido = false
        }
        if (contrasena.isEmpty()) {
            tilContrasena.error = "Escribe tu contraseña"
            valido = false
        }
        if (!valido) return

        ocultarTeclado()
        ingresando = true
        btnIngresar.mostrarCarga(true, "Verificando…")
        lifecycleScope.launch {
            try {
                val perfil = autenticacion.iniciarSesion(identificador, contrasena, cbRecordar.isChecked)
                val saludo = perfil.primerNombre.let { if (it.isBlank()) "¡Bienvenido!" else "¡Bienvenido, $it!" }
                mostrarExito(saludo, "Trasladándote al menú principal…") {
                    startActivity(Intent(this@PantallaInicioSesion, PantallaInicio::class.java))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(R.anim.aparecer, R.anim.desaparecer)
                    finish()
                }
            } catch (e: Exception) {
                ingresando = false
                btnIngresar.mostrarCarga(false)
                val mensaje = mensajeDeError(e)
                if (mensaje.contains("matrícula", ignoreCase = true)) tilIdentificador.error = mensaje
                else tilContrasena.error = mensaje
            }
        }
    }

    private fun recuperarContrasena() {
        val identificador = etIdentificador.text?.toString()?.trim().orEmpty()
        if (identificador.isEmpty()) {
            tilIdentificador.error = "Escribe tu matrícula o correo para recuperar tu contraseña"
            etIdentificador.requestFocus()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Restablecer contraseña")
            .setMessage("Te enviaremos un enlace al correo asociado a \"$identificador\" para crear una contraseña nueva.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Enviar enlace") { _, _ ->
                lifecycleScope.launch {
                    try {
                        val correo = autenticacion.enviarRestablecimiento(identificador)
                        mostrarMensaje("Enlace enviado a ${ocultarCorreo(correo)}. Revisa tu bandeja de entrada.")
                    } catch (e: Exception) {
                        mostrarMensaje(mensajeDeError(e), error = true)
                    }
                }
            }
            .show()
    }

    /** Muestra solo parte del correo para no revelarlo completo a quien solo conoce la matrícula. */
    private fun ocultarCorreo(correo: String): String {
        val usuario = correo.substringBefore("@")
        val dominio = correo.substringAfter("@", "")
        val visible = usuario.take(2)
        return "$visible${"•".repeat((usuario.length - 2).coerceAtLeast(1))}@$dominio"
    }

    private fun ocultarTeclado() {
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(etContrasena.windowToken, 0)
    }
}
