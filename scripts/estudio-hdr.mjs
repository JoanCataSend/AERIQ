/*
 * Fichero: estudio-hdr.mjs
 * Autor: Codigo Norte
 * Descripción: Genera el entorno de estudio (HDR equirectangular) que iluminan los visores 3D de la web.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */

/* AERIQ · Estudio fotográfico para los visores <model-viewer> (environment-image).
   Es el mismo planteamiento que scripts/render-explode.mjs: fondo negro con un horizonte claro, un softbox grande
   con degradado y tiras estrechas muy brillantes. El plástico satinado refleja el softbox como un degradado y las
   tiras como filos de luz en los redondeos (el plástico casi negro solo refleja un 4 %: por eso las luminancias altas), que es lo que hace que parezca una foto de producto.

   Coordenadas de model-viewer: Y arriba; el GLB no trae rotación, así que el sensor está de pie (largo en Y)
   con la tapa mirando a +Z, que es lo que ve la cámara por defecto (theta ≈ 0-25°, phi ≈ 86°). Las direcciones
   de cada panel se calcularon como reflejo de esa vista en las normales de la tapa y de sus redondeos.

   Sin dependencias: se evalúa cada píxel analíticamente y se escribe en Radiance RGBE con RLE.
     node scripts/estudio-hdr.mjs        → src/web/assets/estudio-aeriq.hdr */
import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const ROOT=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const OUT=path.join(ROOT,'src/web/assets/estudio-aeriq.hdr');
const W=1024,H=512;

/* Luminancias lineales (como VIEW.studio en render-explode.mjs). */
const S={horizon:1.1,floor:.22,soft:18,strip:60};
/* Paneles: dirección del centro, ancho y alto en el plano a distancia 1, luz arriba y abajo, y caída lateral. */
const PANELS=[
  {dir:[-.38,.12,.92],w:1.3,h:1.1,top:S.soft,bottom:S.soft*.08,fade:.75},  // softbox centrado en el reflejo de la tapa: degradado de arriba abajo
  {dir:[-.91,-.07,-.41],w:.14,h:3.2,top:S.strip,bottom:S.strip*.4},         // redondeo largo izquierdo de la tapa
  {dir:[.91,-.07,.41],w:.1,h:3.2,top:S.strip*.6,bottom:S.strip*.25},        // redondeo largo derecho, más suave
  {dir:[-.41,.91,.07],w:2.4,h:.16,top:S.strip*.7,bottom:S.strip*.7},        // redondeo del extremo superior
  {dir:[.2,.35,-.92],w:1.6,h:.12,top:S.strip*.35,bottom:S.strip*.35},       // contraluz: contorno al girarlo
  {dir:[.8,.3,.5],w:.9,h:1.1,top:S.soft*.5,bottom:S.soft*.08,fade:.8},      // relleno suave a la derecha
];

// ----------------------------------------------------------------
//
// v: R --> norm() --> [ Datos ]
//
// ----------------------------------------------------------------
const norm=v=>{const l=Math.hypot(...v);return v.map(x=>x/l);};
// ----------------------------------------------------------------
//
// a: Datos, b: Datos --> cross() --> [ Datos ]
//
// ----------------------------------------------------------------
const cross=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];
// ----------------------------------------------------------------
//
// a: Datos, b: Datos --> dot() --> Datos
//
// ----------------------------------------------------------------
const dot=(a,b)=>a[0]*b[0]+a[1]*b[1]+a[2]*b[2];
// ----------------------------------------------------------------
//
// a: Datos, b: Datos, x: R --> smooth() --> Datos
//
// ----------------------------------------------------------------
const smooth=(a,b,x)=>{const t=Math.min(1,Math.max(0,(x-a)/(b-a)));return t*t*(3-2*t);};
for(const p of PANELS){
  p.dir=norm(p.dir);
  p.right=norm(Math.abs(p.dir[1])>.95?cross([0,0,1],p.dir):cross([0,1,0],p.dir));
  p.up=cross(p.dir,p.right);
}

// ----------------------------------------------------------------
//
// d: Datos --> radiance() --> Datos
//
// ----------------------------------------------------------------
function radiance(d){
  // Fondo: negro arriba, banda clara en el horizonte y suelo gris (las caras verticales lo reflejan).
  const y=d[1];let v=y>0?S.horizon*Math.pow(1-y,6):S.floor+(S.horizon-S.floor)*Math.pow(1+y,3);
  for(const p of PANELS){
    const c=dot(d,p.dir);if(c<=0)continue;
    const x=dot(d,p.right)/c,yy=dot(d,p.up)/c;
    if(Math.abs(x)>p.w/2||Math.abs(yy)>p.h/2)continue;
    const t=yy/p.h+.5,side=p.fade?1-smooth(1-p.fade,1,Math.abs(x)/(p.w/2)):1;
    v=Math.max(v,(p.bottom+(p.top-p.bottom)*t)*side);
  }
  return v;
}

/* Mapeo equirectangular de three.js: u = atan2(z, x)/2π + .5 ; v = asin(y)/π + .5 (la fila 0 es arriba). */
const rows=[];
for(let j=0;j<H;j++){
  const lat=(.5-(j+.5)/H)*Math.PI,row=new Uint8Array(W*4);
  for(let i=0;i<W;i++){
    const lon=((i+.5)/W-.5)*2*Math.PI;
    const d=[Math.cos(lat)*Math.cos(lon),Math.sin(lat),Math.cos(lat)*Math.sin(lon)];
    const v=radiance(d);
    if(v<1e-32){row.set([0,0,0,0],i*4);continue;}
    const e=Math.ceil(Math.log2(v)+1e-9),m=v/Math.pow(2,e)*256; // RGBE en gris: los tres canales iguales
    const mm=Math.min(255,Math.floor(m));row.set([mm,mm,mm,e+128],i*4);
  }
  rows.push(row);
}

// ----------------------------------------------------------------
//
// row: Fila --> rle() --> Datos
//
// ----------------------------------------------------------------
/* RLE de Radiance («new style»): cabecera de línea 2,2,ancho y cada canal por separado. */
function rle(row){
  const out=[2,2,W>>8,W&255];
  for(let ch=0;ch<4;ch++){
    const b=new Uint8Array(W);for(let i=0;i<W;i++)b[i]=row[i*4+ch];
    let i=0;
    while(i<W){
      let run=1;while(i+run<W&&run<127&&b[i+run]===b[i])run++;
      if(run>=3){out.push(128+run,b[i]);i+=run;continue;}
      let n=0;const start=i;
      while(i<W&&n<128){let r=1;while(i+r<W&&r<3&&b[i+r]===b[i])r++;if(r>=3)break;i++;n++;}
      out.push(n,...b.subarray(start,start+n));
    }
  }
  return Buffer.from(out);
}

const head=Buffer.from('#?RADIANCE\n# AERIQ: estudio de producto (scripts/estudio-hdr.mjs)\nFORMAT=32-bit_rle_rgbe\n\n-Y '+H+' +X '+W+'\n','ascii');
fs.writeFileSync(OUT,Buffer.concat([head,...rows.map(rle)]));
console.log(path.relative(ROOT,OUT),(fs.statSync(OUT).size/1024).toFixed(0)+' KB');
