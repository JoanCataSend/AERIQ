/*
 * Fichero: NodoO3.ino
 * Autor: Codigo Norte
 * Descripción: Programa del sensor: máquina de estados que mide y emite los anuncios BLE (sin delay()).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

#include <bluefruit.h>
#include <stdio.h>
#include "Medidor.h"
#include "Protocolo.h"
#include "Consola.h"
#include "Bateria.h"
#include "BateriaEstimada.h"
#include "Pitido.h"

// Placa: Adafruit nRF52 BSP, SparkFun Pro nRF52840 Mini.
aeriq::Medidor medidor;
aeriq::Consola consola;
aeriq::Medida medida;
aeriq::Bateria bateria;
aeriq::BateriaEstimada estimada; // % por tiempo de uso cuando no hay MAX17048
aeriq::Pitido pitido;       // Altavoz en el pin 30 (ver Pitido.h; los LED se quitaron)
// «Encontrar»: la app se conecta un momento y escribe la orden (ver Protocolo.h).
BLEService servicioBuscar(aeriq::UUID_BUSCAR_SERVICIO);
BLECharacteristic ordenBuscar(aeriq::UUID_BUSCAR_ORDEN);
volatile int16_t ordenPendiente = -1; // La escribe el callback BLE; la ejecuta loop().
bool buscarDisponible = false;        // Servicio creado: se anuncia como conectable.
bool estabaConectado = false;
bool anuncioConectable = false;      // El ultimo anuncio salio conectable (diagnostico).
uint32_t conectadoDesde = 0;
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

// Bateria que se anuncia: la del MAX17048 si esta conectado; si no, la
// estimada por tiempo de uso (100 h de autonomia medida), marcada con el bit BATERIA_ESTIMADA.
// ----------------------------------------------------------------
//
// porcentajeBateria() --> Z
//
// Porcentaje de bateria medido o, sin medidor, estimado.
//
// ----------------------------------------------------------------
int16_t porcentajeBateria() { return bateria.conocida() ? bateria.porcentaje() : estimada.porcentaje(); }
// ----------------------------------------------------------------
//
// valorAnuncioBateria() --> N
//
// Valor del anuncio de bateria (tipo 16): el % y, si es estimado, el bit BATERIA_ESTIMADA.
//
// ----------------------------------------------------------------
uint16_t valorAnuncioBateria() {
  return bateria.conocida() ? aeriq::valorBateria(static_cast<uint8_t>(bateria.porcentaje()), false)
                            : aeriq::valorBateria(estimada.porcentaje(), true);
}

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
  if (!Serial || !aeriq::transcurrido(ahora, ultimo, 2000)) return;
  char linea[300], textoBateria[32];
  if (bateria.conocida()) snprintf(textoBateria, sizeof(textoBateria), "BAT=%d%%(%umV)",
    static_cast<int>(bateria.porcentaje()), static_cast<unsigned>(bateria.milivoltios()));
  else snprintf(textoBateria, sizeof(textoBateria), "BAT=%u%%(estimada%s)",
    static_cast<unsigned>(estimada.porcentaje()), estimada.cargando() ? ",USB" : "");
  const float vg = medidor.voltaje(0), vr = medidor.voltaje(1), vt = medidor.voltaje(2);
  // Pista de cableado: si VREF no esta cerca de V+/2 pero otro canal si, los cables estan cruzados.
  const bool refMal = medidaDisponible && (vr < 1.3f || vr > 1.7f);
  const char *pista = !refMal ? "" : (vt > 1.3f && vt < 1.7f) ? " PISTA=cables_cruzados?"
    : (vg > 1.3f && vg < 1.7f && (vr < .2f || vr > 3.f)) ? " PISTA=VREF_suelto?" : " PISTA=VREF_mal";
  const int longitud = snprintf(linea, sizeof(linea),
    "AERIQ id=%08lX%08lX ciclo=%u %s VGAS=%ldmV VREF=%ldmV VTEMP=%ldmV DIF=%lduV O3=%uppb T=%dC O3raw=%ldppb O3filtro=%ldppb estado=0x%04X %s BLE=%s ENCONTRAR=%s%s%s\r\n",
    static_cast<unsigned long>(dispositivo >> 32),
    static_cast<unsigned long>(dispositivo), static_cast<unsigned>(secuencia),
    !medidaDisponible ? "SIN_MEDIDA" : ((medida.estado & aeriq::VALIDA) ? "VALIDA" : "INVALIDA"),
    lroundf(vg * 1000.f), lroundf(vr * 1000.f), lroundf(vt * 1000.f),
    lroundf((vg - vr) * 1.e6f),
    static_cast<unsigned>(medida.ozono),
    static_cast<int>(medida.temperatura), lroundf(medida.ozonoInstantaneo),
    lroundf(medida.ozonoFiltrado), static_cast<unsigned>(medida.estado), textoBateria,
    radioError ? "ERROR" : "OK",
    !buscarDisponible ? "no(servicio)" : Bluefruit.connected() > 0 ? "conectado"
      : anuncioConectable ? "listo" : "no(anuncio)",
    consola.midiendoCero() ? " MIDIENDO_CERO" : "", pista);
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
  // Conectable solo si nadie esta conectado (para «Encontrar»). Si no se puede, se anuncia como
  // antes, no conectable: la medida nunca se deja de anunciar por culpa de «Encontrar».
  if (buscarDisponible && Bluefruit.connected() == 0) {
    Bluefruit.Advertising.setType(BLE_GAP_ADV_TYPE_CONNECTABLE_SCANNABLE_UNDIRECTED);
    if (Bluefruit.Advertising.start(0)) { anuncioConectable = true; return true; }
    Bluefruit.Advertising.stop();
  }
  anuncioConectable = false;
  Bluefruit.Advertising.setType(BLE_GAP_ADV_TYPE_NONCONNECTABLE_SCANNABLE_UNDIRECTED);
  return Bluefruit.Advertising.start(0);
}

// ----------------------------------------------------------------
//
// conexion: N, caracteristica: BLECharacteristic, datos: [N], largo: N --> alRecibirOrden()
//
// Callback BLE de la orden de «Encontrar»: solo la guarda; la ejecuta loop().
//
// ----------------------------------------------------------------
void alRecibirOrden(uint16_t, BLECharacteristic *, uint8_t *datos, uint16_t largo) {
  if (largo >= 1) ordenPendiente = datos[0];
}

// ----------------------------------------------------------------
//
// ahora: N --> atenderBuscar()
//
// Ejecuta la orden recibida y corta la conexion si la app no la cierra en CONEXION_MAX_MS.
//
// ----------------------------------------------------------------
void atenderBuscar(uint32_t ahora) {
  const int16_t orden = ordenPendiente;
  if (orden >= 0) {
    ordenPendiente = -1;
    if (orden == aeriq::ORDEN_PITAR) pitido.pitar(ahora, aeriq::PITIDO_BUSCAR_MS);
    else if (orden == aeriq::ORDEN_PARAR) pitido.parar();
  }
  const bool conectado = Bluefruit.connected() > 0;
  if (conectado && !estabaConectado) conectadoDesde = ahora;
  estabaConectado = conectado;
  if (conectado && aeriq::transcurrido(ahora, conectadoDesde, aeriq::CONEXION_MAX_MS)) {
    for (uint16_t h = 0; h < BLE_MAX_CONNECTION; ++h)
      if (Bluefruit.connected(h)) Bluefruit.disconnect(h);
    conectadoDesde = ahora; // No repetir la desconexion en cada vuelta.
  }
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
  // Altavoz y medidor de bateria funcionan aunque falle la radio.
  pitido.begin();
  pitido.pitarAlEmpezar(aeriq::PITIDO_ARRANQUE_MS); // «pip pip» al entrar en loop(): encendido y altavoz bien
  bateria.begin();
  estimada.begin(millis());
  consola.usarBateria(estimada);
  consola.usarPitido(pitido);
  // DEVICEID es el identificador de fabrica, no una direccion BLE ni una clave.
  dispositivo = (static_cast<uint64_t>(NRF_FICR->DEVICEID[1]) << 32)
    | NRF_FICR->DEVICEID[0];
  if (!Bluefruit.begin()) { radioError = true; return; }
  Bluefruit.setName("AERIQ");
  Bluefruit.setTxPower(4);
  Bluefruit.autoConnLed(false); // Sin LED: el azul de la placa no parpadea al anunciar.
  Bluefruit.Advertising.setType(BLE_GAP_ADV_TYPE_NONCONNECTABLE_SCANNABLE_UNDIRECTED);
  Bluefruit.Advertising.setInterval(160, 160); // Unidades 0.625 ms: 100 ms.
  Bluefruit.Advertising.restartOnDisconnect(false); // Los anuncios los arranca la maquina de estados.
  // Servicio «Encontrar». Si falla, el sensor sigue igual que antes (anuncios no conectables).
  if (servicioBuscar.begin() == ERROR_NONE) {
    ordenBuscar.setProperties(CHR_PROPS_WRITE | CHR_PROPS_WRITE_WO_RESP);
    ordenBuscar.setPermission(SECMODE_NO_ACCESS, SECMODE_OPEN);
    ordenBuscar.setFixedLen(1);
    ordenBuscar.setWriteCallback(alRecibirOrden);
    buscarDisponible = ordenBuscar.begin() == ERROR_NONE;
  }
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
  consola.atender(medidor.calibrado());
  diagnosticar();
  const uint32_t ahora = millis();
  bateria.actualizar(ahora);
  estimada.actualizar(ahora, radioError || fase != Fase::LEER);
  pitido.actualizar(ahora);
  if (radioError) return;
  atenderBuscar(ahora);
  switch (fase) {
    case Fase::LEER:
      // Con el movil conectado la radio no calla: se espera y se mide de nuevo al desconectarse.
      if (estabaConectado) { medidor.iniciar(); break; }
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
        // Con medidor, su %; sin medidor, el estimado por tiempo de uso (con el bit BATERIA_ESTIMADA).
        radioError = !publicar(aeriq::TIPO_BATERIA, valorAnuncioBateria());
        fase = Fase::BATERIA; inicioEstado = millis();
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
        if (aeriq::tocaExtras(ahora, ultimosExtras, extrasAlgunaVez)) {
          ultimosExtras = ahora; extrasAlgunaVez = true;
          radioError = !publicar(aeriq::TIPO_BATERIA, valorAnuncioBateria());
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
