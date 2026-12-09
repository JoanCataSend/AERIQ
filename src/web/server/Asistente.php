<?php
/*
 * Fichero: Asistente.php
 * Autor: Codigo Norte
 * Descripción: Lógica del asistente: la IA interpreta la pregunta; los datos, las conclusiones y los permisos son del servidor.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
require_once __DIR__.'/AeriqCore.php';
require_once __DIR__.'/../communication/OllamaClient.php';
require_once __DIR__.'/../communication/Geocoder.php';

// Lo único que el asistente sabe del proyecto. Si cambia el producto, se cambia aquí.
const ASISTENTE_CONOCIMIENTO=<<<'TXT'
- AERIQ es una plataforma para medir el ozono (O3) del aire en cualquier lugar. La desarrolla Código Norte. Es un prototipo universitario.
- El sensor AERIQ (también llamado AERIQ Orb) es portátil y cabe en un llavero. Lleva un sensor de ozono SPEC ULPSM-O3, una placa SparkFun Pro nRF52840 Mini y una batería LiPo de 500 mAh. Mide ozono en ppb (partes por mil millones) y la temperatura del módulo en grados. No mide CO2, partículas ni otros gases.
- Cómo funciona: el sensor emite por Bluetooth, la app Android recibe las mediciones y las envía al servidor, y se ven en el mapa web.
- El mapa público y la app son gratis y no necesitan cuenta. Verde es nivel bajo, naranja moderado y rojo alto. Una zona sin color no tiene datos: no significa que el aire esté limpio.
- Niveles de referencia: bajo por debajo de 60 ppb, moderado desde 60 ppb y alto desde 100 ppb. Cada campaña puede ajustar los suyos. No son límites legales.
- Código Norte vende kits (sensores y cuentas de la app) a ayuntamientos, empresas y otras organizaciones, y hace estudios ambientales por encargo. También asesora. No vende a particulares. No hay precios publicados: se pide presupuesto en la página «Solicitar presupuesto».
- Las cuentas las crea el administrador de cada organización; no hay registro público.
- Las mediciones son orientativas y no sustituyen a las estaciones oficiales.
- El ozono a nivel del suelo se forma con sol y calor a partir de otros contaminantes, y suele ser más alto a mediodía y por la tarde. Puede irritar ojos, garganta y pulmones; afecta más a niños, mayores y personas con asma. Si el nivel es alto conviene evitar el ejercicio intenso al aire libre. Para dudas de salud, hay que consultar a un médico.
TXT;
const ASISTENTE_ACCIONES=['estado_aire','calles_a_evitar','listar_zonas','informacion','fuera_de_tema'];
const ASISTENTE_PERIODOS=['sin_indicar','hoy','ayer','ultimos_7_dias','ultimos_30_dias','todo','fechas'];

/**
 * Diseño lógico: access?: Acceso, data: Text --> aeriq_assistant() --> respuesta: Text
 * Descripción: Responde una pregunta. Devuelve texto, mediciones usadas y si hace falta que la persona aclare algo.
 */
