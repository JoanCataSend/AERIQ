# Fichero: integration-asistente.py
# Autor: Codigo Norte
# Descripción: Prueba del asistente con PHP y MariaDB temporales.
# Fecha: 2026-12-06
# Copyright (c) 2026 Codigo Norte

"""Prueba assistant.php con una base temporal y una IA falsa (permisos, datos y errores).

--servir deja la web en marcha en http://127.0.0.1:8770 con los datos de 2-simulacion.sql y el Ollama real.
"""
import argparse
import http.server
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import threading
import time
import urllib.error
import urllib.request
import uuid

ROOT=Path(__file__).resolve().parents[2]
FLAGS=subprocess.CREATE_NO_WINDOW if os.name=='nt' else 0
FAKE={'meteo':[],'intent':{},'reply':'Respuesta de prueba.','prompts':[],'auth':[],'url':''}

# ----------------------------------------------------------------
#
# free_port() --> N
#
# Devuelve un puerto local libre.
#
# ----------------------------------------------------------------
def free_port():
    with socket.socket() as s:
        s.bind(('127.0.0.1',0));return s.getsockname()[1]

class FakeOllama(http.server.BaseHTTPRequestHandler):

    # ----------------------------------------------------------------
    #
    # +
    #         do_POST() <--
    #
    # Responde como Ollama: la intención preparada si piden JSON, o el texto preparado.
    #
    # ----------------------------------------------------------------
    def do_POST(self):
        body=json.loads(self.rfile.read(int(self.headers['Content-Length'])));FAKE['prompts'].append(json.dumps(body,ensure_ascii=False))
        FAKE['auth'].append(self.headers.get('Authorization',''))
        wants_json='format' in body or body.get('response_format',{}).get('type')=='json_object'
        content=json.dumps({'accion':'estado_aire','lugar':'','periodo':'sin_indicar','desde':'','hasta':'',**FAKE['intent']}) if wants_json else FAKE['reply']
        # Modo OpenAI (Groq): otra ruta y otra forma de respuesta; el JSON llega envuelto en ``` como hacen algunos modelos.
        if self.path.endswith('/chat/completions'):
            raw=json.dumps({'choices':[{'message':{'role':'assistant','content':'```json'+chr(10)+content+chr(10)+'```' if wants_json else content}}]}).encode()
        else:
            raw=json.dumps({'message':{'role':'assistant','content':content}}).encode()
        self.send_response(200);self.send_header('Content-Length',str(len(raw)));self.end_headers();self.wfile.write(raw)

    # ----------------------------------------------------------------
    #
    # +
    #         log_message() <--
    #
    # Silencia el registro del servidor falso.
    #
    # ----------------------------------------------------------------
    def log_message(self,*_):
        pass

    # ----------------------------------------------------------------
    #
    # +
    #         do_GET() <--
    #
    # Responde como Open-Meteo (/v1/forecast): tiempo ahora y de 3 días; con FAKE['meteo_caido'], un 503.
    #
    # ----------------------------------------------------------------
    def do_GET(self):
        FAKE['meteo'].append(self.path)
        if FAKE.get('meteo_caido') or not self.path.startswith('/v1/forecast'):
            self.send_response(503);self.send_header('Content-Length','0');self.end_headers();return
        days=['2026-12-10','2026-12-11','2026-12-12']
        raw=json.dumps({'current':{'time':'2026-12-10T13:00','temperature_2m':18.5,'apparent_temperature':17.2,'relative_humidity_2m':60,'precipitation':0,'weather_code':2,'wind_speed_10m':12.3},
            'daily':{'time':days,'weather_code':[2,61,0],'temperature_2m_max':[21.4,16.0,23.1],'temperature_2m_min':[11.2,9.8,10.5],'precipitation_probability_max':[10,80,0],
                     'precipitation_sum':[0,6.2,0],'uv_index_max':[3.1,1.5,4.0]}}).encode()
        self.send_response(200);self.send_header('Content-Length',str(len(raw)));self.end_headers();self.wfile.write(raw)

