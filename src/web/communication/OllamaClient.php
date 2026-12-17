<?php
/*
 * Fichero: OllamaClient.php
 * Autor: Codigo Norte
 * Descripción: Comunicación con el modelo de IA: Ollama en local o un servicio compatible con OpenAI (Groq). Sin reglas de negocio.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
// ----------------------------------------------------------------
//
// ollama_config() --> Datos
//
// Server/AsistenteConfig.php si existe; si no, Ollama en este mismo ordenador.
//
// ----------------------------------------------------------------
function ollama_config(): array {
    $file=__DIR__.'/../server/AsistenteConfig.php';
    return (is_file($file)?require $file:[])+['api'=>'ollama','url'=>'http://127.0.0.1:11434','model'=>'qwen3.5:2b-q4_K_M','key'=>'','timeout'=>120];
}
// ----------------------------------------------------------------
//
// config: Datos, messages: [ Datos ], schema: None | Datos --> ollama_peticion() --> Datos
//
// Arma la petición según el servicio. Con schema, Ollama solo puede devolver ese JSON; en el modo
// OpenAI se pide.
//
// ----------------------------------------------------------------
function ollama_peticion(array $config,array $messages,?array $schema): array {
    $headers=['Content-Type: application/json'];
    if ((string)$config['key']!=='') $headers[]='Authorization: Bearer '.$config['key'];
    if ($config['api']==='openai') {
        $body=['model'=>$config['model'],'messages'=>$messages,'temperature'=>0,'max_tokens'=>400];
        if ($schema!==null) $body['response_format']=['type'=>'json_object'];
        return [rtrim($config['url'],'/').'/chat/completions',$headers,$body];
    }
    $body=['model'=>$config['model'],'messages'=>$messages,'stream'=>false,'think'=>false,'keep_alive'=>'10m','options'=>['temperature'=>0,'num_ctx'=>4096,'num_predict'=>400]];
    if ($schema!==null) $body['format']=$schema;
    return [rtrim($config['url'],'/').'/api/chat',$headers,$body];
}
// ----------------------------------------------------------------
//
// # effects: accede a la red, escribe en el registro de errores
// messages: [ Datos ], schema: None | Datos --> ollama_chat() --> Text | Error{ msg: Text }
//
// Envía la conversación y devuelve el texto; con schema, la respuesta es ese JSON.
//
// ----------------------------------------------------------------
function ollama_chat(array $messages,?array $schema=null): string {
    $config=ollama_config();
    [$url,$headers,$body]=ollama_peticion($config,$messages,$schema);
    for ($try=0;;$try++) {
        $curl=curl_init($url);
        curl_setopt_array($curl,[CURLOPT_POST=>true,CURLOPT_RETURNTRANSFER=>true,CURLOPT_CONNECTTIMEOUT=>5,CURLOPT_TIMEOUT=>(int)$config['timeout'],
            CURLOPT_HTTPHEADER=>$headers,CURLOPT_POSTFIELDS=>json_encode($body,JSON_UNESCAPED_UNICODE|JSON_INVALID_UTF8_SUBSTITUTE)]);
        $raw=curl_exec($curl);$status=(int)curl_getinfo($curl,CURLINFO_HTTP_CODE);$error=curl_error($curl);curl_close($curl);
        // Límite por minuto (Groq gratuito): si pide esperar poco, se espera y se reintenta una vez en vez de dar error.
        if ($status!==429 || $try>0 || !preg_match('/try again in ([\d.]+)s/i',(string)$raw,$wait) || (float)$wait[1]>12) break;
        usleep((int)(((float)$wait[1]+0.5)*1e6));
    }
    $data=is_string($raw)?json_decode($raw,true):null;
    $text=$config['api']==='openai'?($data['choices'][0]['message']['content']??null):($data['message']['content']??null);
    // Algunos modelos razonan entre <think> antes de responder: solo interesa la respuesta.
    if (is_string($text)) $text=trim((string)preg_replace('/<think>.*?<\/think>/s','',$text));
    if ($status!==200 || !is_string($text) || $text==='') {
        // Nunca se registra la clave: solo el estado, el error de red y el principio de la respuesta.
        error_log('AERIQ asistente: IA ('.$config['api'].') '.$status.' '.$error.' '.substr((string)$raw,0,300));
        throw new AeriqError($status===429?'El asistente ha recibido muchas preguntas. Inténtalo de nuevo en un minuto.':'El asistente no está disponible ahora mismo. Inténtalo de nuevo en un momento.','unavailable');
    }
    // Si el modelo envuelve el JSON en ```json … ```, se quita el envoltorio.
    if ($schema!==null && preg_match('/^```(?:json)?\s*(.*?)\s*```$/s',$text,$m)) $text=$m[1];
    return $text;
}
