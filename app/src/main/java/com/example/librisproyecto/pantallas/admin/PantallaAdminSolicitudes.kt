package com.example.librisproyecto.pantallas.admin

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.componentes.Seccion
import com.example.librisproyecto.componentes.configurarNavegacion
import com.example.librisproyecto.componentes.irASeccion
import com.example.librisproyecto.componentes.mostrarMensaje
import com.example.librisproyecto.componentes.vincularTarjetaSolicitud
import com.example.librisproyecto.modelos.EstadoSolicitud
import com.example.librisproyecto.modelos.Solicitud
import com.example.librisproyecto.servicios.ServicioAdministracion
import com.example.librisproyecto.utilidades.AdministradorSesion
import com.example.librisproyecto.utilidades.mensajeDeError
import com.google.android.material.chip.ChipGroup
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

/**
 * Panel de administración: todas las solicitudes en tiempo real, filtradas por estado.
 * El acceso se verifica con el servidor al abrir; además, las reglas de Firestore rechazan
 * la lectura de solicitudes ajenas a cualquier cuenta que no sea administradora.
 */
class PantallaAdminSolicitudes : AppCompatActivity() {

    private val servicio = ServicioAdministracion()
    private var escucha: ListenerRegistration? = null
    private var solicitudes: List<Solicitud> = emptyList()
    private var filtro: EstadoSolicitud? = EstadoSolicitud.PENDIENTE
    private var cargado = false
    private var autorizado = false

    private lateinit var contenedor: LinearLayout
    private lateinit var estadoVacio: View
    private lateinit var tvEstadoVacio: TextView
    private lateinit var tvResumen: TextView
    private lateinit var progreso: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_admin_solicitudes)

        contenedor = findViewById(R.id.contenedorAdmin)
        estadoVacio = findViewById(R.id.estadoVacioAdmin)
        tvEstadoVacio = findViewById(R.id.tvEstadoVacioAdmin)
        tvResumen = findViewById(R.id.tvResumenAdmin)
        progreso = findViewById(R.id.pbAdmin)
        configurarNavegacion(Seccion.ADMIN)

        findViewById<View>(R.id.btnAuditoria).setOnClickListener {
            startActivity(Intent(this, PantallaAuditoria::class.java))
        }
        findViewById<ChipGroup>(R.id.grupoFiltrosAdmin).setOnCheckedStateChangeListener { _, ids ->
            filtro = when (ids.firstOrNull()) {
                R.id.chipAdminPendientes -> EstadoSolicitud.PENDIENTE
                R.id.chipAdminAprobadas -> EstadoSolicitud.APROBADA
                R.id.chipAdminRechazadas -> EstadoSolicitud.RECHAZADA
                R.id.chipAdminCanceladas -> EstadoSolicitud.CANCELADA
                R.id.chipAdminCompletadas -> EstadoSolicitud.COMPLETADA
                else -> null
            }
            if (cargado) mostrarSolicitudes()
        }
        verificarAcceso()
    }

    private fun verificarAcceso() {
        lifecycleScope.launch {
            val esAdmin = runCatching { servicio.esAdministrador() }.getOrElse {
                mostrarMensaje(mensajeDeError(it), error = true); false
            }
            AdministradorSesion(this@PantallaAdminSolicitudes).esAdministrador = esAdmin
            if (!esAdmin) {
                mostrarMensaje("Tu cuenta no tiene permisos de administrador.", error = true)
                irASeccion(Seccion.ADMIN, Seccion.INICIO)
                return@launch
            }
            autorizado = true
            escuchar()
        }
    }

    override fun onStart() {
        super.onStart()
        if (autorizado && escucha == null) escuchar()
    }

    override fun onStop() {
        super.onStop()
        escucha?.remove()
        escucha = null
    }

    private fun escuchar() {
        escucha = servicio.escucharSolicitudes(
            alCambiar = { lista ->
                solicitudes = lista
                cargado = true
                progreso.visibility = View.GONE
                mostrarSolicitudes()
            },
            alFallar = { e ->
                progreso.visibility = View.GONE
                tvEstadoVacio.text = mensajeDeError(e)
                estadoVacio.visibility = View.VISIBLE
            }
        )
    }

    private fun mostrarSolicitudes() {
        val pendientes = solicitudes.count { it.estado == EstadoSolicitud.PENDIENTE }
        tvResumen.text = "${solicitudes.size} solicitudes en total · $pendientes pendientes"

        val visibles = filtro?.let { f -> solicitudes.filter { it.estado == f } } ?: solicitudes
        // Las pendientes se atienden en orden de llegada (la más antigua primero)
        val ordenadas = if (filtro == EstadoSolicitud.PENDIENTE) visibles.reversed() else visibles
        contenedor.removeAllViews()
        if (ordenadas.isEmpty()) {
            tvEstadoVacio.text = if (filtro == null) "Todavía no hay solicitudes."
            else "No hay solicitudes con estado \"${filtro?.etiqueta?.lowercase()}\"."
            estadoVacio.visibility = View.VISIBLE
            return
        }
        estadoVacio.visibility = View.GONE
        ordenadas.forEach { solicitud ->
            val vista = layoutInflater.inflate(R.layout.tarjeta_solicitud, contenedor, false)
            vincularTarjetaSolicitud(vista, solicitud, mostrarSolicitante = true)
            vista.setBackgroundResource(R.drawable.bg_card_clickable)
            vista.setOnClickListener {
                startActivity(
                    Intent(this, PantallaAdminDetalle::class.java)
                        .putExtra(PantallaAdminDetalle.EXTRA_ID, solicitud.id)
                )
            }
            contenedor.addView(vista)
        }
    }
}
