<?php
/*
 * Fichero: actividad-unit.php
 * Autor: Codigo Norte
 * Descripción: Pruebas del resumen de actividad del portador (T72/H11), sin red ni base de datos.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

/**
 * Uso:
 *   php scripts/tests/actividad-unit.php
 *
 * Comprueba aeriq_activity_summary(): horas con huecos de más de 10 minutos, km sin ruido ni saltos de GPS,
 * cambio de sensor y periodos (7 días, 30 días y total). La consulta (solo lecturas de ozono válidas, reales y
 * del portador) la cubre scripts/tests/integration-aeriq.py.
 */
require __DIR__.'/../../src/web/server/Actividad.php';

function check(bool $ok,string $message): void { if (!$ok) {fwrite(STDERR,"FALLO: $message\n");exit(1);} }

$now=1_800_000_000.0;$lat=38.99665;$lon=-0.166;
// Un paso de ~11 m hacia el norte cada 30 s (0,37 m/s, caminando), con 5 m de precisión.
$walk=function(float $start,int $n,int $device=1,int $assignment=1) use ($lat,$lon): array {
    $out=[];for ($i=0;$i<$n;$i++) $out[]=['t'=>$start+$i*30,'latitud'=>$lat+$i*0.0001,'longitud'=>$lon,'precision_m'=>5,'dispositivo_id'=>$device,'asignacion_id'=>$assignment];
    return $out;
};

// 1. Una salida de 11 lecturas: 300 s y 10 tramos de ~11,1 m.
$s=aeriq_activity_summary($walk($now-3600,11),$now);
check($s['total']['mediciones']===11,'cuenta las mediciones');
check($s['total']['segundos']===300,'suma el tiempo entre lecturas: '.$s['total']['segundos']);
check(abs($s['total']['metros']-111)<=1,'suma los tramos: '.$s['total']['metros']);
check($s['semana']==$s['total'] && $s['mes']==$s['total'],'una salida de hoy cuenta en los tres periodos');

// 2. Un hueco de más de 10 minutos parte la salida: no suma ese tiempo ni ese tramo.
$rows=array_merge($walk($now-7200,5),$walk($now-7200+120+700,5));
$s=aeriq_activity_summary($rows,$now)['total'];
check($s['segundos']===240,'el hueco largo no suma tiempo: '.$s['segundos']);
check(abs($s['metros']-89)<=1,'ni distancia: '.$s['metros']);

// 3. Saltos y ruido del GPS: un salto de 500 m en 30 s (16 m/s) y un temblor de 2 m no suman.
$rows=$walk($now-600,3);
$rows[]=['t'=>$now-600+90,'latitud'=>$lat+0.0045,'longitud'=>$lon,'precision_m'=>5,'dispositivo_id'=>1,'asignacion_id'=>1];
$rows[]=['t'=>$now-600+120,'latitud'=>$lat+0.0045+0.00002,'longitud'=>$lon,'precision_m'=>5,'dispositivo_id'=>1,'asignacion_id'=>1];
$s=aeriq_activity_summary($rows,$now)['total'];
check(abs($s['metros']-22)<=1,'descarta saltos y temblores: '.$s['metros']);
check($s['segundos']===120,'el tiempo sí cuenta aunque la posición salte');

// 4. Posiciones poco precisas (> 30 m) o sin GPS no suman km, pero sí tiempo y mediciones.
$rows=$walk($now-600,4);foreach ($rows as &$r) $r['precision_m']=45;unset($r);
$rows[]=['t'=>$now-600+120,'latitud'=>null,'longitud'=>null,'precision_m'=>null,'dispositivo_id'=>1,'asignacion_id'=>1];
$s=aeriq_activity_summary($rows,$now)['total'];
check($s['metros']===0 && $s['segundos']===120 && $s['mediciones']===5,'sin buena posición no hay km');

// 5. Cambio de sensor: no une el tiempo ni la distancia de dos sensores distintos.
$rows=array_merge($walk($now-600,3,1,1),$walk($now-600+90,3,2,2));
$s=aeriq_activity_summary($rows,$now)['total'];
check($s['segundos']===120,'cada sensor suma lo suyo: '.$s['segundos']);
check(abs($s['metros']-44)<=1,'sin tramo entre sensores: '.$s['metros']);

// 6. Periodos: hace 3 días (semana, mes, total), hace 20 días (mes, total) y hace 60 días (solo total).
$rows=array_merge($walk($now-60*86400,3),$walk($now-20*86400,3),$walk($now-3*86400,3));
$s=aeriq_activity_summary($rows,$now);
check($s['semana']['mediciones']===3 && $s['mes']['mediciones']===6 && $s['total']['mediciones']===9,'periodos de 7, 30 días y total');
check($s['semana']['segundos']===60 && $s['total']['segundos']===180,'el tiempo también por periodo');

// 7. Sin lecturas: todo a cero (la interfaz lo muestra como «Sin actividad todavía»).
$s=aeriq_activity_summary([],$now);
check($s['total']===['segundos'=>0,'metros'=>0,'mediciones'=>0],'vacío');

echo "AERIQ actividad OK: horas con huecos, km sin saltos de GPS, cambio de sensor y periodos.\n";
