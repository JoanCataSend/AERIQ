# Auditoría técnica de UX y accesibilidad de Android AERIQ

Fecha: 6 de diciembre de 2026. Base: commit `b864737` y cambios locales existentes al iniciar la auditoría. Alcance: aplicación Android y sus contratos de datos, no certificación integral de la plataforma.

La identidad visual es consistente y existe una cola útil para trabajar sin red. Sin embargo, hay problemas de adaptación al 200 %, conservación de formularios, interpretación de datos y continuidad de captura. Las prioridades son recuperar la densidad nativa, proteger los borradores y desacoplar la captura de la Activity. No hace falta rehacer la app en Compose para resolverlos.

## Alcance y evidencia

Se revisaron estructura, recursos, Manifest, dependencias, 36 archivos Java, las 19 rutas de Screen y las ramas de sus diálogos. El catálogo de roles se contrastó en `scripts/src/database/1-instalar.sql`, sin modificar base de datos ni web. El inventario adjunto incluye huellas del código local.

En esta pasada se ejecutó una captura automatizada al 200 % de 17 rutas: LOGIN, FORGOT, RESET, EDIT_PROFILE, CHANGE_PASSWORD, MAP, LEARN, SENSOR, LINK, HISTORY, CONFIG, COMPARE, ACCOUNT, NOTICES, NOTICE_NEW, PANEL y SERVICES. Las cuentas fueron fixtures solo en memoria del emulador: no se crearon usuarios ni se enviaron lecturas o mensajes reales. NOTICE, ASSIGN y los diálogos de datos privados se revisaron estáticamente; las capturas no demuestran esos flujos con servidor y sensor físicos. El panel capturado usa permisos sintéticos: sus roles también se revisaron mediante las condiciones del código.

La prueba terminó con `OK (1 test)`: significa que pudo recorrer y capturar, **no que cumpla accesibilidad**. La inspección confirma que las etiquetas de navegación se juntan y Normativa se recorta al 200 %. Imágenes antiguas de otros estados que seguían en el emulador no se usan como prueba al 200 %.

Las 39 pruebas unitarias y las pruebas de navegación/cola habían pasado en la revisión inmediatamente anterior. No certifican TalkBack, Switch Access, cumplimiento legal o continuidad BLE tras morir el proceso. No se midieron SUS, tiempos con usuarios, latencia, frames ni consumo de batería.

![Evidencias al 200 por ciento](assets/auditoria-android-2026-12-06/texto-200.png)

## Roles y autorización

| Perfil | Condición | Experiencia esperada | Hallazgo |
| --- | --- | --- | --- |
| Sin sesión | Destinos PUBLIC | Mapa, Aprende, acceso | Base pública presente; no exigir BLE/GPS para consultar |
| Visitante autenticado | visitante, sin permisos | Consulta pública y cuenta | Mi sensor puede conducir a Panel |
| Operador | trabajador y mediciones.registrar | Mi sensor, captura, historial y avisos autorizados | La captura y su estado dependen demasiado de Activity |
| Admin de campaña | equipo.gestionar | Panel, asignar sensor, avisos; gestión extensa web | Selector de operador y recuperación de conflictos mejorables |
| Admin principal | campanas.gestionar, solicitudes.gestionar | Panel y gestión web | Evitar funciones de medición por fallback antiguo |
| Invitación o clave temporal | mustChangePassword | Cambiar clave y salida | Mantener salida y errores de expiración claros |
| Permisos mixtos o futuros | Matriz del servidor | Todas las tareas autorizadas | La navegación favorece medición y oculta Panel como pestaña |

La autorización debe verificarse en cada endpoint. Ocultar un botón no demuestra seguridad multiempresa. El fallback sin matriz de permisos permite medición a trabajador/admin; conviene exigir un contrato de identidad completo. Esta auditoría no certifica el backend.

## Criterios y marco normativo

Material 3 es una dirección de diseño, no una obligación jurídica ni una razón para borrar la marca. Dynamic Color y springs son opcionales; su ausencia no demuestra mala UX. Mantener Hanken Grotesk y el verde es compatible con mejorar componentes nativos.

Fitts orienta tamaño/distancia; Hick orienta decisiones; Jakob exige convenciones; Gestalt ayuda a agrupar. Miller 7±2 no es un máximo obligatorio para menús. El umbral de Doherty orienta feedback rápido, no demuestra que una petición pueda terminar antes de 400 ms. Skeletons y vibración solo deben añadirse si ayudan y respetando ajustes del sistema.

Android recomienda objetivos de al menos 48×48 dp. WCAG 2.2 2.5.8 utiliza 24×24 CSS px y excepciones: no son unidades intercambiables. Aquí se adopta el mínimo Android de 48 dp y separación de 8 dp como objetivo de diseño, no como cita literal de WCAG.

Ley 11/2023 y Directiva 2019/882 cubren determinados productos y servicios; su aplicación no es automática a cualquier app. Hay que determinar uso, contratación y posible servicio de comercio electrónico. DSA tiene un ámbito de servicios intermediarios, no se presupone que todo sensor lo sea. Las cuentas y ubicaciones requieren evaluación RGPD, con base jurídica adecuada al contexto. No se certifica cumplimiento EAA, EN 301 549, DSA o RGPD.

## Contraste calculado

Luminancia relativa sRGB, colores opacos y sin antialiasing. Revisar además transparencias y fondos reales del mapa.

| Primer plano | Fondo | Ratio | Interpretación |
| --- | --- | --- | --- |
| Verde #0E6B5E | Blanco | 6,40:1 | Supera 4,5:1 para texto normal |
| Secundario #5E6B66 | Blanco | 5,57:1 | Supera 4,5:1 |
| Texto #172B25 | #F5F8F6 | 13,94:1 | Supera 4,5:1 |
| Error #C8433D | Blanco | 4,85:1 | Supera 4,5:1 sin atenuación |
| Calidad verde #219C72 | Blanco | 3,46:1 | No usar como texto pequeño sobre blanco |
| Calidad naranja #EEA22D | Blanco | 2,13:1 | Insuficiente si es gráfico necesario con umbral 3:1 |
| Calidad roja #E35B5D | Blanco | 3,55:1 | No usar como texto pequeño sobre blanco |
| Borde #E5ECE7 | Blanco | 1,20:1 | Revisar si es la única identificación necesaria de control; no todo borde decorativo exige 3:1 |
| Texto medio #94580A | #FBE8CC | 4,79:1 | Adecuado para texto normal |
| Texto alto #B3302F | #F9DCDC | 4,82:1 | Adecuado para texto normal |

Los controles desactivados tienen excepciones en criterios de contraste: atenuación no implica automáticamente incumplimiento. El motivo del bloqueo debe quedar explicado.

## Auditoría por pantalla módulo y diálogo

Cada unidad sigue los seis bloques solicitados. Alta indica bloqueo o riesgo relevante de completar/entender una tarea; Media, fricción o recuperación deficiente; Baja, mejora. No se ha confirmado un hallazgo Crítico que permita afirmar pérdida masiva de datos o acceso ilegítimo. Las propuestas no están aplicadas a la app en esta pasada.

### A01 Arquitectura y densidad

