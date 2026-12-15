#!/usr/bin/env python3
"""Genera src/database/4-simulacion-ciudades.sql: recorridos SIMULADOS de ozono y temperatura por calles reales.

Las calles y los edificios salen de OpenStreetMap (Overpass) y se guardan en .local-backups/osm-ciudades/
para que volver a ejecutar el script dé el mismo SQL sin red. Los valores son inventados: el ozono es un
campo suave con zonas más altas y más bajas; la temperatura sigue la densidad de edificios (isla de calor:
el centro construido más caluroso y las afueras y los campos sin casas más frescos). Todo va con
simulado = 1 y en campañas «Simulación · …».

Uso:  python scripts/generar-simulacion-ciudades.py
"""
import json, math, random, subprocess, time, uuid
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[1]
CACHE = RAIZ / '.local-backups' / 'osm-ciudades'
SALIDA = RAIZ / 'src' / 'database' / '4-simulacion-ciudades.sql'
OVERPASS = ['https://overpass.kumi.systems/api/interpreter', 'https://maps.mail.ru/osm/tools/overpass/api/interpreter', 'https://overpass-api.de/api/interpreter', 'https://overpass.private.coffee/api/interpreter']
TIPOS = 'primary|secondary|tertiary|residential|living_street|pedestrian|unclassified|footway|service'
PASO_M = 7.0          # separación entre lecturas a lo largo de la calle (el mapa une las que estén a menos de 5 m)
CADENCIA_S = 1.5      # segundos entre lecturas, como el sensor real
VENTANA_H = 20        # todas las sesiones caen en las últimas 20 h desde la importación
NS = uuid.UUID('6f1d2c4e-0a8b-4c55-9d2e-ae710c1a0001')

