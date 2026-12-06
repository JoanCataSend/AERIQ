# Correcciones Android de la auditoría UX — 6 de diciembre de 2026

Cambios locales en `rediseño-de-Android`, a partir del checkpoint `841e8f6`. No se ha creado un commit nuevo, publicado una versión, ejecutado SQL en Plesk ni fusionado ninguna rama. La interfaz visual de la web permanece intacta. Los servicios PHP se han ajustado únicamente para los contratos que necesita Android.

## Trazabilidad de las 36 unidades

La siguiente tabla describe cambios implementados, no una certificación de ausencia de defectos ni de cumplimiento jurídico.

| Unidad | Corrección en código |
|---|---|
| A01 | Densidad nativa, Hanken Grotesk, composición por ventana y estado separado de las vistas. |
| A02 | Destinos por permisos, acceso a Sensor y Panel en cuentas mixtas; rail y distribución de texto grande. |
| A03 | Autofill, ojo de 48 dp, validación y errores inline; correo recuperable. |
| A04 | Validación de correo y confirmación neutra persistente; el servidor no revela cuentas inexistentes. |
| A05 | Código con error de servidor, límite de longitud y acceso a solicitar otro; secretos fuera del Bundle. |
| A06 | Borrador por cuenta, conservación al recrear y confirmación de descarte del perfil. |
| A07 | Reglas de contraseña y resultado persistente; invalida biometría y explica su renovación. |
| A08 | Lista equivalente al mapa, fecha de copia sin conexión, cobertura y acciones accesibles del asa. |
| A09 | Secciones con altura medida, encabezados compatibles y conservación del desplazamiento. |
| A10 | Frescura de 15 segundos, última lectura, invalidez y estado de captura/sincronización separados. |
| A11 | Estados distintos de permisos, Bluetooth apagado, búsqueda, pausa y ausencia de asignación. |
| A12 | Paginación del historial, límite explícito de 10.000, muestra parcial, caché y lista de observaciones. |
| A13 | Posición disponible, edad y precisión separados de la mera autorización de ubicación. |
| A14 | Selección explícita de dos zonas, misma unidad, campaña/origen visibles y alternativa textual. |
| A15 | Soporte por correo con alternativa de copiar dirección y acceso a privacidad. |
| A16 | Asignado a tu cuenta frente a recepción reciente; revisión y eliminación confirmada de pendientes. |
| A17 | Asignación móvil y avisos antes de funciones que abren la gestión web. |
| A18 | Búsqueda de operadores y selección desplazable; envío único y datos conservados en error. |
| A19 | Carga, vacío, ausencia de contactos, contenido y error con recuperación diferenciados. |
| A20 | Borrador de respuesta por aviso, bloqueo durante envío y UUID idempotente en servidor. |
| A21 | Destinatario y borrador conservados; no hay formulario operativo sin contactos. |
| A22 | Arranque saltable y transición inmediata cuando Android desactiva animaciones. |
| A23 | ViewCompat para API 24+, contenido desplazable, foco modal y restauración del fondo accesible. |
| A24 | Hoja de estado actualizada cada segundo; reintento sin cerrar y diagnóstico legible. |
| A25 | Explicación condicional del segundo plano y acciones que admiten varias líneas. |
| A26 | Periodo, centro, zoom, capas y radio recuperables; estado accesible del radio y restablecimiento. |
| A27 | Validación de asignación después de mostrar el diálogo; no se cierra ante un error corregible. |
| A28 | Sensor no asignado: explicación y actualización; operador sin acción de reasignación. El error de servidor conserva la selección. |
| A29 | Contraseña solo para confirmar; autorización revocable de 30 días cifrada por biometría. Retirada del registro antiguo con contraseña. |
| A30 | Cancelación diferenciada, correo alternativo y mensajes sin detalles internos de excepciones. |
| A31 | Contenido informativo identificado y navegación externa mediante Android; sección recuperable al volver. |
| A32 | Resultado del arranque del servicio y captura en primer/segundo plano diferenciados; recuperación de permiso bloqueado. |
| A33 | Motor BLE/GPS/cola en repositorio de aplicación; migración cifrada sin pérdida, UUID/ACK y aislamiento por cuenta. |
| A34 | Texto de Canvas escalable, listas equivalentes y media de lecturas; trayecto estimado filtrado por tiempo, sensor, asignación y precisión. |
| A35 | Privacidad antes de entrar y desde Cuenta; explicación de publicación/proveedores, control de pendientes y revocación. |
| A36 | CSV conserva cabeceras originales y añade organización/cobertura en exportación; alternativa HTML semántica al PDF visual. |

