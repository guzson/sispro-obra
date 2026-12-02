package com.sispro.obra.service;
import com.sispro.obra.dao.UsuarioDAO;
import com.sispro.obra.model.Usuario;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Pruebas de la auditoría de seguridad: bloqueo por intentos (H-2) y registro genérico (H-3). */
class SeguridadTest {
 private static Usuario usuario(){Usuario u=new Usuario();u.correo="a@b.com";return u;}
 private static LoginAttemptService servicio(UsuarioDAO dao){return new LoginAttemptService(dao,mock(AuditoriaService.class));}

 @Test void bloqueaLaCuentaAlTercerIntentoFallido(){
  UsuarioDAO dao=mock(UsuarioDAO.class);Usuario u=usuario();
  when(dao.bloquearFilaPorCorreo("a@b.com")).thenReturn(Optional.of(u));
  LoginAttemptService s=servicio(dao);
  var r1=s.registrarFallo("a@b.com");
  assertFalse(r1.bloqueada());assertEquals(2,r1.restantes());
  var r2=s.registrarFallo("a@b.com");
  assertFalse(r2.bloqueada());assertEquals(1,r2.restantes());
  assertNull(u.bloqueadoHasta);
  var r3=s.registrarFallo("a@b.com");
  assertTrue(r3.bloqueada());
  assertNotNull(u.bloqueadoHasta);
  assertTrue(u.bloqueadoHasta.isAfter(LocalDateTime.now().plusSeconds(50)));
  assertTrue(u.bloqueadoHasta.isBefore(LocalDateTime.now().plusMinutes(2)));
 }

 @Test void despuesDeUnMinutoVuelveAContarDesdeCero(){
  UsuarioDAO dao=mock(UsuarioDAO.class);Usuario u=usuario();
  u.bloqueadoHasta=LocalDateTime.now().minusSeconds(5);   // bloqueo ya vencido
  when(dao.bloquearFilaPorCorreo("a@b.com")).thenReturn(Optional.of(u));
  var r=servicio(dao).registrarFallo("a@b.com");
  assertFalse(r.bloqueada());assertEquals(2,r.restantes());
  assertNull(u.bloqueadoHasta);
  assertEquals(1,u.intentosFallidos);
 }

 @Test void noExtiendeUnBloqueoVigente(){
  UsuarioDAO dao=mock(UsuarioDAO.class);Usuario u=usuario();
  LocalDateTime hasta=LocalDateTime.now().plusSeconds(40);u.bloqueadoHasta=hasta;
  when(dao.bloquearFilaPorCorreo("a@b.com")).thenReturn(Optional.of(u));
  var r=servicio(dao).registrarFallo("a@b.com");
  assertTrue(r.bloqueada());
  assertEquals(hasta,u.bloqueadoHasta);
 }

 @Test void unExitoReiniciaElContador(){
  UsuarioDAO dao=mock(UsuarioDAO.class);Usuario u=usuario();u.intentosFallidos=2;
  when(dao.findByCorreoIgnoreCase("a@b.com")).thenReturn(Optional.of(u));
  servicio(dao).registrarExito("a@b.com");
  assertEquals(0,u.intentosFallidos);
 }

 @Test void unCorreoInexistenteSeComportaIgualQueUnoReal(){
  UsuarioDAO dao=mock(UsuarioDAO.class);
  when(dao.bloquearFilaPorCorreo("x@y.com")).thenReturn(Optional.empty());
  LoginAttemptService s=servicio(dao);
  assertEquals(2,s.registrarFallo("x@y.com").restantes());
  assertEquals(1,s.registrarFallo("X@Y.com").restantes());
  assertTrue(s.registrarFallo("x@y.com").bloqueada());
  assertTrue(s.registrarFallo("x@y.com").bloqueada());   // sigue bloqueado durante el minuto
  verify(dao,never()).save(any());
 }

 @Test void sinCorreoEscritoNoCuentaIntentos(){
  var r=servicio(mock(UsuarioDAO.class)).registrarFallo("  ");
  assertFalse(r.bloqueada());assertEquals(-1,r.restantes());
 }

 @Test void rechazaContrasenasDebiles(){
  UsuarioService s=new UsuarioService(mock(UsuarioDAO.class),new BCryptPasswordEncoder());
  assertThrows(IllegalArgumentException.class,()->s.validarClave("abc"));
  assertThrows(IllegalArgumentException.class,()->s.validarClave("todominuscula1"));
  assertDoesNotThrow(()->s.validarClave("Clave1234"));
 }

 @Test void registroPublicoNoRevelaSiElCorreoYaExiste(){
  UsuarioDAO dao=mock(UsuarioDAO.class);
  when(dao.existsByCorreoIgnoreCase("a@b.com")).thenReturn(true);
  UsuarioService s=new UsuarioService(dao,new BCryptPasswordEncoder());
  assertFalse(s.registrarPublico(usuario(),"Clave1234"));
  verify(dao,never()).save(any());
 }
}