# clave, zona, centro (lat, lon), radio de búsqueda (m), lecturas de ozono, ozono base (ppb), temperatura base (°C)
# 'nombre' en lugar de radio busca una calle concreta por su nombre (el paseo marítimo).
ZONAS = [
    ('gandia-centro', 'Gandia · centro', (38.9676, -0.1803), 900, 900, 46, 15),
    ('gandia-grau', 'Gandia · Grau', (38.9905, -0.1615), 450, 350, 40, 15),
    ('gandia-platja', 'Gandia · Playa', (39.0025, -0.1625), 500, 350, 36, 15),
    ('gandia-passeig', 'Gandia · Paseo Marítimo de Neptú', (39.0060, -0.1640), {'nombre': 'Passeig Marítim de Neptú', 'radio': 2500}, 300, 33, 15),
    ('gandia-campus', 'Gandia · campus UPV', (38.99636, -0.16604), 320, 220, 38, 15),
    ('gandia-port', 'Gandia · puerto y Venècia', (38.9930, -0.1555), 420, 250, 44, 15),
    ('palmera', 'Palmera', (38.9410, -0.1545), 350, 180, 35, 15),
    ('miramar', 'Miramar', (38.9505, -0.1410), 400, 180, 37, 15),
    ('guardamar', 'Guardamar de la Safor', (38.9615, -0.1488), 300, 150, 36, 15),
    ('valencia', 'Valencia', (39.4699, -0.3763), 900, 400, 52, 16),
    ('madrid', 'Madrid', (40.4168, -3.7038), 900, 400, 56, 9),
    ('barcelona', 'Barcelona', (41.3870, 2.1700), 900, 400, 54, 13),
    ('sevilla', 'Sevilla', (37.3891, -5.9845), 600, 200, 50, 15),
    ('zaragoza', 'Zaragoza', (41.6520, -0.8810), 600, 200, 50, 8),
    ('malaga', 'Málaga', (36.7210, -4.4210), 600, 200, 48, 17),
    ('bilbao', 'Bilbao', (43.2630, -2.9350), 600, 200, 46, 11),
    ('alicante', 'Alicante', (38.3450, -0.4830), 600, 200, 47, 16),
    ('murcia', 'Murcia', (37.9870, -1.1300), 600, 200, 52, 14),
    ('palma', 'Palma', (39.5700, 2.6500), 600, 200, 45, 15),
    ('andorra', 'Andorra la Vella', (42.5070, 1.5210), 450, 150, 42, 3),
]
CAPITALES = [
    ('las-palmas', 'Las Palmas de Gran Canaria', (28.1100, -15.4150), 19), ('santa-cruz', 'Santa Cruz de Tenerife', (28.4682, -16.2546), 19),
    ('cordoba', 'Córdoba', (37.8847, -4.7792), 13), ('valladolid', 'Valladolid', (41.6520, -4.7286), 6),
    ('vigo', 'Vigo', (42.2370, -8.7230), 11), ('gijon', 'Gijón', (43.5420, -5.6630), 10), ('coruna', 'A Coruña', (43.3700, -8.3960), 11),
    ('granada', 'Granada', (37.1760, -3.5990), 9), ('vitoria', 'Vitoria-Gasteiz', (42.8467, -2.6727), 6), ('elche', 'Elche', (38.2655, -0.6990), 15),
    ('oviedo', 'Oviedo', (43.3619, -5.8494), 9), ('pamplona', 'Pamplona', (42.8169, -1.6432), 6), ('donostia', 'San Sebastián', (43.3200, -1.9840), 10),
    ('santander', 'Santander', (43.4630, -3.8050), 11), ('castello', 'Castellón de la Plana', (39.9860, -0.0360), 14), ('salamanca', 'Salamanca', (40.9650, -5.6640), 5),
    ('tarragona', 'Tarragona', (41.1170, 1.2550), 13), ('cartagena', 'Cartagena', (37.6000, -0.9840), 15), ('logrono', 'Logroño', (42.4660, -2.4450), 7),
    ('badajoz', 'Badajoz', (38.8780, -6.9700), 10), ('burgos', 'Burgos', (42.3410, -3.7040), 4), ('toledo', 'Toledo', (39.8570, -4.0230), 8),
    ('leon', 'León', (42.5990, -5.5700), 5), ('cadiz', 'Cádiz', (36.5300, -6.2930), 16), ('albacete', 'Albacete', (38.9950, -1.8560), 6),
    ('almeria', 'Almería', (36.8390, -2.4640), 16), ('huelva', 'Huelva', (37.2580, -6.9490), 15), ('jaen', 'Jaén', (37.7680, -3.7900), 10),
    ('girona', 'Girona', (41.9840, 2.8240), 9), ('lleida', 'Lleida', (41.6150, 0.6260), 6), ('huesca', 'Huesca', (42.1380, -0.4080), 5),
    ('teruel', 'Teruel', (40.3440, -1.1070), 4), ('cuenca', 'Cuenca', (40.0700, -2.1370), 5), ('guadalajara', 'Guadalajara', (40.6310, -3.1660), 7),
    ('segovia', 'Segovia', (40.9480, -4.1180), 4), ('avila', 'Ávila', (40.6560, -4.7000), 3), ('soria', 'Soria', (41.7640, -2.4650), 3),
    ('zamora', 'Zamora', (41.5030, -5.7450), 5), ('palencia', 'Palencia', (42.0100, -4.5320), 5), ('caceres', 'Cáceres', (39.4740, -6.3720), 9),
    ('ciudad-real', 'Ciudad Real', (38.9850, -3.9270), 7), ('lugo', 'Lugo', (43.0100, -7.5560), 7), ('ourense', 'Ourense', (42.3360, -7.8640), 8),
    ('pontevedra', 'Pontevedra', (42.4310, -8.6440), 10), ('merida', 'Mérida', (38.9160, -6.3440), 10), ('ceuta', 'Ceuta', (35.8890, -5.3200), 16),
    ('melilla', 'Melilla', (35.2930, -2.9380), 16), ('benidorm', 'Benidorm', (38.5380, -0.1310), 16), ('torrevieja', 'Torrevieja', (37.9780, -0.6820), 16),
    ('sabadell', 'Sabadell', (41.5480, 2.1070), 11), ('terrassa', 'Terrassa', (41.5630, 2.0090), 10), ('jerez', 'Jerez de la Frontera', (36.6860, -6.1370), 15),
    ('marbella', 'Marbella', (36.5100, -4.8850), 17),
]
ZONAS += [(c, n, p, 350, 60, 34, t) for c, n, p, t in CAPITALES]
# Al final para no cambiar la dirección BLE (por posición) de las zonas que ya estaban importadas.
ZONAS += [('bellreguard', 'Bellreguard', (38.9467, -0.1636), 650, 600, 40, 15)]

