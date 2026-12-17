# Revisión UX/UI de AERIQ (web y app Android)

Noviembre de 2026. Este documento tiene tres partes: el prompt de trabajo que guía la revisión, los fallos encontrados (web y Android) y lo que se corrigió.

---

## 1. Prompt de trabajo

> Eres un director de diseño de producto. Revisa y corrige la web (`src/web/`) y la app Android (`src/android/`) de AERIQ para que sean coherentes, comprensibles a la primera y no parezcan hechas por una IA. Trabaja así:
>
> **Contexto que no se negocia.** AERIQ es un producto B2B en prototipo: Código Norte vende kits de sensor y estudios de ozono a ayuntamientos, empresas y estudios puntuales; la ciudadanía consulta gratis el mapa público. Se conserva el mundo visual de `DESIGN.md` («El escaparate silencioso»: Hanken Grotesk, blanco y gris claro, verde `#0e6b5e` como único acento, tramos negros puntuales, fotos reales del sensor). No se inventan datos, clientes, cifras, testimonios ni certificaciones (PRODUCT.md). Los recursos gráficos originales no se editan. No se rompe nada que funcione: tras cada cambio pasan las pruebas del repositorio.
>
> **Leyes de UX que se comprueban** (lawsofux.com, NN/g):
> - **Jakob:** la web funciona como las que el visitante ya conoce. La cabecera lleva a páginas; las anclas a secciones solo dentro de una página y separadas de la navegación global.
> - **Coherencia y estándares (heurística de Nielsen):** un mismo tipo de enlace se comporta siempre igual; la cabecera es idéntica en todas las páginas; cada página dice dónde estás.
> - **Hick y Miller:** pocas opciones por decisión (cabecera de 4–5 enlaces y un único botón de acción); información en grupos pequeños.
> - **Fitts:** objetivos táctiles de 44 px como mínimo, acciones principales grandes y cerca de donde se mira.
> - **Doherty:** respuesta en menos de 400 ms o estado visible de carga.
> - **Ley de la región común y de proximidad:** agrupar por espacio antes que por cajas; cajas solo para lo accionable.
> - **Von Restorff:** un solo elemento destacado por vista (la acción principal).
> - **Peak-end:** cierre claro de cada recorrido (confirmaciones, estados vacíos útiles).
> - **Tesler:** la complejidad la absorbe el producto, no el usuario (valores por defecto sensatos, sin pasos innecesarios).
> - **Estética-usabilidad:** el acabado cuenta, pero no tapa errores de flujo.
> - **Accesibilidad:** contraste AA, foco visible, textos alternativos con contenido, color nunca como única señal.
>
> **Señales de «hecho por IA» que se eliminan** (Utsubo, Fountain Institute, Brad Hussey, NN/g):
> - Titulares que podría firmar cualquier empresa; superlativos y verbos vacíos; frases que no se comprometen.
> - Etiquetas pequeñas o en mayúsculas sobre los titulares; numeración de secciones decorativa.
> - Rejillas de tarjetas iguales como estructura de toda la página; tarjetas dentro de tarjetas.
> - La misma animación de entrada en cada sección; movimiento que no informa.
> - Iconos de emoji o de glifo como decoración; insignias en fila.
> - Degradados morados, cristal y desenfoque decorativos, colores de acento que compiten.
> - Imágenes genéricas en lugar de producto real; falta de pruebas concretas (qué mide, con qué sensor, qué falta por validar).
> - Metadatos duplicados, textos alternativos genéricos, redirecciones o enlaces que se comportan distinto según la página.
>
> **Qué hacer con la competencia** (Airly, Clarity, Airthings for Business): adoptar sus patrones de confianza y navegación (cabecera solo con páginas, un botón de acción «Solicitar presupuesto», producto real en primer plano, pruebas concretas, páginas por público), nunca su aspecto ni sus cifras.
>
> **Orden de trabajo:** 1) recorrer cada página web en escritorio y móvil y anotar los fallos con la ley o la señal que incumplen; 2) lo mismo con cada pantalla de la app (código y textos); 3) corregir, de mayor a menor impacto, sin romper contratos ni pruebas; 4) verificar en navegador real (Playwright) y con las pruebas; 5) documentar aquí lo hecho y lo que queda.

