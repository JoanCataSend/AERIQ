/*
 * Fichero: sensor-explode.js
 * Autor: Codigo Norte
 * Descripción: Vista explosionada 3D del sensor en la portada («Cinco piezas. Un llavero.»).
 * Fecha: 2026-11-29
 * Copyright (c) 2026 Codigo Norte
 */

/* AERIQ · Vista explosionada del sensor con GSAP + ScrollTrigger (implementación propia).
   La escena es CSS 3D: cada pieza es un plano con su foto real, colocado en X, Y y Z dentro de una escena con
   perspectiva que se inclina y gira hasta una vista de tres cuartos. Cada plano compensa casi todo el giro para
   que la foto (ya tomada en tres cuartos) no se deforme; las posiciones, la profundidad y el orden sí son 3D.
   - Scroll fijado y reversible (ScrollTrigger, scrub). El despiece reacciona a la velocidad y vuelve con un muelle.
   - Etiquetas 01–05 con línea SVG que se dibuja; su posición se calcula en cada fotograma sin solaparse.
   - Pasar el cursor, tocar o enfocar una pieza la aísla: las demás se atenúan y las vecinas se separan.
   - Movimiento reducido o GSAP sin cargar: sensor abierto y quieto. Sin JS: columna estática del CSS. */
'use strict';
(function(){
  const root=document.querySelector('[data-xv]');
  if(!root)return;

  /* Parámetros del efecto: todo lo que se ajusta está aquí. */
  const CONFIG={
    runway:1200,            // px de scroll con la sección fijada (puntero fino)
    runwayTouch:820,        // px de scroll con la sección fijada (táctil)
    scrub:.9,               // s que tarda el despiece en alcanzar al scroll
    perspective:1600,       // px de perspectiva de la escena
    tilt:22,                // grados de inclinación final (rotateX)
    turn:-34,               // grados de giro final (rotateY): vista de tres cuartos
    zoomStart:1.7,         // escala del sensor cerrado al empezar
    zoomEnd:1,              // escala final de la escena (el tamaño abierto lo ajusta measure())
    gap:.06,                // hueco entre piezas abiertas (fracción de la unidad u)
    depth:.3,               // separación en profundidad entre piezas (fracción de u)
    shift:.12,              // desplazamiento de la pila hacia las etiquetas (fracción del ancho del escenario)
    openBy:.78,             // fracción del scroll en la que el sensor queda abierto del todo
    billboard:.82,          // parte del giro que compensa cada foto (1 = siempre de frente)
    stagger:[0,.12,.2,.28,0], // retraso de cada pieza (tapa y carcasa se abren primero)
    open:.38,               // a partir de esta apertura se puede aislar una pieza
    reveal:{start:.3,step:.1,span:.15}, // etiquetas: inicio, paso entre ellas y duración (fracción del scroll)
    velocity:1,             // reacción a la velocidad del scroll (0 = sin efecto elástico)
    overshoot:[-.18,.5],    // límites de la separación extra por velocidad
    wobble:6,               // grados máximos de giro extra por velocidad
    settle:'elastic.out(1, 0.38)', // vuelta al reposo tras un tirón
    lift:.05,               // separación de las vecinas al aislar una pieza (fracción de u)
    activeScale:1.05,       // escala de la pieza aislada
    labelGap:14,            // px mínimos entre etiquetas
    mobile:'(max-width: 780px)'
  };

  const q=s=>root.querySelector(s),qa=s=>[...root.querySelectorAll(s)];
  const stage=q('[data-xv-stage]'),scene=q('[data-xv-scene]'),body=q('[data-xv-body]'),pin=q('.xv-pin');
  const closed=q('[data-xv-closed]'),front=q('[data-xv-front]'),svg=q('[data-xv-lines]'),list=q('[data-xv-callouts]');
  const legend=q('[data-xv-legend]'),dots=qa('[data-xv-dot]');
  if(!stage||!scene||!body)return;
  const SVGNS='http://www.w3.org/2000/svg';
  const clamp=(a,b,v)=>Math.min(b,Math.max(a,v)),clamp01=v=>clamp(0,1,v);
  const easeInOut=p=>p<.5?2*p*p:1-Math.pow(-2*p+2,2)/2;
  const mq=s=>{try{return Boolean(window.matchMedia&&window.matchMedia(s).matches);}catch{return false;}};
  const nums=(s,n)=>(s||'').trim().split(/\s+/).map(Number).slice(0,n);

  // Piezas en orden de montaje, de arriba abajo: tapa, SparkFun, batería, sensor (sobre la rejilla), carcasa.
  const layers=qa('[data-xv-layer]').map((el,i)=>{
    const id=el.dataset.xvLayer,[ax,ay]=nums(el.dataset.anchor||'.9 .5',2),closedSpec=el.dataset.closed?nums(el.dataset.closed,3):null;
    const callout=q(`[data-xv-callout="${id}"]`);
    let line=null,dot=null,group=null;
    if(svg){
      group=document.createElementNS(SVGNS,'g');line=document.createElementNS(SVGNS,'polyline');dot=document.createElementNS(SVGNS,'circle');
      dot.setAttribute('r','3.5');group.append(line,dot);group.style.opacity='0';svg.append(group);
    }
    return {el,id,i,sprite:el.querySelector('.xv-sprite'),img:el.querySelector('.xv-img'),lidOn:el.querySelector('.xv-lid-on'),
      w:Number(el.dataset.w)||.3,ax,ay,closedSpec,callout,group,line,dot,name:callout?.querySelector('h3')?.textContent||'',
      note:callout?.querySelector('p')?.textContent||'',x:0,y:0,cx:0,cy:0,cs:1,h:0,ch:0,len:0,shown:false};
  });
  const n=layers.length,mid=(n-1)/2,carcasa=layers[n-1],frontSprite=front?.querySelector('.xv-sprite');
  if(!n)return;

  const st={progress:0,extra:0,wobble:0,lifts:layers.map(()=>0),reveals:layers.map(()=>0)};
  let geo=null,mode='static',touch=false,hoverIdx=-1,focusIdx=-1,pinnedIdx=-1,activeIdx=-1,isOpen=false,hoverSuppressed=false;
  let mm=null,settleTimer=0,frame=0,legendIdx=-2,resizeObs=null;
  const off=[];
  const on=(target,type,fn,opts)=>{if(!target)return;target.addEventListener(type,fn,opts);off.push(()=>target.removeEventListener(type,fn,opts));};
  const tween=(target,vars)=>{if(typeof gsap!=='undefined')return gsap.to(target,vars);Object.keys(vars).forEach(k=>{if(k in target)target[k]=vars[k];});vars.onUpdate?.();return null;};

  /* Medidas: unidad u (ancho de referencia de las carcasas), posiciones abiertas y cerradas de cada pieza. */
  function measure(){
    const W=stage.clientWidth,H=stage.clientHeight;
    if(!W||!H){geo=null;return;}
    const mobile=mq(CONFIG.mobile);
    stage.style.setProperty('--xv-persp',CONFIG.perspective+'px');
    geo={u:Math.min(W*(mobile?1.18:1),H*1.1),W,H,mobile,ox:0,oy:0,x0:0};
    place(geo.u);
    // La perspectiva amplía las piezas cercanas: se mide la pila abierta ya proyectada y se ajusta u (dos pasadas).
    for(let pass=0;pass<2;pass++){
      const box=openBox(),k=Math.min(1,H*(mobile?.96:.92)/box.h,W*(mobile?.98:.9)/box.w);
      if(k>.995)break;
      place(geo.u*k);
    }
    const box=openBox();
    geo.ox=box.sx-box.cx+(mobile?0:CONFIG.shift*W);geo.oy=box.sy-box.cy;
    // Cerrado, el sensor empieza en el centro de la página; al abrirse se desplaza hacia su columna.
    const br=body.getBoundingClientRect();geo.x0=mobile?0:br.left+br.width/2-box.sx;
    layers.forEach(L=>{L.ch=L.callout?.offsetHeight||0;});
    if(svg){const r=body.getBoundingClientRect();svg.setAttribute('viewBox',`0 0 ${Math.round(r.width)} ${Math.round(r.height)}`);}
  }
  // Fija la unidad u y calcula la posición abierta (pila centrada) y la cerrada (dentro de la carcasa) de cada pieza.
  function place(u){
    geo.u=u;stage.style.setProperty('--u',u+'px');
    const gap=CONFIG.gap*u,total=layers.reduce((s,L)=>s+L.el.offsetHeight,0)+gap*(n-1);
    let y=-total/2;
    const wc=.5*u,hc=wc*577/1324; // caja del sensor cerrado (las carcasas comparten recorte con sensor-cerrado)
    layers.forEach(L=>{
      L.h=L.el.offsetHeight;L.y=y+L.h/2;y+=L.h+gap;
      if(L.closedSpec){const [cx,cy,cw]=L.closedSpec;L.cx=(cx-.5)*wc;L.cy=(cy-.5)*hc;L.cs=cw*wc/(L.w*u);}
      else{L.cx=0;L.cy=0;L.cs=1;}
    });
  }
  // Caja en pantalla de la pila abierta del todo (sin desplazamiento ni efectos), y centro del escenario.
  function openBox(){
    const saved=[st.progress,st.extra,st.wobble,geo.ox,geo.oy],lifts=st.lifts.slice();
    st.progress=1;st.extra=0;st.wobble=0;st.lifts.fill(0);geo.ox=0;geo.oy=0;
    render(true);
    let l=Infinity,t=Infinity,r=-Infinity,b=-Infinity;
    layers.forEach(L=>{const q=L.img.getBoundingClientRect();l=Math.min(l,q.left);t=Math.min(t,q.top);r=Math.max(r,q.right);b=Math.max(b,q.bottom);});
    const sr=stage.getBoundingClientRect();
    [st.progress,st.extra,st.wobble,geo.ox,geo.oy]=saved;lifts.forEach((v,i)=>{st.lifts[i]=v;});
    return {w:r-l,h:b-t,cx:(l+r)/2,cy:(t+b)/2,sx:sr.left+sr.width/2,sy:sr.top+sr.height/2};
  }

  /* Un fotograma: escena, piezas, pared frontal, sensor cerrado, etiquetas y leyenda. */
  function render(probe){
    if(!probe)frame=0;
    if(!geo)return;
    const p=clamp01(st.progress),e=easeInOut(clamp01((p-.02)/(CONFIG.openBy-.02))),b=CONFIG.billboard;
    const tilt=CONFIG.tilt*e,turn=CONFIG.turn*e+st.wobble*e,zoom=CONFIG.zoomStart+(CONFIG.zoomEnd-CONFIG.zoomStart)*e,spread=1+st.extra;
    const tx=geo.x0*(1-e)+geo.ox*e;
    scene.style.transform=`translate3d(${tx.toFixed(1)}px,${(geo.oy*e).toFixed(1)}px,0) rotateX(${tilt.toFixed(3)}deg) rotateY(${turn.toFixed(3)}deg) scale(${zoom.toFixed(4)})`;
    const counter=`rotateY(${(-turn*b).toFixed(3)}deg) rotateX(${(-tilt*b).toFixed(3)}deg)`;
    const local=layers.map((L,i)=>{const d=CONFIG.stagger[i]||0;return clamp01((e-d)/(1-d));});
    // La carcasa baja primero; las piezas internas salen de su sitio dentro de ella.
    const kC=local[n-1]*spread,carcY=carcasa.y*kC;
    let maxInnerZ=0;
    layers.forEach((L,i)=>{
      const k=local[i]*spread,inner=Boolean(L.closedSpec);
      const startY=inner?carcY+L.cy:0,startX=inner?L.cx:0;
      const x=startX*(1-k);
      const y=startY+(L.y-startY)*k+st.lifts[i]*geo.u*e;
      const z=(n-1-i)*.6+(mid-i)*CONFIG.depth*geo.u*k; // base mínima para que nunca coincidan dos planos
      if(inner)maxInnerZ=Math.max(maxInnerZ,z);
      const s=(L.cs+(1-L.cs)*Math.min(1,local[i]))*(i===activeIdx&&isOpen?CONFIG.activeScale:1);
      L.el.style.transform=`translate(-50%,-50%) translate3d(${x.toFixed(2)}px,${y.toFixed(2)}px,${z.toFixed(2)}px) scale(${s.toFixed(4)})`;
      if(L.sprite)L.sprite.style.transform=counter;
    });
    if(front){
      // Copia recortada de la pared delantera de la carcasa: tapa las piezas mientras siguen dentro.
      const z=maxInnerZ+1.2,fade=1-clamp01((local[3]-.3)/.2);
      front.style.transform=`translate(-50%,-50%) translate3d(0px,${(carcasa.y*kC+st.lifts[n-1]*geo.u*e).toFixed(2)}px,${z.toFixed(2)}px)`;
      front.style.opacity=fade.toFixed(3);front.style.visibility=fade>0?'visible':'hidden';
      if(frontSprite)frontSprite.style.transform=counter;
    }
    if(probe)return;
    if(closed){const o=1-clamp01(p/.05);closed.style.opacity=o.toFixed(3);closed.style.visibility=o>0?'visible':'hidden';closed.style.transform=`translate(-50%,-50%) translate(${tx.toFixed(1)}px,${(geo.oy*e).toFixed(1)}px) scale(${zoom.toFixed(4)})`;}
    const R=CONFIG.reveal;
    layers.forEach((L,i)=>{st.reveals[i]=clamp01((p-(R.start+i*R.step))/R.span);});
    if(layers[0].lidOn)layers[0].lidOn.style.opacity=st.reveals[0].toFixed(3);
    const nowOpen=e>=CONFIG.open;
    if(nowOpen!==isOpen){isOpen=nowOpen;applyActive();}
    if(geo.mobile)drawLegend();else drawCallouts();
  }
  const schedule=()=>{if(!frame)frame=requestAnimationFrame(()=>render());}; // rAF pasa un tiempo: no es «probe»

  /* Etiquetas: cada una se alinea con su pieza; si dos chocan, la de abajo baja y, si no caben, suben desde el final. */
  function drawCallouts(){
    if(!list||!svg)return;
    const br=body.getBoundingClientRect(),lr=list.getBoundingClientRect();
    const colX=lr.left-br.left,colTop=lr.top-br.top,colH=lr.height,gap=CONFIG.labelGap;
    const items=layers.map(L=>{
      const r=L.img.getBoundingClientRect();
      return {L,ax:r.left-br.left+r.width*L.ax,ay:r.top-br.top+r.height*L.ay,top:0};
    });
    items.forEach(it=>{it.top=it.ay-colTop-11;});
    for(let i=1;i<n;i++)items[i].top=Math.max(items[i].top,items[i-1].top+items[i-1].L.ch+gap);
    items[n-1].top=Math.min(items[n-1].top,colH-items[n-1].L.ch);
    for(let i=n-2;i>=0;i--)items[i].top=Math.min(items[i].top,items[i+1].top-gap-items[i].L.ch);
    items.forEach((it,i)=>{
      const L=it.L,r=st.reveals[i],y=it.top+colTop+11,elbow=colX-26,endX=colX-8;
      if(L.callout){
        L.callout.style.transform=`translate3d(${((1-r)*14).toFixed(1)}px,${it.top.toFixed(1)}px,0)`;
        L.callout.style.opacity=r.toFixed(3);
        const shown=r>.5;if(shown!==L.shown){L.shown=shown;L.callout.classList.toggle('is-shown',shown);}
      }
      if(!L.line)return;
      L.group.style.opacity=r>0?'1':'0';
      if(r<=0)return;
      const pts=[[it.ax,it.ay],[elbow,y],[endX,y]];
      const len=Math.hypot(elbow-it.ax,y-it.ay)+(endX-elbow);
      L.line.setAttribute('points',pts.map(pt=>pt[0].toFixed(1)+','+pt[1].toFixed(1)).join(' '));
      L.line.style.strokeDasharray=len.toFixed(1);
      L.line.style.strokeDashoffset=(len*(1-r)).toFixed(1);
      L.dot.setAttribute('cx',it.ax.toFixed(1));L.dot.setAttribute('cy',it.ay.toFixed(1));
      L.dot.style.opacity=clamp01(r*3).toFixed(3);
    });
  }

  /* Leyenda contextual (móvil): la pieza aislada o, si no hay, la última que se ha abierto. */
  function drawLegend(){
    if(!legend)return;
    let idx=activeIdx>=0&&isOpen?activeIdx:-1;
    if(idx<0)st.reveals.forEach((r,i)=>{if(r>.5)idx=i;});
    if(idx===legendIdx)return;
    legendIdx=idx;
    const L=layers[idx];
    q('[data-xv-legend-num]').textContent=L?String(idx+1).padStart(2,'0'):'';
    q('[data-xv-legend-name]').textContent=L?L.name:'Desliza para abrir el sensor pieza a pieza.';
    q('[data-xv-legend-note]').textContent=L?L.note:'';
    dots.forEach((d,i)=>{d.classList.toggle('is-on',i===idx);d.setAttribute('aria-pressed',String(i===pinnedIdx));});
  }

  /* Aislamiento: fijada (clic/toque) > enfocada (teclado) > bajo el cursor. */
  function updateActive(){
    const idx=pinnedIdx>=0?pinnedIdx:focusIdx>=0?focusIdx:hoverIdx;
    if(idx===activeIdx){syncPressed();return;}
    activeIdx=idx;applyActive();
  }
  // aria-pressed refleja solo la pieza fijada (clic, toque o Intro), aunque el foco ya la aislara.
  function syncPressed(){
    layers.forEach((L,i)=>L.el.setAttribute('aria-pressed',String(i===pinnedIdx)));
    dots.forEach((d,i)=>d.setAttribute('aria-pressed',String(i===pinnedIdx)));
  }
  function applyActive(){
    const idx=isOpen?activeIdx:-1;
    root.classList.toggle('is-isolating',idx>=0);
    layers.forEach((L,i)=>{
      L.el.classList.toggle('is-active',i===idx);L.el.setAttribute('aria-pressed',String(i===pinnedIdx));
      L.callout?.classList.toggle('is-active',i===idx);L.group?.classList.toggle('is-active',i===idx);
    });
    const target={};
    layers.forEach((L,i)=>{target[i]=idx<0||i===idx?0:i<idx?-CONFIG.lift:CONFIG.lift;});
    const calm=mode==='static'&&mq('(prefers-reduced-motion: reduce)');
    tween(st.lifts,Object.assign(target,{duration:calm?0:idx>=0?1.1:.6,ease:idx>=0?'elastic.out(1, 0.5)':'power3.out',overwrite:true,onUpdate:schedule}));
    legendIdx=-2;schedule();
  }

  layers.forEach((L,i)=>{
    on(L.el,'click',()=>{pinnedIdx=pinnedIdx===i?-1:i;updateActive();});
    on(L.el,'focus',()=>{focusIdx=i;updateActive();});
    on(L.el,'blur',()=>{if(focusIdx===i)focusIdx=-1;updateActive();});
    on(L.el,'pointerenter',e=>{if(e.pointerType!=='mouse'||hoverSuppressed)return;hoverIdx=i;updateActive();});
    on(L.el,'pointerleave',e=>{if(e.pointerType!=='mouse')return;if(hoverIdx===i)hoverIdx=-1;updateActive();});
    on(L.callout,'pointerenter',e=>{if(e.pointerType!=='mouse')return;hoverIdx=i;updateActive();});
    on(L.callout,'pointerleave',e=>{if(e.pointerType!=='mouse')return;if(hoverIdx===i)hoverIdx=-1;updateActive();});
  });
  dots.forEach((d,i)=>on(d,'click',()=>{pinnedIdx=pinnedIdx===i?-1:i;updateActive();}));
  // Tras un scroll, el cursor queda sobre otra pieza: se vuelve a leer al moverlo.
  on(root,'pointermove',e=>{
    if(!hoverSuppressed||e.pointerType!=='mouse')return;
    hoverSuppressed=false;const hit=e.target.closest?.('[data-xv-layer]');hoverIdx=hit?layers.findIndex(L=>L.el===hit):-1;updateActive();
  });
  on(stage,'click',e=>{if(!e.target.closest('[data-xv-layer]')&&pinnedIdx>=0){pinnedIdx=-1;updateActive();}});
  on(root,'keydown',e=>{if(e.key==='Escape'&&pinnedIdx>=0){pinnedIdx=-1;updateActive();}});

  /* Velocidad del scroll: separación y giro extra, que vuelven con un muelle al parar. */
  function onScrollUpdate(self){
    if(hoverIdx>=0){hoverIdx=-1;hoverSuppressed=true;updateActive();}
    if(!CONFIG.velocity)return;
    const v=self.getVelocity()*CONFIG.velocity*(touch?.6:1);
    gsap.to(st,{extra:clamp(CONFIG.overshoot[0],CONFIG.overshoot[1],v/2600),wobble:clamp(-CONFIG.wobble,CONFIG.wobble,v/450),
      duration:.22,ease:'power2.out',overwrite:'auto',onUpdate:schedule});
    clearTimeout(settleTimer);
    settleTimer=setTimeout(()=>gsap.to(st,{extra:0,wobble:0,duration:1.5,ease:CONFIG.settle,overwrite:'auto',onUpdate:schedule}),140);
  }

  function setStatic(){
    mode='static';root.classList.add('is-static');root.classList.remove('is-pinned');
    st.progress=1;st.extra=0;st.wobble=0;measure();render();
  }

  function refresh(){measure();render();}
  root.classList.add('xv-ready');
  if(typeof ResizeObserver!=='undefined'){resizeObs=new ResizeObserver(()=>{if(mode==='static')refresh();});resizeObs.observe(stage);}
  layers.forEach(L=>{if(L.img&&!L.img.complete)on(L.img,'load',()=>{if(mode==='static')refresh();else if(typeof ScrollTrigger!=='undefined')ScrollTrigger.refresh();},{once:true});});
  document.fonts?.ready?.then(()=>{if(geo)refresh();}).catch(()=>{});

  if(typeof gsap==='undefined'||typeof ScrollTrigger==='undefined'){
    setStatic();
  }else{
    gsap.registerPlugin(ScrollTrigger);
    ScrollTrigger.config({ignoreMobileResize:true});
    // aeriq.css usa scroll-behavior:smooth; al recalcular, ScrollTrigger mueve el scroll y con él suave mide mal.
    const html=document.documentElement;
    const plainScroll=()=>{html.style.scrollBehavior='auto';},restoreScroll=()=>{html.style.scrollBehavior='';};
    ScrollTrigger.addEventListener('refreshInit',plainScroll);ScrollTrigger.addEventListener('refresh',restoreScroll);
    off.push(()=>{ScrollTrigger.removeEventListener('refreshInit',plainScroll);ScrollTrigger.removeEventListener('refresh',restoreScroll);});
    mm=gsap.matchMedia();
    mm.add({
      fine:'(pointer: fine) and (prefers-reduced-motion: no-preference)',
      coarse:'(pointer: coarse) and (prefers-reduced-motion: no-preference)',
      reduce:'(prefers-reduced-motion: reduce)'
    },ctx=>{
      const {reduce,coarse}=ctx.conditions;
      if(reduce||(!coarse&&!ctx.conditions.fine)){setStatic();return()=>root.classList.remove('is-static');}
      mode='pinned';touch=Boolean(coarse);
      root.classList.remove('is-static');root.classList.add('is-pinned');
      st.progress=0;
      const anim=gsap.to(st,{progress:1,ease:'none',paused:true,onUpdate:schedule});
      const trigger=ScrollTrigger.create({
        trigger:root,start:'top top',end:()=>'+='+(touch?CONFIG.runwayTouch:CONFIG.runway),
        pin:pin,scrub:CONFIG.scrub,animation:anim,anticipatePin:1,invalidateOnRefresh:true,
        onRefresh:()=>{measure();render();},onUpdate:onScrollUpdate
      });
      measure();render();
      return()=>{
        clearTimeout(settleTimer);trigger.kill();anim.kill();gsap.killTweensOf(st);
        root.classList.remove('is-pinned');
      };
    });
  }

  /* Limpieza: listeners, observador, ScrollTrigger y estilos en línea (al salir de la página sin caché). */
  function destroy(){
    off.splice(0).forEach(f=>f());
    resizeObs?.disconnect();clearTimeout(settleTimer);if(frame)cancelAnimationFrame(frame);
    mm?.revert();if(typeof gsap!=='undefined')gsap.killTweensOf([st,st.lifts]);
    root.classList.remove('xv-ready','is-pinned','is-static','is-isolating');
    [scene,front,closed,...layers.flatMap(L=>[L.el,L.sprite,L.callout])].forEach(el=>{if(el){el.style.transform='';el.style.opacity='';el.style.visibility='';}});
    stage.style.removeProperty('--u');
    layers.forEach(L=>{L.group?.remove();L.el.setAttribute('aria-pressed','false');});
  }
  on(window,'pagehide',e=>{if(!e.persisted)destroy();});
  window.AERIQ_orbExplode={config:CONFIG,refresh,destroy};
})();