function aeriq_assistant(?array $access,array $data): array {
    [$message,$history]=asistente_entrada($data);
    $authorization=asistente_permisos($access);
    $answer=fn(string $reply,array $extra=[])=>$extra+['reply'=>$reply,'measurements'=>[],'needsClarification'=>false,'scope'=>$authorization?'organizacion':'publico'];
    $intent=asistente_interpretar($message,$history);
    if ($intent['accion']==='fuera_de_tema') return $answer('Solo puedo ayudarte con la calidad del aire, el ozono y AERIQ. Por ejemplo, pregúntame cómo está el aire en una zona o qué calles evitar.');
    if ($intent['accion']==='informacion') return $answer(asistente_informar($message,$history));

    if ($intent['accion']==='listar_zonas') {
        $zones=asistente_zonas($authorization);
        return $answer($zones?'Hay mediciones de ozono en: '.implode(', ',$zones).'. ¿De cuál quieres saber más?':'Todavía no hay ninguna medición que pueda enseñarte.');
    }
    // «Mañana» como día, no «por la mañana» ni «esta mañana».
    if (preg_match('/(?<!la )(?<!esta )\bmañana\b|\bpr[oó]xim[oa]s?\b|\bque viene\b/iu',$message)) return $answer('No hago previsiones: solo puedo contarte lo que ya se ha medido. Pregúntame cómo está el aire ahora o cómo ha estado estos días.');
    $intent=asistente_completar($intent,$message,$history,$authorization);
    if (!asistente_palabras($intent['lugar'])) {
        $zones=asistente_zonas($authorization);
        return $answer($zones?'¿De qué zona, calle o población quieres saberlo? Tengo mediciones en: '.implode(', ',$zones).'.':'Todavía no hay ninguna medición que pueda enseñarte.',['needsClarification'=>(bool)$zones]);
    }
    $window=asistente_periodo($intent);
    if ($window===null) return $answer('¿De qué fechas quieres saberlo? Puedes decirme, por ejemplo, hoy, ayer, los últimos 7 días o del 1 al 5 de diciembre.',['needsClarification'=>true]);
    $geocoder=new Geocoder(__DIR__.'/.calles-cache.json',25,8,(bool)(ollama_config()['calles']??true));
    $result=asistente_buscar($intent['lugar'],$window,$authorization,$geocoder);
    $geocoder->save();
    if (!$result['real'] && !$result['simulado']) {
        $zones=asistente_zonas($authorization);
        return $answer('No hay mediciones de «'.$intent['lugar'].'»'.($window['texto']!==''?' '.$window['texto']:'').', así que no puedo decirte cómo está el aire allí. No tener datos no significa que esté limpio.'.($zones?' Sí tengo mediciones en: '.implode(', ',$zones).'.':''));
    }
    // Se describen todas: primero las reales y, aparte y avisando, las simuladas.
    $avoid=$intent['accion']==='calles_a_evitar';$real=asistente_resumir($result['real'],false);$simulated=asistente_resumir($result['simulado'],true);
    $summary=$real?asistente_resumen($real,$avoid):asistente_resumen($simulated,$avoid);
    if ($window['texto']!=='') $summary='Con las mediciones '.$window['texto'].': '.lcfirst($summary);
    if ($result['lejos']!==null) $summary='No hay mediciones en '.$result['lugar'].'. Las más cercanas están a unos '.asistente_distancia($result['lejos']).': '.lcfirst($summary);
    if ($real && $simulated) $summary.=' Además hay datos simulados, que no son mediciones reales: '.lcfirst(asistente_resumen($simulated,$avoid,false));
    return $answer($summary,['measurements'=>array_merge($real,$simulated)]);
}
/**
 * Diseño lógico: data: Text --> asistente_entrada() --> (mensaje: Text, historial: [Text])
 * Descripción: Valida la petición. El historial solo da contexto a la IA: nunca decide permisos ni datos.
 */
function asistente_entrada(array $data): array {
    $message=is_string($data['message']??null)?trim($data['message']):'';
    if ($message==='' || mb_strlen($message,'UTF-8')>500) throw new AeriqError('Escribe una pregunta de hasta 500 caracteres.','bad_request','message');
    $items=$data['conversationHistory']??[];
    if (!is_array($items)) throw new AeriqError('El historial de la conversación no es válido.','bad_request','conversationHistory');
    $history=[];
    foreach (array_slice($items,-6) as $item) {
        $item=(array)$item;
        if (!in_array($item['role']??null,['user','assistant'],true) || !is_string($item['content']??null)) throw new AeriqError('El historial de la conversación no es válido.','bad_request','conversationHistory');
        $history[]=['role'=>$item['role'],'content'=>mb_substr($item['content'],0,500,'UTF-8')];
    }
    return [$message,$history];
}
/**
 * Diseño lógico: access?: Acceso --> asistente_permisos() --> autorizacion: Text
 * Descripción: Mismo reparto que el mapa de la organización; vacío significa solo datos publicados.
 */
function asistente_permisos(?array $access): array {
    if ($access===null || !aeriq_can($access,'mapa.organizacion')) return [];
    $authorization=['organizationId'=>aeriq_org($access),'campaignId'=>aeriq_campaign($access)];
    if (!aeriq_can($access,'informes.ver')) $authorization['workerId']=(int)$access['usuario_id'];
    return $authorization;
}
/**
 * Diseño lógico: message: Text, history: [Text] --> asistente_interpretar() --> intencion: Text
 * Descripción: La IA elige una de las consultas permitidas y extrae lugar y periodo; no escribe SQL. Del historial solo se usan las preguntas.
 */
