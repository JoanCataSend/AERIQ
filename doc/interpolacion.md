# Interpolación acotada y zonas sin datos (T25, T46, T47 · HU28)

El mapa representa las áreas medidas sin extenderlas a distancias arbitrarias. Una zona solo recibe un nivel de ozono si hay mediciones suficientes cerca; si no, queda **sin datos**. Sin datos no significa aire limpio.

El cálculo es el mismo en la web (`src/web/aeriq-domain.js`) y en Android (`data/PublicReadings.java`), con los mismos parámetros y las mismas pruebas.

## Algoritmo

Ponderación inversa a la distancia (IDW) local y acotada:

1. **Grupos.** Solo se interpolan juntas las lecturas de la misma campaña, la misma unidad y el mismo origen (real o simulado). Reales y simuladas nunca se mezclan.
2. **Posiciones de soporte.** Dentro de cada grupo, las lecturas a menos de `separacionMin` entre sí cuentan como una sola posición: la deriva del GPS de un trabajador parado no crea cobertura. Cada posición queda representada por su lectura más reciente, sea cual sea el orden en que lleguen los datos.
3. **Estimación en un punto.** Se toman las posiciones de soporte a una distancia menor o igual que el radio:

   | Situación | Resultado |
   | --- | --- |
   | Radio fuera de 20–100 m | No se estima (`radio`) |
   | Ninguna posición dentro del radio | Sin datos (`lejos`) |
   | 1 o 2 posiciones | Datos insuficientes (`insuficiente`) |
   | Posiciones de grupos distintos | No se estima (`mezcla`) |
   | 3 o más posiciones, dentro de la **zona propia** de la más cercana | El valor medido en esa posición |
   | 3 o más posiciones, fuera de esa zona | `valor = Σ(vᵢ·wᵢ) / Σwᵢ`, con `wᵢ = 1 / max(distanciaMin, dᵢ)^potencia` |

   La **zona propia** de cada posición (T46) es un círculo de radio `zonaPropia` (la mitad) de la distancia a su posición vecina más cercana del mismo grupo, como mucho `zonaPropiaMax` (15 m). Dentro de ella manda su valor medido: un punto rojo ya no queda rodeado de zona amarilla porque sus vecinos sean más bajos. Fuera de ella, la potencia 3 (antes 2) hace que la medición más cercana pese más que las lejanas.

   Al ser una media ponderada, el valor nunca sale del rango de las mediciones usadas. La distancia es haversine con radio terrestre de 6 371 000 m.
4. **Campañas que se solapan (T47).** Si las zonas de dos campañas se tocan, la zona común no se queda con el color de la primera ni suma colores: se interpola con las lecturas de las dos (media de cada estimación ponderada por su peso IDW total) y el nivel se juzga con los umbrales de la campaña que más pesa en ese punto. En la zona propia de una posición manda su valor medido (si hay dos, el de la más cercana). El resultado no depende del orden de las campañas. Los tres niveles se pintan con la misma transparencia.
5. **Pintado.** Sobre la vista actual se coloca una rejilla fina de pantalla (un punto cada 4 px en la web y cada 4 dp en Android) y se evalúa la estimación en cada punto cercano a alguna medición (`raster` en `aeriq-domain.js` y `PublicReadings.raster` en Android). La imagen resultante se amplía con suavizado, así que cada medición alcanza un círculo de su radio y el borde de las zonas sale redondo, sin cuadrados. Al mover o ampliar el mapa se vuelve a calcular.

## Parámetros

Están en un único sitio por plataforma: `AeriqDomain.INTERPOLACION` en la web y las constantes de `PublicReadings` en Android.

