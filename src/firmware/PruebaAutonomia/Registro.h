/*
 * Fichero: Registro.h
 * Autor: Codigo Norte
 * Descripción: Prueba de autonomia. Cuenta en la flash interna cuanto tiempo funciona
 *              el Orb con bateria (sin USB) y con USB, por arranques ("sesiones").
 * Fecha: 2026-12-04
 * Copyright (c) 2026 Codigo Norte
 */

#pragma once
// Cada 60 s se guarda el contador en la flash (LittleFS). Si la bateria se agota, se pierde
// como mucho el ultimo minuto. Se alternan dos archivos con numero de secuencia y control:
// si el corte llega en mitad de una escritura, al arrancar se usa el ultimo archivo completo.
//
// Comandos por monitor serie (115200, "Nueva linea"):
//   VER               imprime el informe
//   DIAG              activa/desactiva la linea de diagnostico del sensor cada 2 s
//   BORRAR_PRUEBA     pone el contador a cero (para empezar otra prueba)
#include <Arduino.h>
#include <Adafruit_LittleFS.h>
#include <InternalFileSystem.h>
#include <nrf_soc.h>
#include <nrf_sdm.h>
#include <string.h>
#include <ctype.h>
#include <stdio.h>
#include <stddef.h>

namespace aeriq {
class Registro {
  struct Sesion {
    uint32_t segBateria;  // segundos funcionando sin USB
    uint32_t segUsb;      // segundos funcionando con USB conectado
    uint32_t motivo;      // causa del arranque (registro RESETREAS del nRF52840)
    uint16_t mvUltimo;    // ultima tension del MAX17048 (0 = sin medidor)
    int16_t pctUltimo;    // ultimo % del MAX17048 (-1 = sin medidor)
  };
  static constexpr uint8_t MAX_SESIONES = 40;
  struct Datos {
    uint32_t magia, secuencia;
    uint32_t segBateriaAntiguas, segUsbAntiguas; // de sesiones que ya no caben en la lista
    uint32_t sesionesAntiguas;
    uint8_t total;                               // sesiones en la lista
    uint8_t relleno[3];
    Sesion s[MAX_SESIONES];
    uint32_t control;
  };
  static constexpr uint32_t MAGIA = 0x41555431; // "AUT1"
  static constexpr uint32_t GUARDAR_MS = 60000UL;
  static const char *ruta(uint8_t i) { return i ? "/autonomia_b.dat" : "/autonomia_a.dat"; }

  Datos d{};
  bool montado = false, sesionCreada = false, serieAbierta = false, verDiag = false;
  uint32_t motivoArranque = 0;
  uint32_t ultimoSegundo = 0, ultimoGuardado = 0, ultimoInforme = 0;
  uint32_t segBateria = 0, segUsb = 0; // de esta sesion
  uint16_t mv = 0; int16_t pct = -1;
  bool pendiente = false;
  char linea[24] = {};
  uint8_t largo = 0;

  static uint32_t control(const Datos &x) {
    const uint8_t *p = reinterpret_cast<const uint8_t*>(&x);
    uint32_t h = 2166136261u; // FNV-1a
    for (size_t i = 0; i < offsetof(Datos, control); ++i) { h ^= p[i]; h *= 16777619u; }
    return h;
  }

  bool leer(uint8_t i, Datos &x) {
    Adafruit_LittleFS_Namespace::File f(InternalFS);
    if (!f.open(ruta(i), Adafruit_LittleFS_Namespace::FILE_O_READ)) return false;
    const bool ok = f.read(&x, sizeof(x)) == static_cast<int>(sizeof(x));
    f.close();
    return ok && x.magia == MAGIA && x.control == control(x) && x.total <= MAX_SESIONES;
  }

  bool escribir() {
    d.magia = MAGIA; ++d.secuencia; d.control = control(d);
    const uint8_t i = d.secuencia & 1; // alterna A/B: el otro archivo queda intacto
    InternalFS.remove(ruta(i));
    Adafruit_LittleFS_Namespace::File f(InternalFS);
    if (!f.open(ruta(i), Adafruit_LittleFS_Namespace::FILE_O_WRITE)) return false;
    const bool ok = f.write(reinterpret_cast<const uint8_t*>(&d), sizeof(d)) == sizeof(d);
    f.close();
    return ok;
  }