function asistente_interpretar(string $message,array $history): array {
    $now=new DateTimeImmutable('now',new DateTimeZone('Europe/Madrid'));$today=$now->format('Y-m-d');
    $names=['domingo','lunes','martes','miércoles','jueves','viernes','sábado'];
    $days=implode(', ',array_map(function(int $n) use ($now,$names): string {$d=$now->modify("-$n days");return $names[(int)$d->format('w')].' '.$d->format('Y-m-d');},range(1,6)));
    $previous=array_slice(array_column(array_filter($history,fn($h)=>$h['role']==='user'),'content'),-3);
    $question=($previous?"Preguntas anteriores:\n- ".implode("\n- ",$previous)."\n":'').'Pregunta: '.$message;
    $system=<<<TXT
Clasificas la línea «Pregunta» de una persona que usa AERIQ, un mapa de ozono y calidad del aire. Hoy es {$names[(int)$now->format('w')]} $today. Días anteriores: $days. Responde solo con el JSON.
accion:
- estado_aire: cómo está o estuvo el aire, el ozono o la contaminación en un lugar, o si se puede pasear o hacer deporte allí. También si pregunta por un día pasado.
- calles_a_evitar: qué calles o zonas evitar, o por dónde es mejor pasar.
- listar_zonas: en qué sitios hay mediciones.
- informacion: saludos, qué es AERIQ, el sensor AERIQ Orb y sus piezas, la app, precios, kits, cuentas, qué es el ozono o sus efectos en general.
- fuera_de_tema: cualquier otra cosa.
lugar: la calle, zona o población, tal como la escribe la persona. Si no la dice en la pregunta, usa la última de las preguntas anteriores. Si no hay ninguna, deja "".
periodo: hoy (solo si dice hoy), ayer, ultimos_7_dias (últimos días, esta semana), ultimos_30_dias (este mes), todo (siempre, histórico), fechas (días concretos) o sin_indicar (ahora, o no lo dice).
desde y hasta: solo con periodo fechas, en formato AAAA-MM-DD. Si no, "".
Ejemplos:
"¿Cómo está el aire en la playa de Gandia?" -> {"accion":"estado_aire","lugar":"playa de Gandia","periodo":"sin_indicar","desde":"","hasta":""}
"que calles evito en Oliva estos ultimos dias" -> {"accion":"calles_a_evitar","lugar":"Oliva","periodo":"ultimos_7_dias","desde":"","hasta":""}
"¿Está limpio el aire?" -> {"accion":"estado_aire","lugar":"","periodo":"sin_indicar","desde":"","hasta":""}
"¿Cuánto cuesta un sensor?" -> {"accion":"informacion","lugar":"","periodo":"sin_indicar","desde":"","hasta":""}
"puc correr per la platja?" -> {"accion":"estado_aire","lugar":"platja","periodo":"sin_indicar","desde":"","hasta":""}
"¿Qué ozono hubo en el puerto el $today?" -> {"accion":"estado_aire","lugar":"puerto","periodo":"fechas","desde":"$today","hasta":"$today"}
"¿Cómo estuvo el aire en Oliva del 2 al 4 de marzo?" -> {"accion":"estado_aire","lugar":"Oliva","periodo":"fechas","desde":"{$now->format('Y')}-03-02","hasta":"{$now->format('Y')}-03-04"}
"Preguntas anteriores: - ¿Cómo está el aire en Oliva? Pregunta: ¿Y ayer?" -> {"accion":"estado_aire","lugar":"Oliva","periodo":"ayer","desde":"","hasta":""}
"Preguntas anteriores: - ¿Qué calles evito en Oliva? Pregunta: ¿y en Dénia?" -> {"accion":"calles_a_evitar","lugar":"Dénia","periodo":"sin_indicar","desde":"","hasta":""}
"Escríbeme un poema" -> {"accion":"fuera_de_tema","lugar":"","periodo":"sin_indicar","desde":"","hasta":""}
TXT;
    $text=['type'=>'string'];
    $schema=['type'=>'object','properties'=>['accion'=>['type'=>'string','enum'=>ASISTENTE_ACCIONES],'lugar'=>$text,'periodo'=>['type'=>'string','enum'=>ASISTENTE_PERIODOS],'desde'=>$text,'hasta'=>$text],'required'=>['accion','lugar','periodo','desde','hasta']];
    $valid=fn($intent)=>is_array($intent) && in_array($intent['accion']??null,ASISTENTE_ACCIONES,true) && in_array($intent['periodo']??null,ASISTENTE_PERIODOS,true);
    // A veces el modelo se sale del formato: una segunda vez casi siempre sale bien.
    for ($try=0;$try<2 && !$valid($intent??null);$try++) {$raw=ollama_chat([['role'=>'system','content'=>$system],['role'=>'user','content'=>$question]],$schema);$intent=json_decode($raw,true);}
    if (!$valid($intent)) {
        error_log('AERIQ asistente: intención no válida '.mb_substr($raw,0,300,'UTF-8'));
        throw new AeriqError('No he podido entender la pregunta. Prueba a escribirla de otra forma.','unavailable');
    }
    foreach (['lugar','desde','hasta'] as $key) $intent[$key]=is_string($intent[$key]??null)?mb_substr(trim($intent[$key]),0,80,'UTF-8'):'';
    return $intent;
}
/**
 * Diseño lógico: intent: Text, message: Text, history: [Text], authorization: Text --> asistente_completar() --> intencion: Text
 * Descripción: Corrige lo que más falla en un modelo pequeño: zonas conocidas que no ve o con una errata, el lugar de la pregunta anterior y los días de la semana.
 */
