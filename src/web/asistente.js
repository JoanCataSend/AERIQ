/*
 * Fichero: asistente.js
 * Autor: Codigo Norte
 * Descripción: Chat del asistente sobre assistant.php: página asistente.html o ventana flotante del mapa. Ver doc/asistente.md.
 * Fecha: 2026-12-08
 * Copyright (c) 2026 Codigo Norte
 */
'use strict';
(() => {
  const KEY='aeriq-asistente',TIMEOUT=300000;
  const $=id=>document.getElementById('assistant-'+id),log=$('log'),input=$('input'),send=$('send');
  // La conversación dura lo que la pestaña y pertenece a quien la empezó: al cambiar de cuenta se vacía.
  let chat={owner:'',messages:[]},busy=false;
  try{const saved=JSON.parse(sessionStorage.getItem(KEY));if(Array.isArray(saved?.messages))chat=saved;}catch{}

  // ----------------------------------------------------------------
  //
  // # effects: lee o escribe el almacenamiento del navegador
  // save()
  //
  // Guarda la conversación en esta pestaña; solo hacen falta los últimos mensajes.
  //
  // ----------------------------------------------------------------
  function save(){chat.messages=chat.messages.slice(-30);try{sessionStorage.setItem(KEY,JSON.stringify(chat));}catch{}toolbar();}
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // toolbar()
  //
  // «Nueva conversación» solo aparece cuando hay algo que borrar.
  //
  // ----------------------------------------------------------------
  function toolbar(){if($('reset'))$('reset').hidden=!chat.messages.length;}
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // kind: Text, text: Text --> bubble() --> Elemento
  //
  // Añade un mensaje a la conversación. Siempre como texto, nunca como HTML.
  //
  // ----------------------------------------------------------------
  function bubble(kind,text){
    const node=document.createElement('div'),p=document.createElement('p');
    node.className='assistant-msg is-'+kind;p.textContent=text;node.append(p);log.append(node);
    $('intro').hidden=true;$('scroll').scrollTop=$('scroll').scrollHeight;
    return node;
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // text: Text --> failed()
  //
  // Muestra el error con un botón que reenvía la última pregunta tal cual.
  //
  // ----------------------------------------------------------------
  function failed(text){
    const node=bubble('error',text),retry=document.createElement('button');
    retry.type='button';retry.className='btn btn-secondary btn-sm';retry.textContent='Reintentar';
    retry.onclick=()=>{input.focus();answer();};
    node.append(retry);$('scroll').scrollTop=$('scroll').scrollHeight;
  }
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // user: Usuario --> claim() --> B
  //
  // Comprueba de quién es la conversación. Falso si era de otra cuenta y se ha vaciado.
  //
  // ----------------------------------------------------------------
  function claim(user){
    const owner=String(user?.id??'');
    if(chat.owner===owner)return true;
    const clean=!chat.messages.length;
    chat={owner,messages:[]};save();log.replaceChildren();$('intro').hidden=false;
    return clean;
  }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red, modifica la página (DOM)
  // answer()
  //
  // Envía la última pregunta guardada y muestra la respuesta o el error.
  //
  // ----------------------------------------------------------------
  async function answer(){
    if(busy)return;
    busy=true;send.disabled=true;log.querySelector('.is-error')?.remove();
    const question=chat.messages.at(-1),wait=bubble('wait','Consultando');
    const slow=setTimeout(()=>{wait.firstChild.textContent='Sigo en ello, la primera respuesta tarda un poco más';},12000);
    const control=new AbortController(),limit=setTimeout(()=>control.abort(),TIMEOUT);
    let error='';
    try{
      const {csrf,user}=await AeriqAuth.session(true);
      // Si ha cambiado la cuenta, la pregunta sigue adelante pero sin la conversación anterior.
      if(!claim(user)){chat.messages=[question];save();bubble('user',question.content);log.append(wait);$('intro').hidden=true;}
      const history=chat.messages.slice(0,-1).slice(-6).map(m=>({role:m.role,content:m.content.slice(0,500)}));
      const response=await fetch('assistant.php',{method:'POST',credentials:'same-origin',cache:'no-store',signal:control.signal,
        headers:{'Content-Type':'application/json',Accept:'application/json','X-CSRF-Token':csrf},body:JSON.stringify({message:question.content,conversationHistory:history})});
      const data=await response.json().catch(()=>({}));
      if(response.ok&&data.reply){chat.messages.push({role:'assistant',content:data.reply});save();}
      else error=data.error||'El asistente ha tenido un problema.';
    }catch{error=control.signal.aborted?'El asistente está tardando demasiado.':'No se ha podido conectar con el asistente.';}
    clearTimeout(slow);clearTimeout(limit);wait.remove();busy=false;send.disabled=false;
    if(error)failed(error);else bubble('assistant',chat.messages.at(-1).content);
  }
  // ----------------------------------------------------------------
  //
  // text: Text --> ask()
  //
  // Añade una pregunta nueva y la envía.
  //
  // ----------------------------------------------------------------
  function ask(text){
    if(busy||!text)return;
    chat.messages.push({role:'user',content:text});save();bubble('user',text);answer();
  }

  $('form').addEventListener('submit',e=>{e.preventDefault();const text=input.value.trim();if(busy||!text)return;input.value='';ask(text);});
  $('ideas').addEventListener('click',e=>{const idea=e.target.closest('button');if(idea){input.focus({preventScroll:true});ask(idea.textContent);}});
  // Volver atrás, en vez de abrir el mapa de nuevo, lo deja como estaba (zona, zoom y periodo).
  $('back')?.addEventListener('click',e=>{if(history.length>1&&/\/mapa\.html$/.test(document.referrer.split(/[?#]/)[0])){e.preventDefault();history.back();}});
  $('reset')?.addEventListener('click',()=>{
    if(busy)return;
    chat.messages=[];save();log.replaceChildren();$('intro').hidden=false;input.focus();
  });

  // Al volver al chat, recupera la conversación si sigue siendo la misma persona.
  let restored=false;
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red, modifica la página (DOM)
  // restore()
  //
  // ----------------------------------------------------------------
  function restore(){
    if(restored||!chat.messages.length){restored=true;return;}
    restored=true;busy=true;send.disabled=true;
    AeriqAuth.session().then(({user})=>claim(user),()=>claim(null)).then(()=>{
      busy=false;send.disabled=false;
      for(const m of chat.messages)bubble(m.role,m.content);
      if(chat.messages.at(-1)?.role==='user')failed('Esta pregunta se quedó sin respuesta.');
      toolbar();
    });
  }

  // En el mapa el chat es una ventana flotante: se abre con el botón y no se carga nada hasta entonces.
  const panel=$('panel'),opener=$('open');
  if(!panel){restore();return;}
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // open: B --> show()
  //
  // Abre o cierra la ventana; al cerrar, el foco vuelve al botón.
  //
  // ----------------------------------------------------------------
  function show(open){
    panel.hidden=!open;opener.hidden=open;opener.setAttribute('aria-expanded',String(open));
    if(open){restore();$('scroll').scrollTop=$('scroll').scrollHeight;input.focus({preventScroll:true});}
    else opener.focus({preventScroll:true});
  }
  opener.addEventListener('click',e=>{e.preventDefault();show(true);});
  $('close').addEventListener('click',()=>show(false));
  panel.addEventListener('keydown',e=>{if(e.key==='Escape'){e.stopPropagation();show(false);}});
})();
