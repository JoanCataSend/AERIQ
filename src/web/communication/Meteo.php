<?php
/*
 * Fichero: Meteo.php
 * Autor: Codigo Norte
 * Descripción: Tiempo actual y previsión de un lugar con Open-Meteo (gratis, sin clave). No son datos de los sensores de AERIQ.
 * Fecha: 2026-12-10
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

// Códigos WMO que usa Open-Meteo, en palabras.
const METEO_CIELO=[0=>'despejado',1=>'casi despejado',2=>'parcialmente nublado',3=>'nublado',45=>'niebla',48=>'niebla con escarcha',
    51=>'llovizna débil',53=>'llovizna',55=>'llovizna intensa',56=>'llovizna helada',57=>'llovizna helada intensa',61=>'lluvia débil',63=>'lluvia',65=>'lluvia fuerte',
    66=>'lluvia helada',67=>'lluvia helada fuerte',71=>'nieve débil',73=>'nieve',75=>'nieve fuerte',77=>'granizo fino',80=>'chubascos débiles',81=>'chubascos',
    82=>'chubascos fuertes',85=>'chubascos de nieve',86=>'chubascos de nieve fuertes',95=>'tormenta',96=>'tormenta con granizo',99=>'tormenta con granizo fuerte'];

// ----------------------------------------------------------------
//
// # effects: accede a la red, escribe en el registro de errores
// lat: R, lon: R, url: Text, timeout: Z --> meteo_consultar() --> None | Datos
//
// Tiempo ahora y de los próximos 3 días (hora de España). Null si Open-Meteo no responde o la
// respuesta no es válida.
//
// ----------------------------------------------------------------
function meteo_consultar(float $lat,float $lon,string $url,int $timeout=6): ?array {
    $query=http_build_query(['latitude'=>round($lat,3),'longitude'=>round($lon,3),'timezone'=>'Europe/Madrid','forecast_days'=>3,'wind_speed_unit'=>'kmh',
        'current'=>'temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,wind_speed_10m',
        'daily'=>'weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,uv_index_max']);
    $curl=curl_init($url.'?'.$query);
    curl_setopt_array($curl,[CURLOPT_RETURNTRANSFER=>true,CURLOPT_CONNECTTIMEOUT=>3,CURLOPT_TIMEOUT=>$timeout,CURLOPT_HTTPHEADER=>['User-Agent: AERIQ-asistente/1.0 (proyecto universitario UPV)']]);
    $raw=curl_exec($curl);$status=(int)curl_getinfo($curl,CURLINFO_RESPONSE_CODE);curl_close($curl);
    $data=is_string($raw)?json_decode($raw,true):null;
    if ($status!==200 || !is_array($data['current']??null) || !is_array($data['daily']['time']??null)) {
        error_log('AERIQ asistente: tiempo no disponible (HTTP '.$status.')');
        return null;
    }
    $now=$data['current'];$days=[];
    foreach ($data['daily']['time'] as $i=>$day) {
        $value=fn(string $key)=>$data['daily'][$key][$i]??null;
        $days[]=['fecha'=>(string)$day,'cielo'=>METEO_CIELO[(int)$value('weather_code')]??'sin dato','maxima'=>$value('temperature_2m_max'),'minima'=>$value('temperature_2m_min'),
            'probLluvia'=>$value('precipitation_probability_max'),'lluvia'=>$value('precipitation_sum'),'uv'=>$value('uv_index_max')];
    }
    return ['ahora'=>['hora'=>(string)($now['time']??''),'cielo'=>METEO_CIELO[(int)($now['weather_code']??-1)]??'sin dato','temperatura'=>$now['temperature_2m']??null,
        'sensacion'=>$now['apparent_temperature']??null,'humedad'=>$now['relative_humidity_2m']??null,'lluvia'=>$now['precipitation']??null,'viento'=>$now['wind_speed_10m']??null],'dias'=>$days];
}
