# Asistente conversacional

Chat que responde preguntas sobre el ozono medido, qué calles evitar, el sensor y AERIQ. Da servicio a la web y a Android con un único endpoint, `POST assistant.php`. La IA puede ser:

- **Ollama en el propio ordenador** (por defecto): modelo gratuito, sin claves, y las preguntas no salen del equipo. Sirve en un portátil con XAMPP.
- **Un servicio compatible con OpenAI, como [Groq](https://console.groq.com)**: gratis con límites diarios, sin tarjeta. Es la opción para Plesk, donde no se puede instalar Ollama.

## Probarlo en tu portátil

1. Instala Ollama: `winget install Ollama.Ollama`.
2. Descarga el modelo (1,9 GB): `ollama pull qwen3.5:2b-q4_K_M`.
3. Desde la raíz del repositorio, con XAMPP instalado (no hace falta arrancarlo):

   ```powershell
   python -X utf8 scripts/tests/integration-asistente.py --servir
   ```

   Crea una base temporal con los datos simulados. Se para con Ctrl+C.
4. Abre `http://127.0.0.1:8770/mapa.html` y pulsa «Pregunta al asistente». Es la web completa, con Apache de XAMPP; los cambios en `src/web` se ven al recargar.
5. Para ver la respuesta técnica, `http://127.0.0.1:8770/asistente-prueba.html`: un chat mínimo, solo para pruebas. Permite preguntar como visitante o como un operador con una campaña privada.

Para otro modelo: `ollama pull qwen3.5:4b` y añade `--modelo qwen3.5:4b`. En una instalación normal (XAMPP o Plesk) se cambia copiando `server/AsistenteConfig.example.php` como `AsistenteConfig.php`.

## En Plesk (por Internet)

En Plesk no hay Ollama. Sin configurar nada, el servidor intenta conectar con `127.0.0.1:11434`, no hay nadie, y el chat responde 503 («El asistente no está disponible ahora mismo»). El resto de la web sigue igual.

Para que funcione:

1. Crea una cuenta gratuita en [Groq](https://console.groq.com) y una clave en *API Keys*.
2. Copia `server/AsistenteConfig.example.php` como `server/AsistenteConfig.php`, usa el bloque de Groq y pon la clave. El archivo no va a Git ni al paquete de Plesk: súbelo a mano, como `SDBaseDatos.php`.
3. Pregunta algo en el mapa. Si sigue sin responder, el registro de errores de PHP en Plesk dice el motivo (`AERIQ asistente: IA (openai) …`): 401 es la clave, 404 un modelo retirado (cámbialo por otro de la [lista de modelos](https://console.groq.com/docs/models); en diciembre de 2026 funciona bien `qwen/qwen3.8-27b`), 429 el límite gratuito y 0 que el servidor no puede salir a Internet.

Qué se envía a Groq: la pregunta, los últimos mensajes de la conversación y la información general del proyecto. A Groq no van mediciones, cuentas ni coordenadas: la conclusión sobre el aire la escribe el propio servidor (ver «Cómo funciona»). Con Groq no se puede forzar el formato JSON con el esquema, así que se pide «un objeto JSON» y el servidor valida la acción y el periodo como con Ollama.

Otros servicios compatibles con OpenAI (OpenRouter, Gemini…) sirven cambiando `url`, `key` y `model`.

## En la web

El botón «Pregunta al asistente» del mapa abre un chat flotante abajo a la derecha, sin salir del mapa; en el móvil ocupa la pantalla. Se cierra con la X o con Escape, y el lápiz empieza una conversación nueva. «Más preguntas» lleva a `asistente.html`, la página completa, con la misma conversación; desde ella se vuelve al mapa o a la portada. Sin JavaScript, el botón del mapa abre directamente esa página. Está pensado para un par de preguntas rápidas sin cuenta. La conversación se conserva en la pestaña (`sessionStorage`) y se vacía al cambiar de cuenta. Si una pregunta falla, «Reintentar» la reenvía tal cual.

## En la app Android

El botón «Pregunta al asistente» del mapa abre la misma conversación (`AssistantScreen`, `AssistantChat`), con o sin cuenta. Pregunta al servidor de siempre (`ApiRoutes.ASSISTANT`): mientras allí no haya IA, muestra el error con «Reintentar».

Para probarla con el Ollama de tu portátil, solo en la versión de pruebas y con el móvil por USB:

1. Arranca la web de prueba con `--servir`.
2. Añade a `src/android/local.properties` (no va a Git) la línea `asistente.local=http://127.0.0.1:8770/assistant.php`.
3. Ejecuta `adb reverse tcp:8770 tcp:8770` (hay que repetirlo si desconectas el móvil) e instala la app desde Android Studio.

Así se pregunta siempre como visitante, porque las cuentas son del servidor. El resto de la app sigue usando el servidor. Al terminar, borra la línea y vuelve a instalar.

## Cómo funciona

1. La IA clasifica la pregunta en una de siete acciones (estado del aire, calles a evitar, listar zonas, información, tutorial, tiempo, fuera de tema) y extrae el lugar y el periodo. Solo puede devolver ese JSON; no escribe SQL. Si la pregunta empieza por «¿Y en…?» y la IA la toma como fuera de tema, el servidor repite la acción de la respuesta anterior (aire o tiempo) en el lugar nuevo.
2. El servidor sitúa el lugar en el mapa, busca por coordenadas las mediciones que esa persona puede ver, las agrupa por pueblo y calle y calcula media, máximo, nivel y umbrales.
3. El servidor convierte eso en una lista de **hechos** (cifras en ppb, nivel, umbrales de la campaña, fecha de la última lectura, si son simuladas, consejo fijo) y la IA los cuenta con naturalidad. La respuesta de la IA se descarta, y queda el resumen escrito por el servidor, si: pone un número que no está en los hechos, atribuye un nivel que no corresponde, se calla que hay datos simulados o pasa de 1.200 caracteres. Las respuestas generales (qué es AERIQ, el sensor…) siguen la misma regla con la información del proyecto.

Estilo: `server/AsistenteEjemplos.php` guarda ejemplos de pregunta y respuesta con el tono que queremos. Para «enseñarle», añade ahí un par `P:` / `R:`. Se usan solo como modelo de estilo: sus cifras no valen para ninguna respuesta.

**Ozono con cifra, referencia y consejo.** Cada respuesta da la media en ppb, el máximo, el nivel y con qué umbrales se ha calculado («moderado desde 60 y alto desde 100 ppb», los de la campaña, que no son límites legales). El consejo por nivel está escrito en `ASISTENTE_CONSEJOS` (`server/Asistente.php`): es general, no médico, y la IA puede decirlo con otras palabras pero no inventar otro.

**Tutoriales.** «¿Cómo añado un sensor?», «¿cómo saco un informe en PDF?»: la IA explica los pasos usando solo `server/AsistenteGuias.php`, sacado de las pantallas reales de la web y la app. Si cambia un botón o una pestaña, hay que cambiarlo ahí. Se le dice quién pregunta (visitante, operador, admin de campaña o admin principal) para que avise si eso lo hace otra persona. Se envían solo las dos guías que más se parecen a la pregunta, para no gastar el límite de Groq. Si la IA pone un número que no está en las guías, se responde con un aviso genérico.

**Tiempo.** «¿Qué tiempo hace en Gandia?», «¿va a llover mañana en Oliva?»: el servidor sitúa el lugar y pide a [Open-Meteo](https://open-meteo.com/) (gratis, sin clave) el tiempo actual y la previsión de 3 días. Se le envían solo coordenadas redondeadas del lugar preguntado. La respuesta dice siempre que es la previsión de Open-Meteo y no una medición de AERIQ. Con `'tiempo'=>false` en `AsistenteConfig.php` se desactiva; con una URL, se usa otra compatible. El ozono sigue sin previsiones.

Reglas:

- **Todas, separadas.** Se describen las reales y, si también hay simuladas de ese lugar y periodo, se añaden aparte («Además hay datos simulados, que no son mediciones reales: …»). Si solo hay simuladas, la respuesta lo dice.
- **Sin periodo**, usa las 24 horas anteriores a la última medición del lugar, e indica la fecha si no es reciente.
- **No hace previsiones del ozono**: si preguntan por mañana, lo dice. Del tiempo sí (Open-Meteo).
- **Sin lugar**, usa el último del que se habló; si no hay, pregunta cuál y enumera los pueblos con mediciones.
- Solo ozono, en ppb. Solo lecturas válidas: las descartadas (HU35) no se usan. No existe un estado «pendiente de revisión» en la base.
- **Dónde busca: solo por coordenadas.** Nunca mira cómo se llaman las zonas ni las campañas.
  1. Sitúa el lugar de la pregunta en OpenStreetMap (Nominatim): cualquier pueblo, barrio, calle o país, del mundo entero («Miramar», «Beniopa», «Lituania»). Si el nombre se repite, prefiere el de alrededor de donde hay mediciones: «Miramar» es el de la Safor, no el de Florida.
  2. Busca en la base las mediciones que caen **dentro** del lugar: dentro de su contorno o, si no tiene (una calle, una playa), a menos de la mitad de su tamaño, entre 150 m y 1 km.
  3. Si no hay ninguna dentro, busca **a menos de 5 km** del borde y lo dice: «En Oliva no hay mediciones, pero a unos 1,7 km sí: el ozono medio es alto en Guardamar de la Safor, Bellreguard».
  4. Si tampoco, lo dice y añade dónde está la medición más cercana: «No hay mediciones en Lituania ni a menos de 5 km… La medición más cercana está a unos 2.563 km, en Gandía».
  5. Si el mapa no conoce el nombre: «No encuentro «X» en el mapa». Sin Internet: «Ahora mismo no puedo buscar «X» en el mapa».
- **Nombres por coordenadas.** Lo de dentro lleva el nombre del lugar preguntado; lo de alrededor, el pueblo al que pertenecen sus coordenadas (Nominatim). Como mucho cinco pueblos nuevos por pregunta; los demás toman el de un punto vecino o, la primera vez, «otros puntos cercanos». La lista de lugares con mediciones también son pueblos por coordenadas.
- Las lecturas sin GPS no tienen dónde situarse, así que el asistente no las usa.
- Cada lugar y cada pueblo se consulta una vez y se guarda en `server/.calles-cache.json`, con una consulta por segundo como pide Nominatim. A Nominatim van el nombre escrito, un recuadro de la zona con mediciones (para elegir entre lugares con el mismo nombre) y, para nombrar pueblos, coordenadas redondeadas a 1 km solo de lo publicado. Las calles salen de Photon, también solo de lo publicado; si Photon no responde, contesta por pueblos sin nombrar calles. Lo privado no sale del servidor: en la lista se resume como «mediciones privadas de tu organización».

## Quién ve qué

| Quién pregunta | Mediciones |
| --- | --- |
| Visitante, cuenta sin organización o admin principal | Campañas publicadas |
| Admin de campaña | Publicadas y las de su campaña |
| Operador | Publicadas y las suyas |

Es el mismo reparto que el mapa de la organización. Los permisos salen de la sesión, nunca del mensaje ni del historial.

## Pruebas

`python -X utf8 scripts/tests/integration-asistente.py` usa una IA y un Open-Meteo falsos, sin Ollama ni Internet: aislamiento entre dos organizaciones, visitante, roles, formato de los datos, cifras y niveles inventados, redacción con umbrales y consejo, tutoriales según el rol, tiempo (y servicio caído), seguimientos «¿y en…?», aclaraciones y errores HTTP. No mide lo bien que entiende las preguntas el modelo real: eso se prueba a mano con `--servir`.

Límite conocido: el control de la IA comprueba los números, el nivel y el aviso de simulados, no cada palabra, así que una respuesta general («¿qué es el ozono?») puede llevar alguna imprecisión.

Groq gratuito limita las palabras enviadas por minuto. Si responde 429 pidiendo esperar menos de 12 segundos, el servidor espera y reintenta una vez; si no, la web muestra «El asistente ha recibido muchas preguntas…».