Rol: Todos. Severidad: **Alta**. Evidencia: [MainActivity.java:36](../src/android/app/src/main/java/com/aeriq/app/MainActivity.java#L36), símbolo `attachBaseContext`.

#### Fase 1 Arquitectura nativa y ergonomía

Java con Views programáticas, FragmentActivity y tema Material.Light.NoActionBar; no hay Compose, NavHost ni ViewModels. Tokens parciales en Views y colores/tamaños todavía dispersos.

#### Fase 2 Evaluación cognitiva

Gestalt y consistencia: la escala global oculta desbordamientos encogiendo la interfaz, en vez de resolver su composición.

#### Fase 3 Accesibilidad privacidad y marco legal

densityDpi se reduce hasta 0,88. Un objetivo de 48 dp declarados puede equivaler a 42,24 dp respecto a la densidad original; a 360 dp resulta aproximadamente 44,31 dp. También altera preferencias del sistema.

#### Fase 4 Heurísticas y estados límite

Solo se salva el destino. render elimina las vistas y sus IDs se generan de nuevo. El bloqueo vertical no sustituye adaptación a ventana o plegable.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Densidad artificial reduce controles y altera preferencias.

**Justificación:** Fitts y consistencia nativa: un mínimo táctil no debe reducirse para encajar un diseño.

**Cambio propuesto:** Retirar el override de densidad; conservar fontScale. Centralizar espacios, tipografía y controles; introducir UiState por flujo. Validar anchos 320/360/411/600/840 dp. Adoptar componentes Material progresivamente en Java; Dynamic Color opcional, conservando el verde.

#### Fase 6 Checklist e impacto

- [ ] Objetivos físicos de 48 dp, texto 200 % y ventana dividida sin reducir la densidad.
- KPI a medir: Task Success y SUS. No se asigna mejora numérica sin línea base.

### A02 Navegación inferior y atrás

Rol: Todos y permisos mixtos. Severidad: **Alta**. Evidencia: [MainActivity.java:299](../src/android/app/src/main/java/com/aeriq/app/MainActivity.java#L299), símbolo `showNavigation`.

#### Fase 1 Arquitectura nativa y ergonomía

La cápsula ya se superpone con FrameLayout; InsetScrollView permite alcanzar contenido final. El mapa continúa detrás. Hay callback de atrás desde API 33.

#### Fase 2 Evaluación cognitiva

Jakob: la etiqueta debe llevar al destino anunciado. En la prueba al 200 % Mi sensor, Aprende y Cuenta se juntan.

#### Fase 3 Accesibilidad privacidad y marco legal

isSelected está presente, pero setSingleLine no admite crecimiento de etiquetas. PRIORITY_DEFAULT consume atrás; no implementa progreso predictivo propio. Falta prueba real de TalkBack y Switch Access.

#### Fase 4 Heurísticas y estados límite

Visitante autenticado recibe Mi sensor y acaba en Panel; permisos mixtos priorizan medición sobre gestión. No hay pila de destinos conservada.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Etiquetas solapadas al 200 % y destino erróneo de visitante.

**Justificación:** Jakob y reconocimiento: cada etiqueta debe conservarse legible y anunciar el destino real.

**Cambio propuesto:** Generar destinos por capacidad: público siempre, Mi sensor solo collects, Panel si manages y acceso visible a ambos si coinciden. Permitir dos líneas/altura medida para texto grande y rail en anchuras amplias. Revisar atrás interno y back-to-home por separado.

#### Fase 6 Checklist e impacto

- [ ] Todos los roles abren el destino anunciado y todas las etiquetas se leen al 200 %.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A03 LOGIN Iniciar sesión

Rol: Anónimo y todas las cuentas. Severidad: **Media**. Evidencia: [ui/AuthScreens.java:120](../src/android/app/src/main/java/com/aeriq/app/ui/AuthScreens.java#L120), símbolo `private void login`.

#### Fase 1 Arquitectura nativa y ergonomía

Correo, contraseña, recuperación, Entrar, Google, biometría, mapa y kit en formulario desplazable.

#### Fase 2 Evaluación cognitiva

Hick: demasiadas alternativas simultáneas; la consulta pública queda abajo. Fitts: Entrar es reconocible, pero el ojo mide 44 dp.

#### Fase 3 Accesibilidad privacidad y marco legal

labelFor y foco del ojo existen. Faltan autofillHints explícitos, error asociado al campo y descripción Mostrar/Ocultar que cambie con el estado.

#### Fase 4 Heurísticas y estados límite

auth.busy evita repetición en autenticación. Errores locales/remotos se notifican temporalmente; una reconstrucción no conserva robustamente el formulario.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Error general y ojo de 44 dp.

**Justificación:** Fitts y Nielsen 9: facilitar pulsación y dirigir la corrección al campo afectado.

**Cambio propuesto:** Mantener CTA Entrar, acercar Ver mapa al inicio y agrupar alternativas. Ojo 48 dp; autofill en API 26+; error inline y foco al primer campo inválido. Guardar correo, no contraseña, en estado recuperable.

#### Fase 6 Checklist e impacto

- [ ] Error, cancelación Google/biometría y red caída permiten continuar sin perder correo ni exigir permisos al abrir mapa.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A04 FORGOT Recuperar contraseña

Rol: Cuenta con correo. Severidad: **Media**. Evidencia: [ui/AuthScreens.java:340](../src/android/app/src/main/java/com/aeriq/app/ui/AuthScreens.java#L340), símbolo `private void recovery`.

#### Fase 1 Arquitectura nativa y ergonomía

Formulario común y petición asíncrona; atrás vuelve a Login.

#### Fase 2 Evaluación cognitiva

Nielsen recuperación: el resultado debe explicar la siguiente acción sin revelar si una cuenta existe.

#### Fase 3 Accesibilidad privacidad y marco legal

validEmail solo comprueba @. Falta error inline y estado accesible de espera.

#### Fase 4 Heurísticas y estados límite

El cliente no muestra contador de reenvío. Limitación real y protección frente a enumeración dependen del servidor.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Validación mínima y confirmación efímera.

**Justificación:** Nielsen 1 y 9: el usuario debe saber qué ocurrió y cómo continuar sin revelar cuentas.

**Cambio propuesto:** Usar Patterns.EMAIL_ADDRESS como ayuda, validación final de servidor, confirmación persistente y neutra y acción Introducir código. Aplicar Retry-After si el contrato lo ofrece.

#### Fase 6 Checklist e impacto

- [ ] Correo inválido conserva contenido; red caída permite reintentar; el resultado no revela existencia de una cuenta.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A05 RESET Nueva contraseña

Rol: Cuenta en recuperación. Severidad: **Media**. Evidencia: [ui/AuthScreens.java:76](../src/android/app/src/main/java/com/aeriq/app/ui/AuthScreens.java#L76), símbolo `case RESET`.

#### Fase 1 Arquitectura nativa y ergonomía

Código numérico no guardado y reglas compartidas de contraseña.

#### Fase 2 Evaluación cognitiva

Hick: explicar reglas y ofrecer recuperación de código caducado sin repetir toda la tarea.

#### Fase 3 Accesibilidad privacidad y marco legal

Las reglas ya tienen texto; mantener estado accesible además del color. No persistir OTP ni claves.

#### Fase 4 Heurísticas y estados límite

Se explica caducidad de diez minutos, pero no existe estado local completo de caducado/reenvío; la respuesta remota manda.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Código caducado sin recuperación diferenciada.

**Justificación:** Nielsen 5 y 9: separar errores permite corregir el paso mínimo necesario.

**Cambio propuesto:** Separar ErrorCodigo, CodigoCaducado y ErrorClave; asociar error al campo y ofrecer reenvío controlado. Conservar correo y contexto, sin secretos en disco.

#### Fase 6 Checklist e impacto

- [ ] Código incorrecto/expirado, timeout y clave incompatible ofrecen acciones distintas.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A06 EDIT_PROFILE Datos personales

Rol: Todas las cuentas. Severidad: **Media**. Evidencia: [ui/AuthScreens.java:368](../src/android/app/src/main/java/com/aeriq/app/ui/AuthScreens.java#L368), símbolo `private void profile`.

#### Fase 1 Arquitectura nativa y ergonomía

Nombre, apellidos, teléfono opcional y Guardar cambios.

#### Fase 2 Evaluación cognitiva

Nielsen prevención: distinguir borrador de versión guardada y evitar pérdida por actualización ajena.

#### Fase 3 Accesibilidad privacidad y marco legal

Teléfono opcional bien identificado; faltan errores por campo y autofill contextual.

#### Fase 4 Heurísticas y estados límite

Solo se conserva el destino; IDs dinámicos y render pueden devolver valores anteriores ante recreación.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Borrador de perfil no recuperable.

**Justificación:** Nielsen 3 y 5: una interrupción ajena no debe deshacer trabajo no enviado.

**Cambio propuesto:** ProfileDraft por cuenta con dirty flag; guardar solo datos no secretos adecuados. Confirmar descarte únicamente si existen cambios y limpiar borrador en logout.

#### Fase 6 Checklist e impacto

- [ ] Recrear, volver de ajustes o fallar el envío conserva borrador; Guardar exitoso actualiza la fuente de verdad.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A07 CHANGE_PASSWORD Contraseña normal y temporal

Rol: Autenticado o invitación pendiente. Severidad: **Media**. Evidencia: [ui/AuthScreens.java:382](../src/android/app/src/main/java/com/aeriq/app/ui/AuthScreens.java#L382), símbolo `private void password`.

#### Fase 1 Arquitectura nativa y ergonomía

El modo obligatorio fuerza este destino y mantiene Cerrar sesión. La entrada normal llega desde Cuenta.

#### Fase 2 Evaluación cognitiva

Las reglas previenen errores; una invitación fallida debe mantener salida clara.

#### Fase 3 Accesibilidad privacidad y marco legal

Los campos secretos no se guardan automáticamente. Deben desplazarse con IME y fuente grande, sin bloquear pegado.

#### Fase 4 Heurísticas y estados límite

El cambio puede requerir renovar biometría; el siguiente paso se comunica mediante avisos temporales.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Resultado y renovación biométrica poco persistentes.

**Justificación:** Nielsen 1 y 3: explicar resultado y mantener una salida de la clave obligatoria.

**Cambio propuesto:** Separar validación actual/nueva/confirmación y mostrar resultado persistente con siguiente paso biométrico. Mantener salida del modo obligatorio sin persistir claves.

#### Fase 6 Checklist e impacto

- [ ] Invitación caducada, clave actual errónea y cambio aceptado no crean bucles ni habilitan biometría falsamente.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A08 MAP Mapa búsqueda y ficha

Rol: Todos. Severidad: **Alta**. Evidencia: [ui/PublicMapScreen.java:120](../src/android/app/src/main/java/com/aeriq/app/ui/PublicMapScreen.java#L120), símbolo `public PublicMapScreen`.

#### Fase 1 Arquitectura nativa y ergonomía

MapView, buscador/sugerencias, advertencia, leyenda, controles y ficha arrastrable. Fondo continuo tras la barra flotante.

#### Fase 2 Evaluación cognitiva

Gestalt agrupa controles, pero deben distinguirse observación, estimación, dato antiguo y ausencia. Buscar dirección no garantiza una lectura allí.

#### Fase 3 Accesibilidad privacidad y marco legal

El asa depende de OnTouchListener: falta acción accesible expandir/contraer. No hay lista equivalente completa de puntos. Photon/Geocoder y teselas implican proveedores externos.

#### Fase 4 Heurísticas y estados límite

Control de generaciones evita resultados obsoletos. En fallo de recarga se cambia título a Sin conexión pero pueden quedar valores previos. No hay caché persistente fechada ni advertencia clara de Result.truncated.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Mapa sin equivalente textual y estado offline ambiguo.

**Justificación:** Accesibilidad no visual y Nielsen 1: datos y estados deben poder comprenderse sin manipulación visual.

**Cambio propuesto:** Añadir lista accesible con valor/unidad/fecha/origen; performClick y acción Expandir/Contraer. lastSuccessAt y Datos guardados de… en offline. Propagar truncamiento e informar de proveedores.

#### Fase 6 Checklist e impacto

- [ ] La misma información se obtiene sin manipular mapa; nunca confundir cero, falta de datos y dato antiguo.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A09 LEARN Aprende

Rol: Todos. Severidad: **Media**. Evidencia: [ui/DesignScreens.java:256](../src/android/app/src/main/java/com/aeriq/app/ui/DesignScreens.java#L256), símbolo `public void learn`.

#### Fase 1 Arquitectura nativa y ergonomía

Introducción blanca, tutorial, índice Ozono/Salud/Normativa, tarjetas y diálogos educativos.

#### Fase 2 Evaluación cognitiva

Jakob: parecen filtros, pero las pestañas desplazan a anclas; conviene explicarlo o usar un índice inequívoco.

#### Fase 3 Accesibilidad privacidad y marco legal

Tabs de 44 dp fijos y Normativa recortada al 200 %. Los títulos comunes no están marcados sistemáticamente como encabezados accesibles.

#### Fase 4 Heurísticas y estados límite

Contenido local funciona sin red; enlaces normativos externos requieren actualización editorial independiente de la UI.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Normativa recortada y tabs de 44 dp.

**Justificación:** Jakob, Fitts y redimensionado: el control debe comunicar su función y conservar toda su etiqueta.

**Cambio propuesto:** Índice de secciones con mínimo 48 dp, altura wrap_content y títulos ViewCompat.setAccessibilityHeading. Conservar posición de lectura y fecha/fuente del contenido.

#### Fase 6 Checklist e impacto

- [ ] Las tres etiquetas se leen completas al 200 % y la acción anuncia qué sección abre.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A10 SENSOR Mi sensor y Tu día

Rol: Operador. Severidad: **Alta**. Evidencia: [ui/WorkScreens.java:40](../src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java#L40), símbolo `public void sensor`.

#### Fase 1 Arquitectura nativa y ergonomía

Identidad, O3, gráfico, resumen, accesos a estado/detalles y envío. Tarjeta blanca consistente con Tu día.

#### Fase 2 Evaluación cognitiva

Nielsen: recibir BLE, medir, guardar local y confirmar servidor son estados diferentes. El estado de cola queda en la hoja Estado del sensor.

#### Fase 3 Accesibilidad privacidad y marco legal

Nombre elidido y composición estrecha al 200 %. Gráfico con descripción genérica; evitar anunciar cada segundo y saturar TalkBack.

#### Fase 4 Heurísticas y estados límite

La recepción avisa de antigüedad, pero O3 ahora reutiliza lastO3 sin caducidad o última lectura del día. Un valor descartado aún ocupa el número principal, aunque esté etiquetado.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** O3 ahora puede ser antiguo; sincronización poco visible.

**Justificación:** Nielsen 1 y correspondencia: intención de envío y recepción BLE no equivalen a dato actual confirmado.

**Cambio propuesto:** Separar freshness, validity y syncState. Tras umbral acordado mostrar Última lectura con hora. Resumen visible de local/pendientes/confirmadas/revisión. No presentar valor descartado como válido. Temperatura ya está en Estado y se denomina temperatura del módulo.

#### Fase 6 Checklist e impacto

- [ ] Sensor apagado, red caída, dato antiguo y fuera de rango producen estados distintos y comprensibles.
- KPI a medir: Task Success y confianza percibida. No se asigna mejora numérica sin línea base.

### A11 LINK Vincular sensor

Rol: Operador. Severidad: **Media**. Evidencia: [ui/WorkScreens.java:413](../src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java#L413), símbolo `public void link`.

#### Fase 1 Arquitectura nativa y ergonomía

Escaneo BLE, toggles, sensores cercanos y asignación; entrar inicia búsqueda.

#### Fase 2 Evaluación cognitiva

Se confunden permiso, hardware encendido y búsqueda activa mediante interruptores visualmente equivalentes.

#### Fase 3 Accesibilidad privacidad y marco legal

Filas con descripción; verificar nombre largo y único foco. Un toggle no debe sugerir que cambia directamente una política del sistema.

#### Fase 4 Heurísticas y estados límite

Vacíos y búsqueda detenida tienen mensaje; no asignado abre explicación. Denegación permanente necesita recuperación contextual.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Permiso, Bluetooth y búsqueda poco diferenciados.

**Justificación:** Reconocimiento y control: autorizar, encender hardware y buscar son acciones distintas.

**Cambio propuesto:** Estados PermissionRequired/BluetoothOff/Scanning/Empty/Unassigned/Ready con CTAs distintos: Dar permiso, Activar, Buscar y Actualizar asignación.

#### Fase 6 Checklist e impacto

- [ ] Cada estado se recupera sin reiniciar app y la búsqueda se puede cancelar sin salir.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A12 HISTORY Historial

Rol: Operador. Severidad: **Alta**. Evidencia: [ui/DesignScreens.java:366](../src/android/app/src/main/java/com/aeriq/app/ui/DesignScreens.java#L366), símbolo `public void history`.

#### Fase 1 Arquitectura nativa y ergonomía

Día/semana/mes/año, barras, estadísticos y exportación; el cliente trabaja con máximo 1.000 lecturas.

#### Fase 2 Evaluación cognitiva

Una media anual de una muestra recortada puede parecer una media completa; número de lecturas no equivale a cobertura.

#### Fase 3 Accesibilidad privacidad y marco legal

Descripciones genéricas de gráficos y ejes en density, no scaledDensity. Tabs fijos de 44 dp.

#### Fase 4 Heurísticas y estados límite

No hay paginación completa ni caché persistente del historial remoto. Se conservan filas en memoria ante algunos errores.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Historial parcial parece completo; gráfico no equivalente.

**Justificación:** Nielsen 2 y accesibilidad: el significado de una media depende de cobertura y unidad, no solo del trazo.

**Cambio propuesto:** Mostrar rango solicitado/disponible, cobertura y truncamiento por resumen. Agregados temporales o paginación; tabla accesible, texto Canvas en sp y reintento con fecha de última actualización.

#### Fase 6 Checklist e impacto

- [ ] Más de 1.000 lecturas no se presenta como año completo y los valores son consultables sin visión.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A13 CONFIG Detalles del sensor

Rol: Operador. Severidad: **Media**. Evidencia: [ui/DesignScreens.java:599](../src/android/app/src/main/java/com/aeriq/app/ui/DesignScreens.java#L599), símbolo `public void details`.

#### Fase 1 Arquitectura nativa y ergonomía

Consulta conexión, batería, señal, lectura, asignación, ubicación, segundo plano y reconexión.

#### Fase 2 Evaluación cognitiva

Región común ayuda; Sin conexión puede confundirse con fallo de internet cuando significa recepción BLE ausente.

#### Fase 3 Accesibilidad privacidad y marco legal

Hay etiquetas textuales de batería/señal; filas horizontales deben apilarse con valores largos. Permiso no garantiza GPS activo.

#### Fase 4 Heurísticas y estados límite

Esta pantalla sí comprueba antigüedad para Conectado y distingue batería última. Falta un estado completo de calidad de ubicación.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** GPS autorizado puede carecer de posición válida.

**Justificación:** Nielsen 1: un permiso no demuestra disponibilidad operativa de la ubicación.

**Cambio propuesto:** Separar permiso, proveedor GPS, posición reciente y precisión. Usar Recibiendo del sensor cuando corresponda; conservar Reconectar y verificar retorno de ajustes.

#### Fase 6 Checklist e impacto

- [ ] Permiso concedido con GPS apagado o posición caducada no produce estado global engañoso.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A14 COMPARE Comparar zonas

Rol: Todos. Severidad: **Alta**. Evidencia: [ui/DesignScreens.java:708](../src/android/app/src/main/java/com/aeriq/app/ui/DesignScreens.java#L708), símbolo `public void compare`.

#### Fase 1 Arquitectura nativa y ergonomía

Carga histórico público, periodos 24 h/7/30 días, hasta dos series y zonas ordenadas.

#### Fase 2 Evaluación cognitiva

Elegir automáticamente las dos zonas con más datos no equivale a elección del usuario. La cobertura condiciona la comparación.

#### Fase 3 Accesibilidad privacidad y marco legal

Series diferenciadas por color necesitan leyenda, valores y alternativa textual; no hay nodos por punto.

#### Fase 4 Heurísticas y estados límite

Se usa fetch(false,0).rows y se descarta Result.truncated. Medias de muestras recortadas pueden aparecer sin advertencia.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Se descarta truncamiento y se eligen zonas automáticamente.

**Justificación:** Nielsen 2 y 3: una comparación parcial no equivale a todo el periodo ni a selección del usuario.

**Cambio propuesto:** Conservar Result completo, cobertura, unidad y origen. Agregados o paginación; selector explícito de dos zonas y tabla accesible. Evitar mezclar campañas/unidades incompatibles.

#### Fase 6 Checklist e impacto

- [ ] Resultado truncado no se presenta como comparación completa; el usuario puede escoger las zonas.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A15 SERVICES Ayuda y contacto

Rol: Autenticados según navegación actual. Severidad: **Media**. Evidencia: [ui/WorkScreens.java:813](../src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java#L813), símbolo `public void services`.

#### Fase 1 Arquitectura nativa y ergonomía

Tutorial, aviso de soporte y kits comerciales, con salto al navegador.

#### Fase 2 Evaluación cognitiva

Hick: asistencia y venta son tareas distintas; mantener ayuda antes de los kits.

#### Fase 3 Accesibilidad privacidad y marco legal

No se localizó entrada de Privacidad/derechos en las vistas Android; debe ser accesible también sin sesión.

#### Fase 4 Heurísticas y estados límite

Sin destinatarios, Escribir un aviso lleva a formulario sin receptor. Enlaces externos dependen de red y navegador.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Ayuda sin alternativa de contacto ni acceso a privacidad.

**Justificación:** Hick y Nielsen 10: la asistencia debe resolver el bloqueo antes de introducir una tarea comercial.

**Cambio propuesto:** Ayuda, Privacidad y Kits como secciones claras. Si no hay contactos, sustituir aviso por alternativa de soporte. Anunciar que el enlace abre web y conservar contexto.

#### Fase 6 Checklist e impacto

- [ ] Visitante y equipo vacío pueden pedir ayuda sin callejón sin salida; privacidad disponible sin login.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A16 ACCOUNT Cuenta y cerrar sesión

Rol: Todas las cuentas. Severidad: **Media**. Evidencia: [ui/DesignScreens.java:879](../src/android/app/src/main/java/com/aeriq/app/ui/DesignScreens.java#L879), símbolo `public void account`.

#### Fase 1 Arquitectura nativa y ergonomía

Perfil, menú, avisos, clave, biometría, ayuda y cierre compacto de 48 dp.

#### Fase 2 Evaluación cognitiva

Agrupación clara; no ampliar Cerrar sesión ni añadir confirmación rutinaria. Explicar consecuencias solo si hay captura o cola.

#### Fase 3 Accesibilidad privacidad y marco legal

Mantener un único foco por fila, sin duplicar icono decorativo y texto como acciones distintas.

#### Fase 4 Heurísticas y estados límite

Mi sensor muestra Conectado si existe asignación sin comprobar BLE. Logout limpia memoria/sesión; cola queda aislada por cuenta.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Asignado se etiqueta conectado.

**Justificación:** Nielsen 1 y 2: una relación administrativa no es una conexión física activa.

**Cambio propuesto:** Mostrar Asignado a tu cuenta si no hay recepción reciente. Informar de interrupción de captura y pendientes solo cuando proceda. Añadir privacidad y acceso al estado de cola.

#### Fase 6 Checklist e impacto

- [ ] Sensor apagado nunca se etiqueta conectado; volver con la misma cuenta recupera pendientes sin mezclarlos.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A17 PANEL Gestión móvil

Rol: Admin principal y admin de campaña. Severidad: **Media**. Evidencia: [ui/WorkScreens.java:610](../src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java#L610), símbolo `public void panel`.

#### Fase 1 Arquitectura nativa y ergonomía

Capacidades derivadas de campanas.gestionar/equipo.gestionar. La gestión extensa sigue en web: no hay CRUD nativo completo.

#### Fase 2 Evaluación cognitiva

Lista larga de tareas web puede confundirse con controles disponibles aquí. Separar acciones móviles de descripción de plataforma.

#### Fase 3 Accesibilidad privacidad y marco legal

Mostrar rol y ámbito activo; comprobar título largo y foco al volver del navegador.

#### Fase 4 Heurísticas y estados límite

Admin principal gestiona campañas/solicitudes; campaña asigna sensores. Permisos mixtos pierden descubribilidad de Panel.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Funciones web parecen acciones nativas.

**Justificación:** Jakob y diseño minimalista: la interfaz debe distinguir capacidades de la plataforma y acciones locales.

**Cambio propuesto:** Priorizar Asignar sensor si autorizado, Avisos y Abrir gestión web; lista explicativa secundaria. Navegación por capacidades y ámbito visible.

#### Fase 6 Checklist e impacto

- [ ] Cada admin distingue tareas nativas/web y el visitante no acaba en este panel.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A18 ASSIGN Asignar sensor

Rol: Admin con equipo.gestionar. Severidad: **Alta**. Evidencia: [ui/WorkScreens.java:674](../src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java#L674), símbolo `public void assign`.

#### Fase 1 Arquitectura nativa y ergonomía

Escaneo cercano, operadores y asignación por diálogo. Búsqueda automática al entrar.

#### Fase 2 Evaluación cognitiva

Fitts: filas completas pulsables; Hick: seleccionar entre muchos operadores sin filtro aumenta fricción.

#### Fase 3 Accesibilidad privacidad y marco legal

Radio buttons mínimos 48 dp pero afectados por densidad global. El diálogo no incorpora scroll propio ni buscador.

#### Fase 4 Heurísticas y estados límite

Contempla registrado/cambio de operador; la autorización real y conflicto son del servidor. Validación con botón estándar puede cerrar el diálogo.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Selector de operador no escala.

**Justificación:** Hick y prevención: reducir búsqueda y conservar selección mejora precisión en equipos grandes.

**Cambio propuesto:** Selector desplazable con búsqueda, ámbito y resumen Sensor → Operador. Operación única y validación inline; mantener datos ante 409 o fallo de red.

#### Fase 6 Checklist e impacto

- [ ] Con 100 operadores, texto 200 % y nombre vacío, se encuentra persona y conserva selección sin asignación ajena.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A19 NOTICES Bandeja

Rol: Cuenta con organización y contactos autorizados. Severidad: **Media**. Evidencia: [ui/NoticeScreens.java:103](../src/android/app/src/main/java/com/aeriq/app/ui/NoticeScreens.java#L103), símbolo `public void inbox`.

#### Fase 1 Arquitectura nativa y ergonomía

Filtros Abiertos/Todos, contador y Nuevo aviso; bandeja en memoria.

#### Fase 2 Evaluación cognitiva

Punto nuevo más texto es buena redundancia. Vacío, sin contactos y error necesitan explicaciones distintas.

#### Fase 3 Accesibilidad privacidad y marco legal

Botón atenuado tiene explicación en contentDescription; el motivo también debe ser visible. Revisar crecimiento de filtros.

#### Fase 4 Heurísticas y estados límite

Recarga conserva bandeja ante error; falta reintento explícito y estrategia de conversaciones numerosas.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Vacío, sin contactos y error poco accionables.

**Justificación:** Nielsen 1 y 9: vacíos y fallos requieren mensajes y acciones distintas.

**Cambio propuesto:** Estados Loading/Empty/NoRecipients/Content/ErrorWithCachedContent con acciones contextuales y contador accesible.

#### Fase 6 Checklist e impacto

- [ ] Cada vacío tiene acción útil y una recarga fallida no borra lo consultado.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A20 NOTICE Conversación y respuesta

Rol: Emisor y destinatario autorizados. Severidad: **Alta**. Evidencia: [ui/NoticeScreens.java:200](../src/android/app/src/main/java/com/aeriq/app/ui/NoticeScreens.java#L200), símbolo `public void conversation`.

#### Fase 1 Arquitectura nativa y ergonomía

Cabecera/estado, burbujas con autor/fecha, respuesta y cierre; abrir marca visto.

#### Fase 2 Evaluación cognitiva

Nielsen control: una respuesta en curso no puede desaparecer cuando cambia el contador de otro aviso.

#### Fase 3 Accesibilidad privacidad y marco legal

Autor textual además de lado/color. Márgenes 40 dp reducen mucho el ancho con fuente grande; anunciar mensajes sin saltar foco.

#### Fase 4 Heurísticas y estados límite

refreshNotices puede llamar render en NOTICE al cambiar unread. render recrea el editor vacío. No hay ReplyDraft por conversación.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Recarga puede borrar respuesta y permite repetición.

**Justificación:** Control del usuario y prevención: actualizar datos ajenos no debe destruir un borrador ni duplicar una tarea.

**Cambio propuesto:** Separar ReplyDraft por cuenta/id y actualizar mensajes/contador sin reconstruir editor. Sending flag por operación y clave idempotente acordada con servidor. Reintento conserva texto.

#### Fase 6 Checklist e impacto

- [ ] Escribir y recibir actualización conserva borrador; dos pulsaciones no crean dos respuestas.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A21 NOTICE_NEW Nuevo aviso

Rol: Cuenta con destinatarios autorizados. Severidad: **Alta**. Evidencia: [ui/NoticeScreens.java:254](../src/android/app/src/main/java/com/aeriq/app/ui/NoticeScreens.java#L254), símbolo `public void compose`.

#### Fase 1 Arquitectura nativa y ergonomía

RadioGroup, asunto, mensaje y Enviar; se comprobó composición con fuente grande y teclado en revisiones de emulador.

#### Fase 2 Evaluación cognitiva

Elegir entre muchas personas requiere búsqueda y contexto; no preseleccionar destinatario ambiguo.

#### Fase 3 Accesibilidad privacidad y marco legal

Campos etiquetados, pero falta error inline y un único foco por destinatario. Con IME se necesita desplazamiento seguro.

#### Fase 4 Heurísticas y estados límite

Si no había contactos y termina su carga, refreshNotices reconstruye formulario. Se puede perder texto; no hay estado de envío propio.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Carga de contactos puede borrar nuevo aviso.

**Justificación:** Nielsen 5 y 9: conservar el trabajo reduce repetición y permite recuperación tras fallos.

**Cambio propuesto:** DraftNotice separado de RecipientState; actualizar solo contactos. Evitar formulario operativo sin destinatarios, bloquear CTA durante envío y conservar borrador en error.

#### Fase 6 Checklist e impacto

- [ ] La llegada de contactos no borra campos; timeout y doble toque no causan pérdida o duplicado.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A22 Animación de arranque

Rol: Todos. Severidad: **Baja**. Evidencia: [ui/SplashView.java:71](../src/android/app/src/main/java/com/aeriq/app/ui/SplashView.java#L71), símbolo `public SplashView`.

#### Fase 1 Arquitectura nativa y ergonomía

Animación Canvas terminable al tocar; respeta ANIMATOR_DURATION_SCALE cuando es cero.

#### Fase 2 Evaluación cognitiva

Doherty: animación de marca no demuestra rapidez. No retrasar el contenido útil después de estar listo.

#### Fase 3 Accesibilidad privacidad y marco legal

Hay descripción AERIQ y salida; validar que no produce anuncios repetidos o bloqueo por Switch Access.

#### Fase 4 Heurísticas y estados límite

Se muestra en arranque nuevo, no recreación; no hay tiempos de startup medidos.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Duración de arranque no medida.

**Justificación:** Doherty orienta feedback; una animación de marca no sustituye un presupuesto real de latencia.

**Cambio propuesto:** Medir startup frío/caliente con Macrobenchmark; transición instantánea con reducción de movimiento y presupuesto de duración documentado.

#### Fase 6 Checklist e impacto

- [ ] Escala de animación cero evita movimiento; tiempo a primera acción se mide en móvil modesto.
- KPI a medir: Time on Task. No se asigna mejora numérica sin línea base.

### A23 Tutorial de primera entrada

Rol: Público operador y gestores. Severidad: **Alta**. Evidencia: [ui/SpotlightTour.java:89](../src/android/app/src/main/java/com/aeriq/app/ui/SpotlightTour.java#L89), símbolo `title.setAccessibilityHeading`.

#### Fase 1 Arquitectura nativa y ergonomía

Overlay de pasos sobre componentes reales con salto/atrás/siguiente; adapta pasos a objetivos disponibles.

#### Fase 2 Evaluación cognitiva

Hick: recorrido largo antes de entender utilidad. Mantenerlo opcional/contextual.

#### Fase 3 Accesibilidad privacidad y marco legal

setAccessibilityHeading directo requiere API 28 con minSdk 24: riesgo NoSuchMethodError en Android 7/8. Tarjeta sin scroll interno; no se oculta fondo explícitamente con NO_HIDE_DESCENDANTS.

#### Fase 4 Heurísticas y estados límite

Recoloca objetivos y anuncia pasos. No se validó tutorial al 200 % en esta pasada: imágenes heredadas del emulador no se consideran evidencia.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** API 28 sin compatibilidad en tutorial.

**Justificación:** Compatibilidad de plataforma y acceso por foco: un encabezado accesible no puede impedir abrir la app en API admitidas.

**Cambio propuesto:** Usar ViewCompat.setAccessibilityHeading, contenido desplazable y acciones wrap_content. Foco modal; ocultar fondo a accesibilidad y restaurarlo al cerrar. Reducir pasos iniciales a consulta y acceso al sensor.

#### Fase 6 Checklist e impacto

- [ ] Primer arranque API 24/27/28/36, fuente 200 %, TalkBack y Switch Access no bloquean salida.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A24 Hoja Estado del sensor

Rol: Operador. Severidad: **Media**. Evidencia: [ui/WorkScreens.java:361](../src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java#L361), símbolo `private void sensorStatus`.

#### Fase 1 Arquitectura nativa y ergonomía

AppSheet con diagnóstico, temperatura del módulo, Bluetooth, envío, reintento y cierre.

#### Fase 2 Evaluación cognitiva

La temperatura existe en este acceso secundario; no llamarla temperatura ambiental calibrada. Distinguir diagnóstico físico de conectividad.

#### Fase 3 Accesibilidad privacidad y marco legal

Diagnóstico textual y color. Valores tomados al abrir pueden volverse antiguos mientras la hoja parece estado en directo.

#### Fase 4 Heurísticas y estados límite

Reintentar envíos cierra la hoja y desaparece el contexto del resultado. Bloqueo remoto no equivale a falta de red.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Estado en instantánea y reintento sin seguimiento.

**Justificación:** Nielsen 1 y 9: una hoja de estado debe hacer visible antigüedad y resultado de recuperación.

**Cambio propuesto:** Indicar Actualizado a… o suscribir al estado. Reintento separado de Cerrar, resultado y contadores visibles con motivo de bloqueo.

#### Fase 6 Checklist e impacto

- [ ] Abrir, desconectar sensor y reintentar permite saber qué cambió y dónde quedaron lecturas.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A25 Hoja Medir con móvil bloqueado

Rol: Operador. Severidad: **Media**. Evidencia: [ui/DesignScreens.java:575](../src/android/app/src/main/java/com/aeriq/app/ui/DesignScreens.java#L575), símbolo `public void backgroundSheet`.

#### Fase 1 Arquitectura nativa y ergonomía

Explica batería, abre ajustes y ofrece Ahora no. AppSheet limita alto al 85 % y desplaza contenido.

#### Fase 2 Evaluación cognitiva

La alternativa aporta control; evitar interpretar una recomendación de batería como garantía de captura continua.

#### Fase 3 Accesibilidad privacidad y marco legal

Acciones de 52 dp fijos con rótulos extensos pueden necesitar más alto al 200 %.

#### Fase 4 Heurísticas y estados límite

El servicio puede fallar sin devolver resultado explícito al llamador. Fabricante y ciclo de vida condicionan continuidad.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Promesa de segundo plano más fuerte que su garantía.

**Justificación:** Nielsen 1 y control: recomendar ajustes no demuestra que la captura esté activa.

**Cambio propuesto:** Verificar arranque y retorno de ajustes. Acciones con altura mínima y wrap_content, apiladas si no caben. Explicar condiciones reales.

#### Fase 6 Checklist e impacto

- [ ] Ahora no permite continuar; rechazo del servicio no se presenta como captura activa garantizada.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A26 Hoja Capas y radio

Rol: Cuenta con capas habilitadas. Severidad: **Media**. Evidencia: [ui/PublicMapScreen.java:673](../src/android/app/src/main/java/com/aeriq/app/ui/PublicMapScreen.java#L673), símbolo `private void showLayers`.

#### Fase 1 Arquitectura nativa y ergonomía

Periodo, capas, mapa oscuro y radio por campaña/personalizado en hoja común.

#### Fase 2 Evaluación cognitiva

Agrupar Periodo/Visualización/Radio y no exigir entender interpolación para consultar calidad.

#### Fase 3 Accesibilidad privacidad y marco legal

SeekBar describe rango; debe anunciar valor actual. Cierre/ajuste no pueden depender de arrastre.

#### Fase 4 Heurísticas y estados límite

Controles sobreviven abrir/cerrar hoja, pero reconstruir mapa reinicia ajustes no persistidos.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Filtros pierden continuidad y radio poco accesible.

**Justificación:** Reconocimiento y consistencia: volver a una vista no debe cambiar inadvertidamente la consulta.

**Cambio propuesto:** MapUiState con periodo/capas/radio; estado accesible de SeekBar, explicación de estimación y Restablecer. Cierre por botón y atrás.

#### Fase 6 Checklist e impacto

- [ ] Volver de otra pantalla conserva filtros y el radio puede ajustarse sin gesto preciso.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A27 Diálogo Elegir operador

Rol: Admin de campaña. Severidad: **Alta**. Evidencia: [ui/WorkScreens.java:767](../src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java#L767), símbolo `private void chooseOperator`.

#### Fase 1 Arquitectura nativa y ergonomía

AlertDialog con nombre, RadioGroup, aviso de un sensor por operador y botón positivo.

#### Fase 2 Evaluación cognitiva

Nielsen prevención: reasignar necesita resumen de qué sensor queda libre, además de nota genérica.

#### Fase 3 Accesibilidad privacidad y marco legal

No hay ScrollView propio; 100 operadores o fuente grande pueden desbordar ventana.

#### Fase 4 Heurísticas y estados límite

setPositiveButton estándar cierra antes de resolver validación: return con nombre vacío no evita cierre.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Diálogo se cierra al validar un error.

**Justificación:** Nielsen 5 y 9: una validación corregible no debe destruir el contexto de elección.

**Cambio propuesto:** Instalar listener positivo después de show; validar inline y cerrar solo tras éxito. Lista desplazable/buscador y resumen anterior/nuevo. Mantener autorización y conflicto en servidor.

#### Fase 6 Checklist e impacto

- [ ] Nombre vacío, selección ausente, 409 y fallo de red conservan diálogo y elección.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A28 Sensor no asignado y error de asignación

Rol: Operador y admin. Severidad: **Media**. Evidencia: [ui/WorkScreens.java:578](../src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java#L578), símbolo `Este sensor no está asignado`.

#### Fase 1 Arquitectura nativa y ergonomía

Diálogo explica falta de asignación; otro diálogo en MainActivity muestra error del servidor.

#### Fase 2 Evaluación cognitiva

Actualizar es útil si cambió asignación; si no está autorizado se necesita contactar con responsable.

#### Fase 3 Accesibilidad privacidad y marco legal

Títulos humanos, sin dirección BLE como único título. No usar texto técnico del backend como única explicación.

#### Fase 4 Heurísticas y estados límite

Hay Cerrar/Actualizar, pero sin clasificación común de sesión expirada, otra campaña y conflicto.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Errores de asignación poco diferenciados.

**Justificación:** Nielsen 9: el remedio debe corresponder al error y a las capacidades reales del usuario.

**Cambio propuesto:** Mapear errores a refrescar, entrar o contactar; detalles técnicos secundarios. No ofrecer reasignación al operador.

#### Fase 6 Checklist e impacto

- [ ] Cada fallo orienta recuperación autorizada sin revelar datos de otra organización.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A29 Confirmación de clave para biometría

Rol: Cuenta autenticada. Severidad: **Media**. Evidencia: [MainActivity.java:1139](../src/android/app/src/main/java/com/aeriq/app/MainActivity.java#L1139), símbolo `.setTitle("Confirma tu contraseña")`.

#### Fase 1 Arquitectura nativa y ergonomía

Contraseña previa a BiometricPrompt para enrolamiento y comprobación de cuenta.

#### Fase 2 Evaluación cognitiva

La doble autenticación necesita propósito claro; un error corregible no debe hacer empezar de nuevo.

#### Fase 3 Accesibilidad privacidad y marco legal

Permitir pegar/autocompletar y cancelar. Mantener error textual junto al campo y foco correcto entre ventanas.

#### Fase 4 Heurísticas y estados límite

Listener positivo estándar puede cerrar al detectar contraseña vacía. La clave reutilizable acaba en un registro local cifrado.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Error puede cerrar enrolamiento; contraseña reutilizable local.

**Justificación:** Prevención de errores y minimización de secretos: reducir reescritura y dependencia de contraseña de larga duración.

**Cambio propuesto:** Mantener diálogo ante error y borrar buffer al terminar. Migrar, con soporte servidor, a token revocable protegido por biometría en lugar de contraseña reutilizable.

#### Fase 6 Checklist e impacto

- [ ] Cancelar no habilita biometría; clave errónea no pierde contexto y no se conserva secreto sin autenticación.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A30 Google y BiometricPrompt del sistema

Rol: Todas las cuentas. Severidad: **Media**. Evidencia: [ui/AuthScreens.java:321](../src/android/app/src/main/java/com/aeriq/app/ui/AuthScreens.java#L321), símbolo `private void showGoogleError`.

#### Fase 1 Arquitectura nativa y ergonomía

Credential Manager, FirebaseAuth, BiometricPrompt y diálogo propio de error forman parte del recorrido.

#### Fase 2 Evaluación cognitiva

Cancelar es libertad del usuario, no alarma; mantener alternativa por correo.

#### Fase 3 Accesibilidad privacidad y marco legal

Los componentes del sistema aportan semántica. Revisar selección de cuenta, sin biometría fuerte y fuente grande del error propio.

#### Fase 4 Heurísticas y estados límite

Se gestionan errores y cambio biométrico. No se autenticó una cuenta real ni se verificó caída del proveedor en esta pasada.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Cancelación, configuración y servidor requieren mensajes distintos.

**Justificación:** Control del usuario: cancelar identidad no equivale a fallo ni a autorización concedida.

**Cambio propuesto:** Distinguir cancelación/configuración/servidor, cuenta vinculada visible y revocación. Verificar OAuth/SHA sin exponer claves ni propagar errores técnicos sensibles.

#### Fase 6 Checklist e impacto

- [ ] Cuenta equivocada, proveedor offline y cancelación vuelven a pantalla permitida sin habilitación falsa.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A31 Diálogos educativos y navegador

Rol: Todos. Severidad: **Baja**. Evidencia: [ui/DesignScreens.java:299](../src/android/app/src/main/java/com/aeriq/app/ui/DesignScreens.java#L299), símbolo `Otros contaminantes`.

#### Fase 1 Arquitectura nativa y ergonomía

Contaminantes secundarios abren AlertDialog; normativa y solicitudes abren navegador.

#### Fase 2 Evaluación cognitiva

Información educativa no debe parecer lectura del sensor; anticipar cambio de contexto.

#### Fase 3 Accesibilidad privacidad y marco legal

Título/cierre accesibles y contenido largo desplazable; informar al abrir navegador.

#### Fase 4 Heurísticas y estados límite

Sin navegador hay aviso. Contenido científico/normativo necesita fecha y responsabilidad editorial.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Información y lecturas pueden confundirse.

**Justificación:** Correspondencia y ayuda: explicar un gas no significa que el dispositivo lo esté midiendo.

**Cambio propuesto:** Indicar carácter informativo, fuente/fecha de revisión y Abre navegador en enlaces; conservar sección al volver.

#### Fase 6 Checklist e impacto

- [ ] Se distingue lo que mide el sensor de otros gases y se puede cerrar/volver sin perder contexto.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A32 Permisos y ajustes del sistema

Rol: Operador y usuario del mapa. Severidad: **Alta**. Evidencia: [MainActivity.java:850](../src/android/app/src/main/java/com/aeriq/app/MainActivity.java#L850), símbolo `public void setSharing`.

#### Fase 1 Arquitectura nativa y ergonomía

Bluetooth/ubicación/notificaciones por acción, con variantes API y saltos a ajustes.

#### Fase 2 Evaluación cognitiva

Permisos contextuales son apropiados. Autoselección puede iniciar envío y encadenar solicitudes: explicar captura/destino antes.

#### Fase 3 Accesibilidad privacidad y marco legal

Permiso no equivale a consentimiento RGPD ni disponibilidad. Respetar aproximada cuando proceda y no insistir tras denegación permanente.

#### Fase 4 Heurísticas y estados límite

MeasurementService.start atrapa fallos sin informar al cliente; sharing puede ser true aunque Android rechace servicio.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** sharing no confirma servicio activo.

**Justificación:** Nielsen 1 y privacidad desde diseño: la intención y la autorización no prueban continuidad de captura.

**Cambio propuesto:** StartResult y estados Requested/ForegroundActive/Restricted/Denied. Explicación just-in-time; detectar denegación permanente y ajustes solo por acción del usuario.

#### Fase 6 Checklist e impacto

- [ ] Rechazar cada permiso deja salida clara y nunca se afirma segundo plano activo sin confirmación.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A33 Captura servicio y cola offline

Rol: Operador. Severidad: **Alta**. Evidencia: [MeasurementService.java:34](../src/android/app/src/main/java/com/aeriq/app/MeasurementService.java#L34), símbolo `public final class MeasurementService`.

#### Fase 1 Arquitectura nativa y ergonomía

SQLite con owner/event/ACK/bloqueo; servicio con notificación y wake lock. BLE/GPS/cliente/callback siguen ligados a Activity.

#### Fase 2 Evaluación cognitiva

Guardado local no equivale a enviado. La cola existente es buena base y no debe sustituirse por envío directo sin persistencia.

#### Fase 3 Accesibilidad privacidad y marco legal

Parar de medir en notificación aporta control. Nombre del sensor en pantalla bloqueada merece revisar privacidad. La base no tiene cifrado explícito de aplicación.

#### Fase 4 Heurísticas y estados límite

onDestroy de Activity para servicio y BLE/GPS. START_NOT_STICKY y stopWithTask=true no reanudan tras proceso muerto/retirar recientes. Falta migración de futuras versiones de outbox.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Motor depende de Activity; reanudación no definida.

**Justificación:** Tolerancia a fallos: la garantía de captura debe corresponder al propietario real de recursos y a su ciclo de vida.

**Cambio propuesto:** Propiedad de BLE/GPS/outbox en servicio o repositorio de aplicación, UI observadora. Definir recuperación según políticas Android, sin prometer captura tras force-stop. Mantener UUID/ACK/aislamiento, migraciones y revisión de bloqueos; retención/protección local según riesgo.

#### Fase 6 Checklist e impacto

- [ ] Bloqueo, recreación, proceso terminado, revocación y cuenta distinta no mezclan ni borran pendientes.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A34 Gráficos contraste y métricas

Rol: Público y operador. Severidad: **Alta**. Evidencia: [ui/SensorWidgets.java:189](../src/android/app/src/main/java/com/aeriq/app/ui/SensorWidgets.java#L189), símbolo `public static final class HistoryBars`.

#### Fase 1 Arquitectura nativa y ergonomía

DayAreaChart, QualityStrip, HistoryBars, CompareChart y MeasurementGraph dibujan Canvas sin equivalencia detallada en nodos.

#### Fase 2 Evaluación cognitiva

Gestalt visual no sustituye comprender magnitud/cobertura. Distancia y O3 medio respirado son estimaciones, no exposición personal medida.

#### Fase 3 Accesibilidad privacidad y marco legal

Ejes HistoryBars/CompareChart usan density, no scaledDensity. Naranja sobre blanco 2,13:1 es insuficiente si es gráfico necesario; tramos requieren alternativa al color.

#### Fase 4 Heurísticas y estados límite

distanceToday une posiciones y filtra saltos 5–2000 m, sin tiempo/velocidad ni precisión. Puede sumar trayectos discontinuos. Media aritmética no es dosis inhalada.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Canvas sin valores accesibles y métricas ambiguas.

**Justificación:** Acceso equivalente, no dependencia del color y Nielsen 2: una media de muestras no es dosis personal.

**Cambio propuesto:** Tabla accesible y resumen con intervalo/unidad; patrones/etiquetas o contorno contrastado. Texto Canvas con COMPLEX_UNIT_SP. Renombrar Media de O3 de las lecturas e indicar cobertura; recorrido por sesión, tiempo y precisión.

#### Fase 6 Checklist e impacto

- [ ] Se entienden datos en escala de grises/TalkBack y los saltos GPS no se presentan como trayecto real.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

### A35 Privacidad credenciales y proveedores

Rol: Todas las cuentas y público del mapa. Severidad: **Alta**. Evidencia: [data/BiometricAccessStore.java:126](../src/android/app/src/main/java/com/aeriq/app/data/BiometricAccessStore.java#L126), símbolo `finishEnrollment`.

#### Fase 1 Arquitectura nativa y ergonomía

AES/GCM y Keystore para sesión/biometría; allowBackup=false. Se cifra correo y contraseña reutilizable. Búsqueda/teselas usan terceros.

#### Fase 2 Evaluación cognitiva

Explicar qué sale del móvil, destino y quién publica. No confundir autorización Android con información/consentimiento de tratamiento.

#### Fase 3 Accesibilidad privacidad y marco legal

No se localizó entrada Android a Privacidad/derechos. saveRoute existe pero no está conectado al envío; no debe ofrecerse como opt-out de geolocalización.

#### Fase 4 Heurísticas y estados límite

Cifrado no certifica RGPD. No se auditó retención del servidor, contratos de proveedores ni base jurídica del seguimiento laboral.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Información de privacidad y política de secretos incompletas.

**Justificación:** Privacidad desde diseño: documentar finalidad, base y plazo; la aplicabilidad jurídica concreta requiere evaluación.

**Cambio propuesto:** Privacidad accesible desde acceso/Cuenta con responsable, finalidad, base, publicación, destinatarios, plazo y derechos. No asumir consentimiento laboral automático. Preferir token revocable a contraseña cifrada y definir borrado/revocación local.

#### Fase 6 Checklist e impacto

- [ ] Finalidades/bases/plazos documentados y control de publicidad; revocar permiso no se presenta como borrado retroactivo.
- KPI a medir: Task Success y confianza; validación jurídica pendiente. No se asigna mejora numérica sin línea base.

### A36 CSV PDF y selector de documentos

Rol: Operador y gestores según canal. Severidad: **Media**. Evidencia: [MainActivity.java:1332](../src/android/app/src/main/java/com/aeriq/app/MainActivity.java#L1332), símbolo `private void writePdf`.

#### Fase 1 Arquitectura nativa y ergonomía

SAF y escritura asíncrona de CSV/PDF; gestores usan exportación web para gestión extensa.

#### Fase 2 Evaluación cognitiva

Nombre/alcance debe anticipar periodo, sensor, origen y cobertura; informe parcial no equivale a total.

#### Fase 3 Accesibilidad privacidad y marco legal

PDF dibujado en Canvas no implica PDF etiquetado accesible; CSV ayuda si está estructurado.

#### Fase 4 Heurísticas y estados límite

Cancelar/fallar destino se gestiona por callback. El archivo queda fuera de la protección de la sesión local.

#### Fase 5 Problema justificación y refactorización

**Problema encontrado:** Cobertura y accesibilidad del archivo no formalizadas.

**Justificación:** Nielsen 1 y acceso equivalente: guardar un archivo no demuestra que sea completo ni utilizable con tecnología de apoyo.

**Cambio propuesto:** Metadatos de periodo/unidad/organización/origen y muestra parcial. Cabeceras CSV estables, revisar fórmulas en texto; PDF etiquetado o alternativa equivalente. No exportar secretos.

#### Fase 6 Checklist e impacto

- [ ] Cancelar no da falso éxito; muestra parcial se identifica y datos se leen con tecnología de apoyo.
- KPI a medir: Task Success y Time on Task. No se asigna mejora numérica sin línea base.

## Refactorizaciones prioritarias

Los fragmentos son orientativos para Java/Views; no están aplicados ni compilados como cambios de producto en esta auditoría.

### Encabezados y objetivos táctiles

```java
// Sustituye la llamada directa API 28 del tutorial.
ViewCompat.setAccessibilityHeading(title, true);

// Tras retirar el override global de densityDpi.
target.setMinimumWidth(ui.dp(48));
target.setMinimumHeight(ui.dp(48));
// Contenedor WRAP_CONTENT, nunca altura fija inferior al contenido.
```

### Asignación sin perder contexto de error

```java
AlertDialog dialog = builder.setPositiveButton("Asignar", null).create();
dialog.setOnShowListener(ignored -> {
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
        if (!validateInline()) return;
        assignOnce(result -> {
            if (result.ok) dialog.dismiss();
            else showInlineError(result.message);
        });
    });
});
dialog.show();
```

`validateInline`, `assignOnce` y `result` representan responsabilidades propuestas, no métodos existentes. Bloquear la repetición mientras se envía y no conservar referencias inválidas a ventanas destruidas.

### Separar borrador y estado remoto

`NoticeDraft(accountId, conversationId, recipientId, subject, body, dirty)` debe existir separado de `NoticeUiState(loading, content, error, sending)`. Una recarga de bandeja no puede reemplazar el editor. Definir conservación y limpieza al cerrar sesión; no incluir contraseñas ni OTP en estado persistente.

Para lecturas, conservar `value`, `unit`, `capturedAt`, `freshness`, `validity` y `syncState` de forma independiente. La palabra Enviado se reserva al ACK válido, no a la mera intención de sincronizar.

### Texto Canvas y alternativa equivalente

```java
paint.setTextSize(TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_SP, 12, getResources().getDisplayMetrics()));
// Además: resumen y lista de valores accesibles.
```

Aumentar texto Canvas sin ampliar márgenes/ejes puede crear nuevos recortes. Se necesita medir y ofrecer una tabla accesible, no solo cambiar la unidad.

## Heurísticas de Nielsen

| Heurística | Evaluación y aplicación concreta |
| --- | --- |
| Visibilidad del estado | Separar BLE, lectura reciente, cola y ACK en Mi sensor |
| Correspondencia con mundo real | Asignado no es conectado; media de muestras no es dosis respirada |
| Control y libertad | Conservar Ahora no, cancelar tutorial, salir de cuenta temporal y parar medición |
| Consistencia y estándares | Mismos objetivos táctiles y rutas por capacidad; Java nativo no es un defecto |
| Prevención de errores | Validar asignación antes de cerrar y envío único de avisos |
| Reconocer antes que recordar | Ámbito, operador y sensor visibles en confirmaciones |
| Flexibilidad y eficiencia | Buscador de operador y acceso a ambas tareas en permisos mixtos |
| Diseño minimalista | Panel centrado en acciones reales; ayuda separada de comercial |
| Reconocer y recuperar errores | Error inline, reintento y conservación de borradores |
| Ayuda y documentación | Información de privacidad, diagnóstico y límites ambientales |

## Orden de trabajo y criterios de salida

1. Compatibilidad y accesibilidad básica: API 28 del tutorial, reducción de densidad y navegación/controles al 200 %. Conservar la fuente y el verde acordados.
2. Integridad de tarea: borradores, validación de asignación, envío único, lectura antigua y sincronización pendiente.
3. Continuidad de captura: propiedad del motor en servicio/repositorio y pruebas físicas de ciclo de vida/batería.
4. Datos comprensibles: tablas accesibles, contraste gráfico, truncamiento/cobertura y etiquetas fieles al cálculo.
5. Privacidad y adaptación: información, retención/biometría, proveedores, pantallas grandes y atrás predictivo.

La corrección se acepta cuando pasa cada checklist afectado. No se propone rehacer toda la app ni desplegar cambios de datos durante esta auditoría.

## Plan de validación pendiente

| Área | Matriz mínima | Evidencia necesaria |
| --- | --- | --- |
| Android antiguo | API 24/27 primer arranque | Tutorial sin NoSuchMethodError |
| Android reciente | API 28/31/33/35/36 | Permisos, IME, gestos y captura compatibles |
| Layout | 320/360/411/600/840 dp; fuente 100/130/200 % | Sin solapamiento/pérdida de acciones y objetivos físicos correctos |
| TalkBack | Acceso, mapa/lista, sensor, aviso y asignación | Orden, nombre, rol, estado y valores comprobables |
| Switch Access | Menús, hojas, tutorial y formularios | Acciones realizables sin gesto preciso |
| Offline | Antes de abrir, capturando, enviando y al cambiar cuenta | Cola aislada, ACK, caché fechada y recuperación |
| Interrupciones | Bloqueo, ajustes, recreación, proceso terminado y force-stop | Comportamiento documentado sin promesas falsas |
| Red | Timeout, 401/403/409/422, JSON inválido y truncamiento | Errores diferenciados y datos no confundidos con éxito |
| Sensor | Apagado, fuera de alcance, antiguo, diagnóstico, temperatura y fuera de rango | Fecha, validez, estado y recuperación sin inventar valores |
| Roles | Anónimo, visitante, operador, dos admins, invitación y mixto | Sin rutas erróneas o acción fuera de capacidad |
| Rendimiento | Macrobenchmark/traces con muchos puntos y 100 operadores | Startup, latencia, frames y batería medidos |
| Usuarios | Ciudadano, operador y admin en tareas representativas | Línea base de Task Success, Time on Task y SUS |

Tareas: consultar zona y actualidad; iniciar medición y distinguir local/remoto; recuperar envío offline; responder aviso interrumpido; asignar sensor a persona concreta; localizar privacidad y detener captura. Medir finalización sin ayuda, errores, abandonos y tiempo. SUS exige participantes y sesión real, no se deriva del código. No registrar contraseñas, texto privado ni coordenadas precisas como analítica de UX.

## Fuentes de criterios

- [Android accesibilidad y objetivos de 48 dp](https://developer.android.com/guide/topics/ui/accessibility/apps): objetivos y tecnología de apoyo.
- [WCAG 2.2](https://www.w3.org/TR/WCAG22/): contraste, redimensionado e interacción, con interpretación adecuada a software nativo.
- [W3C tamaño mínimo de objetivo](https://www.w3.org/WAI/WCAG22/Understanding/target-size-minimum): 24 CSS px y excepciones, distinto de 48 dp Android.
- [View y compatibilidad de encabezados](https://developer.android.com/reference/android/view/View#setAccessibilityHeading(boolean)): usar ViewCompat para compatibilidad anterior.
- [Atrás predictivo Android](https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture): callbacks e interacción con animaciones.
- [Ley 11/2023](https://www.boe.es/buscar/act.php?id=BOE-A-2023-11022): determinar ámbito aplicable antes de declarar obligaciones concretas.
- [Directiva 2019/882](https://eur-lex.europa.eu/eli/dir/2019/882/oj): accesibilidad de determinados productos y servicios.
- [Reglamento 2022/2065 DSA](https://eur-lex.europa.eu/eli/reg/2022/2065/oj): ámbito de servicios intermediarios.
- [RGPD](https://eur-lex.europa.eu/eli/reg/2016/679/oj): minimización, plazo y privacidad desde diseño.
- EN 301 549: identificar la edición/estatus aplicables al contrato o evaluación. No deducir conformidad de contrastes aislados o de un borrador de norma.

## Matriz final de impacto

| Pantalla o rol afectado | Severidad | Dimensión | Problema detectado | Solución o refactorización | KPI impactado |
| --- | --- | --- | --- | --- | --- |
| A01 Arquitectura y densidad / Todos | Alta | M3 / Accesibilidad / Cognitiva | Densidad artificial reduce controles y altera preferencias | Conservar densidad y adaptar composición por ventana | Task Success y SUS |
| A02 Navegación inferior y atrás / Todos y permisos mixtos | Alta | M3 / Accesibilidad / Cognitiva | Etiquetas solapadas al 200 % y destino erróneo de visitante | Destinos por capacidad y etiquetas refluibles | Task Success y Time on Task |
| A03 LOGIN Iniciar sesión / Anónimo y todas las cuentas | Media | Accesibilidad / Cognitiva | Error general y ojo de 44 dp | Error por campo, autofill y objetivo 48 dp | Task Success y Time on Task |
| A04 FORGOT Recuperar contraseña / Cuenta con correo | Media | Accesibilidad / Cognitiva | Validación mínima y confirmación efímera | Validación local y confirmación neutra persistente | Task Success y Time on Task |
| A05 RESET Nueva contraseña / Cuenta en recuperación | Media | Accesibilidad / Cognitiva | Código caducado sin recuperación diferenciada | Estados de código, reenvío y clave | Task Success y Time on Task |
| A06 EDIT_PROFILE Datos personales / Todas las cuentas | Media | Accesibilidad / Cognitiva | Borrador de perfil no recuperable | ProfileDraft por cuenta y control de descarte | Task Success y Time on Task |
| A07 CHANGE_PASSWORD Contraseña normal y temporal / Autenticado o invitación pendiente | Media | Accesibilidad / Cognitiva | Resultado y renovación biométrica poco persistentes | Errores por campo y siguiente paso explícito | Task Success y Time on Task |
| A08 MAP Mapa búsqueda y ficha / Todos | Alta | Accesibilidad / Cognitiva | Mapa sin equivalente textual y estado offline ambiguo | Lista accesible, acciones del asa y fecha de caché | Task Success y Time on Task |
| A09 LEARN Aprende / Todos | Media | Accesibilidad / Cognitiva | Normativa recortada y tabs de 44 dp | Índice accesible con alto medido | Task Success y Time on Task |
| A10 SENSOR Mi sensor y Tu día / Operador | Alta | Accesibilidad / Cognitiva | O3 ahora puede ser antiguo; sincronización poco visible | Separar frescura, validez, cola y ACK | Task Success y confianza percibida |
| A11 LINK Vincular sensor / Operador | Media | Accesibilidad / Cognitiva | Permiso, Bluetooth y búsqueda poco diferenciados | Estados y CTAs específicos de recuperación | Task Success y Time on Task |
| A12 HISTORY Historial / Operador | Alta | Accesibilidad / Cognitiva | Historial parcial parece completo; gráfico no equivalente | Cobertura, agregados y tabla accesible | Task Success y Time on Task |
| A13 CONFIG Detalles del sensor / Operador | Media | Accesibilidad / Cognitiva | GPS autorizado puede carecer de posición válida | Estado separado de permiso, proveedor y precisión | Task Success y Time on Task |
| A14 COMPARE Comparar zonas / Todos | Alta | Accesibilidad / Cognitiva | Se descarta truncamiento y se eligen zonas automáticamente | Cobertura, selección explícita y tabla | Task Success y Time on Task |
| A15 SERVICES Ayuda y contacto / Autenticados según navegación actual | Media | Accesibilidad / Cognitiva | Ayuda sin alternativa de contacto ni acceso a privacidad | Ayuda contextual, privacidad y kits separados | Task Success y Time on Task |
| A16 ACCOUNT Cuenta y cerrar sesión / Todas las cuentas | Media | Accesibilidad / Cognitiva | Asignado se etiqueta conectado | Estado BLE real y explicación de pendientes | Task Success y Time on Task |
| A17 PANEL Gestión móvil / Admin principal y admin de campaña | Media | Accesibilidad / Cognitiva | Funciones web parecen acciones nativas | Acciones móviles primero y ámbito visible | Task Success y Time on Task |
| A18 ASSIGN Asignar sensor / Admin con equipo.gestionar | Alta | Accesibilidad / Cognitiva | Selector de operador no escala | Búsqueda, lista desplazable y envío único | Task Success y Time on Task |
| A19 NOTICES Bandeja / Cuenta con organización y contactos autorizados | Media | Accesibilidad / Cognitiva | Vacío, sin contactos y error poco accionables | Estados y recuperación diferenciados | Task Success y Time on Task |
| A20 NOTICE Conversación y respuesta / Emisor y destinatario autorizados | Alta | Accesibilidad / Cognitiva | Recarga puede borrar respuesta y permite repetición | ReplyDraft independiente y operación idempotente | Task Success y Time on Task |
| A21 NOTICE_NEW Nuevo aviso / Cuenta con destinatarios autorizados | Alta | Accesibilidad / Cognitiva | Carga de contactos puede borrar nuevo aviso | Draft separado de destinatarios y sending flag | Task Success y Time on Task |
| A22 Animación de arranque / Todos | Baja | M3 / Accesibilidad / Cognitiva | Duración de arranque no medida | Medir startup y respetar reducción de movimiento | Time on Task |
| A23 Tutorial de primera entrada / Público operador y gestores | Alta | Accesibilidad / Cognitiva | API 28 sin compatibilidad en tutorial | ViewCompat y tarjeta modal desplazable | Task Success y Time on Task |
| A24 Hoja Estado del sensor / Operador | Media | Accesibilidad / Cognitiva | Estado en instantánea y reintento sin seguimiento | Fecha o suscripción y resultado visible | Task Success y Time on Task |
| A25 Hoja Medir con móvil bloqueado / Operador | Media | Accesibilidad / Cognitiva | Promesa de segundo plano más fuerte que su garantía | Verificar servicio y reflujo de acciones | Task Success y Time on Task |
| A26 Hoja Capas y radio / Cuenta con capas habilitadas | Media | Accesibilidad / Cognitiva | Filtros pierden continuidad y radio poco accesible | MapUiState y valor accesible del radio | Task Success y Time on Task |
| A27 Diálogo Elegir operador / Admin de campaña | Alta | Accesibilidad / Cognitiva | Diálogo se cierra al validar un error | Listener posterior a show y conservación del formulario | Task Success y Time on Task |
| A28 Sensor no asignado y error de asignación / Operador y admin | Media | Accesibilidad / Cognitiva | Errores de asignación poco diferenciados | Recuperación según causa y permiso | Task Success y Time on Task |
| A29 Confirmación de clave para biometría / Cuenta autenticada | Media | Privacidad / Cognitiva / Accesibilidad | Error puede cerrar enrolamiento; contraseña reutilizable local | Validación persistente y credencial revocable | Task Success y Time on Task |
| A30 Google y BiometricPrompt del sistema / Todas las cuentas | Media | Accesibilidad / Cognitiva | Cancelación, configuración y servidor requieren mensajes distintos | Retornos seguros y cuenta vinculada clara | Task Success y Time on Task |
| A31 Diálogos educativos y navegador / Todos | Baja | Accesibilidad / Cognitiva | Información y lecturas pueden confundirse | Carácter informativo y fuente actualizada | Task Success y Time on Task |
| A32 Permisos y ajustes del sistema / Operador y usuario del mapa | Alta | Accesibilidad / Cognitiva | sharing no confirma servicio activo | StartResult y permisos contextuales | Task Success y Time on Task |
| A33 Captura servicio y cola offline / Operador | Alta | Arquitectura / Privacidad / Cognitiva | Motor depende de Activity; reanudación no definida | Motor en servicio/repositorio y política de recuperación | Task Success y Time on Task |
| A34 Gráficos contraste y métricas / Público y operador | Alta | Accesibilidad / Cognitiva | Canvas sin valores accesibles y métricas ambiguas | Tabla, contraste, sp y etiquetas fieles al cálculo | Task Success y Time on Task |
| A35 Privacidad credenciales y proveedores / Todas las cuentas y público del mapa | Alta | Legal / Privacidad / Cognitiva | Información de privacidad y política de secretos incompletas | Itinerario informativo y retención/credenciales definidas | Task Success y confianza; validación jurídica pendiente |
| A36 CSV PDF y selector de documentos / Operador y gestores según canal | Media | Privacidad / Cognitiva / Accesibilidad | Cobertura y accesibilidad del archivo no formalizadas | Metadatos y alternativa documental accesible | Task Success y Time on Task |

## Inventario de código revisado

[Inventario con huellas SHA256](assets/auditoria-android-2026-12-06/inventario.json). La inclusión en inventario no implica que cada rama haya sido ejecutada en dispositivo.

| Archivo | Líneas |
| --- | --- |
| `src/android/app/src/main/java/com/aeriq/app/ble/AeriqBleController.java` | 402 |
| `src/android/app/src/main/java/com/aeriq/app/ble/BeaconReading.java` | 35 |
| `src/android/app/src/main/java/com/aeriq/app/ble/IBeaconParser.java` | 78 |
| `src/android/app/src/main/java/com/aeriq/app/ble/LiveMeasurement.java` | 25 |
| `src/android/app/src/main/java/com/aeriq/app/data/AeriqAuthManager.java` | 244 |
| `src/android/app/src/main/java/com/aeriq/app/data/AeriqFieldClient.java` | 362 |
| `src/android/app/src/main/java/com/aeriq/app/data/AeriqTokenStore.java` | 120 |
| `src/android/app/src/main/java/com/aeriq/app/data/ApiRoutes.java` | 24 |
| `src/android/app/src/main/java/com/aeriq/app/data/AppPrefs.java` | 90 |
| `src/android/app/src/main/java/com/aeriq/app/data/BiometricAccessStore.java` | 247 |
| `src/android/app/src/main/java/com/aeriq/app/data/CampaignTeam.java` | 104 |
| `src/android/app/src/main/java/com/aeriq/app/data/ForegroundCaptureLocation.java` | 183 |
| `src/android/app/src/main/java/com/aeriq/app/data/JsonHttp.java` | 111 |
| `src/android/app/src/main/java/com/aeriq/app/data/MeasurementCsv.java` | 40 |
| `src/android/app/src/main/java/com/aeriq/app/data/Notices.java` | 172 |
| `src/android/app/src/main/java/com/aeriq/app/data/OrbAssignment.java` | 73 |
| `src/android/app/src/main/java/com/aeriq/app/data/PasswordRules.java` | 64 |
| `src/android/app/src/main/java/com/aeriq/app/data/PlaceSearch.java` | 254 |
| `src/android/app/src/main/java/com/aeriq/app/data/PublicReadings.java` | 606 |
| `src/android/app/src/main/java/com/aeriq/app/data/ReadingOutbox.java` | 105 |
| `src/android/app/src/main/java/com/aeriq/app/data/StoredReading.java` | 60 |
| `src/android/app/src/main/java/com/aeriq/app/MainActivity.java` | 1671 |
| `src/android/app/src/main/java/com/aeriq/app/MeasurementService.java` | 199 |
| `src/android/app/src/main/java/com/aeriq/app/ui/AppSheet.java` | 259 |
| `src/android/app/src/main/java/com/aeriq/app/ui/AuthScreens.java` | 492 |
| `src/android/app/src/main/java/com/aeriq/app/ui/DesignScreens.java` | 992 |
| `src/android/app/src/main/java/com/aeriq/app/ui/InsetScrollView.java` | 26 |
| `src/android/app/src/main/java/com/aeriq/app/ui/MeasurementGraph.java` | 75 |
| `src/android/app/src/main/java/com/aeriq/app/ui/NoticeScreens.java` | 290 |
| `src/android/app/src/main/java/com/aeriq/app/ui/PublicMapScreen.java` | 1407 |
| `src/android/app/src/main/java/com/aeriq/app/ui/Quality.java` | 128 |
| `src/android/app/src/main/java/com/aeriq/app/ui/SensorWidgets.java` | 352 |
| `src/android/app/src/main/java/com/aeriq/app/ui/SplashView.java` | 226 |
| `src/android/app/src/main/java/com/aeriq/app/ui/SpotlightTour.java` | 388 |
| `src/android/app/src/main/java/com/aeriq/app/ui/Views.java` | 516 |
| `src/android/app/src/main/java/com/aeriq/app/ui/WorkScreens.java` | 852 |
