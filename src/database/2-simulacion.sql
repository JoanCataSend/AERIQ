# Fichero: 2-simulacion.sql
# Autor: Codigo Norte
# Descripción: Datos simulados opcionales: campañas, cuentas, sensores y lecturas de prueba (repetible).
# Fecha: 2026-09-25
# Copyright (c) 2026 Codigo Norte
-- =====================================================================
-- AERIQ · 2-simulacion.sql  (OPCIONAL)
-- Datos de prueba para enseñar la web y la app: tres perfiles de calidad del aire
-- (bueno, regular y malo), uno por campaña. Importar DESPUÉS de
-- 1-instalar.sql, con la misma base seleccionada en phpMyAdmin.
-- No borra nada y se puede repetir: no duplica filas y vuelve a poner las
-- lecturas en las últimas horas para que se vean en el mapa.
--
-- Perfiles: BUENO = campus (Marta, Pau), REGULAR = playa (Lucía), MALO = recinto
-- privado (Álex). Todo va marcado como simulado (dispositivos y lecturas con simulado = 1,
-- correos .example). Cuentas, todas con contraseña 1234:
--   analista.simulacion@aeriq.example   Marta · admin de campaña (campus)
--   operador.simulacion@aeriq.example   Pau   · operador (campus)
--   operadora.simulacion@aeriq.example  Lucía · operadora (playa)
--   operador3.simulacion@aeriq.example  Álex  · operador (recinto, privada)
--   operadora.avenida.simulacion@aeriq.example, operador.parque.simulacion@aeriq.example y
--   operadora.interior.simulacion@aeriq.example · operadores del campus con los perfiles de informe
--   PICO DE TARDE, EPISODIO e INTERIOR (una semana de lecturas horarias cada uno)
--   hector, rosa y tomas.simulacion@aeriq.example · operadores del campus con sensores en cada estado (T58)
--   carla, diego, elena y marcos.simulacion@aeriq.example · operadores del campus en cada estado de acceso
--   (invitación pendiente, invitación caducada, desactivada y sin activar)
-- Si la web es pública, cambia o borra estas cuentas.
-- =====================================================================
SET NAMES utf8mb4;
SET time_zone = '+00:00';
START TRANSACTION;

-- ------------------------------------------------------------ Organización y admin principal
INSERT INTO organizaciones (nombre) SELECT 'AERIQ Gandia' FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM organizaciones WHERE nombre='AERIQ Gandia');
SET @org := (SELECT MIN(id) FROM organizaciones WHERE nombre='AERIQ Gandia');
-- Los cambios de estado de las solicitudes de ejemplo los firma el admin principal.
SET @admin := (SELECT MIN(u.id) FROM usuarios u JOIN roles r ON r.id=u.rol_id AND r.codigo='admin' WHERE u.organizacion_id=@org);

-- ------------------------------------------------------------ Zonas y campañas
INSERT IGNORE INTO zonas (organizacion_id,nombre) VALUES (@org,'Campus UPV Gandia'),(@org,'Playa de Gandia'),(@org,'Recinto municipal');
INSERT INTO campanas (organizacion_id,zona_id,nombre,inicio,fin,activa,publicar,radio_m)
 SELECT @org,z.id,'Simulación · paseo por el campus',DATE_SUB(UTC_DATE(),INTERVAL 7 DAY),DATE_ADD(UTC_DATE(),INTERVAL 60 DAY),1,1,30
 FROM zonas z WHERE z.organizacion_id=@org AND z.nombre='Campus UPV Gandia'
 AND NOT EXISTS (SELECT 1 FROM campanas WHERE organizacion_id=@org AND nombre='Simulación · paseo por el campus');
SET @c1 := (SELECT MIN(id) FROM campanas WHERE organizacion_id=@org AND nombre='Simulación · paseo por el campus');
-- Al repetir la importación, la campaña sigue vigente hoy.
UPDATE campanas SET inicio=LEAST(inicio,DATE_SUB(UTC_DATE(),INTERVAL 7 DAY)),fin=GREATEST(fin,DATE_ADD(UTC_DATE(),INTERVAL 60 DAY)),activa=1 WHERE id=@c1;
INSERT INTO campanas (organizacion_id,zona_id,nombre,inicio,fin,activa,publicar,radio_m)
 SELECT @org,z.id,'Simulación · playa de Gandia',DATE_SUB(UTC_DATE(),INTERVAL 7 DAY),DATE_ADD(UTC_DATE(),INTERVAL 60 DAY),1,1,30
 FROM zonas z WHERE z.organizacion_id=@org AND z.nombre='Playa de Gandia'
 AND NOT EXISTS (SELECT 1 FROM campanas WHERE organizacion_id=@org AND nombre='Simulación · playa de Gandia');
