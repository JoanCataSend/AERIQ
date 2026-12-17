<?php
/*
 * Fichero: AsistenteConfig.example.php
 * Autor: Codigo Norte
 * Descripción: Configuración opcional del asistente.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
// Cópialo como AsistenteConfig.php (ignorado por Git y fuera del paquete de Plesk: se sube a mano).
// Sin este archivo se usa Ollama en el propio ordenador, que es lo que sirve en un portátil con XAMPP.

// En un portátil con Ollama:
return [
    'api'     => 'ollama',
    'url'     => 'http://127.0.0.1:11434',
    'model'   => 'qwen3.5:2b-q4_K_M',      // o 'qwen3.5:4b' si el portátil puede con él
    'timeout' => 120,                      // segundos de espera por cada respuesta del modelo
    // 'tiempo' => false,                  // sin consultas del tiempo (por defecto, Open-Meteo, gratis y sin clave)
];

// En Plesk (o cualquier servidor sin Ollama): Groq, gratis con límites diarios y sin tarjeta.
// Crea la clave en https://console.groq.com/keys y sustituye el bloque de arriba por este.
// Los modelos disponibles están en https://console.groq.com/docs/models; si uno se retira, cambia 'model'.
// return [
//     'api'     => 'openai',
//     'url'     => 'https://api.groq.com/openai/v1',
//     'key'     => 'gsk_...',
//     'model'   => 'qwen/qwen3.8-27b',      // probado en dic. 2026; 'openai/gpt-oss-20b' entiende peor el formato
//     'timeout' => 30,
// ];
