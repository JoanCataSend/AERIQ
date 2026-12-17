<?php
/*
 * Fichero: Estaciones.php
 * Autor: Codigo Norte
 * Descripción: T75/HU45. Estaciones oficiales de calidad del aire cerca del mapa, a través de OpenAQ (API v3).
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
// Lo incluye public.php después de AeriqHttp.php (AeriqError).

/*
 * - Origen: OpenAQ v3, solo estaciones de referencia (monitor=true), que en España son las redes oficiales
 *   (en la Comunitat Valenciana, la Red Valenciana de Vigilancia y Control de la Contaminación Atmosférica).
 * - La clave de OpenAQ vive en server/EstacionesConfig.php (fuera de Git y del paquete de Plesk) y nunca sale
 *   al navegador ni a la app: este archivo hace de intermediario y guarda una caché en disco.
 * - No se guarda nada en la base de datos ni se mezcla con las lecturas de AERIQ: no entra en la interpolación,
 *   ni en informes, ni en el asistente. Se muestra aparte, con su propio icono y la fuente.
 * - Las unidades se muestran tal como las da la estación (el ozono oficial suele venir en µg/m³); no se convierten.
 * - Si no hay clave o OpenAQ falla, se responde 200 con la lista vacía y un motivo: el mapa sigue funcionando.
 */
const AERIQ_ESTACIONES_RADIO_M=25000;          // máximo de OpenAQ
const AERIQ_ESTACIONES_MAX=15;                 // estaciones por consulta (cada una es una petición a /latest)
const AERIQ_ESTACIONES_LISTA_S=86400;          // la lista de estaciones cambia poco: un día
const AERIQ_ESTACIONES_LECTURAS_S=1800;        // las lecturas oficiales son horarias: media hora
const AERIQ_ESTACIONES_ANTIGUEDAD_S=172800;    // estaciones sin datos en 48 h no se muestran
const AERIQ_ESTACIONES_GASES=['o3'=>'O₃','no2'=>'NO₂','pm25'=>'PM2,5','pm10'=>'PM10','so2'=>'SO₂','co'=>'CO'];

// ----------------------------------------------------------------
//
// --> aeriq_stations_config() --> Datos
//
// ----------------------------------------------------------------
function aeriq_stations_config(): array {
    $file=__DIR__.'/EstacionesConfig.php';
    $config=is_file($file)?require $file:[];
    return is_array($config)?$config:[];
}

// ----------------------------------------------------------------
//
// # effects: accede a la red
// url: Text, key: Text --> aeriq_stations_get() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_stations_get(string $url,string $key): array {
    $headers=['Accept: application/json','User-Agent: AERIQ/1.0','X-API-Key: '.$key];
    $body=null;$code=0;
    if (function_exists('curl_init')) {
        $ch=curl_init($url);
        curl_setopt_array($ch,[CURLOPT_RETURNTRANSFER=>true,CURLOPT_FOLLOWLOCATION=>false,CURLOPT_CONNECTTIMEOUT=>5,CURLOPT_TIMEOUT=>8,
            CURLOPT_SSL_VERIFYPEER=>true,CURLOPT_SSL_VERIFYHOST=>2,CURLOPT_HTTPHEADER=>$headers]);
        $body=curl_exec($ch);$code=(int)curl_getinfo($ch,CURLINFO_RESPONSE_CODE);curl_close($ch);
    } else {
        $context=stream_context_create(['http'=>['timeout'=>8,'ignore_errors'=>true,'header'=>implode("\r\n",$headers)."\r\n"],'ssl'=>['verify_peer'=>true,'verify_peer_name'=>true]]);
        $body=@file_get_contents($url,false,$context);
        if (isset($http_response_header[0]) && preg_match('/\s(\d{3})\s/',$http_response_header[0],$m)) $code=(int)$m[1];
    }
    if ($code===401||$code===403) throw new AeriqError('La clave de OpenAQ no es válida.','unavailable');
    if ($code===429) throw new AeriqError('OpenAQ ha limitado las consultas; vuelve a intentarlo en unos minutos.','unavailable');
    $data=is_string($body)?json_decode($body,true):null;
    if ($code!==200||!is_array($data)) throw new AeriqError('OpenAQ no responde ahora mismo.','unavailable');
    return $data;
}

// ----------------------------------------------------------------
//
// # effects: lee y escribe archivos
// name: Text, seconds: Z, load: Función --> aeriq_stations_cached() --> Datos
//
// Caché en disco junto a este archivo (.estaciones-cache/, fuera de Git). Si la consulta falla y hay una copia
// caducada, se usa esa copia antes que no mostrar nada.
//
// ----------------------------------------------------------------
function aeriq_stations_cached(string $name,int $seconds,callable $load): array {
    $dir=__DIR__.'/.estaciones-cache';
    $file=$dir.'/'.preg_replace('/[^a-z0-9_.-]/i','_',$name).'.json';
    $old=is_file($file)?json_decode((string)@file_get_contents($file),true):null;
    if (is_array($old) && time()-(int)($old['at']??0)<$seconds) return $old['data'];
    try {
        $data=$load();
    } catch (AeriqError $e) {
        if (is_array($old)) return $old['data'];
        throw $e;
    }
    if (!is_dir($dir)) @mkdir($dir,0700,true);
    @file_put_contents($file,json_encode(['at'=>time(),'data'=>$data],JSON_UNESCAPED_UNICODE));
    return $data;
}

