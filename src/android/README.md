# Android AERIQ

La aplicación Android recibe anuncios Bluetooth del sensor, gestiona la cuenta y el dispositivo asociado, y registra las mediciones para enviarlas autenticadas a la API. También ofrece mapa, historial y herramientas de consulta; la ubicación se usa de forma opcional.

Aplicación Java con Android Views y un layout XML para la navegación con la identidad y los componentes visuales originales. Conserva mapa, Mi sensor, vinculación, historial, configuración, comparación, Aprende y Cuenta. Las suscripciones se adaptan a soluciones para organizaciones según el backlog actual.

## Abrir y compilar

Abre esta carpeta en Android Studio y sincroniza Gradle. El proyecto declara SDK 36, mínimo 24, AGP 8.13.2, Gradle 8.14.6 y código Java 11. Utiliza un JDK compatible (el entorno de pruebas tiene JDK 17).

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --offline --console=plain
```

Para una primera instalación sin caché se necesita sincronización con Internet. BLE y GPS se validan en teléfono físico. Las pruebas instrumentadas requieren emulador o dispositivo.

## Firebase Authentication

`app/google-services.json` es configuración local y está excluida de Git. Descarga el archivo de la app Android `com.aeriq.app` desde Firebase Console y colócalo en `src/android/app/google-services.json` antes de sincronizar o compilar. No subas ese archivo a GitHub. La configuración privada de servidor (`FirebaseConfig.php`) también está excluida; `FirebaseConfig.example.php` contiene únicamente la configuración pública que necesita el login web.

## Rutas y componentes

- `MainActivity.java`: navegación, permisos y coordinación.
- `MeasurementService.java`: servicio en primer plano que mantiene la medición con el móvil bloqueado o la app en segundo plano.
- `ui/`: pantallas y componentes Android Views; gráficas e historial usan lecturas guardadas.
- `ble/`: iBeacon, selección de sensor autorizado y deduplicación de anuncios.
- `data/AeriqAuthManager.java`: cuentas y sesión; `AeriqTokenStore.java`: token cifrado.
- `data/AeriqFieldClient.java`: asignaciones, historial y envío autenticado.
- `data/ApiRoutes.java`: único origen web/cuentas/captura/mapa.
- `data/MeasurementCsv.java`: exportación real con escape de CSV.
- `app/src/test/`: parser, interpolación y CSV.
- `design_assets/`: SVG originales de referencia; `res/` conserva logotipos, iconos y fotografías.

La invitación crea una cuenta pendiente. El primer acceso debe cambiar la contraseña temporal. La recepción BLE y el envío tienen estados separados; el GPS es opcional. La batería es la que anuncia el sensor: medida si tiene MAX17048 o, si no, estimada por el propio sensor según el tiempo de uso (se muestra como «≈ 72 %»). Consulta el [diseño Android](../../doc/android.md) y la [guía de despliegue](../../doc/despliegue.md).

El acceso biométrico se vincula por cuenta y por dispositivo. Al activarlo se confirma la contraseña y se cifra con una clave de Android Keystore que exige biometría fuerte. La huella inicia una sesión nueva; **Cerrar sesión** revoca el token del servidor y conserva únicamente esa credencial cifrada. Si cambia la contraseña, hay que activar de nuevo la huella.

## Medición en segundo plano

Mientras el operador mide con un sensor real (envío activado), la app sigue capturando aunque se bloquee el móvil o se cambie de app:

- `MeasurementService` es un servicio en primer plano de tipo dispositivo conectado y ubicación. Muestra una notificación fija («AERIQ · Midiendo con…»): tocarla abre la app y su botón **Parar de medir** detiene la medición.
- El escaneo BLE, el GPS y los reintentos de envío (cada 30 s) siguen en marcha.
- Con la pantalla apagada algunos móviles (comprobado en un Xiaomi con MIUI 14 y Android 13) suspenden el escaneo BLE normal aunque lleve filtro. Por eso, al apagarse la pantalla la app pasa a un **escaneo por lotes**: el chip guarda los anuncios y los entrega cada cierto tiempo, a veces varios minutos después. Cada lectura conserva la hora real a la que se recibió y lleva la posición GPS de ese momento, sacada de un historial de los últimos 15 minutos. Al encender la pantalla se vuelve al escaneo normal. Las copias del mismo anuncio se descartan por dirección, tipo y contador. Cada lectura se guarda primero en el móvil (`ReadingOutbox`) y se envía cuando hay conexión, así que sin cobertura no se pierde nada.
- La medición se para al pulsar **Parar de medir**, al desvincular el sensor, al cerrar sesión o al quitar la app de recientes (`stopWithTask`). Sin medición no hay servicio ni captura en segundo plano.
- Al empezar a medir se piden, de uno en uno, la ubicación, las notificaciones (Android 13+) y, si Android limita la app por ahorro de batería, un aviso que lleva a los ajustes para quitar la restricción. En **Detalles del sensor** se ve el estado («Segundo plano») y el botón para cambiarlo.
- Algunos fabricantes (Xiaomi, Huawei, Samsung…) tienen su propio gestor de batería: allí también hay que dejar AERIQ sin restricciones.

El servicio solo puede arrancar con la app delante (restricción de Android 12+). La captura vive en `MainActivity`: si el sistema destruye la actividad, el servicio se detiene.

## Recursos de diseño

`design_assets/figma_svg/` conserva los cuatro SVG de navegación (mapa, sensor, aprende y cuenta); sus versiones rasterizadas están en `app/src/main/res/drawable-nodpi/`. Esta carpeta contiene referencias, no un módulo Gradle. La procedencia y las diferencias tipográficas de la entrega original se describen en las [notas históricas](../../doc/historico/android/LEEME_PRIMERO.md).

---

## Autoría y copyright

Proyecto académico realizado para la asignatura **Proyecto de Biometría y Medio Ambiente** del **Grado en Tecnologías Interactivas de la Universitat Politècnica de València (UPV)**.

Desarrollado por:

- **Joan Catalá**
- **Matilde Calleja**
- **Lucía Díaz**
- **Enrique Buerbaum**
- **Sergio García**

© 2026 Joan Catalá, Matilde Calleja, Lucía Díaz, Enrique Buerbaum y Sergio García. Año de realización: 2026.
