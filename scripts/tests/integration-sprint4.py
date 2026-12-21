"""
Fichero: integration-sprint4.py
Autor: Codigo Norte
Descripción: Integración del Sprint 4 (T77–T81) con PHP y MariaDB reales y aislados, sobre 1-instalar.sql + 2-simulacion.sql.
Fecha: 2026-12-21
Copyright (c) 2026 Codigo Norte

Uso (desde la raíz del repositorio):
    python -X utf8 scripts/tests/integration-sprint4.py --php C:/xampp/php/php.exe --mysql-bin C:/xampp/mysql/bin

Comprueba con las cuentas de simulación (contraseña 1234) y un correo falso que escribe en mail.jsonl:
- T79: campaign-extend solo amplía la campaña propia, hacia delante y como mucho un año.
- T80: campaign-settings devuelve 422 con el campo en los errores de rango.
- T81: worker-import crea las filas correctas con su invitación y devuelve las erróneas.
- T77: correo al admin de campaña al activar una cuenta y al caducar una invitación, una sola vez cada uno.
- T78: una solicitud de kit ya no exige zona ni objetivos; un estudio sí.
No toca src/web/server/SDBaseDatos.php: copia la web a .local-backups/sprint4-* y la borra al terminar.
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
    folder = ROOT / '.local-backups' / ('sprint4-' + uuid.uuid4().hex[:8])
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
        (web / 'server/SMTPConfig.php').write_text("<?php return ['host'=>'test','port'=>2525,'username'=>'test','password'=>'test','from_email'=>'airq@example.test'];", encoding='utf-8')
        (web / 'vendor').mkdir(exist_ok=True)
        (web / 'vendor/autoload.php').write_text('''<?php namespace PHPMailer\\PHPMailer;
class PHPMailer {
 public $Subject='';public $Body='';public $AltBody='';public $CharSet='';public $Host='';public $Port=0;public $SMTPAuth=false;public $Username='';public $Password='';public $SMTPSecure='';
 public function __construct(...$v){} public function isSMTP(){} public function isHTML($v=true){} public function setFrom(...$v){}
 public function addAddress($recipient){$this->recipient=$recipient;}
 public function addReplyTo($address){}
 public function send(){file_put_contents(__DIR__.'/mail.jsonl',json_encode(['to'=>$this->recipient,'subject'=>$this->Subject,'text'=>$this->AltBody])."\\n",FILE_APPEND);}
}''', encoding='utf-8')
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

        mailfile = web / 'vendor/mail.jsonl'

        def mails():
            if not mailfile.exists():
                return []
            return [json.loads(line) for line in mailfile.read_text(encoding='utf-8').splitlines() if line.strip()]

        admin_email, worker_email = 'analista.simulacion@aeriq.example', 'operador.simulacion@aeriq.example'
        for identity, email in [('admin', admin_email), ('worker', worker_email)]:
            expect(200, 'auth.php?action=session', identity=identity)
            expect(200, 'auth.php?action=login', {'email': email, 'password': '1234'}, identity)
            expect(200, 'auth.php?action=session', identity=identity)
        campaign = sql(f"SELECT campana_id FROM usuarios WHERE email='{admin_email}'")

        # ---------------------------------------------------------- T79: ampliar la campaña
        fin = sql(f'SELECT fin FROM campanas WHERE id={campaign}')
        later = sql(f"SELECT DATE_ADD('{fin}', INTERVAL 10 DAY)")
        r = expect(200, 'portal.php?action=campaign-extend', {'end': later}, 'admin')
        assert r['end'] == later and 'ampliada' in r['message'], r
        assert sql(f'SELECT fin FROM campanas WHERE id={campaign}') == later
        assert expect(422, 'portal.php?action=campaign-extend', {'end': later}, 'admin')['field'] == 'end'
        expect(422, 'portal.php?action=campaign-extend', {'end': '2020-01-01'}, 'admin')
        expect(422, 'portal.php?action=campaign-extend', {'end': sql(f"SELECT DATE_ADD('{later}', INTERVAL 400 DAY)")}, 'admin')
        expect(422, 'portal.php?action=campaign-extend', {'end': '31/12/2027'}, 'admin')
        expect(403, 'portal.php?action=campaign-extend', {'end': sql(f"SELECT DATE_ADD('{later}', INTERVAL 5 DAY)")}, 'worker')

        # ---------------------------------------------------------- T80: rangos de los ajustes
        bad = expect(422, 'portal.php?action=campaign-settings', {'medium': 80, 'high': 70, 'radius': 30, 'public': False}, 'admin')
        assert bad['field'] == 'high' and 'moderado' in bad['error'], bad
        bad = expect(422, 'portal.php?action=campaign-settings', {'medium': 60, 'high': 100, 'radius': 150, 'public': False}, 'admin')
        assert bad['field'] == 'radius' and '20 y 100' in bad['error'], bad
        bad = expect(422, 'portal.php?action=campaign-settings', {'medium': 60, 'high': 900, 'radius': 30, 'public': False}, 'admin')
        assert bad['field'] == 'high', bad

        # ---------------------------------------------------------- T81: importar operadores
        before = len(mails())
        rows = [{'name': 'Imma', 'last': 'Importada', 'email': 'imma.import@example.test', 'phone': '612345678'},
                {'name': 'Joan', 'last': 'Importat', 'email': 'joan.import@example.test'},
                {'name': 'Mal', 'last': 'Correo', 'email': 'no-es-correo'},
                {'name': 'Pau', 'last': 'Repetido', 'email': worker_email}]
        r = expect(200, 'portal.php?action=worker-import', {'rows': rows}, 'admin')
        assert len(r['created']) == 2 and [e['row'] for e in r['errors']] == [2, 3], r
        assert '2 operadores creados' in r['message'], r
        invites = mails()[before:]
        assert sorted(m['to'] for m in invites) == ['imma.import@example.test', 'joan.import@example.test'], invites
        assert sql("SELECT GROUP_CONCAT(DISTINCT CONCAT(r.codigo,'@',u.campana_id)) FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.email LIKE '%.import@example.test'") == f'trabajador@{campaign}'
        expect(422, 'portal.php?action=worker-import', {'rows': []}, 'admin')
        expect(422, 'portal.php?action=worker-import', {'rows': [{'name': 'x', 'last': 'y', 'email': f'n{i}@example.test'} for i in range(51)]}, 'admin')
        expect(403, 'portal.php?action=worker-import', {'rows': rows[:1]}, 'worker')
        one = expect(201, 'portal.php?action=worker', {'name': 'Nora', 'last': 'Nueva', 'email': 'nora.nueva@example.test'}, 'admin')
        assert 'Nora Nueva' in one['message'] and 'nora.nueva@example.test' in one['message'], one

        # ---------------------------------------------------------- T77: correo al activar (una vez)
        hash1234 = sql(f"SELECT password_hash FROM usuarios WHERE email='{admin_email}'")
        sql(f"UPDATE usuarios SET password_hash='{hash1234}' WHERE email='imma.import@example.test'")
        expect(200, 'auth.php?action=session', identity='imma')
        expect(200, 'auth.php?action=login', {'email': 'imma.import@example.test', 'password': '1234'}, 'imma')
        expect(200, 'auth.php?action=session', identity='imma')
        before = len(mails())
        expect(200, 'auth.php?action=change-password', {'current': '1234', 'password': 'ClaveNueva-2026'}, 'imma')
        sent = mails()[before:]
        assert [m['to'] for m in sent] == [admin_email] and 'ha activado su cuenta' in sent[0]['subject'] and 'Imma Importada' in sent[0]['subject'], sent
        expect(200, 'auth.php?action=session', identity='imma')
        expect(200, 'auth.php?action=change-password', {'current': 'ClaveNueva-2026', 'password': 'OtraClave-2026'}, 'imma')
        assert len(mails()) == before + 1, 'un segundo cambio de contraseña no vuelve a avisar'

        # ---------------------------------------------------------- T77: correo al caducar (una vez)
        sql("UPDATE usuarios SET invitacion_expira_en=DATE_SUB(UTC_TIMESTAMP(),INTERVAL 1 HOUR) WHERE email='joan.import@example.test'")
        before = len(mails())
        expect(200, 'portal.php?action=dashboard', identity='admin')
        sent = mails()[before:]
        # La simulación ya trae alguna invitación caducada: también se avisa, siempre a su admin de campaña.
        joan_mail = [m for m in sent if 'Joan Importat' in m['subject']]
        assert len(joan_mail) == 1 and all(m['to'] == admin_email and 'ha caducado' in m['subject'] for m in sent), sent
        assert 'Reenviar invitación' in joan_mail[0]['text'] and 'joan.import@example.test' in joan_mail[0]['text'], joan_mail
        sql("UPDATE usuarios SET invitacion_expira_en=DATE_SUB(UTC_TIMESTAMP(),INTERVAL 30 DAY),invitacion_avisada_en=NULL WHERE email='nora.nueva@example.test'")
        expect(200, 'portal.php?action=dashboard', identity='admin')
        worker_token = expect(200, 'mobile-auth.php?action=login', {'email': worker_email, 'password': '1234'})['token']
        expect(200, 'field.php', token=worker_token)
        assert len(mails()) == before + len(sent), 'la caducidad se avisa una sola vez (y no las de hace más de 7 días)'
        joan = sql("SELECT id FROM usuarios WHERE email='joan.import@example.test'")
        expect(200, 'portal.php?action=worker-invite', {'id': int(joan)}, 'admin')
        assert sql(f'SELECT invitacion_avisada_en IS NULL FROM usuarios WHERE id={joan}') == '1', 'reenviar borra la marca'

        # ---------------------------------------------------------- T78: solicitud de kit sin zona ni objetivos
        base_request = {'orgType': 'empresa', 'entity': 'Empresa de prueba', 'contact': 'Ana Prueba', 'email': 'ana@example.test',
                        'phone': '', 'municipality': 'Gandia', 'province': 'Valencia', 'needs': 'Medir el ozono.', 'consent': True, 'website': ''}
        kit = expect(201, 'public.php?action=request', {**base_request, 'interest': 'kits', 'zone': '', 'objectives': []})
        assert kit['id'] > 0, kit
        assert sql(f"SELECT CONCAT(zona,'|',(SELECT COUNT(*) FROM solicitud_objetivos WHERE solicitud_id={kit['id']})) FROM solicitudes WHERE id={kit['id']}") == '|0'
        study = {**base_request, 'interest': 'estudio'}
        services = expect(200, 'public.php?action=services')
        study['duration'] = services['durations'][0]
        assert expect(422, 'public.php?action=request', {**study, 'zone': 'Parque', 'objectives': []})['field'] == 'objectives'
        goal = services['objectives'][0]['codigo']
        assert expect(422, 'public.php?action=request', {**study, 'zone': '', 'objectives': [goal]})['field'] == 'zone'
        assert expect(201, 'public.php?action=request', {**study, 'zone': 'Parque', 'objectives': [goal]})['id'] > kit['id']

        print('AERIQ Sprint 4 OK: ampliar campaña, rangos de ajustes, importar operadores, correos de activación y caducidad (una vez), solicitud de kit sin zona.')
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
