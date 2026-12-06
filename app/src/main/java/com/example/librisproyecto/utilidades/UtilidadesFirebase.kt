// Ayudas para Firebase: esperar una Task en corrutinas, traducir errores a mensajes en español y errores propios de la app.
package com.example.librisproyecto.utilidades

import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.storage.StorageException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Espera el resultado de una Task de Firebase dentro de una corrutina. */
@Suppress("UNCHECKED_CAST")
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { tarea ->
        if (tarea.isSuccessful) {
            cont.resume(tarea.result as T)
        } else {
            cont.resumeWithException(tarea.exception ?: Exception("Error desconocido"))
        }
    }
}

/** Traduce los errores de Firebase a mensajes comprensibles para el usuario. */
fun mensajeDeError(error: Throwable): String = when (error) {
    is ErrorLibris -> error.message.orEmpty()
    is FirebaseNetworkException -> "Sin conexión a internet. Revisa tu red e inténtalo de nuevo."
    is FirebaseTooManyRequestsException -> "Demasiados intentos. Espera unos minutos e inténtalo de nuevo."
    is FirebaseAuthWeakPasswordException -> "La contraseña es muy débil. Usa al menos 6 caracteres."
    is FirebaseAuthUserCollisionException -> "Ya existe una cuenta con ese correo."
    is FirebaseAuthRecentLoginRequiredException -> "Por seguridad, vuelve a iniciar sesión e inténtalo otra vez."
    is FirebaseAuthInvalidUserException -> "La cuenta no existe o fue deshabilitada."
    is FirebaseAuthInvalidCredentialsException ->
        if (error.errorCode == "ERROR_INVALID_EMAIL") "El correo no tiene un formato válido."
        else "Los datos de acceso son incorrectos. Revisa tu usuario y contraseña."
    is FirebaseFirestoreException -> when (error.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "No tienes permiso para realizar esta acción."
        FirebaseFirestoreException.Code.UNAVAILABLE ->
            "El servicio no está disponible. Revisa tu conexión."
        FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
            "Falta configurar la base de datos (índice o reglas)."
        else -> "Ocurrió un error con la base de datos. Inténtalo de nuevo."
    }
    is StorageException -> when (error.errorCode) {
        StorageException.ERROR_NOT_AUTHORIZED -> "No tienes permiso para subir esta imagen."
        StorageException.ERROR_QUOTA_EXCEEDED -> "Se superó la cuota de almacenamiento."
        StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> "La subida tardó demasiado. Revisa tu conexión."
        StorageException.ERROR_BUCKET_NOT_FOUND, StorageException.ERROR_PROJECT_NOT_FOUND ->
            "Firebase Storage no está configurado en el proyecto."
        StorageException.ERROR_OBJECT_NOT_FOUND -> "No se encontró la imagen en Firebase Storage."
        StorageException.ERROR_CANCELED -> "Se canceló la transferencia de la imagen."
        else -> "No se pudo transferir la imagen (código ${error.errorCode}). Revisa tu conexión e inténtalo de nuevo."
    }
    else -> error.message?.takeIf { it.isNotBlank() } ?: "Ocurrió un error inesperado."
}

/** Error con un mensaje listo para mostrarse al usuario. */
open class ErrorLibris(mensaje: String) : Exception(mensaje)

/** Se intentó subir una imagen pero Firebase Storage no está activado en el proyecto. */
class ErrorAlmacenamientoNoDisponible : ErrorLibris(
    "No se pudieron subir las fotografías porque el almacenamiento de imágenes no está activado."
)
