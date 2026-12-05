# Libris: configuración de Firebase

Proyecto: `libris-d171e` · paquete Android: `com.example.librisproyecto` · bucket: `libris-d171e.firebasestorage.app`

El código ya tiene implementado todo lo que depende de la app. Lo que sigue son pasos que solo se pueden hacer desde Firebase Console (o con Firebase CLI) porque requieren permisos de propietario del proyecto.

## 1. Pasos manuales pendientes

| # | Dónde | Qué hacer | Sin esto… |
|---|-------|-----------|-----------|
| 1 | Authentication → Sign-in method | Activar **Correo electrónico/contraseña**. | No se puede registrar ni iniciar sesión. |
| 2 | Authentication → Templates | (Opcional) Traducir al español las plantillas de *Restablecer contraseña* y *Verificar cambio de correo*. | Los correos llegan en inglés. |
| 3 | Firestore Database → Reglas | Pegar el contenido de [`firestore.rules`](../firestore.rules) y **Publicar**. | La base de datos sigue con las reglas actuales (en las pruebas el catálogo se leía sin sesión: las reglas actuales están abiertas). Cualquiera podría modificar solicitudes. |
| 4 | Storage | Pulsar **Comenzar** para crear el bucket (en proyectos nuevos Firebase puede pedir el plan **Blaze**; el uso de una biblioteca escolar entra en la capa gratuita). | Falla la subida de foto de perfil y de fotos de donaciones: la app muestra *"No se pudo subir la imagen"*. |
| 5 | Storage → Reglas | Pegar [`storage.rules`](../storage.rules) y **Publicar**. La consola pedirá permiso para que Storage consulte Firestore (por `firestore.exists`): aceptarlo. | Las reglas por defecto bloquean todo o lo dejan abierto. |
| 6 | Firestore → colección `administradores` | Crear un documento con ID = **UID** del administrador (Authentication → Usuarios → copiar UID). El contenido puede ser `{ "nombre": "..." }`. | Nadie puede aprobar, rechazar ni completar solicitudes. |
| 7 | Firestore → `libros` | Revisar que cada libro tenga `titulo`, `autor`, `isbn`, `editorial` y `disponible: true/false`. Los libros antiguos que solo tienen `estado` siguen funcionando (`"Prestado"` = no disponible). | El catálogo se ve vacío si la colección no existe. |

Con Firebase CLI (requiere Node.js; no está instalado en este equipo) los pasos 3 y 5 equivalen a:

```
npm install -g firebase-tools
firebase login
firebase deploy --only firestore:rules,storage
```

`firebase.json` y `.firebaserc` ya apuntan al proyecto `libris-d171e`.

No se necesitan índices compuestos: las consultas usan un solo filtro de igualdad (o dos de igualdad) y el orden se aplica en el cliente.

## 2. Estructura de Firestore

```
administradores/{uid}                 ← solo consola / Admin SDK
  nombre?

usuarios/{uid}
  uid, nombre, apellido, nombreCompleto, matricula, carrera, universidad,
  correo, fechaRegistro, fotoUrl?, fechaActualizacion?

matriculas/{matricula}                ← índice para iniciar sesión con matrícula
  uid, correo

libros/{libroId}
  titulo, autor, editorial, isbn, descripcion?, disponible (bool)
  [estado: "Disponible" | "Prestado"   ← formato anterior, aún aceptado]

prestamos/{prestamoId}                ← los crea un administrador al aprobar
  usuarioId, libroId, datosLibro{titulo, autor, isbn?, editorial?},
  estado: "activo" | "devuelto", fechaPrestamo, fechaLimite, fechaDevolucion?,
  solicitudId

solicitudes/{solicitudId}
  usuarioId, nombreUsuario, matricula,
  tipo: "prestamo" | "devolucion" | "donacion",
  libroId?            (préstamo y devolución)
  prestamoId?         (devolución)
  datosLibro{titulo, autor, isbn?, editorial?, descripcion?, fotoUrl?}
  estado: "pendiente" | "aprobada" | "rechazada" | "completada",
  comentarioAdministrador, fechaCreacion, fechaActualizacion

solicitudesPendientes/{uid}_{tipo}_{libroId}   ← candado anti-duplicados
  usuarioId, solicitudId, libroId, tipo

movimientos/*, donaciones/*           ← colecciones de la versión anterior, solo lectura
```