  static bool hayUsb() {
    uint8_t sd = 0; uint32_t reg = 0;
    sd_softdevice_is_enabled(&sd);
    if (sd) sd_power_usbregstatus_get(&reg); else reg = NRF_POWER->USBREGSTATUS;
    return (reg & POWER_USBREGSTATUS_VBUSDETECT_Msk) != 0;
  }

  static void motivoTexto(uint32_t m, char *t, size_t n) {
    t[0] = 0;
    if (m & POWER_RESETREAS_RESETPIN_Msk) strlcat(t, "pin_reset ", n);
    if (m & POWER_RESETREAS_DOG_Msk) strlcat(t, "watchdog ", n);
    if (m & POWER_RESETREAS_SREQ_Msk) strlcat(t, "software ", n);
    if (m & POWER_RESETREAS_LOCKUP_Msk) strlcat(t, "bloqueo ", n);
    if (m & POWER_RESETREAS_OFF_Msk) strlcat(t, "despertar_off ", n);
    if (m & POWER_RESETREAS_VBUS_Msk) strlcat(t, "vbus ", n);
    if (!t[0]) strlcat(t, "encendido ", n); // sin bits: arranque por alimentacion (power-on / brownout)
  }

  static void hms(uint32_t s, char *t, size_t n) {
    snprintf(t, n, "%luh %02lum %02lus", static_cast<unsigned long>(s / 3600),
             static_cast<unsigned long>((s / 60) % 60), static_cast<unsigned long>(s % 60));
  }

  // Vuelca el contador de esta sesion en la lista (creandola la primera vez).
  void volcar() {
    if (!sesionCreada) {
      if (d.total == MAX_SESIONES) { // se descarta la mas antigua pero se conserva su tiempo
        d.segBateriaAntiguas += d.s[0].segBateria; d.segUsbAntiguas += d.s[0].segUsb;
        ++d.sesionesAntiguas;
        memmove(&d.s[0], &d.s[1], sizeof(Sesion) * (MAX_SESIONES - 1));
        --d.total;
      }
      d.s[d.total] = Sesion{0, 0, motivoArranque, 0, -1};
      ++d.total; sesionCreada = true;
    }
    Sesion &s = d.s[d.total - 1];
    s.segBateria = segBateria; s.segUsb = segUsb; s.mvUltimo = mv; s.pctUltimo = pct;
  }

  void ejecutar() {
    for (uint8_t i = 0; i < largo; ++i) linea[i] = toupper(static_cast<unsigned char>(linea[i]));
    if (!strcmp(linea, "VER")) informe();
    else if (!strcmp(linea, "DIAG")) {
      verDiag = !verDiag;
      Serial.println(verDiag ? F("Diagnostico activado.") : F("Diagnostico desactivado."));
    } else if (!strcmp(linea, "BORRAR_PRUEBA")) {
      memset(&d, 0, sizeof(d)); sesionCreada = false; segBateria = segUsb = 0;
      const bool ok = montado && escribir() && escribir(); // deja A y B a cero
      Serial.println(ok ? F("Prueba borrada. El contador empieza de cero.")
                        : F("ERROR: no se pudo borrar el archivo."));
    } else if (largo) Serial.println(F("Comandos: VER | DIAG | BORRAR_PRUEBA"));
  }

 public:
  bool diagnostico() const { return verDiag; }

  void begin() {
    motivoArranque = readResetReason();
    montado = InternalFS.begin();
    if (!montado) return;
    Datos a{}, b{};
    const bool okA = leer(0, a), okB = leer(1, b);
    if (okA && okB) d = (a.secuencia > b.secuencia) ? a : b;
    else if (okA) d = a;
    else if (okB) d = b;
    else memset(&d, 0, sizeof(d));
    ultimoSegundo = ultimoGuardado = millis();
  }

