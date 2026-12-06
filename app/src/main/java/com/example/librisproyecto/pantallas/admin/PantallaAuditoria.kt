package com.example.librisproyecto.pantallas.admin

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.librisproyecto.R
import com.example.librisproyecto.componentes.mostrarMensaje
import com.example.librisproyecto.servicios.ServicioAdministracion
import com.example.librisproyecto.servicios.ServicioAuditoria
import com.example.librisproyecto.utilidades.mensajeDeError
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch

/** Resumen general de la base de datos (solo lectura), disponible solo para administradores. */
class PantallaAuditoria : AppCompatActivity() {

    private val servicio = ServicioAuditoria()
    private var ocupado = false

    private lateinit var tvAuditoria: TextView
    private lateinit var progreso: View
    private lateinit var btnActualizar: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.pantalla_auditoria)

        tvAuditoria = findViewById(R.id.tvAuditoria)
        progreso = findViewById(R.id.pbAuditoria)
        btnActualizar = findViewById(R.id.btnActualizarAuditoria)
        findViewById<View>(R.id.btnVolverAuditoria).setOnClickListener { finish() }
        btnActualizar.setOnClickListener { auditar() }

        verificarAcceso()
    }

    private fun verificarAcceso() {
        lifecycleScope.launch {
            val esAdmin = runCatching { ServicioAdministracion().esAdministrador() }.getOrDefault(false)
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
        btnActualizar.isEnabled = false
        lifecycleScope.launch {
            try {
                tvAuditoria.text = describir(servicio.auditar())
            } catch (e: Exception) {
                tvAuditoria.text = "No se pudo completar la auditoría: ${mensajeDeError(e)}"
            } finally {
                btnActualizar.isEnabled = true
                progreso.visibility = View.GONE
                ocupado = false
            }
        }
    }

    private fun describir(a: ServicioAuditoria.Auditoria): String = buildString {
        fun lista(items: List<String>) = if (items.isEmpty()) "" else ": " + items.take(5).joinToString(", ") +
            (if (items.size > 5) "…" else "")

        appendLine("LIBROS")
        appendLine("• En el catálogo: ${a.totalLibros}")
        appendLine("• Disponibles: ${a.librosDisponibles} · Prestados: ${a.totalLibros - a.librosDisponibles}")
        appendLine("• Sin ISBN: ${a.librosSinIsbn.size}${lista(a.librosSinIsbn)}")
        appendLine()
        appendLine("USUARIOS")
        appendLine("• Alumnos registrados: ${a.totalUsuarios}")
        appendLine("• Administradores: ${a.totalAdministradores}")
        appendLine("• Matrículas repetidas: ${a.matriculasRepetidas}")
        appendLine("• Sin índice para entrar con matrícula: ${a.usuariosSinIndiceMatricula}")
        appendLine()
        appendLine("SOLICITUDES")
        appendLine("• Total: ${a.totalSolicitudes}")
        a.pendientesPorTipo.forEach { (tipo, n) -> appendLine("• Pendientes de ${tipo.etiqueta.lowercase()}: $n") }
        appendLine("• Préstamos pendientes cuyo libro ya no existe: ${a.pendientesSinLibro.size}${lista(a.pendientesSinLibro)}")
        appendLine()
        appendLine("PRÉSTAMOS")
        appendLine("• En curso: ${a.prestamosActivos}")
        append("• Vencidos: ${a.prestamosVencidos.size}${lista(a.prestamosVencidos)}")
    }
}
