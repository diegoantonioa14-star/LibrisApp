# Estructura del proyecto

El código está en `app/src/main/java/com/example/librisproyecto/`, dividido en seis carpetas:

| Carpeta | Qué contiene |
|---|---|
| `pantallas/` | Una Activity por pantalla del alumno: bienvenida, inicio de sesión, registro, inicio, catálogo, préstamos, donación, solicitudes y cuenta. |
| `pantallas/admin/` | Pantallas del administrador: lista de solicitudes, detalle con acciones y auditoría (resumen de la base de datos). |
| `servicios/` | Acceso a Firebase (Auth, Firestore, Storage) y a la foto de perfil local. Las pantallas no consultan Firebase directamente. |
| `modelos/` | Clases de datos: usuario, libro, solicitud, donación y préstamo. |
| `componentes/` | Piezas visuales compartidas: barra inferior, tarjeta de solicitud, selector de imagen y utilidades de interfaz. |
| `utilidades/` | Sesión guardada, validaciones, preparación de imágenes, ayudas de Firebase y recordatorios de préstamo. |

## Pantallas y sus layouts

Cada pantalla `PantallaX.kt` usa el layout `res/layout/pantalla_x.xml`. Los demás layouts se nombran por su función:

- `tarjeta_*`: elementos de una lista.
- `hoja_*`: hojas inferiores.
- `dialogo_*`: diálogos.
- `vista_*`: fragmentos de interfaz que se incluyen en otras pantallas.

## Pruebas

`app/src/test/` contiene pruebas unitarias de los modelos y las validaciones:

```
gradlew :app:testDebugUnitTest
```

La configuración de Firebase, las reglas, la migración y la auditoría se explican en [FIREBASE.md](FIREBASE.md).