function asistente_completar(array $intent,string $message,array $history,array $authorization): array {
    $zones=[];
    foreach ([false,true] as $simulated) foreach (AeriqRepository::assistantCells($simulated,null,null,$authorization) as $c) $zones[$c['zona']]=true;
    $known=array_values(array_unique(asistente_palabras(implode(' ',array_keys($zones)))));
    // Una letra de diferencia cuenta como errata, solo en palabras largas.
    $fix=function(string $word) use ($known): string {
        if (strlen($word)>=6 && !in_array($word,$known,true)) foreach ($known as $k) if (levenshtein($word,$k)===1) return $k;
        return $word;
    };
    $words=fn(string $text)=>array_map($fix,asistente_palabras($text));
    $place=$words($intent['lugar']);$said=$words($message);$named=array_values(array_unique(array_intersect($said,$known)));
    if ($named && !array_intersect($place,$said)) $intent['lugar']=implode(' ',$named);
    elseif ($place && $place!==asistente_palabras($intent['lugar'])) $intent['lugar']=implode(' ',$place);
    elseif (!$place) {
        // «¿Y ayer?»: vale el último lugar del que se habló, aunque no tenga mediciones.
        $previous=array_column(array_filter($history,fn($h)=>$h['role']==='user'),'content');
        foreach ([$message,...array_reverse($previous)] as $text) {
            $intent['lugar']=implode(' ',array_unique(array_intersect($words($text),$known)))?:asistente_lugar($text);
            // «En mi calle» es un sitio, pero no sabemos cuál: hay que preguntarlo.
            if ($intent['lugar']!=='' || preg_match('/\b(aqu[ií]|mi|cerca)\b/iu',$text)) break;
        }
    }
    // «Los últimos 3 días»: un modelo pequeño lo confunde con una semana o con un solo día.
    $numbers=['dos'=>2,'tres'=>3,'cuatro'=>4,'cinco'=>5,'seis'=>6,'siete'=>7,'diez'=>10,'quince'=>15];
    $count='(\d{1,2}|'.implode('|',array_keys($numbers)).')';
    if (preg_match("/(?:[uú]ltim[oa]s|estos)\s+$count\s+d[ií]as|\b$count\s+[uú]ltimos\s+d[ií]as/iu",$message,$m)) {
        $n=mb_strtolower(end($m),'UTF-8');$n=$numbers[$n]??(int)$n;
        if ($n>0) return array_merge($intent,['periodo'=>'ultimos_dias','dias'=>$n]);
    }
    if (preg_match('/\bfin(de| de semana)\b/iu',$message)) {
        $today=new DateTimeImmutable('today',new DateTimeZone('Europe/Madrid'));$saturday=$today->modify('-'.(((int)$today->format('w')+1)%7).' days');
        return array_merge($intent,['periodo'=>'fechas','desde'=>$saturday->format('Y-m-d'),'hasta'=>$saturday->modify('+1 day')->format('Y-m-d')]);
    }
    $days=array_values(array_intersect(asistente_palabras($message),['domingo','lunes','martes','miercoles','jueves','viernes','sabado']));
    if (count($days)===1 && !preg_match('/\d/',$message)) {
        $today=new DateTimeImmutable('today',new DateTimeZone('Europe/Madrid'));
        $ago=((int)$today->format('w')-array_search($days[0],['domingo','lunes','martes','miercoles','jueves','viernes','sabado'],true)+7)%7;
        $intent=array_merge($intent,['periodo'=>'fechas','desde'=>$today->modify("-$ago days")->format('Y-m-d'),'hasta'=>'']);
    }
    return $intent;
}
/**
 * Diseño lógico: text: Text --> asistente_lugar() --> lugar: Text
 * Descripción: Lo que va detrás de «en» o «por» si no es un momento («por la tarde»). Vacío si no hay ninguno.
 */
function asistente_lugar(string $text): string {
    if (!preg_match('/\b(?:en|por)\s+([^¿?¡!.,;]+)/iu',$text,$m)) return '';
    $times=['ahora','ayer','bici','casa','dia','dias','dos','estos','favor','fin','finde','general','hay','hoy','manana','mediciones','mes','momento','noche','que','semana','tarde','tres','ultima','ultimas','ultimo','ultimos','domingo','lunes','martes','miercoles','jueves','viernes','sabado'];
    $words=asistente_palabras($m[1]);$place=array_filter(array_diff($words,$times),fn($w)=>!ctype_digit((string)$w));
    return count($place)===count($words)?trim($m[1]):implode(' ',$place);
}
/**
 * Diseño lógico: message: Text, history: [Text] --> asistente_informar() --> respuesta: Text
 * Descripción: Preguntas generales, contestadas solo con ASISTENTE_CONOCIMIENTO.
 */
