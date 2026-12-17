# Base de datos de AERIQ

Esta carpeta define la estructura y los datos de AERIQ en MariaDB. Incluye la instalación inicial, una actualización para bases anteriores y datos simulados opcionales para probar campañas, dispositivos, mediciones y solicitudes.

Para instalar la base hacen falta dos archivos, y sirven en cualquier ordenador o servidor (Plesk, XAMPP, MariaDB local…):

| Archivo | Qué hace | ¿Obligatorio? |
|---|---|---|
| [1-instalar.sql](1-instalar.sql) | **Borra** todo lo que haya en la base e instala las 33 tablas, las 4 vistas, los catálogos (roles, permisos, magnitudes, servicios…), la organización **AERIQ Gandia** y el admin principal. | Sí |
| [3-actualizar.sql](3-actualizar.sql) | Pone al día una base **con datos** sin borrar nada: rangos y motivo de descarte de las mediciones (HU35), tablas de mensajes internos (HU36) y chat de las solicitudes (respuestas desde el panel y mensajes del solicitante). Solo si la base se instaló antes del 6 de diciembre de 2026. Se puede repetir. | Solo en bases antiguas |
| [2-simulacion.sql](2-simulacion.sql) | Añade datos de prueba: 3 campañas con un perfil de calidad del aire cada una (bueno, regular y malo), 3 AERIQ simulados con 90 lecturas de las últimas 24 h (y 2 descartadas de ejemplo, guardadas como no válidas), 4 cuentas de prueba y 3 solicitudes. No borra nada y se puede repetir. | No |
| [4-simulacion-ciudades.sql](4-simulacion-ciudades.sql) | Añade recorridos **simulados** de ozono y temperatura por calles reales de la Safor (Gandia centro, Grau, playa, paseo marítimo, campus UPV, puerto y Venècia, Palmera, Miramar, Guardamar, Bellreguard) y de ciudades de España y Andorra la Vella. Hay una temperatura cada 14 m, así el mapa de temperatura no deja huecos en el recorrido. Sigue la densidad de edificios de OpenStreetMap: el centro construido es más caluroso y las afueras y los campos, más frescos (unos 4 °C de diferencia). Una campaña pública «Simulación · …» por zona y un operador con la cuenta desactivada. No toca las mediciones reales ni borra nada; al repetirlo, las lecturas vuelven a las últimas 20 h. Se genera con `scripts/generar-simulacion-ciudades.py`. | No |

Los archivos no llevan escrito el nombre de la base: se instalan en la que tengas seleccionada (`mcalgar2_pbio`, `jcatsen_pbio`…).

## Instalar en phpMyAdmin

1. Entra en phpMyAdmin y pulsa en tu base en la columna de la izquierda.
2. Abre la pestaña **Importar**, elige `1-instalar.sql` y pulsa **Importar**.
3. Si quieres datos de prueba, repite el paso 2 con `2-simulacion.sql`.
4. Comprueba que `server/SDBaseDatos.php` del servidor apunta a esa base con su usuario y contraseña. Ese archivo no se sube al repositorio.
5. Si tenías la web abierta, cierra sesión y vuelve a entrar.

## Cuentas

Todas tienen la contraseña `1234`. Cámbiala si la web es pública.

| Correo | Rol | Campaña | Lo crea |
|---|---|---|---|
| `gandia@gmail.com` | Admin principal (Marina) | Todas | `1-instalar.sql` |
| `analista.simulacion@aeriq.example` | Admin de campaña (Marta) | Paseo por el campus | `2-simulacion.sql` |
| `operador.simulacion@aeriq.example` | Operador (Pau) | Paseo por el campus | `2-simulacion.sql` |
| `operadora.simulacion@aeriq.example` | Operadora (Lucía) | Playa de Gandia | `2-simulacion.sql` |
| `operador3.simulacion@aeriq.example` | Operador (Álex) | Recinto municipal (privada) | `2-simulacion.sql` |
| `operadora.avenida.simulacion@aeriq.example` | Operadora (Nuria) | Paseo por el campus | `2-simulacion.sql` |
| `operador.parque.simulacion@aeriq.example` | Operador (Iker) | Paseo por el campus | `2-simulacion.sql` |
| `operadora.interior.simulacion@aeriq.example` | Operadora (Sara) | Paseo por el campus | `2-simulacion.sql` |

