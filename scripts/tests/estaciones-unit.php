<?php
/*
 * Fichero: estaciones-unit.php
 * Autor: Codigo Norte
 * Descripción: Pruebas de las estaciones oficiales (T75/HU45) sin red: montaje de OpenAQ y respuesta sin clave.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

/**
 * Uso:
 *   php scripts/tests/estaciones-unit.php
 *
 * Comprueba aeriq_station_build() con respuestas como las de OpenAQ v3 (/v3/locations y /latest) y que, sin
 * server/EstacionesConfig.php, public.php?action=stations responde con la lista vacía y un motivo.
 * La consulta real a OpenAQ necesita una clave: se prueba a mano (doc/api.md).
 */
final class AeriqError extends RuntimeException { public function __construct(string $m,string $code='',?string $field=null) {parent::__construct($m);} }
require __DIR__.'/../../src/web/server/Estaciones.php';

function check(bool $ok,string $message): void { if (!$ok) {fwrite(STDERR,"FALLO: $message\n");exit(1);} }

$now=strtotime('2026-12-15T12:00:00Z');
$location=['id'=>4321,'name'=>'Gandia','locality'=>'Gandia','coordinates'=>['latitude'=>38.968,'longitude'=>-0.190],
    'owner'=>['name'=>'Generalitat Valenciana'],'provider'=>['name'=>'EEA'],
    'licenses'=>[['attribution'=>['name'=>'European Environment Agency','url'=>'https://www.eea.europa.eu']]],
    'sensors'=>[
        ['id'=>1,'parameter'=>['name'=>'o3','units'=>'µg/m³']],['id'=>2,'parameter'=>['name'=>'no2','units'=>'µg/m³']],
        ['id'=>3,'parameter'=>['name'=>'pm10','units'=>'µg/m³']],['id'=>4,'parameter'=>['name'=>'temperature','units'=>'c']],
        ['id'=>5,'parameter'=>['name'=>'o3','units'=>'µg/m³']]]];
$latest=[
    ['sensorsId'=>3,'value'=>18.04,'datetime'=>['utc'=>'2026-12-15T11:00:00Z']],
    ['sensorsId'=>1,'value'=>62.37,'datetime'=>['utc'=>'2026-12-15T11:00:00Z']],
    ['sensorsId'=>5,'value'=>10,'datetime'=>['utc'=>'2026-12-15T08:00:00Z']],   // mismo gas, más antiguo: se ignora
    ['sensorsId'=>2,'value'=>-1,'datetime'=>['utc'=>'2026-12-15T11:00:00Z']],   // valor negativo (sin dato): fuera
    ['sensorsId'=>4,'value'=>14,'datetime'=>['utc'=>'2026-12-15T11:00:00Z']],   // no es un gas
];
$s=aeriq_station_build($location,$latest,$now);
check($s!==null && $s['name']==='Gandia' && $s['latitude']===38.968,'monta la estación');
check(array_column($s['readings'],'gas')===['o3','pm10'],'solo gases con dato, en orden fijo: '.json_encode(array_column($s['readings'],'gas')));
check($s['readings'][0]===['gas'=>'o3','label'=>'O₃','value'=>62.4,'units'=>'µg/m³','at'=>'2026-12-15 11:00:00'],'unidades tal cual, sin convertir');
check($s['attribution']===[['name'=>'European Environment Agency','url'=>'https://www.eea.europa.eu']],'atribución de la fuente');
check($s['updatedAt']==='2026-12-15 11:00:00' && $s['owner']==='Generalitat Valenciana','fecha y responsable');

$old=[['sensorsId'=>1,'value'=>50,'datetime'=>['utc'=>'2026-12-10T11:00:00Z']]];
check(aeriq_station_build($location,$old,$now)===null,'una estación sin datos en 48 h no se muestra');
check(aeriq_station_build(['id'=>1,'sensors'=>$location['sensors']]+['coordinates'=>[]],$latest,$now)===null,'sin coordenadas no se muestra');

// Sin clave: lista vacía, el mapa sigue.
$r=aeriq_stations(['lat'=>'38.97','lon'=>'-0.18']);
if (!is_file(__DIR__.'/../../src/web/server/EstacionesConfig.php')) {
    check($r['available']===false && $r['stations']===[] && str_contains($r['reason'],'no están configuradas'),'sin configuración: vacío y motivo');
}
check($r['source']==='OpenAQ','indica la fuente');
try {aeriq_stations(['lat'=>'abc','lon'=>'0']);check(false,'centro no válido admitido');} catch (AeriqError $e) {}
echo "AERIQ estaciones OK: montaje de OpenAQ, gases y unidades, atribución, antigüedad y sin clave.\n";
