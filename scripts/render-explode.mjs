/*
 * Fichero: render-explode.mjs
 * Autor: Codigo Norte
 * Descripción: Renderiza la tapa y la carcasa del sensor desde el GLB para la vista explosionada de la portada.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */

/* Genera src/web/assets/explode/sensor-{tapa,tapa-montada,tapa-encendida,carcasa}-{ancho}.webp y render.json a partir de
   src/web/assets/aeriq_sensor_3d.glb (nodos «Tapa» y «Carcasa», ya montados). Todas las pasadas usan la misma
   cámara y el mismo lienzo: la tapa y la carcasa, colocadas con su data-closed, componen el sensor cerrado exacto.
   «tapa-montada» es la tapa tal como se ve cerrada (sin las pestañas que quedan dentro de la carcasa).

   Requisitos (herramientas locales, nunca dependencias de la web):
     npm install --prefix .local-backups/test-tools three three-mesh-bvh --no-audit --no-fund
     Google Chrome instalado (se usa en modo headless por CDP).
   Uso, desde la raíz del repositorio:
     node scripts/render-explode.mjs                 # genera los recursos y muestra los atributos para index.html
     node scripts/render-explode.mjs --preview out.png [--pass cerrado|tapa|tapa-montada|tapa-encendida|carcasa] [--az 0] [--el 0] [--fast]   # una vista para ajustar
   Usa la GPU; si no hay, RENDER_SOFTWARE=1 fuerza el render por software (mucho más lento). */
import {spawn} from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const ROOT=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const OUT=path.join(ROOT,'src/web/assets/explode');
const THREE=path.join(ROOT,'.local-backups/test-tools/node_modules/three');
const BVH=path.join(ROOT,'.local-backups/test-tools/node_modules/three-mesh-bvh');
const CHROME=process.env.CHROME||[
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
  '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  '/usr/bin/google-chrome'
].find(p=>fs.existsSync(p));

/* Parámetros del render: encuadre, luz y tamaños de salida. */
const VIEW={
  azimuth:-62,       // grados alrededor del eje vertical (0 = de frente al lado largo)
  elevation:36,      // grados por encima del horizonte
  fov:16,            // grados: poca perspectiva, como una foto de producto
  canvas:[5200,3400],// px del lienzo común (el doble de la salida mayor: supersampling al reducir)
  fill:.9,           // fracción del lienzo que ocupa el sensor cerrado
  exposure:1.25,
  envIntensity:1,    // intensidad del estudio reflejado
  studio:{horizon:1.4,floorLow:.25,soft:9,strip:60,floor:2.2},  // luminancia (lineal): horizonte y suelo del fondo, softbox, tiras y rebote
  key:1.3,           // luz principal (la que proyecta las sombras propias)
  plastic:{rough:.42}, // rugosidad del plástico: satinado, como las fotos de producto (el GLB trae .63, mate y plano)
  ao:{edge:.0025,rays:32,blur:.0009,radius:.006,offset:.00002,power:1.6,base:.45}, // oclusión ambiental: rayos por vértice, alcance (m), separación y contraste
  logoOff:[.05,.055,.065],   // color base (lineal) del logo apagado: inserto esmerilado gris claro, como en las fotos
  logoOn:[.4,.68,1],         // color emisivo (lineal) del logo encendido: blanco azulado, como en las fotos
  logoGlow:4,               // intensidad emisiva del logo encendido (más alto se quema a blanco)
  shadowMap:4096,    // px del mapa de sombras propias (soportes, cavidad, borde de la tapa)
  softbox:1.2,         // intensidad del softbox rectangular de arriba (brillo amplio de foto de estudio)
  grain:{size:.00012,rough:.08,bump:.000004},  // grano del plástico: tamaño (m), variación de rugosidad y relieve (m)
  widths:[800,1400,2000],
  quality:.92
};