function asistente_informar(string $message,array $history): string {
    $reply=ollama_chat([['role'=>'system','content'=>"Eres el asistente de AERIQ. Responde en español, con amabilidad, en un máximo de 4 frases y sin Markdown. Usa solo esta información; si la respuesta no está aquí, di que no lo sabes. No digas cómo está el aire en ningún lugar.\n".ASISTENTE_CONOCIMIENTO],...$history,['role'=>'user','content'=>$message]]);
    return asistente_cifras_validas($reply,ASISTENTE_CONOCIMIENTO)?$reply:'No tengo ese dato. Puedo contarte qué es AERIQ, cómo funciona el sensor, qué ofrece Código Norte o cómo está el ozono en las zonas medidas.';
}
/**
 * Diseño lógico: reply: Text, source: Text --> asistente_cifras_validas() --> B
 * Descripción: Falso si la respuesta contiene algún número que no aparece en la fuente: la IA se lo ha inventado.
 */
function asistente_cifras_validas(string $reply,string $source): bool {
    $numbers=function(string $text): array {preg_match_all('/\d+(?:[.,]\d+)?/',$text,$m);return array_map(fn($n)=>str_replace(',','.',$n),$m[0]);};
    return !array_diff($numbers($reply),$numbers($source));
}
/**
 * Diseño lógico: text: Text --> asistente_palabras() --> [Text]
 * Descripción: Palabras útiles de un lugar, sin acentos, artículos ni «calle» o «zona».
 */
function asistente_palabras(string $text): array {
    $text=strtr(mb_strtolower($text,'UTF-8'),['á'=>'a','à'=>'a','é'=>'e','è'=>'e','í'=>'i','ï'=>'i','ó'=>'o','ò'=>'o','ú'=>'u','ü'=>'u','ñ'=>'n','ç'=>'c','·'=>'']);
    $words=preg_split('/[^a-z0-9]+/',$text,-1,PREG_SPLIT_NO_EMPTY);
    $same=['platja'=>'playa','universidad'=>'campus','universitat'=>'campus','uni'=>'campus'];
    $ignored=['a','al','aqui','avenida','avinguda','calle','calles','carrer','cerca','ciudad','d','de','del','el','els','en','esta','este','l','la','las','les','los','mi','paseo','passeig','plaza','placa','poblacion','por','pueblo','un','una','y','zona','zonas'];
    return array_values(array_diff(array_map(fn($w)=>$same[$w]??$w,$words),$ignored));
}
/**
 * Diseño lógico: intent: Text --> asistente_periodo() --> ventana?: Text
 * Descripción: Convierte el periodo (días de España) a fechas UTC. Null si las fechas no son válidas.
 */
function asistente_periodo(array $intent): ?array {
    $zone=new DateTimeZone('Europe/Madrid');$today=new DateTimeImmutable('today',$zone);
    $utc=fn(DateTimeImmutable $d)=>$d->setTimezone(new DateTimeZone('UTC'))->format('Y-m-d H:i:s');
    switch ($intent['periodo']) {
        case 'hoy': return ['desde'=>$utc($today),'hasta'=>null,'texto'=>'de hoy'];
        case 'ayer': return ['desde'=>$utc($today->modify('-1 day')),'hasta'=>$utc($today),'texto'=>'de ayer'];
        case 'ultimos_dias': return ['desde'=>$utc($today->modify('-'.$intent['dias'].' days')),'hasta'=>null,'texto'=>$intent['dias']===1?'del último día':'de los últimos '.$intent['dias'].' días'];
        case 'ultimos_7_dias': return ['desde'=>$utc($today->modify('-7 days')),'hasta'=>null,'texto'=>'de los últimos 7 días'];
        case 'ultimos_30_dias': return ['desde'=>$utc($today->modify('-30 days')),'hasta'=>null,'texto'=>'de los últimos 30 días'];
        case 'todo': return ['desde'=>null,'hasta'=>null,'texto'=>''];
        case 'fechas':
            $day=function(string $text) use ($zone): ?DateTimeImmutable {$d=DateTimeImmutable::createFromFormat('!Y-m-d',$text,$zone);return $d && $d->format('Y-m-d')===$text?$d:null;};
            $from=$day($intent['desde']);$to=$intent['hasta']===''?$from:$day($intent['hasta']);
            if (!$from || !$to || $from>$to || $from>$today) return null;
            return ['desde'=>$utc($from),'hasta'=>$utc($to->modify('+1 day')),'texto'=>$from==$to?'del '.$from->format('d/m/Y'):'del '.$from->format('d/m/Y').' al '.$to->format('d/m/Y')];
    }
    // Sin periodo: las 24 horas anteriores a la última medición que haya de ese lugar.
    return ['desde'=>null,'hasta'=>null,'texto'=>'','reciente'=>true];
}
/**
 * Diseño lógico: place: Text, window: Text, authorization: Text, geocoder: Geocoder --> asistente_buscar() --> resultado: Text
 * Descripción: Mediciones de ese lugar, reales y simuladas por separado. Si el lugar se puede situar en el mapa, se buscan en la base
 * por coordenadas (las de dentro del lugar o, si no hay, las más cercanas); si no, por el nombre de la zona. Sin periodo, el último día medido.
 */
