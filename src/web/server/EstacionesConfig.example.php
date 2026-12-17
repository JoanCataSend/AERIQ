<?php
/*
 * Fichero: EstacionesConfig.example.php
 * Autor: Codigo Norte
 * Descripción: Configuración de las estaciones oficiales del mapa (T75/HU45).
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
// Cópialo como EstacionesConfig.php (ignorado por Git y fuera del paquete de Plesk: se sube a mano).
// Sin este archivo el mapa funciona igual, pero sin la capa de estaciones oficiales.
//
// Clave gratuita de OpenAQ: regístrate en https://explore.openaq.org/register y cópiala desde
// https://explore.openaq.org/account. Límite gratuito: 60 consultas por minuto y 2.000 por hora; el servidor
// guarda una caché (server/.estaciones-cache/) para no acercarse a ese límite.
return [
    'openaq_key' => '',
];
