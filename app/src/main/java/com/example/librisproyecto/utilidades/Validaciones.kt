package com.example.librisproyecto.utilidades

import java.util.Date
import java.util.concurrent.TimeUnit

/** Reglas de validación puras (sin Android), probadas en ValidacionesTest. */
object Validaciones {

    private val regexCorreo =
        Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    /** Letras, números y guiones; también sirve como ID de documento seguro en Firestore. */
    private val regexMatricula = Regex("^[A-Za-z0-9-]{4,20}$")

    const val LONGITUD_MINIMA_CONTRASENA = 6

    fun esCorreo(texto: String): Boolean = regexCorreo.matches(texto.trim())

    fun esMatricula(texto: String): Boolean = regexMatricula.matches(texto.trim())

    fun contrasenaValida(texto: String): Boolean = texto.length >= LONGITUD_MINIMA_CONTRASENA

    /** Quita espacios y guiones de un ISBN. */
    fun normalizarIsbn(texto: String): String = texto.replace("-", "").replace(" ", "").uppercase()

    /** Acepta ISBN-10 o ISBN-13 comprobando su dígito de control. */
    fun isbnValido(texto: String): Boolean {
        val isbn = normalizarIsbn(texto)
        return when (isbn.length) {
            10 -> {
                if (!isbn.substring(0, 9).all { it.isDigit() }) return false
                val ultimo = isbn[9]
                if (!(ultimo.isDigit() || ultimo == 'X')) return false
                val suma = isbn.mapIndexed { i, c ->
                    val valor = if (c == 'X') 10 else c.digitToInt()
                    valor * (10 - i)
                }.sum()
                suma % 11 == 0
            }
            13 -> {
                if (!isbn.all { it.isDigit() }) return false
                val suma = isbn.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum()
                suma % 10 == 0
            }
            else -> false
        }
    }

    /**
     * Convierte el código de barras de un libro en su ISBN. Los libros llevan un EAN-13 que
     * empieza con 978 o 979 y coincide con el ISBN-13. Devuelve null si el código no es un ISBN.
     */
    fun isbnDeCodigoBarras(codigo: String): String? {
        val digitos = codigo.trim()
        val esLibro = digitos.length == 13 && (digitos.startsWith("978") || digitos.startsWith("979"))
        return digitos.takeIf { esLibro && isbnValido(it) }
    }

    /** Días que faltan para [limite] (negativo si ya venció), contados en días naturales. */
    fun diasRestantes(limite: Date, ahora: Date = Date()): Long {
        val diff = limite.time - ahora.time
        val dias = TimeUnit.MILLISECONDS.toDays(diff)
        return if (diff < 0 && diff % TimeUnit.DAYS.toMillis(1) != 0L) dias - 1 else dias
    }
}