SET @c2 := (SELECT MIN(id) FROM campanas WHERE organizacion_id=@org AND nombre='Simulación · playa de Gandia');
-- Al repetir la importación, la campaña sigue vigente hoy.
UPDATE campanas SET inicio=LEAST(inicio,DATE_SUB(UTC_DATE(),INTERVAL 7 DAY)),fin=GREATEST(fin,DATE_ADD(UTC_DATE(),INTERVAL 60 DAY)),activa=1 WHERE id=@c2;
-- Esta campaña define umbrales propios de ozono; las otras usan los de referencia (60 / 100 ppb).
INSERT IGNORE INTO campana_umbrales (campana_id,magnitud_id,umbral_medio,umbral_alto) VALUES (@c2,14,55,90);
INSERT INTO campanas (organizacion_id,zona_id,nombre,inicio,fin,activa,publicar,radio_m)
 SELECT @org,z.id,'Simulación · recinto municipal (privada)',DATE_SUB(UTC_DATE(),INTERVAL 7 DAY),DATE_ADD(UTC_DATE(),INTERVAL 60 DAY),1,0,30
 FROM zonas z WHERE z.organizacion_id=@org AND z.nombre='Recinto municipal'
 AND NOT EXISTS (SELECT 1 FROM campanas WHERE organizacion_id=@org AND nombre='Simulación · recinto municipal (privada)');
SET @c3 := (SELECT MIN(id) FROM campanas WHERE organizacion_id=@org AND nombre='Simulación · recinto municipal (privada)');
-- Al repetir la importación, la campaña sigue vigente hoy.
UPDATE campanas SET inicio=LEAST(inicio,DATE_SUB(UTC_DATE(),INTERVAL 7 DAY)),fin=GREATEST(fin,DATE_ADD(UTC_DATE(),INTERVAL 60 DAY)),activa=1 WHERE id=@c3;


-- ------------------------------------------------------------ Cuentas de prueba (una campaña cada una)
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Marta','Admin de campaña (simulación)','analista.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='admin_campana' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='analista.simulacion@aeriq.example');
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Pau','Operador (simulación)','operador.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='operador.simulacion@aeriq.example');
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c2,'Lucía','Operadora (simulación)','operadora.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='operadora.simulacion@aeriq.example');
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c3,'Álex','Operador (simulación)','operador3.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='operador3.simulacion@aeriq.example');
-- Si ya existían de una importación anterior: contraseña 1234 y su campaña de nuevo.
UPDATE usuarios SET password_hash='$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2' WHERE email IN ('analista.simulacion@aeriq.example','operador.simulacion@aeriq.example','operadora.simulacion@aeriq.example','operador3.simulacion@aeriq.example');
UPDATE usuarios SET campana_id=@c1 WHERE email IN ('analista.simulacion@aeriq.example','operador.simulacion@aeriq.example') AND organizacion_id=@org;
UPDATE usuarios SET campana_id=@c2 WHERE email='operadora.simulacion@aeriq.example' AND organizacion_id=@org;
UPDATE usuarios SET campana_id=@c3 WHERE email='operador3.simulacion@aeriq.example' AND organizacion_id=@org;
SET @pau := (SELECT id FROM usuarios WHERE email='operador.simulacion@aeriq.example');
SET @lucia := (SELECT id FROM usuarios WHERE email='operadora.simulacion@aeriq.example');
SET @alex := (SELECT id FROM usuarios WHERE email='operador3.simulacion@aeriq.example');

-- ------------------------------------------------------------ AERIQ simulados y asignaciones (uno por operador)
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · campus','D0:00:00:00:00:A1',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:A1');
SET @d1 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:A1' AND organizacion_id=@org AND simulado=1);
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@d1,@pau,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 7 DAY) FROM DUAL
 WHERE @d1 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@d1 AND finalizada_en IS NULL);
SET @a1 := (SELECT id FROM asignaciones WHERE dispositivo_id=@d1 AND finalizada_en IS NULL);
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · playa','D0:00:00:00:00:A2',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:A2');
SET @d2 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:A2' AND organizacion_id=@org AND simulado=1);
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@d2,@lucia,@c2,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 7 DAY) FROM DUAL
 WHERE @d2 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@d2 AND finalizada_en IS NULL);
SET @a2 := (SELECT id FROM asignaciones WHERE dispositivo_id=@d2 AND finalizada_en IS NULL);
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · recinto','D0:00:00:00:00:A3',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:A3');
SET @d3 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:A3' AND organizacion_id=@org AND simulado=1);
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@d3,@alex,@c3,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 7 DAY) FROM DUAL
 WHERE @d3 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@d3 AND finalizada_en IS NULL);
SET @a3 := (SELECT id FROM asignaciones WHERE dispositivo_id=@d3 AND finalizada_en IS NULL);

