/*
 * Fichero: compare.js
 * Autor: Codigo Norte
 * Descripción: T73/H44. «Comparar zonas» del panel: media, mínimo y máximo de dos zonas lado a lado y su evolución.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
'use strict';
/*
 * Para el admin de campaña (informes.ver). Las zonas salen de dos sitios: su campaña (portal.php?action=compare,
 * publicada o no) y la red pública (public.php?action=compare). Su propia campaña aparece una sola vez, con sus
 * datos completos. Reales y simulados no se mezclan: se elige el origen y solo se listan zonas de ese origen.
 * El cálculo es del servidor (server/Comparacion.php), igual que en la app.
 */
(()=>{
  const host=document.getElementById('compare-panel');if(!host)return;
  const PERIODS=[[24,'24 h'],[168,'7 días'],[720,'30 días']];
  const state={period:168,simulated:false,a:'',b:'',data:null,loading:null};
  const $=id=>document.getElementById(id);
  const el=(tag,text,cls)=>{const n=document.createElement(tag);if(text!==undefined)n.textContent=text;if(cls)n.className=cls;return n;};
  const number=v=>Number(v).toLocaleString('es-ES',{maximumFractionDigits:1});

  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // --> load() --> Datos
  //
  // Une las zonas de la campaña y las públicas del periodo elegido; la campaña propia no se repite.
  //
  // ----------------------------------------------------------------
  async function load(){
    const [own,pub]=await Promise.allSettled([Aeriq.comparar_zonas('campana',state.period),Aeriq.comparar_zonas('publico',state.period)]);
    if(own.status==='rejected'&&pub.status==='rejected')throw own.reason;
    const mine=own.status==='fulfilled'?own.value:null,open=pub.status==='fulfilled'?pub.value:null;
    const ownIds=new Set((mine?.zones||[]).map(z=>z.campaignId));
    const zones=[
      ...(mine?.zones||[]).map(z=>({...z,id:'campana:'+z.key,label:`Tu campaña · ${z.campana} (${z.zona})`})),
      ...(open?.zones||[]).filter(z=>!ownIds.has(z.campaignId)).map(z=>({...z,id:'publico:'+z.key,label:`Red pública · ${z.zona} · campaña ${z.campaignId}`}))
    ];
    const ref=mine||open;
    return {zones,buckets:ref.buckets,bucketSeconds:ref.bucketSeconds,start:ref.start,minimum:ref.minimum,publicFailed:!open,ownFailed:!mine};
  }

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // --> refresh()
  //
  // ----------------------------------------------------------------
  async function refresh(){
    const status=$('compare-status');status.textContent='Consultando mediciones…';status.className='';
    const ticket=state.loading=Symbol();
    try{
      const data=await load();if(ticket!==state.loading)return;
      state.data=data;
      status.textContent=data.publicFailed?'No se ha podido consultar la red pública: solo se muestra tu campaña.':data.ownFailed?'No se han podido leer los datos de tu campaña: solo se muestra la red pública.':'';
      options();render();
    }catch(error){if(ticket===state.loading){status.textContent=error.message||'No se ha podido consultar la comparación.';status.className='is-error';$('compare-results').replaceChildren();}}
  }

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // --> options()
  //
  // Rellena los dos selectores con las zonas del origen elegido y conserva la selección si sigue existiendo.
  //
  // ----------------------------------------------------------------
  function options(){
    const zones=(state.data?.zones||[]).filter(z=>z.simulado===state.simulated);
    // Por defecto: tu campaña y la zona pública con más datos.
    if(!zones.some(z=>z.id===state.a))state.a=zones.find(z=>z.id.startsWith('campana:'))?.id||zones[0]?.id||'';
    if(!zones.some(z=>z.id===state.b)||state.b===state.a)state.b=zones.find(z=>z.id!==state.a)?.id||'';
    for(const [key,select] of [['a',$('compare-a')],['b',$('compare-b')]]){
      select.replaceChildren(el('option','Elige una zona'));select.firstChild.value='';
      for(const z of zones){const o=el('option',z.label+(z.suficiente?'':' · pocos datos'));o.value=z.id;select.append(o);}
      select.value=state[key];select.disabled=!zones.length;
    }
  }

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // --> render()
  //
  // ----------------------------------------------------------------
  function render(){
    const out=$('compare-results');out.replaceChildren();
    const zones=(state.data?.zones||[]).filter(z=>z.simulado===state.simulated);
    if(!zones.length){out.append(el('p',`No hay mediciones ${state.simulated?'simuladas':'reales'} de ozono en este periodo. Prueba con un periodo más largo${state.simulated?'':' o con los datos simulados'}.`,'compare-empty'));return;}
    const a=zones.find(z=>z.id===state.a),b=zones.find(z=>z.id===state.b);
    if(!a||!b){out.append(el('p','Elige dos zonas para ver su comparación.','compare-empty'));return;}
    if(a.unidad!==b.unidad){out.append(el('p','Las unidades no son compatibles. Elige zonas con la misma unidad.','compare-empty'));return;}
    const grid=el('div',undefined,'compare-grid');
    [[a,'a'],[b,'b']].forEach(([z,side])=>grid.append(card(z,side)));
    out.append(grid);
    if(a.suficiente&&b.suficiente){
      const diff=a.media-b.media;
      out.append(el('p',Math.abs(diff)<.05?'Las dos zonas tienen la misma media en este periodo.'
        :`La media de ${short(diff>0?a:b)} es ${number(Math.abs(diff))} ${a.unidad} más alta que la de ${short(diff>0?b:a)}.`,'compare-diff'));
    }
    out.append(chart(a,b));
    out.append(el('p',`Solo se comparan zonas con datos suficientes (al menos ${state.data.minimum} lecturas en ${state.data.minimum} puntos distintos). Las cifras describen las lecturas disponibles, no la exposición de una persona.`,'note'));
  }
  const short=z=>z.id.startsWith('campana:')?`tu campaña (${z.zona})`:z.zona;

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // z: Zona, side: Text --> card() --> Elemento
  //
  // ----------------------------------------------------------------
  function card(z,side){
    const box=el('article',undefined,`compare-card compare-${side}`);
    const head=el('header');head.append(el('i',undefined,'compare-swatch'),el('h3',z.label));box.append(head);
    const stats=el('dl','', 'compare-stats');
    for(const [label,value] of [['Media',z.media],['Mínimo',z.minimo],['Máximo',z.maximo]]){
      const wrap=el('div'),dd=el('dd',z.suficiente?number(value):'—');if(z.suficiente)dd.append(' ',el('small',z.unidad));wrap.append(el('dt',label),dd);stats.append(wrap);
    }
    box.append(stats);
    const meta=el('p',`${z.mediciones.toLocaleString('es-ES')} lecturas · ${z.puntos.toLocaleString('es-ES')} ${z.puntos===1?'punto':'puntos'} de medida`,'compare-meta');
    box.append(meta);
    if(!z.suficiente)box.append(el('p','Sin datos suficientes en este periodo.','level-tag neutral'));
    if(z.simulado)box.append(el('p','Datos simulados','level-tag neutral'));
    return box;
  }

  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // a: Zona, b: Zona --> chart() --> Elemento
  //
  // Evolución de la media por tramo (horas o días) de las dos zonas. Los tramos sin lecturas cortan la línea.
  //
  // ----------------------------------------------------------------
  function chart(a,b){
    const figure=el('figure',undefined,'compare-chart');
    const series=[a,b].filter(z=>z.suficiente);
    if(!series.length){figure.append(el('p','Aún no hay zonas con datos suficientes para dibujar su evolución.','note'));return figure;}
    const W=640,H=200,P={l:42,r:12,t:12,b:26},n=state.data.buckets;
    const values=series.flatMap(z=>z.serie.filter(v=>v!==null));
    let lo=Math.min(...values),hi=Math.max(...values);if(hi-lo<10){const m=(hi+lo)/2;lo=m-5;hi=m+5;}
    lo=Math.max(0,Math.floor(lo/10)*10);hi=Math.ceil(hi/10)*10;
    const x=i=>P.l+(W-P.l-P.r)*(n===1?.5:i/(n-1)),y=v=>P.t+(H-P.t-P.b)*(1-(v-lo)/(hi-lo));
    const ns='http://www.w3.org/2000/svg',svg=document.createElementNS(ns,'svg');
    svg.setAttribute('viewBox',`0 0 ${W} ${H}`);svg.setAttribute('role','img');
    svg.setAttribute('aria-label',`Evolución de la media de ozono: ${series.map(z=>`${short(z)}, de ${number(z.minimo)} a ${number(z.maximo)} ${z.unidad}`).join('; ')}.`);
    const add=(tag,attrs,text)=>{const n2=document.createElementNS(ns,tag);for(const k in attrs)n2.setAttribute(k,attrs[k]);if(text!==undefined)n2.textContent=text;svg.append(n2);return n2;};
    for(const v of [lo,(lo+hi)/2,hi]){add('line',{x1:P.l,x2:W-P.r,y1:y(v),y2:y(v),class:'compare-grid-line'});add('text',{x:P.l-8,y:y(v)+4,'text-anchor':'end',class:'compare-axis'},number(v));}
    const start=Date.parse(state.data.start.replace(' ','T')+'Z'),step=state.data.bucketSeconds*1000;
    const fmt=state.period===24?{hour:'2-digit',minute:'2-digit'}:{day:'numeric',month:'short'};
    for(const i of [0,Math.round((n-1)/3),Math.round(2*(n-1)/3),n-1])
      add('text',{x:x(i),y:H-6,'text-anchor':i===0?'start':i===n-1?'end':'middle',class:'compare-axis'},new Date(start+i*step).toLocaleString('es-ES',fmt).replace('.',''));
    for(const z of series){
      const side=z===a?'a':'b';let d='';
      z.serie.forEach((v,i)=>{if(v===null){d+=' ';return;}d+=(d===''||d.endsWith(' ')?'M':'L')+x(i).toFixed(1)+','+y(v).toFixed(1);});
      add('path',{d:d.trim(),class:`compare-line compare-${side}`});
      z.serie.forEach((v,i)=>{if(v!==null&&(i===0||z.serie[i-1]===null)&&(i===n-1||z.serie[i+1]===null))add('circle',{cx:x(i),cy:y(v),r:3,class:`compare-dot compare-${side}`});});
    }
    figure.append(svg,el('figcaption',`Media de ozono (${a.unidad}) por ${state.period===24?'hora':'día'}. Los huecos son tramos sin lecturas.`));
    return figure;
  }

  // Controles: periodo, origen y las dos zonas.
  const segmented=(id,items,current,pick)=>{
    const box=$(id);box.replaceChildren();
    for(const [value,label] of items){
      const b=el('button',label);b.type='button';b.setAttribute('role','radio');
      const sync=()=>{for(const x of box.children){const on=x===b;x.classList.toggle('selected',on);x.setAttribute('aria-checked',String(on));}};
      b.onclick=()=>{sync();pick(value);};box.append(b);if(value===current)sync();
    }
  };
  segmented('compare-period',PERIODS,state.period,v=>{state.period=v;void refresh();});
  segmented('compare-origin',[[false,'Reales'],[true,'Simulados']],state.simulated,v=>{state.simulated=v;options();render();});
  $('compare-a').onchange=e=>{state.a=e.target.value;render();};
  $('compare-b').onchange=e=>{state.b=e.target.value;render();};

  // Se consulta la primera vez que se abre la sección (no al cargar el panel).
  let started=false;
  const maybeStart=()=>{if(!started&&!host.hidden){started=true;void refresh();}};
  new MutationObserver(maybeStart).observe(host,{attributes:true,attributeFilter:['hidden']});
  maybeStart();
})();
