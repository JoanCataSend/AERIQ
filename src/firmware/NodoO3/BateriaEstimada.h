/*
 * Fichero: BateriaEstimada.h
 * Autor: Codigo Norte
 * Descripción: Estima el % de bateria por el tiempo de uso cuando no hay medidor MAX17048.
 * Fecha: 2026-12-09
 * Copyright (c) 2026 Codigo Norte
 */

#pragma once
// Cuenta los segundos de autonomia gastados: suben con bateria y bajan mientras el USB la carga
// (formulas y constantes en Protocolo.h: 100 h de autonomia, carga completa en 2 h).
// El contador se guarda en la flash interna (LittleFS) para no perderlo al reiniciar o apagar:
// cada 5 min si ha cambiado y al conectar o desconectar el USB. Se alternan dos archivos con numero
// de secuencia y control, asi un corte en mitad de una escritura deja intacto el anterior.
// La primera vez (sin archivo) se supone la bateria llena; el comando serie BAT100 la marca como llena.
#include <Arduino.h>
#include <Adafruit_LittleFS.h>
#include <InternalFileSystem.h>
#include <nrf_soc.h>
#include <nrf_sdm.h>
#include <stddef.h>
#include "Protocolo.h"

namespace aeriq {
class BateriaEstimada {
  struct Guardado {
    uint32_t magia, secuencia, gastado, control;
  };
  static constexpr uint32_t MAGIA = 0x41424531; // "ABE1"
  static constexpr uint32_t GUARDAR_MS = 5UL * 60UL * 1000UL;
  static const char *ruta(uint8_t i) { return i ? "/aeriq_bat_b.bin" : "/aeriq_bat_a.bin"; }

  Guardado g{};
  bool montado = false, pendiente = false, usb = false;
  uint32_t ultimoSegundo = 0, ultimoGuardado = 0, gastadoGuardado = 0;

  // ----------------------------------------------------------------
  //
  // + x: Guardado
  //     -->
  //         control() --x
  //     <--
  // N
  //
  // Suma de control FNV-1a de todo lo guardado salvo el propio campo de control.
  //
  // ----------------------------------------------------------------
  static uint32_t control(const Guardado &x) {
    const uint8_t *p = reinterpret_cast<const uint8_t*>(&x);
    uint32_t h = 2166136261u;
    for (size_t i = 0; i < offsetof(Guardado, control); ++i) { h ^= p[i]; h *= 16777619u; }
    return h;
  }

  // ----------------------------------------------------------------
  //
  // + i: N
  //     -->
  //         leer() -->
  //     <--
  // (exito: B, x: Guardado)
  //
  // Lee uno de los dos archivos y comprueba la marca y el control.
  //
  // ----------------------------------------------------------------
  bool leer(uint8_t i, Guardado &x) {
    Adafruit_LittleFS_Namespace::File f(InternalFS);
    if (!f.open(ruta(i), Adafruit_LittleFS_Namespace::FILE_O_READ)) return false;
    const bool ok = f.read(&x, sizeof(x)) == static_cast<int>(sizeof(x));
    f.close();
    return ok && x.magia == MAGIA && x.control == control(x) && x.gastado <= AUTONOMIA_S;
  }

  // ----------------------------------------------------------------
  //
  // +
  //         escribir() -->
  //     <--
  // B
  //
  // Guarda el contador en el archivo que no tiene la copia mas reciente.
  //
  // ----------------------------------------------------------------
  bool escribir() {
    g.magia = MAGIA; ++g.secuencia; g.control = control(g);
    const uint8_t i = g.secuencia & 1;
    InternalFS.remove(ruta(i));
    Adafruit_LittleFS_Namespace::File f(InternalFS);
    if (!f.open(ruta(i), Adafruit_LittleFS_Namespace::FILE_O_WRITE)) return false;
    const bool ok = f.write(reinterpret_cast<const uint8_t*>(&g), sizeof(g)) == sizeof(g);
    f.close();
    if (ok) gastadoGuardado = g.gastado;
    return ok;
  }