-- ------------------------------------------------------------ Lecturas simuladas: tres perfiles (T42)
-- Cada campaña es un perfil de calidad del aire para probar el informe y el mapa: BUENO (campus), REGULAR
-- (playa) y MALO (recinto, privada). Por campaña: 24 lecturas de ozono, una por hora en las últimas 24 h, y 6 de
-- temperatura. El valor de cada lectura depende de su hora local (UTC+1, hora de invierno peninsular), así el
-- veredicto por franjas sale igual se importe a la hora que se importe. Ozono en ppb, temperatura en °C, fechas UTC.
-- Posiciones en una rejilla de unos 11 m para que el mapa pueda interpolar. Todo va con simulado = 1.
-- Repetible: cada evento se actualiza con la hora y el valor nuevos (también los 54 de versiones anteriores).
-- Además hay 2 lecturas descartadas de ejemplo (HU35), guardadas como no válidas.
-- Perfil BUENO · campus (umbrales 60/100): todo por debajo de 60 ppb, sin picos
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae300000-0000-4000-8000-',LPAD(0+t.k+1,12,'0')),@a1,14,
  ELT(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))+1,24,22,21,20,20,22,26,30,34,38,41,44,47,49,51,52,50,46,41,36,32,29,27,25),
  t.cap,ROUND(38.996651+FLOOR(t.k/6)*0.0001,6),ROUND(-0.166009+MOD(t.k,6)*0.00013,6),5,t.k+1,-55-MOD(t.k,12),1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL k*60+5 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 k UNION ALL SELECT 2 k UNION ALL SELECT 3 k UNION ALL SELECT 4 k UNION ALL SELECT 5 k UNION ALL SELECT 6 k UNION ALL SELECT 7 k UNION ALL SELECT 8 k UNION ALL SELECT 9 k UNION ALL SELECT 10 k UNION ALL SELECT 11 k UNION ALL SELECT 12 k UNION ALL SELECT 13 k UNION ALL SELECT 14 k UNION ALL SELECT 15 k UNION ALL SELECT 16 k UNION ALL SELECT 17 k UNION ALL SELECT 18 k UNION ALL SELECT 19 k UNION ALL SELECT 20 k UNION ALL SELECT 21 k UNION ALL SELECT 22 k UNION ALL SELECT 23 k) h) t
 WHERE @a1 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
-- Temperatura del módulo: seis lecturas, una cada cuatro horas.
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae300000-0000-4000-8000-',LPAD(0+25+t.k,12,'0')),@a1,12,ELT(t.k+1,17.5,16.0,19.5,23.0,24.5,21.0),
  t.cap,38.996651,-0.166009,5,100+t.k,-60,1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL k*240+10 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) h) t
 WHERE @a1 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);

-- HU35 · Dos lecturas descartadas de ejemplo en el campus, para enseñar que quedan guardadas como no válidas
-- (con su motivo) y que no salen en el mapa, el informe, el historial ni el CSV:
-- una fuera de rango (742 ppb, el máximo admitido es 500) y otra anómala (168 ppb entre lecturas de unos 45).
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado,valida,motivo_descarte)
 SELECT CONCAT('ae300000-0000-4000-8000-',LPAD(91+t.k,12,'0')),@a1,14,ELT(t.k+1,742,168),
  DATE_SUB(UTC_TIMESTAMP(3),INTERVAL ELT(t.k+1,185,425) MINUTE),ROUND(38.996651+0.00005,6),ROUND(-0.166009+(2+t.k)*0.00013,6),5,200+t.k,-58,1,0,ELT(t.k+1,'fuera_de_rango','anomala')
 FROM (SELECT 0 k UNION ALL SELECT 1) t WHERE @a1 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),latitud=VALUES(latitud),longitud=VALUES(longitud),
 valida=VALUES(valida),motivo_descarte=VALUES(motivo_descarte),simulado=VALUES(simulado);
-- ------------------------------------------------------------ Perfiles de informe en el campus (curvas distintas)
-- Para probar el informe con curvas variadas, la campaña del campus (la de Marta) tiene además tres AERIQ
-- simulados con una semana de lecturas de ozono, una por hora (168 cada uno), y temperatura cada 3 horas (56).
-- Cada uno lo lleva un operador de prueba. Como arriba, el valor depende de la hora local (UTC+1) y del día,
-- con un ruido fijo, así cada importación da la misma curva. Todo va con simulado = 1 y correos .example.
-- PICO DE TARDE · avenida: noches limpias y subida diaria hasta 72-88 ppb hacia las 15-16 h. Supera el umbral
-- moderado (60) todas las tardes y nunca el alto (100): curva fotoquímica típica de un día soleado con tráfico.
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Nuria','Operadora · avenida (simulación)','operadora.avenida.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='operadora.avenida.simulacion@aeriq.example');
UPDATE usuarios SET password_hash='$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',campana_id=@c1 WHERE email='operadora.avenida.simulacion@aeriq.example' AND organizacion_id=@org;
SET @p1 := (SELECT id FROM usuarios WHERE email='operadora.avenida.simulacion@aeriq.example');
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · avenida','D0:00:00:00:00:B1',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:B1');
SET @dp1 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:B1' AND organizacion_id=@org AND simulado=1);
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@dp1,@p1,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 8 DAY) FROM DUAL
 WHERE @dp1 IS NOT NULL AND @p1 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@dp1 AND finalizada_en IS NULL);
SET @ap1 := (SELECT id FROM asignaciones WHERE dispositivo_id=@dp1 AND finalizada_en IS NULL);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae310001-0000-4000-8000-',LPAD(t.k,12,'0')),@ap1,14,GREATEST(0,ELT(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))+1,22,20,19,18,18,20,26,34,42,50,58,65,71,76,80,78,72,63,54,46,38,32,28,24)+ELT(FLOOR(t.k/24)+1,6,2,-4,8,0,-6,3)+(MOD(t.k*37+11,9)-4)),
  t.cap,ROUND(38.9956+FLOOR(t.k/14)*4e-05,6),ROUND(-0.1689+MOD(t.k,14)*4e-05,6),5,t.k,-55-MOD(t.k,12),1
 FROM (SELECT h.k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL h.k*60+7 MINUTE) AS cap FROM (SELECT a.n+b.n*10+c.n*100 AS k FROM (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) b CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) c WHERE a.n+b.n*10+c.n*100<168) h) t
 WHERE @ap1 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae320001-0000-4000-8000-',LPAD(t.k,12,'0')),@ap1,12,
  ELT(FLOOR(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))/3)+1,12.5,11.5,12.0,15.5,19.0,20.5,17.0,14.0),
  t.cap,38.9956,-0.1689,5,t.k,-60,1
 FROM (SELECT h.k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL h.k*180+12 MINUTE) AS cap FROM (SELECT a.n+b.n*10+c.n*100 AS k FROM (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) b CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) c WHERE a.n+b.n*10+c.n*100<168) h WHERE h.k<56) t
 WHERE @ap1 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