TEMP_CADA = 2         # una temperatura cada 2 lecturas de ozono (14 m): el mapa necesita 3 posiciones en el radio

M_LAT = 111320.0


def metros(a, b):
    """Distancia aproximada en metros entre dos (lat, lon) cercanos."""
    dy = (a[0] - b[0]) * M_LAT
    dx = (a[1] - b[1]) * M_LAT * math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot(dx, dy)


def overpass(q):
    """Consulta Overpass probando varios servidores (el principal se satura a menudo)."""
    for intento in range(8):
        r = subprocess.run(['curl', '-s', '--max-time', '200', '-A', 'aeriq-demo-data/1.0', '--data-urlencode', 'data@-', OVERPASS[intento % len(OVERPASS)]],
                           input=q.encode('utf-8'), capture_output=True)
        try:
            return json.loads(r.stdout.decode('utf-8'))
        except ValueError:
            time.sleep(5 * (intento + 1))
    raise SystemExit('Overpass no respondió')


def precargar(zonas):
    """Descarga de una vez las calles de varias zonas por radio y guarda un archivo de caché por zona."""
    faltan = [z for z in zonas if not isinstance(z[3], dict) and not (CACHE / f'{z[0]}.json').exists()]
    CACHE.mkdir(parents=True, exist_ok=True)
    for i in range(0, len(faltan), 10):
        grupo = faltan[i:i + 10]
        filtros = ''.join(f'way(around:{z[3]},{z[2][0]},{z[2][1]})["highway"~"^({TIPOS})$"];' for z in grupo)
        datos = overpass(f'[out:json][timeout:180];({filtros});out geom;')
        for clave, _, centro, radio, *_ in grupo:
            propios = [e for e in datos['elements'] if e.get('geometry') and any(metros((g['lat'], g['lon']), centro) <= radio for g in e['geometry'])]
            (CACHE / f'{clave}.json').write_text(json.dumps({'elements': propios}), encoding='utf-8')
        print(f'  calles: {min(i + 10, len(faltan))}/{len(faltan)} zonas', flush=True)
        time.sleep(1)


def calles(clave, centro, busqueda):
    """Geometría de las calles de la zona (lista de polilíneas), con caché local."""
    CACHE.mkdir(parents=True, exist_ok=True)
    f = CACHE / f'{clave}.json'
    if not f.exists():
        lat, lon = centro
        if isinstance(busqueda, dict):
            filtro = f'way(around:{busqueda["radio"]},{lat},{lon})["highway"]["name"="{busqueda["nombre"]}"];'
        else:
            filtro = f'way(around:{busqueda},{lat},{lon})["highway"~"^({TIPOS})$"];'
        q = f'[out:json][timeout:90];({filtro});out geom;'
        datos = overpass(q)
        f.write_text(json.dumps(datos), encoding='utf-8')
        time.sleep(1)
    datos = json.loads(f.read_text(encoding='utf-8'))
    return [[(g['lat'], g['lon']) for g in e['geometry']] for e in datos['elements'] if e.get('geometry') and len(e['geometry']) > 1]


