package com.example.librisproyecto

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.data.AuthRepository
import com.example.librisproyecto.data.DatosRegistro
import com.example.librisproyecto.data.Validaciones
import com.example.librisproyecto.data.mensajeDeError
import com.example.librisproyecto.ui.mostrarCarga
import com.example.librisproyecto.ui.mostrarExito
import com.example.librisproyecto.ui.mostrarMensaje
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

class registrodenuevacuenta : AppCompatActivity() {

    private val auth by lazy { AuthRepository(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_registrodenuevacuenta)

        val campos = mapOf(
            "nombre" to findViewById<EditText>(R.id.etNombreReg),
            "apellido" to findViewById<EditText>(R.id.etApellidoReg),
            "matricula" to findViewById<EditText>(R.id.etMatriculaReg),
            "carrera" to findViewById<EditText>(R.id.etCarreraReg),
            "universidad" to findViewById<EditText>(R.id.etUniversidadReg),
            "correo" to findViewById<EditText>(R.id.etCorreoReg),
            "contrasena" to findViewById<EditText>(R.id.etContrasenaReg),
            "confirmar" to findViewById<EditText>(R.id.etConfirmarReg)
        )
        val btnRegistrarse = findViewById<MaterialButton>(R.id.btnRegistrarse)

        findViewById<View?>(R.id.btnVolverRegistro)?.setOnClickListener { finish() }
        campos.values.forEach { et -> et.setOnFocusChangeListener { _, _ -> layoutDe(et)?.error = null } }

        btnRegistrarse.setOnClickListener {
            val valor = { clave: String -> campos.getValue(clave).text.toString().trim() }
            campos.values.forEach { layoutDe(it)?.error = null }

            val errores = buildMap {
                listOf("nombre", "apellido", "matricula", "carrera", "universidad", "correo").forEach {
                    if (valor(it).isEmpty()) put(it, "Campo obligatorio")
                }
                if (valor("matricula").isNotEmpty() && !Validaciones.esMatricula(valor("matricula"))) {
                    put("matricula", "Solo letras, números y guiones (4 a 20)")
                }
                if (valor("correo").isNotEmpty() && !Validaciones.esCorreo(valor("correo"))) {
                    put("correo", "Correo no válido")
                }
                val contrasena = campos.getValue("contrasena").text.toString()
                if (!Validaciones.contrasenaValida(contrasena)) put("contrasena", "Mínimo 6 caracteres")
                if (campos.getValue("confirmar").text.toString() != contrasena) {
                    put("confirmar", "Las contraseñas no coinciden")
                }
            }
            if (errores.isNotEmpty()) {
                errores.forEach { (clave, mensaje) -> layoutDe(campos.getValue(clave))?.error = mensaje }
                campos.getValue(errores.keys.first()).requestFocus()
                return@setOnClickListener
            }

            val datos = DatosRegistro(
                nombre = valor("nombre"),
                apellido = valor("apellido"),
                matricula = valor("matricula"),
                carrera = valor("carrera"),
                universidad = valor("universidad"),
                correo = valor("correo"),
                contrasena = campos.getValue("contrasena").text.toString()
            )

            btnRegistrarse.mostrarCarga(true, "Creando cuenta…")
            lifecycleScope.launch {
                try {
                    auth.registrar(datos)
                    mostrarExito("¡Cuenta creada!", "Bienvenido a Libris, ${datos.nombre}.\nYa puedes iniciar sesión.") {
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_CORREO, datos.correo))
                        finish()
                    }
                } catch (e: Exception) {
                    btnRegistrarse.mostrarCarga(false)
                    val mensaje = mensajeDeError(e)
                    when {
                        mensaje.contains("matrícula", true) -> layoutDe(campos.getValue("matricula"))?.error = mensaje
                        mensaje.contains("correo", true) -> layoutDe(campos.getValue("correo"))?.error = mensaje
                        else -> mostrarMensaje(mensaje, error = true)
                    }
                }
            }
        }
    }

    /** TextInputLayout que contiene al campo (el padre directo es un FrameLayout interno). */
    private fun layoutDe(campo: EditText): TextInputLayout? {
        var padre = campo.parent
        while (padre != null && padre !is TextInputLayout) padre = padre.parent
        return padre as? TextInputLayout
    }

    companion object {
        const val EXTRA_CORREO = "correo_registrado"
    }
}
