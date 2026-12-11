/*
 * Fichero: PruebaAutonomia.ino
 * Autor: Codigo Norte
 * Descripción: Prueba de autonomia. Es el firmware NodoO3 sin cambios en el ciclo (sensor, ADC,
 *              anuncios BLE a +4 dBm y LEDs) para que el consumo sea el real, mas Registro.h,
 *              que guarda en la flash cuanto tiempo funciona con bateria. Solo para la prueba:
 *              despues hay que volver a cargar NodoO3.
 * Fecha: 2026-12-04
 * Copyright (c) 2026 Codigo Norte
 */

#include <bluefruit.h>
#include <stdio.h>
#include "Medidor.h"
#include "Protocolo.h"
#include "Consola.h"
#include "Bateria.h"
#include "Leds.h"
#include "Registro.h"

// Placa: Adafruit nRF52 BSP, SparkFun Pro nRF52840 Mini.
aeriq::Medidor medidor;
aeriq::Consola consola;
aeriq::Medida medida;
aeriq::Bateria bateria;
aeriq::Leds leds;
aeriq::Registro registro;
uint64_t dispositivo;
uint8_t secuencia = 0;
uint32_t inicioEstado = 0;
// Ciclo (tiempos en Protocolo.h): LEER -> OZONO y otra vez LEER. Cada 30 s, tras el ozono:
// PAUSA -> TEMPERATURA -> BATERIA. Un ciclo invalido anuncia el ESTADO y reposa (con la bateria si toca).
enum class Fase { LEER, OZONO, PAUSA, TEMPERATURA, BATERIA, ERROR, REPOSO };
Fase fase = Fase::LEER;
bool radioError = false;
bool medidaDisponible = false;
bool bateriaEnAnuncio = false; // Anuncio de bateria activo durante el reposo tras un error.
uint32_t ultimosExtras = 0;    // Ultima vez que se anunciaron temperatura y bateria.
bool extrasAlgunaVez = false;

// ----------------------------------------------------------------
//
// diagnosticar()
//
// Emite el estado y las medidas de diagnóstico disponibles..
//
// ----------------------------------------------------------------
void diagnosticar() {
  static uint32_t ultimo = 0;
  const uint32_t ahora = millis();
  // En esta prueba la linea de diagnostico solo sale tras el comando DIAG.
  if (!Serial || !registro.diagnostico() || !aeriq::transcurrido(ahora, ultimo, 2000)) return;
  char linea[300], textoBateria[32];
  if (bateria.conocida()) snprintf(textoBateria, sizeof(textoBateria), "BAT=%d%%(%umV)",
    static_cast<int>(bateria.porcentaje()), static_cast<unsigned>(bateria.milivoltios()));
  else snprintf(textoBateria, sizeof(textoBateria), "BAT=SIN_MEDIDOR");
  const float vg = medidor.voltaje(0), vr = medidor.voltaje(1), vt = medidor.voltaje(2);
  // Pista de cableado: si VREF no esta cerca de V+/2 pero otro canal si, los cables estan cruzados.
  const bool refMal = medidaDisponible && (vr < 1.3f || vr > 1.7f);
  const char *pista = !refMal ? "" : (vt > 1.3f && vt < 1.7f) ? " PISTA=cables_cruzados?"
    : (vg > 1.3f && vg < 1.7f && (vr < .2f || vr > 3.f)) ? " PISTA=VREF_suelto?" : " PISTA=VREF_mal";
  const int longitud = snprintf(linea, sizeof(linea),
    "AERIQ id=%08lX%08lX ciclo=%u %s VGAS=%ldmV VREF=%ldmV VTEMP=%ldmV DIF=%lduV O3=%uppb T=%dC O3raw=%ldppb O3filtro=%ldppb estado=0x%04X %s BLE=%s%s%s\r\n",
    static_cast<unsigned long>(dispositivo >> 32),
    static_cast<unsigned long>(dispositivo), static_cast<unsigned>(secuencia),
    !medidaDisponible ? "SIN_MEDIDA" : ((medida.estado & aeriq::VALIDA) ? "VALIDA" : "INVALIDA"),
    lroundf(vg * 1000.f), lroundf(vr * 1000.f), lroundf(vt * 1000.f),
    lroundf((vg - vr) * 1.e6f),
    static_cast<unsigned>(medida.ozono),
    static_cast<int>(medida.temperatura), lroundf(medida.ozonoInstantaneo),
    lroundf(medida.ozonoFiltrado), static_cast<unsigned>(medida.estado), textoBateria,
    radioError ? "ERROR" : "OK", consola.midiendoCero() ? " MIDIENDO_CERO" : "", pista);
  // No esperar a que el host USB abra el puerto ni a que se vacie el buffer.
  if (longitud > 0 && longitud < static_cast<int>(sizeof(linea)) &&
      Serial.availableForWrite() >= longitud) {
    Serial.write(reinterpret_cast<const uint8_t*>(linea), longitud);
    ultimo = ahora;
  }
}

