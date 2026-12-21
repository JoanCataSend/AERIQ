# Contratos API AERIQ

Las rutas se publican en `https://jcatsen.upv.edu.es/AERIQ/` (por ejemplo, `auth.php` y `mobile-auth.php` están en `httpdocs/AERIQ/`). El esquema completo está en [1-instalar.sql](../src/database/1-instalar.sql); no depende de tablas antiguas. Fechas UTC, JSON y HTTPS para sesiones/operaciones privadas.

## Cuentas

Web: `auth.php?action=session` devuelve `csrf,user`. Los POST `login,google,logout,forgot,reset-password,profile,change-password` mantienen el contrato existente, cookie segura y `X-CSRF-Token`.

**Contraseña nueva** (`reset-password`, `change-password`, web y móvil; T33): al menos 8 caracteres, con una mayúscula, una minúscula, un número y un símbolo (máximo 256). Si no cumple, responde 422 con `error` («La contraseña no es segura. Le falta: …»), `field: "password"` y `missing` (lista de lo que falta). La web y la app enseñan los mismos requisitos mientras se escribe, pero el que decide es el servidor (`auth_password_missing`).

**Recuperar** (`forgot`, web y móvil; T34): solo para cuentas existentes. Si el correo no tiene cuenta responde 404 («No hay ninguna cuenta de AERIQ con ese correo…»); si la cuenta está desactivada, 403. Si existe, envía un correo con un código de seis cifras y un enlace a `recuperar.html#email=…&code=…` que abre el paso de la contraseña nueva ya relleno. Código y enlace caducan a los 10 minutos, admiten 5 intentos y se borran al usarse (un solo uso). El límite de 4 peticiones por hora y correo se mantiene.

**Comprobar el enlace** (`auth.php?action=check-reset`, POST `email,code`): la web lo llama nada más abrir el enlace de recuperación, para decir al momento si ya no sirve en vez de esperar a «Guardar». Responde `ok,valid,state,message`; `state` es `valido`, `caducado` (también si ya se usó o no hay código) o `incorrecto`. No consume el código; un código incorrecto cuenta como intento y tiene su propio límite de peticiones (`reset-check`).

**Correos** (T32, T35-T37): todos salen en texto y HTML corporativo (`server/AeriqMail.php`: logo, colores y pie de AERIQ, maquetado con tablas para Gmail y Outlook). Los enlaces y el logo usan la dirección pública de la web: variable de entorno `AERIQ_PUBLIC_URL`, `public_url` en `MailConfig.php` o, si no hay ninguna, la carpeta del script en `SERVER_NAME`. La invitación trae el botón «Establecer mi contraseña», que abre `cambiar-clave.html#email=…&temporal=…`: entra con la clave temporal y cambia la contraseña en un solo paso. Correo y clave van tras `#`, así que no llegan al servidor en la URL ni a sus registros. No hay autoregistro: las cuentas las crea un administrador desde el portal de la organización. `auth.php?action=firebase-config` devuelve la configuración pública de Firebase y si el botón de Google está listo.

Móvil: `mobile-auth.php` reutiliza acciones de cuenta; las protegidas utilizan `X-AERIQ-Token`. Login y recuperación pueden devolver `token,user`; el cambio de contraseña rota el token. Los tokens se guardan como hash en `sesiones_moviles`. `google` recibe `idToken` de Firebase. `social-login` ya no acepta correos sin comprobar: responde `410` hasta que Android envíe un token real. No existe `register` móvil: las cuentas las crea la organización.

La acción `google` verifica la firma RS256 del ID token con los certificados públicos de Google, comprueba emisor, proyecto, caducidad y proveedor `google.com`, y busca el UID en `identidades_externas` (proveedor `firebase`). En el primer acceso exige que el correo verificado coincida con una cuenta creada por el administrador; nunca registra correos nuevos. Si la invitación sigue vigente, la activa y anula la contraseña temporal. Si la cuenta está desactivada o invitación caducada, rechaza el acceso.

