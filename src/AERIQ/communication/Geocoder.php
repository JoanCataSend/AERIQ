<?php
/*
 * Fichero: Geocoder.php
 * Autor: Codigo Norte
 * Descripción: Calle de una coordenada (Photon) y situación de un lugar por su nombre (Nominatim), de OpenStreetMap y guardados en disco.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
/** Busca calles sin repetir consultas. Si no hay Internet devuelve null y el asistente responde por zonas. */
final class Geocoder {
    private array $cache=[];
    private bool $changed=false;
    private int $reverse=5;
    private static float $nominatim=0.0;
    private float $deadline;
    // ----------------------------------------------------------------
    //
    // + file: Text, pending: Z, seconds: R, online: B
    //     -->
    //         __construct() -->
    //
    // Carga lo ya consultado y limita las consultas nuevas de esta petición.
    //
    // ----------------------------------------------------------------
    public function __construct(private string $file,private int $pending=25,float $seconds=8,private bool $online=true) {
        $this->cache=is_file($file)?(json_decode((string)file_get_contents($file),true)?:[]):[];
        $this->deadline=microtime(true)+$seconds;
    }
    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, escribe en el registro de errores
    // + lat: R, lon: R
    //     -->
    //         place() -->
    //     <--
    // None | Datos
    //
    // Devuelve calle, barrio y municipio (textos, quizá vacíos) o null si no se ha podido consultar.
    //
    // ----------------------------------------------------------------
    public function place(float $lat,float $lon): ?array {
        $key=sprintf('%.4F,%.4F',$lat,$lon);
        if (isset($this->cache[$key])) return $this->cache[$key];
        if (!$this->online || $this->pending<=0 || microtime(true)>$this->deadline) return null;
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
    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, escribe en el registro de errores
    // + name: Text, near: None | Datos
    //     -->
    //         lugar() -->
    //     <--
    // None | Datos
    //
    // Dónde está un pueblo, barrio o playa: ['nombre'=>Text, 'lat'=>R, 'lon'=>R, 'caja'=>[latMin, latMax,
    // lonMin, lonMax],.
    //
    // ----------------------------------------------------------------
    public function lugar(string $name,?array $near=null): ?array {
        $key='lugar:'.mb_strtolower(trim($name),'UTF-8');
        if (isset($this->cache[$key])) return $this->cache[$key];
        if (!$this->online) return null;
        // Nominatim pide identificar la aplicación y no más de una consulta por segundo: aquí es una por lugar nuevo.
        self::esperar();
        $curl=curl_init('https://nominatim.openstreetmap.org/search?'.http_build_query(['q'=>$name,'format'=>'jsonv2','limit'=>1,
            'polygon_geojson'=>1,'polygon_threshold'=>0.0003,'accept-language'=>'es']+($near?['viewbox'=>implode(',',array_map(fn($v)=>round($v,2),$near))]:[])));
        $options=[CURLOPT_RETURNTRANSFER=>true,CURLOPT_CONNECTTIMEOUT=>3,CURLOPT_TIMEOUT=>6,CURLOPT_USERAGENT=>'AERIQ-asistente/1.0 (proyecto universitario UPV)'];
        if (defined('CURLSSLOPT_NATIVE_CA')) $options[CURLOPT_SSL_OPTIONS]=CURLSSLOPT_NATIVE_CA;
        curl_setopt_array($curl,$options);
        $raw=curl_exec($curl);$status=(int)curl_getinfo($curl,CURLINFO_HTTP_CODE);$error=curl_error($curl);curl_close($curl);
        $data=is_string($raw)?json_decode($raw,true):null;
        if ($status!==200 || !is_array($data)) {error_log('AERIQ asistente: lugares no disponibles '.$status.' '.$error);return null;}
        $this->changed=true;
        $hit=$data[0]??null;
        if (!isset($hit['lat'],$hit['lon'],$hit['boundingbox'])) return $this->cache[$key]=[];
        $geometry=$hit['geojson']??[];$polygons=[];
        if (($geometry['type']??'')==='Polygon') $polygons=[$geometry['coordinates'][0]];
        elseif (($geometry['type']??'')==='MultiPolygon') foreach ($geometry['coordinates'] as $polygon) $polygons[]=$polygon[0];
        return $this->cache[$key]=['nombre'=>(string)($hit['name']??$name),'lat'=>(float)$hit['lat'],'lon'=>(float)$hit['lon'],
            'caja'=>array_map('floatval',$hit['boundingbox']),'poligonos'=>$polygons];
    }
    // ----------------------------------------------------------------
    //
    // + extra: Z
    //     -->
    //         permitir() -->
    //
    // Permite más consultas de pueblos en esta petición (la lista de lugares con mediciones necesita
    // varias).
    //
    // ----------------------------------------------------------------
    public function permitir(int $extra): void { $this->reverse+=$extra; }
    // ----------------------------------------------------------------
    //
    // + lugar: Datos, lat: R, lon: R
    //     -->
    //         distancia() --x
    //     <--
    // R
    //
    // Metros desde el punto hasta el lugar: 0 si cae dentro del contorno, hasta el borde si está fuera,.
    //
    // ----------------------------------------------------------------
    public static function distancia(array $lugar,float $lat,float $lon): float {
        $perLon=111320*cos(deg2rad($lat));
        if (!$lugar['poligonos']) return hypot(($lat-$lugar['lat'])*111320,($lon-$lugar['lon'])*$perLon);
        if (self::dentro($lugar,$lat,$lon)) return 0.0;
        $best=INF;
        foreach ($lugar['poligonos'] as $ring) for ($i=1;$i<count($ring);$i++) {
            // Distancia a cada tramo del borde, en metros sobre un plano local.
            $ax=($ring[$i-1][0]-$lon)*$perLon;$ay=($ring[$i-1][1]-$lat)*111320;$bx=($ring[$i][0]-$lon)*$perLon;$by=($ring[$i][1]-$lat)*111320;
            $dx=$bx-$ax;$dy=$by-$ay;$len=$dx*$dx+$dy*$dy;
            $t=$len>0?max(0,min(1,-($ax*$dx+$ay*$dy)/$len)):0;
            $best=min($best,hypot($ax+$t*$dx,$ay+$t*$dy));
        }
        return $best;
    }
    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, escribe en el registro de errores
    // + lat: R, lon: R
    //     -->
    //         municipio() -->
    //     <--
    // None | Text
    //
    // Pueblo al que pertenece una coordenada (Nominatim), con precisión de un kilómetro; '' si no se sabe.
    //
    // ----------------------------------------------------------------
    public function municipio(float $lat,float $lon): ?string {
        $key=sprintf('municipio:%.2F,%.2F',$lat,$lon);
        if (isset($this->cache[$key])) return $this->cache[$key];
        if (!$this->online || $this->reverse<=0) return null;
        $this->reverse--;
        self::esperar();
        $curl=curl_init('https://nominatim.openstreetmap.org/reverse?'.http_build_query(['lat'=>round($lat,2),'lon'=>round($lon,2),'format'=>'jsonv2','zoom'=>10,'accept-language'=>'es']));
        $options=[CURLOPT_RETURNTRANSFER=>true,CURLOPT_CONNECTTIMEOUT=>3,CURLOPT_TIMEOUT=>6,CURLOPT_USERAGENT=>'AERIQ-asistente/1.0 (proyecto universitario UPV)'];
        if (defined('CURLSSLOPT_NATIVE_CA')) $options[CURLOPT_SSL_OPTIONS]=CURLSSLOPT_NATIVE_CA;
        curl_setopt_array($curl,$options);
        $raw=curl_exec($curl);$status=(int)curl_getinfo($curl,CURLINFO_HTTP_CODE);$error=curl_error($curl);curl_close($curl);
        $data=is_string($raw)?json_decode($raw,true):null;
        if ($status!==200 || !is_array($data)) {error_log('AERIQ asistente: lugares no disponibles '.$status.' '.$error);$this->reverse=0;return null;}
        $this->changed=true;
        return $this->cache[$key]=(string)($data['name']??'');
    }
    // ----------------------------------------------------------------
    //
    // -
    //         esperar() --x
    //
    // Nominatim admite una consulta por segundo: si la anterior fue hace menos, espera lo que falte.
    //
    // ----------------------------------------------------------------
    private static function esperar(): void {
        $wait=self::$nominatim+1.0-microtime(true);
        if ($wait>0) usleep((int)($wait*1e6));
        self::$nominatim=microtime(true);
    }
    // ----------------------------------------------------------------
    //
    // + lugar: Datos, lat: R, lon: R
    //     -->
    //         dentro() --x
    //     <--
    // B
    //
    // Si el punto cae dentro del contorno del lugar (regla del rayo sobre cada polígono exterior).
    //
    // ----------------------------------------------------------------
    public static function dentro(array $lugar,float $lat,float $lon): bool {
        foreach ($lugar['poligonos']??[] as $ring) {
            $inside=false;
            for ($i=0,$j=count($ring)-1;$i<count($ring);$j=$i++) {
                [$xi,$yi]=$ring[$i];[$xj,$yj]=$ring[$j];
                if (($yi>$lat)!==($yj>$lat) && $lon<($xj-$xi)*($lat-$yi)/($yj-$yi)+$xi) $inside=!$inside;
            }
            if ($inside) return true;
        }
        return false;
    }
    // ----------------------------------------------------------------
    //
    // # effects: escribe archivos
    // +
    //         save() -->
    //
    // Guarda las calles nuevas para las siguientes preguntas.
    //
    // ----------------------------------------------------------------
    public function save(): void {
        if ($this->changed) @file_put_contents($this->file,json_encode($this->cache,JSON_UNESCAPED_UNICODE),LOCK_EX);
        $this->changed=false;
    }
}