def precargar_edificios(zonas):
    """Centros de los edificios de cada zona (para la isla de calor), con caché local por zona."""
    faltan = [z for z in zonas if not (CACHE / f'{z[0]}-edificios.json').exists()]
    CACHE.mkdir(parents=True, exist_ok=True)
    for i in range(0, len(faltan), 3):
        grupo = faltan[i:i + 3]
        radio = lambda z: z[3]['radio'] if isinstance(z[3], dict) else z[3] + 200
        filtros = ''.join(f'way(around:{radio(z)},{z[2][0]},{z[2][1]})["building"];' for z in grupo)
        datos = overpass(f'[out:json][timeout:180];({filtros});out center;')
        centros = [(e['center']['lat'], e['center']['lon']) for e in datos['elements'] if e.get('center')]
        for z in grupo:
            propios = [c for c in centros if metros(c, z[2]) <= radio(z)]
            (CACHE / f'{z[0]}-edificios.json').write_text(json.dumps(propios), encoding='utf-8')
        print(f'  edificios: {min(i + 3, len(faltan))}/{len(faltan)} zonas', flush=True)
        time.sleep(1)


def edificios(clave):
    return [tuple(c) for c in json.loads((CACHE / f'{clave}-edificios.json').read_text(encoding='utf-8'))]


