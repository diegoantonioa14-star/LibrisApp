package com.example.librisproyecto.admin

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.data.AdminSolicitudesService
import com.example.librisproyecto.data.MantenimientoDatos
import com.example.librisproyecto.data.mensajeDeError
import com.example.librisproyecto.ui.mostrarCarga
import com.example.librisproyecto.ui.mostrarMensaje
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * Auditoría de la base de datos y migración desde la estructura anterior. Los pasos que borran
 * datos piden confirmación explícita y, además, [MantenimientoDatos] se niega a ejecutarlos si
 * la auditoría encuentra información sin migrar.
 */
class MantenimientoActivity : AppCompatActivity() {

    private val datos = MantenimientoDatos()
    private var auditoria: MantenimientoDatos.Auditoria? = null
    private var ocupado = false

    private lateinit var tvAuditoria: TextView
    private lateinit var progreso: View
    private lateinit var botones: List<MaterialButton>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mantenimiento)

        tvAuditoria = findViewById(R.id.tvAuditoria)
        progreso = findViewById(R.id.pbAuditoria)
        findViewById<View>(R.id.btnVolverMantenimiento).setOnClickListener { finish() }

        val btnActualizar = findViewById<MaterialButton>(R.id.btnActualizarAuditoria)
        val btnDisponibilidad = findViewById<MaterialButton>(R.id.btnMigrarDisponibilidad)
        val btnBloqueos = findViewById<MaterialButton>(R.id.btnMigrarBloqueos)
        val btnEstado = findViewById<MaterialButton>(R.id.btnEliminarEstado)
        val btnEliminarBloqueos = findViewById<MaterialButton>(R.id.btnEliminarBloqueos)
        botones = listOf(btnActualizar, btnDisponibilidad, btnBloqueos, btnEstado, btnEliminarBloqueos)

        btnActualizar.setOnClickListener { auditar() }
        btnDisponibilidad.setOnClickListener {
            ejecutar(btnDisponibilidad, "Libros actualizados") { datos.migrarDisponibilidad() }
        }
        btnBloqueos.setOnClickListener {
            ejecutar(btnBloqueos, "Bloqueos migrados") { datos.migrarBloqueos() }
        }
        btnEstado.setOnClickListener {
            confirmarDestructivo(
                "Eliminar el campo «estado»",
                "Se borrará el campo de texto «estado» de ${auditoria?.librosConCampoEstado ?: "los"} libros. " +
                    "La disponibilidad quedará solo en el campo booleano «disponible». Esta acción no se puede deshacer."
            ) { ejecutar(btnEstado, "Campos eliminados") { datos.eliminarCampoEstado() } }
        }
        btnEliminarBloqueos.setOnClickListener {
            confirmarDestructivo(
                "Eliminar solicitudesPendientes",
                "Se borrarán ${auditoria?.bloqueosLegados ?: "los"} documentos de la colección «solicitudesPendientes». " +
                    "Las solicitudes en sí no se tocan. Esta acción no se puede deshacer."
            ) { ejecutar(btnEliminarBloqueos, "Documentos eliminados") { datos.eliminarBloqueosLegados() } }
        }

        verificarAcceso()
    }

    private fun verificarAcceso() {
        lifecycleScope.launch {
            val esAdmin = runCatching { AdminSolicitudesService().esAdministrador() }.getOrDefault(false)
            if (!esAdmin) {
                mostrarMensaje("Tu cuenta no tiene permisos de administrador.", error = true)
                finish()
            } else auditar()
        }
    }

    private fun auditar() {
        if (ocupado) return
        ocupado = true
        progreso.visibility = View.VISIBLE
        botones.forEach { it.isEnabled = false }
        lifecycleScope.launch {
            try {
                val a = datos.auditar()
                auditoria = a
                tvAuditoria.text = describir(a)
                botones[1].isEnabled = !a.disponibilidadMigrada
                botones[2].isEnabled = !a.bloqueosMigrados
                botones[3].isEnabled = a.disponibilidadMigrada && a.librosConCampoEstado > 0
                botones[4].isEnabled = a.bloqueosMigrados && a.bloqueosLegados > 0
            } catch (e: Exception) {
                tvAuditoria.text = "No se pudo completar la auditoría: ${mensajeDeError(e)}"
            } finally {
                botones[0].isEnabled = true
                progreso.visibility = View.GONE
                ocupado = false
            }
        }
    }

    private fun describir(a: MantenimientoDatos.Auditoria): String = buildString {
        fun lista(items: List<String>) = if (items.isEmpty()) "" else ": " + items.take(5).joinToString(", ") +
            (if (items.size > 5) "…" else "")

        appendLine("Libros en el catálogo: ${a.totalLibros}")
        appendLine("• Sin campo «disponible»: ${a.librosSinBooleano.size}${lista(a.librosSinBooleano)}")
        appendLine("• Con «estado» contradictorio: ${a.librosInconsistentes.size}${lista(a.librosInconsistentes)}")
        appendLine("• Aún con el campo «estado»: ${a.librosConCampoEstado}")
        appendLine("• Sin ISBN: ${a.librosSinIsbn.size}${lista(a.librosSinIsbn)}")
        appendLine()
        appendLine("Colección solicitudesPendientes: ${a.bloqueosLegados} documentos")
        appendLine("• Por migrar a las cuentas: ${a.bloqueosPorMigrar}")
        appendLine("• Préstamos pendientes cuyo libro ya no existe: ${a.solicitudesPendientesSinLibro.size}" +
            lista(a.solicitudesPendientesSinLibro))
        appendLine()
        appendLine("Préstamos «Activo» en movimientos (versión anterior): ${a.prestamosLegadosActivos.size}" +
            lista(a.prestamosLegadosActivos))
        appendLine("Matrículas repetidas entre usuarios: ${a.matriculasDuplicadas}")
        append("Usuarios sin índice en «matriculas»: ${a.usuariosSinIndiceMatricula}")
    }

    private fun confirmarDestructivo(titulo: String, mensaje: String, accion: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(titulo)
            .setMessage(mensaje)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Eliminar") { _, _ -> accion() }
            .show()
    }

    private fun ejecutar(boton: MaterialButton, exito: String, accion: suspend () -> Int) {
        if (ocupado) return
        ocupado = true
        botones.forEach { it.isEnabled = false }
        boton.mostrarCarga(true)
        lifecycleScope.launch {
            try {
                val n = accion()
                mostrarMensaje("$exito: $n")
            } catch (e: Exception) {
                mostrarMensaje(mensajeDeError(e), error = true)
            } finally {
                boton.mostrarCarga(false)
                ocupado = false
                auditar()
            }
        }
    }
}
