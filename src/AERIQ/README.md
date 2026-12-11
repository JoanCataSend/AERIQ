# Web AERIQ

Este componente reúne el sitio público, los mapas y el panel de gestión de AERIQ. Su API PHP autentica usuarios, aplica permisos y consulta o guarda en MariaDB campañas, dispositivos, solicitudes y mediciones procedentes de la app.

Raíz desplegable del producto AERIQ de Código Norte. Se conserva el diseño de la versión de Plesk: recursos, galería, visor 3D, componentes, navegación y estilos compartidos.

| Página | Función actual |
| --- | --- |
| `index.html` | Portada original, vista explosionada 3D del sensor con el scroll (`sensor-explode.js` + anime.js v4), sensor 3D, tres soluciones y acceso al mapa |
| `sensor.html` | Galería de cuatro vistas y preparación de un kit |
| `mapa.html` | Público/organización, real/simulado, periodo, búsqueda, capas y aspecto |
| `asistente.html` | Chat del asistente (`asistente.js`); se abre desde el botón del mapa |
| `portal.html` | Panel según el rol. Admin principal: resumen, equipo, campañas, sensor (consulta), informes sin CSV y solicitudes. Admin de campaña: Mi campaña, equipo, flota de sensor (tabla con filtros, edición y asignación), informes con CSV |
| `perfil.html` | Mi cuenta: datos, contraseña, organización y campaña |
| `login.html` | Acceso con correo/contraseña o Google mediante Firebase (solo cuentas ya invitadas) |
| `recuperar.html`, `cambiar-clave.html` | Códigos de correo, recuperación y activación inicial |
| `solicitar.html` | Único formulario comercial: kits, estudio temporal de ozono o asesoramiento, con validación en línea |

Los formularios/llamadas existentes se reutilizan y se amplían con `fleet.js`, `portal.js`, `public-map.js`, `solicitudes.js` y los clientes especializados. `styles.css` sigue siendo el CSS compartido. No se han sustituido los recursos por imágenes nuevas.

El servidor utiliza una única definición de base, [1-instalar.sql](../database/1-instalar.sql). Consulta [API](../../doc/api.md), [despliegue](../../doc/despliegue.md) y [pruebas](../../doc/pruebas.md). Un servidor estático solo permite presentación; los flujos de datos necesitan PHP, base y correo configurados.

## Servidor, lógica y persistencia

| Archivo | Responsabilidad |
| --- | --- |
| `server/Logica.php` | Conexión privada MySQLi en UTF-8/UTC |
| `server/AuthCore.php` | Reglas de autenticación y sesión; usa el repositorio de cuentas/códigos y el puerto de correo |
| `server/AeriqCore.php` | Operaciones de aplicación, organizaciones, campañas, asignaciones, mediciones, informes y solicitudes; coordina transacciones y correo |
| `server/AeriqHttp.php` | Cookie/CSRF, token móvil y frontera HTTP |
| `business_logic/DomainError.php` | Errores semánticos del dominio sin estado HTTP |
| `communication/HttpErrorMapper.php` | Traduce errores semánticos a estados HTTP |
| `communication/MailTransport.php` | Configura y envía SMTP, PHPMailer o `mail()` |
| `database/SqlGateway.php` | Conexión y ejecución SQL parametrizada común |
| `database/AuthRepository.php` | Cuentas, límites de acceso, sesiones y códigos de correo |
| `database/AeriqRepository.php` | Persistencia de entidades AERIQ, transacciones e informes |
| `database/AeriqQueryCatalog.php` | Consultas SQL agrupadas por operación de aplicación |
| `server/FirebaseAuth.php` | Verifica el ID token de Google y vincula cuentas existentes |
| `server/*.example.php` | Plantillas de configuración sin credenciales |

Los puntos de entrada delegan las reglas de negocio en servicios, y estos delegan las consultas y transacciones en los repositorios. `SDBaseDatos.php`, `SMTPConfig.php`, `MailConfig.php` y `FirebaseConfig.php` son configuraciones privadas ignoradas por Git; `.htaccess` bloquea las descargas de `server/`.

Firebase se usa como proveedor de identidad de Google. La configuración web (`apiKey`, `appId`) es pública; no se guarda una clave de servicio. El servidor verifica los ID tokens con las claves públicas de Google y exige que el correo ya exista en `usuarios`. Rol y activación se guardan en `usuarios`, manteniendo las asignaciones históricas; la autorización se decide en servidor, no a partir de valores declarados en JSON. Consulta [base de datos](../../doc/base-de-datos.md) y [API](../../doc/api.md).

## Recursos visuales

| Grupo | Uso |
| --- | --- |
| `assets/aeriq_logo.png`, `aeriq_mark.png` | Identidad de marca |
| `assets/ic_*.png`, `figma_nav_*.png` | Iconos de interfaz |
| `assets/sensor_view_*.png`, `sensor_view_*.jpg` | Galería del sensor, con transparencia o conservada de la entrega |
| `assets/mapa_*_mockup.webp` | Capturas estáticas de presentación |
| `assets/aeriq_sensor_3d.glb` | Modelo 3D del visor de producto (unos 59 MB) |
| `assets/estudio-aeriq.hdr` | Estudio de luz de los visores `<model-viewer>` (`environment-image`), generado con `node scripts/estudio-hdr.mjs`; `app.js` ajusta al cargar el material (plástico satinado y logo esmerilado) para que se vea como los renders de la vista explosionada |
| `assets/google-g.svg`, `apple-mark-white.svg` | Botones sociales de demostración |
| `anime-4.5.0.umd.min.js` | anime.js 4.5.0 (MIT), bundle UMD autoalojado para la vista explosionada |
| `assets/explode/sensor-*.webp`, `render.json` | Tapa (montada, completa y encendida) y carcasa de la vista explosionada, renderizadas del GLB con `scripts/render-explode.mjs` |
| `assets/explode/pieza-*.webp` | Fotos de las piezas internas de la vista explosionada |

La tapa y la carcasa de `assets/explode/` salen del mismo render del GLB (misma cámara): con su `data-closed` componen el sensor cerrado exacto, sin otra imagen. Si cambia el modelo, se regeneran con `node scripts/render-explode.mjs` (requiere `three` y `three-mesh-bvh` en `.local-backups/test-tools` y Chrome; unos 70 s con GPU) y se copian los atributos que imprime a `index.html`. El render imita una foto de estudio: plástico satinado, entorno con softbox y tiras de luz colocadas para que caigan en los redondeos, sombras propias, oclusión ambiental precalculada por rayos y un grano fino. Los parámetros están en `VIEW`, al principio del script; `--preview salida.png --pass carcasa --fast` saca una vista de prueba. Las piezas internas están recortadas a su área visible y su posición la calcula `sensor-explode.js`. Las rutas de recursos son relativas a las páginas. El modelo 3D y las imágenes locales se incluyen en el paquete de Plesk; Leaflet, las fuentes de Google y las teselas de OpenStreetMap requieren conexión a Internet. Las notas de procedencia gráfica anteriores están en el [histórico web](../../doc/historico/web/README_prototipo.md); esta reorganización no atribuye una licencia global nueva a los recursos.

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