const args=process.argv.slice(2),arg=(k,d)=>{const i=args.indexOf(k);return i>=0?args[i+1]:d;};
const preview=arg('--preview',null),previewPass=arg('--pass','cerrado');
if(arg('--az',null)!==null)VIEW.azimuth=Number(arg('--az'));
if(arg('--el',null)!==null)VIEW.elevation=Number(arg('--el'));
if(args.includes('--fast'))VIEW.canvas=VIEW.canvas.map(v=>v/2); // solo para ajustar: sin supersampling
if(!fs.existsSync(THREE)||!fs.existsSync(BVH))fail('Faltan herramientas: npm install --prefix .local-backups/test-tools three three-mesh-bvh --no-audit --no-fund');
if(!CHROME)fail('No se encuentra Chrome; indica su ruta en la variable CHROME.');
// ----------------------------------------------------------------
//
// # effects: escribe en la consola
// msg: Text --> fail()
//
// ----------------------------------------------------------------
function fail(msg){console.error(msg);process.exit(1);}

/* Página de render: three.js por import map, sin nada que instalar en la web. */
const PAGE=`<!DOCTYPE html><meta charset="utf-8"><canvas id="c"></canvas>
<script type="importmap">{"imports":{"three":"/three/build/three.module.js","three/addons/":"/three/examples/jsm/","three-mesh-bvh":"/bvh/src/index.js"}}</script>
<script type="module">
import * as THREE from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {RectAreaLightUniformsLib} from 'three/addons/lights/RectAreaLightUniformsLib.js';
import {MeshBVH} from 'three-mesh-bvh';
import {TessellateModifier} from 'three/addons/modifiers/TessellateModifier.js';
const V=${JSON.stringify(VIEW)};
const canvas=document.getElementById('c');
const renderer=new THREE.WebGLRenderer({canvas,alpha:true,antialias:true,preserveDrawingBuffer:true});
renderer.setPixelRatio(1);renderer.setSize(V.canvas[0],V.canvas[1],false);renderer.setClearColor(0x000000,0);
renderer.shadowMap.enabled=true;renderer.shadowMap.type=THREE.PCFShadowMap;
renderer.toneMapping=THREE.NeutralToneMapping;renderer.toneMappingExposure=V.exposure;renderer.outputColorSpace=THREE.SRGBColorSpace;
const scene=new THREE.Scene();
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// studio() --> Datos
//
// ----------------------------------------------------------------
// Estudio fotográfico como entorno (lo que reflejan las superficies): fondo negro, un softbox grande con degradado y
// tiras estrechas muy brillantes. Con el plástico satinado, el softbox da el degradado de las caras planas y las tiras
// dibujan los filos de luz finos en cantos y redondeos, como en una foto de producto.
function studio(){
  const env=new THREE.Scene();
  { // fondo con degradado por altura: negro arriba, banda clara en el horizonte y suelo gris (la cara lateral lo refleja)
    const g=new THREE.SphereGeometry(20,48,32),p=g.attributes.position,c=[],S=V.studio;
    for(let i=0;i<p.count;i++){const y=p.getY(i)/20;const v=y>0?S.horizon*Math.pow(1-y,6):S.floorLow+(S.horizon-S.floorLow)*Math.pow(1+y,3);c.push(v,v,v);}
    g.setAttribute('color',new THREE.Float32BufferAttribute(c,3));
    env.add(new THREE.Mesh(g,new THREE.MeshBasicMaterial({vertexColors:true,side:THREE.BackSide}))); }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // w: R, h: R, dir: Datos, top: Datos, bottom: Datos, fade: Datos --> panel()
  //
  // ----------------------------------------------------------------
  // Panel con degradado vertical (más luz arriba que abajo); con fade, también se apaga suavemente hacia los lados,
  // para que no haya un filo duro que las normales con ruido del CAD conviertan en motas.
  const panel=(w,h,dir,top,bottom,fade=0)=>{
    const g=new THREE.PlaneGeometry(w,h,24,8),c=[];const p=g.attributes.position;
    for(let i=0;i<p.count;i++){const t=(p.getY(i)/h)+.5,x=Math.abs(p.getX(i)/w)*2,side=fade?1-THREE.MathUtils.smoothstep(x,1-fade,1):1,v=(bottom+(top-bottom)*t)*side;c.push(v,v,v);}
    g.setAttribute('color',new THREE.Float32BufferAttribute(c,3));
    const m=new THREE.Mesh(g,new THREE.MeshBasicMaterial({vertexColors:true,side:THREE.DoubleSide}));
    m.position.set(...new THREE.Vector3(...dir).normalize().multiplyScalar(10).toArray());m.lookAt(0,0,0);env.add(m);
  };
  const S=V.studio;
  // Direcciones calculadas como reflejo de la vista (azimut -62°, elevación 36°) en cada normal, para que cada luz
  // caiga sobre su zona: el modelo tiene las caras largas en ±X, los extremos en ±Z y la tapa arriba.
  panel(16,9,[.95,.55,.05],S.soft,S.soft*.3,.85);            // softbox a la derecha: la tapa recoge su borde difuminado (claro a la derecha, oscuro a la izquierda)
  panel(18,2.2,[-.59,.71,-.38],S.strip,S.strip*.6);     // redondeo tapa / cara larga: la línea de luz principal
  panel(10,1.6,[.71,.38,.59],S.strip*.45,S.strip*.3);   // redondeo tapa / extremo derecho
  panel(1.4,7,[-.38,-.59,.71],S.strip*.35,S.strip*.08); // esquina vertical redondeada de la derecha
  panel(14,6,[-.71,-.59,-.38],S.floor,S.floor*.2);      // cara larga: degradado gris, más claro arriba
  panel(8,6,[.71,-.59,.38],S.floor*1.6,S.floor*.4);     // extremo derecho: algo más claro que la cara larga
  return new THREE.PMREMGenerator(renderer).fromScene(env,.01).texture;
}
scene.environment=studio();
scene.environmentIntensity=V.envIntensity;
const key=new THREE.DirectionalLight(0xffffff,V.key);key.position.set(-1.2,2.4,1.6);scene.add(key,key.target);   // principal, arriba a la izquierda, con sombras
const gltf=await new GLTFLoader().loadAsync('/glb');
const model=gltf.scene;model.rotation.x=-Math.PI/2; // el GLB tiene Z hacia arriba
scene.add(model);model.updateMatrixWorld(true);
const tapa=model.getObjectByName('Tapa'),carcasa=model.getObjectByName('Carcasa');
// Plástico de la tapa y la carcasa: satinado (los paneles del estudio se ven como reflejos, no como luz plana), sombras
// propias, oclusión ambiental precalculada por vértice (rincones, uniones y cavidad) y un grano fino procedural
// (el GLB no trae UV) que varía un poco la rugosidad y el relieve como un plástico inyectado.
const NL=String.fromCharCode(10); // salto de línea para el GLSL (esta página vive dentro de una plantilla de Node)
const GRAIN=['varying vec3 vObjPos;','varying float vAO;',
  'float hash3(vec3 p){p=fract(p*.3183099+.1);p*=17.;return fract(p.x*p.y*p.z*(p.x+p.y+p.z));}',
  'float vnoise(vec3 x){vec3 i=floor(x),f=fract(x);f=f*f*(3.-2.*f);',
  '  return mix(mix(mix(hash3(i),hash3(i+vec3(1,0,0)),f.x),mix(hash3(i+vec3(0,1,0)),hash3(i+vec3(1,1,0)),f.x),f.y),',
  '             mix(mix(hash3(i+vec3(0,0,1)),hash3(i+vec3(1,0,1)),f.x),mix(hash3(i+vec3(0,1,1)),hash3(i+vec3(1,1,1)),f.x),f.y),f.z);}',
  'float grain(vec3 p){return .65*vnoise(p/'+V.grain.size.toFixed(6)+')+.35*vnoise(p/'+(V.grain.size*.45).toFixed(6)+');}',''].join(NL);
const BUMP=['#include <normal_fragment_maps>',
  '{ float hh=grain(vObjPos)*'+V.grain.bump.toFixed(8)+';vec3 dpdx=dFdx(-vViewPosition),dpdy=dFdy(-vViewPosition);',
  '  vec3 r1=cross(dpdy,normal),r2=cross(normal,dpdx);float det=dot(dpdx,r1);',
  '  vec3 g=sign(det)*(dFdx(hh)*r1+dFdy(hh)*r2);normal=normalize(abs(det)*normal-g); }'].join(NL);
// ----------------------------------------------------------------
//
// z: Datos --> AO() --> [ Datos ]
//
// ----------------------------------------------------------------
const AO=z=>['#include <aomap_fragment>',
  '{ float ao=pow(clamp(vAO,0.,1.),'+V.ao.power.toFixed(2)+')*mix('+V.ao.base.toFixed(2)+',1.,smoothstep('+z[0].toFixed(5)+','+z[1].toFixed(5)+',vObjPos.z));',
  '  reflectedLight.indirectDiffuse*=ao;reflectedLight.indirectSpecular*=mix(1.,ao,.85);reflectedLight.directDiffuse*=mix(1.,ao,.35); }'].join(NL);
// ----------------------------------------------------------------
//
// # effects: modifica la página (DOM)
// mesh: Datos --> bakeAO() --> Datos
//
// ----------------------------------------------------------------
// (base: luz que queda al pie de cada pieza; sube hasta 1 a tres cuartos de su altura, como la luz cenital de las fotos)
// Oclusión ambiental por vértice: rayos en el hemisferio de la normal contra la propia pieza (BVH). Cuanto más cerca
// choca un rayo, más oscurece. Muestras estratificadas con un giro distinto por vértice para que no haya bandas.
// La malla se subdivide antes (el CAD trae triángulos largos en las zonas planas y la oclusión por vértice haría rayas);
// los vértices repetidos se calculan una vez y al final se promedia por celdas (blur, en m) de orientación parecida,
// para quitar el ruido de los pocos rayos sin mezclar caras opuestas.
function bakeAO(mesh){
  const bvh=new MeshBVH(mesh.geometry); // los rayos van contra la malla original, más ligera
  const g=mesh.geometry=new TessellateModifier(V.ao.edge,8).modify(mesh.geometry);
  const pos=g.attributes.position,nor=g.attributes.normal,n=pos.count,R=V.ao.rays,far=V.ao.radius;
  const ao=new Float32Array(n),ray=new THREE.Ray(),cache=new Map(),q=v=>Math.round(v*2e5);
  const p=new THREE.Vector3(),nn=new THREE.Vector3(),t1=new THREE.Vector3(),t2=new THREE.Vector3();
  for(let i=0;i<n;i++){
    p.fromBufferAttribute(pos,i);nn.fromBufferAttribute(nor,i).normalize();
    const key=q(p.x)+','+q(p.y)+','+q(p.z)+','+Math.round(nn.x*50)+','+Math.round(nn.y*50)+','+Math.round(nn.z*50);
    if(cache.has(key)){ao[i]=cache.get(key);continue;}
    t1.set(Math.abs(nn.x)<.9?1:0,Math.abs(nn.x)<.9?0:1,0).cross(nn).normalize();t2.crossVectors(nn,t1);
    const spin=(i*.7548776662)%1;let occ=0;
    for(let k=0;k<R;k++){
      const u=(k+.5)/R,phi=2*Math.PI*((k*.618034+spin)%1),r=Math.sqrt(u),z=Math.sqrt(1-u);
      ray.origin.copy(p).addScaledVector(nn,V.ao.offset);
      ray.direction.copy(t1).multiplyScalar(r*Math.cos(phi)).addScaledVector(t2,r*Math.sin(phi)).addScaledVector(nn,z);
      const hit=bvh.raycastFirst(ray,THREE.DoubleSide,0,far);
      if(hit)occ+=1-.5*hit.distance/far;
    }
    ao[i]=1-occ/R;cache.set(key,ao[i]);
  }
  const c=V.ao.blur,sum=new Map(),pk=i=>Math.round(pos.getX(i)/c)+','+Math.round(pos.getY(i)/c)+','+Math.round(pos.getZ(i)/c)+','+Math.round(nor.getX(i)*1.5)+','+Math.round(nor.getY(i)*1.5)+','+Math.round(nor.getZ(i)*1.5);
  for(let i=0;i<n;i++){const k=pk(i),e=sum.get(k)||[0,0];e[0]+=ao[i];e[1]++;sum.set(k,e);}
  for(let i=0;i<n;i++){const e=sum.get(pk(i));ao[i]=e[0]/e[1];}
  g.setAttribute('aoV',new THREE.BufferAttribute(ao,1));
  return cache.size;
}
// ----------------------------------------------------------------
//
// mesh: Datos --> plastic()
//
// ----------------------------------------------------------------
function plastic(mesh){
  window.__baked=(window.__baked||0)+bakeAO(mesh);
  mesh.geometry.computeBoundingBox();const bb=mesh.geometry.boundingBox,zr=[bb.min.z,bb.min.z+(bb.max.z-bb.min.z)*.75]; // degradado hacia la base
  mesh.castShadow=mesh.receiveShadow=true;
  mesh.material.roughness=V.plastic.rough;
  mesh.material.onBeforeCompile=sh=>{
    sh.vertexShader='varying vec3 vObjPos;'+NL+'attribute float aoV;'+NL+'varying float vAO;'+NL+
      sh.vertexShader.replace('#include <begin_vertex>','#include <begin_vertex>'+NL+'vObjPos=position;vAO=aoV;');
    sh.fragmentShader=GRAIN+sh.fragmentShader
      .replace('#include <roughnessmap_fragment>','#include <roughnessmap_fragment>'+NL+'roughnessFactor=clamp(roughnessFactor+(grain(vObjPos)-.5)*'+V.grain.rough.toFixed(3)+',0.,1.);')
      .replace('#include <normal_fragment_maps>',BUMP)
      .replace('#include <aomap_fragment>',AO(zr));
  };
  mesh.material.needsUpdate=true;
}
const t0=performance.now();
tapa.traverse(o=>{if(o.isMesh&&o.material?.name!=='Logo azul hielo')plastic(o);});
carcasa.traverse(o=>{if(o.isMesh)plastic(o);});
console.log('Oclusión ambiental: '+window.__baked+' vértices en '+Math.round(performance.now()-t0)+' ms');
let logo=null;tapa.traverse(o=>{if(o.isMesh&&o.material?.name==='Logo azul hielo')logo=o;});
if(!logo)console.log('Aviso: el GLB no tiene el material «Logo azul hielo»; la tapa encendida saldrá igual que la apagada.');
// El inserto es plano y horizontal: con todo el reflejo del entorno se ve blanco. Se reduce para que domine su color.
if(logo){logo.material.envMapIntensity=.15;logo.material.roughness=.85;}
const logoColor=logo?logo.material.color.toArray():[.32,.61,.97];
const box=new THREE.Box3().setFromObject(model),center=box.getCenter(new THREE.Vector3()),size=box.getSize(new THREE.Vector3());
// Sombras del principal: cámara ortográfica ajustada al sensor.
{ const r=size.length()*.6;key.target.position.copy(center);key.position.copy(center).add(new THREE.Vector3(-1.2,2.4,1.6).normalize().multiplyScalar(r*3));
  key.castShadow=true;key.shadow.mapSize.set(V.shadowMap,V.shadowMap);Object.assign(key.shadow.camera,{left:-r,right:r,top:r,bottom:-r,near:r,far:r*5});
  key.shadow.camera.updateProjectionMatrix();key.shadow.bias=-.00005;key.shadow.normalBias=.00015;key.shadow.radius=3; }
// Softbox rectangular encima: el brillo ancho y suave que da a la tapa aspecto de foto de producto.
RectAreaLightUniformsLib.init();
{ const soft=new THREE.RectAreaLight(0xffffff,V.softbox,size.x*2.2,size.z*1.6);soft.position.copy(center).add(new THREE.Vector3(-.3*size.x,1.8*size.y+.04,.4*size.z));soft.lookAt(center);scene.add(soft); }
const cam=new THREE.PerspectiveCamera(V.fov,V.canvas[0]/V.canvas[1],.001,10);
const az=THREE.MathUtils.degToRad(V.azimuth),el=THREE.MathUtils.degToRad(V.elevation),dist=size.length()/(2*Math.tan(THREE.MathUtils.degToRad(V.fov)/2));
cam.position.set(center.x+dist*Math.cos(el)*Math.sin(az),center.y+dist*Math.sin(el),center.z+dist*Math.cos(el)*Math.cos(az));
cam.lookAt(center);
// Caja de los píxeles visibles (alfa > 8) del último render.
const gl=renderer.getContext();
// ----------------------------------------------------------------
//
// bbox() --> Datos
//
// ----------------------------------------------------------------
function bbox(){
  const [w,h]=V.canvas,px=new Uint8Array(w*h*4);gl.readPixels(0,0,w,h,gl.RGBA,gl.UNSIGNED_BYTE,px);
  let l=w,t=h,r=-1,b=-1;
  for(let y=0;y<h;y++)for(let x=0;x<w;x++)if(px[(y*w+x)*4+3]>8){const yy=h-1-y;if(x<l)l=x;if(x>r)r=x;if(yy<t)t=yy;if(yy>b)b=yy;}
  return r<0?null:{x:l,y:t,w:r-l+1,h:b-t+1};
}
// ----------------------------------------------------------------
//
// name: Text --> pass()
//
// ----------------------------------------------------------------
function pass(name){
  // «tapa-montada»: la carcasa solo escribe profundidad (invisible), así se ocultan las pestañas que quedan dentro.
  const occlude=name==='tapa-montada';
  tapa.visible=name!=='carcasa';carcasa.visible=name==='cerrado'||name==='carcasa'||occlude;
  carcasa.traverse(o=>{if(o.isMesh){o.material.colorWrite=!occlude;o.renderOrder=occlude?-1:0;}});
  if(logo){ // apagado: inserto oscuro sin emisión; encendido: el azul hielo del propio material, emitiendo
    const lit=name==='tapa-encendida';logo.material.color.setRGB(...(lit?logoColor:V.logoOff));
    logo.material.emissive.setRGB(...(lit?V.logoOn:[0,0,0]));logo.material.emissiveIntensity=lit?V.logoGlow:0;}
  renderer.render(scene,cam);
}
// Encuadre: se amplía la cámara hasta que el sensor cerrado ocupe «fill» del lienzo, y se centra.
pass('cerrado');let bb=bbox();
cam.zoom=Math.min(V.fill*V.canvas[0]/bb.w,V.fill*V.canvas[1]/bb.h);
cam.setViewOffset(V.canvas[0],V.canvas[1],(bb.x+bb.w/2-V.canvas[0]/2)*cam.zoom,(bb.y+bb.h/2-V.canvas[1]/2)*cam.zoom,V.canvas[0],V.canvas[1]);
cam.updateProjectionMatrix();
// ----------------------------------------------------------------
//
// # effects: redibuja el mapa
// b: Datos, width: R --> crop() --> Datos
//
// ----------------------------------------------------------------
async function crop(b,width){
  const src=await createImageBitmap(canvas,b.x,b.y,b.w,b.h,{resizeWidth:width,resizeHeight:Math.round(b.h*width/b.w),resizeQuality:'high'});
  const c=new OffscreenCanvas(src.width,src.height);c.getContext('2d').drawImage(src,0,0);
  const blob=await c.convertToBlob({type:'image/webp',quality:V.quality});
  const buf=new Uint8Array(await blob.arrayBuffer());let s='';for(let i=0;i<buf.length;i+=32768)s+=String.fromCharCode(...buf.subarray(i,i+32768));
  return {width:src.width,height:src.height,b64:btoa(s)};
}
window.renderAll=async previewOnly=>{
  pass('cerrado');const closed=bbox();
  if(previewOnly){pass(previewOnly);const b=bbox();return {closed:b,files:[{name:'preview',...(await crop(b,Math.min(b.w,1600)))}]};}
  const out={closed,pieces:{},files:[]};
  for(const name of ['tapa','tapa-montada','tapa-encendida','carcasa']){
    pass(name);const b=name.startsWith('tapa-')?out.pieces.tapa.box:bbox(); // las variantes de la tapa comparten recorte
    out.pieces[name]={box:b,cx:(b.x+b.w/2-closed.x)/closed.w,cy:(b.y+b.h/2-closed.y)/closed.h,cw:b.w/closed.w};
    for(const w of V.widths.filter(w=>w<=b.w).concat(V.widths.every(w=>w>b.w)?[b.w]:[]))out.files.push({name:name+'-'+w,piece:name,...(await crop(b,w))});
  }
  return out;
};
window.ready=true;
</script>`;

