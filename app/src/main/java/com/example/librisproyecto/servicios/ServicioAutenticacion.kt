package com.example.librisproyecto.servicios

import android.content.Context
import com.example.librisproyecto.modelos.DatosRegistro
import com.example.librisproyecto.modelos.PerfilUsuario
import com.example.librisproyecto.utilidades.AdministradorSesion
import com.example.librisproyecto.utilidades.ErrorLibris
import com.example.librisproyecto.utilidades.Validaciones
import com.example.librisproyecto.utilidades.await
import com.google.firebase.Firebase
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore

/**
 * Autenticación con Firebase Authentication (correo + contraseña).
 *
 * Para iniciar sesión con matrícula se consulta `matriculas/{matricula}`, un índice
 * que solo permite leer documentos individuales (no listarlos) y que únicamente el
 * dueño de la cuenta puede crear. Ver firestore.rules.
 */
class ServicioAutenticacion(context: Context) {

    // Los correos de Firebase (restablecer contraseña, cambio de correo) se envían en español
    private val autenticacionFirebase = Firebase.auth.apply { setLanguageCode(IDIOMA_CORREOS) }
    private val baseDatos = Firebase.firestore
    val sesion = AdministradorSesion(context)

    val usuarioActual: FirebaseUser? get() = autenticacionFirebase.currentUser

    /** Devuelve el correo de la cuenta a partir de un correo o una matrícula. */
    suspend fun resolverCorreo(identificador: String): String {
        val id = identificador.trim()
        if (Validaciones.esCorreo(id)) return id
        if (!Validaciones.esMatricula(id)) {
            throw ErrorLibris("Escribe una matrícula o un correo electrónico válido.")
        }
        val doc = baseDatos.collection(COL_MATRICULAS).document(id).get().await()
        return doc.getString("correo")?.takeIf { it.isNotBlank() }
            ?: throw ErrorLibris(
                "No encontramos una cuenta con esa matrícula. " +
                    "Si ya tenías cuenta, ingresa una vez con tu correo electrónico."
            )
    }

    suspend fun iniciarSesion(identificador: String, contrasena: String, recordar: Boolean): PerfilUsuario {
        val correo = resolverCorreo(identificador)
        val usuario = autenticacionFirebase.signInWithEmailAndPassword(correo, contrasena).await().user
            ?: throw ErrorLibris("No se pudo iniciar sesión.")
        try {
            val perfil = sincronizarPerfil(usuario)
            sesion.recordarSesion = recordar
            return perfil
        } catch (e: Exception) {
            cerrarSesion()
            throw e
        }
    }

    /**
     * Lee `usuarios/{uid}`, guarda el perfil en caché y mantiene sincronizados el correo
     * (por si se cambió desde un enlace de verificación) y el índice de matrículas
     * (necesario para las cuentas creadas con la versión anterior de la app).
     */
    suspend fun sincronizarPerfil(usuario: FirebaseUser): PerfilUsuario {
        val ref = baseDatos.collection(COL_USUARIOS).document(usuario.uid)
        val doc = ref.get().await()
        if (!doc.exists()) {
            throw ErrorLibris("Tu cuenta no tiene un perfil registrado. Contacta a la biblioteca.")
        }
        var perfil = PerfilUsuario.desde(doc)
        val correoAuth = usuario.email.orEmpty()

        if (correoAuth.isNotBlank() && !correoAuth.equals(perfil.correo, ignoreCase = true)) {
            // El token debe reflejar el correo nuevo para que las reglas acepten la escritura
            usuario.getIdToken(true).await()
            ref.update(mapOf("correo" to correoAuth, "fechaActualizacion" to FieldValue.serverTimestamp())).await()
            perfil = perfil.copy(correo = correoAuth)
        }
        if (perfil.matricula.isNotBlank() && correoAuth.isNotBlank()) {
            runCatching { asegurarIndiceMatricula(usuario.uid, perfil.matricula, correoAuth) }
        }
        sesion.guardarPerfil(perfil)
        return perfil
    }