// ----------------------------------------------------------------
//
// tipo: N, valor: N --> publicar() --> B
//
// Codifica y publica la medida en el canal configurado.
//
// ----------------------------------------------------------------
bool publicar(uint8_t tipo, uint16_t valor) {
  Bluefruit.Advertising.stop();
  Bluefruit.Advertising.clearData();
  Bluefruit.ScanResponse.clearData();
  uint8_t paquete[25], estado[28];
  aeriq::anuncio(tipo, secuencia, valor, paquete);
  aeriq::extension(dispositivo, secuencia, medida.estado, estado);
  const bool datos = Bluefruit.Advertising.addFlags(BLE_GAP_ADV_FLAGS_LE_ONLY_GENERAL_DISC_MODE)
    && Bluefruit.Advertising.addManufacturerData(paquete, sizeof(paquete))
    && Bluefruit.ScanResponse.addData(0x21, estado, sizeof(estado));
  if (!datos) return false;
  return Bluefruit.Advertising.start(0);
}

// ----------------------------------------------------------------
//
// setup()
//
// Inicializa el hardware y los servicios del firmware..
//
// ----------------------------------------------------------------
void setup() {
  Serial.begin(115200);
  // LED y medidor de bateria funcionan aunque falle la radio.
  leds.begin(millis());
  bateria.begin();
  // DEVICEID es el identificador de fabrica, no una direccion BLE ni una clave.
  dispositivo = (static_cast<uint64_t>(NRF_FICR->DEVICEID[1]) << 32)
    | NRF_FICR->DEVICEID[0];
  const bool radioOk = Bluefruit.begin();
  registro.begin(); // monta la flash y carga el contador guardado (cuenta aunque falle la radio)
  if (!radioOk) { radioError = true; return; }
  Bluefruit.setName("AERIQ");
  Bluefruit.setTxPower(4);
  Bluefruit.Advertising.setType(BLE_GAP_ADV_TYPE_NONCONNECTABLE_SCANNABLE_UNDIRECTED);
  Bluefruit.Advertising.setInterval(160, 160); // Unidades 0.625 ms: 100 ms.
  medidor.begin();
  consola.begin(medidor.calibrado()); // carga cero/span guardados en flash
  medidor.iniciar();
}

