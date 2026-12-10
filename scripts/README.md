# Herramientas AERIQ

Los scripts automatizan tareas de desarrollo y mantenimiento: revisan referencias y sintaxis, preparan paquetes para Plesk, ayudan a migrar datos y permiten inicializar una organización desde la línea de comandos. Las pruebas y vistas previas locales también se ejecutan desde aquí.

Python 3.9+ y biblioteca estándar, salvo la prueba DOM opcional. Se resuelve la raíz desde cada script.

| Script | Función |
| --- | --- |
| `audit-repository.py` | Estructura, referencias, exclusión de secretos y sintaxis JS/PHP disponible |
| `build-plesk-package.py` | Raíz web sin secretos/dependencias instaladas; salida nueva dentro de `.dist/` |
| `build-google-plesk-zip.py` | ZIP de cambios Google/Firebase para extraer sobre `httpdocs/`, con instrucciones |
| `migrate-legacy.php` | Inventario/importación a otra base vacía; no borra el origen |
| `bootstrap-organization.php` | Primer administrador/comercial, únicamente por CLI sobre visitante verificado |

La base se instala importando `src/database/1-instalar.sql` en phpMyAdmin (ver el [README de datos](../src/database/README.md)); ningún script la borra. Los respaldos y configuraciones temporales están en `.local-backups/` e ignorados por Git.

## Comprobaciones

```powershell
python scripts/audit-repository.py
node scripts/tests/aeriq-domain.test.js
python scripts/tests/integration-aeriq.py --php C:/xampp/php/php.exe --mysql-bin C:/xampp/mysql/bin
php scripts/tests/google-auth-unit.php
python scripts/tests/google-auth-live.py
```

La prueba live de Google solo envía un token inválido y comprueba el despliegue; no crea cuentas. Ver [pruebas-google.md](../doc/pruebas-google.md).

La integración crea instancias aisladas, prueba recreación/importación y apaga sus procesos al terminar. No carga configuración real de Plesk y usa SMTP falso retenido localmente.

La prueba DOM necesita jsdom, instalado solo como herramienta local, no como dependencia de ejecución de la web:

```powershell
npm install --prefix .local-backups/test-tools jsdom --no-audit --no-fund
node scripts/tests/ui-contract.test.js
node scripts/tests/map-interpolation.test.js
```

`preview-aeriq.js` sirve la interfaz con respuestas ficticias para una revisión manual local en `127.0.0.1:8766`, con una cuenta ficticia de administrador. Con `--invitado` responde sin sesión, como un ciudadano sin cuenta, en `127.0.0.1:8767`. No ejecuta PHP ni acredita pruebas de permisos; se detiene con Ctrl+C.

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
