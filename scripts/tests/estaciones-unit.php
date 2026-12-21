<?php
/*
 * Fichero: estaciones-unit.php
 * Autor: Codigo Norte
 * Descripción: Pruebas de las estaciones oficiales (T75/HU45) sin red: lista y medias horarias de la RVVCCA (GVA).
 * Fecha: 2026-12-15 (RVVCCA desde 2026-12-21)
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

/**
 * Uso:
 *   php scripts/tests/estaciones-unit.php
 *
 * Usa extractos reales de la web de la RVVCCA (estaciones-rvvcca.html y estaciones-rvvcca.json, 2026-12-21):
 * lectura de la lista de estaciones, última media de cada gas, unidades, antigüedad y la respuesta completa de
 * public.php?action=stations con la caché ya rellena (sin red). La consulta real se prueba a mano (doc/api.md).
 */
final class AeriqError extends RuntimeException { public function __construct(string $m,string $code='',?string $field=null) {parent::__construct($m);} }
require __DIR__.'/../../src/web/server/Estaciones.php';

function check(bool $ok,string $message): void { if (!$ok) {fwrite(STDERR,"FALLO: $message\n");exit(1);} }

// Lista: activas, sin repetidas, con municipio y enlace a su ficha.
$list=aeriq_stations_parse_list((string)file_get_contents(__DIR__.'/estaciones-rvvcca.html'));
check(array_column($list,'code')===['46131002','46017002','03063001'],'estaciones activas y sin repetir: '.json_encode(array_column($list,'code')));
check($list[0]===['code'=>'46131002','name'=>'Gandia','locality'=>'Gandia','latitude'=>38.96797739,'longitude'=>-0.19109882,
    'url'=>'https://rvvcca.pica.gva.es/es/estacion/46131002-gandia'],'datos de Gandia: '.json_encode($list[0],JSON_UNESCAPED_UNICODE));
check($list[2]['locality']==='Dénia','municipio con tilde');

// Medias horarias: la más reciente de cada gas, solo gases, unidades unificadas, sin datos viejos.
$now=strtotime('2026-12-21 18:20:00 UTC');
$latest=aeriq_stations_latest(json_decode((string)file_get_contents(__DIR__.'/estaciones-rvvcca.json'),true),$now);
check(array_map('strval',array_keys($latest))===['46131002','46017002'],'Dénia, con datos de hace dos días, no aparece');
check(count($latest['46131002'])===4 && !array_diff(array_keys($latest['46131002']),['co','no2','o3','so2']),'solo gases (sin NO, NOx ni meteorología)');
check($latest['46131002']['o3']===['gas'=>'o3','label'=>'O₃','value'=>62.0,'units'=>'µg/m³','at'=>'2026-12-21 18:00:00'],'última hora del ozono, en UTC');
check($latest['46131002']['co']['units']==='mg/m³' && $latest['46017002']['o3']['units']==='µg/m³','unidades escritas igual, sin convertir');
check(!isset($latest['46017002']['temp']) && count($latest['46017002'])===4,'Alzira: O₃, NO₂, CO y SO₂');

$s=aeriq_station_build($list[0],$latest['46131002']);
check(array_column($s['readings'],'gas')===['o3','no2','so2','co'],'gases en orden fijo, el ozono primero');
check($s['updatedAt']==='2026-12-21 18:00:00' && $s['owner']==='Generalitat Valenciana' && $s['id']===46131002,'fecha, responsable e id');
check($s['attribution'][0]['url']==='https://rvvcca.pica.gva.es/es/estacion/46131002-gandia','enlace a la ficha de la estación');
check(aeriq_station_build($list[2],[])===null,'sin lecturas no se muestra');

// URL de descarga: todas las estaciones, últimas 6 h, & sin codificar como en la web de la RVVCCA.
$url=aeriq_stations_readings_url($now);
check(str_contains($url,'&paramstart=2026-12-21%2012%3A00%3A00&paramfinish=2026-12-21%2018%3A59%3A59&paramidStation=') && str_ends_with($url,'paramidStation='),'ventana de la consulta: '.$url);

// Respuesta completa sin red: se rellena la caché como si ya se hubiera descargado (y se deja como estaba).
$dir=__DIR__.'/../../src/web/server/.estaciones-cache';$files=["$dir/rvvcca-lista.json","$dir/rvvcca-lecturas.json"];
$backup=array_map(fn($f)=>is_file($f)?file_get_contents($f):null,$files);
@mkdir($dir,0700,true);
file_put_contents($files[0],json_encode(['at'=>time(),'data'=>$list],JSON_UNESCAPED_UNICODE));
file_put_contents($files[1],json_encode(['at'=>time(),'data'=>aeriq_stations_latest(json_decode((string)file_get_contents(__DIR__.'/estaciones-rvvcca.json'),true),$now)],JSON_UNESCAPED_UNICODE));
try {
    $r=aeriq_stations(['lat'=>'38.997','lon'=>'-0.166']);       // campus de Gandia: Gandia a ~4 km, Alzira a ~35 km
    check($r['available']===true && array_column($r['stations'],'name')===['Gandia'],'campus de Gandia: solo la de Gandia: '.json_encode(array_column($r['stations'],'name')));
    check(str_contains($r['source'],'Red Valenciana') && $r['sourceShort']==='RVVCCA · GVA','indica la fuente');
    $far=aeriq_stations(['lat'=>'40.42','lon'=>'-3.70']);          // Madrid: fuera de la Comunitat
    check($far['available']===true && $far['stations']===[],'fuera de la Comunitat Valenciana no hay estaciones');
} finally {
    foreach ($files as $i=>$f) { if ($backup[$i]===null) @unlink($f); else file_put_contents($f,$backup[$i]); }
    @rmdir($dir);
}
try {aeriq_stations(['lat'=>'abc','lon'=>'0']);check(false,'centro no válido admitido');} catch (AeriqError $e) {}
echo "AERIQ estaciones OK: lista de la RVVCCA, últimas medias por gas, unidades, antigüedad, radio y fuente.\n";
