<?php
/*
 * Fichero: Comparacion.php
 * Autor: Codigo Norte
 * Descripción: T73/H44. Comparación de zonas: media, mínimo, máximo y evolución del ozono de cada zona.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
// Lo incluyen public.php, portal.php y mobile-team.php después de AeriqHttp.php (aeriq_rows, aeriq_org).

/*
 * Una «zona» es la zona de una campaña (cada campaña mide en una zona). Se calcula con todas las lecturas de
 * ozono válidas del periodo, no con la última de cada punto que dibuja el mapa.
 *
 * - Público: solo campañas marcadas «publicar» (como el mapa público). Sin cuenta.
 * - Campaña: el admin de campaña (permiso informes.ver) compara los datos de su campaña, publicados o no, y
 *   nada de otras campañas ni organizaciones. Rol y campaña se leen en el servidor, nunca del cliente.
 * - Real y simulado nunca se mezclan: cada zona se agrupa también por el origen y lo lleva en la respuesta.
 * - Una zona tiene datos suficientes con al menos 3 lecturas en 3 puntos distintos (celdas de ~2,8 m, las
 *   del mapa); si no, se devuelve igualmente para que la interfaz avise.
 */
const AERIQ_COMPARAR_PERIODOS=[24=>[24,3600],168=>[7,86400],720=>[30,86400]];// horas => [tramos, segundos por tramo]
const AERIQ_COMPARAR_MINIMO=3;

// ----------------------------------------------------------------
//
// value: Datos --> aeriq_compare_period() --> Z | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_compare_period($value): int {
    $hours=(int)($value??168);
    if (!isset(AERIQ_COMPARAR_PERIODOS[$hours])) throw new AeriqError('Periodo no válido: usa 24 h, 7 días o 30 días.','invalid_input','period');
    return $hours;
}

// ----------------------------------------------------------------
//
// stats: [ Fila ], buckets: [ Fila ], count: Z, private: B --> aeriq_compare_build() --> [ Zona ]
//
// Une las estadísticas y la serie de cada zona. Sin base de datos: lo prueba scripts/tests/comparacion-unit.php.
//
// ----------------------------------------------------------------
function aeriq_compare_build(array $stats,array $buckets,int $count,bool $private): array {
    $series=[];
    foreach ($buckets as $b) {
        $i=(int)$b['tramo'];if ($i<0||$i>=$count) continue;
        $key=$b['campaignId'].'-'.(int)$b['simulado'];
        $series[$key]??=array_fill(0,$count,null);$series[$key][$i]=round((float)$b['media'],1);
    }
    $zones=[];
    foreach ($stats as $s) {
        $key=$s['campaignId'].'-'.(int)$s['simulado'];$n=(int)$s['mediciones'];$points=(int)$s['puntos'];
        $zone=['key'=>$key,'zona'=>$s['zona'],'campaignId'=>(string)$s['campaignId'],'simulado'=>(bool)(int)$s['simulado'],
            'unidad'=>$s['unidad'],'mediciones'=>$n,'puntos'=>$points,
            'media'=>round((float)$s['media'],1),'minimo'=>round((float)$s['minimo'],1),'maximo'=>round((float)$s['maximo'],1),
            'suficiente'=>$n>=AERIQ_COMPARAR_MINIMO&&$points>=AERIQ_COMPARAR_MINIMO,
            'serie'=>$series[$key]??array_fill(0,$count,null)];
        if ($private) $zone['campana']=$s['campana'];
        $zones[]=$zone;
    }
    usort($zones,fn($a,$b)=>[$b['suficiente'],$b['mediciones']]<=>[$a['suficiente'],$a['mediciones']]);
    return $zones;
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// access: None | Acceso, query: Datos --> aeriq_compare() --> Datos | Error{ msg: Text }
//
// access null = datos públicos. Con acceso exige informes.ver y limita a la organización y campaña de la cuenta.
//
// ----------------------------------------------------------------
function aeriq_compare(?array $access,array $query): array {
    $hours=aeriq_compare_period($query['period']??168);[$count,$size]=AERIQ_COMPARAR_PERIODOS[$hours];
    $now=time();$start=$now-$hours*3600;
    $where='l.valida=1 AND l.magnitud_id=14 AND l.latitud IS NOT NULL AND l.longitud IS NOT NULL AND l.capturada_en>=FROM_UNIXTIME(?) AND l.capturada_en<=FROM_UNIXTIME(?)';
    $params=[$start,$now+300];
    if ($access) {
        if (!aeriq_can($access,'informes.ver')) throw new AeriqError('Tu función no permite comparar los datos de la campaña.','forbidden');
        $campaign=aeriq_campaign($access);
        if (!$campaign) throw new AeriqError('Tu cuenta no tiene campaña asignada.','forbidden');
        $where.=' AND a.organizacion_id=? AND a.campana_id=?';$params[]=aeriq_org($access);$params[]=$campaign;
    } else $where.=' AND c.publicar=1';
    $from=' FROM mediciones l JOIN asignaciones a ON a.id=l.asignacion_id JOIN magnitudes t ON t.id=l.magnitud_id'
        .' JOIN campanas c ON c.id=a.campana_id JOIN zonas z ON z.id=c.zona_id WHERE '.$where;
    $stats=aeriq_rows('SELECT c.id AS campaignId,c.nombre AS campana,z.nombre AS zona,t.unidad,l.simulado,COUNT(*) AS mediciones,'
        .'COUNT(DISTINCT FLOOR(l.latitud*40000),FLOOR(l.longitud*40000)) AS puntos,AVG(l.valor) AS media,MIN(l.valor) AS minimo,MAX(l.valor) AS maximo'
        .$from.' GROUP BY c.id,c.nombre,z.nombre,t.unidad,l.simulado',$params);
    $buckets=aeriq_rows('SELECT c.id AS campaignId,l.simulado,FLOOR((UNIX_TIMESTAMP(l.capturada_en)-?)/?) AS tramo,AVG(l.valor) AS media'
        .$from.' GROUP BY c.id,l.simulado,tramo',array_merge([$start,$size],$params));
    return ['period'=>$hours,'source'=>$access?'campana':'publico','buckets'=>$count,'bucketSeconds'=>$size,
        'start'=>gmdate('Y-m-d H:i:s',$start),'minimum'=>AERIQ_COMPARAR_MINIMO,'zones'=>aeriq_compare_build($stats,$buckets,$count,(bool)$access)];
}