| Parámetro | Web | Android | Valor | Significado |
| --- | --- | --- | --- | --- |
| Radio mínimo y máximo | `radioMin`, `radioMax` | `RADIUS_MIN`, `RADIUS_MAX` | 20 y 100 m (T61) | Rango admitido del radio |
| Radio por defecto | `radio` | `RADIUS_DEFAULT` | 30 m | El de una campaña nueva |
| Posiciones mínimas | `minPosiciones` | `MIN_POSITIONS` | 3 | Soporte exigido dentro del radio |
| Separación mínima | `separacionMin` | `MIN_SEPARATION` | 5 m | Por debajo, dos lecturas son la misma posición |
| Potencia | `potencia` | `POWER` | 3 | Exponente del peso (2 hasta T46) |
| Zona propia | `zonaPropia`, `zonaPropiaMax` | `OWN_FRACTION`, `OWN_MAX` | 0,5 y 15 m | Fracción de la distancia a la vecina más cercana en la que manda el valor medido, y su máximo |
| Distancia mínima | `distanciaMin` | `MIN_DISTANCE` | 1 m | Evita dividir entre cero sobre una medición |
| Celda | `celda` | `CELL` | 10 m | Lado de la rejilla de validación de las pruebas (ya no se pinta) |
| Tope de evaluaciones | `maxEvaluaciones` | `MAX_EVALUATIONS` | 250.000 | Puntos evaluados como máximo por pintado; si se alcanza, se avisa |

El paso de la rejilla de pantalla (4 px / 4 dp) y los colores están en `public-map.js` (`PASO`, `ALFA`, `RGBA`) y en `PublicMapScreen` (`ZONE_STEP_DP`, `ZONE_COLORS`). Bajo, moderado y alto usan la misma transparencia (alfa 92 de 255); el gris de datos insuficientes es más claro.

Los puntos de medición del mapa son uno por posición: la lectura más reciente de cada sitio, la misma que usa la zona. Desde T54 están apagados al abrir el mapa (web: casilla «Puntos de medición»; Android: «Capas»): por defecto solo se ven las zonas. Así el color del punto y el de su zona salen del mismo valor; las lecturas anteriores del mismo sitio siguen en la lista de mediciones.

En la web, `support`, `estimate` e `interpolate` aceptan un último argumento con los parámetros que se quieran cambiar, por ejemplo `{separacionMin: 1}`.

### El radio

- **Por campaña.** Se guarda en `campanas.radio_m` (20–100, por defecto 30; hasta T61 el máximo era 50) y se edita en el panel de organización. El servidor rechaza valores fuera de rango y la base de datos tiene el `CHECK` `campana_radio` (una base anterior se pone al día con `3-actualizar.sql`). Viaja con cada medición del mapa (`radio_m`).
- **De prueba, en el mapa.** El control «Radio de interpolación» (web: barra lateral; Android: «Capas») sustituye al de la campaña solo en esa vista, de 20 a 100 m en pasos de 5. No se guarda ni se envía al servidor; «Usar el radio de cada campaña» lo deshace.

## Qué muestra el mapa

| Aspecto | Significado |
| --- | --- |
| Zona verde, naranja o roja | Valor estimado con tres o más posiciones dentro del radio; el color sale de los umbrales de la campaña y pasa en degradado de un nivel a otro (T60) |
| Zona gris | Datos insuficientes: hay una o dos posiciones cerca, pero no bastan. Una medición aislada se ve como un círculo gris de su radio |
| Sin color | Sin datos: no hay mediciones dentro del radio |

Al pulsar cualquier punto del mapa se explica ese punto: «Estimación: 45 ppb · bajo», con cuántas posiciones y a qué distancia está la más cercana, y la advertencia de que es un valor interpolado, no medido (o, junto a una medición, que se muestra su valor medido). Si al redondear el número cruzaría un umbral, se da con un decimal («59,6 ppb · bajo», no «60 ppb · bajo»); «Datos insuficientes», con cuántas posiciones hay y cuántas hacen falta; o «Sin datos», con la distancia a la medición más cercana. La consulta no cambia la medición seleccionada ni la exportación CSV.

Por rendimiento se evalúan como máximo 250.000 puntos por pintado, tanto en la web como en Android; solo se calculan los cercanos a alguna medición, así que el tope solo se alcanza con muchísimas mediciones en pantalla. Si se alcanza, el mapa lo avisa («Zonas recortadas…» o «Zonas incompletas…») para que una zona recortada no se confunda con una zona sin datos.

