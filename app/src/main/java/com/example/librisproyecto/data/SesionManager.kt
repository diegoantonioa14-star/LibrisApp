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

    /** URL de la foto de perfil que corresponde al archivo guardado en el dispositivo. */
    var fotoUrlEnCache: String
        get() = prefs.getString(KEY_FOTO_CACHE, "").orEmpty()
        set(valor) = prefs.edit().putString(KEY_FOTO_CACHE, valor).apply()

    fun limpiar() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS = "LibrisSession"
        const val KEY_RECORDAR = "recordarSesion"
        const val KEY_FOTO_CACHE = "fotoUrlCache"
    }
}
