<?php
/*
 * Fichero: Estaciones.php
 * Autor: Codigo Norte
 * Descripción: T75/HU45. Estaciones oficiales de calidad del aire cerca del mapa, con sus mediciones horarias en vivo,
 *              leídas de la Red Valenciana de Vigilancia y Control de la Contaminación Atmosférica (RVVCCA, GVA).
 * Fecha: 2026-12-15 (fuente RVVCCA desde 2026-12-21; antes OpenAQ, que dejó de traer datos recientes de España)
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
// Lo incluye public.php después de AeriqHttp.php (AeriqError).

/*
 * - Origen: datos abiertos de la RVVCCA (Generalitat Valenciana), sin clave:
 *     · lista de estaciones activas con coordenadas: página «Últimos datos» de rvvcca.pica.gva.es;
 *     · medias horarias de todas las estaciones: la misma descarga JSON que ofrece la web de la RVVCCA
 *       («Valores de contaminación atmosférica horaria del día actual»). Las horas vienen en UTC.
 * - Solo cubre la Comunitat Valenciana: fuera de ella no hay estaciones a menos de 25 km.
 * - No se guarda nada en la base de datos ni se mezcla con las lecturas de AERIQ: no entra en la interpolación,
 *   ni en informes, ni en el asistente. Se muestra aparte, con su propio icono y la fuente. El servidor hace de
 *   intermediario (el navegador no llama a la GVA) y guarda una caché en disco para no repetir descargas.
 * - Las unidades se muestran tal como las da la estación (µg/m³; el CO en mg/m³); no se convierten.
 * - Si la GVA no responde, se responde 200 con la lista vacía y un motivo: el mapa sigue funcionando.
 */
const AERIQ_ESTACIONES_RADIO_M=25000;          // radio alrededor del centro del mapa
const AERIQ_ESTACIONES_MAX=15;                 // estaciones como máximo por consulta, las más cercanas
const AERIQ_ESTACIONES_LISTA_S=86400;          // la lista de estaciones cambia poco: un día
const AERIQ_ESTACIONES_LECTURAS_S=900;         // las medias horarias se publican hacia el minuto 15: un cuarto de hora
const AERIQ_ESTACIONES_VENTANA_S=21600;        // se piden las últimas 6 h; estaciones sin datos en ese tiempo no se muestran
const AERIQ_ESTACIONES_GASES=['o3'=>'O₃','no2'=>'NO₂','pm25'=>'PM2,5','pm10'=>'PM10','so2'=>'SO₂','co'=>'CO'];
// Abreviatura de la RVVCCA (campo mgabb) --> gas de AERIQ_ESTACIONES_GASES. El resto (NO, NOx, meteorología…) se ignora.
const AERIQ_ESTACIONES_RVVCCA=['O3'=>'o3','NO2'=>'no2','PM2.5'=>'pm25','PM10'=>'pm10','SO2'=>'so2','CO'=>'co'];
const AERIQ_ESTACIONES_WEB='https://rvvcca.pica.gva.es';

