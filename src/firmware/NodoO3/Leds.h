/*
 * Fichero: Leds.h
 * Autor: Codigo Norte
 * Descripción: LED de recepción: verde si un móvil está recibiendo los anuncios, rojo si no.
 * Fecha: 2026-12-20
 * Copyright (c) 2026 Codigo Norte
 */

#pragma once
#include <Arduino.h>

namespace aeriq {
// ---- Ajustes que puedes cambiar ----
// Segundos sin que ningun movil pida datos al sensor para pasar a rojo (como «hace X s» de la app).
constexpr uint32_t SIN_RECEPCION_MS = 10000;
constexpr uint8_t PIN_LED_ROJO = 31;  // Nadie recibe.
constexpr uint8_t PIN_LED_VERDE = 3;  // Un movil esta recibiendo.
// -------------------------------------
// Conexion con una sola resistencia (solo se enciende un LED a la vez):
//   pin 31 -> LED rojo (pata larga);  pin 3 -> LED verde (pata larga)
//   las dos patas cortas juntas -> resistencia 100 Ohm -> GND
// No usar el pin 2 (ver Pitido.h). Si con el LED en el 3 la placa no arranca, pasalo al 17.
//
// Como lo sabe: el movil, al buscar sensores, pide a cada anuncio sus datos extra (scan request);
// la radio avisa de cada peticion (ver NodoO3.ino). Cualquier movil u ordenador que este buscando
// Bluetooth cerca cuenta como «recibiendo».

class Leds {
  bool verde = false, iniciado = false;

  // ----------------------------------------------------------------
  //
  // - recibiendo: B
  //     -->
  //         mostrar() -->
  //
  // ----------------------------------------------------------------
  void mostrar(bool recibiendo) {
    if (iniciado && recibiendo == verde) return;
    digitalWrite(PIN_LED_VERDE, recibiendo ? HIGH : LOW);
    digitalWrite(PIN_LED_ROJO, recibiendo ? LOW : HIGH);
    verde = recibiendo; iniciado = true;
  }

 public:
  // ----------------------------------------------------------------
  //
  // +
  //         begin() -->
  //
  // Empieza en rojo: aun no ha recibido nadie.
  //
  // ----------------------------------------------------------------
  void begin() {
    pinMode(PIN_LED_ROJO, OUTPUT);
    pinMode(PIN_LED_VERDE, OUTPUT);
    mostrar(false);
  }

  // ----------------------------------------------------------------
  //
  // + ahora: N, ultimaPeticion: N, algunaVez: B
  //     -->
  //         actualizar() -->
  //
  // Verde si la ultima peticion de un movil fue hace menos de SIN_RECEPCION_MS.
  //
  // ----------------------------------------------------------------
  void actualizar(uint32_t ahora, uint32_t ultimaPeticion, bool algunaVez) {
    mostrar(algunaVez && ahora - ultimaPeticion < SIN_RECEPCION_MS);
  }

  // ----------------------------------------------------------------
  //
  // +
  //         recibiendo() <--
  //     <--
  // B
  //
  // ----------------------------------------------------------------
  bool recibiendo() const { return verde; }
};
}