`user` incluye `role` (código del rol, p. ej. `admin`), `roleName` (nombre visible), `permissions` (lista de permisos que concede el rol según `rol_permisos`), `organizationId`, `organization` y `mustChangePassword`. Los clientes deciden qué mostrar con `permissions`, no comparando nombres de rol: así un rol nuevo funciona sin cambiar la web ni la app. Una cuenta invitada está inactiva y solo puede sustituir su contraseña antes de la caducidad. Cada alta genera una contraseña temporal aleatoria e independiente; solo se persiste su hash y se envía al destinatario de la invitación. El usuario debe cambiarla en el primer acceso. La invitación vence a las 24 h por defecto; `AERIQ_INVITATION_HOURS` permite 1–168 h. Recuperar por correo permite activar un acceso caducado. No se permite operar antes de activar la cuenta. La misma invitación se puede aceptar con Google usando exactamente el correo registrado por el administrador.

## Organización: `portal.php?action=…`

| Acción | Método / función | Datos |
| --- | --- | --- |
| `dashboard` | GET `informes.ver` | `workers` (con `rol`, `rol_nombre`, `puede_medir`), `campaigns` (con `zona` y umbrales de ozono), `devices` (con `modelo`), `zones`, `roles` asignables y `thresholds` de referencia |
| `worker` | POST admin principal (crea un admin de campaña, `campaign` obligatorio) o `equipo.gestionar` (crea un operador de su campaña) | `name,last,email,phone?`, y `campaign` en el primer caso; el rol lo decide el servidor. `message` nombra a la persona y el correo de la invitación (T80). Antes: `role` (`phone` vacío o 9 cifras que empiezan por 6, 7, 8 o 9; igual en `worker-edit`); `role` debe ser un código de `roles` con `asignable=1` (hoy trabajador o analista) |
| `campaign` | POST `organizacion.gestionar` | `id?`, `name,zone,start,end,active,public,radius,medium,high`. `zone` es el nombre: se reutiliza la zona si existe. `medium/high` se guardan en `campana_umbrales` |
| `device` | POST `organizacion.gestionar` | `id?`, `name,address,worker,campaign,active,simulated`; `worker` debe tener el permiso `mediciones.registrar` |
| `device-delete` | POST `equipo.gestionar` | `id`. Solo sensores de la campaña de quien llama. Sin mediciones reales, borra el sensor con sus asignaciones, lecturas simuladas y baterías (`deleted=true`); con mediciones reales no se pierden: lo da de baja y cierra su asignación (`deleted=false`). Respuesta `ok,deleted,message` |
| `worker-delete` | POST admin principal (sus admins de campaña) o `equipo.gestionar` (sus operadores) | `id`. Sin historial (ninguna asignación ni aviso) borra la cuenta: también cancela una invitación sin usar. Con historial la anonimiza y desactiva (`Cuenta eliminada`, correo libre, sin campaña), cierra su asignación y sus sesiones; sus lecturas conservan la asignación histórica. Respuesta `ok,message` |
| `campaign-settings` | POST `equipo.gestionar` | `public,radius,medium,high` de la campaña de quien llama. T79/T80: 422 con mensaje y `field` si `medium`/`high` no están entre 0 y 500 ppb (`medium`/`high`), si `high` no supera a `medium` o si `radius` no es un entero de 20 a 100 m (`radius`) |
| `campaign-extend` | POST `equipo.gestionar` | T79: `end` (`YYYY-MM-DD`). Amplía la fecha de fin de **su** campaña: solo hacia delante (posterior al fin actual), no en el pasado y como mucho un año más que el fin actual; si no, 422 con `field: end`. Respuesta `ok,id,end,message`. Nombre, zona e inicio siguen siendo del admin principal (`campaign`) |
| `worker-import` | POST `equipo.gestionar` (no el admin principal) | T81: `rows` (1–50 por petición; la web parte la lista de un archivo, hasta 200 personas, en tandas de 50 porque el cuerpo admite 16 KB) con `name,last,email,phone?` cada una. Cada fila pasa por el mismo alta que `worker` (operador de la campaña de quien llama, con su invitación); una fila con error no para a las demás. Respuesta `ok,created[{row,id,email}],errors[{row,email,error}],message`. Límite: 40 peticiones por hora y cuenta |
| `readings` | GET `informes.ver` | `type` (14, 12 o `all`), `campaign,devices` (IDs con comas), `zone` (nombre de zona), `from,to`. Cada fila incluye `tipo`; los umbrales son `null` en magnitudes sin umbral (temperatura). Solo lecturas válidas; aparte, `discarded` lista (máximo 500) las descartadas del mismo filtro con `motivo_descarte`, para el bloque «Mediciones descartadas» del informe (no se incluye al exportar CSV) |
| `map` | GET `mapa.organizacion` | Mismo formato de mapa público (también `magnitude`) y, además, `dispositivo_id` y `dispositivo` (nombre del sensor) en cada medición, para dibujar la ruta de un sensor. Sin `informes.ver` solo ve sus propias asignaciones |
| `compare` | GET `informes.ver` | T73: `period` (24, 168 o 720 horas). Mismo cálculo y formato que `public.php?action=compare`, pero con los datos de **la campaña de quien llama** (publicados o no) y nada de otras campañas u organizaciones; cada zona lleva además `campana` (nombre). 403 sin `informes.ver`; 422 con otro periodo |
| `my-campaign` | GET `mediciones.registrar` | Ficha de «Mi campaña» del operador (`campaign`, `admins`, `sensor`, `readings`) y, desde el Sprint 3, `activity`: el mismo resumen que `field.php?action=summary` |
| `requests` | GET `solicitudes.gestionar` | `requests` (con `servicio`, `servicio_nombre`, `estado`, `estado_nombre`, `objetivos`, `resultados` e `historial`) y `states` (catálogo ordenado) |
| `request-status` | POST `solicitudes.gestionar` | `id,status`; `status` es un código de `estados_solicitud` (`pendiente`, `en_revision`, `respondida`, `cerrada`). Solo hacia delante en el orden del catálogo (T38): volver atrás o cambiar una cerrada devuelve 409. Cada cambio queda en `solicitudes_historial` con la persona y la fecha y envía un correo al solicitante (T37), de cierre si el estado es final. Respuesta `ok,changed,estado,estado_nombre,mailed,message`; un fallo del correo no deshace el cambio (`mailed:false`) |
| `request-reopen` | POST `solicitudes.gestionar` | `id`. Solo para solicitudes cerradas (si no, 409): vuelve a `en_revision`, lo apunta en el historial y avisa por correo al solicitante. En `requests`, cada entrada del historial lleva `reapertura: true` cuando sale de un estado final |

