/*
 * Fichero: app.js
 * Autor: Codigo Norte
 * Descripción: Archivo fuente de src/web.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

/* AERIQ · JavaScript GLOBAL · Interacciones de demostración, sin backend ni cobros. */
'use strict';
// Preferencias locales del navegador (try/catch por si el almacenamiento está bloqueado).
const store={
  /**
   * Diseño lógico: k: Text, def: Text --> get() --> Text
   * Descripción: Describe la operación realizada y su resultado.
   */
  get(k,def=null){try{let v=localStorage.getItem('aeriq_'+k);return v===null?def:JSON.parse(v)}catch{return def}},
  /**
   * Diseño lógico: k: Text, v: Text --> set() --> Text
   * Descripción: Describe la operación realizada y su resultado.
   */
  set(k,v){try{localStorage.setItem('aeriq_'+k,JSON.stringify(v))}catch{}}
};
// tone: 'error' rojo, 'warn' naranja, 'ok' verde, 'info' neutro. Los errores se quedan algo más en pantalla.
/**
 * Diseño lógico: msg: Text, tone: Text --> toast() --> Text
 * Descripción: Describe la operación realizada y su resultado.
 */
function toast(msg,tone='info'){const n=document.querySelector('#toast');if(!n)return;n.textContent=msg;n.dataset.tone=tone;n.setAttribute('role',tone==='error'?'alert':'status');n.classList.add('show');clearTimeout(toast.t);toast.t=setTimeout(()=>n.classList.remove('show'),tone==='error'?6000:3600)}
/**
 * Diseño lógico: s: Text, root: Text --> $() --> Text
 * Descripción: Procesa $ y devuelve el resultado correspondiente.
 */
const $=(s,root=document)=>root.querySelector(s),$$=(s,root=document)=>[...root.querySelectorAll(s)];
/**
 * Diseño lógico: initNavigation() --> Text
 * Descripción: Procesa init navigation y devuelve el resultado correspondiente.
 */
function initNavigation(){
  const toggle=$('[data-menu-toggle]');
  const nav=toggle?.getAttribute('aria-controls')?document.getElementById(toggle.getAttribute('aria-controls')):$('.main-nav');
  if(toggle&&nav){
    /**
     * Diseño lógico: ('open',open) → setMenu() → resultado de la operación; según doc/frontend_business_logic_design.md.
     * Descripción: Describe la operación realizada y su resultado.
     */
    const setMenu=open=>{nav.classList.toggle('open',open);toggle.setAttribute('aria-expanded',String(open));toggle.setAttribute('aria-label',open?'Cerrar menú':'Abrir menú');};
    toggle.addEventListener('click',()=>setMenu(!nav.classList.contains('open')));
    nav.addEventListener('click',event=>{if(event.target.closest('a'))setMenu(false);});
    document.addEventListener('keydown',event=>{if(event.key==='Escape'&&nav.classList.contains('open')){setMenu(false);toggle.focus();}});
    addEventListener('resize',()=>{if(matchMedia('(min-width: 861px)').matches)setMenu(false);});
  }
  // Sobre una sección oscura (.dark) la cabecera translúcida pasa a texto claro para que se lea.
  const header=$('.site-header'),darks=$$('.dark');
  if(header&&darks.length){
    let frame=0;
    /**
     * Diseño lógico: update() --> Text
     * Descripción: Procesa update y devuelve el resultado correspondiente.
     */
    const update=()=>{frame=0;const mid=header.offsetHeight/2;header.classList.toggle('on-dark',darks.some(s=>{const r=s.getBoundingClientRect();return r.top<=mid&&r.bottom>=mid;}));};
    /**
     * Diseño lógico: schedule() --> Text
     * Descripción: Procesa schedule y devuelve el resultado correspondiente.
     */
    const schedule=()=>{if(!frame)frame=requestAnimationFrame(update);};
    addEventListener('scroll',schedule,{passive:true});addEventListener('resize',schedule);update();
  }
}
// La página de inicio de cada cuenta se decide en un solo sitio: AeriqAuth.home (auth-client.js).
/**
 * Diseño lógico: user: Text --> authDestination() --> Text
 * Descripción: Procesa auth destination y devuelve el resultado correspondiente.
 */
