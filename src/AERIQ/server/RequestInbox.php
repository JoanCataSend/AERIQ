<?php
/*
 * Fichero: RequestInbox.php
 * Autor: Codigo Norte
 * Descripción: Lee el buzón de Código Norte (IMAP) y pasa al chat de cada solicitud las respuestas que el
 *              solicitante envía por correo.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

/*
 * Cuando el solicitante pulsa «Responder» en un correo de AERIQ, su respuesta llega al buzón de Código Norte
 * (Reply-To). Este módulo entra en ese buzón por IMAP con la misma cuenta de server/SMTPConfig.php y, para cada
 * correo cuyo asunto lleva «Solicitud #N» y cuyo remitente es el correo de esa solicitud, guarda el texto nuevo
 * (sin la parte citada) como mensaje del solicitante. No marca nada como leído ni borra correos: cada correo se
 * guarda una sola vez gracias a su Message-ID (solicitud_respuestas.id_correo, único).
 *
 * Se ejecuta solo, como mucho una vez por minuto, cuando el admin principal abre o tiene abierta la bandeja de
 * solicitudes. Si no hay SMTPConfig.php o el buzón no responde, no pasa nada: la web sigue igual.
 *
 * Claves opcionales en SMTPConfig.php: 'imap_host' (por defecto imap.gmail.com), 'imap_port' (993),
 * 'imap_encryption' ('ssl' o 'none').
 */

const AERIQ_INBOX_EVERY = 60;      // segundos entre lecturas del buzón
const AERIQ_INBOX_DAYS = 30;       // solo se miran los correos de los últimos días
const AERIQ_INBOX_MAX = 40;        // correos como mucho por lectura

