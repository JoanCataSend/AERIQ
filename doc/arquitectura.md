# Arquitectura AERIQ

```text
sensor → anuncios BLE iBeacon → Android / AeriqFieldClient → field.php
                                                        ↓
                                                    AeriqCore
                                                        ↓
                        usuarios · asignaciones · mediciones (MariaDB)
                                                        ↓
          Mapa público web / Android ← public.php (solo publicación autorizada)
          Panel web y flota ← portal.php (rol + organización + CSRF)
          Formularios → solicitudes → panel comercial de Código Norte
```

Las cuentas web (`auth.php`, cookie/CSRF) y móviles (`mobile-auth.php`, token cifrado en Android) comparten `usuarios`, sin duplicar identidades. La nueva base es autosuficiente y no necesita tablas heredadas de Sprint 0.

## Código y responsabilidades

- `src/android/`: aplicación Java con Android Views y layouts XML, BLE, captura autorizada, historial, exportación y ubicación en primer plano. `ApiRoutes.java` centraliza el origen del servidor en `https://jcatsen.upv.edu.es/AERIQ/`.
- `src/web/`: HTML y CSS compartidos; conserva galería, visor 3D, mockups y navegación originales. Los scripts especializados conectan flota, informes, mapas y solicitudes.
- `aeriq-client.js`: clientes nuevos; `auth-client.js`: sesión existente; `aeriq-domain.js`: cálculos de informes, CSV e IDW sin DOM.
- `server/AuthCore.php` y `server/AeriqCore.php`: reglas de autenticación y casos de uso. `business_logic/DomainError.php`: errores semánticos. `database/AeriqRepository.php` y `database/AuthRepository.php`: persistencia por operación; `AeriqQueryCatalog.php` contiene SQL y `SqlGateway.php` ejecuta consultas parametrizadas y transacciones. `communication/MailTransport.php` encapsula SMTP/PHPMailer/mail(). `AeriqHttp.php` y las rutas manejan transporte y traducción HTTP.
- `src/database/1-instalar.sql`: entidades, claves, índices y vistas de lectura.
- `scripts/`: empaquetado, auditoría, recreación respaldada, importación no destructiva y pruebas aisladas.

## Patrones usados

| Patrón | Dónde | Para qué |
|---|---|---|
| Arquitectura por capas | `src/web/`: endpoints `*.php` → `server/` → `database/`, con `business_logic/` y `communication/` aparte | La lógica de negocio no depende de HTTP ni de SQL |
| Repository | `database/AeriqRepository.php`, `database/AuthRepository.php` | Los casos de uso piden datos por operación, sin escribir SQL |
| Table/SQL Gateway | `database/SqlGateway.php` y catálogo `AeriqQueryCatalog.php` | Consultas parametrizadas y transacciones en un solo sitio |
| Proxy | `aeriq-client.js` (web) y clientes `data/*Client.java`, `AeriqAuthManager` (Android) | La interfaz llama a operaciones lógicas (`consultar_mapa()`…) sin conocer las rutas HTTP |
| Adapter | `api.php` y `pbio-client.js` | Mantienen la API antigua sobre el esquema nuevo |
| Lógica falsa (fake) | `scripts/tests/preview-aeriq.js` y la API falsa de `ui-contract.test.js` | Invocar y probar la interfaz sin servidor PHP |
| Receptor idempotente | ingesta por `eventId` en `field.php` / `aeriq_ingest()` | Un reintento no duplica lecturas; con datos distintos responde 409 |
| Outbox (cola de reintentos) | `data/ReadingOutbox.java` | Las lecturas se guardan antes de enviarlas y se reintentan sin conexión |
| Observer (callbacks) | `ScanCallback` y receptores en `ble/AeriqBleController.java` | El escaneo BLE avisa a la app de cada lectura |
| Máquina de estados | `src/firmware/NodoO3/NodoO3.ino` (sin `delay()`, con `millis()`) | El sensor mide y emite sin bloquear el bucle |

Cómo se comenta el código: `doc/convenciones-codigo.md`.

## Conservar lo que funciona

Los recursos gráficos no se sustituyen. «Mi sensor», vinculación, historial, configuración, mapa, Aprende y Cuenta permanecen; sus datos y permisos se actualizan. La comparación se mantiene gratuita. Las suscripciones y compras ciudadanas se adaptan a soluciones para organizaciones, porque el backlog actual las excluye.

La API `api.php` conserva consultas de compatibilidad sobre el esquema nuevo y exige permisos para lecturas privadas. Las escrituras operativas utilizan `field.php`; no hay un segundo camino anónimo de inserción. El firmware iBeacon mantiene su contrato 12/14 y no depende de las tablas internas del servidor.

## Datos

Ozono en ppb, temperatura en °C, fechas UTC. No se convierten unidades sin base física. Datos reales y simulados se separan; IDW limita cercanía y soporte. Enviar al servidor no equivale a publicar en el mapa. Los límites ambientales configurados son parámetros del proyecto, no umbrales oficiales.
