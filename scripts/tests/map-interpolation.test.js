/*
 * Fichero: map-interpolation.test.js
 * Autor: Codigo Norte
 * Descripción: Prueba del mapa en jsdom: zonas estimadas, zonas sin datos y radio de interpolación (doc/interpolacion.md).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

process.env.TZ='UTC'; // fechas deterministas: la web muestra la hora local
/* T25 · Prueba DOM del mapa: zonas estimadas (círculos del radio, no cuadrados), datos insuficientes, sin datos,
   radio configurable, consulta de un punto y ruta del sensor en «Mi organización».
   Ejecuta public-map.js en jsdom con un doble de Leaflet (proyección lineal de 1 m por píxel) y un lienzo falso
   que guarda la imagen pintada. No renderiza píxeles reales. */
'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const {JSDOM,VirtualConsole}=require(path.resolve(process.argv[2]||'.local-backups/test-tools/node_modules/jsdom'));
const root=path.resolve(__dirname,'../../src/web'),domain=require(path.join(root,'aeriq-domain.js'));
// ----------------------------------------------------------------
//
// wait() --> Datos
//
// ----------------------------------------------------------------
const wait=()=>new Promise(r=>setTimeout(r,35));
// Los arrays creados dentro de jsdom tienen otro prototipo: se comparan como JSON.
// ----------------------------------------------------------------
//
// v: R --> plain() --> Datos
//
// ----------------------------------------------------------------
const plain=v=>JSON.parse(JSON.stringify(v));
const base={campaignId:1,unidad:'ppb',simulado:true,zona:'Campus',radio_m:30,umbral_medio:60,umbral_alto:100};
// ----------------------------------------------------------------
//
// m: Fila --> stamp() --> Text
//
// ----------------------------------------------------------------
const stamp=m=>`2026-11-10 ${String(12+Math.floor(m/60)).padStart(2,'0')}:${String(m%60).padStart(2,'0')}:00.000`;
// Caso denso: la rejilla 5 × 3 de la simulación. Caso disperso: un punto aislado a ~170 m.
const O3=[38,42,47,51,56,61,66,72,78,84,91,97,103,108,114],dense=[];
for(let i=0;i<3;i++)for(let j=0;j<5;j++)dense.push({...base,id:i*5+j+1,latitud:38.996651+i*0.0001,longitud:-0.166009+j*0.00013,valor:O3[i*5+j],capturada_en:stamp((i*5+j)*20)});
const isolated={...base,id:99,latitud:38.9982,longitud:-0.1662,valor:70,capturada_en:stamp(400)};
// Vista falsa de 800 × 600 px a 1 m por píxel, centrada en el campus.
const W=800,H=600,DLAT=1/111320,DLNG=DLAT/Math.cos(38.99675*Math.PI/180),TOP=38.99675+H/2*DLAT,LEFT=-0.16575-W/2*DLNG;
// ----------------------------------------------------------------
//
// opciones: Opciones --> toLatLng() --> Datos
//
// ----------------------------------------------------------------
const toLatLng=([x,y])=>({lat:TOP-y*DLAT,lng:LEFT+x*DLNG});
// Colores RGB del lienzo → estado y color de la leyenda.
const STATE={'104,109,107':'insuficiente','33,156,114':'#219c72','242,201,76':'#f2c94c','238,162,45':'#eea22d','227,91,93':'#e35b5d'};
// Rampa continua: entre dos paradas puede haber cualquier mezcla (verde→amarillo, amarillo→ámbar o ámbar→rojo).
const RAMP=[[[33,156,114],[242,201,76]],[[242,201,76],[238,162,45]],[[238,162,45],[227,91,93]]];
// ----------------------------------------------------------------
//
// rgb: [N, N, N] --> onRamp() --> B
//
// ----------------------------------------------------------------
const onRamp=rgb=>RAMP.some(([a,b])=>{let k=0;for(let i=1;i<3;i++)if(Math.abs(b[i]-a[i])>Math.abs(b[k]-a[k]))k=i;const t=(rgb[k]-a[k])/(b[k]-a[k]);return t>=0&&t<=1&&[0,1,2].every(i=>Math.abs(a[i]+(b[i]-a[i])*t-rgb[i])<=2);});

// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// measurements: [ Fila ], opciones: Opciones --> page() --> Datos
//
// ----------------------------------------------------------------
async function page(measurements,{organization=false,mine=measurements,temps=[],stations=null}={}){
  const errors=[],handlers={},paint={image:null,shown:null,arcs:[]},routes=[],ends=[],asked=[],groups=[],stationCalls=[];const vc=new VirtualConsole();vc.on('jsdomError',e=>{if(!e.message.includes('navigation'))errors.push(e.message);});
  const dom=new JSDOM(fs.readFileSync(path.join(root,'mapa.html'),'utf8'),{url:'http://localhost/mapa.html',runScripts:'outside-only',pretendToBeVisual:true,virtualConsole:vc});
  const w=dom.window;
  w.matchMedia=()=>({matches:false});w.requestAnimationFrame=f=>w.setTimeout(f,0);w.URL.createObjectURL=()=> 'blob:test';w.URL.revokeObjectURL=()=>{};
  w.HTMLElement.prototype.scrollIntoView=()=>{};
  // Lienzo falso: borrar descarta lo pintado; putImageData guarda la imagen de la rejilla.
  // La primera imagen de cada pintado es la capa de datos; la segunda, la copia de pantalla con el acabado del borde.
  // arc guarda los radios del recorte redondo.
  w.HTMLCanvasElement.prototype.getContext=function(){return {clearRect(){paint.image=null;paint.shown=null;paint.arcs=[];},drawImage(){},
    putImageData(image){if(!paint.image)paint.image=image;else paint.shown=image;},beginPath(){},moveTo(){},fill(){},arc(x,y,r){paint.arcs.push(r);},
    // ----------------------------------------------------------------
    //
    // width: R, height: R --> createImageData() --> Datos
    //
    // ----------------------------------------------------------------
    createImageData(width,height){return {width,height,data:new Uint8ClampedArray(width*height*4)};}};};
  // ----------------------------------------------------------------
  //
  // layer() --> Datos
  //
  // ----------------------------------------------------------------
  const layer=()=>({addTo(){return this;},on(){return this;},setView(){return this;},addLayer(){},fitBounds(){},panTo(){},removeLayer(){},zoomIn(){},zoomOut(){},remove(){},bindTooltip(text){this.tooltip=text;return this;},bindPopup(content){this.popup=content;return this;}});
  w.L={tileLayer:layer,latLngBounds:layer,DomUtil:{setPosition(){}},
    circleMarker:(position,options)=>{assert.equal(options.bubblingMouseEvents,false);const m=layer();m.position=position;m.addTo=function(g){if(g&&g.route)ends.push(this);return this;};return m;},
    polyline:(points,options)=>({addTo(){routes.push({points,options});return this;}}),
    marker:(position,options)=>{const m=layer();m.position=position;m.options=options;m.addTo=function(g){(g.items||(g.items=[])).push(this);return this;};return m;},
    divIcon:options=>options,
    map:()=>{const m=layer();m.on=(event,handler)=>{handlers[event]=handler;return m;};
      m.getCenter=()=>({lat:TOP-H*DLAT/2,lng:LEFT+W*DLNG/2});m.getSize=()=>({x:W,y:H});m.getBounds=()=>({contains:([lat,lng])=>lat<=TOP&&lat>=TOP-H*DLAT&&lng>=LEFT&&lng<=LEFT+W*DLNG});m.containerPointToLatLng=toLatLng;m.latLngToContainerPoint=([lat,lng])=>({x:(lng-LEFT)/DLNG,y:(TOP-lat)/DLAT});m.containerPointToLayerPoint=()=>({x:0,y:0});
      m.createPane=()=>{const d=w.document.createElement('div');w.document.body.append(d);return d;};return m;},
    layerGroup:(()=>{let n=0;return ()=>{const g=layer();g.route=n++===1;g.clearLayers=()=>{g.items=[];if(g.route){routes.length=0;ends.length=0;}};groups.push(g);return g;};})()};
  w.fetch=async url=>{
    const u=new URL(url,'http://localhost/');if(u.searchParams.get('action')==='map')asked.push(u.searchParams.get('magnitude')||'ozono');
    // T75: estaciones oficiales (Red Valenciana de Vigilancia por medio del servidor).
    if(u.searchParams.get('action')==='stations'){stationCalls.push([u.searchParams.get('lat'),u.searchParams.get('lon')]);return {ok:true,status:200,headers:{get:()=> 'application/json'},json:async()=>stations};}
    // T69: con magnitude=temperatura el servidor devuelve la temperatura del sensor, sin umbrales.
    const data=u.searchParams.get('magnitude')==='temperatura'?{measurements:temps,truncated:false,magnitude:'temperatura'}:u.pathname==='/public.php'?{measurements,truncated:false}:u.pathname==='/portal.php'?{measurements:mine,truncated:false}
      :u.pathname==='/auth.php'?{ok:true,csrf:'test',user:organization?{organizationId:1}:null}:[];
    return {ok:true,status:200,headers:{get:()=> 'application/json'},json:async()=>data};
  };
  for(const script of w.document.querySelectorAll('script[src]')){
    const src=script.getAttribute('src');if(src.startsWith('http'))continue;
    vm.runInContext(fs.readFileSync(path.join(root,src),'utf8'),dom.getInternalVMContext(),{filename:src});
  }
  await wait();
  // ----------------------------------------------------------------
  //
  // s: Text --> q() --> Datos
  //
  // ----------------------------------------------------------------
  const q=s=>w.document.querySelector(s);
  // Puntos pintados de la rejilla, con su centro en coordenadas y su color.
  // ----------------------------------------------------------------
  //
  // cells() --> Datos
  //
  // ----------------------------------------------------------------
  const cells=()=>{
    const out={colour:[],grey:[]},img=paint.image;if(!img)return out;
    // Rejilla de 4 px con 4 px de margen fuera de la vista (T60: ya no hay difuminado que recortar).
    const step=4,margin=80;assert.equal(img.width,Math.ceil((W+2*margin)/step));
    for(let k=0;k<img.width*img.height;k++){
      const d=img.data;if(!d[k*4+3])continue;
      const rgb=[d[k*4],d[k*4+1],d[k*4+2]],state=STATE[rgb.join(',')]||(onRamp(rgb)?'mezcla':null);assert(state,'color fuera de la rampa en el lienzo');
      const c=toLatLng([(k%img.width+.5)*step-margin,(Math.floor(k/img.width)+.5)*step-margin]),cell={centre:[c.lat,c.lng],colour:state};
      (state==='insuficiente'?out.grey:out.colour).push(cell);
    }
    return out;
  };
  // ----------------------------------------------------------------
  //
  // lat: R, lng: R --> click() --> Datos
  //
  // ----------------------------------------------------------------
  const click=(lat,lng)=>{handlers.click({latlng:{lat,lng}});return q('#map-info').textContent;};
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // value: R --> setRadius()
  //
  // ----------------------------------------------------------------
  const setRadius=value=>{q('#radius-range').value=String(value);q('#radius-range').dispatchEvent(new w.Event('input',{bubbles:true}));};
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // sel: Text, checked: B --> change()
  //
  // ----------------------------------------------------------------
  const change=(sel,checked)=>{const el=q(sel);if(checked!==undefined)el.checked=checked;el.dispatchEvent(new w.Event('change'));};
  return {w,q,cells,click,setRadius,change,routes,ends,errors,asked,groups,stationCalls,handlers,image:()=>paint.image,shown:()=>paint.shown,arcs:()=>paint.arcs,canvas:()=>q('canvas.map-zones'),close:()=>w.close()};
}