  // ----------------------------------------------------------------
  //
  // +
  //         hayUsb() --x
  //     <--
  // B
  //
  // Indica si hay tension en VBUS (USB conectado, la bateria se esta cargando).
  //
  // ----------------------------------------------------------------
  static bool hayUsb() {
    uint8_t sd = 0; uint32_t reg = 0;
    sd_softdevice_is_enabled(&sd);
    if (sd) sd_power_usbregstatus_get(&reg); else reg = NRF_POWER->USBREGSTATUS;
    return (reg & POWER_USBREGSTATUS_VBUSDETECT_Msk) != 0;
  }

 public:
  // ----------------------------------------------------------------
  //
  // + ahora: N
  //     -->
  //         begin() -->
  //
  // Monta la flash y recupera el contador mas reciente; sin archivo, bateria llena.
  //
  // ----------------------------------------------------------------
  void begin(uint32_t ahora) {
    ultimoSegundo = ultimoGuardado = ahora;
    usb = hayUsb();
    montado = InternalFS.begin();
    if (!montado) return;
    Guardado a{}, b{};
    const bool okA = leer(0, a), okB = leer(1, b);
    if (okA && okB) g = a.secuencia > b.secuencia ? a : b;
    else if (okA) g = a;
    else if (okB) g = b;
    else g = Guardado{};
    gastadoGuardado = g.gastado;
  }

  // puedeEscribir: false mientras el ADC mide, para no retrasar la adquisicion con la flash.
  // ----------------------------------------------------------------
  //
  // + ahora: N, puedeEscribir: B
  //     -->
  //         actualizar() -->
  //
  // Suma o resta los segundos transcurridos y guarda el contador cuando toca.
  //
  // ----------------------------------------------------------------
  void actualizar(uint32_t ahora, bool puedeEscribir) {
    const uint32_t segundos = (ahora - ultimoSegundo) / 1000UL;
    if (segundos) {
      ultimoSegundo += segundos * 1000UL;
      const bool conectado = hayUsb();
      if (conectado != usb) { usb = conectado; pendiente = true; } // empieza o acaba la carga
      g.gastado = gastoBateria(g.gastado, usb, segundos);
    }
    if (ahora - ultimoGuardado >= GUARDAR_MS) {
      ultimoGuardado = ahora;
      if (g.gastado != gastadoGuardado) pendiente = true;
    }
    if (pendiente && puedeEscribir && montado) pendiente = !escribir();
  }

  // ----------------------------------------------------------------
  //
  // +
  //         llena() -->
  //     <--
  // B
  //
  // Marca la bateria como llena (100 %) y lo guarda. Devuelve si se pudo guardar.
  //
  // ----------------------------------------------------------------
  bool llena() {
    g.gastado = 0;
    return montado && escribir();
  }

  // ----------------------------------------------------------------
  //
  // +
  //         porcentaje() <--
  //     <--
  // N
  //
  // Porcentaje restante estimado (0..100).
  //
  // ----------------------------------------------------------------
  uint8_t porcentaje() const { return porcentajeEstimado(g.gastado); }
  // ----------------------------------------------------------------
  //
  // +
  //         restanteS() <--
  //     <--
  // N
  //
  // Segundos de autonomia que quedan segun la estimacion.
  //
  // ----------------------------------------------------------------
  uint32_t restanteS() const { return AUTONOMIA_S - g.gastado; }
  // ----------------------------------------------------------------
  //
  // +
  //         cargando() <--
  //     <--
  // B
  //
  // Indica si el USB esta conectado (la estimacion esta subiendo).
  //
  // ----------------------------------------------------------------
  bool cargando() const { return usb; }
  // ----------------------------------------------------------------
  //
  // +
  //         guardada() <--
  //     <--
  // B
  //
  // Indica si la flash esta disponible para conservar el contador.
  //
  // ----------------------------------------------------------------
  bool guardada() const { return montado; }
};
}
