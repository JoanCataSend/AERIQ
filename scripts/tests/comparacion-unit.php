<?php
/*
 * Fichero: comparacion-unit.php
 * Autor: Codigo Norte
 * Descripción: Pruebas de la comparación de zonas (T73/H44), sin red ni base de datos.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

/**
 * Uso:
 *   php scripts/tests/comparacion-unit.php
 *
 * Comprueba aeriq_compare_build() y aeriq_compare_period(): media, mínimo y máximo de cada zona, serie por tramos,
 * datos suficientes, real y simulado separados y orden. Las consultas y los permisos (solo la campaña propia) los
 * cubre scripts/tests/integration-aeriq.py.
 */
final class AeriqError extends RuntimeException { public function __construct(string $m,string $code='',?string $field=null) {parent::__construct($m);} }
require __DIR__.'/../../src/web/server/Comparacion.php';

function check(bool $ok,string $message): void { if (!$ok) {fwrite(STDERR,"FALLO: $message\n");exit(1);} }

$stats=[
    ['campaignId'=>7,'campana'=>'Gandia costa','zona'=>'Gandia','unidad'=>'ppb','simulado'=>0,'mediciones'=>40,'puntos'=>12,'media'=>61.26,'minimo'=>38,'maximo'=>104.04],
    ['campaignId'=>7,'campana'=>'Gandia costa','zona'=>'Gandia','unidad'=>'ppb','simulado'=>1,'mediciones'=>90,'puntos'=>30,'media'=>70,'minimo'=>20,'maximo'=>130],
    ['campaignId'=>9,'campana'=>'Valencia','zona'=>'Valencia','unidad'=>'ppb','simulado'=>0,'mediciones'=>2,'puntos'=>2,'media'=>55,'minimo'=>50,'maximo'=>60],
];
$buckets=[
    ['campaignId'=>7,'simulado'=>0,'tramo'=>0,'media'=>58.04],['campaignId'=>7,'simulado'=>0,'tramo'=>6,'media'=>66],
    ['campaignId'=>7,'simulado'=>1,'tramo'=>3,'media'=>70],['campaignId'=>7,'simulado'=>0,'tramo'=>9,'media'=>1],// fuera de rango
];
$zones=aeriq_compare_build($stats,$buckets,7,false);
check(count($zones)===3,'una zona por campaña y origen');
[$real,$sim,$few]=[$zones[1],$zones[0],$zones[2]];
check($sim['simulado']===true && $real['simulado']===false && $real['key']!==$sim['key'],'real y simulado no se mezclan');
check([$real['media'],$real['minimo'],$real['maximo']]===[61.3,38.0,104.0],'media, mínimo y máximo redondeados');
check($real['serie']===[58.0,null,null,null,null,null,66.0],'serie por tramos, sin tramos fuera del periodo');
check($sim['serie']===[null,null,null,70.0,null,null,null],'cada origen con su serie');
check($real['suficiente'] && !$few['suficiente'],'menos de 3 lecturas o 3 puntos: sin datos suficientes');
check($zones[0]['mediciones']>=$zones[1]['mediciones'] && $zones[2]===$few,'primero las zonas con datos suficientes y más lecturas');
check(!isset($real['campana']),'el público no recibe el nombre de la campaña');
check(aeriq_compare_build($stats,[],7,true)[0]['campana']==='Gandia costa','la campaña sí ve su nombre');
check(aeriq_compare_build([],[],24,false)===[],'sin lecturas: sin zonas');

check(aeriq_compare_period('24')===24 && aeriq_compare_period(720)===720 && aeriq_compare_period(null)===168,'periodos admitidos');
foreach (['0','48','abc',-1] as $bad) {
    try {aeriq_compare_period($bad);check(false,"periodo $bad admitido");} catch (AeriqError $e) {}
}
echo "AERIQ comparación OK: media/mín/máx, serie, real y simulado separados, datos suficientes y periodos.\n";