(async()=>{
  // Una sola medición: nunca se colorea; solo «datos insuficientes» alrededor.
  let p=await page([isolated]),c=p.cells();
  assert.equal(c.colour.length,0);assert(c.grey.length>0);
  // Con mediciones el estado se oculta (la leyenda ya explica gris y sin color); solo vuelve con un aviso.
  assert(p.q('#map-loading').hidden);
  assert(p.click(isolated.latitud,isolated.longitud).includes('Datos insuficientes'));
  assert(p.click(isolated.latitud,isolated.longitud).includes('1 posición en 30 m; hacen falta 3.'));
  // La zona es un círculo del radio, no un cuadrado: todo lo pintado está a ≤ 30 m y el disco está lleno.
  // Un cuadrado de 60 m de lado llegaría a ~42 m en las esquinas.
  const far=c.grey.map(cell=>domain.distance(cell.centre,[isolated.latitud,isolated.longitud]));
  assert(Math.max(...far)<=30);assert(Math.max(...far)>28);
  const disc=Math.PI*30*30/16;assert(Math.abs(c.grey.length-disc)/disc<.05,`${c.grey.length} puntos para un disco de ~${Math.round(disc)}`);
  // El lienzo de las zonas no recibe toques.
  assert(p.q('canvas.map-zones'));assert.equal(p.q('canvas.map-zones').parentElement.style.pointerEvents,'none');
  // Mapa público: sin sensor identificado no hay control de ruta.
  assert(p.q('#route-control').hidden);
  // T55: sin sesión solo se ve el mapa (sin barra lateral) y con mediciones reales.
  assert(p.q('.map-page').classList.contains('is-guest'));assert.equal(p.q('#simulated-toggle').checked,false);
  assert.deepEqual(p.errors,[]);p.close();

  // Denso + aislado: color donde hay soporte, gris en el borde y junto al punto aislado, nada más lejos.
  const rows=[...dense,isolated],support=domain.support(rows);
  p=await page(rows);c=p.cells();
  assert(c.colour.length>0&&c.grey.length>0);
  // Cada punto coincide con el cálculo directo en su centro: el valor se estima donde se pinta.
  for(const cell of c.colour)assert(domain.estimate(cell.centre,support,30).valor!==null);
  for(const cell of c.grey)assert.equal(domain.estimate(cell.centre,support,30).motivo,'insuficiente');
  // Nada pintado, ni de color ni gris, queda a más del radio de una medición.
  for(const cell of [...c.colour,...c.grey])assert(domain.estimate(cell.centre,support,30).cercana<=30);
  // Los colores salen de los umbrales de la campaña.
  // Los colores salen de la rampa de la campaña: con 38–114 ppb llega al rojo y pasa por amarillo y ámbar.
  const tones=c.colour.map(cell=>cell.colour);assert(tones.includes('#e35b5d'),'el máximo es rojo');
  assert(tones.includes('mezcla'),'entre zonas el color pasa en degradado');
  // Pantalla: sin el gris de «datos insuficientes» y con el borde desvanecido hasta transparente.
  {const shown=p.shown(),data=p.image();assert.equal(shown.data.length,data.data.length);
   let grey=0,soft=0,full=0,far=0;
   for(let k=0;k<shown.data.length/4;k++){const al=shown.data[k*4+3];if(!al)continue;
     if(shown.data[k*4]===104&&shown.data[k*4+1]===109&&shown.data[k*4+2]===107)grey++;
     if(al<150)soft++;else full++;
     const cc=toLatLng([(k%shown.width+.5)*4-80,(Math.floor(k/shown.width)+.5)*4-80]);if(domain.estimate([cc.lat,cc.lng],support,30).cercana>30+12)far++;}
   assert.equal(grey,0,'no se pinta el gris');assert(full>0&&soft>0,'interior opaco y borde desvanecido');
   assert.equal(far,0,'el desvanecido no se aleja más de unos metros del radio');
   assert.equal(p.arcs().length,0,'sin recorte duro');}
  // T60: entre zonas de distinto nivel el color pasa en degradado, sin difuminar el lienzo.
  assert(c.colour.some(cell=>cell.colour==='mezcla'),'hay transición de color entre niveles');
  assert.equal(p.canvas().style.filter,'','el lienzo no lleva difuminado');
  // La leyenda dibuja la misma rampa y marca los umbrales de la campaña.
  assert.deepEqual([...p.q('#legend-ticks').children].map(s=>s.textContent),['60','100']);
  assert(p.q('.map-legend .scale-strip').style.background.includes('linear-gradient'));
  assert.equal(p.q('#legend-thresholds').textContent,'Moderado desde 60 ppb · alto desde 100 ppb.');
  const at30=c.colour.length;
  assert.equal(p.q('#radius-value').textContent,'30 m');assert(p.q('#radius-reset').hidden);

  // Consulta de un punto: estimación, datos insuficientes o sin datos; no cambia la medición seleccionada.
  let text=p.click(38.9967,-0.1658);
  assert(text.includes('Punto consultado'));assert(text.includes('Estimación: 59,6 ppb · bajo'));assert(text.includes('Valor interpolado, no medido · datos simulados.'));
  assert.equal(p.q('#selected-id').textContent,'—');
  text=p.click(38.9990,-0.1640);assert(text.includes('Sin datos'));assert(text.includes('Sin datos no significa aire limpio.'));
  text=p.click(isolated.latitud,isolated.longitud);assert(text.includes('Datos insuficientes'));

  // El radio es configurable entre 20 y 100 m (T61): la cobertura crece o se reduce, y se puede volver al de la campaña.
  assert.equal(p.q('#radius-range').min,'20');assert.equal(p.q('#radius-range').max,'100');
  p.setRadius(50);c=p.cells();
  assert(c.colour.length>at30);assert.equal(p.q('#radius-value').textContent,'50 m');assert(!p.q('#radius-reset').hidden);
  assert(p.q('#radius-note').textContent.includes('no se guarda'));
  for(const cell of c.colour)assert(domain.estimate(cell.centre,support,50).valor!==null);
  for(const cell of [...c.colour,...c.grey])assert(domain.estimate(cell.centre,support,50).cercana<=50);
  // La consulta abierta se recalcula con el radio nuevo.
  assert(p.q('#map-info').textContent.includes('1 posición en 50 m'));
  p.setRadius(20);assert(p.cells().colour.length<at30);
  p.q('#radius-reset').click();assert.equal(p.cells().colour.length,at30);assert(p.q('#radius-reset').hidden);assert.equal(p.q('#radius-value').textContent,'30 m');

  // Capa desactivada: no se pinta nada.
  p.change('#heat-toggle',false);
  assert.equal(p.cells().colour.length+p.cells().grey.length,0);
  assert.deepEqual(p.errors,[]);p.close();

  // Muchos puntos dispersos (~100 m entre sí): cada uno con su círculo gris, sin recorte ni color.
  const many=[];for(let i=0;i<20;i++)for(let j=0;j<20;j++)many.push({...base,id:i*20+j+1,latitud:38.995+i*0.001,longitud:-0.17+j*0.0013,valor:60,capturada_en:stamp(0)});
  p=await page(many);c=p.cells();
  assert.equal(c.colour.length,0);assert(c.grey.length>0);assert(!p.q('#map-loading').textContent.includes('Zonas recortadas'));
  assert.deepEqual(p.errors,[]);p.close();

  // Sin mediciones: todo queda sin datos y la consulta lo dice.
  p=await page([]);
  assert.equal(p.cells().colour.length+p.cells().grey.length,0);
  assert(p.click(38.9967,-0.1658).includes('No hay mediciones publicadas.'));
  assert.deepEqual(p.errors,[]);p.close();

  // Ruta del sensor en «Mi organización»: posiciones en orden de captura, tramos partidos por huecos > 10 min.
  // ----------------------------------------------------------------
  //
  // id: N, name: Text --> sensor() --> Datos
  //
  // ----------------------------------------------------------------
  const sensor=(id,name)=>({dispositivo_id:id,dispositivo:name});
  const walk=[
    {...dense[2],...sensor(7,'sensor Norte'),id:201,capturada_en:'2026-11-10 12:02:00.000'},
    {...dense[0],...sensor(7,'sensor Norte'),id:200,capturada_en:'2026-11-10 12:00:00.000'},
    {...dense[4],...sensor(7,'sensor Norte'),id:202,capturada_en:'2026-11-10 12:05:00.000'},
    {...dense[14],...sensor(7,'sensor Norte'),id:203,capturada_en:'2026-11-10 12:40:00.000'},
    {...dense[13],...sensor(7,'sensor Norte'),id:204,capturada_en:'2026-11-10 12:41:00.000'},
    {...dense[5],...sensor(3,'sensor Albufera'),id:300,capturada_en:'2026-11-10 12:00:00.000'}];
  p=await page(dense,{organization:true,mine:walk});
  assert(p.q('#route-control').hidden,'en «Públicos» no hay ruta');
  assert(!p.q('.map-page').classList.contains('is-guest'),'con sesión aparece la barra lateral');
  p.q('[data-source="mine"]').click();await wait();
  assert(!p.q('#route-control').hidden);
  assert.deepEqual([...p.q('#route-device').options].map(o=>o.textContent),['sensor Albufera','sensor Norte']);
  assert(p.q('#route-device').disabled);assert.equal(p.routes.length,0);
  p.q('#route-device').value='7';p.change('#route-toggle',true);
  assert(!p.q('#route-device').disabled);
  assert.equal(p.routes.length,2,'el hueco de 35 minutos parte la ruta en dos tramos');
  assert.deepEqual(plain(p.routes[0].points),[[dense[0].latitud,dense[0].longitud],[dense[2].latitud,dense[2].longitud],[dense[4].latitud,dense[4].longitud]]);
  assert.deepEqual(plain(p.routes[1].points),[[dense[14].latitud,dense[14].longitud],[dense[13].latitud,dense[13].longitud]]);
  assert(p.routes.every(r=>r.options.pane==='aeriq-ruta'&&r.options.interactive===false));
  assert.equal(p.ends.length,2);assert(p.ends[0].tooltip.startsWith('Inicio · 10 nov 2026, 12:00'));assert(p.ends[1].tooltip.startsWith('Última posición · 10 nov 2026, 12:41'));
  assert(p.q('#route-note').textContent.startsWith('5 posiciones en 2 tramos.'));assert(/^Distancia recorrida: \d/.test(p.q('#route-distance').textContent),'HU39: se muestra la distancia recorrida');assert(!p.q('#legend-route').hidden);
  // Otro sensor: su ruta sustituye a la anterior. Con una sola posición no hay línea, solo el punto de inicio.
  p.q('#route-device').value='3';p.change('#route-device');
  assert.equal(p.routes.length,0);assert.equal(p.ends.length,1);assert(p.q('#route-note').textContent.startsWith('1 posición en 1 tramo.'));assert.equal(p.q('#route-distance').textContent,'','con una sola posición no hay distancia');
  // La ficha de una medición de la organización nombra su sensor.
  p.change('#route-toggle',false);assert.equal(p.ends.length,0);assert.equal(p.q('#route-distance').textContent,'');assert(p.q('#legend-route').hidden);
  p.q('#map-sensor-list button').click();assert(p.q('#map-info').textContent.includes('sensor Norte'));
  // Volver a «Públicos» oculta el control.
  p.q('[data-source="all"]').click();await wait();assert(p.q('#route-control').hidden);
  assert.deepEqual(p.errors,[]);p.close();
  // T54: al abrir el mapa los puntos están apagados y las zonas, difuminadas.
  const valencia={...base,id:500,zona:'Valencia',latitud:39.4699,longitud:-0.3763,valor:50,capturada_en:stamp(10)};
  p=await page([...dense,valencia]);
  assert.equal(p.q('#marker-toggle').checked,false,'los puntos de medición no salen por defecto');
  assert.equal(p.q('#heat-toggle').checked,true);
  assert.equal(p.canvas().style.filter,'','T60: sin difuminado');
  // T53: con mediciones en la vista no hay aviso; el filtro marca y lista los lugares con datos.
  assert(p.q('#coverage-hint').hidden);assert(p.q('#coverage-list').hidden);assert(p.q('#legend-coverage').hidden);
  p.change('#coverage-toggle',true);
  const places=[...p.q('#coverage-list').querySelectorAll('button')].map(b=>b.textContent);
  assert.deepEqual(places,['Campus15 mediciones','Valencia1 medición']);
  assert(!p.q('#legend-coverage').hidden);
  p.change('#coverage-toggle',false);assert(p.q('#coverage-list').hidden);assert(p.q('#legend-coverage').hidden);
  assert.deepEqual(p.errors,[]);p.close();
  // Vista sin mediciones: el mapa lo dice y ofrece ver las zonas con mediciones.
  p=await page([valencia]);
  assert(!p.q('#coverage-hint').hidden);assert.equal(p.q('#coverage-hint-text').textContent,'No hay mediciones en esta vista.');
  p.q('#coverage-hint-action').click();
  assert(p.q('#coverage-toggle').checked);assert.equal(p.q('#coverage-list').querySelectorAll('button').length,1);
  assert.deepEqual(p.errors,[]);p.close();
  // Periodo sin mediciones: el aviso ofrece ver todo el periodo.
  p=await page([]);
  assert.equal(p.q('#coverage-hint-text').textContent,'No hay mediciones en este periodo.');
  p.q('#coverage-hint-action').click();await wait();
  assert.equal(p.q('#public-period').value,'0');assert.equal(p.q('[data-hours="0"]').getAttribute('aria-checked'),'true');
  assert.deepEqual(p.errors,[]);p.close();
  // T69: selector «Ozono / Temperatura». La temperatura tiene su escala en grados, sin niveles ni umbrales.
  {const temps=dense.map((r,i)=>({...r,id:900+i,unidad:'°C',valor:12+i,umbral_medio:null,umbral_alto:null}));
  p=await page(dense,{temps});
  assert.equal(p.q('#legend-title').textContent,'Nivel de ozono');assert.deepEqual(p.asked,['ozono']);
  const ozonePixels=[...p.image().data].length;assert(ozonePixels>0);
  p.q('#magnitude-switch [data-magnitude="temperatura"]').click();await wait();
  assert.deepEqual(p.asked,['ozono','temperatura']);assert.equal(p.q('#magnitude-switch [data-magnitude="temperatura"]').getAttribute('aria-checked'),'true');
  assert.equal(p.q('#legend-title').textContent,'Temperatura del sensor');assert(p.q('#legend-levels').hidden);
  assert.deepEqual([...p.q('#legend-ticks').children].map(s=>s.textContent),['0 °C','10 °C','20 °C','30 °C','40 °C']);
  assert.equal(p.q('#legend-thresholds').textContent,'Temperatura medida en el sensor, no la del aire. Datos simulados.');
  // El lienzo usa la escala de grados: ningún píxel tiene los colores de nivel del ozono.
  const img=p.image(),seen=new Set();for(let k=0;k<img.width*img.height;k++)if(img.data[k*4+3])seen.add(`${img.data[k*4]},${img.data[k*4+1]},${img.data[k*4+2]}`);
  assert(seen.size>1,'hay zonas de temperatura pintadas');for(const c of ['33,156,114','238,162,45','227,91,93'])assert(!seen.has(c),'sin colores de nivel de ozono');
  const text=p.click(38.9967,-0.1658);assert(text.includes('Temperatura del sensor')&&text.includes('°C')&&!text.includes('ppb'),text);
  // Volver a ozono deja el mapa como estaba.
  p.q('#magnitude-switch [data-magnitude="ozono"]').click();await wait();
  assert.deepEqual(p.asked,['ozono','temperatura','ozono']);assert.equal(p.q('#legend-title').textContent,'Nivel de ozono');assert(!p.q('#legend-levels').hidden);
  assert.deepEqual([...p.q('#legend-ticks').children].map(s=>s.textContent),['60','100']);
  assert.deepEqual(p.errors,[]);p.close();}
  // T75: estaciones oficiales aparte: icono propio, gases con sus unidades y la fuente; no tocan las zonas de AERIQ.
  {const station={id:1,name:'Gandia',owner:'Generalitat Valenciana',latitude:38.968,longitude:-0.19,attribution:[{name:'Red Valenciana de Vigilancia y Control de la Contaminación Atmosférica',url:'https://rvvcca.pica.gva.es/es/estacion/46131002-gandia'}],
    readings:[{gas:'o3',label:'O₃',value:62.4,units:'µg/m³',at:'2026-12-15 11:00:00'},{gas:'pm10',label:'PM10',value:18,units:'µg/m³',at:'2026-12-15 11:00:00'}],updatedAt:'2026-12-15 11:00:00'};
  const p=await page(dense,{stations:{available:true,source:'Red Valenciana de Vigilancia y Control de la Contaminación Atmosférica (Generalitat Valenciana)',sourceShort:'RVVCCA · GVA',stations:[station]}});const before=JSON.stringify(p.cells());
  // Activas por defecto: se consultan al abrir el mapa, sin tocar la casilla.
  await wait();assert(p.q('#stations-toggle').checked,'activas por defecto');
  assert.equal(p.stationCalls.length,1);const marks=p.groups.flatMap(g=>g.items||[]).filter(m=>m.options?.icon?.className==='station-mark');
  assert.equal(marks.length,1);assert.deepEqual(plain(marks[0].position),[38.968,-0.19]);
  assert.equal(marks[0].options.icon.html.textContent,'O₃ 62','la medición principal se ve en el mapa');
  const text=marks[0].popup.textContent;assert(text.includes('Estación oficial · Generalitat Valenciana')&&text.includes('62,4 µg/m³')&&text.includes('PM10')&&text.includes('Fuente: Red Valenciana de Vigilancia'),text);
  assert.equal(marks[0].popup.querySelector('.station-source a').href,'https://rvvcca.pica.gva.es/es/estacion/46131002-gandia','enlace a la ficha oficial');
  assert(p.q('#stations-note').textContent.startsWith('1 estación oficial')&&p.q('#stations-note').textContent.includes('Fuente: RVVCCA · GVA'));assert.equal(JSON.stringify(p.cells()),before,'las estaciones no cambian las zonas');
  // Moverse poco no vuelve a consultar.
  p.handlers.moveend();await wait();assert.equal(p.stationCalls.length,1);
  p.change('#stations-toggle',false);assert(p.q('#stations-note').textContent.startsWith('Estaciones de las redes oficiales'));
  p.change('#stations-toggle',true);await wait();assert.equal(p.stationCalls.length,2,'volver a activarlas consulta de nuevo');
  assert.deepEqual(p.errors,[]);p.close();
  // Sin clave en el servidor: el mapa sigue y se explica.
  const off=await page(dense,{stations:{available:false,reason:'Las estaciones oficiales no están configuradas en este servidor.',stations:[]}});
  await wait();assert(off.q('#stations-note').textContent.includes('no están configuradas'));assert.deepEqual(off.errors,[]);off.close();}
  console.log('AERIQ mapa OK: zonas circulares del radio, datos insuficientes, sin datos, radio 20–100 m, degradado, ozono/temperatura, consulta de punto y ruta del sensor.');
  console.log('AERIQ mapa OK: sin puntos por defecto, zonas en degradado sin difuminar y «Zonas con mediciones» con aviso de vista vacía.');
})().catch(e=>{console.error(e);process.exit(1);});
