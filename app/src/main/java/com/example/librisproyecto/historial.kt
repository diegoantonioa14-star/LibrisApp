package com.example.librisproyecto

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.firestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class historial : AppCompatActivity() {

    private val db by lazy { Firebase.firestore }
    private val auth by lazy { Firebase.auth }

    private val CHANNEL_ID = "libris_recordatorios_prestamos"
    private val DIAS_PLAZO_PRESTAMO = 6L

    private val pedirPermisoNotificacionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Si el usuario acepta, las siguientes verificaciones ya mostrarán notificaciones
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_historial)

        crearCanalNotificaciones()
        solicitarPermisoNotificacionesSiAplica()

        val btnSalir = findViewById<ImageView?>(R.id.btnSalirHistorial)
        btnSalir?.setOnClickListener {
            finish()
        }

        cargarHistorialAlumno()
    }

    private fun cargarHistorialAlumno() {
        val prefs = getSharedPreferences("LibrisSession", Context.MODE_PRIVATE)
        val uid = prefs.getString("uid", null)?.trim().orEmpty().ifEmpty {
            auth.currentUser?.uid.orEmpty()
        }
        val matricula = prefs.getString("matricula", "")?.trim().orEmpty()
        val correo = prefs.getString("correo", "")?.trim().orEmpty()

        val contenedor = obtenerOcrearContenedorHistorial()

        if (uid.isEmpty() && matricula.isEmpty() && correo.isEmpty()) {
            mostrarMensajeEstado(contenedor, "Inicia sesión para ver tus préstamos y donaciones.")
            return
        }

        mostrarMensajeEstado(contenedor, "Cargando movimientos...")

        val consulta = when {
            uid.isNotEmpty() -> db.collection("movimientos").whereEqualTo("uid", uid)
            matricula.isNotEmpty() -> db.collection("movimientos").whereEqualTo("matricula", matricula)
            else -> db.collection("movimientos").whereEqualTo("correo", correo)
        }

        consulta.get()
            .addOnSuccessListener { snapshot ->
                val docsOrdenados = snapshot.documents.sortedByDescending { doc ->
                    doc.getTimestamp("fechaRegistro")?.toDate()?.time ?: 0L
                }

                if (docsOrdenados.isEmpty()) {
                    mostrarMensajeEstado(contenedor, "Aún no tienes préstamos ni donaciones registrados.")
                    return@addOnSuccessListener
                }

                contenedor.removeAllViews()
                val librosDevueltos = obtenerTitulosDevueltos(docsOrdenados)

                docsOrdenados.forEachIndexed { index, doc ->
                    agregarTarjetaMovimiento(contenedor, doc)
                    verificarRecordatorioDevolucion(doc, librosDevueltos, index + 100)
                }
            }
            .addOnFailureListener { e ->
                mostrarMensajeEstado(contenedor, "Error al cargar historial: ${e.message}")
                Toast.makeText(this, "Error al consultar historial", Toast.LENGTH_SHORT).show()
            }
    }

    private fun obtenerTitulosDevueltos(docs: List<DocumentSnapshot>): Set<String> {
        return docs.filter { doc ->
            val tipo = doc.getString("tipo").orEmpty()
            val estado = doc.getString("estado").orEmpty()
            tipo.equals("Devolución", ignoreCase = true) || estado.equals("Devuelto", ignoreCase = true)
        }.mapNotNull { doc ->
            doc.getString("tituloLibro")?.trim()?.lowercase()
        }.toSet()
    }

    private fun verificarRecordatorioDevolucion(
        doc: DocumentSnapshot,
        librosDevueltos: Set<String>,
        notificationId: Int
    ) {
        val tipo = doc.getString("tipo").orEmpty()
        val estado = doc.getString("estado").orEmpty()

        if (!tipo.equals("Préstamo", ignoreCase = true)) return
        if (estado.equals("Devuelto", ignoreCase = true)) return

        val tituloLibro = doc.getString("tituloLibro")?.trim().orEmpty()
        if (tituloLibro.isEmpty() || librosDevueltos.contains(tituloLibro.lowercase())) return

        val timestamp: Timestamp = doc.getTimestamp("fechaRegistro") ?: return
        val fechaPrestamo = timestamp.toDate().time
        val ahora = System.currentTimeMillis()
        val diasTranscurridos = TimeUnit.MILLISECONDS.toDays(ahora - fechaPrestamo)
        val diasRestantes = DIAS_PLAZO_PRESTAMO - diasTranscurridos

        val mensajeNotificacion = when {
            diasRestantes == 2L ->
                "Pediste \"$tituloLibro\" hace 4 días. Faltan 2 días para devolverlo."
            diasRestantes == 0L ->
                "Hoy es el último día para devolver \"$tituloLibro\" en Libris."
            diasRestantes < 0L ->
                "El plazo de \"$tituloLibro\" venció hace ${-diasRestantes} día(s). No olvides devolverlo."
            else -> null
        } ?: return

        val hoyClave = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
        val claveNotif = "${doc.id}_$hoyClave"
        val notifPrefs = getSharedPreferences("LibrisNotificaciones", Context.MODE_PRIVATE)
        if (notifPrefs.getBoolean(claveNotif, false)) return

        if (enviarNotificacionLocal("Recordatorio de devolución - Libris", mensajeNotificacion, notificationId)) {
            notifPrefs.edit().putBoolean(claveNotif, true).apply()
        }
    }

    private fun enviarNotificacionLocal(titulo: String, mensaje: String, id: Int): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permiso = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            if (permiso != PackageManager.PERMISSION_GRANTED) return false
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(titulo)
            .setContentText(mensaje)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mensaje))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)

        NotificationManagerCompat.from(this).notify(id, builder.build())
        return true
    }

    private fun crearCanalNotificaciones() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canal = NotificationChannel(
                CHANNEL_ID,
                "Recordatorios de préstamos Libris",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Avisos cuando faltan 2 días o es el último día para devolver un libro"
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(canal)
        }
    }

    private fun solicitarPermisoNotificacionesSiAplica() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permiso = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            if (permiso != PackageManager.PERMISSION_GRANTED) {
                pedirPermisoNotificacionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun obtenerOcrearContenedorHistorial(): LinearLayout {
        val existente = findViewById<LinearLayout?>(R.id.contenedorHistorial)
        if (existente != null) return existente

        val root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as? LinearLayout
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        val lista = LinearLayout(this).apply {
            id = R.id.contenedorHistorial
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        scroll.addView(lista)
        root?.addView(scroll)
        return lista
    }

    private fun mostrarMensajeEstado(contenedor: LinearLayout, texto: String) {
        contenedor.removeAllViews()
        val tv = TextView(this).apply {
            text = texto
            setTextColor(Color.parseColor("#7D4948"))
            textSize = 14f
            setPadding(8, 24, 8, 24)
        }
        contenedor.addView(tv)
    }

    private fun agregarTarjetaMovimiento(contenedor: LinearLayout, doc: DocumentSnapshot) {
        val tipo = doc.getString("tipo") ?: "Movimiento"
        val titulo = doc.getString("tituloLibro") ?: "Sin título"
        val autor = doc.getString("autor") ?: "Autor desconocido"
        val editorial = doc.getString("editorial") ?: "Nostrafort"
        val estado = doc.getString("estado") ?: ""
        val fechaDate = doc.getTimestamp("fechaRegistro")?.toDate()
        val fechaTexto = if (fechaDate != null) {
            SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(fechaDate)
        } else {
            "Fecha pendiente"
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F6F1F1"))
            setPadding(32, 28, 32, 28)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.bottomMargin = 24
            layoutParams = params
        }

        val tvEncabezado = TextView(this).apply {
            text = "$tipo • $estado"
            setTextColor(Color.parseColor("#7D4948"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
        }

        val tvTitulo = TextView(this).apply {
            text = titulo
            setTextColor(Color.parseColor("#2B1A1A"))
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 6, 0, 6)
        }

        val tvDetalle = TextView(this).apply {
            text = "Autor: $autor\nEditorial: $editorial\nFecha: $fechaTexto"
            setTextColor(Color.parseColor("#555555"))
            textSize = 13f
        }

        card.addView(tvEncabezado)
        card.addView(tvTitulo)
        card.addView(tvDetalle)
        contenedor.addView(card)
    }
}