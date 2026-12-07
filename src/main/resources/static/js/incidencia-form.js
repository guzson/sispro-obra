(function () {
  'use strict';
  var tipo = document.getElementById('tipo');
  var cantidad = document.getElementById('cantidadMaterial');
  var bloque = document.getElementById('bloqueCantidad');
  if (!tipo || !cantidad || !bloque) return;
  // El campo de cantidad solo aparece (y es obligatorio) cuando el tipo es FALTA_MATERIALES.
  function actualizar() {
    var esMaterial = tipo.value === 'FALTA_MATERIALES';
    bloque.hidden = !esMaterial;
    cantidad.required = esMaterial;
    if (!esMaterial) cantidad.value = '';
  }
  tipo.addEventListener('change', actualizar);
  actualizar();
})();