function asistente_buscar(string $place,array $window,array $authorization,Geocoder $geocoder): array {
    $spot=$geocoder->lugar($place);
    foreach ($spot?[$spot,null]:[null] as $where) {
        $result=['real'=>[],'simulado'=>[]];$far=[];
        foreach ([false,true] as $simulated) {
            $find=fn(?string $from,?string $to)=>$where?asistente_cerca($where,$simulated,$from,$to,$authorization,$geocoder)
                :['cells'=>asistente_filtrar(AeriqRepository::assistantCells($simulated,$from,$to,$authorization),$place,$geocoder),'lejos'=>null];
            $found=$find($window['desde'],$window['hasta']);
            if ($found['cells'] && !empty($window['reciente'])) {
                $from=(new DateTimeImmutable(max(array_column($found['cells'],'ultima')),new DateTimeZone('UTC')))->modify('-24 hours')->format('Y-m-d H:i:s');
                $found=$find($from,null);
            }
            $result[$simulated?'simulado':'real']=$found['cells'];
            if ($found['cells']) $far[$simulated?'simulado':'real']=$found['lejos'];
        }
        // Si unas están dentro del lugar, las otras solo cuentan si también lo están: nada de mezclar con otro sitio.
        foreach (['real','simulado'] as $a) foreach (['real','simulado'] as $b)
            if ($a!==$b && array_key_exists($a,$far) && $far[$a]===null && ($far[$b]??null)!==null) {$result[$b]=[];unset($far[$b]);}
        $result['lejos']=$far?($far['real']??$far['simulado']??null):null;
        if (array_key_exists('real',$far) && array_key_exists('simulado',$far) && $far['real']!==null) $result['lejos']=min($far['real'],$far['simulado']);
        // Situado pero sin nada en 20 km: puede ser el nombre de una zona que el mapa no conoce («Recinto municipal»).
        if ($result['real'] || $result['simulado']) return $result+['lugar'=>$where['nombre']??null];
    }
    return $result+['lugar'=>null];
}
/**
 * Diseño lógico: spot: Text, simulated: B, from?: Text, to?: Text, authorization: Text, geocoder: Geocoder --> asistente_cerca() --> (cells: [Text], lejos?: R)
 * Descripción: Puntos de la base dentro del lugar (su contorno o, sin contorno, su radio). Si no hay ninguno, los más cercanos
 * hasta 20 km, con su distancia en metros en «lejos».
 */