// ----------------------------------------------------------------
//
// # effects: accede a la red
// url: Text --> aeriq_stations_get() --> Text | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_stations_get(string $url): string {
    $headers=['Accept: application/json, text/html','User-Agent: AERIQ/1.0'];
    $body=null;$code=0;
    if (function_exists('curl_init')) {
        $ch=curl_init($url);
        curl_setopt_array($ch,[CURLOPT_RETURNTRANSFER=>true,CURLOPT_FOLLOWLOCATION=>false,CURLOPT_CONNECTTIMEOUT=>5,CURLOPT_TIMEOUT=>15,
            CURLOPT_SSL_VERIFYPEER=>true,CURLOPT_SSL_VERIFYHOST=>2,CURLOPT_HTTPHEADER=>$headers,CURLOPT_ENCODING=>'']);
        $body=curl_exec($ch);$code=(int)curl_getinfo($ch,CURLINFO_RESPONSE_CODE);curl_close($ch);
    } else {
        $context=stream_context_create(['http'=>['timeout'=>15,'ignore_errors'=>true,'header'=>implode("\r\n",$headers)."\r\n"],'ssl'=>['verify_peer'=>true,'verify_peer_name'=>true]]);
        $body=@file_get_contents($url,false,$context);
        if (isset($http_response_header[0]) && preg_match('/\s(\d{3})\s/',$http_response_header[0],$m)) $code=(int)$m[1];
    }
    if ($code!==200||!is_string($body)||$body==='') throw new AeriqError('La Red Valenciana de Vigilancia no responde ahora mismo.','unavailable');
    return $body;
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
// html: Text --> aeriq_stations_parse_list() --> [ Datos ]
//
// Lee las estaciones activas de la página «Últimos datos» de la RVVCCA: cada una es un
// <div class="geolocation-location" data-lat data-lng> con el título «código - nombre» y el municipio.
// Sin red: lo prueba scripts/tests/estaciones-unit.php.
//
// ----------------------------------------------------------------
function aeriq_stations_parse_list(string $html): array {
    $doc=new DOMDocument();
    $previous=libxml_use_internal_errors(true);
    $doc->loadHTML('<?xml encoding="UTF-8">'.$html,LIBXML_NONET);
    libxml_clear_errors();libxml_use_internal_errors($previous);
    $xpath=new DOMXPath($doc);
    $stations=[];
    foreach ($xpath->query("//div[contains(concat(' ',normalize-space(@class),' '),' geolocation-location ')]") as $node) {
        /** @var DOMElement $node */
        $lat=filter_var($node->getAttribute('data-lat'),FILTER_VALIDATE_FLOAT);$lon=filter_var($node->getAttribute('data-lng'),FILTER_VALIDATE_FLOAT);
        $title=trim((string)$xpath->evaluate("string(.//*[contains(@class,'location-title')])",$node));
        if ($lat===false||$lon===false||!preg_match('/^(\d{8})\s*-\s*(.+)$/u',$title,$m)) continue;
        // Cada dato va en un <strong>Etiqueta: </strong><span>valor</span>.
        $field=fn(string $label)=>trim((string)$xpath->evaluate("string(.//strong[starts-with(normalize-space(.),'$label')]/following-sibling::span[1])",$node));
        $state=$field('Estado');
        if (isset($stations[$m[1]]) || ($state!=='' && mb_strtolower($state)!=='activa')) continue;
        $locality=$field('Municipio')?:null;
        $href=(string)$xpath->evaluate("string(.//a[contains(@href,'/estacion/')]/@href)",$node);
        $url=preg_match('#^/[a-z]{2}/estacion/[\w-]+$#',$href)?AERIQ_ESTACIONES_WEB.$href:AERIQ_ESTACIONES_WEB.'/es/ultimos-datos';
        $stations[$m[1]]=['code'=>$m[1],'name'=>trim($m[2]),'locality'=>$locality,'latitude'=>(float)$lat,'longitude'=>(float)$lon,'url'=>$url];
    }
    return array_values($stations);
}

// ----------------------------------------------------------------
//
// unit: Text --> aeriq_stations_unit() --> Text
//
// La RVVCCA escribe la misma unidad de varias formas (ug/m3, µg/m³): se unifica la escritura, no el valor.
//
// ----------------------------------------------------------------
function aeriq_stations_unit(string $unit): string {
    return strtr(trim($unit),['ug/'=>'µg/','m3'=>'m³']);
}

// ----------------------------------------------------------------
//
// rows: [ Datos ], now: Z --> aeriq_stations_latest() --> Datos
//
// Agrupa las medias horarias de la RVVCCA por estación y gas, y se queda con la más reciente de cada gas.
// Devuelve { código: { gas: Lectura } }. Sin red: lo prueba scripts/tests/estaciones-unit.php.
//
// ----------------------------------------------------------------
function aeriq_stations_latest(array $rows,int $now): array {
    $latest=[];
    foreach ($rows as $r) {
        $gas=AERIQ_ESTACIONES_RVVCCA[(string)($r['mgabb']??'')]??null;$code=(string)($r['stid']??'');
        if (!$gas||$code===''||!is_numeric($r['value']??null)||(float)$r['value']<0) continue;
        $at=strtotime(substr((string)($r['date']??''),0,19).' UTC')?:0;
        if ($now-$at>AERIQ_ESTACIONES_VENTANA_S||$at>$now+3600) continue;
        $when=gmdate('Y-m-d H:i:s',$at);
        if (isset($latest[$code][$gas]) && $latest[$code][$gas]['at']>=$when) continue;
        $latest[$code][$gas]=['gas'=>$gas,'label'=>AERIQ_ESTACIONES_GASES[$gas],'value'=>round((float)$r['value'],1),
            'units'=>aeriq_stations_unit((string)($r['unit']??'')),'at'=>$when];
    }
    return $latest;
}

// ----------------------------------------------------------------
//
// station: Datos, readings: Datos --> aeriq_station_build() --> None | Estacion
//
// Une una estación de la lista con sus últimas lecturas, en el formato que espera public-map.js.
//
// ----------------------------------------------------------------
function aeriq_station_build(array $station,array $readings): ?array {
    if (!$readings) return null;
    $order=array_keys(AERIQ_ESTACIONES_GASES);
    uksort($readings,fn($a,$b)=>array_search($a,$order)<=>array_search($b,$order));
    return ['id'=>(int)$station['code'],'code'=>$station['code'],'name'=>$station['name'],'locality'=>$station['locality'],
        'latitude'=>$station['latitude'],'longitude'=>$station['longitude'],
        'owner'=>'Generalitat Valenciana','provider'=>'RVVCCA',
        'attribution'=>[['name'=>'Red Valenciana de Vigilancia y Control de la Contaminación Atmosférica','url'=>$station['url']??AERIQ_ESTACIONES_WEB.'/es/ultimos-datos']],
        'readings'=>array_values($readings),'updatedAt'=>max(array_column($readings,'at'))];
}