**Avisos (HU36)**: `notices` (GET: `notices` con `asunto,estado,estado_nombre,con_nombre,con_rol,ultimo,nuevo,actualizado_en`, `unread`, `contacts` —a quién puedes escribir— y `states`), `notice-unread` (GET: `unread`), `notice&id=` (GET: `notice` y `messages`; abrirlo lo marca como visto), `notice-create` (POST `to,subject,message`), `notice-reply` (POST `id,message`) y `notice-close` (POST `id`). Para cualquier cuenta de una organización (403 si no tiene). Quién escribe a quién lo decide el servidor (`server/Avisos.php`): el admin principal con admins de campaña y operadores; el admin de campaña con sus operadores y el admin principal; el operador con su admin y el admin principal (403 «No puedes enviar avisos a esa persona»). Solo las dos personas del aviso lo leen (404 para el resto). Estados en `estados_aviso`: abierto, respondido (contesta la otra persona) y cerrado; responder a uno cerrado lo reabre. Asunto hasta 160 caracteres y mensaje hasta 4.000.

Todo POST del panel requiere CSRF. El rol, sus permisos y la organización se consultan en servidor. Las asignaciones preservan su histórico; dar de baja no borra mediciones. Fechas de campaña `YYYY-MM-DD`, radio 20–100 m (T61; `campaign-settings` y `campaign` devuelven 422 fuera de ese rango) y umbrales de ozono en ppb. Un informe de más de 10.000 filas devuelve 413 y pide acotar el filtro.

