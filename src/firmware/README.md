# Sensor AERIQ · SparkFun Pro nRF52840 Mini

El firmware toma lecturas del sensor de ozono y de temperatura, las calibra y filtra, comprueba el estado de la batería y publica las medidas como anuncios Bluetooth Low Energy para que las reciba la app Android. El sensor transmite los datos; no recibe comandos de la aplicación.

Firmware para SPEC 110406 O3 / ULPSM-O3. Abrir [NodoO3/NodoO3.ino](NodoO3/NodoO3.ino)
en Arduino IDE. Core **Adafruit nRF52 BSP 1.7.0**, placa **SparkFun Pro nRF52840 Mini**;
Bluefruit viene incluida en el core.

```powershell
arduino-cli compile --fqbn adafruit:nrf52:sparkfunnrf52840mini src/firmware/NodoO3
# Sustituir COMx por el puerto real:
arduino-cli upload --fqbn adafruit:nrf52:sparkfunnrf52840mini --port COMx src/firmware/NodoO3
```

## Procedencia y estructura

Referencias inspeccionadas de [PBIO-O3-GTI3A-2026](https://github.com/JoanCataSend/PBIO-O3-GTI3A-2026):

- `main`, commit `7ac3a8270b8d598e486c95d57820ba741b7794a7`: `src/firmware/NodoO3/`.
  Arquitectura Medidor → Publicador → EmisoraBLE; lecturas de ejemplo.
- `sensor-real-final`, commit `52527205122193e12279533f6850c354b67e3186`:
  [Medidor.h](https://github.com/JoanCataSend/PBIO-O3-GTI3A-2026/blob/52527205122193e12279533f6850c354b67e3186/firmware/NodoO3/Medidor.h).
  Fuente de pines, ADC, sensibilidad, compensación y filtrado.
- Contrato contrastado con el parser local `src/android/app/src/main/java/com/aeriq/app/ble/IBeaconParser.java`.

Flujo: sensor → BLE → Android → API → BBDD → web. Sólo se modifica el sensor.

| Archivo | Función |
| --- | --- |
| `NodoO3.ino` | Inicialización BLE y máquina de estados |
| `Medidor.h` | Adquisición incremental de tres canales ADC |
| `Calibracion.h` | Conversión física, filtros y diagnóstico |
| `Protocolo.h` | Serialización explícita y temporizadores |
| `Consola.h` | Comandos serie de calibración y guardado en flash |
| `Bateria.h` | Lectura del medidor de batería MAX17048 por I2C (Qwiic) |
| `BateriaEstimada.h` | % de batería estimado por tiempo de uso cuando no hay medidor, guardado en flash |
| `Leds.h` | LED de recepción: verde si un móvil recibe los anuncios, rojo si no (`SIN_RECEPCION_MS`) |
| `Pitido.h` | Altavoz en el pin 30: «pip pip» al encender y pitido para encontrar el sensor |
| `tests/` | Casos de conversión, filtrado, bytes, rollover, batería y LED |

## Batería

**Medidor:** módulo **MAX17048** (Adafruit o SparkFun con Qwiic/STEMMA QT, o módulo genérico).
Calcula el porcentaje real de la LiPo; un divisor de tensión solo daría una estimación a partir del voltaje.

- Batería LiPo → entrada de batería del medidor; salida del medidor → conector de batería de la placa.
- Qwiic/STEMMA QT a la placa, o cables: SDA → **8**, SCL → **11**, VCC → 3V3, GND → GND.
- Dirección I2C 0x36. Se lee al arrancar y cada 30 s (`SOC` en 1/256 %, `VCELL` en 78,125 µV).
- Sin medidor o si no responde (el registro `VERSION` no es 0x001X), se usa la **batería estimada**.

**Batería estimada (sin medidor):** el porcentaje se calcula por el tiempo de uso, no se mide la carga.

- La [prueba de autonomía](PruebaAutonomia/README.md) de diciembre de 2026 dio 105 h con batería, en una sola sesión y con este mismo ciclo. Se toman **100 h = 100 %**, así que cada hora con batería resta un 1 %. El porcentaje se redondea hacia arriba: marca 0 % solo cuando se agotan las 100 h.
- Con el USB conectado la batería se carga. No se ha medido la corriente del cargador, así que se supone **carga completa en 2 h**: cada segundo con USB devuelve 50 s de autonomía.
- El contador se guarda en la flash interna (`/aeriq_bat_a.bin` y `/aeriq_bat_b.bin`, que se alternan), cada 5 min si ha cambiado y al conectar o desconectar el USB. Así se conserva al reiniciar o apagar; como mucho se pierden 5 min. Volver a cargar el sketch no lo borra.
- La primera vez, sin archivo, se supone la batería llena. `BAT` muestra el % y las horas que quedan; `BAT100` la marca como llena (por ejemplo, después de cargarla del todo).
- Las constantes `AUTONOMIA_S` y `CARGA_COMPLETA_S` están en `Protocolo.h`.
- El anuncio de batería (tipo `10`) lleva el bit `0x0100` cuando el porcentaje es estimado. Android lo muestra como «≈ 72 %» o «72 % (estimada por tiempo de uso)». Al servidor solo llega el %.

**LED:** pin → resistencia → pata larga del LED → pata corta → GND. Nunca sin resistencia.

Los LED de nivel de batería se quitaron (diciembre de 2026); ahora hay un LED de recepción (ver abajo).
El monitor serie añade `BAT=57%(3912mV)` con medidor o `BAT=72%(estimada)` sin él
(`BAT=72%(estimada,USB)` mientras carga).

## Altavoz

Pin 30 → resistencia de 100 Ω → zumbador (+); zumbador (−) → GND. **No en el pin 2**: con el zumbador
magnético conectado al encender, la placa no arranca el programa y desaparece el USB.
Al encenderse suena «pip pip» una vez (encendido y altavoz bien) y después calla. Por el monitor serie,
`PITAR` lo hace sonar 6 s («pip pip» cada segundo) y `PARAR` lo calla. `tone()` usa el PWM por hardware
y no bloquea el bucle.

**«Encontrar» desde la app.** Mientras nadie está conectado, los anuncios son conectables. La app se
conecta un momento al servicio GATT `e3b44c20-3f02-4d76-9cb2-bdcb3105b001`, escribe 1 byte en la
característica `…b002` (`1` = pitar 6 s, `0` = callar) y se desconecta. Si la app no se va, el sensor
corta a los 4 s. Con el móvil conectado no se mide (el ADC adquiere con la radio en silencio) y la
medida se repite al desconectarse. Si el servicio no se puede crear, el sensor anuncia como antes
(no conectable) y sigue midiendo. El monitor serie muestra `ENCONTRAR=listo|conectado|no`.

## LED de recepción

Rojo en el pin 31, verde en el pin 3, con **una sola resistencia** de 100 Ω compartida (solo se
enciende uno a la vez): pin 31 → LED rojo (pata larga); pin 3 → LED verde (pata larga); las dos patas cortas juntas →
100 Ω → GND. Verde si en los últimos `SIN_RECEPCION_MS` (10 s, en `Leds.h`) algún móvil ha pedido
los datos de un anuncio; rojo si no. Los anuncios se arrancan con la SoftDevice directamente
(`iniciarAnuncio()`) para activar `scan_req_notification`, que Bluefruit no expone. Cuenta cualquier
móvil u ordenador que esté buscando Bluetooth cerca, no solo la app. El monitor serie muestra
`LED=verde|rojo|sin_aviso` (`sin_aviso`: la radio no aceptó el aviso y el LED se queda en rojo).

## Pines y fórmulas reales

VGAS → **P0.05**, VREF → **P0.28**, VTEMP → **P0.29**, masa común.
En la variante SparkFun del BSP 1.7.0 el mapa es directo: índices Arduino 5, 28, 29.
Si se cambia de placa, revisar su mapa. La escala ADC de 3.6 V no autoriza superar
los límites eléctricos de los pines; mantener el circuito del módulo sensor.

ADC 12 bits, `AR_DEFAULT`, sample time 40 µs y oversampling 16. Se descarta una
conversión al cambiar de canal y se esperan al menos 300 µs; se promedian 50
muestras por canal, separadas al menos 2 ms.

```text
V = mediaADC × 3.6 / 4095
Vplus = 2 × Vref
T = (87 / Vplus) × Vtemp − 18                    [°C]
M = −74.04 × 499 × 10⁻⁶ = −0.03694596           [V/ppm]
ppmRaw = (Vgas − (Vref + Voffset)) / M
Tc = limitar(T, −20, 50)
zeroShift = Tc <= 30 ? 0 : 0.0066 × (Tc − 30)   [ppm]
span = 1 + 0.003 × (Tc − 20)
ppb = 1000 × (ppmRaw − zeroShift) / span
salida = limitar(EMA(mediana5(ppb), alpha=0.25), 0, 20000)
```

Sensibilidad individual −74.04 nA/ppm del Data Matrix
`032824010609 110406 O3 2404 -74.04`. Comprobarla antes de usar otro sensor.
`Voffset=0` por defecto; se sustituye por el cero medido con `CERO` (ver Calibración).
Los coeficientes térmicos son los típicos usados en esa rama, no un nuevo ajuste
experimental. No se inventa un tiempo de estabilización: verificarlo en banco.

Se redondean O3 y temperatura con `lroundf`. La mediana arranca con las muestras
disponibles (media de las dos centrales si son pares); la EMA se inicializa con
la primera mediana. Se limita la salida, no la memoria interna de la EMA.

## Calibración (monitor serie, 115200, "Nueva línea")

Data Matrix de la pegatina: `032824010609 110406 O3 2404 -74.04` =
número de serie · pieza SPEC 110-406 · gas · fecha 2024-04 ·
sensibilidad −74.04 nA/ppm. Placa ULPSM: ganancia 499 kV/A, bias −25 mV
(lo aplica la propia placa; no se configura). Pendiente: −36.95 mV/ppm =
−0.037 mV/ppb, así que **1 mV de error de cero son 27 ppb**: el cero es lo que hay que calibrar.

1. Antes: con aire normal, `DIF` (VGAS−VREF) debe estar entre ≈ −10 y +5 mV y
   `VREF` cerca de V+/2 (1.5–1.65 V). Si no, es cableado/buffer, no calibración
   (estado `0x0080` o `0x0008`, y `PISTA=` en la línea serie).
2. Dejar la placa encendida sin parar **24 h** la primera vez (SPEC: 1–24+ h tras almacenaje; 60 min mínimo).
3. Meter el sensor en una bolsa o bote cerrado con **carbón activo** (el de acuario sirve:
   elimina O₃ y NO₂) 30–60 min, sin tocarlo.
4. Escribir `CERO`. Mide ~10 min y guarda en flash el cero (rechaza más de ±30 mV
   o ruido >2 mV). `CAL` muestra los ajustes; `CERO=<mV>` lo fija a mano; `BORRAR` restaura.
5. Opcional, span: colocar el sensor junto a una estación oficial varios días y
   `SPAN=<media oficial ppb / media AERIQ ppb>` (estaciones en µg/m³: ppb = µg/m³ / 2.00 a 20 °C).
   `SENS=<nA/ppm>` sólo si se cambia de sensor.

El sensor también responde al NO₂ casi 1:1 (ficha ULPSM-O3): cerca del tráfico lee de más.

## Pruebas de lógica sin placa

`tests/checks.cpp` ejecuta el C++ real de Calibracion y Protocolo. No simula hardware ni valida la temporización del ADC o la radio. Para correrlo en un host sin placa se compila a WebAssembly con Clang y se ejecuta con Node.js (comandos desde la raíz; crea primero una carpeta de salida ignorada):

```powershell
New-Item -ItemType Directory -Force .local-backups/sensor-tests
clang++ --target=wasm32 -O1 -nostdlib -nostdinc -fno-builtin -Isrc/firmware/tests/wasm src/firmware/tests/checks.cpp '-Wl,--no-entry' '-Wl,--export=run_tests' '-Wl,--allow-undefined' -o .local-backups/sensor-tests/checks.wasm
node src/firmware/tests/run.mjs .local-backups/sensor-tests/checks.wasm
```

`tests/wasm/` aporta tipos básicos, copia de bytes y declaraciones para el host sin libc. Node proporciona `lroundf` con redondeo al entero más próximo y empates alejándose de cero. Estos headers no se incluyen en la compilación Arduino, que usa su biblioteca estándar real. Las comprobaciones cubren bytes BLE O3, temperatura negativa, ID/estado, rollover del reloj, conversión y compensación, rechazo de picos, reinicio del filtro tras error, límites y saturación de salida, temperatura fuera del intervalo, el intervalo de publicación de temperatura y batería, y la batería estimada (descarga en 100 h, carga en 2 h, redondeo y bit de estimada).

## Temporización y errores

No hay `delay()`, esperas activas ni espera por USB en el sketch. Se hace como
máximo una conversión por llamada al medidor. `analogRead()` y la calibración
inicial son llamadas sincrónicas acotadas del core. Las esperas se resuelven con
`millis()` y, para los 300 µs, `micros()`, con restas sin signo resistentes al rollover.
La publicidad permanece detenida durante la adquisición.

Ciclo válido (tiempos en `Protocolo.h`): adquisición (~300 ms o más, con la radio
parada) y O3 1200 ms; después vuelve a adquirir. El ozono es la medida principal y
sale en **cada ciclo, unos 1,5 s**. Temperatura y batería cambian despacio y solo se
anuncian **cada 30 s**, en el primer ciclo y luego tras el ozono: pausa 300 ms,
temperatura 1200 ms y batería (tipo `10`, medida o estimada) 1200 ms. Ese ciclo dura
unos 4,2 s. La temperatura se sigue midiendo en cada ciclo porque compensa el ozono;
solo se publica cada 30 s. O3 y temperatura de un mismo ciclo comparten secuencia.
Hasta noviembre de 2026 el ciclo anunciaba también temperatura y batería en cada
vuelta y el ozono salía cada ~4,2 s; el formato de los anuncios no ha cambiado. Primera secuencia 1; después de 255 vuelve a 0 y al reiniciar empieza
de nuevo. No sirve como identificador global ni fecha.

Vplus inferido fuera de 2.6..3.4 V (margen de 0.1 V sobre 2.7..3.3 V nominal),
cálculo no finito o cualquier muestra ADC 0/4095 invalidan el ciclo
y reinician el filtro. Se transmite sólo estado durante 1200 ms y se reposa
1500 ms (si toca, los primeros 1200 ms del reposo anuncian la batería). No se publican ceros ficticios como lecturas válidas. Fuera de −20..50 °C
se marca diagnóstico y se usan coeficientes del extremo, conservando T real.
Un fallo de inicialización/construcción/arranque BLE detiene la publicación
(`radioError`), para revisar y reiniciar el dispositivo.

## Especificación exacta BLE

Anuncios legacy **non-connectable scannable**, intervalo 100 ms, radio +4 dBm.
No hay conexión GATT ni confirmación de recepción. Usar escaneo activo para
recibir el scan response; los anuncios se repiten y deben deduplicarse.

### Medidas: compatible con Android actual

AD completo (30 bytes): `02 01 06 1A FF` seguido de los 25 bytes del fabricante.
`getManufacturerSpecificData(0x004C)` en Android elimina `4C 00` y devuelve 23 bytes:

| Offset Android | Bytes | Contenido |
| --- | --- | --- |
| 0 | 2 | `02 15` |
| 2 | 16 | ASCII `EPSG-GTI-PROY-3A`, sin NUL |
| 18 | 1 | `0E` O3; `0C` temperatura; `0F` estado de ciclo inválido; `10` batería |
| 19 | 1 | Secuencia uint8 del ciclo |
| 20 | 2 | Big-endian: O3 uint16 ppb; temperatura int16 °C complemento a dos; estado uint16; batería: byte bajo 0–100 %, bit `0x0100` = estimada por tiempo de uso |
| 22 | 1 | `CB` = −53 dBm de referencia RSSI; no es la potencia radio |

Ejemplo fabricante incluido: O3 **123 ppb**, ciclo **7**:

```text
4C 00 02 15 45 50 53 47 2D 47 54 49 2D 50 52 4F 59 2D 33 41 0E 07 00 7B CB
```

Temperatura **−12 °C**, mismo ciclo: sustituir `0E 07 00 7B` por `0C 07 FF F4`.
La app actual acepta tipos 14 y 12 como medidas y tipo 15 para descubrir el sensor
y mostrar el diagnóstico, sin publicarlo como medida. Versiones anteriores
descartaban el 15 y no mostraban sensores con ciclos inválidos. Sigue identificando
el sensor por MAC BLE para su asignación. Los campos iBeacon major son tipo/secuencia,
minor es el valor; el UUID es etiqueta del proyecto, no ID individual.

### Scan response: ID estable y estado, extensión v1

AD de 30 bytes: `1D 21` + UUID little-endian (16 bytes) + payload (12 bytes).
UUID **`e3b44c20-3f02-4d76-9cb2-bdcb3105a001`**; orden en radio:
`01 A0 05 31 CB BD B2 9C 76 4D 02 3F 20 4C B4 E3`.
No se incluye nombre local para respetar el límite de 31 bytes.

Android: `record.getServiceData(new ParcelUuid(UUID.fromString("e3b44c20-3f02-4d76-9cb2-bdcb3105a001")))`
devuelve los 12 bytes siguientes, sin cabecera AD ni UUID:

| Offset | Bytes | Contenido |
| --- | --- | --- |
| 0 | 1 | Versión `01`; rechazar otras versiones |
| 1 | 1 | Misma secuencia que el anuncio |
| 2 | 8 | ID uint64 big-endian: `(FICR.DEVICEID[1] << 32) \| FICR.DEVICEID[0]` |
| 10 | 2 | Máscara de estado uint16 big-endian |

Representar el ID como **16 dígitos hexadecimales**, evitando el signo de `long`
Java. Es público y estable para el chip, no es una credencial ni una dirección
MAC. La app actual todavía no interpreta esta extensión; el receptor futuro
debe asociarla por MAC y secuencia y aceptar que puede faltar el scan response.
No atribuir estado antiguo a un ciclo nuevo ni deduplicar sólo por secuencia.

Ejemplo ID `0123456789ABCDEF`, ciclo 7, válido:

```text
01 07 01 23 45 67 89 AB CD EF 00 01
```

| Bit | Máscara hex | Significado |
| --- | --- | --- |
| 0 | `0001` | Cálculo válido; no certifica estabilización física |
| 1 | `0002` | O3 filtrado negativo limitado a cero |
| 2 | `0004` | O3 filtrado superior a 20000 limitado |
| 3 | `0008` | Referencia/alimentación derivada inválida |
| 4 | `0010` | Alguna muestra ADC saturada |
| 5 | `0020` | Temperatura fuera del intervalo de compensación |
| 6 | `0040` | Cálculo no finito |
| 7 | `0080` | VGAS−VREF−cero > ±60 mV: cableado/montaje, no se publica |
| 8–15 | | Reservados, emisor los deja a cero |

Es una máscara combinable. Sin bit 0 no guardar lecturas del ciclo. La batería
(tipo `10`) es estado del sensor, no una medición: Android la muestra y la envía a
`field.php?action=battery`, nunca como lectura. No se confunde recepción BLE con
conexión GATT.

## Validación

Compilación verificada con BSP 1.7.0, incluido diagnóstico serie USB.
Falta validación física: cero y concentración con referencia, voltajes ADC,
estabilidad tras arranque, temperatura y escaneo activo Android. Confirmar ambas
medidas y extensión con la misma secuencia. Forzar la entrada ADC de VREF a cero
en un montaje de prueba debe generar estado sin guardar medidas falsas; una
entrada desconectada puede quedar flotante. No se ha flasheado una placa ni
publicado en Plesk.

Las pruebas C++ de `tests/` se han ejecutado en WebAssembly: conversión,
compensación, filtros, errores, vectores de bytes y rollover correctos. No
verifican eléctricamente el ADC ni el funcionamiento de la radio.

### Probar desde el monitor serie

1. Subir de nuevo `NodoO3/NodoO3.ino` a la placa; editar el archivo local no
   actualiza el firmware ya grabado.
2. Seleccionar el puerto USB de la placa en Arduino IDE y abrir el monitor a
   **115200 baudios**. El puerto puede cambiar tras la carga/reinicio.
3. Cada 2 segundos aparece una línea `AERIQ id=... ciclo=...`, con las tensiones
   VGAS/VREF/VTEMP en mV del último ciclo completo, O3 en ppb, temperatura,
   O3raw/O3filtro antes del recorte, máscara de estado y estado BLE.
   `SIN_MEDIDA` indica que aún no hay un ciclo completo. `INVALIDA` indica que
   O3/T no deben interpretarse como mediciones; consultar la máscara anterior.
4. El contador avanza aproximadamente cada 4.5 segundos con medidas válidas.
   `BLE=OK` sólo confirma inicialización y arranque de publicidad sin error;
   no confirma recepción en Android. Verificar recepción con un escáner BLE o la
   app y las tramas descritas arriba. El nombre AERIQ no se anuncia: identificar
   por MAC, fabricante 0x004C y etiqueta de proyecto.

El firmware no espera a que se abra el monitor y descarta salida si no hay espacio
en el buffer USB. Si no se ve nada: comprobar carga completada, puerto de la
aplicación (no sólo bootloader), cable USB de datos, cerrar otros monitores y
reiniciar la placa con el monitor abierto.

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
