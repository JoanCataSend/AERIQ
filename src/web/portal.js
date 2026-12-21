/*
 * Fichero: portal.js
 * Autor: Codigo Norte
 * Descripción: Panel de la organización: resumen, campañas, equipo, informes y solicitudes.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

'use strict';
const portalFeedback=document.querySelector('#portal-feedback');
// Si algo falla al cargar, se dice en pantalla en vez de quedarse en «Comprobando acceso…».
addEventListener('error',e=>aeriqStatus(portalFeedback,'No se pudo cargar el panel ('+e.message+'). Recarga con Ctrl+F5.','error'));
let dashboard={},currentRows=[],lastFilters={},me={};

// ================================================================
// BLOQUE · Utilidades del panel
// Este bloque: permisos de la cuenta, niveles de ozono y piezas de interfaz (pastillas, tablas,
// selectores) que usan todas las secciones.
// ================================================================
// ----------------------------------------------------------------
//
// user: Usuario, permission: Text --> can() --> B
//
// ----------------------------------------------------------------
const can=(user,permission)=>(user.permissions||[]).includes(permission);
// data-perm="a b": el elemento se muestra si la cuenta tiene alguno de esos permisos.
// ----------------------------------------------------------------
//
// n: N --> allowed() --> B
//
// ----------------------------------------------------------------
const allowed=n=>!n.dataset.perm||n.dataset.perm.split(' ').some(p=>can(me,p));
// ----------------------------------------------------------------
//
// r: Fila --> levelOf() --> Text
//
// ----------------------------------------------------------------
const levelOf=r=>r.umbral_medio===null||r.umbral_medio===undefined?'—':AeriqDomain.level(Number(r.valor),Number(r.umbral_medio),Number(r.umbral_alto));
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// tag: Text, text: Text --> el() --> Elemento
//
// ----------------------------------------------------------------
const el=(tag,text)=>{const n=document.createElement(tag);if(text instanceof Node)n.append(text);else if(text!==undefined)n.textContent=String(text??'—');return n;};
// Estado de una campaña según sus fechas (lo calcula el servidor). T79: los nombres que se acordaron son
// «Próximamente», «Activa» e «Inactiva» (antes «Programada», «Activa» y «Finalizada»); el código del servidor no cambia.
const STATE={activa:['Activa','pill-on'],programada:['Próximamente','pill-soon'],finalizada:['Inactiva','pill-off']};
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// c: Datos --> statePill() --> Elemento
//
// ----------------------------------------------------------------
const statePill=c=>{const [t,k]=STATE[c.estado]||STATE.activa;const s=document.createElement('span');s.className='pill '+k;s.textContent=t;return s;};
// ----------------------------------------------------------------
//
// c: Datos --> stateText() --> Text
//
// ----------------------------------------------------------------
const stateText=c=>c.estado==='programada'?'Próximamente · empieza el '+AeriqDomain.when(c.inicio,{hour:false}):c.estado==='finalizada'?'Inactiva · terminó el '+AeriqDomain.when(c.fin,{hour:false}):'Activa';
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// text: Text, on: B --> pill() --> Elemento
//
// ----------------------------------------------------------------
const pill=(text,on)=>{const s=document.createElement('span');s.className='pill '+(on?'pill-on':'pill-off');s.textContent=text;return s;};
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// host: Elemento, headers: [ Text ], rows: [ Fila ] --> table()
//
// ----------------------------------------------------------------
function table(host,headers,rows,action){
  host.replaceChildren();const t=el('table');t.className='devices-table';const head=el('tr');for(const h of headers)head.append(el('th',h));
  if(action)head.append(el('th','Acciones'));t.append(head);
  for(const row of rows){const tr=el('tr');for(const v of row.cells)tr.append(el('td',v));if(action){const td=el('td'),b=el('button','Editar');b.className='text-link';b.onclick=()=>action(row.source);td.append(b);tr.append(td);}t.append(tr);}
  if(!rows.length)host.append(el('p','No hay registros.'));else host.append(t);
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// host: Elemento, title: Text, headers: [ Text ], rows: [ Fila ], options: Opciones
//     -->
//         reportTable()
//     <--
// Elemento
//
// ----------------------------------------------------------------
function reportTable(host,title,headers,rows,options={}){
  const details=el('details');details.className='report-table-disclosure';
  if(options.open)details.open=true;
  const summary=el('summary'),label=el('span',title),count=el('small',`${rows.length} ${rows.length===1?'fila':'filas'}`);
  summary.append(label,count);details.append(summary);
  const wrap=el('div');wrap.className='table-scroll';table(wrap,headers,rows);details.append(wrap);host.append(details);return details;
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// id: N, rows: [ Fila ], label: Text --> options()
//
// ----------------------------------------------------------------
function options(id,rows,label){const select=document.getElementById(id),value=select.value;select.replaceChildren(new Option('Sin selección',''));for(const r of rows)select.add(new Option(label(r),r.id));select.value=value;}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// form: Elemento, data: [ Fila ], scroll: Datos --> fill()
//
// ----------------------------------------------------------------
function fill(form,data,scroll=true){for(const [key,value] of Object.entries(data)){const field=form.elements.namedItem(key);if(!field)continue;if(field.type==='checkbox')field.checked=Boolean(Number(value));else field.value=value??'';}if(scroll)form.scrollIntoView({behavior:'smooth',block:'center'});}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// title: Text, text: Text, accept: Text --> aeriqConfirm() --> B
//
// Ventana de aviso antes de una acción que no se puede deshacer. Devuelve true si se acepta.
//
// ----------------------------------------------------------------
function aeriqConfirm({title,text,accept='Eliminar'}){
  const dialog=document.querySelector('#confirm-modal');
  if(!dialog)return Promise.resolve(window.confirm(`${title}\n\n${text}`));
  // Fuera de cualquier sección: así se ve aunque se abra desde otra ventana o desde una sección oculta.
  if(dialog.parentElement!==document.body)document.body.append(dialog);
  dialog.querySelector('#confirm-title').textContent=title;dialog.querySelector('#confirm-text').textContent=text;
  dialog.querySelector('#confirm-ok').textContent=accept;dialog.returnValue='cancel';
  return new Promise(resolve=>{dialog.addEventListener('close',()=>resolve(dialog.returnValue==='ok'),{once:true});dialog.showModal();});
}
window.aeriqConfirm=aeriqConfirm;
// Teléfono de las cuentas: solo cifras (9, empezando por 6, 7, 8 o 9). Lo demás no se llega a escribir;
// al pegar «+34 612 34 56 78» se quitan el prefijo y los separadores.
for(const input of document.querySelectorAll('#worker-form [name="phone"],#worker-edit-form [name="phone"]')){
  input.addEventListener('input',()=>{
    let digits=input.value.replace(/\D/g,'');if(/^(00)?34[6789]\d{8}$/.test(digits))digits=digits.slice(-9);
    digits=digits.slice(0,9);if(digits!==input.value)input.value=digits;
    input.setCustomValidity(digits===''||/^[6789]\d{8}$/.test(digits)?'':'El teléfono debe tener 9 cifras y empezar por 6, 7, 8 o 9.');
  });
}
// ----------------------------------------------------------------
//
// form: Elemento --> payload() --> Datos
//
// ----------------------------------------------------------------
function payload(form){const d=Object.fromEntries(new FormData(form));for(const f of form.querySelectorAll('[type="checkbox"]'))d[f.name]=f.checked;if(!d.id)delete d.id;return d;}

// ================================================================
// BLOQUE · Carga del panel
// Este bloque: pide al servidor los datos del panel y reparte cada parte a su sección.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: accede a la red, modifica la página (DOM)
// refresh()
//
// ----------------------------------------------------------------
async function refresh(){
  dashboard=await Aeriq.consultar_panel('resumen');for(const n of document.querySelectorAll('[data-count]'))n.textContent=dashboard[n.dataset.count].length;
  renderWorkers();
  catalogs();
  options('report-campaign',dashboard.campaigns,c=>c.nombre);
  // Un admin por campaña: solo se ofrecen las campañas que aún no tienen.
  const free=dashboard.campaigns.filter(c=>!c.admin_nombre),sel=document.querySelector('#worker-campaign');
  if(sel){options('worker-campaign',free,c=>c.nombre);if(!free.length)sel.replaceChildren(new Option('Todas las campañas tienen admin',''));}
  if(can(me,'campanas.gestionar'))summary();
  // «Mi campaña» (admin de campaña): el servidor solo devuelve su campaña.
  const mine=can(me,'equipo.gestionar')?dashboard.campaigns[0]:null;
  if(mine){
    // ----------------------------------------------------------------
    //
    // # effects: modifica la página (DOM)
    // id: N, text: Text --> set()
    //
    // ----------------------------------------------------------------
    const set=(id,text)=>{document.getElementById(id).textContent=text;};
    set('my-campaign-name',mine.nombre);set('my-campaign-state',stateText(mine));
    set('my-campaign-meta',`${mine.zona} · del ${AeriqDomain.when(mine.inicio,{hour:false})} al ${AeriqDomain.when(mine.fin,{hour:false})}`);
    progress(mine,'my-campaign');
    set('my-campaign-workers',dashboard.workers.filter(w=>Number(w.puede_medir)).length);
    set('my-campaign-devices',dashboard.devices.filter(d=>Number(d.activo)&&d.trabajador_id).length);
    set('my-campaign-public',Number(mine.publicar)?'Sí':'No');
    fill(document.querySelector('#campaign-settings-form'),{medium:mine.umbral_medio,high:mine.umbral_alto,radius:mine.radio_m,public:mine.publicar},false);
    syncRanges();myCampaignData=mine;
  }
  const pick=document.querySelector('#report-device');
  if(pick){const keep=new Set([...pick.querySelectorAll('input:checked')].map(i=>i.value));pick.replaceChildren();
    for(const d of dashboard.devices){const l=el('label');l.className='check-pill';const i=el('input');i.type='checkbox';i.value=d.id;i.checked=keep.has(String(d.id));l.append(i,el('span',d.nombre));pick.append(l);}
    if(!dashboard.devices.length)pick.append(el('small','Todavía no hay sensores registrados.'));}
  // Una sola campaña o zona: el selector no aporta nada y se oculta.
  for(const [id,n] of [['report-campaign',dashboard.campaigns.length],['report-zone',(dashboard.zones||[]).length]]){const l=document.getElementById(id)?.closest('label');if(l)l.hidden=n<=1;}
  table(document.querySelector('#campaigns-list'),['Campaña','Zona','Fechas','Estado','Admin','Mapa público'],dashboard.campaigns.map(c=>({cells:[c.nombre,c.zona,c.inicio+' — '+c.fin,statePill(c),c.admin_nombre||'Sin admin',Number(c.publicar)?'Sí':'No'],source:c})),can(me,'campanas.gestionar')?c=>{const f=document.querySelector('#campaign-form');f.reset();fill(f,{id:c.id,name:c.nombre,zone:c.zona,start:c.inicio,end:c.fin});campaignMode(c);f.scrollIntoView({behavior:'smooth',block:'center'});}:null);
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// syncRanges()
//
// T79: cada slider de «Ajustes de la campaña» va unido a su número: mover uno cambia el otro. Además comprueba
// los rangos en el navegador con un mensaje claro (el servidor vuelve a comprobarlos, T80).
//
// ----------------------------------------------------------------
function syncRanges(){
  for(const r of document.querySelectorAll('input[type="range"][data-range-for]')){const n=document.getElementById(r.dataset.rangeFor);if(n&&n.value!=='')r.value=n.value;}
  checkSettings();
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// checkSettings()
//
// ----------------------------------------------------------------
function checkSettings(){
  const f=document.querySelector('#campaign-settings-form');if(!f)return;
  const mid=f.elements.medium,high=f.elements.high,radius=f.elements.radius,n=v=>v.value===''?NaN:Number(v.value);
  mid.setCustomValidity(Number.isFinite(n(mid))&&n(mid)>=0&&n(mid)<=500?'':'El umbral moderado debe estar entre 0 y 500 ppb.');
  high.setCustomValidity(!(Number.isFinite(n(high))&&n(high)>=0&&n(high)<=500)?'El umbral alto debe estar entre 0 y 500 ppb.':n(high)<=n(mid)?'El umbral alto debe superar al moderado.':'');
  radius.setCustomValidity(Number.isInteger(n(radius))&&n(radius)>=20&&n(radius)<=100?'':'La distancia de interpolación debe estar entre 20 y 100 m.');
}
for(const r of document.querySelectorAll('input[type="range"][data-range-for]')){
  const n=document.getElementById(r.dataset.rangeFor);if(!n)continue;
  r.addEventListener('input',()=>{n.value=r.value;checkSettings();});
  n.addEventListener('input',()=>{if(n.value!==''&&Number(n.value)>=Number(r.min)&&Number(n.value)<=Number(r.max))r.value=n.value;checkSettings();});
}
// T80: si algo no vale, se dice al momento con un aviso visible, además de la marca junto al campo.
document.querySelector('#campaign-settings-form')?.addEventListener('invalid',e=>{const f=e.target;if(f.validationMessage&&!checkSettings.shown){checkSettings.shown=true;aeriqToast(f.validationMessage,'error');setTimeout(()=>{checkSettings.shown=false;},300);}},true);
// T79: la tarjeta «Mapa público» baja hasta sus ajustes y pone el foco en el interruptor.
for(const a of document.querySelectorAll('[data-scroll-to]'))a.addEventListener('click',e=>{const t=document.getElementById(a.dataset.scrollTo);if(!t)return;e.preventDefault();
  t.scrollIntoView({behavior:matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth',block:'start'});setTimeout(()=>t.querySelector('[role="switch"]')?.focus({preventScroll:true}),400);});
// T79: ampliar la fecha de fin de la campaña (admin de campaña, solo su campaña y solo hacia delante).
let myCampaignData=null;
document.querySelector('#campaign-extend-open')?.addEventListener('click',()=>{
  const c=myCampaignData;if(!c)return;const f=document.querySelector('#extend-form'),input=f.elements.end;
  const next=d=>{const x=new Date(d+'T00:00:00Z');x.setUTCDate(x.getUTCDate()+1);return x.toISOString().slice(0,10);};
  const today=new Date().toISOString().slice(0,10),min=next(c.fin>today?c.fin:today);
  input.min=min;const week=new Date(min+'T00:00:00Z');week.setUTCDate(week.getUTCDate()+6);input.value=week.toISOString().slice(0,10);
  document.querySelector('#extend-text').textContent=`Ahora termina el ${AeriqDomain.when(c.fin,{hour:false})}. Elige una fecha posterior; las lecturas ya guardadas no cambian.`;
  document.querySelector('#extend-modal').showModal();
});
document.querySelector('#extend-cancel')?.addEventListener('click',()=>document.querySelector('#extend-modal').close());
document.querySelector('#extend-form')?.addEventListener('submit',async e=>{
  e.preventDefault();const f=e.currentTarget,b=f.querySelector('[type="submit"]');if(!f.reportValidity())return;b.disabled=true;
  try{const r=await Aeriq.portal('campaign-extend',{end:f.elements.end.value});document.querySelector('#extend-modal').close();await refresh();aeriqStatus(portalFeedback,r.message,'ok');}
  catch(error){aeriqStatus(portalFeedback,error.message,'error');}finally{b.disabled=false;}
});
// Botones que llevan a un panel desplegable (p. ej. «Añadir operador» en Mi campaña): lo abren y ponen el cursor
// en su primer campo.
for(const link of document.querySelectorAll('[data-open]'))link.addEventListener('click',()=>{const d=document.getElementById(link.dataset.open);
  if(!d)return;d.open=true;setTimeout(()=>[...d.querySelectorAll('input,select')].find(x=>x.type!=='hidden'&&x.offsetParent)?.focus(),50);});
for(const [id,action] of [['worker-form','worker'],['campaign-form','campaign'],['campaign-settings-form','campaign-settings']]){
  if(!document.getElementById(id))continue;
  document.getElementById(id).onsubmit=async e=>{e.preventDefault();const f=e.currentTarget,b=f.querySelector('[type="submit"]');b.disabled=true;
    try{const result=await Aeriq.portal(action,payload(f));f.reset();await refresh();aeriqStatus(portalFeedback,result.message||'Cambios guardados.','ok');
      // Al crear una persona el panel se recoge: la nueva sale la primera de la lista.
      const fold=f.closest('details.fold');if(fold)fold.open=false;}
    catch(error){aeriqStatus(portalFeedback,error.message,'error');}finally{b.disabled=false;}
  };
}

// ================================================================
// BLOQUE · Equipo
// Este bloque: lista de operadores, su estado y la edición de cada cuenta.
// ================================================================
// Funciones, zonas y umbrales de referencia vienen de la base de datos, no del HTML.
// Equipo: el admin principal gestiona a sus admins de campaña; el admin de campaña, a sus operadores.
// ----------------------------------------------------------------
//
// w: R --> accessText() --> Text
//
// ----------------------------------------------------------------
function accessText(w){
  if(Number(w.cambiar_clave))return (w.invitacion_expira_en&&new Date(w.invitacion_expira_en.replace(' ','T')+'Z').getTime()<Date.now())?'Invitación caducada':'Invitación pendiente';
  return Number(w.activo)?'Activo':(Number(w.verificado)?'Desactivado':'Sin activar');
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// w: R --> contact() --> Elemento
//
// ----------------------------------------------------------------
function contact(w){
  // T81: el correo y el teléfono se pueden pulsar para escribir o llamar.
  const box=document.createElement('div'),mail=document.createElement('a');mail.href='mailto:'+w.email;mail.textContent=w.email;box.append(mail);
  if(w.telefono){const t=document.createElement('a');t.className='cell-sub';t.href='tel:'+w.telefono;t.textContent=w.telefono;box.append(t);}return box;
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// text: Text, icon: Text, cls: Text --> iconButton() --> Elemento
//
// T81: botón de acción de la tabla con icono y texto.
//
// ----------------------------------------------------------------
function iconButton(text,icon,cls='text-link'){
  const b=document.createElement('button');b.type='button';b.className=cls+' icon-action';
  b.insertAdjacentHTML('afterbegin',`<svg aria-hidden="true"><use href="#${icon}"/></svg>`);b.append(el('span',text));return b;
}
// T81: estado de la tabla de Equipo (búsqueda, filtros de columna y orden). Por defecto, los más recientes primero.
const workerView={q:'',access:'',third:'',sort:'',dir:1};
const ACCESS_RANK={'Invitación caducada':0,'Invitación pendiente':1,'Sin activar':2,'Activo':3,'Desactivado':4};
// ----------------------------------------------------------------
//
// # effects: accede a la red, modifica la página (DOM)
// renderWorkers()
//
// ----------------------------------------------------------------
function renderWorkers(){
  const host=document.querySelector('#workers-list');host.replaceChildren();
  const manages=can(me,'campanas.gestionar')?'admin_campana':can(me,'equipo.gestionar')?'trabajador':null;
  document.querySelector('#workers-title').textContent=manages==='trabajador'?'Operadores de tu campaña':'Admins de campaña';
  const thirdLabel=manages==='trabajador'?'Sensor':'Campaña',third=w=>manages==='trabajador'?(w.sensor||'Sin sensor'):(w.campana||'Sin campaña');
  // El admin de campaña ve solo a sus operadores (no a sí mismo).
  const people=dashboard.workers.filter(w=>!manages||w.rol===manages);
  // Buscador encima de la tabla; los filtros de «Acceso» y de la tercera columna van en su propio título.
  const bar=el('div');bar.className='device-filters';
  const searchWrap=el('label');searchWrap.className='search-control device-search';
  const search=el('input');search.type='search';search.placeholder='Buscar por nombre, correo o teléfono';search.setAttribute('aria-label','Buscar en el equipo');search.value=workerView.q;
  searchWrap.append(search);bar.append(searchWrap);
  const clear=el('button','Quitar filtros');clear.type='button';clear.className='text-link';bar.append(clear);
  const t=el('table');t.className='devices-table workers-table';const thead=el('thead'),tbody=el('tbody'),head=el('tr');thead.append(head);t.append(thead,tbody);
  const bottom=el('div');bottom.className='table-bottom';
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // key: Text, label: Text, filter: Datos --> th() --> Elemento
  //
  // Cabecera: pulsar el título ordena (una vez ascendente, otra descendente); si lleva filtro, debajo un selector.
  //
  // ----------------------------------------------------------------
  const sorters=[];
  const th=(key,label,filter)=>{
    const cell=el('th');
    if(key){const b=el('button');b.type='button';b.className='sort-button';b.append(el('span',label),el('span',''));b.lastChild.className='sort-arrow';
      b.onclick=()=>{if(workerView.sort===key)workerView.dir*=-1;else{workerView.sort=key;workerView.dir=1;}draw();};cell.append(b);sorters.push({cell,b,key,label});}
    else cell.textContent=label;
    if(filter){const sel=el('select');sel.className='th-filter';sel.setAttribute('aria-label','Filtrar por '+label.toLowerCase());
      for(const [v,txt] of filter.options)sel.add(new Option(txt,v));sel.value=workerView[filter.name];
      sel.onchange=()=>{workerView[filter.name]=sel.value;draw();};cell.append(sel);filter.node=sel;}
    head.append(cell);
  };
  const thirdValues=[...new Set(people.map(third))].sort((a,b)=>a.localeCompare(b,'es'));
  const accessFilter={name:'access',options:[['','Todos'],...Object.keys(ACCESS_RANK).filter(k=>people.some(w=>accessText(w)===k)).map(k=>[k,k])]};
  const thirdFilter={name:'third',options:[['','Todos'],...thirdValues.map(v=>[v,v])]};
  th('name','Nombre');th(null,'Contacto');th('third',thirdLabel,thirdFilter);th('access','Acceso',accessFilter);if(manages)th(null,'Acciones');
  if(!accessFilter.options.some(([v])=>v===workerView.access))workerView.access='';
  if(!thirdFilter.options.some(([v])=>v===workerView.third))workerView.third='';
  accessFilter.node.value=workerView.access;thirdFilter.node.value=workerView.third;
  const keyOf={name:w=>`${w.nombre} ${w.apellidos}`.toLocaleLowerCase('es'),third:w=>third(w).toLocaleLowerCase('es'),access:w=>ACCESS_RANK[accessText(w)]??9};
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // draw()
  //
  // ----------------------------------------------------------------
  function draw(){
    const q=workerView.q.trim().toLocaleLowerCase('es');
    const shown=people.filter(w=>(!workerView.access||accessText(w)===workerView.access)&&(!workerView.third||third(w)===workerView.third)
      &&(!q||`${w.nombre} ${w.apellidos} ${w.email} ${w.telefono||''}`.toLocaleLowerCase('es').includes(q)));
    // Sin orden elegido: los más recientes primero (el id crece con cada alta), así quien se acaba de añadir sale arriba.
    shown.sort((a,b)=>{if(!workerView.sort)return Number(b.id)-Number(a.id);const x=keyOf[workerView.sort](a),y=keyOf[workerView.sort](b);return (x<y?-1:x>y?1:0)*workerView.dir||Number(b.id)-Number(a.id);});
    tbody.replaceChildren();
    for(const w of shown)tbody.append(workerRow(w,manages));
    if(!shown.length){const tr=el('tr'),td=el('td',people.length?'Nadie coincide con los filtros.':(manages==='trabajador'?'Todavía no hay operadores en tu campaña.':'Todavía no hay admins de campaña.'));td.colSpan=manages?5:4;tr.append(td);tbody.append(tr);}
    for(const h of sorters){const on=workerView.sort===h.key;h.cell.setAttribute('aria-sort',on?(workerView.dir>0?'ascending':'descending'):'none');
      h.b.querySelector('.sort-arrow').textContent=on?(workerView.dir>0?'▲':'▼'):'';h.b.setAttribute('aria-label',`Ordenar por ${h.label}`+(on?(workerView.dir>0?', ahora ascendente':', ahora descendente'):''));}
    bottom.textContent=`${shown.length} de ${people.length} ${people.length===1?'persona':'personas'}`+(workerView.sort?'':' · los más recientes primero');
    clear.hidden=!(workerView.q||workerView.access||workerView.third||workerView.sort);
  }
  search.oninput=()=>{workerView.q=search.value;draw();};
  clear.onclick=()=>{Object.assign(workerView,{q:'',access:'',third:'',sort:'',dir:1});search.value='';accessFilter.node.value='';thirdFilter.node.value='';draw();};
  const scroll=el('div');scroll.className='table-scroll';scroll.append(t);
  host.classList.remove('table-scroll');host.append(bar,scroll,bottom);draw();
}
// ----------------------------------------------------------------
//
// # effects: accede a la red, modifica la página (DOM)
// w: R, manages: Text --> workerRow() --> Elemento
//
// ----------------------------------------------------------------
function workerRow(w,manages){
  const tr=el('tr'),access=accessText(w),state=el('span',access);
  // Invitación pendiente en amarillo y caducada en rojo, para ver de un vistazo a quién le falta entrar.
  state.className='access-state'+({'Invitación pendiente':' pill pill-soon','Invitación caducada':' pill pill-expired'}[access]||'');
  for(const v of [w.nombre+' '+w.apellidos,contact(w),...(manages==='trabajador'?[w.sensor||'Sin sensor']:[w.campana||'Sin campaña']),state])tr.append(el('td',v));
  // Cuenta desactivada: la fila se ve apagada (gris); las acciones siguen igual para poder reactivarla.
  if(access==='Desactivado'){tr.classList.add('row-off');tr.title='Cuenta desactivada';}
  if(!manages)return tr;
  const td=el('td');td.className='row-actions';tr.append(td);
  if(w.rol!==manages)return tr;
  const name=`${w.nombre} ${w.apellidos}`.trim();
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // text: Text, icon: Text, run: Datos, cls: Text --> act()
  //
  // ----------------------------------------------------------------
  const act=(text,icon,run,cls)=>{const b=iconButton(text,icon,cls);b.setAttribute('aria-label',`${text}: ${name}`);b.onclick=()=>run(b);td.append(b);};
  const call=async(b,action,body)=>{b.disabled=true;try{const r=await Aeriq.portal(action,body);await refresh();aeriqStatus(portalFeedback,r.message||'Cambios guardados.','ok');dispatchEvent(new Event('aeriq:team-changed'));}catch(e){aeriqStatus(portalFeedback,e.message,'error');b.disabled=false;}};
  act('Editar','i-edit',()=>editWorker(w));
  // T81: escribir un aviso a esta persona (correo interno del panel), si se le puede escribir.
  if(window.AeriqNotices?.canWrite(w.id))act('Escribir','i-mail',()=>window.AeriqNotices.compose(w.id,''));
  if(!Number(w.verificado))act('Reenviar invitación','i-send',b=>call(b,'worker-invite',{id:w.id}));
  else if(Number(w.activo))act('Desactivar','i-power',async b=>{
    // T81: ventana de Aceptar / Cancelar en lugar de pulsar dos veces.
    const ok=await aeriqConfirm({title:`¿Desactivar la cuenta de ${name}?`,text:'No podrá entrar en la web ni en la app hasta que la reactives. Sus lecturas se conservan.',accept:'Aceptar'});
    if(ok)call(b,'worker-status',{id:w.id,active:false});
  },'text-link danger-link');
  else act('Reactivar','i-undo',b=>call(b,'worker-status',{id:w.id,active:true}));
  return tr;
}
// T81: «Escribir» aparece cuando ya se sabe a quién se puede escribir (llega aparte, con los avisos).
addEventListener('aeriq:contacts-ready',()=>{if(dashboard.workers)renderWorkers();});
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// w: R --> editWorker()
//
// ----------------------------------------------------------------
let editingWorker=null;
function editWorker(w){
  const f=document.querySelector('#worker-edit-form');f.reset();editingWorker=w;
  fill(f,{id:w.id,name:w.nombre,last:w.apellidos,phone:w.telefono||''},false);
  document.querySelector('#worker-edit-email').value=w.email;document.querySelector('#worker-edit-title').textContent='Editar datos de '+w.nombre;
  // Sin activar todavía, borrar la cuenta es cancelar (eliminar) la invitación.
  document.querySelector('#worker-delete').textContent=Number(w.verificado)?'Eliminar cuenta':'Eliminar invitación';
  document.querySelector('#worker-modal').showModal();
}
document.querySelector('#worker-delete')?.addEventListener('click',async e=>{
  const w=editingWorker,b=e.currentTarget;if(!w)return;
  const name=`${w.nombre} ${w.apellidos}`.trim(),pending=!Number(w.verificado);
  const ok=await aeriqConfirm({
    title:pending?`¿Eliminar la invitación de ${name}?`:`¿Eliminar la cuenta de ${name}?`,
    text:pending?'El enlace del correo dejará de funcionar y la persona desaparecerá del equipo.':'Ya no podrá entrar en la web ni en la app y desaparecerá del equipo. Si ya ha medido, sus lecturas se conservan sin sus datos personales y su sensor queda sin operador. No se puede deshacer.',
    accept:pending?'Eliminar invitación':'Eliminar cuenta'});
  if(!ok)return;
  b.disabled=true;
  try{const r=await Aeriq.portal('worker-delete',{id:w.id});document.querySelector('#worker-modal').close();aeriqStatus(portalFeedback,r.message,'ok');await refresh();dispatchEvent(new Event('aeriq:team-changed'));}
  catch(error){aeriqStatus(portalFeedback,error.message,'error');}finally{b.disabled=false;}
});
document.querySelector('#worker-modal-close')?.addEventListener('click',()=>document.querySelector('#worker-modal').close());
document.querySelector('#worker-edit-form')?.addEventListener('submit',async e=>{
  e.preventDefault();const f=e.currentTarget,b=f.querySelector('[type="submit"]');b.disabled=true;
  try{const r=await Aeriq.portal('worker-edit',payload(f));document.querySelector('#worker-modal').close();aeriqStatus(portalFeedback,r.message,'ok');await refresh();}
  catch(error){aeriqStatus(portalFeedback,error.message,'error');}finally{b.disabled=false;}
});

// ================================================================
// BLOQUE · Mi campaña
// Este bloque: vista del admin de campaña y del operador: progreso de la campaña, sensor y últimas
// lecturas.
// ================================================================
// Barra de tiempo de una campaña: «Día 8 de 68 · quedan 61 días».
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// c: Datos, prefix: Text --> progress()
//
// ----------------------------------------------------------------
function progress(c,prefix){
  steps(c,prefix);
  const day=864e5,start=Date.parse(c.inicio+'T00:00:00Z'),end=Date.parse(c.fin+'T00:00:00Z')+day,now=Date.now(),total=Math.max(1,Math.round((end-start)/day));
  const done=Math.min(total,Math.max(0,Math.floor((now-start)/day)+1)),left=Math.max(0,Math.ceil((end-now)/day));
  const bar=document.querySelector(`#${prefix}-progress span`);if(bar)bar.style.width=(now<start?0:Math.round(done/total*100))+'%';
  const text=document.getElementById(prefix+'-days');if(text)text.textContent=now<start?`Empieza en ${Math.ceil((start-now)/day)} días · dura ${total} días`:now>=end?`Terminada · duró ${total} días`:`Día ${done} de ${total} · quedan ${left} días`;
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// c: Datos, prefix: Text --> steps()
//
// T79: las tres fases de la campaña (Próximamente → Activa → Inactiva) con la actual marcada, para ver en qué
// paso está sin leer fechas.
//
// ----------------------------------------------------------------
function steps(c,prefix){
  const host=document.getElementById(prefix+'-steps');if(!host)return;
  const order=['programada','activa','finalizada'],now=Math.max(0,order.indexOf(c.estado||'activa'));
  host.replaceChildren(...order.map((k,i)=>{const li=el('li',STATE[k][0]);li.className=i<now?'done':i===now?'current':'';if(i===now)li.setAttribute('aria-current','step');return li;}));
}
// ----------------------------------------------------------------
//
// # effects: accede a la red, modifica la página (DOM)
// myCampaign() --> Text | Elemento
//
// ----------------------------------------------------------------
async function myCampaign(){
  const d=await Aeriq.portal('my-campaign'),c=d.campaign,set=(id,text)=>{document.getElementById(id).textContent=text;};
  set('op-campaign-name',c.nombre);set('op-campaign-state',stateText(c));
  set('op-campaign-meta',`${c.zona} · del ${AeriqDomain.when(c.inicio,{hour:false})} al ${AeriqDomain.when(c.fin,{hour:false})}`);progress(c,'op-campaign');
  // Tu sensor: nombre, si está enviando y fechas.
  const o=d.sensor,last=d.readings[0]?.capturada_en,recent=last&&Date.now()-Date.parse(String(last).replace(' ','T')+'Z')<9e5;
  set('op-sensor',o?o.nombre:'Sin sensor asignado');
  const status=document.getElementById('op-status');status.textContent=!o?'Tu admin de campaña te lo asignará.':recent?'Enviando lecturas':'Sin lecturas en los últimos 15 minutos';status.className='op-status'+(o&&recent?' on':'');
  set('op-since',o?.iniciada_en?AeriqDomain.when(o.iniciada_en):'—');set('op-last',last?AeriqDomain.when(last,{seconds:true}):'Todavía ninguna');
  // Escala de niveles con los umbrales de la campaña.
  const mid=Number(c.umbral_medio),high=Number(c.umbral_alto);
  set('op-level-low',`menos de ${mid} ppb`);set('op-level-mid',`${mid} – ${high} ppb`);set('op-level-high',`${high} ppb o más`);
  // Admin: nombre y correo pulsable.
  const box=document.getElementById('op-admins');box.replaceChildren();
  for(const x of d.admins){const row=el('div');row.className='op-admin';const av=el('span',((x.nombre||'')[0]||'')+((x.apellidos||'')[0]||''));av.className='op-avatar';const t=el('div');const m=el('a',x.email);m.href='mailto:'+x.email;t.append(el('strong',`${x.nombre} ${x.apellidos}`),m);row.append(av,t);box.append(row);}
  if(!d.admins.length)box.append(el('p','Tu campaña aún no tiene admin asignado.'));
  // Lecturas: el ozono lleva su nivel con color.
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // r: Fila --> lvl() --> Text | Elemento
  //
  // ----------------------------------------------------------------
  const lvl=r=>{if(r.unidad!=='ppb')return '—';const k=AeriqDomain.level(Number(r.valor),mid,high),s=el('span',k[0].toUpperCase()+k.slice(1));s.className='level-tag '+k;return s;};
  table(document.querySelector('#op-readings'),['Fecha','Magnitud','Valor','Nivel'],d.readings.map(r=>({cells:[AeriqDomain.when(r.capturada_en,{seconds:true}),r.magnitud,`${r.valor} ${r.unidad}`,lvl(r)]})));
  if(!d.readings.length)document.querySelector('#op-readings').replaceChildren(el('p','Todavía no hay lecturas de tu sensor en esta campaña.'));
  activity(d.activity);
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// data: Datos --> activity()
//
// T72: resumen de actividad (server/Actividad.php) por periodo: últimos 7 días, 30 días o total.
//
// ----------------------------------------------------------------
function activity(data){
  const box=document.getElementById('op-activity');if(!box)return;
  if(!data?.summary){box.hidden=true;return;}
  box.hidden=false;
  const show=period=>{
    const s=data.summary[period]||{segundos:0,metros:0,mediciones:0},set=(id,text)=>{document.getElementById(id).textContent=text;};
    set('op-activity-hours',AeriqDomain.durationText(s.segundos));set('op-activity-km',AeriqDomain.distanceText(s.metros));
    set('op-activity-count',Number(s.mediciones).toLocaleString('es-ES'));
    for(const b of box.querySelectorAll('[data-period]')){const on=b.dataset.period===period;b.classList.toggle('selected',on);b.setAttribute('aria-checked',String(on));}
  };
  for(const b of box.querySelectorAll('[data-period]'))b.onclick=()=>show(b.dataset.period);
  show(box.querySelector('[data-period].selected')?.dataset.period||'semana');
}

// ================================================================
// BLOQUE · Admin principal y formulario de campaña
// Este bloque: resumen de todas las campañas y formulario para crearlas o editarlas.
// ================================================================
// Admin principal: resumen de campañas y sensor por campaña (solo consulta).
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// summary()
//
// ----------------------------------------------------------------
function summary(){
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // id: N, text: Text --> set()
  //
  // ----------------------------------------------------------------
  const set=(id,text)=>{const n=document.getElementById(id);if(n)n.textContent=text;};
  set('sum-campaigns',dashboard.campaigns.filter(c=>c.estado==='activa').length);
  set('sum-admins',dashboard.workers.filter(w=>w.rol==='admin_campana'&&Number(w.activo)).length);
  set('sum-orbs',dashboard.campaigns.reduce((n,c)=>n+Number(c.orbs_en_uso||0),0));
  table(document.querySelector('#campaigns-summary'),['Campaña','Admin','Operadores','Sensores en uso','Estado'],dashboard.campaigns.map(c=>({cells:[c.nombre,c.admin_nombre||'Sin admin',String(c.operadores),String(c.orbs_en_uso),statePill(c)]})));
  const host=document.querySelector('#orbs-by-campaign');if(!host||typeof AeriqDeviceTable==='undefined')return;
  // Una sola tabla con la campaña como columna: se filtra por campaña, estado, actividad y operador y se ordena por columna.
  orbsTable||=AeriqDeviceTable.mount(host,{columns:['nombre','campana','operador','actividad','ultima'],campaigns:true,
    // H14: acción rápida para avisar al responsable (el admin de la campaña del sensor).
    action:d=>{const to=window.AeriqNotices?.campaignAdmin(d.campana);if(!to)return null;const b=document.createElement('button');b.type='button';b.className='text-link';b.textContent='Avisar';b.title=`Escribir a ${to.nombre}, admin de ${d.campana}`;b.setAttribute('aria-label',`Avisar a ${to.nombre} sobre ${d.nombre}`);b.onclick=()=>window.AeriqNotices.compose(to.id,`Sensor ${d.nombre}`);return b;},
    empty:'Todavía no hay sensores registrados en la organización.'});
  orbsTable.set(dashboard.devices);
}
let orbsTable=null;
// H14: si los contactos de avisos llegan después que la tabla, se vuelve a pintar para mostrar «Avisar».
addEventListener('aeriq:contacts-ready',()=>{if(orbsTable&&dashboard.devices)orbsTable.set(dashboard.devices);});
// Formulario de campaña: «Crear campaña» o «Editar campaña: …» con su botón de cancelar.
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// c: Datos --> campaignMode()
//
// ----------------------------------------------------------------
function campaignMode(c){
  const title=document.querySelector('#campaign-form-title'),submit=document.querySelector('#campaign-submit'),cancel=document.querySelector('#campaign-cancel');
  if(!title)return;title.textContent=c?'Editar campaña: '+c.nombre:'Crear campaña';submit.textContent=c?'Editar campaña':'Crear campaña';cancel.hidden=!c;
}
// Un input oculto no se vacía con reset(): sin esto, «Crear campaña» tras editar sobrescribiría la editada.
document.querySelector('#campaign-form')?.addEventListener('reset',e=>{e.currentTarget.elements.id.value='';setTimeout(()=>campaignMode(null));});
document.querySelector('#campaign-cancel')?.addEventListener('click',()=>document.querySelector('#campaign-form').reset());
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// catalogs()
//
// ----------------------------------------------------------------
function catalogs(){
  // El servidor decide qué rol crea esta cuenta: admin de campaña u operador.
  const title=document.querySelector('#worker-title');if(title)title.textContent=can(me,'campanas.gestionar')?'Asignar admin de campaña':'Añadir operador';
  // T81: quién recibe el correo, según a quién se esté dando de alta.
  const note=document.querySelector('#worker-note');if(note)note.textContent=(can(me,'campanas.gestionar')?'El admin de campaña':'El operador')+' recibirá por correo una contraseña temporal única y tendrá que cambiarla en el primer acceso.';
  const link=document.querySelector('#workers-link');if(link&&can(me,'campanas.gestionar'))link.textContent='Admins de campaña';
  const list=document.querySelector('#zone-options');if(list)list.replaceChildren(...(dashboard.zones||[]).map(z=>new Option(z.nombre,z.nombre)));
  const zone=document.querySelector('#report-zone');
  if(zone){const value=zone.value;zone.replaceChildren(new Option('Todas las zonas',''),...(dashboard.zones||[]).map(z=>new Option(z.nombre,z.nombre)));zone.value=[...zone.options].some(o=>o.value===value)?value:'';}
}
// ----------------------------------------------------------------
//
// r: Fila --> originOf() --> Text
//
// ----------------------------------------------------------------
const originOf=r=>Number(r.simulado)?'Simulado':'Real';

// ================================================================
// BLOQUE · Gráfica y picos del informe
// Este bloque: dibuja en un canvas la evolución de cada magnitud con sus umbrales y marca los picos.
// ================================================================
// Gráfica de la evolución (T39): media de cada periodo sobre un eje de tiempo real (los huecos sin datos se ven),
// eje Y con la unidad y eje X con fechas u horas locales. Si el grupo comparte umbrales, sus líneas discontinuas.
// Los picos (T40) se marcan con un triángulo y su valor: rojo si llegan al umbral alto, ámbar si al medio.
// ----------------------------------------------------------------
//
// canvas: [ Datos ], series: [ Datos ], limits: [ Datos ], opts: Opciones --> drawChart() --> Text
//
// ----------------------------------------------------------------
function drawChart(canvas,series,limits,opts={}){
  const ctx=canvas.getContext?.('2d');if(!ctx||!series.length)return;
  const unit=opts.unit||'',group=opts.group||'day',peaks=opts.peaks||[],lines=opts.lines?.length?opts.lines:[{name:'Mediciones',series,color:'#0e6b5e',peaks}];
  const W=canvas.width,H=canvas.height,L=64,R=18,T=22,B=42;
  const plotted=lines.flatMap(line=>line.series),allPeaks=lines.flatMap(line=>line.peaks||[]);
  const values=plotted.flatMap(s=>[s.mean,s.max]);if(limits)values.push(limits.medium,limits.high);for(const p of allPeaks)values.push(p.valor);
  const min=Math.min(0,...values),top=Math.max(min+1,...values),max=top+(top-min)*.12;
  // ----------------------------------------------------------------
  //
  // d: Datos --> time() --> Text
  //
  // ----------------------------------------------------------------
  const time=d=>Date.parse(String(d).length<=10?d+'T00:00:00Z':String(d).replace(' ','T')+'Z');
  const t0=Math.min(...plotted.map(s=>time(s.date))),t1=Math.max(...plotted.map(s=>time(s.date)),...allPeaks.map(p=>time(p.capturada_en)));
  // ----------------------------------------------------------------
  //
  // t: R --> x() --> Datos
  //
  // ----------------------------------------------------------------
  const x=t=>L+(t1>t0?(t-t0)*(W-L-R)/(t1-t0):(W-L-R)/2),y=v=>H-B-(v-min)/(max-min)*(H-T-B);
  ctx.clearRect(0,0,W,H);ctx.font='12px sans-serif';ctx.lineWidth=1;
  // Rejilla y ejes.
  ctx.strokeStyle='#e3e8e6';for(let i=0;i<=4;i++){const v=min+(max-min)*i/4;ctx.beginPath();ctx.moveTo(L,y(v));ctx.lineTo(W-R,y(v));ctx.stroke();}
  ctx.strokeStyle='#8a8f8d';ctx.beginPath();ctx.moveTo(L,T);ctx.lineTo(L,H-B);ctx.lineTo(W-R,H-B);ctx.stroke();
  ctx.fillStyle='#3d4442';ctx.textAlign='right';ctx.textBaseline='middle';
  for(let i=0;i<=4;i++){const v=min+(max-min)*i/4;ctx.fillText(v.toFixed(v>=100?0:1),L-8,y(v));}
  // Unidad del eje Y (vertical) y del eje X.
  ctx.save();ctx.translate(14,(T+H-B)/2);ctx.rotate(-Math.PI/2);ctx.textAlign='center';ctx.font='bold 12px sans-serif';ctx.fillText(unit?`Valor (${unit})`:'Valor',0,0);ctx.restore();
  const sameDay=new Date(t0).toDateString()===new Date(t1).toDateString(),pad=n=>String(n).padStart(2,'0');
  // ----------------------------------------------------------------
  //
  // t: R --> label() --> Text
  //
  // ----------------------------------------------------------------
  const label=t=>{const d=new Date(t);const day=`${d.getDate()} ${['ene','feb','mar','abr','may','jun','jul','ago','sep','oct','nov','dic'][d.getMonth()]}`;
    return group==='hour'?(sameDay?`${pad(d.getHours())}:${pad(d.getMinutes())}`:`${day} ${pad(d.getHours())}:00`):day;};
  const ticks=t1>t0?Math.min(6,plotted.length):1;ctx.textBaseline='top';
  for(let i=0;i<ticks;i++){const t=ticks===1?t0:t0+(t1-t0)*i/(ticks-1);ctx.textAlign=i===0&&ticks>1?'left':i===ticks-1&&ticks>1?'right':'center';ctx.fillText(label(t),x(t),H-B+8);}
  ctx.textAlign='center';ctx.font='bold 12px sans-serif';ctx.fillText(group==='hour'?'Hora local':group==='week'?'Semana':'Día',(L+W-R)/2,H-16);ctx.font='12px sans-serif';
  if(limits)for(const [v,color,text] of [[limits.medium,'#b26a00','Umbral medio'],[limits.high,'#b3261e','Umbral alto']]){
    ctx.strokeStyle=color;ctx.fillStyle=color;ctx.setLineDash([6,4]);ctx.beginPath();ctx.moveTo(L,y(v));ctx.lineTo(W-R,y(v));ctx.stroke();ctx.setLineDash([]);
    ctx.textAlign='right';ctx.textBaseline='bottom';ctx.fillText(`${text} · ${v} ${unit}`,W-R,y(v)-2);
  }
  for(const line of lines){
    if(!line.series.length)continue;
    const gapLimit=group==='hour'?90*60000:group==='week'?10*86400000:36*3600000;
    ctx.strokeStyle=line.color;ctx.lineWidth=3;ctx.lineJoin='round';ctx.beginPath();
    line.series.forEach((s,i)=>{
      const current=time(s.date),previous=i?time(line.series[i-1].date):NaN;
      if(!i||current-previous>gapLimit)ctx.moveTo(x(current),y(s.mean));else ctx.lineTo(x(current),y(s.mean));
    });ctx.stroke();
    for(const s of line.series){
      const over=limits&&s.max>=limits.medium,px=x(time(s.date)),py=y(s.mean);
      ctx.fillStyle=line.color;ctx.beginPath();ctx.arc(px,py,over?4:3,0,Math.PI*2);ctx.fill();
      if(over){ctx.strokeStyle='#b3261e';ctx.lineWidth=2;ctx.beginPath();ctx.arc(px,py,6,0,Math.PI*2);ctx.stroke();}
    }
  }
  // Picos: triángulo en la hora exacta y con el valor de la lectura más alta del tramo.
  for(const p of allPeaks){
    const px=x(time(p.capturada_en)),py=y(p.valor),color=p.nivel==='alto'?'#b3261e':'#b26a00';
    ctx.fillStyle=color;ctx.strokeStyle='#fff';ctx.lineWidth=2;ctx.beginPath();ctx.moveTo(px,py-9);ctx.lineTo(px-7,py+4);ctx.lineTo(px+7,py+4);ctx.closePath();ctx.fill();ctx.stroke();
    ctx.textAlign='center';ctx.textBaseline='bottom';ctx.font='bold 12px sans-serif';ctx.fillText(`${p.valor}`,px,py-11);ctx.font='12px sans-serif';
  }
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// limits: [ Datos ], peaks: [ Datos ], lines: [ Text ] --> chartLegend() --> Elemento
//
// ----------------------------------------------------------------
function chartLegend(limits,peaks,lines=[]){
  const legend=el('div');legend.className='report-chart-legend';legend.setAttribute('aria-label','Leyenda de la gráfica');
  const entries=[];
  if(lines.length>1)for(const line of lines)entries.push(['series',line.name,line.color]);
  if(limits){
    entries.push(['line medium','Umbral moderado · '+limits.medium+' ppb']);
    entries.push(['line high','Umbral alto · '+limits.high+' ppb']);
  }
  entries.push(['dot','Punto con borde rojo: periodo con superación']);
  if(peaks.length)entries.push(['triangle','Pico · valor máximo del episodio']);
  for(const [kind,label,color] of entries){
    const item=el('span');item.className='report-chart-legend-item';
    const mark=el('i');mark.className='report-chart-mark '+kind;mark.setAttribute('aria-hidden','true');
    if(color)mark.style.setProperty('--legend-color',color);
    item.append(mark,el('span',label));legend.append(item);
  }
  return legend;
}

// ================================================================
// BLOQUE · Informe
// Este bloque: veredicto, cifras clave, lecturas descartadas y tablas del informe generado a partir de
// los filtros.
// ================================================================
// Aviso de picos (T40): solo aparece si los hay; dice la hora y el valor de cada uno.
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// peaks: [ Datos ] --> peakAlert() --> None | Elemento
//
// ----------------------------------------------------------------
function peakAlert(peaks){
  if(!peaks.length)return null;
  const box=el('div');box.className='report-peaks'+(peaks.some(p=>p.nivel==='alto')?' is-high':'');box.setAttribute('role','alert');
  const n=peaks.length;box.append(el('strong',`${n} ${n===1?'pico de ozono':'picos de ozono'} en el periodo`));
  // Resumen compacto: prioriza los valores más altos; la tabla conserva el detalle completo.
  const top=[...peaks].sort((a,b)=>b.valor-a.valor).slice(0,4);
  const list=el('ul');list.className='report-peaks-list';
  for(const p of top){
    const item=el('li');item.className='report-peak-item';
    item.append(el('time',AeriqDomain.when(p.capturada_en)),el('strong',`${p.valor} ${p.unidad}`),el('span',p.nivel));
    list.append(item);
  }
  box.append(list);
  if(peaks.length>top.length)box.append(el('small',`+ ${peaks.length-top.length} más · consulta la tabla de superaciones`));
  return box;
}
// Veredicto por franjas horarias (T41): cuatro fichas de color y un texto que destaca las buenas y las malas.
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// v: R --> verdictBlock() --> Elemento
//
// ----------------------------------------------------------------
function verdictBlock(v){
  const box=el('div');box.className='report-verdict';box.append(el('h4','Veredicto de calidad del aire por franja horaria'));
  const grid=el('div');grid.className='report-franjas';
  for(const f of v.franjas){const card=el('div');card.className='report-franja '+(f.calidad?'is-'+f.calidad:'is-empty');
    card.append(el('strong',f.calidad?f.calidad[0].toUpperCase()+f.calidad.slice(1):'Sin datos'),el('span',`${f.nombre} · ${f.horas}`),el('small',f.lecturas?`media ${Math.round(f.media)} ppb · ${f.lecturas} lecturas`:'sin lecturas'));grid.append(card);}
  const text=el('p',v.texto);text.className='report-verdict-text';box.append(grid,text);return box;
}
// Cabecera compacta con los filtros aplicados (el PDF tiene la suya en printReport).
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// report: Informe --> reportHeader() --> Elemento
//
// ----------------------------------------------------------------
function reportHeader(report){
  const info=report.info,p=reportPeriod(report),box=el('div');box.className='report-header';
  const top=el('div');top.className='report-header-top';
  const title=el('div');title.append(el('h3','Informe ambiental'),el('p',`${me.organization||''}${me.organization?' · ':''}generado el ${AeriqDomain.when(report.generated)}`));
  const count=el('div');count.className='report-count';count.append(el('strong',report.count),el('span',report.count===1?'lectura válida':'lecturas válidas'));
  top.append(title,count);box.append(top);
  const list=el('dl');
  for(const [k,v] of [['Magnitud',info.type],['Campaña',info.campaign],['Zona',info.zone],['Dispositivos',info.devices],['Periodo',`${p.from} – ${p.to}`],['Agrupación',info.group]]){const d=el('div');d.append(el('dt',k),el('dd',v));list.append(d);}
  box.append(list);return box;
}
// Cifras clave de una serie en fichas pequeñas.
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// stats: Estadisticas, unit: Text, thermal: Datos --> reportKpis() --> Elemento
//
// ----------------------------------------------------------------
function reportKpis(stats,unit,thermal){
  const row=el('div');row.className='report-kpis';const n=v=>Number(v).toLocaleString('es-ES',{maximumFractionDigits:2});
  for(const [k,v,alert] of [['Lecturas',stats.count],['Mínimo',`${n(stats.min)} ${unit}`],['Máximo',`${n(stats.max)} ${unit}`],['Media',`${n(stats.mean)} ${unit}`],['Superaciones',thermal?'—':stats.exceedances.length,!thermal&&stats.exceedances.length>0]]){
    const d=el('div');d.className='report-kpi'+(alert?' is-alert':'');d.append(el('strong',v),el('span',k));row.append(d);
  }
  return row;
}
let lastReport=null;
// HU35: lecturas descartadas (guardadas como no válidas). Se enseñan aparte y no cuentan en nada del informe.
// ----------------------------------------------------------------
//
// r: Fila --> discardReason() --> B
//
// ----------------------------------------------------------------
const discardReason=r=>r.motivo_descarte==='fuera_de_rango'
  ?`Fuera de rango (admitido: ${Number(r.valor_minimo)}–${Number(r.valor_maximo)} ${r.unidad})`
  :`Anómala (se aleja más de ${Number(r.salto_maximo)} ${r.unidad} de la media de las 5 anteriores)`;
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// rows: [ Fila ] --> discardedBlock() --> None | Elemento
//
// ----------------------------------------------------------------
function discardedBlock(rows){
  if(!rows?.length)return null;
  const box=el('section');box.className='report-block report-discarded';
  box.append(el('h3',`Mediciones descartadas · ${rows.length}`),el('p','Se guardan como no válidas para dejar constancia. No salen en el mapa, en este informe, en el historial ni en el CSV.'));
  reportTable(box,'Ver mediciones descartadas',['Fecha','Sensor','Valor','Motivo','Origen'],rows.map(r=>({cells:[AeriqDomain.when(r.capturada_en,{seconds:true}),r.dispositivo,`${r.valor} ${r.unidad}`,discardReason(r),originOf(r)]})));
  return box;
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// rows: [ Fila ], group: Datos, info: Datos, discarded: Datos --> renderReport() --> Datos
//
// ----------------------------------------------------------------
function renderReport(rows,group,info,discarded=[]){
  const host=document.querySelector('#report-results');host.replaceChildren();
  const autoGrouping=group==='auto'||!group;
  if(autoGrouping)group=AeriqDomain.autoGroup(rows);
  if(info)info.group={hour:'Horas',day:'Días',week:'Semanas'}[group];
  lastReport={info,count:rows.length,generated:new Date().toISOString().slice(0,16).replace('T',' '),sets:[]};
  // Una gráfica por unidad: real/simulado y cada sensor comparten el eje temporal,
  // pero cada dispositivo conserva su propia serie y color.
  const sets=new Map();for(const r of rows){const key=r.unidad;if(!sets.has(key))sets.set(key,[]);sets.get(key).push(r);}
  for(const [unitKey,set] of sets){
    const name=unitKey==='°C'?'Temperatura · °C':'Ozono · ppb';
    const thermal=set[0].unidad==='°C',hasSimulated=set.some(r=>Boolean(Number(r.simulado))),hasReal=set.some(r=>!Number(r.simulado));
    const simulated=hasSimulated&&!hasReal,badgeText=simulated?'Dato simulado':hasReal&&hasSimulated?'Datos reales y simulados':'Dato real';
    const stats=AeriqDomain.statistics(set,group),verdict=thermal?null:AeriqDomain.verdict(set);
    const palette=['#0e6b5e','#385f9d','#9a5c9e','#b26a00','#16869a','#a64343','#647a32','#59636f'];
    const devices=[...new Map(set.map(r=>[String(r.dispositivo_id??r.dispositivo),r.dispositivo||'Sensor']))];
    const dates=set.map(r=>Date.parse(String(r.capturada_en).replace(' ','T')+'Z')).filter(Number.isFinite);
    const span=dates.length?Math.max(...dates)-Math.min(...dates):0;
    // Con el grupo automático, compara la evolución intradía si el periodo es corto:
    // así un sensor con todas sus lecturas en un día no queda reducido a un único promedio diario.
    const chartGroup=autoGrouping&&devices.length>1&&group==='day'&&span<=7*86400000?'hour':group;
    const lines=devices.map(([deviceId,name],index)=>{
      const deviceRows=set.filter(r=>String(r.dispositivo_id??r.dispositivo)===deviceId);
      return {name,series:AeriqDomain.statistics(deviceRows,chartGroup).series,color:palette[index%palette.length],peaks:thermal?[]:AeriqDomain.peaks(deviceRows)};
    });
    const peaks=thermal?[]:lines.flatMap(line=>line.peaks);
    const model={name,set,thermal,simulated,hasSimulated,hasReal,badgeText,stats,limits:null,canvas:null,peaks,verdict,group};lastReport.sets.push(model);
    const block=el('section');block.className='report-block';host.append(block);
    const head=el('h3',name+' · '+(lines.length===1?'1 sensor':`${lines.length} sensores`)+' ');const badge=el('span',badgeText);badge.className='report-badge'+(hasSimulated?' is-simulated':'');head.append(badge);block.append(head);
    if(hasSimulated){const warn=el('p',hasReal?'Incluye lecturas simuladas, identificadas por sensor y en las tablas.':'Datos simulados: no representan mediciones reales.');warn.className='report-simulated';block.append(warn);}
    block.append(reportKpis(stats,set[0].unidad,thermal));
    const alert=peakAlert(peaks);if(alert)block.append(alert);
    const limits=thermal?null:AeriqDomain.sharedThresholds(set);
    const canvas=el('canvas');canvas.width=900;canvas.height=240;canvas.style.width='100%';canvas.setAttribute('role','img');
    canvas.setAttribute('aria-label','Evolución de valores medios'+(limits?` con umbral medio ${limits.medium} y alto ${limits.high}`:'')+'; datos disponibles en la tabla siguiente');
    const chartSeries=lines.length>1?lines.flatMap(line=>line.series):stats.series;
    block.append(canvas);drawChart(canvas,chartSeries,limits,{unit:set[0].unidad,group:chartGroup,peaks,lines});model.limits=limits;model.canvas=canvas;model.lines=lines;model.chartGroup=chartGroup;
    if(!thermal)block.append(chartLegend(limits,peaks,lines));
    if(chartGroup!==group)block.append(el('p','Para comparar los sensores, la gráfica muestra medias por hora. Los indicadores y las tablas mantienen la agrupación por días.'));
    if(verdict)block.append(verdictBlock(verdict));
    reportTable(block,'Evolución temporal',['Periodo','Mínimo','Máximo','Media'],stats.series.map(s=>({cells:[AeriqDomain.when(s.date,{hour:group==='hour'}),s.min,s.max,s.mean.toFixed(2)]})));
    block.append(el('p',thermal?'Temperatura del módulo en °C. No se aplican los umbrales de ozono.':`${stats.exceedances.length} lecturas alcanzan o superan el umbral medio de su campaña.`));
    if(stats.exceedances.length)reportTable(block,'Superaciones de umbral',['Fecha del suceso','Origen','Valor','Unidad','Umbral medio','Umbral alto','Nivel'],stats.exceedances.map(r=>({cells:[AeriqDomain.when(r.capturada_en,{seconds:true}),originOf(r),r.valor,r.unidad,r.umbral_medio,r.umbral_alto,levelOf(r)]})));
    reportTable(block,'Todas las mediciones',['Fecha','Sensor','Zona','Valor','Unidad','Nivel','Origen','Coordenadas'],set.map(r=>({cells:[AeriqDomain.when(r.capturada_en,{seconds:true}),r.dispositivo,r.zona,r.valor,r.unidad,thermal?'—':levelOf(r),originOf(r),r.latitud===null?'Sin ubicación':Number(r.latitud).toFixed(5)+', '+Number(r.longitud).toFixed(5)]})));
  }
  if(info)host.prepend(reportHeader(lastReport));
  lastReport.discarded=discarded||[];
  const lost=discardedBlock(discarded);if(lost)host.append(lost);
}
// Textos legibles de los filtros elegidos, para la cabecera del informe.
// ----------------------------------------------------------------
//
// f: R, filters: Opciones, group: Datos --> reportInfo() --> Text
//
// ----------------------------------------------------------------
function reportInfo(f,filters,group){
  // ----------------------------------------------------------------
  //
  // name: Text --> text() --> Datos
  //
  // ----------------------------------------------------------------
  const text=name=>{const s=f.elements.namedItem(name);return s.selectedOptions?.[0]?.textContent||'';};
  const devices=[...f.querySelectorAll('#report-device input:checked')].map(i=>i.closest('label').textContent.trim());
  return {type:text('type'),campaign:filters.campaign?text('campaign'):'Todas las autorizadas',zone:filters.zone||'Todas las zonas',devices:devices.length?devices.join(', '):'Todos',
    period:`${filters.from||'desde el inicio'} — ${filters.to||'hasta hoy'}`,group:{auto:'Automática',hour:'Horas',week:'Semanas'}[group]||'Días',from:filters.from||'',to:filters.to||'',campaignSet:Boolean(filters.campaign),zoneSet:Boolean(filters.zone)};
}
// Periodo legible: el del filtro o, si falta un extremo, el de los propios datos.
// ----------------------------------------------------------------
//
// report: Informe --> reportPeriod() --> Datos
//
// ----------------------------------------------------------------
function reportPeriod(report){
  const all=report.sets.flatMap(s=>s.set.map(r=>String(r.capturada_en).slice(0,10))).sort();
  const from=report.info.from||all[0]||'',to=report.info.to||all.at(-1)||'';
  return {from:AeriqDomain.when(from,{hour:false}),to:AeriqDomain.when(to,{hour:false}),fromData:!report.info.from,toData:!report.info.to};
}
// ----------------------------------------------------------------
//
// report: Informe --> reportDescription() --> Text
//
// ----------------------------------------------------------------
function reportDescription(report){
  const i=report.info,p=reportPeriod(report),simulated=report.sets.some(s=>s.hasSimulated??s.simulated),real=report.sets.some(s=>s.hasReal??!s.simulated);
  const what=i.type.split(' · ')[0].replace(/\s*\(.*\)$/,'').toLowerCase();
  return `Este informe recoge las mediciones válidas de ${what} registradas por los dispositivos AERIQ `+
    `${i.campaignSet?`de la campaña «${i.campaign}»`:'de todas las campañas autorizadas'}`+
    `${i.zoneSet?` en la zona «${i.zone}»`:' en todas las zonas'}`+
    `${i.devices!=='Todos'?` (dispositivos: ${i.devices})`:''}, entre el ${p.from} y el ${p.to}, agrupadas por ${i.group.toLowerCase()}. `+
    `Incluye ${report.count} ${report.count===1?"lectura válida":"lecturas válidas"}. Las lecturas no válidas se descartan antes de calcular mínimos, máximos y medias, y `+
    `las superaciones se evalúan respecto a los umbrales de ozono definidos para cada campaña. `+
    (simulated&&real?'Los datos reales y simulados se distinguen en la leyenda y en las tablas.':simulated?'Todos los datos de este informe son simulados y no representan mediciones reales.':'Todos los datos de este informe proceden de mediciones reales.');
}
const PRINT_CSS=`@page{size:A4;margin:16mm 14mm}*{box-sizing:border-box}
body{margin:0;font:10pt/1.45 "Segoe UI",Roboto,Arial,sans-serif;color:#1d2522;-webkit-print-color-adjust:exact;print-color-adjust:exact}
.cover{display:flex;justify-content:space-between;align-items:flex-end;border-bottom:3px solid #0e6b5e;padding-bottom:10px;margin-bottom:16px}
.cover img{height:34px}.cover .org{text-align:right;color:#56635e;font-size:9pt}
h1{font-size:22pt;margin:0 0 4px;color:#0e3d36}.subtitle{margin:0 0 14px;color:#56635e;font-size:11pt}
.desc{background:#f2f7f5;border-left:4px solid #0e6b5e;padding:10px 14px;margin:0 0 16px;text-align:justify}
.filters{display:grid;grid-template-columns:repeat(3,1fr);gap:0;border:1px solid #d5ddda;border-radius:6px;margin-bottom:20px;overflow:hidden}
.filters div{padding:7px 10px;border-right:1px solid #d5ddda;border-bottom:1px solid #d5ddda}.filters div:nth-child(3n){border-right:0}
.filters dt{font-size:7pt;font-weight:700;letter-spacing:.08em;text-transform:uppercase;color:#6b7a74}.filters dd{margin:2px 0 0;font-weight:600}
section{break-before:page}section.first{break-before:auto}
h2{font-size:14pt;margin:0 0 8px;color:#0e3d36;display:flex;align-items:center;gap:10px}
.badge{font-size:8pt;font-weight:700;padding:3px 8px;border-radius:10px;background:#e3f1ec;color:#0e6b5e}.badge.sim{background:#fff1cc;color:#7a4b00;border:1px solid #e0b450}
.simwarn{background:#fff7e0;border:1px solid #e0b450;color:#7a4b00;padding:6px 10px;border-radius:6px;font-weight:600;margin:0 0 10px}
.kpis{display:grid;grid-template-columns:repeat(5,1fr);gap:8px;margin:0 0 12px}.kpi{border:1px solid #d5ddda;border-radius:6px;padding:8px;text-align:center}
.kpi b{display:block;font-size:15pt;color:#0e3d36}.kpi small{font-size:7.5pt;color:#6b7a74;text-transform:uppercase;letter-spacing:.06em}.kpi.alert b{color:#b3261e}
figure{margin:0 0 6px;break-inside:avoid}figure img{width:100%;border:1px solid #e3e8e6;border-radius:6px}figcaption{font-size:8pt;color:#6b7a74;margin-top:4px}
.chart-legend{display:flex;flex-wrap:wrap;gap:5px 12px;margin:4px 0 10px;font-size:8pt;color:#56635e}.chart-legend span{display:inline-flex;align-items:center;gap:5px}.chart-legend i{width:14px;height:3px;border-radius:2px}
h3{font-size:11pt;margin:16px 0 6px;color:#0e3d36}
table{width:100%;border-collapse:collapse;font-size:8.5pt}thead{display:table-header-group}tr{break-inside:avoid}
th{background:#0e6b5e;color:#fff;text-align:left;padding:5px 7px;font-weight:600}td{padding:4px 7px;border-bottom:1px solid #e3e8e6}tbody tr:nth-child(even) td{background:#f7faf9}
td.alto{color:#b3261e;font-weight:700}td.moderado{color:#b26a00;font-weight:700}td.buena{color:#0e6b5e;font-weight:700}td.sim{color:#7a4b00;font-weight:700}
.peaks{border:1px solid #e0b450;background:#fffaf0;color:#7a4b00;border-radius:6px;padding:7px 10px;margin:0 0 8px}.peaks.high{border-color:#efc2be;background:#fff5f4;color:#8c1d18}.peaks ul{display:flex;flex-wrap:wrap;gap:4px;margin:6px 0;padding:0;list-style:none}.peaks li{display:inline-flex;gap:6px;align-items:center;padding:3px 7px;border-radius:999px;background:#fff;font-size:8pt;white-space:nowrap}.peaks li b{font-weight:700}.peaks small{font-size:7.5pt;opacity:.8}
.note{font-size:8pt;color:#6b7a74}.footer{margin-top:24px;padding-top:8px;border-top:1px solid #d5ddda;font-size:8pt;color:#6b7a74}`;
const ANNEX_MAX=500;

// ================================================================
// BLOQUE · Exportar el informe
// Este bloque: documento imprimible (PDF) y CSV del informe ya generado.
// ================================================================
// Documento de informe independiente en un iframe oculto: se imprime solo el informe, sin la página del portal.
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM), navega a otra página
// printReport() --> Datos
//
// ----------------------------------------------------------------
function printReport(){
  const report=lastReport;if(!report)return;
  const frame=document.createElement('iframe');frame.setAttribute('aria-hidden','true');frame.tabIndex=-1;
  Object.assign(frame.style,{position:'fixed',right:'0',bottom:'0',width:'0',height:'0',border:'0',visibility:'hidden'});document.body.append(frame);
  const doc=frame.contentDocument,title='Informe ambiental AERIQ',file='AERIQ-informe-'+report.generated.slice(0,10);
  doc.open();doc.write('<!doctype html><html lang="es"><head><meta charset="utf-8"><title></title><style></style></head><body></body></html>');doc.close();
  doc.title=file;doc.querySelector('style').textContent=PRINT_CSS;
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // tag: Text, props: [ Datos ], kids: [ [ Datos ] ] --> h() --> Datos
  //
  // ----------------------------------------------------------------
  const h=(tag,props={},...kids)=>{const n=doc.createElement(tag);for(const [k,v] of Object.entries(props))if(v!==undefined&&v!==null)(k==='class'?n.className=v:n.setAttribute(k,v));for(const k of kids)n.append(k instanceof doc.defaultView.Node?k:String(k??'—'));return n;};
  // ----------------------------------------------------------------
  //
  // headers: [ Text ], rows: [ Fila ], cls: Text --> tableOf() --> [ Datos ]
  //
  // ----------------------------------------------------------------
  const tableOf=(headers,rows,cls)=>h('table',{},h('thead',{},h('tr',{},...headers.map(x=>h('th',{},x)))),h('tbody',{},...rows.map(r=>h('tr',{},...r.map((c,i)=>h('td',{class:cls?.(c,i)},c))))));
  const p=reportPeriod(report),i=report.info,body=doc.body;
  const logo=h('img',{src:new URL('assets/aeriq_logo.png',location.href).href,alt:'AERIQ'});
  body.append(h('div',{class:'cover'},logo,h('div',{class:'org'},me.organization||'',h('br'),`Generado el ${AeriqDomain.when(report.generated)}`)));
  body.append(h('h1',{},title),h('p',{class:'subtitle'},`${i.type} · ${i.campaignSet?i.campaign:'Todas las campañas'} · del ${p.from} al ${p.to}`));
  body.append(h('p',{class:'desc'},reportDescription(report)));
  const filters=h('dl',{class:'filters'});
  for(const [k,v] of [['Magnitud',i.type],['Campaña',i.campaign],['Zona',i.zone],['Dispositivos',i.devices],['Desde',p.from+(p.fromData?' · según los datos':'')],['Hasta',p.to+(p.toData?' · según los datos':'')],['Agrupación',i.group],['Lecturas válidas',report.count],['Series',report.sets.map(s=>s.name).join(' / ')]])filters.append(h('div',{},h('dt',{},k),h('dd',{},v)));
  body.append(filters);
  report.sets.forEach((s,n)=>{
    const st=s.stats,unit=s.set[0].unidad,sec=h('section',{class:n?'':'first'});body.append(sec);
    sec.append(h('h2',{},s.name+' · '+(s.lines?.length===1?'1 sensor':`${s.lines?.length||1} sensores`),h('span',{class:'badge'+(s.hasSimulated?' sim':'')},s.badgeText|| (s.simulated?'Dato simulado':'Dato real'))));
    if(s.hasSimulated||s.simulated)sec.append(h('p',{class:'simwarn'},s.hasReal?'Incluye lecturas simuladas, identificadas por sensor y en las tablas.':'Datos simulados: no representan mediciones reales y no deben usarse como evidencia ambiental.'));
    const kpis=h('div',{class:'kpis'});
    for(const [k,v,alert] of [['Lecturas',st.count],['Mínimo',`${st.min} ${unit}`],['Máximo',`${st.max} ${unit}`],['Media',`${st.mean.toLocaleString('es-ES',{maximumFractionDigits:2})} ${unit}`],['Superaciones',s.thermal?'—':st.exceedances.length,!s.thermal&&st.exceedances.length]])kpis.append(h('div',{class:'kpi'+(alert?' alert':'')},h('b',{},v),h('small',{},k)));
    sec.append(kpis);
    let src=null;try{src=s.canvas?.toDataURL('image/png');}catch{src=null;}
    let chartCaption=s.thermal?'Media por periodo (°C). No se aplican umbrales de ozono.':s.limits?`Leyenda: líneas discontinuas = umbrales moderado (${s.limits.medium} ${unit}) y alto (${s.limits.high} ${unit}); punto rojo = periodo con alguna lectura sobre el umbral;${s.peaks?.length?' triángulo = pico (máximo del episodio).':''}`:'Media por periodo. Umbrales distintos según campaña; las superaciones se identifican en la tabla.';
    if(s.chartGroup!==s.group)chartCaption+=' Gráfica por horas para comparar sensores; indicadores y tablas agrupados por días.';
    if(src&&src.startsWith('data:image'))sec.append(h('figure',{},h('img',{src,alt:'Evolución de valores medios'}),h('figcaption',{},chartCaption)));
    if(s.lines?.length>1){const legend=h('div',{class:'chart-legend'});for(const line of s.lines)legend.append(h('span',{},h('i',{style:`background:${line.color}`}),line.name));sec.append(legend);}
    if(s.peaks?.length){const box=h('div',{class:'peaks'+(s.peaks.some(p=>p.nivel==='alto')?' high':'')},h('b',{},`${s.peaks.length} ${s.peaks.length===1?'pico de ozono':'picos de ozono'} en el periodo`));
      const top=[...s.peaks].sort((a,b)=>b.valor-a.valor).slice(0,4),ul=h('ul');for(const p of top)ul.append(h('li',{},AeriqDomain.when(p.capturada_en),h('b',{},`${p.valor} ${p.unidad}`),p.nivel));box.append(ul);
      if(s.peaks.length>top.length)box.append(h('small',{},`+ ${s.peaks.length-top.length} más; detalle en la tabla de superaciones.`));sec.append(box);}
    if(s.verdict){sec.append(h('h3',{},'Veredicto por franja horaria'),tableOf(['Franja','Horas','Lecturas',`Media (${unit})`,'Calidad'],s.verdict.franjas.map(f=>[f.nombre,f.horas,f.lecturas,f.media===null?'—':f.media.toFixed(1),f.calidad||'Sin datos']),(c,col)=>col===4?({buena:'buena',regular:'moderado',mala:'alto'})[c]:undefined),h('p',{class:'desc'},s.verdict.texto));}
    sec.append(h('h3',{},'Evolución temporal'),tableOf(['Periodo',`Mínimo (${unit})`,`Máximo (${unit})`,`Media (${unit})`],st.series.map(x=>[AeriqDomain.when(x.date,{hour:s.group==='hour'}),x.min,x.max,x.mean.toFixed(2)])));
    if(!s.thermal){
      sec.append(h('h3',{},'Superaciones de umbral'));
      if(st.exceedances.length)sec.append(tableOf(['Fecha','Sensor','Origen','Valor','Umbral medio','Umbral alto','Nivel'],st.exceedances.map(r=>[AeriqDomain.when(r.capturada_en,{seconds:true}),r.dispositivo,s.simulated?'Simulado':'Real',`${r.valor} ${r.unidad}`,r.umbral_medio,r.umbral_alto,levelOf(r)]),(c,col)=>col===6?String(c):col===2&&c==='Simulado'?'sim':undefined));
      else sec.append(h('p',{class:'note'},'Ninguna lectura alcanza el umbral medio de su campaña en este periodo.'));
    }
    sec.append(h('h3',{},'Anexo: lecturas'));
    // Tabla normal, no desplegable: en el PDF un bloque plegado no se imprime, y el anexo debe verse entero.
    const rows=s.set.slice(0,ANNEX_MAX).map(r=>[AeriqDomain.when(r.capturada_en,{seconds:true}),r.dispositivo,`${r.campana} / ${r.zona}`,`${r.valor} ${r.unidad}`,s.thermal?'—':levelOf(r),s.simulated?'Simulado':'Real']);
    sec.append(tableOf(['Fecha','Sensor','Campaña / zona','Valor','Nivel','Origen'],rows));
    if(s.set.length>ANNEX_MAX)sec.append(h('p',{class:'note'},`Se muestran las primeras ${ANNEX_MAX} de ${s.set.length} lecturas. El listado completo está en «Descargar CSV».`));
  });
  if(report.discarded?.length){const sec=h('section',{});body.append(sec);sec.append(h('h2',{},`Mediciones descartadas · ${report.discarded.length}`),h('p',{class:'note'},'Guardadas como no válidas: no se usan en ningún cálculo de este informe.'),
    tableOf(['Fecha','Sensor','Valor','Motivo','Origen'],report.discarded.map(r=>[AeriqDomain.when(r.capturada_en,{seconds:true}),r.dispositivo,`${r.valor} ${r.unidad}`,discardReason(r),originOf(r)])));}
  body.append(h('p',{class:'footer'},'AERIQ · Código Norte. Ozono en ppb y temperatura en °C. Solo se incluyen lecturas válidas autorizadas para esta cuenta; los datos simulados se identifican como tales.'));
  const win=frame.contentWindow,cleanup=()=>setTimeout(()=>frame.remove(),1000);
  const ready=logo.complete?Promise.resolve():new Promise(r=>{logo.onload=logo.onerror=r;setTimeout(r,2000);});
  const old=document.title;
  ready.then(()=>{document.title=file;win.addEventListener('afterprint',()=>{document.title=old;cleanup();},{once:true});win.focus();win.print();setTimeout(()=>{document.title=old;},5000);});
}
document.querySelector('#report-form').onsubmit=async e=>{e.preventDefault();const f=e.currentTarget,b=f.querySelector('button');b.disabled=true;currentRows=[];document.querySelector('#export-report').disabled=true;document.querySelector('#print-report').disabled=true;document.querySelector('#report-results').replaceChildren();
  try{const filters=payload(f);filters.devices=[...f.querySelectorAll('#report-device input:checked')].map(i=>i.value).join(',');delete filters.device;const group=filters.group;delete filters.group;lastFilters=filters;const result=await Aeriq.consultar_panel('lecturas',filters);currentRows=result.readings;renderReport(currentRows,group,reportInfo(f,filters,group),result.discarded||[]);document.querySelector('#report-summary').textContent=`${currentRows.length} lecturas válidas autorizadas.`;document.querySelector('#export-report').disabled=!currentRows.length;document.querySelector('#print-report').disabled=!currentRows.length;}
  catch(error){aeriqStatus(document.querySelector('#report-summary'),error.message,'error');}finally{b.disabled=false;}
};
// Con un informe ya generado, cambiar el periodo o la agrupación lo vuelve a calcular (la gráfica se actualiza sola).
document.querySelector('#report-form').addEventListener('change',e=>{if(lastReport&&['from','to','group'].includes(e.target.name)&&e.currentTarget.checkValidity())e.currentTarget.requestSubmit();});
// PDF sin librerías: printReport() maqueta el informe aparte y el navegador ofrece «Guardar como PDF».
document.querySelector('#print-report').onclick=printReport;
// El CSV se vuelve a pedir con export=1: el servidor comprueba el permiso datos.exportar.
document.querySelector('#export-report').onclick=async e=>{const b=e.currentTarget;b.disabled=true;let rows;try{rows=(await Aeriq.consultar_panel('lecturas',{...lastFilters,export:1})).readings;}catch(error){document.querySelector('#report-summary').textContent=error.message;return;}finally{b.disabled=false;}const url=URL.createObjectURL(new Blob([AeriqDomain.csv(rows)],{type:'text/csv;charset=utf-8'}));const a=el('a');a.href=url;a.download='AERIQ-mediciones.csv';a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);};
// Solicitudes: bandeja. Lista a la izquierda (filtro por estado y buscador) y ficha completa a la derecha.
const REQ_PILL={pendiente:'pill-soon',en_revision:'pill-info',respondida:'pill-on',cerrada:'pill-off'};
const REQ_HELP={pendiente:'Ha llegado y nadie la ha mirado todavía.',en_revision:'La estáis estudiando (presupuesto, disponibilidad…).',respondida:'Ya habéis contestado y esperáis respuesta del cliente.',cerrada:'Terminada: aceptada y convertida en campaña, o descartada.'};
// keep: solicitudes cambiadas aquí; siguen en la lista hasta que cambias de filtro o de búsqueda.
const req={list:[],states:[],filter:'pendiente',q:'',keep:new Set(),sel:null,note:''};

// ================================================================
// BLOQUE · Solicitudes
// Este bloque: bandeja de solicitudes, contador del menú, cambios de estado, ficha y chat con el
// solicitante.
// ================================================================
// Fechas del servidor en UTC → hora local, sin la etiqueta UTC.
// ----------------------------------------------------------------
//
// s: Text, hour: Datos --> when() --> Datos
//
// Formatea una fecha como hora local relativa al día actual.
//
// ----------------------------------------------------------------
const when=(s,hour)=>AeriqDomain.when(s,{hour:Boolean(hour)});
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// href: Text, text: Text --> link() --> Elemento
//
// ----------------------------------------------------------------
const link=(href,text)=>{const a=el('a',text);a.href=href;return a;};
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// r: Fila --> reqPill() --> Elemento
//
// ----------------------------------------------------------------
const reqPill=r=>{const p=el('span',r.estado_nombre);p.className='pill '+(REQ_PILL[r.estado]||'pill-off');return p;};
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// n: N --> requestsBadge()
//
// ----------------------------------------------------------------
// Contador rojo del menú «Solicitudes», como el de «Mensajes»: solicitudes pendientes (nadie las ha mirado).
function requestsBadge(n){const b=document.getElementById('requests-badge');if(!b)return;b.hidden=!n;b.textContent=n;b.setAttribute('aria-label',`${n} ${n===1?'solicitud pendiente':'solicitudes pendientes'}`);}
// ----------------------------------------------------------------
//
// # effects: accede a la red
// watchRequests()
//
// ----------------------------------------------------------------
// Cada minuto se mira si ha llegado alguna; si cambia el número se recarga la bandeja.
function watchRequests(){setInterval(async()=>{if(document.hidden)return;try{const {pending}=await Aeriq.portal('request-pending');
  if(pending!==reqAttention())await commercial();}catch{}},60000);}
// ----------------------------------------------------------------
//
// reqAttention() --> B
//
// ----------------------------------------------------------------
// Solicitudes que piden atención: pendientes o con mensajes nuevos del solicitante.
function reqAttention(){return req.list.filter(r=>r.estado==='pendiente'||r.sin_leer>0).length;}
// Estado de la lectura del buzón: las respuestas por correo de los solicitantes entran solas en el chat.
const INBOX_WHY={otro_remitente:'de otra dirección',sin_solicitud:'de solicitudes que no existen',sin_numero:'sin número de solicitud',vacio:'sin texto nuevo',error:'con errores'};
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// b: Datos --> inboxStatus()
//
// ----------------------------------------------------------------
function inboxStatus(b){
  const out=document.getElementById('inbox-status');if(!out||!b)return;
  if(!b.ok){out.textContent='Las respuestas por correo no se están leyendo: '+(b.error||'el buzón no responde.');out.className='inbox-status is-error';return;}
  const skip=Object.entries(b.ignorados||{}).filter(([k])=>INBOX_WHY[k]).map(([k,n])=>`${n} ${INBOX_WHY[k]}`);
  out.textContent=`Correo de ${b.cuenta} revisado ${b.revisado_en?'el '+when(b.revisado_en,true):''} · ${b.nuevos?b.nuevos+' respuesta'+(b.nuevos>1?'s':'')+' nueva'+(b.nuevos>1?'s':''):'nada nuevo'}${skip.length?' · ignorados: '+skip.join(', '):''}`;
  out.className='inbox-status';
}
document.getElementById('inbox-check')?.addEventListener('click',async e=>{const b=e.currentTarget;b.disabled=true;const out=document.getElementById('inbox-status');if(out)out.textContent='Revisando el correo…';
  try{const s=await Aeriq.portal('request-inbox',{});await commercial();inboxStatus(s);}catch(err){if(out){out.textContent=err.message;out.className='inbox-status is-error';}}finally{b.disabled=false;}});
// ----------------------------------------------------------------
//
// # effects: accede a la red
// commercial()
//
// ----------------------------------------------------------------
async function commercial(){
  const {requests,states=[],buzon}=await Aeriq.consultar_panel('solicitudes');req.list=requests;req.states=states;
  renderRequests();inboxStatus(buzon);
}
// ----------------------------------------------------------------
//
// r: Fila --> reqMatches() --> B
//
// ----------------------------------------------------------------
function reqMatches(r){
  const q=req.q.trim().toLowerCase().replace(/^#/,'');
  return (!req.filter||r.estado===req.filter||req.keep.has(r.id))&&(!q||String(r.id)===q||[r.entidad,r.email,r.contacto,r.municipio].some(v=>String(v||'').toLowerCase().includes(q)));
}
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// renderRequests()
//
// ----------------------------------------------------------------
function renderRequests(){
  const pending=document.getElementById('sum-requests');if(pending)pending.textContent=req.list.filter(r=>r.estado==='pendiente').length;
  requestsBadge(reqAttention());
  const tabs=document.querySelector('#requests-filter'),host=document.querySelector('#requests-list');if(!host)return;
  tabs.replaceChildren();
  for(const s of [...req.states,{codigo:'',nombre:'Todas'}]){
    const n=s.codigo?req.list.filter(r=>r.estado===s.codigo).length:req.list.length;
    const b=el('button');b.type='button';b.append(s.nombre+' ',el('b',String(n)));b.className=req.filter===s.codigo?'selected':'';b.setAttribute('aria-pressed',String(req.filter===s.codigo));
    if(REQ_HELP[s.codigo])b.title=REQ_HELP[s.codigo];b.onclick=()=>{req.filter=s.codigo;req.keep.clear();renderRequests();};tabs.append(b);
  }
  const shown=req.list.filter(reqMatches);
  if(!shown.some(r=>r.id===req.sel))req.sel=shown[0]?.id??null;
  host.replaceChildren();
  for(const r of shown){
    const row=el('button');row.type='button';row.className='inbox-row'+(r.id===req.sel?' selected':'');row.setAttribute('aria-current',String(r.id===req.sel));
    const bottom=el('span');bottom.className='inbox-row-top';bottom.append(el('small',when(r.recibida_en)),reqPill(r));
    if(r.sin_leer>0){const dot=el('span',`${r.sin_leer} nuevo${r.sin_leer>1?'s':''}`);dot.className='inbox-new';bottom.insertBefore(dot,bottom.lastChild);row.classList.add('has-new');}
    row.title=r.entidad;row.append(el('strong',`#${r.id} · ${r.entidad}`),bottom);row.onclick=()=>{req.sel=r.id;req.note='';renderRequests();};host.append(row);
  }
  if(!shown.length)host.append(el('p',req.list.length?'No hay solicitudes con este filtro.':'Todavía no hay solicitudes.'));
  renderRequestDetail(req.list.find(r=>r.id===req.sel));
}
// Las solicitudes solo avanzan (T38); una cerrada se recupera con «Reabrir». El servidor avisa por correo (T37).
// ----------------------------------------------------------------
//
// # effects: accede a la red
// r: Fila, code: Text, reopen: Datos --> setRequestState()
//
// ----------------------------------------------------------------
async function setRequestState(r,code,reopen=false){
  try{const res=await Aeriq.portal(reopen?'request-reopen':'request-status',reopen?{id:r.id}:{id:r.id,status:code});
    const name=res.estado_nombre||req.states.find(s=>s.codigo===code)?.nombre||code;
    Object.assign(r,{estado:res.estado||code,estado_nombre:name});
    if(res.changed!==false)(r.historial||=[]).push({estado_nombre:name,reapertura:reopen,cambiado_en:new Date().toISOString().slice(0,19).replace('T',' '),usuario:[me.name,me.last].filter(Boolean).join(' ')});
    req.keep.add(r.id);req.note=res.mailed===false?res.message:'';req.noteTone='warn';}
  catch(e){req.note='';aeriqStatus(portalFeedback,e.message,'error');}
  renderRequests();
}
// ----------------------------------------------------------------
//
// # effects: accede a la red, modifica la página (DOM)
// r: Fila --> renderRequestDetail()
//
// ----------------------------------------------------------------
function renderRequestDetail(r){
  const host=document.querySelector('#request-detail');host.replaceChildren();
  if(!r){host.append(el('p','Elige una solicitud de la lista.'));return;}
  // Cabecera: quién, cuándo y responder.
  const head=el('header');head.className='request-detail-head';
  const who=el('div');const h=el('h3',r.entidad);h.append(' ',reqPill(r));who.append(h,el('small',`Solicitud #${r.id} · recibida el ${when(r.recibida_en,true)}`));
  head.append(who);host.append(head);
  // Pasos del estado: el actual marcado; solo se puede pulsar un paso posterior (no se retrocede). Botón principal = siguiente paso.
  const steps=el('ol');steps.className='request-steps';steps.setAttribute('aria-label','Estado de la solicitud');
  const at=req.states.findIndex(s=>s.codigo===r.estado);
  req.states.forEach((s,i)=>{const li=el('li');li.className=i<at?'done':i===at?'current':'';
    const closed=Boolean(Number(req.states[at]?.final));
    const b=el('button',s.nombre);b.type='button';b.title=i<at?'Una solicitud no puede volver a un estado anterior.':(REQ_HELP[s.codigo]||'');b.disabled=i<=at||closed;if(i===at)b.setAttribute('aria-current','step');b.onclick=()=>setRequestState(r,s.codigo);li.append(b);steps.append(li);});
  host.append(steps);
  const actions=el('div');actions.className='request-actions';
  const next=req.states[at+1];
  if(next){const b=el('button',next.codigo==='cerrada'?'Cerrar solicitud':`Pasar a ${next.nombre}`);b.type='button';b.className='btn btn-primary';b.onclick=()=>{b.disabled=true;setRequestState(r,next.codigo);};actions.append(b);}
  if(next&&next.codigo!=='cerrada'&&r.estado!=='cerrada'){const c=el('button','Cerrar solicitud');c.type='button';c.className='btn btn-outline';c.onclick=()=>{c.disabled=true;setRequestState(r,'cerrada');};actions.append(c);}
  if(!next||Number(req.states[at]?.final)){const o=el('button','Reabrir');o.type='button';o.className='btn btn-outline';o.title='Vuelve a «En revisión» y queda en el historial';o.onclick=()=>{o.disabled=true;setRequestState(r,'en_revision',true);};actions.append(o);}
  const note=el('small');note.className='request-saved';note.setAttribute('role','status');aeriqStatus(note,req.note,req.noteTone||'ok');actions.append(note);
  host.append(actions);
  host.append(requestChat(r));
  // Abrir el chat marca como vistos los mensajes del solicitante.
  if(r.sin_leer>0){r.sin_leer=0;requestsBadge(reqAttention());Aeriq.portal('request-seen',{id:r.id}).catch(()=>{});}
  // Ficha: etiqueta a la izquierda, dato a la derecha.
  const info=el('dl');info.className='request-sheet';
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // label: Text, value: R --> add()
  //
  // ----------------------------------------------------------------
  const add=(label,value)=>{if(value==null||value==='')return;const dt=el('dt',label),dd=el('dd');dd.append(value);info.append(dt,dd);};
  const place=[r.municipio,r.provincia&&`(${r.provincia})`].filter(Boolean).join(' ');
  add('Servicio',r.servicio_nombre||r.servicio);add('Organización',r.tipo_organizacion_nombre||'Sin indicar');
  add('Lugar',place);add('Zona',r.zona);add('Contacto',r.contacto);
  add('Correo',link('mailto:'+r.email,r.email));if(r.telefono)add('Teléfono',link('tel:'+r.telefono,r.telefono));
  if(r.objetivos?.length)add('Objetivos',r.objetivos.join(', '));
  if(r.resultados?.length)add('Resultados',r.resultados.join(', '));
  if(r.duracion||r.superficie!=null||r.inicio_deseado)add('Estudio',`${r.superficie!=null?r.superficie+' m²':'Superficie por estimar'} · ${r.duracion||'Duración sin indicar'} · Inicio ${r.inicio_deseado?r.inicio_deseado.slice(0,7):'sin indicar'}`);
  if(r.historial?.length){const log=el('ol');log.className='request-history';log.setAttribute('aria-label',`Historial de la solicitud ${r.id}`);r.historial.forEach((x,i)=>log.append(el('li',[x.reapertura?`Reabierta → ${x.estado_nombre}`:x.estado_nombre,when(x.cambiado_en,true),x.usuario||(i?'':'Formulario público')].filter(Boolean).join(' · '))));add('Historial',log);}
  host.append(info);
}
// Chat de la solicitud: el primer mensaje es lo que pidió en el formulario; después, los mensajes de los dos lados
// y los cambios de estado. Lo que escribe el admin sale por correo; el solicitante contesta desde el enlace de sus
// correos (solicitud.html) o respondiendo al correo (eso llega al buzón de Código Norte).
// ----------------------------------------------------------------
//
// # effects: accede a la red, modifica la página (DOM)
// r: Fila --> requestChat() --> Elemento
//
// Conversación con el solicitante y caja para escribirle sin salir de la página.
//
// ----------------------------------------------------------------
function requestChat(r){
  // Misma forma que el chat de «Mensajes»: burbujas con autor y fecha, y «Responder» debajo.
  const wrap=el('section');wrap.className='request-chat';wrap.setAttribute('aria-label',`Conversación con ${r.contacto}`);
  wrap.append(el('h4',`Conversación con ${r.contacto}`));
  const log=el('ol');log.className='notice-thread';log.setAttribute('aria-label','Mensajes de la solicitud');
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // mine: Datos, who: Datos, text: Text, meta: Datos --> bubble()
  //
  // ----------------------------------------------------------------
  const bubble=(mine,who,text,meta)=>{const li=el('li');li.className='notice-message'+(mine?' is-mine':'');const p=el('p',text);li.append(el('strong',who),p,el('small',meta));log.append(li);};
  // Solo mensajes: los cambios de estado ya se ven en los pasos de arriba y en el historial.
  const items=[{t:r.recibida_en,k:'first'},...(r.respuestas||[]).map(m=>({t:m.enviada_en,k:'msg',m}))]
    .sort((x,y)=>String(x.t).localeCompare(String(y.t)));
  for(const it of items){
    if(it.k==='first')bubble(false,r.contacto,r.necesidades,`${when(r.recibida_en,true)} · formulario de solicitud`);
    else if(it.m.de_solicitante)bubble(false,r.contacto,it.m.mensaje,`${when(it.m.enviada_en,true)}${it.m.por_correo?' · por correo':''}`);
    else bubble(true,it.m.usuario||'Código Norte',it.m.mensaje,`${when(it.m.enviada_en,true)}${it.m.correo_enviado?'':' · ⚠ el correo no salió'}`);
  }
  wrap.append(log);
  const closed=Boolean(Number(req.states.find(s=>s.codigo===r.estado)?.final));
  if(closed){wrap.append(el('p','Solicitud cerrada: reábrela para volver a escribir.'));wrap.lastChild.className='note';requestAnimationFrame(()=>{log.scrollTop=log.scrollHeight;});return wrap;}
  const form=el('form');form.className='notice-reply';form.noValidate=true;
  const label=el('label','Responder');const area=el('textarea');area.name='message';area.rows=3;area.maxLength=6000;area.placeholder='Escribe tu respuesta…';label.append(area);
  const actions=el('div');actions.className='button-row';const send=el('button','Enviar respuesta');send.type='submit';send.className='btn btn-primary';
  const out=el('small');out.className='request-saved';out.setAttribute('role','status');actions.append(send,out);
  form.append(label,actions);wrap.append(form);
  area.addEventListener('keydown',e=>{if(e.key==='Enter'&&(e.ctrlKey||e.metaKey))form.requestSubmit();});
  form.onsubmit=async e=>{e.preventDefault();const text=area.value.trim();if(!text){aeriqStatus(out,'Escribe el mensaje antes de enviarlo.','warn');area.focus();return;}
    send.disabled=true;
    try{const res=await Aeriq.portal('request-reply',{id:r.id,message:text});
      const me2=[me.name,me.last].filter(Boolean).join(' '),now=new Date().toISOString().slice(0,19).replace('T',' ');
      (r.respuestas||=[]).push({mensaje:text,de_solicitante:false,enviada_en:now,correo_enviado:res.mailed!==false,usuario:me2});
      if(res.estado&&res.estado!==r.estado){(r.historial||=[]).push({estado_nombre:res.estado_nombre,cambiado_en:now,usuario:me2});Object.assign(r,{estado:res.estado,estado_nombre:res.estado_nombre});}
      req.keep.add(r.id);req.note=res.mailed===false?res.message:'';req.noteTone='warn';renderRequests();
      const l2=document.querySelector('#request-detail .notice-thread');if(l2)l2.scrollTop=l2.scrollHeight;}
    catch(err){aeriqStatus(out,err.message,'error');send.disabled=false;}};
  requestAnimationFrame(()=>{log.scrollTop=log.scrollHeight;});
  return wrap;
}
document.querySelector('#requests-search')?.addEventListener('input',e=>{req.q=e.target.value;req.keep.clear();renderRequests();});
(async()=>{try{
  const {user}=await AeriqAuth.session();if(!user){location.href='login.html';return;}if(user.mustChangePassword){location.href='cambiar-clave.html';return;}
  me=user;document.querySelector('#portal-title').textContent=user.organization||'Código Norte';
  // Operador: solo «Mi campaña», de consulta.
  const operator=!can(user,'informes.ver')&&can(user,'mediciones.registrar');
  if(!can(user,'informes.ver')&&!can(user,'campanas.gestionar')&&!operator)throw new Error('Esta cuenta no tiene acceso al panel.');
  document.querySelector('#organization-panel').hidden=false;
  for(const n of document.querySelectorAll('[data-perm]:not([data-view])'))n.hidden=!allowed(n);
  // El operador ve «Mi campaña» (de consulta) y «Avisos»: el resto de enlaces se ocultan por sus permisos.
  if(operator){await myCampaign();}
  else {await refresh();if(can(user,'solicitudes.gestionar')){await commercial();watchRequests();}
  // La flota (sección «Dispositivos sensor») se carga aparte; al guardar un AERIQ se refrescan los contadores.
  if(typeof initFleet==='function'&&can(user,'equipo.gestionar')){void initFleet();addEventListener('aeriq:fleet-changed',()=>void refresh());}}
  // T79: ya no se escribe «Sesión autorizada»; solo se quita el «Comprobando acceso…» del principio.
  aeriqStatus(portalFeedback,'');

  // ================================================================
  // BLOQUE · Arranque del panel
  // Este bloque: muestra las secciones que permite la cuenta y abre la primera.
  // ================================================================
  showWorkspace(location.hash.slice(1));
}catch(e){aeriqStatus(portalFeedback,e.message,'error');}})();

// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// view: Text --> showWorkspace()
//
// ----------------------------------------------------------------
function showWorkspace(view){
  // Primera sección: «Mi campaña» para el admin de campaña; «Resumen» para el admin principal.
  const first=can(me,'campanas.gestionar')?'overview':'campaign';
  const link=document.querySelector(`.workspace-nav [data-workspace-view="${view}"]`);
  if(!link||!allowed(link))view=first;
  for(const n of document.querySelectorAll('[data-view]'))n.hidden=n.dataset.view!==view||!allowed(n);
  for(const a of document.querySelectorAll('[data-workspace-view]'))a.classList.toggle('active',a.dataset.workspaceView===view);
}
for(const a of document.querySelectorAll('[data-workspace-view]'))a.addEventListener('click',()=>showWorkspace(a.dataset.workspaceView));
window.addEventListener('hashchange',()=>showWorkspace(location.hash.slice(1)));
