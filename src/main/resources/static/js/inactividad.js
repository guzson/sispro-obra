(function () {
  'use strict';
  var MINUTOS_FUERA = 2;      // minutos fuera de la pestaña o ventana antes de cerrar la sesión
  var MINUTOS_INACTIVO = 0;   // minutos sin actividad estando en la pestaña (0 = desactivado)

  var formLogout = document.querySelector('form[action$="/logout"]');
  if (!formLogout) return;

  var timerFuera = null, timerInactivo = null, desde = null, cerrando = false;

  function cerrarSesion() {
    if (cerrando) return;
    cerrando = true;
    var base = (formLogout.getAttribute('action') || '').replace(/\/logout.*$/, '');
    var destino = base + '/login?inactividad';
    var irAlLogin = function () { window.location.replace(destino); };
    try {
      fetch(formLogout.action, {
        method: 'POST',
        body: new URLSearchParams(new FormData(formLogout)),   // incluye el token CSRF
        credentials: 'same-origin'
      }).then(irAlLogin, irAlLogin);
    } catch (e) { irAlLogin(); }
  }

  function salir() {
    if (MINUTOS_FUERA <= 0 || timerFuera) return;
    desde = Date.now();
    timerFuera = setTimeout(cerrarSesion, MINUTOS_FUERA * 60000);
  }

  function volver() {
    if (document.hidden) return;
    if (timerFuera) { clearTimeout(timerFuera); timerFuera = null; }
    // por si el equipo estuvo suspendido y el temporizador no llegó a dispararse
    if (desde && Date.now() - desde >= MINUTOS_FUERA * 60000) cerrarSesion();
    desde = null;
  }

  document.addEventListener('visibilitychange', function () { if (document.hidden) { salir(); } else { volver(); } });
  window.addEventListener('blur', salir);
  window.addEventListener('focus', volver);

  function reiniciarInactivo() {
    if (MINUTOS_INACTIVO <= 0) return;
    clearTimeout(timerInactivo);
    timerInactivo = setTimeout(cerrarSesion, MINUTOS_INACTIVO * 60000);
  }
  ['mousemove', 'keydown', 'click', 'scroll', 'touchstart'].forEach(function (ev) {
    document.addEventListener(ev, reiniciarInactivo, { passive: true });
  });
  reiniciarInactivo();
})();