---

## 2. Fallos encontrados en la web

Recorrido en Playwright a 1440 px y 390 px, con sesión y sin ella (preview local con respuestas ficticias).

| # | Fallo | Ley o señal |
|---|---|---|
| W1 | La cabecera mezcla una página («El sensor» → `sensor.html`) con tres anclas de la portada («Organizaciones», «Nosotros», «Contacto» → `index.html#…`): unas veces cambia de página y otras salta con animación dentro de la portada. | Jakob · Coherencia y estándares |
| W2 | Hay dos menús distintos: sin sesión «El sensor · Organizaciones · Nosotros · Contacto» (sin «Mapa», el producto principal); con sesión «Inicio · Mapa · Mi campaña» (desaparece todo lo demás). | Coherencia · Jakob |
| W3 | Página actual mal marcada: en `solicitar.html` aparece activo «Organizaciones». | Visibilidad del estado |
| W4 | El logotipo de la cabecera cambia según la página: símbolo de Código Norte en portada, sensor y solicitar; logotipo de AERIQ en el resto. | Coherencia · confianza |
| W5 | El dispositivo se llama «AERIQ» en la web («el AERIQ», «sensor AERIQ», «Dispositivos AERIQ») mientras la app, PRODUCT.md y el propio formulario lo llaman «sensor». | Coherencia de lenguaje |
| W6 | La misma acción tiene cinco nombres: «Contacto», «Solicitar presupuesto», «Solicitar estudio», «Preparar una solicitud», «Solicitar este kit». La cabecera no ofrece la acción de las organizaciones. | Von Restorff · Hick |
| W7 | Entradilla del hero genérica («AERIQ es una plataforma de monitorización ambiental…»): la podría firmar cualquier empresa. | Señal IA: titulares sin compromiso |
| W8 | El bento de prestaciones usa la plantilla «cifra gigante + titular + texto» («O₃», «BLE», «500 mAh»); «BLE» no significa nada para la ciudadanía. | Señal IA: hero-metric · Miller |
| W9 | «Datos claros» lleva un resplandor verde decorativo en una esquina del tramo negro. | Señal IA: glow decorativo |
| W10 | Las soluciones imitan una tabla de precios SaaS: tarjeta central destacada con insignia «Recomendado», sin precios ni criterio de recomendación. | Señal IA: insignias · tarjetas plantilla |
| W11 | En `solicitar.html` los grupos del formulario llevan etiquetas pequeñas en mayúsculas («¿QUÉ NECESITAS?», «TUS DATOS»), prohibidas por DESIGN.md. | Señal IA: eyebrow |
| W12 | En `login.html` el botón «Continuar con Apple» parece activo pero no funciona. | Prevención de errores · honestidad |
| W13 | En móvil el menú no lleva ni el mapa ni la acción principal. | Fitts · Jakob |
| W14 | En el portal, la tarjeta «Mi campaña» usa un degradado verde decorativo. | Señal IA: degradados |
| W15 | `sensor.html` repite «sensor de ozono» en titular y subtítulo. | Claridad del copy |

## 3. Fallos encontrados en la app Android

Revisión del código y los textos de cada pantalla (sin emulador, a petición del usuario).