## Campo Android: `field.php`

Requiere el permiso `mediciones.registrar` (igual que `sensor-link.php`). GET devuelve `assignments` vigentes (y, de paso, avisa por correo de las invitaciones caducadas pendientes de avisar: T77, ver [registro y cuentas](registro-y-cuentas.md)), con `zona`, `umbral_medio` y `umbral_alto` del ozono (los de la campaña o, si no tiene, los de referencia). GET `?action=history` devuelve hasta 1.000 lecturas válidas de las asignaciones actuales y anteriores del trabajador. Se valida token, activación y función.

POST incluye:

```json
{"eventId":"014be610-334a-49cb-8f78-345af82a2551","deviceId":1,"assignmentId":1,"campaignId":1,"address":"D0:00:00:00:00:01","type":14,"unit":"ppb","value":68,"capturedAt":"2026-11-03T12:00:00.000Z","counter":7,"rssi":-60,"latitude":38.99665,"longitude":-0.166,"accuracy":5}
```

GET `?action=summary` (T72): resumen de actividad de quien llama, `summary` con `semana` (últimos 7 días), `mes` (últimos 30) y `total`, cada uno con `segundos`, `metros` y `mediciones`, y `periods` (rótulos). Solo cuentan lecturas de ozono válidas y reales que ya están en el servidor. El tiempo suma los intervalos entre lecturas seguidas del mismo sensor separadas como mucho 10 minutos; la distancia usa las mismas reglas que la app (`WorkScreens.distanceToday`): posiciones con precisión ≤ 30 m del mismo sensor y asignación, tramos de ≤ 2 min, de al menos 5 m (o la precisión media) y a ≤ 8 m/s. Cálculo en `server/Actividad.php`.

POST `?action=battery` ya no guarda nada (T56, Sprint 3): responde 410 para que una app antigua no lo confunda con una medición. La app actual no envía la batería.

POST `?action=share` es el interruptor «Compartir con la red»: `deviceId,share` (`true`/`false`). Exige el sensor asignado a quien llama y activo (403 si no). Si su asignación está en la **campaña personal** de esa persona («Mis mediciones · <id>», la que crea `sensor-link.php`), pone `campanas.publicar` a `share`: sus mediciones de ozono con GPS entran o salen del mapa público. Una campaña creada por la organización no cambia. Respuesta `ok,personal,published,message`. La app lo envía con `true` cada vez que se activa el envío (también al elegir el sensor) y con `false` solo cuando la persona apaga el interruptor; cerrar sesión o cambiar de sensor no despublica.

Las asignaciones del GET y los `devices` de `portal.php?action=dashboard` ya no incluyen la batería (`bateria_pct`, `bateria_en`). La tabla `lecturas_bateria` se conserva solo con el histórico.

GPS es opcional como conjunto. El servidor consulta el rango/unidad de `magnitudes`, rechaza (422) una magnitud que el modelo del sensor no mide (`modelo_magnitudes`), comprueba asignación y fechas, y toma la procedencia del sensor. `assignmentId` y `unit` se comprueban si se incluyen; la app actual siempre los envía. No se permite que un cliente elija otra organización o declare su lectura como real.