// ----------------------------------------------------------------
//
// loop()
//
// Ejecuta un ciclo de la máquina de estados y atiende las tareas pendientes..
//
// ----------------------------------------------------------------
void loop() {
  // Los comandos de calibracion no se atienden aqui (VER | DIAG | BORRAR_PRUEBA); la calibracion
  // guardada por NodoO3 si se carga en setup().
  registro.atender();
  diagnosticar();
  const uint32_t ahora = millis();
  bateria.actualizar(ahora);
  leds.actualizar(ahora, bateria.porcentaje());
  // No escribe en la flash mientras el ADC esta midiendo (fase LEER).
  registro.actualizar(ahora, radioError || fase != Fase::LEER, bateria.conocida(),
                      bateria.milivoltios(), bateria.porcentaje());
  if (radioError) return;
  switch (fase) {
    case Fase::LEER:
      if (medidor.actualizar(medida)) {
        medidaDisponible = true;
        consola.ciclo(medidor.calibrado(), medidor.voltaje(0), medidor.voltaje(1),
                      medidor.voltaje(2), medidor.saturadoUltimoCiclo());
        ++secuencia;
        const bool valida = (medida.estado & aeriq::VALIDA) != 0;
        radioError = !publicar(valida ? aeriq::TIPO_O3 : aeriq::TIPO_ESTADO,
                               valida ? medida.ozono : medida.estado);
        fase = valida ? Fase::OZONO : Fase::ERROR;
        inicioEstado = millis();
      }
      break;
    case Fase::OZONO:
      if (aeriq::transcurrido(ahora, inicioEstado, aeriq::OZONO_MS)) {
        Bluefruit.Advertising.stop();
        // El ozono va en cada ciclo; temperatura y bateria solo cada 30 s.
        if (aeriq::tocaExtras(ahora, ultimosExtras, extrasAlgunaVez)) {
          ultimosExtras = ahora; extrasAlgunaVez = true;
          fase = Fase::PAUSA; inicioEstado = ahora;
        } else siguienteCiclo();
      }
      break;
    case Fase::PAUSA:
      if (aeriq::transcurrido(ahora, inicioEstado, aeriq::PAUSA_MS)) {
        // La temperatura se mide en cada ciclo (compensa el ozono); aqui solo se publica la del ultimo.
        radioError = !publicar(aeriq::TIPO_TEMPERATURA,
                              static_cast<uint16_t>(medida.temperatura));
        fase = Fase::TEMPERATURA; inicioEstado = millis();
      }
      break;
    case Fase::TEMPERATURA:
      if (aeriq::transcurrido(ahora, inicioEstado, aeriq::TEMPERATURA_MS)) {
        Bluefruit.Advertising.stop();
        // Sin medidor no se anuncia nada: la bateria no se inventa.
        if (bateria.conocida()) {
          radioError = !publicar(aeriq::TIPO_BATERIA, static_cast<uint16_t>(bateria.porcentaje()));
          fase = Fase::BATERIA; inicioEstado = millis();
        } else siguienteCiclo();
      }
      break;
    case Fase::BATERIA:
      if (aeriq::transcurrido(ahora, inicioEstado, aeriq::BATERIA_MS)) {
        Bluefruit.Advertising.stop(); siguienteCiclo();
      }
      break;
    case Fase::ERROR:
      if (aeriq::transcurrido(ahora, inicioEstado, aeriq::OZONO_MS)) {
        Bluefruit.Advertising.stop(); fase = Fase::REPOSO; inicioEstado = ahora;
        // Tras un ciclo invalido se reposa; si toca, se aprovecha para anunciar la bateria.
        if (bateria.conocida() && aeriq::tocaExtras(ahora, ultimosExtras, extrasAlgunaVez)) {
          ultimosExtras = ahora; extrasAlgunaVez = true;
          radioError = !publicar(aeriq::TIPO_BATERIA, static_cast<uint16_t>(bateria.porcentaje()));
          bateriaEnAnuncio = !radioError;
        }
      }
      break;
    case Fase::REPOSO:
      // La publicidad se detiene antes de la siguiente adquisicion del ADC.
      if (bateriaEnAnuncio && aeriq::transcurrido(ahora, inicioEstado, aeriq::BATERIA_MS)) {
        Bluefruit.Advertising.stop(); bateriaEnAnuncio = false;
      }
      if (aeriq::transcurrido(ahora, inicioEstado, aeriq::REPOSO_ERROR_MS)) siguienteCiclo();
      break;
  }
}

// Vuelve a medir. La publicidad ya esta parada: el ADC adquiere siempre con la radio en silencio.
// ----------------------------------------------------------------
//
// siguienteCiclo()
//
// ----------------------------------------------------------------
void siguienteCiclo() {
  medidor.iniciar(); fase = Fase::LEER;
}