-- EPISODIO · parque: semana tranquila (25-45 ppb) con un episodio de dos días (hace 2 y 3 días) que llega a
-- unos 120 ppb por la tarde y se queda en nivel moderado de noche; después baja poco a poco.
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Iker','Operador · parque (simulación)','operador.parque.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='operador.parque.simulacion@aeriq.example');
UPDATE usuarios SET password_hash='$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',campana_id=@c1 WHERE email='operador.parque.simulacion@aeriq.example' AND organizacion_id=@org;
SET @p2 := (SELECT id FROM usuarios WHERE email='operador.parque.simulacion@aeriq.example');
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · parque','D0:00:00:00:00:B2',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:B2');
SET @dp2 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:B2' AND organizacion_id=@org AND simulado=1);
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@dp2,@p2,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 8 DAY) FROM DUAL
 WHERE @dp2 IS NOT NULL AND @p2 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@dp2 AND finalizada_en IS NULL);
SET @ap2 := (SELECT id FROM asignaciones WHERE dispositivo_id=@dp2 AND finalizada_en IS NULL);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae310002-0000-4000-8000-',LPAD(t.k,12,'0')),@ap2,14,GREATEST(0,ROUND(ELT(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))+1,26,25,24,24,24,25,27,30,33,36,39,41,43,44,45,44,42,39,36,33,31,29,28,27)*ELT(FLOOR(t.k/24)+1,1,1.15,2.4,2.7,1.4,1,1))+(MOD(t.k*37+11,9)-4)),
  t.cap,ROUND(38.9979+FLOOR(t.k/14)*4e-05,6),ROUND(-0.1648+MOD(t.k,14)*4e-05,6),5,t.k,-55-MOD(t.k,12),1
 FROM (SELECT h.k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL h.k*60+7 MINUTE) AS cap FROM (SELECT a.n+b.n*10+c.n*100 AS k FROM (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) b CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) c WHERE a.n+b.n*10+c.n*100<168) h) t
 WHERE @ap2 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae320002-0000-4000-8000-',LPAD(t.k,12,'0')),@ap2,12,
  ELT(FLOOR(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))/3)+1,12.5,11.5,12.0,15.5,19.0,20.5,17.0,14.0),
  t.cap,38.9979,-0.1648,5,t.k,-60,1
 FROM (SELECT h.k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL h.k*180+12 MINUTE) AS cap FROM (SELECT a.n+b.n*10+c.n*100 AS k FROM (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) b CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) c WHERE a.n+b.n*10+c.n*100<168) h WHERE h.k<56) t
 WHERE @ap2 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
-- INTERIOR · aula ventilada: casi plano y bajo (8-21 ppb) con algo de ruido; sensor fijo, siempre en el mismo punto.
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Sara','Operadora · interior (simulación)','operadora.interior.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='operadora.interior.simulacion@aeriq.example');
UPDATE usuarios SET password_hash='$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',campana_id=@c1 WHERE email='operadora.interior.simulacion@aeriq.example' AND organizacion_id=@org;
SET @p3 := (SELECT id FROM usuarios WHERE email='operadora.interior.simulacion@aeriq.example');
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · interior','D0:00:00:00:00:B3',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:B3');
SET @dp3 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:B3' AND organizacion_id=@org AND simulado=1);
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@dp3,@p3,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 8 DAY) FROM DUAL
 WHERE @dp3 IS NOT NULL AND @p3 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@dp3 AND finalizada_en IS NULL);
SET @ap3 := (SELECT id FROM asignaciones WHERE dispositivo_id=@dp3 AND finalizada_en IS NULL);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae310003-0000-4000-8000-',LPAD(t.k,12,'0')),@ap3,14,GREATEST(0,ROUND(ELT(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))+1,10,10,9,9,9,10,11,13,15,16,17,18,18,19,19,18,17,16,15,14,13,12,11,11)+(MOD(t.k*37+11,9)-4)/2)),
  t.cap,38.997,-0.167,5,t.k,-55-MOD(t.k,12),1
 FROM (SELECT h.k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL h.k*60+7 MINUTE) AS cap FROM (SELECT a.n+b.n*10+c.n*100 AS k FROM (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) b CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) c WHERE a.n+b.n*10+c.n*100<168) h) t
 WHERE @ap3 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae320003-0000-4000-8000-',LPAD(t.k,12,'0')),@ap3,12,
  ELT(FLOOR(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))/3)+1,19.5,19.0,19.0,20.5,22.0,22.5,21.5,20.5),
  t.cap,38.997,-0.167,5,t.k,-60,1
 FROM (SELECT h.k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL h.k*180+12 MINUTE) AS cap FROM (SELECT a.n+b.n*10+c.n*100 AS k FROM (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) b CROSS JOIN (SELECT 0 n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) c WHERE a.n+b.n*10+c.n*100<168) h WHERE h.k<56) t
 WHERE @ap3 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
