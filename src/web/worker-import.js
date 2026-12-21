/*
 * Fichero: worker-import.js
 * Autor: Codigo Norte
 * Descripción: Alta de varios operadores desde un Excel (.xlsx) o un CSV (T81).
 * Fecha: 2026-12-21
 * Copyright (c) 2026 Codigo Norte
 */

'use strict';
/*
 * El archivo se lee en el navegador, sin librerías: el CSV como texto y el .xlsx descomprimiendo el ZIP con
 * DecompressionStream. Antes de crear nada se enseña cada fila con su estado; solo se envían las correctas a
 * portal.php?action=worker-import, que crea cada cuenta igual que el alta a mano (con su invitación por correo).
 * Columnas: Nombre, Apellidos, Correo y Teléfono (opcional). Si la primera fila es una cabecera se usan sus nombres;
 * si no, ese orden.
 */
const AeriqWorkerImport=(()=>{
  const MAX=200,BATCH=50,EMAIL=/^[^\s@]+@[^\s@]+\.[^\s@]+$/,PHONE=/^[6789]\d{8}$/;

  // ================================================================
  // BLOQUE · Leer el archivo
  // ================================================================
  // ----------------------------------------------------------------
  //
  // buffer: ArrayBuffer --> decodeText() --> Text
  //
  // Excel en español guarda los CSV en Windows-1252: si el texto no es UTF-8 válido, se lee así.
  //
  // ----------------------------------------------------------------
  function decodeText(buffer){
    try{return new TextDecoder('utf-8',{fatal:true}).decode(buffer).replace(/^\uFEFF/,'');}
    catch{return new TextDecoder('windows-1252').decode(buffer);}
  }
  // ----------------------------------------------------------------
  //
  // text: Text --> parseCsv() --> [ [ Text ] ]
  //
  // Separador «;», «,» o tabulador (el que más aparezca en la primera línea); comillas dobles como en Excel.
  //
  // ----------------------------------------------------------------
  function parseCsv(text){
    const first=text.split(/\r?\n/,1)[0]||'',count=c=>first.split(c).length;
    const sep=[';',',','\t'].sort((a,b)=>count(b)-count(a))[0];
    const rows=[];let row=[],cell='',quoted=false;
    for(let i=0;i<text.length;i++){
      const ch=text[i];
      if(quoted){if(ch==='"'){if(text[i+1]==='"'){cell+='"';i++;}else quoted=false;}else cell+=ch;continue;}
      if(ch==='"')quoted=true;
      else if(ch===sep){row.push(cell);cell='';}
      else if(ch==='\n'||ch==='\r'){if(ch==='\r'&&text[i+1]==='\n')i++;row.push(cell);rows.push(row);row=[];cell='';}
      else cell+=ch;
    }
    if(cell!==''||row.length){row.push(cell);rows.push(row);}
    return rows;
  }
  // ----------------------------------------------------------------
  //
  // buffer: ArrayBuffer --> unzip() --> Promise<Map<Text, ArrayBuffer>>
  //
  // Lee el directorio central del ZIP y descomprime solo los XML que hacen falta.
  //
  // ----------------------------------------------------------------
  async function unzip(buffer,wanted){
    const v=new DataView(buffer),files=new Map();
    let eocd=-1;for(let i=buffer.byteLength-22;i>=Math.max(0,buffer.byteLength-65557);i--)if(v.getUint32(i,true)===0x06054b50){eocd=i;break;}
    if(eocd<0)throw new Error('El archivo no es un Excel (.xlsx) válido.');
    let p=v.getUint32(eocd+16,true);const total=v.getUint16(eocd+10,true),names=new TextDecoder();
    for(let n=0;n<total;n++){
      if(v.getUint32(p,true)!==0x02014b50)break;
      const method=v.getUint16(p+10,true),size=v.getUint32(p+20,true),nameLen=v.getUint16(p+28,true),extra=v.getUint16(p+30,true),comment=v.getUint16(p+32,true),local=v.getUint32(p+42,true);
      const name=names.decode(new Uint8Array(buffer,p+46,nameLen));p+=46+nameLen+extra+comment;
      if(!wanted(name))continue;
      const start=local+30+v.getUint16(local+26,true)+v.getUint16(local+28,true),data=new Uint8Array(buffer,start,size);
      if(method===0)files.set(name,data.slice().buffer);
      else if(method===8){
        if(typeof DecompressionStream==='undefined')throw new Error('Este navegador no puede abrir archivos .xlsx. Guarda el Excel como CSV y vuelve a probar.');
        files.set(name,await new Response(new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate-raw'))).arrayBuffer());
      }
    }
    return files;
  }
  // ----------------------------------------------------------------
  //
  // ref: Text --> column() --> N
  //
  // «C12» → 2 (columna empezando en 0).
  //
  // ----------------------------------------------------------------
  const column=ref=>{let n=0;for(const ch of String(ref).replace(/\d+/g,''))n=n*26+ch.charCodeAt(0)-64;return n-1;};
  // ----------------------------------------------------------------
  //
  // buffer: ArrayBuffer --> parseXlsx() --> Promise<[ [ Text ] ]>
  //
  // Primera hoja del libro, con sus textos compartidos. Los números largos (teléfonos) se leen sin decimales.
  //
  // ----------------------------------------------------------------
  async function parseXlsx(buffer){
    const files=await unzip(buffer,n=>n==='xl/sharedStrings.xml'||n==='xl/workbook.xml'||n==='xl/_rels/workbook.xml.rels'||/^xl\/worksheets\/[^/]+\.xml$/.test(n));
    const xml=name=>files.has(name)?new DOMParser().parseFromString(new TextDecoder().decode(files.get(name)),'application/xml'):null;
    const shared=[...(xml('xl/sharedStrings.xml')?.getElementsByTagName('si')||[])].map(si=>[...si.getElementsByTagName('t')].map(t=>t.textContent).join(''));
    // La primera hoja según el libro; si no se puede saber, la primera que haya.
    let sheet=null;const book=xml('xl/workbook.xml'),rels=xml('xl/_rels/workbook.xml.rels');
    const firstId=book?.getElementsByTagName('sheet')[0]?.getAttribute('r:id');
    if(firstId&&rels){const target=[...rels.getElementsByTagName('Relationship')].find(r=>r.getAttribute('Id')===firstId)?.getAttribute('Target');if(target)sheet='xl/'+target.replace(/^\/?xl\//,'').replace(/^\//,'');}
    if(!sheet||!files.has(sheet))sheet=[...files.keys()].filter(n=>n.startsWith('xl/worksheets/')).sort()[0];
    const doc=sheet&&xml(sheet);if(!doc)throw new Error('El Excel no tiene ninguna hoja con datos.');
    const rows=[];
    for(const r of doc.getElementsByTagName('row')){
      const row=[];
      for(const c of r.getElementsByTagName('c')){
        const type=c.getAttribute('t'),v=c.getElementsByTagName('v')[0]?.textContent??'';
        let value=type==='s'?(shared[Number(v)]??''):type==='inlineStr'?[...c.getElementsByTagName('t')].map(t=>t.textContent).join(''):v;
        if(!type&&/^-?\d+(\.\d+)?(E[+-]?\d+)?$/i.test(value)){const num=Number(value);if(Number.isInteger(num))value=String(num);}
        row[column(c.getAttribute('r'))]=value;
      }
      rows.push(Array.from(row,x=>x??''));
    }
    return rows;
  }
  // ----------------------------------------------------------------
  //
  // file: File --> read() --> Promise<[ [ Text ] ]>
  //
  // ----------------------------------------------------------------
  async function read(file){
    const buffer=await file.arrayBuffer(),head=new Uint8Array(buffer,0,Math.min(4,buffer.byteLength));
    // Un .xlsx es un ZIP (empieza por «PK»), aunque se llame de otra forma.
    if(head[0]===0x50&&head[1]===0x4b)return parseXlsx(buffer);
    if(/\.xls$/i.test(file.name))throw new Error('Los .xls antiguos no se pueden leer: guarda el archivo como .xlsx o CSV.');
    return parseCsv(decodeText(buffer));
  }

  // ================================================================
  // BLOQUE · Convertir filas en personas y comprobarlas
  // ================================================================
  const norm=t=>String(t||'').trim().toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'');
  const HEADERS={name:['nombre','name'],last:['apellidos','apellido','last','surname'],email:['correo','email','e-mail','correo electronico','mail'],phone:['telefono','tel','movil','phone','celular']};
  // ----------------------------------------------------------------
  //
  // rows: [ [ Text ] ], known: Set<Text> --> people() --> [ Datos ]
  //
  // ----------------------------------------------------------------
  function people(rows,known){
    rows=rows.filter(r=>r.some(c=>String(c).trim()!==''));
    let map={name:0,last:1,email:2,phone:3},start=0;
    const header=(rows[0]||[]).map(norm);
    if(header.some(h=>HEADERS.email.includes(h)||HEADERS.name.includes(h))){
      start=1;for(const [k,names] of Object.entries(HEADERS)){const i=header.findIndex(h=>names.includes(h));map[k]=i;}
    }
    const seen=new Set();
    return rows.slice(start).map((r,i)=>{
      const get=k=>map[k]>=0?String(r[map[k]]??'').trim():'';
      let phone=get('phone').replace(/\D/g,'');if(/^(00)?34[6789]\d{8}$/.test(phone))phone=phone.slice(-9);
      const p={line:i+start+1,name:get('name'),last:get('last'),email:get('email').toLowerCase(),phone,errors:[]};
      if(!p.name)p.errors.push('Falta el nombre');
      if(!p.last)p.errors.push('Faltan los apellidos');
      if(!p.email)p.errors.push('Falta el correo');else if(!EMAIL.test(p.email))p.errors.push('Correo mal escrito');
      else if(seen.has(p.email))p.errors.push('Correo repetido en el archivo');
      else if(known.has(p.email))p.errors.push('Ya tiene cuenta');
      if(p.phone&&!PHONE.test(p.phone))p.errors.push('Teléfono no válido (9 cifras, empieza por 6, 7, 8 o 9)');
      if(p.name.length>90||p.last.length>120)p.errors.push('Nombre o apellidos demasiado largos');
      if(p.email)seen.add(p.email);
      return p;
    });
  }

  // ================================================================
  // BLOQUE · Pantalla: vista previa y creación
  // ================================================================
  const $=s=>document.querySelector(s);
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // tag: Text, text: Text, cls: Text --> make() --> Elemento
  //
  // ----------------------------------------------------------------
  const make=(tag,text,cls)=>{const n=document.createElement(tag);if(text!==undefined&&text!==null)n.textContent=text;if(cls)n.className=cls;return n;};
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // list: [ Datos ], fileName: Text --> preview()
  //
  // ----------------------------------------------------------------
  function preview(list,fileName){
    const host=$('#worker-import-preview');host.replaceChildren();host.className='import-preview';
    const good=list.filter(p=>!p.errors.length),bad=list.length-good.length;
    if(!list.length){host.append(make('p',`«${fileName}» no tiene ninguna fila con datos.`,'field-error'));return;}
    if(list.length>MAX){host.append(make('p',`El archivo tiene ${list.length} personas; como máximo se importan ${MAX} de una vez. Divídelo en varios archivos.`,'field-error'));return;}
    host.append(make('p',`«${fileName}»: ${good.length} ${good.length===1?'fila correcta':'filas correctas'}`+(bad?` y ${bad} con errores (no se crearán).`:'.')));
    const table=make('table',null,'devices-table'),head=make('tr');for(const h of ['Fila','Nombre','Apellidos','Correo','Teléfono','Estado'])head.append(make('th',h));table.append(head);
    for(const p of list){const tr=make('tr',null,p.errors.length?'bad':'');for(const v of [p.line,p.name,p.last,p.email,p.phone||'—'])tr.append(make('td',v||'—'));
      tr.append(make('td',p.errors.length?p.errors.join('. ')+'.':'Lista para crear',p.errors.length?'bad':'ok'));table.append(tr);}
    const scroll=make('div',null,'table-scroll');scroll.append(table);host.append(scroll);
    const row=make('div',null,'button-row'),go=make('button',good.length?`Crear ${good.length} ${good.length===1?'cuenta':'cuentas'} y enviar invitaciones`:'No hay filas correctas','btn btn-primary'),cancel=make('button','Cancelar','btn btn-outline');
    go.type='button';cancel.type='button';go.disabled=!good.length;row.append(go,cancel);host.append(row);
    cancel.onclick=()=>{host.replaceChildren();$('#worker-import-file').value='';};
    go.onclick=async()=>{
      go.disabled=true;cancel.disabled=true;go.textContent='Creando cuentas…';
      try{
        // Tandas de 50 (el servidor no admite peticiones de más de 16 KB); las filas de cada respuesta se renumeran.
        const rows=good.map(p=>({name:p.name,last:p.last,email:p.email,phone:p.phone})),r={created:[],errors:[]};
        for(let i=0;i<rows.length;i+=BATCH){
          go.textContent=`Creando cuentas… ${Math.min(i+BATCH,rows.length)} de ${rows.length}`;
          const part=await Aeriq.portal('worker-import',{rows:rows.slice(i,i+BATCH)});
          r.created.push(...part.created.map(c=>({...c,row:c.row+i})));r.errors.push(...part.errors.map(e=>({...e,row:e.row+i})));
        }
        const n=r.created.length;
        r.message=(n===1?'1 operador creado; le hemos enviado su invitación.':`${n} operadores creados; les hemos enviado su invitación.`)
          +(r.errors.length?` ${r.errors.length} ${r.errors.length===1?'fila no se ha creado':'filas no se han creado'}.`:'');
        host.replaceChildren();$('#worker-import-file').value='';
        if(r.errors?.length){const ul=make('ul',null,'field-error');for(const e of r.errors)ul.append(make('li',`Fila ${good[e.row]?.line??'?'} (${e.email||'sin correo'}): ${e.error}`));host.append(make('p','Estas filas no se han creado:'),ul);}
        await refresh();aeriqStatus(document.querySelector('#portal-feedback'),r.message,r.created?.length?'ok':'error');dispatchEvent(new Event('aeriq:team-changed'));
      }catch(error){
        // Las tandas anteriores ya están creadas: se recarga la tabla para verlas (al reintentar saldrán como «ya tiene cuenta»).
        await refresh().catch(()=>{});aeriqStatus(document.querySelector('#portal-feedback'),error.message,'error');go.disabled=false;cancel.disabled=false;go.textContent=`Crear ${good.length} cuentas y enviar invitaciones`;}
    };
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // init()
  //
  // ----------------------------------------------------------------
  function init(){
    const box=$('#worker-import'),input=$('#worker-import-file');if(!box||!input)return;
    input.addEventListener('change',async()=>{
      const file=input.files?.[0];if(!file)return;
      const host=$('#worker-import-preview');host.replaceChildren(make('p','Leyendo el archivo…'));
      try{
        const known=new Set((typeof dashboard!=='undefined'&&dashboard.workers||[]).map(w=>String(w.email).toLowerCase()));
        preview(people(await read(file),known),file.name);
      }catch(error){host.replaceChildren(make('p',error.message||'No se ha podido leer el archivo.','field-error'));}
    });
    $('#worker-import-template')?.addEventListener('click',()=>{
      // Plantilla con «;» y BOM: Excel en español la abre ya separada en columnas y con las tildes bien.
      const csv='\uFEFFNombre;Apellidos;Correo;Teléfono\r\nLucía;García López;lucia.garcia@ejemplo.es;612345678\r\n';
      const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([csv],{type:'text/csv;charset=utf-8'}));a.download='plantilla-operadores.csv';
      document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(a.href),1000);
    });
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // show()
  //
  // Solo el admin de campaña importa (operadores de su campaña); el admin principal da de alta admins uno a uno.
  //
  // ----------------------------------------------------------------
  function show(){const box=$('#worker-import');if(box&&typeof me!=='undefined')box.hidden=!((me.permissions||[]).includes('equipo.gestionar')&&!(me.permissions||[]).includes('campanas.gestionar'));}
  return {init,show,parseCsv,parseXlsx,people};
})();
window.AeriqWorkerImport=AeriqWorkerImport;
AeriqWorkerImport.init();
// La cuenta se conoce cuando el panel termina de cargar; se mira al abrir el panel de alta.
document.querySelector('#worker-add')?.addEventListener('toggle',()=>AeriqWorkerImport.show());
addEventListener('aeriq:team-changed',()=>AeriqWorkerImport.show());
