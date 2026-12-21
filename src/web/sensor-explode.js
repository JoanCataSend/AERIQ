/*
 * Fichero: sensor-explode.js
 * Autor: Codigo Norte
 * Descripción: Vista explosionada 3D del sensor en la portada («Cinco piezas. Un llavero.»).
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */

/* AERIQ · Vista explosionada del sensor con anime.js v4 (anime-4.5.0.umd.min.js, global `anime`).
   La escena es CSS 3D: cada pieza es un plano con su foto real, colocado en X, Y y Z dentro de una escena con
   perspectiva que se inclina y gira hasta una vista de tres cuartos. Cada plano compensa casi todo el giro para
   que la foto (ya tomada en tres cuartos) no se deforme; las posiciones, la profundidad y el orden sí son 3D.
   - Cerrado = la tapa y la carcasa en su data-closed: son renders del GLB con la misma cámara
     (scripts/render-explode.mjs), así que componen el sensor exacto sin otra imagen ni fundido.
   - La maqueta se dimensiona al tamaño cerrado (el mayor) y la escena solo se reduce al abrirse: el navegador
     nunca amplía una capa ya rasterizada y las imágenes no pierden nitidez.
   - La sección se alarga (--xv-runway) y su contenido queda fijo con position:sticky; anime.onScroll enlaza el
     scroll con el despiece (reversible y suavizado). El despiece reacciona a la velocidad y vuelve con un muelle.
   - Etiquetas 01–05 con línea SVG que se dibuja; su posición se calcula en cada fotograma sin solaparse.
   - Pasar el cursor, tocar o enfocar una pieza la aísla: las demás se atenúan y las vecinas se separan.
   - Movimiento reducido, sin matchMedia o sin anime.js: sensor abierto y quieto. Sin JS: columna estática del CSS. */
