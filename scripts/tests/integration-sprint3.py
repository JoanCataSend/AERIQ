"""
Fichero: integration-sprint3.py
Autor: Codigo Norte
Descripción: Integración del Sprint 3 con PHP y MariaDB reales y aislados, sobre 1-instalar.sql + 2-simulacion.sql.
Fecha: 2026-12-15
Copyright (c) 2026 Codigo Norte

Uso (desde la raíz del repositorio):
    python scripts/tests/integration-sprint3.py --php C:/xampp/php/php.exe --mysql-bin C:/xampp/mysql/bin

Comprueba con las cuentas de simulación (contraseña 1234):
- T56: field.php?action=battery responde 410.
- T61: el radio de la campaña admite de 20 a 100 m.
- T69: el mapa de temperatura (magnitude=temperatura) sin umbrales; magnitudes desconocidas → 422.
- T72: resumen de actividad (field.php?action=summary y «Mi campaña»): solo ozono válido y real.
- T73: comparación de zonas pública (solo campañas publicadas) y de campaña (solo la propia, con informes.ver).
No toca src/web/server/SDBaseDatos.php: copia la web a .local-backups/sprint3-* y la borra al terminar.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import time
import urllib.error
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[2]


def port():
    with socket.socket() as s:
        s.bind(('127.0.0.1', 0))
        return s.getsockname()[1]


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--php', default='C:/xampp/php/php.exe')
    args.add_argument('--mysql-bin', default='C:/xampp/mysql/bin')
    args.add_argument('--conservar', action='store_true', help='no borra la carpeta temporal al terminar')
    opt = args.parse_args()
    folder = ROOT / '.local-backups' / ('sprint3-' + uuid.uuid4().hex[:8])
    web = folder / 'web'
    shutil.copytree(ROOT / 'src/web', web, ignore=shutil.ignore_patterns('*.md', 'SDBaseDatos.php', 'SMTPConfig.php', 'MailConfig.php', 'vendor'))
    binary = Path(opt.mysql_bin)
    flags = subprocess.CREATE_NO_WINDOW if os.name == 'nt' else 0
    dbport, httpport = port(), port()
    subprocess.run([str(binary / 'mysql_install_db.exe'), f'--datadir={folder / "db"}', f'--port={dbport}', '--silent'], check=True, capture_output=True, creationflags=flags)
    mysql = [str(binary / 'mysql.exe'), '--no-defaults', '--default-character-set=utf8mb4', '--host=127.0.0.1', f'--port={dbport}', '--user=root', '--batch', '--skip-column-names']

    def sql(text):
        r = subprocess.run(mysql, input='USE aeriq;' + text, text=True, encoding='utf-8', errors='replace', capture_output=True, creationflags=flags)
        if r.returncode:
            raise RuntimeError(r.stderr)
        return r.stdout.strip()

    log = (folder / 'database.log').open('w')
    db = subprocess.Popen([str(binary / 'mysqld.exe'), '--no-defaults', f'--basedir={binary.parent}', f'--datadir={folder / "db"}', f'--port={dbport}',
                           '--bind-address=127.0.0.1', '--skip-name-resolve', '--innodb-buffer-pool-size=32M', f'--tmpdir={folder}'], stdout=log, stderr=log, creationflags=flags)
    php = httplog = None
    try:
        deadline = time.monotonic() + 25
        while True:
            r = subprocess.run(mysql, input='SELECT 1', text=True, capture_output=True, creationflags=flags)
            if r.returncode == 0:
                break
            if time.monotonic() > deadline:
                raise RuntimeError('MariaDB aislada no ha arrancado')
            time.sleep(.2)
        subprocess.run(mysql, input='CREATE DATABASE aeriq CHARACTER SET utf8mb4;', text=True, check=True, capture_output=True, creationflags=flags)
        sql((ROOT / 'src/database/1-instalar.sql').read_text(encoding='utf-8') + '\n' + (ROOT / 'src/database/2-simulacion.sql').read_text(encoding='utf-8'))
        (web / 'server/SDBaseDatos.php').write_text(f"<?php return ['host'=>'127.0.0.1','port'=>{dbport},'user'=>'root','password'=>'','database'=>'aeriq'];", encoding='utf-8')
        httplog = (folder / 'http.log').open('w')
        php = subprocess.Popen([opt.php, '-S', f'127.0.0.1:{httpport}', '-t', str(web)], stdout=httplog, stderr=httplog, creationflags=flags)
        base = f'http://127.0.0.1:{httpport}/'
        cookies, csrf = {}, {}

        def request(path, body=None, identity=None, token=None):
            headers = {'Accept': 'application/json'}
            if identity and identity in cookies:
                headers['Cookie'] = cookies[identity]
            if body is not None:
                headers['Content-Type'] = 'application/json'
                if identity:
                    headers['X-CSRF-Token'] = csrf.get(identity, '')
            if token:
                headers['X-AERIQ-Token'] = token
            req = urllib.request.Request(base + path, data=None if body is None else json.dumps(body).encode(), headers=headers)
            try:
                r = urllib.request.urlopen(req, timeout=20)
            except urllib.error.HTTPError as e:
                r = e
            raw = r.read().decode('utf-8-sig')
            try:
                data = json.loads(raw)
            except ValueError:
                raise AssertionError(f'No JSON ({r.status}) {path}: {raw[:800]}')
            if identity:
                cookie = r.headers.get('Set-Cookie')
                if cookie:
                    cookies[identity] = cookie.split(';')[0]
                if 'csrf' in data:
                    csrf[identity] = data['csrf']
            return r.status, data

        def expect(code, path, body=None, identity=None, token=None):
            status, data = request(path, body, identity, token)
            assert status == code, (path, status, code, data)
            return data

        deadline = time.monotonic() + 10
        while True:
            try:
                expect(200, 'public.php?action=services')
                break
            except OSError:
                if time.monotonic() > deadline:
                    raise
                time.sleep(.2)

        admin_email, worker_email = 'analista.simulacion@aeriq.example', 'operador.simulacion@aeriq.example'
        for identity, email in [('admin', admin_email), ('worker', worker_email)]:
            expect(200, 'auth.php?action=session', identity=identity)
            expect(200, 'auth.php?action=login', {'email': email, 'password': '1234'}, identity)
            expect(200, 'auth.php?action=session', identity=identity)
        admin_token = expect(200, 'mobile-auth.php?action=login', {'email': admin_email, 'password': '1234'})['token']
        worker_token = expect(200, 'mobile-auth.php?action=login', {'email': worker_email, 'password': '1234'})['token']
        admin_campaign = sql(f"SELECT campana_id FROM usuarios WHERE email='{admin_email}'")
        worker_id = sql(f"SELECT id FROM usuarios WHERE email='{worker_email}'")

        # T56: la batería ya no se registra.
        expect(410, 'field.php?action=battery', {'level': 50}, token=worker_token)

        # T69: mapa de temperatura sin umbrales; magnitud desconocida rechazada.
        temp = expect(200, 'public.php?action=map&mode=simulated&hours=0&magnitude=temperatura')
        assert temp['magnitude'] == 'temperatura' and temp['measurements'], 'hay temperatura simulada publicada'
        assert all(r['magnitud'] == 'temperatura' and r['umbral_alto'] is None and r['unidad'] == '°C' for r in temp['measurements'])
        ozone = expect(200, 'public.php?action=map&mode=simulated&hours=0')
        assert ozone['magnitude'] == 'ozono' and all(r['unidad'] == 'ppb' and r['umbral_alto'] for r in ozone['measurements'])
        expect(422, 'public.php?action=map&magnitude=co2')
        org_temp = expect(200, 'portal.php?action=map&mode=simulated&hours=0&magnitude=temperatura', identity='admin')
        assert all(r['magnitud'] == 'temperatura' for r in org_temp['measurements'])

        # T61: radio de 20 a 100 m.
        thresholds = sql(f"SELECT CONCAT(umbral_medio,',',umbral_alto) FROM campana_umbrales WHERE campana_id={admin_campaign} AND magnitud_id=14")
        medium, high = [float(x) for x in (thresholds or '60,100').split(',')]
        public = sql(f'SELECT publicar FROM campanas WHERE id={admin_campaign}') == '1'
        for radius in (100, 20):
            expect(200, 'portal.php?action=campaign-settings', {'medium': medium, 'high': high, 'radius': radius, 'public': public}, 'admin')
            assert sql(f'SELECT radio_m FROM campanas WHERE id={admin_campaign}') == str(radius)
        for radius in (101, 19):
            expect(422, 'portal.php?action=campaign-settings', {'medium': medium, 'high': high, 'radius': radius, 'public': public}, 'admin')
        expect(200, 'portal.php?action=campaign-settings', {'medium': medium, 'high': high, 'radius': 30, 'public': public}, 'admin')

        # T73: comparación pública (solo campañas publicadas, real y simulado separados).
        published = set(sql('SELECT id FROM campanas WHERE publicar=1').split())
        for period in (24, 168, 720):
            data = expect(200, f'public.php?action=compare&period={period}')
            assert data['source'] == 'publico' and data['period'] == period and data['buckets'] == {24: 24, 168: 7, 720: 30}[period]
            for z in data['zones']:
                assert z['campaignId'] in published and 'campana' not in z, z
                assert z['minimo'] <= z['media'] <= z['maximo'] and len(z['serie']) == data['buckets']
                assert z['suficiente'] == (z['mediciones'] >= 3 and z['puntos'] >= 3)
        month = expect(200, 'public.php?action=compare&period=720')['zones']
        assert len({z['campaignId'] for z in month}) >= 2, 'hay al menos dos zonas publicadas que comparar'
        assert len({z['key'] for z in month}) == len(month), 'una entrada por zona y origen'
        expected = sql("SELECT ROUND(AVG(l.valor),1),ROUND(MIN(l.valor),1),ROUND(MAX(l.valor),1),COUNT(*) FROM mediciones l JOIN asignaciones a ON a.id=l.asignacion_id "
                       f"WHERE a.campana_id={month[0]['campaignId']} AND l.simulado={int(month[0]['simulado'])} AND l.valida=1 AND l.magnitud_id=14 AND l.latitud IS NOT NULL "
                       "AND l.capturada_en>=DATE_SUB(UTC_TIMESTAMP(),INTERVAL 720 HOUR)").split('\t')
        z = month[0]
        assert [abs(float(expected[0]) - z['media']) <= .1, float(expected[1]) == z['minimo'], float(expected[2]) == z['maximo'], int(expected[3]) == z['mediciones']] == [True] * 4, (expected, z)
        expect(422, 'public.php?action=compare&period=48')

        # T73: comparación de la campaña: solo la propia y solo con informes.ver (web y móvil).
        own = expect(200, 'portal.php?action=compare&period=720', identity='admin')
        assert own['source'] == 'campana' and own['zones'] and all(z['campaignId'] == admin_campaign and z['campana'] for z in own['zones'])
        mobile_own = expect(200, 'mobile-team.php?action=compare&period=720', token=admin_token)
        assert [z['key'] for z in mobile_own['zones']] == [z['key'] for z in own['zones']]
        expect(403, 'portal.php?action=compare&period=720', identity='worker')
        expect(403, 'mobile-team.php?action=compare&period=720', token=worker_token)
        expect(401, 'portal.php?action=compare&period=720')

        # T72: resumen de actividad. Con solo datos simulados, todo a cero.
        summary = expect(200, 'field.php?action=summary', token=worker_token)['summary']
        assert summary['total'] == {'segundos': 0, 'metros': 0, 'mediciones': 0}, summary
        assignment = sql(f'SELECT id FROM asignaciones WHERE trabajador_id={worker_id} ORDER BY finalizada_en IS NULL DESC,id DESC LIMIT 1')
        rows = []
        for i in range(3):  # 3 lecturas reales cada 30 s, ~11 m entre ellas
            rows.append(f"({assignment},14,{40 + i},DATE_SUB(UTC_TIMESTAMP(),INTERVAL {120 - 30 * i} SECOND),{38.99665 + i * 0.0001},-0.166,5,0,1,'it-real-{i}')")
        rows.append(f"({assignment},14,500,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 30 SECOND),38.9970,-0.166,5,0,0,'it-invalid')")
        rows.append(f"({assignment},12,21,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 20 SECOND),38.9970,-0.166,5,0,1,'it-temp')")
        columns = 'asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,simulado,valida,evento'
        sql(f'INSERT INTO mediciones ({columns}) VALUES ' + ','.join(rows))
        summary = expect(200, 'field.php?action=summary', token=worker_token)['summary']
        for period in ('semana', 'mes', 'total'):
            s = summary[period]
            assert s['mediciones'] == 3 and s['segundos'] == 60 and abs(s['metros'] - 22) <= 1, (period, s)
        mine = expect(200, 'portal.php?action=my-campaign', identity='worker')
        assert mine['activity']['summary']['total']['mediciones'] == 3

        print('AERIQ Sprint 3 OK: batería 410, radio 20–100 m, mapa de temperatura, comparación pública y de campaña, resumen de actividad.')
    finally:
        for process in (php, db):
            if process:
                process.terminate()
                process.wait(20)
        log.close()
        if httplog:
            httplog.close()
        if not opt.conservar:
            # MariaDB tarda un momento en soltar sus archivos en Windows.
            for _ in range(10):
                shutil.rmtree(folder, ignore_errors=True)
                if not folder.exists():
                    break
                time.sleep(.5)


if __name__ == '__main__':
    main()