-- Perfil REGULAR · playa (umbrales propios 55/90): buena de madrugada y regular el resto, picos moderados
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae300000-0000-4000-8000-',LPAD(30+t.k+1,12,'0')),@a2,14,
  ELT(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))+1,38,36,35,34,35,37,45,52,60,66,70,74,79,84,87,86,82,76,70,66,62,58,54,48),
  t.cap,ROUND(38.999+FLOOR(t.k/6)*0.0001,6),ROUND(-0.1589+MOD(t.k,6)*0.00013,6),5,t.k+1,-55-MOD(t.k,12),1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL k*60+5 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 k UNION ALL SELECT 2 k UNION ALL SELECT 3 k UNION ALL SELECT 4 k UNION ALL SELECT 5 k UNION ALL SELECT 6 k UNION ALL SELECT 7 k UNION ALL SELECT 8 k UNION ALL SELECT 9 k UNION ALL SELECT 10 k UNION ALL SELECT 11 k UNION ALL SELECT 12 k UNION ALL SELECT 13 k UNION ALL SELECT 14 k UNION ALL SELECT 15 k UNION ALL SELECT 16 k UNION ALL SELECT 17 k UNION ALL SELECT 18 k UNION ALL SELECT 19 k UNION ALL SELECT 20 k UNION ALL SELECT 21 k UNION ALL SELECT 22 k UNION ALL SELECT 23 k) h) t
 WHERE @a2 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
-- Temperatura del módulo: seis lecturas, una cada cuatro horas.
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae300000-0000-4000-8000-',LPAD(30+25+t.k,12,'0')),@a2,12,ELT(t.k+1,17.5,16.0,19.5,23.0,24.5,21.0),
  t.cap,38.999,-0.1589,5,100+t.k,-60,1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL k*240+10 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) h) t
 WHERE @a2 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);

-- Perfil MALO · recinto (umbrales 60/100): mala por la mañana y por la tarde, picos altos
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae300000-0000-4000-8000-',LPAD(60+t.k+1,12,'0')),@a3,14,
  ELT(HOUR(DATE_ADD(t.cap,INTERVAL 1 HOUR))+1,66,62,60,58,61,65,84,94,102,110,116,121,126,131,134,129,120,112,104,98,92,86,78,72),
  t.cap,ROUND(38.9674+FLOOR(t.k/6)*0.0001,6),ROUND(-0.182+MOD(t.k,6)*0.00013,6),5,t.k+1,-55-MOD(t.k,12),1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL k*60+5 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 k UNION ALL SELECT 2 k UNION ALL SELECT 3 k UNION ALL SELECT 4 k UNION ALL SELECT 5 k UNION ALL SELECT 6 k UNION ALL SELECT 7 k UNION ALL SELECT 8 k UNION ALL SELECT 9 k UNION ALL SELECT 10 k UNION ALL SELECT 11 k UNION ALL SELECT 12 k UNION ALL SELECT 13 k UNION ALL SELECT 14 k UNION ALL SELECT 15 k UNION ALL SELECT 16 k UNION ALL SELECT 17 k UNION ALL SELECT 18 k UNION ALL SELECT 19 k UNION ALL SELECT 20 k UNION ALL SELECT 21 k UNION ALL SELECT 22 k UNION ALL SELECT 23 k) h) t
 WHERE @a3 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);
-- Temperatura del módulo: seis lecturas, una cada cuatro horas.
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae300000-0000-4000-8000-',LPAD(60+25+t.k,12,'0')),@a3,12,ELT(t.k+1,17.5,16.0,19.5,23.0,24.5,21.0),
  t.cap,38.9674,-0.182,5,100+t.k,-60,1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL k*240+10 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) h) t
 WHERE @a3 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),magnitud_id=VALUES(magnitud_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),precision_m=VALUES(precision_m),contador=VALUES(contador),rssi=VALUES(rssi),simulado=VALUES(simulado);

-- ------------------------------------------------------------ Sensores en todos los estados (T58)
-- Para ver en «Dispositivos AERIQ» (campus) cada estado de la tabla, con sus márgenes (T57):
--   sin actividad reciente (última lectura hace 3 h), inactivo (hace 5 días), sin uso (hace 45 días),
--   dado de baja (retirado, lecturas de hace 60 días) y sin operador (asignación cerrada, nunca ha medido).
-- «Recibiendo ahora» son los sensores de arriba justo después de importar (sus lecturas son de hace minutos).
-- Las fechas se calculan desde la hora de la importación, así cada estado se mantiene al volver a importar.
-- Operadores: hector/rosa/tomas.simulacion@aeriq.example, contraseña 1234. Todo con simulado = 1.
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Héctor','Operador (simulación)','hector.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='hector.simulacion@aeriq.example');
UPDATE usuarios SET apellidos='Operador (simulación)',password_hash='$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',campana_id=@c1 WHERE email='hector.simulacion@aeriq.example' AND organizacion_id=@org;
SET @ue1 := (SELECT id FROM usuarios WHERE email='hector.simulacion@aeriq.example');
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · sin actividad reciente','D0:00:00:00:00:C1',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C1');
SET @de1 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C1' AND organizacion_id=@org AND simulado=1);
UPDATE dispositivos SET activo=1 WHERE id=@de1;
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@de1,@ue1,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 10 DAY) FROM DUAL
 WHERE @de1 IS NOT NULL AND @ue1 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@de1);
