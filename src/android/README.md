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
- `ui/`: pantallas y componentes Android Views; gráficas e historial usan lecturas guardadas.
- `ble/`: iBeacon, selección de sensor autorizado y deduplicación de anuncios.
- `data/AeriqAuthManager.java`: cuentas y sesión; `AeriqTokenStore.java`: token cifrado.
- `data/AeriqFieldClient.java`: asignaciones, historial y envío autenticado.
- `data/ApiRoutes.java`: único origen web/cuentas/captura/mapa.
- `data/MeasurementCsv.java`: exportación real con escape de CSV.
- `app/src/test/`: parser, interpolación y CSV.
- `design_assets/`: SVG originales de referencia; `res/` conserva logotipos, iconos y fotografías.

La invitación crea una cuenta pendiente. El primer acceso debe cambiar la contraseña temporal. La recepción BLE y el envío tienen estados separados; GPS opcional solo en primer plano. No se estima ni inventa batería. Consulta el [diseño Android](../../doc/android.md) y la [guía de despliegue](../../doc/despliegue.md).

El acceso biométrico se vincula por cuenta y por dispositivo. Al activarlo se confirma la contraseña y se cifra con una clave de Android Keystore que exige biometría fuerte. La huella inicia una sesión nueva; **Cerrar sesión** revoca el token del servidor y conserva únicamente esa credencial cifrada. Si cambia la contraseña, hay que activar de nuevo la huella.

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
