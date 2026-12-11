<?php
/*
 * Fichero: AsistenteGuias.php
 * Autor: Codigo Norte
 * Descripción: Guías paso a paso que el asistente usa para explicar cómo se hace algo en la web y en la app.
 *              Sacadas de las pantallas reales; si cambia un botón o una pestaña, hay que cambiarlo aquí.
 * Fecha: 2026-12-10
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

const ASISTENTE_GUIAS=<<<'TXT'
Dónde está cada cosa:
- Web: «Iniciar sesión» arriba a la derecha. Con sesión, el enlace «Mi campaña» (o «Mi panel») abre el panel de la organización, con las pestañas Mi campaña, Equipo, Sensores, Informes y CSV y Mensajes (el administrador principal ve también Resumen, Campañas, Sensores por campaña y Solicitudes). El círculo con tus iniciales abre el menú de tu cuenta: «Mi cuenta» y cerrar sesión.
- App Android: pestañas de abajo Aprende, Mapa, Mi sensor (operadores), Panel (administradores) y Cuenta.
- Roles: el administrador principal crea campañas y nombra a su admin; el admin de campaña gestiona su equipo, sus sensores y sus informes; el operador lleva un sensor y mide. Las cuentas las crea siempre un administrador: no hay registro público.

Registrar un sensor nuevo y asignarlo a un operador (admin de campaña), desde la web:
1. Inicia sesión y entra en «Mi campaña».
2. Abre la pestaña «Sensores» (o pulsa «Registrar y asignar sensor» en Mi campaña).
3. Pulsa «Registrar sensor».
4. Escribe el nombre del dispositivo y su dirección BLE, con el formato AA:BB:CC:DD:EE:FF.
5. Elige el operador que lo llevará, o déjalo «Sin asignar».
6. Pulsa «Guardar». Aparecerá en la tabla de Sensores.

Registrar y asignar un sensor con el móvil (admin de campaña), desde la app:
1. Abre la pestaña «Panel» y pulsa «Asignar un sensor con el móvil».
2. Enciende el sensor y déjalo cerca del móvil, con Bluetooth activado.
3. Pulsa «Buscar sensores por Bluetooth» y elige el tuyo en la lista.
4. Escribe un nombre para el sensor.
5. Elige el operador y pulsa «Asignar». El sensor queda registrado en tu campaña al asignarlo.

Cambiar el operador de un sensor o darlo de baja (admin de campaña):
1. En el panel, pestaña «Sensores», pulsa «Editar / asignar» en la fila del sensor.
2. Cambia el operador, o apaga «En servicio» para darlo de baja.
3. Pulsa «Guardar». Un sensor dado de baja deja de aceptar lecturas y conserva las que ya tenía.

Añadir un operador al equipo (admin de campaña):
1. En el panel, abre la pestaña «Equipo».
2. Rellena nombre, apellidos, correo y, si quieres, teléfono.
3. Pulsa «Crear cuenta y enviar acceso temporal».
4. La persona recibe por correo una contraseña temporal y la tiene que cambiar la primera vez que entra.
Desde la tabla «Personas de la organización» puedes editar sus datos o reenviar la invitación.

Crear una campaña y nombrar a su admin (administrador principal):
1. En el panel, pestaña «Campañas»: escribe el nombre, la zona y las fechas de inicio y fin, y pulsa «Crear campaña».
2. Después, en la pestaña «Equipo», elige la campaña en «Campaña que gestionará», rellena los datos de la persona y pulsa «Crear cuenta y enviar acceso temporal».

Cambiar los umbrales o publicar la campaña en el mapa público (admin de campaña):
1. En el panel, pestaña «Mi campaña», baja hasta «Ajustes de la campaña».
2. Cambia el umbral moderado y el alto (en ppb) y la distancia de interpolación (de 20 a 50 m).
3. Activa o desactiva «Mapa público» para que cualquiera vea o no las mediciones de la campaña.
4. Pulsa «Guardar ajustes».

Generar un informe, un CSV o un PDF:
1. En el panel, abre «Informes y CSV».
2. Elige la magnitud (ozono, temperatura o las dos), cómo agrupar, la campaña, la zona y las fechas.
3. Pulsa «Generar informe».
4. Pulsa «Descargar CSV», o «Descargar informe en PDF» y en el diálogo de impresión elige «Guardar como PDF».

Medir con tu sensor (operador), desde la app:
1. Inicia sesión en la app con la cuenta de tu organización. El sensor te lo asigna antes tu admin de campaña.
2. Abre la pestaña «Mi sensor».
3. Enciende el sensor y acércalo al móvil: la app lo encuentra por Bluetooth. Permite Bluetooth y ubicación cuando te lo pida (la ubicación sitúa cada medición en el mapa).
4. Pulsa «Iniciar medición». Cada lectura se envía sola con su hora y su posición.
5. Para medir con el móvil bloqueado, quita las restricciones de batería a AERIQ en los ajustes de Android.
6. Cuando termines, pulsa «Detener medición».

Ver tus mediciones:
- En la app: pestaña «Mi sensor», «Ver historial». Desde ahí se puede exportar.
- En la web: panel, pestaña «Mi campaña», apartado «Tus últimas mediciones».

Mandar un mensaje a tu admin o a tu equipo:
1. En el panel, pestaña «Mensajes», pulsa «Nuevo mensaje».
2. Elige para quién es, escribe el asunto y el mensaje y pulsa «Enviar mensaje».
Los mensajes se ven en la web y en la app.

Cambiar tu contraseña o recuperarla:
1. En la web, pulsa el círculo con tus iniciales y entra en «Mi cuenta», pestaña «Contraseña».
2. Escribe la actual y la nueva dos veces: al menos 8 caracteres, con una mayúscula, una minúscula, un número y un símbolo.
3. Pulsa «Cambiar contraseña».
Si la has olvidado: en «Iniciar sesión» pulsa «¿Has olvidado tu contraseña?» y sigue el correo que te llega.

Pedir un kit o un estudio (organizaciones):
1. En la web, pulsa «Solicitar presupuesto».
2. Elige qué te interesa (comprar sensores, contratar un estudio o que te aconsejen) y el tipo de organización.
3. Rellena tus datos, dónde quieres medir y para qué.
4. Acepta el uso de los datos y pulsa «Enviar solicitud». Recibirás un número de referencia.

Consultar el mapa de ozono (cualquiera, sin cuenta):
1. En la web, abre «Mapa» (en la app, la pestaña «Mapa»).
2. Elige el periodo: 24 h, 7 días o Todo.
3. Busca un lugar en el buscador o mueve el mapa, y toca una zona para ver su valor estimado.
Verde es nivel bajo, naranja moderado y rojo alto; sin color, no hay datos.
TXT;