SET @ae1 := (SELECT id FROM asignaciones WHERE dispositivo_id=@de1 ORDER BY iniciada_en DESC,id DESC LIMIT 1);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,recibida_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae330001-0000-4000-8000-',LPAD(t.k,12,'0')),@ae1,14,ELT(t.k+1,32,35,38,41,37,34),t.cap,t.cap,ROUND(38.9961+t.k*0.00004,6),-0.1654,5,t.k,-60,1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 180+k*60 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) h) t
 WHERE @ae1 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),recibida_en=VALUES(recibida_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),simulado=VALUES(simulado);
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Rosa','Operadora (simulación)','rosa.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='rosa.simulacion@aeriq.example');
UPDATE usuarios SET apellidos='Operadora (simulación)',password_hash='$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',campana_id=@c1 WHERE email='rosa.simulacion@aeriq.example' AND organizacion_id=@org;
SET @ue2 := (SELECT id FROM usuarios WHERE email='rosa.simulacion@aeriq.example');
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · inactivo','D0:00:00:00:00:C2',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C2');
SET @de2 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C2' AND organizacion_id=@org AND simulado=1);
UPDATE dispositivos SET activo=1 WHERE id=@de2;
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@de2,@ue2,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 20 DAY) FROM DUAL
 WHERE @de2 IS NOT NULL AND @ue2 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@de2);
SET @ae2 := (SELECT id FROM asignaciones WHERE dispositivo_id=@de2 ORDER BY iniciada_en DESC,id DESC LIMIT 1);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,recibida_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae330002-0000-4000-8000-',LPAD(t.k,12,'0')),@ae2,14,ELT(t.k+1,32,35,38,41,37,34),t.cap,t.cap,ROUND(38.9959+t.k*0.00004,6),-0.1652,5,t.k,-60,1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 7200+k*60 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) h) t
 WHERE @ae2 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),recibida_en=VALUES(recibida_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),simulado=VALUES(simulado);
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Tomás','Operador (simulación)','tomas.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',1,0,UTC_TIMESTAMP() FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='tomas.simulacion@aeriq.example');
UPDATE usuarios SET apellidos='Operador (simulación)',password_hash='$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',campana_id=@c1 WHERE email='tomas.simulacion@aeriq.example' AND organizacion_id=@org;
SET @ue3 := (SELECT id FROM usuarios WHERE email='tomas.simulacion@aeriq.example');
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · sin uso','D0:00:00:00:00:C3',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C3');
SET @de3 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C3' AND organizacion_id=@org AND simulado=1);
UPDATE dispositivos SET activo=1 WHERE id=@de3;
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en)
 SELECT @org,@de3,@ue3,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 60 DAY) FROM DUAL
 WHERE @de3 IS NOT NULL AND @ue3 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@de3);
SET @ae3 := (SELECT id FROM asignaciones WHERE dispositivo_id=@de3 ORDER BY iniciada_en DESC,id DESC LIMIT 1);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,recibida_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae330003-0000-4000-8000-',LPAD(t.k,12,'0')),@ae3,14,ELT(t.k+1,32,35,38,41,37,34),t.cap,t.cap,ROUND(38.9957+t.k*0.00004,6),-0.165,5,t.k,-60,1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 64800+k*60 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) h) t
 WHERE @ae3 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),recibida_en=VALUES(recibida_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),simulado=VALUES(simulado);
-- Dado de baja: la asignación se cerró al retirarlo; conserva sus lecturas antiguas.
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · dado de baja','D0:00:00:00:00:C4',0,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C4');
SET @de4 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C4' AND organizacion_id=@org AND simulado=1);
UPDATE dispositivos SET activo=0 WHERE id=@de4;
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en,finalizada_en)
 SELECT @org,@de4,@ue2,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 90 DAY),DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 50 DAY) FROM DUAL
 WHERE @de4 IS NOT NULL AND @ue2 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@de4);
UPDATE asignaciones SET finalizada_en=COALESCE(finalizada_en,UTC_TIMESTAMP(3)) WHERE dispositivo_id=@de4;
SET @ae4 := (SELECT id FROM asignaciones WHERE dispositivo_id=@de4 ORDER BY iniciada_en DESC,id DESC LIMIT 1);
INSERT INTO mediciones (evento,asignacion_id,magnitud_id,valor,capturada_en,recibida_en,latitud,longitud,precision_m,contador,rssi,simulado)
 SELECT CONCAT('ae330004-0000-4000-8000-',LPAD(t.k,12,'0')),@ae4,14,ELT(t.k+1,32,35,38,41,37,34),t.cap,t.cap,ROUND(38.9955+t.k*0.00004,6),-0.1648,5,t.k,-60,1
 FROM (SELECT k,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 86400+k*60 MINUTE) AS cap FROM (SELECT 0 k UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) h) t
 WHERE @ae4 IS NOT NULL