**Validación de valores (HU35)**: la lectura se guarda siempre (cualquier entero del contrato BLE, −32768 a 65535), pero se marca `valida=0` con `motivo_descarte` cuando está fuera del rango de `magnitudes` (`fuera_de_rango`: ozono 0–500 ppb, temperatura −20–70 °C) o cuando salta más de `salto_maximo` (ozono 100 ppb, temperatura 10 °C) respecto a la media de las 5 lecturas anteriores de la misma asignación en los últimos 10 minutos, con al menos 3; la media cuenta las anómalas pero no las fuera de rango, así que un cambio real de nivel se alcanza en dos o tres lecturas (`anomala`). Las descartadas no salen en el mapa, historial, informes ni CSV; quedan registradas y se ven en el informe. Las asignaciones del GET incluyen `o3_minimo,o3_maximo,temperatura_minima,temperatura_maxima` para que la app avise al momento.

El UUID de evento se genera una sola vez y se reutiliza al reintentar. Respuesta: `ok,id,eventId,duplicate,valid,reason` (`reason` es `null` o el motivo de descarte). Reutilizar el evento con datos diferentes devuelve 409; cambiar de asignación no reasigna lecturas históricas.

## sensor de la campaña desde Android: `mobile-team.php`

Para el admin de campaña (permiso `equipo.gestionar`) con el token del móvil (`X-AERIQ-Token`). Es otra puerta a la misma lógica que el panel web: no añade reglas ni permisos.

- GET devuelve `campaign` (`id,nombre`), `operators` (quienes pueden medir en su campaña: `id,nombre,sensor,activo,pendiente`, sin correo ni teléfono) y `devices` (sensor de su campaña: `id,nombre,direccion_ble,trabajador_id,trabajador,activo,simulado,ultima_medicion`). Sale de `aeriq_dashboard()`.
- POST registra o reasigna un sensor con `aeriq_device_save()`, igual que `portal.php?action=device`: `id?` (para un sensor ya registrado), `name,address,worker,active,simulated`. Solo a operadores de su campaña; un sensor por operador (si el operador llevaba otro, ese queda libre) y la asignación anterior del sensor se cierra.
- Errores: 401 sin sesión, 403 sin `equipo.gestionar` (operador o admin principal), 404/409 si el sensor no es de su campaña o ya existe, 422 si la MAC o los campos no son válidos.
- GET `?action=compare&period=24|168|720` (T73): la comparación de zonas de su campaña, igual que `portal.php?action=compare`. Exige `informes.ver` (403 si no) en vez de `equipo.gestionar`.

La app Android lo usa en Panel → «Asignar un sensor con el móvil»: busca los sensor por Bluetooth para no teclear la MAC. El operador recibe la asignación en `GET field.php` al abrir su app.

## Avisos desde Android: `mobile-avisos.php`

Las mismas acciones y reglas que los avisos de `portal.php` (`?action=notices|notice-unread|notice&id=` por GET y `notice-create|notice-reply|notice-close` por POST JSON), con el token del móvil (`X-AERIQ-Token`) en vez de cookie y CSRF. La app lo usa en Cuenta → Avisos.

## Público: `public.php`

GET `?action=map&mode=real|simulated&hours=24|168|0&magnitude=ozono|temperatura` devuelve `measurements,mode,hours,truncated,magnitude`; `0` significa histórico completo dentro del límite. `magnitude` (T69) es opcional y por defecto `ozono`; con `temperatura` devuelve la temperatura del sensor en °C con `umbral_medio` y `umbral_alto` a `null` (no tiene niveles de calidad del aire); otro valor devuelve 422. Cada medición lleva `magnitud`. Solo incluye lecturas válidas con coordenadas y publicación de campaña autorizada. De cada celda de unos 2,5 m por campaña solo se envía la lectura más reciente (el mapa ya une las que están a menos de 5 m), así un sensor que pasa horas quieto no ocupa el cupo y no deja fuera los recorridos. Máximo 10.000 lecturas recientes del filtro, sin identidad del trabajador ni del sensor: con el mapa público no se puede reconstruir el recorrido de nadie.

