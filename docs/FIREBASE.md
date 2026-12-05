# Libris Mobile: configuración de Firebase

Proyecto: `libris-d171e` · paquete Android: `com.example.librisproyecto` · bucket: `libris-d171e.firebasestorage.app`

Todo lo que depende del código ya está implementado. Esta guía cubre lo que solo se puede hacer desde Firebase Console (o con Firebase CLI) porque requiere permisos de propietario del proyecto. **Ningún paso de esta guía se ejecutó todavía sobre el proyecto real**: la base de datos sigue como estaba.

---

## 1. Pasos manuales, en este orden

| # | Dónde | Qué hacer | Sin esto… |
|---|-------|-----------|-----------|
| 1 | Configuración del proyecto → General | Cambiar **Nombre público** (*Public-facing name*) a `Libris Mobile`. | Los correos dicen `project-xxxx` o `libris-d171e`. |
| 2 | Authentication → Templates | Configurar las plantillas en español ([§5](#5-plantillas-de-correo)). | Los correos llegan con el texto predeterminado de Firebase. |
| 3 | Storage → **Comenzar** *(opcional)* | Crear el bucket. Solo hace falta para adjuntar fotos a las donaciones; la app funciona sin él. Desde 2026 Firebase exige el plan **Blaze** para Storage; con el uso de una biblioteca escolar se queda dentro de la cuota gratuita, pero hay que asociar una cuenta de facturación (conviene crear una alerta de presupuesto de 1 USD). | Las donaciones se envían sin fotos (la app avisa y ofrece enviarlas solo con los datos). La foto de perfil **no** usa Storage. |
| 4 | Firestore → colección `administradores` | Crear un documento con ID = **UID** del bibliotecario (Authentication → Usuarios → copiar UID). Contenido: `{ "nombre": "…" }`. | Hoy hay **0 administradores**: nadie puede aprobar solicitudes ni abrir el panel. |
| 5 | Firestore Database → Reglas | Pegar [`firestore.rules`](../firestore.rules) y **Publicar**. El editor valida la sintaxis al publicar. | **Las reglas actuales están abiertas** (el diagnóstico pudo leer todo sin sesión). Cualquiera puede modificar libros y solicitudes. |
| 6 | Storage → Reglas | Pegar [`storage.rules`](../storage.rules) y **Publicar**. La consola pedirá permiso para que Storage consulte Firestore: aceptarlo. | Las fotos de donación quedan sin proteger o bloqueadas. |
| 7 | App → pestaña **Admin** de la barra inferior → icono de herramientas (Mantenimiento de datos) | Con la cuenta administradora, ejecutar la migración ([§4](#4-migración-de-datos)). | Los libros sin `disponible` se ven como no disponibles. |

Con Firebase CLI (requiere Node.js, que no está instalado en este equipo) los pasos 5 y 6 equivalen a:

```
npm install -g firebase-tools
firebase login
firebase deploy --only firestore:rules,storage
```

> **Orden importante:** publica las reglas (5) **después** de crear el administrador (4) y **antes** de distribuir la nueva versión de la app. Las versiones anteriores de la app escriben en `solicitudesPendientes`, que las nuevas reglas ya no aceptan: hay que actualizar la app en todos los teléfonos.

No se necesitan índices compuestos: las consultas usan uno o dos filtros de igualdad y el orden se aplica en el cliente.

---

## 2. Estructura de Firestore

```
administradores/{uid}                 ← solo consola / Admin SDK
  nombre?

usuarios/{uid}
  uid, nombre, apellido, nombreCompleto, matricula, carrera, universidad,
  correo, fechaRegistro, fotoUrl?, fechaActualizacion?,
  solicitudesActivas: { "{tipo}_{libroId}": solicitudId }    ← NUEVO, anti-duplicados

matriculas/{matricula}                ← índice para iniciar sesión con matrícula
  uid, correo

libros/{libroId}
  titulo, autor, editorial, isbn, descripcion?,
  disponible: bool                    ← ÚNICO campo de disponibilidad
  donacionId?, donadoPor?, creadoEn?, actualizadoEn?
  [estado: "Disponible" | "Prestado"  ← formato anterior; se elimina con la migración]

prestamos/{prestamoId}                ← los crea un administrador al aprobar
  usuarioId, libroId, solicitudId, datosLibro{titulo, autor, isbn?, editorial?},
  estado: "activo" | "devuelto", fechaPrestamo, fechaLimite, fechaDevolucion?

solicitudes/{solicitudId}             ← colección ÚNICA para los tres tipos
  usuarioId, nombreUsuario, matricula,
  tipo: "prestamo" | "devolucion" | "donacion",
  estado: "pendiente" | "aprobada" | "rechazada" | "cancelada" | "completada",
  libroId?            (préstamo y devolución; en donación, el libro creado al registrarla)
  prestamoId?         (devolución; en préstamo, el préstamo creado al aprobar)
  datosLibro{titulo, autor, isbn?, editorial?, descripcion?},
  fotos?{portada, contraportada, isbn}    (donación: rutas de Storage)
  comentarioAdministrador, resueltoPor?,
  fechaCreacion, fechaActualizacion, fechaCancelacion?, fechaResolucion?

solicitudesPendientes/*               ← LEGADO: candados de la versión anterior; se migran y se borran
movimientos/*, donaciones/*           ← LEGADO: historial de la versión anterior, solo lectura
```

**Storage**

```
donaciones/{uid}/{solicitudId}/portada.jpg
donaciones/{uid}/{solicitudId}/contraportada.jpg
donaciones/{uid}/{solicitudId}/isbn.jpg
```

### Por qué `solicitudes` y `solicitudesPendientes` no eran duplicados

`solicitudesPendientes` no guardaba solicitudes: cada documento era un **candado** (`{uid}_{tipo}_{libroId}`) para impedir dos solicitudes pendientes del mismo libro. Ahora ese candado vive dentro del propio usuario (`usuarios/{uid}.solicitudesActivas`), se escribe en el mismo lote que la solicitud y las reglas exigen que la clave no existiera antes. Así queda **una sola colección** de solicitudes y el usuario no puede saltarse la restricción aunque modifique la app. La colección vieja no se borra automáticamente: ver [§4](#4-migración-de-datos).

### Ciclo de vida de una solicitud

| Tipo | Transiciones | Efecto |
|------|--------------|--------|
| Préstamo | pendiente → **aprobada** → completada | Al aprobar (transacción): se vuelve a leer el libro; si ya no está `disponible`, falla. Se crea el préstamo y el libro pasa a `disponible: false`. Pasa a *completada* cuando se confirma la devolución. |
| Devolución | pendiente → **completada** | Solo cuando el administrador confirma que recibió el libro: el préstamo pasa a `devuelto` y el libro a `disponible: true`. |
| Donación | pendiente → aprobada → **completada** (o pendiente → completada) | *Aprobar* solo acepta la propuesta. El libro entra al catálogo únicamente al pulsar **Registrar en el catálogo**. |
| Cualquiera | pendiente → rechazada (donación: también desde aprobada) | Comentario obligatorio. |
| Cualquiera | pendiente → **cancelada** | Solo el dueño. Es final: un administrador ya no puede aprobarla (lo impiden la app y las reglas). |

Todas las acciones del administrador se hacen en transacciones (`AdminSolicitudesService`), y al resolver se libera la clave en `solicitudesActivas` para que el alumno pueda volver a pedir el libro.

---

## 3. Reglas: qué protegen

**Firestore** ([`firestore.rules`](../firestore.rules))

- **Roles:** administrador = documento `administradores/{uid}` o custom claim `admin`. Nadie puede escribirse ese documento ni asignarse un rol en su perfil.
- **Solicitudes:** un usuario solo lee y crea las suyas, siempre en `pendiente`, con fechas del servidor y la matrícula de su perfil. En préstamo, el libro debe estar disponible; en devolución, el préstamo debe ser suyo y estar activo; en donación, las fotos son opcionales, pero si vienen, cada ruta debe ser la exacta.
- **Duplicados:** la clave `{tipo}_{libroId}` no puede existir antes y debe apuntar a la solicitud creada en el mismo lote.
- **Cancelación:** solo el dueño, solo desde `pendiente`, solo cambia `estado`, `fechaCancelacion` y `fechaActualizacion`, y libera su clave en el mismo lote.
- **Administrador:** solo transiciones válidas de la tabla anterior; *rechazada* exige comentario; una *cancelada* no se puede tocar; un préstamo aprobado debe apuntar a un préstamo creado en la misma transacción.
- **Préstamos:** solo se crean si el libro estaba disponible y queda no disponible en la misma operación, de modo que dos aprobaciones del mismo ejemplar no pueden pasar a la vez. Solo se cierran (`activo → devuelto`) si el libro vuelve a estar disponible.
- **Libros:** solo administradores; `disponible` debe ser booleano.
- **Perfil:** el usuario solo cambia `fotoUrl`, `correo` (igual al verificado en Firebase Auth) y sus claves activas.
- Las solicitudes **no se borran** (son historial). `movimientos`, `donaciones` y `solicitudesPendientes` quedan de solo lectura, salvo que el administrador puede borrar los candados ya migrados.

**Storage** ([`storage.rules`](../storage.rules))

- Fotos de donación: las ven solo el donante y los administradores. El donante las sube **antes** de crear la solicitud; después ya no se pueden reemplazar. Solo se aceptan `portada.jpg`, `contraportada.jpg` e `isbn.jpg`, de tipo `image/*` y de menos de 5 MB. El donante puede borrarlas si el envío falló o si canceló la solicitud.
- La foto de perfil ya no pasa por Storage (ver §6).
- El resto del bucket está cerrado.

---

## 4. Migración de datos

Antes de tocar nada se hizo un respaldo local de todas las colecciones en `respaldos/firestore-2026-12-05.json`. La carpeta está en `.gitignore` porque contiene datos personales: guárdala en un lugar seguro.

### Problemas encontrados en los datos actuales

| Problema | Qué hacer |
|----------|-----------|
| Libros con disponibilidad en dos campos (`estado` de texto y `disponible`) | Migración automática (abajo). |
| Hay 0 administradores | Paso 4 de §1. |
| Reglas abiertas | Paso 5 de §1. |
| Dos usuarios comparten la misma matrícula | Revisar a mano en `usuarios` cuál es la correcta. La app no puede decidirlo. |
| `matriculas` solo tiene índice para 1 de 3 usuarios | Se corrige sola: cada usuario inicia sesión **una vez con su correo** y la app crea su índice. |
| Solicitud de préstamo pendiente cuyo libro ya no existe ("Mi mami") | Rechazarla desde el panel de administración con el motivo. |
| 2 préstamos "Activo" en `movimientos` (versión anterior), uno de *Harry Potter*, que en `libros` figura como disponible | Confirmar con la biblioteca si esos libros siguen prestados. Si es así, recrearlos en `prestamos` desde la consola y poner el libro en `disponible: false`. |
| Un libro tiene el ISBN escrito dentro de `editorial` | Corregirlo a mano en la consola. |
| Documento antiguo en `donaciones` | Se conserva como historial, en solo lectura. |

### Migración desde la app (pantalla *Mantenimiento*, solo administradores)

La pantalla muestra primero una auditoría con todo lo anterior. Los pasos:

1. **Agregar «disponible» a los libros** *(seguro)*: escribe el booleano en los libros que solo tienen `estado` (`"Prestado"` = `false`, cualquier otro valor = `true`). No borra nada.
2. **Migrar bloqueos** *(seguro)*: copia a `usuarios/{uid}.solicitudesActivas` los candados de `solicitudesPendientes` cuya solicitud sigue pendiente. No borra nada.
3. **Eliminar el campo «estado»** *(destructivo)*: solo se habilita cuando todos los libros tienen el booleano, y pide confirmación.
4. **Eliminar `solicitudesPendientes`** *(destructivo)*: solo se habilita cuando no queda ningún candado pendiente por migrar, y pide confirmación.

Los pasos 3 y 4 son opcionales y **no se ejecutaron**: la app funciona igual con esos datos presentes. Hazlos solo cuando hayas comprobado que los pasos 1 y 2 terminaron bien.

---

## 5. Plantillas de correo

La app ya pide a Firebase los correos en español (`auth.setLanguageCode("es")` en `AuthRepository`). Firebase guarda una versión de cada plantilla **por idioma**, así que hay que editar la versión en español:

1. Authentication → **Templates** → icono de idioma (*Template language*) → **Español**.
2. En cada plantilla, el lápiz para editarla. *Nombre del remitente*: `Libris Mobile`. *Responder a*: el correo de la biblioteca, si se quiere recibir respuestas.
3. Los enlaces seguros no se escriben a mano: Firebase los inserta en `%LINK%`. Variables disponibles: `%APP_NAME%` (el nombre público del paso 1), `%EMAIL%`, `%NEW_EMAIL%`, `%DISPLAY_NAME%`.

### Restablecimiento de contraseña (*Password reset*)

**Asunto:** `Restablecimiento de contraseña | Libris Mobile`

```html
<p>Hola lector:</p>
<p>Recibimos una solicitud para restablecer la contraseña de tu cuenta de Libris Mobile asociada al correo %EMAIL%.</p>
<p>Para continuar con el proceso, haz clic en el siguiente enlace:</p>
<p><a href="%LINK%">Restablecer mi contraseña</a></p>
<p>Si no solicitaste este cambio, puedes ignorar este correo. Tu contraseña permanecerá sin modificaciones.</p>
<p>Gracias por utilizar nuestros servicios.</p>
<p>Equipo de Libris Mobile</p>
```

### Cambio de correo

La app usa `verifyBeforeUpdateEmail`: el enlace llega a la **dirección nueva** y el correo solo cambia cuando se abre. Firebase manda además un aviso a la dirección anterior con la plantilla *Email address change* (*Cambio de dirección de correo electrónico*).

**Asunto:** `Confirmación de cambio de correo | Libris Mobile`

```html
<p>Hola lector:</p>
<p>Recibimos una solicitud para actualizar el correo electrónico asociado a tu cuenta de Libris Mobile.</p>
<p>Para confirmar el cambio, haz clic en el siguiente enlace:</p>
<p><a href="%LINK%">Confirmar mi nuevo correo</a></p>
<p>Si no solicitaste esta modificación, puedes ignorar este correo y comunicarte con el administrador de la biblioteca si consideras que alguien está intentando modificar tu cuenta.</p>
<p>Gracias por utilizar nuestros servicios.</p>
<p>Equipo de Libris Mobile</p>
```

> **Hay que comprobarlo en la consola:** Firebase limita la edición del cuerpo de algunas plantillas de cambio de correo para evitar abusos. En la documentación pública no queda claro si el cuerpo de esta plantilla se puede editar. Si la consola solo deja cambiar el asunto y el remitente, configura esos dos campos: el resto lo envía Firebase en español gracias al idioma de la plantilla. Un cuerpo totalmente propio solo es posible generando el enlace con el Admin SDK (`generateVerifyAndChangeEmailLink`) en una Cloud Function y enviándolo con un servicio de correo propio. Eso requiere plan Blaze y un proveedor SMTP, y no está implementado.

### Remitente personalizado (por ejemplo, `noreply@librismobile.com`)

Hoy los correos salen de `noreply@libris-d171e.firebaseapp.com`. **No se cambió el remitente**: para hacerlo hace falta un dominio propio, que hoy no existe. La dirección `librismobile.com` es solo un ejemplo: no se comprobó si está disponible.

1. **Comprar el dominio** en un registrador (Google Domains ya no existe; sirven Cloudflare, Namecheap, GoDaddy…). Cuesta unos 10–15 USD al año.
2. Authentication → Templates → cualquier plantilla → lápiz → **Personalizar dominio** (*Customize domain*) → escribir el dominio.
3. Firebase muestra los **registros DNS** que hay que crear en el registrador:
   - un **TXT** de verificación de propiedad;
   - registros **CNAME** para **DKIM** (firma criptográfica de los correos);
   - la inclusión de Firebase en el registro **SPF**. Un dominio solo puede tener **un** registro TXT de SPF: si ya existe uno (por ejemplo, de Google Workspace), se agrega el `include:` al existente; no se crea un segundo.
4. Pulsar **Verificar**. La propagación tarda de minutos a 48 horas.
5. Ya verificado, en cada plantilla se elige el remitente `noreply@librismobile.com`.
6. Recomendado: crear también un registro **DMARC** (`_dmarc` TXT, por ejemplo `v=DMARC1; p=none; rua=mailto:…`) para que Gmail y Outlook no marquen los correos como spam.

Opcional: en *Personalizar URL de acción* se puede usar el mismo dominio para los enlaces (requiere Firebase Hosting en ese dominio). Si no se cambia, los enlaces siguen usando el dominio seguro de Firebase, que funciona bien.

---

## 6. Seguridad y decisiones

- Las contraseñas nunca se guardan: Firebase Auth las gestiona. "Mantener sesión iniciada" solo guarda un indicador booleano.
- El indicador de administrador guardado en el teléfono solo decide si se **muestra** la pestaña de administración. Cada lectura o escritura administrativa la vuelven a validar las reglas en el servidor.
- **Privacidad del índice de matrículas:** quien conozca una matrícula puede leer el correo asociado (es lo que permite iniciar sesión con matrícula sin un servidor propio). Alternativa más privada: una Cloud Function `resolverMatricula` (plan Blaze).
- `google-services.json` solo contiene identificadores públicos del cliente. Nunca se debe agregar una clave de cuenta de servicio al proyecto Android.
- **Foto de perfil local:** se guarda solo en el teléfono, en el almacenamiento interno privado de la app (`files/fotos_perfil/{uid}.jpg`), sin Storage ni Firestore. Persiste al cerrar la app y al cerrar sesión, pero no se sincroniza con otros dispositivos y se pierde si se desinstala la app o se borran sus datos.
- Fotografías: la app corrige la rotación EXIF, reduce el tamaño (perfil 720 px, donación 1600 px) y comprime a JPEG por debajo de 1,5 MB antes de guardar o subir. La cámara usa la app de cámara del sistema mediante `FileProvider`, por eso no se pide el permiso `CAMERA`.

---

## 7. Pruebas manuales recomendadas

Usa una cuenta de alumno (**A**) y otra de administrador (**B**).

1. **Login:** credenciales erróneas → error en el campo, sin animación. Credenciales correctas → libro girando, *"¡Bienvenido, [Nombre]!"*, luego el menú. Si se pulsa *Ingresar* dos veces, solo hay una transición.
2. **Navegación:** la barra inferior cambia entre Inicio, Catálogo, Solicitudes y Mi cuenta. En **B** aparece además *Admin*. Login y Registro no tienen barra.
3. **Foto de perfil:** Mi cuenta → icono de cámara → *Tomar foto* y *Elegir de la galería* → vista previa → *Usar foto*. Cierra la app y vuelve a abrirla: la foto sigue ahí. Desde el mismo icono, *Quitar fotografía* vuelve al avatar.
4. **Préstamo:** A pide un libro disponible. Pedirlo otra vez → *"Ya tienes una solicitud pendiente…"*. B lo aprueba → en A el estado cambia en tiempo real, el libro pasa a no disponible y aparece en "Mis préstamos activos".
5. **Doble aprobación:** dos alumnos piden el mismo libro y B aprueba ambas → la segunda falla con *"El libro ya no está disponible…"*.
6. **Devolución:** A solicita la devolución → el libro **sigue** no disponible → B confirma → el libro queda disponible y las dos solicitudes quedan *completada*.
7. **Donación:** se puede enviar solo con título, autor e ISBN. Si se agregan fotos y Storage está activado → B ve las miniaturas, las amplía, aprueba y después *Registrar en el catálogo* → el libro aparece en el catálogo.
8. **Cancelación:** A cancela una solicitud pendiente → pasa a *Cancelada* al instante. En B ya no hay acciones. Las fotos de una donación cancelada se borran de Storage.
9. **Rechazo:** B intenta rechazar sin comentario → error en el campo; con comentario → A lo ve en su historial.
10. **Reglas** (Firestore → Reglas → *Área de pruebas*): con el UID de A, simular `update` de una solicitud de otro usuario → denegado; simular `update` de `libros` → denegado.
