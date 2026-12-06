package com.example.librisproyecto.utilidades

import android.content.Context
import com.example.librisproyecto.modelos.PerfilUsuario

/**
 * Caché local del perfil y preferencia de "Mantener sesión iniciada".
 * La autenticación real la gestiona Firebase Authentication: aquí nunca se guardan contraseñas.
 */
class AdministradorSesion(context: Context) {

    private val preferencias = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var recordarSesion: Boolean
        get() = preferencias.getBoolean(KEY_RECORDAR, false)
        set(valor) = preferencias.edit().putBoolean(KEY_RECORDAR, valor).apply()

    fun guardarPerfil(perfil: PerfilUsuario) {
        preferencias.edit()
            .putString("uid", perfil.uid)
            .putString("nombreCompleto", perfil.nombreCompleto)
            .putString("matricula", perfil.matricula)
            .putString("carrera", perfil.carrera)
            .putString("universidad", perfil.universidad)
            .putString("correo", perfil.correo)
            .putString("fotoUrl", perfil.fotoUrl)
            .apply()
    }

    fun perfilEnCache(): PerfilUsuario? {
        val uid = preferencias.getString("uid", null) ?: return null
        val nombreCompleto = preferencias.getString("nombreCompleto", "").orEmpty()
        return PerfilUsuario(
            uid = uid,
            nombre = nombreCompleto.substringBefore(" "),
            apellido = nombreCompleto.substringAfter(" ", ""),
            nombreCompleto = nombreCompleto,
            matricula = preferencias.getString("matricula", "").orEmpty(),
            carrera = preferencias.getString("carrera", "").orEmpty(),
            universidad = preferencias.getString("universidad", "").orEmpty(),
            correo = preferencias.getString("correo", "").orEmpty(),
            fotoUrl = preferencias.getString("fotoUrl", "").orEmpty()
        )
    }

    /**
     * Copia local del rol, solo para decidir qué opciones mostrar al instante.
     * La autorización real la deciden las reglas de Firestore y Storage.
     */
    var esAdministrador: Boolean
        get() = preferencias.getBoolean(KEY_ADMIN, false)
        set(valor) = preferencias.edit().putBoolean(KEY_ADMIN, valor).apply()

    fun limpiar() {
        preferencias.edit().clear().apply()
    }

    private companion object {
        const val PREFS = "LibrisSession"
        const val KEY_RECORDAR = "recordarSesion"
        const val KEY_ADMIN = "esAdministrador"
    }
}
