package com.sispro.obra.service;
import com.sispro.obra.dao.UsuarioDAO;
import com.sispro.obra.model.Usuario;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Control de intentos fallidos de inicio de sesión (RF08): 3 fallos -> bloqueo de 5 minutos. Aplica a todos los roles.
 * Los correos que no existen se cuentan igual (en memoria), de modo que el mensaje de "intentos restantes" y de
 * "cuenta bloqueada" es idéntico exista o no el correo y no permite descubrir qué correos están registrados.
 */
@Service public class LoginAttemptService {
 public static final int MAX_INTENTOS=3;
 public static final int MINUTOS_BLOQUEO=5;
 private static final int MAX_DESCONOCIDOS=5000;

 /** bloqueada: la cuenta está bloqueada ahora (hasta: cuándo termina); restantes: intentos que quedan (-1 si no se puede calcular). */
 public record Resultado(boolean bloqueada,int restantes,LocalDateTime hasta){}
 private static final class Intentos{int n;LocalDateTime hasta;}

 private final UsuarioDAO usuarios; private final AuditoriaService auditoria;
 private final Map<String,Intentos> desconocidos=new HashMap<>();
 public LoginAttemptService(UsuarioDAO usuarios,AuditoriaService auditoria){this.usuarios=usuarios;this.auditoria=auditoria;}

 private static String recortar(String s){return s.length()>100?s.substring(0,100):s;}

 @Transactional public Resultado registrarFallo(String correo){
  if(correo==null||correo.isBlank())return new Resultado(false,-1,null);
  String c=recortar(correo.trim());
  var encontrado=usuarios.bloquearFilaPorCorreo(c);
  if(encontrado.isEmpty()){auditoria.registrar(c,"LOGIN_FALLIDO","usuario desconocido");return fallaDesconocido(c.toLowerCase());}
  Usuario u=encontrado.get();
  LocalDateTime ahora=LocalDateTime.now();
  if(u.bloqueadoHasta!=null){
   if(u.bloqueadoHasta.isAfter(ahora))return new Resultado(true,0,u.bloqueadoHasta);   // ya bloqueada: no se extiende el bloqueo
   u.bloqueadoHasta=null;u.intentosFallidos=0;                         // bloqueo vencido: se empieza de cero
  }
  u.intentosFallidos++;
  if(u.intentosFallidos>=MAX_INTENTOS){
   u.bloqueadoHasta=ahora.plusMinutes(MINUTOS_BLOQUEO);u.intentosFallidos=0;
   usuarios.save(u);auditoria.registrar(u.correo,"CUENTA_BLOQUEADA",MINUTOS_BLOQUEO+" minuto(s)");
   return new Resultado(true,0,u.bloqueadoHasta);
  }
  usuarios.save(u);auditoria.registrar(u.correo,"LOGIN_FALLIDO","intento "+u.intentosFallidos+" de "+MAX_INTENTOS);
  return new Resultado(false,MAX_INTENTOS-u.intentosFallidos,null);
 }

 private synchronized Resultado fallaDesconocido(String clave){
  LocalDateTime ahora=LocalDateTime.now();
  if(desconocidos.size()>MAX_DESCONOCIDOS){
   desconocidos.values().removeIf(i->i.hasta!=null&&i.hasta.isBefore(ahora));
   if(desconocidos.size()>MAX_DESCONOCIDOS)desconocidos.clear();
  }
  Intentos i=desconocidos.computeIfAbsent(clave,k->new Intentos());
  if(i.hasta!=null){
   if(i.hasta.isAfter(ahora))return new Resultado(true,0,i.hasta);
   i.hasta=null;i.n=0;
  }
  i.n++;
  if(i.n>=MAX_INTENTOS){i.hasta=ahora.plusMinutes(MINUTOS_BLOQUEO);i.n=0;return new Resultado(true,0,i.hasta);}
  return new Resultado(false,MAX_INTENTOS-i.n,null);
 }

 @Transactional public void registrarExito(String correo){
  usuarios.findByCorreoIgnoreCase(correo).ifPresent(u->{
   if(u.intentosFallidos!=0||u.bloqueadoHasta!=null){u.intentosFallidos=0;u.bloqueadoHasta=null;usuarios.save(u);}
   auditoria.registrar(u.correo,"LOGIN_OK","");
  });
 }
}