  // bateriaConocida/mvBat/pctBat: lectura real del MAX17048 si existe; si no, no se guarda nada.
  // puedeEscribir: false mientras el ADC mide, para no bloquear la adquisicion con la flash.
  void actualizar(uint32_t ahora, bool puedeEscribir, bool bateriaConocida, uint16_t mvBat, int16_t pctBat) {
    if (bateriaConocida) { mv = mvBat; pct = pctBat; }
    while (ahora - ultimoSegundo >= 1000UL) {
      ultimoSegundo += 1000UL;
      if (hayUsb()) ++segUsb; else ++segBateria;
    }
    if (ahora - ultimoGuardado >= GUARDAR_MS) { ultimoGuardado = ahora; pendiente = true; }
    if (pendiente && puedeEscribir && montado) {
      volcar();
      pendiente = !escribir();
    }
    // Informe al abrir el monitor serie y despues cada 30 s.
    const bool abierta = static_cast<bool>(Serial);
    if (abierta && (!serieAbierta || ahora - ultimoInforme >= 30000UL)) informe();
    serieAbierta = abierta;
  }

  void atender() {
    while (Serial && Serial.available() > 0) {
      const int ch = Serial.read();
      if (ch == '\r' || ch == '\n') { linea[largo] = 0; ejecutar(); largo = 0; }
      else if (largo < sizeof(linea) - 1 && ch != ' ') linea[largo++] = static_cast<char>(ch);
    }
  }

  void informe() {
    ultimoInforme = millis();
    if (!Serial) return;
    char t[96], a[24], b[24], m[64];
    Serial.println(F("===== AERIQ PRUEBA DE AUTONOMIA ====="));
    if (!montado) { Serial.println(F("ERROR: no se pudo montar la flash interna.")); return; }
    uint32_t totalBat = d.segBateriaAntiguas, totalUsb = d.segUsbAntiguas;
    if (d.sesionesAntiguas) {
      hms(d.segBateriaAntiguas, a, sizeof(a)); hms(d.segUsbAntiguas, b, sizeof(b));
      snprintf(t, sizeof(t), "(%lu sesiones antiguas) bateria=%s usb=%s",
               static_cast<unsigned long>(d.sesionesAntiguas), a, b);
      Serial.println(t);
    }
    for (uint8_t i = 0; i < d.total; ++i) {
      const Sesion &s = d.s[i];
      const bool actual = sesionCreada && i == d.total - 1;
      totalBat += s.segBateria; totalUsb += s.segUsb;
      hms(s.segBateria, a, sizeof(a)); hms(s.segUsb, b, sizeof(b)); motivoTexto(s.motivo, m, sizeof(m));
      snprintf(t, sizeof(t), "S%02u bateria=%s usb=%s arranque=%s", i + 1, a, b, m);
      Serial.print(t);
      if (s.pctUltimo >= 0) { Serial.print(F("ultimo=")); Serial.print(s.pctUltimo); Serial.print(F("% "));
                              Serial.print(s.mvUltimo); Serial.print(F("mV ")); }
      Serial.println(actual ? F("<- ESTA SESION") : F(""));
    }
    if (!sesionCreada) { // esta sesion aun no tiene un minuto guardado
      hms(segBateria, a, sizeof(a)); hms(segUsb, b, sizeof(b));
      snprintf(t, sizeof(t), "Esta sesion (aun sin guardar): bateria=%s usb=%s", a, b);
      Serial.println(t);
    }
    hms(totalBat, a, sizeof(a)); hms(totalUsb, b, sizeof(b));
    snprintf(t, sizeof(t), "TOTAL CON BATERIA = %s (%lu s)", a, static_cast<unsigned long>(totalBat));
    Serial.println(t);
    snprintf(t, sizeof(t), "TOTAL CON USB     = %s", b);
    Serial.println(t);
    snprintf(t, sizeof(t), "Guardados=%lu. Comandos: VER | DIAG | BORRAR_PRUEBA",
             static_cast<unsigned long>(d.secuencia));
    Serial.println(t);
    Serial.println(F("====================================="));
  }
};
}