function asistente_cerca(array $spot,bool $simulated,?string $from,?string $to,array $authorization,Geocoder $geocoder): array {
    $lat=$spot['lat'];$lon=$spot['lon'];$perLon=111320*cos(deg2rad($lat));
    $meters=fn(float $a,float $b)=>hypot(($a-$lat)*111320,($b-$lon)*$perLon);
    [$latMin,$latMax,$lonMin,$lonMax]=$spot['caja'];
    // Radio del lugar: media diagonal de su recuadro, entre 1 y 2,5 km.
    $radius=max(1000,min(2500,hypot(($latMax-$latMin)*111320,($lonMax-$lonMin)*$perLon)/2));
    $reach=20000/111320;
    $cells=AeriqRepository::assistantCells($simulated,$from,$to,$authorization,[$lat-$reach,$lat+$reach,$lon-$reach*111320/$perLon,$lon+$reach*111320/$perLon]);
    $inside=[];$near=[];
    foreach ($cells as $c) {
        if ($c['lat']===null) continue;
        $c['distancia']=$meters((float)$c['lat'],(float)$c['lon']);
        $in=$spot['poligonos']?Geocoder::dentro($spot,(float)$c['lat'],(float)$c['lon']):$c['distancia']<=$radius;
        if ($in) $inside[]=['zona'=>$spot['nombre'],'municipio'=>$spot['nombre'],'calle'=>'','barrio'=>'']+$c;
        elseif ($c['distancia']<=20000) $near[]=$c+['municipio'=>'','calle'=>'','barrio'=>''];
    }
    if ($inside) {
        // La calle solo se busca para lo publicado: las coordenadas privadas no salen del servidor.
        foreach ($inside as &$c) if ((int)$c['publicar']) $c=array_merge($c,array_intersect_key($geocoder->place((float)$c['lat'],(float)$c['lon'])??[],['calle'=>1,'barrio'=>1]));
        unset($c);
        return ['cells'=>$inside,'lejos'=>null];
    }
    if (!$near) return ['cells'=>[],'lejos'=>null];
    // Lo más cercano: el punto más próximo y todo lo que quede a menos de 1 km más que él.
    $closest=min(array_column($near,'distancia'));
    $near=array_values(array_filter($near,fn($c)=>$c['distancia']<=$closest+1000));
    // Se nombran por el pueblo de sus coordenadas, no por el nombre de su zona. Solo lo publicado sale del servidor.
    foreach ($near as &$c) if ((int)$c['publicar'] && ($town=$geocoder->municipio((float)$c['lat'],(float)$c['lon']))) $c['zona']=$c['municipio']=$town;
    unset($c);
    // Los que aún no tienen pueblo consultado toman el de un punto vecino ya conocido (a menos de 1,5 km).
    $named=array_values(array_filter($near,fn($c)=>$c['municipio']!==''));
    foreach ($near as &$c) if ($c['municipio']==='') foreach ($named as $n)
        if (hypot(((float)$c['lat']-(float)$n['lat'])*111320,((float)$c['lon']-(float)$n['lon'])*$perLon)<=1500) {$c['zona']=$c['municipio']=$n['municipio'];break;}
    unset($c);
    return ['cells'=>$near,'lejos'=>$closest];
}
/**
 * Diseño lógico: cells: [Text], place: Text, geocoder: Geocoder --> asistente_filtrar() --> [Text]
 * Descripción: Deja los puntos cuyo lugar contiene todas las palabras buscadas y les pone la calle.
 */
function asistente_filtrar(array $cells,string $place,Geocoder $geocoder): array {
    $wanted=asistente_palabras($place);$towns=[];
    // Las coordenadas de campañas privadas no salen del servidor: solo se busca la calle de lo publicado.
    $locate=fn(array $c)=>(int)$c['publicar'] && $c['lat']!==null?$geocoder->place((float)$c['lat'],(float)$c['lon']):null;
    foreach ($cells as &$c) {
        $area=$c['lat']===null?'':round((float)$c['lat'],2).','.round((float)$c['lon'],2);
        // Basta un punto por kilómetro para saber el municipio.
        if ((int)$c['publicar'] && $area!=='' && !array_key_exists($area,$towns)) $towns[$area]=$locate($c)['municipio']??'';
        $c['municipio']=(int)$c['publicar']?($towns[$area]??''):'';$c['calle']='';$c['barrio']='';
    }
    unset($c);
    // «Valencia» no es el Camí Vell de València: para buscar por calle hay que decir «calle», «paseo»… o dos palabras de su nombre.
    $street=count($wanted)>1 || preg_match('/(calle|carrer|avenida|avinguda|paseo|passeig|plaza|pla[çc]a|cam[ií])/iu',$place);
    $matches=fn(array $c)=>!array_diff($wanted,asistente_palabras($c['zona'].' '.$c['municipio'].' '.$c['barrio'].($street?' '.$c['calle']:'')));
    $found=array_values(array_filter($cells,$matches));
    // Si no es una zona ni un municipio, puede ser una calle.
    $byStreet=!$found;$result=[];
    foreach ($byStreet?$cells:$found as $c) {
        $c=array_merge($c,$locate($c)??[]);
        if (!$byStreet || $matches($c)) $result[]=$c;
    }
    return $result;
}
/**
 * Diseño lógico: meters: R --> asistente_distancia() --> Text
 * Descripción: Distancia legible: «600 m» o «3,4 km».
 */
function asistente_distancia(float $meters): string {
    return $meters<1000?(round($meters/100)*100).' m':str_replace('.',',',(string)round($meters/1000,1)).' km';
}
/**
 * Diseño lógico: value: R, medium: R, high: R --> asistente_nivel() --> Text
 * Descripción: Nivel de ozono según los umbrales de la campaña.
 */
function asistente_nivel(float $value,float $medium,float $high): string { return $value>=$high?'alto':($value>=$medium?'moderado':'bajo'); }
/**
 * Diseño lógico: cells: [Text], simulated: B --> asistente_resumir() --> mediciones: [Text]
 * Descripción: Una fila por calle (o por zona si no se conoce la calle), de mayor a menor ozono medio.
 */