function authDestination(user){return AeriqAuth.home(user);}
window.authDestination=authDestination;
/**
 * Diseño lógico: error: Text --> authFeedback() --> Text
 * Descripción: Procesa auth feedback y devuelve el resultado correspondiente.
 */
function authFeedback(error){
  const msg=error instanceof Error?error.message:String(error);
  toast(msg,'error');
}
/**
 * Diseño lógico: form: Text, busy: Text --> authSubmitButton() --> Text
 * Descripción: Procesa auth submit button y devuelve el resultado correspondiente.
 */
function authSubmitButton(form, busy){
  const button=form?.querySelector('button[type="submit"]');
  if(button)button.disabled=Boolean(busy);
}
/**
 * Diseño lógico: initForms() --> Text
 * Descripción: Procesa init forms y devuelve el resultado correspondiente.
 */
function initForms(){
  $$('[data-demo-form]').forEach(f=>f.addEventListener('submit',e=>{e.preventDefault();if(f.reportValidity())toast(f.dataset.success||'Esta función sigue en demostración.','warn')}));
  $$('[data-toggle-password]').forEach(b=>{
  const input=document.getElementById(b.dataset.togglePassword);if(!input)return;
  const open=b.querySelector('.eye-open'),closed=b.querySelector('.eye-closed');
  // Estado inicial: contraseña oculta -> icono "ojo" (como en la app).
  if(open){open.hidden=false;open.style.display='';}
  if(closed){closed.hidden=true;closed.style.display='none';}
  b.addEventListener('click',e=>{
    e.preventDefault();
    e.stopPropagation();
    const show=input.type==='password';
    input.type=show?'text':'password';
    if(open){open.hidden=show;open.style.display=show?'none':'';}
    if(closed){closed.hidden=!show;closed.style.display=show?'':'none';}
    b.setAttribute('aria-pressed',String(show));
    b.setAttribute('aria-label',show?'Ocultar contraseña':'Mostrar contraseña');
  });
});
  $$('[data-social]').forEach(b=>b.addEventListener('click',()=>toast(`El acceso con ${b.dataset.social||'ese proveedor'} todavía no está disponible. Usa Google o tu correo.`,'warn')));
  $('#login-form')?.addEventListener('submit',async e=>{
    e.preventDefault();const f=e.currentTarget;if(!f.reportValidity())return;authSubmitButton(f,true);
    try{
      const email=f.elements.namedItem('email').value;
      const result=await AeriqAuth.post('login',{email,password:f.elements.namedItem('password').value});
      location.href=authDestination(result.user);
    }catch(error){
      authFeedback(error);
    }finally{authSubmitButton(f,false)}
  });
  // Enlace del correo de recuperación: trae el correo y el código tras «#». Se rellenan y se borran de la URL.
  if($('#reset-form')){
    const link=new URLSearchParams(location.hash.slice(1));
    if(link.get('email')&&link.get('code')){
      history.replaceState(null,'',location.pathname+location.search);
      $('#reset-email').value=link.get('email');$('#reset-form').elements.namedItem('code').value=link.get('code');
      $('#reset-form').hidden=false;$('#forgot-form').hidden=true;
      const intro=document.querySelector('.auth-card > p');if(intro)intro.textContent='Elige tu contraseña nueva. El enlace caduca a los 10 minutos y solo sirve una vez.';
      $('#reset-password')?.focus();
      // Si el enlace ya no sirve, se dice nada más abrirlo (no al pulsar «Guardar») y se ofrece pedir otro.
      AeriqAuth.post('check-reset',{email:link.get('email'),code:link.get('code')}).then(r=>{
        if(r.valid)return;
        $('#reset-form').hidden=true;$('#forgot-form').hidden=false;
        $('#forgot-form').elements.namedItem('email').value=link.get('email');
        if(intro)aeriqStatus(intro,r.message,'error');
        toast(r.message,'error');
      }).catch(()=>{});
    }
  }
  $('#forgot-form')?.addEventListener('submit',async e=>{
    e.preventDefault();const f=e.currentTarget;if(!f.reportValidity())return;authSubmitButton(f,true);
    try{
      const email=f.elements.namedItem('email').value;
      const data=await AeriqAuth.post('forgot',{email});
      $('#reset-email').value=email;
      $('#reset-form').hidden=false;
      toast(data.message||'Revisa tu correo.','ok');
    }catch(error){authFeedback(error)}finally{authSubmitButton(f,false)}
  });
  $('#reset-form')?.addEventListener('submit',async e=>{
    e.preventDefault();const f=e.currentTarget;if(!f.reportValidity())return;
    const password=f.elements.namedItem('password').value;
    if(password!==f.elements.namedItem('confirm').value){toast('Las contraseñas no coinciden.','error');return}
    authSubmitButton(f,true);
    try{
      await AeriqAuth.post('reset-password',{email:f.elements.namedItem('email').value,code:f.elements.namedItem('code').value,password});
      location.href=AeriqAuth.home((await AeriqAuth.session(true)).user);
    }catch(error){
      authFeedback(/caducado|bloqueado|incorrecto/i.test(error.message)?error.message+' Si venías del enlace del correo, pide uno nuevo: solo sirve una vez y caduca a los 10 minutos.':error);
    }finally{authSubmitButton(f,false)}
  });
}
/**
 * Diseño lógico: initSensorProduct() --> Text
 * Descripción: Procesa init sensor product y devuelve el resultado correspondiente.
 */