## Verificación realizada

- `assembleDebug`, `assembleDebugAndroidTest`, `testDebugUnitTest` y `lintDebug` terminan correctamente.
- 40 pruebas unitarias: permisos sin privilegios por defecto, protocolo BLE, interpolación, reglas de contraseña y exportaciones, entre otras.
- 6 pruebas instrumentadas: navegación pública, borrador tras recreación, exclusión de secretos del estado guardado, aislamiento de cuentas y migración de SQLite de texto plano a cifrado conservando pendientes/bloqueadas.
- Recorrido visual automatizado de las pantallas con datos locales de prueba y revisión de capturas a escala normal y 200 %. No se han enviado avisos, creado cuentas ni publicado lecturas para estas pruebas.
- Sintaxis PHP verificada en `mobile-auth.php`, `field.php`, `server/Avisos.php` y `database/AeriqQueryCatalog.php`; 17 comprobaciones existentes de autenticación Google correctas.
- `git diff --check` sin problemas de espacios.

El analizador de Android termina correctamente, aunque emite avisos de metadatos Kotlin de una dependencia Firebase y otras advertencias existentes. La aplicación sigue escrita en Java. No se ha añadido una supresión general ni un baseline para esconder errores.

## Cambios de servidor preparados, sin desplegar

Para que funcionen la nueva autorización biométrica, la paginación completa y los reintentos idempotentes, el servidor debe usar los mismos archivos de esta revisión:

1. Aplicar **solo** `src/database/4-avisos-idempotentes.sql` sobre la base existente. Es una migración aditiva; crea `aviso_peticiones` y no borra cuentas ni lecturas.
2. Publicar `src/web/mobile-auth.php`, `src/web/field.php`, `src/web/server/Avisos.php` y `src/web/database/AeriqQueryCatalog.php` manteniendo sus rutas.
3. Verificar inicio de sesión, enrolamiento/revocación biométrica y repetir un aviso con el mismo `requestId`: debe devolver el mismo aviso sin duplicarlo.

`src/database/1-instalar.sql` incluye la tabla para instalaciones nuevas. **No se debe ejecutar ese instalador para actualizar la base actual**, pues ya era un script de recreación.

Un servidor anterior sigue permitiendo el acceso por correo. Las funciones nuevas que dependen del contrato actualizado requieren desplegar estos archivos; la app conserva el borrador cuando un envío no se confirma.

## Límites de la validación y decisiones externas

- No se ha probado esta revisión con un Orb físico, GPS real ni biometría enrolada en un teléfono. Faltan las pruebas de campo y una captura prolongada con pantalla bloqueada, pérdida de red, retirada de permisos y recuperación del proceso. Android no garantiza continuidad tras forzar el cierre.
- No se ha ejecutado la migración ni una prueba concurrente contra MariaDB/Plesk. El tratamiento de UUID, autorización y transacción está preparado en código, pendiente de verificar sobre el despliegue.
- No se ha certificado TalkBack completo, todas las combinaciones de tamaño/rotación ni API 24/28 en dispositivos reales. Se ha eliminado la llamada directa incompatible del tutorial y el análisis de compatibilidad no presenta errores bloqueantes.
- No se ha realizado una campaña de Macrobenchmark de arranque frío/caliente. El arranque conserva el máximo de animación de marca de 1.900 ms, es saltable y elimina la espera con animaciones desactivadas; no se afirma una latencia medida de producto.
- La organización debe proporcionar responsable jurídico, base de tratamiento, destinatarios y plazos reales. No se han inventado estos datos ni se declara cumplimiento de EAA/GDPR/DSA por aplicar correcciones técnicas.
- Las exportaciones siguen sin añadirse al menú del operador, conforme al comportamiento previo. Sus métodos existentes ahora ofrecen metadatos y HTML accesible cuando se invocan; no se ha ampliado el permiso de descargar informes.

## Probar la versión local

APK: `src/android/app/build/outputs/apk/debug/app-debug.apk`.

Instalarlo como actualización y revisar Mapa, Aprende, Cuenta, Mi sensor y los flujos propios de cada permiso. Activar tamaño de letra grande en Android para comprobar el menú adaptado. Mantener el despliegue en revisión hasta validar los puntos de servidor y sensor físico anteriores.
