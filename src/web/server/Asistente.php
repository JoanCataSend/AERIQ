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
require_once __DIR__.'/../communication/Meteo.php';
require_once __DIR__.'/AsistenteGuias.php';
require_once __DIR__.'/AsistenteEjemplos.php';

// Lo único que el asistente sabe del proyecto. Si cambia el producto, se cambia aquí.
const ASISTENTE_CONOCIMIENTO=<<<'TXT'
- AERIQ es una plataforma para medir el ozono (O3) del aire en cualquier lugar. La desarrolla Código Norte. Es un prototipo universitario.
- El sensor AERIQ es portátil y cabe en un llavero. Lleva un sensor de ozono SPEC ULPSM-O3, una placa SparkFun Pro nRF52840 Mini y una batería LiPo de 500 mAh. Mide ozono en ppb (partes por mil millones) y la temperatura del módulo en grados. No mide CO2, partículas ni otros gases.
- Cómo funciona: el sensor emite por Bluetooth, la app Android recibe las mediciones y las envía al servidor, y se ven en el mapa web.
- El mapa público y la app son gratis y no necesitan cuenta. Verde es nivel bajo, naranja moderado y rojo alto. Una zona sin color no tiene datos: no significa que el aire esté limpio.
- Niveles de referencia: bajo por debajo de 60 ppb, moderado desde 60 ppb y alto desde 100 ppb. Cada campaña puede ajustar los suyos. No son límites legales.
- Código Norte vende kits (sensores y cuentas de la app) a ayuntamientos, empresas y otras organizaciones, y hace estudios ambientales por encargo. También asesora. No vende a particulares. No hay precios publicados: se pide presupuesto en la página «Solicitar presupuesto».
- Las cuentas las crea el administrador de cada organización; no hay registro público.
- Las mediciones son orientativas y no sustituyen a las estaciones oficiales.
- El ozono a nivel del suelo se forma con sol y calor a partir de otros contaminantes, y suele ser más alto a mediodía y por la tarde. Puede irritar ojos, garganta y pulmones; afecta más a niños, mayores y personas con asma. Si el nivel es alto conviene evitar el ejercicio intenso al aire libre. Para dudas de salud, hay que consultar a un médico.
TXT;
const ASISTENTE_ACCIONES=['estado_aire','calles_a_evitar','listar_zonas','informacion','tutorial','tiempo','fuera_de_tema'];
// Consejos fijos por nivel: los escribe el equipo, no la IA. Son generales y no sustituyen a un médico.
const ASISTENTE_CONSEJOS=[
    'bajo'=>'Puedes pasear o hacer deporte al aire libre con normalidad.',
    'moderado'=>'Si eres sensible al ozono (asma, niños o personas mayores), evita los esfuerzos fuertes al aire libre en las horas de más sol, de mediodía a media tarde.',
    'alto'=>'Mejor evita el ejercicio intenso al aire libre, sobre todo de mediodía a media tarde; a primera hora y al anochecer suele haber menos ozono. Si notas molestias en los ojos, la garganta o al respirar, consulta a un médico.',
];
// Hasta dónde se buscan mediciones alrededor del lugar preguntado, en metros.
const ASISTENTE_RADIO=5000;
const ASISTENTE_PERIODOS=['sin_indicar','hoy','ayer','ultimos_7_dias','ultimos_30_dias','todo','fechas','manana'];