function initSensorProduct(){
 const main=$('#product-main-image');
 $$('[data-angle]').forEach(button=>button.addEventListener('click',()=>{
   $$('[data-angle]').forEach(b=>{b.classList.toggle('active',b===button);b.setAttribute('aria-pressed',String(b===button))});
   if(main){main.src=button.dataset.imageSrc;main.alt=button.dataset.imageAlt||'Sensor AERIQ de ozono (O₃)'}
 }));
 $$('[data-angle]').forEach(b=>b.setAttribute('aria-pressed',String(b.classList.contains('active'))));
}
/**
 * Diseño lógico: initMap() --> Text
 * Descripción: Procesa init map y devuelve el resultado correspondiente.
 */
function initMap(){ if(typeof initAeriqMap==='function')initAeriqMap(); }
/**
 * Diseño lógico: initModelViewer() --> Text
 * Descripción: Procesa init model viewer y devuelve el resultado correspondiente.
 */
function initModelViewer(){
 // Cada visor muestra su foto provisional (poster) hasta cargar; el aviso pequeño se apaga al terminar.
 for(const model of document.querySelectorAll('.sensor-model-viewer')){
  const label=model.parentElement.querySelector('.mv-loading');
  /**
   * Diseño lógico: ready() --> Text
   * Descripción: Procesa ready y devuelve el resultado correspondiente.
   */
  const ready=()=>{model.closest('.sensor-3d-shell')?.classList.add('is-ready');label?.classList.add('is-ready');};
  // Material de las fotos de producto (igual que scripts/render-explode.mjs): plástico satinado, que refleja el
  // estudio de assets/estudio-aeriq.hdr como degradados y filos de luz, y el logo como inserto esmerilado apagado.
  const look=()=>{for(const m of model.model?.materials||[]){const p=m.pbrMetallicRoughness;
   if(m.name==='Logo azul hielo'){p.setBaseColorFactor([.05,.055,.065,1]);p.setRoughnessFactor(.85);m.setEmissiveFactor([0,0,0]);}
   else p.setRoughnessFactor(.42);}};
  model.addEventListener('load',()=>{look();ready();},{once:true});
  model.addEventListener('progress',e=>{if(e.detail?.totalProgress>=1)ready();});
  model.addEventListener('error',()=>{if(label)label.textContent='Modelo 3D no disponible';});
  if(model.loaded)ready();
  if(window.matchMedia?.('(prefers-reduced-motion: reduce)').matches)model.removeAttribute('auto-rotate');
 }
}
/**
 * Diseño lógico: initDevices() --> Text
 * Descripción: Procesa init devices y devuelve el resultado correspondiente.
 */
function initDevices(){if(typeof initFleet==='function')void initFleet();}
/**
 * Diseño lógico: initProfile() --> Text
 * Descripción: Procesa init profile y devuelve el resultado correspondiente.
 */
