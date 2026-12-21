/*
 * Fichero: public-map.js
 * Autor: Codigo Norte
 * Descripción: Mapa de ozono: carga de mediciones, zonas interpoladas, rutas, búsqueda y filtros.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

'use strict';

// ================================================================
// BLOQUE · Panel deslizable en móvil
// Este bloque: hoja inferior que se arrastra con el dedo para ver la lista y la leyenda sin tapar el
// mapa.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// page: Text --> initMapSheet()
//
// En móvil (≤860 px) la barra lateral del mapa es un panel inferior. Se abre o cierra pulsando.
//
// ----------------------------------------------------------------
function initMapSheet(page){
  const sheet=document.querySelector('#map-sidebar'),handle=document.querySelector('#sheet-handle');
  if(!page||!sheet||!handle)return;
  const mobile=window.matchMedia('(max-width:860px)');
  const label=handle.querySelector('.visually-hidden');
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // open: B --> setOpen()
  //
  // ----------------------------------------------------------------
  const setOpen=open=>{
    sheet.classList.toggle('sheet-open',open);handle.setAttribute('aria-expanded',String(open));
    if(label)label.textContent=open?'Cerrar las opciones del mapa':'Abrir las opciones del mapa';
    if(!open)sheet.scrollTop=0;
  };
  // ----------------------------------------------------------------
  //
  // travel() --> Datos
  //
  // ----------------------------------------------------------------
  // Recorrido del panel: de la altura asomada (--sheet-peek) a la altura completa.
  const travel=()=>sheet.offsetHeight-parseFloat(getComputedStyle(sheet).getPropertyValue('--sheet-peek')||'0');
  let drag=null;
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // e: Evento --> start()
  //
  // ----------------------------------------------------------------
  const start=e=>{
    if(!mobile.matches||page.classList.contains('is-guest')||e.button>0)return;
    drag={y:e.clientY,t:performance.now(),open:sheet.classList.contains('sheet-open'),dy:0,moved:false,id:e.pointerId,target:e.currentTarget};
  };
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // e: Evento --> move()
  //
  // ----------------------------------------------------------------
  const move=e=>{
    if(!drag||e.pointerId!==drag.id)return;
    const dy=e.clientY-drag.y;
    if(!drag.moved){if(Math.abs(dy)<6)return;drag.moved=true;drag.target.setPointerCapture?.(e.pointerId);sheet.classList.add('sheet-dragging');}
    const max=travel();
    // Abierto: 0 → max hacia abajo. Cerrado: max → 0 hacia arriba. Se limita al recorrido.
    const offset=Math.min(max,Math.max(0,(drag.open?0:max)+dy));
    drag.dy=dy;sheet.style.setProperty('--sheet-drag',offset+'px');
  };
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // e: Evento --> end()
  //
  // ----------------------------------------------------------------
  const end=e=>{
    if(!drag||e.pointerId!==drag.id)return;
    const d=drag;drag=null;
    if(!d.moved)return; // un toque sin arrastre lo resuelve el clic del asa
    sheet.classList.remove('sheet-dragging');sheet.style.removeProperty('--sheet-drag');
    const speed=d.dy/Math.max(1,performance.now()-d.t); // px/ms; un gesto rápido decide aunque sea corto
    const open=Math.abs(speed)>.5?speed<0:(d.open?d.dy<travel()/3:-d.dy>travel()/3);
    setOpen(open);
    // El clic que el navegador emite al soltar no debe volver a alternar el panel.
    handle.dataset.dragged='1';setTimeout(()=>delete handle.dataset.dragged,80);
  };
  // Como en la app: en el teléfono, con panel (hay sesión), la leyenda va en la parte asomada del panel, bajo el asa;
  // sin panel (invitado) o en escritorio vuelve a flotar sobre el mapa. Se mueve el mismo nodo para conservar sus estados.
  const legend=document.querySelector('.map-legend'),legendHome=legend?.parentElement,legendNext=legend?.nextSibling;
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // placeLegend()
  //
  // ----------------------------------------------------------------
  const placeLegend=()=>{
    if(!legend||!legendHome)return;
    const inSheet=mobile.matches&&!page.classList.contains('is-guest');
    if(inSheet&&legend.parentElement!==sheet)handle.after(legend);
    else if(!inSheet&&legend.parentElement===sheet)legendHome.insertBefore(legend,legendNext);
    legend.classList.toggle('in-sheet',inSheet);
  };
  placeLegend();mobile.addEventListener?.('change',placeLegend);
  new MutationObserver(placeLegend).observe(page,{attributes:true,attributeFilter:['class']});
  for(const zone of [handle,sheet.querySelector('.sheet-head'),legend]){
    if(!zone)continue;
    zone.addEventListener('pointerdown',start);zone.addEventListener('pointermove',move);
    zone.addEventListener('pointerup',end);zone.addEventListener('pointercancel',end);
  }
  handle.addEventListener('click',()=>{if(!handle.dataset.dragged)setOpen(!sheet.classList.contains('sheet-open'));});
  // Pulsar el título con el panel cerrado también lo abre.
  sheet.querySelector('.sheet-head')?.addEventListener('click',()=>{if(!handle.dataset.dragged&&mobile.matches&&!sheet.classList.contains('sheet-open'))setOpen(true);});
  document.addEventListener('keydown',e=>{if(e.key==='Escape'&&sheet.classList.contains('sheet-open')){setOpen(false);handle.focus();}});
  mobile.addEventListener?.('change',()=>setOpen(false));
}

// ================================================================
// BLOQUE · Mapa de ozono
// Este bloque: crea el mapa, carga las mediciones y pinta zonas interpoladas, cobertura, ruta y lista
// según los filtros.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: accede a la red, lee o escribe el almacenamiento del navegador, modifica la página (DOM), redibuja el mapa
// initAeriqMap() --> None | R | B | Error{ msg: Text }
//
// ----------------------------------------------------------------
function initAeriqMap(){
  const host=document.querySelector('#real-gandia-map');if(!host)return;
  // ----------------------------------------------------------------
  //
  // s: Text --> q() --> Datos
  //
  // ----------------------------------------------------------------
  const q=s=>document.querySelector(s),status=q('#map-loading'),list=q('#map-sensor-list'),directory=q('#sensor-directory');
  if(typeof L==='undefined'){status.hidden=false;status.textContent='No se ha podido cargar la cartografía. Comprueba tu conexión.';return;}
  const campus=[38.996651,-0.166009],map=L.map(host,{zoomControl:false}).setView(campus,16),pins=L.layerGroup().addTo(map),trail=L.layerGroup().addTo(map),coverageLayer=L.layerGroup();
  // ----------------------------------------------------------------
  //
  // # effects: redibuja el mapa
  // osmBase() --> Datos
  //
  // ----------------------------------------------------------------
  // Mapa base claro y sobrio: OpenFreeMap «Positron» (gratuito, sin clave; datos de OpenStreetMap), con MapLibre.
  // Si MapLibre no está (sin WebGL o sin conexión al CDN), OpenStreetMap estándar atenuado a gris para que no compita
  // con las zonas de ozono. Las mediciones, las zonas y las rutas no dependen del mapa base.
  const osmBase=()=>L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,className:'base-muted',attribution:'© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'}).addTo(map);
  try{
    if(typeof L.maplibreGL!=='function'||typeof maplibregl==='undefined')throw new Error('sin MapLibre');
    L.maplibreGL({style:'https://tiles.openfreemap.org/styles/positron',attribution:'<a href="https://openfreemap.org">OpenFreeMap</a> · © <a href="https://www.openmaptiles.org/">OpenMapTiles</a> · Datos © <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'}).addTo(map);
  }catch(e){osmBase();}
  // Zonas en un lienzo propio, por debajo de la ruta y de los puntos; no recibe toques (la consulta de punto los necesita).
  const zonePane=map.createPane('aeriq-zonas'),routePane=map.createPane('aeriq-ruta');
  zonePane.style.zIndex='350';zonePane.style.pointerEvents='none';routePane.style.zIndex='390';routePane.style.pointerEvents='none';
  const canvas=document.createElement('canvas'),buffer=document.createElement('canvas'),display=document.createElement('canvas');
  canvas.className='map-zones leaflet-zoom-hide';zonePane.append(canvas);
  const ctx=canvas.getContext('2d'),bufferCtx=buffer.getContext('2d'),displayCtx=display.getContext('2d');
  let rows=[],selected=null,requestId=0,source='all',hasFit=false,truncated=false,loaded=false,magnitude='ozono';
  // T69: con «Temperatura» el mapa pinta la temperatura del sensor con su propia escala (°C) y sin niveles.
  const temperature=()=>magnitude==='temperatura';
  const rgb=c=>`rgb(${c.join(',')})`;
  const colors={bajo:'#219c72',moderado:'#eea22d',alto:'#e35b5d'};
  // ----------------------------------------------------------------
  //
  // r: Fila --> level() --> Datos
  //
  // Clasifica el valor según los umbrales medio y alto.
  //
  // ----------------------------------------------------------------
  const level=r=>AeriqDomain.level(Number(r.valor),Number(r.umbral_medio),Number(r.umbral_alto));
  // Color del punto de medición: el de su nivel de ozono o, con temperatura, el de su valor en la escala de grados.
  const pointColor=r=>temperature()?rgb(AeriqDomain.colorRampa(r.valor,AeriqDomain.RAMPA_TEMPERATURA)):colors[level(r)];
  // Solo formato de presentación: hora local y coordenadas con el redondeo visible.
  // ----------------------------------------------------------------
  //
  // v: R --> utcLabel() --> Datos
  //
  // ----------------------------------------------------------------
  const utcLabel=v=>AeriqDomain.when(v);
  // ----------------------------------------------------------------
  //
  // v: R --> coord() --> Text
  //
  // ----------------------------------------------------------------
  const coord=v=>Number.isFinite(Number(v))?Number(v).toFixed(5):String(v);
  // Interpolación acotada (T25): parámetros y cálculo en aeriq-domain.js; aquí solo se agrupa, se pinta y se consulta.
  const P=AeriqDomain.INTERPOLACION,Z=AeriqDomain.ZONA;
  // Rejilla de pantalla: se evalúa un punto cada PASO píxeles y la imagen se amplía suavizada,
  // así el borde de cada zona sigue el radio (redondo) en vez de formar cuadrados.
  // Datos insuficientes: gris. Con datos suficientes se conserva el nivel de la leyenda.
  // La rejilla resuelve los solapes antes de pintar, así cada píxel recibe un único tono translúcido.
  // Degradado continuo: cada punto toma el color de su valor estimado sobre la rampa de su campaña
  // (AeriqDomain.rampa, de verde a amarillo, ámbar y rojo). Antes de colorear, el campo de valores se suaviza
  // (AeriqDomain.suavizarCampo, σ ≈ un tercio del radio) para que no queden puntos alrededor de cada medición y el
  // color pase de una zona a otra poco a poco. El borde se desvanece hasta transparente. MARGEN: fuera de la vista.
  const PASO=4,MARGEN=20*PASO,ALFA=150,GRIS=[104,109,107,76];
  // Metros por píxel de pantalla en la vista actual: distancia entre dos puntos de la pantalla separados 100 px.
  const metersPerPixel=()=>AeriqDomain.distance(...[[0,0],[0,100]].map(p=>{const l=map.containerPointToLatLng(p);return [l.lat,l.lng];}))/100;
  const routeColor=getComputedStyle(document.documentElement).getPropertyValue('--route').trim()||'#24508f';
  let groups=[],radiusOverride=null,queried=null,baseStatus='';
  // El control del mapa sustituye al radio de la campaña solo en esta vista; no se guarda ni se envía.
  // ----------------------------------------------------------------
  //
  // g: Datos --> radiusOf() --> Datos
  //
  // ----------------------------------------------------------------
  const radiusOf=g=>radiusOverride??g.radius;
  // ----------------------------------------------------------------
  //
  // buildGroups()
  //
  // ----------------------------------------------------------------
  function buildGroups(){
    const byKey=new Map();for(const r of rows){const k=AeriqDomain.groupKey(r);if(!byKey.has(k))byKey.set(k,[]);byKey.get(k).push(r);}
    groups=[...byKey.values()].map(list=>({samples:AeriqDomain.support(list),radius:Number(list[0].radio_m),unidad:list[0].unidad,umbral_medio:list[0].umbral_medio,umbral_alto:list[0].umbral_alto,simulado:Boolean(list[0].simulado)}));
    for(const g of groups){g.magnitud=magnitude;g.stops=temperature()?AeriqDomain.RAMPA_TEMPERATURA:AeriqDomain.rampa(g.umbral_medio,g.umbral_alto);}
    showLegend();
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // showLegend()
  //
  // T60: la leyenda dibuja la misma rampa que el mapa y marca los umbrales. Si las campañas visibles tienen
  // umbrales distintos, se dibuja la de la primera y se avisa de que cada una usa los suyos.
  //
  // ----------------------------------------------------------------
  function showLegend(){
    const strip=document.querySelector('.map-legend .scale-strip'),ticks=q('#legend-ticks'),note=q('#legend-thresholds');
    if(!strip||!ticks||!note)return;
    const title=q('#legend-title'),levels=q('#legend-levels');
    if(title)title.textContent=temperature()?'Temperatura del sensor':'Nivel de ozono';
    if(levels)levels.hidden=temperature();
    if(temperature()){
      // Escala fija de 0 a 40 °C: es la temperatura del módulo del sensor, no la del aire.
      const T=AeriqDomain.RAMPA_TEMPERATURA,top=T[T.length-1][0],pct=v=>`${v/top*100}%`;
      strip.style.background=`linear-gradient(90deg,${T.map(([v,c])=>`${rgb(c)} ${pct(v)}`).join(',')})`;
      ticks.replaceChildren(...T.map(([v])=>{const s=document.createElement('span');s.style.left=pct(v);s.textContent=`${v} °C`;return s;}));
      note.textContent='Temperatura medida en el sensor, no la del aire.'+(rows.some(r=>r.simulado)?' Datos simulados.':'');
      return;
    }
    const g=groups.find(x=>Number.isFinite(Number(x.umbral_medio))&&Number.isFinite(Number(x.umbral_alto)));
    if(!g){strip.style.background='';ticks.replaceChildren();note.textContent='';return;}
    const m=Number(g.umbral_medio),a=Number(g.umbral_alto),top=a*1.5,unit=g.unidad||'ppb',pct=v=>`${Math.round(Math.min(100,Math.max(0,v/top*100))*10)/10}%`;
    strip.style.background=`linear-gradient(90deg,${g.stops.map(([v,c])=>`rgb(${c.join(',')}) ${pct(v)}`).join(',')})`;
    ticks.replaceChildren(...[m,a].map(v=>{const s=document.createElement('span');s.style.left=pct(v);s.textContent=String(v);return s;}));
    const mixed=new Set(groups.map(x=>`${x.umbral_medio}|${x.umbral_alto}`)).size>1;
    note.textContent=mixed?`Cada campaña usa sus umbrales; la escala muestra ${m} y ${a} ${unit}.`:`Moderado desde ${m} ${unit} · alto desde ${a} ${unit}.`;
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // showRadius()
  //
  // ----------------------------------------------------------------
  function showRadius(){
    const radii=[...new Set(groups.map(g=>g.radius))].sort((a,b)=>a-b),first=radii[0]??P.radio;
    if(radiusOverride===null)q('#radius-range').value=first;
    q('#radius-value').textContent=radiusOverride!==null?`${radiusOverride} m`:radii.length>1?`${first}–${radii[radii.length-1]} m`:`${first} m`;
    q('#radius-note').textContent=radiusOverride!==null?'Radio de prueba: solo cambia esta vista y no se guarda.':'Se aplica el radio configurado en cada campaña.';
    q('#radius-reset').hidden=radiusOverride===null;
  }
  // Pulsar el mapa explica ese punto: valor estimado, datos insuficientes o sin datos. No cambia la medición seleccionada.
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // latlng: Datos --> query()
  //
  // ----------------------------------------------------------------
  function query(latlng){
    queried=latlng;const point=[latlng.lat,latlng.lng];let best=null;
    for(const g of groups){
      const radius=radiusOf(g),e=AeriqDomain.estimate(point,g.samples,radius),rank=e.valor!==null?2:e.motivo==='insuficiente'?1:0;
      if(!best||rank>best.rank||(rank===best.rank&&(e.cercana??Infinity)<(best.e.cercana??Infinity)))best={e,g,radius,rank};
    }
    if(!best)best={e:AeriqDomain.estimate(point,[],P.radio),g:{},radius:P.radio};
    const text=AeriqDomain.describe(best.e,best.radius,best.g),info=q('#map-info');info.hidden=false;info.replaceChildren();
    for(const [tag,value,cls] of [['strong','Punto consultado'],['p',text.titulo],['p',`${coord(point[0])}, ${coord(point[1])}`,'info-coord'],['p',text.detalle]]){const n=document.createElement(tag);n.textContent=value;if(cls)n.className=cls;info.append(n);}
    infoClose(info);
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // info: Datos --> infoClose()
  //
  // Añade a la tarjeta del punto un botón que la oculta (en el móvil libera el mapa).
  //
  // ----------------------------------------------------------------
  function infoClose(info){const b=document.createElement('button');b.type='button';b.className='map-info-close';b.setAttribute('aria-label','Cerrar');
    b.innerHTML='<svg aria-hidden="true"><use href="#i-close"/></svg>';b.addEventListener('click',()=>{info.hidden=true;});info.prepend(b);}
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // r: Fila, pan: Datos --> choose()
  //
  // ----------------------------------------------------------------
  function choose(r,pan=true){selected=r;queried=null;const info=q('#map-info');info.hidden=false;info.replaceChildren();
    const lines=[['strong',r.zona],['p',temperature()?`Temperatura del sensor: ${AeriqDomain.grados(r.valor)} °C`:`${r.valor} ${r.unidad} · ${level(r)}`],['p',utcLabel(r.capturada_en)],['p',`${coord(r.latitud)}, ${coord(r.longitud)}`,'info-coord'],['p',r.simulado?'Datos simulados':'Medición real · no sustituye a estaciones oficiales']];
    // El nombre del AERIQ solo llega en el mapa de la organización, nunca en el público.
    if(r.dispositivo)lines.splice(1,0,['p',r.dispositivo]);
    for(const [tag,text,cls] of lines){const n=document.createElement(tag);n.textContent=text;if(cls)n.className=cls;info.append(n);}
    infoClose(info);
    if(pan)map.panTo([r.latitud,r.longitud]);q('#selected-id').textContent=r.id;markSelected?.();
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // drawZones()
  //
  // ----------------------------------------------------------------
  function drawZones(){
    let clipped=false;const size=map.getSize(),width=size.x+2*MARGEN,height=size.y+2*MARGEN;
    // El lienzo cubre la vista actual y un margen; al arrastrar se mueve con el mapa y al terminar se vuelve a calcular.
    canvas.width=width;canvas.height=height;canvas.style.width=`${width}px`;canvas.style.height=`${height}px`;
    L.DomUtil.setPosition(canvas,map.containerPointToLayerPoint([-MARGEN,-MARGEN]));
    if(ctx){ctx.clearRect(0,0,width,height);}
    if(ctx&&bufferCtx&&q('#heat-toggle').checked&&rows.length&&size.x>0&&size.y>0){
      // Color: tres o más posiciones dentro del radio. Gris (solo en la capa de datos): hay mediciones cerca pero no bastan.
      // En Web Mercator la latitud solo depende de la fila y la longitud de la columna.
      const cols=Math.ceil(width/PASO),lines=Math.ceil(height/PASO);
      const lats=Array.from({length:lines},(_,i)=>map.containerPointToLatLng([0,(i+.5)*PASO-MARGEN]).lat);
      const lngs=Array.from({length:cols},(_,j)=>map.containerPointToLatLng([(j+.5)*PASO-MARGEN,0]).lng);
      const grid=AeriqDomain.raster(groups.map(g=>({...g,radius:radiusOf(g)})),lats,lngs);clipped=grid.recortado;
      if(grid.evaluadas){
        // Capa de datos: una celda por punto evaluado, con el color de su valor suavizado o el gris de «datos
        // insuficientes», sin pintar nada fuera del radio. La copia de pantalla solo añade el acabado del borde.
        buffer.width=display.width=cols;buffer.height=display.height=lines;
        const image=bufferCtx.createImageData(cols,lines),px=image.data,mpp=metersPerPixel();
        const radii=groups.map(radiusOf).filter(Number.isFinite),sigma=Math.min(12,Math.max(.8,(radii.length?Math.min(...radii):P.radio)/3/(mpp*PASO)));
        const smooth=AeriqDomain.suavizarCampo(grid.valores,cols,lines,sigma);
        for(let k=0;k<grid.estados.length;k++){
          const gi=grid.grupos[k];
          if(gi>=0){const c=AeriqDomain.colorRampa(Number.isNaN(smooth[k])?grid.valores[k]:smooth[k],groups[gi].stops);px[k*4]=c[0];px[k*4+1]=c[1];px[k*4+2]=c[2];px[k*4+3]=ALFA;}
          else if(grid.estados[k]===Z.insuficiente)px.set(GRIS,k*4);
        }
        bufferCtx.putImageData(image,0,0);
        // Copia de pantalla: solo las zonas con valor, sin el gris de «datos insuficientes», y con el borde
        // desvanecido. El alfa sale de la máscara de color suavizada (½ justo en el borde, 1 dentro, 0 fuera) y el
        // color del borde, del valor de dentro extendido hacia fuera. Así cada zona se funde con el mapa base.
        const shown=displayCtx.createImageData(cols,lines),out=shown.data;
        const edge=Math.min(6,Math.max(1.5,(radii.length?Math.min(...radii):P.radio)/4/(mpp*PASO)));
        const inside=new Float32Array(cols*lines);for(let k=0;k<inside.length;k++)inside[k]=grid.grupos[k]>=0?1:0;
        const fade=AeriqDomain.suavizarCampo(inside,cols,lines,edge),reach=AeriqDomain.suavizarCampo(smooth,cols,lines,edge,true);
        // Umbrales del borde: los de la campaña con más superficie en la vista.
        const owned=new Map();for(const gi of grid.grupos)if(gi>=0)owned.set(gi,(owned.get(gi)||0)+1);
        const main=[...owned].sort((a,b)=>b[1]-a[1])[0]?.[0]??0;
        for(let k=0;k<inside.length;k++){
          const t=Math.min(1,Math.max(0,fade[k])),a=Math.round(ALFA*t*t*(3-2*t));if(!a)continue;
          const gi=grid.grupos[k],v=gi>=0?smooth[k]:reach[k];if(Number.isNaN(v))continue;
          const c=AeriqDomain.colorRampa(v,groups[gi>=0?gi:main].stops);out[k*4]=c[0];out[k*4+1]=c[1];out[k*4+2]=c[2];out[k*4+3]=a;
        }
        displayCtx.putImageData(shown,0,0);
        ctx.imageSmoothingEnabled=true;ctx.drawImage(display,0,0,cols*PASO,lines*PASO);
      }
    }
    if(baseStatus){status.hidden=false;status.textContent=baseStatus+(clipped?' Zonas recortadas por rendimiento: acerca el mapa para verlas completas.':'');}
    else if(clipped){status.hidden=false;status.textContent='Zonas recortadas por rendimiento: acerca el mapa para verlas completas.';}
    else status.hidden=true;
  }
  // ----------------------------------------------------------------
  //
  // n: N --> countText() --> Text
  //
  // ----------------------------------------------------------------
  // T53: zonas con mediciones. Marca cada lugar con datos (AeriqDomain.coverage) a cualquier zoom, con su número de
  // mediciones; pulsarlo, en el mapa o en la lista, lleva hasta él. Sin cuenta: usa las mismas mediciones del mapa.
  const countText=n=>`${n.toLocaleString('es-ES')} ${n===1?'medición':'mediciones'}`;
  // ----------------------------------------------------------------
  //
  // # effects: redibuja el mapa
  // p: Punto --> goPlace() --> Datos
  //
  // ----------------------------------------------------------------
  const goPlace=p=>map.fitBounds(L.latLngBounds([[p.south,p.west],[p.north,p.east]]),{maxZoom:17,padding:[48,48]});
  // ----------------------------------------------------------------
  //
  // inView() --> B
  //
  // ----------------------------------------------------------------
  const inView=()=>{if(typeof map.getBounds!=='function')return true;const b=map.getBounds();return rows.some(r=>b.contains([Number(r.latitud),Number(r.longitud)]));};
  // ----------------------------------------------------------------
  //
  // # effects: redibuja el mapa
  // fitAll()
  //
  // ----------------------------------------------------------------
  const fitAll=()=>{if(rows.length)map.fitBounds(L.latLngBounds(rows.map(r=>[r.latitud,r.longitud])),{maxZoom:16,padding:[48,48]});};
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM), redibuja el mapa
  // drawCoverage()
  //
  // ----------------------------------------------------------------
  function drawCoverage(){
    coverageLayer.clearLayers();
    const on=q('#coverage-toggle').checked,list=q('#coverage-list'),places=on?AeriqDomain.coverage(rows):[];
    list.replaceChildren();list.hidden=!on;q('#legend-coverage').hidden=!places.length;
    if(!on){map.removeLayer(coverageLayer);updateHint();return;}
    coverageLayer.addTo(map);
    if(!places.length){const li=document.createElement('li');li.className='empty';li.textContent=loaded?'No hay mediciones en este periodo. Prueba con «Todo».':'Consultando mediciones…';list.append(li);}
    for(const p of places){
      const label=`${p.name} · ${countText(p.count)}`,size=p.count>999?44:p.count>99?38:32;
      L.marker([p.lat,p.lng],{icon:L.divIcon({className:'coverage-mark',html:`<span>${p.count>999?Math.round(p.count/1000)+'k':p.count}</span>`,iconSize:[size,size]}),keyboard:false,title:label,bubblingMouseEvents:false})
        .bindTooltip(label,{direction:'top',offset:[0,-size/2]}).on('click',()=>goPlace(p)).addTo(coverageLayer);
      const li=document.createElement('li'),b=document.createElement('button'),name=document.createElement('span'),count=document.createElement('span');
      b.type='button';name.textContent=p.name;count.className='coverage-count';count.textContent=countText(p.count);b.append(name,count);b.onclick=()=>goPlace(p);li.append(b);list.append(li);
    }
    updateHint();
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // updateHint()
  //
  // ----------------------------------------------------------------
  // Si la vista no tiene mediciones, el mapa lo dice y ofrece ir a donde las hay (o ampliar el periodo si no hay ninguna).
  function updateHint(){
    const hint=q('#coverage-hint'),text=q('#coverage-hint-text'),action=q('#coverage-hint-action');if(!hint)return;
    let show=false;
    if(loaded&&!rows.length&&q('#public-period').value!=='0'){show=true;text.textContent='No hay mediciones en este periodo.';action.textContent='Ver todo el periodo';action.onclick=()=>setPeriod('0');}
    else if(loaded&&rows.length&&!inView()){show=true;text.textContent='No hay mediciones en esta vista.';action.textContent='Ver zonas con mediciones';
      action.onclick=()=>{q('#coverage-toggle').checked=true;drawCoverage();fitAll();};}
    hint.hidden=!show;
  }
  // Ruta del AERIQ (solo «Mi organización»): sus posiciones en orden de captura, partidas cuando hay un hueco largo.
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM), redibuja el mapa
  // fit: Datos --> drawRoute()
  //
  // ----------------------------------------------------------------
  function drawRoute(fit=false){
    trail.clearLayers();
    const devices=new Map();
    if(source==='mine')for(const r of rows)if(r.dispositivo_id!==undefined&&r.dispositivo_id!==null&&!devices.has(String(r.dispositivo_id)))devices.set(String(r.dispositivo_id),r.dispositivo||`Sensor #${r.dispositivo_id}`);
    const box=q('#route-control'),toggle=q('#route-toggle'),select=q('#route-device'),note=q('#route-note'),current=select.value;
    box.hidden=!devices.size;q('#legend-route').hidden=true;
    select.replaceChildren(...[...devices].sort((a,b)=>a[1].localeCompare(b[1],'es')).map(([id,name])=>new Option(name,id)));
    if(devices.has(current))select.value=current;
    select.disabled=!toggle.checked;
    if(!devices.size||!toggle.checked){note.textContent='Une las posiciones de un sensor en orden de captura, dentro del periodo elegido.';q('#route-distance').textContent='';return;}
    const segments=AeriqDomain.route(rows.filter(r=>String(r.dispositivo_id)===select.value)),points=segments.flat();
    for(const segment of segments)if(segment.length>1)L.polyline(segment.map(r=>[r.latitud,r.longitud]),{pane:'aeriq-ruta',color:routeColor,weight:3.5,opacity:.9,lineJoin:'round',lineCap:'round',interactive:false}).addTo(trail);
    if(points.length){
      const first=points[0],last=points[points.length-1];
      L.circleMarker([first.latitud,first.longitud],{radius:6,color:routeColor,weight:3,fillColor:'#fff',fillOpacity:1,bubblingMouseEvents:false}).bindTooltip(`Inicio · ${utcLabel(first.capturada_en)}`).addTo(trail);
      if(points.length>1)L.circleMarker([last.latitud,last.longitud],{radius:6,color:'#fff',weight:2,fillColor:routeColor,fillOpacity:1,bubblingMouseEvents:false}).bindTooltip(`Última posición · ${utcLabel(last.capturada_en)}`).addTo(trail);
      q('#legend-route').hidden=false;
      if(fit)map.fitBounds(L.latLngBounds(points.map(r=>[r.latitud,r.longitud])),{maxZoom:18,padding:[40,40]});
    }
    // HU39: distancia recorrida en el periodo (sin contar los huecos entre tramos ni los saltos del GPS).
    const meters=AeriqDomain.routeDistance(segments);q('#route-distance').textContent=points.length>1?`Distancia recorrida: ${AeriqDomain.distanceText(meters)}`:'';
    note.textContent=`${points.length} ${points.length===1?'posición':'posiciones'} en ${segments.length} ${segments.length===1?'tramo':'tramos'}. Un hueco de más de 10 minutos corta la línea.${truncated?' Solo entran las 10.000 mediciones más recientes del periodo.':''}`;
  }
  // ----------------------------------------------------------------
  //
  // redraw()
  //
  // ----------------------------------------------------------------
  const redraw=()=>{drawZones();if(queried)query(queried);};
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red, modifica la página (DOM), redibuja el mapa
  // refresh()
  //
  // ----------------------------------------------------------------
  async function refresh(){
    const id=++requestId,previousId=selected?.id,pending=queried;loaded=false;q('#coverage-hint').hidden=true;status.hidden=false;baseStatus='';status.textContent='Consultando mediciones autorizadas…';selected=null;q('#map-info').hidden=true;q('#selected-id').textContent='—';pins.clearLayers();trail.clearLayers();if(ctx)ctx.clearRect(0,0,canvas.width,canvas.height);list.replaceChildren();directory.hidden=true;
    try{
      // Reales y simuladas nunca se mezclan: la casilla elige uno u otro origen.
      const mode=q('#simulated-toggle').checked?'simulated':'real';
      const result=await Aeriq.consultar_mapa(source==='mine'?'organizacion':'publico',mode==='simulated'?'simulada':'real',Number(q('#public-period')?.value||24),magnitude);if(id!==requestId)return;rows=result.measurements;truncated=Boolean(result.truncated);directory.hidden=!rows.length;buildGroups();showRadius();
      // Un punto por posición: la lectura más reciente de cada sitio, la misma con la que se pinta la zona (T46).
      // Las anteriores del mismo sitio siguen en la lista de mediciones, pero no se apilan con otros colores en el mapa.
      for(const g of groups)for(const r of g.samples){
        const marker=L.circleMarker([r.latitud,r.longitud],{radius:6,color:'#fff',weight:2,fillColor:pointColor(r),fillOpacity:1,bubblingMouseEvents:false}).on('click',()=>choose(r));pins.addLayer(marker);
      }
      // Lista compacta: de la más reciente a la más antigua y por tandas (con 10.000 mediciones no se pintan todas).
      listRows=[...rows].sort((a,b)=>String(b.capturada_en).localeCompare(String(a.capturada_en)));listShown=0;renderList();
      if(!q('#marker-toggle').checked)map.removeLayer(pins);else pins.addTo(map);
      baseStatus=rows.length?(result.truncated?'Se muestran las 10.000 mediciones más recientes.':''):'No hay mediciones publicadas de este origen. Las áreas permanecen sin datos.';status.textContent=baseStatus;status.hidden=rows.length>0&&!result.truncated;
      if(rows.length){if(!hasFit){map.fitBounds(L.latLngBounds(rows.map(r=>[r.latitud,r.longitud])),{maxZoom:18});hasFit=true;}drawZones();const previous=rows.find(r=>r.id===previousId);if(previous)choose(previous,false);}
      drawRoute();loaded=true;drawCoverage();
      // La consulta de un punto se mantiene tras recargar los datos.
      if(pending)query(pending);
    }catch(e){if(id===requestId){rows=[];groups=[];queried=null;truncated=false;showRadius();drawRoute();drawCoverage();aeriqStatus(status,e.message,'error');}}
  }
  // Mediciones visibles, por tandas de LIST_STEP. El nivel va en texto además del color (daltonismo).
  const LIST_STEP=30,LEVEL_TEXT={bajo:'Bajo',moderado:'Moderado',alto:'Alto'};let listRows=[],listShown=0;
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // renderList()
  //
  // ----------------------------------------------------------------
  function renderList(){
    const next=listRows.slice(listShown,listShown+LIST_STEP);
    for(const r of next){
      const button=document.createElement('button');button.type='button';button.className='sensor-list-item';button.dataset.id=r.id;
      const zone=document.createElement('span');zone.className='sl-zone';zone.textContent=r.zona||'Sin zona';
      const value=document.createElement('span');value.className='sl-value';const dot=document.createElement('i');dot.style.background=pointColor(r)||'#686d6b';
      value.append(dot,temperature()?`${AeriqDomain.grados(r.valor)} °C · sensor`:`${r.valor} ${r.unidad} · ${LEVEL_TEXT[level(r)]||level(r)}`);
      const time=document.createElement('span');time.className='sl-time';time.textContent=utcLabel(r.capturada_en)+(r.dispositivo?` · ${r.dispositivo}`:'');
      button.append(zone,value,time);button.onclick=()=>choose(r);list.append(button);
    }
    listShown+=next.length;
    const more=q('#directory-more'),left=listRows.length-listShown;
    if(more){more.hidden=left<=0;more.textContent=`Mostrar ${Math.min(LIST_STEP,left)} más`;}
    const count=q('#directory-count');if(count)count.textContent=listRows.length?`${listShown} de ${listRows.length}`:'';
    markSelected();
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // markSelected()
  //
  // ----------------------------------------------------------------
  const markSelected=()=>{for(const b of list.querySelectorAll('.sensor-list-item'))b.setAttribute('aria-current',String(Boolean(selected)&&b.dataset.id===String(selected.id)));};
  q('#directory-more')?.addEventListener('click',renderList);
  const range=q('#radius-range');range.min=P.radioMin;range.max=P.radioMax;
  range.oninput=()=>{radiusOverride=Math.min(P.radioMax,Math.max(P.radioMin,Number(range.value)));showRadius();redraw();};
  q('#radius-reset').onclick=()=>{radiusOverride=null;showRadius();redraw();};
  map.on('click',e=>query(e.latlng));
  q('#simulated-toggle').onchange=()=>{hasFit=false;refresh();};// Periodo en la barra del mapa: botones de opción única que guardan las horas en #public-period.
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // hours: N --> setPeriod()
  //
  // ----------------------------------------------------------------
  function setPeriod(hours){
    q('#public-period').value=hours;
    for(const o of document.querySelectorAll('#period-switch [data-hours]')){const on=o.dataset.hours===hours;o.classList.toggle('selected',on);o.setAttribute('aria-checked',String(on));}
    refresh();
  }
  for(const b of document.querySelectorAll('#period-switch [data-hours]'))b.onclick=()=>setPeriod(b.dataset.hours);
  // T69: selector «Ozono / Temperatura». Cambia la magnitud pedida al servidor; el resto de filtros se conserva.
  for(const b of document.querySelectorAll('#magnitude-switch [data-magnitude]'))b.onclick=()=>{
    if(b.dataset.magnitude===magnitude)return;magnitude=b.dataset.magnitude;
    for(const o of document.querySelectorAll('#magnitude-switch [data-magnitude]')){const on=o===b;o.classList.toggle('selected',on);o.setAttribute('aria-checked',String(on));}
    refresh();
  };
  // Al activar «Zonas con mediciones» sin ninguna en la vista, el mapa se aleja hasta verlas todas.
  q('#coverage-toggle').onchange=e=>{drawCoverage();if(e.target.checked&&rows.length&&!inView())fitAll();};
  // «Mi organización» solo tiene sentido con una cuenta vinculada a una organización.
  // T55: sin cuenta solo se ve el mapa con las mediciones reales, sin la barra lateral (ni simuladas, ni capas, ni CSV).
  // La página empieza como invitado; con una sesión válida aparece la barra y el mapa recalcula su tamaño.
  const page=host.closest('.map-page');
  // ----------------------------------------------------------------
  //
  // # effects: lee o escribe el almacenamiento del navegador
  // k: Text, v: R --> store() --> None
  //
  // ----------------------------------------------------------------
  // Flecha para recoger la barra de filtros (solo hay barra con sesión). Se recuerda en este navegador.
  const store=(k,v)=>{try{if(v===undefined)return localStorage.getItem(k);localStorage.setItem(k,v);}catch(e){return null;}};
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // open: B --> setFilters()
  //
  // ----------------------------------------------------------------
  const setFilters=open=>{
    page?.classList.toggle('filters-collapsed',!open);const t=q('#filters-toggle');
    t.setAttribute('aria-expanded',String(open));t.ariaLabel=t.title=open?'Ocultar filtros':'Mostrar filtros';
    map.invalidateSize?.();
  };
  q('#filters-toggle').onclick=()=>{const open=page?.classList.contains('filters-collapsed');setFilters(open);store('aeriq.mapa.filtros',open?'visibles':'ocultos');};
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // asGuest()
  //
  // ----------------------------------------------------------------
  const asGuest=()=>{page?.classList.add('is-guest');if(q('#simulated-toggle').checked){q('#simulated-toggle').checked=false;hasFit=false;refresh();}};
  if(typeof AeriqAuth!=='undefined')AeriqAuth.session().then(s=>{
    if(!s?.user){asGuest();return;}
    page?.classList.remove('is-guest');q('#source-switch').hidden=!s.user.organizationId;map.invalidateSize?.();
    setFilters(store('aeriq.mapa.filtros')!=='ocultos');
  }).catch(asGuest);
  initMapSheet(page);
  for(const button of document.querySelectorAll('[data-source]'))button.onclick=()=>{source=button.dataset.source;hasFit=false;for(const b of document.querySelectorAll('[data-source]'))b.classList.toggle('selected',b===button);refresh();};q('#heat-toggle').onchange=drawZones;
  q('#marker-toggle').onchange=e=>{if(e.target.checked)pins.addTo(map);else map.removeLayer(pins);};
  q('#route-toggle').onchange=()=>drawRoute(true);q('#route-device').onchange=()=>drawRoute(true);
  q('#zoomin-map').onclick=()=>map.zoomIn();q('#zoomout-map').onclick=()=>map.zoomOut();
  // Buscador: cualquier ciudad, pueblo o dirección del mundo (Photon, datos de OpenStreetMap), con sugerencias.
  // Los lugares de las campañas de ejemplo de Gandia salen primero al instante.
  const LOCAL=[{name:'Campus UPV de Gandia',detail:'Gandia, Valencia',keys:['upv','campus','gandia','gandía','politec'],center:campus,zoom:16},
    {name:'Playa de Gandia',detail:'Gandia, Valencia',keys:['playa','platja'],center:[38.999,-.1589],zoom:16},
    {name:'Grau de Gandia',detail:'Gandia, Valencia',keys:['grau','grao'],center:[38.9922,-.1656],zoom:15}];
  const searchInput=q('#map-search'),results=q('#map-search-results');let found=[],active=-1,searchTimer=0,searchAbort=null;
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // closeResults()
  //
  // ----------------------------------------------------------------
  const closeResults=()=>{results.hidden=true;searchInput.setAttribute('aria-expanded','false');active=-1;};
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM), redibuja el mapa
  // place: Datos --> go()
  //
  // ----------------------------------------------------------------
  function go(place){
    closeResults();searchInput.value=place.name;
    if(place.bounds)map.fitBounds(place.bounds,{maxZoom:16});else map.setView(place.center,place.zoom||15);
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // message: Text --> paint()
  //
  // ----------------------------------------------------------------
  function paint(message){
    results.replaceChildren();
    if(!found.length){const li=document.createElement('li');li.className='empty';li.textContent=message||'No encontramos ese lugar. Prueba con otro nombre.';results.append(li);}
    found.forEach((place,i)=>{const li=document.createElement('li');li.role='option';li.id='place-'+i;li.setAttribute('aria-selected',String(i===active));
      const b=document.createElement('button');b.type='button';b.tabIndex=-1;const n=document.createElement('b');n.textContent=place.name;const d=document.createElement('span');d.textContent=place.detail;
      b.append(n,d);b.onclick=()=>go(place);li.append(b);results.append(li);});
    results.hidden=false;searchInput.setAttribute('aria-expanded','true');
    if(active>=0)searchInput.setAttribute('aria-activedescendant','place-'+active);else searchInput.removeAttribute('aria-activedescendant');
  }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // term: Text --> lookup() --> B
  //
  // ----------------------------------------------------------------
  async function lookup(term){
    const t=term.trim().toLowerCase();
    const local=LOCAL.filter(p=>p.keys.some(k=>t.includes(k)||k.startsWith(t)));
    found=local.slice();active=found.length?0:-1;if(t.length<2){t?paint():closeResults();return;}
    paint('Buscando…');
    searchAbort?.abort();searchAbort=new AbortController();
    try{
      const c=map.getCenter(),url=`https://photon.komoot.io/api/?q=${encodeURIComponent(term.trim())}&limit=6&lat=${c.lat.toFixed(3)}&lon=${c.lng.toFixed(3)}`;
      const data=await (await fetch(url,{signal:searchAbort.signal})).json();
      const remote=(data.features||[]).map(f=>{const p=f.properties||{},[lon,lat]=f.geometry.coordinates,e=p.extent;
        const name=[p.name||p.street,p.housenumber].filter(Boolean).join(' ')||p.city||'Lugar';
        const detail=[p.city&&p.city!==p.name?p.city:'',p.county||p.state,p.country].filter(Boolean).join(', ');
        return {name,detail,center:[lat,lon],zoom:p.type==='house'||p.osm_key==='highway'?17:14,bounds:e?[[e[3],e[0]],[e[1],e[2]]]:null};});
      // Fuera repetidos: mismo nombre y lugar, o «Oliva 1», «Oliva 2»… cuando ya está «Oliva».
      const seen=new Set(),names=new Set(remote.map(r=>r.name));
      const clean=remote.filter(r=>{const key=r.name+'|'+r.detail,base=r.name.replace(/\s+\d+$/,'');if(seen.has(key)||(base!==r.name&&names.has(base)))return false;seen.add(key);return true;});
      found=local.concat(clean.filter(r=>!local.some(l=>l.name===r.name))).slice(0,6);active=found.length?0:-1;paint();
    }catch(e){if(e.name!=='AbortError'){found=local;active=found.length?0:-1;paint('No se puede buscar ahora. Comprueba tu conexión.');}}
  }
  searchInput.addEventListener('input',()=>{clearTimeout(searchTimer);searchTimer=setTimeout(()=>lookup(searchInput.value),280);});
  searchInput.addEventListener('keydown',e=>{
    if(e.key==='ArrowDown'||e.key==='ArrowUp'){if(results.hidden||!found.length)return;e.preventDefault();active=(active+(e.key==='ArrowDown'?1:-1)+found.length)%found.length;paint();}
    else if(e.key==='Enter'){e.preventDefault();clearTimeout(searchTimer);if(found[active])go(found[active]);else lookup(searchInput.value);}
    else if(e.key==='Escape')closeResults();
  });
  document.addEventListener('click',e=>{if(!e.target.closest('.map-search-wrap'))closeResults();});
  q('#export-sensor').onclick=()=>{if(!selected){toast('Selecciona una medición pública.','warn');return;}const r=selected;const csv=AeriqDomain.csv([{...r,dispositivo:'Medición pública #'+r.id,campana:r.campaignId}]);const url=URL.createObjectURL(new Blob([csv],{type:'text/csv;charset=utf-8'}));const a=document.createElement('a');a.href=url;a.download='AERIQ-medicion-publica.csv';a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);};
  // Sin espera: tras un zoom el lienzo anterior quedaría a otra escala. Calcular la vista cuesta pocos milisegundos.
  // ================================================================
  // BLOQUE · Estaciones oficiales (T75/HU45)
  // Este bloque: capa aparte con las estaciones de las redes oficiales (Red Valenciana de Vigilancia, GVA), su último dato y la fuente.
  // No entra en la interpolación, la lista, el CSV ni el asistente; las unidades se muestran tal cual.
  // ================================================================
  const stationsLayer=L.layerGroup(),stationsToggle=q('#stations-toggle'),stationsNote=q('#stations-note');
  const stationsHelp=stationsNote?.textContent||'';
  let stationsCenter=null,stationsTicket=0;
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // s: Estacion --> stationIcon() --> Icono
  //
  // Rombo de la estación con su medición principal a la vista: el ozono si lo mide (es lo que mide AERIQ) y, si no,
  // el primer gas que traiga. El detalle de todos los gases y sus unidades sigue en la ventana emergente.
  //
  // ----------------------------------------------------------------
  const stationIcon=s=>{
    const main=s.readings.find(r=>r.gas==='o3')||s.readings[0];
    const box=document.createElement('div');const mark=document.createElement('span');mark.setAttribute('aria-hidden','true');box.append(mark);
    if(main){const value=document.createElement('b');value.textContent=`${main.label} ${Number(main.value).toLocaleString('es-ES',{maximumFractionDigits:0})}`;box.append(value);}
    return L.divIcon({className:'station-mark',html:box,iconSize:[22,22],iconAnchor:[11,11]});
  };
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // s: Estacion --> stationPopup() --> Elemento
  //
  // ----------------------------------------------------------------
  const stationPopup=s=>{
    const box=document.createElement('div');box.className='station-popup';
    const h=document.createElement('strong');h.textContent=s.name;box.append(h);
    const who=document.createElement('p');who.className='station-owner';who.textContent=['Estación oficial',s.owner].filter(Boolean).join(' · ');box.append(who);
    const dl=document.createElement('dl');
    for(const r of s.readings){const dt=document.createElement('dt'),dd=document.createElement('dd');dt.textContent=r.label;dd.textContent=`${Number(r.value).toLocaleString('es-ES',{maximumFractionDigits:1})} ${r.units}`;dl.append(dt,dd);}
    box.append(dl);
    const when=document.createElement('p');when.className='station-when';when.textContent='Último dato: '+AeriqDomain.when(s.updatedAt)+'. Los datos recientes pueden ser provisionales.';box.append(when);
    const src=document.createElement('p');src.className='station-source';
    // Fuente: la red oficial, con enlace a la ficha de la estación (solo enlaces https).
    src.append('Fuente: ');
    s.attribution.filter(a=>a.name).forEach((a,i)=>{if(i)src.append(', ');if(/^https:\/\//.test(a.url||'')){const link=document.createElement('a');link.href=a.url;link.target='_blank';link.rel='noopener';link.textContent=a.name;src.append(link);}else src.append(a.name);});
    box.append(src);
    return box;
  };
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red, redibuja el mapa
  // force: B --> loadStations()
  //
  // Consulta otra vez solo si el centro se ha movido más de ~10 km (el servidor redondea el centro a 0,1°).
  //
  // ----------------------------------------------------------------
  const loadStations=async(force=false)=>{
    if(!stationsToggle?.checked)return;
    const c=map.getCenter();
    if(!force&&stationsCenter&&AeriqDomain.distance([stationsCenter.lat,stationsCenter.lng],[c.lat,c.lng])<10000)return;
    stationsCenter=c;const ticket=++stationsTicket;stationsNote.textContent='Buscando estaciones oficiales…';
    try{
      const data=await Aeriq.estaciones_oficiales(c.lat,c.lng);if(ticket!==stationsTicket||!stationsToggle.checked)return;
      stationsLayer.clearLayers();
      for(const s of data.stations){
        L.marker([s.latitude,s.longitude],{icon:stationIcon(s),title:`Estación oficial ${s.name}`,keyboard:true,zIndexOffset:500}).bindPopup(stationPopup(s),{maxWidth:260,autoPanPaddingTopLeft:[16,150],autoPanPaddingBottomRight:[16,90]}).addTo(stationsLayer);
      }
      stationsNote.textContent=!data.available?`Estaciones oficiales no disponibles: ${data.reason}`
        :data.stations.length?`${data.stations.length} ${data.stations.length===1?'estación oficial':'estaciones oficiales'} a menos de 25 km. Fuente: ${data.sourceShort||data.source}. No se mezclan con las mediciones de AERIQ.`
        :'No hay estaciones oficiales con datos recientes a menos de 25 km del centro del mapa (solo hay datos de la Comunitat Valenciana).';
    }catch(e){if(ticket===stationsTicket){stationsCenter=null;stationsNote.textContent='No se han podido consultar las estaciones oficiales. Vuelve a intentarlo más tarde.';}}
  };
  if(stationsToggle)stationsToggle.onchange=()=>{
    if(stationsToggle.checked){stationsLayer.addTo(map);void loadStations(true);}
    else{stationsTicket++;stationsLayer.remove();stationsLayer.clearLayers();stationsCenter=null;stationsNote.textContent=stationsHelp;}
  };
  // La casilla viene marcada en mapa.html: las estaciones se piden nada más abrir el mapa.
  if(stationsToggle?.checked){stationsLayer.addTo(map);void loadStations(true);}
  map.on('moveend',()=>{drawZones();updateHint();void loadStations();});map.on('resize',drawZones);
  refresh();
  const timer=setInterval(()=>{if(!document.hidden)refresh();},30000);window.addEventListener('pagehide',()=>{clearInterval(timer);map.remove();},{once:true});
}
