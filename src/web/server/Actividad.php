<?php
/*
 * Fichero: Actividad.php
 * Autor: Codigo Norte
 * Descripción: T72/H11. Resumen de actividad del portador: horas midiendo, km recorridos y mediciones.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
// Lo incluyen field.php y portal.php después de AeriqHttp.php (aeriq_rows, aeriq_org). El cálculo
// (aeriq_activity_summary) no usa la base de datos: scripts/tests/actividad-unit.php lo prueba solo.

/*
 * Solo cuentan las mediciones de ozono válidas y reales que han llegado al servidor (no las simuladas, ni las
 * descartadas por HU35, ni las que siguen en la cola del móvil). Sin felicitaciones ni puntos: solo los datos.
 *
 * - Horas: suma de los intervalos entre lecturas seguidas del mismo sensor separadas como mucho 10 minutos
 *   (el mismo hueco que parte la ruta del mapa). Una lectura suelta no suma tiempo.
 * - Km: mismas reglas que la distancia del día en Android (WorkScreens.distanceToday): posiciones con precisión
 *   de 30 m o mejor, del mismo sensor y asignación, con 2 minutos como mucho entre ellas, un tramo de al menos
 *   5 m (o la precisión media, si es mayor) y como mucho 8 m/s. Así se descartan el ruido y los saltos del GPS.
 * - Periodos: últimos 7 días, últimos 30 días y total, contados desde ahora (UTC).
 */
const AERIQ_ACTIVIDAD_HUECO_S=600;
const AERIQ_ACTIVIDAD_PRECISION_M=30.0;
const AERIQ_ACTIVIDAD_TRAMO_S=120;
const AERIQ_ACTIVIDAD_TRAMO_MIN_M=5.0;
const AERIQ_ACTIVIDAD_VELOCIDAD_MAX=8.0;
const AERIQ_ACTIVIDAD_PERIODOS=['semana'=>7,'mes'=>30,'total'=>0];

// ----------------------------------------------------------------
//
// lat1: R, lon1: R, lat2: R, lon2: R --> aeriq_activity_distance() --> R
//
// Distancia en metros (haversine), igual que AeriqDomain.distance.
//
// ----------------------------------------------------------------
function aeriq_activity_distance(float $lat1,float $lon1,float $lat2,float $lon2): float {
    $rad=M_PI/180;$dlat=($lat2-$lat1)*$rad;$dlon=($lon2-$lon1)*$rad;
    $h=sin($dlat/2)**2+cos($lat1*$rad)*cos($lat2*$rad)*sin($dlon/2)**2;
    return 6371000*2*asin(min(1,sqrt($h)));
}

// ----------------------------------------------------------------
//
// rows: [ Fila ], now: R --> aeriq_activity_summary() --> Datos
//
// rows: lecturas ordenadas por fecha con t (segundos UNIX), latitud, longitud, precision_m, dispositivo_id y
// asignacion_id. Devuelve, por periodo, {segundos, metros, mediciones}.
//
// ----------------------------------------------------------------
function aeriq_activity_summary(array $rows,float $now): array {
    $out=[];
    foreach (AERIQ_ACTIVIDAD_PERIODOS as $name=>$days) {
        $from=$days?$now-$days*86400:-INF;$seconds=0.0;$meters=0.0;$count=0;$prev=null;
        foreach ($rows as $r) {
            $t=(float)$r['t'];if ($t<$from||$t>$now+300) continue;
            $count++;
            if ($prev && (int)$prev['dispositivo_id']===(int)$r['dispositivo_id']) {
                $dt=$t-(float)$prev['t'];
                if ($dt>0 && $dt<=AERIQ_ACTIVIDAD_HUECO_S) $seconds+=$dt;
                $located=fn($x)=>$x['latitud']!==null&&$x['longitud']!==null&&$x['precision_m']!==null&&(float)$x['precision_m']<=AERIQ_ACTIVIDAD_PRECISION_M;
                if ($dt>0 && $dt<=AERIQ_ACTIVIDAD_TRAMO_S && (int)$prev['asignacion_id']===(int)$r['asignacion_id'] && $located($prev) && $located($r)) {
                    $d=aeriq_activity_distance((float)$prev['latitud'],(float)$prev['longitud'],(float)$r['latitud'],(float)$r['longitud']);
                    $minimum=max(AERIQ_ACTIVIDAD_TRAMO_MIN_M,((float)$prev['precision_m']+(float)$r['precision_m'])/2);
                    if ($d>=$minimum && $d/$dt<=AERIQ_ACTIVIDAD_VELOCIDAD_MAX) $meters+=$d;
                }
            }
            $prev=$r;
        }
        $out[$name]=['segundos'=>(int)round($seconds),'metros'=>(int)round($meters),'mediciones'=>$count];
    }
    return $out;
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso --> aeriq_activity() --> Datos
//
// Resumen del portador que ha iniciado sesión (web «Mi campaña» y Android).
//
// ----------------------------------------------------------------
function aeriq_activity(array $a): array {
    $rows=aeriq_rows('SELECT UNIX_TIMESTAMP(m.capturada_en) AS t,m.latitud,m.longitud,m.precision_m,a.dispositivo_id,m.asignacion_id'
        .' FROM mediciones m JOIN asignaciones a ON a.id=m.asignacion_id'
        .' WHERE a.organizacion_id=? AND a.trabajador_id=? AND m.magnitud_id=14 AND m.valida=1 AND m.simulado=0'
        .' ORDER BY m.capturada_en,m.id',[aeriq_org($a),(int)$a['usuario_id']]);
    return ['summary'=>aeriq_activity_summary($rows,microtime(true)),'periods'=>['semana'=>'Últimos 7 días','mes'=>'Últimos 30 días','total'=>'Total']];
}
