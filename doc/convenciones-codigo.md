# Convenciones de código y comentarios

Cómo se comenta el código de AERIQ (web, PHP, Android y firmware). Sigue la guía de notación del curso (`notation_guide`) y las reglas de diseño lógico (`Logical_Design_RE_Rules_v3`): firmas independientes del lenguaje, un comentario en caja por función y comentarios solo donde ayudan a entender.

## 1. Cabecera de cada archivo

Todos los archivos fuente empiezan con la misma cabecera. `Descripción` dice **qué responsabilidad tiene el archivo**, en una frase:

```php
/*
 * Fichero: AeriqCore.php
 * Autor: Codigo Norte
 * Descripción: Casos de uso del dominio: permisos, campañas, equipo, sensores, ingesta, informes, mapa y solicitudes.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
```

En SQL y Python la cabecera usa `#` o `--`; en HTML y CSS, su comentario propio.

## 2. Bloques

Los archivos largos se dividen en bloques temáticos. Cada bloque se abre con un comentario que dice qué agrupa y la regla principal que cumple:

```php
// ================================================================
// BLOQUE · Ingesta de lecturas desde Android
// Este bloque: única vía de escritura de mediciones: idempotente por eventId, valida rango y unidad de
// cada magnitud y guarda las descartadas con su motivo.
// ================================================================
```

Llevan bloques los archivos con muchas funciones de temas distintos: `AeriqCore.php`, `Asistente.php`, `AuthCore.php`, `AeriqRepository.php`, `portal.js`, `public-map.js`, `aeriq-domain.js`, `app.js`, `MainActivity.java`, `PublicMapScreen.java`, `WorkScreens.java`, `DesignScreens.java`, `NoticeScreens.java` y `PublicReadings.java`.

## 3. Caja con la firma lógica de cada función

Cada función o método empieza con una caja que contiene su firma en la notación de la guía (§12). La caja es igual en PHP, JavaScript y Java (comentarios `//`); en C++ y Python, en su estilo.

### Funciones

Forma de una línea, `entradas --> nombre() --> salidas`:

```php
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// id: N --> aeriq_access() --> Acceso | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_access(int $id): array {
```

Cuando la línea es muy larga se usa la forma multilínea:

```php
// ----------------------------------------------------------------
//
// user: Usuario, action: Text, method: Text, filters: FiltrosPanel
//     -->
//         aeriq_portal_access()
//     <--
// Acceso | Error{ msg: Text }
//
// Aplica la política de permisos del portal según la operación solicitada.
//
// ----------------------------------------------------------------
```

### Métodos (Java y clases PHP)

Siempre en forma multilínea, con la visibilidad delante (`+` público, `-` privado) y la flecha interna detrás del nombre:

| Flecha interna | Significado |
|---|---|
| `<--` | lee el estado del objeto sin cambiarlo |
| `-->` | cambia el estado del objeto o tiene efectos laterales (base de datos, interfaz, red…) |
| `--x` | no usa el estado del objeto (estático) |

```java
// ----------------------------------------------------------------
//
// # effects: lee o escribe la base de datos local
// + owner: Z, event: Text, payload: Text
//     -->
//         add() -->
//
// ----------------------------------------------------------------
public void add(long owner, String event, String payload) {
```

Si el método no tiene entradas o no devuelve nada, se omite la flecha izquierda correspondiente.

### Efectos

La línea `# effects:` va justo encima de la firma cuando la función hace algo además de devolver un valor: leer o escribir la base de datos, acceder a la red, enviar correo, modificar la página o la interfaz, usar el Bluetooth o el GPS, escribir archivos o la sesión.

### Descripción

Debajo de la firma, separada por una línea vacía, va una frase solo si aporta algo que la firma no dice (una regla, un motivo). No se escriben descripciones de relleno del tipo «procesa X y devuelve el resultado».

## 4. Tipos

Tipos básicos de la guía: `N` (natural), `Z` (entero), `R` (real), `B` (booleano), `Text`, `Date` (`YYYY-MM-DD`) y `DateTime` (ISO-8601 en UTC). Colecciones `[ T ]`, `Set[ T ]`, `Map[ K, V ]`; opcional `None | T`; error `T | Error{ msg: Text }`; operación sin resultado que puede fallar `0 | Error{ msg: Text }`.

Tipos de dominio (definidos en `doc/aeriq_business_logic_design.md`): `Acceso`, `FiltrosPanel`, `ResultadoMapa`, `MedicionMapa`, `LecturaInforme`, `DatosSolicitud`, etc.

Tipos genéricos usados en las firmas cuando la estructura no tiene un nombre de dominio:

| Tipo | Qué es |
|---|---|
| `Datos` | objeto o array asociativo con campos (respuesta JSON, fila agregada, configuración) |
| `Fila` | una fila devuelta por una consulta (una lectura, una campaña…) |
| `Usuario` | la cuenta autenticada tal como la devuelve `auth_find()` / `AeriqAuthManager.User` |
| `Punto` | par de coordenadas `{ lat: R, lon: R }` |
| `Opciones` | objeto de opciones de una función JavaScript |
| `Elemento` / `Evento` | nodo y evento del DOM (web) |
| `Vista`, `Contexto`, `Lienzo`, `Imagen` | `View`, `Context`, `Canvas` y `Bitmap`/`Drawable` de Android |

En Java los errores se escriben con el nombre de la excepción (`0 | JSONException`); en PHP y JavaScript, como `Error{ msg: Text }`.

## 5. Comentarios dentro del código

El código debe entenderse solo (§10). Dentro de una función solo se comenta lo que no es evidente: una regla de negocio, un caso límite, el motivo de una decisión. Ejemplo:

```php
// Un admin de campaña sin campaña no concede permisos: si no, vería toda la organización.
if ($a['rol']==='admin_campana' && !$a['campana_id']) $a['permisos']=[];
```

No llevan caja las funciones auxiliares de una línea definidas dentro de otra función ni los métodos triviales de una línea que sobrescriben una clase de Android (`getOpacity()`, `setAlpha()`…).

## 6. Estructura de carpetas

La rúbrica y las guías no fijan una estructura de carpetas concreta; solo piden que la arquitectura esté en el repositorio y coincida con el código. La estructura actual y sus capas están en `doc/arquitectura.md` y en `CLAUDE.md`. En la web, el servidor separa la lógica de negocio (`server/`, `business_logic/`) del acceso a datos (`database/`) y de la comunicación (`communication/`, endpoints `*.php`); el cliente tiene su lógica falsa para invocar las funciones (`aeriq-client.js` como proxy y `scripts/tests/preview-aeriq.js` con respuestas ficticias).
