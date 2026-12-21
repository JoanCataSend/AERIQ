# Registro y administración de cuentas

Cómo se crean las cuentas de AERIQ, cómo se activan, cuándo caduca una invitación y a quién se avisa. Describe lo que hace el código (`server/AeriqCore.php`, `server/Invitaciones.php`, `auth.php`, `mobile-auth.php`, `server/FirebaseAuth.php`). Los diagramas de flujo de estas historias se mantienen aparte (tarea T83).

No hay registro abierto: nadie se crea una cuenta solo. Toda cuenta de organización la crea un administrador y llega por invitación.

## Quién da de alta a quién

Hay dos administradores con funciones distintas. Lo decide el servidor según los permisos de quien llama, nunca el formulario.

| Quién crea | Permiso | Qué crea | Campaña |
| --- | --- | --- | --- |
| Admin principal de la organización | `campanas.gestionar` | Campañas y un **admin de campaña** por campaña | La elige él al crear el admin |
| Admin de campaña | `equipo.gestionar` | **Operadores** de su campaña, uno a uno o importados desde Excel/CSV | Siempre la suya |

- El admin principal no crea operadores; el admin de campaña no crea campañas ni otros admins.
- Una campaña tiene como mucho un admin de campaña activo o con la invitación pendiente. Para cambiarlo, primero se desactiva o elimina el anterior.

## Registrar campañas

Solo el admin principal (`portal.php?action=campaign`).

1. Escribe nombre, zona, fechas de inicio y fin, distancia de interpolación (20–100 m) y umbrales de ozono.
2. La campaña queda **Próximamente** hasta su fecha de inicio, **Activa** entre inicio y fin, e **Inactiva** cuando termina.
3. Después asigna su admin de campaña (siguiente apartado).

El admin de campaña puede cambiar los ajustes de su campaña (mapa público, distancia de interpolación y umbrales) y **ampliar** su fecha de fin (`campaign-extend`: solo hacia delante, nunca en el pasado y como mucho un año más). El nombre, la zona y el inicio solo los cambia el admin principal.

## Alta de un admin de campaña

1. El admin principal abre «Admins de campaña» → «Asignar admin de campaña».
2. Escribe nombre, apellidos, correo, teléfono (opcional) y elige la campaña.
3. El servidor comprueba que el correo no tenga ya cuenta y que la campaña no tenga otro admin.
4. Se crea la cuenta **sin activar** y se envía la invitación por correo (ver «Invitación»).
5. El panel confirma con un aviso: «Cuenta de *Nombre* creada. Le hemos enviado la invitación a *correo*…».

## Alta de operadores

Es el mismo procedimiento con otras opciones: lo hace el admin de campaña y la campaña es siempre la suya.

1. El admin de campaña abre «Equipo» → «Añadir operador».
2. Escribe nombre, apellidos, correo y teléfono (opcional), **o** importa una lista:
   - Excel (`.xlsx`) o CSV con las columnas Nombre, Apellidos, Correo y Teléfono (opcional). Hay plantilla para descargar.
   - Antes de crear nada, la web enseña cada fila con su estado: falta un dato, correo mal escrito, repetido en el archivo o que ya tiene cuenta.
   - Solo se crean las filas correctas (máximo 200 por archivo). Cada una recibe su invitación; si una falla, las demás siguen.
3. Se crea la cuenta **sin activar** y se envía la invitación.
4. Después el admin le asigna un sensor desde «Sensores».

## Invitación

- El correo lleva una **contraseña temporal única** y el enlace para entrar.
- Dura **24 horas** (`AERIQ_INVITATION_HOURS` en el servidor, entre 1 y 168).
- Mientras no caduca, el estado en la tabla es **Invitación pendiente** (amarillo).

### Cuándo caduca y qué pasa

- Caduca si pasan las horas de la invitación sin que la persona elija su contraseña ni entre con Google.
- Con la invitación caducada la persona **no puede entrar** (ni con la contraseña temporal ni con Google) y el estado pasa a **Invitación caducada** (rojo).
- La cuenta no se borra. El admin puede **reenviar la invitación**: genera otra contraseña temporal, empieza otro plazo y la persona recibe un correo nuevo. También puede eliminarla (sin historial se borra del todo).

## Activar la cuenta

Historia aparte de la de registro. Ver [HU01b](#hu01b--activación-de-la-cuenta).

## Avisos por correo a quien gestiona la cuenta

| Qué pasa | Quién recibe el correo | Cuándo se envía |
| --- | --- | --- |
| Un **operador** activa su cuenta | Los admins de campaña activos de su campaña | Al momento de activarla |
| Un **admin de campaña** activa su cuenta | El admin principal (cuentas activas con `campanas.gestionar`) | Al momento de activarla |
| Caduca la invitación de un **operador** | Los admins de campaña activos de su campaña | La siguiente vez que alguien usa el panel web o la app |
| Caduca la invitación de un **admin de campaña** | El admin principal | La siguiente vez que alguien usa el panel web o la app |

- El correo nombra a la persona, su correo, su función y su campaña, con un botón al «Equipo».
- **Una sola vez**:
  - la activación se avisa solo cuando la cuenta pasa de «sin activar» a activa, no en cambios de contraseña posteriores;
  - la caducidad se marca en `usuarios.invitacion_avisada_en` antes de enviar, y solo envía quien la marca (dos peticiones a la vez no repiten el correo). Reenviar la invitación borra la marca: si la nueva también caduca, se vuelve a avisar.
- El servidor no tiene tareas programadas. Por eso las caducidades se buscan cada vez que se abre el panel web (`portal.php?action=dashboard`) o la app pide sus asignaciones (`GET field.php`), como mucho 20 por vez y solo las que caducaron en los últimos 7 días (así, al poner al día una base antigua no llegan avisos de invitaciones de hace meses).
- Si el correo falla, la cuenta se activa igual y el panel abre igual: el fallo queda en el log del servidor.

Bases que ya tienen datos necesitan la columna nueva (está en `src/database/3-actualizar.sql`):

```sql
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS invitacion_avisada_en DATETIME NULL AFTER invitacion_expira_en;
```

Sin ella el resto sigue funcionando, pero no se avisa de las caducidades.

## Historias de usuario

### HU01 – Registro de cuentas de una organización

Como administrador de una organización, quiero dar de alta a las personas de mi equipo, para que puedan usar AERIQ con una cuenta autorizada.

1. El admin principal registra campañas y asigna un admin de campaña a cada una desde el panel web.
2. El admin de campaña da de alta a los operadores de su campaña desde el panel web, uno a uno o importando un Excel o CSV.
3. Al crear una cuenta, la persona recibe un correo con las instrucciones de acceso y una contraseña temporal; el panel confirma a quién y a qué correo se ha enviado.
4. Cada cuenta queda vinculada a su organización y campaña, con solo los permisos de su función; la función y la campaña las decide el servidor, no el formulario.

### HU01b – Activación de la cuenta

Como persona invitada, quiero activar mi cuenta con la invitación que me ha llegado, para empezar a usar AERIQ.

1. La cuenta está **sin activar** hasta que la persona entra con la contraseña temporal y elige una suya, o entra con su cuenta de Google con el mismo correo.
2. Al activarla, la contraseña temporal deja de servir y la cuenta pasa a **Activa**.
3. Si la invitación ha caducado (24 horas), no puede activarla y se le pide que contacte con su organización; el admin puede reenviársela.
4. Quien gestiona la cuenta recibe un correo cuando se activa y otro si la invitación caduca, una sola vez cada uno.
