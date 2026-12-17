# Fichero: integration-aeriq.py
# Autor: Codigo Norte
# Descripción: Prueba de integración: instala la base en un MariaDB aislado y recorre la API PHP real (cuentas, permisos, ingesta, informes, solicitudes).
# Fecha: 2026-09-25
# Copyright (c) 2026 Codigo Norte

"""Integración aislada de PHP/MariaDB. No usa configuraciones ni correo de Plesk."""
import argparse
import datetime as dt
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import time
import urllib.error
import urllib.request
import uuid

ROOT=Path(__file__).resolve().parents[2]

# ----------------------------------------------------------------
#
# port() --> Text
#
# ----------------------------------------------------------------
def port():
    with socket.socket() as s:
        s.bind(('127.0.0.1',0));return s.getsockname()[1]

# ----------------------------------------------------------------
#
# main() --> Text
#
# ----------------------------------------------------------------
def main():
    args=argparse.ArgumentParser(description=__doc__)
    args.add_argument('--php',default='C:/xampp/php/php.exe')
    args.add_argument('--mysql-bin',default='C:/xampp/mysql/bin')
    opt=args.parse_args()
    folder=ROOT/'.local-backups'/('integration-'+uuid.uuid4().hex[:10]);folder.mkdir(parents=True)
    web=folder/'web';(web/'server').mkdir(parents=True);(web/'vendor').mkdir()
    for p in (ROOT/'src/web').glob('*.php'):shutil.copy2(p,web/p.name)
    for p in (ROOT/'src/web/server').glob('*.php'):
        if p.name not in {'SDBaseDatos.php','SMTPConfig.php','MailConfig.php'}:shutil.copy2(p,web/'server'/p.name)
    # Capas PHP que server/ incluye con rutas relativas (../business_logic, ../database…).
    for layer in ['business_logic','communication','database']:
        if (ROOT/'src/web'/layer).is_dir():shutil.copytree(ROOT/'src/web'/layer,web/layer,ignore=shutil.ignore_patterns('*.md'))
    dbport,httpport=port(),port();binary=Path(opt.mysql_bin)
    flags=subprocess.CREATE_NO_WINDOW if os.name=='nt' else 0
    subprocess.run([str(binary/'mysql_install_db.exe'),f'--datadir={folder / "db"}',f'--port={dbport}','--silent'],check=True,capture_output=True,creationflags=flags)
    mysql=[str(binary/'mysql.exe'),'--no-defaults','--default-character-set=utf8mb4','--host=127.0.0.1',f'--port={dbport}','--user=root','--batch','--skip-column-names']

    # ----------------------------------------------------------------
    #
    # text: Text --> sql() --> Text
    #
    # ----------------------------------------------------------------
    def sql(text):
        r=subprocess.run(mysql,input=text,text=True,encoding='utf-8',errors='replace',capture_output=True,creationflags=flags)
        if r.returncode:raise RuntimeError(r.stderr)
        return r.stdout.strip()
    log=(folder/'database.log').open('w')
    db=subprocess.Popen([str(binary/'mysqld.exe'),'--no-defaults',f'--basedir={binary.parent}',f'--datadir={folder / "db"}',f'--port={dbport}','--bind-address=127.0.0.1','--skip-name-resolve','--innodb-buffer-pool-size=32M',f'--tmpdir={folder}'],stdout=log,stderr=log,creationflags=flags)
    php=None
    try:
        deadline=time.monotonic()+25
        while True:
            try:sql('SELECT 1');break
            except RuntimeError:
                if time.monotonic()>deadline:raise RuntimeError('MariaDB aislada no ha arrancado')
                time.sleep(.2)
        # Base de la instalación (src/database/1-instalar.sql) sin su organización ni su admin, para las pruebas de API.
        install=(ROOT/'src/database/1-instalar.sql').read_text(encoding='utf-8')
        simulation=(ROOT/'src/database/2-simulacion.sql').read_text(encoding='utf-8')
        schema=install+'\nDELETE FROM usuarios; DELETE FROM organizaciones;\n'
        sql('CREATE DATABASE aeriq_test CHARACTER SET utf8mb4; USE aeriq_test;'+schema)
        password='Integration-Only-2026!'
        hashed=subprocess.check_output([opt.php,'-r',f'echo password_hash("{password}", PASSWORD_DEFAULT);'],text=True).strip()
        sql(f"USE aeriq_test; INSERT INTO organizaciones(nombre) VALUES('Org A'),('Org B'); INSERT INTO usuarios(nombre,apellidos,email,password_hash,verificado_en) VALUES('Admin','A','admin-a@example.test','{hashed}',NOW()),('Admin','B','admin-b@example.test','{hashed}',NOW()),('Comercial','CN','sales@example.test','{hashed}',NOW()); UPDATE usuarios SET organizacion_id=(SELECT id FROM organizaciones WHERE nombre='Org A'),rol_id=(SELECT id FROM roles WHERE codigo='admin') WHERE email='admin-a@example.test'; UPDATE usuarios SET organizacion_id=(SELECT id FROM organizaciones WHERE nombre='Org B'),rol_id=(SELECT id FROM roles WHERE codigo='admin') WHERE email='admin-b@example.test';")
        # 1-instalar.sql: sin nombre de base, borra tablas y vistas anteriores, se puede repetir y los IDs de cuenta no se reutilizan.
        sql('CREATE DATABASE aeriq_install_test CHARACTER SET utf8mb4; USE aeriq_install_test; CREATE TABLE tabla_antigua(id INT); CREATE VIEW vista_antigua AS SELECT * FROM tabla_antigua;')
        previous_admin=0
        for _ in range(2):
            sql('USE aeriq_install_test;'+install)
            assert sql("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='aeriq_install_test' AND TABLE_TYPE='BASE TABLE'")=='33'
            assert sql("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='aeriq_install_test' AND TABLE_TYPE='VIEW'")=='4'
            assert sql('USE aeriq_install_test; SELECT id FROM magnitudes ORDER BY id')=='12\n14'
            admin_id,email,role=sql('USE aeriq_install_test; SELECT u.id,u.email,r.codigo FROM usuarios u JOIN roles r ON r.id=u.rol_id').split('\t')
            assert email=='gandia@gmail.com' and role=='admin' and int(admin_id)>previous_admin
            previous_admin=int(admin_id)
            # 2-simulacion.sql: repetible, sin duplicados, una campaña por cuenta y un AERIQ por operador.
            for _ in range(2):
                sql('USE aeriq_install_test;'+simulation)
                assert sql('USE aeriq_install_test; SELECT COUNT(*) FROM mediciones WHERE simulado=1')=='788'
                assert sql('USE aeriq_install_test; SELECT COUNT(*) FROM usuarios')=='11'
                # T58: un sensor en cada estado (sin actividad reciente, inactivo, sin uso, de baja y sin operador).
                assert sql("USE aeriq_install_test; SELECT GROUP_CONCAT(activo ORDER BY direccion_ble) FROM dispositivos WHERE direccion_ble LIKE 'D0:00:00:00:00:C%'")=='1,1,1,0,1'
                assert sql("USE aeriq_install_test; SELECT COUNT(*) FROM asignaciones a JOIN dispositivos d ON d.id=a.dispositivo_id WHERE d.direccion_ble IN ('D0:00:00:00:00:C4','D0:00:00:00:00:C5') AND a.finalizada_en IS NULL")=='0'
                assert sql('USE aeriq_install_test; SELECT COUNT(*) FROM solicitudes_historial')=='6'
                assert sql("USE aeriq_install_test; SELECT COUNT(*) FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE r.codigo<>'admin' AND u.campana_id IS NULL")=='0'
                assert sql('USE aeriq_install_test; SELECT MAX(n) FROM (SELECT COUNT(*) n FROM asignaciones WHERE finalizada_en IS NULL GROUP BY trabajador_id) t')=='1'
        assert sql("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='aeriq_install_test' AND TABLE_NAME IN ('tabla_antigua','vista_antigua')")=='0'
        sql("CREATE DATABASE aeriq_old_test; USE aeriq_old_test; CREATE TABLE AeriqUsuario(id BIGINT PRIMARY KEY,nombre VARCHAR(90),apellidos VARCHAR(120),email VARCHAR(254),telefono VARCHAR(40),password_hash VARCHAR(255),verificado_en DATETIME); CREATE TABLE Dispositivo(dispositivoId VARCHAR(16),nombre VARCHAR(100)); CREATE TABLE TipoMedida(tipoMedidaId INT,nombre VARCHAR(30),unidad VARCHAR(16)); CREATE TABLE Medida(id INT,dispositivoId VARCHAR(16),tipoMedidaId INT,valor INT,fechaHora DATETIME); INSERT INTO Dispositivo VALUES('EPSG-GTI-PROY-3A','sensor de Sprint 0'); INSERT INTO TipoMedida VALUES(14,'Ozono','ppb'),(12,'Temperatura','°C'); INSERT INTO Medida VALUES(1,'EPSG-GTI-PROY-3A',14,123,UTC_TIMESTAMP()),(2,'EPSG-GTI-PROY-3A',12,-12,UTC_TIMESTAMP());")
        sql('CREATE DATABASE aeriq_import_test; USE aeriq_import_test;'+schema)
        configs=[]
        for database in ['aeriq_old_test','aeriq_import_test']:
            cfg=folder/(database+'.php');cfg.write_text(f"<?php return ['host'=>'127.0.0.1','port'=>{dbport},'user'=>'root','password'=>'','database'=>'{database}'];")
            configs.append(str(cfg))
        migrate=[opt.php,str(ROOT/'scripts/migrate-legacy.php'),'--source='+configs[0],'--target='+configs[1]]
        assert subprocess.run(migrate,capture_output=True).returncode==0
        assert sql('USE aeriq_import_test; SELECT COUNT(*) FROM mediciones')=='0'
        imported=subprocess.run(migrate+['--apply'],capture_output=True,text=True)
        assert imported.returncode==0,imported.stderr
        assert sql('USE aeriq_import_test; SELECT GROUP_CONCAT(valor ORDER BY magnitud_id) FROM mediciones')=='-12,123'
        assert sql('USE aeriq_import_test; SELECT COUNT(*) FROM mediciones WHERE latitud IS NOT NULL')=='0'
        assert sql('USE aeriq_old_test; SELECT COUNT(*) FROM Medida')=='2'
        assert subprocess.run(migrate+['--apply'],capture_output=True).returncode!=0
        (web/'server/SDBaseDatos.php').write_text(f"<?php return ['host'=>'127.0.0.1','port'=>{dbport},'user'=>'root','password'=>'','database'=>'aeriq_test'];",encoding='utf-8')
        (web/'server/SMTPConfig.php').write_text("<?php return ['host'=>'test','port'=>2525,'username'=>'test','password'=>'test','from_email'=>'airq@example.test'];",encoding='utf-8')
        existing=subprocess.run([opt.php,str(ROOT/'scripts/bootstrap-organization.php'),'admin','admin-a@example.test','No override',str(web)],capture_output=True,text=True)
        assert existing.returncode==1 and 'sobrescrib' in existing.stderr,(existing.returncode,existing.stdout,existing.stderr)
        (web/'vendor/autoload.php').write_text('''<?php namespace PHPMailer\\PHPMailer;
class PHPMailer {
 const ENCRYPTION_SMTPS='ssl';const ENCRYPTION_STARTTLS='tls';
 public function __construct(...$v){} public function isSMTP(){} public function setFrom(...$v){}
 public function addAddress($recipient){$this->recipient=$recipient;}
 public function addReplyTo($address){$this->replyTo=$address;}
 public function send(){if(file_exists(__DIR__.'/fail-mail'))throw new \\RuntimeException('Test SMTP failure');file_put_contents(__DIR__.'/mail.jsonl',json_encode(['to'=>$this->recipient,'subject'=>$this->Subject,'replyTo'=>$this->replyTo??null,'body'=>$this->Body])."\\n",FILE_APPEND);}
}''',encoding='utf-8')
        env={**os.environ,'AERIQ_COMMERCIAL_EMAIL':'sales@example.test'}
        httplog=(folder/'http.log').open('w')
        php=subprocess.Popen([opt.php,'-S',f'127.0.0.1:{httpport}','-t',str(web)],stdout=httplog,stderr=httplog,env=env,creationflags=flags)
        base=f'http://127.0.0.1:{httpport}/';cookies={};csrf={}

        # ----------------------------------------------------------------
        #
        # path: Text, body: Text, identity: Text, token: Text --> request() --> Text
        #
        # Envía una solicitud al servicio y devuelve la respuesta validada.
        #
        # ----------------------------------------------------------------
        def request(path,body=None,identity=None,token=None):
            headers={'Accept':'application/json'}
            if identity and identity in cookies:headers['Cookie']=cookies[identity]
            if body is not None:
                headers['Content-Type']='application/json'
                if identity:headers['X-CSRF-Token']=csrf.get(identity,'')
            if token:headers['X-AERIQ-Token']=token
            req=urllib.request.Request(base+path,data=None if body is None else json.dumps(body).encode(),headers=headers)
            try:r=urllib.request.urlopen(req,timeout=15)
            except urllib.error.HTTPError as e:r=e
            raw=r.read().decode('utf-8-sig')
            try:data=json.loads(raw)
            except ValueError:raise AssertionError(f'No JSON ({r.status}) {path}: {raw[:1000]}')
            if identity:
                cookie=r.headers.get('Set-Cookie')
                if cookie:cookies[identity]=cookie.split(';')[0]
                if 'csrf' in data:csrf[identity]=data['csrf']
            return r.status,data

        # ----------------------------------------------------------------
        #
        # code: Text, path: Text, body: Text, identity: Text, token: Text --> expect() --> Text
        #
        # ----------------------------------------------------------------
        def expect(code,path,body=None,identity=None,token=None):
            status,data=request(path,body,identity,token)
            assert status==code,(path,status,code,data)
            return data
        deadline=time.monotonic()+10
        while True:
            try:expect(200,'auth.php?action=session',identity='a');break
            except OSError:
                if time.monotonic()>deadline:raise
                time.sleep(.2)
        for identity,email in [('a','admin-a@example.test'),('b','admin-b@example.test'),('sales','sales@example.test')]:
            expect(200,'auth.php?action=session',identity=identity)
            expect(200,'auth.php?action=login',{'email':email,'password':password},identity)
            expect(200,'auth.php?action=session',identity=identity)
        admin_user=expect(200,'auth.php?action=session',identity='a')['user']
        assert admin_user['role']=='admin' and 'organizacion.gestionar' in admin_user['permissions'] and admin_user['roleName']=='Administrador'
        assert 'solicitudes.gestionar' in expect(200,'auth.php?action=session',identity='sales')['user']['permissions']
        board=expect(200,'portal.php?action=dashboard',identity='a')
        assert [r['codigo'] for r in board['roles']]==['trabajador','analista'] and board['thresholds']=={'umbral_medio':60.0,'umbral_alto':100.0}
        expect(422,'portal.php?action=worker',{'name':'No','last':'Comercial','email':'no2@example.test','role':'comercial'},'a')
        expect(422,'portal.php?action=worker',{'name':'No','last':'Visitante','email':'no3@example.test','role':'visitante'},'a')
        catalogs=expect(200,'public.php?action=services');services=catalogs['services']
        assert [s['codigo'] for s in services]==['kits','estudio','asesoramiento'] and [s['mide_superficie'] for s in services]==[False,True,False]
        assert [o['codigo'] for o in catalogs['orgTypes']]==['administracion','empresa','otra']
        assert len(catalogs['objectives'])==5 and len(catalogs['provinces'])==52 and 'No lo sé' in catalogs['durations']
        worker=expect(201,'portal.php?action=worker',{'name':'Worker','last':'One','email':'worker@example.test','role':'trabajador'},'a')
        mail=json.loads((web/'vendor/mail.jsonl').read_text(encoding='utf-8').splitlines()[-1]);temporary=re.search(r'Contraseña temporal: (\w+)',mail['body']).group(1)
        expect(200,'auth.php?action=session',identity='worker')
        webworker=expect(200,'auth.php?action=login',{'email':'worker@example.test','password':temporary},'worker')
        assert webworker['user']['mustChangePassword'] is True
        expect(200,'auth.php?action=session',identity='worker')
        expect(428,'portal.php?action=dashboard',identity='worker')
        original_csrf=csrf['a'];csrf['a']='incorrect-csrf'
        expect(403,'portal.php?action=worker',{'name':'No','last':'CSRF','email':'no@example.test'},'a');csrf['a']=original_csrf
        expect(422,'portal.php?action=worker',{'name':'No','last':'Escalation','email':'no@example.test','role':'admin'},'a')
        (web/'vendor/fail-mail').touch()
        expect(500,'portal.php?action=worker',{'name':'Failed','last':'Mail','email':'failed@example.test'},'a')
        assert sql("USE aeriq_test; SELECT COUNT(*) FROM usuarios WHERE email='failed@example.test'")=='0'
        mobile=expect(200,'mobile-auth.php?action=login',{'email':'worker@example.test','password':temporary})
        assert mobile['user']['mustChangePassword'] is True;token=mobile['token']
        assert sql("USE aeriq_test; SELECT activo FROM usuarios WHERE email='worker@example.test'")=='0'
        sql("USE aeriq_test; UPDATE usuarios SET invitacion_expira_en=DATE_SUB(UTC_TIMESTAMP(),INTERVAL 1 MINUTE) WHERE email='worker@example.test'")
        expect(403,'mobile-auth.php?action=login',{'email':'worker@example.test','password':temporary})
        expect(403,'field.php',token=token)
        sql("USE aeriq_test; UPDATE usuarios SET invitacion_expira_en=DATE_ADD(UTC_TIMESTAMP(),INTERVAL 24 HOUR) WHERE email='worker@example.test'")
        expect(428,'field.php',token=token)
        expect(422,'mobile-auth.php?action=change-password',{'current':temporary,'password':temporary},token=token)
        changed=expect(200,'mobile-auth.php?action=change-password',{'current':temporary,'password':password},token=token)
        assert changed['user']['mustChangePassword'] is False
        expect(401,'field.php',token=token);token=changed['token']
        today=dt.datetime.now(dt.timezone.utc).date();campaign={'name':'Campaign A','zone':'UPV','start':str(today-dt.timedelta(days=1)),'end':str(today+dt.timedelta(days=1)),'public':False}
        cid=expect(200,'portal.php?action=campaign',campaign,'a')['id']
        # La zona se reutiliza por nombre y los umbrales se guardan por magnitud.
        board=expect(200,'portal.php?action=dashboard',identity='a')
        assert [z['nombre'] for z in board['zones']]==['UPV']
        saved=next(c for c in board['campaigns'] if c['id']==cid)
        assert saved['zona']=='UPV' and float(saved['umbral_medio'])==60 and float(saved['umbral_alto'])==100
        expect(422,'portal.php?action=campaign',{**campaign,'id':cid,'medium':90,'high':80},'a')
        # T25/T61: el radio de interpolación es configurable por campaña solo entre 20 y 100 m; por defecto 30.
        assert int(saved['radio_m'])==30
        for bad in (19,101,0,'30.5'):
            expect(422,'portal.php?action=campaign',{**campaign,'id':cid,'radius':bad},'a')
        for good in (20,100,40):
            expect(200,'portal.php?action=campaign',{**campaign,'id':cid,'radius':good},'a')
            assert int(next(c for c in expect(200,'portal.php?action=dashboard',identity='a')['campaigns'] if c['id']==cid)['radio_m'])==good
        # El formulario del panel envía siempre el radio; sin él, el servidor vuelve al valor por defecto.
        campaign['radius']=40
        device={'name':'sensor A','address':'AA:BB:CC:DD:EE:01','worker':worker['id'],'campaign':cid,'active':True,'simulated':True}
        did=expect(200,'portal.php?action=device',device,'a')['id']
        expect(404,'portal.php?action=device',{**device,'id':did},'b')
        expect(403,'portal.php?action=device',{**device,'address':'AA:BB:CC:DD:EE:02'},'b')
        assignments=expect(200,'field.php',token=token);assert len(assignments['assignments'])==1
        captured=dt.datetime.now(dt.timezone.utc).isoformat(timespec='milliseconds').replace('+00:00','Z')
        reading={'eventId':str(uuid.uuid4()),'deviceId':did,'campaignId':cid,'address':device['address'],'type':14,'value':123,'capturedAt':captured,'counter':7,'rssi':-60,'latitude':38.99665,'longitude':-.166,'accuracy':5}
        expect(403,'field.php',{**reading,'address':'AA:BB:CC:DD:EE:99'},token=token)
        first=expect(200,'field.php',reading,token=token);again=expect(200,'field.php',reading,token=token)
        assert first['id']==again['id'] and again['duplicate'] is True
        expect(409,'field.php',{**reading,'value':124},token=token)
        expect(409,'field.php',{**reading,'latitude':38.997},token=token)
        expect(409,'field.php',{**reading,'campaignId':cid+1},token=token)
        expect(422,'field.php',{**reading,'eventId':str(uuid.uuid4()),'latitude':91},token=token)
        expect(422,'field.php',{**reading,'eventId':str(uuid.uuid4()),'unit':'µg/m³'},token=token)
        expect(422,'field.php',{**reading,'eventId':str(uuid.uuid4()),'value':-1},token=token)
        expect(422,'field.php',{**reading,'eventId':str(uuid.uuid4()),'counter':256},token=token)
        expect(422,'field.php',{**reading,'eventId':str(uuid.uuid4()),'capturedAt':'2026-02-30T12:00:00.000Z'},token=token)
        for offset in [1,2]:expect(200,'field.php',{**reading,'eventId':str(uuid.uuid4()),'latitude':38.99665+offset*.00005,'value':60+offset*20},token=token)
        assert expect(200,'portal.php?action=readings',identity='b')['readings']==[]
        assert len(expect(200,'portal.php?action=readings',identity='a')['readings'])==3
        assert len(expect(200,'field.php?action=history',token=token)['readings'])==3
        assert len(expect(200,f'portal.php?action=readings&devices={did}',identity='a')['readings'])==3
        assert len(expect(200,'portal.php?action=readings&zone=UPV',identity='a')['readings'])==3
        assert expect(200,'portal.php?action=readings&zone=Otra',identity='a')['readings']==[]
        expect(422,'portal.php?action=readings&from=2026-12-01&to=2026-01-01',identity='a')
        assert expect(200,'public.php?action=map&mode=simulated')['measurements']==[]
        private=expect(200,'portal.php?action=map&mode=simulated',identity='a')
        assert len(private['measurements'])==3
        # El mapa de la organización identifica el sensor de cada medición (ruta del sensor en la web).
        assert all(row['dispositivo_id']==did and row['dispositivo']==device['name'] for row in private['measurements'])
        sql(f"USE aeriq_test; INSERT INTO usuarios(id,organizacion_id,rol_id,nombre,apellidos,email,password_hash,verificado_en) VALUES(50,1,(SELECT id FROM roles WHERE codigo='trabajador'),'Segundo','Operador','second@example.test','{hashed}',UTC_TIMESTAMP());")
        expect(200,'portal.php?action=device',{**device,'id':did,'worker':50},'a')
        assert len(expect(200,'field.php?action=history',token=token)['readings'])==3
        assert expect(200,'field.php',token=token)['assignments']==[]
        assert sql('USE aeriq_test; SELECT COUNT(*) FROM asignaciones WHERE finalizada_en IS NOT NULL')=='1'
        expect(200,'portal.php?action=device',{**device,'id':did},'a')
        expect(200,'portal.php?action=campaign',{**campaign,'id':cid,'public':True},'a')
        published=expect(200,'public.php?action=map&mode=simulated')['measurements']
        assert len(published)==3
        # El mapa recibe el radio configurado en la campaña, que es el que aplica la interpolación.
        assert all(row['radio_m']==40 and row['simulado'] is True for row in published)
        # El mapa público nunca dice qué sensor tomó cada medición: no se puede reconstruir su ruta.
        assert not any('dispositivo_id' in row or 'dispositivo' in row for row in published)
        assert expect(200,'public.php?action=map&mode=real')['measurements']==[]
        expect(200,'portal.php?action=campaign',{**campaign,'id':cid,'public':False},'a')
        assert expect(200,'public.php?action=map&mode=simulated')['measurements']==[]
        expect(200,'portal.php?action=device',{**device,'id':did,'active':False},'a')
        expect(403,'field.php',{**reading,'eventId':str(uuid.uuid4())},token=token)
        expect(403,'portal.php?action=requests',identity='a')
        req={'interest':'estudio','orgType':'administracion','entity':'City','contact':'Contact','email':'client@example.test','phone':'','municipality':'Gandia','province':'Valencia','zone':'UPV','objectives':['espacios_publicos','investigacion'],'surface':100,'duration':'1 mes','startMonth':'','needs':'Daily report','results':['informe_tecnico','evolucion'],'consent':True}
        # public.php admite 8 solicitudes por hora y dirección: se reinicia el contador para probar cada caso.
        reset_rate=lambda:sql("USE aeriq_test; DELETE FROM limites_acceso")
        reset_rate();expect(422,'public.php?action=request',{**req,'consent':False})
        for field,bad in [('phone','abc'),('phone','512345678'),('phone','61234567'),('orgType','ninguno'),('objectives',[]),('objectives',['inventado']),('results',['inventado']),('results','informe_tecnico'),('province','Lisboa'),('duration','2 weeks'),('surface',-5),('startMonth','2020-01'),('interest','administracion')]:
            reset_rate();assert expect(422,'public.php?action=request',{**req,field:bad}).get('field')==field,(field,bad)
        reset_rate();registered=expect(201,'public.php?action=request',{**req,'phone':'612345678'})
        assert registered['id']>0 # SMTP failure does not lose the persisted request.
        assert registered['mailed'] is False and 'presupuesto definitivo' in registered['message']
        listing=expect(200,'portal.php?action=requests',identity='sales');requests=listing['requests'];assert len(requests)==1
        assert [s['codigo'] for s in listing['states']]==['pendiente','en_revision','respondida','cerrada']
        assert requests[0]['servicio']=='estudio' and requests[0]['estado']=='pendiente' and [h['estado'] for h in requests[0]['historial']]==['pendiente']
        assert requests[0]['tipo_organizacion']=='administracion' and requests[0]['telefono']=='612345678' and requests[0]['provincia']=='Valencia'
        assert requests[0]['objetivos']==['Calidad del aire en espacios públicos','Investigación o divulgación'] and 'cantidad' not in requests[0]
        assert requests[0]['resultados']==['Informe técnico con conclusiones','Evolución temporal y picos']
        expect(422,'portal.php?action=request-status',{'id':registered['id'],'status':'en revision'},'sales')
        expect(200,'portal.php?action=request-status',{'id':registered['id'],'status':'respondida'},'sales')
        answered=expect(200,'portal.php?action=requests',identity='sales')['requests'][0]
        assert answered['estado']=='respondida' and answered['estado_nombre']=='Respondida'
        assert [h['estado'] for h in answered['historial']]==['pendiente','respondida'] and answered['historial'][1]['usuario']=='Comercial CN'
        # Estudio sin superficie (la estima Código Norte), kits y asesoramiento sin datos de estudio.
        expect(201,'public.php?action=request',{**req,'surface':'','startMonth':time.strftime('%Y-%m',time.gmtime())})
        for interest in ['kits','asesoramiento']:
            expect(201,'public.php?action=request',{**req,'interest':interest,'orgType':'empresa','surface':-1,'duration':'x'})
        assert sql("USE aeriq_test; SELECT v.codigo,COALESCE(s.superficie,'-'),COALESCE(NULLIF(s.duracion,''),'-') FROM solicitudes s JOIN servicios v ON v.id=s.servicio_id ORDER BY s.id")=='estudio\t100\t1 mes\nestudio\t-\t1 mes\nkits\t-\t-\nasesoramiento\t-\t-'
        assert sql('USE aeriq_test; SELECT COUNT(*) FROM solicitud_objetivos')=='8'
        assert sql('USE aeriq_test; SELECT COUNT(*) FROM solicitud_resultados')=='8'
        assert sql('USE aeriq_test; SELECT resultados FROM vista_solicitudes ORDER BY id LIMIT 1')=='Informe técnico con conclusiones, Evolución temporal y picos'
        # Los resultados son opcionales: sin ellos (o con lista vacía) la solicitud también se guarda.
        reset_rate();expect(201,'public.php?action=request',{k:v for k,v in req.items() if k!='results'});expect(201,'public.php?action=request',{**req,'results':[]})
        assert sql('USE aeriq_test; SELECT COUNT(*) FROM solicitud_resultados')=='8'
        # Campo trampa: un bot recibe la misma respuesta, pero no se guarda nada.
        expect(201,'public.php?action=request',{**req,'website':'http://spam.example'})
        assert len(expect(200,'portal.php?action=requests',identity='sales')['requests'])==6
        # Con el SMTP disponible, la solicitud completa llega al buzón comercial y «Responder» va al cliente.
        (web/'vendor/fail-mail').unlink()
        reset_rate();sent=expect(201,'public.php?action=request',{**req,'entity':'Ayuntamiento de prueba','phone':'612345678'})
        notice=json.loads((web/'vendor/mail.jsonl').read_text(encoding='utf-8').splitlines()[-1])
        (web/'vendor/fail-mail').touch()
        assert notice['to']=='sales@example.test' and notice['replyTo']=='client@example.test'
        assert notice['subject']==f"AERIQ · Nueva solicitud #{sent['id']} · Ayuntamiento de prueba"
        for line in [f"Solicitud: #{sent['id']}",'Servicio: Contratar un estudio de ozono','Tipo de organización: Administración pública',
                     'Organización: Ayuntamiento de prueba','Contacto: Contact','Correo: client@example.test','Teléfono: 612345678',
                     'Municipio: Gandia (Valencia)','Zona: UPV','Objetivos: Calidad del aire en espacios públicos, Investigación o divulgación',
                     'Superficie: 100 m²','Duración: 1 mes','Daily report']:
            assert line in notice['body'],(line,notice['body'])
        # Sin variable de entorno, el destino es el buzón oficial de Código Norte.
        assert re.search(r"const AERIQ_COMMERCIAL_EMAIL_DEFAULT='([^']+)'",(ROOT/'src/web/server/AeriqCore.php').read_text(encoding='utf-8')).group(1)=='codigonorte.aeriq@gmail.com'
        # Autoasignación real desde Android: persistencia, idempotencia y aislamiento.
        expect(401,'sensor-link.php',{'address':'AA:BB:CC:DD:EE:71','name':'Mi sensor'})
        expect(422,'sensor-link.php',{'address':'incorrecta','name':'Mi sensor'},token=token)
        linked=expect(200,'sensor-link.php',{'address':'AA:BB:CC:DD:EE:71','name':'Mi sensor real'},token=token)
        own=next(row for row in linked['assignments'] if row['direccion_ble']=='AA:BB:CC:DD:EE:71')
        assert int(own['simulado'])==0 and int(own['publicar'])==0
        repeated=expect(200,'sensor-link.php',{'address':'AA:BB:CC:DD:EE:71','name':'Otro nombre'},token=token)
        assert next(row for row in repeated['assignments'] if row['id']==own['id'])['asignacion_id']==own['asignacion_id']
        assert any(row['id']==own['id'] for row in expect(200,'field.php',token=token)['assignments'])
        # Sensor BLE real -> API -> BBDD -> historial/informe, incluso sin GPS.
        actual={**reading,'eventId':str(uuid.uuid4()),'deviceId':own['id'],'assignmentId':own['asignacion_id'],
                'campaignId':own['campana_id'],'address':own['direccion_ble'],'capturedAt':dt.datetime.now(dt.timezone.utc).isoformat(timespec='milliseconds').replace('+00:00','Z')}
        for key in ['latitude','longitude','accuracy']:actual.pop(key,None)
        expect(200,'field.php',actual,token=token)
        assert expect(200,'field.php',actual,token=token)['duplicate'] is True
        saved_real=next(row for row in expect(200,'field.php?action=history',token=token)['readings'] if row['dispositivo_id']==own['id'])
        assert int(saved_real['simulado'])==0 and saved_real['latitud'] is None
        report=expect(200,f"portal.php?action=readings&campaign={own['campana_id']}",identity='a')['readings']
        assert any(row['evento']==actual['eventId'] and int(row['simulado'])==0 for row in report)
        thermal={**actual,'eventId':str(uuid.uuid4()),'type':12,'value':-12,'unit':'°C'}
        expect(200,'field.php',thermal,token=token)
        # El modelo del sensor decide qué magnitudes acepta la ingesta.
        sql("USE aeriq_test; INSERT INTO modelos_dispositivo(codigo,nombre) VALUES('solo-o3','Prueba solo ozono'); INSERT INTO modelo_magnitudes(modelo_id,magnitud_id) SELECT id,14 FROM modelos_dispositivo WHERE codigo='solo-o3';")
        sql(f"USE aeriq_test; UPDATE dispositivos SET modelo_id=(SELECT id FROM modelos_dispositivo WHERE codigo='solo-o3') WHERE id={own['id']}")
        expect(422,'field.php',{**thermal,'eventId':str(uuid.uuid4())},token=token)
        sql(f"USE aeriq_test; UPDATE dispositivos SET modelo_id=1 WHERE id={own['id']}")
        temperatures=expect(200,f"portal.php?action=readings&campaign={own['campana_id']}&type=12",identity='a')['readings']
        assert len(temperatures)==1 and temperatures[0]['unidad']=='°C' and float(temperatures[0]['valor'])==-12
        assert temperatures[0]['umbral_medio'] is None and int(temperatures[0]['tipo'])==12
        both=expect(200,f"portal.php?action=readings&campaign={own['campana_id']}&type=all",identity='a')['readings']
        assert {row['unidad'] for row in both}=={'ppb','°C'}
        expect(422,'portal.php?action=readings&type=99',identity='a')
        # T56: la batería ya no se registra ni se muestra en la app ni en el panel.
        now=dt.datetime.now(dt.timezone.utc).isoformat(timespec='milliseconds').replace('+00:00','Z')
        battery={'deviceId':own['id'],'address':own['direccion_ble'],'percent':57,'capturedAt':now}
        expect(410,'field.php?action=battery',battery,token=token)
        mine=next(row for row in expect(200,'field.php',token=token)['assignments'] if row['id']==own['id'])
        assert 'bateria_pct' not in mine
        board_device=next(d for d in expect(200,'portal.php?action=dashboard',identity='a')['devices'] if d['id']==own['id'])
        assert 'bateria_pct' not in board_device
        assert sql(f"USE aeriq_test; SELECT COUNT(*) FROM lecturas_bateria WHERE dispositivo_id={own['id']}")=='0'
        # GPS real: aparece en el mapa privado y sigue excluido del mapa público.
        gps={**actual,'eventId':str(uuid.uuid4()),'latitude':38.99665,'longitude':-0.166,'accuracy':8}
        expect(200,'field.php',gps,token=token)
        private_real=expect(200,'portal.php?action=map&mode=real',identity='a')['measurements']
        assert any(int(row['campaignId'])==int(own['campana_id']) for row in private_real)
        assert not any(int(row['campaignId'])==int(own['campana_id']) for row in expect(200,'public.php?action=map&mode=real')['measurements'])
        # «Compartir con la red» publica y retira la campaña personal, sin exponer el sensor en el mapa público.
        public_own=lambda:[row for row in expect(200,'public.php?action=map&mode=real')['measurements'] if int(row['campaignId'])==int(own['campana_id'])]
        expect(401,'field.php?action=share',{'deviceId':own['id'],'share':True})
        expect(422,'field.php?action=share',{'deviceId':own['id'],'share':'si'},token=token)
        expect(403,'field.php?action=share',{'deviceId':999999,'share':True},token=token)
        shared=expect(200,'field.php?action=share',{'deviceId':own['id'],'share':True},token=token)
        assert shared['personal'] is True and shared['published'] is True
        assert public_own() and not any('dispositivo_id' in row or 'dispositivo' in row for row in public_own())
        # Volver a vincular reutiliza la campaña personal aunque ya esté publicada.
        again=expect(200,'sensor-link.php',{'address':'AA:BB:CC:DD:EE:71','name':'Mi sensor real'},token=token)
        assert next(row for row in again['assignments'] if row['id']==own['id'])['campana_id']==own['campana_id']
        hidden=expect(200,'field.php?action=share',{'deviceId':own['id'],'share':False},token=token)
        assert hidden['personal'] is True and hidden['published'] is False and public_own()==[]
        # Una campaña creada por la organización no cambia: su publicación la decide quien la administra.
        sql(f"USE aeriq_test; INSERT INTO campanas(organizacion_id,zona_id,nombre,inicio,fin,activa,publicar) SELECT 1,zona_id,'Campaña de la organización',UTC_DATE(),UTC_DATE(),1,0 FROM campanas WHERE id={own['campana_id']};"
            f" INSERT INTO dispositivos(organizacion_id,nombre,direccion_ble,simulado) VALUES(1,'sensor de campaña','AA:BB:CC:DD:EE:75',0);"
            f" INSERT INTO asignaciones(organizacion_id,dispositivo_id,trabajador_id,campana_id) SELECT 1,d.id,{worker['id']},c.id FROM dispositivos d,campanas c WHERE d.direccion_ble='AA:BB:CC:DD:EE:75' AND c.nombre='Campaña de la organización';")
        org_device=int(sql("USE aeriq_test; SELECT id FROM dispositivos WHERE direccion_ble='AA:BB:CC:DD:EE:75'"))
        org_share=expect(200,'field.php?action=share',{'deviceId':org_device,'share':True},token=token)
        assert org_share['personal'] is False and org_share['published'] is False
        assert sql("USE aeriq_test; SELECT publicar FROM campanas WHERE nombre='Campaña de la organización'")=='0'
        # Fuera del resto de la prueba: un sensor dado de baja no aparece en las asignaciones.
        sql("USE aeriq_test; UPDATE dispositivos SET activo=0 WHERE direccion_ble='AA:BB:CC:DD:EE:75'")
        sql("USE aeriq_test; INSERT INTO dispositivos(organizacion_id,nombre,direccion_ble,simulado) VALUES(2,'Otra organización','AA:BB:CC:DD:EE:72',0),(1,'Ocupado','AA:BB:CC:DD:EE:73',0);")
        sql(f"USE aeriq_test; INSERT INTO asignaciones(organizacion_id,dispositivo_id,trabajador_id,campana_id) SELECT 1,id,50,{own['campana_id']} FROM dispositivos WHERE direccion_ble='AA:BB:CC:DD:EE:73'")
        for address in ['AA:BB:CC:DD:EE:72','AA:BB:CC:DD:EE:73']:
            expect(409,'sensor-link.php',{'address':address,'name':'No robar'},token=token)
        assert sql("USE aeriq_test; SELECT COUNT(*) FROM dispositivos WHERE direccion_ble='incorrecta'")=='0'
        admin_session=expect(200,'mobile-auth.php?action=login',{'email':'admin-a@example.test','password':password})
        admin_link=expect(200,'sensor-link.php',{'address':'AA:BB:CC:DD:EE:74','name':'sensor administrador'},token=admin_session['token'])
        assert any(row['direccion_ble']=='AA:BB:CC:DD:EE:74' for row in admin_link['assignments'])
        assert len(expect(200,'field.php',token=admin_session['token'])['assignments'])==1
        sql("USE aeriq_test; UPDATE usuarios SET activo=0 WHERE email='worker@example.test'")
        expect(403,'auth.php?action=change-password',{'current':password,'password':'No-Reactivation-2026!'},'worker')
        assert sql("USE aeriq_test; SELECT activo FROM usuarios WHERE email='worker@example.test'")=='0'
        sql("USE aeriq_test; UPDATE usuarios SET activo=1 WHERE email='worker@example.test'")
        # Recuperación real del flujo, con correo retenido en el transporte falso.
        (web/'vendor/fail-mail').unlink()
        expect(200,'mobile-auth.php?action=forgot',{'email':'worker@example.test'})
        recovery=json.loads((web/'vendor/mail.jsonl').read_text(encoding='utf-8').splitlines()[-1])
        code=re.search(r'código AERIQ es: (\d{6})',recovery['body']).group(1)
        reset=expect(200,'mobile-auth.php?action=reset-password',{'email':'worker@example.test','code':code,'password':'Recovered-Only-2026!'})
        assert reset['user']['mustChangePassword'] is False
        expect(401,'mobile-auth.php?action=session',token=token)
        expect(422,'mobile-auth.php?action=reset-password',{'email':'worker@example.test','code':code,'password':'Recovered-Only-2026!'})
        config=web/'server/SDBaseDatos.php'
        config.write_text(config.read_text(encoding='utf-8').replace("'database'=>'aeriq_test'", "'database'=>'jcatsen_pbio'"),encoding='utf-8')
        initial_login={'email':'gandia@gmail.com','password':'1234'}
        expect(200,'auth.php?action=session',identity='initial-admin')
        assert expect(200,'auth.php?action=login',initial_login,'initial-admin')['user']['role']=='admin'
        assert expect(200,'mobile-auth.php?action=login',initial_login)['user']['role']=='admin'
        # Cuentas de 03-simulacion.sql: misma contraseña 1234 que la administradora inicial.
        assert expect(200,'mobile-auth.php?action=login',{'email':'operador.simulacion@aeriq.example','password':'1234'})['user']['role']=='trabajador'
        expect(200,'auth.php?action=session',identity='sim-sales')
        assert expect(200,'auth.php?action=login',{'email':'comercial.simulacion@codigonorte.example','password':'1234'},'sim-sales')['user']['role']=='comercial'
        print('AERIQ integración OK: migración v1->v2->v3->v4, reinstalación por fases, acceso inicial web y Android, roles, invitaciones, asignaciones, deduplicación, publicación y solicitudes.')
        print('Entorno aislado conservado en',folder)
    finally:
        for process in [php,db]:
            if process and process.poll() is None:
                process.terminate()
                try:process.wait(timeout=10)
                except subprocess.TimeoutExpired:process.kill();process.wait()
        log.close()

if __name__=='__main__':main()
