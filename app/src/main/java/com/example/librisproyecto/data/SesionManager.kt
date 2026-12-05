package com.example.librisproyecto.data

import android.content.Context

/**
 * Caché local del perfil y preferencia de "Mantener sesión iniciada".
 * La autenticación real la gestiona Firebase Authentication: aquí nunca se guardan contraseñas.
 */
class SesionManager(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var recordarSesion: Boolean
        get() = prefs.getBoolean(KEY_RECORDAR, false)
        set(valor) = prefs.edit().putBoolean(KEY_RECORDAR, valor).apply()

    fun guardarPerfil(perfil: PerfilUsuario) {
        prefs.edit()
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
        val uid = prefs.getString("uid", null) ?: return null
        val nombreCompleto = prefs.getString("nombreCompleto", "").orEmpty()
        return PerfilUsuario(
            uid = uid,
            nombre = nombreCompleto.substringBefore(" "),
            apellido = nombreCompleto.substringAfter(" ", ""),
            nombreCompleto = nombreCompleto,
            matricula = prefs.getString("matricula", "").orEmpty(),
            carrera = prefs.getString("carrera", "").orEmpty(),
            universidad = prefs.getString("universidad", "").orEmpty(),
            correo = prefs.getString("correo", "").orEmpty(),
            fotoUrl = prefs.getString("fotoUrl", "").orEmpty()
        )
    }

    /**
     * Copia local del rol, solo para decidir qué opciones mostrar al instante.
     * La autorización real la deciden las reglas de Firestore y Storage.
     */
    var esAdministrador: Boolean
        get() = prefs.getBoolean(KEY_ADMIN, false)
        set(valor) = prefs.edit().putBoolean(KEY_ADMIN, valor).apply()

    fun limpiar() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS = "LibrisSession"
        const val KEY_RECORDAR = "recordarSesion"
        const val KEY_ADMIN = "esAdministrador"
    }
}