// ----------------------------------------------------------------
//
// location: Datos, latest: [ Datos ], now: Z --> aeriq_station_build() --> None | Estacion
//
// Une una estación de /v3/locations con sus últimas lecturas (/latest, que solo trae sensorsId).
// Sin base de datos ni red: lo prueba scripts/tests/estaciones-unit.php.
//
// ----------------------------------------------------------------
function aeriq_station_build(array $location,array $latest,int $now): ?array {
    $sensors=[];
    foreach ($location['sensors']??[] as $s) $sensors[(int)($s['id']??0)]=$s['parameter']??[];
    $readings=[];
    foreach ($latest as $r) {
        $p=$sensors[(int)($r['sensorsId']??0)]??null;$name=strtolower((string)($p['name']??''));
        if (!$p||!isset(AERIQ_ESTACIONES_GASES[$name])||!is_numeric($r['value']??null)||(float)$r['value']<0) continue;
        $at=strtotime((string)($r['datetime']['utc']??''))?:0;
        if ($now-$at>AERIQ_ESTACIONES_ANTIGUEDAD_S||$at>$now+3600) continue;
        // Si una estación tiene dos sensores del mismo gas, se queda la lectura más reciente.
        if (isset($readings[$name]) && $readings[$name]['at']>=gmdate('Y-m-d H:i:s',$at)) continue;
        $readings[$name]=['gas'=>$name,'label'=>AERIQ_ESTACIONES_GASES[$name],'value'=>round((float)$r['value'],1),
            'units'=>(string)($p['units']??''),'at'=>gmdate('Y-m-d H:i:s',$at)];
    }
    $lat=$location['coordinates']['latitude']??null;$lon=$location['coordinates']['longitude']??null;
    if (!$readings||!is_numeric($lat)||!is_numeric($lon)) return null;
    uksort($readings,fn($a,$b)=>array_search($a,array_keys(AERIQ_ESTACIONES_GASES))<=>array_search($b,array_keys(AERIQ_ESTACIONES_GASES)));
    $attribution=[];
    foreach ($location['licenses']??[] as $l) {
        $n=trim((string)($l['attribution']['name']??''));if ($n!=='') $attribution[]=['name'=>$n,'url'=>(string)($l['attribution']['url']??'')];
    }
    return ['id'=>(int)$location['id'],'name'=>trim((string)($location['name']??''))?:'Estación '.(int)$location['id'],
        'locality'=>$location['locality']??null,'latitude'=>(float)$lat,'longitude'=>(float)$lon,
        'owner'=>$location['owner']['name']??null,'provider'=>$location['provider']['name']??null,
        'attribution'=>$attribution,'readings'=>array_values($readings),'updatedAt'=>max(array_column($readings,'at'))];
}

// ----------------------------------------------------------------
//
// # effects: accede a la red, lee y escribe archivos
// query: Datos --> aeriq_stations() --> Datos | Error{ msg: Text }
//
// query: lat, lon (centro del mapa). El centro se redondea a 0,1° (~10 km) para compartir caché.
//
// ----------------------------------------------------------------
function aeriq_stations(array $query): array {
    $lat=filter_var($query['lat']??null,FILTER_VALIDATE_FLOAT);$lon=filter_var($query['lon']??null,FILTER_VALIDATE_FLOAT);
    if ($lat===false||$lon===false||$lat<-90||$lat>90||$lon<-180||$lon>180) throw new AeriqError('Indica el centro del mapa (lat y lon).','invalid_input','lat');
    $base=['source'=>'OpenAQ','sourceUrl'=>'https://openaq.org','radius'=>AERIQ_ESTACIONES_RADIO_M,'stations'=>[]];
    $key=trim((string)(aeriq_stations_config()['openaq_key']??''));
    if ($key==='') return $base+['available'=>false,'reason'=>'Las estaciones oficiales no están configuradas en este servidor.'];
    $lat=round($lat,1);$lon=round($lon,1);$now=time();
    try {
        $locations=aeriq_stations_cached("lista-$lat-$lon",AERIQ_ESTACIONES_LISTA_S,fn()=>aeriq_stations_get(
            'https://api.openaq.org/v3/locations?'.http_build_query(['coordinates'=>"$lat,$lon",'radius'=>AERIQ_ESTACIONES_RADIO_M,'monitor'=>'true','limit'=>100]),$key)['results']??[]);
        // Las que han enviado datos hace poco, las más cercanas primero.
        $recent=array_filter($locations,fn($l)=>$now-(strtotime((string)($l['datetimeLast']['utc']??''))?:0)<=AERIQ_ESTACIONES_ANTIGUEDAD_S);
        usort($recent,fn($a,$b)=>($a['distance']??INF)<=>($b['distance']??INF));
        $stations=[];
        foreach (array_slice($recent,0,AERIQ_ESTACIONES_MAX) as $l) {
            $id=(int)($l['id']??0);if (!$id) continue;
            $latest=aeriq_stations_cached("ultimas-$id",AERIQ_ESTACIONES_LECTURAS_S,fn()=>aeriq_stations_get("https://api.openaq.org/v3/locations/$id/latest?limit=100",$key)['results']??[]);
            $station=aeriq_station_build($l,$latest,$now);if ($station) $stations[]=$station;
        }
        return ['available'=>true]+['stations'=>$stations]+$base;
    } catch (AeriqError $e) {
        return $base+['available'=>false,'reason'=>$e->getMessage()];
    }
}