Perfiles de los datos simulados (sirven para enseñar el informe y el mapa en los tres escenarios):

| Campaña | Perfil | Qué se ve |
|---|---|---|
| Paseo por el campus | Bueno | Todo por debajo del umbral medio (60 ppb). Sin picos. |
| Playa de Gandia | Regular | Buena de madrugada, regular el resto del día (umbrales propios 55/90). Picos moderados. |
| Recinto municipal (privada) | Malo | Mala por la mañana y por la tarde, con picos por encima de 100 ppb. |

Perfiles de informe en el campus: además, la campaña del campus tiene tres AERIQ simulados con una semana de lecturas de ozono por hora (168 cada uno) y temperatura cada 3 horas, para comparar curvas en el informe (elige los sensores en «Dispositivos»):

| Sensor | Perfil | Qué se ve |
|---|---|---|
| AERIQ simulado · avenida (Nuria) | Pico de tarde | Noches limpias y subida diaria hasta 72-88 ppb hacia las 15-16 h: supera el umbral moderado cada tarde, nunca el alto. |
| AERIQ simulado · parque (Iker) | Episodio | Semana tranquila (25-45 ppb) con un episodio de dos días (hace 2 y 3 días) que llega a unos 120 ppb. |
| AERIQ simulado · interior (Sara) | Interior | Casi plano y bajo (8-21 ppb), sensor fijo en un aula ventilada. |

El valor de cada lectura depende de su hora local, así que el veredicto por franjas sale igual a cualquier hora. Para volver a ponerlas en las últimas 24 h, importa otra vez `2-simulacion.sql`.

Cada operador lleva un solo AERIQ. Las campañas de la playa y del recinto aún no tienen admin: el admin principal se lo puede asignar desde **Mi panel**.

## Pasar la base de un ordenador a otro

Hay dos casos:

- **Instalación nueva** (sin datos que conservar): importa `1-instalar.sql` y, si quieres, `2-simulacion.sql` en el otro ordenador.
- **Con los datos reales** (cuentas, campañas y mediciones):
  1. En el ordenador de origen, selecciona la base y abre **Exportar**. Elige el método *Rápido* y el formato *SQL*, y guarda el archivo.
  2. En el destino, crea una base vacía (o selecciona una existente) e importa ese archivo en **Importar**.

  Ese archivo contiene correos y hashes de contraseñas: no lo subas a Git.

## Roles y permisos

| Rol | Código | Permisos |
|---|---|---|
| Admin principal | `admin` | `campanas.gestionar`, `solicitudes.gestionar` |
| Admin de campaña | `admin_campana` | `mapa.organizacion`, `informes.ver`, `equipo.gestionar`, `datos.exportar` |
| Operador | `trabajador` | `mapa.organizacion`, `mediciones.registrar` |
| Visitante | `visitante` | Solo el mapa público |

Cada cuenta, salvo el admin principal, pertenece a una sola campaña (`usuarios.campana_id`). Una campaña está *programada*, *activa* o *finalizada* según sus fechas de inicio y fin. La web lo calcula, así que no hay que tocar nada a mano.

## Cambiar la estructura

Edita `1-instalar.sql`, que es la única definición de la base. Si cambias la estructura de una base que ya tiene datos que quieres conservar, escribe el `ALTER TABLE` a mano y apúntalo en el mensaje del commit.

---

## Autoría y copyright

Proyecto académico realizado para la asignatura **Proyecto de Biometría y Medio Ambiente** del **Grado en Tecnologías Interactivas de la Universitat Politècnica de València (UPV)**.

Desarrollado por:

- **Joan Catalá**
- **Matilde Calleja**
- **Lucía Díaz**
- **Enrique Buerbaum**
- **Sergio García**

© 2026 Joan Catalá, Matilde Calleja, Lucía Díaz, Enrique Buerbaum y Sergio García. Año de realización: 2026.
