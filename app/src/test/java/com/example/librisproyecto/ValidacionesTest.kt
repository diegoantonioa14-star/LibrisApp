package com.example.librisproyecto

import com.example.librisproyecto.utilidades.Validaciones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date
import java.util.concurrent.TimeUnit

class ValidacionesTest {

    @Test
    fun correo() {
        assertTrue(Validaciones.esCorreo("alumno@uni.edu.mx"))
        assertTrue(Validaciones.esCorreo("  a.b+c@dominio.com  "))
        assertFalse(Validaciones.esCorreo("alumno@"))
        assertFalse(Validaciones.esCorreo("alumno.uni.mx"))
        assertFalse(Validaciones.esCorreo(""))
    }

    @Test
    fun matricula() {
        assertTrue(Validaciones.esMatricula("A01234567"))
        assertTrue(Validaciones.esMatricula("2023-0451"))
        assertFalse(Validaciones.esMatricula("abc"))            // muy corta
        assertFalse(Validaciones.esMatricula("con espacio"))
        assertFalse(Validaciones.esMatricula("a/b/c/d"))        // no puede romper la ruta del documento
        assertFalse(Validaciones.esMatricula("x".repeat(21)))
        assertFalse(Validaciones.esMatricula("correo@dominio.com"))
    }

    @Test
    fun contrasena() {
        assertTrue(Validaciones.contrasenaValida("123456"))
        assertFalse(Validaciones.contrasenaValida("12345"))
    }

    @Test
    fun isbn10() {
        assertTrue(Validaciones.isbnValido("0-306-40615-2"))
        assertTrue(Validaciones.isbnValido("080442957X"))
        assertTrue(Validaciones.isbnValido("080442957x"))
        assertFalse(Validaciones.isbnValido("0-306-40615-3"))
        assertFalse(Validaciones.isbnValido("03064X6152"))
    }

    @Test
    fun isbn13() {
        assertTrue(Validaciones.isbnValido("978-0-306-40615-7"))
        assertTrue(Validaciones.isbnValido("978 84 376 0494 7"))
        assertFalse(Validaciones.isbnValido("978-0-306-40615-8"))
        assertFalse(Validaciones.isbnValido("12345"))
        assertFalse(Validaciones.isbnValido(""))
    }

    @Test
    fun normalizarIsbn() {
        assertEquals("080442957X", Validaciones.normalizarIsbn("0-8044-2957-x"))
    }

    @Test
    fun diasRestantes() {
        val ahora = Date(1_700_000_000_000L)
        val dia = TimeUnit.DAYS.toMillis(1)
        assertEquals(0L, Validaciones.diasRestantes(Date(ahora.time + dia / 2), ahora))
        assertEquals(3L, Validaciones.diasRestantes(Date(ahora.time + 3 * dia), ahora))
        assertEquals(-1L, Validaciones.diasRestantes(Date(ahora.time - dia / 2), ahora))
        assertEquals(-2L, Validaciones.diasRestantes(Date(ahora.time - 2 * dia), ahora))
    }

    @Test
    fun isbnDesdeCodigoDeBarras() {
        assertEquals("9788498382662", Validaciones.isbnDeCodigoBarras("9788498382662"))
        assertEquals("9780306406157", Validaciones.isbnDeCodigoBarras(" 9780306406157 "))
        // EAN-13 válido pero de un producto que no es libro
        assertNull(Validaciones.isbnDeCodigoBarras("4006381333931"))
        // Dígito de control incorrecto, o formato que no es EAN-13
        assertNull(Validaciones.isbnDeCodigoBarras("9780306406158"))
        assertNull(Validaciones.isbnDeCodigoBarras("080442957X"))
    }
}
