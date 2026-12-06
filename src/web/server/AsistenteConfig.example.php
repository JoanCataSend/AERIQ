<?php
/*
 * Fichero: AsistenteConfig.example.php
 * Autor: Codigo Norte
 * Descripción: Configuración opcional del asistente.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
// Solo hace falta si quieres cambiar algo: cópialo como AsistenteConfig.php (ignorado por Git).
return [
    'url'     => 'http://127.0.0.1:11434', // Ollama en este ordenador
    'model'   => 'qwen3.5:2b-q4_K_M',      // o 'qwen3.5:4b' si el portátil puede con él
    'timeout' => 120,                      // segundos de espera por cada respuesta del modelo
];