async function initProfile(){
  const form=$('#profile-form');if(!form)return;
  try{
    const session=await AeriqAuth.session();
    if(!session.user){location.href='login.html';return;}
    const user=session.user;
    const organization=document.querySelector('#profile-organization'),role=document.querySelector('#profile-role');
    if(organization)organization.textContent=user.organization||'Cuenta de consulta pública, sin organización asignada';
    if(role)role.textContent='Función: '+(user.roleName||user.role)+(user.campaign?' · Campaña: '+user.campaign:'');
    const avatar=document.querySelector('.avatar');if(avatar)avatar.textContent=(user.name?.[0]||'')+(user.last?.[0]||'');
    if(user.mustChangePassword){location.href="cambiar-clave.html";return;}
    form.elements.namedItem('name').value=user.name||'';
    form.elements.namedItem('last').value=user.last||'';
    form.elements.namedItem('email').value=user.email||'';
    form.elements.namedItem('phone').value=user.phone||'';
    $('#sidebar-user').textContent=[user.name,user.last].join(' ');
    $('#sidebar-email').textContent=user.email;
    form.hidden=false;
  }catch(error){toast('No se pudo comprobar la sesión. Revisa Plesk.','error');return;}
  form.addEventListener('submit',async e=>{
    e.preventDefault();if(!form.reportValidity())return;authSubmitButton(form,true);
    try{
      const u=(await AeriqAuth.post('profile',{
        name:form.elements.namedItem('name').value,last:form.elements.namedItem('last').value,
        phone:form.elements.namedItem('phone').value
      })).user;
      $('#sidebar-user').textContent=u.name+' '+u.last;$('#sidebar-email').textContent=u.email;
      toast('Datos guardados.','ok');
    }catch(error){authFeedback(error)}finally{authSubmitButton(form,false)}
  });
  $('#password-form')?.addEventListener('submit',async e=>{
    e.preventDefault();const f=e.currentTarget;if(!f.reportValidity())return;
    const pass=f.elements.namedItem('password').value;
    if(pass!==f.elements.namedItem('confirm').value){toast('Las contraseñas no coinciden.','error');return}
    authSubmitButton(f,true);
    try{
      await AeriqAuth.post('change-password',{current:f.elements.namedItem('current').value,password:pass});
      f.reset();toast('Contraseña actualizada.','ok');
    }catch(error){authFeedback(error)}finally{authSubmitButton(f,false)}
  });
  $$('#logout').forEach(button=>button.addEventListener('click',async()=>{
    button.disabled=true;
    try{await AeriqAuth.post('logout');location.href='index.html'}catch(error){button.disabled=false;authFeedback(error)}
  }));
  $('#delete-address')?.addEventListener('click',()=>toast('Las direcciones siguen siendo una maqueta; no se guardan en servidor.','warn'));
  $('#edit-address')?.addEventListener('click',()=>toast('Gestión de direcciones pendiente de backend.','warn'));
  $('#add-address')?.addEventListener('click',()=>toast('Gestión de direcciones pendiente de backend.','warn'));
}
/* Persisted records from Sprint 0: genuine DB rows, test values emitted by firmware. No geo/conversion. */
/**
 * Diseño lógico: initPbioReadings() --> Text
 * Descripción: Procesa init pbio readings y devuelve el resultado correspondiente.
 */