GET `?action=compare&period=24|168|720` (T73, por defecto 168) compara zonas con los datos publicados, sin cuenta. Una zona es la de una campaña; se calcula con **todas** las lecturas de ozono válidas con GPS del periodo (no con la última por celda del mapa). Real y simulado nunca se mezclan: cada zona va también por origen. Respuesta `period,source` (`publico` o `campana`), `buckets` (24 tramos de 1 h, o 7/30 de un día), `bucketSeconds`, `start` (UTC), `minimum` (3) y `zones`: `key,zona,campaignId,simulado,unidad,mediciones,puntos,media,minimo,maximo,suficiente,serie` (`serie`: media por tramo o `null`). `suficiente` exige al menos 3 lecturas en 3 puntos distintos (celdas de ~2,8 m). Primero las zonas con datos suficientes y más lecturas. Cálculo en `server/Comparacion.php`.

GET `?action=stations&lat=…&lon=…` (T75/HU45) devuelve las estaciones oficiales de calidad del aire de la Red Valenciana de Vigilancia y Control de la Contaminación Atmosférica (RVVCCA, Generalitat Valenciana; datos abiertos, sin clave) a menos de 25 km del punto, con su media horaria más reciente de las últimas 6 h (máximo 15, las más cercanas). Solo cubre la Comunitat Valenciana. Respuesta `available,source,sourceShort` (`RVVCCA · GVA`), `sourceUrl,radius,stations` y, si `available` es `false`, `reason` (la RVVCCA no responde o ha cambiado su página): siempre 200 para que el mapa siga. Cada estación: `id,code,name,locality,latitude,longitude,owner,provider,attribution` (`name,url`: la red y la ficha de la estación), `updatedAt` (UTC) y `readings` (`gas`: `o3,no2,pm25,pm10,so2,co`; `label,value,units,at`). Las unidades son las de la estación (µg/m³; el CO en mg/m³); no se convierten ni se mezclan con AERIQ, no se guardan en la base de datos ni entran en la interpolación. Origen: la lista de estaciones activas sale de la página «Últimos datos» de rvvcca.pica.gva.es y las medias horarias (en UTC) de la misma descarga JSON que enlaza esa web, para todas las estaciones a la vez. Caché en `server/.estaciones-cache/`: la lista 24 h y las lecturas 15 min; si la RVVCCA falla se usa la última copia. Máximo 120 consultas por hora y dirección. Cálculo en `server/Estaciones.php`. Hasta el 21/12/2026 la fuente era OpenAQ, que dejó de traer datos recientes de España; `EstacionesConfig.php` ya no se usa.

GET `?action=services` devuelve los catálogos del formulario comercial:
- `services`: código, nombre, descripción y `mide_superficie` de cada servicio activo (`kits`, `estudio`, `asesoramiento`), ordenados por `servicios.orden`.
- `orgTypes`, `objectives` y `results`: código y nombre de los tipos de organización, de los objetivos de medición y de los resultados o informes que se pueden pedir (`resultados_solicitud`), solo los activos.
- `provinces`: provincias de España (por ahora solo se atiende España).
- `durations`: duraciones que se ofrecen para un estudio.

POST `?action=request` (máximo 8 por hora y dirección):
- Obligatorios: `interest` (código de servicio), `orgType`, `entity`, `contact`, `email`, `municipality`, `province` (de `provinces`), `needs` (máximo 6.000 caracteres) y `consent: true`. `zone` y `objectives` (lista no vacía de códigos) son obligatorios solo en servicios con `mide_superficie` (estudio); en kits y asesoramiento son opcionales (T78: el formulario por pasos ya no los pide ahí) y, si llegan, se validan y se guardan igual.
- `results` es opcional: lista (máximo 20) de códigos de `results` con los resultados o informes que espera el cliente. Un código que no existe devuelve 422 con `field: "results"`.
- `phone` es opcional. Si se envía, son 9 cifras que empiezan por 6, 7, 8 o 9, sin prefijo ni espacios.
- Solo en servicios con `mide_superficie` (estudio): `duration` (de `durations`) es obligatoria; `surface` (m², mayor que 0) y `startMonth` (`AAAA-MM`, no anterior al mes actual) son opcionales; desde T78 la web ya no envía `startMonth`, pero se sigue aceptando. En el resto de servicios estos campos se ignoran.
- No se pide cantidad de sensor: la recomienda Código Norte.
- `website` es un campo trampa. Si llega con texto, se responde 201 sin guardar nada.