| # | Fallo | Ley o señal |
|---|---|---|
| A1 | «Ayuda y contacto» (Cuenta) abre una pantalla titulada «Soluciones AERIQ» con ofertas comerciales; no hay forma de contactar ni ayuda real, y el tutorial queda al final. | Coherencia · lo que dice es lo que hace |
| A2 | El Panel dice «La gestión se hace en el panel web… La app es para quien mide con el sensor» y en Cuenta «La gestión se hace en la web», aunque desde la app ya se asignan sensor y se responden avisos. | Coherencia · copy desactualizado |
| A3 | El estado del sensor usa el carácter «●» como icono («● Conectado», «● Sin conexión»). (Revisado: la app no muestra el botón de Apple, así que ese punto no aplica.) | Señal IA: glifos como iconos |
| A4 | El mismo objeto se llama «sensor» y «sensor» según la pantalla: «Mi sensor», «Vincular sensor», «Detalles del sensor» frente a «Asignar sensor», «Tu sensor», «tu sensor AERIQ». | Coherencia de lenguaje |

## 4. Qué se corrigió

### Web
- **Navegación (W1, W2, W3, W13):** la misma cabecera en las 11 páginas, solo con páginas: «Mapa · El sensor · Organizaciones · Nosotros» y el botón «Solicitar presupuesto». Con sesión se mantiene el mismo menú y se añade «Mi panel» o «Mi campaña». La página actual la marca `auth-client.js` (nunca a mano). En móvil el menú incluye el mapa y la acción principal. Se crean `organizaciones.html` (soluciones, cómo funciona, antes de pedirlo) y `nosotros.html` (quiénes somos), que sustituyen a las anclas `index.html#planes`, `#nosotros` y `#contacto`.
- **Marca (W4):** logotipo de AERIQ en la cabecera de todas las páginas; Código Norte, en el pie.
- **Nombre del dispositivo (W5):** «sensor» en la web pública y en el portal («Dispositivos sensor», «sensor por campaña», «Registrar y asignar sensor»…). «AERIQ» queda para el producto.
- **Una sola acción (W6):** «Solicitar presupuesto» en cabecera, soluciones, ficha del sensor y cierre.
- **Copy (W7, W15):** entradilla del hero concreta («Medimos el ozono a pie de calle con el sensor…», sustituida en diciembre de 2026 por el high concept «Mide en cualquier lugar», T51); ficha del sensor con titular «sensor» y subtítulo sin repetición.
- **Prestaciones (W8):** la rejilla de cifras gigantes pasa a una ficha «Lo que lleva dentro» (mide, envía, batería, por qué ozono) junto al 3D y la foto del llavero.
- **Señales de IA (W9, W10, W11, W14):** «Datos claros» en negro puro sin resplandor; tres soluciones iguales sin insignia «Recomendado»; títulos de grupo del formulario en frase normal; tarjeta de campaña del portal en color liso.
- **Login (W12):** «Continuar con Apple» desactivado a la vista, con la nota «El acceso con Apple aún no está disponible».

### App Android
- **A1:** «Ayuda y contacto» se titula así y empieza por el tutorial y por cómo pedir ayuda (un aviso a tu admin o, sin organización, escribir a Código Norte); las soluciones para organizaciones quedan después.
- **A2:** el Panel y su fila en Cuenta dicen lo que se puede hacer desde la app (asignar sensor, avisos) y que el resto está en el panel web.
- **A3:** el estado del sensor usa un punto de color dibujado en lugar del carácter «●».
- **A4:** «sensor» en títulos, pestaña, estados del Bluetooth y textos («Mi sensor», «Vincular sensor», «Detalles del sensor», «Estado del sensor»…).

### Verificado
- Pruebas: `ui-contract`, `map-interpolation` y `aeriq-domain` en verde (actualizadas al menú nuevo y a «sensor»); sintaxis PHP correcta; auditoría sin fallos nuevos (los 2 de recursos son anteriores).
- Android: `testDebugUnitTest` y `assembleDebug` correctos.
- Navegador real (Playwright) a 1440 px y 390 px: portada, organizaciones, nosotros, login y menú móvil, con y sin sesión.

### Sin verificar
- La app en un móvil real (sin emulador, a petición del usuario).
- Plesk: hay que subir también `organizaciones.html` y `nosotros.html` (el paquete los incluye solo).