def calor(puntos, casas):
    """0 en campo abierto, 1 en lo más construido de la zona: edificios a 60 m y a 150 m de cada posición."""
    rejilla = {}
    for c in casas:
        rejilla.setdefault((int(c[0] * M_LAT // 150), int(c[1] * M_LAT * math.cos(math.radians(c[0])) // 150)), []).append(c)
    def cerca(p, r):
        gy, gx = int(p[0] * M_LAT // 150), int(p[1] * M_LAT * math.cos(math.radians(p[0])) // 150)
        return sum(1 for dy in (-1, 0, 1) for dx in (-1, 0, 1) for c in rejilla.get((gy + dy, gx + dx), ()) if metros(p, c) <= r)
    n60 = [cerca(p, 60) for p in puntos]
    n150 = [cerca(p, 150) for p in puntos]
    def p90(v):
        return max(1, sorted(v)[int(len(v) * 0.9)])
    a, b = p90(n60), p90(n150)
    return [min(1.15, 0.5 * x / a + 0.5 * y / b) for x, y in zip(n60, n150)]


def temperatura(base, nivel, ruido):
    """Isla de calor: 2 °C menos en campo abierto y hasta 2,6 °C más en lo más construido."""
    return round(base - 2.0 + 4.0 * nivel + ruido, 1)


def recorrido(lineas, centro, objetivo, rnd):
    """Une calles cercanas en un paseo continuo y toma una posición cada PASO_M metros."""
    pendientes = list(lineas)
    actual = min((p for l in pendientes for p in l), key=lambda p: metros(p, centro))
    puntos = []
    while pendientes and len(puntos) < objetivo:
        def coste(l):
            return min(metros(actual, l[0]), metros(actual, l[-1])) + 0.35 * metros(l[len(l) // 2], centro)
        linea = min(pendientes, key=coste)
        pendientes.remove(linea)
        if metros(actual, linea[-1]) < metros(actual, linea[0]):
            linea = linea[::-1]
        resto = 0.0
        for a, b in zip(linea, linea[1:]):
            d = metros(a, b)
            t = resto
            while t < d and len(puntos) < objetivo:
                f = t / d
                puntos.append((a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f))
                t += PASO_M
            resto = t - d
        actual = linea[-1]
    # Deriva del GPS: alrededor de 1 m.
    return [(la + rnd.gauss(0, 1.0) / M_LAT, lo + rnd.gauss(0, 1.0) / (M_LAT * math.cos(math.radians(la)))) for la, lo in puntos]


def ozono(puntos, base, rnd):
    """Campo suave: ozono base con 2-4 focos (más altos o más bajos) y un poco de ruido del sensor."""
    # El tamaño de los focos va con lo que mide el recorrido: en un paseo corto no tiñen todo de un color.
    extension = max(metros(puntos[0], p) for p in puntos)
    focos = []
    for i in range(rnd.randint(2, 4)):
        amplitud = rnd.uniform(30, 65) if i == 0 else rnd.choice([1, 1, -1]) * rnd.uniform(10, 35)
        focos.append((rnd.choice(puntos), amplitud, rnd.uniform(0.12, 0.3) * max(extension, 120)))
    valores = []
    for p in puntos:
        v = base + sum(a * math.exp(-(metros(p, c) / s) ** 2) for c, a, s in focos) + rnd.gauss(0, 2.5)
        valores.append(int(round(min(180, max(8, v)))))
    return valores


def sql_texto(s):
    return "'" + s.replace("'", "''") + "'"


def main():
    rnd = random.Random(20261211)
    total = len(ZONAS)
    bloques, resumen, lecturas = [], [], 0
    precargar(ZONAS)
    precargar_edificios(ZONAS)
    for idx, (clave, zona, centro, busqueda, objetivo, base, temp) in enumerate(ZONAS):
        lineas = calles(clave, centro, busqueda)
        if not lineas:
            raise SystemExit(f'Sin calles en {clave}')
        pts = recorrido(lineas, centro, objetivo, rnd)
        vals = ozono(pts, base, rnd)
        niveles = calor(pts, edificios(clave))
        rt = random.Random(f'{clave}/temperatura')
        temps = []
        campana = f'Simulación · {zona}'
        ble = f'D0:00:00:00:C1:{idx + 1:02X}'
        # Cada sesión acaba antes que la siguiente: repartidas entre hace VENTANA_H horas y hace media hora.
        inicio_s = VENTANA_H * 3600 - idx * ((VENTANA_H - 0.5) * 3600 / total)
        filas = []
        contador = rnd.randint(0, 255)
        for i, ((la, lo), v) in enumerate(zip(pts, vals)):
            hace_us = int((inicio_s - i * CADENCIA_S) * 1e6)
            contador = (contador + 1) % 256
            ev = uuid.uuid5(NS, f'{clave}/{i}/14')
            filas.append(f"('{ev}',@a,14,{v},DATE_SUB(@t,INTERVAL {hace_us} MICROSECOND),{la:.7f},{lo:.7f},{rnd.uniform(3.5, 9.5):.1f},{contador},{rnd.randint(-72, -50)},1,1)")
            if i % TEMP_CADA == 0:
                # Las que ya estaban (i % 8 == 4) conservan su evento y su sorteo, así el ozono no cambia.
                g = rnd if i % 8 == 4 else rt
                ruido, prec, rssi = g.gauss(0, 0.6) * 0.5, g.uniform(3.5, 9.5), g.randint(-72, -50)
                ev = uuid.uuid5(NS, f'{clave}/{i}/12')
                tv = temperatura(temp, niveles[i], ruido)
                temps.append(tv)
                filas.append(f"('{ev}',@a,12,{tv},DATE_SUB(@t,INTERVAL {hace_us - 700000} MICROSECOND),{la:.7f},{lo:.7f},{prec:.1f},{contador},{rssi},1,1)")
        lecturas += len(filas)
        bajo = sum(v < 60 for v in vals); alto = sum(v >= 100 for v in vals)
        resumen.append(f'--   {zona:<36} {len(vals):>4} lecturas de ozono · {min(vals)}–{max(vals)} ppb · bajo {bajo}, moderado {len(vals) - bajo - alto}, alto {alto} · {len(temps)} de temperatura {min(temps):.1f}–{max(temps):.1f} °C')
        b = [f'-- ------------------------------------------------------------ {zona}',
             f"INSERT IGNORE INTO zonas (organizacion_id,nombre) VALUES (@org,{sql_texto(zona)});",
             'INSERT INTO campanas (organizacion_id,zona_id,nombre,inicio,fin,activa,publicar,radio_m)',
             f" SELECT @org,z.id,{sql_texto(campana)},DATE_SUB(UTC_DATE(),INTERVAL 7 DAY),DATE_ADD(UTC_DATE(),INTERVAL 60 DAY),1,1,30 FROM zonas z",
             f" WHERE z.organizacion_id=@org AND z.nombre={sql_texto(zona)} AND NOT EXISTS (SELECT 1 FROM campanas WHERE organizacion_id=@org AND nombre={sql_texto(campana)});",
             f"SET @c := (SELECT MIN(id) FROM campanas WHERE organizacion_id=@org AND nombre={sql_texto(campana)});",
             'UPDATE campanas SET inicio=LEAST(inicio,DATE_SUB(UTC_DATE(),INTERVAL 7 DAY)),fin=GREATEST(fin,DATE_ADD(UTC_DATE(),INTERVAL 60 DAY)),activa=1,publicar=1 WHERE id=@c;',
             'INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)',
             f" SELECT @org,1,{sql_texto('AERIQ simulado · ' + zona)},'{ble}',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='{ble}');",
             f"SET @d := (SELECT id FROM dispositivos WHERE direccion_ble='{ble}' AND organizacion_id=@org AND simulado=1);",
             'INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)',
             ' SELECT @org,@d,@op,@c,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 7 DAY) FROM DUAL',
             ' WHERE @d IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@d AND finalizada_en IS NULL);',
             'SET @a := (SELECT id FROM asignaciones WHERE dispositivo_id=@d AND finalizada_en IS NULL);']
        for j in range(0, len(filas), 400):
            b.append('INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado,valida) VALUES')
            b.append(',\n'.join(filas[j:j + 400]))
            b.append(' ON DUPLICATE KEY UPDATE valor=VALUES(valor),capturada_en=VALUES(capturada_en),latitud=VALUES(latitud),longitud=VALUES(longitud),simulado=1,valida=1;')
        bloques.append('\n'.join(b))
    cabecera = f"""-- =====================================================================
-- AERIQ · 4-simulacion-ciudades.sql  (OPCIONAL)
-- Recorridos SIMULADOS de ozono y temperatura por calles reales de {len(ZONAS)} zonas: la Safor (Gandia
-- centro, Grau, playa, paseo marítimo, campus UPV, puerto y Venècia, Palmera, Miramar, Guardamar,
-- Bellreguard) y ciudades de España (y Andorra la Vella). Las calles y los edificios son de OpenStreetMap;
-- los valores son INVENTADOS. La temperatura (una cada 14 m) sigue la densidad de edificios: el centro
-- construido es más caluroso y las afueras y los campos sin casas, más frescos (unos 4 °C de diferencia).
--
-- Todo va marcado como simulado (dispositivos y lecturas con simulado = 1, campañas «Simulación · …»):
-- en el mapa solo aparece al activar «Datos simulados». No toca ninguna medición real ni borra nada.
-- Se puede repetir: no duplica filas y vuelve a poner las lecturas en las últimas {VENTANA_H} h.
-- Importar en la base seleccionada en phpMyAdmin (pestaña Importar), con 1-instalar.sql ya aplicado.
--
-- Las lecturas son de un operador sin acceso («Red de ciudades (simulación)», cuenta desactivada).
-- Generado por scripts/generar-simulacion-ciudades.py. Resumen (umbrales 60 / 100 ppb):
""" + '\n'.join(resumen) + f"""
-- Total: {lecturas} lecturas (ozono y temperatura).
-- =====================================================================
SET NAMES utf8mb4;
SET time_zone = '+00:00';
START TRANSACTION;
INSERT INTO organizaciones (nombre) SELECT 'AERIQ Gandia' FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM organizaciones WHERE nombre='AERIQ Gandia');
SET @org := (SELECT MIN(id) FROM organizaciones WHERE nombre='AERIQ Gandia');
SET @t := UTC_TIMESTAMP(3);
-- Operador de las lecturas simuladas: cuenta desactivada y sin contraseña válida (no puede entrar).
INSERT INTO usuarios (organizacion_id,rol_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave)
 SELECT @org,r.id,'Red de ciudades','(simulación)','red.ciudades.simulacion@aeriq.example','!',0,0 FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='red.ciudades.simulacion@aeriq.example');
SET @op := (SELECT id FROM usuarios WHERE email='red.ciudades.simulacion@aeriq.example' AND organizacion_id=@org);
"""
    SALIDA.write_text(cabecera + '\n' + '\n\n'.join(bloques) + '\n\nCOMMIT;\n', encoding='utf-8', newline='\n')
    print(f'{SALIDA.relative_to(RAIZ)}: {len(ZONAS)} zonas, {lecturas} lecturas')
    print('\n'.join(r[3:] for r in resumen))


if __name__ == '__main__':
    main()