// ================================================================
// BLOQUE · Punto de entrada del asistente
// Este bloque: recibe la pregunta, comprueba qué datos puede ver quien pregunta y devuelve la
// respuesta ya redactada.
// ================================================================
// ----------------------------------------------------------------
//
// access: None | Acceso, data: Datos --> aeriq_assistant() --> Datos
//
// Responde una pregunta. Devuelve texto, mediciones usadas y si hace falta que la persona aclare algo.
//
// ----------------------------------------------------------------
function aeriq_assistant(?array $access,array $data): array {
    [$message,$history]=asistente_entrada($data);
    $authorization=asistente_permisos($access);
    $answer=fn(string $reply,array $extra=[])=>$extra+['reply'=>$reply,'measurements'=>[],'needsClarification'=>false,'scope'=>$authorization?'organizacion':'publico'];
    $intent=asistente_seguimiento(asistente_interpretar($message,$history),$message,$history);
    if ($intent['accion']==='fuera_de_tema') return $answer('Eso se me escapa: yo te puedo ayudar con el ozono y la calidad del aire, el tiempo que hace y cómo usar AERIQ. Por ejemplo, pregúntame cómo está el aire en tu pueblo, si va a llover mañana o cómo añadir un sensor.');
    if ($intent['accion']==='informacion') return $answer(asistente_informar($message,$history));
    if ($intent['accion']==='tutorial') return $answer(asistente_tutorial($message,$history,$access));

    $geocoder=new Geocoder(__DIR__.'/.calles-cache.json',25,8,(bool)(ollama_config()['calles']??true));
    $done=function(string $reply,array $extra=[]) use ($answer,$geocoder) {$geocoder->save();return $answer($reply,$extra);};
    if ($intent['accion']==='tiempo') {
        [$reply,$clarify]=asistente_tiempo(asistente_completar($intent,$message,$history),$message,$authorization,$geocoder);
        return $done($reply,['needsClarification'=>$clarify]);
    }
    if ($intent['accion']==='listar_zonas') {
        $towns=asistente_pueblos($authorization,$geocoder);
        return $done($towns?'Hay mediciones de ozono en: '.implode(', ',$towns).'. ¿De cuál quieres saber más?':'Todavía no hay ninguna medición que pueda enseñarte.');
    }
    // «Mañana» como día, no «por la mañana» ni «esta mañana».
    if (preg_match('/(?<!la )(?<!esta )\bmañana\b|\bpr[oó]xim[oa]s?\b|\bque viene\b/iu',$message)) return $answer('No hago previsiones: solo puedo contarte lo que ya se ha medido. Pregúntame cómo está el aire ahora o cómo ha estado estos días.');
    $intent=asistente_completar($intent,$message,$history);
    if (!asistente_palabras($intent['lugar'])) {
        $towns=asistente_pueblos($authorization,$geocoder);
        return $done($towns?'¿De qué pueblo, barrio o calle quieres saberlo? Tengo mediciones en: '.implode(', ',$towns).'.':'Todavía no hay ninguna medición que pueda enseñarte.',['needsClarification'=>(bool)$towns]);
    }
    $window=asistente_periodo($intent);
    if ($window===null) return $answer('¿De qué fechas quieres saberlo? Puedes decirme, por ejemplo, hoy, ayer, los últimos 7 días o del 1 al 5 de diciembre.',['needsClarification'=>true]);
    $result=asistente_buscar($intent['lugar'],$window,$authorization,$geocoder);
    $place=$result['lugar']['nombre']??$intent['lugar'];$when=$window['texto']!==''?' '.$window['texto']:'';
    if ($result['estado']==='sin_mapa') return $done('Ahora mismo no puedo buscar «'.$intent['lugar'].'» en el mapa. Inténtalo de nuevo en un momento.');
    if ($result['estado']==='no_existe') return $done('No encuentro «'.$intent['lugar'].'» en el mapa. Prueba con el nombre de un pueblo, un barrio o una calle.');
    if ($result['estado']==='nada') {
        $closest=$result['masCercana'];
        return $done('No hay mediciones en '.$place.' ni a menos de '.asistente_distancia(ASISTENTE_RADIO).$when.', así que no puedo decirte cómo está el aire allí. No tener datos no significa que esté limpio.'
            .($closest?' La medición más cercana está a unos '.asistente_distancia($closest['distancia']).($closest['pueblo']!==''?', en '.$closest['pueblo']:'').'.':''));
    }
    // Se describen todas: primero las reales y, aparte y avisando, las simuladas.
    $avoid=$intent['accion']==='calles_a_evitar';$real=asistente_resumir($result['real'],false);$simulated=asistente_resumir($result['simulado'],true);
    $summary=$real?asistente_resumen($real,$avoid):asistente_resumen($simulated,$avoid);
    if ($result['estado']==='cerca') $summary='En '.$place.' no hay mediciones'.$when.', pero a unos '.asistente_distancia($result['distancia']).' sí. '.$summary;
    elseif ($when!=='') $summary='Con las mediciones'.$when.': '.lcfirst($summary);
    if ($real && $simulated) $summary.=' Además hay datos simulados, que no son mediciones reales: '.lcfirst(asistente_resumen($simulated,$avoid,false));
    $summary.=' '.ASISTENTE_CONSEJOS[asistente_peor(array_merge($real,$simulated))];
    // La IA lo cuenta con naturalidad a partir de los mismos datos; si se inventa algo, se queda el resumen del servidor.
    $facts=asistente_hechos($result,$place,$window,$real,$simulated,$avoid);
    return $done(asistente_redactar($message,$facts,$summary,(bool)$simulated),['measurements'=>array_merge($real,$simulated)]);
}
// ----------------------------------------------------------------
//
// data: Datos --> asistente_entrada() --> Datos | Error{ msg: Text }
//
// Valida la petición. El historial solo da contexto a la IA: nunca decide permisos ni datos.
//
// ----------------------------------------------------------------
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
// ----------------------------------------------------------------
//
// access: None | Acceso --> asistente_permisos() --> Datos
//
// Mismo reparto que el mapa de la organización; vacío significa solo datos publicados.
//
// ----------------------------------------------------------------
function asistente_permisos(?array $access): array {
    if ($access===null || !aeriq_can($access,'mapa.organizacion')) return [];
    $authorization=['organizationId'=>aeriq_org($access),'campaignId'=>aeriq_campaign($access)];
    if (!aeriq_can($access,'informes.ver')) $authorization['workerId']=(int)$access['usuario_id'];
    return $authorization;
}