# ----------------------------------------------------------------
#
# main()
#
# Prepara el entorno temporal, ejecuta las comprobaciones y lo detiene.
#
# ----------------------------------------------------------------
def main():
    args=argparse.ArgumentParser(description=__doc__)
    args.add_argument('--php',default='C:/xampp/php/php.exe')
    args.add_argument('--mysql-bin',default='C:/xampp/mysql/bin')
    args.add_argument('--apache',default='C:/xampp/apache',help='Apache de XAMPP, solo para --servir')
    args.add_argument('--servir',action='store_true')
    args.add_argument('--modelo',default='qwen3.5:2b-q4_K_M')
    opt=args.parse_args()
    saved=sorted((ROOT/'.local-backups').glob('asistente-demo-*/web/server/.calles-cache.json'),key=lambda f:f.stat().st_mtime)
    folder=ROOT/'.local-backups'/(('asistente-demo-' if opt.servir else 'asistente-')+uuid.uuid4().hex[:8]);folder.mkdir(parents=True);web=folder/'web'
    private={'SDBaseDatos.php','SMTPConfig.php','MailConfig.php','FirebaseConfig.php','AsistenteConfig.php','.calles-cache.json'}
    shutil.copytree(ROOT/'src/web',web,ignore=lambda d,names:[n for n in names if n in private or (n=='assets' and not opt.servir)])
    dbport,binary=free_port(),Path(opt.mysql_bin)
    subprocess.run([str(binary/'mysql_install_db.exe'),f'--datadir={folder/"db"}',f'--port={dbport}','--silent'],check=True,capture_output=True,creationflags=FLAGS)
    client=[str(binary/'mysql.exe'),'--no-defaults','--default-character-set=utf8mb4','--host=127.0.0.1',f'--port={dbport}','--user=root','--batch','--skip-column-names']

    # ----------------------------------------------------------------
    #
    # text: Text --> sql() --> Text
    #
    # Ejecuta SQL en la base temporal.
    #
    # ----------------------------------------------------------------
    def sql(text):
        r=subprocess.run(client,input=text,text=True,encoding='utf-8',capture_output=True,creationflags=FLAGS)
        if r.returncode:raise RuntimeError(r.stderr)
        return r.stdout.strip()
    log=(folder/'server.log').open('w')
    db=subprocess.Popen([str(binary/'mysqld.exe'),'--no-defaults',f'--basedir={binary.parent}',f'--datadir={folder/"db"}',f'--port={dbport}','--bind-address=127.0.0.1','--innodb-buffer-pool-size=32M'],stdout=log,stderr=log,creationflags=FLAGS)
    php=fake=None
    try:
        for attempt in range(100):
            try:sql('SELECT 1');break
            except RuntimeError:
                if attempt==99:raise
                time.sleep(.3)
        sql('CREATE DATABASE aeriq CHARACTER SET utf8mb4; USE aeriq;'+(ROOT/'src/database/1-instalar.sql').read_text(encoding='utf-8')+'\n'+((ROOT/'src/database/2-simulacion.sql').read_text(encoding='utf-8') if opt.servir else ''))
        (web/'server/SDBaseDatos.php').write_text(f"<?php return ['host'=>'127.0.0.1','port'=>{dbport},'user'=>'root','password'=>'','database'=>'aeriq'];",encoding='utf-8')
        httpport=8770 if opt.servir else free_port()
        url='http://127.0.0.1:11434'
        if not opt.servir:
            fake=http.server.ThreadingHTTPServer(('127.0.0.1',0),FakeOllama);threading.Thread(target=fake.serve_forever,daemon=True).start()
            url=f'http://127.0.0.1:{fake.server_port}'
            FAKE['url']=url
            # Calles ya guardadas: la prueba no sale a Internet.
            cache={f'{lat:.4f},-0.1000':{'calle':street,'barrio':'','municipio':'Vilaprova'} for lat,street in [(39.0,'Carrer Alt'),(39.0010,'Carrer Baix'),(39.0020,'Carrer Real')]}
            # Lugares ya situados (Nominatim), sin Internet. El asistente busca por coordenadas, nunca por el nombre de la zona.
            def spot(name,lat0,lat1,lon0=-0.11,lon1=-0.09):
                return {'nombre':name,'lat':(lat0+lat1)/2,'lon':(lon0+lon1)/2,'caja':[lat0,lat1,lon0,lon1],'poligonos':[[[lon0,lat0],[lon1,lat0],[lon1,lat1],[lon0,lat1],[lon0,lat0]]]}
            for name,lat0,lat1 in [('Centro',38.999,39.003),('el Centro',38.999,39.003),('Vilaprova',38.99,39.01),('Vilanova',38.99,39.01),('calle Baix',39.0005,39.0015),
                                   ('Secreta Alfa',39.499,39.501),('Secreta Beta',39.599,39.601),('Secreta Gamma',39.699,39.701)]:
                cache['lugar:'+name.lower()]=spot(name,lat0,lat1)
            cache['lugar:lejanía']={'nombre':'Lejanía','lat':39.03,'lon':-0.1,'caja':[39.0295,39.0305,-0.1005,-0.0995],'poligonos':[]}
            cache['lugar:madrid']=spot('Madrid',40.3,40.5,-3.8,-3.6);cache['lugar:oliva']=spot('Oliva',38.9,38.93)
            cache['lugar:baix']=[]  # el mapa no lo conoce
            cache['municipio:39.00,-0.10']='Vilaprova'
            (web/'server/.calles-cache.json').write_text(json.dumps(cache),encoding='utf-8')
        weather='' if opt.servir else f",'tiempo'=>'{url}/v1/forecast'"
        (web/'server/AsistenteConfig.php').write_text(f"<?php return ['url'=>'{url}','model'=>'{opt.modelo}','calles'=>{'true' if opt.servir else 'false'}{weather}];",encoding='utf-8')
        # El servidor de PHP atiende de una en una: la web se pararía mientras la IA piensa. Para --servir, Apache.
        command=[str(Path(opt.apache)/'bin/httpd.exe'),'-X','-f',str(apache_conf(folder,web,Path(opt.apache),Path(opt.php).parent,httpport))] if opt.servir else [opt.php,'-S',f'127.0.0.1:{httpport}','-t',str(web)]
        # Apache solo encuentra las DLL de php_curl (Ollama, calles) si la carpeta de PHP está en el PATH.
        env={**os.environ,'PATH':str(Path(opt.php).parent)+os.pathsep+os.environ.get('PATH','')}
        php=subprocess.Popen(command,stdout=log,stderr=log,creationflags=FLAGS,env=env)
        if opt.servir:
            # Calles ya consultadas en la demostración anterior.
            if saved:shutil.copy2(saved[-1],web/'server/.calles-cache.json')
            shutil.copy2(ROOT/'scripts/tests/asistente-prueba.html',web/'asistente-prueba.html')
            print(f'Web: http://127.0.0.1:{httpport}/mapa.html\nChat técnico: http://127.0.0.1:{httpport}/asistente-prueba.html\nLos cambios en src/web se ven al recargar. Ctrl+C para parar.',flush=True)
            # Sin límite de preguntas mientras se prueba.
            tick=0
            while php.poll() is None:
                if tick%20==0:sql('DELETE FROM aeriq.limites_acceso')
                sync(web,private);tick+=1;time.sleep(1)
            raise RuntimeError(f'El servidor web se ha parado. ¿Está ocupado el puerto {httpport}? Detalles en {folder}')
        time.sleep(1)
        check(sql,f'http://127.0.0.1:{httpport}/',web,opt.php)
        print('Asistente: permisos, datos, aclaraciones y errores correctos.')
    except KeyboardInterrupt:
        pass
    finally:
        if fake:fake.shutdown()
        for process in (php,db):
            if process:process.terminate();process.wait(20)
        log.close()

