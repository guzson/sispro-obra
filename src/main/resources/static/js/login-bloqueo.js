// Cuenta regresiva cuando la cuenta está bloqueada: deshabilita el botón hasta que termine el bloqueo.
(function () {
  'use strict';
  var alerta = document.getElementById('alerta-bloqueo');
  if (!alerta) return;
  var segundos = parseInt(alerta.getAttribute('data-segundos'), 10);
  if (isNaN(segundos) || segundos < 1 || segundos > 3600) segundos = 300;
  var fin = Date.now() + segundos * 1000;
  var reloj = document.getElementById('cuenta-regresiva');
  var form = document.querySelector('form[action$="/login"]');
  var boton = form ? form.querySelector('button[type="submit"]') : null;
  var textoOriginal = boton ? boton.textContent : '';

  function dosDigitos(n) { return n < 10 ? '0' + n : String(n); }

  function actualizar() {
    var restante = Math.max(0, Math.ceil((fin - Date.now()) / 1000));
    if (restante > 0) {
      reloj.textContent = Math.floor(restante / 60) + ':' + dosDigitos(restante % 60);
      if (boton) { boton.disabled = true; boton.textContent = 'Bloqueado · ' + reloj.textContent; }
      return;
    }
    clearInterval(intervalo);
    alerta.classList.add('terminado');
    alerta.querySelector('strong').textContent = 'El bloqueo terminó';
    alerta.querySelector('div').lastElementChild.textContent = 'Ya puedes iniciar sesión de nuevo.';
    if (boton) { boton.disabled = false; boton.textContent = textoOriginal; }
  }
  var intervalo = setInterval(actualizar, 1000);
  actualizar();
})();