// ================================================================
// BLOQUE · Interpretación de la pregunta
// Este bloque: pide a la IA que convierta la pregunta en una consulta estructurada (lugar, periodo,
// magnitud) y la completa con valores por defecto.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: accede a la red, escribe en el registro de errores
// message: Text, history: [ Datos ] --> asistente_interpretar() --> Datos | Error{ msg: Text }
//
// La IA elige una de las consultas permitidas y extrae lugar y periodo; no escribe SQL. Del historial
// solo se usan las preguntas.
//
// ----------------------------------------------------------------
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
- informacion: saludos, qué es AERIQ, el sensor AERIQ y sus piezas, la app, precios, kits, qué es el ozono o sus efectos en general.
- tutorial: cómo se hace algo en la web o en la app de AERIQ: añadir o asignar un sensor, añadir operadores, crear campañas, publicar en el mapa, informes, CSV, medir, mensajes, contraseña, pedir un kit.
- tiempo: el tiempo meteorológico de un lugar: temperatura, lluvia, viento, nubes, sol, calor, frío, hoy o los próximos días.
- fuera_de_tema: cualquier otra cosa.
lugar: la calle, zona o población, tal como la escribe la persona. Si no la dice en la pregunta, usa la última de las preguntas anteriores. Si no hay ninguna, deja "".
periodo: hoy (solo si dice hoy), ayer, manana (mañana o pasado mañana, solo para el tiempo), ultimos_7_dias (últimos días, esta semana), ultimos_30_dias (este mes), todo (siempre, histórico), fechas (días concretos) o sin_indicar (ahora, o no lo dice).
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
"¿Cómo añado un sensor nuevo?" -> {"accion":"tutorial","lugar":"","periodo":"sin_indicar","desde":"","hasta":""}
"como saco un informe en pdf" -> {"accion":"tutorial","lugar":"","periodo":"sin_indicar","desde":"","hasta":""}
"¿Qué tiempo hace en Gandia?" -> {"accion":"tiempo","lugar":"Gandia","periodo":"sin_indicar","desde":"","hasta":""}
"¿Va a llover mañana en Oliva?" -> {"accion":"tiempo","lugar":"Oliva","periodo":"manana","desde":"","hasta":""}
"Preguntas anteriores: - ¿Qué tiempo hace en Gandia? Pregunta: ¿y en Dénia?" -> {"accion":"tiempo","lugar":"Dénia","periodo":"sin_indicar","desde":"","hasta":""}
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
// ----------------------------------------------------------------
//
// intent: Datos, message: Text, history: [ Datos ] --> asistente_completar() --> Datos
//
// Corrige lo que más falla en un modelo pequeño: el lugar que no extrae, el de la pregunta anterior y
// los días de la semana.
//
// ----------------------------------------------------------------
function asistente_completar(array $intent,string $message,array $history): array {
    if (!asistente_palabras($intent['lugar'])) {
        // «¿Y ayer?»: vale el último lugar del que se habló.
        $previous=array_column(array_filter($history,fn($h)=>$h['role']==='user'),'content');
        foreach ([$message,...array_reverse($previous)] as $text) {
            $intent['lugar']=asistente_lugar($text);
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
// ----------------------------------------------------------------
//
// text: Text --> asistente_lugar() --> Text
//
// Lo que va detrás de «en» o «por» si no es un momento («por la tarde»). Vacío si no hay ninguno.
//
// ----------------------------------------------------------------
function asistente_lugar(string $text): string {
    if (!preg_match('/\b(?:en|por)\s+([^¿?¡!.,;]+)/iu',$text,$m)) return '';
    $times=['ahora','ayer','bici','casa','dia','dias','dos','estos','favor','fin','finde','general','hay','hoy','manana','mediciones','mes','momento','noche','que','semana','tarde','tres','ultima','ultimas','ultimo','ultimos','domingo','lunes','martes','miercoles','jueves','viernes','sabado'];
    $words=asistente_palabras($m[1]);$place=array_filter(array_diff($words,$times),fn($w)=>!ctype_digit((string)$w));
    return count($place)===count($words)?trim($m[1]):implode(' ',$place);
}
// ----------------------------------------------------------------
//
// # effects: accede a la red
// message: Text, history: [ Datos ] --> asistente_informar() --> Text
//
// Preguntas generales, contestadas solo con ASISTENTE_CONOCIMIENTO.
//
// ----------------------------------------------------------------
function asistente_informar(string $message,array $history): string {
    $reply=asistente_limpiar(ollama_chat([['role'=>'system','content'=>"Eres el asistente de AERIQ. Responde en español, de forma cercana y natural, como una persona del equipo que conoce bien el proyecto, en un máximo de 4 frases y sin Markdown. Usa solo esta información; si la respuesta no está aquí, dilo con sencillez. No digas cómo está el aire en ningún lugar.\n".ASISTENTE_CONOCIMIENTO."\nAsí nos gusta hablar (solo el estilo; sus datos no valen para esta respuesta):\n".ASISTENTE_EJEMPLOS],...$history,['role'=>'user','content'=>$message]]));
    return $reply!=='' && asistente_cifras_validas($reply,ASISTENTE_CONOCIMIENTO)?$reply:'No tengo ese dato. Puedo contarte qué es AERIQ, cómo funciona el sensor, qué ofrece Código Norte o cómo está el ozono en las zonas medidas.';
}
// ----------------------------------------------------------------
//
// reply: Text, source: Text --> asistente_cifras_validas() --> B
//
// Falso si la respuesta contiene algún número que no aparece en la fuente: la IA se lo ha inventado.
//
// ----------------------------------------------------------------
function asistente_cifras_validas(string $reply,string $source): bool {
    $numbers=function(string $text): array {preg_match_all('/\d+(?:[.,]\d+)?/',$text,$m);return array_map(fn($n)=>(string)(0+str_replace(',','.',$n)),$m[0]);};
    return !array_diff($numbers($reply),$numbers($source));
}
// ----------------------------------------------------------------
//
// text: Text --> asistente_palabras() --> Datos
//
// Palabras útiles de un lugar, sin acentos, artículos ni «calle» o «zona».
//
// ----------------------------------------------------------------
function asistente_palabras(string $text): array {
    $text=strtr(mb_strtolower($text,'UTF-8'),['á'=>'a','à'=>'a','é'=>'e','è'=>'e','í'=>'i','ï'=>'i','ó'=>'o','ò'=>'o','ú'=>'u','ü'=>'u','ñ'=>'n','ç'=>'c','·'=>'']);
    $words=preg_split('/[^a-z0-9]+/',$text,-1,PREG_SPLIT_NO_EMPTY);
    $same=['platja'=>'playa','universidad'=>'campus','universitat'=>'campus','uni'=>'campus'];
    $ignored=['a','al','aqui','avenida','avinguda','calle','calles','carrer','cerca','ciudad','d','de','del','el','els','en','esta','este','l','la','las','les','los','mi','paseo','passeig','plaza','placa','poblacion','por','pueblo','un','una','y','zona','zonas'];
    return array_values(array_diff(array_map(fn($w)=>$same[$w]??$w,$words),$ignored));
}
// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// intent: Datos --> asistente_periodo() --> None | Datos
//
// Convierte el periodo (días de España) a fechas UTC. Null si las fechas no son válidas.
//
// ----------------------------------------------------------------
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

// ================================================================
// BLOQUE · Búsqueda de mediciones
// Este bloque: busca en la base de datos las lecturas que pide la consulta (por lugar, coordenadas o
// zona) y las resume.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, accede a la red
// place: Text, window: Datos, authorization: Autorizacion, geocoder: Geocoder --> asistente_buscar() --> Datos
//
// Sitúa el lugar en el mapa (OpenStreetMap) y busca en la base las mediciones por coordenadas: las de
// dentro del lugar.
//
// ----------------------------------------------------------------
function asistente_buscar(string $place,array $window,array $authorization,Geocoder $geocoder): array {
    // Todo lo que puede ver esta persona, para dar preferencia a los lugares de esa zona y para la medición más cercana.
    $all=array_merge(AeriqRepository::assistantCells(false,null,null,$authorization),AeriqRepository::assistantCells(true,null,null,$authorization));
    $located=array_values(array_filter($all,fn($c)=>$c['lat']!==null));
    $spot=$geocoder->lugar($place,asistente_zona_datos($authorization));
    if ($spot===null) return ['estado'=>'sin_mapa'];
    if (!$spot) return ['estado'=>'no_existe'];
    // Recuadro del lugar ampliado 5 km: lo de fuera no puede estar a menos de 5 km.
    [$latMin,$latMax,$lonMin,$lonMax]=$spot['caja'];$perLon=111320*cos(deg2rad($spot['lat']));$dLat=ASISTENTE_RADIO/111320;$dLon=ASISTENTE_RADIO/$perLon;
    $box=[$latMin-$dLat,$latMax+$dLat,$lonMin-$dLon,$lonMax+$dLon];
    // Sin contorno (una calle, una playa), «dentro» es a menos de la mitad de su recuadro: entre 150 m y 1 km.
    $inner=$spot['poligonos']?0:max(150,min(1000,hypot(($latMax-$latMin)*111320,($lonMax-$lonMin)*$perLon)/2));
    $find=function(bool $simulated,?string $from,?string $to) use ($spot,$box,$inner,$authorization): array {
        $found=['dentro'=>[],'cerca'=>[]];
        foreach (AeriqRepository::assistantCells($simulated,$from,$to,$authorization,$box) as $c) {
            if ($c['lat']===null) continue;
            $c['distancia']=max(0,Geocoder::distancia($spot,(float)$c['lat'],(float)$c['lon'])-$inner);
            if ($c['distancia']<=0) $found['dentro'][]=$c; elseif ($c['distancia']<=ASISTENTE_RADIO) $found['cerca'][]=$c;
        }
        return $found;
    };
    $found=[0=>$find(false,$window['desde'],$window['hasta']),1=>$find(true,$window['desde'],$window['hasta'])];
    // Si algo cae dentro del lugar, solo cuenta lo de dentro; si no, lo de alrededor.
    $tier=$found[0]['dentro'] || $found[1]['dentro']?'dentro':'cerca';
    $result=['estado'=>$tier,'lugar'=>$spot,'real'=>$found[0][$tier],'simulado'=>$found[1][$tier]];
    if (!empty($window['reciente'])) foreach ([0,1] as $simulated) {
        // Sin periodo: el último día medido de lo encontrado.
        $cells=$result[$simulated?'simulado':'real'];
        if (!$cells) continue;
        $from=(new DateTimeImmutable(max(array_column($cells,'ultima')),new DateTimeZone('UTC')))->modify('-24 hours')->format('Y-m-d H:i:s');
        $result[$simulated?'simulado':'real']=$find((bool)$simulated,$from,null)[$tier];
    }
    if (!$result['real'] && !$result['simulado']) {
        // Nada en 5 km: se dice cuál es la medición más cercana de todas y en qué pueblo está.
        $closest=null;
        foreach ($located as $c) {$d=Geocoder::distancia($spot,(float)$c['lat'],(float)$c['lon']);if (!$closest || $d<$closest['distancia']) $closest=$c+['distancia'=>$d];}
        $town=$closest && (int)$closest['publicar']?(string)$geocoder->municipio((float)$closest['lat'],(float)$closest['lon']):'';
        return ['estado'=>'nada','lugar'=>$spot,'masCercana'=>$closest?['distancia'=>$closest['distancia'],'pueblo'=>$town]:null];
    }
    if ($tier==='dentro') {
        foreach (['real','simulado'] as $k) foreach ($result[$k] as &$c) {
            $c=['zona'=>$spot['nombre'],'municipio'=>$spot['nombre'],'calle'=>'','barrio'=>'']+$c;
            // La calle solo se busca para lo publicado: las coordenadas privadas no salen del servidor.
            if ((int)$c['publicar']) $c=array_merge($c,array_intersect_key($geocoder->place((float)$c['lat'],(float)$c['lon'])??[],['calle'=>1,'barrio'=>1]));
        }
        unset($c);
        return $result;
    }
    $result['distancia']=min(array_column(array_merge($result['real'],$result['simulado']),'distancia'));
    // Se nombran juntas para que unas puedan tomar el pueblo de las otras si están al lado.
    $named=asistente_nombrar(array_merge($result['real'],$result['simulado']),$geocoder);
    $result['real']=array_slice($named,0,count($result['real']));$result['simulado']=array_slice($named,count($result['real']));
    return $result;
}
// ----------------------------------------------------------------
//
// cells: [ Fila ], geocoder: Geocoder --> asistente_nombrar() --> Datos
//
// Pone a cada punto el pueblo de sus coordenadas, nunca el nombre de su zona. Los que aún no tienen
// pueblo consultado.
//
// ----------------------------------------------------------------
function asistente_nombrar(array $cells,Geocoder $geocoder): array {
    foreach ($cells as &$c) {
        $town=(int)$c['publicar']?(string)$geocoder->municipio((float)$c['lat'],(float)$c['lon']):'';
        $c=['zona'=>$town,'municipio'=>$town,'calle'=>'','barrio'=>'']+$c;
    }
    unset($c);
    $named=array_values(array_filter($cells,fn($c)=>$c['municipio']!==''));
    foreach ($cells as &$c) if ($c['municipio']==='') {
        foreach ($named as $n) if (hypot(((float)$c['lat']-(float)$n['lat'])*111320,((float)$c['lon']-(float)$n['lon'])*111320*cos(deg2rad((float)$c['lat'])))<=1500) {$c['zona']=$c['municipio']=$n['municipio'];break;}
        if ($c['zona']==='') $c['zona']='otros puntos cercanos';
    }
    unset($c);
    return $cells;
}
// ----------------------------------------------------------------
//
// meters: R --> asistente_distancia() --> Text
//
// Distancia legible: «600 m» o «3,4 km».
//
// ----------------------------------------------------------------
function asistente_distancia(float $meters): string {
    if ($meters<1000) return (round($meters/100)*100).' m';
    return $meters<10000?str_replace('.',',',(string)round($meters/1000,1)).' km':number_format($meters/1000,0,',','.').' km';
}
// ----------------------------------------------------------------
//
// value: R, medium: R, high: R --> asistente_nivel() --> Text
//
// Nivel de ozono según los umbrales de la campaña.
//
// ----------------------------------------------------------------
function asistente_nivel(float $value,float $medium,float $high): string { return $value>=$high?'alto':($value>=$medium?'moderado':'bajo'); }
// ----------------------------------------------------------------
//
// cells: [ Fila ], simulated: B --> asistente_resumir() --> Datos
//
// Una fila por calle (o por zona si no se conoce la calle), de mayor a menor ozono medio.
//
// ----------------------------------------------------------------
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
            'umbralMedio'=>round($g['medio'],1),'umbralAlto'=>round($g['alto'],1),
            'origen'=>$simulated?'simulado':'real','estado'=>'valida'];
    },array_values($groups));
    usort($rows,fn($a,$b)=>$b['media']<=>$a['media']);
    return array_slice($rows,0,8);
}
// ----------------------------------------------------------------
//
// measurements: [ Fila ] --> asistente_nombres() --> Text
//
// Lugares de las filas, con las calles agrupadas por zona: «Carrer A y Carrer B (Playa)».
//
// ----------------------------------------------------------------
function asistente_nombres(array $measurements): string {
    $zones=[];
    foreach ($measurements as $m) {$zones[$m['zona']]??=[];if ($m['calle']!==null) $zones[$m['zona']][]=$m['calle'];}
    $join=function(array $items): string {$last=array_pop($items);return $items?implode(', ',$items).' y '.$last:$last;};
    return implode(', ',array_map(fn($zone,$streets)=>$streets?$join($streets).' ('.$zone.')':$zone,array_keys($zones),$zones));
}
// ----------------------------------------------------------------
//
// measurements: [ Fila ], avoid: B, label: B --> asistente_resumen() --> Text
//
// Conclusión calculada por el servidor. La IA no la reescribe: un modelo pequeño cambia el sentido de
// los consejos.
//
// ----------------------------------------------------------------
function asistente_resumen(array $measurements,bool $avoid,bool $label=true): string {
    $names=fn(string $level)=>asistente_nombres(array_filter($measurements,fn($m)=>$m['nivel']===$level));
    $high=$names('alto');$medium=$names('moderado');$low=$names('bajo');$text=[];
    if ($avoid) {
        $listed=fn(string $level)=>implode(', ',array_map(fn($m)=>asistente_nombres([$m]).' ('.asistente_numero($m['media']).' '.$m['unidad'].' de media)',array_values(array_filter($measurements,fn($m)=>$m['nivel']===$level))));
        if ($high!=='') $text[]='Mejor evita: '.$listed('alto').', con ozono alto.';
        if ($medium!=='') $text[]='Con precaución: '.$listed('moderado').', con ozono moderado.';
        if ($low!=='') $text[]='Sin problema por ozono: '.$listed('bajo').', con nivel bajo.';
        $text[]=asistente_umbrales($measurements);
        if ($high==='' && $medium==='') $text[]='De lo medido, no hay ningún sitio que evitar.';
        $text[]='Del resto de calles no hay mediciones.';
    } else {
        foreach (array_slice($measurements,0,4) as $m) $text[]='En '.asistente_nombres([$m]).' la media de ozono ha sido de '.asistente_numero($m['media']).' '.$m['unidad'].' (máximo '.asistente_numero($m['maximo']).'), un nivel '.$m['nivel'].'.';
        if (count($measurements)>4) $text[]='Hay '.(count($measurements)-4).' puntos más con mediciones.';
        $text[]=asistente_umbrales($measurements);
        if (array_filter($measurements,fn($m)=>$m['nivelMaximo']==='alto' && $m['nivel']!=='alto')) $text[]='Ha habido algún pico alto.';
    }
    if ($label && $measurements[0]['origen']==='simulado') $text[]='Son datos simulados.';
    $latest=max(array_column($measurements,'fecha'));
    if (strtotime($latest)<time()-86400) $text[]='No hay mediciones de las últimas horas: las más recientes de esta consulta son del '.(new DateTimeImmutable($latest))->setTimezone(new DateTimeZone('Europe/Madrid'))->format('d/m/Y').'.';
    return implode(' ',$text);
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// authorization: Autorizacion, geocoder: Geocoder --> asistente_pueblos() --> Datos
//
// Pueblos donde hay mediciones que puede ver esta persona, según sus coordenadas; avisa de los que
// solo tienen.
//
// ----------------------------------------------------------------
function asistente_pueblos(array $authorization,Geocoder $geocoder): array {
    $geocoder->permitir(5);$towns=[];$private=false;
    foreach ([false,true] as $simulated) {
        $cells=array_values(array_filter(AeriqRepository::assistantCells($simulated,null,null,$authorization),fn($c)=>$c['lat']!==null));
        $private=$private || (bool)array_filter($cells,fn($c)=>!(int)$c['publicar']);
        // Un punto por kilómetro basta para saber el pueblo.
        $seen=[];
        foreach ($cells as $c) if ((int)$c['publicar']) $seen[round((float)$c['lat'],2).','.round((float)$c['lon'],2)]??=$c;
        foreach (asistente_nombrar(array_values($seen),$geocoder) as $c) if ($c['municipio']!=='') $towns[$c['municipio']]??=$c['municipio'].($simulated?' (datos simulados)':'');
    }
    $list=array_slice(array_values($towns),0,10);
    if ($private) $list[]='mediciones privadas de tu organización';
    return $list;
}

// ================================================================
// BLOQUE · Preguntas de seguimiento y ayuda
// Este bloque: respuestas que no necesitan mediciones: seguimiento de la conversación, tutorial y
// guías.
// ================================================================
// ----------------------------------------------------------------
//
// intent: Datos, message: Text, history: [ Datos ] --> asistente_seguimiento() --> Datos
//
// «¿Y en Oliva?» después de hablar del aire o del tiempo es la misma pregunta en otro sitio, aunque la
// IA lo.
//
// ----------------------------------------------------------------
function asistente_seguimiento(array $intent,string $message,array $history): array {
    if (!in_array($intent['accion'],['fuera_de_tema','informacion'],true) || !preg_match('/^\W*(y|e|i)\s+/iu',$message)) return $intent;
    $replies=array_column(array_filter($history,fn($h)=>$h['role']==='assistant'),'content');
    $questions=array_column(array_filter($history,fn($h)=>$h['role']==='user'),'content');
    $last=end($replies)?:'';$asked=end($questions)?:'';
    if (preg_match('/Open-Meteo|°C|lluvia|temperatura/u',$last)) $action='tiempo';
    elseif (preg_match('/ppb|ozono|mediciones/iu',$last)) $action=preg_match('/evit/iu',$asked)?'calles_a_evitar':'estado_aire';
    else return $intent;
    return array_merge($intent,['accion'=>$action,'lugar'=>$intent['lugar']!==''?$intent['lugar']:asistente_lugar($message)]);
}
// ----------------------------------------------------------------
//
// # effects: accede a la red
// message: Text, history: [ Datos ], access: None | Acceso --> asistente_tutorial() --> Text
//
// Explica paso a paso cómo hacer algo, solo con ASISTENTE_GUIAS y teniendo en cuenta quién pregunta.
//
// ----------------------------------------------------------------
function asistente_tutorial(string $message,array $history,?array $access): string {
    $who=match (true) {
        $access===null=>'una persona sin cuenta (visitante). Si lo que pide necesita cuenta, explícale quién puede hacerlo y que las cuentas las crea el administrador de su organización.',
        aeriq_can($access,'campanas.gestionar')=>'el administrador principal de su organización.',
        aeriq_can($access,'equipo.gestionar')=>'un admin de campaña.',
        aeriq_can($access,'mediciones.registrar')=>'un operador. Si pide algo que hace el admin de campaña, díselo y explícale qué puede hacer él.',
        default=>'una cuenta sin permisos de organización.',
    };
    $reply=asistente_limpiar(ollama_chat([['role'=>'system','content'=>"Eres el asistente de AERIQ. Explica en español, de forma cercana y sin saludar, cómo hacer lo que te piden, paso a paso: una frase corta de entrada y luego los pasos numerados (1., 2., …), uno por línea, como máximo 8. Sin Markdown: nada de asteriscos ni almohadillas. Usa solo estas guías; si no cubren lo que piden, dilo y sugiere escribir a Código Norte desde «Solicitar presupuesto». Quien pregunta es $who\n\n".asistente_guias_para($message,$history)],...$history,['role'=>'user','content'=>$message]]));
    return $reply!=='' && asistente_cifras_validas($reply,ASISTENTE_GUIAS.ASISTENTE_CONOCIMIENTO.' 1 2 3 4 5 6 7 8')?$reply:'Ahora mismo no te lo sé explicar bien. Las guías de uso están en la web: el panel de tu organización se abre desde «Mi campaña» cuando inicias sesión. Si te atascas, escribe a Código Norte desde «Solicitar presupuesto».';
}
// ----------------------------------------------------------------
//
// message: Text, history: [ Datos ] --> asistente_guias_para() --> Text
//
// La introducción de las guías y las dos que más palabras comparten con la pregunta (todas si
// ninguna).
//
// ----------------------------------------------------------------
function asistente_guias_para(string $message,array $history): string {
    $sections=preg_split('/\n\s*\n/u',trim(ASISTENTE_GUIAS));$intro=array_shift($sections);
    $previous=array_column(array_filter($history,fn($h)=>$h['role']==='user'),'content');
    $stems=fn(string $text)=>array_unique(array_map(fn($w)=>mb_substr($w,0,5,'UTF-8'),array_filter(asistente_palabras($text),fn($w)=>mb_strlen($w,'UTF-8')>3)));
    $asked=$stems($message.' '.(end($previous)?:''));$scores=[];
    foreach ($sections as $i=>$section) $scores[$i]=count(array_intersect($asked,$stems(strtok($section,"\n"))))*3+count(array_intersect($asked,$stems($section)));
    arsort($scores);$best=array_slice(array_keys(array_filter($scores)),0,2);
    return $intro."\n\n".($best?implode("\n\n",array_map(fn($i)=>$sections[$i],$best)):implode("\n\n",$sections));
}
// ----------------------------------------------------------------
//
// # effects: accede a la red
// intent: Datos, message: Text, authorization: Autorizacion, geocoder: Geocoder --> asistente_tiempo() --> Datos
//
// Tiempo de un lugar con Open-Meteo: ahora, hoy, mañana o pasado mañana. Siempre dice de dónde sale el
// dato.
//
// ----------------------------------------------------------------
function asistente_tiempo(array $intent,string $message,array $authorization,Geocoder $geocoder): array {
    if (!asistente_palabras($intent['lugar'])) return ['¿De qué pueblo o ciudad quieres saber el tiempo?',true];
    $url=ollama_config()['tiempo']??'https://api.open-meteo.com/v1/forecast';
    $spot=$url?$geocoder->lugar($intent['lugar'],asistente_zona_datos($authorization)):null;
    if ($spot===[]) return ['No encuentro «'.$intent['lugar'].'» en el mapa. Prueba con el nombre de un pueblo o una ciudad.',false];
    $weather=$spot?meteo_consultar((float)$spot['lat'],(float)$spot['lon'],(string)$url):null;
    if (!$weather) return ['Ahora mismo no puedo consultar el tiempo. Inténtalo de nuevo en un momento.',false];
    $day=preg_match('/pasado\s+mañana/iu',$message)?2:($intent['periodo']==='manana' || preg_match('/(?<!la )(?<!esta )\bmañana\b/iu',$message)?1:0);
    $n=fn($v,string $unit)=>$v===null?'sin dato':asistente_numero((float)$v).' '.$unit;
    $d=$weather['dias'][$day]??$weather['dias'][0];$label=['hoy','mañana','pasado mañana'][$day];$now=$weather['ahora'];
    $facts=['Lugar: '.$spot['nombre'].'. Fuente: previsión de Open-Meteo; no lo miden los sensores de AERIQ.'];
    if ($day===0) $facts[]='Ahora ('.substr($now['hora'],11,5).'): '.$n($now['temperatura'],'°C').', sensación de '.$n($now['sensacion'],'°C').', '.$now['cielo'].', humedad del '.$n($now['humedad'],'%').', viento de '.$n($now['viento'],'km/h').'.';
    $facts[]=ucfirst($label).': '.$d['cielo'].', máxima de '.$n($d['maxima'],'°C').' y mínima de '.$n($d['minima'],'°C').', probabilidad de lluvia del '.$n($d['probLluvia'],'%').', lluvia prevista de '.$n($d['lluvia'],'mm').', índice UV máximo de '.$n($d['uv'],'').'.';
    if ((float)($d['uv']??0)>=6 && (float)($d['maxima']??0)>=25) $facts[]='Con mucho sol y calor el ozono suele subir de mediodía a media tarde.';
    $fallback=($day===0?'Ahora en '.$spot['nombre'].' hace '.$n($now['temperatura'],'°C').', '.$now['cielo'].'. ':'').'Para '.$label.' en '.$spot['nombre'].': '.$d['cielo'].', entre '.$n($d['minima'],'°C').' y '.$n($d['maxima'],'°C').', con un '.$n($d['probLluvia'],'%').' de probabilidad de lluvia. Es la previsión de Open-Meteo, no lo miden los sensores de AERIQ.';
    $reply=asistente_redactar($message,implode("\n",$facts),$fallback,false,'Di que es la previsión de Open-Meteo y no una medición de AERIQ. No hables de niveles de ozono salvo la frase sobre el sol si aparece.');
    return [str_contains($reply,'Open-Meteo')?$reply:$fallback,false];
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// authorization: Autorizacion --> asistente_zona_datos() --> None | Datos
//
// Recuadro de donde hay mediciones visibles (más 0,3°), para elegir entre lugares con el mismo nombre.
//
// ----------------------------------------------------------------
function asistente_zona_datos(array $authorization): ?array {
    $located=array_filter(array_merge(AeriqRepository::assistantCells(false,null,null,$authorization),AeriqRepository::assistantCells(true,null,null,$authorization)),fn($c)=>$c['lat']!==null);
    return $located?[min(array_column($located,'lon'))-0.3,max(array_column($located,'lat'))+0.3,max(array_column($located,'lon'))+0.3,min(array_column($located,'lat'))-0.3]:null;
}

// ================================================================
// BLOQUE · Redacción de la respuesta
// Este bloque: junta los hechos comprobados y pide a la IA que los redacte sin inventar cifras;
// después limpia el texto.
// ================================================================
// ----------------------------------------------------------------
//
// result: Datos, place: Text, window: Datos, real: Datos, simulated: Datos, avoid: B
//     -->
//         asistente_hechos()
//     <--
// Text
//
// Los datos calculados por el servidor, en frases, para que la IA los cuente. Es lo único que puede
// usar.
//
// ----------------------------------------------------------------
function asistente_hechos(array $result,string $place,array $window,array $real,array $simulated,bool $avoid): string {
    $facts=['Lugar preguntado: '.$place.'.'];
    $facts[]=$result['estado']==='cerca'?'Dentro de '.$place.' no hay mediciones; las más cercanas están a unos '.asistente_distancia($result['distancia']).' (se busca hasta 5 km).':'Las mediciones están dentro de '.$place.'.';
    $facts[]=$window['texto']!==''?'Periodo: mediciones '.$window['texto'].'.':'Periodo: las 24 horas anteriores a la última medición de la zona.';
    $line=fn(array $m)=>'- '.asistente_nombres([$m]).': media de '.asistente_numero($m['media']).' '.$m['unidad'].', máximo de '.asistente_numero($m['maximo']).' '.$m['unidad'].', '.$m['mediciones'].' lecturas, nivel '.$m['nivel']
        .' (umbrales de su campaña: moderado desde '.asistente_numero($m['umbralMedio']).' y alto desde '.asistente_numero($m['umbralAlto']).' '.$m['unidad'].'). Última lectura: '.asistente_numero($m['valor']).' '.$m['unidad'].' el '.asistente_fecha($m['fecha']).'.';
    if ($real) $facts[]="Mediciones reales:\n".implode("\n",array_map($line,$real));
    if ($simulated) $facts[]="Datos simulados (de prueba, NO son mediciones reales; hay que decirlo):\n".implode("\n",array_map($line,$simulated));
    if (array_filter(array_merge($real,$simulated),fn($m)=>$m['nivelMaximo']==='alto' && $m['nivel']!=='alto')) $facts[]='Ha habido algún pico de nivel alto.';
    $latest=max(array_column(array_merge($real,$simulated),'fecha'));
    if (strtotime($latest)<time()-86400) $facts[]='No hay mediciones de las últimas horas: las más recientes son del '.asistente_fecha($latest).'.';
    $worst=asistente_peor(array_merge($real,$simulated));
    $facts[]='Consejo (nivel '.$worst.'): '.ASISTENTE_CONSEJOS[$worst];
    if ($avoid) $facts[]='La persona pregunta qué calles o zonas evitar: di cuáles tienen más ozono y cuáles menos. Del resto de calles no hay mediciones.';
    $facts[]='Las mediciones son orientativas y no sustituyen a las estaciones oficiales.';
    return implode("\n",$facts);
}
// ----------------------------------------------------------------
//
// # effects: accede a la red, escribe en el registro de errores
// message: Text, facts: Text, fallback: Text, simulated: B, extra: Text --> asistente_redactar() --> Text
//
// La IA redacta la respuesta con los datos del servidor. Se descarta (y se usa el resumen del
// servidor) si pone.
//
// ----------------------------------------------------------------
function asistente_redactar(string $message,string $facts,string $fallback,bool $simulated,string $extra=''): string {
    try {
        $reply=asistente_limpiar(ollama_chat([['role'=>'system','content'=>"Eres el asistente de AERIQ, un mapa de ozono y calidad del aire. Contesta a la pregunta en español, de forma cercana y natural y sin saludar, como una persona que sabe del tema: entre 2 y 5 frases, sin Markdown ni listas. Usa SOLO los datos de abajo: no añadas cifras, distancias, lugares ni fechas que no estén. Da siempre la cifra con su unidad, el nivel y según qué umbrales. Incluye el consejo, con tus palabras si quieres. Si hay datos simulados, di claramente que son simulados y no mediciones reales. Si los datos no son recientes, dilo. No hagas previsiones del ozono. $extra\n\nAsí nos gusta hablar (solo el estilo; sus datos no valen para esta respuesta):\n".ASISTENTE_EJEMPLOS."\n\nDatos:\n".$facts],['role'=>'user','content'=>$message]]));
    } catch (AeriqError $e) {
        return $fallback;
    }
    // El nivel que la respuesta atribuye a un lugar («nivel alto», «ha estado bajo») tiene que ser uno de los calculados.
    $level='(alto|alta|moderado|moderada|bajo|baja)\b';
    preg_match_all('/\b(?:nivel|niveles)\s+(?:de\s+ozono\s+)?(?:es\s+|ha\s+sido\s+|fue\s+)?'.$level.'|\b(?:ha\s+estado|est[aá]|estuvo|era|es)\s+(?:muy\s+|bastante\s+|algo\s+)?'.$level.'/iu',$reply,$said);
    preg_match_all('/\bnivel (alto|moderado|bajo)\b/iu',$facts,$known);
    $levels=fn(array $words)=>array_unique(array_map(fn($w)=>rtrim(mb_strtolower($w,'UTF-8'),'ao'),array_filter($words)));
    $ok=$reply!=='' && mb_strlen($reply,'UTF-8')<=1200 && asistente_cifras_validas($reply,$facts) && !array_diff($levels(array_merge($said[1],$said[2])),$levels($known[1]))
        && (!$simulated || preg_match('/simulad/iu',$reply));
    if (!$ok) error_log('AERIQ asistente: redacción descartada '.mb_substr($reply,0,200,'UTF-8'));
    return $ok?$reply:$fallback;
}
// ----------------------------------------------------------------
//
// text: Text --> asistente_limpiar() --> Text
//
// Quita el Markdown que a veces añade la IA (negritas, títulos) y los espacios sobrantes.
//
// ----------------------------------------------------------------
function asistente_limpiar(string $text): string {
    return trim(preg_replace(['/\*\*|__|^#+\s*/mu','/[ \t]+\n/u','/\n{3,}/u'],['',"\n","\n\n"],$text));
}
// ----------------------------------------------------------------
//
// measurements: [ Fila ] --> asistente_peor() --> Text
//
// El peor nivel medio de las filas, para elegir el consejo.
//
// ----------------------------------------------------------------
function asistente_peor(array $measurements): string {
    $levels=array_column($measurements,'nivel');
    return in_array('alto',$levels,true)?'alto':(in_array('moderado',$levels,true)?'moderado':'bajo');
}
// ----------------------------------------------------------------
//
// measurements: [ Fila ] --> asistente_umbrales() --> Text
//
// Con qué umbrales se ha calculado el nivel. Son los de cada campaña, no límites legales.
//
// ----------------------------------------------------------------
function asistente_umbrales(array $measurements): string {
    $pairs=array_unique(array_map(fn($m)=>asistente_numero($m['umbralMedio']).'|'.asistente_numero($m['umbralAlto']).'|'.$m['unidad'],$measurements));
    if (count($pairs)>1) return 'Cada nivel se calcula con los umbrales de su campaña, que no son límites legales.';
    [$medium,$high,$unit]=explode('|',reset($pairs));
    return 'El nivel sale de los umbrales de su campaña: moderado desde '.$medium.' y alto desde '.$high.' '.$unit.' (no son límites legales).';
}
// ----------------------------------------------------------------
//
// value: R --> asistente_numero() --> Text
//
// Número con coma decimal y sin decimales sobrantes: «112», «95,4».
//
// ----------------------------------------------------------------
function asistente_numero(float $value): string { return str_replace('.',',',(string)round($value,1)); }
// ----------------------------------------------------------------
//
// iso: Text --> asistente_fecha() --> Text
//
// Fecha y hora de España, «05/12/2026 a las 13:31».
//
// ----------------------------------------------------------------
function asistente_fecha(string $iso): string {
    return (new DateTimeImmutable($iso))->setTimezone(new DateTimeZone('Europe/Madrid'))->format('d/m/Y \a \l\a\s H:i');
}