Con el mapa muy alejado, un radio de 20–100 m ocupa menos de un punto de la rejilla y las zonas dejan de verse. Al acercar el mapa vuelven a aparecer. Para no perder de vista dónde hay datos está el filtro «Zonas con mediciones» (abajo).

## Degradado (T60, sustituye al difuminado de T54)

Desde el Sprint 3 las zonas ya no se difuminan: cada punto de la rejilla toma el color de **su valor estimado** sobre una rampa continua verde → ámbar → rojo construida con los umbrales de su campaña. Como la estimación IDW cambia de forma continua, el paso de una zona a otra sale degradado y nítido, sin emborronar el mapa. El cálculo no cambia: cada celda sigue siendo color, gris o nada según las reglas de arriba, y al pulsar se lee el mismo nivel en texto.

| Valor estimado (umbrales moderado *m* y alto *a*) | Color |
| --- | --- |
| Hasta 0,85 · *m* | Verde (bajo) |
| De 0,85 · *m* a 1,15 · *m* | Mezcla verde → ámbar |
| De 1,15 · *m* a 0,9 · *a* | Ámbar (moderado) |
| De 0,9 · *a* a 1,1 · *a* | Mezcla ámbar → rojo |
| Desde 1,1 · *a* | Rojo (alto) |

Si los umbrales están muy juntos, las dos bandas se recortan en el punto medio para no cruzarse. Fuera de las bandas el color coincide con el nivel; dentro, el color es intermedio aunque el nivel en texto ya sea el de un lado u otro del umbral. Colores: `#219c72`, `#eea22d` y `#e35b5d`, con la misma transparencia de antes en cada plataforma.

- **Web:** `AeriqDomain.rampa()` y `colorRampa()`; `raster()` devuelve además `valores` y `grupos` para pintar. El lienzo no lleva `filter` y se calcula con 4 px de margen. La leyenda dibuja la misma rampa y marca los umbrales (o avisa si las campañas visibles tienen umbrales distintos).
- **Android:** `PublicReadings.rampColor()`, con los mismos tramos y colores; `Raster` lleva `values` y `owners`. La leyenda añade una barra con la rampa y el texto de los umbrales. `soften()` se ha retirado.
- Las pruebas comprueban que ambas dan el mismo color (por ejemplo, 60 ppb con umbrales 60/100 → `#889f50`).

### Antes: difuminado (T54, retirado)

- *(Histórico)* **Web:** `filter: blur()` sobre el lienzo, con un radio de un 35 % del radio de la zona en pantalla (entre 1 y 10 px). La rejilla se calcula con 16 px de margen fuera de la vista para que el difuminado no se corte en el borde del mapa.
- *(Histórico)* **Android:** `PublicReadings.soften()`, dos pasadas de media móvil sobre los colores premultiplicados (el borde se desvanece hacia transparente sin oscurecerse), con un radio de 1 a 3 celdas según el zoom y 4 celdas de margen.

## Zonas con mediciones (T53)

Filtro disponible sin cuenta en la web («Qué datos ver») y en Android («Capas del mapa»). Agrupa las mediciones del periodo en lugares separados por más de 1 km (`AeriqDomain.coverage` / `PublicReadings.coverage`) y marca cada uno con un círculo verde y su número de mediciones, visible a cualquier zoom. Pulsar un lugar (en el mapa o en la lista de la web) acerca el mapa hasta él.

Si la vista no tiene ninguna medición, el mapa lo dice y ofrece «Ver zonas con mediciones» (activa el filtro y aleja el mapa hasta verlas). Si el periodo elegido no tiene ninguna, ofrece ver todo el periodo. Así nadie piensa que el mapa no funciona.

## Validación

Los mismos casos y los mismos valores esperados (tolerancia 1e-6) están en `scripts/tests/aeriq-domain.test.js` y en `PublicInterpolationTest.java`. Se evalúa una rejilla de 18 × 21 celdas alrededor del campus.

