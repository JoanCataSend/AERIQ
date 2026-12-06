<?php
/*
 * Fichero: OllamaClient.php
 * Autor: Codigo Norte
 * Descripción: Comunicación con el modelo de IA local (Ollama). Sin reglas de negocio.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
/**
 * Diseño lógico: ollama_config() --> configuracion: Text
 * Descripción: server/AsistenteConfig.php si existe; si no, Ollama en este mismo ordenador.
 */
function ollama_config(): array {
    $file=__DIR__.'/../server/AsistenteConfig.php';
    return (is_file($file)?require $file:[])+['url'=>'http://127.0.0.1:11434','model'=>'qwen3.5:2b-q4_K_M','timeout'=>120];
}
/**
 * Diseño lógico: messages: [Text], schema?: Text --> ollama_chat() --> respuesta: Text
 * Descripción: Envía la conversación y devuelve el texto; con schema, el modelo solo puede responder ese JSON.
 */
function ollama_chat(array $messages,?array $schema=null): string {
    $config=ollama_config();
    $body=['model'=>$config['model'],'messages'=>$messages,'stream'=>false,'think'=>false,'keep_alive'=>'10m','options'=>['temperature'=>0,'num_ctx'=>4096,'num_predict'=>400]];
    if ($schema!==null) $body['format']=$schema;
    $curl=curl_init(rtrim($config['url'],'/').'/api/chat');
    curl_setopt_array($curl,[CURLOPT_POST=>true,CURLOPT_RETURNTRANSFER=>true,CURLOPT_CONNECTTIMEOUT=>3,CURLOPT_TIMEOUT=>(int)$config['timeout'],
        CURLOPT_HTTPHEADER=>['Content-Type: application/json'],CURLOPT_POSTFIELDS=>json_encode($body,JSON_UNESCAPED_UNICODE|JSON_INVALID_UTF8_SUBSTITUTE)]);
    $raw=curl_exec($curl);$status=(int)curl_getinfo($curl,CURLINFO_HTTP_CODE);$error=curl_error($curl);curl_close($curl);
    $text=is_string($raw)?(json_decode($raw,true)['message']['content']??null):null;
    if ($status!==200 || !is_string($text) || trim($text)==='') {
        error_log('AERIQ asistente: Ollama '.$status.' '.$error.' '.substr((string)$raw,0,300));
        throw new AeriqError('El asistente no está disponible ahora mismo. Inténtalo de nuevo en un momento.','unavailable');
    }
    return trim($text);
}
