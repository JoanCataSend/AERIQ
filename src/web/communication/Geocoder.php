<?php
/*
 * Fichero: Geocoder.php
 * Autor: Codigo Norte
 * Descripción: Calle y municipio de una coordenada con Photon (OpenStreetMap), guardados en disco.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
/** Busca calles sin repetir consultas. Si no hay Internet devuelve null y el asistente responde por zonas. */
final class Geocoder {
    private array $cache=[];
    private bool $changed=false;
    private float $deadline;
    /**
     * Diseño lógico: file: Text, pending: Z, seconds: R --> __construct()
     * Descripción: Carga lo ya consultado y limita las consultas nuevas de esta petición.
     */
    public function __construct(private string $file,private int $pending=25,float $seconds=8) {
        $this->cache=is_file($file)?(json_decode((string)file_get_contents($file),true)?:[]):[];
        $this->deadline=microtime(true)+$seconds;
    }
    /**
     * Diseño lógico: lat: R, lon: R --> place() --> lugar?: Text
     * Descripción: Devuelve calle, barrio y municipio (textos, quizá vacíos) o null si no se ha podido consultar.
     */
    public function place(float $lat,float $lon): ?array {
        $key=sprintf('%.4F,%.4F',$lat,$lon);
        if (isset($this->cache[$key])) return $this->cache[$key];
        if ($this->pending<=0 || microtime(true)>$this->deadline) return null;
        $this->pending--;
        $curl=curl_init(sprintf('https://photon.komoot.io/reverse?lat=%.4F&lon=%.4F&limit=1',$lat,$lon));
        $options=[CURLOPT_RETURNTRANSFER=>true,CURLOPT_CONNECTTIMEOUT=>2,CURLOPT_TIMEOUT=>3,CURLOPT_USERAGENT=>'reverse-geocoder/1.0'];
        // XAMPP no trae configurados los certificados raíz; en Windows se usan los del sistema.
        if (defined('CURLSSLOPT_NATIVE_CA')) $options[CURLOPT_SSL_OPTIONS]=CURLSSLOPT_NATIVE_CA;
        curl_setopt_array($curl,$options);
        $raw=curl_exec($curl);$status=(int)curl_getinfo($curl,CURLINFO_HTTP_CODE);$error=curl_error($curl);curl_close($curl);
        $data=is_string($raw)?json_decode($raw,true):null;
        if ($status!==200 || !isset($data['features'])) {
            // Sin conexión no se insiste con el resto de puntos.
            error_log('AERIQ asistente: calles no disponibles '.$status.' '.$error);$this->pending=0;return null;
        }
        $p=$data['features'][0]['properties']??[];
        $this->changed=true;
        return $this->cache[$key]=['calle'=>(string)($p['street']??(($p['osm_key']??'')==='highway'?($p['name']??''):'')),
            'barrio'=>(string)($p['district']??$p['locality']??''),'municipio'=>(string)($p['city']??(($p['osm_key']??'')==='place'?($p['name']??''):''))];
    }
    /**
     * Diseño lógico: save()
     * Descripción: Guarda las calles nuevas para las siguientes preguntas.
     */
    public function save(): void {
        if ($this->changed) @file_put_contents($this->file,json_encode($this->cache,JSON_UNESCAPED_UNICODE),LOCK_EX);
        $this->changed=false;
    }
}