### Flujo de una solicitud

1. El alumno crea la solicitud **y** su candado en el mismo `batch`. Las reglas exigen que el candado no existiera antes, así que no puede haber dos solicitudes pendientes del mismo tipo para el mismo libro, aunque el cliente esté modificado.
2. El estado inicial siempre es `pendiente`, el comentario vacío y las fechas son `request.time`: el cliente no puede falsearlos.
3. Un administrador cambia el estado. [`AdminSolicitudesService`](../app/src/main/java/com/example/librisproyecto/data/AdminSolicitudesService.kt) ya tiene las transacciones:
   - **Préstamo aprobado:** crea `prestamos/{id}` (fecha límite a 6 días), pone el libro `disponible: false`, deja la solicitud `aprobada` y borra el candado.
   - **Devolución completada:** marca el préstamo `devuelto`, el libro `disponible: true`, la solicitud `completada` y borra el candado.
   - **Donación aprobada / completada:** al completarla crea el libro en `libros`.
   - **Rechazo:** estado `rechazada` con comentario, y borra el candado.
4. El historial del alumno escucha `solicitudes` en tiempo real, así que ve el cambio al instante.

Falta la **pantalla** de administración que llame a ese servicio. Las reglas y la lógica ya están listas.

## 3. Reglas: qué protegen

- Un usuario solo lee y crea **sus** solicitudes y no puede actualizarlas ni borrarlas; el estado lo cambia únicamente un administrador.
- El rol de administrador sale de `administradores/{uid}` o del custom claim `admin`; un usuario no puede escribirse ese documento ni asignarse un rol en su perfil (lista cerrada de campos).
- El perfil solo admite cambios en `fotoUrl` y en `correo`, y el correo solo puede igualarse al verificado en el token de Firebase Auth.
- La matrícula de la solicitud se compara con la del perfil en el servidor, y en un préstamo se comprueba que el libro esté disponible. En una devolución se comprueba que el préstamo sea del usuario y esté activo.
- `matriculas`: lectura **puntual** pública (necesaria para iniciar sesión con matrícula antes de tener sesión) y listado prohibido; solo el dueño puede crear su entrada.
- Storage: fotos de máximo 5 MB y de tipo `image/*`; cada usuario escribe solo en su carpeta; el resto del bucket está cerrado.

## 4. Seguridad y decisiones

- Las contraseñas nunca se guardan: Firebase Auth las gestiona. "Mantener sesión iniciada" solo guarda un indicador booleano; si está apagado, la sesión se cierra en el siguiente arranque en frío de la app.
- Cambio de correo: se pide la contraseña actual (reautenticación) y se usa `verifyBeforeUpdateEmail`. El correo cambia cuando el usuario abre el enlace que le llega, y la app sincroniza Firestore en el siguiente inicio.
- Cambio de contraseña: reautenticación + `updatePassword`. Para el olvido se usa `sendPasswordResetEmail`.
- **Privacidad del índice de matrículas:** quien conozca una matrícula puede leer el correo asociado (es lo que permite iniciar sesión con matrícula sin un servidor propio). Si eso no es aceptable, la alternativa es una Cloud Function invocable `resolverMatricula` que haga la búsqueda con Admin SDK y devuelva solo un token, con la lectura de `matriculas` cerrada. Requiere plan Blaze.
- `google-services.json` contiene solo identificadores públicos del cliente, no claves de servicio. Nunca se debe agregar una clave de cuenta de servicio al proyecto Android.

## 5. Migración de datos existentes

- **Usuarios ya registrados** (sin entrada en `matriculas`): inician sesión **una vez con su correo**; la app crea su entrada en el índice automáticamente y desde entonces pueden usar la matrícula.
- **Libros con `estado`** en lugar de `disponible`: funcionan sin cambios. Al aprobar el primer préstamo el servicio de administración escribe `disponible`.
- **`movimientos` y `donaciones`** antiguas: se conservan como solo lectura. Los préstamos que estaban activos ahí no aparecen en "Mis préstamos". Si hay préstamos vigentes, un administrador debe recrearlos en `prestamos` (`usuarioId`, `libroId`, `datosLibro`, `estado: "activo"`, `fechaPrestamo`, `fechaLimite`).