# ----------------------------------------------------------------
#
# folder: Text, web: Text, apache: Text, php: Text, port: N --> apache_conf() --> Text
#
# Escribe una configuración mínima de Apache, sin tocar la de XAMPP, y devuelve su ruta.
#
# ----------------------------------------------------------------
def apache_conf(folder,web,apache,php,port):
    modules='\n'.join(f'LoadModule {m}_module modules/mod_{m}.so' for m in ['authz_core','dir','mime','headers'])
    conf=folder/'httpd.conf';conf.write_text(f'''ServerRoot "{apache.as_posix()}"
Listen 127.0.0.1:{port}
ServerName 127.0.0.1:{port}
PidFile "{folder.as_posix()}/httpd.pid"
ErrorLog "{folder.as_posix()}/apache.log"
ThreadsPerChild 20
{modules}
LoadFile "{php.as_posix()}/php8ts.dll"
LoadModule php_module "{php.as_posix()}/php8apache2_4.dll"
PHPIniDir "{php.as_posix()}"
TypesConfig conf/mime.types
AddDefaultCharset utf-8
DirectoryIndex index.html
DocumentRoot "{web.as_posix()}"
<Directory "{web.as_posix()}">
AllowOverride All
Require all granted
</Directory>
<FilesMatch "\\.php$">
SetHandler application/x-httpd-php
</FilesMatch>
''',encoding='utf-8');return conf

