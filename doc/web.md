# Web: conservar diseño, completar funciones

## Diseño recuperado

La portada conserva su composición original, las maquetas web/móvil y el visor 3D. Entre el hero y «El dispositivo» hay una vista explosionada del Orb (`product-explode.js`): la sección se fija y anime.js 4 (CDN, `onScroll` con `sync`) abre la carcasa, separa los componentes, muestra sus etiquetas HTML y enciende el logotipo; el recorrido se invierte al subir. Sin anime.js o con `prefers-reduced-motion` se muestra el estado abierto estático. Añade `?explode-debug` a la URL para superponer el render cerrado y ver la máscara de la pared frontal al calibrar. La ficha Orb conserva sus cuatro imágenes transparentes, la galería y el selector de cantidad. La cuenta y la flota recuperan la estructura anterior de tarjetas, barra lateral, tabla, búsqueda, filtros y diálogo de edición. Se mantienen logotipo, colores, CSS global y adaptación responsive.

Los antiguos planes se convierten en tres tarjetas de servicios: kits para administraciones, kits para empresas y estudios de Código Norte. Todas llevan a un único formulario, `solicitar.html`, sin pagos ni suscripciones personales. El servicio y el tipo de organización llegan ya elegidos (`?interes=kits|estudio|asesoramiento&org=administracion|empresa|otra`), y los enlaces antiguos `?service=` siguen funcionando. Se eliminaron `carrito.html` y `checkout.html`: la cantidad de Orb ya no se pide porque la recomienda Código Norte.

El formulario se organiza en tres bloques: qué necesitas, tus datos, y dónde y para qué. Los catálogos llegan de la base de datos y los campos de estudio solo aparecen cuando el servicio los pide. La validación en línea (`solicitudes.js`) funciona así:
- Los errores aparecen al salir de cada campo, con `aria-invalid` y un mensaje enlazado por `aria-describedby`.
- Al enviar con errores, un resumen indica cuántos campos revisar y el foco va al primero.
- El teléfono solo admite cifras (9, número español). Si se escribe otro carácter, se descarta y aparece un aviso.
- Si el dominio del correo parece un error de tecleo, se sugiere el correcto.
- Lo escrito se guarda como borrador en `sessionStorage` hasta enviar la solicitud.

## Pantallas operativas

- `portal.html`: resumen y navegación por trabajadores, campañas, dispositivos, informes o solicitudes según función.
- `fleet.js`: sección «Dispositivos AERIQ» de `portal.html` (admin de campaña); registro, operador, en servicio/baja y última actividad.
- `organizaciones.html` y `nosotros.html`: soluciones para organizaciones (cómo funciona, antes de pedirlo) y quiénes somos. Sustituyen a las anclas de la portada en la cabecera, que es la misma en toda la web: «Mapa · El Orb · Organizaciones · Nosotros» y «Solicitar presupuesto».
- `mapa.html` + `public-map.js`: controles, buscador de cualquier ciudad o dirección (Photon, con los lugares de Gandia primero), mapa base OpenFreeMap «Positron» con MapLibre (si falla, OpenStreetMap atenuado), periodo en control segmentado, lista de mediciones visibles por tandas de 30, capas, aspecto claro/oscuro recordado, selección y CSV. Origen real/simulado, periodo y ámbito público/organización. Zonas estimadas en color, datos insuficientes en gris y sin datos sin color, pintadas en un lienzo con bordes redondos que siguen el radio de cada medición; radio de interpolación de prueba (20–50 m) y consulta de cualquier punto al pulsar el mapa. Ver [interpolación](interpolacion.md).
- Ruta del Orb (solo con «Mi organización»): la casilla «Ruta del Orb» y el selector de Orb dibujan en azul las posiciones de ese Orb en orden de captura, dentro del periodo elegido, con un punto de inicio y otro de última posición. Un hueco de más de 10 minutos entre lecturas corta la línea, para no unir con una recta un descanso o un día distinto. La ruta sale de las mismas mediciones del mapa (máximo 10.000 recientes) y de su GPS; sin «Guardar mi recorrido» en Android las lecturas no llevan posición y no forman ruta. El mapa público no expone el Orb de cada medición.
- `perfil.html`: datos y contraseña existentes; organización, función y herramientas de campaña en lugar de pedidos ficticios.
- `solicitar.html`: formulario de kits/estudios, campos condicionales, consentimiento y confirmación persistida con un único botón «Volver al menú» hacia la portada. Cada solicitud se envía completa a codigonorte.aeriq@gmail.com (ver [despliegue](despliegue.md)).
- `cambiar-clave.html`: activación por cambio inicial, protegida también en servidor.

## Informes

Campaña, zona, varios dispositivos y fechas UTC; estadísticas, evolución diaria/semanal, tabla y sucesos de umbral. Series reales y simuladas separadas. CSV con escape de texto y coordenadas negativas numéricas. El servidor rechaza resultados de más de 10.000 filas en vez de exportarlos incompletos sin avisar.

La vista de mapa limita a las 10.000 mediciones más recientes del filtro y acota el muestreo por rendimiento (250.000 puntos evaluados por pintado); si el pintado de zonas se recorta, lo avisa. No se utilizan círculos ficticios de 125 m como interpolación científica ni datos locales inventados ante fallos de la API.
