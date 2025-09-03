(function(){
  'use strict';

  // Global API base (radi i kad startujem statiku na drugom portu)
  window.API_BASE = (location.port === '8081') ? '' : 'http://localhost:8081';

  function setActiveNav(){
    const path = location.pathname.replace(/\/+$/, '');
    document.querySelectorAll('.navbar .nav-link').forEach(a => {
      const href = (a.getAttribute('href') || '').replace(/\/+$/, '');
      if (href && path.endsWith(href)) a.classList.add('active');
    });
  }

  // Paricijali header/footer
  async function injectPartials(){
    const header = document.getElementById('site-header');
    const footer = document.getElementById('site-footer');
    if(header){
      try { header.innerHTML = await fetch('/partials/header.html').then(r=>r.text()); }
      catch(e){ console.warn('Header partial failed', e); }
    }
    if(footer){
      try { footer.innerHTML = await fetch('/partials/footer.html').then(r=>r.text()); }
      catch(e){ console.warn('Footer partial failed', e); }
    }
  }

  // Jednostavan toast
  function toast(message, type='info'){
    let wrap = document.getElementById('toast-wrap');
    if(!wrap){
      wrap = document.createElement('div');
      wrap.id = 'toast-wrap';
      wrap.style.position = 'fixed';
      wrap.style.top = '16px';
      wrap.style.right = '16px';
      wrap.style.zIndex = '1080';
      document.body.appendChild(wrap);
    }
    const el = document.createElement('div');
    el.className = `alert alert-${type} shadow-glass`;
    el.style.minWidth = '240px';
    el.innerHTML = message;
    wrap.appendChild(el);
    setTimeout(()=>{ el.classList.add('show'); },10);
    setTimeout(()=>{ el.remove(); }, 3200);
  }
  window.uiToast = toast;

  // 3D tilt
  document.addEventListener('mousemove', function(e){
    const cards = document.querySelectorAll('.card');
    for(const card of cards){
      const rect = card.getBoundingClientRect();
      if (e.clientX<rect.left || e.clientX>rect.right || e.clientY<rect.top || e.clientY>rect.bottom) continue;
      const cx = rect.left + rect.width/2;
      const cy = rect.top + rect.height/2;
      const dx = (e.clientX - cx) / (rect.width/2);
      const dy = (e.clientY - cy) / (rect.height/2);
      const rotX = (-dy * 6).toFixed(2);
      const rotY = ( dx * 6).toFixed(2);
      card.style.transform = `translateY(-6px) scale(1.01) rotateX(${rotX}deg) rotateY(${rotY}deg)`;
    }
  });
  document.addEventListener('mouseleave', () => {
    document.querySelectorAll('.card').forEach(c => c.style.transform = '');
  });

  document.addEventListener('DOMContentLoaded', () => { setActiveNav(); injectPartials(); });
})();
