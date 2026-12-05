package com.example.librisproyecto.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.librisproyecto.R
import com.example.librisproyecto.data.Prestamo
import com.example.librisproyecto.data.Validaciones
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Notificaciones locales de devolución (antes vivían en historial.kt y leían "movimientos").
 * Ahora usan la fecha límite de los préstamos aprobados por la biblioteca.
 */
object RecordatoriosPrestamo {

    private const val CANAL = "libris_recordatorios_prestamos"

    fun crearCanal(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canal = NotificationChannel(
                CANAL, "Recordatorios de préstamos Libris", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Avisos cuando se acerca o vence la fecha de devolución de un libro" }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
        }
    }

    fun verificar(context: Context, prestamos: List<Prestamo>) {
        val prefs = context.getSharedPreferences("LibrisNotificaciones", Context.MODE_PRIVATE)
        val hoy = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        prestamos.forEachIndexed { indice, prestamo ->
            val limite = prestamo.fechaLimite ?: return@forEachIndexed
            val dias = Validaciones.diasRestantes(limite)
            val mensaje = when {
                dias == 2L -> "Faltan 2 días para devolver \"${prestamo.tituloLibro}\"."
                dias == 0L -> "Hoy es el último día para devolver \"${prestamo.tituloLibro}\"."
                dias < 0L -> "El plazo de \"${prestamo.tituloLibro}\" venció hace ${-dias} día(s). No olvides devolverlo."
                else -> null
            } ?: return@forEachIndexed

            val clave = "${prestamo.id}_$hoy"
            if (prefs.getBoolean(clave, false)) return@forEachIndexed
            if (notificar(context, mensaje, 100 + indice)) prefs.edit().putBoolean(clave, true).apply()
        }
    }

    private fun notificar(context: Context, mensaje: String, id: Int): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false

        val notificacion = NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_book)
            .setColor(ContextCompat.getColor(context, R.color.libris_primary))
            .setContentTitle("Recordatorio de devolución")
            .setContentText(mensaje)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mensaje))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notificacion)
        return true
    }
}
