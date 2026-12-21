# Pruebas de esta revisión

## Resultado local · 3 de noviembre de 2026

Auditoría correcta de 24 documentos y 14 páginas; 75 recursos originales comprobados por SHA-256. Integración PHP/MariaDB y pruebas JavaScript/DOM correctas. Android: `BUILD SUCCESSFUL`, ocho pruebas JVM sin fallos y APK debug generado. La compilación advierte de dos propiedades obsoletas de osmdroid; no impiden el resultado. La revisión visual sigue pendiente.

## Comandos

```powershell
python scripts/audit-repository.py
node scripts/tests/aeriq-domain.test.js
node scripts/tests/ui-contract.test.js
node scripts/tests/map-interpolation.test.js
python scripts/tests/integration-aeriq.py --php C:/xampp/php/php.exe --mysql-bin C:/xampp/mysql/bin
python -X utf8 scripts/tests/integration-sprint3.py --php C:/xampp/php/php.exe --mysql-bin C:/xampp/mysql/bin
php scripts/tests/actividad-unit.php
php scripts/tests/comparacion-unit.php
php scripts/tests/estaciones-unit.php
```

**Sprint 3 (15/12/2026).** `integration-sprint3.py` levanta PHP y MariaDB aislados con `1-instalar.sql` + `2-simulacion.sql` y comprueba con las cuentas de simulación: batería 410 (T56), radio 20–100 m (T61), mapa de temperatura (T69), comparación pública y de campaña con sus permisos (T73) y el resumen de actividad solo con lecturas válidas y reales (T72). Las pruebas `*-unit.php` no usan red ni base de datos. `integration-aeriq.py` está desfasada: sigue esperando los roles antiguos «analista» y «comercial» y el permiso `organizacion.gestionar`, y falla en el primer inicio de sesión (también sin los cambios del Sprint 3); hay que rehacerla con el modelo de roles por campaña. La consulta real a la Red Valenciana de Vigilancia (T75) se prueba a mano, sin clave: `public.php?action=stations&lat=38.997&lon=-0.166` debe devolver `available: true` y la estación de Gandia con su último dato horario. `estaciones-unit.php` usa extractos reales de esa web (`scripts/tests/estaciones-rvvcca.html` y `.json`).

**Sprint 4 (21/12/2026).** `python -X utf8 scripts/tests/integration-sprint4.py` monta lo mismo con un PHPMailer falso que apunta cada correo en `vendor/mail.jsonl` y comprueba: «Ampliar campaña» solo hacia delante, en la campaña propia y como mucho un año (T79); errores de rango de los ajustes con su campo (T80); importación de operadores con filas buenas y malas, su invitación y los límites (T81); el correo al admin de campaña al activar una cuenta y al caducar una invitación, una sola vez cada uno, y que reenviar la invitación vuelve a permitir el aviso (T77); y que una solicitud de kit ya no exige zona ni objetivos y un estudio sí (T78). La entrega real del correo no se prueba.

La prueba DOM utiliza jsdom instalado solo en `.local-backups/test-tools/`; no añade dependencias de ejecución a la web. Lee [scripts](../scripts/README.md) para prepararla. Google Authentication tiene pruebas propias en [pruebas-google.md](pruebas-google.md).

## Integración aislada

Se crea una MariaDB temporal y una copia del backend con configuración propia. No se lee la configuración privada del alojamiento. SMTP se sustituye por un transporte de prueba que conserva mensajes localmente; no se envía correo real. Los procesos se detienen al terminar y los entornos se conservan en `.local-backups/` para inspección.

Se comprueban: esquema y datos demo, roles/CSRF, invitación/rollback/fecha de caducidad/activación, recuperación de un solo uso, propiedad de sensor, campos y unidades, reintentos, informes por organización, publicación y retirada, asignaciones históricas, bajas y solicitudes. El script de recreación se ejecuta exclusivamente sobre otra base temporal, comprobando copia previa y rechazo sin confirmación; el importador conserva valores 123 ppb y −12 °C y el origen, con GPS nulo.

## Interfaz y dominio

La prueba DOM ejecuta scripts de la web en un documento aislado con API falsa: portada/visor y galería presentes, edición de flota con asignaciones, vistas del panel, informes, campos condicionales, presupuesto sin pago y mapa privado/público. No renderiza píxeles ni acredita responsive visual.

Las pruebas de dominio cubren la [interpolación](interpolacion.md) con casos densos, dispersos y simulados, deriva del GPS, lecturas repetidas, límites del radio y mezcla de orígenes/unidades, además de estadísticas y series temporales. `map-interpolation.test.js` ejecuta el mapa en jsdom con un doble de Leaflet y comprueba qué celdas se pintan, el control de radio, la consulta de un punto y el aviso de recorte. CSV cubre comillas/separadores, texto parecido a fórmula y coordenadas negativas como números.

## Android

```powershell
cd src/android
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --offline --console=plain
```

Se compila el flujo completo y se ejecutan pruebas JVM de iBeacon, interpolación y CSV. El APK de depuración queda en `app/build/outputs/apk/debug/app-debug.apk`. La opción offline requiere dependencias ya descargadas; la sincronización inicial utiliza Internet.

## Aceptación pendiente en entorno real

Probar entrega de invitación/código, teléfono con BLE/GPS autorizado/denegado/aproximado, pérdida de anuncios, Internet desconectado, paso a segundo plano, mapa renderizado y adaptación visual móvil/escritorio. Abrir CSV en una hoja de cálculo. Verificar T22 con el hardware real. Ninguna prueba automática local sustituye esos pasos ni la validación del esquema real de Plesk antes de importar.