function initPbioReadings() {
  const panel = $('#pbio-live-panel');
  if (!panel) return;
  const label = $('#pbio-api-status');
  const rows = $('#pbio-live-readings');
  let activeRequest = false;
  /**
   * Diseño lógico: parent: Text, tag: Text, cls: Text, value: Text --> cell() --> Text
   * Descripción: Procesa cell y devuelve el resultado correspondiente.
   */
  function cell(parent, tag, cls, value) {
    const n = document.createElement(tag);
    if (cls) n.className = cls;
    n.textContent = String(value);
    parent.appendChild(n);
    return n;
  }
  /**
   * Diseño lógico: refresh() --> Text
   * Descripción: Procesa refresh y devuelve el resultado correspondiente.
   */
  async function refresh() {
    if (activeRequest || document.hidden) return;
    activeRequest = true;
    label.textContent = 'Consultando la base de datos…';
    try {
      if (typeof AeriqPbio === 'undefined') throw new Error('Cliente API no cargado');
      // Una única petición, limitada a 500 filas por la propia lógica del backend.
      const measurements = await AeriqPbio.listarMedidas();
      if (!Array.isArray(measurements)) throw new Error('Respuesta inesperada del servidor');
      rows.replaceChildren();
      // API orders rows newest first; first reading for each sensor + type is the latest.
      const latest = new Map();
      for (const m of measurements) {
        const type = Number(m.tipoMedidaId);
        if (type !== 12 && type !== 14) continue;
        const key = String(m.dispositivoId || '') + ':' + type;
        if (!latest.has(key)) latest.set(key, m);
      }
      if (!latest.size) {
        label.textContent = 'Conexión con PHP correcta. No hay mediciones guardadas.';
        cell(rows,'p','pbio-empty','Activa «Compartir con la red» en Android y selecciona el sensor BLE.');
        return;
      }
      label.textContent = `${latest.size} tipo(s) de lectura encontrados · ${new Date().toLocaleTimeString('es-ES')}`;
      for (const m of [...latest.values()].slice(0,20)) {
        const type = Number(m.tipoMedidaId);
        const card = document.createElement('article'); card.className = 'pbio-reading';
        const top = document.createElement('div'); top.className = 'pbio-reading-top';
        cell(top,'strong','',type === 14 ? 'Ozono O₃' : 'Temperatura');
        cell(top,'span','pbio-real-tag','BD');
        card.appendChild(top);
        const val = Number(m.valor);
        cell(card,'div','pbio-measurement',`${Number.isFinite(val) ? val : '—'} ${type === 14 ? 'ppb' : '°C'}`);
        cell(card,'small','pbio-device-name',`${m.dispositivo || 'Sensor'} · ${m.dispositivoId || ''}`);
        cell(card,'small','pbio-datetime',m.fechaHora ? `Registrado: ${m.fechaHora.replace('T',' ')}` : 'Sin fecha');
        rows.appendChild(card);
      }
    } catch (error) {
      rows.replaceChildren();
      label.textContent = `Servidor no disponible: ${error.message || 'Error de conexión'}`;
      cell(rows,'p','pbio-empty','No se muestran datos ficticios como alternativa a un fallo de conexión.');
    } finally { activeRequest = false; }
  }
  $('#pbio-refresh')?.addEventListener('click',refresh);
  refresh();
  // Detener consultas cuando la pestaña está oculta.
  const timer = window.setInterval(refresh, 15000);
  window.addEventListener('pagehide', () => clearInterval(timer), {once:true});
  document.addEventListener('visibilitychange', () => {if (!document.hidden) refresh()});
}

/**
 * Diseño lógico: tarjetas .plans-kits .plan --> initPlanGlow() --> --mx/--my en cada tarjeta
 * Descripción: Hace que el filo de luz de las tarjetas de kits y estudios siga al cursor (aeriq.css). Solo con ratón.
 */
function initPlanGlow(){
  if(!window.matchMedia('(hover:hover) and (pointer:fine)').matches)return;
  for(const card of document.querySelectorAll('.plans-kits .plan')){
    let frame=0,x=0,y=0;
    const paint=()=>{frame=0;card.style.setProperty('--mx',x+'px');card.style.setProperty('--my',y+'px');};
    card.addEventListener('pointermove',e=>{const r=card.getBoundingClientRect();x=e.clientX-r.left;y=e.clientY-r.top;if(!frame)frame=requestAnimationFrame(paint);});
    // Al salir, la luz se apaga donde quedó el cursor (la opacidad la lleva el CSS).
    card.addEventListener('pointerleave',()=>{if(frame){cancelAnimationFrame(frame);paint();}});
  }
}

/**
 * Diseño lógico: init() --> Text
 * Descripción: Procesa init y devuelve el resultado correspondiente.
 */
function init(){initNavigation();initForms();initSensorProduct();initMap();initModelViewer();initDevices();initProfile();initPbioReadings();initPlanGlow();}
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init);else init();
