/*
 * Fichero: workspace-nav.js
 * Autor: Codigo Norte
 * Descripción: Navegación lateral del panel entre secciones.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

'use strict';
const menuToggle=document.querySelector('[data-menu-toggle]');
const mainNavigation=menuToggle?.getAttribute('aria-controls')?document.getElementById(menuToggle.getAttribute('aria-controls')):document.querySelector('.main-nav');
if(menuToggle&&mainNavigation){
  // ----------------------------------------------------------------
  //
  // # effects: modifica la página (DOM)
  // open: B --> setMenu()
  //
  // ----------------------------------------------------------------
  const setMenu=open=>{mainNavigation.classList.toggle('open',open);menuToggle.setAttribute('aria-expanded',String(open));menuToggle.setAttribute('aria-label',open?'Cerrar menú':'Abrir menú');};
  menuToggle.addEventListener('click',()=>setMenu(!mainNavigation.classList.contains('open')));
  mainNavigation.addEventListener('click',event=>{if(event.target.closest('a'))setMenu(false);});
  document.addEventListener('keydown',event=>{if(event.key==='Escape'&&mainNavigation.classList.contains('open')){setMenu(false);menuToggle.focus();}});
  addEventListener('resize',()=>{if(matchMedia('(min-width: 861px)').matches)setMenu(false);});
}
