package com.example.librisproyecto

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.data.AdminSolicitudesService
import com.example.librisproyecto.data.AuthRepository
import com.example.librisproyecto.data.EstadoSolicitud
import com.example.librisproyecto.data.SolicitudesRepository
import com.example.librisproyecto.ui.RecordatoriosPrestamo
import com.example.librisproyecto.ui.Seccion
import com.example.librisproyecto.ui.actualizarOpcionAdmin
import com.example.librisproyecto.ui.animarEntrada
import com.example.librisproyecto.ui.configurarNavegacion
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

class menu : AppCompatActivity() {

    private val auth by lazy { AuthRepository(this) }
    private val solicitudes by lazy { SolicitudesRepository(this) }
    private val escuchas = mutableListOf<ListenerRegistration>()

    private val pedirPermisoNotificaciones =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_menu)

        if (auth.usuarioActual == null) {
            irAlLogin(); return
        }

        val primerNombre = auth.sesion.perfilEnCache()?.primerNombre.orEmpty()
        if (primerNombre.isNotBlank()) {
            findViewById<TextView>(R.id.tvBienvenidaMenu).text = "Hola, $primerNombre"
        }

        configurarNavegacion(Seccion.INICIO)
        findViewById<View>(R.id.btnSalir).setOnClickListener { confirmarCierreSesion() }
        abrirAlPulsar(R.id.btnCatalogo, activity_catalogolibros::class.java)
        abrirAlPulsar(R.id.btnRealizarMovimiento, activity_realizarmovimiento::class.java)
        abrirAlPulsar(R.id.btnTransacciones, transacciones::class.java)
        abrirAlPulsar(R.id.btnSolicitudes, historial::class.java)
        abrirAlPulsar(R.id.btnAjustes, ajustes::class.java)

        if (savedInstanceState == null) {
            findViewById<View>(R.id.tarjetaLema).animarEntrada(0)
            findViewById<ViewGroup>(R.id.contenedorOpcionesMenu).children
                .forEachIndexed { i, opcion -> opcion.animarEntrada(80L + i * 60L) }
        }

        RecordatoriosPrestamo.crearCanal(this)
        solicitarPermisoNotificaciones()
    }

    override fun onStart() {
        super.onStart()
        if (auth.usuarioActual == null) return
        actualizarRolAdministrador()
        val badge = findViewById<TextView>(R.id.tvPendientesMenu)
        escuchas += solicitudes.escucharMisSolicitudes(
            alCambiar = { lista ->
                val pendientes = lista.count { it.estado == EstadoSolicitud.PENDIENTE }
                badge.visibility = if (pendientes > 0) View.VISIBLE else View.GONE
                badge.text = if (pendientes == 1) "1 pendiente" else "$pendientes pendientes"
            },
            alFallar = { badge.visibility = View.GONE }
        )
        escuchas += solicitudes.escucharPrestamosActivos(
            alCambiar = { prestamos -> RecordatoriosPrestamo.verificar(this, prestamos) },
            alFallar = { }
        )
    }

    override fun onStop() {
        super.onStop()
        escuchas.forEach { it.remove() }
        escuchas.clear()
    }

    /**
     * Consulta el rol en el servidor (custom claim o documento en `administradores`) y muestra u
     * oculta la sección de administración. El valor guardado solo decide qué se ve: las reglas de
     * Firebase vuelven a validar el rol en cada operación administrativa.
     */
    private fun actualizarRolAdministrador() {
        actualizarOpcionAdmin()
        lifecycleScope.launch {
            val esAdmin = runCatching { AdminSolicitudesService().esAdministrador() }.getOrNull() ?: return@launch
            auth.sesion.esAdministrador = esAdmin
            actualizarOpcionAdmin()
        }
    }

    private fun abrirAlPulsar(id: Int, destino: Class<*>) {
        findViewById<View>(id).setOnClickListener { startActivity(Intent(this, destino)) }
    }

    private fun solicitarPermisoNotificaciones() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pedirPermisoNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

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
