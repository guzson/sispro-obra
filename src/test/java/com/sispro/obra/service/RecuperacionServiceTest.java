package com.sispro.obra.service;
import com.sispro.obra.dao.TokenRecuperacionDAO;
import com.sispro.obra.dao.UsuarioDAO;
import com.sispro.obra.model.Rol;
import com.sispro.obra.model.TokenRecuperacion;
import com.sispro.obra.model.Usuario;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Recuperación de contraseña: token de un solo uso, con vencimiento, guardado solo como hash. */
class RecuperacionServiceTest {
 private final UsuarioDAO usuarios=mock(UsuarioDAO.class);
 private final TokenRecuperacionDAO tokens=mock(TokenRecuperacionDAO.class);
 private final Usuario u=nuevoUsuario();

 private static Usuario nuevoUsuario(){Usuario u=new Usuario();u.id=7L;u.correo="trab@x.com";u.nombre="Ana";u.rol=Rol.TRABAJADOR;u.passwordHash="viejo";return u;}

 @SuppressWarnings("unchecked")
 private RecuperacionService servicio(){
  ObjectProvider<JavaMailSender> sinCorreo=mock(ObjectProvider.class);   // getIfAvailable() = null -> el enlace va a la consola
  return new RecuperacionService(usuarios,tokens,new UsuarioService(usuarios,new BCryptPasswordEncoder()),
    mock(AuditoriaService.class),sinCorreo,new BrevoClient("",""),"http://localhost:8080/","8080","","","");
 }

 /** Genera un enlace como administrador y deja el token "guardado" para que se pueda buscar por su hash. */
 private record Emitido(String token,TokenRecuperacion guardado){}
 private Emitido emitir(RecuperacionService s){
  when(usuarios.findById(7L)).thenReturn(Optional.of(u));
  String enlace=s.enlaceParaAdministrador(7L,"admin@x.com");
  assertTrue(enlace.startsWith("http://localhost:8080/restablecer?token="));
  String token=enlace.substring(enlace.indexOf("token=")+6);
  ArgumentCaptor<TokenRecuperacion> cap=ArgumentCaptor.forClass(TokenRecuperacion.class);
  verify(tokens).save(cap.capture());
  TokenRecuperacion t=cap.getValue();
  when(tokens.findByTokenHash(RecuperacionService.sha256(token))).thenReturn(Optional.of(t));
  return new Emitido(token,t);
 }

 @Test void elTokenSeGuardaHasheadoYSirveUnaSolaVez(){
  RecuperacionService s=servicio();Emitido e=emitir(s);
  assertNotEquals(e.token(),e.guardado().tokenHash);   // nunca se guarda en claro
  assertTrue(s.tokenValido(e.token()));
  u.intentosFallidos=2;u.bloqueadoHasta=LocalDateTime.now().plusSeconds(30);
  s.restablecer(e.token(),"Nueva1234","Nueva1234");
  assertTrue(u.passwordHash.startsWith("$2"));
  assertEquals(0,u.intentosFallidos);assertNull(u.bloqueadoHasta);
  assertTrue(e.guardado().usado);
  assertFalse(s.tokenValido(e.token()));
  assertThrows(IllegalArgumentException.class,()->s.restablecer(e.token(),"Otra12345","Otra12345"));
 }

 @Test void unEnlaceVencidoNoSirve(){
  RecuperacionService s=servicio();Emitido e=emitir(s);
  e.guardado().expira=LocalDateTime.now().minusSeconds(1);
  assertFalse(s.tokenValido(e.token()));
  assertThrows(IllegalArgumentException.class,()->s.restablecer(e.token(),"Nueva1234","Nueva1234"));
  assertEquals("viejo",u.passwordHash);
 }

 @Test void unaClaveDebilNoConsumeElEnlace(){
  RecuperacionService s=servicio();Emitido e=emitir(s);
  assertThrows(IllegalArgumentException.class,()->s.restablecer(e.token(),"abc","abc"));
  assertFalse(e.guardado().usado);
  assertEquals("viejo",u.passwordHash);
 }

 @Test void lasClavesDebenCoincidir(){
  RecuperacionService s=servicio();Emitido e=emitir(s);
  assertThrows(IllegalArgumentException.class,()->s.restablecer(e.token(),"Nueva1234","Nueva12345"));
  assertFalse(e.guardado().usado);
 }

 @Test void tokensInventadosONulosSonInvalidos(){
  RecuperacionService s=servicio();
  assertFalse(s.tokenValido(null));
  assertFalse(s.tokenValido("corto"));
  assertFalse(s.tokenValido("a".repeat(43)));
 }

 @Test void elPedidoPublicoDeUnCorreoDesconocidoNoHaceNada(){
  RecuperacionService s=servicio();
  when(usuarios.findByCorreoIgnoreCase("nadie@x.com")).thenReturn(Optional.empty());
  assertDoesNotThrow(()->s.solicitar("nadie@x.com"));
  assertDoesNotThrow(()->s.solicitar(null));
  verify(tokens,never()).save(any());
 }

 @Test void elPedidoPublicoCreaUnEnlaceParaUnaCuentaActiva(){
  RecuperacionService s=servicio();
  when(usuarios.findByCorreoIgnoreCase("trab@x.com")).thenReturn(Optional.of(u));
  s.solicitar("trab@x.com");
  verify(tokens,times(1)).save(any());
 }

 @Test void unaCuentaDesactivadaNoRecibeEnlace(){
  RecuperacionService s=servicio();u.activo=false;
  when(usuarios.findByCorreoIgnoreCase("trab@x.com")).thenReturn(Optional.of(u));
  s.solicitar("trab@x.com");
  verify(tokens,never()).save(any());
  when(usuarios.findById(7L)).thenReturn(Optional.of(u));
  assertThrows(IllegalArgumentException.class,()->s.enlaceParaAdministrador(7L,"admin@x.com"));
 }
 @Test void laDireccionDelEnlaceSePuedeConfigurarOSerAutomatica(){
  assertEquals("http://192.168.1.50:8080",RecuperacionService.resolverBaseUrl(" http://192.168.1.50:8080/ ","8080"));
  String auto=RecuperacionService.resolverBaseUrl("auto","8080");
  assertTrue(auto.startsWith("http://")&&auto.endsWith(":8080"));
  assertTrue(RecuperacionService.resolverBaseUrl("","9090").endsWith(":9090"));
 }

 @Test void elCorreoLlevaElLogoYEscapaElNombre(){
  String html=RecuperacionService.htmlCorreo("<b>Ana</b>","http://192.168.1.50:8080/restablecer?token=abc");
  assertTrue(html.contains("cid:logo"));
  assertTrue(html.contains("href=\"http://192.168.1.50:8080/restablecer?token=abc\""));
  assertFalse(html.contains("<b>Ana</b>"));   // el nombre se escapa
  assertTrue(html.contains("&lt;b&gt;Ana&lt;/b&gt;"));
 }
 @Test void elLogoDelCorreoPorApiUsaLaDireccionPublica(){
  String html=RecuperacionService.htmlCorreo("Ana","https://sispro.onrender.com/restablecer?token=abc","https://sispro.onrender.com/img/logo-correo.png");
  assertTrue(html.contains("src=\"https://sispro.onrender.com/img/logo-correo.png\""));
  assertFalse(html.contains("cid:logo"));
 }
}
