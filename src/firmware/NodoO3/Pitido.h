/*
 * Fichero: Pitido.h
 * Autor: Codigo Norte
 * Descripción: Altavoz del sensor: «pip pip» al encenderse y pitido para encontrarlo, sin bloquear.
 * Fecha: 2026-12-20
 * Copyright (c) 2026 Codigo Norte
 */

#pragma once
#include <Arduino.h>

namespace aeriq {
// Conexion: pin 30 -> resistencia 100 Ohm -> zumbador (+) ; zumbador (-) -> GND.
// No usar el pin 2: el zumbador magnetico lo deja a GND (su bobina tiene pocos ohmios) y, si esta
// conectado al encender, la placa no arranca el programa y desaparece el USB (los pines 2-5 son los
// "botones" de la variante de la placa). Conectado despues del arranque el pin 2 si pita.
constexpr uint8_t PIN_ALTAVOZ = 30;
constexpr uint32_t PITIDO_HZ = 2700;           // Frecuencia tipica de un zumbador; se oye bien.
constexpr uint32_t PITIDO_CORTO_MS = 120, PITIDO_HUECO_MS = 80, PITIDO_PERIODO_MS = 1000;
constexpr uint32_t PITIDO_ARRANQUE_MS = 2 * PITIDO_CORTO_MS + PITIDO_HUECO_MS; // «pip pip» una vez
constexpr uint32_t PITIDO_BUSCAR_MS = 6000;    // «pip pip» cada segundo durante 6 s

// ----------------------------------------------------------------
//
// ahora: N, inicio: N, duracion: N --> pitidoSonando() --> B
//
// Patron «pip pip» que se repite cada PITIDO_PERIODO_MS mientras dure. Soporta el desbordamiento
// de millis() porque solo usa diferencias sin signo.
//
// ----------------------------------------------------------------
inline bool pitidoSonando(uint32_t ahora, uint32_t inicio, uint32_t duracion) {
  const uint32_t t = ahora - inicio;
  if (t >= duracion) return false;
  const uint32_t enPeriodo = t % PITIDO_PERIODO_MS;
  const uint32_t segundo = PITIDO_CORTO_MS + PITIDO_HUECO_MS;
  return enPeriodo < PITIDO_CORTO_MS ||
         (enPeriodo >= segundo && enPeriodo < segundo + PITIDO_CORTO_MS);
}

class Pitido {
  uint32_t inicio = 0, duracion = 0;
  bool activo = false, sonando = false, pendiente = false;

  // ----------------------------------------------------------------
  //
  // - encender: B
  //     -->
  //         sonar() -->
  //
  // tone() usa el PWM por hardware: no bloquea el bucle.
  //
  // ----------------------------------------------------------------
  void sonar(bool encender) {
    if (encender == sonando) return;
    if (encender) tone(PIN_ALTAVOZ, PITIDO_HZ);
    else { noTone(PIN_ALTAVOZ); digitalWrite(PIN_ALTAVOZ, LOW); }
    sonando = encender;
  }

 public:
  // ----------------------------------------------------------------
  //
  // +
  //         begin() -->
  //
  // ----------------------------------------------------------------
  void begin() {
    pinMode(PIN_ALTAVOZ, OUTPUT);
    digitalWrite(PIN_ALTAVOZ, LOW);
  }

  // ----------------------------------------------------------------
  //
  // + ahora: N, ms: N
  //     -->
  //         pitar() -->
  //
  // Empieza el patron durante ms milisegundos (desde el principio si ya sonaba).
  //
  // ----------------------------------------------------------------
  void pitar(uint32_t ahora, uint32_t ms) {
    inicio = ahora; duracion = ms; activo = true; pendiente = false;
  }

  // ----------------------------------------------------------------
  //
  // + ms: N
  //     -->
  //         pitarAlEmpezar() -->
  //
  // Como pitar(), pero el tiempo empieza en la primera llamada a actualizar(). Para el «pip pip»
  // del arranque: setup() tarda mas que el pitido (Bluetooth, flash) y si no se perderia entero.
  //
  // ----------------------------------------------------------------
  void pitarAlEmpezar(uint32_t ms) { duracion = ms; activo = true; pendiente = true; }

  // ----------------------------------------------------------------
  //
  // +
  //         parar() -->
  //
  // ----------------------------------------------------------------
  void parar() { activo = false; sonar(false); }

  // ----------------------------------------------------------------
  //
  // + ahora: N
  //     -->
  //         actualizar() -->
  //
  // Enciende o apaga el altavoz segun el patron; se para solo al acabar.
  //
  // ----------------------------------------------------------------
  void actualizar(uint32_t ahora) {
    if (!activo) return;
    if (pendiente) { inicio = ahora; pendiente = false; }
    if (ahora - inicio >= duracion) { parar(); return; }
    sonar(pitidoSonando(ahora, inicio, duracion));
  }
};
}
