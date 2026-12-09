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

1. La IA clasifica la pregunta en una de cinco acciones (estado del aire, calles a evitar, listar zonas, información, fuera de tema) y extrae el lugar y el periodo. Solo puede devolver ese JSON; no escribe SQL.
2. El servidor busca las mediciones que esa persona puede ver, las agrupa por calle y calcula niveles y conclusión.
3. El servidor escribe la conclusión, corta y sin cifras (los informes son otra función). La IA no la reescribe: al probarlo, el modelo pequeño cambiaba el sentido de los consejos. Solo redacta las respuestas generales (qué es AERIQ, el sensor…), y si mete un número que no está en la información del proyecto se descarta.

Reglas:

- **Todas, separadas.** Se describen las reales y, si también hay simuladas de ese lugar y periodo, se añaden aparte («Además hay datos simulados, que no son mediciones reales: …»). Si solo hay simuladas, la respuesta lo dice.
- **Sin periodo**, usa las 24 horas anteriores a la última medición del lugar, e indica la fecha si no es reciente.
- **No hace previsiones**: si preguntan por mañana, lo dice.
- **Sin lugar**, usa el último del que se habló; si no hay, pregunta cuál. **Sin datos**, lo dice y enumera las zonas que sí tienen.
- Solo ozono, en ppb. Solo lecturas válidas: las descartadas (HU35) no se usan. No existe un estado «pendiente de revisión» en la base.
- **Dónde busca: por coordenadas.** El lugar de la pregunta («Bellreguard», «playa de Gandia») se sitúa en el mapa con Nominatim (OpenStreetMap), que da su punto, su recuadro y, si lo tiene, su contorno. Después se buscan en la base las mediciones por coordenadas: las que caen dentro del contorno (o, sin contorno, a menos de su radio, entre 1 y 2,5 km). No importa en qué zona o campaña estén guardadas: una ruta por Bellreguard guardada en la campaña del campus sale al preguntar por Bellreguard, y no al preguntar por Gandia.
- **Si no hay nada dentro**, usa las más cercanas (hasta 20 km) y lo dice: «No hay mediciones en Oliva. Las más cercanas están a unos 4,3 km: …». Esos puntos se nombran por el pueblo de sus coordenadas, no por su zona (como mucho tres consultas nuevas por pregunta; las demás toman el pueblo de un punto vecino ya conocido o, la primera vez, el nombre de su zona).
- **Por nombre de zona** solo cuando el lugar no se puede situar (sin Internet, o un nombre que el mapa no conoce, como «Recinto municipal») o no hay nada en 20 km. Las lecturas sin GPS solo se encuentran así.
- Cada lugar y cada pueblo se consulta una vez y se guarda en `server/.calles-cache.json`, con una consulta por segundo como pide Nominatim. A Nominatim van el nombre escrito y, para nombrar puntos cercanos, coordenadas redondeadas a 1 km solo de campañas publicadas. Las calles salen de Photon, también solo de lo publicado; si Photon no responde, contesta por pueblos sin nombrar calles.

## Quién ve qué

| Quién pregunta | Mediciones |
| --- | --- |
| Visitante, cuenta sin organización o admin principal | Campañas publicadas |
| Admin de campaña | Publicadas y las de su campaña |
| Operador | Publicadas y las suyas |

Es el mismo reparto que el mapa de la organización. Los permisos salen de la sesión, nunca del mensaje ni del historial.

## Pruebas

`python -X utf8 scripts/tests/integration-asistente.py` usa una IA falsa, sin Ollama ni Internet: aislamiento entre dos organizaciones, visitante, roles, formato de los datos, cifras inventadas, aclaraciones y errores HTTP. No mide lo bien que entiende las preguntas el modelo real: eso se prueba a mano con `--servir`.

Límite conocido: el control de la IA comprueba los números, no cada palabra, así que una respuesta general («¿qué es el ozono?») puede llevar alguna imprecisión.
