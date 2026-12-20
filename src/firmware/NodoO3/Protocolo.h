/*
 * Fichero: Protocolo.h
 * Autor: Codigo Norte
 * Descripción: Contrato BLE: construcción de los anuncios iBeacon y de la extensión de estado.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

#pragma once
#include <stdint.h>
#include <string.h>

namespace aeriq {
constexpr uint8_t TIPO_O3 = 14, TIPO_TEMPERATURA = 12, TIPO_ESTADO = 15, TIPO_BATERIA = 16;
// e3b44c20-3f02-4d76-9cb2-bdcb3105a001, orden BLE (LSB primero).
constexpr uint8_t UUID_ESTADO[16] = {
  0x01,0xa0,0x05,0x31,0xcb,0xbd,0xb2,0x9c,
  0x76,0x4d,0x02,0x3f,0x20,0x4c,0xb4,0xe3
};
// «Encontrar» desde la app: servicio GATT e3b44c20-3f02-4d76-9cb2-bdcb3105b001 con la orden
// ...b002 (1 byte: ORDEN_PITAR suena PITIDO_BUSCAR_MS, ORDEN_PARAR lo calla). Ver ble/SensorFinder.java.
constexpr uint8_t UUID_BUSCAR_SERVICIO[16] = {
  0x01,0xb0,0x05,0x31,0xcb,0xbd,0xb2,0x9c,
  0x76,0x4d,0x02,0x3f,0x20,0x4c,0xb4,0xe3
};
constexpr uint8_t UUID_BUSCAR_ORDEN[16] = {
  0x02,0xb0,0x05,0x31,0xcb,0xbd,0xb2,0x9c,
  0x76,0x4d,0x02,0x3f,0x20,0x4c,0xb4,0xe3
};
constexpr uint8_t ORDEN_PARAR = 0, ORDEN_PITAR = 1;
// La app se conecta, escribe la orden y se va; si no se va, el sensor corta a los 4 s.
constexpr uint32_t CONEXION_MAX_MS = 4000;
// Incluye los dos bytes del fabricante; Android los separa del payload.
// ----------------------------------------------------------------
//
// tipo: N, secuencia: N, valor: N --> anuncio() --> [ N ]_25
//
// ----------------------------------------------------------------
inline void anuncio(uint8_t tipo, uint8_t secuencia, uint16_t valor, uint8_t out[25]) {
  out[0] = 0x4c; out[1] = 0; out[2] = 2; out[3] = 0x15;
  memcpy(out + 4, "EPSG-GTI-PROY-3A", 16);
  out[20] = tipo; out[21] = secuencia;
  out[22] = valor >> 8; out[23] = valor & 255;
  out[24] = static_cast<uint8_t>(-53); // RSSI de referencia; potencia radio +4 dBm.
}
// ----------------------------------------------------------------
//
// id: N, secuencia: N, estado: N --> extension() --> [ N ]_28
//
// ----------------------------------------------------------------
inline void extension(uint64_t id, uint8_t secuencia, uint16_t estado, uint8_t out[28]) {
  memcpy(out, UUID_ESTADO, 16);
  out[16] = 1; // Version del protocolo de estado.
  out[17] = secuencia;
  for (uint8_t i = 0; i < 8; ++i) out[18+i] = id >> (56-8*i);
  out[26] = estado >> 8; out[27] = estado & 255;
}
// ----------------------------------------------------------------
//
// ahora: N, inicio: N, intervalo: N --> transcurrido() --> B
//
// Indica si ha transcurrido el intervalo desde el instante inicial.
//
// ----------------------------------------------------------------
inline bool transcurrido(uint32_t ahora, uint32_t inicio, uint32_t intervalo) {
  return static_cast<uint32_t>(ahora - inicio) >= intervalo;
}

// ---- Ciclo de publicacion ----
// El ozono es la medida principal: cada ciclo mide (~300 ms con la radio parada) y anuncia el O3.
// Temperatura y bateria cambian despacio: se anuncian solo cada EXTRAS_PERIODO_MS, tras el ozono.
// Ciclo normal ~1.5 s; uno con extras, ~4.2 s (la bateria va siempre: medida o estimada).
constexpr uint32_t OZONO_MS = 1200, PAUSA_MS = 300, TEMPERATURA_MS = 1200, BATERIA_MS = 1200;
constexpr uint32_t EXTRAS_PERIODO_MS = 30000;
// Reposo tras un ciclo invalido: no se repite el estado sin parar mientras se revisa el cableado.
constexpr uint32_t REPOSO_ERROR_MS = 1500;
// true si toca anunciar temperatura y bateria: en el primer ciclo y despues cada EXTRAS_PERIODO_MS.
// ----------------------------------------------------------------
//
// ahora: N, ultimo: N, algunaVez: B --> tocaExtras() --> B
//
// Indica si corresponde anunciar temperatura y batería.
//
// ----------------------------------------------------------------
inline bool tocaExtras(uint32_t ahora, uint32_t ultimo, bool algunaVez) {
  return !algunaVez || transcurrido(ahora, ultimo, EXTRAS_PERIODO_MS);
}

// ---- Bateria: medidor MAX17048 por I2C (Qwiic) ----
// Registro SOC: porcentaje en 1/256 %. Se redondea y se limita a 0..100.
// ----------------------------------------------------------------
//
// soc: N --> porcentajeMax17048() --> N
//
// Convierte el registro SOC del MAX17048 a un porcentaje entero entre 0 y 100.
//
// ----------------------------------------------------------------
inline uint8_t porcentajeMax17048(uint16_t soc) {
  const uint32_t redondeado = (static_cast<uint32_t>(soc) + 128) >> 8;
  return redondeado > 100 ? 100 : static_cast<uint8_t>(redondeado);
}
// Registro VCELL: 78.125 uV por unidad = 5/64 mV.
// ----------------------------------------------------------------
//
// vcell: N --> milivoltiosMax17048() --> N
//
// Convierte el registro VCELL del MAX17048 a milivoltios.
//
// ----------------------------------------------------------------
inline uint16_t milivoltiosMax17048(uint16_t vcell) {
  return static_cast<uint16_t>((static_cast<uint32_t>(vcell) * 5) / 64);
}
// Registro VERSION: la familia MAX17048/49 responde 0x001X.
// ----------------------------------------------------------------
//
// version: N --> esMax1704x() --> B
//
// Comprueba si la versión identificada pertenece a la familia MAX1704x.
//
// ----------------------------------------------------------------
inline bool esMax1704x(uint16_t version) { return (version & 0xfff0) == 0x0010; }

// ---- Bateria estimada por tiempo de uso (cuando no hay MAX17048) ----
// La prueba de autonomia (PruebaAutonomia, dic. 2026) dio 105 h con bateria en una sola sesion con este
// mismo ciclo; se toman 100 h. El % es una estimacion: cuenta el tiempo, no mide la carga de la LiPo.
constexpr uint32_t AUTONOMIA_S = 100UL * 3600UL;
// Con USB la bateria se carga. No se ha medido la corriente de carga (el MCP73831 admite 15..500 mA):
// se supone carga completa en 2 h, es decir, cada segundo con USB devuelve 50 s de autonomia.
constexpr uint32_t CARGA_COMPLETA_S = 2UL * 3600UL;
constexpr uint32_t RECARGA_POR_SEGUNDO = AUTONOMIA_S / CARGA_COMPLETA_S;
// Bit del valor del anuncio de bateria: el % es estimado (sin medidor). Sin el bit, es del MAX17048.
constexpr uint16_t BATERIA_ESTIMADA = 0x0100;

// ----------------------------------------------------------------
//
// gastado: N, usb: B, segundos: N --> gastoBateria() --> N
//
// Segundos de autonomia ya gastados tras funcionar «segundos» con o sin USB.
//
// ----------------------------------------------------------------
inline uint32_t gastoBateria(uint32_t gastado, bool usb, uint32_t segundos) {
  if (gastado > AUTONOMIA_S) gastado = AUTONOMIA_S;
  if (usb) {
    if (segundos >= CARGA_COMPLETA_S) return 0;
    const uint32_t recarga = segundos * RECARGA_POR_SEGUNDO;
    return recarga >= gastado ? 0 : gastado - recarga;
  }
  return segundos >= AUTONOMIA_S - gastado ? AUTONOMIA_S : gastado + segundos;
}
// ----------------------------------------------------------------
//
// gastado: N --> porcentajeEstimado() --> N
//
// Porcentaje restante (0..100) redondeado hacia arriba: marca 0 % solo al agotar las 100 h.
//
// ----------------------------------------------------------------
inline uint8_t porcentajeEstimado(uint32_t gastado) {
  if (gastado >= AUTONOMIA_S) return 0;
  const uint32_t restante = AUTONOMIA_S - gastado;
  return static_cast<uint8_t>((restante * 100UL + AUTONOMIA_S - 1) / AUTONOMIA_S);
}
// ----------------------------------------------------------------
//
// porcentaje: N, estimada: B --> valorBateria() --> N
//
// Valor de 16 bits del anuncio de bateria: el % y, si es estimado, el bit BATERIA_ESTIMADA.
//
// ----------------------------------------------------------------
inline uint16_t valorBateria(uint8_t porcentaje, bool estimada) {
  return static_cast<uint16_t>(porcentaje > 100 ? 100 : porcentaje) | (estimada ? BATERIA_ESTIMADA : 0);
}

// Color del LED segun la bateria: verde > 60 %, azul 20..60 %, rojo < 20 %.
// Sin lectura ni estimacion (porcentaje < 0) no se enciende ninguno.
enum class Color : uint8_t { NINGUNO, ROJO, AZUL, VERDE };
// ----------------------------------------------------------------
//
// porcentaje: Z --> colorBateria() --> Color
//
// Asigna el color de aviso según el porcentaje de batería disponible.
//
// ----------------------------------------------------------------
inline Color colorBateria(int16_t porcentaje) {
  if (porcentaje < 0) return Color::NINGUNO;
  if (porcentaje > 60) return Color::VERDE;
  if (porcentaje >= 20) return Color::AZUL;
  return Color::ROJO;
}
// Destello corto cada periodo: casi no gasta bateria y se ve igual.
constexpr uint32_t DESTELLO_PERIODO_MS = 5000, DESTELLO_DURACION_MS = 80;
// ----------------------------------------------------------------
//
// ahora: N, inicio: N --> destelloEncendido() --> B
//
// Indica si el LED debe estar encendido durante el destello periódico.
//
// ----------------------------------------------------------------
inline bool destelloEncendido(uint32_t ahora, uint32_t inicio) {
  return static_cast<uint32_t>(ahora - inicio) % DESTELLO_PERIODO_MS < DESTELLO_DURACION_MS;
}
}
