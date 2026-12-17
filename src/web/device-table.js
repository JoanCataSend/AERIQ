/*
 * Fichero: device-table.js
 * Autor: Codigo Norte
 * Descripción: Tabla de sensores de la flota con su estado y asignación.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

'use strict';
/*
 * Tabla de dispositivos AERIQ con paneles, filtros y orden por columna (T43, T44, T45).
 * La usan «Dispositivos AERIQ» (admin de campaña, fleet.js) y «sensor por campaña» (admin principal, portal.js).
 * Todo se calcula en el navegador con los datos de portal.php?action=dashboard: no cambia la API.
 */
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// (: Datos --> AeriqDeviceTable() --> Text | Elemento | B
//
// ----------------------------------------------------------------
const AeriqDeviceTable=(()=>{
  // T57: márgenes de cada estado, desde la última vez que el sensor envió datos (recepción o medición).
  const DAY=86400000,RECENT=15*60000,QUIET=DAY,IDLE=30*DAY;
  // ----------------------------------------------------------------
  //
  // v: R --> time() --> Text
  //
  // ----------------------------------------------------------------
  const time=v=>v?Date.parse(String(v).replace(' ','T')+'Z'):NaN;
  // ----------------------------------------------------------------
  //
  // d: Datos --> lastSeen() --> R
  //
  // Última vez que el sensor dio señal: la más reciente entre recepción y medición.
  // ----------------------------------------------------------------
  const lastSeen=d=>{const r=time(d.ultima_recepcion),m=time(d.ultima_medicion);return Number.isFinite(r)&&Number.isFinite(m)?Math.max(r,m):Number.isFinite(r)?r:m;};
  // ----------------------------------------------------------------
  //
  // d: Datos, now: Datos --> activity() --> Text
  //
  // ----------------------------------------------------------------
  function activity(d,now=Date.now()){
    if(!Number(d.activo))return 'baja';
    const last=lastSeen(d);
    if(!Number.isFinite(last)||now-last>IDLE)return 'sin_uso';
    if(now-last<RECENT)return 'recibiendo';
    return now-last<QUIET?'sin_datos':'inactivo';
  }
  const ACTIVITY={recibiendo:'Recibiendo ahora',sin_datos:'Sin actividad reciente',inactivo:'Inactivo',sin_uso:'Sin uso',baja:'Dado de baja'};
  // Margen de cada estado, escrito igual en la leyenda de la tabla (T57).
  const MARGIN={recibiendo:'datos en los últimos 15 minutos',sin_datos:'entre 15 minutos y 24 horas sin datos',inactivo:'entre 1 y 30 días sin datos',sin_uso:'más de 30 días sin datos o nunca ha medido',baja:'retirado del servicio por el administrador'};
  const RANK={recibiendo:0,sin_datos:1,inactivo:2,sin_uso:3,baja:4};
  const PILL={recibiendo:'pill-on',sin_datos:'pill-info',inactivo:'pill-soon',sin_uso:'pill-soon',baja:'pill-off'};
  // ----------------------------------------------------------------
  //
  // ms: R --> ago() --> Text
  //
  // ----------------------------------------------------------------
  function ago(ms){
    const m=Math.max(0,Math.round(ms/60000));
    if(m<1)return 'hace menos de 1 min';if(m<60)return `hace ${m} min`;
    const h=Math.round(m/60);if(h<24)return `hace ${h} h`;
    const days=Math.round(h/24);return days===1?'hace 1 día':`hace ${days} días`;
  }
  const COLUMNS={
    nombre:{label:'AERIQ',key:d=>d.nombre.toLocaleLowerCase('es')},
    campana:{label:'Campaña',key:d=>(d.campana||'').toLocaleLowerCase('es')||null},
    actividad:{label:'Actividad',key:d=>RANK[activity(d)]},
    operador:{label:'Operador',key:d=>(d.trabajador||'').toLocaleLowerCase('es')||null},
    ultima:{label:'Última medición',key:d=>Number.isFinite(time(d.ultima_medicion))?time(d.ultima_medicion):null},
  };
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // tag: Text, text: Text, cls: Text --> create() --> Elemento
  //
  // ----------------------------------------------------------------
  const create=(tag,text,cls)=>{const n=document.createElement(tag);if(text!==undefined&&text!==null)n.textContent=text;if(cls)n.className=cls;return n;};
  /**
   * mount(host, {columns, campaigns:bool, action:(d)=>Node|null, empty})
   * Devuelve {set(devices)}: llamar con la lista de dispositivos cada vez que cambie.
   */
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // host: Elemento, opts: Opciones --> mount() --> B | R
  //
  // ----------------------------------------------------------------
  function mount(host,opts){
    const columns=opts.columns,state={q:'',estado:'',actividad:'',inactivos:'',operador:'',campana:'',sort:'nombre',dir:1};
    let devices=[];
    host.replaceChildren();host.classList.add('device-table');
    // Paneles (T45): cuentan sobre todos los sensor y, al pulsarlos, filtran la tabla.
    const panels=create('div',null,'stats-grid device-panels');
    const PANELS=[['En servicio','estado','alta'],['Dados de baja','estado','baja'],[ACTIVITY.recibiendo,'actividad','recibiendo'],[ACTIVITY.inactivo,'actividad','inactivo'],[ACTIVITY.sin_uso,'actividad','sin_uso']];
    const panelButtons=PANELS.map(([label,field,value])=>{const b=create('button',null,'stat stat-button');b.type='button';b.append(create('strong','—'),create('small',label));
      b.onclick=()=>{const on=state[field]===value;state.estado='';state.actividad='';if(!on)state[field]=value;sync();render();};panels.append(b);return {b,field,value};});
    // Filtros (T43): buscador, estado, actividad, operador y (en la vista del admin principal) campaña.
    const controls=create('div',null,'device-filters');
    const search=create('input');search.type='search';search.placeholder='Buscar por nombre o dirección BLE';search.setAttribute('aria-label','Buscar dispositivo');
    // ----------------------------------------------------------------
    //
    // # effects: modifica la página (DOM)
    // label: Text, name: Text, options: Opciones --> select() --> Datos
    //
    // ----------------------------------------------------------------
    const select=(label,name,options)=>{const wrap=create('label',null,'device-filter');wrap.append(create('span',label));const s=create('select');s.name=name;
      for(const [v,t] of options)s.add(new Option(t,v));wrap.append(s);s.onchange=()=>{state[name]=s.value;sync();render();};controls.append(wrap);return s;};
    const searchWrap=create('label',null,'search-control device-search');searchWrap.append(search);controls.append(searchWrap);
    const estado=select('Estado','estado',[['','Todos'],['alta','En servicio'],['baja','Dados de baja']]);
    const actividad=select('Actividad','actividad',[['','Todas'],...['recibiendo','sin_datos','inactivo','sin_uso'].map(k=>[k,ACTIVITY[k]])]);
    // H14: sensores en servicio que llevan mucho tiempo sin dar señal.
    const inactivos=select('Sin señal','inactivos',[['','Cualquiera'],['7','Más de 7 días'],['30','Más de 30 días'],['90','Más de 90 días']]);
    const operador=select('Operador','operador',[['','Todos']]);
    const campana=opts.campaigns?select('Campaña','campana',[['','Todas']]):null;
    const clear=create('button','Quitar filtros','text-link');clear.type='button';clear.onclick=()=>{Object.assign(state,{q:'',estado:'',actividad:'',inactivos:'',operador:'',campana:''});search.value='';sync();render();};controls.append(clear);
    search.oninput=()=>{state.q=search.value.trim().toLowerCase();render();};
    // Tabla con cabeceras que ordenan (T44): una pulsación ascendente, otra descendente, flecha en la activa.
    const scroll=create('div',null,'table-scroll'),table=create('table',null,'devices-table'),thead=create('thead'),tbody=create('tbody'),bottom=create('div',null,'table-bottom');
    const headRow=create('tr');
    const headers=columns.map(c=>{const th=create('th');const b=create('button',null,'sort-button');b.type='button';b.append(create('span',COLUMNS[c].label),create('span','','sort-arrow'));
      b.onclick=()=>{if(state.sort===c)state.dir*=-1;else{state.sort=c;state.dir=1;}render();};th.append(b);headRow.append(th);return {th,b,c};});
    if(opts.action)headRow.append(create('th','Acciones'));
    thead.append(headRow);table.append(thead,tbody);scroll.append(table);
    // Leyenda con el margen de cada estado (T57).
    const legend=create('dl',null,'device-legend');
    for(const k of ['recibiendo','sin_datos','inactivo','sin_uso','baja']){const dt=create('dt');dt.append(create('span',ACTIVITY[k],'pill '+PILL[k]));legend.append(dt,create('dd',MARGIN[k]));}
    host.append(panels,controls,scroll,bottom,legend);
    // ----------------------------------------------------------------
    //
    // # effects: modifica la página (DOM)
    // sync()
    //
    // ----------------------------------------------------------------
    function sync(){
      estado.value=state.estado;actividad.value=state.actividad;inactivos.value=state.inactivos;operador.value=state.operador;if(campana)campana.value=state.campana;
      for(const p of panelButtons){const on=state[p.field]===p.value;p.b.classList.toggle('selected',on);p.b.setAttribute('aria-pressed',String(on));}
    }
    // ----------------------------------------------------------------
    //
    // d: Datos --> matches() --> B
    //
    // ----------------------------------------------------------------
    function matches(d){
      const act=activity(d);
      if(state.estado==='alta'&&!Number(d.activo))return false;
      if(state.estado==='baja'&&Number(d.activo))return false;
      if(state.actividad&&act!==state.actividad)return false;
      if(state.inactivos){const last=lastSeen(d);if(!Number(d.activo)||(Number.isFinite(last)&&Date.now()-last<=Number(state.inactivos)*DAY))return false;}
      if(state.operador==='__none'&&d.trabajador_id)return false;
      if(state.operador&&state.operador!=='__none'&&String(d.trabajador_id)!==state.operador)return false;
      if(state.campana==='__none'&&d.campana_id)return false;
      if(state.campana&&state.campana!=='__none'&&String(d.campana_id)!==state.campana)return false;
      return !state.q||`${d.nombre} ${d.id} ${d.direccion_ble||''}`.toLowerCase().includes(state.q);
    }
    // ----------------------------------------------------------------
    //
    // # effects: modifica la página (DOM)
    // d: Datos, c: Datos --> cell() --> Datos
    //
    // ----------------------------------------------------------------
    function cell(d,c){
      const td=create('td');
      if(c==='nombre'){td.className='device-name';td.append(create('strong',d.nombre),create('small',d.direccion_ble||''));}
      else if(c==='campana')td.textContent=d.campana||'Sin asignar';
      else if(c==='actividad'){const a=activity(d);const pill=create('span',ACTIVITY[a],'pill '+PILL[a]);pill.title=MARGIN[a];td.append(pill);}
      else if(c==='operador')td.textContent=d.trabajador||'Sin operador';
      else if(c==='ultima'){if(d.ultima_medicion){td.append(create('span',AeriqDomain.when(d.ultima_medicion)),create('small',ago(Date.now()-time(d.ultima_medicion)),'device-ago'));}else td.textContent='Nunca ha medido';}
      return td;
    }
    // ----------------------------------------------------------------
    //
    // # effects: modifica la página (DOM)
    // render() --> R
    //
    // Construye o actualiza la interfaz con los datos actuales.
    //
    // ----------------------------------------------------------------
    function render(){
      const key=COLUMNS[state.sort].key;
      // Los vacíos (sin operador, sin medición…) van siempre al final, en los dos sentidos.
      const shown=devices.filter(matches).sort((a,b)=>{const x=key(a),y=key(b);if(x===null&&y===null)return 0;if(x===null)return 1;if(y===null)return -1;
        return (x<y?-1:x>y?1:0)*state.dir||a.nombre.localeCompare(b.nombre,'es');});
      tbody.replaceChildren();
      for(const d of shown){const tr=create('tr');for(const c of columns)tr.append(cell(d,c));if(opts.action){const td=create('td');const n=opts.action(d);if(n)td.append(n);tr.append(td);}tbody.append(tr);}
      if(!shown.length){const tr=create('tr'),td=create('td',devices.length?'No hay dispositivos que coincidan con los filtros.':(opts.empty||'Todavía no hay sensor.'));td.colSpan=columns.length+(opts.action?1:0);tr.append(td);tbody.append(tr);}
      for(const h of headers){const on=state.sort===h.c;h.th.setAttribute('aria-sort',on?(state.dir>0?'ascending':'descending'):'none');h.b.querySelector('.sort-arrow').textContent=on?(state.dir>0?'▲':'▼'):'';
        h.b.setAttribute('aria-label',`Ordenar por ${COLUMNS[h.c].label}`+(on?(state.dir>0?', ahora ascendente':', ahora descendente'):''));}
      const counts={alta:devices.filter(d=>Number(d.activo)).length,baja:devices.filter(d=>!Number(d.activo)).length};
      for(const k of ['recibiendo','inactivo','sin_uso'])counts[k]=devices.filter(d=>activity(d)===k).length;
      for(const p of panelButtons)p.b.querySelector('strong').textContent=counts[p.value];
      bottom.textContent=`${shown.length} de ${devices.length} sensores`;
      clear.hidden=!(state.q||state.estado||state.actividad||state.inactivos||state.operador||state.campana);
    }
    // ----------------------------------------------------------------
    //
    // # effects: modifica la página (DOM)
    // list: [ Fila ] --> set()
    //
    // ----------------------------------------------------------------
    function set(list){
      devices=list||[];
      const people=[...new Map(devices.filter(d=>d.trabajador_id).map(d=>[String(d.trabajador_id),d.trabajador])).entries()].sort((a,b)=>a[1].localeCompare(b[1],'es'));
      operador.replaceChildren(new Option('Todos',''),new Option('Sin operador','__none'),...people.map(([id,name])=>new Option(name,id)));
      if(campana){const camps=[...new Map(devices.filter(d=>d.campana_id).map(d=>[String(d.campana_id),d.campana])).entries()].sort((a,b)=>a[1].localeCompare(b[1],'es'));
        campana.replaceChildren(new Option('Todas',''),new Option('Sin asignar','__none'),...camps.map(([id,name])=>new Option(name,id)));}
      if(state.operador&&![...operador.options].some(o=>o.value===state.operador))state.operador='';
      if(campana&&state.campana&&![...campana.options].some(o=>o.value===state.campana))state.campana='';
      sync();render();
    }
    return {set,state};
  }
  return {mount,activity,ACTIVITY,MARGIN,ago};
})();
window.AeriqDeviceTable=AeriqDeviceTable;
