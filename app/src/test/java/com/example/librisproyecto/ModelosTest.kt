package com.example.librisproyecto

import com.example.librisproyecto.data.EstadoSolicitud
import com.example.librisproyecto.data.FotoDonacion
import com.example.librisproyecto.data.MantenimientoDatos
import com.example.librisproyecto.data.Solicitud
import com.example.librisproyecto.data.TipoSolicitud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelosTest {

    @Test
    fun claveActivaCoincideConLasReglas() {
        // firestore.rules arma la misma clave: tipo + '_' + libroId
        assertEquals("prestamo_abc", Solicitud.claveActiva(TipoSolicitud.PRESTAMO, "abc"))
        assertEquals("devolucion_abc", Solicitud.claveActiva(TipoSolicitud.DEVOLUCION, "abc"))
    }

    @Test
    fun donacionesYLibrosVaciosNoBloquean() {
        assertNull(Solicitud.claveActiva(TipoSolicitud.DONACION, "abc"))
        assertNull(Solicitud.claveActiva(TipoSolicitud.PRESTAMO, null))
        assertNull(Solicitud.claveActiva(TipoSolicitud.PRESTAMO, " "))
    }

    @Test
    fun disponibilidadDelFormatoAnterior() {
        assertFalse(MantenimientoDatos.disponibleSegunTexto("Prestado"))
        assertFalse(MantenimientoDatos.disponibleSegunTexto(" prestado "))
        assertTrue(MantenimientoDatos.disponibleSegunTexto("Disponible"))
        assertTrue(MantenimientoDatos.disponibleSegunTexto(null))
    }

    @Test
    fun rutasDeFotosDeDonacion() {
        // storage.rules y fotosValidas() en firestore.rules esperan exactamente estas rutas
        assertEquals("donaciones/u1/s1/portada.jpg", FotoDonacion.ruta("u1", "s1", FotoDonacion.PORTADA))
        assertEquals("donaciones/u1/s1/contraportada.jpg", FotoDonacion.ruta("u1", "s1", FotoDonacion.CONTRAPORTADA))
        assertEquals("donaciones/u1/s1/isbn.jpg", FotoDonacion.ruta("u1", "s1", FotoDonacion.ISBN))
        assertEquals(listOf("portada", "contraportada", "isbn"), FotoDonacion.entries.map { it.clave })
    }

    @Test
    fun soloLasPendientesSeCancelan() {
        assertTrue(EstadoSolicitud.PENDIENTE.cancelable)
        EstadoSolicitud.entries.filter { it != EstadoSolicitud.PENDIENTE }
            .forEach { assertFalse(it.name, it.cancelable) }
        assertEquals(EstadoSolicitud.CANCELADA, EstadoSolicitud.desde("cancelada"))
    }
}