ON DUPLICATE KEY UPDATE asignacion_id=VALUES(asignacion_id),valor=VALUES(valor),capturada_en=VALUES(capturada_en),recibida_en=VALUES(recibida_en),
 latitud=VALUES(latitud),longitud=VALUES(longitud),simulado=VALUES(simulado);
-- Sin operador: estuvo en el campus, se le quitó a su operador y nunca llegó a medir.
INSERT INTO dispositivos (organizacion_id,modelo_id,nombre,direccion_ble,activo,simulado)
 SELECT @org,1,'AERIQ simulado · sin operador','D0:00:00:00:00:C5',1,1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C5');
SET @de5 := (SELECT id FROM dispositivos WHERE direccion_ble='D0:00:00:00:00:C5' AND organizacion_id=@org AND simulado=1);
UPDATE dispositivos SET activo=1 WHERE id=@de5;
INSERT INTO asignaciones (organizacion_id,dispositivo_id,trabajador_id,campana_id,iniciada_en,finalizada_en)
 SELECT @org,@de5,@ue3,@c1,DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 30 DAY),DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 20 DAY) FROM DUAL
 WHERE @de5 IS NOT NULL AND @ue3 IS NOT NULL AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE dispositivo_id=@de5);
UPDATE asignaciones SET finalizada_en=COALESCE(finalizada_en,UTC_TIMESTAMP(3)) WHERE dispositivo_id=@de5;

-- ------------------------------------------------------------ Operadores en cada estado de acceso
-- Cuatro operadores del campus (los ve Marta en «Equipo»), uno por estado de la columna «Acceso»:
-- Carla · invitación pendiente (caduca dentro de 5 días), Diego · invitación caducada (hace 3 días),
-- Elena · desactivada (entró y después se desactivó su cuenta) y Marcos · sin activar (cuenta creada sin
-- invitación aceptada). Activos ya hay varios arriba. Sin sensor asignado. Cada importación vuelve a poner
-- el estado y la fecha de la invitación respecto a hoy.
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Carla','Operadora (simulación)','carla.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',0,0,NULL FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='carla.simulacion@aeriq.example');
UPDATE usuarios SET apellidos='Operadora (simulación)',campana_id=@c1,activo=0,debe_cambiar_clave=1,invitacion_expira_en=UTC_TIMESTAMP()+INTERVAL 5 DAY,verificado_en=NULL WHERE email='carla.simulacion@aeriq.example' AND organizacion_id=@org;
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Diego','Operador (simulación)','diego.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',0,0,NULL FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='diego.simulacion@aeriq.example');
UPDATE usuarios SET apellidos='Operador (simulación)',campana_id=@c1,activo=0,debe_cambiar_clave=1,invitacion_expira_en=UTC_TIMESTAMP()-INTERVAL 3 DAY,verificado_en=NULL WHERE email='diego.simulacion@aeriq.example' AND organizacion_id=@org;
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Elena','Operadora (simulación)','elena.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',0,0,NULL FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='elena.simulacion@aeriq.example');
UPDATE usuarios SET apellidos='Operadora (simulación)',campana_id=@c1,activo=0,debe_cambiar_clave=0,invitacion_expira_en=NULL,verificado_en=UTC_TIMESTAMP()-INTERVAL 40 DAY WHERE email='elena.simulacion@aeriq.example' AND organizacion_id=@org;
INSERT INTO usuarios (organizacion_id,rol_id,campana_id,nombre,apellidos,email,password_hash,activo,debe_cambiar_clave,verificado_en)
 SELECT @org,r.id,@c1,'Marcos','Operador (simulación)','marcos.simulacion@aeriq.example','$2y$10$/MrmCv/SRn0c1d9JG47pJuozOWhX7bR6KfEGG6iZO2oB.NtFstlY2',0,0,NULL FROM roles r
 WHERE r.codigo='trabajador' AND NOT EXISTS (SELECT 1 FROM usuarios WHERE email='marcos.simulacion@aeriq.example');
UPDATE usuarios SET apellidos='Operador (simulación)',campana_id=@c1,activo=0,debe_cambiar_clave=0,invitacion_expira_en=NULL,verificado_en=NULL WHERE email='marcos.simulacion@aeriq.example' AND organizacion_id=@org;

-- ------------------------------------------------------------ Solicitudes comerciales
-- Servicios: kits, estudio (superficie opcional, duración) y asesoramiento. Cada solicitud
-- lleva su tipo de organización y al menos un objetivo de medición.
INSERT INTO solicitudes (servicio_id,tipo_organizacion_id,estado_id,entidad,contacto,email,municipio,provincia,zona,superficie,duracion,necesidades,recibida_en)
 SELECT s.id,t.id,e.id,'Ayuntamiento de ejemplo (simulación)','Responsable municipal','municipio.simulacion@example.test','Gandia','Valencia','Parques del municipio',NULL,'','Kits para una campaña de movilidad.',DATE_SUB(UTC_TIMESTAMP(),INTERVAL 3 DAY)
 FROM servicios s JOIN estados_solicitud e ON e.codigo='pendiente' JOIN tipos_organizacion t ON t.codigo='administracion'
 WHERE s.codigo='kits' AND NOT EXISTS (SELECT 1 FROM solicitudes WHERE email='municipio.simulacion@example.test' AND entidad='Ayuntamiento de ejemplo (simulación)');