    private suspend fun asegurarIndiceMatricula(uid: String, matricula: String, correo: String) {
        if (!Validaciones.esMatricula(matricula)) return
        val ref = baseDatos.collection(COL_MATRICULAS).document(matricula)
        val doc = ref.get().await()
        when {
            !doc.exists() -> ref.set(mapOf("uid" to uid, "correo" to correo)).await()
            doc.getString("uid") == uid && doc.getString("correo") != correo ->
                ref.update("correo", correo).await()
        }
    }

    suspend fun registrar(datos: DatosRegistro) {
        if (!Validaciones.esMatricula(datos.matricula)) {
            throw ErrorLibris("La matrícula solo puede tener letras, números y guiones (4 a 20).")
        }
        val existente = baseDatos.collection(COL_MATRICULAS).document(datos.matricula).get().await()
        if (existente.exists()) throw ErrorLibris("Esa matrícula ya está registrada.")

        val usuario = autenticacionFirebase.createUserWithEmailAndPassword(datos.correo.trim(), datos.contrasena).await().user
            ?: throw ErrorLibris("No se pudo crear la cuenta.")
        val correo = usuario.email ?: datos.correo.trim()
        try {
            val batch = baseDatos.batch()
            batch.set(
                baseDatos.collection(COL_USUARIOS).document(usuario.uid),
                mapOf(
                    "uid" to usuario.uid,
                    "nombre" to datos.nombre,
                    "apellido" to datos.apellido,
                    "nombreCompleto" to "${datos.nombre} ${datos.apellido}".trim(),
                    "matricula" to datos.matricula,
                    "carrera" to datos.carrera,
                    "universidad" to datos.universidad,
                    "correo" to correo,
                    "fechaRegistro" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                baseDatos.collection(COL_MATRICULAS).document(datos.matricula),
                mapOf("uid" to usuario.uid, "correo" to correo)
            )
            batch.commit().await()
        } catch (e: Exception) {
            // Si no se pudo guardar el perfil, se elimina la cuenta para no dejarla a medias
            runCatching { usuario.delete().await() }
            throw e
        } finally {
            autenticacionFirebase.signOut()
        }
    }

    suspend fun enviarRestablecimiento(identificador: String): String {
        val correo = resolverCorreo(identificador)
        autenticacionFirebase.sendPasswordResetEmail(correo).await()
        return correo
    }

    private suspend fun reautenticar(contrasenaActual: String): FirebaseUser {
        val usuario = autenticacionFirebase.currentUser ?: throw ErrorLibris("Tu sesión expiró. Inicia sesión de nuevo.")
        val correo = usuario.email ?: throw ErrorLibris("Tu cuenta no tiene un correo asociado.")
        usuario.reauthenticate(EmailAuthProvider.getCredential(correo, contrasenaActual)).await()
        return usuario
    }

    /**
     * Firebase solo cambia el correo después de que el usuario abre el enlace enviado al
     * correo nuevo. El perfil de Firestore se actualiza en el siguiente [sincronizarPerfil].
     */
    suspend fun cambiarCorreo(nuevoCorreo: String, contrasenaActual: String) {
        val usuario = reautenticar(contrasenaActual)
        if (nuevoCorreo.trim().equals(usuario.email, ignoreCase = true)) {
            throw ErrorLibris("Ese ya es tu correo actual.")
        }
        usuario.verifyBeforeUpdateEmail(nuevoCorreo.trim()).await()
    }

    suspend fun cambiarContrasena(contrasenaActual: String, nuevaContrasena: String) {
        val usuario = reautenticar(contrasenaActual)
        usuario.updatePassword(nuevaContrasena).await()
    }

    /** Recarga el usuario para detectar cambios hechos fuera de la app (p. ej., correo verificado). */
    suspend fun recargarUsuario(): FirebaseUser? {
        val usuario = autenticacionFirebase.currentUser ?: return null
        runCatching { usuario.reload().await() }
        return autenticacionFirebase.currentUser
    }

    fun cerrarSesion() {
        autenticacionFirebase.signOut()
        sesion.limpiar()
    }

    companion object {
        const val COL_USUARIOS = "usuarios"
        const val COL_MATRICULAS = "matriculas"
        const val IDIOMA_CORREOS = "es"
    }
}
