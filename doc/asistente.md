# Asistente conversacional

Chat que responde preguntas sobre el ozono medido, qué calles evitar, el sensor y AERIQ. Da servicio a la web y a Android con un único endpoint, `POST assistant.php`. La IA es un modelo gratuito que se ejecuta en el propio ordenador con [Ollama](https://ollama.com): no hay claves ni pagos, y las preguntas no salen del equipo.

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

En Plesk no hay Ollama: el chat responde 503 («no está disponible») y el resto de la web sigue igual.

## En la web

`asistente.html` es una página aparte a la que solo se llega desde el botón del mapa; desde ella se vuelve al mapa o a la portada. Está pensada para un par de preguntas rápidas sin cuenta. La conversación se conserva en la pestaña (`sessionStorage`) y se vacía al cambiar de cuenta. Si una pregunta falla, «Reintentar» la reenvía tal cual.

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

- **Reales primero.** Las simuladas solo se usan si no hay ninguna real de ese lugar y periodo, y siempre con aviso.
- **Sin periodo**, usa las 24 horas anteriores a la última medición del lugar, e indica la fecha si no es reciente.
- **No hace previsiones**: si preguntan por mañana, lo dice.
- **Sin lugar**, usa el último del que se habló; si no hay, pregunta cuál. **Sin datos**, lo dice y enumera las zonas que sí tienen.
- Solo ozono, en ppb. Solo lecturas válidas: las descartadas (HU35) no se usan. No existe un estado «pendiente de revisión» en la base.
- Las calles salen de Photon (OpenStreetMap) y se guardan en `server/.calles-cache.json`. Solo se envían coordenadas de campañas publicadas. Sin Internet responde por zonas.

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