/* Servidor mínimo: la página, three.js y el GLB. */
const server=http.createServer((req,res)=>{
  const u=decodeURIComponent(req.url.split('?')[0]);
  let file=null,type='text/javascript';
  if(u==='/')return res.writeHead(200,{'content-type':'text/html; charset=utf-8'}).end(PAGE);
  if(u==='/glb'){file=path.join(ROOT,'src/web/assets/aeriq_sensor_3d.glb');type='model/gltf-binary';}
  else if(u.startsWith('/three/'))file=path.join(THREE,u.slice(7));
  else if(u.startsWith('/bvh/'))file=path.join(BVH,u.slice(5));
  if(!file||!file.startsWith(THREE)&&!file.startsWith(BVH)&&!file.endsWith('.glb')||!fs.existsSync(file))return res.writeHead(404).end();
  res.writeHead(200,{'content-type':type});fs.createReadStream(file).pipe(res);
});
await new Promise(r=>server.listen(0,'127.0.0.1',r));
const port=server.address().port;

/* Chrome headless por CDP. */
const profile=fs.mkdtempSync(path.join(os.tmpdir(),'aeriq-render-'));
const chrome=spawn(CHROME,['--headless=new','--remote-debugging-port=0','--user-data-dir='+profile,...(process.env.RENDER_SOFTWARE?['--enable-unsafe-swiftshader','--use-angle=swiftshader']:[]),'about:blank'],{stdio:['ignore','ignore','pipe']});
const wsUrl=await new Promise((res,rej)=>{let s='';chrome.stderr.on('data',d=>{s+=d;const m=s.match(/ws:\/\/[^\s]+/);if(m)res(m[0]);});setTimeout(()=>rej(new Error('Chrome no arrancó')),20000);});
const browser=new WebSocket(wsUrl);await new Promise(r=>browser.onopen=r);
let id=0;const pend=new Map();
browser.onmessage=e=>{const m=JSON.parse(e.data);if(m.id&&pend.has(m.id)){pend.get(m.id)(m);pend.delete(m.id);}
  if(m.method==='Runtime.consoleAPICalled')console.log('[página]',m.params.args.map(a=>a.value??a.description).join(' '));
  if(m.method==='Runtime.exceptionThrown')console.error('Error en la página:',m.params.exceptionDetails.exception?.description);};
