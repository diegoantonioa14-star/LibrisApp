package com.example.librisproyecto

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class menu : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_menu)

        val prefs = getSharedPreferences("LibrisSession", Context.MODE_PRIVATE)
        val nombreCompleto = prefs.getString("nombreCompleto", "") ?: ""

        // Opcional: si agregas un TextView con id tvBienvenidaMenu en activity_menu.xml, mostrará el nombre
        val tvBienvenida = findViewById<TextView?>(R.id.tvBienvenidaMenu)
        if (nombreCompleto.isNotBlank()) {
            val primerNombre = nombreCompleto.split(" ").firstOrNull() ?: nombreCompleto
            tvBienvenida?.text = "Hola, $primerNombre"
        }

        val btnSalir = findViewById<ImageView?>(R.id.btnSalir)
        val btnTransacciones = findViewById<Button?>(R.id.btnTransacciones)
        val btnRealizarMovimiento = findViewById<Button?>(R.id.btnRealizarMovimiento)
        val btnCatalogo = findViewById<Button?>(R.id.btnCatalogo)
        val btnAjustes = findViewById<Button?>(R.id.btnAjustes)

        btnSalir?.setOnClickListener {
            prefs.edit().clear().apply()
            Firebase.auth.signOut()

            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }

        btnTransacciones?.setOnClickListener {
            startActivity(Intent(this, transacciones::class.java))
        }

        btnRealizarMovimiento?.setOnClickListener {
            startActivity(Intent(this, activity_realizarmovimiento::class.java))
        }

        btnCatalogo?.setOnClickListener {
            startActivity(Intent(this, activity_catalogolibros::class.java))
        }

        btnAjustes?.setOnClickListener {
            startActivity(Intent(this, ajustes::class.java))
        }
    }
}