// ----------------------------------------------------------------
//
// # effects: lee la base de datos, escribe archivos
// force: B --> aeriq_request_inbox_sync() --> Datos
//
// Lee el buzón (si toca) y guarda en el chat las respuestas por correo de los solicitantes.
//
// ----------------------------------------------------------------
function aeriq_request_inbox_sync(bool $force=false): array {
    $file=__DIR__.'/SMTPConfig.php';
    if (!is_file($file)) return ['ok'=>false,'error'=>'Falta server/SMTPConfig.php: sin él no se puede leer el buzón de Código Norte.'];
    $cfg=require $file;
    if (!is_array($cfg) || empty($cfg['username']) || empty($cfg['password'])) return ['ok'=>false,'error'=>'SMTPConfig.php no tiene usuario o contraseña.'];
    // Estado de la última lectura, fuera de la web (carpeta temporal del servidor).
    $tmp=is_writable(sys_get_temp_dir())?sys_get_temp_dir():(string)(ini_get('upload_tmp_dir')?:session_save_path());
    $stamp=rtrim($tmp,'/').'/aeriq-buzon-'.md5(__DIR__.'|'.$cfg['username']).'.json';
    $last=is_file($stamp)?(json_decode((string)@file_get_contents($stamp),true)?:[]):[];
    $wait=empty($last['ok'])?240:AERIQ_INBOX_EVERY;                 // tras un fallo, se reintenta a los 4 minutos
    if (!$force && $last && time()-(int)($last['ts']??0)<$wait) return $last;
    $status=['ok'=>false,'ts'=>time(),'revisado_en'=>gmdate('Y-m-d H:i:s'),'cuenta'=>(string)$cfg['username'],'revisados'=>0,'nuevos'=>0,'ignorados'=>[]];
    @file_put_contents($stamp,json_encode($status));                 // evita que dos peticiones a la vez entren juntas
    try { $status=aeriq_request_inbox_read($cfg,$status); $status['ok']=true; }
    catch (Throwable $e) { $status['error']=$e->getMessage(); }
    @file_put_contents($stamp,json_encode($status));
    return $status;
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, escribe en el registro de errores
// cfg: Datos, status: Datos --> aeriq_request_inbox_read() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
/** Lee el buzón y guarda las respuestas nuevas; cuenta lo revisado y por qué se ignoró cada correo. */
function aeriq_request_inbox_read(array $cfg,array $status): array {
    $own=strtolower(trim((string)($cfg['from_email']??$cfg['username'])));
    $s=aeriq_imap_open($cfg);
    try {
        try { aeriq_imap_command($s,'a1','LOGIN '.aeriq_imap_quote((string)$cfg['username']).' '.aeriq_imap_quote(preg_replace('/\s+/','',(string)$cfg['password']))); }
        catch (Throwable $e) { throw new RuntimeException('Gmail no acepta el usuario o la contraseña de aplicación de SMTPConfig.php para leer el correo.'); }
        aeriq_imap_command($s,'a2','EXAMINE INBOX');   // solo lectura: no cambia el estado «leído» de Gmail
        $since=gmdate('d-M-Y',time()-AERIQ_INBOX_DAYS*86400);
        [$lines]=aeriq_imap_command($s,'a3','UID SEARCH SINCE '.$since.' SUBJECT "solicitud"');
        $uids=[];
        foreach ($lines as $l) if (preg_match('/^\* SEARCH(.*)$/',trim($l),$m)) $uids=array_merge($uids,array_filter(array_map('intval',preg_split('/\s+/',trim($m[1])))));
        $uids=array_slice(array_reverse($uids),0,AERIQ_INBOX_MAX);
        $n=4;
        foreach ($uids as $uid) {
            [,$literals]=aeriq_imap_command($s,'a'.($n++),'UID FETCH '.$uid.' (BODY.PEEK[])');
            if (!$literals) continue;
            $status['revisados']++;
            try { $why=aeriq_request_inbox_store($literals[0],$own); }
            catch (Throwable $e) { $why='error';error_log('AERIQ: correo de respuesta no procesado ('.$e->getMessage().').'); }
            if ($why==='guardado') $status['nuevos']++; else $status['ignorados'][$why]=($status['ignorados'][$why]??0)+1;
        }
        aeriq_imap_command($s,'a'.$n,'LOGOUT');
    } finally { fclose($s); }
    return $status;
}

// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos, envía correo
// raw: Text, own: Text --> aeriq_request_inbox_store() --> Text
//
// Si el correo es la respuesta de un solicitante a su solicitud, guarda su texto nuevo en el chat.
//
// ----------------------------------------------------------------
function aeriq_request_inbox_store(string $raw,string $own): string {
    [$headers,$body]=aeriq_mail_split($raw);
    $subject=aeriq_mail_header_decode($headers['subject']??'');
    if (!preg_match('/solicitud\s*(?:n\.?\s*º\s*)?#\s*(\d+)/iu',$subject,$m)) return 'sin_numero';
    $id=(int)$m[1];
    $from=strtolower(aeriq_mail_address($headers['from']??''));
    if ($from==='' || $from===$own) return 'propio';                    // nuestros propios avisos no cuentan
    $messageId=trim($headers['message-id']??'');
    if ($messageId==='') $messageId='sin-id-'.hash('sha256',$raw);
    $r=AeriqRepository::one('SELECT id,email FROM solicitudes WHERE id=?',[$id]);
    if (!$r) return 'sin_solicitud';
    if (strtolower((string)$r['email'])!==$from) return 'otro_remitente';   // solo el correo de esa solicitud
    if (AeriqRepository::one('SELECT 1 AS x FROM solicitud_respuestas WHERE id_correo=?',[$messageId])) return 'ya_guardado';
    $text=aeriq_mail_strip_quote(aeriq_mail_text($headers,$body));
    if ($text==='') return 'vacio';
    if (mb_strlen($text)>6000) $text=mb_substr($text,0,6000).'…';
    $when=strtotime((string)($headers['date']??''));
    $at=gmdate('Y-m-d H:i:s',$when && $when<=time()+300 ? $when : time());
    AeriqRepository::execute('INSERT IGNORE INTO solicitud_respuestas(solicitud_id,usuario_id,mensaje,de_solicitante,enviada_en,id_correo) VALUES(?,NULL,?,1,?,?)',[$id,$text,$at,$messageId]);
    return 'guardado';
}

// ------------------------------------------------------------------ IMAP mínimo (sin extensiones de PHP)

// ----------------------------------------------------------------
//
// cfg: Datos --> aeriq_imap_open() --> 0 | Error{ msg: Text }
//
// ----------------------------------------------------------------
/** Abre la conexión IMAP con la cuenta del correo (Gmail por defecto, por SSL en el 993). */
function aeriq_imap_open(array $cfg) {
    $host=(string)($cfg['imap_host']??'imap.gmail.com');$port=(int)($cfg['imap_port']??993);
    $ssl=($cfg['imap_encryption']??'ssl')!=='none';
    $s=@stream_socket_client(($ssl?'ssl://':'tcp://').$host.':'.$port,$errno,$errstr,8,STREAM_CLIENT_CONNECT);
    if (!$s) throw new RuntimeException('El servidor no puede conectar con '.$host.':'.$port.' (IMAP). Puede que el alojamiento bloquee ese puerto.');
    stream_set_timeout($s,20);
    $hello=fgets($s);
    if ($hello===false || !str_starts_with($hello,'* OK')) {fclose($s);throw new RuntimeException('El buzón IMAP no respondió.');}
    return $s;
}
// ----------------------------------------------------------------
//
// v: Text --> aeriq_imap_quote() --> Text
//
// ----------------------------------------------------------------
/** Entrecomilla un texto para IMAP. */
function aeriq_imap_quote(string $v): string { return '"'.str_replace(['\\','"'],['\\\\','\\"'],$v).'"'; }
// ----------------------------------------------------------------
//
// s: Text, tag: Text, command: Text --> aeriq_imap_command() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
/**
 * Envía una orden y lee la respuesta hasta la línea con su etiqueta. Devuelve [líneas, literales]: los literales
 * ({n} bytes) son el contenido de los correos pedidos con FETCH.
 */
function aeriq_imap_command($s,string $tag,string $command): array {
    fwrite($s,$tag.' '.$command."\r\n");
    $lines=[];$literals=[];
    while (true) {
        $line=fgets($s);
        if ($line===false) throw new RuntimeException('Se cortó la conexión con el buzón.');
        if (preg_match('/\{(\d+)\}\r?\n$/',$line,$m)) {
            $need=(int)$m[1];$data='';
            while (strlen($data)<$need) {$chunk=fread($s,$need-strlen($data));if ($chunk===false || $chunk==='') break;$data.=$chunk;}
            $literals[]=$data;$lines[]=$line;continue;
        }
        $lines[]=$line;
        if (str_starts_with($line,$tag.' ')) {
            if (!preg_match('/^'.preg_quote($tag,'/').' OK/i',$line)) throw new RuntimeException('El buzón rechazó la orden '.strtok($command,' ').'.');
            break;
        }
    }
    return [$lines,$literals];
}

// ------------------------------------------------------------------ Lectura del correo (MIME)

// ----------------------------------------------------------------
//
// raw: Text --> aeriq_mail_split() --> Datos
//
// ----------------------------------------------------------------
/** Separa cabeceras (en minúsculas, desplegadas) y cuerpo. */
function aeriq_mail_split(string $raw): array {
    $raw=str_replace("\r\n","\n",$raw);
    $pos=strpos($raw,"\n\n");
    $head=$pos===false?$raw:substr($raw,0,$pos);$body=$pos===false?'':substr($raw,$pos+2);
    $head=preg_replace("/\n[ \t]+/",' ',$head);
    $headers=[];
    foreach (explode("\n",$head) as $l) if (preg_match('/^([A-Za-z0-9-]+):\s*(.*)$/',$l,$m)) {$k=strtolower($m[1]);if (!isset($headers[$k])) $headers[$k]=trim($m[2]);}
    return [$headers,$body];
}
// ----------------------------------------------------------------
//
// # effects: escribe la respuesta HTTP
// v: Text --> aeriq_mail_header_decode() --> Text
//
// ----------------------------------------------------------------
/** Decodifica un asunto con palabras codificadas (=?UTF-8?B?…?=). */
function aeriq_mail_header_decode(string $v): string {
    if (function_exists('iconv_mime_decode')) {$d=@iconv_mime_decode($v,ICONV_MIME_DECODE_CONTINUE_ON_ERROR,'UTF-8');if ($d!==false) return $d;}
    return function_exists('mb_decode_mimeheader')?mb_decode_mimeheader($v):$v;
}
// ----------------------------------------------------------------
//
// v: Text --> aeriq_mail_address() --> Text
//
// ----------------------------------------------------------------
/** Dirección de un campo From: («Ana <ana@x.es>» → ana@x.es). */
function aeriq_mail_address(string $v): string {
    if (preg_match('/<([^>]+)>/',$v,$m)) return trim($m[1]);
    return filter_var(trim($v),FILTER_VALIDATE_EMAIL)?trim($v):'';
}
// ----------------------------------------------------------------
//
// # effects: envía correo
// headers: [ Text ], body: Text, depth: Z --> aeriq_mail_text() --> Text
//
// ----------------------------------------------------------------
/** Texto legible del correo: la parte text/plain (o el HTML sin etiquetas), decodificada a UTF-8. */
function aeriq_mail_text(array $headers,string $body,int $depth=0): string {
    $type=strtolower($headers['content-type']??'text/plain');
    if ($depth<5 && str_starts_with($type,'multipart/') && preg_match('/boundary="?([^";]+)"?/i',$headers['content-type'],$m)) {
        $plain='';$html='';
        foreach (explode('--'.$m[1],$body) as $part) {
            $part=ltrim($part,"\n");if ($part==='' || str_starts_with($part,'--')) continue;
            [$h,$b]=aeriq_mail_split($part);
            $t=strtolower($h['content-type']??'text/plain');
            if (str_starts_with($t,'multipart/')) {$x=aeriq_mail_text($h,$b,$depth+1);if ($x!=='' && $plain==='') $plain=$x;}
            elseif (str_starts_with($t,'text/plain') && $plain==='') $plain=aeriq_mail_decode($h,$b);
            elseif (str_starts_with($t,'text/html') && $html==='') $html=aeriq_mail_decode($h,$b);
        }
        return $plain!==''?$plain:aeriq_mail_html_text($html);
    }
    $text=aeriq_mail_decode($headers,$body);
    return str_starts_with($type,'text/html')?aeriq_mail_html_text($text):$text;
}
// ----------------------------------------------------------------
//
// h: Datos, b: Text --> aeriq_mail_decode() --> Text
//
// ----------------------------------------------------------------
/** Quita base64 / quoted-printable y pasa el juego de caracteres a UTF-8. */
function aeriq_mail_decode(array $h,string $b): string {
    $enc=strtolower(trim($h['content-transfer-encoding']??''));
    if ($enc==='base64') $b=(string)base64_decode(preg_replace('/\s+/','',$b));
    elseif ($enc==='quoted-printable') $b=quoted_printable_decode(str_replace("\n","\r\n",$b));
    $charset=preg_match('/charset="?([^";\s]+)"?/i',$h['content-type']??'',$m)?strtolower($m[1]):'utf-8';
    if ($charset!=='utf-8' && $charset!=='us-ascii') {$c=@mb_convert_encoding($b,'UTF-8',$charset);if (is_string($c)) $b=$c;}
    if (!mb_check_encoding($b,'UTF-8')) $b=mb_convert_encoding($b,'UTF-8','ISO-8859-1');
    return str_replace("\r\n","\n",$b);
}
// ----------------------------------------------------------------
//
// html: Text --> aeriq_mail_html_text() --> Text
//
// ----------------------------------------------------------------
/** HTML a texto: saltos en bloques y <br>, sin etiquetas ni la cita (<blockquote>, gmail_quote). */
function aeriq_mail_html_text(string $html): string {
    $html=preg_replace('#<(blockquote|style|script)[^>]*>.*?</\1>#is','',$html);
    $html=preg_replace('#<div class="gmail_quote.*$#is','',$html);
    $html=preg_replace('#<br\s*/?>|</(p|div|li|tr|h[1-6])>#i',"\n",$html);
    return html_entity_decode(strip_tags($html),ENT_QUOTES|ENT_HTML5,'UTF-8');
}
// ----------------------------------------------------------------
//
// t: Text --> aeriq_mail_strip_quote() --> Text
//
// ----------------------------------------------------------------
/**
 * Deja solo lo nuevo de una respuesta: corta en «El … escribió:» / «On … wrote:», en «-----Mensaje original-----»,
 * en un bloque «De: …» de Outlook y quita las líneas citadas con «>».
 */
function aeriq_mail_strip_quote(string $t): string {
    $lines=explode("\n",str_replace("\r","",$t));$out=[];
    foreach ($lines as $i=>$l) {
        $trim=trim($l);
        if (preg_match('/(escribió|wrote|a écrit|schrieb)\s*:\s*$/iu',$trim)) {
            // Gmail parte a veces la línea «El sáb, … <correo>» + «escribió:»: se quita también la anterior.
            if ($out && preg_match('/^(El|On|Le|Am)\s/u',trim(end($out))) && !preg_match('/^(El|On|Le|Am)\s/u',$trim)) array_pop($out);
            break;
        }
        if (preg_match('/^-{2,}\s*(mensaje original|original message)/iu',$trim)) break;
        if (preg_match('/^(De|From):\s.+/u',$trim) && isset($lines[$i+1]) && preg_match('/^(Enviado|Sent|Fecha|Date|Para|To):/iu',trim($lines[$i+1]))) break;
        if (str_starts_with($trim,'>')) continue;
        $out[]=rtrim($l);
    }
    return trim(preg_replace("/\n{3,}/","\n\n",implode("\n",$out)));
}