# ----------------------------------------------------------------
#
# web: Text, private: [Text] --> sync()
#
# Copia a la demostración los archivos de src/web que hayan cambiado.
#
# ----------------------------------------------------------------
def sync(web,private):
    source=ROOT/'src/web'
    for f in source.rglob('*'):
        target=web/f.relative_to(source)
        if f.is_file() and f.name not in private and (not target.exists() or f.stat().st_mtime>target.stat().st_mtime):
            target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(f,target)

# ----------------------------------------------------------------
#
# sql: Text, base: Text, web: Text, php: Text --> check()
#
# Comprueba aislamiento entre organizaciones, visitante, formato de los datos y errores HTTP.
#
# ----------------------------------------------------------------
def check(sql,base,web,php):
    hashed=subprocess.check_output([php,'-r','echo password_hash("Prueba-2026!", PASSWORD_DEFAULT);'],text=True).strip()
    sql(f"""USE aeriq; DELETE FROM usuarios; DELETE FROM organizaciones;
    INSERT INTO organizaciones(id,nombre) VALUES(101,'Org A'),(102,'Org B');
    INSERT INTO zonas(id,organizacion_id,nombre) VALUES(1,101,'Centro'),(2,101,'Secreta Alfa'),(3,102,'Secreta Beta'),(4,101,'Secreta Gamma');
    INSERT INTO campanas(id,organizacion_id,zona_id,nombre,inicio,fin,publicar) VALUES(1,101,1,'Publica',UTC_DATE(),UTC_DATE(),1),(2,101,2,'A',UTC_DATE(),UTC_DATE(),0),(3,102,3,'B',UTC_DATE(),UTC_DATE(),0),(4,101,4,'A2',UTC_DATE(),UTC_DATE(),0);
    INSERT INTO usuarios(id,organizacion_id,campana_id,rol_id,nombre,apellidos,email,password_hash,verificado_en) VALUES
     (11,101,2,3,'A','A','a@example.test','{hashed}',NOW()),(12,102,3,3,'B','B','b@example.test','{hashed}',NOW()),
     (13,101,2,2,'O','1','o1@example.test','{hashed}',NOW()),(14,101,2,2,'O','2','o2@example.test','{hashed}',NOW()),
     (15,101,NULL,4,'P','P','p@example.test','{hashed}',NOW());
    INSERT INTO dispositivos(id,organizacion_id,nombre) VALUES(1,101,'D1'),(2,101,'D2'),(3,102,'D3'),(4,101,'D4');
    INSERT INTO asignaciones(id,organizacion_id,dispositivo_id,trabajador_id,campana_id) VALUES(1,101,1,14,1),(2,101,2,14,2),(3,102,3,12,3),(4,101,4,14,4);""")

    # ----------------------------------------------------------------
    #
    # assignment: N, value: R, lat?: R, simulated: B, hours: N, valid: N --> reading()
    #
    # Inserta una medición de ozono.
    #
    # ----------------------------------------------------------------
    def reading(assignment,value,lat=None,simulated=0,hours=1,valid=1):
        gps=f'{lat},-0.1,5' if lat else 'NULL,NULL,NULL'
        sql(f"USE aeriq; INSERT INTO mediciones(evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,simulado,valida) VALUES('{uuid.uuid4()}',{assignment},14,{value},DATE_SUB(UTC_TIMESTAMP(3),INTERVAL {hours} HOUR),{gps},{simulated},{valid})")
    reading(1,130,39.0,1);reading(1,20,39.001,1);reading(1,499,39.001,1,1,0)
    reading(2,71,39.5);reading(3,72,39.6);reading(4,73,39.7)

    # ----------------------------------------------------------------
    #
    # body: Text, headers: Text, path: Text --> call() --> (N, Text)
    #
    # Envía JSON y devuelve estado y respuesta.
    #
    # ----------------------------------------------------------------
    def call(body,headers=None,path='assistant.php'):
        data=body if isinstance(body,bytes) else json.dumps(body).encode()
        try:r=urllib.request.urlopen(urllib.request.Request(base+path,data=data,headers={'Content-Type':'application/json',**(headers or {})}),timeout=30)
        except urllib.error.HTTPError as e:r=e
        return r.status,json.loads(r.read().decode('utf-8-sig'))

    # ----------------------------------------------------------------
    #
    # place: Text, headers?: Text, intent: Text --> ask() --> Text
    #
    # Pregunta por un lugar con la intención indicada y exige un 200.
    #
    # ----------------------------------------------------------------
    def ask(place,headers=None,**intent):
        sql('USE aeriq; DELETE FROM limites_acceso');FAKE['prompts'].clear();FAKE['intent']={'lugar':place,**intent}
        status,data=call({'message':'Pregunta'},headers);assert status==200,(status,data)
        data['all']=json.dumps(data,ensure_ascii=False)+''.join(FAKE['prompts']);return data
    tokens={}
    for who in ['a','b','o1','o2','p']:
        status,data=call({'email':f'{who}@example.test','password':'Prueba-2026!'},path='mobile-auth.php?action=login');assert status==200,data
        tokens[who]={'X-AERIQ-Token':data['token']}

    # Visitante: solo lo publicado, con todos los campos, y lo descartado no cuenta.
    r=ask('Centro');assert r['scope']=='publico' and len(r['measurements'])==2,r
    top=r['measurements'][0];assert (top['calle'],top['valor'],top['unidad'],top['zona'],top['nivel'],top['origen'],top['estado'])==('Carrer Alt',130,'ppb','Centro','alto','simulado','valida') and top['fecha'].endswith('Z'),top
    # Con datos simulados la IA de prueba no lo dice, así que queda el resumen del servidor: cifra, umbrales de la campaña y consejo.
    assert 'Carrer Alt' in r['reply'] and '130 ppb' in r['reply'] and 'moderado desde 60 y alto desde 100 ppb' in r['reply'] and 'simulados' in r['reply'] and 'ejercicio intenso' in r['reply'] and '499' not in r['all'],r['reply']
    assert len(ask('calle Baix')['measurements'])==1 and ask('Baix')['reply'].startswith('No encuentro «Baix» en el mapa') and len(ask('Vilaprova')['measurements'])==2
    # Un lugar situado en el mapa se busca en la base por coordenadas, sin mirar el nombre de la zona; las privadas siguen sin verse.
    r=ask('Vilanova');assert len(r['measurements'])==2 and {m['zona'] for m in r['measurements']}=={'Vilanova'} and 'Vilanova' in r['reply'],r
    # Sin nada dentro, lo que haya a menos de 5 km, nombrado por el pueblo de sus coordenadas (de 39,001 a 39,03: unos 3,2 km).
    r=ask('Lejanía');assert r['reply'].startswith('En Lejanía no hay mediciones, pero a unos 3') and {m['zona'] for m in r['measurements']}=={'Vilaprova'},r['reply']
    # Nada en 5 km: se dice dónde está la medición más cercana.
    r=ask('Madrid');assert r['reply'].startswith('No hay mediciones en Madrid ni a menos de 5 km') and 'en Vilaprova' in r['reply'] and not r['measurements'],r['reply']
    # Cada cuenta ve lo publicado y lo suyo: (cuenta, zonas privadas visibles).
    for who,visible in [(None,''),('p',''),('a','Alfa'),('b','Beta'),('o1',''),('o2','Alfa')]:
        headers=tokens.get(who);listing=ask('',headers,accion='listar_zonas')
        # La lista es de pueblos según las coordenadas; lo privado no se nombra (sus coordenadas no salen del servidor).
        assert 'Vilaprova' in listing['reply'] and ('privadas' in listing['reply'])==(visible!=''),(who,listing['reply'])
        for zone in ['Alfa','Beta','Gamma']:
            assert zone not in listing['all'],(who,zone,listing['reply'])
            assert bool(ask('Secreta '+zone,headers)['measurements'])==(zone==visible),(who,zone)
    # Las cifras que la IA se inventa se sustituyen por la conclusión del servidor.
    FAKE['reply']='Hay 777 ppb.';r=ask('Centro',accion='calles_a_evitar');assert '777' not in r['reply'] and r['reply'].startswith('Mejor evita: Carrer Alt'),r
    assert '777' not in ask('',accion='informacion')['reply'];FAKE['reply']='Respuesta de prueba.'
    # La IA redacta con los datos del servidor: se acepta si sus cifras y su nivel están en los datos; si no, queda el resumen.
    FAKE['reply']='En Secreta Alfa la media ha sido de 71 ppb, un nivel moderado según su campaña. Evita esfuerzos fuertes al mediodía.'
    r=ask('Secreta Alfa',tokens['a']);assert r['reply']==FAKE['reply'],r['reply']
    assert 'umbrales de su campaña: moderado desde 60 y alto desde 100 ppb' in r['all'] and 'Consejo (nivel moderado)' in r['all'] and 'Mediciones reales' in r['all']
    for invented in ['En Secreta Alfa hay 75 ppb.','En Secreta Alfa el nivel es bajo.','En Secreta Alfa el aire está bajo control: 71 ppb, nivel alto.']:
        FAKE['reply']=invented;r=ask('Secreta Alfa',tokens['a']);assert r['reply'].startswith('En Secreta Alfa la media de ozono ha sido de 71 ppb'),(invented,r['reply'])
    FAKE['reply']='Respuesta de prueba.'
    # Tutoriales: solo con las guías y según quién pregunta; un número que no está en las guías se descarta.
    FAKE['reply']='Te lo explico:\n1. Abre la pestaña **Sensores**.\n2. Pulsa «Registrar sensor».'
    r=ask('',accion='tutorial');assert r['reply']=='Te lo explico:\n1. Abre la pestaña Sensores.\n2. Pulsa «Registrar sensor».' and 'Registrar un sensor nuevo' in r['all'] and 'visitante' in r['all'],r['reply']
    assert 'un operador' in ask('',tokens['o1'],accion='tutorial')['all'] and 'un admin de campaña' in ask('',tokens['a'],accion='tutorial')['all']
    FAKE['reply']='Pulsa el botón 99.';assert ask('',accion='tutorial')['reply'].startswith('Ahora mismo no te lo sé explicar')
    # El tiempo (Open-Meteo): del lugar situado, citando la fuente; lo inventado se descarta; sin lugar pregunta; caído, lo dice.
    FAKE['meteo']=[];FAKE['reply']='Ahora en Vilanova hace 18,5 °C y está parcialmente nublado. Es la previsión de Open-Meteo.'
    r=ask('Vilanova',accion='tiempo');assert r['reply']==FAKE['reply'] and 'latitude=39' in FAKE['meteo'][0] and not r['measurements'],r
    FAKE['reply']='En Vilanova hace 40 °C según Open-Meteo.';r=ask('Vilanova',accion='tiempo');assert r['reply'].startswith('Ahora en Vilanova hace 18,5 °C, parcialmente nublado'),r['reply']
    r=ask('Vilanova',accion='tiempo',periodo='manana');assert 'Para mañana en Vilanova: lluvia débil, entre 9,8 °C y 16 °C, con un 80 % de probabilidad' in r['reply'],r['reply']
    assert ask('',accion='tiempo')['needsClarification']
    FAKE['meteo_caido']=True;assert ask('Vilanova',accion='tiempo')['reply'].startswith('Ahora mismo no puedo consultar el tiempo');FAKE['meteo_caido']=False
    FAKE['reply']='Respuesta de prueba.'
    # Seguimiento: «¿Y en Vilanova?» tras una respuesta sobre el aire es la misma pregunta, aunque la IA diga «fuera de tema».
    sql('USE aeriq; DELETE FROM limites_acceso');FAKE['intent']={'accion':'fuera_de_tema','lugar':''}
    data=call({'message':'¿Y en Vilanova?','conversationHistory':[{'role':'user','content':'¿Cómo está el aire en el Centro?'},{'role':'assistant','content':'En el Centro la media de ozono ha sido de 130 ppb.'}]})[1]
    assert data['measurements'] and data['measurements'][0]['zona']=='Vilanova',data
    data=call({'message':'¿y en Vilanova?','conversationHistory':[{'role':'user','content':'¿Qué tiempo hace en el Centro?'},{'role':'assistant','content':'Hace 18 °C, según Open-Meteo.'}]})[1]
    assert 'Vilanova' in data['reply'] and not data['measurements'],data
    # Sin lugar o con fechas imposibles pide aclaración; sin datos lo dice.
    assert ask('')['needsClarification'] and ask('mi zona')['needsClarification'] and ask('Centro',periodo='fechas',desde='2026-02-31')['needsClarification']
    assert not ask('Centro',periodo='fechas',desde='2020-01-01',hasta='2020-01-02')['measurements']
    # Lo que el modelo pequeño no entiende lo completa el servidor: lugar sin extraer, seguimientos y previsiones.
    def follow(message,*previous):
        sql('USE aeriq; DELETE FROM limites_acceso');FAKE['intent']={'lugar':''}
        return call({'message':message,'conversationHistory':[{'role':'user','content':p} for p in previous]})[1]
    assert 'en Madrid' in follow('¿Cómo está el aire en Madrid?')['reply'] and follow('¿Y en mi calle?','¿Cómo está el aire en el Centro?')['needsClarification']
    r=follow('¿Y en los últimos 3 días?','¿Cómo está el aire en el Centro?','¿Qué es el ozono?');assert r['measurements'] and 'de los últimos 3 días' in r['reply'],r
    assert 'en Oliva' in follow('¿Y ayer?','¿Cómo está el aire en el Centro?','¿y en Oliva?')['reply']
    assert follow('¿Cómo estará mañana el Centro?')['reply'].startswith('No hago previsiones') and follow('¿Cómo está el aire en el Centro por la mañana?')['measurements']
    # Con reales y simuladas se describen todas: primero las reales y después, avisando, las simuladas.
    reading(1,33,39.002,0,200);r=ask('Centro');assert [m['origen'] for m in r['measurements']]==['real','simulado','simulado'] and r['measurements'][0]['valor']==33,r
    assert 'Además hay datos simulados, que no son mediciones reales' in r['reply'] and 'Son datos simulados' not in r['reply'],r['reply']
    # Errores.
    sql('USE aeriq; DELETE FROM limites_acceso')
    for body,headers,code in [({'message':''},None,400),({'message':'x'*501},None,400),(b'no-json',None,400),({'message':'a','conversationHistory':[{'role':'system','content':'x'}]},None,400),({'message':'a'},{'X-AERIQ-Token':'0'*64},401),({'message':'a'},{'X-AERIQ-Token':'mal'},401)]:
        status,data=call(body,headers);assert status==code and data['error'],(code,status,data)
    # Sesión web: la cookie de un visitante vale; con cuenta hace falta el CSRF.
    session=urllib.request.urlopen(base+'auth.php?action=session');cookie={'Cookie':session.headers['Set-Cookie'].split(';')[0]};csrf=json.loads(session.read().decode('utf-8-sig'))['csrf']
    FAKE['intent']={'lugar':'Centro'};status,data=call({'message':'a'},cookie);assert status==200 and data['scope']=='publico',(status,data)
    login=urllib.request.urlopen(urllib.request.Request(base+'auth.php?action=login',data=json.dumps({'email':'a@example.test','password':'Prueba-2026!'}).encode(),headers={'Content-Type':'application/json','X-CSRF-Token':csrf,**cookie}))
    cookie={'Cookie':login.headers.get_all('Set-Cookie')[-1].split(';')[0]}
    csrf=json.loads(urllib.request.urlopen(urllib.request.Request(base+'auth.php?action=session',headers=cookie)).read().decode('utf-8-sig'))['csrf']
    assert call({'message':'a'},cookie)[0]==403
    status,data=call({'message':'a'},{**cookie,'X-CSRF-Token':csrf});assert status==200 and data['scope']=='organizacion',(status,data)
    # Servicio compatible con OpenAI (Groq en Plesk): clave en la cabecera, intención y respuesta leídas de choices.
    (web/'server/AsistenteConfig.php').write_text(f"<?php return ['api'=>'openai','url'=>'{FAKE['url']}/v1','key'=>'clave-de-prueba','model'=>'m','calles'=>false];",encoding='utf-8')
    time.sleep(3);FAKE['auth'].clear();r=ask('Centro');assert r['measurements'] and FAKE['auth'] and set(FAKE['auth'])=={'Bearer clave-de-prueba'},(r,FAKE['auth'])
    assert ask('',accion='informacion')['reply']=='Respuesta de prueba.'
    assert '"response_format": {"type": "json_object"}' in FAKE['prompts'][0] and 'format' not in json.loads(FAKE['prompts'][0])
    # Ollama apagado: 503 y se puede reintentar.
    (web/'server/AsistenteConfig.php').write_text(f"<?php return ['url'=>'http://127.0.0.1:{free_port()}','calles'=>false];",encoding='utf-8')
    time.sleep(3);status,data=call({'message':'a'});assert status==503 and data['retryable'] is True,(status,data)
    codes=[call({'message':''})[0] for _ in range(25)];assert codes[-1]==429,codes

if __name__=='__main__':
    main()
