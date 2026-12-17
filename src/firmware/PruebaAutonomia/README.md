# Prueba de autonomía del Orb

Sketch aparte para medir cuánto dura la batería con el Orb funcionando de verdad. El ciclo es el de `NodoO3` sin cambios: sensor, ADC, anuncios BLE a +4 dBm y LEDs. Así el consumo es el real. Solo se añade `Registro.h`, que guarda en la flash interna cuánto tiempo funciona con batería y cuánto con USB.

No sustituye al firmware: al terminar la prueba hay que volver a cargar `NodoO3`.

## Cómo hacer la prueba

1. Carga la batería al 100 % con el USB conectado.
2. Sube este sketch con el USB todavía conectado (placa *SparkFun Pro nRF52840 Mini*).
3. Abre el monitor serie a 115200 baudios con fin de línea «Nueva línea».
   - Si ya habías hecho otra prueba antes, escribe `BORRAR_PRUEBA`.
4. Desconecta el USB. Desde ese momento cuenta el tiempo con batería.
5. Déjalo funcionando hasta que se apague.
6. Vuelve a conectar el USB y abre el monitor serie. Sale el informe al abrirlo y luego cada 30 s; también lo puedes pedir con `VER`.
7. Copia el informe completo.

El dato que importa es `TOTAL CON BATERIA`. Se guarda cada 60 s, así que se puede perder como mucho el último minuto.

## Comandos

| Comando | Qué hace |
|---|---|
| `VER` | Imprime el informe |
| `DIAG` | Activa o desactiva la línea de diagnóstico del sensor (cada 2 s) |
| `BORRAR_PRUEBA` | Pone el contador a cero |

Los comandos de calibración (`CAL`, `CERO`…) no están disponibles aquí. La calibración guardada por `NodoO3` sí se usa.

## Cómo leer el informe

- Cada arranque es una sesión (`S01`, `S02`…). Solo se guarda si llega a funcionar un minuto.
- `arranque=encendido` significa que arrancó por alimentación. Por ejemplo, al conectar la batería o tras un corte por tensión baja. Si cuando la batería ya está casi vacía aparecen varias sesiones cortas, son reinicios por tensión baja, y su tiempo también suma en el total.
- `ultimo=…% …mV` solo aparece si hay un MAX17048 conectado por Qwiic. Sin medidor no se guarda ningún valor de batería: no se inventa.
- El tiempo con el USB conectado (cargando, o al leer el informe) va aparte, en `usb=`, y no suma en `TOTAL CON BATERIA`.

Los datos están en `/autonomia_a.dat` y `/autonomia_b.dat`, en la flash interna. Son archivos distintos de los de la calibración (`/aeriq_cal.bin`), y volver a cargar `NodoO3` no los borra.