| Caso | Datos | Resultado comprobado |
| --- | --- | --- |
| Denso | Rejilla 5 × 3, posiciones a ~11 m | Con 30 m: 53 celdas estimadas, 23 insuficientes y 302 sin datos; valores dentro del rango de las muestras; ninguna celda estimada a más del radio de una medición; sobre una medición, su valor exacto |
| Radio configurable | Los mismos datos con 20, 30, 40 y 50 m | 30, 53, 87 y 126 celdas estimadas |
| Disperso | Tres puntos a ~90 m | Ninguna celda estimada con ningún radio admitido |
| Disperso | Dos posiciones próximas | Solo datos insuficientes |
| Disperso | Tres puntos a ~40 m | 0, 3, 11 y 27 celdas con 20, 30, 40 y 50 m |
| Deriva GPS | Tres lecturas a menos de 5 m | Una sola posición; nunca se colorea |
| Simulado | El caso denso marcado como simulado | Los mismos valores que con datos reales |
| Mezcla | Una lectura real, de otra unidad o de otra campaña entre las demás | No se estima |
| Límites | Radio 19, 101, 0 o no numérico | No se estima; 20, 50 y 100 sí |
| Repetidos | Varias lecturas en una posición, en distinto orden | Siempre cuenta la más reciente |
| Punto rojo entre amarillos (T46) | 110 ppb rodeado de seis lecturas de 70 ppb a ~11 m | Zona propia de ~5,5 m; alrededor del punto rojo la zona es roja y cada punto conserva su color |
| Perfiles simulados (T46) | Las 24 posiciones de cada perfil de `2-simulacion.sql` (bueno, regular, malo) | En cada punto la zona tiene el nivel de su medición; el perfil bueno no tiene zonas amarillas ni rojas y el malo sí tiene rojas |
| Solape de campañas (T47) | Dos campañas (40 y 105 ppb) cuyas zonas se tocan | La zona común sale moderada (intermedia), igual en cualquier orden de las campañas |

Además:

- La rejilla de pintado (`raster`) da en cada punto de una sola campaña exactamente lo mismo que `estimate`: sobre la rejilla 18 × 21 reproduce los recuentos de la tabla (53 estimadas, 23 insuficientes; 30, 53, 87 y 126 con 20–50 m; 0, 3, 11 y 27 en el triángulo), funciona de arriba abajo como la pantalla, no pinta con radios fuera de rango, deja que un valor estimado gane a «datos insuficientes» entre campañas, combina las campañas que se solapan y marca el recorte al alcanzar el tope. Una medición aislada pinta un disco de 30 m, no un cuadrado (que llegaría a ~42 m en las esquinas). Mismos casos en `aeriq-domain.test.js` y en `PublicInterpolationTest.java`.
- `scripts/tests/map-interpolation.test.js` ejecuta el mapa web en jsdom con un doble de Leaflet (1 m por píxel) y un lienzo falso que guarda la imagen pintada: una medición aislada solo produce un círculo gris del radio, el caso denso produce zonas de color que coinciden con el cálculo directo en cada punto, el control de radio cambia la cobertura, la consulta de un punto da los tres mensajes y muchos puntos dispersos se pintan sin recorte. También comprueba la ruta del sensor en «Mi organización»: orden de captura, tramos partidos por huecos de más de 10 minutos, cambio de sensor y que en «Públicos» no aparece.
- `scripts/tests/integration-aeriq.py` comprueba que el servidor rechaza radios de campaña fuera de 20–100 m y que el mapa público devuelve el radio guardado.
- `scripts/tests/preview-aeriq.js` sirve posiciones ficticias (un grupo denso, un par y un punto aislado) para revisarlo a ojo.

## Límites

- No es una validación científica: IDW con estos parámetros es una representación prudente, no un modelo de dispersión del ozono.
- Dentro del periodo elegido en el mapa (24 h, 7 días o histórico), cada posición usa su lectura más reciente; lecturas de horas distintas pueden combinarse en una misma zona.
- La precisión depende del GPS del teléfono. La separación mínima de 5 m es un valor de partida, no una medida de la precisión real.
- Los umbrales de color son parámetros de cada campaña, no umbrales oficiales.
- En Android el mapa solo carga mediciones reales.
