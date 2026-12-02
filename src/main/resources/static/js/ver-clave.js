document.addEventListener('click', function (e) {
  var boton = e.target.closest('[data-ver-clave]');
  if (!boton) return;
  var campo = document.getElementById(boton.getAttribute('data-ver-clave'));
  if (!campo) return;
  var mostrar = campo.type === 'password';
  campo.type = mostrar ? 'text' : 'password';
  boton.textContent = mostrar ? '\uD83D\uDE48' : '\uD83D\uDC41\uFE0F';
  boton.setAttribute('aria-label', mostrar ? 'Ocultar contraseña' : 'Mostrar contraseña');
});