// ----------------------------------------------------------------
//
// now: Z --> aeriq_stations_readings_url() --> Text
//
// Misma descarga que el enlace JSON de la web de la RVVCCA, para todas las estaciones (idStation vacío) y solo las
// últimas horas. La web reenvía la consulta a su servidor de datos: los & van sin codificar, como en sus enlaces.
//
// ----------------------------------------------------------------
function aeriq_stations_readings_url(int $now): string {
    $from=rawurlencode(gmdate('Y-m-d H:00:00',$now-AERIQ_ESTACIONES_VENTANA_S));$to=rawurlencode(gmdate('Y-m-d H:59:59',$now));
    return AERIQ_ESTACIONES_WEB.'/downloadformat/hourly/cda/json?file=https://bi.pica.gva.es/pentaho/plugin/cda/api/doQuery'
        .'?_TRUST_USER_=opendata_gva&path=/public/gva/verticals/sql/hourlyAverage.cda&dataAccessId=HourlyAverage'
        ."&paramstart=$from&paramfinish=$to&paramidStation=";
}

// ----------------------------------------------------------------
//
// # effects: accede a la red, lee y escribe archivos
// query: Datos --> aeriq_stations() --> Datos | Error{ msg: Text }
//
// query: lat, lon (centro del mapa).
//
// ----------------------------------------------------------------
function aeriq_stations(array $query): array {
    $lat=filter_var($query['lat']??null,FILTER_VALIDATE_FLOAT);$lon=filter_var($query['lon']??null,FILTER_VALIDATE_FLOAT);
    if ($lat===false||$lon===false||$lat<-90||$lat>90||$lon<-180||$lon>180) throw new AeriqError('Indica el centro del mapa (lat y lon).','invalid_input','lat');
    $base=['source'=>'Red Valenciana de Vigilancia y Control de la Contaminación Atmosférica (Generalitat Valenciana)',
        'sourceShort'=>'RVVCCA · GVA','sourceUrl'=>AERIQ_ESTACIONES_WEB.'/es/ultimos-datos','radius'=>AERIQ_ESTACIONES_RADIO_M,'stations'=>[]];
    $now=time();
    try {
        $list=aeriq_stations_cached('rvvcca-lista',AERIQ_ESTACIONES_LISTA_S,function() {
            $list=aeriq_stations_parse_list(aeriq_stations_get(AERIQ_ESTACIONES_WEB.'/es/ultimos-datos'));
            if (!$list) throw new AeriqError('La Red Valenciana de Vigilancia ha cambiado su página de estaciones.','unavailable');
            return $list;
        });
        // Las más cercanas al centro, dentro del radio.
        $near=[];
        foreach ($list as $s) {
            $d=aeriq_stations_distance($lat,$lon,$s['latitude'],$s['longitude']);
            if ($d<=AERIQ_ESTACIONES_RADIO_M) $near[]=$s+['distance'=>$d];
        }
        if (!$near) return ['available'=>true]+$base;
        usort($near,fn($a,$b)=>$a['distance']<=>$b['distance']);
        $latest=aeriq_stations_cached('rvvcca-lecturas',AERIQ_ESTACIONES_LECTURAS_S,function() use ($now) {
            $rows=json_decode(aeriq_stations_get(aeriq_stations_readings_url($now)),true);
            if (!is_array($rows)) throw new AeriqError('La Red Valenciana de Vigilancia no ha devuelto datos válidos.','unavailable');
            return aeriq_stations_latest($rows,$now);
        });
        $stations=[];
        foreach (array_slice($near,0,AERIQ_ESTACIONES_MAX) as $s) {
            $station=aeriq_station_build($s,$latest[$s['code']]??[]);if ($station) $stations[]=$station;
        }
        return ['available'=>true]+['stations'=>$stations]+$base;
    } catch (AeriqError $e) {
        return $base+['available'=>false,'reason'=>$e->getMessage()];
    }
}

// ----------------------------------------------------------------
//
// lat1: R, lon1: R, lat2: R, lon2: R --> aeriq_stations_distance() --> R
//
// Distancia en metros (haversine), como AeriqDomain.distance en la web.
//
// ----------------------------------------------------------------
function aeriq_stations_distance(float $lat1,float $lon1,float $lat2,float $lon2): float {
    $rad=M_PI/180;$h=sin(($lat2-$lat1)*$rad/2)**2+cos($lat1*$rad)*cos($lat2*$rad)*sin(($lon2-$lon1)*$rad/2)**2;
    return 6371000*2*asin(min(1,sqrt($h)));
}
