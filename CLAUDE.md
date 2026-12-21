# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Proyecto

AERIQ (producto) · sensor (sensor de ozono) · Código Norte (empresa). Proyecto académico PBIO (UPV). Toda la documentación y los nombres del dominio/esquema están en español; mantén ese idioma.

Flujo completo: **sensor (firmware nRF52840) → anuncios BLE iBeacon → app Android → API PHP → MariaDB → web y mapas.**

## Comandos

Desde la raíz del repositorio (Windows/PowerShell; Python 3.9+):

```powershell
python scripts/audit-repository.py                 # estructura, enlaces de docs, secretos, sintaxis JS/PHP, SHA-256 de recursos originales
node scripts/tests/aeriq-domain.test.js            # dominio JS: IDW, estadísticas, CSV (sin DOM)
node scripts/tests/ui-contract.test.js             # prueba DOM con jsdom y API falsa (ver abajo)
node scripts/tests/map-interpolation.test.js       # mapa en jsdom: zonas estimadas, sin datos y radio (doc/interpolacion.md)
python scripts/tests/integration-aeriq.py --php C:/xampp/php/php.exe --mysql-bin C:/xampp/mysql/bin   # PHP+MariaDB aislados (desfasada: roles antiguos)
python -X utf8 scripts/tests/integration-sprint3.py   # Sprint 3 con 1-instalar + 2-simulacion: mapa temperatura, radio, comparar zonas, actividad
python -X utf8 scripts/tests/integration-sprint4.py   # Sprint 4: ampliar campaña, rangos, importar operadores, correos de invitación (una vez), solicitud de kit
php scripts/tests/actividad-unit.php; php scripts/tests/comparacion-unit.php; php scripts/tests/estaciones-unit.php
python -X utf8 scripts/tests/integration-asistente.py  # asistente con IA falsa; --servir deja la web con datos simulados y Ollama real
php scripts/tests/google-auth-unit.php
python scripts/tests/google-auth-live.py           # solo envía un token inválido al despliegue real
node scripts/tests/preview-aeriq.js                # vista previa estática con respuestas ficticias en 127.0.0.1:8766 (sin PHP); --invitado: sin sesión en :8767
python scripts/servir-local.py                     # src/web con PHP y MariaDB reales (XAMPP) en 127.0.0.1:8771; base aislada en .local-backups/web-local (--reiniciar)
python scripts/generar-simulacion-ciudades.py      # regenera src/database/4-simulacion-ciudades.sql (calles y edificios de OSM en caché en .local-backups/osm-ciudades)
node scripts/estudio-hdr.mjs                       # regenera assets/estudio-aeriq.hdr, la luz de estudio de los visores model-viewer
node scripts/render-explode.mjs                    # regenera tapa/carcasa de la vista explosionada desde el GLB (three y three-mesh-bvh en .local-backups/test-tools + Chrome)
```

jsdom se instala solo como herramienta local, nunca como dependencia de la web:
`npm install --prefix .local-backups/test-tools jsdom --no-audit --no-fund`