'use strict';
(function(){
  const root=document.querySelector('[data-xv]');
  if(!root)return;

  /* Parámetros del efecto: todo lo que se ajusta está aquí. Duraciones en milisegundos. */
  const CONFIG={
    runway:1200,            // px de scroll con la sección fijada (puntero fino)
    runwayTouch:820,        // px de scroll con la sección fijada (táctil)
    smooth:.2,              // suavizado del scroll (0–1, menor = alcanza al scroll más despacio)
    perspective:2.6,        // perspectiva de la escena, en múltiplos del alto del escenario
    closedWidth:.6,         // ancho del sensor cerrado, fracción del escenario (escritorio)
    closedWidthMobile:.66,  // ídem en móvil
    closedHeight:.62,       // alto máximo del sensor cerrado, fracción del escenario
    tilt:22,                // grados de inclinación final (rotateX)
    turn:-34,               // grados de giro final (rotateY): vista de tres cuartos
    zoomStart:1,            // escala del sensor cerrado (la maqueta ya tiene su tamaño: nunca se amplía)
                            // la escala abierta (geo.zoomEnd ≤ 1) la calcula measure() para que quepa la pila
    gap:.06,                // hueco entre piezas abiertas (fracción de la unidad u)
    depth:.3,               // separación en profundidad entre piezas (fracción de u)
    shift:.12,              // desplazamiento de la pila hacia las etiquetas (fracción del ancho del escenario)
    openBy:.78,             // fracción del scroll en la que el sensor queda abierto del todo
    billboard:.82,          // parte del giro que compensa cada foto (1 = siempre de frente)
    stagger:[0,.12,.2,.28,0], // retraso de cada pieza (tapa y carcasa se abren primero)
    appear:.25,             // fracción de su recorrido en la que cada pieza interna termina de aparecer
    lidSwap:[.14,.1],       // tapa montada → completa: inicio y duración (fracción del recorrido de la tapa), cuando
                            // sus pestañas ya han salido de la carcasa
    open:.38,               // a partir de esta apertura se puede aislar una pieza
    reveal:{start:.3,step:.1,span:.15}, // etiquetas: inicio, paso entre ellas y duración (fracción del scroll)
    velocity:1,             // reacción a la velocidad del scroll (0 = sin efecto elástico)
    spreadMax:.1,           // tope de separación extra por velocidad (fracción de la pila abierta: .1 = un 10 % más)
    squeezeMax:.06,         // tope de compresión al subir rápido (fracción de la pila abierta)
    spreadSpeed:2600,       // px/s de scroll con los que se alcanza ~76 % del tope (la curva satura, nunca lo pasa)
    wobble:4,               // grados máximos de giro extra por velocidad
    kick:{duration:220,ease:'out(2)'},             // respuesta a un tirón de scroll
    settle:{duration:1500,ease:'outElastic(1, .38)'}, // vuelta al reposo tras un tirón
    isolate:{duration:1100,ease:'outElastic(1, .5)'}, // separación al aislar una pieza
    release:{duration:600,ease:'out(3)'},          // vuelta al soltarla
    count:{duration:520,ease:'out(3)'},            // número 00 → 0N al aparecer cada etiqueta
    lift:.05,               // separación de las vecinas al aislar una pieza (fracción de u)
    activeScale:1.05,       // escala de la pieza aislada
    labelGap:10,            // px mínimos entre etiquetas
    mobile:'(max-width: 780px)'
  };

  const A=typeof anime!=='undefined'&&anime&&typeof anime.animate==='function'&&typeof anime.onScroll==='function'?anime:null;
  // ----------------------------------------------------------------
  //
  // s: Text --> q() --> Datos
  //
  // ----------------------------------------------------------------
  const q=s=>root.querySelector(s),qa=s=>[...root.querySelectorAll(s)];
  const stage=q('[data-xv-stage]'),scene=q('[data-xv-scene]'),body=q('[data-xv-body]');
  const svg=q('[data-xv-lines]'),list=q('[data-xv-callouts]');
  const legend=q('[data-xv-legend]'),dots=qa('[data-xv-dot]');
  if(!stage||!scene||!body)return;
  const SVGNS='http://www.w3.org/2000/svg';
  // ----------------------------------------------------------------
  //
  // a: Datos, b: Datos, v: R --> clamp() --> R
  //
  // ----------------------------------------------------------------
  const clamp=(a,b,v)=>Math.min(b,Math.max(a,v)),clamp01=v=>clamp(0,1,v);
  // ----------------------------------------------------------------
  //
  // p: Punto --> easeInOut() --> Datos
  //
  // ----------------------------------------------------------------
  const easeInOut=p=>p<.5?2*p*p:1-Math.pow(-2*p+2,2)/2;
  // ----------------------------------------------------------------
  //
  // s: Text --> media() --> None
  //
  // ----------------------------------------------------------------
  const media=s=>{try{return window.matchMedia?window.matchMedia(s):null;}catch{return null;}};
  // ----------------------------------------------------------------
  //
  // s: Text --> mq() --> B
  //
  // ----------------------------------------------------------------
  const mq=s=>Boolean(media(s)?.matches);
  // ----------------------------------------------------------------
  //
  // s: Text, n: N --> nums() --> Text
  //
  // ----------------------------------------------------------------
  const nums=(s,n)=>(s||'').trim().split(/\s+/).map(Number).slice(0,n);
  // ----------------------------------------------------------------
  //
  // v: R --> pad() --> Text
  //
  // ----------------------------------------------------------------
  const pad=v=>String(v).padStart(2,'0');

  // Piezas en orden de montaje, de arriba abajo: tapa, SparkFun, batería, sensor de ozono, carcasa.
  const aspect=Number(stage.dataset.closedAspect)||.735; // alto/ancho del sensor cerrado (lo da render.json)
  const layers=qa('[data-xv-layer]').map((el,i)=>{
    const id=el.dataset.xvLayer,[ax,ay]=nums(el.dataset.anchor||'.9 .5',2),closedSpec=el.dataset.closed?nums(el.dataset.closed,3):null;
    const callout=q(`[data-xv-callout="${id}"]`);
    let line=null,dot=null,group=null;
    if(svg){
      group=document.createElementNS(SVGNS,'g');line=document.createElementNS(SVGNS,'polyline');dot=document.createElementNS(SVGNS,'circle');
      dot.setAttribute('r','3.5');group.append(line,dot);group.style.opacity='0';svg.append(group);
    }
    return {el,id,i,sprite:el.querySelector('.xv-sprite'),img:el.querySelector('.xv-img'),lidOn:el.querySelector('.xv-lid-on'),lidFree:el.querySelector('.xv-lid-free'),
      w:Number(el.dataset.w)||.3,ax,ay,closedSpec,callout,group,line,dot,num:callout?.querySelector('.xv-num'),
      name:callout?.querySelector('h3')?.textContent||'',desc:callout?.querySelector('.xv-desc')?.textContent||'',inner:false,
      x:0,y:0,cx:0,cy:0,cs:1,h:0,ch:0,len:0,shown:false,counter:null};
  });
  const n=layers.length,mid=(n-1)/2,carcasa=layers[n-1];
  if(!n)return;
  layers.forEach((L,i)=>{L.inner=i>0&&i<n-1;}); // entre la tapa y la carcasa: piezas internas

  // Separación de cada pieza al aislar otra: claves l0…l4 para que anime.js las anime como propiedades del objeto.
  const lifts={};layers.forEach((L,i)=>{lifts['l'+i]=0;});
  // ----------------------------------------------------------------
  //
  // i: N --> lift() --> Datos
  //
  // ----------------------------------------------------------------
  const lift=i=>lifts['l'+i];
  const st={progress:0,extra:0,wobble:0,reveals:layers.map(()=>0)};
  let geo=null,mode='static',touch=false,hoverIdx=-1,focusIdx=-1,pinnedIdx=-1,activeIdx=-1,isOpen=false,hoverSuppressed=false;
  let settleTimer=0,frame=0,legendIdx=-2,resizeObs=null,teardown=null,scrollObs=null,lastY=0,lastT=0,vel=0;
  const off=[];
  // ----------------------------------------------------------------
  //
  // target: Elemento, type: Text, opts: Opciones --> on()
  //
  // ----------------------------------------------------------------
  const on=(target,type,fn,opts)=>{if(!target)return;target.addEventListener(type,fn,opts);off.push(()=>target.removeEventListener(type,fn,opts));};
  // ----------------------------------------------------------------
  //
  // target: Elemento, vars: [ Datos ], instant: Datos --> tween() --> None
  //
  // ----------------------------------------------------------------
  // Anima con anime.js; sin él (o con instant) aplica los valores finales al momento.
  const tween=(target,vars,instant)=>{
    if(A&&!instant)return A.animate(target,vars);
    Object.keys(vars).forEach(k=>{if(k in target&&typeof vars[k]==='number')target[k]=vars[k];});vars.onUpdate?.();return null;
  };

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // measure()
  //
  // ----------------------------------------------------------------
  /* Medidas: unidad u (ancho de referencia de las carcasas), posiciones abiertas y cerradas de cada pieza. */
  function measure(){
    const W=stage.clientWidth,H=stage.clientHeight;
    if(!W||!H){geo=null;return;}
    const mobile=mq(CONFIG.mobile);
    // u sale del tamaño del sensor cerrado (el mayor que se ve): la maqueta tiene ya ese tamaño y la escena solo se reduce.
    const closedW=Math.min(W*(mobile?CONFIG.closedWidthMobile:CONFIG.closedWidth),H*CONFIG.closedHeight/aspect);
    geo={u:2*closedW,zoomEnd:1,W,H,mobile,ox:0,oy:0,x0:0};
    place(geo.u);
    // Escala abierta: se mide la pila abierta ya proyectada y se reduce hasta que quepa. La perspectiva no es lineal,
    // así que se repite unas pasadas hasta que el ajuste es despreciable.
    stage.style.setProperty('--xv-persp',Math.round(CONFIG.perspective*H)+'px');
    for(let pass=0;pass<6;pass++){
      const box=openBox(),k=Math.min(H*(mobile?.96:.92)/box.h,W*(mobile?.98:.9)/box.w);
      const next=Math.min(1,geo.zoomEnd*k);
      if(Math.abs(next-geo.zoomEnd)<.002)break;
      geo.zoomEnd=next;
    }
    const box=openBox();
    geo.ox=box.sx-box.cx+(mobile?0:CONFIG.shift*W);geo.oy=box.sy-box.cy;
    // Cerrado, el sensor empieza en el centro de la página; al abrirse se desplaza hacia su columna.
    const br=body.getBoundingClientRect();geo.x0=mobile?0:br.left+br.width/2-box.sx;
    layers.forEach(L=>{L.ch=L.callout?.offsetHeight||0;});
    if(svg){const r=body.getBoundingClientRect();svg.setAttribute('viewBox',`0 0 ${Math.round(r.width)} ${Math.round(r.height)}`);}
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // u: Usuario --> place()
  //
  // ----------------------------------------------------------------
  // Fija la unidad u y calcula la posición abierta (pila centrada) y la cerrada (dentro de la carcasa) de cada pieza.
  function place(u){
    geo.u=u;stage.style.setProperty('--u',u+'px');
    const gap=CONFIG.gap*u,total=layers.reduce((s,L)=>s+L.el.offsetHeight,0)+gap*(n-1);
    let y=-total/2;
    const wc=.5*u,hc=wc*aspect; // caja del sensor cerrado: data-closed de cada pieza es relativo a ella
    layers.forEach(L=>{
      L.h=L.el.offsetHeight;L.y=y+L.h/2;y+=L.h+gap;
      if(L.closedSpec){const [cx,cy,cw]=L.closedSpec;L.cx=(cx-.5)*wc;L.cy=(cy-.5)*hc;L.cs=cw*wc/(L.w*u);}
      else{L.cx=0;L.cy=0;L.cs=1;}
    });
  }
  // ----------------------------------------------------------------
  //
  // openBox() --> Datos
  //
  // ----------------------------------------------------------------
  // Caja en pantalla de la pila abierta del todo (sin desplazamiento ni efectos), y centro del escenario.
  function openBox(){
    const saved=[st.progress,st.extra,st.wobble,geo.ox,geo.oy],savedLifts=Object.assign({},lifts);
    st.progress=1;st.extra=0;st.wobble=0;Object.keys(lifts).forEach(k=>{lifts[k]=0;});geo.ox=0;geo.oy=0;
    render(true);
    let l=Infinity,t=Infinity,r=-Infinity,b=-Infinity;
    layers.forEach(L=>{const q=L.img.getBoundingClientRect();l=Math.min(l,q.left);t=Math.min(t,q.top);r=Math.max(r,q.right);b=Math.max(b,q.bottom);});
    const sr=stage.getBoundingClientRect();
    [st.progress,st.extra,st.wobble,geo.ox,geo.oy]=saved;Object.assign(lifts,savedLifts);
    return {w:r-l,h:b-t,cx:(l+r)/2,cy:(t+b)/2,sx:sr.left+sr.width/2,sy:sr.top+sr.height/2};
  }

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // probe: Datos --> render() --> Datos
  //
  // ----------------------------------------------------------------
  /* Un fotograma: escena, piezas, pared frontal, sensor cerrado, etiquetas y leyenda. */
  function render(probe){
    if(!probe)frame=0;
    if(!geo)return;
    const p=clamp01(st.progress),e=easeInOut(clamp01((p-.02)/(CONFIG.openBy-.02))),b=CONFIG.billboard;
    const tilt=CONFIG.tilt*e,turn=CONFIG.turn*e+st.wobble*e,zoom=CONFIG.zoomStart+(geo.zoomEnd-CONFIG.zoomStart)*e,spread=1+st.extra;
    const tx=geo.x0*(1-e)+geo.ox*e;
    scene.style.transform=`translate3d(${tx.toFixed(1)}px,${(geo.oy*e).toFixed(1)}px,0) rotateX(${tilt.toFixed(3)}deg) rotateY(${turn.toFixed(3)}deg) scale3d(${zoom.toFixed(4)},${zoom.toFixed(4)},${zoom.toFixed(4)})`; // scale3d: con scale() la Z no se reduce y el despiece se deforma
    const counter=`rotateY(${(-turn*b).toFixed(3)}deg) rotateX(${(-tilt*b).toFixed(3)}deg)`;
    const local=layers.map((L,i)=>{const d=CONFIG.stagger[i]||0;return clamp01((e-d)/(1-d));});
    // La tapa sube y la carcasa baja desde su sitio en el sensor cerrado; las piezas internas viajan con la carcasa
    // hasta que les toca salir, y aparecen mientras salen (la tapa ya se ha levantado).
    const kC=local[n-1]*spread,caseDy=(carcasa.y-carcasa.cy)*kC;
    layers.forEach((L,i)=>{
      const k=local[i]*spread;
      const startX=L.cx,startY=L.inner?L.cy+caseDy:L.cy;
      const x=startX*(1-k);
      const y=startY+(L.y-startY)*k+lift(i)*geo.u*e;
      const z=(n-1-i)*.6+(mid-i)*CONFIG.depth*geo.u*k; // base mínima para que nunca coincidan dos planos
      if(L.inner)L.el.style.opacity=clamp01(local[i]/CONFIG.appear).toFixed(3);
      // Cerrada, la tapa es la «montada» (sin las pestañas que van dentro de la carcasa); al separarse, la completa.
      if(L.lidFree)L.lidFree.style.opacity=clamp01((local[i]-CONFIG.lidSwap[0])/CONFIG.lidSwap[1]).toFixed(3);
      const s=(L.cs+(1-L.cs)*Math.min(1,local[i]))*(i===activeIdx&&isOpen?CONFIG.activeScale:1);
      L.el.style.transform=`translate(-50%,-50%) translate3d(${x.toFixed(2)}px,${y.toFixed(2)}px,${z.toFixed(2)}px) scale(${s.toFixed(4)})`;
      if(L.sprite)L.sprite.style.transform=counter;
    });
    if(probe)return;
    const R=CONFIG.reveal;
    layers.forEach((L,i)=>{st.reveals[i]=clamp01((p-(R.start+i*R.step))/R.span);});
    if(layers[0].lidOn)layers[0].lidOn.style.opacity=st.reveals[0].toFixed(3);
    const nowOpen=e>=CONFIG.open;
    if(nowOpen!==isOpen){isOpen=nowOpen;applyActive();}
    if(geo.mobile)drawLegend();else drawCallouts();
  }
  // ----------------------------------------------------------------
  //
  // schedule()
  //
  // ----------------------------------------------------------------
  const schedule=()=>{if(!frame)frame=requestAnimationFrame(()=>render());}; // rAF pasa un tiempo: no es «probe»

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // l: Datos, shown: Datos --> countUp()
  //
  // ----------------------------------------------------------------
  /* Número de la etiqueta: cuenta de 00 a su posición al aparecer (solo con animación); al ocultarse vuelve a su valor. */
  function countUp(L,shown){
    if(!L.num)return;
    L.counter?.cancel?.();L.counter=null;
    const final=pad(L.i+1);
    if(!shown||mode!=='pinned'||!A){L.num.textContent=final;return;}
    const box={v:0};L.num.textContent='00';
    L.counter=A.animate(box,{v:L.i+1,duration:CONFIG.count.duration,ease:CONFIG.count.ease,
      onUpdate:()=>{L.num.textContent=pad(Math.round(box.v));},onComplete:()=>{L.num.textContent=final;L.counter=null;}});
  }

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // drawCallouts() --> Datos
  //
  // ----------------------------------------------------------------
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
        const shown=r>.5;if(shown!==L.shown){L.shown=shown;L.callout.classList.toggle('is-shown',shown);countUp(L,shown);}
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

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // drawLegend()
  //
  // ----------------------------------------------------------------
  /* Leyenda contextual (móvil): la pieza aislada o, si no hay, la última que se ha abierto. */
  function drawLegend(){
    if(!legend)return;
    let idx=activeIdx>=0&&isOpen?activeIdx:-1;
    if(idx<0)st.reveals.forEach((r,i)=>{if(r>.5)idx=i;});
    if(idx===legendIdx)return;
    legendIdx=idx;
    const L=layers[idx];
    q('[data-xv-legend-num]').textContent=L?pad(idx+1):'';
    q('[data-xv-legend-name]').textContent=L?L.name:'Desliza para abrir el sensor pieza a pieza.';
    // T78: en el móvil la leyenda también cuenta qué hace la pieza.
    const desc=q('[data-xv-legend-desc]');if(desc)desc.textContent=L?L.desc:'';
    dots.forEach((d,i)=>{d.classList.toggle('is-on',i===idx);d.setAttribute('aria-pressed',String(i===pinnedIdx));});
  }

  // ----------------------------------------------------------------
  //
  // updateActive()
  //
  // ----------------------------------------------------------------
  /* Aislamiento: fijada (clic/toque) > enfocada (teclado) > bajo el cursor. */
  function updateActive(){
    const idx=pinnedIdx>=0?pinnedIdx:focusIdx>=0?focusIdx:hoverIdx;
    if(idx===activeIdx){syncPressed();return;}
    activeIdx=idx;applyActive();
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // syncPressed()
  //
  // ----------------------------------------------------------------
  // aria-pressed refleja solo la pieza fijada (clic, toque o Intro), aunque el foco ya la aislara.
  function syncPressed(){
    layers.forEach((L,i)=>L.el.setAttribute('aria-pressed',String(i===pinnedIdx)));
    dots.forEach((d,i)=>d.setAttribute('aria-pressed',String(i===pinnedIdx)));
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // applyActive()
  //
  // ----------------------------------------------------------------
  function applyActive(){
    const idx=isOpen?activeIdx:-1;
    root.classList.toggle('is-isolating',idx>=0);
    layers.forEach((L,i)=>{
      L.el.classList.toggle('is-active',i===idx);L.el.setAttribute('aria-pressed',String(i===pinnedIdx));
      L.callout?.classList.toggle('is-active',i===idx);L.group?.classList.toggle('is-active',i===idx);
    });
    const target={};
    layers.forEach((L,i)=>{target['l'+i]=idx<0||i===idx?0:i<idx?-CONFIG.lift:CONFIG.lift;});
    const calm=mode==='static'&&mq('(prefers-reduced-motion: reduce)'),spec=idx>=0?CONFIG.isolate:CONFIG.release;
    tween(lifts,Object.assign(target,{duration:spec.duration,ease:spec.ease,onUpdate:schedule}),calm);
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

  // ----------------------------------------------------------------
  //
  // onScrollMove()
  //
  // ----------------------------------------------------------------
  /* Velocidad del scroll (px/s, con signo y suavizada): separación y giro extra, que vuelven con un muelle al parar. */
  function onScrollMove(){
    if(mode!=='pinned')return;
    const r=root.getBoundingClientRect();
    if(r.bottom<0||r.top>window.innerHeight)return;
    if(hoverIdx>=0){hoverIdx=-1;hoverSuppressed=true;updateActive();}
    const now=performance.now(),y=window.scrollY,dt=now-lastT;
    if(dt>0&&dt<200)vel=vel*.6+((y-lastY)/dt*1000)*.4;else vel=0;
    lastY=y;lastT=now;
    if(!CONFIG.velocity)return;
    const v=vel*CONFIG.velocity*(touch?.6:1);
    // tanh satura de forma suave: cuanto más rápido, más se acerca al tope, pero nunca lo supera.
    const t=Math.tanh(v/CONFIG.spreadSpeed),extra=t*(t>=0?CONFIG.spreadMax:CONFIG.squeezeMax);
    tween(st,{extra,wobble:CONFIG.wobble*Math.tanh(v/(CONFIG.spreadSpeed*.6)),
      duration:CONFIG.kick.duration,ease:CONFIG.kick.ease,onUpdate:schedule});
    clearTimeout(settleTimer);
    settleTimer=setTimeout(()=>{vel=0;tween(st,{extra:0,wobble:0,duration:CONFIG.settle.duration,ease:CONFIG.settle.ease,onUpdate:schedule});},140);
  }

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // setStatic()
  //
  // ----------------------------------------------------------------
  function setStatic(){
    mode='static';root.classList.add('is-static');root.classList.remove('is-pinned');root.style.removeProperty('--xv-runway');
    st.progress=1;st.extra=0;st.wobble=0;measure();render();
  }

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // is_touch: B --> setPinned()
  //
  // ----------------------------------------------------------------
  /* Modo fijado: la sección se alarga, el contenido queda sticky y el scroll mueve st.progress de 0 a 1. */
  function setPinned(isTouch){
    mode='pinned';touch=isTouch;
    root.classList.remove('is-static');root.classList.add('is-pinned');
    root.style.setProperty('--xv-runway',(touch?CONFIG.runwayTouch:CONFIG.runway)+'px');
    st.progress=0;lastY=window.scrollY;lastT=0;vel=0;
    // anime.js recalcula solo los límites cuando cambia el alto del documento (ResizeObserver propio).
    const observer=scrollObs=A.onScroll({target:root,enter:'top top',leave:'bottom bottom',sync:CONFIG.smooth});
    const anim=A.animate(st,{progress:[0,1],duration:1000,ease:'linear',onUpdate:schedule,autoplay:observer});
    measure();render();
    return()=>{
      clearTimeout(settleTimer);observer.revert();anim.revert();scrollObs=null;
      root.classList.remove('is-pinned');root.style.removeProperty('--xv-runway');
    };
  }

  /* Elige el modo según el puntero y la preferencia de movimiento; se repite si cambian. */
  const queries={fine:media('(pointer: fine)'),coarse:media('(pointer: coarse)'),reduce:media('(prefers-reduced-motion: reduce)')};
  // ----------------------------------------------------------------
  //
  // setup()
  //
  // ----------------------------------------------------------------
  function setup(){
    teardown?.();teardown=null;
    const fine=queries.fine?.matches,coarse=queries.coarse?.matches,reduce=queries.reduce?.matches;
    if(!A||reduce||(!fine&&!coarse)){setStatic();return;}
    teardown=setPinned(Boolean(coarse));
  }

  // ----------------------------------------------------------------
  //
  // refresh()
  //
  // ----------------------------------------------------------------
  function refresh(){measure();render();scrollObs?.refresh();}
  root.classList.add('xv-ready');
  if(typeof ResizeObserver!=='undefined'){resizeObs=new ResizeObserver(()=>{measure();render();});resizeObs.observe(stage);}
  layers.forEach(L=>{if(L.img&&!L.img.complete)on(L.img,'load',refresh,{once:true});});
  // T78: «Cargando el sensor…» hasta que están todas las imágenes de las piezas (o alguna falla: no se queda colgado).
  const imgs=[...root.querySelectorAll('.xv-img')];
  const loaded=()=>{if(imgs.every(i=>i.complete))root.classList.add('xv-loaded');};
  imgs.forEach(i=>{if(!i.complete){on(i,'load',loaded,{once:true});on(i,'error',loaded,{once:true});}});
  loaded();
  // T78: el aviso «toca una pieza» parpadea hasta que la persona toca o pasa por encima de una pieza.
  layers.forEach(L=>on(L.el,'pointerdown',()=>root.classList.add('xv-touched'),{once:true}));
  layers.forEach(L=>on(L.el,'pointerenter',e=>{if(e.pointerType==='mouse')root.classList.add('xv-touched');}));
  document.fonts?.ready?.then(()=>{if(geo)refresh();}).catch(()=>{});
  on(window,'scroll',onScrollMove,{passive:true});
  Object.values(queries).forEach(m=>{if(m?.addEventListener)on(m,'change',setup);});
  setup();

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // destroy()
  //
  // ----------------------------------------------------------------
  /* Limpieza: listeners, observador, animaciones y estilos en línea (al salir de la página sin caché). */
  function destroy(){
    off.splice(0).forEach(f=>f());
    resizeObs?.disconnect();clearTimeout(settleTimer);if(frame)cancelAnimationFrame(frame);
    teardown?.();teardown=null;
    if(A?.utils?.remove)A.utils.remove([st,lifts]);
    layers.forEach(L=>{L.counter?.cancel?.();if(L.num)L.num.textContent=pad(L.i+1);});
    root.classList.remove('xv-ready','is-pinned','is-static','is-isolating');
    [scene,...layers.flatMap(L=>[L.el,L.sprite,L.callout])].forEach(el=>{if(el){el.style.transform='';el.style.opacity='';el.style.visibility='';}});
    stage.style.removeProperty('--u');
    layers.forEach(L=>{L.group?.remove();L.el.setAttribute('aria-pressed','false');});
  }
  on(window,'pagehide',e=>{if(!e.persisted)destroy();});
  window.AERIQ_sensorExplode={config:CONFIG,refresh,destroy};
})();
