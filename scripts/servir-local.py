"""
Fichero: servir-local.py
Autor: Codigo Norte
Descripción: Web local con PHP y MariaDB reales (XAMPP) para probar login, cierre de sesión y panel.
Fecha: 2026-12-07
Copyright (c) 2026 Codigo Norte

Sirve src/web tal cual (los cambios se ven al recargar) en http://127.0.0.1:8771 con una base MariaDB
aislada en .local-backups/web-local/db (puerto 3317), creada con 1-instalar.sql y 2-simulacion.sql.
La base se conserva entre ejecuciones; --reiniciar la crea de nuevo. Cuentas: src/database/README.md
(las de simulación usan la contraseña 1234).

Escribe src/web/server/SDBaseDatos.php (excluido de Git) solo si no existe o si ya apunta a esta base local,
y lo borra al parar: nunca sobrescribe una configuración real.
"""
import argparse
from pathlib import Path
import shutil
import subprocess
import time

ROOT = Path(__file__).resolve().parents[1]
WEB = ROOT / 'src/web'
FOLDER = ROOT / '.local-backups/web-local'
CONFIG = WEB / 'server/SDBaseDatos.php'
FLAGS = getattr(subprocess, 'CREATE_NO_WINDOW', 0)


# ----------------------------------------------------------------
#
# port: N --> local_config() --> Text
#
# Contenido de SDBaseDatos.php para la base local.
#
# ----------------------------------------------------------------
def local_config(port):
    return f"<?php\n// Generado por scripts/servir-local.py: base local de pruebas.\nreturn ['host'=>'127.0.0.1','port'=>{port},'user'=>'root','password'=>'','database'=>'aeriq'];\n"


def main():
    args = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    args.add_argument('--php', default='C:/xampp/php/php.exe')
    args.add_argument('--mysql-bin', default='C:/xampp/mysql/bin')
    args.add_argument('--puerto', type=int, default=8771)
    args.add_argument('--puerto-db', type=int, default=3317)
    args.add_argument('--reiniciar', action='store_true', help='borra la base local y la vuelve a crear')
    opt = args.parse_args()
    binary, datadir = Path(opt.mysql_bin), FOLDER / 'db'

    expected = local_config(opt.puerto_db)
    if CONFIG.exists() and CONFIG.read_text(encoding='utf-8') != expected:
        raise SystemExit(f'{CONFIG} ya existe con otra configuración; no se sobrescribe. Renómbralo para usar la base local.')

    if opt.reiniciar and datadir.exists():
        shutil.rmtree(datadir)
    fresh = not datadir.exists()
    FOLDER.mkdir(parents=True, exist_ok=True)
    if fresh:
        subprocess.run([str(binary / 'mysql_install_db.exe'), f'--datadir={datadir}', f'--port={opt.puerto_db}', '--silent'], check=True, capture_output=True, creationflags=FLAGS)
    client = [str(binary / 'mysql.exe'), '--no-defaults', '--default-character-set=utf8mb4', '--host=127.0.0.1', f'--port={opt.puerto_db}', '--user=root', '--batch', '--skip-column-names']

    # ----------------------------------------------------------------
    #
    # text: Text --> sql() --> Text
    #
    # Ejecuta SQL en la base local.
    #
    # ----------------------------------------------------------------
    def sql(text):
        r = subprocess.run(client, input=text, text=True, encoding='utf-8', capture_output=True, creationflags=FLAGS)
        if r.returncode:
            raise RuntimeError(r.stderr)
        return r.stdout.strip()

    log = (FOLDER / 'server.log').open('a', encoding='utf-8')
    db = subprocess.Popen([str(binary / 'mysqld.exe'), '--no-defaults', f'--basedir={binary.parent}', f'--datadir={datadir}', f'--port={opt.puerto_db}', '--bind-address=127.0.0.1', '--innodb-buffer-pool-size=32M'], stdout=log, stderr=log, creationflags=FLAGS)
    php = None
    try:
        for attempt in range(100):
            try:
                sql('SELECT 1')
                break
            except RuntimeError:
                if attempt == 99:
                    raise
                time.sleep(.3)
        if fresh:
            sql('CREATE DATABASE aeriq CHARACTER SET utf8mb4; USE aeriq;'
                + (ROOT / 'src/database/1-instalar.sql').read_text(encoding='utf-8') + '\n'
                + (ROOT / 'src/database/2-simulacion.sql').read_text(encoding='utf-8'))
        CONFIG.write_text(expected, encoding='utf-8')
        php = subprocess.Popen([opt.php, '-S', f'127.0.0.1:{opt.puerto}', '-t', str(WEB)], stdout=log, stderr=log, creationflags=FLAGS)
        print(f'Web con base de datos local: http://127.0.0.1:{opt.puerto}  (Ctrl+C para parar)', flush=True)
        print('Cuentas de prueba (contraseña 1234): analista.simulacion@aeriq.example, operador.simulacion@aeriq.example', flush=True)
        php.wait()
    except KeyboardInterrupt:
        pass
    finally:
        for process in (php, db):
            if process:
                process.terminate()
                process.wait(20)
        if CONFIG.exists() and CONFIG.read_text(encoding='utf-8') == expected:
            CONFIG.unlink()
        log.close()


if __name__ == '__main__':
    main()