function asistente_resumir(array $cells,bool $simulated): array {
    $groups=[];
    foreach ($cells as $c) {
        $key=$c['zona'].'|'.$c['calle'];
        $g=$groups[$key]??['zona'=>$c['zona'],'calle'=>$c['calle']?:null,'municipio'=>$c['municipio']?:null,'n'=>0,'suma'=>0.0,'maximo'=>-INF,'ultima'=>''];
        $g['n']+=(int)$c['n'];$g['suma']+=(float)$c['media']*(int)$c['n'];$g['maximo']=max($g['maximo'],(float)$c['maximo']);
        if ($c['ultima']>$g['ultima']) $g=array_merge($g,['ultima'=>$c['ultima'],'valor'=>(float)$c['ultimo_valor'],'unidad'=>$c['unidad'],'medio'=>(float)$c['umbral_medio'],'alto'=>(float)$c['umbral_alto']]);
        $groups[$key]=$g;
    }
    $rows=array_map(function(array $g) use ($simulated): array {
        $mean=$g['suma']/$g['n'];
        return ['zona'=>$g['zona'],'calle'=>$g['calle'],'municipio'=>$g['municipio'],'valor'=>round($g['valor'],1),'unidad'=>$g['unidad'],'fecha'=>str_replace(' ','T',substr($g['ultima'],0,19)).'Z',
            'media'=>round($mean,1),'maximo'=>round($g['maximo'],1),'mediciones'=>$g['n'],'nivel'=>asistente_nivel($mean,$g['medio'],$g['alto']),'nivelMaximo'=>asistente_nivel($g['maximo'],$g['medio'],$g['alto']),
            'origen'=>$simulated?'simulado':'real','estado'=>'valida'];
    },array_values($groups));
    usort($rows,fn($a,$b)=>$b['media']<=>$a['media']);
    return array_slice($rows,0,8);
}
/**
 * Diseño lógico: measurements: [Text] --> asistente_nombres() --> Text
 * Descripción: Lugares de las filas, con las calles agrupadas por zona: «Carrer A y Carrer B (Playa)».
 */
function asistente_nombres(array $measurements): string {
    $zones=[];
    foreach ($measurements as $m) {$zones[$m['zona']]??=[];if ($m['calle']!==null) $zones[$m['zona']][]=$m['calle'];}
    $join=function(array $items): string {$last=array_pop($items);return $items?implode(', ',$items).' y '.$last:$last;};
    return implode(', ',array_map(fn($zone,$streets)=>$streets?$join($streets).' ('.$zone.')':$zone,array_keys($zones),$zones));
}
/**
 * Diseño lógico: measurements: [Text], avoid: B, label: B --> asistente_resumen() --> Text
 * Descripción: Conclusión calculada por el servidor. La IA no la reescribe: un modelo pequeño cambia el sentido de los consejos.
 */
function asistente_resumen(array $measurements,bool $avoid,bool $label=true): string {
    $names=fn(string $level)=>asistente_nombres(array_filter($measurements,fn($m)=>$m['nivel']===$level));
    $high=$names('alto');$medium=$names('moderado');$low=$names('bajo');$text=[];
    if ($avoid) {
        if ($high!=='') $text[]='Mejor evita: '.$high.', con ozono alto.';
        if ($medium!=='') $text[]='Con precaución: '.$medium.', con ozono moderado.';
        if ($low!=='') $text[]='Sin problema por ozono: '.$low.', con nivel bajo.';
        if ($high==='' && $medium==='') $text[]='De lo medido, no hay ningún sitio que evitar.';
        $text[]='Del resto de calles no hay mediciones.';
    } else {
        foreach (['alto'=>$high,'moderado'=>$medium,'bajo'=>$low] as $level=>$list) if ($list!=='') $text[]='El ozono medio es '.$level.' en '.$list.'.';
        if (array_filter($measurements,fn($m)=>$m['nivelMaximo']==='alto' && $m['nivel']!=='alto')) $text[]='Ha habido algún pico alto.';
    }
    if ($label && $measurements[0]['origen']==='simulado') $text[]='Son datos simulados.';
    $latest=max(array_column($measurements,'fecha'));
    if (strtotime($latest)<time()-86400) $text[]='No hay mediciones de las últimas horas: las más recientes de esta consulta son del '.(new DateTimeImmutable($latest))->setTimezone(new DateTimeZone('Europe/Madrid'))->format('d/m/Y').'.';
    return implode(' ',$text);
}
/**
 * Diseño lógico: authorization: Text --> asistente_zonas() --> [Text]
 * Descripción: Zonas con mediciones que puede ver esta persona; avisa de las que solo tienen datos simulados.
 */
function asistente_zonas(array $authorization): array {
    $zones=[];
    foreach ([false,true] as $simulated) foreach (AeriqRepository::assistantCells($simulated,null,null,$authorization) as $c) $zones[$c['zona']]??=$c['zona'].($simulated?' (datos simulados)':'');
    return array_slice(array_values($zones),0,10);
}
