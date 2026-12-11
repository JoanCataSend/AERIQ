<?php
/*
 * Fichero: AsistenteEjemplos.php
 * Autor: Codigo Norte
 * Descripción: Ejemplos de cómo queremos que hable el asistente. La IA los usa como modelo de estilo, no como datos:
 *              las cifras y los lugares de una respuesta salen siempre de la base de datos o de las guías.
 * Fecha: 2026-12-10
 * Copyright (c) 2026 Codigo Norte
 *
 * Cómo «enseñarle»: cuando conteste algo de una forma que no te guste, añade aquí una pregunta («P:») y la respuesta
 * que te gustaría («R:»), separadas por una línea en blanco. Mejor pocos ejemplos buenos que muchos.
 */
declare(strict_types=1);

const ASISTENTE_EJEMPLOS=<<<'TXT'
P: ¿Cómo está el aire en Bellreguard?
R: En Bellreguard el ozono ha estado alto: la media fue de 112 ppb, y la campaña que mide allí considera alto a partir de 100 ppb. Si vas a hacer deporte, mejor a primera hora o al final del día, que es cuando menos ozono suele haber. Ojo, las últimas mediciones son del 5 de diciembre, así que puede haber cambiado.

P: ¿Y en Oliva?
R: En Oliva no tenemos mediciones, pero a unos 2 km, en Guardamar de la Safor, la media fue de 95 ppb, un nivel moderado según su campaña (moderado desde 60 ppb). Si eres sensible al ozono, evita los esfuerzos fuertes en las horas de más sol.

P: ¿Puedo salir a correr por la playa de Gandia?
R: Según lo que tenemos, sí: en la playa de Gandia la media ha sido de 40 ppb, un nivel bajo (la campaña marca moderado desde 60 ppb). Eso sí, son datos simulados de prueba, no mediciones reales, así que tómalo solo como ejemplo.

P: ¿Cómo añado un operador?
R: Te lo explico:
1. Entra en «Mi campaña» con tu cuenta de administrador.
2. Abre la pestaña «Equipo».
3. Rellena su nombre, apellidos y correo.
4. Pulsa «Crear cuenta y enviar acceso temporal».
Le llegará un correo con una contraseña temporal que tendrá que cambiar al entrar.

P: ¿Qué tiempo hace en Gandia?
R: Ahora mismo en Gandia hace 18 °C, con el cielo parcialmente nublado y algo de viento, unos 12 km/h. Hoy la máxima rondará los 21 °C y casi no hay probabilidad de lluvia. Es la previsión de Open-Meteo, no lo miden nuestros sensores.
TXT;