Android (desde `src/android/`):

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --offline --console=plain
.\gradlew.bat :app:testDebugUnitTest --tests "com.aeriq.app.ble.IBeaconParserTest"   # una sola clase
```

Firmware: `arduino-cli compile --fqbn adafruit:nrf52:sparkfunnrf52840mini src/firmware/NodoO3`. Sus pruebas lógicas se compilan a WebAssembly con clang y se ejecutan con `node src/firmware/tests/run.mjs` (pasos exactos en `src/firmware/README.md`).

Empaquetado para Plesk: `python scripts/build-plesk-package.py` (salida en `.dist/`).

## Arquitectura

### Web/API (`src/web/`, es la raíz desplegable tal cual)

HTML/CSS/JS sin framework ni build; PHP sin framework. `styles.css` es el CSS compartido. Endpoints delgados que delegan en `server/`:

| Endpoint | Uso | Autenticación |
|---|---|---|
| `auth.php` | Cuentas web (login, Google, recuperación, perfil) | cookie + cabecera `X-CSRF-Token` |
| `mobile-auth.php` | Cuentas Android | `X-AERIQ-Token` (hash en `sesiones_moviles`) |
| `portal.php?action=…` | Panel de organización, flota, informes, solicitudes | sesión + rol + CSRF en POST |
| `field.php` | Asignaciones, historial e ingesta de lecturas desde Android | token móvil, rol trabajador/admin |
| `mobile-team.php` | Admin de campaña en Android: listar operadores y sensor, registrar/asignar sensor (reutiliza `aeriq_device_save`) | token móvil + `equipo.gestionar` |
| `mobile-avisos.php` | Avisos entre personas desde Android (misma lógica que `portal.php?action=notice…`, `server/Avisos.php`) | token móvil, cuenta de organización |
| `public.php` | Mapa público (`magnitude=ozono|temperatura`), comparar zonas, estaciones oficiales (Red Valenciana de Vigilancia de la GVA, sin clave, `server/Estaciones.php`) y formularios de solicitud | anónimo |
| `assistant.php` | Chat con IA (Ollama local o Groq en Plesk, según `AsistenteConfig.php`) para web y Android, `server/Asistente.php`; ver `doc/asistente.md` | anónimo, token móvil o sesión + CSRF |
| `api.php?accion=…` | Adaptador de compatibilidad (solo lectura) | admin/analista para datos privados |

Capas en `server/`: `Logica.php` (conexión MySQLi UTF-8/UTC) → `AuthCore.php` (identidad, contraseñas, correo) → `AeriqCore.php` (dominio y permisos) → `AeriqHttp.php` (CSRF, token móvil, errores HTTP vía `AeriqError` / `aeriq_failure`). `FirebaseAuth.php` verifica ID tokens de Google con certificados públicos y solo vincula cuentas ya existentes (no hay autoregistro). Clientes JS: `auth-client.js`, `aeriq-client.js`/`pbio-client.js`; `aeriq-domain.js` contiene cálculos puros (IDW, CSV, estadísticas) testeables sin DOM.

Reglas del dominio que el código hace cumplir:
- Rol y organización se leen siempre en servidor, nunca del JSON del cliente.
- Las únicas escrituras de mediciones van por `field.php`; no hay inserción anónima.
- Ingesta idempotente por `eventId` (reintento con datos distintos → 409).
- Datos reales y simulados separados; enviar al servidor ≠ publicar en el mapa público. Solo publica una campaña marcada `publicar`: la de la organización la marca su administrador; la personal («Mis mediciones · <id>») la marca el interruptor «Compartir con la red» de Android (`field.php?action=share`).
- Ozono en ppb, temperatura en °C, fechas UTC; no se convierten unidades.
- Cambiar de trabajador cierra la asignación anterior; las lecturas conservan su asignación histórica.

Si cambias un contrato HTTP, actualiza `doc/api.md` y los clientes (web y Android) afectados.

### Base de datos (`src/database/`)

Definición única en `1-instalar.sql` (33 tablas, vistas `vista_mediciones`, `vista_flota`, `vista_usuarios` y `vista_solicitudes`). Roles, permisos, servicios, tipos de organización, objetivos de medición, resultados de solicitud, estados de solicitud, zonas, umbrales y modelos de sensor son tablas de catálogo, no `ENUM`: el código comprueba permisos (`aeriq_ready($u,'informes.ver')`), nunca nombres de rol. El diseño está en `doc/base-de-datos.md`. `mediciones` → `asignaciones` (organización + sensor + trabajador + campaña); `magnitudes` define rango/unidad usados por la validación de ingesta. `2-simulacion.sql` añade datos de prueba (repetible). `3-actualizar.sql` lleva una base con datos al esquema actual sin borrar nada. Los archivos no llevan nombre de base: se importan en la seleccionada. Si cambias la estructura, edita `1-instalar.sql` y da aparte el `ALTER TABLE` para bases con datos.

`1-instalar.sql` es destructivo (borra todas las tablas de la base seleccionada). No lo ejecutes contra Plesk sin que el usuario lo pida.

### Android (`src/android/`)

Java 11 con **Android Views** (no Compose, aunque `src/README.md` diga Kotlin/Compose). Paquete `com.aeriq.app`, minSdk 24, targetSdk 36. `MainActivity` coordina navegación y permisos; `ui/` pantallas; `ble/` parser iBeacon y deduplicación; `data/` clientes HTTP, token cifrado, cola de reintentos (`ReadingOutbox`). `data/ApiRoutes.java` es el único lugar con el origen del servidor (`https://jcatsen.upv.edu.es/AERIQ/`).

### Firmware (`src/firmware/NodoO3/`)

Arduino, Adafruit nRF52 BSP 1.7.0, SparkFun Pro nRF52840 Mini. Sin `delay()`: máquina de estados con `millis()`/`micros()`. El contrato BLE (tipos 14 = O3, 12 = temperatura, 15 = estado inválido, 16 = batería en %, con el bit 0x100 si es estimada por tiempo de uso; major = tipo/secuencia, minor = valor) está especificado en `src/firmware/README.md` y debe mantenerse compatible con `IBeaconParser.java`. «Encontrar»: servicio GATT `…b001` con la orden `…b002` (1 = pitar); firmware `Pitido.h` (altavoz en el pin 30, nunca el 2) ↔ Android `ble/SensorFinder.java`.

## Configuración privada (excluida de Git)

`src/web/server/{SDBaseDatos,SMTPConfig,MailConfig,FirebaseConfig,AsistenteConfig}.php` (copiar de los `*.example.php`) y `src/android/app/google-services.json`. `.local-backups/` guarda copias, entornos de integración y herramientas de prueba; `.dist/` los paquetes. `vendor/` se rellena con Composer solo si se usa SMTP.

## Convenciones

- No sustituyas recursos gráficos originales (imágenes, SVG, galería, visor 3D): la auditoría comprueba sus SHA-256 contra `scripts/tests/original-assets.json`.
- No inventes datos: sin batería ni GPS ficticios, sin presentar datos simulados como reales.
- `doc/historico/` es solo referencia; las instrucciones vigentes están en los README y en `doc/`.
- Al terminar un cambio, indica qué se comprobó y qué no (BLE, GPS, correo real y Plesk requieren entorno físico).