SET @s := (SELECT MIN(id) FROM solicitudes WHERE email='municipio.simulacion@example.test' AND entidad='Ayuntamiento de ejemplo (simulación)');
INSERT IGNORE INTO solicitud_objetivos (solicitud_id,objetivo_id)
 SELECT @s,o.id FROM objetivos_medicion o WHERE o.codigo IN ('espacios_publicos');
INSERT INTO solicitudes_historial (solicitud_id,estado_id,usuario_id,cambiado_en)
 SELECT * FROM (SELECT @s,e.id,NULL,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 72 HOUR) FROM estados_solicitud e WHERE e.codigo='pendiente') h
 WHERE NOT EXISTS (SELECT 1 FROM solicitudes_historial WHERE solicitud_id=@s);
INSERT INTO solicitudes (servicio_id,tipo_organizacion_id,estado_id,entidad,contacto,email,municipio,provincia,zona,superficie,duracion,necesidades,recibida_en)
 SELECT s.id,t.id,e.id,'Empresa de ejemplo (simulación)','Responsable ambiental','empresa.simulacion@example.test','Oliva','Valencia','Recinto industrial',NULL,'','Comparar turnos y zonas de acceso.',DATE_SUB(UTC_TIMESTAMP(),INTERVAL 2 DAY)
 FROM servicios s JOIN estados_solicitud e ON e.codigo='en_revision' JOIN tipos_organizacion t ON t.codigo='empresa'
 WHERE s.codigo='kits' AND NOT EXISTS (SELECT 1 FROM solicitudes WHERE email='empresa.simulacion@example.test' AND entidad='Empresa de ejemplo (simulación)');
SET @s := (SELECT MIN(id) FROM solicitudes WHERE email='empresa.simulacion@example.test' AND entidad='Empresa de ejemplo (simulación)');
INSERT IGNORE INTO solicitud_objetivos (solicitud_id,objetivo_id)
 SELECT @s,o.id FROM objetivos_medicion o WHERE o.codigo IN ('salud_laboral');
INSERT INTO solicitudes_historial (solicitud_id,estado_id,usuario_id,cambiado_en)
 SELECT * FROM (SELECT @s,e.id,NULL,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 48 HOUR) FROM estados_solicitud e WHERE e.codigo='pendiente'
  UNION ALL SELECT @s,e.id,@admin,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 42 HOUR) FROM estados_solicitud e WHERE e.codigo='en_revision') h
 WHERE NOT EXISTS (SELECT 1 FROM solicitudes_historial WHERE solicitud_id=@s);
INSERT INTO solicitudes (servicio_id,tipo_organizacion_id,estado_id,entidad,contacto,email,municipio,provincia,zona,superficie,duracion,necesidades,recibida_en)
 SELECT s.id,t.id,e.id,'Centro educativo de ejemplo (simulación)','Coordinación del centro','centro.simulacion@example.test','Tavernes de la Valldigna','Valencia','Entorno del centro',2500,'2 semanas','Estudio con informe y evolución diaria.',DATE_SUB(UTC_TIMESTAMP(),INTERVAL 1 DAY)
 FROM servicios s JOIN estados_solicitud e ON e.codigo='respondida' JOIN tipos_organizacion t ON t.codigo='otra'
 WHERE s.codigo='estudio' AND NOT EXISTS (SELECT 1 FROM solicitudes WHERE email='centro.simulacion@example.test' AND entidad='Centro educativo de ejemplo (simulación)');
SET @s := (SELECT MIN(id) FROM solicitudes WHERE email='centro.simulacion@example.test' AND entidad='Centro educativo de ejemplo (simulación)');
INSERT IGNORE INTO solicitud_objetivos (solicitud_id,objetivo_id)
 SELECT @s,o.id FROM objetivos_medicion o WHERE o.codigo IN ('espacios_publicos','investigacion');
INSERT IGNORE INTO solicitud_resultados (solicitud_id,resultado_id)
 SELECT @s,r.id FROM resultados_solicitud r WHERE r.codigo IN ('informe_tecnico','evolucion');
INSERT INTO solicitudes_historial (solicitud_id,estado_id,usuario_id,cambiado_en)
 SELECT * FROM (SELECT @s,e.id,NULL,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 24 HOUR) FROM estados_solicitud e WHERE e.codigo='pendiente'
  UNION ALL SELECT @s,e.id,@admin,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 18 HOUR) FROM estados_solicitud e WHERE e.codigo='en_revision'
  UNION ALL SELECT @s,e.id,@admin,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 12 HOUR) FROM estados_solicitud e WHERE e.codigo='respondida') h
 WHERE NOT EXISTS (SELECT 1 FROM solicitudes_historial WHERE solicitud_id=@s);
COMMIT;

-- Resumen: lo que hay ahora en la base (fechas en UTC).
SELECT campana, origen, COUNT(*) AS lecturas, MAX(fecha_utc) AS ultima_utc FROM vista_mediciones GROUP BY campana, origen ORDER BY campana;
SELECT nombre, email, organizacion, rol, estado FROM vista_usuarios ORDER BY organizacion, rol;
SELECT id, servicio, tipo_organizacion, estado, entidad, objetivos, resultados FROM vista_solicitudes ORDER BY id;
