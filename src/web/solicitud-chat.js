/*
 * Fichero: solicitud-chat.js
 * Autor: Codigo Norte
 * Descripción: Página del solicitante (solicitud.html): estado de su solicitud y chat con Código Norte.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
'use strict';
/**
 * Se abre desde el botón de los correos de AERIQ (solicitud.html?n=<número>&k=<clave>), sin cuenta.
 * Muestra el estado, la conversación y una caja para escribir. Lo que se escribe aquí le aparece al admin principal
 * en Mi panel → Solicitudes (con el número rojo) y le llega un aviso al buzón de Código Norte.
 */
(()=>{
  const $=s=>document.querySelector(s);
  const params=new URLSearchParams(location.search),n=params.get('n')||'',k=params.get('k')||'';
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // tag: Text, text: Text, cls: Text --> el() --> Elemento
  //
  // ----------------------------------------------------------------
  const el=(tag,text,cls)=>{const e=document.createElement(tag);if(text!=null)e.textContent=text;if(cls)e.className=cls;return e;};
  // ----------------------------------------------------------------
  //
  // v: R --> when() --> Datos
  //
  // ----------------------------------------------------------------
  const when=v=>window.AeriqDomain?.when?AeriqDomain.when(v):String(v||'').slice(0,16);
  const host=$('#thread');
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red, modifica la página (DOM)
  // t: R --> render()
  //
  // Pinta el estado (pasos), los mensajes y la caja para escribir.
  //
  // ----------------------------------------------------------------
  function render(t){
    $('#thread-title').textContent=`Solicitud n.º ${t.id}`;
    $('#thread-sub').textContent=`${t.entidad} · ${t.servicio}`;
    host.replaceChildren();
    const at=t.estados.findIndex(s=>s.codigo===t.estado);
    const steps=el('ol',null,'request-steps');steps.setAttribute('aria-label','Estado de la solicitud');
    t.estados.forEach((s,i)=>{const li=el('li',null,i<at?'done':i===at?'current':'');const b=el('button',s.nombre);b.type='button';b.disabled=true;if(i===at)b.setAttribute('aria-current','step');li.append(b);steps.append(li);});
    host.append(steps);
    // Misma forma que el chat del panel: burbujas con autor y fecha, y «Responder» debajo.
    const chat=el('section',null,'request-chat');chat.setAttribute('aria-label','Conversación con Código Norte');
    chat.append(el('h4','Conversación con Código Norte'));
    const log=el('ol',null,'notice-thread');
    // ----------------------------------------------------------------
    //
    // # effects: modifica la página (DOM)
    // mine: Datos, who: Datos, text: Text, meta: Datos --> bubble()
    //
    // ----------------------------------------------------------------
    const bubble=(mine,who,text,meta)=>{const li=el('li',null,'notice-message'+(mine?' is-mine':''));li.append(el('strong',who),el('p',text),el('small',meta));log.append(li);};
    const items=[{t:t.recibida_en,k:'first'},...t.mensajes.map(m=>({t:m.enviada_en,k:'msg',m}))]
      .sort((x,y)=>String(x.t).localeCompare(String(y.t)));
    for(const it of items){
      if(it.k==='first')bubble(true,'Tú',t.necesidades,`${when(t.recibida_en)} · formulario`);
      else bubble(it.m.de_solicitante,it.m.de_solicitante?'Tú':'Código Norte',it.m.mensaje,when(it.m.enviada_en));
    }
    chat.append(log);
    if(t.cerrada){chat.append(el('p','Esta solicitud está cerrada. Si quieres retomarla, responde al último correo que te enviamos.','note'));}
    else{
      const form=el('form',null,'notice-reply');form.noValidate=true;
      const label=el('label','Responder');const area=el('textarea');area.rows=3;area.maxLength=6000;area.placeholder='Escribe a Código Norte… También puedes responder a nuestros correos.';label.append(area);
      const actions=el('div',null,'button-row');const send=el('button','Enviar respuesta','btn btn-primary');send.type='submit';const out=el('small');out.setAttribute('role','status');actions.append(send,out);
      form.append(label,actions);chat.append(form);
      area.addEventListener('keydown',e=>{if(e.key==='Enter'&&(e.ctrlKey||e.metaKey))form.requestSubmit();});
      form.onsubmit=async e=>{e.preventDefault();const text=area.value.trim();if(!text){out.textContent='Escribe tu mensaje antes de enviarlo.';area.focus();return;}
        send.disabled=true;out.textContent='Enviando…';
        try{render(await Aeriq.escribir_en_solicitud(n,k,text));$('#thread .notice-reply textarea')?.focus();}
        catch(err){out.textContent=err.message||'No se ha podido enviar. Inténtalo de nuevo.';send.disabled=false;}};
    }
    host.append(chat);requestAnimationFrame(()=>{log.scrollTop=log.scrollHeight;});
  }
  if(!n||!k){$('#thread-sub').textContent='';host.append(el('p','Abre esta página desde el botón de los correos que te ha enviado AERIQ.'));return;}
  Aeriq.consultar_conversacion(n,k).then(render).catch(err=>{$('#thread-sub').textContent='';host.replaceChildren(el('p',err.message||'No se ha podido cargar la solicitud.'));});
})();
