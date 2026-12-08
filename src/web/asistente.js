/*
 * Fichero: asistente.js
 * Autor: Codigo Norte
 * Descripción: Chat del asistente (asistente.html) sobre assistant.php. Ver doc/asistente.md.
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

  /**
   * Diseño lógico: save()
   * Descripción: Guarda la conversación en esta pestaña; solo hacen falta los últimos mensajes.
   */
  function save(){chat.messages=chat.messages.slice(-30);try{sessionStorage.setItem(KEY,JSON.stringify(chat));}catch{}}
  /**
   * Diseño lógico: kind: Text, text: Text --> bubble() --> Elemento
   * Descripción: Añade un mensaje a la conversación. Siempre como texto, nunca como HTML.
   */
  function bubble(kind,text){
    const node=document.createElement('div'),p=document.createElement('p');
    node.className='assistant-msg is-'+kind;p.textContent=text;node.append(p);log.append(node);
    $('intro').hidden=true;$('scroll').scrollTop=$('scroll').scrollHeight;
    return node;
  }
  /**
   * Diseño lógico: text: Text --> failed()
   * Descripción: Muestra el error con un botón que reenvía la última pregunta tal cual.
   */
  function failed(text){
    const node=bubble('error',text),retry=document.createElement('button');
    retry.type='button';retry.className='btn btn-secondary btn-sm';retry.textContent='Reintentar';
    retry.onclick=()=>{input.focus();answer();};
    node.append(retry);$('scroll').scrollTop=$('scroll').scrollHeight;
  }
  /**
   * Diseño lógico: user?: Usuario --> claim() --> B
   * Descripción: Comprueba de quién es la conversación. Falso si era de otra cuenta y se ha vaciado.
   */
  function claim(user){
    const owner=String(user?.id??'');
    if(chat.owner===owner)return true;
    const clean=!chat.messages.length;
    chat={owner,messages:[]};save();log.replaceChildren();$('intro').hidden=false;
    return clean;
  }
  /**
   * Diseño lógico: answer()
   * Descripción: Envía la última pregunta guardada y muestra la respuesta o el error.
   */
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
  /**
   * Diseño lógico: text: Text --> ask()
   * Descripción: Añade una pregunta nueva y la envía.
   */
  function ask(text){
    if(busy||!text)return;
    chat.messages.push({role:'user',content:text});save();bubble('user',text);answer();
  }

  $('form').addEventListener('submit',e=>{e.preventDefault();const text=input.value.trim();if(busy||!text)return;input.value='';ask(text);});
  $('ideas').addEventListener('click',e=>{const idea=e.target.closest('button');if(idea){input.focus({preventScroll:true});ask(idea.textContent);}});
  // Volver atrás, en vez de abrir el mapa de nuevo, lo deja como estaba (zona, zoom y periodo).
  $('back').addEventListener('click',e=>{if(history.length>1&&/\/mapa\.html$/.test(document.referrer.split(/[?#]/)[0])){e.preventDefault();history.back();}});

  // Al volver al chat: se recupera la conversación si sigue siendo la misma persona.
  if(chat.messages.length){
    busy=true;send.disabled=true;
    AeriqAuth.session().then(({user})=>claim(user),()=>claim(null)).then(()=>{
      busy=false;send.disabled=false;
      for(const m of chat.messages)bubble(m.role,m.content);
      if(chat.messages.at(-1)?.role==='user')failed('Esta pregunta se quedó sin respuesta.');
    });
  }
})();