Un error de validación devuelve 422 con `error` y `field` (el campo que hay que revisar). La solicitud nace en el primer estado del catálogo, guarda sus objetivos en `solicitud_objetivos` y sus resultados pedidos en `solicitud_resultados`, y se registra en `solicitudes_historial`. Devuelve número y confirmación de registro (`ok,id,mailed,message`); `message` avisa de que el presupuesto definitivo se enviará después de revisar las necesidades del estudio, igual que la pantalla de confirmación y el correo al solicitante. El solicitante recibe un correo de confirmación con el número y un resumen de lo que ha pedido (T36); si ese correo falla, la solicitud sigue guardada y `mailed` es `false`. Además se envía la solicitud completa por correo al buzón comercial (`codigonorte.aeriq@gmail.com` por defecto, o la variable de entorno `AERIQ_COMMERCIAL_EMAIL`), con `Reply-To` al correo del cliente. El fallo de ese correo no revierte la solicitud guardada.

## Asistente: `assistant.php`

POST JSON `message` (1–500 caracteres) y, opcional, `conversationHistory`: lista de `{role,content}` con `role` `user` o `assistant` (se usan los 6 últimos, 500 caracteres de cada uno; la petición completa no puede pasar de 16 KB).

Identidad: sin sesión responde con datos públicos. Android envía `X-AERIQ-Token`; la web, su cookie y `X-CSRF-Token`. No se acepta el token en el cuerpo.

Respuesta 200:

```json
{"reply":"…","measurements":[{"zona":"Playa de Gandia","calle":"Carrer de Cibeles","municipio":"Gandia","valor":84,"unidad":"ppb","fecha":"2026-12-06T12:05:00Z","media":62.3,"maximo":87,"mediciones":24,"nivel":"moderado","nivelMaximo":"moderado","umbralMedio":60,"umbralAlto":100,"origen":"simulado","estado":"valida"}],"needsClarification":false,"scope":"publico"}
```

`reply` es la respuesta en texto plano (puede llevar saltos de línea en los pasos de un tutorial). Cuando habla del ozono incluye la media en ppb, el nivel, los umbrales y un consejo; sus cifras siempre salen de `measurements`. En preguntas del tiempo (Open-Meteo) o de uso, `measurements` va vacío. `umbralMedio` y `umbralAlto` son los umbrales de la campaña con los que se calcula `nivel`. `valor` y `fecha` son de la última medición (UTC); `calle` y `municipio` pueden ser `null`. Primero van las filas reales y después las simuladas (`origen`). `zona` es el lugar según las coordenadas (el preguntado o el pueblo de alrededor), no la zona de la campaña. `needsClarification` indica que falta la zona o las fechas. `scope` es `publico` u `organizacion`.

Errores `{error, retryable, field?}`: 400 petición no válida, 401 token caducado, 403 CSRF, 428 cuenta sin activar, 429 más de 20 preguntas en 5 minutos, 500 y 503 (la IA no responde) con `retryable: true`. Los 400 de JSON mal formado y los 429 solo llevan `error`. La primera respuesta puede tardar bastante mientras se carga el modelo: usa 5 minutos de espera máxima en el cliente. Ver [asistente](asistente.md).

## Adaptador de consultas anteriores

`api.php?accion=health` comprueba conexión/esquema (`aeriq-unificado-v2`); `tipos` expone magnitudes. `dispositivos`, `medidas` y `ultima` necesitan una sesión con `informes.ver` y se proyectan desde el esquema único. No hay inserción anónima de compatibilidad: las escrituras usan el endpoint autenticado de campo.