// ----------------------------------------------------------------
//
// method: Datos, params: Opciones, session_id: N --> send() --> Datos
//
// ----------------------------------------------------------------
const send=(method,params={},sessionId)=>new Promise(r=>{const i=++id;pend.set(i,r);browser.send(JSON.stringify({id:i,method,params,sessionId}));});
const {result:{targetId}}=await send('Target.createTarget',{url:'about:blank'});
const {result:{sessionId}}=await send('Target.attachToTarget',{targetId,flatten:true});
await send('Runtime.enable',{},sessionId);
await send('Page.navigate',{url:`http://127.0.0.1:${port}/`},sessionId);
// ----------------------------------------------------------------
//
// x: R --> ev() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
const ev=async x=>{const r=await send('Runtime.evaluate',{expression:x,awaitPromise:true,returnByValue:true},sessionId);if(r.result?.exceptionDetails)throw new Error(r.result.exceptionDetails.exception?.description||'error');return r.result?.result?.value;};
for(let i=0;!(await ev('window.ready===true'));i++){if(i>120)fail('La página de render no terminó de cargar.');await new Promise(r=>setTimeout(r,250));}

try{
  const out=await ev(`renderAll(${preview?JSON.stringify(previewPass):'false'})`);
  if(preview){fs.writeFileSync(path.resolve(preview),Buffer.from(out.files[0].b64,'base64'));console.log('Vista previa:',path.resolve(preview),out.closed);}
  else{
    for(const f of out.files)fs.writeFileSync(path.join(OUT,`sensor-${f.name}.webp`),Buffer.from(f.b64,'base64'));
    const r4=v=>Math.round(v*1e4)/1e4;
    const meta={generado:new Date().toISOString().slice(0,10),fuente:'src/web/assets/aeriq_sensor_3d.glb',vista:VIEW,
      cerrado:{w:out.closed.w,h:out.closed.h,aspect:r4(out.closed.h/out.closed.w)},
      piezas:Object.fromEntries(Object.entries(out.pieces).map(([k,p])=>[k,{closed:[r4(p.cx),r4(p.cy),r4(p.cw)],w:p.box.w,h:p.box.h,
        anchos:out.files.filter(f=>f.piece===k).map(f=>f.width)}]))};
    fs.writeFileSync(path.join(OUT,'render.json'),JSON.stringify(meta,null,2)+'\n');
    console.log(`Generados ${out.files.length} archivos en ${path.relative(ROOT,OUT)}`);
    console.log(`data-closed-aspect="${meta.cerrado.aspect}" (en [data-xv-stage])`);
    for(const [k,p] of Object.entries(meta.piezas))console.log(`${k}: data-closed="${p.closed.join(' ')}" width="${p.w}" height="${p.h}" anchos=${p.anchos.join(',')}`);
  }
}finally{browser.close();chrome.kill();server.close();try{fs.rmSync(profile,{recursive:true,force:true});}catch{}}
